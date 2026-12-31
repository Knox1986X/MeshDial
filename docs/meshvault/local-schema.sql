-- MeshVault — локальный индекс (SQLCipher 4, page_size=4096, kdf_iter=256000)
-- Ключ: K_index из ключевой иерархии (в Keystore-обёртке). На диске всегда зашифрован.
-- Все *_enc / *_blob поля — AES-256-GCM блоки (nonce||ct||tag), расшифровываются на лету.
-- Имена расшифровываются ТОЛЬКО для отображения и FTS; в облако не уходят никогда.

PRAGMA journal_mode = WAL;
PRAGMA foreign_keys = ON;

-- ─────────────────────────────── сейфы ───────────────────────────────
CREATE TABLE vaults (
    id              TEXT PRIMARY KEY,              -- b32uuid
    label_enc       BLOB    NOT NULL,              -- "Личное", "Рабочее"
    kind            TEXT    NOT NULL CHECK (kind IN ('primary','decoy','family')),
    created_at      INTEGER NOT NULL,
    kdf_json        TEXT    NOT NULL,              -- параметры Argon2id (для этого устройства)
    last_pointer    TEXT,                          -- последний принятый root_hash
    pointer_version INTEGER NOT NULL DEFAULT 0,    -- защита от откатa
    is_unlocked     INTEGER NOT NULL DEFAULT 0
);

-- ─────────────────────────────── провайдеры ───────────────────────────────
CREATE TABLE providers (
    id              TEXT PRIMARY KEY,              -- 'drive:me@gmail.com', 'mega:user', 'terabox:...'
    kind            TEXT NOT NULL,                 -- drive|mega|terabox|webdav|s3
    account_enc     BLOB,                          -- e-mail/логин (шифровано)
    tokens_enc      BLOB,                          -- access/refresh/сессия (шифровано, ключ в Keystore)
    quota_total     INTEGER NOT NULL DEFAULT 0,
    quota_used      INTEGER NOT NULL DEFAULT 0,
    quota_checked   INTEGER NOT NULL DEFAULT 0,
    health          TEXT NOT NULL DEFAULT 'ok'
                    CHECK (health IN ('ok','degraded','reauth','full','disabled','beta')),
    risk_flag       REAL NOT NULL DEFAULT 0,       -- 0..1, TeraBox β > 0
    caps_json       TEXT,                          -- Capabilities: delta, resumable, range, max_object
    last_sync_at    INTEGER,
    last_error      TEXT
);

-- ─────────────────────────────── дерево ───────────────────────────────
CREATE TABLE entries (
    id              TEXT PRIMARY KEY,              -- f_xxx / d_xxx / a_xxx (альбом)
    vault_id        TEXT NOT NULL REFERENCES vaults(id) ON DELETE CASCADE,
    parent_id       TEXT REFERENCES entries(id) ON DELETE CASCADE,
    type            TEXT NOT NULL CHECK (type IN ('file','dir','album','note')),
    name_enc        BLOB NOT NULL,
    mime            TEXT,
    size            INTEGER NOT NULL DEFAULT 0,
    ctime           INTEGER NOT NULL,
    mtime           INTEGER NOT NULL,
    hlc             TEXT NOT NULL,                 -- точка слияния
    deleted_at      INTEGER,                       -- tombstone / корзина
    starred         INTEGER NOT NULL DEFAULT 0,
    tags_enc        BLOB,
    exif_enc        BLOB,                          -- дата съёмки, камера, GPS, ориентация
    cover_id        TEXT,                          -- обложка альбома
    synthetic       INTEGER NOT NULL DEFAULT 0     -- 1 = «файл» собран из несколько томов
);
CREATE INDEX idx_entries_parent ON entries(parent_id, mtime DESC);
CREATE INDEX idx_entries_recent ON entries(vault_id, mtime DESC) WHERE deleted_at IS NULL;
CREATE INDEX idx_entries_mime   ON entries(vault_id, mime)      WHERE deleted_at IS NULL;
CREATE INDEX idx_entries_trash  ON entries(vault_id, deleted_at) WHERE deleted_at IS NOT NULL;

-- ─────────────────────────────── версии файлов ───────────────────────────────
CREATE TABLE file_versions (
    id              INTEGER PRIMARY KEY AUTOINCREMENT,
    entry_id        TEXT NOT NULL REFERENCES entries(id) ON DELETE CASCADE,
    version_no      INTEGER NOT NULL,
    size            INTEGER NOT NULL,
    chunk_count     INTEGER NOT NULL,
    file_salt       BLOB NOT NULL,                 -- 4 байта, уникален на версию
    fk_wrapped      BLOB NOT NULL,                 -- file key, обёрнут K_content
    merkle_root     TEXT NOT NULL,
    created_at      INTEGER NOT NULL,
    created_by      TEXT NOT NULL,                 -- device_id
    is_current      INTEGER NOT NULL DEFAULT 1,
    UNIQUE (entry_id, version_no)
);

-- ─────────────────────────────── чанки и реплики ───────────────────────────────
CREATE TABLE chunks (
    addr            TEXT NOT NULL,                 -- HMAC-адрес (см. crypto.md §3.1)
    version_id      INTEGER NOT NULL REFERENCES file_versions(id) ON DELETE CASCADE,
    idx             INTEGER NOT NULL,              -- порядковый номер в файле
    size            INTEGER NOT NULL,
    PRIMARY KEY (version_id, idx)
);
CREATE INDEX idx_chunks_addr ON chunks(addr);

CREATE TABLE chunk_replicas (
    addr            TEXT NOT NULL,
    provider_id     TEXT NOT NULL REFERENCES providers(id) ON DELETE CASCADE,
    remote_path     TEXT NOT NULL,
    etag            TEXT,
    state           TEXT NOT NULL DEFAULT 'present'
                    CHECK (state IN ('present','uploading','missing','corrupt','pending_del')),
    verified_at     INTEGER,
    PRIMARY KEY (addr, provider_id)
);
CREATE INDEX idx_replicas_state ON chunk_replicas(state, provider_id);

-- ─────────────────────────────── журнал операций ───────────────────────────────
CREATE TABLE ops_local (
    seq             INTEGER PRIMARY KEY AUTOINCREMENT,
    op_id           TEXT NOT NULL UNIQUE,
    hlc             TEXT NOT NULL,
    payload_enc     BLOB NOT NULL,
    created_at      INTEGER NOT NULL,
    pushed          INTEGER NOT NULL DEFAULT 0,
    retries         INTEGER NOT NULL DEFAULT 0
);

CREATE TABLE ops_applied (           -- идемпотентность приёма
    op_id           TEXT PRIMARY KEY,
    device_id       TEXT NOT NULL,
    seq             INTEGER NOT NULL,
    applied_at      INTEGER NOT NULL
);

CREATE TABLE device_cursors (        -- до какого seq прочитан каждый чужой журнал
    device_id       TEXT PRIMARY KEY,
    last_seq        INTEGER NOT NULL DEFAULT 0,
    last_seen_at    INTEGER
);

-- ─────────────────────────────── устройства ───────────────────────────────
CREATE TABLE devices (
    id              TEXT PRIMARY KEY,              -- ab12...
    name_enc        BLOB,
    pubkey          BLOB,                          -- X25519 для пейринга
    state           TEXT NOT NULL DEFAULT 'active'
                    CHECK (state IN ('active','revoked','pending')),
    added_at        INTEGER NOT NULL,
    last_sync_at    INTEGER
);

-- ─────────────────────────────── конфликты ───────────────────────────────
CREATE TABLE conflicts (
    id              INTEGER PRIMARY KEY AUTOINCREMENT,
    entry_id        TEXT NOT NULL REFERENCES entries(id) ON DELETE CASCADE,
    kind            TEXT NOT NULL,                 -- 'two_versions' | 'deleted_but_edited' | 'dup_name'
    detail_enc      BLOB,
    created_at      INTEGER NOT NULL,
    resolved_at     INTEGER
);

-- ─────────────────────────────── очередь передач ───────────────────────────────
CREATE TABLE queue_transfer (
    id              INTEGER PRIMARY KEY AUTOINCREMENT,
    direction       TEXT NOT NULL CHECK (direction IN ('up','down')),
    kind            TEXT NOT NULL CHECK (kind IN ('chunk','manifest','op','header','pointer','thumb')),
    ref             TEXT NOT NULL,                 -- addr / root_id / seq
    provider_id     TEXT,
    priority        INTEGER NOT NULL DEFAULT 100,  -- меньше = важнее (превью:10, фото:50, видео:200)
    state           TEXT NOT NULL DEFAULT 'queued'
                    CHECK (state IN ('queued','running','done','failed','paused')),
    bytes_total     INTEGER,
    bytes_done      INTEGER NOT NULL DEFAULT 0,
    attempt         INTEGER NOT NULL DEFAULT 0,
    next_try_at     INTEGER,
    session_uri     TEXT,                          -- resumable upload session
    last_error      TEXT
);
CREATE INDEX idx_queue_ready ON queue_transfer(state, priority, next_try_at);

-- ─────────────────────────────── кэш превью ───────────────────────────────
CREATE TABLE thumb_cache (          -- на диске только шифрованные блобы
    addr            TEXT PRIMARY KEY,
    size            INTEGER NOT NULL,
    nonce           BLOB    NOT NULL,
    blob            BLOB    NOT NULL,              -- AES-GCM(K_thumb)
    cached_at       INTEGER NOT NULL,
    last_used_at    INTEGER NOT NULL
);
CREATE INDEX idx_thumb_lru ON thumb_cache(last_used_at);

-- ─────────────────────────────── шаринг ───────────────────────────────
CREATE TABLE shares (
    id              TEXT PRIMARY KEY,              -- share_id (в URL)
    entry_id        TEXT NOT NULL REFERENCES entries(id) ON DELETE CASCADE,
    share_key_enc   BLOB NOT NULL,                 -- ключ ссылки (у себя храним обёрнутым)
    password_used   INTEGER NOT NULL DEFAULT 0,
    expires_at      INTEGER,
    max_downloads   INTEGER,
    downloads       INTEGER NOT NULL DEFAULT 0,
    revoked_at      INTEGER,
    created_at      INTEGER NOT NULL
);

-- ─────────────────────────────── пароли / заметки (M2) ───────────────────────────────
CREATE TABLE secrets (
    id              TEXT PRIMARY KEY,
    entry_id        TEXT REFERENCES entries(id) ON DELETE CASCADE,
    kind            TEXT NOT NULL CHECK (kind IN ('login','card','totp','note')),
    title_enc       BLOB NOT NULL,
    username_enc    BLOB,
    secret_enc      BLOB NOT NULL,                 -- пароль/ключ TOTP (отдельный подключ)
    url_enc         BLOB,
    folder_enc      BLOB,
    strength        INTEGER,                        -- 0..4, считается локально
    pwned_count     INTEGER,                        -- из HIBP по k-anonymity, 0 = не проверялся
    mtime           INTEGER NOT NULL,
    hlc             TEXT NOT NULL
);

-- ─────────────────────────────── поиск ───────────────────────────────
-- FTS5 по расшифрованным при индексации именам/тегам (сам индекс тоже в зашифрованной БД)
CREATE VIRTUAL TABLE entries_fts USING fts5(
    name, tags, content='', tokenize='unicode61 remove_diacritics 2'
);

-- ─────────────────────────────── служебное ───────────────────────────────
CREATE TABLE settings (
    key             TEXT PRIMARY KEY,
    value_enc       BLOB NOT NULL
);
-- ключи: placement_mode, wifi_only_media, auto_lock_sec, wipe_after_attempts,
--        screenshot_block, decoy_enabled, panic_configured, last_integrity_check,
--        kdf_max_mem_mib, allow_mobile_data_bytes

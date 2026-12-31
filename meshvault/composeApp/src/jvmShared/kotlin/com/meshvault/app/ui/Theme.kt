package com.meshvault.app.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

/** Токены из docs/meshvault/mockup.html — тёмная тема, без динамического цвета (экономия на T606). */
object Mesh {
    val Ink = Color(0xFF07080B)
    val Surface = Color(0xFF15181F)
    val Surface2 = Color(0xFF1B1F28)
    val Line = Color(0x1FFFFFFF)
    val Text = Color(0xFFF2F4F8)
    val Dim = Color(0xFF8A93A6)
    val Dim2 = Color(0xFF5F6779)
    val Violet = Color(0xFF7C5CFF)
    val Mint = Color(0xFF37E6C0)
    val Amber = Color(0xFFFFC773)
    val Danger = Color(0xFFFF5C7A)
    val Grad = Brush.linearGradient(listOf(Violet, Color(0xFF5E7BFF), Mint))
}

@Composable
fun MeshVaultTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Mesh.Violet,
            onPrimary = Mesh.Ink,
            secondary = Mesh.Mint,
            onSecondary = Mesh.Ink,
            background = Mesh.Ink,
            onBackground = Mesh.Text,
            surface = Mesh.Surface,
            onSurface = Mesh.Text,
            surfaceVariant = Mesh.Surface2,
            onSurfaceVariant = Mesh.Dim,
            error = Mesh.Danger,
        ),
        content = content,
    )
}

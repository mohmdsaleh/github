package com.gituploader.app.ui.editor

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import com.gituploader.app.util.Tok

class EditorPalette(
    val id: String,
    val name: String,
    val dark: Boolean,
    val bg: Color,
    val fg: Color,
    val gutterFg: Color,
    val currentLine: Color,
    val keyword: Color,
    val literal: Color,
    val string: Color,
    val comment: Color,
    val number: Color,
    val type: Color,
    val function: Color,
    val annotation: Color,
    val tag: Color,
    val attr: Color,
    val property: Color,
    val link: Color
) {
    val gutterBg: Color get() = bg
    val matchBg: Color get() = Color(0x55D29922)
    val matchActive: Color get() = Color(0xAAFF9632)

    fun styleFor(t: Tok): SpanStyle = when (t) {
        Tok.KEYWORD -> SpanStyle(color = keyword)
        Tok.LITERAL -> SpanStyle(color = literal)
        Tok.STRING -> SpanStyle(color = string)
        Tok.COMMENT -> SpanStyle(color = comment, fontStyle = FontStyle.Italic)
        Tok.NUMBER -> SpanStyle(color = number)
        Tok.TYPE -> SpanStyle(color = type)
        Tok.FUNCTION -> SpanStyle(color = function)
        Tok.ANNOTATION -> SpanStyle(color = annotation)
        Tok.TAG -> SpanStyle(color = tag)
        Tok.ATTR -> SpanStyle(color = attr)
        Tok.PROPERTY -> SpanStyle(color = property)
        Tok.HEADING -> SpanStyle(color = keyword, fontWeight = FontWeight.Bold)
        Tok.EMPHASIS -> SpanStyle(color = type, fontWeight = FontWeight.Bold)
        Tok.LINK -> SpanStyle(color = link)
    }
}

private fun c(hex: Long) = Color(0xFF000000 or hex)

object EditorThemes {
    val darkPlus = EditorPalette("dark_plus", "Dark+ (VS Code)", true, c(0x1E1E1E), c(0xD4D4D4), c(0x858585), c(0x2A2D2E),
        c(0x569CD6), c(0x569CD6), c(0xCE9178), c(0x6A9955), c(0xB5CEA8), c(0x4EC9B0), c(0xDCDCAA), c(0xDCDCAA), c(0x569CD6), c(0x9CDCFE), c(0x9CDCFE), c(0x3794FF))
    val lightPlus = EditorPalette("light_plus", "Light+ (VS Code)", false, c(0xFFFFFF), c(0x1F1F1F), c(0x237893), c(0xF3F3F3),
        c(0x0000FF), c(0x0000FF), c(0xA31515), c(0x008000), c(0x098658), c(0x267F99), c(0x795E26), c(0x795E26), c(0x800000), c(0xE50000), c(0x0451A5), c(0x0451A5))
    val monokai = EditorPalette("monokai", "Monokai", true, c(0x272822), c(0xF8F8F2), c(0x90908A), c(0x3E3D32),
        c(0xF92672), c(0xAE81FF), c(0xE6DB74), c(0x75715E), c(0xAE81FF), c(0x66D9EF), c(0xA6E22E), c(0xA6E22E), c(0xF92672), c(0xA6E22E), c(0x66D9EF), c(0x66D9EF))
    val dracula = EditorPalette("dracula", "Dracula", true, c(0x282A36), c(0xF8F8F2), c(0x6272A4), c(0x44475A),
        c(0xFF79C6), c(0xBD93F9), c(0xF1FA8C), c(0x6272A4), c(0xBD93F9), c(0x8BE9FD), c(0x50FA7B), c(0x50FA7B), c(0xFF79C6), c(0x50FA7B), c(0x8BE9FD), c(0x8BE9FD))
    val githubDark = EditorPalette("github_dark", "GitHub Dark", true, c(0x0D1117), c(0xC9D1D9), c(0x6E7681), c(0x161B22),
        c(0xFF7B72), c(0x79C0FF), c(0xA5D6FF), c(0x8B949E), c(0x79C0FF), c(0xFFA657), c(0xD2A8FF), c(0xFFA657), c(0x7EE787), c(0x79C0FF), c(0x79C0FF), c(0x58A6FF))
    val githubLight = EditorPalette("github_light", "GitHub Light", false, c(0xFFFFFF), c(0x24292F), c(0x8C959F), c(0xF6F8FA),
        c(0xCF222E), c(0x0550AE), c(0x0A3069), c(0x6E7781), c(0x0550AE), c(0x953800), c(0x8250DF), c(0x953800), c(0x116329), c(0x0550AE), c(0x0550AE), c(0x0969DA))
    val solarized = EditorPalette("solarized", "Solarized Dark", true, c(0x002B36), c(0x93A1A1), c(0x586E75), c(0x073642),
        c(0x859900), c(0xCB4B16), c(0x2AA198), c(0x586E75), c(0xD33682), c(0xB58900), c(0x268BD2), c(0xCB4B16), c(0x268BD2), c(0x93A1A1), c(0x268BD2), c(0x6C71C4))

    val all = listOf(darkPlus, lightPlus, githubDark, githubLight, monokai, dracula, solarized)

    fun resolve(id: String, systemDark: Boolean): EditorPalette =
        all.firstOrNull { it.id == id } ?: if (systemDark) darkPlus else lightPlus
}

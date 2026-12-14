package com.gituploader.app.util

/** Extra keys for the editor's symbol bar, chosen by file type: (text to insert, characters to move the caret back). */
object SymbolKeys {
    fun forLanguage(langId: String): List<Pair<String, Int>> = when (langId) {
        "kotlin" -> listOf("->" to 0, "?." to 0, "?:" to 0, "::" to 0, "!!" to 0, "\${}" to 1, "==" to 0, "&&" to 0, "||" to 0, "\"\"\"\"\"\"" to 3)
        "java", "csharp", "c", "cpp", "go", "rust", "swift", "dart", "php" -> listOf("->" to 0, "::" to 0, "==" to 0, "!=" to 0, "&&" to 0, "||" to 0, "=>" to 0, "//" to 0)
        "javascript", "typescript" -> listOf("=>" to 0, "===" to 0, "!==" to 0, "&&" to 0, "||" to 0, "?." to 0, "??" to 0, "\${}" to 1, "//" to 0)
        "python" -> listOf("==" to 0, "!=" to 0, "->" to 0, ":" to 0, "\"\"\"\"\"\"" to 3, "f\"\"" to 1, "#" to 0, "__" to 0)
        "yaml" -> listOf(": " to 0, "- " to 0, "#" to 0, "\${{ }}" to 3, "|" to 0, ">" to 0, "[]" to 1)
        "json" -> listOf("{}" to 1, "[]" to 1, "\"\": " to 3, ", " to 0, "null" to 0, "true" to 0, "false" to 0)
        "html", "xml", "svg" -> listOf("</>" to 2, "/>" to 0, "=\"\"" to 1, "<!-- -->" to 4, "&amp;" to 0, "&nbsp;" to 0)
        "css", "scss" -> listOf("{}" to 1, ": " to 0, ";" to 0, "#" to 0, "px" to 0, "rem" to 0, "%" to 0, "var()" to 1)
        "markdown" -> listOf("# " to 0, "**" to 1, "- " to 0, "[]()" to 3, "`" to 0, "```\n\n```" to 4, "> " to 0, "- [ ] " to 0)
        "shell" -> listOf("&&" to 0, "||" to 0, "\$()" to 1, "\${}" to 1, "| " to 0, "> " to 0, "#!/bin/bash" to 0)
        "sql" -> listOf("SELECT " to 0, "FROM " to 0, "WHERE " to 0, "''" to 1, "= " to 0, "*" to 0)
        else -> emptyList()
    }
}

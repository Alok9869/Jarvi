package com.jarvis.assistant.ui.knowledge

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jarvis.assistant.ui.theme.JarvisColors
import com.jarvis.assistant.ui.theme.LocalJarvisColors

/**
 * A small Markdown renderer: headings, bold, italic, inline code, fenced code blocks with simple
 * keyword highlighting, bullet and numbered lists, block quotes and [[note links]].
 */
@Composable
fun MarkdownView(text: String, modifier: Modifier = Modifier, onLink: (String) -> Unit = {}) {
    val c = LocalJarvisColors.current
    Column(modifier) {
        val lines = text.lines()
        var i = 0
        while (i < lines.size) {
            val line = lines[i]
            if (line.trimStart().startsWith("```")) {
                val lang = line.trim().removePrefix("```").trim()
                val code = StringBuilder()
                i++
                while (i < lines.size && !lines[i].trimStart().startsWith("```")) { code.appendLine(lines[i]); i++ }
                i++
                Text(
                    highlight(code.toString().trimEnd(), lang, c),
                    fontFamily = FontFamily.Monospace, fontSize = 13.sp,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp).clip(RoundedCornerShape(8.dp))
                        .background(Color(0xFF050B14)).horizontalScroll(rememberScrollState()).padding(10.dp),
                )
                continue
            }
            val t = line.trimEnd()
            when {
                t.startsWith("### ") -> Text(inline(t.removePrefix("### "), c), style = MaterialTheme.typography.titleMedium, color = c.secondary, modifier = Modifier.padding(top = 6.dp))
                t.startsWith("## ") -> Text(inline(t.removePrefix("## "), c), style = MaterialTheme.typography.titleLarge, color = c.primary, modifier = Modifier.padding(top = 8.dp))
                t.startsWith("# ") -> Text(inline(t.removePrefix("# "), c), style = MaterialTheme.typography.headlineSmall, color = c.primary, modifier = Modifier.padding(top = 10.dp))
                t.startsWith("> ") -> Text(inline(t.removePrefix("> "), c), style = MaterialTheme.typography.bodyLarge, fontStyle = FontStyle.Italic, color = c.textSecondary, modifier = Modifier.padding(start = 12.dp))
                Regex("^\\s*[-*] \\[( |x)] ").containsMatchIn(t) -> {
                    val done = t.contains("[x]")
                    Text(inline((if (done) "☑ " else "☐ ") + t.replace(Regex("^\\s*[-*] \\[( |x)] "), ""), c), style = MaterialTheme.typography.bodyLarge)
                }
                Regex("^\\s*[-*] ").containsMatchIn(t) -> Text(inline("•  " + t.replace(Regex("^\\s*[-*] "), ""), c), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(start = 8.dp))
                Regex("^\\s*\\d+\\. ").containsMatchIn(t) -> Text(inline(t.trim(), c), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(start = 8.dp))
                t.isBlank() -> Text(" ", fontSize = 6.sp)
                else -> Text(inline(t, c), style = MaterialTheme.typography.bodyLarge, color = c.textPrimary)
            }
            i++
        }
    }
}

private val inlineRegex = Regex("(\\*\\*[^*]+\\*\\*)|(`[^`]+`)|(\\*[^*]+\\*)|(_[^_]+_)|(\\[\\[[^\\]]+\\]\\])")

fun inline(s: String, c: JarvisColors): AnnotatedString = buildAnnotatedString {
    var last = 0
    for (m in inlineRegex.findAll(s)) {
        append(s.substring(last, m.range.first))
        val v = m.value
        when {
            v.startsWith("**") -> withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(v.removeSurrounding("**")) }
            v.startsWith("`") -> withStyle(SpanStyle(fontFamily = FontFamily.Monospace, background = Color(0xFF0B1828), color = c.secondary)) { append(v.removeSurrounding("`")) }
            v.startsWith("[[") -> withStyle(SpanStyle(color = c.primary, fontWeight = FontWeight.Medium)) { append("↗ " + v.removeSurrounding("[[", "]]")) }
            else -> withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { append(v.substring(1, v.length - 1)) }
        }
        last = m.range.last + 1
    }
    append(s.substring(last))
}

private val keywords = setOf(
    "fun", "val", "var", "class", "object", "interface", "if", "else", "when", "for", "while", "return", "import", "package",
    "public", "private", "protected", "static", "final", "void", "int", "long", "double", "boolean", "new", "try", "catch",
    "throw", "throws", "extends", "implements", "def", "function", "const", "let", "async", "await", "select", "from", "where",
    "true", "false", "null", "this", "super", "override", "data", "suspend", "String",
)

private fun highlight(code: String, lang: String, c: JarvisColors): AnnotatedString = buildAnnotatedString {
    val token = Regex("(//.*|#.*|\"(?:\\\\.|[^\"\\\\])*\"|'(?:\\\\.|[^'\\\\])*'|\\b\\d+(?:\\.\\d+)?\\b|\\b[A-Za-z_][A-Za-z0-9_]*\\b)")
    var last = 0
    for (m in token.findAll(code)) {
        append(code.substring(last, m.range.first))
        val v = m.value
        val style = when {
            v.startsWith("//") || (v.startsWith("#") && lang in setOf("python", "py", "bash", "sh", "yaml")) -> SpanStyle(color = Color(0xFF5B7083), fontStyle = FontStyle.Italic)
            v.startsWith("\"") || v.startsWith("'") -> SpanStyle(color = Color(0xFF86EFAC))
            v.first().isDigit() -> SpanStyle(color = Color(0xFFFBBF24))
            v in keywords -> SpanStyle(color = c.tertiary, fontWeight = FontWeight.SemiBold)
            v.first().isUpperCase() -> SpanStyle(color = c.secondary)
            else -> null
        }
        if (style != null) withStyle(style) { append(v) } else append(v)
        last = m.range.last + 1
    }
    append(code.substring(last))
}

/** Titles referenced as [[Title]] in a note body. */
fun noteLinks(body: String): List<String> = Regex("\\[\\[([^\\]]+)\\]\\]").findAll(body).map { it.groupValues[1].trim() }.distinct().toList()

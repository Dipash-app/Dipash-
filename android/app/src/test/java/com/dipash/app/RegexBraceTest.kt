package com.dipash.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Android's regex engine (ICU) rejects a bare "{" or "}" that is not part of a quantifier such as {2,4}; the desktop
 * JVM accepts both, so a pattern like \{[^}]*} passes every JVM test and crashes on a phone (2.13.12: "Save this
 * moment"). This reads every Regex(…), "…".toRegex() and Pattern.compile(…) literal in the app's sources and checks
 * its braces the way ICU does.
 */
class RegexBraceTest {

    @Test fun everyRegexLiteralHasBracesAndroidAccepts() {
        val root = listOf(File("src/main/java"), File("app/src/main/java")).first { it.isDirectory }
        val found = root.walkTopDown().filter { it.extension == "kt" }.flatMap { f ->
            literals(f.readText()).map { (line, pattern) -> Triple(f.relativeTo(root).path, line, pattern) }
        }.toList()
        assertTrue("expected to find the app's patterns, found ${found.size}", found.size > 50)
        val bad = found.mapNotNull { (file, line, p) -> problem(p)?.let { "$file:$line  $p  ($it)" } }
        assertEquals("Patterns Android's regex engine rejects:\n" + bad.joinToString("\n"), emptyList<String>(), bad)
    }

    @Test fun theCheckerCatchesTheCrashAndPassesGoodPatterns() {
        // The 2.13.12 crash and its twin.
        assertEquals("bare }", problem("""\{[^}]*}""")?.substringBefore(" at"))
        assertEquals("bare }", problem("""\{\\[^}]*}""")?.substringBefore(" at"))
        assertEquals("bare {", problem("""a{b""")?.substringBefore(" at"))
        // Fine on Android.
        listOf(
            """\{[^}]*\}""", """\{\\[^}]*\}""", """tt\d{7,9}""", """\p{M}""", """[^\p{L}\p{N}]+""", """x{3}""", """y{2,}""",
            """[{}]""", """[^\]]*""", """\x{1F600}""", """\Q{}\E""",
        ).forEach { assertEquals(it, null, problem(it)) }
    }

    @Test fun readsKotlinStringLiterals() {
        val src = "val a = Regex(\"\\\\{[^}]*}\")\nval b = Regex(\"\"\"tt\\d{5,}\"\"\")\nval c = \"x\\\$y\".toRegex()\nval d = Regex(\"\${B}(RD)\$E\")"
        assertEquals(listOf(1 to """\{[^}]*}""", 2 to """tt\d{5,}""", 3 to "x\$y", 4 to "X(RD)X"), literals(src))
    }

    // ---------- Reading the sources ----------

    private val call = Regex("""(?:\bRegex|Pattern\.compile)\(\s*("{3}|")""")

    /** Each regex literal in [src], with its line number, as the regex engine receives it (templates become "X"). */
    private fun literals(src: String): List<Pair<Int, String>> {
        fun lineAt(at: Int) = src.substring(0, at).count { it == '\n' } + 1
        val out = ArrayList<Pair<Int, Pair<Int, String>>>()
        // Regex("…"), Regex("""…"""), Pattern.compile("…")
        call.findAll(src).forEach { m ->
            val start = m.range.last + 1
            val body = if (m.groupValues[1].length == 3) readRaw(src, start).first else readPlain(src, start).first
            out += m.range.first to (lineAt(m.range.first) to body)
        }
        // "…".toRegex(), """…""".toRegex()
        Regex(""""\.toRegex\(""").findAll(src).forEach { m ->
            val q = m.range.first // the closing quote
            if (src.startsWith("\"\"\"", q - 2)) {
                val open = src.lastIndexOf("\"\"\"", q - 3)
                out += open to (lineAt(open) to readRaw(src, open + 3).first)
            } else {
                var open = q - 1
                while (open >= 0 && !(src[open] == '"' && src[open - 1] != '\\')) open--
                if (open >= 0) out += open to (lineAt(open) to readPlain(src, open + 1).first)
            }
        }
        return out.sortedBy { it.first }.map { it.second }
    }

    private fun readRaw(src: String, from: Int): Pair<String, Int> {
        val close = src.indexOf("\"\"\"", from).let { var c = it; while (src.startsWith("\"\"\"\"", c)) c++; c }
        return templates(src.substring(from, close)) to close + 3
    }

    private fun readPlain(src: String, from: Int): Pair<String, Int> {
        val sb = StringBuilder()
        var j = from
        while (j < src.length && src[j] != '"') {
            val ch = src[j]
            when {
                ch == '\\' -> {
                    val n = src[j + 1]
                    when (n) {
                        'n' -> sb.append('\n'); 't' -> sb.append('\t'); 'r' -> sb.append('\r')
                        '$' -> sb.append('\u0000') // an escaped dollar, kept out of template handling
                        'u' -> { sb.append(src.substring(j + 2, j + 6).toInt(16).toChar()); j += 4 }
                        else -> sb.append(n)
                    }
                    j += 2
                }
                ch == '$' && j + 1 < src.length && src[j + 1] == '{' -> {
                    var depth = 0; var k = j + 1
                    do { if (src[k] == '{') depth++ else if (src[k] == '}') depth--; k++ } while (depth > 0)
                    sb.append('X'); j = k
                }
                ch == '$' && j + 1 < src.length && (src[j + 1].isLetter() || src[j + 1] == '_') -> {
                    var k = j + 1; while (k < src.length && (src[k].isLetterOrDigit() || src[k] == '_')) k++
                    sb.append('X'); j = k
                }
                else -> { sb.append(ch); j++ }
            }
        }
        return sb.toString().replace('\u0000', '$') to j + 1
    }

    private fun templates(s: String) = s.replace(Regex("""\$\{[^}]*\}"""), "X").replace(Regex("""\$[A-Za-z_]\w*"""), "X")

    // ---------- Checking a pattern ----------

    private val quantifier = Regex("""\{\d+(,\d*)?\}""")

    /** Why ICU would refuse [p] over its braces, or null when it is fine. */
    private fun problem(p: String): String? {
        var i = 0
        var classDepth = 0
        while (i < p.length) {
            val c = p[i]
            when {
                c == '\\' -> {
                    val n = p.getOrNull(i + 1)
                    i += when {
                        n == 'Q' -> p.indexOf("\\E", i + 2).let { if (it < 0) p.length else it + 2 } - i
                        n in setOf('p', 'P', 'x', 'N') && p.getOrNull(i + 2) == '{' -> p.indexOf('}', i + 2) + 1 - i
                        else -> 2
                    }
                    continue
                }
                c == '[' -> {
                    classDepth++
                    i++
                    if (p.getOrNull(i) == '^') i++
                    if (p.getOrNull(i) == ']') i++ // a literal ] first in a class
                    continue
                }
                c == ']' && classDepth > 0 -> classDepth--
                classDepth > 0 -> Unit // braces are plain characters inside a class
                c == '{' -> {
                    val q = quantifier.matchAt(p, i) ?: return "bare { at $i"
                    i = q.range.last + 1
                    continue
                }
                c == '}' -> return "bare } at $i"
            }
            i++
        }
        return null
    }
}

package com.periovoice.core

/** Small JSON reader and writer, so the charting engine has no Android or library dependency and can be unit tested. */
object Json {
    fun write(v: Any?): String = StringBuilder().also { put(it, v) }.toString()

    private fun put(b: StringBuilder, v: Any?) {
        when (v) {
            null -> b.append("null")
            is String -> str(b, v)
            is Boolean, is Int, is Long -> b.append(v)
            is Number -> { val d = v.toDouble(); if (d == Math.rint(d) && Math.abs(d) < 1e15) b.append(d.toLong()) else b.append(d) }
            is Map<*, *> -> { b.append('{'); var first = true
                for ((k, x) in v) { if (!first) b.append(','); first = false; str(b, k.toString()); b.append(':'); put(b, x) }
                b.append('}') }
            is Iterable<*> -> { b.append('['); var first = true
                for (x in v) { if (!first) b.append(','); first = false; put(b, x) }
                b.append(']') }
            else -> str(b, v.toString())
        }
    }

    private fun str(b: StringBuilder, s: String) {
        b.append('"')
        for (c in s) when {
            c == '"' -> b.append("\\\""); c == '\\' -> b.append("\\\\"); c == '\n' -> b.append("\\n")
            c == '\r' -> b.append("\\r"); c == '\t' -> b.append("\\t")
            c < ' ' || c == '\u2028' || c == '\u2029' -> b.append("\\u").append(c.code.toString(16).padStart(4, '0'))
            else -> b.append(c)
        }
        b.append('"')
    }

    fun parse(s: String): Any? { val p = P(s); val v = p.value(0); p.ws(); if (p.i != s.length) p.bad(); return v }

    private class P(val s: String) {
        var i = 0
        fun bad(): Nothing = throw IllegalArgumentException("This file is not valid JSON (position $i)")
        fun ws() { while (i < s.length && s[i] in " \t\r\n") i++ }
        fun value(depth: Int): Any? {
            if (depth > 60) bad()
            ws(); if (i >= s.length) bad()
            return when (s[i]) {
                '{' -> { i++; val m = LinkedHashMap<String, Any?>(); ws()
                    if (peek('}')) return m
                    while (true) { ws(); if (i >= s.length || s[i] != '"') bad(); val k = string(); ws(); if (!peek(':')) bad()
                        m[k] = value(depth + 1); ws(); if (peek(',')) continue; if (peek('}')) return m; bad() }
                    @Suppress("UNREACHABLE_CODE") m }
                '[' -> { i++; val l = ArrayList<Any?>(); ws()
                    if (peek(']')) return l
                    while (true) { l.add(value(depth + 1)); ws(); if (peek(',')) continue; if (peek(']')) return l; bad() }
                    @Suppress("UNREACHABLE_CODE") l }
                '"' -> string()
                't' -> word("true", true); 'f' -> word("false", false); 'n' -> word("null", null)
                else -> number()
            }
        }
        fun peek(c: Char): Boolean { if (i < s.length && s[i] == c) { i++; return true }; return false }
        fun word(w: String, v: Any?): Any? { if (!s.startsWith(w, i)) bad(); i += w.length; return v }
        fun number(): Any { val a = i; while (i < s.length && s[i] in "+-0123456789.eE") i++
            val t = s.substring(a, i); return t.toLongOrNull() ?: t.toDoubleOrNull() ?: bad() }
        fun string(): String {
            i++; val b = StringBuilder()
            while (true) {
                if (i >= s.length) bad()
                val c = s[i++]
                if (c == '"') return b.toString()
                if (c != '\\') { b.append(c); continue }
                if (i >= s.length) bad()
                when (val e = s[i++]) {
                    'n' -> b.append('\n'); 't' -> b.append('\t'); 'r' -> b.append('\r'); 'b' -> b.append('\b'); 'f' -> b.append('\u000c')
                    'u' -> { if (i + 4 > s.length) bad(); b.append((s.substring(i, i + 4).toIntOrNull(16) ?: bad()).toChar()); i += 4 }
                    '"', '\\', '/' -> b.append(e)
                    else -> bad()
                }
            }
        }
    }
}

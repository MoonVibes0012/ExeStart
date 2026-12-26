package com.onisonge.exestart

/**
 * Parser argumen sederhana untuk command line aplikasi.
 *
 * Tidak melakukan ekspansi shell; hasilnya langsung dipakai sebagai argv
 * ke `execve`. Backslash hanya menjadi escape ketika diikuti tanda kutip yang
 * sama, sehingga path Windows seperti `C:\Users\name` tetap utuh.
 */
object ArgParser {
    fun split(raw: String): Array<String> {
        val out = ArrayList<String>()
        val cur = StringBuilder()
        var quote: Char? = null
        var i = 0

        while (i < raw.length) {
            val ch = raw[i]
            val next = raw.getOrNull(i + 1)

            if (quote != null && ch == '\\' && next == quote) {
                cur.append(quote)
                i += 2
                continue
            }

            when {
                quote != null && ch == quote -> quote = null
                quote == null && (ch == '"' || ch == '\'') -> quote = ch
                quote == null && ch.isWhitespace() -> {
                    if (cur.isNotEmpty()) {
                        out.add(cur.toString())
                        cur.setLength(0)
                    }
                }
                else -> cur.append(ch)
            }
            i++
        }

        if (cur.isNotEmpty()) out.add(cur.toString())
        return out.toTypedArray()
    }
}

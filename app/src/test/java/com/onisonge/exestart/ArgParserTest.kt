package com.onisonge.exestart

import org.junit.Assert.assertArrayEquals
import org.junit.Test

class ArgParserTest {
    @Test
    fun splitsQuotedPathsAndPreservesWindowsBackslashes() {
        val args = ArgParser.split(""" "C:\Program Files\app.exe" --dir "C:\Users\test user" --flag""")
        assertArrayEquals(
            arrayOf(
                """C:\Program Files\app.exe""",
                "--dir",
                """C:\Users\test user""",
                "--flag",
            ),
            args,
        )
    }

    @Test
    fun handlesEscapedQuotesInsideDoubleQuotes() {
        val args = ArgParser.split("""--name "a\"b c"""")
        assertArrayEquals(arrayOf("--name", """a"b c"""), args)
    }

    @Test
    fun handlesSingleQuotesAndEmptyInput() {
        assertArrayEquals(arrayOf("a", "b"), ArgParser.split("'a' 'b'"))
        assertArrayEquals(emptyArray<String>(), ArgParser.split("   "))
    }
}

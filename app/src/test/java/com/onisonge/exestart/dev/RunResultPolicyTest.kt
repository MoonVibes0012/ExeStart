package com.onisonge.exestart.dev

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RunResultPolicyTest {
    @Test
    fun fallbackOnlyForLoaderFailuresOnX86Pe() {
        assertTrue(
            RunResultPolicy.shouldFallbackToBox64(
                exitCode = 127,
                machine = RunResultPolicy.MACHINE_X86_64,
                box64Available = true,
            ),
        )
        assertTrue(
            RunResultPolicy.shouldFallbackToBox64(
                exitCode = 126,
                machine = RunResultPolicy.MACHINE_X86_32,
                box64Available = true,
            ),
        )
    }

    @Test
    fun applicationExitCodesDoNotTriggerRerun() {
        listOf(0, 1, 2, 3, 42, 143).forEach { code ->
            assertFalse(
                RunResultPolicy.shouldFallbackToBox64(
                    exitCode = code,
                    machine = RunResultPolicy.MACHINE_X86_64,
                    box64Available = true,
                ),
            )
        }
    }

    @Test
    fun fallbackRequiresBox64AndX86Architecture() {
        assertFalse(
            RunResultPolicy.shouldFallbackToBox64(127, RunResultPolicy.MACHINE_X86_64, false),
        )
        assertFalse(
            RunResultPolicy.shouldFallbackToBox64(127, 0xAA64, true),
        )
    }
}

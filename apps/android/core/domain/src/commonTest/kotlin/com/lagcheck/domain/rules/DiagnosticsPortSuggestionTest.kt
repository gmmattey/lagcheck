package com.lagcheck.domain.rules

import kotlin.test.Test
import kotlin.test.assertEquals

class DiagnosticsPortSuggestionTest {
    @Test fun hostnameUses443AndIpUses27015() {
        assertEquals(443, DiagnosticsTargetValidator.suggestedPort("google.com"))
        assertEquals(27015, DiagnosticsTargetValidator.suggestedPort("192.168.0.1"))
    }

    @Test fun typedPortStillWins() {
        val result = DiagnosticsTargetValidator.validate("google.com", "80", DiagnosticsTargetValidator.suggestedPort("google.com"))
        assertEquals(80, result.target?.port)
    }
}

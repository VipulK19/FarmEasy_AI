package com.example.farmeasy

import com.example.farmeasy.data.repository.pkceChallenge
import org.junit.Assert.assertEquals
import org.junit.Test

class PkceTest {
    @Test
    fun sha256ChallengeMatchesRfc7636() {
        assertEquals("E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM",
            pkceChallenge("dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk"))
    }
}

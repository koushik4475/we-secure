package com.koushik4475.we_secure

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class SignerIdentityTest {
    @Test fun completeCurrentSetIsOrderIndependent() {
        val first = "first signer".toByteArray()
        val second = "second signer".toByteArray()
        val one = SignerIdentity.currentSet(listOf(first, second))
        val reversed = SignerIdentity.currentSet(listOf(second, first))
        assertEquals(one, reversed)
        assertEquals(2, one.split(",").size)
        assertFalse(one == SignerIdentity.currentSet(listOf(first)))
    }

    @Test fun missingSignerIsUnknownNotBlankTrustedIdentity() {
        assertEquals("", SignerIdentity.currentSet(emptyList()))
    }
}

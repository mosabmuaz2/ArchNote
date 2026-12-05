package com.archnote.core.common

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.util.UUID

class UuidV7Test {
    @Test
    fun generatedUuidsAreVersion7AndTimeOrdered() {
        val u1 = UuidV7.next(1_700_000_000_000L)
        val u2 = UuidV7.next(1_700_000_000_100L)
        assertThat(UUID.fromString(u1).version()).isEqualTo(7)
        assertThat(UUID.fromString(u2).version()).isEqualTo(7)
        assertThat(u1 < u2).isTrue()
    }
}

package dev.atvremote.protocol

import dev.atvremote.protocol.opack.Opack
import kotlin.test.Test
import kotlin.test.assertEquals

class OpackNegativeOneTest {
    private fun hex(s: String) = s.chunked(2).map { it.toInt(16).toByte() }.toByteArray()

    @Test
    fun decodesTheReplyAnAppleTvSent() {
        // From a user's log: a response whose _x used tag 0x07.
        val map = Opack.unpack(hex("e4425f7807435f725408425f63e0425f740b")) as Map<*, *>
        println("decoded: $map")
        assertEquals(-1L, map["_x"])
        assertEquals(3L, map["_t"])
        assertEquals(emptyMap<Any?, Any?>(), map["_c"])
    }
}

package com.xtreamtv.launcher.data.cast

import org.junit.Assert.assertNull
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.charset.StandardCharsets

class BinaryPlistParserTest {

    @Test
    fun `crafted array count int overflow returns null safely without OOM`() {
        val out = ByteArrayOutputStream()
        out.write("bplist00".toByteArray(StandardCharsets.US_ASCII))
        val objOffset = out.size()
        // 0xAF = array with extended int length; 0x12 = 4-byte uint32 count
        out.write(0xAF)
        out.write(0x12)
        // 0x4000_0001 * 4 overflows 32-bit signed int to 4
        out.write(ByteBuffer.allocate(4).putInt(0x4000_0001).array())
        // 4 bytes of fake ref data
        out.write(ByteArray(4))
        val offsetTableOffset = out.size()
        out.write(objOffset)
        val trailer = ByteBuffer.allocate(32)
        trailer.put(ByteArray(6))
        trailer.put(1) // offsetIntSize
        trailer.put(4) // objectRefSize
        trailer.putLong(1L) // numObjects
        trailer.putLong(0L) // topObject
        trailer.putLong(offsetTableOffset.toLong())
        out.write(trailer.array())

        assertNull(BinaryPlistParser.parse(out.toByteArray()))
    }

    @Test
    fun `crafted dict count int overflow returns null safely without OOM`() {
        val out = ByteArrayOutputStream()
        out.write("bplist00".toByteArray(StandardCharsets.US_ASCII))
        val objOffset = out.size()
        out.write(0xDF)
        out.write(0x12)
        // 0x2000_0001 * 2 * 4 overflows 32-bit signed int to 8
        out.write(ByteBuffer.allocate(4).putInt(0x2000_0001).array())
        out.write(ByteArray(8))
        val offsetTableOffset = out.size()
        out.write(objOffset)
        val trailer = ByteBuffer.allocate(32)
        trailer.put(ByteArray(6))
        trailer.put(1)
        trailer.put(4)
        trailer.putLong(1L)
        trailer.putLong(0L)
        trailer.putLong(offsetTableOffset.toLong())
        out.write(trailer.array())

        assertNull(BinaryPlistParser.parse(out.toByteArray()))
    }
}

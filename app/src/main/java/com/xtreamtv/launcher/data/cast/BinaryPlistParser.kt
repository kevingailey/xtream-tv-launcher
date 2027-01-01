package com.xtreamtv.launcher.data.cast

import java.nio.charset.StandardCharsets

/**
 * Pure-Kotlin reader for Apple binary property lists (`bplist00`), used by iOS Safari,
 * Photos, and AVPlayer when sending AirPlay 1 video payloads to `POST /play`.
 */
object BinaryPlistParser {

    private val MAGIC = "bplist00".toByteArray(StandardCharsets.US_ASCII)
    private const val TRAILER_SIZE = 32
    private const val MAX_DEPTH = 16

    fun isBinaryPlist(bytes: ByteArray): Boolean {
        if (bytes.size < MAGIC.size + TRAILER_SIZE) return false
        for (i in MAGIC.indices) {
            if (bytes[i] != MAGIC[i]) return false
        }
        return true
    }

    @Suppress("UNCHECKED_CAST")
    fun parseDict(bytes: ByteArray): Map<String, Any?>? {
        return parse(bytes) as? Map<String, Any?>
    }

    fun parse(bytes: ByteArray): Any? {
        if (!isBinaryPlist(bytes)) return null
        return runCatching {
            val trailerStart = bytes.size - TRAILER_SIZE
            val offsetIntSize = bytes[trailerStart + 6].toInt() and 0xFF
            val objectRefSize = bytes[trailerStart + 7].toInt() and 0xFF
            val numObjects = readUIntBE(bytes, trailerStart + 8, 8).toInt()
            val topObject = readUIntBE(bytes, trailerStart + 16, 8).toInt()
            val offsetTableOffset = readUIntBE(bytes, trailerStart + 24, 8).toInt()

            if (offsetIntSize !in 1..8 || objectRefSize !in 1..8) return null
            if (numObjects <= 0 || numObjects > 100_000) return null
            if (topObject < 0 || topObject >= numObjects) return null
            val tableEnd = offsetTableOffset.toLong() + numObjects.toLong() * offsetIntSize.toLong()
            if (offsetTableOffset < 8 || tableEnd > trailerStart) return null

            val offsets = IntArray(numObjects) { idx ->
                readUIntBE(bytes, offsetTableOffset + idx * offsetIntSize, offsetIntSize).toInt()
            }
            val reader = Reader(bytes, offsets, objectRefSize, offsetTableOffset)
            reader.readObject(topObject, 0)
        }.getOrNull()
    }

    private class Reader(
        private val bytes: ByteArray,
        private val offsets: IntArray,
        private val objectRefSize: Int,
        private val maxDataOffset: Int
    ) {
        fun readObject(objIndex: Int, depth: Int): Any? {
            if (depth > MAX_DEPTH || objIndex < 0 || objIndex >= offsets.size) {
                throw IllegalArgumentException("Invalid plist depth or object index")
            }
            val pos = offsets[objIndex]
            if (pos < 8 || pos >= maxDataOffset) {
                throw IllegalArgumentException("Invalid plist object offset")
            }
            val marker = bytes[pos].toInt() and 0xFF
            val type = (marker ushr 4) and 0x0F
            val info = marker and 0x0F

            return when (type) {
                0x0 -> when (info) {
                    0x0 -> null
                    0x8 -> false
                    0x9 -> true
                    else -> null
                }
                0x1 -> {
                    val byteCount = 1 shl info
                    checkBounds(pos + 1, byteCount)
                    readSignedOrUnsignedIntBE(bytes, pos + 1, byteCount)
                }
                0x2 -> {
                    val byteCount = 1 shl info
                    checkBounds(pos + 1, byteCount)
                    when (byteCount) {
                        4 -> Float.fromBits(readUIntBE(bytes, pos + 1, 4).toInt()).toDouble()
                        8 -> Double.fromBits(readUIntBE(bytes, pos + 1, 8))
                        else -> throw IllegalArgumentException("Unsupported plist real size: $byteCount")
                    }
                }
                0x3 -> {
                    // Date (8-byte float seconds since 2001-01-01)
                    checkBounds(pos + 1, 8)
                    Double.fromBits(readUIntBE(bytes, pos + 1, 8))
                }
                0x4 -> {
                    val (count, dataStart) = readCountAndStart(pos, info)
                    checkBounds(dataStart, count)
                    bytes.copyOfRange(dataStart, dataStart + count)
                }
                0x5 -> {
                    val (count, dataStart) = readCountAndStart(pos, info)
                    checkBounds(dataStart, count)
                    String(bytes, dataStart, count, StandardCharsets.US_ASCII)
                }
                0x6 -> {
                    val (charCount, dataStart) = readCountAndStart(pos, info)
                    val byteCount = charCount * 2
                    checkBounds(dataStart, byteCount)
                    String(bytes, dataStart, byteCount, StandardCharsets.UTF_16BE)
                }
                0xA -> {
                    val (count, dataStart) = readCountAndStart(pos, info)
                    checkBounds(dataStart, count * objectRefSize)
                    val list = ArrayList<Any?>(count)
                    for (i in 0 until count) {
                        val ref = readUIntBE(bytes, dataStart + i * objectRefSize, objectRefSize).toInt()
                        list.add(readObject(ref, depth + 1))
                    }
                    list
                }
                0xD -> {
                    val (count, dataStart) = readCountAndStart(pos, info)
                    val totalRefBytes = count * 2 * objectRefSize
                    checkBounds(dataStart, totalRefBytes)
                    val map = LinkedHashMap<String, Any?>(count)
                    for (i in 0 until count) {
                        val keyRef = readUIntBE(bytes, dataStart + i * objectRefSize, objectRefSize).toInt()
                        val valRef = readUIntBE(bytes, dataStart + (count + i) * objectRefSize, objectRefSize).toInt()
                        val key = readObject(keyRef, depth + 1)?.toString() ?: continue
                        map[key] = readObject(valRef, depth + 1)
                    }
                    map
                }
                else -> null
            }
        }

        private fun readCountAndStart(pos: Int, info: Int): Pair<Int, Int> {
            if (info != 0x0F) {
                return info to (pos + 1)
            }
            checkBounds(pos + 1, 1)
            val intMarker = bytes[pos + 1].toInt() and 0xFF
            if ((intMarker ushr 4) != 0x1) {
                throw IllegalArgumentException("Expected int length marker in bplist")
            }
            val sizeBytes = 1 shl (intMarker and 0x0F)
            checkBounds(pos + 2, sizeBytes)
            val count = readUIntBE(bytes, pos + 2, sizeBytes).toInt()
            if (count < 0) throw IllegalArgumentException("Negative bplist count")
            return count to (pos + 2 + sizeBytes)
        }

        private fun checkBounds(start: Int, length: Int) {
            if (start < 8 || length < 0 || start.toLong() + length.toLong() > maxDataOffset.toLong()) {
                throw IllegalArgumentException("Plist read out of bounds")
            }
        }
    }

    private fun readUIntBE(bytes: ByteArray, offset: Int, length: Int): Long {
        var result = 0L
        for (i in 0 until length) {
            result = (result shl 8) or (bytes[offset + i].toLong() and 0xFFL)
        }
        return result
    }

    private fun readSignedOrUnsignedIntBE(bytes: ByteArray, offset: Int, length: Int): Long {
        return readUIntBE(bytes, offset, length)
    }
}

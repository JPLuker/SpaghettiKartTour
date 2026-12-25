package com.izzy.kart

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Byte-order detection and normalization, and rejection of malformed,
 * mislabeled and wrong-game files. A synthetic "ROM" stands in for the real
 * one: its canonical SHA-1 is passed as the expected hash.
 */
class RomImportTest {
    private fun canonical(name: String = "MARIOKART64", size: Int = 0x2000): ByteArray {
        val rom = ByteArray(size) { (it * 31 + 7).toByte() }
        byteArrayOf(0x80.toByte(), 0x37, 0x12, 0x40).copyInto(rom, 0)
        name.padEnd(20, ' ').toByteArray(Charsets.US_ASCII).copyInto(rom, 0x20)
        return rom
    }

    private fun v64(bytes: ByteArray) = ByteArray(bytes.size) { bytes[it xor 1] }
    private fun n64(bytes: ByteArray) = ByteArray(bytes.size) { bytes[(it and 3.inv()) + 3 - (it and 3)] }

    @Test fun allThreeByteOrdersNormalizeToTheSameBytesAndHash() {
        val rom = canonical()
        val sha = RomImport.sha1(rom)
        for ((bytes, order) in listOf(rom to RomImport.Order.Z64, v64(rom) to RomImport.Order.V64,
            n64(rom) to RomImport.Order.N64)) {
            assertEquals(order, RomImport.detect(bytes))
            val result = RomImport.check(bytes, sha)
            assertTrue("$order accepted", result is RomImport.Result.Ok)
            assertArrayEquals(rom, (result as RomImport.Result.Ok).bytes)
        }
    }

    @Test fun thePickedBytesAreNotChanged() {
        val swapped = v64(canonical())
        val before = swapped.copyOf()
        RomImport.check(swapped, RomImport.sha1(canonical()))
        assertArrayEquals(before, swapped)
    }

    @Test fun malformedFilesAreRejected() {
        val sha = RomImport.sha1(canonical())
        for (bad in listOf(ByteArray(0), ByteArray(100), canonical().copyOf(0x2001), ByteArray(0x2000))) {
            assertTrue(RomImport.check(bad, sha) is RomImport.Result.Rejected)
        }
        assertNull(RomImport.detect(byteArrayOf(0x50, 0x4b, 3, 4))) // a zip renamed .z64
    }

    @Test fun wrongGameAndWrongRevisionSayWhich() {
        val sha = RomImport.sha1(canonical())
        val other = RomImport.check(canonical("SUPER MARIO 64"), sha) as RomImport.Result.Rejected
        assertTrue(other.message, other.message.contains("isn't Mario Kart 64"))
        val europe = canonical().also { it[0x1000] = 0 }       // same name, different bytes
        val revision = RomImport.check(v64(europe), sha) as RomImport.Result.Rejected
        assertTrue(revision.message, revision.message.contains("not the supported release"))
    }
}

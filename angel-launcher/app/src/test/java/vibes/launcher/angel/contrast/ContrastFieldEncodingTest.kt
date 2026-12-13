package vibes.launcher.angel.contrast

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class ContrastFieldEncodingTest {
    private val field = ContrastField(
        columns = 2,
        rows = 1,
        cell = 8.5f,
        darkness = floatArrayOf(0f, 1f),
        kind = byteArrayOf(1, 2),
        lo = floatArrayOf(0.125f, 0.25f),
        hi = floatArrayOf(0.75f, 1f)
    )
    private val savedBytes = byteArrayOf(
        0, 0, 0, 2, 0, 0, 0, 1, 0x41, 0x08, 0, 0,
        0, 0, 0, 0, 1, 0x3e, 0, 0, 0, 0x3f, 0x40, 0, 0,
        0x3f, 0x80.toByte(), 0, 0, 2, 0x3e, 0x80.toByte(), 0, 0, 0x3f, 0x80.toByte(), 0, 0
    )

    @Test
    fun savedFieldsKeepTheirBinaryLayoutAndRoundTrip() {
        val buffer = ByteArrayOutputStream()
        DataOutputStream(buffer).use { it.writeContrastField(field) }
        assertArrayEquals(savedBytes, buffer.toByteArray())

        val decoded = DataInputStream(ByteArrayInputStream(savedBytes)).use { it.readContrastField() }
        assertEquals(field.columns, decoded.columns)
        assertEquals(field.rows, decoded.rows)
        assertEquals(field.cell, decoded.cell, 0f)
        assertArrayEquals(field.darkness, decoded.darkness, 0f)
        assertArrayEquals(field.kind, decoded.kind)
        assertArrayEquals(field.lo, decoded.lo, 0f)
        assertArrayEquals(field.hi, decoded.hi, 0f)
    }

    @Test(expected = EOFException::class)
    fun truncatedFieldCannotBeDecoded() {
        DataInputStream(ByteArrayInputStream(savedBytes.copyOf(savedBytes.size - 1))).use {
            it.readContrastField()
        }
    }
}

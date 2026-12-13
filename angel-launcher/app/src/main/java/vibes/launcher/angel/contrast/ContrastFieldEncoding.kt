package vibes.launcher.angel.contrast

import java.io.DataInputStream
import java.io.DataOutputStream

internal fun DataOutputStream.writeContrastField(field: ContrastField) {
    writeInt(field.columns)
    writeInt(field.rows)
    writeFloat(field.cell)
    for (index in field.darkness.indices) {
        writeFloat(field.darkness[index])
        writeByte(field.kind[index].toInt())
        writeFloat(field.lo[index])
        writeFloat(field.hi[index])
    }
}

internal fun DataInputStream.readContrastField(): ContrastField {
    val columns = readInt()
    val rows = readInt()
    val cell = readFloat()
    val size = columns * rows
    val darkness = FloatArray(size)
    val kind = ByteArray(size)
    val lo = FloatArray(size)
    val hi = FloatArray(size)
    for (index in 0 until size) {
        darkness[index] = readFloat()
        kind[index] = readByte()
        lo[index] = readFloat()
        hi[index] = readFloat()
    }
    return ContrastField(columns, rows, cell, darkness, kind, lo, hi)
}

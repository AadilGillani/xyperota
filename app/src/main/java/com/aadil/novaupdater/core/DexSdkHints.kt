package com.aadil.novaupdater.core

import java.io.ByteArrayInputStream
import java.io.DataInputStream
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.CRC32
import java.util.zip.CheckedInputStream
import java.util.zip.ZipFile
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** One example of a defined class for each matching XyperOTA rule. */
data class DexHint(val label: String, val rule: String, val className: String, val dexName: String)

data class DexScan(
    val found: Int,
    val scanned: Int,
    val classes: Int,
    val matches: List<DexHint>,
) {
    val summary: String
        get() {
            if (found == 0) return "Unknown — no readable top-level DEX files found."
            if (scanned == 0) return "Unknown — the DEX files were unreadable, unsupported or over the scan limits."
            val coverage = "Checked $classes class definitions across $scanned of $found DEX files."
            if (scanned < found) return "Partial scan. $coverage"
            return if (matches.isEmpty()) "$coverage No class names matched the known rules."
            else "$coverage One example per matching rule is shown."
        }
}

/**
 * Reads only class definitions from the picked APK. Never loads its classes or follows
 * strings from code, resources or nested archives. Unsupported layouts stay unknown.
 * Format: https://source.android.com/docs/core/runtime/dex-format
 */
internal object DexSdkHints {
    private val dexName = Regex("""classes(?:[2-9]|[1-9][0-9]+)?\.dex""")
    private const val MAX_FILES = 32
    private const val MAX_ENTRY = 64L * 1024 * 1024
    private const val MAX_TOTAL = 128L * 1024 * 1024

    suspend fun scan(apk: File): DexScan {
        val context = currentCoroutineContext()
        context.ensureActive()
        val matches = linkedMapOf<String, DexHint>()
        var found = 0
        var scanned = 0
        var classes = 0
        var remaining = MAX_TOTAL
        try {
            ZipFile(apk).use { zip ->
                for (entry in zip.entries()) {
                    context.ensureActive()
                    if (!dexName.matches(entry.name)) continue
                    found++
                    if (found > MAX_FILES || entry.name.length > 32 ||
                        entry.size !in 112L..minOf(MAX_ENTRY, remaining)) continue
                    remaining -= entry.size
                    // Commit evidence only after the entire entry passes the read and CRC checks.
                    val local = mutableMapOf<String, DexHint>()
                    try {
                        val crc = CRC32()
                        val count = zip.getInputStream(entry).use { stream ->
                            val data = DataInputStream(CheckedInputStream(stream, crc).buffered(64 * 1024))
                            DexDefinitions(data, entry.size.toInt(), context).visit { name ->
                                for ((prefix, label) in Trackers.SIGNATURES) {
                                    if (name.startsWith(prefix) &&
                                        (name.length == prefix.length || name[prefix.length] == '.') &&
                                        prefix !in local && prefix !in matches) {
                                        local[prefix] = DexHint(label, prefix, name, entry.name)
                                    }
                                }
                            }
                        }
                        if (crc.value != entry.crc) continue
                        matches.putAll(local)
                        classes += count
                        scanned++
                    } catch (_: IOException) {
                        // Keep results from other entries.
                    } catch (_: IllegalArgumentException) {
                        // Invalid offsets or an unsupported DEX format.
                    }
                }
            }
        } catch (_: IOException) {
            return DexScan(0, 0, 0, emptyList())
        }
        context.ensureActive()
        return DexScan(found, scanned, classes, matches.values.sortedBy { it.label })
    }
}

/** Read tables in file order and then visit sorted descriptor offsets in one forward pass. */
private class DexDefinitions(
    private val input: DataInputStream,
    private val size: Int,
    private val context: CoroutineContext,
) {
    private val scratch = ByteArray(64 * 1024)
    private var position = 0

    private fun advance(offset: Int) {
        require(offset in position..size)
        while (position < offset) {
            context.ensureActive()
            val count = minOf(offset - position, scratch.size)
            input.readFully(scratch, 0, count)
            position += count
        }
    }

    private fun table(offset: Int, length: Int): ByteBuffer {
        require(offset % 4 == 0 && length in 0..(size - position))
        require(offset in position..(size - length))
        advance(offset)
        val bytes = ByteArray(length)
        var done = 0
        while (done < length) {
            context.ensureActive()
            val count = minOf(length - done, scratch.size)
            input.readFully(bytes, done, count)
            done += count
        }
        position += length
        return ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
    }

    private fun byte(): Int {
        require(position < size)
        position++
        return input.readUnsignedByte()
    }

    private fun className(): String {
        // DEX prefixes modified UTF-8 with a ULEB128 UTF-16 length. Bound both lengths.
        val first = byte()
        val units = if (first < 128) first else (first and 127) or (byte() shl 7)
        require(units in 3..1024)
        var end = 2
        while (true) {
            val next = byte()
            if (next == 0) break
            require(end < 2 + units * 3)
            scratch[end++] = next.toByte()
        }
        // DataInputStream.readUTF expects a two-byte encoded byte count.
        scratch[0] = ((end - 2) ushr 8).toByte()
        scratch[1] = (end - 2).toByte()
        val descriptor = DataInputStream(ByteArrayInputStream(scratch, 0, end)).readUTF()
        require(descriptor.length == units && descriptor.first() == 'L' && descriptor.last() == ';')
        val name = descriptor.substring(1, units - 1)
        require(name.none { it == '.' || it == ';' || it == '[' || it.isISOControl() })
        require(!name.startsWith('/') && !name.endsWith('/') && "//" !in name)
        return name.replace('/', '.')
    }

    fun visit(accept: (String) -> Unit): Int {
        val header = table(0, 112)
        require(String(header.array(), 0, 4, Charsets.US_ASCII) == "dex\n" && header.get(7).toInt() == 0)
        require(String(header.array(), 4, 3, Charsets.US_ASCII) in setOf("035", "037", "038", "039", "040"))
        require(header.getInt(32) == size && header.getInt(36) == 112 && header.getInt(40) == 0x12345678)
        val stringCount = header.getInt(56)
        val typeCount = header.getInt(64)
        val classCount = header.getInt(96)
        val dataOffset = header.getInt(108)
        require(stringCount in 1..262144 && typeCount in 1..65535 && classCount in 1..typeCount)
        require(dataOffset in 112 until size && header.getInt(104) == size - dataOffset)
        val strings = table(header.getInt(60), stringCount * 4)
        val types = table(header.getInt(68), typeCount * 4)
        val definitions = table(header.getInt(100), classCount * 32)
        require(position <= dataOffset)
        val offsets = IntArray(classCount) { i ->
            val type = definitions.getInt(i * 32)
            require(type in 0 until typeCount)
            val string = types.getInt(type * 4)
            require(string in 0 until stringCount)
            strings.getInt(string * 4).also { require(it in dataOffset until size) }
        }
        offsets.sort()
        for (offset in offsets) {
            context.ensureActive()
            advance(offset)
            accept(className())
        }
        advance(size)
        require(input.read() == -1)
        return classCount
    }
}

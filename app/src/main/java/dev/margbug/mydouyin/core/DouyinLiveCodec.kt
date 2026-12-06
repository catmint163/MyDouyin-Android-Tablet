package dev.margbug.mydouyin.core

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.GZIPInputStream

internal data class DouyinLiveBadge(val kind: Long, val label: String)
internal data class DouyinLiveMessage(
    val id: Long,
    val author: String,
    val text: String,
    val badges: List<DouyinLiveBadge> = emptyList()
)
internal data class DouyinLiveBatch(
    val messages: List<DouyinLiveMessage>,
    val cursor: String,
    val extra: String,
    val interval: Long
)

internal fun decodeDouyinLiveBatch(data: ByteArray): DouyinLiveBatch {
    val response = LiveProto(data)
    val messages = response.bytes(1).mapNotNull {
        // One malformed message must not invalidate the rest of the batch or its cursor.
        runCatching { decodeLiveMessage(it) }.getOrNull()
    }
    return DouyinLiveBatch(messages, response.text(2), response.text(5), response.number(3).coerceIn(800, 10_000))
}

private fun decodeLiveMessage(entry: ByteArray): DouyinLiveMessage? {
    val envelope = LiveProto(entry)
    if (envelope.text(1) != "WebcastChatMessage") return null
    val content = envelope.message(2) ?: return null
    val body = content.text(3).trim()
    if (body.isBlank()) return null
    val id = runCatching { content.message(1)?.number(2) }.getOrNull()
        ?.takeIf { it != 0L } ?: envelope.number(3)
    val user = runCatching { content.message(2) }.getOrNull()
    val badges = runCatching { user?.let(::decodeLiveBadges) }.getOrNull().orEmpty()
    return DouyinLiveMessage(id, user?.text(3).orEmpty(), body, badges)
}

private fun decodeLiveBadges(user: LiveProto): List<DouyinLiveBadge> {
    val public = user.message(78)
    val badges = if (public == null) {
        user.bytes(21).mapNotNull { runCatching { decodeLiveBadge(it) }.getOrNull() }
    } else {
        val byId = public.bytes(1).mapNotNull { raw ->
            runCatching {
                val entry = LiveProto(raw)
                val badge = entry.bytes(2).firstOrNull()?.let(::decodeLiveBadge)
                badge?.let { entry.number(1) to it }
            }.getOrNull()
        }.toMap()
        public.unpackNumbers(2).mapNotNull(byId::get)
    }
    return badges.distinct().take(4)
}

private fun decodeLiveBadge(data: ByteArray): DouyinLiveBadge? {
    val badge = LiveProto(data)
    val content = badge.message(8) ?: return null
    val level = content.number(3)
    val kind = badge.number(6).let { if (it == 51L) 7L else it }
    val label = when {
        kind == 1L && level > 0L -> "荣誉 $level"
        kind == 7L && level > 0L -> "${content.text(1).trim().ifBlank { "粉丝团" }} $level"
        else -> content.text(4).trim()
    }
    if (label.isEmpty() || label.any { it in "\r\n\t\uFFFD" }) return null
    val shortened = if (label.codePointCount(0, label.length) > 16) {
        label.substring(0, label.offsetByCodePoints(0, 15)) + "…"
    } else label
    return DouyinLiveBadge(kind, shortened)
}

internal fun decodePushFrame(data: ByteArray): List<DouyinLiveMessage> {
    val payload = LiveProto(data).bytes(8).firstOrNull() ?: return emptyList()
    val body = if (payload.size >= 2 && payload[0] == 31.toByte() && payload[1] == 139.toByte()) {
        GZIPInputStream(ByteArrayInputStream(payload)).use { input ->
            val output = ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                require(output.size() + count <= 4 * 1024 * 1024)
                output.write(buffer, 0, count)
            }
            output.toByteArray()
        }
    } else payload
    return decodeDouyinLiveBatch(body).messages
}

private class LiveProto(source: ByteArray) {
    private data class Field(val bytes: ByteArray? = null, val number: Long = 0)
    private val fields = mutableMapOf<Long, MutableList<Field>>()

    init {
        val reader = LiveProtoReader(source)
        while (reader.hasNext) {
            val tag = reader.varint()
            val field = tag ushr 3
            require(field != 0L)
            val value = when (tag and 7L) {
                0L -> Field(number = reader.varint())
                1L -> { reader.skip(8); null }
                2L -> Field(bytes = reader.bytes())
                5L -> { reader.skip(4); null }
                else -> error("无效的直播消息")
            }
            if (value != null) fields.getOrPut(field) { mutableListOf() }.add(value)
        }
    }

    fun bytes(field: Long): List<ByteArray> = fields[field].orEmpty().mapNotNull { it.bytes }
    fun text(field: Long): String = bytes(field).firstOrNull()?.decodeToString().orEmpty()
    fun number(field: Long): Long = fields[field]?.firstOrNull()?.number ?: 0L
    fun message(field: Long): LiveProto? = bytes(field).firstOrNull()?.let(::LiveProto)
    fun unpackNumbers(field: Long): List<Long> = buildList {
        for (value in fields[field].orEmpty()) {
            val packed = value.bytes
            if (packed == null) add(value.number) else {
                val reader = LiveProtoReader(packed)
                while (reader.hasNext) add(reader.varint())
            }
        }
    }
}

private class LiveProtoReader(private val source: ByteArray) {
    private var position = 0
    val hasNext: Boolean get() = position < source.size

    fun bytes(): ByteArray {
        val length = varint()
        require(length in 0..(source.size - position).toLong())
        val start = position
        skip(length.toInt())
        return source.copyOfRange(start, position)
    }

    fun skip(bytes: Int) {
        require(bytes <= source.size - position)
        position += bytes
    }

    fun varint(): Long {
        var value = 0L
        for (shift in 0..63 step 7) {
            require(position < source.size)
            val byte = source[position++].toInt() and 255
            require(shift < 63 || byte <= 1)
            value = value or ((byte and 127).toLong() shl shift)
            if (byte < 128) return value
        }
        error("无效的直播消息")
    }
}

package com.maxrave.data.mediaservice

import com.maxrave.domain.data.entities.SongEntity
import com.maxrave.logger.Logger
import java.io.Closeable
import java.io.File
import java.io.RandomAccessFile
import java.net.UnixDomainSocketAddress
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.SocketChannel
import java.nio.charset.StandardCharsets
import java.util.UUID
import kotlin.time.Clock
import kotlin.time.ExperimentalTime

/**
 * Minimal Discord local IPC Rich Presence client (desktop only).
 * Connects to the local Discord client's IPC socket/pipe when available.
 */
internal class LocalDiscordIpcClient private constructor(
    private val connection: IpcConnection,
    private val clientId: String,
) : RichPresenceClient {

    private val lock = Any()
    @Volatile private var connected = false

    override fun isRpcRunning(): Boolean = connected

    override fun closeRPC() {
        synchronized(lock) {
            if (!connected) return
            connected = false
            runCatching { sendFrame(OP_FRAME, """{"cmd":"SET_ACTIVITY","args":{"pid":${pid()}},"nonce":"${nonce()}"}""") }
            runCatching { sendFrame(OP_CLOSE, """{}""") }
            runCatching { connection.close() }
        }
    }

    @OptIn(ExperimentalTime::class)
    override suspend fun updateSong(
        progressMs: Long,
        durationMs: Long,
        speed: Float,
        song: SongEntity,
    ): Result<Unit> = runCatching {
        val now = Clock.System.now().toEpochMilliseconds()
        val safeSpeed = speed.coerceAtLeast(0.01f)
        val startTime = now - (progressMs / safeSpeed).toLong()
        val endTime = now + ((durationMs - progressMs) / safeSpeed).toLong()
        val details = jsonEscape(song.title)
        val state = jsonEscape(song.artistName?.joinToString(", ") ?: "")
        val largeImage = jsonEscape(song.thumbnails ?: APP_ICON)
        val largeText = jsonEscape(song.albumName ?: song.title)
        val smallImage = jsonEscape(APP_ICON)
        val smallText = jsonEscape(song.artistName?.firstOrNull() ?: APP_NAME)
        val buttons = """[{"label":"Listen on SimpMusic","url":"https://simpmusic.org/app/watch?v=${jsonEscape(song.videoId)}"},{"label":"Visit SimpMusic","url":"https://github.com/maxrave-dev/SimpMusic"}]"""
        val activity = buildString {
            append("{")
            append("\"name\":\"${jsonEscape(APP_NAME)}\",")
            append("\"type\":2,")
            append("\"details\":\"$details\",")
            append("\"state\":\"$state\",")
            append("\"timestamps\":{\"start\":$startTime,\"end\":$endTime},")
            append("\"assets\":{")
            append("\"large_image\":\"$largeImage\",")
            append("\"large_text\":\"$largeText\",")
            append("\"small_image\":\"$smallImage\",")
            append("\"small_text\":\"$smallText\"")
            append("},")
            append("\"buttons\":$buttons")
            append("}")
        }
        val payload = """{"cmd":"SET_ACTIVITY","args":{"pid":${pid()},"activity":$activity},"nonce":"${nonce()}"}"""
        try {
            synchronized(lock) {
                if (!connected) throw IllegalStateException("Local Discord IPC not connected")
                sendFrame(OP_FRAME, payload)
                readFrame() // drain response (ok/error)
            }
        } catch (e: Exception) {
            connected = false
            runCatching { connection.close() }
            throw e
        }
    }

    private fun handshake() {
        sendFrame(OP_HANDSHAKE, """{"v":1,"client_id":"$clientId"}""")
        val response = readFrame()
        if (response == null) throw IllegalStateException("No handshake response from Discord IPC")
        if (response.opcode == OP_CLOSE) throw IllegalStateException("Discord IPC closed during handshake: ${response.data}")
        // READY or error payload is fine as long as it's not CLOSE.
        Logger.d(TAG, "Discord local IPC handshake ok")
    }

    private fun sendFrame(opcode: Int, json: String) {
        val bytes = json.toByteArray(StandardCharsets.UTF_8)
        val buffer = ByteBuffer.allocate(8 + bytes.size).order(ByteOrder.LITTLE_ENDIAN)
        buffer.putInt(opcode)
        buffer.putInt(bytes.size)
        buffer.put(bytes)
        buffer.flip()
        connection.write(buffer)
    }

    private fun readFrame(): Frame? {
        val header = connection.readExactly(8) ?: return null
        header.order(ByteOrder.LITTLE_ENDIAN)
        val opcode = header.getInt()
        val length = header.getInt()
        if (length < 0 || length > 1024 * 1024) return Frame(opcode, "")
        val payload = connection.readExactly(length) ?: return Frame(opcode, "")
        val data = StandardCharsets.UTF_8.decode(payload).toString()
        return Frame(opcode, data)
    }

    private data class Frame(val opcode: Int, val data: String)

    private interface IpcConnection : Closeable {
        fun write(buffer: ByteBuffer)
        fun readExactly(n: Int): ByteBuffer?
    }

    private class RandomAccessFileConnection(private val file: RandomAccessFile) : IpcConnection {
        override fun write(buffer: ByteBuffer) {
            val bytes = ByteArray(buffer.remaining())
            buffer.get(bytes)
            file.write(bytes)
        }

        override fun readExactly(n: Int): ByteBuffer? {
            val bytes = ByteArray(n)
            var read = 0
            while (read < n) {
                val r = file.read(bytes, read, n - read)
                if (r < 0) return null
                read += r
            }
            return ByteBuffer.wrap(bytes)
        }

        override fun close() {
            runCatching { file.close() }
        }
    }

    private class SocketChannelConnection(private val channel: SocketChannel) : IpcConnection {
        override fun write(buffer: ByteBuffer) {
            while (buffer.hasRemaining()) {
                channel.write(buffer)
            }
        }

        override fun readExactly(n: Int): ByteBuffer? {
            val buffer = ByteBuffer.allocate(n)
            while (buffer.hasRemaining()) {
                val r = channel.read(buffer)
                if (r < 0) return null
            }
            buffer.flip()
            return buffer
        }

        override fun close() {
            runCatching { channel.close() }
        }
    }

    companion object {
        private const val TAG = "LocalDiscordIpc"
        private const val OP_HANDSHAKE = 0
        private const val OP_FRAME = 1
        private const val OP_CLOSE = 2
        private const val APP_NAME = "SimpMusic"
        private const val APP_ICON =
            "https://fra.cloud.appwrite.io/v1/storage/buckets/683f1f620010ba0fa5b1/files/69007bc8001a28a7cea8/view?project=67ec0369002bd8a96885"

        fun connect(clientId: String): LocalDiscordIpcClient? {
            for (i in 0..9) {
                val conn = tryOpen(i) ?: continue
                try {
                    val client = LocalDiscordIpcClient(conn, clientId)
                    client.handshake()
                    client.connected = true
                    Logger.d(TAG, "Connected to local Discord IPC slot $i")
                    return client
                } catch (e: Exception) {
                    Logger.w(TAG, "Discord IPC slot $i failed: ${e.message}")
                    runCatching { conn.close() }
                }
            }
            return null
        }

        private fun tryOpen(slot: Int): IpcConnection? {
            val os = System.getProperty("os.name", "").lowercase()
            return if (os.contains("win")) {
                tryOpenWindows(slot)
            } else {
                tryOpenUnix(slot)
            }
        }

        private fun tryOpenWindows(slot: Int): IpcConnection? {
            val path = """\\.\pipe\discord-ipc-$slot"""
            return try {
                RandomAccessFile(path, "rw").let { RandomAccessFileConnection(it) }
            } catch (_: Exception) {
                null
            }
        }

        private fun tryOpenUnix(slot: Int): IpcConnection? {
            val bases = listOfNotNull(
                System.getenv("XDG_RUNTIME_DIR"),
                System.getenv("TMPDIR"),
                System.getenv("TMP"),
                System.getenv("TEMP"),
                "/tmp",
            )
            for (base in bases) {
                val path = File(base, "discord-ipc-$slot")
                try {
                    val address = UnixDomainSocketAddress.of(path.toPath())
                    val channel = SocketChannel.open(address)
                    return SocketChannelConnection(channel)
                } catch (_: Exception) {
                    // try next
                }
            }
            return null
        }

        private fun pid(): Long = ProcessHandle.current().pid()

        private fun nonce(): String = UUID.randomUUID().toString()

        private fun jsonEscape(value: String): String = buildString(value.length + 16) {
            for (c in value) {
                when (c) {
                    '\\' -> append("\\\\")
                    '"' -> append("\\\"")
                    '\n' -> append("\\n")
                    '\r' -> append("\\r")
                    '\t' -> append("\\t")
                    else -> if (c.code < 0x20) append("\\u%04x".format(c.code)) else append(c)
                }
            }
        }
    }
}

internal actual fun tryCreateLocalDesktopRichPresenceClient(clientId: String): RichPresenceClient? {
    return try {
        LocalDiscordIpcClient.connect(clientId)
    } catch (e: Exception) {
        Logger.w("LocalDiscordIpc", "Local Discord IPC unavailable: ${e.message}")
        null
    }
}

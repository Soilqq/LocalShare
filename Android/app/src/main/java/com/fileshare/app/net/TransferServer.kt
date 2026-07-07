package com.fileshare.app.net

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import com.fileshare.app.model.TransferHeader
import com.fileshare.app.model.TransferItem
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject
import kotlin.coroutines.coroutineContext
import java.io.BufferedInputStream
import java.io.File
import java.io.InputStream
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

data class IncomingOffer(
    val header: TransferHeader,
    val senderIp: String,
    val respond: (Boolean) -> Unit
)

data class ReceiveProgress(
    val transferId: String,
    val bytesDone: Long,
    val totalBytes: Long,
    val completed: Boolean
)

// Слушает TCP-порт: контрольные соединения (предложение передачи) и дата-соединения (сами байты).
// Каждое дата-соединение — отдельный параллельный поток для максимальной скорости.
class TransferServer(private val context: Context) {

    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private var serverSocket: ServerSocket? = null

    // Ровно один из двух способов записи файлов на диск:
    // treeUri — через Storage Access Framework (Android 10+, обязательно для scoped storage);
    // plainPath — напрямую через java.io.File (Android 8.0-9, проще и быстрее, SAF не нужен).
    private class Ctx(val treeUri: Uri?, val plainPath: String?, val totalBytes: Long) {
        val bytesDone = AtomicLong(0)
    }
    private val active = ConcurrentHashMap<String, Ctx>()

    var onIncomingOffer: ((IncomingOffer) -> Unit)? = null
    var onProgress: ((ReceiveProgress) -> Unit)? = null
    var onError: ((transferId: String, message: String) -> Unit)? = null
    var onNoDestinationConfigured: (() -> Unit)? = null
    var downloadTreeUriProvider: (() -> Uri?)? = null
    var downloadPlainPathProvider: (() -> String?)? = null
    var parallelStreamsProvider: (() -> Int)? = null

    fun start(port: Int) {
        serverSocket = ServerSocket(port)
        scope.launch { acceptLoop() }
    }

    private suspend fun acceptLoop() {
        while (coroutineContext.isActive) {
            val client = try { serverSocket?.accept() ?: break } catch (_: Exception) { break }
            client.tcpNoDelay = true
            client.receiveBufferSize = 1 shl 20
            scope.launch { handleConnection(client) }
        }
    }

    private suspend fun handleConnection(client: Socket) {
        try {
            val input = BufferedInputStream(client.getInputStream())
            val output = client.getOutputStream()
            val firstLine = readLine(input) ?: run { client.close(); return }
            val json = JSONObject(firstLine)

            if (json.has("transferId") && json.has("items")) {
                // Предложение передачи (offer)
                val items = mutableListOf<TransferItem>()
                val arr: JSONArray = json.getJSONArray("items")
                for (i in 0 until arr.length()) {
                    val it = arr.getJSONObject(i)
                    items.add(TransferItem(it.getString("relativePath"), it.getLong("size")))
                }
                val header = TransferHeader(
                    transferId = json.getString("transferId"),
                    senderName = json.optString("senderName", "Device"),
                    items = items,
                    totalSize = json.optLong("totalSize", items.sumOf { it.size })
                )
                val senderIp = client.inetAddress?.hostAddress ?: ""

                var accepted = false
                val done = CompletableDeferred<Boolean>()
                onIncomingOffer?.invoke(IncomingOffer(header, senderIp) { result ->
                    if (!done.isCompleted) done.complete(result)
                })

                accepted = withTimeoutOrNull(30_000) { done.await() } ?: false

                // Prefer the plain filesystem path when we have one (Android 8-9) —
                // it's simpler and avoids SAF overhead; otherwise fall back to the
                // SAF tree URI, which is mandatory on Android 10+.
                val plainPath = downloadPlainPathProvider?.invoke()
                val treeUri = downloadTreeUriProvider?.invoke()
                val hasDestination = plainPath != null || treeUri != null

                // Never tell the sender "yes, go ahead" if we have nowhere to actually
                // save the files — doing so used to leave the sender showing "Done"
                // while the receiver silently dropped every byte with no destination
                // and no error shown anywhere.
                val finalAccept = accepted && hasDestination
                if (accepted && !hasDestination) {
                    onNoDestinationConfigured?.invoke()
                }

                val respJson = JSONObject().apply {
                    put("accept", finalAccept)
                    put("parallel", parallelStreamsProvider?.invoke() ?: 3)
                }
                output.write((respJson.toString() + "\n").toByteArray(Charsets.UTF_8))
                output.flush()

                if (finalAccept) {
                    active[header.transferId] = Ctx(treeUri, plainPath, header.totalSize)
                }

                // держим контрольное соединение открытым до закрытия отправителем
                while (client.isConnected && !client.isClosed) {
                    if (readLine(input) == null) break
                }
                client.close()
            } else if (json.optString("kind") == "data" || json.has("transferId")) {
                val transferId = json.getString("transferId")
                val ctx = active[transferId] ?: run { client.close(); return }
                try {
                    receiveFiles(input, ctx, transferId)
                } catch (e: Exception) {
                    // Surface the failure instead of silently vanishing — otherwise the
                    // receiving side is stuck showing "Receiving..." forever with no
                    // indication anything went wrong.
                    onError?.invoke(transferId, e.message ?: "Unknown error while receiving")
                    active.remove(transferId)
                }
                client.close()
            } else {
                client.close()
            }
        } catch (_: Exception) {
            try { client.close() } catch (_: Exception) {}
        }
    }

    private fun receiveFiles(input: InputStream, ctx: Ctx, transferId: String) {
        if (ctx.plainPath != null) receiveFilesPlain(input, ctx, transferId)
        else receiveFilesSaf(input, ctx, transferId)
    }

    // Android 8.0-9: write straight to the filesystem, no SAF/ContentResolver overhead.
    private fun receiveFilesPlain(input: InputStream, ctx: Ctx, transferId: String) {
        val root = File(ctx.plainPath!!)
        root.mkdirs()
        val buffer = ByteArray(1 shl 20)

        while (true) {
            val headerLine = readLine(input) ?: break
            val fh = JSONObject(headerLine)
            val relPath = fh.getString("path")
            val size = fh.getLong("size")

            val outFile = File(root, relPath.replace('/', File.separatorChar))
            outFile.parentFile?.mkdirs()

            outFile.outputStream().use { os ->
                var remaining = size
                while (remaining > 0) {
                    val toRead = minOf(buffer.size.toLong(), remaining).toInt()
                    val read = input.read(buffer, 0, toRead)
                    if (read <= 0) throw java.io.IOException("Connection interrupted")
                    os.write(buffer, 0, read)
                    remaining -= read
                    val done = ctx.bytesDone.addAndGet(read.toLong())
                    onProgress?.invoke(ReceiveProgress(transferId, done, ctx.totalBytes, false))
                }
            }
        }

        if (ctx.bytesDone.get() >= ctx.totalBytes) {
            onProgress?.invoke(ReceiveProgress(transferId, ctx.bytesDone.get(), ctx.totalBytes, true))
            active.remove(transferId)
        }
    }

    // Android 10+: Storage Access Framework is mandatory for scoped storage.
    private fun receiveFilesSaf(input: InputStream, ctx: Ctx, transferId: String) {
        val root = DocumentFile.fromTreeUri(context, ctx.treeUri!!) ?: return
        val buffer = ByteArray(1 shl 20)

        while (true) {
            val headerLine = readLine(input) ?: break
            val fh = JSONObject(headerLine)
            val relPath = fh.getString("path")
            val size = fh.getLong("size")

            val segments = relPath.split("/").filter { it.isNotEmpty() }
            var dir = root
            for (i in 0 until segments.size - 1) {
                dir = dir.findFile(segments[i]) ?: dir.createDirectory(segments[i]) ?: dir
            }
            val fileName = segments.last()
            val outFile = dir.findFile(fileName) ?: dir.createFile("application/octet-stream", fileName)!!

            context.contentResolver.openOutputStream(outFile.uri, "w").use { os ->
                var remaining = size
                while (remaining > 0) {
                    val toRead = minOf(buffer.size.toLong(), remaining).toInt()
                    val read = input.read(buffer, 0, toRead)
                    if (read <= 0) throw java.io.IOException("Connection interrupted")
                    os?.write(buffer, 0, read)
                    remaining -= read
                    val done = ctx.bytesDone.addAndGet(read.toLong())
                    onProgress?.invoke(ReceiveProgress(transferId, done, ctx.totalBytes, false))
                }
            }
        }

        if (ctx.bytesDone.get() >= ctx.totalBytes) {
            onProgress?.invoke(ReceiveProgress(transferId, ctx.bytesDone.get(), ctx.totalBytes, true))
            active.remove(transferId)
        }
    }

    private fun readLine(input: InputStream): String? {
        val sb = StringBuilder()
        while (true) {
            val b = input.read()
            if (b == -1) return if (sb.isEmpty()) null else sb.toString()
            if (b == '\n'.code) break
            sb.append(b.toChar())
        }
        return sb.toString()
    }

    fun stop() {
        scope.cancel()
        serverSocket?.close()
    }
}


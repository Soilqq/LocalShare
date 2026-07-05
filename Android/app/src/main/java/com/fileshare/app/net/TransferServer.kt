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

    private class Ctx(val destTreeUri: Uri, val totalBytes: Long) {
        val bytesDone = AtomicLong(0)
    }
    private val active = ConcurrentHashMap<String, Ctx>()

    var onIncomingOffer: ((IncomingOffer) -> Unit)? = null
    var onProgress: ((ReceiveProgress) -> Unit)? = null
    var downloadTreeUriProvider: (() -> Uri?)? = null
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

                val respJson = JSONObject().apply {
                    put("accept", accepted)
                    put("parallel", parallelStreamsProvider?.invoke() ?: 3)
                }
                output.write((respJson.toString() + "\n").toByteArray(Charsets.UTF_8))
                output.flush()

                if (accepted) {
                    val treeUri = downloadTreeUriProvider?.invoke()
                    if (treeUri != null) {
                        active[header.transferId] = Ctx(treeUri, header.totalSize)
                    }
                }

                // держим контрольное соединение открытым до закрытия отправителем
                while (client.isConnected && !client.isClosed) {
                    if (readLine(input) == null) break
                }
                client.close()
            } else if (json.optString("kind") == "data" || json.has("transferId")) {
                val transferId = json.getString("transferId")
                val ctx = active[transferId] ?: run { client.close(); return }
                receiveFiles(input, ctx, transferId)
                client.close()
            } else {
                client.close()
            }
        } catch (_: Exception) {
            try { client.close() } catch (_: Exception) {}
        }
    }

    private fun receiveFiles(input: InputStream, ctx: Ctx, transferId: String) {
        val root = DocumentFile.fromTreeUri(context, ctx.destTreeUri) ?: return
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

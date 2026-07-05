package com.fileshare.app.net

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import com.fileshare.app.model.TransferItem
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.net.Socket
import java.util.UUID
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicLong

data class SendState(
    val bytesSent: Long = 0,
    val totalBytes: Long = 0,
    val declined: Boolean = false,
    val completed: Boolean = false,
    val error: String? = null
)

object TransferClient {

    // Строит плоский список файлов из выбранных Uri: одиночные документы и/или дерево папки (SAF)
    fun buildItemList(context: Context, fileUris: List<Uri>, treeUri: Uri?): List<TransferItem> {
        val result = mutableListOf<TransferItem>()

        for (uri in fileUris) {
            val doc = DocumentFile.fromSingleUri(context, uri) ?: continue
            result.add(TransferItem(doc.name ?: "file", doc.length(), uri.toString()))
        }

        if (treeUri != null) {
            val root = DocumentFile.fromTreeUri(context, treeUri) ?: return result
            val rootName = root.name ?: "folder"
            fun walk(dir: DocumentFile, prefix: String) {
                for (child in dir.listFiles()) {
                    if (child.isDirectory) {
                        walk(child, "$prefix/${child.name}")
                    } else {
                        result.add(TransferItem("$prefix/${child.name}", child.length(), child.uri.toString()))
                    }
                }
            }
            walk(root, rootName)
        }
        return result
    }

    suspend fun send(
        context: Context,
        receiverIp: String,
        receiverPort: Int,
        senderName: String,
        items: List<TransferItem>,
        parallel: Int,
        onProgress: (SendState) -> Unit
    ) = withContext(Dispatchers.IO) {
        val totalSize = items.sumOf { it.size }
        val transferId = UUID.randomUUID().toString().replace("-", "")

        val itemsJson = JSONArray()
        items.forEach {
            itemsJson.put(JSONObject().apply {
                put("relativePath", it.relativePath)
                put("size", it.size)
            })
        }
        val offer = JSONObject().apply {
            put("kind", "offer")
            put("transferId", transferId)
            put("senderName", senderName)
            put("items", itemsJson)
            put("totalSize", totalSize)
        }

        val control = Socket(receiverIp, receiverPort)
        control.tcpNoDelay = true
        try {
            control.getOutputStream().write((offer.toString() + "\n").toByteArray(Charsets.UTF_8))
            control.getOutputStream().flush()

            val input = BufferedInputStream(control.getInputStream())
            val respLine = readLine(input) ?: run {
                onProgress(SendState(error = "The recipient did not respond")); return@withContext
            }
            val resp = JSONObject(respLine)
            if (!resp.optBoolean("accept", false)) {
                onProgress(SendState(declined = true))
                return@withContext
            }
            val effectiveParallel = resp.optInt("parallel", parallel).coerceAtLeast(1)

            val queue = ConcurrentLinkedQueue(items)
            val bytesSent = AtomicLong(0)

            coroutineScope {
                val workers = (1..effectiveParallel).map {
                    async {
                        sendWorker(context, receiverIp, receiverPort, transferId, queue, bytesSent, totalSize, onProgress)
                    }
                }
                workers.awaitAll()
            }

            onProgress(SendState(bytesSent = bytesSent.get(), totalBytes = totalSize, completed = true))
        } catch (e: Exception) {
            onProgress(SendState(error = e.message ?: "Unknown error"))
        } finally {
            control.close()
        }
    }

    private fun sendWorker(
        context: Context,
        receiverIp: String,
        receiverPort: Int,
        transferId: String,
        queue: ConcurrentLinkedQueue<TransferItem>,
        bytesSent: AtomicLong,
        totalSize: Long,
        onProgress: (SendState) -> Unit
    ) {
        if (queue.isEmpty()) return
        val socket = Socket(receiverIp, receiverPort)
        socket.tcpNoDelay = true
        socket.sendBufferSize = 1 shl 20
        try {
            val out = socket.getOutputStream()
            val handshake = JSONObject().apply { put("kind", "data"); put("transferId", transferId) }
            out.write((handshake.toString() + "\n").toByteArray(Charsets.UTF_8))

            val buffer = ByteArray(1 shl 20)
            while (true) {
                val item = queue.poll() ?: break
                val fh = JSONObject().apply {
                    put("path", item.relativePath)
                    put("size", item.size)
                }
                out.write((fh.toString() + "\n").toByteArray(Charsets.UTF_8))

                val uri = Uri.parse(item.sourceUriString!!)
                context.contentResolver.openInputStream(uri)?.use { input ->
                    var read: Int
                    while (input.read(buffer).also { read = it } > 0) {
                        out.write(buffer, 0, read)
                        val done = bytesSent.addAndGet(read.toLong())
                        onProgress(SendState(bytesSent = done, totalBytes = totalSize))
                    }
                }
            }
            out.flush()
        } finally {
            socket.close()
        }
    }

    private fun readLine(input: BufferedInputStream): String? {
        val sb = StringBuilder()
        while (true) {
            val b = input.read()
            if (b == -1) return if (sb.isEmpty()) null else sb.toString()
            if (b == '\n'.code) break
            sb.append(b.toChar())
        }
        return sb.toString()
    }
}

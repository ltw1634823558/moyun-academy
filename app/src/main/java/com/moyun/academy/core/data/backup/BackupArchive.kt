package com.moyun.academy.core.data.backup

import com.moyun.academy.core.usecase.BackupUseCase
import com.moyun.academy.core.usecase.BackupUseCase.AnswerSnapshot
import com.moyun.academy.core.usecase.BackupUseCase.Payload
import kotlinx.serialization.encodeToString
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

/** v4 为 gzip 压缩的长度前缀 JSON 帧。首帧包含题库身份和进度，后续每帧最多 500 条作答。 */
internal object BackupArchive {
    const val PAGE = 500
    private const val MAGIC = 0x4D594134 // MYA4
    private const val MAX_FRAME = 16 * 1024 * 1024
    private val json = BackupUseCase.json

    private fun DataOutputStream.frame(text: String) {
        val bytes = text.encodeToByteArray()
        require(bytes.size in 1..MAX_FRAME) { "备份分块过大" }
        writeInt(bytes.size)
        write(bytes)
    }

    private fun DataInputStream.frame(size: Int): String {
        require(size in 1..MAX_FRAME) { "无效的备份分块" }
        return ByteArray(size).also { readFully(it) }.decodeToString(throwOnInvalidSequence = true)
    }

    suspend fun write(
        stream: OutputStream, header: Payload, count: Int,
        next: suspend () -> List<AnswerSnapshot>
    ) {
        require(header.version == 4 && header.answers.isEmpty())
        DataOutputStream(GZIPOutputStream(stream.buffered())).use { out ->
            out.writeInt(MAGIC)
            out.writeInt(count)
            out.frame(json.encodeToString(header))
            var written = 0
            while (written < count) {
                val rows = next()
                check(rows.size in 1..minOf(PAGE, count - written)) { "作答记录数量发生变化" }
                out.frame(json.encodeToString(rows))
                written += rows.size
            }
            out.writeInt(0)
        }
    }

    suspend fun read(
        stream: InputStream,
        header: suspend (Payload, Int) -> Unit,
        page: suspend (List<AnswerSnapshot>) -> Unit
    ) {
        DataInputStream(GZIPInputStream(stream.buffered())).use { input ->
            require(input.readInt() == MAGIC) { "备份格式不受支持" }
            val count = input.readInt()
            require(count >= 0) { "作答数量异常" }
            val meta = json.decodeFromString<Payload>(input.frame(input.readInt()))
            require(meta.version == 4 && meta.answers.isEmpty()) { "备份头无效" }
            header(meta, count)
            var remaining = count
            while (true) {
                val size = input.readInt()
                if (size == 0) break
                val batch = json.decodeFromString<List<AnswerSnapshot>>(input.frame(size))
                require(batch.size in 1..minOf(PAGE, remaining)) { "作答记录数量异常" }
                page(batch)
                remaining -= batch.size
            }
            require(remaining == 0 && input.read() == -1) { "备份内容不完整" }
        }
    }
}

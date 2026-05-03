package ir.namoo.commons.downloader

import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.prepareGet
import io.ktor.http.contentLength
import io.ktor.utils.io.ByteReadChannel
import io.ktor.utils.io.readAvailable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import java.io.File
import kotlin.math.roundToLong

fun HttpClient.downloadFile(file: File, url: String): Flow<DownloadResult> {
    return flow {
        val failure = runCatching {
            prepareGet(url).execute { httpResponse ->
                val channel: ByteReadChannel = httpResponse.body()
                val contentLength = httpResponse.contentLength() ?: -1L

                if (contentLength > 0) emit(DownloadResult.TotalSize(contentLength))

                var downloadedBytes = 0L
                val buffer = ByteArray(1024 * 8) // 8KB buffer

                file.outputStream().use { output ->
                    while (!channel.isClosedForRead) {
                        currentCoroutineContext().ensureActive()
                        val bytes = channel.readAvailable(buffer)
                        if (bytes == -1) break
                        if (bytes == 0) continue

                        output.write(buffer, 0, bytes)
                        downloadedBytes += bytes
                        emit(DownloadResult.DownloadedByte(downloadedBytes))
                        if (contentLength > 0) {
                            val progress = (downloadedBytes * 100f / contentLength).roundToLong()
                            emit(DownloadResult.Progress(progress))
                        }
                    }
                    output.flush()
                }
                emit(DownloadResult.Success)
            }
        }.exceptionOrNull()

        when (failure) {
            null -> Unit
            is TimeoutCancellationException -> emit(DownloadResult.Error("Connection timed out", failure))
            is CancellationException -> throw failure
            else -> emit(DownloadResult.Error("Failed to connect. message => ${failure.message}"))
        }
    }
}

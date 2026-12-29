package dev.njzy.purevideo.core.source.youtube

import android.content.Context
import dev.njzy.purevideo.core.model.*
import dev.njzy.purevideo.core.source.Failure
import kotlinx.coroutines.CancellationException

internal val youtubeVideoId = Regex("[A-Za-z0-9_-]{11}")

internal class YouTube(private val source: SourceInstance) {
    companion object {
        fun isConnected(source: SourceInstance) = SmartTubeAdapter.isConnected(source)
        fun initialize(context: Context, account: SourceInstance?) = SmartTubeAdapter.initialize(context, account)
        suspend fun authorize(showCode: (String, String) -> Unit) = SmartTubeAdapter.authorize(showCode)
        fun forget() = SmartTubeAdapter.forget()
    }

    init {
        if (!isConnected(source)) throw Failure("请先登录 YouTube")
    }

    private val feed by lazy { SmartTubeAdapter.feed(source) }

    fun page(id: String, detail: Entry?, filter: String = ""): Page = request {
        if (detail == null) {
            val page = feed.first(id, filter)
            return@request if (id == "me") page.copy(profileHeader = SmartTubeAdapter.profile(source)) else page
        }
        requireVideo(detail)
        SmartTubeAdapter.detail(source, detail)
    }

    fun play(entry: Entry, queue: List<Entry>, maxHeight: Int = 2160): PlaybackTarget = request {
        requireVideo(entry)
        SmartTubeAdapter.play(source, entry, queue, maxHeight)
    }

    private fun requireVideo(entry: Entry) {
        if (!youtubeVideoId.matches(entry.id)) throw Failure("无效的 YouTube 视频")
    }

    private inline fun <T> request(block: () -> T): T = try {
        block()
    } catch (e: Failure) {
        throw e
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        throw Failure("YouTube 请求失败，请检查网络后重试")
    }
}

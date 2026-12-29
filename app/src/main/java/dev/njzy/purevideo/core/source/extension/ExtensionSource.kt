package dev.njzy.purevideo.core.source.extension

import org.json.JSONObject
import dev.njzy.purevideo.core.model.*
import dev.njzy.purevideo.core.source.Failure
import kotlinx.coroutines.CancellationException

internal val extensionVideoId = Regex("[A-Za-z0-9_-]{1,128}")

internal class ExtensionSource(private val source: SourceInstance) {
    private val client = ExtensionClient(source.root)

    companion object {
        fun isConnected(source: SourceInstance) = source.kind == Kind.EXTENSION &&
            extensionRoot.matches(source.root) && source.secret.isEmpty() &&
            (source.accountScope == "public" || accountId.matches(source.accountScope))

        fun forget(source: SourceInstance) {
            if (source.accountScope == "public" || ExtensionRegistry.resolve(source.root) == null) return
            val client = ExtensionClient(source.root)
            val active = client.call("status").getString("scope")
            // A reinstalled extension may already belong to a different account.
            if (active.isNullOrEmpty() || active == source.accountScope) {
                client.call("forget", source.accountScope)
            }
        }
    }

    init {
        if (!isConnected(source)) throw Failure("请重新连接来源")
    }

    fun page(id: String, detail: Entry?, filter: String = ""): Page = request {
        if (detail == null) browse(id, filter, "") else {
            requireVideo(detail)
            val result = client.call("detail", source.accountScope) { putString("id", detail.id) }
            extensionDetailPage(JSONObject(result.getString("json").orEmpty()), detail)
        }
    }

    private fun browse(id: String, filter: String, cursor: String): Page {
        val selected = if (id == "me" && filter.isBlank()) source.personalRail().firstOrNull()?.id.orEmpty() else filter
        val response = client.call("browse", source.accountScope) {
            putString("id", id)
            putString("filter", selected)
            putString("cursor", cursor)
        }
        val section = if (id == "me") selected else id
        return extensionPage(JSONObject(response.getString("json").orEmpty()), section, cursor) { next ->
            request { browse(id, filter, next) }
        }
    }

    fun play(entry: Entry, queue: List<Entry>, maxHeight: Int = 2160): PlaybackTarget = request {
        requireVideo(entry)
        val result = client.call("formats", source.accountScope) { putString("id", entry.id) }
        val url = result.getString("url")
        if (url != null) {
            if (!source.supports("direct") || !validDirectMedia(url, client.authority)) throw Failure("无效的媒体地址")
            return@request PlaybackTarget(source, entry, url, episodeQueue = queue)
        }
        if (!source.supports("samples")) throw Failure("扩展不支持此播放方式")
        val heights = extensionVideoHeights(result.getIntArray("heights")?.toList().orEmpty())
        extensionTarget(source, entry, queue, heights, maxHeight) { height ->
            extensionMedia(client, entry.id, source.accountScope, height)
        }
    }

    private fun requireVideo(entry: Entry) {
        if (!extensionVideoId.matches(entry.id)) throw Failure("无效的视频标识")
    }

    private inline fun <T> request(block: () -> T): T = try {
        block()
    } catch (e: Failure) {
        throw e
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        throw Failure("扩展请求失败，请检查网络后重试")
    }
}

internal fun validDirectMedia(url: String, authority: String): Boolean =
    validHttps(url) || runCatching {
        val uri = java.net.URI(url)
        uri.scheme == "content" && uri.rawAuthority == authority &&
            uri.rawPath.matches(Regex("/media/[A-Za-z0-9_-]{1,128}")) &&
            uri.rawQuery == null && uri.rawFragment == null
    }.getOrDefault(false)

package dev.njzy.purevideo.core.source.youtube

import com.liskovsoft.mediaserviceinterfaces.ContentService
import com.liskovsoft.mediaserviceinterfaces.data.MediaGroup
import com.liskovsoft.mediaserviceinterfaces.data.MediaItem
import dev.njzy.purevideo.core.model.*
import dev.njzy.purevideo.core.source.Failure
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

private val subscriptionTabs = listOf(NavigationNode("subscriptions", "最新动态"), NavigationNode("channels", "已订阅频道"))

internal fun youtubeProgress(durationMs: Long, startSeconds: Int, percent: Int): Long {
    val start = startSeconds.toLong() * 1000
    if (durationMs <= 0 || percent >= 100 || start >= durationMs) return 0
    if (start > 0) return start
    return if (percent in 1..99) durationMs / 100 * percent else 0
}

internal fun youtubeDetailCover(id: String): String =
    if (youtubeVideoId.matches(id)) "https://i.ytimg.com/vi/$id/maxresdefault.jpg" else ""

private fun MediaItem.video(): Entry? {
    val id = videoId ?: return null
    if (isLive || isUpcoming || !youtubeVideoId.matches(id)) return null
    val duration = durationMs.coerceAtLeast(0)
    return Entry(id, title?.takeIf { it.isNotBlank() } ?: return null, art = "https://i.ytimg.com/vi/$id/hqdefault.jpg", itemType = "Video",
        subtitle = secondTitle?.toString().orEmpty().ifBlank { author.orEmpty() }, authorName = author.orEmpty(),
        duration = duration, progress = youtubeProgress(duration, startTimeSeconds, percentWatched))
}

internal fun youtubeAvatar(url: String?): String = url.orEmpty().takeIf {
    it.startsWith("https://yt3.ggpht.com/") || it.startsWith("https://yt3.googleusercontent.com/")
}.orEmpty()

// TV tabs have a reload key instead of a channel ID. Keep that key out of navigation and Vault.
private fun MediaItem.channel(lookup: MutableMap<String, MediaItem>): Entry? {
    val key = reloadPageKey?.takeIf(String::isNotBlank) ?: channelId?.takeIf(String::isNotBlank) ?: return null
    val id = "channel:" + historyKey("youtube-channel", key)
    lookup[id] = this
    val image = youtubeAvatar(cardImageUrl)
    return Entry(id, title ?: return null, art = image, folder = true, itemType = "Channel",
        subtitle = if (hasNewContent()) "有新视频" else "")
}

internal fun relatedSection(groups: List<MediaGroup>?, currentId: String): Section? {
    val entries = groups.orEmpty().asSequence()
        .flatMap { it.mediaItems.orEmpty() }
        .mapNotNull { it.video() }
        .filterNot { it.id == currentId }
        .distinctBy { it.id }
        .toList()
    return if (entries.isEmpty()) null else Section("推荐", entries)
}

internal fun youtubeFeedPage(id: String, entries: List<Entry>, more: (() -> Page)? = null): Page {
    val title = when (id) {
        "home" -> "推荐"
        "history" -> "历史记录"
        "watchLater" -> "稍后再看"
        "subscriptions" -> "订阅动态"
        "channels" -> "已订阅频道"
        else -> if (id.startsWith("channel:")) "频道视频" else "搜索结果"
    }
    val subscriptions = id == "subscriptions" || id == "channels"
    return Page(
        sections = listOf(Section(title, entries.distinctBy { it.id }, grid = true,
            action = if (id == "history") "play" else "detail")),
        filters = if (subscriptions) subscriptionTabs else emptyList(),
        selectedFilterId = if (subscriptions || id == "history" || id == "watchLater") id else "",
        next = more != null, loadNextPage = more,
    )
}

/** Skip duplicate-only batches without letting one gesture walk the entire feed. */
internal suspend fun nextYouTubeRecommendations(current: Page, reload: () -> Page): Page {
    val displayed = current.sections.firstOrNull()?.entries.orEmpty().mapTo(hashSetOf()) { it.id }
    var next = current.loadNextPage.takeIf { current.next }
    var reloaded = false
    for (attempt in 1..3) {
        currentCoroutineContext().ensureActive()
        val batch = when {
            next != null -> next()
            reloaded -> break
            else -> {
                reloaded = true
                reload()
            }
        }
        next = batch.loadNextPage.takeIf { batch.next }
        val entries = batch.sections.firstOrNull()?.entries.orEmpty().filterNot { it.id in displayed }
        if (entries.isNotEmpty()) return youtubeFeedPage("home", entries, next)
    }
    throw Failure("暂无新推荐")
}

internal fun Page.youtubeQueue(current: Entry): List<Entry> =
    (listOfNotNull(hero) + sections.flatMap { it.entries })
        .filter { !it.folder && youtubeVideoId.matches(it.id) }
        .distinctBy { it.id }
        .takeIf { entries -> entries.any { it.id == current.id } }
        .orEmpty()

internal class YouTubeFeed(private val session: () -> ContentService) {
    @Volatile private var channels: Map<String, MediaItem> = emptyMap()

    fun first(id: String, filter: String): Page {
        val service = session()
        return when {
            id == "home" -> home(null)
            id == "me" -> when (filter) {
                "", "history" -> grid("history", service.history)
                "subscriptions" -> grid(filter, service.subscriptions)
                "channels" -> grid(filter, service.subscribedChannelsByName)
                "watchLater" -> grid(filter, SmartTubeBrowse.watchLater(service))
                else -> throw Failure("未知的 YouTube 个人页面")
            }
            id.startsWith("channel:") -> {
                val item = channels[id] ?: throw Failure("请刷新订阅列表后重新选择频道")
                grid(id, service.getGroup(item))
            }
            id.startsWith("q:") -> {
                val groups = service.getSearch(id.removePrefix("q:")) ?: throw Failure("搜索失败，请重试")
                videos(id, groups)
            }
            else -> throw Failure("未知的 YouTube 页面")
        }
    }

    private fun home(cursor: String?): Page {
        val batch = SmartTubeBrowse.home(cursor) ?: throw Failure("推荐加载失败，请刷新重试")
        val groups = batch.first.orEmpty().filterNotNull()
        val next = batch.second?.takeIf { it.isNotBlank() && it != cursor }
        return videos("home", groups, next)
    }

    private fun videos(id: String, groups: List<MediaGroup>, nextSection: String? = null): Page {
        val entries = groups.flatMap { it.mediaItems.orEmpty() }.mapNotNull { it.video() }
        if (nextSection != null) return youtubeFeedPage(id, entries) {
            session()
            home(nextSection)
        }
        val group = groups.firstOrNull { group ->
            !group.nextPageKey.isNullOrBlank() && group.mediaItems.orEmpty().any { it.videoId != null }
        }
        return youtubeFeedPage(id, entries, group?.let { continuation(id, it) })
    }

    private fun grid(id: String, group: MediaGroup?, previous: String? = null): Page {
        if (group == null) throw Failure("YouTube 列表加载失败，请重试")
        val entries = if (id == "channels") {
            val lookup = if (previous == null) mutableMapOf() else channels.toMutableMap()
            group.mediaItems.orEmpty().mapNotNull { it.channel(lookup) }.also { channels = lookup }
        } else group.mediaItems.orEmpty().mapNotNull { it.video() }
        val next = group.nextPageKey
        return youtubeFeedPage(id, entries, if (next.isNullOrBlank() || next == previous) null else continuation(id, group))
    }

    private fun continuation(id: String, group: MediaGroup): () -> Page = {
        val cursor = group.nextPageKey
        grid(id, session().continueGroup(group), cursor)
    }
}

package dev.njzy.purevideo.core.source.extension

import org.json.JSONObject
import dev.njzy.purevideo.core.model.*
import dev.njzy.purevideo.core.source.Failure
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

private val subscriptionTabs = listOf(NavigationNode("subscriptions", "最新动态"), NavigationNode("channels", "已订阅频道"))

internal fun validHttps(value: String): Boolean = runCatching {
    val uri = java.net.URI(value)
    value.length <= 4096 && uri.scheme == "https" && !uri.host.isNullOrBlank() && uri.userInfo == null
}.getOrDefault(false)

internal fun extensionArtwork(url: String?) = url.orEmpty().takeIf(::validHttps).orEmpty()

private val personalSections = listOf(
    NavigationNode("history", "历史记录"),
    NavigationNode("subscriptions", "订阅"),
    NavigationNode("watchLater", "稍后再看"),
)

internal fun SourceInstance.personalRail() = personalSections.filter { supports(it.id) }

internal fun extensionFeedPage(id: String, entries: List<Entry>, more: (() -> Page)? = null): Page {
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
internal suspend fun nextExtensionRecommendations(current: Page, reload: () -> Page): Page {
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
        if (entries.isNotEmpty()) return extensionFeedPage("home", entries, next)
    }
    throw Failure("暂无新推荐")
}

internal fun Page.extensionQueue(current: Entry): List<Entry> =
    (listOfNotNull(hero) + sections.flatMap { it.entries })
        .filter { !it.folder && extensionVideoId.matches(it.id) }
        .distinctBy { it.id }
        .takeIf { entries -> entries.any { it.id == current.id } }
        .orEmpty()

private fun JSONObject.entries(): List<Entry> {
    val list = getJSONArray("entries")
    return buildList {
        for (i in 0 until list.length()) {
            val row = list.getJSONObject(i)
            val id = row.optString("id")
            val title = row.optString("name").takeIf { it.isNotBlank() } ?: continue
            if (row.optBoolean("folder")) {
                if (!id.startsWith("channel:") || !extensionVideoId.matches(id.removePrefix("channel:"))) continue
                add(Entry(id, title, art = extensionArtwork(row.optString("art")), folder = true,
                    itemType = "Channel", subtitle = row.optString("subtitle")))
            } else if (extensionVideoId.matches(id)) {
                val duration = row.optLong("duration").coerceAtLeast(0L)
                add(Entry(id, title, art = extensionArtwork(row.optString("art")), itemType = "Video",
                    subtitle = row.optString("subtitle"), authorName = row.optString("authorName"),
                    duration = duration, progress = row.optLong("progress").coerceIn(0L, duration)))
            }
        }
    }.distinctBy { it.id }
}

internal fun extensionPage(data: JSONObject, section: String, previous: String, more: (String) -> Page): Page {
    val cursor = data.optString("cursor").takeIf { it.isNotBlank() && it != previous }
    val profile = data.optJSONObject("profile")?.let {
        AccountProfileHeader(isLoggedIn = true, name = it.optString("name"), avatar = extensionArtwork(it.optString("avatar")))
    }
    return extensionFeedPage(section, data.entries(), cursor?.let { { more(it) } }).copy(profileHeader = profile)
}

internal fun extensionDetailPage(data: JSONObject, entry: Entry): Page {
    val meta = data.getJSONObject("hero")
    if (meta.optString("id") != entry.id) throw Failure("视频详情不可用")
    val tags = meta.optJSONArray("tags")
    val hero = entry.copy(
        name = meta.optString("name").ifBlank { entry.name },
        banner = extensionArtwork(meta.optString("banner")).ifBlank { entry.art },
        note = meta.optString("note").trim(),
        authorName = meta.optString("authorName").ifBlank { entry.authorName },
        authorAvatar = extensionArtwork(meta.optString("authorAvatar")),
        duration = meta.optLong("duration").takeIf { it > 0 } ?: entry.duration,
        tags = if (tags == null) emptyList() else List(tags.length()) { tags.getString(it) },
    )
    val related = data.entries().filterNot { it.id == entry.id || it.folder }
    return Page(if (related.isEmpty()) emptyList() else listOf(Section("推荐", related)), hero = hero)
}

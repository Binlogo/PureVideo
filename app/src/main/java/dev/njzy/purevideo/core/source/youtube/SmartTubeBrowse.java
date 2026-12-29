package dev.njzy.purevideo.core.source.youtube;

import com.liskovsoft.mediaserviceinterfaces.ContentService;
import com.liskovsoft.mediaserviceinterfaces.data.MediaGroup;
import com.liskovsoft.mediaserviceinterfaces.data.MediaItem;
import com.liskovsoft.youtubeapi.browse.v2.BrowseApiHelper;
import com.liskovsoft.youtubeapi.browse.v2.BrowseService2Wrapper;
import com.liskovsoft.youtubeapi.service.YouTubeSignInService;
import java.util.List;
import kotlin.Pair;

// ContentService.getHome() drops the section cursor. Use the same JVM entry points
// as YouTubeContentService so a scroll fetches one batch instead of streaming all shelves.
final class SmartTubeBrowse {
    static Pair<List<MediaGroup>, String> home(String cursor) {
        YouTubeSignInService.instance().checkAuth();
        BrowseService2Wrapper browse = BrowseService2Wrapper.INSTANCE;
        return cursor == null ? browse.getHome()
                : browse.continueSectionList(cursor, MediaGroup.TYPE_HOME);
    }

    static MediaGroup watchLater(ContentService service) {
        YouTubeSignInService.instance().checkAuth();
        BrowseService2Wrapper browse = BrowseService2Wrapper.INSTANCE;
        MediaGroup playlists = browse.getMyPlaylists();
        if (playlists != null && playlists.getMediaItems() != null) {
            for (MediaItem item : playlists.getMediaItems()) {
                if (BrowseApiHelper.WATCH_LATER_PLAYLIST.equals(item.getPlaylistId())
                        || BrowseApiHelper.WATCH_LATER_CHANNEL_ID.equals(item.getChannelId())) {
                    MediaGroup group = service.getGroup(item);
                    if (group != null) return group;
                }
            }
        }
        return browse.getChannelAsGrid(BrowseApiHelper.WATCH_LATER_CHANNEL_ID);
    }
}

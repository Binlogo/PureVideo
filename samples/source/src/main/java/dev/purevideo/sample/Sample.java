package dev.purevideo.sample;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.res.AssetFileDescriptor;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import java.io.FileNotFoundException;
import java.io.IOException;

// Intentionally public. Only a generated test chart is accessible, with no account or network.
public final class Sample extends ContentProvider {
    private static final String CLIP = "{\"id\":\"chart\",\"name\":\"测试图卡 · 360p\",\"duration\":10000}";
    private static final Uri URI = Uri.parse("content://dev.purevideo.sample.media/media/chart");

    @Override public boolean onCreate() { return true; }

    @Override public Bundle call(String method, String arg, Bundle extras) {
        Bundle result = new Bundle();
        if ("browse".equals(method)) result.putString("json", "{\"entries\":[" + CLIP + "]}");
        else if (extras == null || !"chart".equals(extras.getString("id"))) result.putString("error", "无效图卡");
        else if ("detail".equals(method)) result.putString("json", "{\"hero\":" + CLIP + ",\"entries\":[]}");
        else if ("formats".equals(method)) result.putString("url", URI.toString());
        else result.putString("error", "不支持此操作");
        return result;
    }

    @Override public AssetFileDescriptor openAssetFile(Uri uri, String mode) throws FileNotFoundException {
        if (!URI.equals(uri) || !"r".equals(mode)) throw new FileNotFoundException();
        try {
            return getContext().getAssets().openFd("chart.mp4");
        } catch (IOException error) {
            throw new FileNotFoundException();
        }
    }

    @Override public String getType(Uri uri) { return URI.equals(uri) ? "video/mp4" : null; }
    @Override public Cursor query(Uri u, String[] p, String s, String[] a, String o) { return null; }
    @Override public Uri insert(Uri u, ContentValues v) { throw new UnsupportedOperationException(); }
    @Override public int update(Uri u, ContentValues v, String s, String[] a) { throw new UnsupportedOperationException(); }
    @Override public int delete(Uri u, String s, String[] a) { throw new UnsupportedOperationException(); }
}

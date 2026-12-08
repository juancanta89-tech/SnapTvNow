package com.snaptvnow.tv;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public final class ExternalPlaybackResolverTest {
    @Test public void resolvesExternalVideoButNotAnOrdinaryWebPage() {
        assertResolves("https://example.invalid/title.es.720p.mp4", null);
        assertResolves("https://example.invalid/title.mkv", null);
        assertResolves("https://example.invalid/title.m3u8", null);
        assertResolves("https://example.invalid/video", "application/octet-stream");
        assertResolves("https://example.invalid/video", "application/mp4");
        assertResolves("https://example.invalid/stream", "application/vnd.apple.mpegurl");
        assertResolves("content://example.invalid/file", "application/octet-stream");
        assertResolves("content://example.invalid/file", null);
        assertTrue("shared video", isListed(new Intent(Intent.ACTION_SEND).setType("video/mp4")));
        assertFalse("ordinary page", isListed(view("https://example.invalid/index.html", null)));
    }

    private static void assertResolves(String url, String mimeType) {
        assertTrue(url + " (" + mimeType + ")", isListed(view(url, mimeType)));
    }

    private static Intent view(String url, String mimeType) {
        return new Intent(Intent.ACTION_VIEW)
                .addCategory(Intent.CATEGORY_BROWSABLE)
                .setDataAndType(Uri.parse(url), mimeType);
    }

    private static boolean isListed(Intent intent) {
        Context context = RuntimeEnvironment.getApplication();
        intent.setPackage(context.getPackageName());
        return context.getPackageManager().queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY)
                .stream().anyMatch(result -> ExternalPlaybackActivity.class.getName().equals(result.activityInfo.name));
    }
}

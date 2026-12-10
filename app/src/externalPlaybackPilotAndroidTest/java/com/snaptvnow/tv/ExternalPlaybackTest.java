package com.snaptvnow.tv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Rect;
import android.net.Uri;
import android.os.SystemClock;
import android.view.accessibility.AccessibilityNodeInfo;

import androidx.core.content.FileProvider;
import androidx.media3.common.C;
import androidx.media3.common.Player;
import androidx.media3.common.MimeTypes;
import androidx.media3.common.Tracks;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.Locale;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

@RunWith(AndroidJUnit4.class)
public final class ExternalPlaybackTest {
    private final Instrumentation instrumentation = InstrumentationRegistry.getInstrumentation();
    private final Context target = instrumentation.getTargetContext();
    private final File fixture = new File(target.getFilesDir(), "updates/pilot-fixture");

    @Before public void copyFixture() throws Exception {
        if (BuildConfig.PLAYER_ACCESS_ORIGIN.startsWith("http://127.0.0.1:")) {
            assertTrue(target.getSharedPreferences("player_access", android.content.Context.MODE_PRIVATE)
                    .edit().clear().commit());
        }
        assertTrue(fixture.isDirectory() || fixture.mkdirs());
        for (String name : instrumentation.getContext().getAssets().list("")) {
            if (!name.matches("pistas\\.mkv|(?:master|multiaudio)\\.m3u8|(?:180|360|audio-en|audio-es)(?:\\.m3u8|_\\d+\\.ts)")) continue;
            try (InputStream in = instrumentation.getContext().getAssets().open(name);
                 FileOutputStream out = new FileOutputStream(new File(fixture, name))) {
                byte[] buffer = new byte[8192];
                for (int count; (count = in.read(buffer)) != -1; ) out.write(buffer, 0, count);
            }
        }
    }

    @Test public void opensMovieBoxSearchInBrowser() {
        Intent launch = new Intent(target, ExternalPlaybackActivity.class).setAction(Intent.ACTION_MAIN);
        try (ActivityScenario<ExternalPlaybackActivity> scenario = ActivityScenario.launch(launch)) {
            java.util.concurrent.atomic.AtomicReference<Intent> opened = new java.util.concurrent.atomic.AtomicReference<>();
            Instrumentation.ActivityMonitor monitor = new Instrumentation.ActivityMonitor() {
                @Override public Instrumentation.ActivityResult onStartActivity(Intent intent) {
                    if (!Intent.ACTION_VIEW.equals(intent.getAction())) return null;
                    opened.set(new Intent(intent));
                    return new Instrumentation.ActivityResult(android.app.Activity.RESULT_CANCELED, null);
                }
            };
            instrumentation.addMonitor(monitor);
            try {
                tap("Buscar en MovieBox");
                scenario.onActivity(activity -> {
                    android.widget.EditText field = (android.widget.EditText) activity.getCurrentFocus();
                    assertEquals("Escribe un título", field.getError().toString());
                });
                assertEquals(0, monitor.getHits());
                String title = "Amélie & Home Alone + \u6620\u753b";
                android.os.Bundle input = new android.os.Bundle();
                input.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, " " + title + " ");
                assertTrue(await("Título de película o serie").performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, input));
                tap("Buscar en MovieBox");
                instrumentation.waitForIdleSync();
                Intent browser = opened.get();
                assertNotNull("The search button opens a web link", browser);
                assertTrue(browser.hasCategory(Intent.CATEGORY_BROWSABLE));
                android.net.Uri uri = browser.getData();
                assertNotNull(uri);
                assertEquals("https", uri.getScheme());
                assertEquals("www.mbp.pub", uri.getHost());
                assertEquals("/index/search", uri.getPath());
                assertEquals(java.util.Collections.singleton("word"), uri.getQueryParameterNames());
                assertEquals(title, uri.getQueryParameter("word"));
            } finally {
                instrumentation.removeMonitor(monitor);
            }
        }
    }

    @Test public void playerStopsAtExpirationAndResumesAfterRenewal() throws Exception {
        org.junit.Assume.assumeTrue(BuildConfig.PLAYER_ACCESS_ORIGIN.startsWith("http://127.0.0.1:"));
        String secret = InstrumentationRegistry.getArguments().getString("playerTestAdmin");
        assertNotNull(secret);
        String account = "/v1/admin/accounts/test-client";
        saveAccess(account, secret, System.currentTimeMillis() + 42_000, false);
        String code = playerAccessRequest(account + "/code", secret, "POST", null).getString("code");
        Intent launch = new Intent(target, ExternalPlaybackActivity.class).setAction(Intent.ACTION_MAIN);
        try (ActivityScenario<ExternalPlaybackActivity> scenario = ActivityScenario.launch(launch)) {
            await("Vincula este equipo para reproducir.");
            scenario.onActivity(activity -> assertTrue(activity.playbackPlayer() == null));
            enterPairingCode(code);
            await("Equipo vinculado. Puedes probar el vencimiento.");
            tap("Probar vencimiento");
            await("Pausar");
            awaitPlaybackAt(scenario, 0, 10_000);
            scenario.onActivity(activity -> activity.playbackPlayer().seekTo(29_000));
            awaitPlaybackAt(scenario, 29_000, 30_500);
            awaitPlaybackAt(scenario, 0, 5_000);

            await("Tu acceso a SNAPTVNOW Player venció.", 45_000);
            scenario.onActivity(activity -> assertTrue("An expired account releases playback",
                    activity.playbackPlayer() == null));
            saveAccess(account, secret, System.currentTimeMillis() + 60_000, false);
            tap("Volver a comprobar");
            awaitPlaybackAt(scenario, 0, 31_000);
            saveAccess(account, secret, System.currentTimeMillis() + 60_000, true);
            await("Tu acceso a SNAPTVNOW Player está suspendido.", 24_000);
            scenario.onActivity(activity -> assertTrue("Suspension releases playback", activity.playbackPlayer() == null));
        }
        try (ActivityScenario<ExternalPlaybackActivity> scenario = open("master.m3u8", "application/vnd.apple.mpegurl")) {
            await("Tu acceso a SNAPTVNOW Player está suspendido.");
            scenario.onActivity(activity -> assertTrue("Suspension blocks Android's Open with entry point",
                    activity.playbackPlayer() == null));
        }
    }

    private void enterPairingCode(String code) {
        tap("Vincular equipo");
        android.os.Bundle input = new android.os.Bundle();
        input.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, code);
        assertTrue(await("Código de vinculación").performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, input));
        tap("Confirmar código");
    }

    private void saveAccess(String account, String secret, long expiresAt, boolean suspended) throws Exception {
        playerAccessRequest(account, secret, "PUT", new org.json.JSONObject()
                .put("expiresAtMs", expiresAt).put("suspended", suspended));
    }

    private org.json.JSONObject playerAccessRequest(String path, String secret, String method, org.json.JSONObject body)
            throws Exception {
        java.net.HttpURLConnection connection = (java.net.HttpURLConnection)
                new java.net.URL(BuildConfig.PLAYER_ACCESS_ORIGIN + path).openConnection();
        connection.setRequestMethod(method);
        connection.setRequestProperty("Authorization", "Bearer " + secret);
        connection.setConnectTimeout(5_000);
        connection.setReadTimeout(5_000);
        try {
            if (body != null) {
                connection.setDoOutput(true);
                connection.setRequestProperty("Content-Type", "application/json");
                try (java.io.OutputStream output = connection.getOutputStream()) {
                    output.write(body.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
                }
            }
            assertEquals("Pilot admin request must succeed", 200, connection.getResponseCode());
            try (InputStream input = connection.getInputStream()) {
                return new org.json.JSONObject(new String(input.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8));
            }
        } finally {
            connection.disconnect();
        }
    }

    @Test public void playsFixtureWithAudioSubtitleAndTransportControls() {
        try (ActivityScenario<ExternalPlaybackActivity> scenario = open("pistas.mkv", "video/x-matroska")) {
            AccessibilityNodeInfo pause = await("Pausar");
            Rect bounds = new Rect();
            pause.getBoundsInScreen(bounds);
            scenario.onActivity(activity -> {
                android.view.WindowInsets insets = activity.getWindow().getDecorView().getRootWindowInsets();
                assertNotNull(insets);
                int bottom = insets.getInsetsIgnoringVisibility(android.view.WindowInsets.Type.systemBars()).bottom;
                int height = activity.getWindowManager().getCurrentWindowMetrics().getBounds().height();
                assertTrue("Controls are above the navigation area", bounds.bottom < height - bottom);
            });
            Rect audio = new Rect();
            Rect quality = new Rect();
            await("Idioma del audio").getBoundsInScreen(audio);
            await("Calidad actual").getBoundsInScreen(quality);
            assertTrue("Transport, audio and quality share one compact row",
                    bounds.centerY() == audio.centerY() && audio.centerY() == quality.centerY());
            assertTrue(pause.performAction(AccessibilityNodeInfo.ACTION_CLICK));
            await("Reproducir");
            tap("Adelantar 10 segundos");
            await("0:10");
            tap("Retroceder 10 segundos");
            await("0:00");
            tap("Idioma del audio");
            tap("español · Mono");
            awaitSpanishTrack(scenario, C.TRACK_TYPE_AUDIO);
            tap("Subtítulos");
            tap("Elegir pista o desactivar");
            tap("español");
            awaitSpanishTrack(scenario, C.TRACK_TYPE_TEXT);
            tap("Más opciones");
            tap("Sincronización");
            tap("Ajustar audio");
            tap("Retrasar");
            await("+100 ms · Retrasado");
            tap("Listo");
            tap("Subtítulos");
            tap("Ajustar sincronización");
            tap("Adelantar");
            await("-100 ms · Adelantado");
            tap("Listo");
            scenario.onActivity(activity -> assertTrue("Pilot controls allow screenshots",
                    (activity.getWindow().getAttributes().flags & android.view.WindowManager.LayoutParams.FLAG_SECURE) == 0));
            Bitmap screen = instrumentation.getUiAutomation().takeScreenshot();
            assertNotNull("Android captured the player", screen);
            screen.recycle();
        }
    }

    @Test public void changesActualHlsVariant() {
        try (ActivityScenario<ExternalPlaybackActivity> scenario = open("master.m3u8", "application/vnd.apple.mpegurl")) {
            tap("Pausar");
            tap("Calidad actual");
            await("Calidad de imagen");
            await("Automático");
            scenario.onActivity(activity -> assertTrue("Default quality is adaptive",
                    activity.playbackPlayer().getTrackSelectionParameters().overrides.isEmpty()));
            await("360p");
            tap("360p");
            await("Reproducir");
            tap("Reproducir");
            awaitVideoHeight(scenario, 360);
            scenario.onActivity(activity -> activity.playbackPlayer().seekTo(20_000));
            awaitPlaybackAt(scenario, 20_000, 22_500);
            tap("Calidad actual");
            long[] switchPosition = {0};
            scenario.onActivity(activity -> {
                Player playing = activity.playbackPlayer();
                assertTrue("The user was playing this video", playing.getPlayWhenReady());
                switchPosition[0] = playing.getCurrentPosition();
                assertTrue("Switch near the end of the fixture", switchPosition[0] >= 19_000);
            });
            tap("180p");
            awaitVideoHeight(scenario, 180);
            await("Pausar");
            scenario.onActivity(activity -> {
                Player resumed = activity.playbackPlayer();
                long resumedPosition = resumed.getCurrentPosition();
                assertTrue("Playback remained active after changing quality", resumed.getPlayWhenReady());
                assertTrue("Resume near the position at which quality was changed: " + resumedPosition,
                        resumedPosition >= switchPosition[0] - 1_000 && resumedPosition <= switchPosition[0] + 5_000);
                android.util.Log.i("PlaybackPilot", "Quality switch at " + switchPosition[0]
                        + "ms resumed at " + resumedPosition + "ms");
            });
            awaitPlaybackAt(scenario, switchPosition[0] - 1_000, switchPosition[0] + 5_000);
        }
    }

    @Test public void controlsNetworkPlaybackAfterAndroidHandoff() throws Exception {
        org.junit.Assume.assumeTrue(BuildConfig.PLAYER_ACCESS_ORIGIN.startsWith("http://127.0.0.1:"));
        String secret = InstrumentationRegistry.getArguments().getString("playerTestAdmin");
        assertNotNull(secret);
        String account = "/v1/admin/accounts/test-network-hls";
        saveAccess(account, secret, System.currentTimeMillis() + 120_000, false);
        String code = playerAccessRequest(account + "/code", secret, "POST", null).getString("code");
        Intent handoff = new Intent(target, ExternalPlaybackActivity.class).setAction(Intent.ACTION_VIEW)
                .setDataAndType(Uri.parse("http://127.0.0.1:8766/master.m3u8"), MimeTypes.APPLICATION_M3U8);
        try (ActivityScenario<ExternalPlaybackActivity> scenario = ActivityScenario.launch(handoff)) {
            tap("Reproducir");
            await("Vincula este equipo para reproducir.");
            scenario.onActivity(activity -> assertTrue(activity.playbackPlayer() == null));
            enterPairingCode(code);
            await("Pausar");
            awaitPlaybackAt(scenario, 0, 8_000);
            tap("Calidad actual");
            await("Automático");
            await("360p");
            scenario.onActivity(activity -> assertTrue("Network HLS starts in adaptive mode",
                    activity.playbackPlayer().getTrackSelectionParameters().overrides.isEmpty()));
            tap("360p");
            awaitVideoHeight(scenario, 360);
            scenario.onActivity(activity -> activity.playbackPlayer().seekTo(6_000));
            awaitPlaybackAt(scenario, 6_000, 9_000);
            tap("Calidad actual");
            tap("180p");
            awaitVideoHeight(scenario, 180);
            awaitPlaybackAt(scenario, 5_500, 14_000);

            scenario.onActivity(activity -> activity.playbackPlayer().seekTo(2_000));
            awaitPlaybackAt(scenario, 2_000, 4_000);
            saveAccess(account, secret, System.currentTimeMillis() + 120_000, true);
            await("Tu acceso a SNAPTVNOW Player está suspendido.", 24_000);
            scenario.onActivity(activity -> assertTrue("Suspension releases the network video",
                    activity.playbackPlayer() == null));
            saveAccess(account, secret, System.currentTimeMillis() + 120_000, false);
            tap("Volver a comprobar");
            awaitPlaybackAt(scenario, 2_000, 28_000);
        }
    }

    @Test public void switchesSeparateVideoFilesAndKeepsPlayingAtTheSamePoint() throws Exception {
        Intent launch = new Intent(target, ExternalPlaybackActivity.class).setAction(Intent.ACTION_MAIN);
        try (ActivityScenario<ExternalPlaybackActivity> scenario = ActivityScenario.launch(launch)) {
            if (BuildConfig.PLAYER_ACCESS_ORIGIN.startsWith("http://127.0.0.1:")) {
                String secret = InstrumentationRegistry.getArguments().getString("playerTestAdmin");
                String account = "/v1/admin/accounts/test-quality";
                saveAccess(account, secret, System.currentTimeMillis() + 120_000, false);
                String code = playerAccessRequest(account + "/code", secret, "POST", null).getString("code");
                tap("Probar vencimiento");
                await("Vincula este equipo para reproducir.");
                scenario.onActivity(activity -> assertTrue("The built-in sample requires access",
                        activity.playbackPlayer() == null));
                enterPairingCode(code);
            } else {
                tap("Probar cambio de calidad");
            }
            awaitVideoHeight(scenario, 360);
            scenario.onActivity(activity -> activity.playbackPlayer().seekTo(20_000));
            awaitPlaybackAt(scenario, 20_000, 22_000);

            tap("Calidad actual 360p");
            await("Video de prueba");
            tap("720p");
            awaitVideoHeight(scenario, 720);
            awaitPlaybackAt(scenario, 19_000, 24_000);
            System.out.println("Switched from a separate 360p MP4 to a separate 720p MP4 at 00:20");

            tap("Calidad actual 720p");
            tap("360p");
            awaitVideoHeight(scenario, 360);
            awaitPlaybackAt(scenario, 19_000, 27_000);
            System.out.println("Returned to the original 360p MP4 with playback still active");
        }
    }

    @Test public void playsFullLicensedFilmFromItsCardInOneTap() throws Exception {
        org.junit.Assume.assumeTrue(BuildConfig.PLAYER_ACCESS_ORIGIN.startsWith("http://127.0.0.1:"));
        String secret = InstrumentationRegistry.getArguments().getString("playerTestAdmin");
        assertNotNull(secret);
        String account = "/v1/admin/accounts/test-one-touch-film";
        saveAccess(account, secret, System.currentTimeMillis() + 180_000, false);
        String code = playerAccessRequest(account + "/code", secret, "POST", null).getString("code");
        Intent launch = new Intent(target, ExternalPlaybackActivity.class).setAction(Intent.ACTION_MAIN);
        try (ActivityScenario<ExternalPlaybackActivity> scenario = ActivityScenario.launch(launch)) {
            enterPairingCode(code);
            await("Equipo vinculado. Puedes probar el vencimiento.");
            java.util.concurrent.atomic.AtomicBoolean externalActivity = new java.util.concurrent.atomic.AtomicBoolean();
            Instrumentation.ActivityMonitor monitor = new Instrumentation.ActivityMonitor() {
                @Override public Instrumentation.ActivityResult onStartActivity(Intent intent) {
                    externalActivity.set(true);
                    return new Instrumentation.ActivityResult(android.app.Activity.RESULT_CANCELED, null);
                }
            };
            instrumentation.addMonitor(monitor);
            try {
                // The linked device starts with no preferred Android player. One tap starts playback.
                tap("Reproducir Big Buck Bunny\nBlender Foundation · CC BY 3.0");
                awaitPlaybackAt(scenario, 400, 60_000, 40_000);
                scenario.onActivity(activity -> {
                    Player playing = activity.playbackPlayer();
                    assertTrue("The card launches the full film", playing.getDuration() >= 540_000);
                    assertTrue("The video surface is decoding video", playing.getVideoSize().height > 0);
                    assertTrue("Adaptive selection is the default",
                            playing.getTrackSelectionParameters().overrides.isEmpty());
                });
                tap("Calidad actual");
                await("Automático");
                tap("480p");
                awaitVideoHeight(scenario, 480);
                final long[] checkpoint = {0};
                scenario.onActivity(activity -> {
                    Player playing = activity.playbackPlayer();
                    assertTrue("The quality change keeps the film playing", playing.getPlayWhenReady());
                    checkpoint[0] = playing.getCurrentPosition();
                });

                saveAccess(account, secret, System.currentTimeMillis() + 120_000, true);
                await("Tu acceso a SNAPTVNOW Player está suspendido.", 25_000);
                scenario.onActivity(activity -> assertTrue("Suspension stops the film",
                        activity.playbackPlayer() == null));
                saveAccess(account, secret, System.currentTimeMillis() + 120_000, false);
                tap("Volver a comprobar");
                awaitPlaybackAt(scenario, checkpoint[0] - 500, checkpoint[0] + 35_000, 25_000);
                assertTrue("The card never starts a browser or Android activity chooser", !externalActivity.get());
                System.out.println("Full Big Buck Bunny HLS played in one tap, switched to 480p, stopped on suspension and resumed after reactivation.");
            } finally {
                instrumentation.removeMonitor(monitor);
            }
        }
    }

    @Test public void changesSubtitlesIndependentlyOfAudioAndQuality() throws Exception {
        org.json.JSONObject available = new org.json.JSONObject()
                .put("ja", 1).put("es", 5).put("en", 10).put("ea", 2).put("fr", 0)
                .put("pt-BR", 2).put("pt-br", 3).put("zh-TW", 4);
        java.util.List<OnlineSubtitleCatalog.Language> languages = OnlineSubtitleCatalog.readLanguages(available);
        assertTrue("Language menu uses actual positive counts and shows Spanish and English first",
                languages.size() == 6 && languages.get(0).code().equals("es") && languages.get(1).code().equals("ea")
                        && languages.get(2).code().equals("en"));
        assertTrue("Languages outside of Spanish and English remain available",
                languages.stream().anyMatch(language -> language.code().equals("ja"))
                        && languages.stream().anyMatch(language -> language.code().equals("pt-br"))
                        && languages.stream().anyMatch(language -> language.code().equals("zh-tw")));
        String catalog = "{\"id\":1,\"result\":{\"structuredContent\":{\"results\":["
                + "{\"file_id\":4508179,\"language\":\"es\",\"release\":\"1080p.BluRay\"},"
                + "{\"file_id\":4508179,\"language\":\"es\"},"
                + "{\"file_id\":22,\"language\":\"ea\",\"release\":\"WEB\"},"
                + "{\"file_id\":23,\"language\":\"en\",\"release\":\"BluRay\",\"hearing_impaired\":true},"
                + "{\"file_id\":24,\"language\":\"ja\",\"release\":\"BluRay\"},"
                + "{\"language\":\"es\"}]}}}";
        org.json.JSONObject response = OnlineSubtitleCatalog.readReply(catalog, "application/json");
        java.util.List<OnlineSubtitleCatalog.Track> rows = OnlineSubtitleCatalog.readTracks(response);
        assertTrue("Use distinct provider file IDs and identify Latin American Spanish",
                rows.size() == 4 && rows.get(0).fileId() == 4508179 && rows.get(1).language().equals("es-419")
                        && rows.get(2).language().equals("en") && rows.get(3).language().equals("ja"));
        String authorization = "{\"id\":1,\"result\":{\"isError\":true,\"content\":["
                + "{\"type\":\"text\",\"text\":\"Access denied (403): The API key is invalid or not allowed to use this service\"}]}}";
        try {
            OnlineSubtitleCatalog.readReply(authorization, "application/json");
            throw new AssertionError("HTTP success must not hide a download authorization error");
        } catch (OnlineSubtitleCatalog.DownloadAuthorizationRequired expected) {
            // The download can be retried after authorization.
        }
        org.json.JSONObject hosted = new org.json.JSONObject().put("format", "srt")
                .put("content", "1\n00:00:00,000 --> 00:00:29,000\nExternal English captions\n");
        OnlineSubtitleCatalog.FileTrack english = OnlineSubtitleCatalog.cacheTrack(hosted, rows.get(2), target.getCacheDir());
        hosted.put("content", "1\n00:00:00,000 --> 00:00:29,000\n日本語字幕\n");
        OnlineSubtitleCatalog.FileTrack japanese = OnlineSubtitleCatalog.cacheTrack(hosted, rows.get(3), target.getCacheDir());
        assertTrue("Cache uses the SubRip MIME type", MimeTypes.APPLICATION_SUBRIP.equals(english.mime()));
        try (ActivityScenario<ExternalPlaybackActivity> scenario = open("multiaudio.m3u8", "application/vnd.apple.mpegurl")) {
            await("Pausar");
            tap("Subtítulos");
            tap("Elegir pista o desactivar");
            await("El video recibido no trae pistas.");
            tap("Cerrar");
            tap("Subtítulos");
            tap("Buscar en OpenSubtitles");
            await("Buscar en OpenSubtitles");
            tap("Cancelar");
            tap("Idioma del audio");
            tap("español");
            awaitSpanishTrack(scenario, C.TRACK_TYPE_AUDIO);
            scenario.onActivity(activity -> activity.playbackPlayer().seekTo(8_000));
            awaitPlaybackAt(scenario, 8_000, 10_000);
            scenario.onActivity(activity -> activity.installSubtitle(english.uri(),
                    english.mime(), english.language(), english.label()));
            awaitPlaybackAt(scenario, 7_000, 14_000);
            awaitCaption(scenario, "External English captions");
            awaitSpanishTrack(scenario, C.TRACK_TYPE_AUDIO);

            tap("Calidad actual");
            tap("180p");
            awaitVideoHeight(scenario, 180);
            awaitPlaybackAt(scenario, 7_000, 24_000);
            awaitCaption(scenario, "External English captions");
            awaitSpanishTrack(scenario, C.TRACK_TYPE_AUDIO);

            scenario.onActivity(activity -> activity.installSubtitle(japanese.uri(),
                    japanese.mime(), japanese.language(), japanese.label()));
            awaitCaption(scenario, "日本語字幕");
            awaitSpanishTrack(scenario, C.TRACK_TYPE_AUDIO);
            awaitVideoHeight(scenario, 180);

            tap("Calidad actual");
            tap("Automático");
            awaitPlaybackAt(scenario, 7_000, 28_000);
            awaitCaption(scenario, "日本語字幕");
            awaitSpanishTrack(scenario, C.TRACK_TYPE_AUDIO);
        }
    }

    private void awaitCaption(ActivityScenario<ExternalPlaybackActivity> scenario, String expected) {
        long deadline = SystemClock.uptimeMillis() + 5_000;
        boolean[] visible = {false};
        while (!visible[0] && SystemClock.uptimeMillis() < deadline) {
            scenario.onActivity(activity -> {
                for (androidx.media3.common.text.Cue cue : activity.playbackPlayer().getCurrentCues().cues) {
                    if (cue.text != null && expected.contentEquals(cue.text)) visible[0] = true;
                }
            });
            if (!visible[0]) SystemClock.sleep(100);
        }
        assertTrue("The imported caption is rendered", visible[0]);
    }

    private ActivityScenario<ExternalPlaybackActivity> open(String file, String type) {
        Intent intent = new Intent(target, ExternalPlaybackActivity.class).setAction(Intent.ACTION_VIEW)
                .setDataAndType(FileProvider.getUriForFile(target, target.getPackageName() + ".updates",
                        new File(fixture, file)), type).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        return ActivityScenario.launch(intent);
    }

    private void awaitPlaybackAt(ActivityScenario<ExternalPlaybackActivity> scenario, long start, long end) {
        awaitPlaybackAt(scenario, start, end, 9_000);
    }

    private void awaitPlaybackAt(ActivityScenario<ExternalPlaybackActivity> scenario, long start, long end,
                                 long timeout) {
        long deadline = SystemClock.uptimeMillis() + timeout;
        long[] position = {0};
        boolean[] playing = {false};
        while (SystemClock.uptimeMillis() < deadline) {
            scenario.onActivity(activity -> {
                Player player = activity.playbackPlayer();
                if (player == null) return;
                position[0] = player.getCurrentPosition();
                playing[0] = player.isPlaying();
            });
            if (playing[0] && position[0] >= start && position[0] <= end) return;
            SystemClock.sleep(100);
        }
        throw new AssertionError("Expected active playback between " + start + " and " + end
                + "ms, position=" + position[0] + ", playing=" + playing[0]);
    }

    private void awaitVideoHeight(ActivityScenario<ExternalPlaybackActivity> scenario, int expected) {
        long deadline = SystemClock.uptimeMillis() + 12_000;
        int[] rendered = {0};
        int[] chosen = {0};
        long[] position = {0};
        String[] manifest = {""};
        while (SystemClock.uptimeMillis() < deadline) {
            scenario.onActivity(activity -> {
                Player player = activity.playbackPlayer();
                if (player == null) return;
                rendered[0] = player.getVideoSize().height;
                position[0] = player.getCurrentPosition();
                if (player.getCurrentManifest() instanceof androidx.media3.exoplayer.hls.HlsManifest hls) {
                    manifest[0] = " variants=" + hls.multivariantPlaylist.variants.size()
                            + ":" + hls.multivariantPlaylist.variants.get(0).format.height;
                }
                for (Tracks.Group group : player.getCurrentTracks().getGroups()) {
                    if (group.getType() != C.TRACK_TYPE_VIDEO) continue;
                    for (int index = 0; index < group.length; index++) {
                        if (group.isTrackSelected(index)) chosen[0] = group.getTrackFormat(index).height;
                    }
                }
            });
            if (rendered[0] == expected && chosen[0] == expected) return;
            SystemClock.sleep(100);
        }
        throw new AssertionError("Expected " + expected + "p; selected " + chosen[0] + "p, rendered " + rendered[0] + "p, at " + position[0] + manifest[0]);
    }

    private void awaitSpanishTrack(ActivityScenario<ExternalPlaybackActivity> scenario, int type) {
        long deadline = SystemClock.uptimeMillis() + 10_000;
        boolean[] selected = {false};
        while (SystemClock.uptimeMillis() < deadline && !selected[0]) {
            scenario.onActivity(activity -> {
                Player player = activity.playbackPlayer();
                for (Tracks.Group group : player.getCurrentTracks().getGroups()) {
                    if (group.getType() != type) continue;
                    for (int index = 0; index < group.length; index++) {
                        String tag = group.getTrackFormat(index).language;
                        if (group.isTrackSelected(index) && tag != null
                                && (tag.equals("spa") || tag.equals("es") || tag.startsWith("es-"))) selected[0] = true;
                    }
                }
            });
            if (!selected[0]) SystemClock.sleep(100);
        }
        assertTrue("Spanish track must reach the player (type " + type + ")", selected[0]);
    }

    private void tap(String text) {
        AccessibilityNodeInfo node = await(text);
        AccessibilityNodeInfo match = node;
        while (!node.isClickable() && node.getParent() != null) node = node.getParent();
        if (node.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return;
        Rect bounds = new Rect();
        match.getBoundsInScreen(bounds);
        assertTrue("Control is off screen: " + text, !bounds.isEmpty());
        long now = SystemClock.uptimeMillis();
        android.view.MotionEvent down = android.view.MotionEvent.obtain(now, now,
                android.view.MotionEvent.ACTION_DOWN, bounds.centerX(), bounds.centerY(), 0);
        android.view.MotionEvent up = android.view.MotionEvent.obtain(now, now + 60,
                android.view.MotionEvent.ACTION_UP, bounds.centerX(), bounds.centerY(), 0);
        try {
            assertTrue(instrumentation.getUiAutomation().injectInputEvent(down, true));
            assertTrue(instrumentation.getUiAutomation().injectInputEvent(up, true));
        } finally {
            down.recycle();
            up.recycle();
        }
    }

    private AccessibilityNodeInfo await(String text) {
        return await(text, 12_000);
    }

    private AccessibilityNodeInfo await(String text, long timeout) {
        long deadline = SystemClock.uptimeMillis() + timeout;
        while (SystemClock.uptimeMillis() < deadline) {
            AccessibilityNodeInfo found = find(instrumentation.getUiAutomation().getRootInActiveWindow(), text);
            if (found != null) return found;
            SystemClock.sleep(110);
        }
        java.util.List<String> visible = new java.util.ArrayList<>();
        collectVisibleLabels(instrumentation.getUiAutomation().getRootInActiveWindow(), visible);
        throw new AssertionError("Missing visible control: " + text + "; visible labels: " + visible);
    }

    private void collectVisibleLabels(AccessibilityNodeInfo node, java.util.List<String> labels) {
        if (node == null || labels.size() >= 35) return;
        if (node.isVisibleToUser()) {
            CharSequence label = node.getContentDescription() == null ? node.getText() : node.getContentDescription();
            if (label != null && label.length() > 0) labels.add(label.toString());
        }
        for (int i = 0; i < node.getChildCount(); i++) collectVisibleLabels(node.getChild(i), labels);
    }

    private AccessibilityNodeInfo find(AccessibilityNodeInfo node, String label) {
        if (node == null) return null;
        String name = label.toLowerCase(Locale.ROOT);
        if (node.isVisibleToUser() && (matches(node.getContentDescription(), name) || matches(node.getText(), name))) return node;
        for (int index = 0; index < node.getChildCount(); index++) {
            AccessibilityNodeInfo result = find(node.getChild(index), label);
            if (result != null) return result;
        }
        return null;
    }

    private boolean matches(CharSequence value, String name) {
        if (value == null) return false;
        String text = value.toString().toLowerCase(Locale.ROOT);
        return text.equals(name) || text.startsWith(name + " ");
    }
}

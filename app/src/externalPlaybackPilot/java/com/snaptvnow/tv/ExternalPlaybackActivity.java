package com.snaptvnow.tv;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.PictureInPictureParams;
import android.content.res.Configuration;
import android.content.ClipData;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowCompat;
import androidx.media3.common.C;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MimeTypes;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.common.StreamKey;
import androidx.media3.common.TrackSelectionOverride;
import androidx.media3.common.TrackSelectionParameters;
import androidx.media3.common.Tracks;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.hls.HlsManifest;
import androidx.media3.exoplayer.hls.playlist.HlsMultivariantPlaylist;
import androidx.media3.ui.AspectRatioFrameLayout;
import androidx.media3.ui.CaptionStyleCompat;
import androidx.media3.ui.PlayerView;
import androidx.media3.ui.SubtitleView;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

@UnstableApi
public final class ExternalPlaybackActivity extends Activity {
    private static final String APPROVED = "approved";
    private static final int PICK_SUBTITLES = 230;
    private static final int DELAY_STEP = 100;
    private static final int MAX_DELAY = 1500;
    private static final float[] CAPTION_SIZES = {.046f, .061f, .079f};
    private static final int[] CAPTION_COLORS = {Color.WHITE, 0xFFFFE46A, 0xFF63EFDA};
    private static final float[] CAPTION_POSITIONS = {.06f, .15f, .24f};

    private ExoPlayer player;
    private HlsMultivariantPlaylist originalPlaylist;
    private PlayerView playerView;
    private ExternalPlaybackControls controls;
    private ExternalPlaybackTiming timing;
    private TrackSelectionParameters selectedTracks;
    private Uri subtitleFile;
    private String subtitleMime;
    private boolean resumePlaying = true;
    private boolean enableImportedSubtitle;
    private float speed = 1f;
    private int audioDelay;
    private int captionDelay;
    private int captionSize = 1;
    private int captionColor;
    private int captionPosition;
    private int navigationBottom;
    private boolean captionBackground = true;
    private int screenFit = AspectRatioFrameLayout.RESIZE_MODE_FIT;
    private LinearLayout notice;
    private TextView status;
    private Button playButton;
    private Uri source;
    private boolean approved;
    private long position;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        final Intent request = getIntent();
        try {
            source = videoUri(request);
        } catch (RuntimeException malformedIntent) {
            source = null;
        }
        approved = source != null && ("content".equals(source.getScheme())
                || (state != null && state.getBoolean(APPROVED)));
        if (state != null) {
            position = state.getLong("position");
            speed = state.getFloat("speed", 1f);
            resumePlaying = state.getBoolean("playing", true);
            audioDelay = state.getInt("audioDelay");
            captionDelay = state.getInt("captionDelay");
            captionSize = state.getInt("captionSize", 1);
            captionColor = state.getInt("captionColor");
            captionPosition = state.getInt("captionPosition");
            captionBackground = state.getBoolean("captionBackground", true);
            screenFit = state.getInt("screenFit", AspectRatioFrameLayout.RESIZE_MODE_FIT);
            String uri = state.getString("subtitleUri");
            subtitleFile = uri == null ? null : Uri.parse(uri);
            subtitleMime = state.getString("subtitleMime");
            enableImportedSubtitle = state.getBoolean("enableImportedSubtitle");
            Bundle tracks = state.getBundle("tracks");
            if (tracks != null) selectedTracks = TrackSelectionParameters.fromBundle(tracks);
        }

        FrameLayout stage = new FrameLayout(this);
        stage.setBackgroundColor(Color.BLACK);
        playerView = new PlayerView(this);
        playerView.setUseController(false);
        playerView.setResizeMode(screenFit);
        playerView.setFocusable(true);
        playerView.setContentDescription("Video");
        playerView.setOnClickListener(view -> controls.toggleControls(false));
        stage.addView(playerView, new FrameLayout.LayoutParams(-1, -1));

        controls = new ExternalPlaybackControls(this, playerView, this::showSubtitleMenu,
                this::showSyncMenu, this::showScreenMenu, this::finish, this::reloadSelectedQuality);
        FrameLayout.LayoutParams controlPosition = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM);
        stage.addView(controls, controlPosition);

        notice = new LinearLayout(this);
        notice.setGravity(Gravity.CENTER);
        notice.setOrientation(LinearLayout.VERTICAL);
        notice.setBackgroundColor(0xE60A111C);
        int padding = (int) (24 * getResources().getDisplayMetrics().density);
        notice.setPadding(padding, padding, padding, padding);
        status = new TextView(this);
        status.setTextColor(Color.WHITE);
        status.setTextSize(18);
        status.setGravity(Gravity.CENTER);
        notice.addView(status);
        playButton = new Button(this);
        playButton.setText("Reproducir");
        playButton.setOnClickListener(view -> {
            approved = true;
            startPlayback();
        });
        notice.addView(playButton);
        Button close = new Button(this);
        close.setText("Cerrar");
        close.setOnClickListener(view -> finish());
        notice.addView(close);
        stage.addView(notice, new FrameLayout.LayoutParams(-1, -1));
        ViewCompat.setOnApplyWindowInsetsListener(stage, (view, window) -> {
            Insets bars = window.getInsetsIgnoringVisibility(WindowInsetsCompat.Type.systemBars()
                    | WindowInsetsCompat.Type.displayCutout() | WindowInsetsCompat.Type.mandatorySystemGestures());
            FrameLayout.LayoutParams safe = (FrameLayout.LayoutParams) controls.getLayoutParams();
            safe.leftMargin = bars.left + dp(12);
            safe.rightMargin = bars.right + dp(12);
            safe.bottomMargin = bars.bottom + dp(8);
            controls.setLayoutParams(safe);
            notice.setPadding(padding + bars.left, padding + bars.top, padding + bars.right, padding + bars.bottom);
            navigationBottom = bars.bottom;
            applyCaptionStyle();
            return window;
        });
        setContentView(stage);
        ViewCompat.requestApplyInsets(stage);
        applyCaptionStyle();

        if (source == null) {
            showNotice(request != null && Intent.ACTION_MAIN.equals(request.getAction())
                    ? "Desde tu app de video, elige Abrir con → SNAPTVNOW Prueba 3."
                    : "No se recibió un video compatible.", false);
        } else if (!approved) {
            showNotice("Abrir video externo en SNAPTVNOW", true);
            playButton.requestFocus();
        }
    }

    @Override protected void onStart() {
        super.onStart();
        if (approved) startPlayback();
    }

    private void startPlayback() {
        if (player != null || source == null) return;
        showNotice("Cargando video…", false);
        try {
            timing = new ExternalPlaybackTiming(new AudioRenderersFactory(this, false));
            timing.setDelays(audioDelay, captionDelay);
            player = new ExoPlayer.Builder(this, timing)
                    .setSeekBackIncrementMs(10_000).setSeekForwardIncrementMs(10_000).build();
            if (selectedTracks != null) player.setTrackSelectionParameters(selectedTracks);
            player.setPlaybackSpeed(speed);
            playerView.setPlayer(player);
            controls.setPlayer(player);
            player.addListener(new Player.Listener() {
                @Override public void onPlaybackStateChanged(int state) {
                    if (state == Player.STATE_READY) {
                        boolean opening = notice.isShown();
                        notice.setVisibility(View.GONE);
                        if (opening && !inPictureInPicture()) controls.showControls(isTelevision());
                    }
                }

                @Override public void onTimelineChanged(androidx.media3.common.Timeline timeline, int reason) {
                    Object manifest = player.getCurrentManifest();
                    if (controls.selectedHlsQuality() == C.INDEX_UNSET && manifest instanceof HlsManifest hls) {
                        originalPlaylist = hls.multivariantPlaylist;
                    }
                }

                @Override public void onTracksChanged(Tracks tracks) {
                    if (!enableImportedSubtitle) return;
                    for (Tracks.Group group : tracks.getGroups()) {
                        if (group.getType() != C.TRACK_TYPE_TEXT) continue;
                        for (int index = 0; index < group.length; index++) {
                            if (group.isTrackSupported(index) && "local-subtitles".equals(group.getTrackFormat(index).id)) {
                                enableImportedSubtitle = false;
                                player.setTrackSelectionParameters(player.getTrackSelectionParameters().buildUpon()
                                        .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                                        .setOverrideForType(new TrackSelectionOverride(group.getMediaTrackGroup(), index)).build());
                                return;
                            }
                        }
                    }
                }

                @Override public void onPlayerError(PlaybackException error) {
                    controls.hideControls();
                    showNotice("SNAPTVNOW no pudo abrir el video (" + error.getErrorCodeName() + ").", false);
                }
            });

            MediaItem.Builder item = new MediaItem.Builder().setUri(source);
            String type = getIntent().getType();
            if (type != null && type.toLowerCase(Locale.ROOT).contains("mpegurl")) {
                item.setMimeType(MimeTypes.APPLICATION_M3U8);
            }
            if (subtitleFile != null) {
                item.setSubtitleConfigurations(Collections.singletonList(new MediaItem.SubtitleConfiguration.Builder(subtitleFile)
                        .setId("local-subtitles").setLabel("Archivo elegido").setMimeType(subtitleMime)
                        .setSelectionFlags(C.SELECTION_FLAG_DEFAULT).build()));
            }
            player.setMediaItem(applyHlsQuality(item.build()), position);
            player.setPlayWhenReady(resumePlaying);
            player.prepare();
        } catch (RuntimeException rejectedSource) {
            releasePlayer();
            showNotice("SNAPTVNOW no pudo abrir el video.", false);
        }
    }

    private void reloadSelectedQuality(boolean hls) {
        MediaItem item = player.getCurrentMediaItem();
        if (item == null) return;
        long resumeAt = player.isCurrentMediaItemSeekable() ? player.getCurrentPosition() : C.TIME_UNSET;
        if (hls) item = applyHlsQuality(item);
        // A seek inside the existing buffer can keep video in the previous quality.
        player.setMediaItem(item, resumeAt);
        player.prepare();
    }

    private MediaItem applyHlsQuality(MediaItem item) {
        if (originalPlaylist == null) return item;
        int variant = controls.selectedHlsQuality();
        if (variant == C.INDEX_UNSET) return item.buildUpon().setStreamKeys(Collections.emptyList()).build();
        List<StreamKey> keys = new ArrayList<>();
        keys.add(new StreamKey(HlsMultivariantPlaylist.GROUP_INDEX_VARIANT, variant));
        for (int index = 0; index < originalPlaylist.audios.size(); index++) {
            keys.add(new StreamKey(HlsMultivariantPlaylist.GROUP_INDEX_AUDIO, index));
        }
        for (int index = 0; index < originalPlaylist.subtitles.size(); index++) {
            keys.add(new StreamKey(HlsMultivariantPlaylist.GROUP_INDEX_SUBTITLE, index));
        }
        return item.buildUpon().setStreamKeys(keys).build();
    }

    private void showSubtitleMenu() {
        String[] items = {"Elegir pista o desactivar", "Abrir archivo SRT o VTT", "Ajustar sincronización",
                "Tamaño", "Color", "Fondo", "Posición"};
        controls.showDialog(new AlertDialog.Builder(this).setTitle("Subtítulos").setItems(items, (dialog, choice) -> {
            switch (choice) {
                case 0: controls.showTrackMenu(C.TRACK_TYPE_TEXT); break;
                case 1: pickSubtitleFile(); break;
                case 2: showDelayMenu(false); break;
                case 3: showCaptionOptions("Tamaño de subtítulos", new String[]{"Pequeño", "Mediano", "Grande"},
                        captionSize, value -> captionSize = value); break;
                case 4: showCaptionOptions("Color de subtítulos", new String[]{"Blanco", "Amarillo", "Turquesa"},
                        captionColor, value -> captionColor = value); break;
                case 5: showCaptionOptions("Fondo de subtítulos", new String[]{"Oscuro", "Transparente"},
                        captionBackground ? 0 : 1, value -> captionBackground = value == 0); break;
                case 6: showCaptionOptions("Posición de subtítulos", new String[]{"Baja", "Media", "Alta"},
                        captionPosition, value -> captionPosition = value); break;
                default: break;
            }
        }).setNegativeButton("Cerrar", null));
    }

    private void showCaptionOptions(String label, String[] options, int selected, CaptionSetting change) {
        controls.showDialog(new AlertDialog.Builder(this).setTitle(label)
                .setSingleChoiceItems(options, selected, (dialog, choice) -> {
                    change.accept(choice);
                    applyCaptionStyle();
                    dialog.dismiss();
                }).setNegativeButton("Cerrar", null));
    }

    private interface CaptionSetting { void accept(int value); }

    private void applyCaptionStyle() {
        SubtitleView captions = playerView.getSubtitleView();
        if (captions == null) return;
        captions.setApplyEmbeddedStyles(false);
        captions.setPadding(dp(12), 0, dp(12), navigationBottom);
        captions.setFractionalTextSize(CAPTION_SIZES[captionSize]);
        captions.setBottomPaddingFraction(CAPTION_POSITIONS[captionPosition]);
        captions.setStyle(new CaptionStyleCompat(CAPTION_COLORS[captionColor],
                captionBackground ? 0xBF101622 : Color.TRANSPARENT, Color.TRANSPARENT,
                CaptionStyleCompat.EDGE_TYPE_OUTLINE, Color.BLACK, null));
    }

    private void showSyncMenu() {
        controls.showDialog(new AlertDialog.Builder(this).setTitle("Sincronización")
                .setItems(new String[]{"Ajustar audio", "Ajustar subtítulos"},
                        (dialog, index) -> showDelayMenu(index == 0)).setNegativeButton("Cerrar", null));
    }

    private void showDelayMenu(boolean audio) {
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(20), dp(8), dp(20), dp(4));
        TextView amount = new TextView(this);
        amount.setTextSize(19);
        amount.setGravity(Gravity.CENTER);
        panel.addView(amount);
        LinearLayout actions = new LinearLayout(this);
        panel.addView(actions);
        Runnable readDelay = () -> {
            int value = audio ? audioDelay : captionDelay;
            amount.setText(value == 0 ? "0 ms · Original" : String.format(Locale.ROOT, "%+d ms · %s",
                    value, value < 0 ? "Adelantado" : "Retrasado"));
        };
        String[] labels = {"Adelantar", "Restablecer", "Retrasar"};
        for (int i = 0; i < labels.length; i++) {
            int action = i;
            Button button = new Button(this);
            button.setText(labels[i]);
            button.setAllCaps(false);
            actions.addView(button, new LinearLayout.LayoutParams(0, -2, 1));
            button.setOnClickListener(view -> {
                int value = audio ? audioDelay : captionDelay;
                value = action == 1 ? 0 : Math.max(-MAX_DELAY, Math.min(MAX_DELAY,
                        value + (action == 0 ? -DELAY_STEP : DELAY_STEP)));
                if (audio) audioDelay = value;
                else captionDelay = value;
                if (timing != null) timing.setDelays(audioDelay, captionDelay);
                readDelay.run();
            });
        }
        readDelay.run();
        controls.showDialog(new AlertDialog.Builder(this)
                .setTitle(audio ? "Sincronizar audio" : "Sincronizar subtítulos")
                .setView(panel).setPositiveButton("Listo", null));
    }

    private void showScreenMenu() {
        boolean canPip = Build.VERSION.SDK_INT >= 26 && getPackageManager()
                .hasSystemFeature(android.content.pm.PackageManager.FEATURE_PICTURE_IN_PICTURE);
        String[] options = canPip ? new String[]{"Ajustar imagen", "Llenar pantalla", "Ventana flotante"}
                : new String[]{"Ajustar imagen", "Llenar pantalla"};
        controls.showDialog(new AlertDialog.Builder(this).setTitle("Pantalla")
                .setItems(options, (dialog, index) -> {
                    if (index == 2 && Build.VERSION.SDK_INT >= 26) {
                        if (enterPictureInPictureMode(new PictureInPictureParams.Builder().build())) controls.hideControls();
                    } else {
                        screenFit = index == 0 ? AspectRatioFrameLayout.RESIZE_MODE_FIT : AspectRatioFrameLayout.RESIZE_MODE_ZOOM;
                        playerView.setResizeMode(screenFit);
                    }
                }).setNegativeButton("Cerrar", null));
    }

    private boolean inPictureInPicture() {
        return Build.VERSION.SDK_INT >= 26 && isInPictureInPictureMode();
    }

    @Override public void onPictureInPictureModeChanged(boolean active, Configuration config) {
        super.onPictureInPictureModeChanged(active, config);
        if (active) controls.hideControls();
    }

    private void pickSubtitleFile() {
        Intent picker = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*");
        try {
            startActivityForResult(picker, PICK_SUBTITLES);
        } catch (android.content.ActivityNotFoundException unavailable) {
            controls.showDialog(new AlertDialog.Builder(this).setMessage("Este dispositivo no tiene un selector de archivos.")
                    .setPositiveButton("Cerrar", null));
        }
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request != PICK_SUBTITLES || result != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        String name = null;
        try (android.database.Cursor cursor = getContentResolver().query(uri,
                new String[]{android.provider.OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) name = cursor.getString(0);
        } catch (RuntimeException unavailable) {
            // The provider may expose only a media type.
        }
        String type = null;
        try {
            type = getContentResolver().getType(uri);
        } catch (RuntimeException unavailable) {
            // An extension is enough to select a supported subtitle parser.
        }
        String normalized = name == null ? "" : name.toLowerCase(Locale.ROOT);
        String mime = normalized.endsWith(".srt") || MimeTypes.APPLICATION_SUBRIP.equals(type) ? MimeTypes.APPLICATION_SUBRIP
                : normalized.endsWith(".vtt") || MimeTypes.TEXT_VTT.equals(type) ? MimeTypes.TEXT_VTT : null;
        if (mime == null) {
            controls.showDialog(new AlertDialog.Builder(this).setMessage("Elige un archivo .srt o .vtt.")
                    .setPositiveButton("Cerrar", null));
            return;
        }
        subtitleFile = uri;
        subtitleMime = mime;
        enableImportedSubtitle = true;
        boolean wasActive = player != null;
        releasePlayer();
        if (wasActive) startPlayback();
    }

    @Override public boolean dispatchKeyEvent(KeyEvent event) {
        if (controls.handleMediaKey(event)) return true;
        if (event.getAction() == KeyEvent.ACTION_DOWN && player != null && !notice.isShown()) {
            switch (event.getKeyCode()) {
                case KeyEvent.KEYCODE_DPAD_CENTER:
                case KeyEvent.KEYCODE_DPAD_UP:
                case KeyEvent.KEYCODE_DPAD_DOWN:
                case KeyEvent.KEYCODE_DPAD_LEFT:
                case KeyEvent.KEYCODE_DPAD_RIGHT:
                case KeyEvent.KEYCODE_ENTER:
                    if (!controls.isShown() && hasWindowFocus()) {
                        controls.showControls(true);
                        return true;
                    }
                    break;
                case KeyEvent.KEYCODE_BACK:
                    if (controls.isShown() && hasWindowFocus()) {
                        controls.hideControls();
                        return true;
                    }
                    break;
                default: break;
            }
            controls.scheduleHide();
        }
        return super.dispatchKeyEvent(event);
    }

    private boolean isTelevision() {
        return (getResources().getConfiguration().uiMode & Configuration.UI_MODE_TYPE_MASK) == Configuration.UI_MODE_TYPE_TELEVISION;
    }

    private int dp(int value) {
        return Math.round(getResources().getDisplayMetrics().density * value);
    }

    private void showNotice(String message, boolean canPlay) {
        status.setText(message);
        playButton.setVisibility(canPlay ? View.VISIBLE : View.GONE);
        notice.setVisibility(View.VISIBLE);
    }

    private Uri videoUri(Intent request) {
        if (request == null) return null;
        boolean sharing = Intent.ACTION_SEND.equals(request.getAction());
        if (!sharing && !Intent.ACTION_VIEW.equals(request.getAction())) return null;

        Uri uri = request.getData();
        if (uri == null && sharing) uri = sharedStream(request);
        ClipData clip = request.getClipData();
        if (uri == null && clip != null && clip.getItemCount() == 1) {
            uri = clip.getItemAt(0).getUri();
        }
        if (uri == null) return null;
        uri = uri.normalizeScheme();
        if ("content".equals(uri.getScheme()) && uri.getAuthority() != null) return uri;
        if (("http".equals(uri.getScheme()) || "https".equals(uri.getScheme()))
                && uri.getHost() != null && uri.getUserInfo() == null) return uri;
        if ("file".equals(uri.getScheme()) && uri.getAuthority() == null && uri.getPath() != null) {
            return readableSharedFile(uri.getPath());
        }
        return null;
    }

    private Uri readableSharedFile(String path) {
        try {
            File file = new File(path).getCanonicalFile();
            String actualPath = file.getPath();
            File privateDirectory = new File(getApplicationInfo().dataDir).getCanonicalFile();
            if (actualPath.startsWith(privateDirectory.getPath() + File.separator)) return null;
            File externalDirectory = android.os.Environment.getExternalStorageDirectory().getCanonicalFile();
            if (!actualPath.startsWith(externalDirectory.getPath() + File.separator)) return null;
            return file.isFile() && file.canRead() ? Uri.fromFile(file) : null;
        } catch (IOException inaccessible) {
            return null;
        }
    }

    @SuppressWarnings("deprecation")
    private static Uri sharedStream(Intent request) {
        if (Build.VERSION.SDK_INT >= 33) {
            return request.getParcelableExtra(Intent.EXTRA_STREAM, Uri.class);
        }
        android.os.Parcelable extra = request.getParcelableExtra(Intent.EXTRA_STREAM);
        return extra instanceof Uri ? (Uri) extra : null;
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putBoolean(APPROVED, approved);
        rememberPlayback();
        state.putLong("position", position);
        state.putBoolean("playing", resumePlaying);
        state.putFloat("speed", speed);
        state.putInt("audioDelay", audioDelay);
        state.putInt("captionDelay", captionDelay);
        state.putInt("captionSize", captionSize);
        state.putInt("captionColor", captionColor);
        state.putInt("captionPosition", captionPosition);
        state.putBoolean("captionBackground", captionBackground);
        state.putInt("screenFit", screenFit);
        if (subtitleFile != null) state.putString("subtitleUri", subtitleFile.toString());
        state.putString("subtitleMime", subtitleMime);
        state.putBoolean("enableImportedSubtitle", enableImportedSubtitle);
        if (selectedTracks != null) state.putBundle("tracks", selectedTracks.toBundle());
    }

    @Override protected void onStop() {
        super.onStop();
        releasePlayer();
    }

    Player playbackPlayer() {
        return player;
    }

    private void rememberPlayback() {
        if (player == null) return;
        position = player.getCurrentPosition();
        resumePlaying = player.getPlayWhenReady();
        selectedTracks = player.getTrackSelectionParameters();
        speed = player.getPlaybackParameters().speed;
    }

    private void releasePlayer() {
        if (player == null) return;
        rememberPlayback();
        controls.setPlayer(null);
        playerView.setPlayer(null);
        player.release();
        player = null;
    }
}

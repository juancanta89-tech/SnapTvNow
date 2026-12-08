package com.snaptvnow.tv;

import android.app.Activity;
import android.content.ClipData;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.media3.common.MediaItem;
import androidx.media3.common.MimeTypes;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.ui.PlayerView;

import java.io.File;
import java.io.IOException;
import java.util.Locale;

@UnstableApi
public final class ExternalPlaybackActivity extends Activity {
    private static final String APPROVED = "approved";

    private ExoPlayer player;
    private PlayerView playerView;
    private LinearLayout notice;
    private TextView status;
    private Button playButton;
    private Uri source;
    private boolean approved;
    private long position;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);

        final Intent request = getIntent();
        try {
            source = videoUri(request);
        } catch (RuntimeException malformedIntent) {
            source = null;
        }
        approved = source != null && ("content".equals(source.getScheme())
                || (state != null && state.getBoolean(APPROVED)));
        position = state == null ? 0 : state.getLong("position");

        FrameLayout stage = new FrameLayout(this);
        stage.setBackgroundColor(Color.BLACK);
        playerView = new PlayerView(this);
        stage.addView(playerView, new FrameLayout.LayoutParams(-1, -1));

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
        setContentView(stage);

        if (source == null) {
            showNotice(request != null && Intent.ACTION_MAIN.equals(request.getAction())
                    ? "Desde tu app de video, elige Abrir con → SNAPTVNOW Prueba."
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
            player = new ExoPlayer.Builder(this, new AudioRenderersFactory(this, false)).build();
            playerView.setPlayer(player);
            player.addListener(new Player.Listener() {
                @Override public void onPlaybackStateChanged(int state) {
                    if (state == Player.STATE_READY) {
                        notice.setVisibility(View.GONE);
                        playerView.requestFocus();
                    }
                }

                @Override public void onPlayerError(PlaybackException error) {
                    showNotice("SNAPTVNOW no pudo abrir el video (" + error.getErrorCodeName() + ").", false);
                }
            });

            MediaItem.Builder item = new MediaItem.Builder().setUri(source);
            String type = getIntent().getType();
            if (type != null && type.toLowerCase(Locale.ROOT).contains("mpegurl")) {
                item.setMimeType(MimeTypes.APPLICATION_M3U8);
            }
            player.setMediaItem(item.build(), position);
            player.prepare();
            player.play();
        } catch (RuntimeException rejectedSource) {
            releasePlayer();
            showNotice("SNAPTVNOW no pudo abrir el video.", false);
        }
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
        state.putLong("position", player == null ? position : player.getCurrentPosition());
    }

    @Override protected void onStop() {
        super.onStop();
        releasePlayer();
    }

    private void releasePlayer() {
        if (player == null) return;
        position = player.getCurrentPosition();
        playerView.setPlayer(null);
        player.release();
        player = null;
    }
}

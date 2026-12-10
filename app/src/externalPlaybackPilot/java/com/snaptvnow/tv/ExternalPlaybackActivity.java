package com.snaptvnow.tv;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.PictureInPictureParams;
import android.content.ActivityNotFoundException;
import android.content.res.Configuration;
import android.content.ClipData;
import android.content.Intent;
import android.graphics.Color;
import android.text.InputType;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.text.InputFilter;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowCompat;
import androidx.media3.common.C;
import androidx.media3.common.Format;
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
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.Callable;
import java.util.function.Consumer;
import java.util.Locale;

@UnstableApi
public final class ExternalPlaybackActivity extends Activity {
    private static final String APPROVED = "approved";
    private static final String PILOT_FILM_TITLE = "Big Buck Bunny";
    private static final Uri PILOT_FILM = Uri.parse("https://test-streams.mux.dev/x36xhzz/x36xhzz.m3u8");
    private static final String HOME_ALONE = "Home Alone";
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
    private String subtitleLanguage;
    private String subtitleLabel;
    private String subtitleApiKey;
    private String subtitleTitle = "";
    private int subtitleSeason;
    private int subtitleEpisode;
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
    private EditText titleSearch;
    private Button searchButton;
    private LinearLayout searchResults;
    private TextView homeAlone;
    private TextView emptyResults;
    private Button pilotFilm;
    private String submittedTitle = "";
    private Button accessAction;
    private PlayerAccessClient playerAccess;
    private long accessUntil;
    private boolean started;
    private boolean checkingAccess;
    private int accessGeneration;
    private String accessState = "";
    private Uri source;
    private final Runnable refreshAccess = () -> checkAccess(null);
    private final Runnable stopExpiredAccess = () -> {
        if (SystemClock.elapsedRealtime() >= accessUntil) {
            if (source != null) pauseForAccess("Verificando la vigencia…", null);
            checkAccess(null);
        }
    };
    private final Map<Uri, Integer> qualityLinks = new LinkedHashMap<>();
    private Uri selectedLink;
    private Uri previousLink;
    private static final long QUALITY_SWITCH_TIMEOUT_MS = 12_000;
    private final Runnable qualitySwitchTimeout = () -> {
        if (previousLink != null) restoreLink();
    };
    private long linkPosition;
    private long linkDuration;
    private boolean linkPlaying;
    private String readyNotice;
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
        if (request != null) try {
            String title = request.getStringExtra(Intent.EXTRA_TITLE);
            if (title == null) title = request.getStringExtra("title");
            if (title != null && title.length() <= 120 && !title.contains("://")) subtitleTitle = title.trim();
        } catch (RuntimeException malformedTitle) {
            subtitleTitle = "";
        }
        approved = source != null && ("content".equals(source.getScheme())
                || (state != null && state.getBoolean(APPROVED)));
        if (state != null) {
            submittedTitle = state.getString("submittedTitle", "");
            if (state.getBoolean("pilotFilm") && Intent.ACTION_MAIN.equals(request.getAction())) {
                source = PILOT_FILM;
                approved = true;
            }
            if (state.getBoolean("qualityDemo")) {
                source = Uri.parse("asset:///quality-360.mp4");
                approved = true;
                qualityLinks.put(source, 360);
                qualityLinks.put(Uri.parse("asset:///quality-720.mp4"), 720);
                if (state.getBoolean("qualityDemoHd")) selectedLink = Uri.parse("asset:///quality-720.mp4");
            }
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
            if (source != null && !state.getBoolean("qualityDemo")) {
                ArrayList<String> savedLinks = state.getStringArrayList("qualityLinks");
                int[] heights = state.getIntArray("qualityHeights");
                if (savedLinks != null && heights != null && savedLinks.size() == heights.length) {
                    for (int i = 0; i < heights.length; i++) qualityLinks.put(Uri.parse(savedLinks.get(i)), heights[i]);
                    String active = state.getString("selectedQualityLink");
                    if (active != null) selectedLink = Uri.parse(active);
                }
            }
            String uri = state.getString("subtitleUri");
            subtitleFile = uri == null ? null : Uri.parse(uri);
            subtitleMime = state.getString("subtitleMime");
            subtitleLanguage = state.getString("subtitleLanguage");
            subtitleLabel = state.getString("subtitleLabel");
            subtitleTitle = state.getString("subtitleTitle", subtitleTitle);
            subtitleSeason = state.getInt("subtitleSeason");
            subtitleEpisode = state.getInt("subtitleEpisode");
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
                this::showSyncMenu, this::showScreenMenu, this::finish, this::reloadSelectedQuality, this::showQuality, this::showAddQualityLink);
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
        titleSearch = new EditText(this);
        titleSearch.setHint("Título de película o serie");
        titleSearch.setTextColor(Color.WHITE);
        titleSearch.setHintTextColor(0xFFB5C7DA);
        titleSearch.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        titleSearch.setSingleLine(true);
        titleSearch.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        titleSearch.setFilters(new InputFilter[]{new InputFilter.LengthFilter(160)});
        titleSearch.setText(state == null ? "" : state.getString("titleSearch", ""));
        notice.addView(titleSearch, new LinearLayout.LayoutParams(
                Math.min(dp(420), Math.max(0, getResources().getDisplayMetrics().widthPixels - dp(88))), -2));
        searchButton = new Button(this);
        searchButton.setText("Buscar");
        searchButton.setOnClickListener(view -> searchTitles());
        notice.addView(searchButton);
        titleSearch.setOnEditorActionListener((view, action, event) -> {
            if (action != EditorInfo.IME_ACTION_SEARCH) return false;
            searchTitles();
            return true;
        });
        searchResults = new LinearLayout(this);
        searchResults.setOrientation(LinearLayout.VERTICAL);
        homeAlone = new TextView(this);
        homeAlone.setText(HOME_ALONE + " (1990)\nFuente de reproducción pendiente");
        homeAlone.setTextColor(Color.WHITE);
        homeAlone.setTextSize(16);
        homeAlone.setGravity(Gravity.CENTER);
        homeAlone.setPadding(dp(12), dp(8), dp(12), dp(8));
        homeAlone.setBackgroundColor(0xFF152634);
        searchResults.addView(homeAlone);
        emptyResults = new TextView(this);
        emptyResults.setText("Sin coincidencias en el catálogo de prueba.");
        emptyResults.setTextColor(0xFFB5C7DA);
        emptyResults.setGravity(Gravity.CENTER);
        emptyResults.setPadding(dp(12), dp(8), dp(12), dp(8));
        searchResults.addView(emptyResults);
        pilotFilm = new Button(this);
        pilotFilm.setText("Reproducir " + PILOT_FILM_TITLE + "\nBlender Foundation · CC BY 3.0");
        pilotFilm.setAllCaps(false);
        pilotFilm.setOnClickListener(view -> {
            if (!onHomeScreen()) return;
            source = PILOT_FILM;
            subtitleTitle = PILOT_FILM_TITLE;
            approved = true;
            startPlayback();
        });
        searchResults.addView(pilotFilm);
        notice.addView(searchResults, new LinearLayout.LayoutParams(-1, -2));
        playButton = new Button(this);
        playButton.setText("Reproducir");
        playButton.setOnClickListener(view -> {
            if (source == null) {
                source = Uri.parse("asset:///quality-360.mp4");
                qualityLinks.put(source, 360);
                qualityLinks.put(Uri.parse("asset:///quality-720.mp4"), 720);
            }
            approved = true;
            startPlayback();
        });
        notice.addView(playButton);
        if (!BuildConfig.PLAYER_ACCESS_ORIGIN.isEmpty()) {
            playerAccess = new PlayerAccessClient(this, BuildConfig.PLAYER_ACCESS_ORIGIN);
        }
        accessAction = new Button(this);
        accessAction.setVisibility(View.GONE);
        accessAction.setOnClickListener(view -> {
            if ("unlinked".equals(accessState)) showPairingDialog();
            else checkAccess(null);
        });
        notice.addView(accessAction, 1);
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

        if (onHomeScreen()) {
            if (playerAccess == null) {
                showHome("Busca una película o serie", null);
            } else {
                showHome("Verificando la vigencia…", null);
            }
        } else if (source == null) {
            showNotice("No se recibió un video compatible.", false);
        } else if (!approved) {
            showNotice("Abrir video externo en SNAPTVNOW", true);
            playButton.requestFocus();
        }
    }

    private boolean onHomeScreen() {
        return source == null && Intent.ACTION_MAIN.equals(getIntent().getAction());
    }

    private void showHome(String message, String action) {
        showNotice(message, true);
        titleSearch.setVisibility(View.VISIBLE);
        searchButton.setVisibility(View.VISIBLE);
        renderSearchResults();
        playButton.setText(playerAccess == null ? "Probar cambio de calidad" : "Probar vencimiento");
        if (action != null) showAccessAction(action);
    }

    private void searchTitles() {
        submittedTitle = titleSearch.getText().toString().trim().toLowerCase(Locale.ROOT);
        renderSearchResults();
        if (submittedTitle.isEmpty()) {
            titleSearch.setError("Escribe un título");
            titleSearch.requestFocus();
            return;
        }
        titleSearch.setError(null);
        InputMethodManager keyboard = getSystemService(InputMethodManager.class);
        if (keyboard != null) keyboard.hideSoftInputFromWindow(titleSearch.getWindowToken(), 0);
    }

    private void renderSearchResults() {
        boolean searching = !submittedTitle.isEmpty();
        boolean hasHomeAlone = searching && (HOME_ALONE.toLowerCase(Locale.ROOT).contains(submittedTitle)
                || "mi pobre angelito".contains(submittedTitle) || "solo en casa".contains(submittedTitle)
                || "homeballon".equals(submittedTitle));
        boolean hasPilotFilm = searching && PILOT_FILM_TITLE.toLowerCase(Locale.ROOT).contains(submittedTitle);
        searchResults.setVisibility(searching ? View.VISIBLE : View.GONE);
        homeAlone.setVisibility(hasHomeAlone ? View.VISIBLE : View.GONE);
        pilotFilm.setVisibility(hasPilotFilm ? View.VISIBLE : View.GONE);
        emptyResults.setVisibility(searching && !hasHomeAlone && !hasPilotFilm ? View.VISIBLE : View.GONE);
    }

    @Override protected void onStart() {
        super.onStart();
        started = true;
        if (approved) startPlayback();
        else if (onHomeScreen() && playerAccess != null) checkAccess(null);
    }

    private void startPlayback() {
        if (player != null || source == null) return;
        if (playerAccess != null && SystemClock.elapsedRealtime() >= accessUntil) {
            checkAccess(null);
            return;
        }
        showNotice("Cargando video…", false);
        try {
            Uri active = selectedLink == null ? source : selectedLink;
            timing = new ExternalPlaybackTiming(new AudioRenderersFactory(this, false));
            timing.setDelays(audioDelay, captionDelay);
            player = new ExoPlayer.Builder(this, timing)
                    .setSeekBackIncrementMs(10_000).setSeekForwardIncrementMs(10_000).build();
            if (playerAccess != null && "asset".equals(source.getScheme())) {
                player.setRepeatMode(Player.REPEAT_MODE_ONE);
            }
            if (selectedTracks != null) player.setTrackSelectionParameters(selectedTracks);
            player.setPlaybackSpeed(speed);
            playerView.setPlayer(player);
            controls.setPlayer(player);
            player.addListener(new Player.Listener() {
                private TrackSelectionParameters restoredTracks = selectedTracks;

                @Override public void onPlaybackStateChanged(int state) {
                    if (state == Player.STATE_READY) {
                        if (previousLink != null && linkDuration > 0 && player.getDuration() > 0
                                && Math.abs(player.getDuration() - linkDuration) > 2_500) {
                            Player rejected = player;
                            playerView.post(() -> {
                                if (player == rejected && previousLink != null) restoreLink();
                            });
                            return;
                        }
                        boolean opening = notice.isShown();
                        notice.setVisibility(View.GONE);
                        if (opening && !inPictureInPicture()) controls.showControls(isTelevision());
                        previousLink = null;
                        playerView.removeCallbacks(qualitySwitchTimeout);
                        if (readyNotice != null) {
                            android.widget.Toast.makeText(ExternalPlaybackActivity.this, readyNotice,
                                    android.widget.Toast.LENGTH_SHORT).show();
                            readyNotice = null;
                        }
                    }
                }

                @Override public void onTimelineChanged(androidx.media3.common.Timeline timeline, int reason) {
                    Object manifest = player.getCurrentManifest();
                    if (selectedLink == null && controls.selectedHlsQuality() == C.INDEX_UNSET
                            && manifest instanceof HlsManifest hls) {
                        originalPlaylist = hls.multivariantPlaylist;
                    }
                }

                @Override public void onTracksChanged(Tracks tracks) {
                    TrackSelectionParameters.Builder selection = player.getTrackSelectionParameters().buildUpon();
                    if (restoredTracks != null && !tracks.getGroups().isEmpty()) {
                        TrackSelectionParameters saved = restoredTracks;
                        restoredTracks = null;
                        restoreTrackOverride(tracks, saved, C.TRACK_TYPE_AUDIO, selection);
                        if (!enableImportedSubtitle) restoreTrackOverride(tracks, saved, C.TRACK_TYPE_TEXT, selection);
                    }
                    if (enableImportedSubtitle) selectImportedSubtitle(tracks, selection);
                    TrackSelectionParameters updated = selection.build();
                    if (!updated.equals(player.getTrackSelectionParameters())) player.setTrackSelectionParameters(updated);
                }

                private void selectImportedSubtitle(Tracks tracks, TrackSelectionParameters.Builder selection) {
                    for (Tracks.Group group : tracks.getGroups()) {
                        if (group.getType() != C.TRACK_TYPE_TEXT) continue;
                        for (int index = 0; index < group.length; index++) {
                            if (group.isTrackSupported(index)
                                    && "local-subtitles".equals(sourceTrackId(group.getTrackFormat(index).id))) {
                                enableImportedSubtitle = false;
                                selection.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                                        .setOverrideForType(new TrackSelectionOverride(group.getMediaTrackGroup(), index));
                                return;
                            }
                        }
                    }
                }

                @Override public void onPlayerError(PlaybackException error) {
                    if (previousLink != null) {
                        playerView.post(() -> {
                            if (player != null && player.getPlayerError() == error) restoreLink();
                        });
                        return;
                    }
                    controls.hideControls();
                    showNotice("SNAPTVNOW no pudo abrir el video (" + error.getErrorCodeName() + ").", false);
                }
            });

            MediaItem.Builder item = new MediaItem.Builder().setUri(active);
            String type = active.equals(source) ? getIntent().getType() : null;
            if (type != null && type.toLowerCase(Locale.ROOT).contains("mpegurl")) {
                item.setMimeType(MimeTypes.APPLICATION_M3U8);
            }
            if (subtitleFile != null) {
                item.setSubtitleConfigurations(Collections.singletonList(new MediaItem.SubtitleConfiguration.Builder(subtitleFile)
                        .setId("local-subtitles").setLabel(subtitleLabel == null ? "Archivo elegido" : subtitleLabel)
                        .setLanguage(subtitleLanguage).setMimeType(subtitleMime)
                        .setSelectionFlags(C.SELECTION_FLAG_DEFAULT).build()));
            }
            MediaItem media = item.build();
            player.setMediaItem(selectedLink == null ? applyHlsQuality(media) : media, position);
            player.setPlayWhenReady(resumePlaying);
            player.prepare();
        } catch (RuntimeException rejectedSource) {
            if (previousLink != null) {
                restoreLink();
                return;
            }
            releasePlayer();
            showNotice("SNAPTVNOW no pudo abrir el video.", false);
        }
    }

    private void showPairingDialog() {
        LinearLayout form = new LinearLayout(this);
        form.setPadding(dp(22), dp(8), dp(22), 0);
        EditText field = new EditText(this);
        field.setHint("Código de vinculación");
        field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        field.setSingleLine(true);
        field.setSaveEnabled(false);
        field.setFilters(new InputFilter[]{new InputFilter.LengthFilter(24)});
        form.addView(field, new LinearLayout.LayoutParams(-1, -2));
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle("Vincular este equipo").setView(form)
                .setNegativeButton("Cancelar", null).setPositiveButton("Confirmar código", null).create();
        controls.showDialog(dialog);
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
            String code = field.getText().toString().replaceAll("[\\s-]", "").toUpperCase(Locale.ROOT);
            if (!code.matches("[A-F0-9]{16}")) {
                field.setError("Introduce los 16 caracteres del código");
                return;
            }
            field.setText("");
            dialog.dismiss();
            checkAccess(code);
        });
    }

    private void checkAccess(String code) {
        if (!started || checkingAccess || playerAccess == null) return;
        checkingAccess = true;
        int generation = accessGeneration;
        if (onHomeScreen() && SystemClock.elapsedRealtime() >= accessUntil) {
            showHome("Verificando la vigencia…", null);
        } else if (!onHomeScreen() && player == null) {
            showNotice("Verificando la vigencia…", false);
        }
        new Thread(() -> {
            PlayerAccessClient.Result result = playerAccess.check(code);
            runOnUiThread(() -> {
                if (!started || generation != accessGeneration || isFinishing()) return;
                checkingAccess = false;
                applyAccessResult(result, code != null);
            });
        }, "PlayerAccess").start();
    }

    private void applyAccessResult(PlayerAccessClient.Result result, boolean pairing) {
        long now = SystemClock.elapsedRealtime();
        playerView.removeCallbacks(refreshAccess);
        if ("active".equals(result.state()) && result.validUntil() > now) {
            accessUntil = result.validUntil();
            playerView.removeCallbacks(stopExpiredAccess);
            playerView.postDelayed(stopExpiredAccess, accessUntil - now);
            playerView.postDelayed(refreshAccess, Math.min(18_000, Math.max(400, (accessUntil - now) / 2)));
            if (approved) startPlayback();
            else if (onHomeScreen()) status.setText("Equipo vinculado. Puedes probar el vencimiento.");
            return;
        }
        if ("unavailable".equals(result.state()) && accessUntil > now) {
            playerView.postDelayed(refreshAccess, 2_000);
            return;
        }
        accessUntil = 0;
        playerView.removeCallbacks(stopExpiredAccess);
        accessState = result.state();
        switch (accessState) {
            case "expired" -> pauseForAccess("Tu acceso a SNAPTVNOW Player venció.", "Volver a comprobar");
            case "suspended" -> pauseForAccess("Tu acceso a SNAPTVNOW Player está suspendido.", "Volver a comprobar");
            case "unlinked" -> pauseForAccess(pairing ? "El código no es válido o ya venció."
                    : "Vincula este equipo para reproducir.", "Vincular equipo");
            default -> pauseForAccess("No se pudo verificar el acceso.", "Reintentar");
        }
    }

    private void pauseForAccess(String message, String action) {
        playerView.removeCallbacks(qualitySwitchTimeout);
        previousLink = null;
        controls.dismissOpenDialog();
        releasePlayer();
        if (onHomeScreen()) {
            showHome(message, action);
            return;
        }
        showNotice(message, false);
        if (action != null) showAccessAction(action);
    }

    private void showAccessAction(String action) {
        accessAction.setText(action);
        accessAction.setVisibility(View.VISIBLE);
        accessAction.requestFocus();
    }

    private void restoreTrackOverride(Tracks tracks, TrackSelectionParameters saved, int type,
                                      TrackSelectionParameters.Builder selection) {
        for (TrackSelectionOverride override : saved.overrides.values()) {
            if (override.getType() != type || override.trackIndices.size() != 1) continue;
            // Attaching an external subtitle may change Media3's track group IDs.
            Format original = override.mediaTrackGroup.getFormat(override.trackIndices.get(0));
            for (Tracks.Group group : tracks.getGroups()) {
                if (group.getType() != type) continue;
                for (int index = 0; index < group.length; index++) {
                    if (group.isTrackSupported(index) && sameTrack(original, group.getTrackFormat(index))) {
                        selection.setOverrideForType(new TrackSelectionOverride(group.getMediaTrackGroup(), index));
                        return;
                    }
                }
            }
        }
    }

    private boolean sameTrack(Format left, Format right) {
        if (left.equals(right)) return true;
        return Objects.equals(sourceTrackId(left.id), sourceTrackId(right.id))
                && Objects.equals(left.language, right.language)
                && Objects.equals(left.label, right.label)
                && Objects.equals(left.sampleMimeType, right.sampleMimeType)
                && left.roleFlags == right.roleFlags
                && left.channelCount == right.channelCount;
    }

    private String sourceTrackId(String id) {
        if (id == null) return "";
        return id.replaceFirst("^[0-9]+:", "");
    }

    private void showQuality() {
        if (qualityLinks.isEmpty()) {
            controls.showTrackMenu(C.TRACK_TYPE_VIDEO);
            return;
        }
        List<Uri> links = new ArrayList<>(qualityLinks.keySet());
        Collections.sort(links, (left, right) -> Integer.compare(qualityLinks.get(left), qualityLinks.get(right)));
        List<String> labels = new ArrayList<>();
        Uri active = selectedLink == null ? source : selectedLink;
        for (Uri link : links) labels.add(qualityLinks.get(link) + "p");
        boolean demo = "asset".equals(source.getScheme());
        if (!demo) labels.add("Añadir otro enlace");
        controls.showMenu("Calidad de imagen", demo ? "Video de prueba" : "Versiones de este video",
                labels.toArray(new String[0]), links.indexOf(active), choice -> {
                    if (choice == links.size()) showAddQualityLink();
                    else if (!links.get(choice).equals(active)) switchToLink(links.get(choice));
                });
    }

    private void showAddQualityLink() {
        if (player == null || !player.isCurrentMediaItemSeekable() || player.getVideoSize().height <= 0) return;
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(22), dp(8), dp(22), 0);
        EditText url = new EditText(this);
        url.setHint("Enlace HTTPS del mismo video");
        url.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        url.setSingleLine(true);
        form.addView(url);
        EditText height = new EditText(this);
        height.setHint("Resolución, por ejemplo 720");
        height.setInputType(InputType.TYPE_CLASS_NUMBER);
        height.setSingleLine(true);
        form.addView(height);
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle("Añadir calidad")
                .setMessage("Usa una versión del mismo video con la misma duración.")
                .setView(form).setNegativeButton("Cancelar", null).setPositiveButton("Añadir", null).create();
        controls.showDialog(dialog);
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
            Uri link = Uri.parse(url.getText().toString().trim()).normalizeScheme();
            if (!"https".equals(link.getScheme()) || link.getHost() == null || link.getUserInfo() != null
                    || link.getPath() == null || link.getPath().isEmpty()) {
                url.setError("Escribe un enlace HTTPS válido");
                return;
            }
            int lines;
            try {
                lines = Integer.parseInt(height.getText().toString());
            } catch (NumberFormatException invalid) {
                lines = 0;
            }
            if (lines < 144 || lines > 4320) {
                height.setError("Escribe una resolución entre 144 y 4320");
                return;
            }
            if (qualityLinks.containsKey(link) || source.equals(link)) {
                url.setError("Este enlace ya está en la lista");
                return;
            }
            if (qualityLinks.size() >= 8) {
                url.setError("Esta sesión admite hasta ocho versiones");
                return;
            }
            int current = player.getVideoSize().height;
            if ((qualityLinks.isEmpty() && lines == current) || qualityLinks.containsValue(lines)) {
                height.setError("Esa resolución ya está en la lista");
                return;
            }
            if (qualityLinks.isEmpty()) qualityLinks.put(source, current);
            qualityLinks.put(link, lines);
            dialog.dismiss();
            showQuality();
        });
    }

    private void switchToLink(Uri link) {
        if (player == null) return;
        previousLink = selectedLink == null ? source : selectedLink;
        long resumeAt = player.isCurrentMediaItemSeekable() ? player.getCurrentPosition() : C.TIME_UNSET;
        linkPosition = resumeAt;
        linkDuration = player.getDuration();
        linkPlaying = player.getPlayWhenReady();
        releasePlayer();
        selectedLink = link.equals(source) ? null : link;
        position = resumeAt;
        if (playerView != null) playerView.postDelayed(qualitySwitchTimeout, QUALITY_SWITCH_TIMEOUT_MS);
        startPlayback();
    }

    private void restoreLink() {
        Uri fallback = previousLink;
        if (fallback == null) return;
        previousLink = null;
        playerView.removeCallbacks(qualitySwitchTimeout);
        releasePlayer();
        selectedLink = fallback.equals(source) ? null : fallback;
        position = linkPosition;
        resumePlaying = linkPlaying;
        readyNotice = "No se pudo abrir esa calidad. Se recuperó la anterior.";
        startPlayback();
    }

    private void reloadSelectedQuality() {
        boolean seekable = player.isCurrentMediaItemSeekable();
        releasePlayer();
        if (!seekable) position = C.TIME_UNSET;
        startPlayback();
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
        String[] items = {"Elegir pista o desactivar", "Buscar en OpenSubtitles", "Abrir archivo SRT o VTT",
                "Ajustar sincronización", "Tamaño", "Color", "Fondo", "Posición"};
        controls.showMenu("Subtítulos", null, items, ExternalPlaybackControls.SELECT_ACTION, choice -> {
            switch (choice) {
                case 0: controls.showTrackMenu(C.TRACK_TYPE_TEXT); break;
                case 1: showSubtitleSearch(); break;
                case 2: pickSubtitleFile(); break;
                case 3: showDelayMenu(false); break;
                case 4: showCaptionOptions("Tamaño de subtítulos", new String[]{"Pequeño", "Mediano", "Grande"},
                        captionSize, value -> captionSize = value); break;
                case 5: showCaptionOptions("Color de subtítulos", new String[]{"Blanco", "Amarillo", "Turquesa"},
                        captionColor, value -> captionColor = value); break;
                case 6: showCaptionOptions("Fondo de subtítulos", new String[]{"Oscuro", "Transparente"},
                        captionBackground ? 0 : 1, value -> captionBackground = value == 0); break;
                case 7: showCaptionOptions("Posición de subtítulos", new String[]{"Baja", "Media", "Alta"},
                        captionPosition, value -> captionPosition = value); break;
                default: break;
            }
        });
    }

    private void showSubtitleSearch() {
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(22), dp(8), dp(22), 0);
        EditText title = subtitleField("Título o código de IMDb", false);
        title.setText(subtitleTitle);
        form.addView(title);
        LinearLayout numbers = new LinearLayout(this);
        EditText season = subtitleField("Temporada", true);
        EditText episode = subtitleField("Episodio", true);
        if (subtitleEpisode > 0) {
            season.setText(Integer.toString(subtitleSeason));
            episode.setText(Integer.toString(subtitleEpisode));
        }
        numbers.addView(season, new LinearLayout.LayoutParams(0, -2, 1));
        numbers.addView(episode, new LinearLayout.LayoutParams(0, -2, 1));
        form.addView(numbers);
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle("Buscar en OpenSubtitles")
                .setMessage("Para series, indica la temporada y el episodio.").setView(form)
                .setNegativeButton("Cancelar", null).setPositiveButton("Buscar", null).create();
        controls.showDialog(dialog);
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
            String name = title.getText().toString().trim();
            if (name.length() < 2 || name.contains("://")) {
                title.setError("Escribe un título o un código de IMDb");
                return;
            }
            String seasonInput = season.getText().toString();
            String episodeInput = episode.getText().toString();
            boolean series = !seasonInput.isEmpty() || !episodeInput.isEmpty();
            if (series && (!seasonInput.matches("[0-9]{1,3}") || !episodeInput.matches("[0-9]{1,4}")
                    || Integer.parseInt(episodeInput) == 0)) {
                episode.setError("Indica la temporada y un episodio mayor que 0");
                return;
            }
            subtitleTitle = name;
            subtitleSeason = series ? Integer.parseInt(seasonInput) : 0;
            subtitleEpisode = series ? Integer.parseInt(episodeInput) : 0;
            dialog.dismiss();
            findSubtitleTitle(name, subtitleSeason, subtitleEpisode);
        });
    }

    private EditText subtitleField(String hint, boolean number) {
        EditText field = new EditText(this);
        field.setHint(hint);
        field.setSingleLine(true);
        field.setInputType(number ? InputType.TYPE_CLASS_NUMBER : InputType.TYPE_CLASS_TEXT);
        field.setFilters(new InputFilter[]{new InputFilter.LengthFilter(number ? 4 : 120)});
        return field;
    }

    private void findSubtitleTitle(String name, int season, int episode) {
        runSubtitleRequest("Buscando el título…", () -> OnlineSubtitleCatalog.findTitles(name, episode > 0), titles -> {
            if (titles.isEmpty()) {
                showSubtitleMessage("No aparecen títulos con ese nombre. Puedes usar el código de IMDb.");
            } else if (titles.size() == 1) {
                findSubtitleLanguages(titles.get(0), season, episode);
            } else {
                String[] rows = new String[titles.size()];
                for (int i = 0; i < rows.length; i++) rows[i] = titles.get(i).label();
                controls.showMenu("Elige el título", null, rows, ExternalPlaybackControls.SELECT_ACTION,
                        choice -> findSubtitleLanguages(titles.get(choice), season, episode));
            }
        });
    }

    private void findSubtitleLanguages(OnlineSubtitleCatalog.Title title, int season, int episode) {
        runSubtitleRequest("Buscando idiomas disponibles…",
                () -> OnlineSubtitleCatalog.findLanguages(title.id(), season, episode), languages -> {
            if (languages.isEmpty()) {
                showSubtitleMessage("OpenSubtitles no encontró subtítulos para este título o episodio.");
                return;
            }
            showSubtitleLanguages(title, season, episode, languages);
        });
    }

    private void showSubtitleLanguages(OnlineSubtitleCatalog.Title title, int season, int episode,
                                       List<OnlineSubtitleCatalog.Language> languages) {
        String[] rows = new String[languages.size()];
        for (int i = 0; i < rows.length; i++) rows[i] = languages.get(i).label();
        String detail = episode == 0 ? title.label() : title.label() + " · T" + season + " E" + episode;
        controls.showMenu("Idioma de subtítulos", detail, rows, ExternalPlaybackControls.SELECT_ACTION,
                choice -> findSubtitleTracks(title, season, episode, languages, languages.get(choice), 1));
    }

    private void findSubtitleTracks(OnlineSubtitleCatalog.Title title, int season, int episode,
                                    List<OnlineSubtitleCatalog.Language> languages,
                                    OnlineSubtitleCatalog.Language language, int page) {
        runSubtitleRequest("Buscando subtítulos…",
                () -> OnlineSubtitleCatalog.findTracks(title.id(), season, episode, language, page), result -> {
            List<OnlineSubtitleCatalog.Track> tracks = result.tracks();
            List<String> rows = new ArrayList<>();
            rows.add("Cambiar idioma");
            for (OnlineSubtitleCatalog.Track track : tracks) rows.add(track.label());
            if (result.hasMore()) rows.add("Más versiones");
            String detail = tracks.isEmpty() ? "No hay archivos disponibles para este idioma." : title.label();
            controls.showMenu(language.label(), detail, rows.toArray(new String[0]),
                    ExternalPlaybackControls.SELECT_ACTION, choice -> {
                if (choice == 0) {
                    showSubtitleLanguages(title, season, episode, languages);
                } else if (choice <= tracks.size()) {
                    downloadSubtitle(tracks.get(choice));
                } else {
                    findSubtitleTracks(title, season, episode, languages, language, page + 1);
                }
            });
        });
    }

    private void downloadSubtitle(OnlineSubtitleCatalog.Track track) {
        String key = subtitleApiKey;
        if (key == null) {
            showSubtitleKey(track, false);
            return;
        }
        runSubtitleRequest("Cargando subtítulo…", () -> OnlineSubtitleCatalog.fetchTrack(track, getCacheDir(), key),
                file -> installSubtitle(file.uri(), file.mime(), file.language(), file.label()), failure -> {
                    if (failure instanceof OnlineSubtitleCatalog.DownloadAuthorizationRequired) {
                        subtitleApiKey = null;
                        showSubtitleKey(track, true);
                    } else {
                        showSubtitleMessage("No se pudo cargar el archivo. Prueba otra pista o ábrela como SRT o VTT.");
                    }
                });
    }

    private void showSubtitleKey(OnlineSubtitleCatalog.Track track, boolean rejected) {
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(22), dp(8), dp(22), 0);
        EditText key = subtitleField("Clave API de OpenSubtitles", false);
        key.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        key.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        if (Build.VERSION.SDK_INT >= 26) key.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        key.setSaveEnabled(false);
        form.addView(key);
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle("Autorizar descargas")
                .setMessage(rejected ? "OpenSubtitles rechazó la clave. Comprueba que sea la clave API de tu cuenta."
                        : "Introduce tu clave API de OpenSubtitles. Se conserva solo mientras está abierto este reproductor.")
                .setView(form).setNegativeButton("Cancelar", null).setPositiveButton("Descargar", null).create();
        dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        controls.showDialog(dialog);
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
            String value = key.getText().toString().trim();
            if (!value.matches("[!-~]{1,120}")) {
                key.setError("Introduce una clave API válida");
                return;
            }
            subtitleApiKey = value;
            key.setText("");
            dialog.dismiss();
            downloadSubtitle(track);
        });
    }

    private <T> void runSubtitleRequest(String message, Callable<T> action, Consumer<T> loaded) {
        runSubtitleRequest(message, action, loaded, failure ->
                showSubtitleMessage("No se pudo completar la consulta a OpenSubtitles. Intenta de nuevo."));
    }

    private <T> void runSubtitleRequest(String message, Callable<T> action, Consumer<T> loaded,
                                        Consumer<Exception> onFailure) {
        AlertDialog progress = new AlertDialog.Builder(this).setTitle("OpenSubtitles").setMessage(message)
                .setNegativeButton("Cancelar", null).create();
        controls.showDialog(progress);
        Thread worker = new Thread(() -> {
            try {
                T result = action.call();
                runOnUiThread(() -> {
                    if (isFinishing() || !progress.isShowing()) return;
                    progress.dismiss();
                    loaded.accept(result);
                });
            } catch (Exception failure) {
                runOnUiThread(() -> {
                    if (isFinishing() || !progress.isShowing()) return;
                    progress.dismiss();
                    onFailure.accept(failure);
                });
            }
        }, "SubtitleSearch");
        progress.setOnCancelListener(ignored -> worker.interrupt());
        worker.start();
    }

    private void showSubtitleMessage(String message) {
        controls.showMenu("Subtítulos", message, new String[0], C.INDEX_UNSET, null);
    }

    private void showCaptionOptions(String label, String[] options, int selected, CaptionSetting change) {
        controls.showMenu(label, null, options, selected, choice -> {
            change.accept(choice);
            applyCaptionStyle();
        });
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
        controls.showMenu("Sincronización", null, new String[]{"Ajustar audio", "Ajustar subtítulos"},
                ExternalPlaybackControls.SELECT_ACTION, index -> showDelayMenu(index == 0));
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
        installSubtitle(uri, mime, null, null);
    }

    void installSubtitle(Uri uri, String mime, String language, String label) {
        Uri oldSubtitle = subtitleFile;
        subtitleFile = uri;
        subtitleMime = mime;
        subtitleLanguage = language;
        subtitleLabel = label;
        enableImportedSubtitle = true;
        boolean wasActive = player != null;
        releasePlayer();
        if (oldSubtitle != null && "file".equals(oldSubtitle.getScheme()) && oldSubtitle.getPath() != null) {
            File old = new File(oldSubtitle.getPath());
            if (getCacheDir().equals(old.getParentFile()) && !oldSubtitle.equals(uri)) old.delete();
        }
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
        titleSearch.setVisibility(View.GONE);
        searchButton.setVisibility(View.GONE);
        searchResults.setVisibility(View.GONE);
        accessAction.setVisibility(View.GONE);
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
        state.putString("titleSearch", titleSearch.getText().toString());
        state.putString("submittedTitle", submittedTitle);
        state.putBoolean(APPROVED, approved);
        state.putBoolean("pilotFilm", PILOT_FILM.equals(source));
        boolean demo = source != null && "asset".equals(source.getScheme());
        state.putBoolean("qualityDemo", demo);
        state.putBoolean("qualityDemoHd", demo && selectedLink != null);
        if (!demo && !qualityLinks.isEmpty()) {
            ArrayList<String> links = new ArrayList<>();
            int[] heights = new int[qualityLinks.size()];
            for (Map.Entry<Uri, Integer> entry : qualityLinks.entrySet()) {
                heights[links.size()] = entry.getValue();
                links.add(entry.getKey().toString());
            }
            state.putStringArrayList("qualityLinks", links);
            state.putIntArray("qualityHeights", heights);
            if (selectedLink != null) state.putString("selectedQualityLink", selectedLink.toString());
        }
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
        state.putString("subtitleLanguage", subtitleLanguage);
        state.putString("subtitleLabel", subtitleLabel);
        state.putString("subtitleTitle", subtitleTitle);
        state.putInt("subtitleSeason", subtitleSeason);
        state.putInt("subtitleEpisode", subtitleEpisode);
        state.putBoolean("enableImportedSubtitle", enableImportedSubtitle);
        if (selectedTracks != null) state.putBundle("tracks", selectedTracks.toBundle());
    }

    @Override protected void onStop() {
        super.onStop();
        started = false;
        checkingAccess = false;
        accessGeneration++;
        accessUntil = 0;
        playerView.removeCallbacks(refreshAccess);
        playerView.removeCallbacks(stopExpiredAccess);
        playerView.removeCallbacks(qualitySwitchTimeout);
        if (previousLink != null) {
            Uri fallback = previousLink;
            previousLink = null;
            releasePlayer();
            selectedLink = fallback.equals(source) ? null : fallback;
            position = linkPosition;
            resumePlaying = linkPlaying;
        } else {
            releasePlayer();
        }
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

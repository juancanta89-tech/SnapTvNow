package com.snaptvnow.tv;

import android.app.AlertDialog;
import android.app.Dialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

import androidx.media3.common.C;
import androidx.media3.common.Format;
import androidx.media3.common.Player;
import androidx.media3.exoplayer.hls.HlsManifest;
import androidx.media3.exoplayer.hls.playlist.HlsMultivariantPlaylist;
import androidx.media3.common.TrackSelectionOverride;
import androidx.media3.common.TrackSelectionParameters;
import androidx.media3.common.Tracks;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.ui.PlayerView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

@UnstableApi
final class ExternalPlaybackControls extends LinearLayout implements Player.Listener {
    private static final int PROGRESS_MAX = 10_000;
    private static final Locale SPANISH = Locale.forLanguageTag("es");
    private static final int ACCENT = ExternalPlaybackMenu.ACCENT;
    static final int SELECT_ACTION = -2;
    private final PlayerView video;
    private final Runnable rebufferVideo;
    private final Runnable addQualityLink;
    private List<HlsMultivariantPlaylist.Variant> hlsVariants;
    private int hlsSelection = C.INDEX_UNSET;
    private final SeekBar progress;
    private final TextView positionText;
    private final TextView durationText;
    private final Button playPause;
    private final Button rewind;
    private final Button forward;
    private final Button quality;
    private final Runnable hide = this::hideControls;
    private final Runnable refresh = new Runnable() {
        @Override public void run() {
            updateProgress();
            if (isShown() && player != null) postDelayed(this, 250);
        }
    };
    private Player player;
    private boolean scrubbing;
    private Dialog openDialog;

    ExternalPlaybackControls(Context context, PlayerView video, Runnable subtitles,
            Runnable sync, Runnable screen, Runnable close, Runnable rebufferVideo, Runnable videoQuality, Runnable addQualityLink) {
        super(context);
        this.video = video;
        this.rebufferVideo = rebufferVideo;
        this.addQualityLink = addQualityLink;
        setOrientation(VERTICAL);
        setPadding(dp(8), dp(3), dp(8), dp(3));
        GradientDrawable panel = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0x98101E28, 0xF20C1823});
        panel.setCornerRadius(dp(14));
        panel.setStroke(dp(1), 0x80436C74);
        setBackground(panel);
        setVisibility(GONE);

        LinearLayout timeline = new LinearLayout(context);
        timeline.setGravity(Gravity.CENTER_VERTICAL);
        positionText = timeLabel();
        durationText = timeLabel();
        progress = new SeekBar(context);
        progress.setContentDescription("Barra de progreso");
        progress.setMax(PROGRESS_MAX);
        progress.setThumbTintList(ColorStateList.valueOf(ACCENT));
        progress.setProgressTintList(ColorStateList.valueOf(ACCENT));
        progress.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar, int value, boolean user) {
                if (!user || !canSeek()) return;
                long target = player.getDuration() * value / PROGRESS_MAX;
                positionText.setText(time(target));
                if (!scrubbing) player.seekTo(target);
                scheduleHide();
            }
            @Override public void onStartTrackingTouch(SeekBar bar) {
                scrubbing = true;
                removeCallbacks(hide);
            }
            @Override public void onStopTrackingTouch(SeekBar bar) {
                if (canSeek()) player.seekTo(player.getDuration() * bar.getProgress() / PROGRESS_MAX);
                scrubbing = false;
                scheduleHide();
            }
        });
        timeline.addView(positionText);
        timeline.addView(progress, new LayoutParams(0, dp(28), 1));
        timeline.addView(durationText);
        addView(timeline, new LayoutParams(-1, -2));

        LinearLayout row = new LinearLayout(context);
        row.setGravity(Gravity.CENTER_VERTICAL);
        addView(row, new LayoutParams(-1, -2));
        rewind = addButton(row, "Retroceder", "Retroceder 10 segundos", () -> player.seekBack());
        playPause = addButton(row, "Pausar", "Pausar", this::togglePlayback);
        forward = addButton(row, "Adelantar", "Adelantar 10 segundos", () -> player.seekForward());
        View divider = new View(context);
        divider.setBackgroundColor(0x705C7D84);
        row.addView(divider, new LayoutParams(dp(1), dp(22)));
        quality = addButton(row, null, "Calidad", videoQuality);
        addButton(row, "Audio", "Idioma del audio", () -> showTrackMenu(C.TRACK_TYPE_AUDIO));
        addButton(row, "CC", "Subtítulos", subtitles);
        addButton(row, "Más", "Más opciones", () -> showOptions(sync, screen, close));
    }

    private TextView timeLabel() {
        TextView text = new TextView(getContext());
        text.setGravity(Gravity.CENTER);
        text.setMinWidth(dp(44));
        text.setTextColor(0xFFE6F2FD);
        text.setTextSize(12);
        return text;
    }

    private Button addButton(LinearLayout row, String icon, String description, Runnable action) {
        Button button = new Button(getContext()) {
            @Override protected void onDraw(android.graphics.Canvas canvas) {
                if (getTag() instanceof ExternalPlaybackGlyph glyph) {
                    int size = glyph.getIntrinsicWidth();
                    int x = (getWidth() - size) / 2;
                    int y = (getHeight() - size) / 2;
                    glyph.setAlpha(isEnabled() ? 255 : 105);
                    glyph.setBounds(x, y, x + size, y + size);
                    glyph.draw(canvas);
                }
                super.onDraw(canvas);
            }
        };
        button.setContentDescription(description);
        button.setFocusable(true);
        if (android.os.Build.VERSION.SDK_INT >= 26) button.setTooltipText(description);
        if (icon != null) setGlyph(button, icon);
        button.setAllCaps(false);
        button.setTextSize(13);
        button.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        button.setGravity(Gravity.CENTER);
        button.setMinimumWidth(0);
        button.setMinWidth(0);
        button.setPadding(0, 0, 0, 0);
        button.setMaxLines(1);
        button.setTextColor(ExternalPlaybackMenu.INK);
        button.setBackground(ExternalPlaybackMenu.focusSurface(Color.TRANSPARENT, dp(10), dp(1)));
        button.setOnFocusChangeListener((view, focused) -> scheduleHide());
        button.setOnClickListener(v -> {
            if (player != null) action.run();
            scheduleHide();
        });
        row.addView(button, new LinearLayout.LayoutParams(0, dp(48), 1));
        return button;
    }

    private void setGlyph(Button button, String name) {
        if (button.getTag() instanceof ExternalPlaybackGlyph old && old.is(name)) return;
        button.setTag(new ExternalPlaybackGlyph(name, dp(23), ExternalPlaybackMenu.INK));
        button.invalidate();
    }

    private void showOptions(Runnable sync, Runnable screen, Runnable close) {
        showMenu("Más opciones", null,
                new String[]{"Sincronización · Audio y subtítulos", "Velocidad · " + playbackRate(),
                        "Pantalla · Ajuste de imagen", "Salir del reproductor"},
                SELECT_ACTION, choice -> {
                    switch (choice) {
                        case 0: sync.run(); break;
                        case 1: showSpeedMenu(); break;
                        case 2: screen.run(); break;
                        case 3: close.run(); break;
                        default: break;
                    }
                });
    }

    void setPlayer(Player replacement) {
        if (player != null) player.removeListener(this);
        player = replacement;
        if (player == null) hideControls();
        else player.addListener(this);
    }

    void showControls(boolean takeFocus) {
        if (player == null) return;
        setVisibility(VISIBLE);
        if (takeFocus) playPause.requestFocus();
        updateControls();
        removeCallbacks(refresh);
        post(refresh);
        scheduleHide();
    }

    void hideControls() {
        removeCallbacks(hide);
        removeCallbacks(refresh);
        boolean hadFocus = hasFocus();
        setVisibility(GONE);
        if (hadFocus && video.isShown()) video.requestFocus();
    }

    void toggleControls(boolean takeFocus) {
        if (isShown()) hideControls();
        else showControls(takeFocus);
    }

    boolean handleMediaKey(KeyEvent event) {
        if (player == null || event.getAction() != KeyEvent.ACTION_DOWN) return false;
        switch (event.getKeyCode()) {
            case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE: togglePlayback(); break;
            case KeyEvent.KEYCODE_MEDIA_PLAY: player.play(); break;
            case KeyEvent.KEYCODE_MEDIA_PAUSE: player.pause(); break;
            case KeyEvent.KEYCODE_MEDIA_REWIND:
                if (player.isCommandAvailable(Player.COMMAND_SEEK_BACK)) player.seekBack();
                break;
            case KeyEvent.KEYCODE_MEDIA_FAST_FORWARD:
                if (player.isCommandAvailable(Player.COMMAND_SEEK_FORWARD)) player.seekForward();
                break;
            default: return false;
        }
        showControls(false);
        return true;
    }

    private void togglePlayback() {
        if (player.getPlaybackState() == Player.STATE_ENDED && canSeek()) player.seekTo(0);
        player.setPlayWhenReady(!player.getPlayWhenReady() || player.getPlaybackState() == Player.STATE_ENDED);
    }

    void scheduleHide() {
        removeCallbacks(hide);
        if (player != null && player.isPlaying() && openDialog == null && !scrubbing && !hasFocus()) {
            postDelayed(hide, 6500);
        }
    }

    @Override public void onEvents(Player player, Player.Events events) {
        updateControls();
        if (events.contains(Player.EVENT_IS_PLAYING_CHANGED)) scheduleHide();
    }

    private void updateControls() {
        if (player == null) return;
        boolean playing = player.getPlayWhenReady() && player.getPlaybackState() != Player.STATE_ENDED;
        setGlyph(playPause, playing ? "Pausar" : "Reproducir");
        playPause.setContentDescription(playing ? "Pausar" : "Reproducir");
        rewind.setEnabled(player.isCommandAvailable(Player.COMMAND_SEEK_BACK));
        forward.setEnabled(player.isCommandAvailable(Player.COMMAND_SEEK_FORWARD));
        progress.setEnabled(canSeek());
        int height = player.getVideoSize().height;
        quality.setText(height > 0 ? height + "p" : "Calidad");
        quality.setContentDescription(height > 0 ? "Calidad actual " + height + "p" : "Calidad");
        updateProgress();
    }

    private String playbackRate() {
        float rate = player.getPlaybackParameters().speed;
        return (rate == (int) rate ? Integer.toString((int) rate) : Float.toString(rate).replace('.', ',')) + "×";
    }

    private boolean canSeek() {
        return player != null && player.getDuration() > 0
                && player.isCommandAvailable(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM);
    }

    private void updateProgress() {
        if (player == null || scrubbing) return;
        long duration = player.getDuration();
        long current = player.getCurrentPosition();
        positionText.setText(time(current));
        durationText.setText(duration > 0 ? time(duration) : "—");
        if (duration > 0) {
            progress.setProgress((int) (PROGRESS_MAX * Math.min(current, duration) / duration));
            progress.setSecondaryProgress((int) (PROGRESS_MAX * Math.min(player.getBufferedPosition(), duration) / duration));
        } else {
            progress.setProgress(0);
            progress.setSecondaryProgress(0);
        }
    }

    void showTrackMenu(int type) {
        if (player == null) return;
        if (type == C.TRACK_TYPE_VIDEO && showHlsQualityMenu()) return;
        Player menuPlayer = player;
        TrackSelectionParameters settings = menuPlayer.getTrackSelectionParameters();
        List<TrackChoice> tracks = new ArrayList<>();
        for (Tracks.Group group : menuPlayer.getCurrentTracks().getGroups()) {
            if (group.getType() != type) continue;
            for (int i = 0; i < group.length; i++) {
                if (group.isTrackSupported(i)) tracks.add(new TrackChoice(group, i));
            }
        }
        if (type == C.TRACK_TYPE_VIDEO) {
            Collections.sort(tracks, (first, second) -> {
                int height = Integer.compare(second.format().height, first.format().height);
                return height != 0 ? height : Integer.compare(second.format().bitrate, first.format().bitrate);
            });
        }
        String title = switch (type) {
            case C.TRACK_TYPE_VIDEO -> "Calidad de imagen";
            case C.TRACK_TYPE_AUDIO -> "Idioma del audio";
            default -> "Pistas de subtítulos";
        };
        if (tracks.isEmpty()) {
            showMenu(title, type == C.TRACK_TYPE_TEXT ? "El video recibido no trae pistas. Puedes buscar en OpenSubtitles desde CC."
                            : "La fuente aún no ofrece una pista compatible.", new String[0], -1, null);
            return;
        }
        if (type == C.TRACK_TYPE_VIDEO && tracks.size() == 1) {
            boolean canAdd = player.isCurrentMediaItemSeekable() && player.getVideoSize().height > 0;
            String current = trackLabel(tracks.get(0).format(), type, 1);
            showMenu(title, "Esta fuente entrega una sola calidad.",
                    canAdd ? new String[]{current, "Añadir otro enlace"} : new String[]{current}, 0, index -> {
                        if (index == 1) addQualityLink.run();
                    });
            return;
        }
        List<String> names = new ArrayList<>();
        names.add(type == C.TRACK_TYPE_TEXT ? "Desactivados" : "Automático");
        int checked = type == C.TRACK_TYPE_TEXT && !settings.disabledTrackTypes.contains(type) ? -1 : 0;
        for (int i = 0; i < tracks.size(); i++) {
            TrackChoice track = tracks.get(i);
            String label = trackLabel(track.format(), type, i + 1);
            if (type == C.TRACK_TYPE_AUDIO && track.group.isTrackSelected(track.index)) label += " · En reproducción";
            names.add(label);
            if (type == C.TRACK_TYPE_TEXT ? track.group.isTrackSelected(track.index)
                    : settings.overrides.containsKey(track.group.getMediaTrackGroup()) && track.group.isTrackSelected(track.index)) {
                checked = i + 1;
            }
        }
        showMenu(title, null, names.toArray(new String[0]), checked, which -> {
                    if (player == menuPlayer) {
                        TrackSelectionParameters.Builder choice = player.getTrackSelectionParameters().buildUpon()
                                .clearOverridesOfType(type).setTrackTypeDisabled(type, type == C.TRACK_TYPE_TEXT && which == 0);
                        if (which > 0) {
                            TrackChoice track = tracks.get(which - 1);
                            choice.setOverrideForType(new TrackSelectionOverride(track.group.getMediaTrackGroup(), track.index));
                        }
                        TrackSelectionParameters updated = choice.build();
                        if (!updated.equals(player.getTrackSelectionParameters())) {
                            player.setTrackSelectionParameters(updated);
                            if (type == C.TRACK_TYPE_VIDEO) rebufferVideo.run();
                        }
                    }
                });
    }

    int selectedHlsQuality() {
        return hlsSelection;
    }

    private boolean showHlsQualityMenu() {
        Object manifest = player.getCurrentManifest();
        if (hlsSelection == C.INDEX_UNSET && manifest instanceof HlsManifest hls) {
            hlsVariants = hls.multivariantPlaylist.variants;
        }
        if (hlsVariants == null || hlsVariants.size() < 2) return false;
        List<Integer> indices = new ArrayList<>();
        for (int index = 0; index < hlsVariants.size(); index++) {
            if (hlsVariants.get(index).format.height > 0) indices.add(index);
        }
        if (indices.size() < 2) return false;
        Collections.sort(indices, (first, second) -> Integer.compare(hlsVariants.get(second).format.height,
                hlsVariants.get(first).format.height));
        List<String> names = new ArrayList<>();
        names.add("Automático");
        int checked = 0;
        for (int index : indices) {
            names.add(trackLabel(hlsVariants.get(index).format, C.TRACK_TYPE_VIDEO, index + 1));
            if (hlsSelection == index) checked = names.size() - 1;
        }
        showMenu("Calidad de imagen", null, names.toArray(new String[0]), checked, which -> {
                    int variant = which == 0 ? C.INDEX_UNSET : indices.get(which - 1);
                    if (variant != hlsSelection && player != null) {
                        hlsSelection = variant;
                        player.setTrackSelectionParameters(player.getTrackSelectionParameters().buildUpon()
                                .clearOverridesOfType(C.TRACK_TYPE_VIDEO).build());
                        rebufferVideo.run();
                    }
                });
        return true;
    }

    private String trackLabel(Format format, int type, int ordinal) {
        if (type == C.TRACK_TYPE_VIDEO) {
            String resolution = format.height > 0 ? format.height + "p" : "Video " + ordinal;
            return format.bitrate > 0 ? resolution + String.format(SPANISH, " · %.1f Mb/s", format.bitrate / 1_000_000f) : resolution;
        }
        String language = format.language == null || "und".equals(format.language) ? ""
                : Locale.forLanguageTag(format.language.replace('_', '-')).getDisplayLanguage(SPANISH);
        String label = format.label;
        if (label == null || label.trim().isEmpty()) label = language.trim().isEmpty() ? "Pista " + ordinal : language;
        else if (!language.trim().isEmpty() && !language.equalsIgnoreCase(label)) label = language + " · " + label;
        if (type == C.TRACK_TYPE_AUDIO && format.channelCount > 0) label += format.channelCount == 1 ? " · Mono" : format.channelCount == 2 ? " · Estéreo" : " · " + format.channelCount + " canales";
        return label;
    }

    private void showSpeedMenu() {
        float[] speeds = {.5f, .75f, 1f, 1.25f, 1.5f, 1.75f, 2f};
        String[] labels = {"0,5×", "0,75×", "1×", "1,25×", "1,5×", "1,75×", "2×"};
        int checked = 2;
        for (int i = 0; i < speeds.length; i++) if (player.getPlaybackParameters().speed == speeds[i]) checked = i;
        showMenu("Velocidad de reproducción", null, labels, checked, index -> {
            if (player != null) player.setPlaybackSpeed(speeds[index]);
        });
    }

    interface MenuAction { void select(int choice); }

    void showMenu(String title, String message, String[] options, int selected, MenuAction action) {
        open(new ExternalPlaybackMenu(getContext(), title, message, options, selected, action));
    }

    void showDialog(AlertDialog.Builder builder) {
        open(builder.create());
    }

    void showDialog(AlertDialog dialog) {
        open(dialog);
    }

    void dismissOpenDialog() {
        if (openDialog != null) openDialog.dismiss();
    }

    private void open(Dialog dialog) {
        removeCallbacks(hide);
        openDialog = dialog;
        dialog.setOnDismissListener(ignored -> {
            if (openDialog == dialog) {
                openDialog = null;
                scheduleHide();
            }
        });
        dialog.show();
    }

    private int dp(int value) {
        return Math.round(getResources().getDisplayMetrics().density * value);
    }

    private static String time(long ms) {
        long seconds = Math.max(0, ms / 1000);
        return seconds >= 3600 ? String.format(Locale.ROOT, "%d:%02d:%02d", seconds / 3600, seconds / 60 % 60, seconds % 60)
                : String.format(Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60);
    }

    private record TrackChoice(Tracks.Group group, int index) {
        Format format() { return group.getTrackFormat(index); }
    }
}

package com.snaptvnow.tv;

import android.app.AlertDialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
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
    private static final int ACCENT = 0xFF54E5D5;
    private final PlayerView video;
    private final QualityChange rebufferVideo;
    private List<HlsMultivariantPlaylist.Variant> hlsVariants;
    private int hlsSelection = C.INDEX_UNSET;
    private final SeekBar progress;
    private final TextView positionText;
    private final TextView durationText;
    private final Button playPause;
    private final Button rewind;
    private final Button forward;
    private final Button quality;
    private final Button speed;
    private final Runnable hide = this::hideControls;
    private final Runnable refresh = new Runnable() {
        @Override public void run() {
            updateProgress();
            if (isShown() && player != null) postDelayed(this, 250);
        }
    };
    private Player player;
    private boolean scrubbing;
    private AlertDialog openDialog;

    ExternalPlaybackControls(Context context, PlayerView video, Runnable subtitles,
            Runnable sync, Runnable screen, Runnable close, QualityChange rebufferVideo) {
        super(context);
        this.video = video;
        this.rebufferVideo = rebufferVideo;
        setOrientation(VERTICAL);
        setPadding(dp(10), dp(6), dp(10), dp(5));
        GradientDrawable panel = new GradientDrawable();
        panel.setColor(0xF0131E30);
        panel.setCornerRadius(dp(16));
        panel.setStroke(dp(1), 0xFF365361);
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
        timeline.addView(progress, new LayoutParams(0, dp(36), 1));
        timeline.addView(durationText);
        addView(timeline, new LayoutParams(-1, -2));

        LinearLayout transport = addControlRow();
        rewind = addButton(transport, "−10 s", "Retroceder 10 segundos", () -> player.seekBack());
        playPause = addButton(transport, "Pausa", "Pausar", this::togglePlayback);
        forward = addButton(transport, "+10 s", "Adelantar 10 segundos", () -> player.seekForward());
        addButton(transport, "Audio", "Idioma del audio", () -> showTrackMenu(C.TRACK_TYPE_AUDIO));
        addButton(transport, "CC", "Subtítulos", subtitles);

        LinearLayout settings = addControlRow();
        quality = addButton(settings, "Calidad", "Calidad", () -> showTrackMenu(C.TRACK_TYPE_VIDEO));
        addButton(settings, "Sinc.", "Sincronización", sync);
        speed = addButton(settings, "1×", "Velocidad", this::showSpeedMenu);
        addButton(settings, "Pantalla", "Pantalla", screen);
        addButton(settings, "Salir", "Salir del reproductor", close);
    }

    private LinearLayout addControlRow() {
        LinearLayout row = new LinearLayout(getContext());
        LayoutParams layout = new LayoutParams(-1, -2);
        layout.topMargin = dp(4);
        addView(row, layout);
        return row;
    }

    private TextView timeLabel() {
        TextView text = new TextView(getContext());
        text.setGravity(Gravity.CENTER);
        text.setMinWidth(dp(44));
        text.setTextColor(0xFFE6F2FD);
        text.setTextSize(12);
        return text;
    }

    private Button addButton(LinearLayout row, String text, String description, Runnable action) {
        Button button = new Button(getContext());
        button.setText(text);
        button.setContentDescription(description);
        button.setAllCaps(false);
        button.setTextSize(13);
        button.setMinimumWidth(0);
        button.setMinWidth(0);
        button.setPadding(dp(2), 0, dp(2), 0);
        button.setMaxLines(1);
        button.setTextColor(new ColorStateList(new int[][]{{android.R.attr.state_focused}, {}},
                new int[]{0xFF0B2632, Color.WHITE}));
        StateListDrawable states = new StateListDrawable();
        states.addState(new int[]{android.R.attr.state_focused}, buttonSurface(ACCENT));
        states.addState(new int[]{android.R.attr.state_pressed}, buttonSurface(0xFF3E647B));
        states.addState(new int[]{}, buttonSurface(0xFF223852));
        button.setBackground(states);
        button.setOnFocusChangeListener((view, focused) -> scheduleHide());
        button.setOnClickListener(v -> {
            if (player != null) action.run();
            scheduleHide();
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(48), 1);
        if (row.getChildCount() > 0) lp.setMarginStart(dp(4));
        row.addView(button, lp);
        return button;
    }

    private GradientDrawable buttonSurface(int color) {
        GradientDrawable shape = new GradientDrawable();
        shape.setCornerRadius(dp(8));
        shape.setColor(color);
        return shape;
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
        playPause.setText(playing ? "Pausa" : "Play");
        playPause.setContentDescription(playing ? "Pausar" : "Reproducir");
        rewind.setEnabled(player.isCommandAvailable(Player.COMMAND_SEEK_BACK));
        forward.setEnabled(player.isCommandAvailable(Player.COMMAND_SEEK_FORWARD));
        progress.setEnabled(canSeek());
        int height = player.getVideoSize().height;
        quality.setText(height > 0 ? height + "p" : "Calidad");
        quality.setContentDescription(height > 0 ? "Calidad actual " + height + "p" : "Calidad");
        float rate = player.getPlaybackParameters().speed;
        speed.setText((rate == (int) rate ? Integer.toString((int) rate) : Float.toString(rate).replace('.', ',')) + "×");
        updateProgress();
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
            showDialog(new AlertDialog.Builder(getContext()).setTitle(title)
                    .setMessage(type == C.TRACK_TYPE_TEXT ? "El video no incluye pistas de subtítulos."
                            : "La fuente aún no ofrece una pista compatible.")
                    .setPositiveButton("Cerrar", null));
            return;
        }
        if (type == C.TRACK_TYPE_VIDEO && tracks.size() == 1) {
            showDialog(new AlertDialog.Builder(getContext()).setTitle(title)
                    .setMessage(trackLabel(tracks.get(0).format(), type, 1) + " · Única calidad recibida")
                    .setPositiveButton("Cerrar", null));
            return;
        }
        List<String> names = new ArrayList<>();
        names.add(type == C.TRACK_TYPE_TEXT ? "Desactivados" : "Automático");
        int checked = type == C.TRACK_TYPE_TEXT && !settings.disabledTrackTypes.contains(type) ? -1 : 0;
        for (int i = 0; i < tracks.size(); i++) {
            TrackChoice track = tracks.get(i);
            names.add(trackLabel(track.format(), type, i + 1));
            if (type == C.TRACK_TYPE_TEXT ? track.group.isTrackSelected(track.index)
                    : settings.overrides.containsKey(track.group.getMediaTrackGroup()) && track.group.isTrackSelected(track.index)) {
                checked = i + 1;
            }
        }
        showDialog(new AlertDialog.Builder(getContext()).setTitle(title)
                .setSingleChoiceItems(names.toArray(new String[0]), checked, (dialog, which) -> {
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
                            if (type == C.TRACK_TYPE_VIDEO) rebufferVideo.reload(false);
                        }
                    }
                    dialog.dismiss();
                }).setNegativeButton("Cerrar", null));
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
        showDialog(new AlertDialog.Builder(getContext()).setTitle("Calidad de imagen")
                .setSingleChoiceItems(names.toArray(new String[0]), checked, (dialog, which) -> {
                    int variant = which == 0 ? C.INDEX_UNSET : indices.get(which - 1);
                    if (variant != hlsSelection && player != null) {
                        hlsSelection = variant;
                        player.setTrackSelectionParameters(player.getTrackSelectionParameters().buildUpon()
                                .clearOverridesOfType(C.TRACK_TYPE_VIDEO).build());
                        rebufferVideo.reload(true);
                    }
                    dialog.dismiss();
                }).setNegativeButton("Cerrar", null));
        return true;
    }

    interface QualityChange {
        void reload(boolean hls);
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
        showDialog(new AlertDialog.Builder(getContext()).setTitle("Velocidad de reproducción")
                .setSingleChoiceItems(labels, checked, (dialog, index) -> {
                    if (player != null) player.setPlaybackSpeed(speeds[index]);
                    dialog.dismiss();
                }).setNegativeButton("Cerrar", null));
    }

    void showDialog(AlertDialog.Builder builder) {
        removeCallbacks(hide);
        AlertDialog dialog = builder.create();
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

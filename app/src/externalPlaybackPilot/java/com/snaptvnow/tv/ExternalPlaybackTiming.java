package com.snaptvnow.tv;

import android.os.Handler;

import androidx.media3.common.C;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.exoplayer.ExoPlaybackException;
import androidx.media3.exoplayer.ForwardingRenderer;
import androidx.media3.exoplayer.Renderer;
import androidx.media3.exoplayer.RenderersFactory;
import androidx.media3.exoplayer.audio.AudioRendererEventListener;
import androidx.media3.exoplayer.metadata.MetadataOutput;
import androidx.media3.exoplayer.text.TextOutput;
import androidx.media3.exoplayer.video.VideoRendererEventListener;

/** Keeps the audio clock intact and moves the video and caption render times relative to it. */
@UnstableApi
final class ExternalPlaybackTiming implements RenderersFactory {
    private final RenderersFactory delegate;
    private volatile long audioDelayUs;
    private volatile long captionDelayUs;

    ExternalPlaybackTiming(RenderersFactory delegate) {
        this.delegate = delegate;
    }

    void setDelays(int audioDelayMs, int captionDelayMs) {
        audioDelayUs = audioDelayMs * 1000L;
        captionDelayUs = captionDelayMs * 1000L;
    }

    @Override public Renderer[] createRenderers(Handler handler, VideoRendererEventListener video,
            AudioRendererEventListener audio, TextOutput text, MetadataOutput metadata) {
        Renderer[] renderers = delegate.createRenderers(handler, video, audio, text, metadata);
        for (int i = 0; i < renderers.length; i++) {
            int type = renderers[i].getTrackType();
            if (type == C.TRACK_TYPE_VIDEO || type == C.TRACK_TYPE_TEXT) {
                renderers[i] = new TimedRenderer(renderers[i], type);
            }
        }
        return renderers;
    }

    private final class TimedRenderer extends ForwardingRenderer {
        private final int type;

        TimedRenderer(Renderer renderer, int type) {
            super(renderer);
            this.type = type;
        }

        private long renderPosition(long positionUs) {
            long offsetUs = type == C.TRACK_TYPE_TEXT ? audioDelayUs - captionDelayUs : audioDelayUs;
            return positionUs + offsetUs;
        }

        @Override public void render(long positionUs, long elapsedRealtimeUs) throws ExoPlaybackException {
            super.render(renderPosition(positionUs), elapsedRealtimeUs);
        }

        @Override public long getDurationToProgressUs(long positionUs, long elapsedRealtimeUs) {
            return super.getDurationToProgressUs(renderPosition(positionUs), elapsedRealtimeUs);
        }
    }
}

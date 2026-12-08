package com.snaptvnow.tv;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;

/** Draws the playback symbols at the control's density, independent of the device font. */
final class ExternalPlaybackGlyph extends Drawable {
    private final Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final String symbol;
    private final int size;

    ExternalPlaybackGlyph(String symbol, int size, int color) {
        this.symbol = symbol;
        this.size = size;
        ink.setColor(color);
        ink.setStrokeWidth(1.65f);
        ink.setStrokeCap(Paint.Cap.ROUND);
        ink.setStrokeJoin(Paint.Join.ROUND);
    }

    boolean is(String name) { return symbol.equals(name); }

    @Override public int getIntrinsicWidth() { return size; }
    @Override public int getIntrinsicHeight() { return size; }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    @Override public void setAlpha(int alpha) { ink.setAlpha(alpha); }
    @Override public void setColorFilter(ColorFilter filter) { ink.setColorFilter(filter); invalidateSelf(); }

    @Override public void draw(Canvas canvas) {
        canvas.save();
        canvas.translate(getBounds().left, getBounds().top);
        canvas.scale(getBounds().width() / 24f, getBounds().height() / 24f);
        ink.setStyle(Paint.Style.STROKE);
        switch (symbol) {
            case "Pausar":
                ink.setStyle(Paint.Style.FILL);
                canvas.drawRoundRect(6.5f, 4, 10, 20, 1, 1, ink);
                canvas.drawRoundRect(14, 4, 17.5f, 20, 1, 1, ink);
                break;
            case "Reproducir":
                ink.setStyle(Paint.Style.FILL);
                Path play = new Path();
                play.moveTo(7, 4);
                play.lineTo(20, 12);
                play.lineTo(7, 20);
                play.close();
                canvas.drawPath(play, ink);
                break;
            case "Retroceder": drawSkip(canvas, false); break;
            case "Adelantar": drawSkip(canvas, true); break;
            case "Audio":
                canvas.drawLine(4, 10, 4, 14, ink);
                canvas.drawLine(8, 6, 8, 18, ink);
                canvas.drawLine(12, 3, 12, 21, ink);
                canvas.drawLine(16, 7, 16, 17, ink);
                canvas.drawLine(20, 10, 20, 14, ink);
                break;
            case "CC":
                canvas.drawRoundRect(2, 5, 22, 19, 3, 3, ink);
                canvas.drawArc(5.7f, 9, 11.5f, 15, 45, 270, false, ink);
                canvas.drawArc(12.5f, 9, 18.3f, 15, 45, 270, false, ink);
                break;
            case "Más":
                ink.setStyle(Paint.Style.FILL);
                for (int x = 5; x <= 19; x += 7) canvas.drawCircle(x, 12, 1.8f, ink);
                break;
            default:
                canvas.drawLine(6, 6, 18, 18, ink);
                canvas.drawLine(18, 6, 6, 18, ink);
                break;
        }
        canvas.restore();
    }

    private void drawSkip(Canvas canvas, boolean forward) {
        canvas.save();
        if (forward) {
            canvas.translate(24, 0);
            canvas.scale(-1, 1);
        }
        canvas.drawArc(new RectF(4, 4, 20, 20), 218, 299, false, ink);
        canvas.drawLine(4, 4, 4, 10, ink);
        canvas.drawLine(4, 10, 10, 10, ink);
        canvas.restore();
        ink.setStyle(Paint.Style.FILL);
        ink.setTextAlign(Paint.Align.CENTER);
        ink.setTextSize(7.1f);
        canvas.drawText("10", 12, 14, ink);
    }
}

package com.gurt.keyboard;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.MotionEvent;
import android.view.View;

/** The switch, slider and row icons of the settings screen. */
class Widgets {
    private static final int BLUE = 0xFF0A84FF, GREEN = 0xFF34C759, OFF = 0xFF50535B;

    interface OnSwitch { void changed(boolean on); }
    interface OnSlide { void changed(int value); }

    static class Toggle extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final float dp = getResources().getDisplayMetrics().density;
        private boolean on;
        private float at; // 0 is off, 1 is on
        private ValueAnimator moving;

        Toggle(Context context, boolean on, OnSwitch listener) {
            super(context);
            this.on = on;
            at = on ? 1 : 0;
            setOnClickListener(v -> {
                this.on = !this.on;
                listener.changed(this.on);
                if (moving != null) moving.cancel();
                moving = ValueAnimator.ofFloat(at, this.on ? 1 : 0);
                moving.setDuration(180);
                moving.addUpdateListener(a -> {
                    at = (float) a.getAnimatedValue();
                    invalidate();
                });
                moving.start();
            });
        }

        @Override
        protected void onMeasure(int w, int h) {
            setMeasuredDimension(Math.round(54 * dp), Math.round(32 * dp));
        }

        @Override
        protected void onDraw(Canvas canvas) {
            paint.setColor(mix(OFF, GREEN, at));
            canvas.drawRoundRect(new RectF(0, 0, getWidth(), getHeight()), 16 * dp, 16 * dp, paint);
            float left = 2 * dp + at * (getWidth() - 34 * dp);
            paint.setColor(0xFFFFFFFF);
            canvas.drawRoundRect(new RectF(left, 2 * dp, left + 30 * dp, 30 * dp), 14 * dp, 14 * dp, paint);
        }

        private static int mix(int a, int b, float t) {
            int out = 0;
            for (int shift = 0; shift < 32; shift += 8) {
                int from = a >>> shift & 255, to = b >>> shift & 255;
                out |= Math.round(from + (to - from) * t) << shift;
            }
            return out;
        }
    }

    static class Slider extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final float dp = getResources().getDisplayMetrics().density;
        private final int min, max, step;
        private final OnSlide listener;
        private int value;

        Slider(Context context, int min, int max, int step, int value, OnSlide listener) {
            super(context);
            this.min = min;
            this.max = max;
            this.step = step;
            this.value = Math.max(min, Math.min(max, value));
            this.listener = listener;
        }

        @Override
        protected void onMeasure(int w, int h) {
            setMeasuredDimension(MeasureSpec.getSize(w), Math.round(36 * dp));
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float y = getHeight() / 2f, start = 19 * dp, end = getWidth() - 19 * dp;
            float x = start + (end - start) * (value - min) / (max - min);
            paint.setColor(OFF);
            canvas.drawRoundRect(new RectF(0, y - 3 * dp, getWidth(), y + 3 * dp), 3 * dp, 3 * dp, paint);
            paint.setColor(BLUE);
            canvas.drawRoundRect(new RectF(0, y - 3 * dp, x, y + 3 * dp), 3 * dp, 3 * dp, paint);
            paint.setColor(0xFFFFFFFF);
            canvas.drawRoundRect(new RectF(x - 19 * dp, y - 12 * dp, x + 19 * dp, y + 12 * dp),
                    12 * dp, 12 * dp, paint);
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            if (e.getAction() == MotionEvent.ACTION_CANCEL) return true;
            // Keep the page from scrolling while the knob is held.
            getParent().requestDisallowInterceptTouchEvent(true);
            float part = (e.getX() - 19 * dp) / (getWidth() - 38 * dp);
            int next = min + Math.round(Math.max(0, Math.min(1, part)) * (max - min) / step) * step;
            if (next != value) {
                value = next;
                listener.changed(value);
                invalidate();
            }
            return true;
        }
    }

    /** A rounded coloured square with a white symbol. */
    static class Icon extends View {
        static final int GLOBE = 0, GEAR = 1, WAVES = 2, LETTERS = 3, SMILE = 4, CLIP = 5, SOUND = 6, DOTS = 7;

        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final float dp = getResources().getDisplayMetrics().density;
        private final int kind, top, bottom;

        Icon(Context context, int kind, int top, int bottom) {
            super(context);
            this.kind = kind;
            this.top = top;
            this.bottom = bottom;
        }

        @Override
        protected void onMeasure(int w, int h) {
            setMeasuredDimension(Math.round(32 * dp), Math.round(32 * dp));
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float size = getWidth();
            paint.setStyle(Paint.Style.FILL);
            paint.setShader(new LinearGradient(0, 0, 0, size, top, bottom, Shader.TileMode.CLAMP));
            canvas.drawRoundRect(new RectF(0, 0, size, size), 8 * dp, 8 * dp, paint);
            paint.setShader(null);
            paint.setColor(0xFFFFFFFF);
            canvas.translate(size / 2, size / 2);
            canvas.scale(dp, dp);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(1.8f);
            paint.setStrokeCap(Paint.Cap.ROUND);
            Path p = new Path();
            switch (kind) {
                case GLOBE:
                    p.addCircle(0, 0, 9, Path.Direction.CW);
                    p.addOval(new RectF(-4, -9, 4, 9), Path.Direction.CW);
                    p.moveTo(-9, 0);
                    p.lineTo(9, 0);
                    break;
                case GEAR:
                    p.addCircle(0, 0, 4.5f, Path.Direction.CW);
                    for (int i = 0; i < 8; i++) {
                        float x = (float) Math.cos(i * Math.PI / 4), y = (float) Math.sin(i * Math.PI / 4);
                        p.moveTo(x * 6.5f, y * 6.5f);
                        p.lineTo(x * 9, y * 9);
                    }
                    break;
                case WAVES:
                    canvas.drawArc(new RectF(-10, -6, 10, 14), 225, 90, false, paint);
                    canvas.drawArc(new RectF(-6, -2, 6, 10), 225, 90, false, paint);
                    p.addCircle(0, 5, 1, Path.Direction.CW);
                    break;
                case LETTERS:
                    paint.setStyle(Paint.Style.FILL);
                    paint.setTextSize(10);
                    paint.setTextAlign(Paint.Align.CENTER);
                    canvas.drawText("ABC", 0, 3.5f, paint);
                    break;
                case SMILE:
                    p.addCircle(0, 0, 9, Path.Direction.CW);
                    p.addCircle(-3, -2.5f, .7f, Path.Direction.CW);
                    p.addCircle(3, -2.5f, .7f, Path.Direction.CW);
                    p.moveTo(-4, 2.5f);
                    p.quadTo(0, 7, 4, 2.5f);
                    break;
                case CLIP:
                    p.addRoundRect(new RectF(-6.5f, -7, 6.5f, 9), 2, 2, Path.Direction.CW);
                    p.addRect(-3, -9, 3, -6, Path.Direction.CW);
                    break;
                case SOUND:
                    p.moveTo(-8, -3);
                    p.lineTo(-4, -3);
                    p.lineTo(1, -8);
                    p.lineTo(1, 8);
                    p.lineTo(-4, 3);
                    p.lineTo(-8, 3);
                    p.close();
                    canvas.drawArc(new RectF(-3, -6, 9, 6), -45, 90, false, paint);
                    break;
                default:
                    for (int i = -1; i <= 1; i++) p.addCircle(i * 6, 0, 1, Path.Direction.CW);
            }
            canvas.drawPath(p, paint);
        }
    }
}

package com.ash.attendance;

import android.graphics.LinearGradient;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * UI surfaces, typography helpers, custom vector icons, and minimal data-viz primitives.
 * Uses crisp tonal layering and 1dp hairline borders instead of heavy gradients or blur effects.
 */
final class Glass {
    private Glass() { }

    static int BASE = 0xFF0C0E13;
    static boolean dark = true;

    /** Shared shape tokens. */
    static final float RADIUS_CARD = 16, RADIUS_SHEET = 20, RADIUS_CONTROL = 12, RADIUS_TAG = 8, RADIUS_PILL = 99;
    static final int IC_ATTENDANCE = 0, IC_CAMPUS = 1, IC_FEEDBACK = 2,
            IC_REFRESH = 3, IC_MORE = 4, IC_CLOSE = 5, IC_BACK = 6,
            IC_CHEVRON_DOWN = 7, IC_CHEVRON_RIGHT = 8, IC_CHECK = 9, IC_SEARCH = 10;

    static int dp(Context c, float v) { return Math.round(v * c.getResources().getDisplayMetrics().density); }

    static final int SMALL = 0, LARGE = 1, LIFT = 2, TINT = 3, SOFT = 4;

    /** Tonal control surface (buttons, chips, segments). */
    static Drawable surface(Context c, float radiusDp) { return new Shape(c, SMALL, radiusDp, 0, false); }

    /** Elevated card surface. */
    static Drawable card(Context c, float radiusDp) { return new Shape(c, LARGE, radiusDp, 0, false); }

    /** Solid accent-filled button or selected chip. */
    static Drawable selected(Context c, float radiusDp, int accent) { return tinted(c, radiusDp, accent); }

    /** Solid coloured surface. */
    static Drawable tinted(Context c, float radiusDp, int color) { return new Shape(c, TINT, radiusDp, color, false); }

    /** Raised active segment pill inside a segmented control track. */
    static Drawable lift(Context c, float radiusDp) { return new Shape(c, LIFT, radiusDp, 0, false); }

    /** Soft accent wash (used for active navigation indicator & subtle selections). */
    static Drawable selection(Context c, int accent) { return new Shape(c, SOFT, RADIUS_PILL, accent, false); }

    /** Clean rounded form field surface for EditText inputs. */
    static Drawable input(Context c) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(dark ? 0xFF1A1D26 : 0xFFF5F6FA);
        g.setCornerRadius(dp(c, 10));
        g.setStroke(Math.max(1, dp(c, 1)), dark ? 0xFF2B3040 : 0xFFD5DAE6);
        return g;
    }

    /** Card highlights are computed only when bounds change. */
    static final class Shape extends Drawable {
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint border = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint shadow = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        private final RectF box = new RectF();
        private final float radius, stroke, blur, dy;
        private final int fillColor, borderColor, shadowColor;
        private final boolean glass, night;

        Shape(Context c, int kind, float radiusDp, int color, boolean flat) {
            glass = kind == LARGE || kind == LIFT;
            night = dark;
            radius = dp(c, radiusDp);
            stroke = Math.max(1f, dp(c, 1));
            float density = c.getResources().getDisplayMetrics().density;
            int fc, bc, sc = 0;
            float bl = 10, off = 2;
            if (dark) {
                switch (kind) {
                    case LIFT:
                        fc = 0xFF252A38; bc = 0xFF353B4F; sc = 0x28000000; bl = 6; off = 1;
                        break;
                    case SOFT:
                        fc = withAlpha(color, 0x24); bc = withAlpha(color, 0x45);
                        break;
                    case TINT:
                        fc = color; bc = withAlpha(0xFFFFFFFF, 0x1A);
                        break;
                    case LARGE:
                        fc = 0xFF14161D; bc = 0xFF232735;
                        break;
                    default: // SMALL
                        fc = 0xFF1B1E28; bc = 0xFF2B3040;
                        break;
                }
            } else {
                switch (kind) {
                    case LIFT:
                        fc = 0xFFFFFFFF; bc = 0xFFDCE1EC; sc = 0x120F172A; bl = 6; off = 1;
                        break;
                    case SOFT:
                        fc = withAlpha(color, 0x18); bc = withAlpha(color, 0x36);
                        break;
                    case TINT:
                        fc = color; bc = 0x00000000;
                        break;
                    case LARGE:
                        fc = 0xFFFFFFFF; bc = 0xFFE3E7F0; sc = flat ? 0 : 0x0D0F172A;
                        break;
                    default: // SMALL
                        fc = 0xFFECEEF4; bc = 0xFFDCE1EC;
                        break;
                }
            }
            fillColor = fc;
            borderColor = bc;
            shadowColor = sc;
            blur = bl * density;
            dy = off * density;

            fill.setColor(fillColor);
            border.setStyle(Paint.Style.STROKE);
            border.setStrokeWidth(stroke);
            border.setColor(borderColor);
            shadow.setColor(Color.BLACK);
        }

        @Override protected void onBoundsChange(Rect bounds) {
            if (!glass || bounds.isEmpty()) return;
            fill.setShader(new LinearGradient(bounds.left, bounds.top, bounds.right, bounds.bottom,
                    night ? 0xDA282B33 : 0xF6FFFFFF, night ? 0xCB111319 : 0xCFF8FAFF, Shader.TileMode.CLAMP));
            border.setShader(new LinearGradient(0, bounds.top, 0, bounds.bottom,
                    night ? 0x48FFFFFF : 0xFFFFFFFF, night ? 0x12FFFFFF : 0x28778196, Shader.TileMode.CLAMP));
        }

        private float corner() { return Math.min(radius, Math.min(box.width(), box.height()) / 2f); }

        @Override
        public void draw(Canvas c) {
            box.set(getBounds());
            float r = corner();
            if (Build.VERSION.SDK_INT >= 28 && Color.alpha(shadowColor) != 0) {
                path.reset();
                path.addRoundRect(box, r, r, Path.Direction.CW);
                c.save();
                c.clipOutPath(path);
                shadow.setShadowLayer(blur, 0, dy, shadowColor);
                c.drawRoundRect(box, r, r, shadow);
                c.restore();
            }
            c.drawRoundRect(box, r, r, fill);
            if (Color.alpha(borderColor) != 0) {
                float h = stroke / 2f;
                box.inset(h, h);
                c.drawRoundRect(box, Math.max(0, r - h), Math.max(0, r - h), border);
            }
        }

        @Override public void setAlpha(int a) { fill.setAlpha(a * Color.alpha(fillColor) / 255); }
        @Override public void setColorFilter(ColorFilter f) { }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    /** Clean modal sheet surface for dialogs. */
    static Drawable sheet(Context c) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(dark ? 0xFF161822 : 0xFFFFFFFF);
        g.setCornerRadius(dp(c, RADIUS_SHEET));
        g.setStroke(Math.max(1, dp(c, 1)), dark ? 0xFF282D3D : 0xFFE3E7F0);
        return g;
    }

    /** Compact status tag: subtly tinted fill with a crisp hairline border. */
    static Drawable pill(Context c, int color) { return tag(c, color, RADIUS_TAG); }

    static Drawable tag(Context c, int color, float radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(withAlpha(color, dark ? 0x20 : 0x16));
        g.setCornerRadius(dp(c, radiusDp));
        g.setStroke(Math.max(1, dp(c, 1)), withAlpha(color, dark ? 0x40 : 0x33));
        return g;
    }

    /** Plain round dot for secure-connection and status markers. */
    static Drawable dot(Context c, int color, float sizeDp) {
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(color);
        int size = dp(c, sizeDp);
        g.setSize(size, size);
        return g;
    }

    /** Hairline separator. */
    static Drawable divider(Context c) {
        return new ColorDrawable(dark ? 0xFF232735 : 0xFFE6EAF2);
    }

    /** Crisp Canvas-drawn line icons so controls never rely on inconsistent font glyphs. */
    static Drawable icon(Context c, int kind, int color, float sizeDp) {
        return new Icon(c, kind, color, dp(c, sizeDp));
    }

    static final class Icon extends Drawable {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        private final RectF arc = new RectF();
        private final int kind, size;

        Icon(Context c, int kind, int color, int size) {
            this.kind = kind;
            this.size = size;
            float stroke = Math.max(dp(c, 1.5f), size * 0.085f);
            p.setColor(color);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(stroke);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeJoin(Paint.Join.ROUND);
        }

        @Override public int getIntrinsicWidth() { return size; }
        @Override public int getIntrinsicHeight() { return size; }
        void setColor(int color) { p.setColor(color); }
        @Override public void setAlpha(int a) { p.setAlpha(a); }
        @Override public void setColorFilter(ColorFilter f) { p.setColorFilter(f); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }

        @Override
        public void draw(Canvas c) {
            Rect b = getBounds();
            if (b.isEmpty()) b.set(0, 0, size, size);
            float s = Math.min(b.width(), b.height());
            if (s <= 0) return;
            float l = b.left + (b.width() - s) / 2f, t = b.top + (b.height() - s) / 2f;
            c.save();
            c.translate(l, t);
            float pad = s * 0.17f, right = s - pad, bottom = s - pad, r = s * 0.14f;
            float top = pad + s * 0.04f;
            switch (kind) {
                case IC_CAMPUS:
                    c.drawRoundRect(pad, top + s * 0.10f, right, bottom, r, r, p);
                    c.drawLine(pad, top + s * 0.30f, right, top + s * 0.30f, p);
                    c.drawLine(s * 0.40f, top + s * 0.30f, s * 0.40f, bottom, p);
                    c.drawLine(s * 0.62f, top + s * 0.30f, s * 0.62f, bottom, p);
                    break;
                case IC_FEEDBACK:
                    c.drawRoundRect(pad, top, right, bottom - s * 0.13f, r, r, p);
                    path.reset();
                    path.moveTo(s * 0.32f, bottom - s * 0.13f);
                    path.lineTo(s * 0.32f, bottom);
                    path.lineTo(s * 0.50f, bottom - s * 0.13f);
                    c.drawPath(path, p);
                    p.setStyle(Paint.Style.FILL);
                    c.drawCircle(s * 0.36f, s * 0.46f, s * 0.035f, p);
                    c.drawCircle(s * 0.50f, s * 0.46f, s * 0.035f, p);
                    c.drawCircle(s * 0.64f, s * 0.46f, s * 0.035f, p);
                    p.setStyle(Paint.Style.STROKE);
                    break;
                case IC_REFRESH:
                    arc.set(s * 0.20f, s * 0.20f, s * 0.80f, s * 0.80f);
                    c.drawArc(arc, -45f, 295f, false, p);
                    path.reset();
                    path.moveTo(s * 0.62f, s * 0.24f);
                    path.lineTo(s * 0.78f, s * 0.24f);
                    path.lineTo(s * 0.78f, s * 0.40f);
                    c.drawPath(path, p);
                    break;
                case IC_MORE:
                    p.setStyle(Paint.Style.FILL);
                    float dotR = s * 0.065f;
                    c.drawCircle(s * 0.50f, s * 0.26f, dotR, p);
                    c.drawCircle(s * 0.50f, s * 0.50f, dotR, p);
                    c.drawCircle(s * 0.50f, s * 0.74f, dotR, p);
                    p.setStyle(Paint.Style.STROKE);
                    break;
                case IC_CLOSE:
                    c.drawLine(s * 0.26f, s * 0.26f, s * 0.74f, s * 0.74f, p);
                    c.drawLine(s * 0.74f, s * 0.26f, s * 0.26f, s * 0.74f, p);
                    break;
                case IC_BACK:
                    path.reset();
                    path.moveTo(s * 0.60f, s * 0.24f);
                    path.lineTo(s * 0.34f, s * 0.50f);
                    path.lineTo(s * 0.60f, s * 0.76f);
                    c.drawPath(path, p);
                    break;
                case IC_CHEVRON_DOWN:
                    path.reset();
                    path.moveTo(s * 0.25f, s * 0.38f);
                    path.lineTo(s * 0.50f, s * 0.63f);
                    path.lineTo(s * 0.75f, s * 0.38f);
                    c.drawPath(path, p);
                    break;
                case IC_CHEVRON_RIGHT:
                    path.reset();
                    path.moveTo(s * 0.38f, s * 0.25f);
                    path.lineTo(s * 0.63f, s * 0.50f);
                    path.lineTo(s * 0.38f, s * 0.75f);
                    c.drawPath(path, p);
                    break;
                case IC_CHECK:
                    path.reset();
                    path.moveTo(s * 0.22f, s * 0.52f);
                    path.lineTo(s * 0.42f, s * 0.72f);
                    path.lineTo(s * 0.78f, s * 0.30f);
                    c.drawPath(path, p);
                    break;
                case IC_SEARCH:
                    c.drawCircle(s * 0.44f, s * 0.44f, s * 0.23f, p);
                    c.drawLine(s * 0.61f, s * 0.61f, s * 0.78f, s * 0.78f, p);
                    break;
                default: // IC_ATTENDANCE: calendar with tick
                    c.drawRoundRect(pad, top + s * 0.07f, right, bottom, r, r, p);
                    c.drawLine(pad, top + s * 0.27f, right, top + s * 0.27f, p);
                    c.drawLine(s * 0.34f, top, s * 0.34f, top + s * 0.13f, p);
                    c.drawLine(s * 0.66f, top, s * 0.66f, top + s * 0.13f, p);
                    path.reset();
                    path.moveTo(s * 0.33f, s * 0.57f);
                    path.lineTo(s * 0.45f, s * 0.69f);
                    path.lineTo(s * 0.68f, s * 0.45f);
                    c.drawPath(path, p);
                    break;
            }
            c.restore();
        }
    }

    static int withAlpha(int color, int alpha) { return (color & 0x00FFFFFF) | (alpha << 24); }

    static Typeface light() { return Typeface.DEFAULT; }

    static Typeface medium() { return Typeface.create("sans-serif-medium", Typeface.NORMAL); }

    static Typeface semibold() { return Typeface.create("sans-serif", Typeface.BOLD); }

    /** Enables tabular figures so percentages, counts, and GPAs align cleanly. */
    static TextView tnum(TextView tv) {
        tv.setFontFeatureSettings("tnum");
        return tv;
    }

    /** Crisp tactile press feedback without bouncy overshoot. */
    static void pressable(View v) {
        v.setOnTouchListener((x, e) -> {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    x.animate().alpha(0.76f).scaleX(0.985f).scaleY(0.985f)
                            .setInterpolator(new DecelerateInterpolator()).setDuration(70).start();
                    break;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    x.animate().alpha(1f).scaleX(1f).scaleY(1f)
                            .setInterpolator(new DecelerateInterpolator()).setDuration(140).start();
                    break;
                default:
                    break;
            }
            return false;
        });
    }

    /** Subtle fade-in for fresh content; no sluggish staggered bouncing. */
    static void enter(ViewGroup parent) {
        parent.animate().cancel();
        parent.setAlpha(0.82f);
        parent.animate().alpha(1f).setDuration(105).setInterpolator(new DecelerateInterpolator(1.4f)).start();
    }

    /** Sets the formatted percentage immediately without spinning from zero on every tab switch. */
    static void countUp(final TextView tv, double to, int color) {
        tnum(tv);
        tv.setTextColor(color);
        tv.setText(String.format("%.2f%%", to));
    }

    // ---------------------------------------------------------------------------------------------------

    /** Static accent behind the translucent cards. */
    static final class Backdrop extends View {
        private final Paint wash = new Paint();
        Backdrop(Context c) { super(c); }
        @Override protected void onSizeChanged(int w, int h, int oldW, int oldH) {
            if (w > 0) wash.setShader(new RadialGradient(w * .95f, 0, w * 1.15f,
                    withAlpha(MainActivity.ACCENT, dark ? 35 : 26), withAlpha(MainActivity.ACCENT, 0), Shader.TileMode.CLAMP));
        }
        @Override protected void onDraw(Canvas c) { c.drawColor(BASE); c.drawPaint(wash); }
    }

    // ---------------------------------------------------------------------------------------------------

    /** Circular progress with tabular percentage in the middle. */
    static final class Ring extends View {
        private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG), arc = new Paint(Paint.ANTI_ALIAS_FLAG),
                label = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF box = new RectF();
        private float shown;
        private int color = 0xFF22C55E;

        Ring(Context c) { this(c, 7, 19); }

        Ring(Context c, float strokeDp, float labelSp) {
            super(c);
            float stroke = dp(c, strokeDp);
            track.setStyle(Paint.Style.STROKE);
            track.setStrokeWidth(stroke);
            track.setColor(dark ? 0x1AFFFFFF : 0x140F172A);
            arc.setStyle(Paint.Style.STROKE);
            arc.setStrokeWidth(stroke);
            arc.setStrokeCap(Paint.Cap.ROUND);
            label.setTextAlign(Paint.Align.CENTER);
            label.setColor(MainActivity.TXT);
            label.setTypeface(semibold());
            label.setFontFeatureSettings("tnum");
            label.setTextSize(dp(c, labelSp));
        }

        void set(double pct, int col) {
            color = col;
            arc.setColor(color);
            shown = (float) pct;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas c) {
            float pad = track.getStrokeWidth() / 2f + dp(getContext(), 2);
            box.set(pad, pad, getWidth() - pad, getHeight() - pad);
            c.drawArc(box, 0, 360, false, track);
            arc.setColor(color);
            c.drawArc(box, -90, 360f * Math.min(shown, 100f) / 100f, false, arc);
            float y = getHeight() / 2f - (label.descent() + label.ascent()) / 2f;
            c.drawText(String.format("%.1f%%", shown), getWidth() / 2f, y, label);
        }
    }

    // ---------------------------------------------------------------------------------------------------

    /** Crisp progress bar with a 75% target marker. */
    static final class Bar extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        private float shown;
        private int color = 0xFF22C55E;
        private final float tick;

        Bar(Context c, float tickPct) {
            super(c);
            tick = tickPct;
        }

        void set(double pct, int col) {
            color = col;
            shown = (float) pct;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight(), rad = h / 2f;
            p.setColor(dark ? 0x16FFFFFF : 0x120F172A);
            r.set(0, 0, w, h);
            c.drawRoundRect(r, rad, rad, p);
            float fw = shown <= 0 ? 0 : Math.max(h, w * Math.min(shown, 100f) / 100f);
            if (fw > 0) {
                p.setColor(color);
                r.set(0, 0, fw, h);
                c.drawRoundRect(r, rad, rad, p);
            }
            p.setColor(dark ? 0x80FFFFFF : 0x550F172A);
            float x = w * tick / 100f;
            float half = Math.max(1f, dp(getContext(), 0.75f));
            c.drawRect(x - half, 0, x + half, h, p);
        }
    }

    // ---------------------------------------------------------------------------------------------------

    /** Icon view backed by Glass.Icon. */
    static final class IconView extends View {
        private final Icon icon;

        IconView(Context c, int kind, int color) {
            this(c, kind, color, 20);
        }

        IconView(Context c, int kind, int color, float sizeDp) {
            super(c);
            icon = new Icon(c, kind, color, dp(c, sizeDp));
        }

        void setColor(int color) {
            icon.setColor(color);
            invalidate();
        }

        @Override protected void onDraw(Canvas c) {
            icon.setBounds(0, 0, getWidth(), getHeight());
            icon.draw(c);
        }
    }

    /** Crisp icon button with a subtle tonal rounded-square surface. */
    static FrameLayout iconButton(Context c, int kind, int color, String description, View.OnClickListener onClick) {
        FrameLayout btn = new FrameLayout(c);
        btn.setContentDescription(description);
        btn.setBackground(surface(c, RADIUS_CONTROL));
        IconView iv = new IconView(c, kind, color, 19);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(dp(c, 20), dp(c, 20), Gravity.CENTER);
        btn.addView(iv, lp);
        btn.setOnClickListener(onClick);
        pressable(btn);
        return btn;
    }

    /**
     * Clean docked bottom navigation bar with a subtle top hairline and soft active pill indicator.
     * Avoids floating over scrolled content and clipping cards behind rounded corners.
     */
    static final class NavBar extends LinearLayout {
        private final LinearLayout row;
        private final View divider;
        private final java.util.List<FrameLayout> indicators = new java.util.ArrayList<>();
        private final java.util.List<IconView> icons = new java.util.ArrayList<>();
        private final java.util.List<TextView> labels = new java.util.ArrayList<>();
        private int sel;

        NavBar(Context c, float unused) {
            super(c);
            setOrientation(VERTICAL);
            setBackgroundColor(dark ? 0xFF101218 : 0xFFFFFFFF);
            divider = new View(c);
            divider.setBackgroundColor(dark ? 0xFF212533 : 0xFFE3E7F0);
            addView(divider, new LayoutParams(-1, Math.max(1, dp(c, 1))));
            row = new LinearLayout(c);
            row.setOrientation(HORIZONTAL);
            row.setPadding(dp(c, 8), dp(c, 6), dp(c, 8), dp(c, 6));
            addView(row, new LayoutParams(-1, -2));
        }

        void setSource(View src, View hide) { /* kept for compatibility; docked bar needs no live blur */ }

        void setBottomInset(int bottomPx) {
            Context c = getContext();
            row.setPadding(dp(c, 8), dp(c, 6), dp(c, 8), dp(c, 6) + bottomPx);
        }

        void add(String label, int kind, View.OnClickListener onClick) {
            Context c = getContext();
            LinearLayout item = new LinearLayout(c);
            item.setOrientation(VERTICAL);
            item.setGravity(Gravity.CENTER);
            item.setPadding(0, dp(c, 4), 0, dp(c, 4));

            FrameLayout pill = new FrameLayout(c);
            IconView icon = new IconView(c, kind, MainActivity.DIM, 20);
            pill.addView(icon, new FrameLayout.LayoutParams(dp(c, 20), dp(c, 20), Gravity.CENTER));
            item.addView(pill, new LinearLayout.LayoutParams(dp(c, 56), dp(c, 30)));

            TextView t = new TextView(c);
            t.setText(label);
            t.setTextSize(11);
            t.setTypeface(medium());
            t.setTextColor(MainActivity.DIM);
            t.setIncludeFontPadding(false);
            t.setGravity(Gravity.CENTER);
            t.setPadding(0, dp(c, 4), 0, 0);
            item.addView(t);

            item.setOnClickListener(onClick);
            pressable(item);
            row.addView(item, new LinearLayout.LayoutParams(0, -2, 1));
            indicators.add(pill);
            icons.add(icon);
            labels.add(t);
        }

        void select(int i, boolean animate) {
            sel = i;
            Context c = getContext();
            for (int k = 0; k < labels.size(); k++) {
                boolean active = k == i;
                int color = active ? MainActivity.ACCENT : MainActivity.DIM;
                labels.get(k).setTextColor(color);
                labels.get(k).setTypeface(active ? semibold() : medium());
                icons.get(k).setColor(color);
                indicators.get(k).setBackground(active ? selection(c, MainActivity.ACCENT) : null);
            }
        }
    }

    /**
     * Holds one centred column capped at {@code maxDp} for tablets and foldables.
     */
    static final class Column extends FrameLayout {
        private final int max;

        Column(Context c, float maxDp) {
            super(c);
            max = dp(c, maxDp);
        }

        @Override
        protected void onMeasure(int widthSpec, int heightSpec) {
            int width = MeasureSpec.getSize(widthSpec);
            int childWidth = Math.min(width, max);
            int childWidthSpec = MeasureSpec.makeMeasureSpec(childWidth, MeasureSpec.EXACTLY);
            int childHeightSpec = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED);
            int height = 0;
            for (int i = 0; i < getChildCount(); i++) {
                View child = getChildAt(i);
                child.measure(childWidthSpec, childHeightSpec);
                height = Math.max(height, child.getMeasuredHeight());
            }
            int mode = MeasureSpec.getMode(heightSpec);
            int ownHeight = mode == MeasureSpec.EXACTLY ? MeasureSpec.getSize(heightSpec) : height;
            if (mode == MeasureSpec.AT_MOST) ownHeight = Math.min(ownHeight, MeasureSpec.getSize(heightSpec));
            setMeasuredDimension(width, ownHeight);
        }

        @Override
        protected void onLayout(boolean changed, int l, int t, int r, int b) {
            int width = r - l;
            for (int i = 0; i < getChildCount(); i++) {
                View child = getChildAt(i);
                int left = (width - child.getMeasuredWidth()) / 2;
                child.layout(left, 0, left + child.getMeasuredWidth(), child.getMeasuredHeight());
            }
        }
    }
}

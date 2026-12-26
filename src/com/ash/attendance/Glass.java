package com.ash.attendance;

import android.content.Context;
import android.graphics.Canvas;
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
 * Cards use a one-pixel edge and zero elevation.
 */
final class Glass {
    private Glass() { }

    static ThemeColors.Palette palette = ThemeColors.NIGHT;
    static int fill = ThemeColors.byId(null).lightAccent;
    static final int XS = 4, GAP = 8, PAD = 12, INSET = 16, GUTTER = 18, ROOM = 24, TARGET = 48;
    static final int TRACK = 6, ICON = 20, TILE_ICON = 30;
    static final int PAGE_WIDTH = 620, PAGE_TITLE = 26, RULE = 2;
    static final int META = 12, CAPTION = 13, LABEL = 14, BODY = 15, LEAD = 16,
            SECTION = 18, HERO = 22, DISPLAY = 34, NUMBER = 42;
    static final int PRESS_MS = 90, ENTER_MS = 220;
    private static final DecelerateInterpolator EASE = new DecelerateInterpolator();
    static final float RADIUS_CARD = 16, RADIUS_SHEET = 20, RADIUS_CONTROL = 12, RADIUS_TAG = 8, RADIUS_PILL = 18;

    static boolean narrow(Context c) {
        android.content.res.Configuration config = c.getResources().getConfiguration();
        return config.screenWidthDp / config.fontScale < 340;
    }

    static void field(android.widget.EditText input, String label) {
        Context c = input.getContext();
        input.setContentDescription(label);
        input.setTextSize(BODY);
        input.setMinHeight(dp(c, TARGET));
        input.setBackground(input(c));
        input.setPadding(dp(c, Glass.PAD), dp(c, GAP), dp(c, Glass.PAD), dp(c, GAP));
        input.setTextColor(palette.ink());
        input.setHintTextColor(palette.muted());
    }

    static Typeface display(Context c) { return c.getResources().getFont(R.font.dm_serif_display); }

    static void heading(TextView view, int size) {
        view.setTypeface(semibold());
        view.setTextSize(size);
        view.setLineSpacing(0, 1);
        if (Build.VERSION.SDK_INT >= 28) view.setAccessibilityHeading(true);
    }

    static void section(TextView view) {
        view.setTextSize(SECTION);
        view.setTypeface(semibold());
        if (Build.VERSION.SDK_INT >= 28) view.setAccessibilityHeading(true);
    }

    static void control(TextView view, boolean selected, boolean chip) {
        Context c = view.getContext();
        float radius = chip ? RADIUS_PILL : RADIUS_CONTROL;
        view.setTextSize(LABEL);
        view.setTextColor(selected ? MainActivity.ON_SEL : MainActivity.TXT);
        view.setTypeface(selected ? semibold() : medium());
        view.setGravity(Gravity.CENTER);
        int side = dp(c, chip ? GAP : INSET);
        view.setPadding(side, dp(c, GAP), side, dp(c, GAP));
        view.setBackground(selected ? selected(c, radius) : surface(c, radius));
        if (chip) view.setSelected(selected);
        pressable(view);
    }

    static void cardLayout(LinearLayout panel) {
        Context c = panel.getContext();
        int pad = dp(c, INSET);
        panel.setPadding(pad, pad, pad, pad);
        panel.setBackground(card(c, RADIUS_CARD));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.setMargins(0, dp(c, XS), 0, dp(c, XS));
        panel.setLayoutParams(lp);
    }

    static final int IC_ATTENDANCE = 0, IC_CAMPUS = 1, IC_FEEDBACK = 2,
            IC_REFRESH = 3, IC_MORE = 4, IC_CLOSE = 5, IC_BACK = 6,
            IC_CHEVRON_DOWN = 7, IC_CHEVRON_RIGHT = 8, IC_CHECK = 9, IC_SEARCH = 10,
            IC_BOOK = 11, IC_PERSON = 12, IC_FILE = 13, IC_CLOCK = 14, IC_LINK = 15,
            IC_GRAPH = 16, IC_HOME = 17, IC_PALETTE = 18, IC_DOWNLOAD = 19;

    static int dp(Context c, float v) { return Math.round(v * c.getResources().getDisplayMetrics().density); }

    private static Drawable shape(Context c, float radius, int color, int edge) {
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(dp(c, radius));
        g.setColor(color);
        g.setStroke(1, edge);
        return g;
    }

    static Drawable surface(Context c, float radius) { return shape(c, radius, palette.control(), palette.edge()); }
    static Drawable card(Context c, float radius) { return shape(c, radius, palette.card(), palette.card()); }
    static Drawable selected(Context c, float radius) { return shape(c, radius, fill, fill); }
    static Drawable paper(Context c) { return shape(c, RADIUS_CONTROL, ThemeColors.PAPER, ThemeColors.PAPER); }
    static Drawable input(Context c) { return surface(c, RADIUS_CONTROL); }
    static Drawable sheet(Context c) { return card(c, RADIUS_SHEET); }
    static Drawable pill(Context c, int color) { return tag(c, color, RADIUS_PILL); }
    static Drawable tag(Context c, int color, float radius) {
        return shape(c, radius, withAlpha(color, 12), withAlpha(color, 65));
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
        return new ColorDrawable(palette.edge());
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

        private final Path lineArt;

        private static String art(int kind) {
            return switch (kind) {
                case IC_HOME -> "M3,10 L12,3 21,10 V21 H15 V14 H9 V21 H3Z";
                case IC_BOOK -> "M12,6 Q7,3 2,5 V19 Q7,17 12,20 Q17,17 22,19 V5 Q17,3 12,6 V20";
                case IC_PERSON -> "M8,7 a4,4 0 1,0 8,0 a4,4 0 1,0 -8,0 M4,21 Q4,14 12,14 T20,21";
                case IC_FILE -> "M5,2 H14 L20,8 V22 H5Z M14,2 V8 H20 M9,13 H16 M9,17 H14";
                case IC_CLOCK -> "M3,12 a9,9 0 1,0 18,0 a9,9 0 1,0 -18,0 M12,6 V12 L16,15";
                case IC_LINK -> "M9,15 L15,9 M7,11 L4,14 A4,4 0 0,0 10,20 L13,17 M11,7 L14,4 A4,4 0 0,1 20,10 L17,13";
                case IC_GRAPH -> "M4,4 V20 H21 M8,15 L12,10 15,13 21,6";
                case IC_PALETTE -> "M12,3 A9,9 0 1,0 12,21 Q14,21 13,18 Q12,15 17,15 Q23,15 21,9 Q19,3 12,3 M7,11 h.5 M10,7 h.5 M15,8 h.5";
                case IC_DOWNLOAD -> "M12,3 V15 M7,10 L12,15 17,10 M4,16 V21 H20 V16";
                default -> null;
            };
        }

        Icon(Context c, int kind, int color, int size) {
            this.kind = kind;
            String data = art(kind);
            lineArt = data == null ? null : androidx.core.graphics.PathParser.createPathFromPathData(data);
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
                case IC_HOME:
                case IC_BOOK:
                case IC_PERSON:
                case IC_FILE:
                case IC_CLOCK:
                case IC_LINK:
                case IC_GRAPH:
                case IC_PALETTE:
                case IC_DOWNLOAD:
                    c.scale(s / 24f, s / 24f);
                    float oldStroke = p.getStrokeWidth();
                    p.setStrokeWidth(1.75f);
                    c.drawPath(lineArt, p);
                    p.setStrokeWidth(oldStroke);
                    break;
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

    static Typeface medium() { return Typeface.create("sans-serif-medium", Typeface.NORMAL); }

    static Typeface semibold() { return Typeface.create("sans-serif", Typeface.BOLD); }

    /** Enables tabular figures so percentages, counts, and GPAs align cleanly. */
    static TextView tnum(TextView tv) {
        tv.setFontFeatureSettings("tnum");
        return tv;
    }

    /** Crisp tactile press feedback without bouncy overshoot. */
    static void pressable(View v) {
        v.setMinimumHeight(dp(v.getContext(), TARGET));
        v.setMinimumWidth(dp(v.getContext(), TARGET));
        v.setFocusable(true);
        v.setOnTouchListener((x, e) -> {
            if (!android.animation.ValueAnimator.areAnimatorsEnabled()) return false;
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    x.animate().scaleX(0.985f).scaleY(0.985f)
                            .setInterpolator(EASE).setDuration(PRESS_MS).start();
                    break;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    x.animate().scaleX(1f).scaleY(1f)
                            .setInterpolator(EASE).setDuration(ENTER_MS).start();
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
        parent.setAlpha(1f);
        parent.setTranslationY(0);
        if (!android.animation.ValueAnimator.areAnimatorsEnabled()) return;
        parent.setTranslationY(dp(parent.getContext(), GAP));
        parent.setAlpha(0.86f);
        parent.animate().alpha(1f).translationY(0).setDuration(ENTER_MS).setInterpolator(EASE).start();
    }

    /** Sets the formatted percentage immediately without spinning from zero on every tab switch. */
    static void countUp(final TextView tv, double to, int color) {
        tnum(tv);
        tv.setTextColor(color);
        tv.setText(AcademicFormat.percent(to));
    }

    // ---------------------------------------------------------------------------------------------------

    static final class Backdrop extends View {
        Backdrop(Context c) { super(c); setBackgroundColor(palette.base()); }
    }

    /** Progress bar with the student’s chosen attendance target. */
    static final class Bar extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        private float shown;
        private int color = ThemeColors.PAPER;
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
            p.setColor(withAlpha(color, 65));
            r.set(0, 0, w, h);
            c.drawRoundRect(r, rad, rad, p);
            float fw = shown <= 0 ? 0 : Math.max(h, w * Math.min(shown, 100f) / 100f);
            if (fw > 0) {
                p.setColor(color);
                r.set(0, 0, fw, h);
                c.drawRoundRect(r, rad, rad, p);
            }
            p.setColor(fill);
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
        btn.setBackground(null);
        IconView iv = new IconView(c, kind, color, 19);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(dp(c, Glass.ROOM), dp(c, Glass.ROOM), Gravity.CENTER);
        btn.addView(iv, lp);
        btn.setOnClickListener(onClick);
        pressable(btn);
        return btn;
    }

    static void setIcon(FrameLayout button, int kind, int color, String description) {
        button.setContentDescription(description);
        button.removeAllViews();
        IconView iv = new IconView(button.getContext(), kind, color, 19);
        button.addView(iv, new FrameLayout.LayoutParams(dp(button.getContext(), ROOM), dp(button.getContext(), ROOM), Gravity.CENTER));
    }

    /**
     * Floating dock inspired by media apps: rounded bar, selected icon in a soft well.
     */
    static final class NavBar extends LinearLayout {
        private final LinearLayout row;
        private final java.util.List<LinearLayout> indicators = new java.util.ArrayList<>();
        private final java.util.List<FrameLayout> wells = new java.util.ArrayList<>();
        private final java.util.List<IconView> icons = new java.util.ArrayList<>();
        private final java.util.List<TextView> labels = new java.util.ArrayList<>();

        NavBar(Context c) {
            super(c);
            setOrientation(VERTICAL);
            setBackgroundColor(palette.base());
            setPadding(dp(c, INSET), dp(c, GAP), dp(c, INSET), dp(c, GAP));
            row = new LinearLayout(c);
            row.setOrientation(HORIZONTAL);
            row.setBaselineAligned(false);
            row.setPadding(dp(c, GAP), dp(c, GAP), dp(c, GAP), dp(c, GAP));
            GradientDrawable dock = new GradientDrawable();
            dock.setColor(palette.card());
            dock.setCornerRadius(dp(c, 28));
            row.setBackground(dock);
            addView(row, new LayoutParams(-1, -2));
        }

        void setBottomInset(int bottomPx) {
            Context c = getContext();
            setPadding(dp(c, INSET), dp(c, GAP), dp(c, INSET), dp(c, GAP) + bottomPx);
        }

        void add(String label, int kind, View.OnClickListener onClick) {
            Context c = getContext();
            LinearLayout item = new LinearLayout(c);
            item.setOrientation(VERTICAL);
            item.setGravity(Gravity.CENTER);
            item.setPadding(0, dp(c, Glass.XS), 0, dp(c, Glass.XS));

            FrameLayout well = new FrameLayout(c);
            IconView icon = new IconView(c, kind, MainActivity.DIM, 20);
            well.addView(icon, new FrameLayout.LayoutParams(dp(c, Glass.ROOM), dp(c, Glass.ROOM), Gravity.CENTER));
            item.addView(well, new LinearLayout.LayoutParams(dp(c, 40), dp(c, 32)));

            TextView t = new TextView(c);
            t.setText(label);
            t.setTextSize(META);
            t.setTypeface(medium());
            t.setTextColor(MainActivity.DIM);
            t.setIncludeFontPadding(false);
            t.setGravity(Gravity.CENTER);
            t.setPadding(0, dp(c, Glass.XS), 0, 0);
            item.addView(t);

            item.setContentDescription(label);
            item.setOnClickListener(v -> {
                if (!v.isSelected()) v.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP);
                onClick.onClick(v);
            });
            pressable(item);
            row.addView(item, new LinearLayout.LayoutParams(0, -1, 1));
            indicators.add(item);
            wells.add(well);
            icons.add(icon);
            labels.add(t);
        }

        void select(int i) {
            Context c = getContext();
            for (int k = 0; k < labels.size(); k++) {
                boolean active = k == i;
                int color = active ? MainActivity.ACCENT : MainActivity.DIM;
                LinearLayout item = indicators.get(k);
                boolean compact = c.getResources().getConfiguration().screenWidthDp
                        / c.getResources().getConfiguration().fontScale < 210;
                labels.get(k).setVisibility(compact && !active ? GONE : VISIBLE);
                LayoutParams lp = (LayoutParams) item.getLayoutParams();
                lp.weight = compact && active ? 2 : 1;
                item.setLayoutParams(lp);
                item.setSelected(active);
                labels.get(k).setTextColor(color);
                labels.get(k).setTypeface(active ? semibold() : medium());
                icons.get(k).setColor(color);
                FrameLayout well = wells.get(k);
                if (active) {
                    GradientDrawable fillWell = new GradientDrawable();
                    fillWell.setShape(GradientDrawable.OVAL);
                    fillWell.setColor(withAlpha(MainActivity.ACCENT, 56));
                    well.setBackground(fillWell);
                    well.animate().scaleX(1.06f).scaleY(1.06f).setDuration(ENTER_MS).setInterpolator(EASE).start();
                } else {
                    well.setBackground(null);
                    well.animate().scaleX(1f).scaleY(1f).setDuration(ENTER_MS).setInterpolator(EASE).start();
                }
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

package com.ash.attendance;

import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.graphics.Typeface;
import android.graphics.drawable.InsetDrawable;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ListAdapter;
import android.widget.ListView;
import android.widget.TextView;

/** Styles AlertDialogs with clean tonal sheet surfaces, crisp typography, and hairline separators. */
final class GlassDialog {
    private GlassDialog() { }

    static void style(Context c, AlertDialog d) {
        if (d.getWindow() != null)
            d.getWindow().setBackgroundDrawable(new InsetDrawable(Glass.sheet(c), Glass.dp(c, Glass.PAD)));
        int titleId = c.getResources().getIdentifier("alertTitle", "id", "android");
        TextView title = titleId == 0 ? null : d.findViewById(titleId);
        if (title != null) {
            title.setTextColor(MainActivity.TXT);
            Glass.section(title);
            title.setSingleLine(false);
            title.setMaxLines(Integer.MAX_VALUE);
            title.setEllipsize(null);
        }
        TextView message = d.findViewById(android.R.id.message);
        if (message != null) { message.setTextColor(MainActivity.DIM); message.setTextSize(Glass.BODY); }
        ListView list = d.getListView();
        if (list != null) { list.setDivider(null); list.setDividerHeight(0); }
        for (int w : new int[]{AlertDialog.BUTTON_POSITIVE, AlertDialog.BUTTON_NEGATIVE, AlertDialog.BUTTON_NEUTRAL}) {
            Button b = d.getButton(w);
            if (b == null) continue;
            b.setTextColor(w == AlertDialog.BUTTON_POSITIVE ? MainActivity.ACCENT : MainActivity.DIM);
            b.setTypeface(w == AlertDialog.BUTTON_POSITIVE ? Glass.semibold() : Glass.medium());
            b.setAllCaps(false);
            b.setTextSize(Glass.LABEL);
            b.setSingleLine(false);
            b.setMinHeight(Glass.dp(c, Glass.TARGET));
            b.setMinimumWidth(Glass.dp(c, Glass.TARGET));
            b.setStateListAnimator(null);
            Glass.pressable(b);
        }
    }

    /** Builds, shows and styles a dialog. */
    static AlertDialog show(Context c, AlertDialog.Builder b) {
        AlertDialog d = b.create();
        d.show();
        style(c, d);
        return d;
    }

    /** Single-choice rows; the selected row gets a filled accent background and check icon. */
    static ListAdapter choices(Context c, String[] items, int selected) {
        return choices(c, items, selected, null);
    }

    /** As choices(), with a coloured dot before each name when dots (one ARGB colour per row) is given. */
    static ListAdapter choices(Context c, String[] items, int selected, int[] dots) {
        return new ArrayAdapter<String>(c, 0, items) {
            @Override
            public View getView(int position, View convertView, ViewGroup parent) {
                String item = getItem(position);
                boolean on = position == selected;

                LinearLayout row = new LinearLayout(c);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setMinimumHeight(Glass.dp(c, Glass.TARGET));
                if (on) {
                    row.setBackground(new InsetDrawable(Glass.selected(c, Glass.RADIUS_CONTROL),
                            Glass.dp(c, Glass.PAD), Glass.dp(c, Glass.RULE), Glass.dp(c, Glass.PAD), Glass.dp(c, Glass.RULE)));
                }
                row.setPadding(Glass.dp(c, Glass.ROOM), Glass.dp(c, Glass.PAD), Glass.dp(c, Glass.ROOM), Glass.dp(c, Glass.PAD));

                TextView t = new TextView(c);
                t.setTextSize(Glass.BODY);
                t.setTextColor(on ? MainActivity.ON_SEL : MainActivity.TXT);
                t.setTypeface(on ? Glass.semibold() : Typeface.DEFAULT);
                if (dots != null) {
                    SpannableStringBuilder sb = new SpannableStringBuilder("\u25CF  ").append(item);
                    sb.setSpan(new ForegroundColorSpan(on ? ThemeColors.PAPER : dots[position]), 0, 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    t.setText(sb);
                } else {
                    t.setText(item);
                }
                row.addView(t, new LinearLayout.LayoutParams(0, -2, 1));

                if (on) {
                    Glass.IconView check = new Glass.IconView(c, Glass.IC_CHECK, MainActivity.ON_SEL, 16);
                    LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(Glass.dp(c, Glass.GUTTER), Glass.dp(c, Glass.GUTTER));
                    cp.setMarginStart(Glass.dp(c, Glass.GAP));
                    row.addView(check, cp);
                    row.setSelected(true);
                    row.setContentDescription(item + ", current");
                }
                return row;
            }
        };
    }

    /** Top-right clean list menu with no title. */
    static AlertDialog menu(Context c, String[] items, DialogInterface.OnClickListener onClick) {
        AlertDialog d = new AlertDialog.Builder(c).setAdapter(choices(c, items, -1), onClick).create();
        d.show();
        style(c, d);
        if (d.getWindow() != null) {
            d.getWindow().setGravity(Gravity.TOP | Gravity.END);
            d.getWindow().setLayout(Glass.narrow(c) ? -1 : Glass.dp(c, 280), ViewGroup.LayoutParams.WRAP_CONTENT);
        }
        return d;
    }
}

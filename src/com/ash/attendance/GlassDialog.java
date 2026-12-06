package com.ash.attendance;

import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.graphics.Typeface;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.graphics.drawable.InsetDrawable;
import android.view.Gravity;
import android.view.ViewGroup;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.ListAdapter;
import android.widget.ListView;
import android.widget.TextView;

/** Styles AlertDialogs with the app's glass sheet, colours and type. Call style() after the dialog is shown. */
final class GlassDialog {
    private GlassDialog() { }

    static void style(Context c, AlertDialog d) {
        if (d.getWindow() != null)
            d.getWindow().setBackgroundDrawable(new InsetDrawable(Glass.sheet(c), Glass.dp(c, 13)));
        int titleId = c.getResources().getIdentifier("alertTitle", "id", "android");
        TextView title = titleId == 0 ? null : d.findViewById(titleId);
        if (title != null) { title.setTextColor(MainActivity.TXT); title.setTextSize(20); title.setTypeface(Glass.medium()); }
        TextView message = d.findViewById(android.R.id.message);
        if (message != null) { message.setTextColor(MainActivity.TXT); message.setTextSize(16); }
        ListView list = d.getListView();
        if (list != null) { list.setDivider(null); list.setDividerHeight(0); }
        for (int w : new int[]{AlertDialog.BUTTON_POSITIVE, AlertDialog.BUTTON_NEGATIVE, AlertDialog.BUTTON_NEUTRAL}) {
            Button b = d.getButton(w);
            if (b == null) continue;
            b.setTextColor(w == AlertDialog.BUTTON_POSITIVE ? MainActivity.ACCENT : MainActivity.DIM);
            b.setTypeface(Glass.medium());
            b.setAllCaps(false);
        }
    }

    /** Builds, shows and styles a dialog. */
    static AlertDialog show(Context c, AlertDialog.Builder b) {
        AlertDialog d = b.create();
        d.show();
        style(c, d);
        return d;
    }

    /** Single-choice rows; the selected row (index, or -1 for none) gets the accent glass and a tick. */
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
                TextView t = new TextView(c);
                t.setTextSize(16);
                t.setTextColor(on ? MainActivity.ON_SEL : MainActivity.TXT);
                t.setTypeface(on ? Glass.medium() : Typeface.DEFAULT);
                String label = on ? item + "  ✓" : item;
                if (dots != null) {
                    SpannableStringBuilder sb = new SpannableStringBuilder("\u25CF  ").append(label);
                    sb.setSpan(new ForegroundColorSpan(dots[position]), 0, 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    t.setText(sb);
                    t.setContentDescription(on ? item + ", current" : item);
                } else {
                    t.setText(label);
                }
                t.setMinHeight(Glass.dp(c, 48));
                t.setGravity(Gravity.CENTER_VERTICAL);
                if (on) {
                    t.setBackground(new InsetDrawable(Glass.selected(c, 18, MainActivity.ACCENT),
                            Glass.dp(c, 6), 0, Glass.dp(c, 6), 0));
                    t.setContentDescription(item + ", current");
                }
                // After setBackground: an InsetDrawable background replaces the view's padding with its insets.
                t.setPadding(Glass.dp(c, 24), Glass.dp(c, 14), Glass.dp(c, 24), Glass.dp(c, 14));
                return t;
            }
        };
    }

    /** Top-right glass list with no title, like the browser's menus. */
    static AlertDialog menu(Context c, String[] items, DialogInterface.OnClickListener onClick) {
        AlertDialog d = new AlertDialog.Builder(c).setItems(items, onClick).create();
        d.show();
        style(c, d);
        if (d.getWindow() != null) {
            d.getWindow().setGravity(Gravity.TOP | Gravity.END);
            d.getWindow().setLayout(Glass.dp(c, 260), android.view.ViewGroup.LayoutParams.WRAP_CONTENT);
        }
        return d;
    }
}

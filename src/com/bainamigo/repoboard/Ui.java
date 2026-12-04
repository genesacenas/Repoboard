package com.bainamigo.repoboard;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Small shared face pieces — the fleet's plain style: labeled
 *  rows, everything visible, no decoration over function. */
public class Ui {

    public static int INK = Color.rgb(33, 33, 33);
    public static int SUB = Color.rgb(97, 97, 97);
    public static int DIVIDER = Color.rgb(224, 224, 224);
    public static final int TEAL = Color.rgb(0, 105, 92);

    public static int dp(Context ctx, int v) {
        return (int) (v * ctx.getResources()
                .getDisplayMetrics().density + 0.5f);
    }

    public static TextView text(Context ctx, String s, int sizeSp,
                                boolean bold, int color) {
        TextView t = new TextView(ctx);
        t.setText(s);
        t.setTextSize(sizeSp * Theme.textScale(ctx));
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    /** A title line over a sub line, the whole row tappable. */
    public static LinearLayout row(Context ctx, String title,
                                   String sub,
                                   View.OnClickListener click) {
        LinearLayout r = new LinearLayout(ctx);
        r.setOrientation(LinearLayout.VERTICAL);
        r.setPadding(dp(ctx, 10), dp(ctx, 8), dp(ctx, 10), dp(ctx, 8));
        TextView t = text(ctx, title, 15, true, INK);
        r.addView(t);
        if (sub != null && !sub.isEmpty()) {
            TextView s = text(ctx, sub, 13, false, SUB);
            r.addView(s);
        }
        if (click != null) r.setOnClickListener(click);
        return r;
    }

    public static View divider(Context ctx) {
        View v = new View(ctx);
        v.setBackgroundColor(DIVIDER);
        v.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(ctx, 1)));
        return v;
    }

    /** "2026-11-27T04:56:00Z" -> "2026-11-27". */
    public static String day(String iso) {
        if (iso == null) return "";
        return iso.length() >= 10 ? iso.substring(0, 10) : iso;
    }
}

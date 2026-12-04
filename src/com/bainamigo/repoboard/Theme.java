package com.bainamigo.repoboard;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.widget.Button;

/** The app's dress, chosen by its owner in Settings and
 *  kept in the same prefs file as the token. Three themes,
 *  five accents, three button styles, two text sizes.
 *  Ui reads its ink and sub colors from the palette set
 *  here, so one choice re-dresses every face built after
 *  it. Semantic colors never move: a build's green, red
 *  and orange mean what they mean in any dress. */
public class Theme {

    public static int BG = Color.WHITE;
    public static int SURFACE = Color.WHITE;
    public static int ACCENT = Color.rgb(0, 105, 92);
    public static boolean DARK = false;

    public static final String[] THEMES = {
            "Light", "GitHub Dark", "Fleet Teal"};
    public static final String[] ACCENTS = {
            "Teal", "Blue", "Green", "Orange", "Purple"};
    public static final String[] BUTTONS = {
            "Filled", "Outline", "Flat"};
    public static final String[] TEXTS = {
            "Normal", "Large"};

    public static SharedPreferences prefs(Context ctx) {
        return ctx.getSharedPreferences("repoboard",
                Context.MODE_PRIVATE);
    }

    public static int theme(Context ctx) {
        return prefs(ctx).getInt("ui_theme", 0);
    }

    public static int accent(Context ctx) {
        return prefs(ctx).getInt("ui_accent", 0);
    }

    public static int buttons(Context ctx) {
        return prefs(ctx).getInt("ui_buttons", 2);
    }

    public static int textSize(Context ctx) {
        return prefs(ctx).getInt("ui_text", 0);
    }

    public static int accentColor(int which) {
        switch (which) {
            case 1:
                return Color.rgb(9, 105, 218);
            case 2:
                return Color.rgb(26, 127, 55);
            case 3:
                return Color.rgb(216, 110, 0);
            case 4:
                return Color.rgb(130, 80, 223);
            default:
                return Color.rgb(0, 105, 92);
        }
    }

    /** Loads the palette and hands Ui its ink and sub. */
    public static void apply(Context ctx) {
        ACCENT = accentColor(accent(ctx));
        switch (theme(ctx)) {
            case 1:
                DARK = true;
                BG = Color.rgb(13, 17, 23);
                SURFACE = Color.rgb(22, 27, 34);
                Ui.INK = Color.rgb(230, 237, 243);
                Ui.SUB = Color.rgb(145, 152, 161);
                Ui.DIVIDER = Color.rgb(48, 54, 61);
                break;
            case 2:
                DARK = false;
                BG = Color.rgb(224, 242, 241);
                SURFACE = Color.WHITE;
                Ui.INK = Color.rgb(0, 41, 36);
                Ui.SUB = Color.rgb(84, 110, 104);
                Ui.DIVIDER = Color.rgb(178, 223, 219);
                break;
            default:
                DARK = false;
                BG = Color.WHITE;
                SURFACE = Color.WHITE;
                Ui.INK = Color.rgb(33, 33, 33);
                Ui.SUB = Color.rgb(97, 97, 97);
                Ui.DIVIDER = Color.rgb(224, 224, 224);
                break;
        }
        // On a dark page the accent is lifted toward white, so
        // outlines and flat labels keep their contrast.
        if (DARK) ACCENT = lighten(ACCENT, 0.28f);
    }

    /** Dialogs in the chosen dress: dark theme, dark dialog. */
    public static android.app.AlertDialog.Builder dialog(Context ctx) {
        return new android.app.AlertDialog.Builder(ctx, DARK
                ? android.R.style.Theme_Material_Dialog_Alert
                : android.R.style.Theme_Material_Light_Dialog_Alert);
    }

    // Build verdict colors, tuned to the dress: the same meanings
    // (green good, red bad, orange running), readable on both.
    public static int ok() {
        return DARK ? Color.rgb(63, 185, 80) : Color.rgb(27, 94, 32);
    }

    public static int bad() {
        return DARK ? Color.rgb(248, 81, 73) : Color.rgb(183, 28, 28);
    }

    public static int warn() {
        return DARK ? Color.rgb(210, 153, 34) : Color.rgb(191, 87, 0);
    }

    private static int lighten(int c, float f) {
        return Color.rgb(
                (int) (Color.red(c) + (255 - Color.red(c)) * f),
                (int) (Color.green(c) + (255 - Color.green(c)) * f),
                (int) (Color.blue(c) + (255 - Color.blue(c)) * f));
    }

    /** Dresses one button in the chosen style. Flat is the
     *  platform's own face — the dress the app was born in —
     *  so it is left exactly as the system draws it. */
    public static void dressButton(Context ctx, Button b) {
        int style = buttons(ctx);
        if (style == 2) return;
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(Ui.dp(ctx, 6));
        if (style == 0) {
            g.setColor(ACCENT);
            b.setTextColor(Color.WHITE);
        } else {
            g.setColor(SURFACE);
            g.setStroke(Ui.dp(ctx, 1), ACCENT);
            b.setTextColor(ACCENT);
        }
        b.setBackground(g);
    }

    /** A button, made and dressed in one call. */
    public static Button button(Context ctx, String label) {
        Button b = new Button(ctx);
        b.setText(label);
        dressButton(ctx, b);
        return b;
    }

    public static float textScale(Context ctx) {
        return textSize(ctx) == 1 ? 1.18f : 1f;
    }

    /** The whole dress in one string, so a face can tell
     *  whether Settings changed it while it was away. */
    public static String signature(Context ctx) {
        return theme(ctx) + "|" + accent(ctx) + "|"
                + buttons(ctx) + "|" + textSize(ctx);
    }
}

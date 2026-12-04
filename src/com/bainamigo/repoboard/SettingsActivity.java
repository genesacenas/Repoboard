package com.bainamigo.repoboard;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Color;
import android.os.Bundle;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Settings — the dresser. Four plain rows, each wearing
 *  its current value; a tap opens the choices and the pick
 *  re-dresses this face on the spot. The choices live in
 *  the same prefs as the token and are read by every face
 *  when it opens, so the whole app follows the desk. */
public class SettingsActivity extends Activity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Theme.apply(this);
        buildUi();
    }

    private void buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(Ui.dp(this, 12), Ui.dp(this, 10),
                Ui.dp(this, 12), Ui.dp(this, 8));
        root.setBackgroundColor(Theme.BG);

        root.addView(Ui.text(this, "Settings", 17, true,
                Ui.INK));
        root.addView(Ui.text(this,
                "RepoBoard's dress — your choices, kept on"
                        + " this phone.",
                12, false, Ui.SUB));

        addRow(root, "Theme",
                Theme.THEMES[Theme.theme(this)],
                v -> pick("Theme", Theme.THEMES,
                        Theme.theme(this), "ui_theme"));
        addRow(root, "Accent color",
                Theme.ACCENTS[Theme.accent(this)],
                v -> pick("Accent color", Theme.ACCENTS,
                        Theme.accent(this), "ui_accent"));
        addRow(root, "Button style",
                Theme.BUTTONS[Theme.buttons(this)],
                v -> pick("Button style", Theme.BUTTONS,
                        Theme.buttons(this), "ui_buttons"));
        addRow(root, "Text size",
                Theme.TEXTS[Theme.textSize(this)],
                v -> pick("Text size", Theme.TEXTS,
                        Theme.textSize(this), "ui_text"));

        TextView footer = Ui.text(this,
                "Developed by Bain Amigo", 11, false,
                Color.rgb(158, 158, 158));
        footer.setGravity(android.view.Gravity.CENTER);
        root.addView(footer);
        setContentView(root);
    }

    private void addRow(LinearLayout root, String title,
            String value, View.OnClickListener click) {
        root.addView(Ui.row(this, title, value, click));
        root.addView(Ui.divider(this));
    }

    private void pick(String title, final String[] names,
            int current, final String key) {
        new AlertDialog.Builder(this)
                .setTitle(title)
                .setSingleChoiceItems(names, current, (d, w) -> {
                    Theme.prefs(this).edit()
                            .putInt(key, w).apply();
                    d.dismiss();
                    recreate();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }
}

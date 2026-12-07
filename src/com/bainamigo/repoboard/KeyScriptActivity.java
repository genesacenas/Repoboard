package com.bainamigo.repoboard;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.graphics.Typeface;
import android.os.Bundle;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** The button on the function: the fleet keystore generator,
 *  attached to the repo it stands on. The parameters derive
 *  from the repo itself - app and repo from its name, slug
 *  from the lowercase - and one checkbox carries the only
 *  real choice: whether this app's build needs the trio
 *  (KEYSTORE_PASS / KEY_ALIAS / KEY_PASS) beside KEYSTORE_B64.
 *  The function returns the script two ways, as Bain's rule
 *  states it: to the clipboard, or out through the share
 *  sheet toward a file. */
public class KeyScriptActivity extends Activity {

    private String fullName;
    private String repo;
    private String slug;
    private TextView witnessView;
    private TextView scriptView;
    private CheckBox trioBox;
    private String script = "";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Theme.apply(this);
        fullName = getIntent().getStringExtra("full_name");
        if (fullName == null) fullName = "";
        int slash = fullName.indexOf('/');
        repo = slash >= 0 ? fullName.substring(slash + 1) : fullName;
        slug = repo.toLowerCase(Locale.US);
        buildUi();
    }

    private void buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(Ui.dp(this, 12), Ui.dp(this, 10),
                Ui.dp(this, 12), Ui.dp(this, 8));

        root.addView(Ui.text(this, "Signing key script — " + repo,
                17, true, Ui.INK));
        witnessView = Ui.text(this, "KeyScript: standing by", 12,
                false, Ui.SUB);
        root.addView(witnessView);
        root.addView(Ui.text(this,
                "One fixed key for this repo, struck by script in "
                        + "Termux. The function is constant; the "
                        + "parameters below are this repo's.",
                12, false, Ui.SUB));

        trioBox = new CheckBox(this);
        trioBox.setText("Build needs the trio (KEYSTORE_PASS / "
                + "KEY_ALIAS / KEY_PASS)");
        trioBox.setChecked(true);
        root.addView(trioBox);
        root.addView(Ui.text(this,
                "Checked: the Compass / LifeVault road. Unchecked: "
                        + "KEYSTORE_B64 alone, the PhotoGallery road.",
                12, false, Ui.SUB));

        Button gen = Theme.button(this, "Generate script");
        gen.setOnClickListener(v -> generate());
        root.addView(gen);

        ScrollView scroll = new ScrollView(this);
        scriptView = Ui.text(this, "", 11, false, Ui.INK);
        scriptView.setTypeface(Typeface.MONOSPACE);
        scriptView.setTextIsSelectable(true);
        scroll.addView(scriptView);
        root.addView(scroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout row = new LinearLayout(this);
        Button copy = Theme.button(this, "Copy script");
        copy.setOnClickListener(v -> copyScript());
        Button share = Theme.button(this, "Share script");
        share.setOnClickListener(v -> shareScript());
        row.addView(copy, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(share, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        root.addView(row);

        root.setBackgroundColor(Theme.BG);
        setContentView(root);
    }

    private void witness(String msg) {
        String time = new SimpleDateFormat("HH:mm:ss",
                Locale.US).format(new Date());
        witnessView.setText("KeyScript: " + msg + " - " + time);
    }

    private void generate() {
        script = KeyScript.build(repo, slug, repo, trioBox.isChecked());
        scriptView.setText(script);
        int lines = script.split("\n").length;
        witness("script ready — " + lines + " lines for " + repo);
    }

    private void copyScript() {
        if (script.isEmpty()) {
            Toast.makeText(this, "Generate the script first",
                    Toast.LENGTH_SHORT).show();
            return;
        }
        ClipboardManager cm = (ClipboardManager)
                getSystemService(CLIPBOARD_SERVICE);
        cm.setPrimaryClip(ClipData.newPlainText(
                slug + "-keystore.sh", script));
        witness("copied — paste it into a file in Termux, "
                + "then: bash " + slug + "-keystore.sh");
    }

    private void shareScript() {
        if (script.isEmpty()) {
            Toast.makeText(this, "Generate the script first",
                    Toast.LENGTH_SHORT).show();
            return;
        }
        Intent i = new Intent(Intent.ACTION_SEND);
        i.setType("text/plain");
        i.putExtra(Intent.EXTRA_SUBJECT, slug + "-keystore.sh");
        i.putExtra(Intent.EXTRA_TEXT, script);
        startActivity(Intent.createChooser(i, "Share script"));
        witness("script handed to the share sheet");
    }
}

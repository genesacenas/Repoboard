package com.bainamigo.repoboard;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** Secrets & Variables: the repo's Actions configuration,
 *  created and kept from the phone. A secret's value is
 *  sealed on this phone with the repo's public key (see
 *  SealedBox) before it crosses the wire - GitHub receives
 *  ciphertext, and no value is ever readable back, here or
 *  anywhere. Variables are plain configuration, so their
 *  values stand in the open, as GitHub itself shows them.
 *  Born of the LifeVault night (2026-12-05), when the web
 *  door stuck and clipped for hours: this face reads a file
 *  whole and sends it sealed, so no clipboard, browser, or
 *  text viewer can cut a key in transit again. */
public class SecretsActivity extends Activity {

    private static final int REQ_PICK = 7717;
    private static final int MAX_VALUE_BYTES = 48 * 1024;

    private String fullName;
    private TextView witnessView;
    private LinearLayout secretsBox;
    private LinearLayout variablesBox;
    private Button keyScriptBtn;
    private EditText activeValueField;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Theme.apply(this);
        fullName = getIntent().getStringExtra("full_name");
        if (fullName == null) fullName = "";
        buildUi();
        loadAll();
    }

    private void buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(Ui.dp(this, 12), Ui.dp(this, 10),
                Ui.dp(this, 12), Ui.dp(this, 8));

        root.addView(Ui.text(this, fullName, 17, true, Ui.INK));
        witnessView = Ui.text(this, "Secrets: standing by", 12,
                false, Ui.SUB);
        root.addView(witnessView);

        ScrollView scroll = new ScrollView(this);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(content);
        root.addView(scroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        content.addView(Ui.text(this, "Actions secrets", 15, true,
                Ui.INK));
        content.addView(Ui.text(this,
                "Names and dates only - a secret's value cannot "
                        + "be read back, by design.",
                12, false, Ui.SUB));
        secretsBox = new LinearLayout(this);
        secretsBox.setOrientation(LinearLayout.VERTICAL);
        content.addView(secretsBox);
        Button newSecret = Theme.button(this, "New secret");
        newSecret.setOnClickListener(v -> showSecretDialog(null));
        content.addView(newSecret);

        content.addView(Ui.text(this, "Variables", 15, true,
                Ui.INK));
        content.addView(Ui.text(this,
                "Plain configuration - values stand in the open.",
                12, false, Ui.SUB));
        variablesBox = new LinearLayout(this);
        variablesBox.setOrientation(LinearLayout.VERTICAL);
        content.addView(variablesBox);
        Button newVar = Theme.button(this, "New variable");
        newVar.setOnClickListener(v -> showVariableDialog(null, ""));
        content.addView(newVar);

        keyScriptBtn = Theme.button(this, "Signing key script");
        keyScriptBtn.setEnabled(false);
        keyScriptBtn.setAlpha(0.45f);
        keyScriptBtn.setOnClickListener(v -> {
            Intent i = new Intent(this, KeyScriptActivity.class);
            i.putExtra("full_name", fullName);
            startActivity(i);
        });
        content.addView(keyScriptBtn);

        root.setBackgroundColor(Theme.BG);
        setContentView(root);
    }

    private void witness(String msg) {
        String time = new SimpleDateFormat("HH:mm:ss",
                Locale.US).format(new Date());
        witnessView.setText("Secrets: " + msg + " - " + time);
    }

    // ---------- loading ----------

    private void loadAll() {
        loadSecrets();
        loadVariables();
    }

    private void loadSecrets() {
        witness("asking for the secrets list...");
        new Thread(() -> {
            try {
                String body = Api.get(this, "/repos/" + fullName
                        + "/actions/secrets?per_page=100");
                JSONArray arr = new JSONObject(body)
                        .optJSONArray("secrets");
                runOnUiThread(() -> showSecrets(arr));
            } catch (Exception e) {
                String m = e.getMessage();
                runOnUiThread(() -> {
                    secretsBox.removeAllViews();
                    secretsBox.addView(Ui.text(this,
                            "Could not read secrets: " + m, 13,
                            false, Theme.bad()));
                    witness("secrets list refused: " + m);
                });
            }
        }).start();
    }

    private void showSecrets(JSONArray arr) {
        secretsBox.removeAllViews();
        // The signing key script button serves only a repo with
        // no key yet: if KEYSTORE_B64 stands, this repo is signed
        // and the button has no job - a second key is an accident
        // waiting for a tap. (Bain's rule, 2026-12-07.)
        boolean signed = false;
        if (arr != null) {
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o != null && "KEYSTORE_B64".equals(
                        o.optString("name", ""))) {
                    signed = true;
                    break;
                }
            }
        }
        if (keyScriptBtn != null) {
            // Unselectable, not hidden (Bain's wording,
            // 2026-12-07): the button stays on the face,
            // dimmed and dead, when the signing secret stands -
            // the tool is seen, and its reason is seen.
            keyScriptBtn.setEnabled(!signed);
            keyScriptBtn.setAlpha(signed ? 0.45f : 1.0f);
        }
        if (arr == null || arr.length() == 0) {
            secretsBox.addView(Ui.text(this, "No secrets yet.",
                    13, false, Ui.SUB));
            return;
        }
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o == null) continue;
            final String name = o.optString("name", "");
            String sub = "updated "
                    + Ui.day(o.optString("updated_at", ""));
            secretsBox.addView(Ui.row(this, name, sub,
                    v -> secretActions(name)));
            secretsBox.addView(Ui.divider(this));
        }
        witness(arr.length() + " secret(s) stand");
    }

    private void loadVariables() {
        new Thread(() -> {
            try {
                String body = Api.get(this, "/repos/" + fullName
                        + "/actions/variables?per_page=100");
                JSONArray arr = new JSONObject(body)
                        .optJSONArray("variables");
                runOnUiThread(() -> showVariables(arr));
            } catch (Exception e) {
                String m = e.getMessage();
                runOnUiThread(() -> {
                    variablesBox.removeAllViews();
                    variablesBox.addView(Ui.text(this,
                            "Could not read variables: " + m, 13,
                            false, Theme.bad()));
                });
            }
        }).start();
    }

    private void showVariables(JSONArray arr) {
        variablesBox.removeAllViews();
        if (arr == null || arr.length() == 0) {
            variablesBox.addView(Ui.text(this, "No variables yet.",
                    13, false, Ui.SUB));
            return;
        }
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o == null) continue;
            final String name = o.optString("name", "");
            final String value = o.optString("value", "");
            String sub = value + " - updated "
                    + Ui.day(o.optString("updated_at", ""));
            variablesBox.addView(Ui.row(this, name, sub,
                    v -> variableActions(name, value)));
            variablesBox.addView(Ui.divider(this));
        }
    }

    // ---------- row actions ----------

    private void secretActions(final String name) {
        Theme.dialog(this)
                .setTitle(name)
                .setItems(new String[]{"Update value", "Delete"},
                        (d, which) -> {
                            if (which == 0) {
                                showSecretDialog(name);
                            } else {
                                confirmDelete(true, name);
                            }
                        })
                .show();
    }

    private void variableActions(final String name,
            final String value) {
        Theme.dialog(this)
                .setTitle(name)
                .setItems(new String[]{"Update value", "Delete"},
                        (d, which) -> {
                            if (which == 0) {
                                showVariableDialog(name, value);
                            } else {
                                confirmDelete(false, name);
                            }
                        })
                .show();
    }

    private void confirmDelete(final boolean secret,
            final String name) {
        Theme.dialog(this)
                .setTitle("Delete " + name + "?")
                .setMessage(secret
                        ? "The secret is removed from this repo. "
                                + "Workflows that read it will "
                                + "find it empty. This cannot be "
                                + "undone."
                        : "The variable is removed from this repo. "
                                + "This cannot be undone.")
                .setNegativeButton("Keep", null)
                .setPositiveButton("Delete", (d, w) -> {
                    witness("deleting " + name + "...");
                    new Thread(() -> {
                        try {
                            Api.delete(this, "/repos/" + fullName
                                    + (secret
                                            ? "/actions/secrets/"
                                            : "/actions/variables/")
                                    + name);
                            runOnUiThread(() -> {
                                witness(name + " deleted");
                                loadAll();
                            });
                        } catch (Exception e) {
                            String m = e.getMessage();
                            runOnUiThread(() -> witness(
                                    "delete refused: " + m));
                        }
                    }).start();
                })
                .show();
    }

    // ---------- the secret dialog ----------

    private void showSecretDialog(final String existing) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(Ui.dp(this, 16), Ui.dp(this, 8),
                Ui.dp(this, 16), Ui.dp(this, 4));
        final EditText nameField;
        if (existing == null) {
            nameField = new EditText(this);
            nameField.setHint("NAME_IN_CAPITALS");
            nameField.setSingleLine(true);
            box.addView(nameField);
        } else {
            nameField = null;
            box.addView(Ui.text(this, existing, 15, true, Ui.INK));
        }
        final EditText valueField = new EditText(this);
        valueField.setHint("Value - or pick the file that holds it");
        valueField.setMinLines(2);
        box.addView(valueField);
        Button pick = Theme.button(this, "Pick file");
        pick.setOnClickListener(v -> {
            activeValueField = valueField;
            Intent in = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            in.addCategory(Intent.CATEGORY_OPENABLE);
            in.setType("*/*");
            startActivityForResult(in, REQ_PICK);
        });
        box.addView(pick);
        AlertDialog dialog = Theme.dialog(this)
                .setTitle(existing == null ? "New secret"
                        : "Update " + existing)
                .setView(box)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Save sealed", null)
                .create();
        dialog.setOnShowListener(d -> dialog.getButton(
                AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
                    String name = existing != null ? existing
                            : cleanName(nameField.getText()
                                    .toString());
                    String value = valueField.getText().toString().trim();
                    if (existing == null && !validName(name)) {
                        toast("Name: capitals, digits, underscore; "
                                + "no leading digit, no GITHUB_ "
                                + "prefix");
                        return;
                    }
                    if (value.isEmpty()) {
                        toast("The value is empty");
                        return;
                    }
                    dialog.dismiss();
                    saveSecret(name, value);
                }));
        dialog.show();
    }

    private void saveSecret(final String name, final String value) {
        witness("sealing " + name + " on this phone...");
        new Thread(() -> {
            try {
                String keyBody = Api.get(this, "/repos/" + fullName
                        + "/actions/secrets/public-key");
                JSONObject ko = new JSONObject(keyBody);
                byte[] pk = android.util.Base64.decode(
                        ko.getString("key"),
                        android.util.Base64.DEFAULT);
                byte[] sealed = SealedBox.seal(
                        value.getBytes("UTF-8"), pk);
                JSONObject body = new JSONObject();
                body.put("encrypted_value",
                        android.util.Base64.encodeToString(sealed,
                                android.util.Base64.NO_WRAP));
                body.put("key_id", ko.getString("key_id"));
                Api.put(this, "/repos/" + fullName
                        + "/actions/secrets/" + name,
                        body.toString());
                runOnUiThread(() -> {
                    witness(name + " set - sealed here, sent as "
                            + "ciphertext");
                    loadSecrets();
                });
            } catch (Exception e) {
                String m = e.getMessage();
                runOnUiThread(() -> witness(
                        "could not set " + name + ": " + m));
            }
        }).start();
    }

    // ---------- the variable dialog ----------

    private void showVariableDialog(final String existing,
            String currentValue) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(Ui.dp(this, 16), Ui.dp(this, 8),
                Ui.dp(this, 16), Ui.dp(this, 4));
        final EditText nameField;
        if (existing == null) {
            nameField = new EditText(this);
            nameField.setHint("NAME_IN_CAPITALS");
            nameField.setSingleLine(true);
            box.addView(nameField);
        } else {
            nameField = null;
            box.addView(Ui.text(this, existing, 15, true, Ui.INK));
        }
        final EditText valueField = new EditText(this);
        valueField.setHint("Value");
        valueField.setText(currentValue);
        box.addView(valueField);
        AlertDialog dialog = Theme.dialog(this)
                .setTitle(existing == null ? "New variable"
                        : "Update " + existing)
                .setView(box)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Save", null)
                .create();
        dialog.setOnShowListener(d -> dialog.getButton(
                AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
                    String name = existing != null ? existing
                            : cleanName(nameField.getText()
                                    .toString());
                    String value = valueField.getText().toString().trim();
                    if (existing == null && !validName(name)) {
                        toast("Name: capitals, digits, underscore; "
                                + "no leading digit, no GITHUB_ "
                                + "prefix");
                        return;
                    }
                    dialog.dismiss();
                    saveVariable(existing != null, name, value);
                }));
        dialog.show();
    }

    private void saveVariable(final boolean update,
            final String name, final String value) {
        witness("saving variable " + name + "...");
        new Thread(() -> {
            try {
                JSONObject body = new JSONObject();
                body.put("name", name);
                body.put("value", value);
                if (update) {
                    Api.patch(this, "/repos/" + fullName
                            + "/actions/variables/" + name,
                            body.toString());
                } else {
                    Api.post(this, "/repos/" + fullName
                            + "/actions/variables",
                            body.toString());
                }
                runOnUiThread(() -> {
                    witness("variable " + name + " saved");
                    loadVariables();
                });
            } catch (Exception e) {
                String m = e.getMessage();
                runOnUiThread(() -> witness(
                        "could not save " + name + ": " + m));
            }
        }).start();
    }

    // ---------- the file road ----------

    @Override
    protected void onActivityResult(int requestCode,
            int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQ_PICK || resultCode != RESULT_OK
                || data == null || data.getData() == null) {
            return;
        }
        final Uri uri = data.getData();
        new Thread(() -> {
            try {
                InputStream in = getContentResolver()
                        .openInputStream(uri);
                if (in == null) throw new Exception("no stream");
                ByteArrayOutputStream out =
                        new ByteArrayOutputStream();
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) > 0) {
                    out.write(buf, 0, n);
                    if (out.size() > MAX_VALUE_BYTES) {
                        throw new Exception("file is larger "
                                + "than GitHub's 48 KB secret "
                                + "limit");
                    }
                }
                in.close();
                String text = new String(out.toByteArray(),
                        "UTF-8");
                while (text.endsWith("\n") || text.endsWith("\r")) {
                    text = text.substring(0, text.length() - 1);
                }
                final String value = text;
                runOnUiThread(() -> {
                    if (activeValueField != null) {
                        activeValueField.setText(value);
                    }
                    witness("file read whole - " + value.length()
                            + " characters, trailing newline "
                            + "trimmed");
                });
            } catch (Exception e) {
                String m = e.getMessage();
                runOnUiThread(() -> witness(
                        "could not read the file: " + m));
            }
        }).start();
    }

    // ---------- names ----------

    private String cleanName(String raw) {
        return raw == null ? ""
                : raw.trim().toUpperCase(Locale.US);
    }

    private boolean validName(String name) {
        if (name == null || name.isEmpty()
                || name.startsWith("GITHUB_")) {
            return false;
        }
        char first = name.charAt(0);
        if (first >= '0' && first <= '9') return false;
        for (int i = 0; i < name.length(); i++) {
            char c = name.charAt(i);
            boolean ok = (c >= 'A' && c <= 'Z')
                    || (c >= '0' && c <= '9') || c == '_';
            if (!ok) return false;
        }
        return true;
    }

    private void toast(String msg) {
        Toast.makeText(this, msg, Toast.LENGTH_LONG).show();
    }
}

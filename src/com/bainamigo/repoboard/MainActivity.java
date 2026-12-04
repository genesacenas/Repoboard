package com.bainamigo.repoboard;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** RepoBoard Door 1 — the manager's desk, direct face.
 *
 *  GitHub's website is a wrapper over GitHub's API; this app
 *  skips the wrapper. The user pastes his own personal access
 *  token once (kept in app-private storage, spoken only to
 *  api.github.com) and his repositories stand in one list,
 *  narrowed as he types — his standing interface. A tap opens
 *  the repo's own face: branches, commits, files, issues.
 *  Door 2 (v1.2.0) adds writing in FileActivity; it needs the
 *  token's Contents permission raised to Read and write —
 *  read-only still reads every door.
 *  Door 4 (v1.4.0) adds creating a repository from the desk:
 *  name, description, and the private switch, behind a
 *  confirm dialog; the newborn repo arrives with a README
 *  and a main branch (auto_init), ready for every door. It
 *  needs the token's Administration permission — without it
 *  GitHub refuses with its own 403 words, as Issues did.
 *
 *  No header block: the window opens on the instrument panel
 *  (status + witness), the way ChargeFinder and SoundBoard do.
 */
public class MainActivity extends Activity {

    private static class Repo {
        String name, fullName, desc, lang;
        int stars;
        boolean priv;
        String updated;
    }

    private final List<Repo> repos = new ArrayList<>();
    private TextView statusView;
    private TextView witnessView;
    private EditText narrowField;
    private EditText tokenField;
    private LinearLayout listBox;
    private String login = "";
    private boolean creating = false;
    private String dressedAs = "";
    private Button sortBtn;
    private int sortMode = -1;
    private final Map<String, String> buildLines =
            new HashMap<>();
    private final Map<String, Integer> buildColors =
            new HashMap<>();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Theme.apply(this);
        dressedAs = Theme.signature(this);
        buildUi();
        String crash = App.getAndClearCrash(this);
        if (crash != null) {
            String first = crash.split("\n")[0];
            witness("last run crashed: " + first);
        }
        if (!Api.token(this).isEmpty()) {
            witness("token kept on this phone — asking GitHub…");
            loadUserAndRepos();
        } else {
            witness("no token yet — paste yours above, then Save");
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        // Back from Settings in a new dress: rebuild.
        if (!Theme.signature(this).equals(dressedAs)) {
            recreate();
        }
    }

    private void buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(Ui.dp(this, 12), Ui.dp(this, 10),
                Ui.dp(this, 12), Ui.dp(this, 8));
        root.setBackgroundColor(Theme.BG);

        // Token row: his own credential, entered once.
        LinearLayout tokenRow = new LinearLayout(this);
        tokenRow.setOrientation(LinearLayout.HORIZONTAL);
        tokenField = new EditText(this);
        tokenField.setHint(Api.token(this).isEmpty()
                ? "GitHub personal access token"
                : "token saved — paste to replace");
        tokenField.setSingleLine(true);
        tokenField.setInputType(InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        tokenField.setTextSize(13);
        tokenField.setTextColor(Ui.INK);
        tokenField.setHintTextColor(Ui.SUB);
        tokenRow.addView(tokenField, new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        Button saveBtn = Theme.button(this, "Save");
        saveBtn.setOnClickListener(v -> {
            String t = tokenField.getText().toString().trim();
            if (t.isEmpty()) {
                witness("the token field is empty — nothing saved");
                return;
            }
            Api.saveToken(this, t);
            tokenField.setText("");
            tokenField.setHint("token saved — paste to replace");
            witness("token saved on this phone — asking GitHub…");
            loadUserAndRepos();
        });
        tokenRow.addView(saveBtn);
        Button loadBtn = Theme.button(this, "Load");
        loadBtn.setOnClickListener(v -> {
            if (Api.token(this).isEmpty()) {
                witness("no token yet — paste yours above, then Save");
            } else {
                loadUserAndRepos();
            }
        });
        tokenRow.addView(loadBtn);
        root.addView(tokenRow);

        // Door 4: a new repository is born from the desk.
        Button newRepoBtn = Theme.button(this,
                "New repository");
        newRepoBtn.setOnClickListener(v -> openCreator());
        LinearLayout deskRow = new LinearLayout(this);
        deskRow.setOrientation(LinearLayout.HORIZONTAL);
        deskRow.addView(newRepoBtn,
                new LinearLayout.LayoutParams(0,
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        1f));
        Button settingsBtn = Theme.button(this, "Settings");
        settingsBtn.setOnClickListener(v -> startActivity(
                new Intent(this, SettingsActivity.class)));
        deskRow.addView(settingsBtn);
        root.addView(deskRow);

        statusView = Ui.text(this, "Repos: not loaded", 14, true,
                Ui.INK);
        root.addView(statusView);
        witnessView = Ui.text(this, "GitHub: standing by", 12, false,
                Ui.SUB);
        root.addView(witnessView);

        narrowField = new EditText(this);
        narrowField.setHint("Type to narrow the list");
        narrowField.setSingleLine(true);
        narrowField.setTextSize(14);
        narrowField.setTextColor(Ui.INK);
        narrowField.setHintTextColor(Ui.SUB);
        narrowField.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int a,
                                          int b, int c) {
            }

            @Override
            public void onTextChanged(CharSequence s, int a, int b,
                                      int c) {
                renderList();
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        });
        LinearLayout narrowRow = new LinearLayout(this);
        narrowRow.setOrientation(LinearLayout.HORIZONTAL);
        narrowRow.addView(narrowField,
                new LinearLayout.LayoutParams(0,
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        1f));
        sortBtn = Theme.button(this, sortLabel());
        sortBtn.setOnClickListener(v -> pickSort());
        narrowRow.addView(sortBtn);
        root.addView(narrowRow);

        ScrollView scroll = new ScrollView(this);
        listBox = new LinearLayout(this);
        listBox.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(listBox);
        root.addView(scroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        TextView footer = Ui.text(this,
                "Developed by Bain Amigo", 11, false,
                Ui.SUB);
        footer.setGravity(android.view.Gravity.CENTER);
        root.addView(footer);

        setContentView(root);
    }

    private void witness(String msg) {
        String time = new SimpleDateFormat("HH:mm:ss",
                Locale.US).format(new Date());
        witnessView.setText("GitHub: " + msg + " · " + time);
    }

    private int sortMode() {
        if (sortMode < 0) {
            sortMode = getSharedPreferences("repoboard",
                    MODE_PRIVATE).getInt("sort_mode", 0);
        }
        return sortMode;
    }

    private String sortLabel() {
        switch (sortMode()) {
            case 1:
                return "Sort: A\u2013Z";
            case 2:
                return "Sort: Oldest";
            default:
                return "Sort: Newest";
        }
    }

    private void pickSort() {
        final String[] names = {"Newest first", "Name A\u2013Z",
                "Oldest first"};
        new AlertDialog.Builder(this)
                .setTitle("Sort the repo list")
                .setSingleChoiceItems(names, sortMode(),
                        (d, w) -> {
                            sortMode = w;
                            getSharedPreferences("repoboard",
                                    MODE_PRIVATE).edit()
                                    .putInt("sort_mode", w).apply();
                            sortBtn.setText(sortLabel());
                            d.dismiss();
                            witness("list sorted - " + names[w]
                                    .toLowerCase(Locale.US));
                            renderList();
                        })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void loadUserAndRepos() {
        witness("asking GitHub…");
        new Thread(() -> {
            try {
                JSONObject me = new JSONObject(
                        Api.get(this, "/user"));
                final String who = me.optString("login", "");
                // Every page, not just the first 100 (cap: 1000).
                JSONArray arr = new JSONArray();
                for (int pg = 1; pg <= 10; pg++) {
                    JSONArray one = new JSONArray(Api.get(this,
                            "/user/repos?per_page=100&sort=updated"
                                    + "&page=" + pg));
                    for (int k = 0; k < one.length(); k++) {
                        arr.put(one.get(k));
                    }
                    if (one.length() < 100) break;
                }
                final List<Repo> found = new ArrayList<>();
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject o = arr.getJSONObject(i);
                    Repo r = new Repo();
                    r.name = o.optString("name", "");
                    r.fullName = o.optString("full_name", r.name);
                    r.desc = o.optString("description", "");
                    if ("null".equals(r.desc)) r.desc = "";
                    r.lang = o.optString("language", "");
                    if ("null".equals(r.lang)) r.lang = "";
                    r.stars = o.optInt("stargazers_count", 0);
                    r.priv = o.optBoolean("private", false);
                    r.updated = o.optString("updated_at", "");
                    found.add(r);
                }
                runOnUiThread(() -> {
                    creating = false;
                    login = who;
                    repos.clear();
                    repos.addAll(found);
                    buildLines.clear();
                    buildColors.clear();
                    statusView.setText("Repos of " + login
                            + ": " + repos.size());
                    witness("GitHub answered — " + repos.size()
                            + " repos");
                    renderList();
                });
            } catch (Exception e) {
                final String msg = e.getMessage();
                runOnUiThread(() -> witness("GitHub refused: "
                        + msg));
            }
        }).start();
    }

    private void renderList() {
        // While the create form stands in the list's place, the
        // narrowing field must not wipe it (the import race's
        // lesson, applied at the desk).
        if (creating) return;
        listBox.removeAllViews();
        String q = narrowField.getText().toString()
                .toLowerCase(Locale.US).trim();
        List<Repo> ordered = new ArrayList<>(repos);
        if (sortMode() == 1) {
            Collections.sort(ordered, (a, b) -> a.name
                    .compareToIgnoreCase(b.name));
        } else if (sortMode() == 2) {
            Collections.sort(ordered, (a, b) -> a.updated
                    .compareTo(b.updated));
        } else {
            Collections.sort(ordered, (a, b) -> b.updated
                    .compareTo(a.updated));
        }
        int shown = 0;
        for (Repo r : ordered) {
            String hay = (r.name + " " + r.desc + " " + r.lang)
                    .toLowerCase(Locale.US);
            if (!q.isEmpty() && !hay.contains(q)) continue;
            StringBuilder sub = new StringBuilder();
            sub.append(r.priv ? "private" : "public");
            if (!r.lang.isEmpty()) sub.append(" · ").append(r.lang);
            sub.append(" · ★ ").append(r.stars);
            sub.append(" · ").append(Ui.day(r.updated));
            if (!r.desc.isEmpty()) {
                sub.append("\n").append(r.desc);
            }
            final Repo hit = r;
            LinearLayout rowView = Ui.row(this, r.name,
                    sub.toString(), v -> {
                        Intent in = new Intent(this,
                                RepoActivity.class);
                        in.putExtra("full_name", hit.fullName);
                        startActivity(in);
                    });
            TextView bs = Ui.text(this, "Last build: asking...",
                    12, false, Ui.SUB);
            rowView.addView(bs);
            listBox.addView(rowView);
            fillBuildStatus(hit, bs);
            listBox.addView(Ui.divider(this));
            shown++;
        }
        if (repos.isEmpty()) {
            listBox.addView(Ui.text(this,
                    "No repos loaded yet.", 13, false, Ui.SUB));
        } else if (shown == 0) {
            listBox.addView(Ui.text(this,
                    "Nothing matches the narrowing.", 13, false,
                    Ui.SUB));
        }
    }

    // The repo face's build line, in miniature on the desk:
    // the same verdict and the same colors, read from the
    // same runs. Answers are kept, so narrowing the list
    // re-asks nothing; a fresh Load asks again.
    private void fillBuildStatus(final Repo r,
            final TextView tv) {
        String kept = buildLines.get(r.fullName);
        if (kept != null) {
            tv.setText(kept);
            Integer c = buildColors.get(r.fullName);
            if (c != null) tv.setTextColor(c);
            return;
        }
        new Thread(() -> {
            String line;
            int color;
            try {
                JSONObject o = new JSONObject(Api.get(this,
                        "/repos/" + r.fullName
                                + "/actions/runs?per_page=1"));
                JSONArray runs = o.optJSONArray("workflow_runs");
                if (o.optInt("total_count", 0) == 0
                        || runs == null || runs.length() == 0) {
                    line = "Last build: none on record";
                    color = Ui.SUB;
                } else {
                    JSONObject run = runs.getJSONObject(0);
                    String status = run.optString("status", "");
                    String verdict = run.optString(
                            "conclusion", "");
                    String wname = run.optString("name", "");
                    int num = run.optInt("run_number", 0);
                    String when = Ui.day(
                            run.optString("updated_at", ""));
                    if (!"completed".equals(status)) {
                        line = "Last build: ... RUNNING - "
                                + wname + " #" + num + " - " + when;
                        color = Color.rgb(191, 87, 0);
                    } else if ("success".equals(verdict)) {
                        line = "Last build: \u2713 SUCCESS - "
                                + wname + " #" + num + " - " + when;
                        color = Color.rgb(27, 94, 32);
                    } else if ("failure".equals(verdict)) {
                        line = "Last build: \u2717 FAILED - "
                                + wname + " #" + num + " - " + when;
                        color = Color.rgb(183, 28, 28);
                    } else {
                        line = "Last build: " + verdict
                                .toUpperCase(Locale.US) + " - "
                                + wname + " #" + num + " - " + when;
                        color = Ui.SUB;
                    }
                }
            } catch (Exception e) {
                line = "Last build: not readable - "
                        + e.getMessage();
                color = Ui.SUB;
            }
            final String fLine = line;
            final int fColor = color;
            buildLines.put(r.fullName, fLine);
            buildColors.put(r.fullName, fColor);
            runOnUiThread(() -> {
                if (isFinishing()) return;
                tv.setText(fLine);
                tv.setTextColor(fColor);
            });
        }).start();
    }

    private void openCreator() {
        if (Api.token(this).isEmpty()) {
            new AlertDialog.Builder(this)
                    .setTitle("No token yet")
                    .setMessage("Creating a repository speaks"
                            + " with your token. Paste it above"
                            + " and Save first — nothing was"
                            + " created.")
                    .setPositiveButton("OK", null)
                    .show();
            return;
        }
        creating = true;
        listBox.removeAllViews();
        listBox.addView(Ui.text(this,
                "New repository — born with a README and a main"
                        + " branch, ready to manage.",
                13, true, Ui.INK));
        listBox.addView(Ui.text(this, "Name", 12, false, Ui.SUB));
        final EditText nameEt = new EditText(this);
        nameEt.setHint("e.g. SoundBoard — letters, numbers,"
                + " dashes, dots, underscores");
        nameEt.setSingleLine(true);
        nameEt.setTextSize(14);
        listBox.addView(nameEt);
        listBox.addView(Ui.text(this, "Description (optional)",
                12, false, Ui.SUB));
        final EditText descEt = new EditText(this);
        descEt.setHint("What this project is");
        descEt.setSingleLine(true);
        descEt.setTextSize(14);
        listBox.addView(descEt);
        final CheckBox privBox = new CheckBox(this);
        privBox.setText("Private — only you can see it");
        privBox.setTextSize(14);
        listBox.addView(privBox);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        Button goBtn = Theme.button(this, "Create…");
        goBtn.setOnClickListener(v -> confirmCreate(
                nameEt.getText().toString(),
                descEt.getText().toString(),
                privBox.isChecked()));
        row.addView(goBtn, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        Button cancelBtn = Theme.button(this, "Cancel");
        cancelBtn.setOnClickListener(v -> {
            creating = false;
            renderList();
        });
        row.addView(cancelBtn, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        listBox.addView(row);
        witness("new repository — nothing is created until you"
                + " confirm");
    }

    private void confirmCreate(String rawName, String rawDesc,
            final boolean priv) {
        final String name = rawName == null ? ""
                : rawName.trim();
        final String desc = rawDesc == null ? ""
                : rawDesc.trim();
        if (name.isEmpty()) {
            new AlertDialog.Builder(this)
                    .setTitle("Name the repository first")
                    .setMessage("GitHub cannot create a nameless"
                            + " repository. Nothing was created.")
                    .setPositiveButton("OK", null)
                    .show();
            return;
        }
        if (!name.matches("[A-Za-z0-9._-]+")
                || name.startsWith(".") || name.startsWith("-")) {
            new AlertDialog.Builder(this)
                    .setTitle("That name cannot stand")
                    .setMessage("GitHub names take letters,"
                            + " numbers, dashes, dots and"
                            + " underscores, and cannot start with"
                            + " a dot or a dash. Nothing was"
                            + " created.")
                    .setPositiveButton("OK", null)
                    .show();
            return;
        }
        String owner = login.isEmpty() ? "your account" : login;
        new AlertDialog.Builder(this)
                .setTitle("Create this repository?")
                .setMessage(name + "\non " + owner + "\n"
                        + (priv ? "Private — only you can see it"
                                : "Public — anyone can see it")
                        + "\nBorn with a README and a main branch.")
                .setPositiveButton("Create",
                        (d, w) -> doCreate(name, desc, priv))
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void doCreate(final String name, final String desc,
            final boolean priv) {
        witness("asking GitHub to create " + name + "…");
        new Thread(() -> {
            try {
                JSONObject payload = new JSONObject();
                payload.put("name", name);
                if (!desc.isEmpty()) {
                    payload.put("description", desc);
                }
                payload.put("private", priv);
                payload.put("auto_init", true);
                String resp = Api.post(this, "/user/repos",
                        payload.toString());
                JSONObject o = new JSONObject(resp);
                final String full = o.optString("full_name", name);
                runOnUiThread(() -> {
                    creating = false;
                    listBox.removeAllViews();
                    listBox.addView(Ui.text(this,
                            "Created " + full + "\n"
                                    + (priv ? "private" : "public")
                                    + " — born with a README and"
                                    + " a main branch.",
                            13, false, Ui.INK));
                    Button openBtn = Theme.button(this,
                            "Open it");
                    openBtn.setOnClickListener(v -> {
                        Intent in = new Intent(this,
                                RepoActivity.class);
                        in.putExtra("full_name", full);
                        startActivity(in);
                    });
                    listBox.addView(openBtn);
                    Button backBtn = Theme.button(this,
                            "Back to my repos");
                    backBtn.setOnClickListener(
                            v -> loadUserAndRepos());
                    listBox.addView(backBtn);
                    witness("repo created — " + full);
                });
            } catch (Exception e) {
                final String msg = e.getMessage();
                runOnUiThread(() -> witness("GitHub refused: "
                        + msg));
            }
        }).start();
    }
}

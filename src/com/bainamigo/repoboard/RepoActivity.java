package com.bainamigo.repoboard;

import android.app.Activity;
import android.graphics.Color;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** One repository's face: its facts on top, then four doors —
 *  Files (browse and read), Commits (the recent record),
 *  Branches (the standing lines), Issues (the open board,
 *  added in v1.1.0). The app reads; it does not write. */
public class RepoActivity extends Activity {

    private String fullName;
    private TextView factsView;
    private TextView witnessView;
    private TextView buildView;
    private LinearLayout contentBox;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Theme.apply(this);
        fullName = getIntent().getStringExtra("full_name");
        if (fullName == null) fullName = "";
        buildUi();
        loadFacts();
        loadBuildStatus();
    }

    private void buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(Ui.dp(this, 12), Ui.dp(this, 10),
                Ui.dp(this, 12), Ui.dp(this, 8));

        TextView title = Ui.text(this, fullName, 17, true, Ui.INK);
        root.addView(title);
        factsView = Ui.text(this, "…", 13, false, Ui.SUB);
        root.addView(factsView);
        witnessView = Ui.text(this, "Repo: standing by", 12, false,
                Ui.SUB);
        root.addView(witnessView);
        buildView = Ui.text(this, "Last build: asking...", 13, true,
                Ui.SUB);
        root.addView(buildView);

        LinearLayout doors = new LinearLayout(this);
        doors.setOrientation(LinearLayout.HORIZONTAL);
        Button filesBtn = Theme.button(this, "Files");
        filesBtn.setOnClickListener(v -> {
            Intent in = new Intent(this, FileActivity.class);
            in.putExtra("full_name", fullName);
            in.putExtra("path", "");
            startActivity(in);
        });
        doors.addView(filesBtn, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        Button commitsBtn = Theme.button(this, "Commits");
        commitsBtn.setOnClickListener(v -> loadCommits());
        doors.addView(commitsBtn, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        Button branchesBtn = Theme.button(this, "Branches");
        branchesBtn.setOnClickListener(v -> loadBranches());
        doors.addView(branchesBtn, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        Button issuesBtn = Theme.button(this, "Issues");
        issuesBtn.setOnClickListener(v -> loadIssues());
        doors.addView(issuesBtn, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        // Four doors share the row. v1.1.1 shrank the text to
        // 13sp and BRANCHES still wrapped in Bain's frames —
        // the width was being spent on the button's own chrome:
        // the Material minimum width and 16dp side padding.
        // v1.2.2 takes the chrome off instead.
        for (int i = 0; i < doors.getChildCount(); i++) {
            Button b = (Button) doors.getChildAt(i);
            b.setTextSize(13);
            b.setMinWidth(0);
            b.setMinimumWidth(0);
            b.setPadding(Ui.dp(this, 4), b.getPaddingTop(),
                    Ui.dp(this, 4), b.getPaddingBottom());
        }
        root.addView(doors);

        // Door 3 (v1.3.0): the whole repo as a zip, streamed
        // into Downloads — the export road.
        Button exportBtn = Theme.button(this, "Export repo (.zip)");
        exportBtn.setOnClickListener(v -> doExport());
        root.addView(exportBtn);
        Button apkBtn = Theme.button(this, "Download APK");
        apkBtn.setOnClickListener(v -> doDownloadApk());
        root.addView(apkBtn);
        Button releasesBtn = Theme.button(this, "Releases");
        releasesBtn.setOnClickListener(v -> loadReleases());
        root.addView(releasesBtn);
        Button cloneBtn = Theme.button(this, "Clone command");
        cloneBtn.setOnClickListener(v -> copyCloneCommand());
        root.addView(cloneBtn);
        Button shareRepoBtn = Theme.button(this,
                "Share repository");
        shareRepoBtn.setOnClickListener(v -> shareRepository());
        root.addView(shareRepoBtn);
        Button shareApkBtn = Theme.button(this, "Share APK");
        shareApkBtn.setOnClickListener(v -> doShareApk());
        root.addView(shareApkBtn);

        ScrollView scroll = new ScrollView(this);
        contentBox = new LinearLayout(this);
        contentBox.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(contentBox);
        root.addView(scroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        root.setBackgroundColor(Theme.BG);
        setContentView(root);
    }

    private void witness(String msg) {
        String time = new SimpleDateFormat("HH:mm:ss",
                Locale.US).format(new Date());
        witnessView.setText("Repo: " + msg + " · " + time);
    }

    // The clone command, copied whole: one tap here, one
    // paste in Termux, and the repo stands on the phone as
    // a working clone - the road every patch travels.
    private void copyCloneCommand() {
        String cmd = "git clone https://github.com/"
                + fullName + ".git";
        ClipboardManager cm = (ClipboardManager)
                getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm != null) {
            cm.setPrimaryClip(ClipData.newPlainText(
                    "git clone", cmd));
        }
        witness("clone command copied - paste it in Termux");
    }

    // The repo's address, handed to the share sheet: one
    // tap and the link travels by whatever app the user
    // picks - message, mail, or post.
    private void shareRepository() {
        Intent send = new Intent(Intent.ACTION_SEND);
        send.setType("text/plain");
        send.putExtra(Intent.EXTRA_TEXT,
                "https://github.com/" + fullName);
        startActivity(Intent.createChooser(send,
                "Share repository"));
        witness("share sheet opened - the repo link travels");
    }

    // Share APK walks the same shelf as Download APK;
    // the tap downloads the chosen build and hands the
    // file itself to the share sheet instead of the
    // installer.
    private void doShareApk() {
        final String owner = fullName.contains("/") ? fullName.substring(0, fullName.indexOf('/')) : fullName;
        final String repo = fullName.contains("/") ? fullName.substring(fullName.indexOf('/') + 1) : fullName;
        final ApkDownloader d = new ApkDownloader(this, Api.token(this));
        witness("asking for the build shelf\u2026");
        d.listArtifacts(owner, repo, new ApkDownloader.ListCallback() {
            public void onArtifacts(List<ApkDownloader.Artifact> list) {
                showArtifactShelf(owner, repo, d, list,
                        shareCallbacks(), true);
            }
            public void onError(String m) {
                witness("no artifact shelf (" + m + "), trying latest release\u2026");
                releaseChain(owner, repo, d, shareCallbacks());
            }
        });
    }

    private ApkDownloader.Callback shareCallbacks() {
        return new ApkDownloader.Callback() {
            public void onStatus(String m) { witness(m); }
            public void onDone(android.net.Uri apk) {
                witness("downloaded, opening the share sheet");
                Intent send = new Intent(Intent.ACTION_SEND);
                send.setType(
                        "application/vnd.android.package-archive");
                send.putExtra(Intent.EXTRA_STREAM, apk);
                send.addFlags(
                        Intent.FLAG_GRANT_READ_URI_PERMISSION);
                startActivity(Intent.createChooser(send,
                        "Share APK"));
            }
            public void onError(String e) {
                witness("download failed: " + e);
            }
        };
    }

    private void loadFacts() {
        witness("asking for the repo's facts…");
        new Thread(() -> {
            try {
                JSONObject o = new JSONObject(Api.get(this,
                        "/repos/" + fullName));
                String desc = o.optString("description", "");
                if ("null".equals(desc)) desc = "";
                String lang = o.optString("language", "");
                if ("null".equals(lang)) lang = "";
                final String facts = (desc.isEmpty() ? "" : desc + "\n")
                        + "default branch: "
                        + o.optString("default_branch", "")
                        + " · ★ " + o.optInt("stargazers_count", 0)
                        + " · forks " + o.optInt("forks_count", 0)
                        + " · open issues "
                        + o.optInt("open_issues_count", 0)
                        + (lang.isEmpty() ? "" : " · " + lang)
                        + " · updated " + Ui.day(
                                o.optString("updated_at", ""));
                runOnUiThread(() -> {
                    factsView.setText(facts);
                    witness("facts in — pick a door");
                });
            } catch (Exception e) {
                final String msg = e.getMessage();
                runOnUiThread(() -> witness("GitHub refused: "
                        + msg));
            }
        }).start();
    }

    // The last build's verdict, read from the Actions runs:
    // success, failure, still running, or none on record -
    // stated on the face, in color, so no door has to be
    // opened to learn whether the repo's pipeline is green.
    private void loadBuildStatus() {
        new Thread(() -> {
            try {
                JSONObject o = new JSONObject(Api.get(this,
                        "/repos/" + fullName
                                + "/actions/runs?per_page=1"));
                JSONArray runs = o.optJSONArray("workflow_runs");
                if (o.optInt("total_count", 0) == 0
                        || runs == null || runs.length() == 0) {
                    runOnUiThread(() -> {
                        buildView.setText(
                                "Last build: none on record");
                        buildView.setTextColor(Ui.SUB);
                    });
                    return;
                }
                JSONObject r = runs.getJSONObject(0);
                String status = r.optString("status", "");
                String verdict = r.optString("conclusion", "");
                String name = r.optString("name", "");
                int num = r.optInt("run_number", 0);
                String when = Ui.day(r.optString("updated_at", ""));
                final String line;
                final int color;
                if (!"completed".equals(status)) {
                    line = "Last build: ... RUNNING - " + name
                            + " #" + num + " - " + when;
                    color = Color.rgb(191, 87, 0);
                } else if ("success".equals(verdict)) {
                    line = "Last build: \u2713 SUCCESS - " + name
                            + " #" + num + " - " + when;
                    color = Color.rgb(27, 94, 32);
                } else if ("failure".equals(verdict)) {
                    line = "Last build: \u2717 FAILED - " + name
                            + " #" + num + " - " + when;
                    color = Color.rgb(183, 28, 28);
                } else {
                    line = "Last build: "
                            + verdict.toUpperCase(Locale.US)
                            + " - " + name + " #" + num
                            + " - " + when;
                    color = Ui.SUB;
                }
                runOnUiThread(() -> {
                    buildView.setText(line);
                    buildView.setTextColor(color);
                });
            } catch (Exception e) {
                final String msg = e.getMessage();
                runOnUiThread(() -> {
                    buildView.setText("Last build: not readable - "
                            + msg);
                    buildView.setTextColor(Ui.SUB);
                });
            }
        }).start();
    }

    private void loadCommits() {
        witness("asking for commits…");
        contentBox.removeAllViews();
        new Thread(() -> {
            try {
                JSONArray arr = new JSONArray(Api.get(this,
                        "/repos/" + fullName
                                + "/commits?per_page=30"));
                runOnUiThread(() -> {
                    contentBox.removeAllViews();
                    if (arr.length() == 0) {
                        contentBox.addView(Ui.text(this,
                                "No commits.", 13, false, Ui.SUB));
                    }
                    for (int i = 0; i < arr.length(); i++) {
                        try {
                            JSONObject c = arr.getJSONObject(i);
                            JSONObject cm = c.getJSONObject("commit");
                            String msg = cm.optString("message", "");
                            String first = msg.split("\n")[0];
                            String sha = c.optString("sha", "");
                            if (sha.length() > 7) {
                                sha = sha.substring(0, 7);
                            }
                            JSONObject author =
                                    cm.getJSONObject("author");
                            String sub = author.optString("name", "")
                                    + " · " + Ui.day(author
                                            .optString("date", ""));
                            contentBox.addView(Ui.row(this,
                                    sha + "  " + first, sub, null));
                            contentBox.addView(Ui.divider(this));
                        } catch (Exception ignored) {
                        }
                    }
                    witness("commits in — " + arr.length());
                });
            } catch (Exception e) {
                final String msg = e.getMessage();
                runOnUiThread(() -> witness("GitHub refused: "
                        + msg));
            }
        }).start();
    }

    private void doDownloadApk() {
        final String owner = fullName.contains("/") ? fullName.substring(0, fullName.indexOf('/')) : fullName;
        final String repo = fullName.contains("/") ? fullName.substring(fullName.indexOf('/') + 1) : fullName;
        final ApkDownloader d = new ApkDownloader(this, Api.token(this));
        witness("asking for the build shelf…");
        d.listArtifacts(owner, repo, new ApkDownloader.ListCallback() {
            public void onArtifacts(List<ApkDownloader.Artifact> list) {
                showArtifactShelf(owner, repo, d, list,
                        apkCallbacks(d), false);
            }
            public void onError(String m) {
                witness("no artifact shelf (" + m + "), trying latest release…");
                releaseChain(owner, repo, d, apkCallbacks(d));
            }
        });
    }

    // The pick-a-build shelf: every artifact GitHub holds
    // for this repo, newest first. A tap downloads that
    // build — no longer only the newest. Expired builds
    // are named as expired where the tap lands. The
    // latest release stands at the foot of the shelf.
    private void showArtifactShelf(final String owner,
            final String repo, final ApkDownloader d,
            List<ApkDownloader.Artifact> list,
            final ApkDownloader.Callback cb,
            final boolean share) {
        contentBox.removeAllViews();
        if (list.isEmpty()) {
            contentBox.addView(Ui.text(this,
                    "No build artifacts on the shelf.",
                    13, false, Ui.SUB));
            witness("shelf empty — the release stands below");
        } else {
            contentBox.addView(Ui.text(this,
                    "Build artifacts — newest first. Tap one"
                            + (share
                                    ? " to download and share"
                                            + " that build."
                                    : " to download that build."),
                    13, false, Ui.SUB));
            contentBox.addView(Ui.divider(this));
            for (final ApkDownloader.Artifact a : list) {
                String sub = Ui.day(a.createdAt)
                        + " · " + (a.sizeBytes / 1024) + " KB"
                        + (a.sha.length() >= 7
                                ? " · " + a.sha.substring(0, 7) : "")
                        + (a.expired ? " · EXPIRED" : "");
                contentBox.addView(Ui.row(this, a.name, sub,
                        v -> {
                            if (a.expired) {
                                witness(a.name + " has expired"
                                        + " — GitHub keeps builds"
                                        + " about 90 days");
                                return;
                            }
                            witness("fetching " + a.name + "…");
                            d.downloadArtifact(owner, repo, a,
                                    cb);
                        }));
                contentBox.addView(Ui.divider(this));
            }
            witness("shelf in — " + list.size() + " builds");
        }
        contentBox.addView(Ui.row(this, "Latest release APK",
                "the newest tagged release instead",
                v -> releaseChain(owner, repo, d, cb)));
        contentBox.addView(Ui.divider(this));
    }

    private ApkDownloader.Callback apkCallbacks(
            final ApkDownloader d) {
        return new ApkDownloader.Callback() {
            public void onStatus(String m) { witness(m); }
            public void onDone(android.net.Uri apk) {
                witness("downloaded, opening installer");
                d.install(apk);
            }
            public void onError(String e) {
                witness("download failed: " + e);
            }
        };
    }

    private void releaseChain(final String owner,
            final String repo, final ApkDownloader d,
            final ApkDownloader.Callback cb) {
        d.downloadLatestRelease(owner, repo, cb);
    }

    private void doExport() {
        witness("exporting the repo as a zip…");
        final String repo = fullName.contains("/")
                ? fullName.substring(fullName.indexOf('/') + 1)
                : fullName;
        new Thread(() -> {
            try {
// The export carries the repo's latest tag, in
                // the snapshot and in the filename, so a zip in
                // Downloads names its own version. No tags: the
                // plain export of the default branch, as before.
                String tag = "";
                try {
                    JSONArray tags = new JSONArray(Api.get(this,
                            "/repos/" + fullName
                                    + "/tags?per_page=1"));
                    if (tags.length() > 0) {
                        tag = tags.getJSONObject(0)
                                .optString("name", "");
                    }
                } catch (Exception ignored) {
                }
                final String ref = tag;
                final String fileName = ref.isEmpty()
                        ? repo + ".zip"
                        : repo + "-" + ref + ".zip";
                long n = Api.download(this, Api.BASE + "/repos/"
                        + fullName + "/zipball"
                        + (ref.isEmpty() ? "" : "/" + ref), true,
                        fileName);
                final long size = n;
                runOnUiThread(() -> witness("exported — " + fileName
                        + " · " + (size / 1024) + " KB"
                        + " → Downloads"
                        + (ref.isEmpty() ? " · (no tags)" : "")));
            } catch (Exception e) {
                final String msg = e.getMessage();
                runOnUiThread(() -> witness("export refused: "
                        + msg));
            }
        }).start();
    }

    // The releases face: every published release with
    // its tag, its date, and what rides it. A tap on a
    // release shares that release's APK link - the
    // direct download address - so any stop on the
    // release road can be handed onward, not only the
    // latest. A release with no APK aboard says so at
    // the tap.
    private void loadReleases() {
        witness("asking for releases…");
        contentBox.removeAllViews();
        new Thread(() -> {
            try {
                JSONArray arr = new JSONArray(Api.get(this,
                        "/repos/" + fullName
                                + "/releases?per_page=30"));
                runOnUiThread(() -> {
                    contentBox.removeAllViews();
                    if (arr.length() == 0) {
                        contentBox.addView(Ui.text(this,
                                "No releases yet. Tag one in"
                                        + " Termux and it"
                                        + " stands here.",
                                13, false, Ui.SUB));
                        witness("no releases on record");
                        return;
                    }
                    contentBox.addView(Ui.text(this,
                            "Releases — newest first. Tap one"
                                    + " to share its APK link.",
                            13, false, Ui.SUB));
                    contentBox.addView(Ui.divider(this));
                    for (int i = 0; i < arr.length(); i++) {
                        final JSONObject r =
                                arr.optJSONObject(i);
                        if (r == null) continue;
                        String tag = r.optString("tag_name", "");
                        String name = r.optString("name", "");
                        if (name.isEmpty()
                                || "null".equals(name)) {
                            name = tag;
                        }
                        String apkUrl = "";
                        String assetsLine = "";
                        JSONArray assets =
                                r.optJSONArray("assets");
                        if (assets != null) {
                            for (int j = 0;
                                    j < assets.length(); j++) {
                                JSONObject a =
                                        assets.optJSONObject(j);
                                if (a == null) continue;
                                String an = a.optString(
                                        "name", "");
                                if (!assetsLine.isEmpty()) {
                                    assetsLine += ", ";
                                }
                                assetsLine += an + " ("
                                        + (a.optLong("size", 0)
                                                / 1024)
                                        + " KB)";
                                if (apkUrl.isEmpty()
                                        && an.toLowerCase(Locale.US)
                                                .endsWith(".apk")) {
                                    apkUrl = a.optString(
                                            "browser_download_url",
                                            "");
                                }
                            }
                        }
                        final String link = apkUrl;
                        final String ftag = tag;
                        String sub = tag
                                + (r.optBoolean("draft")
                                        ? " · DRAFT" : "")
                                + (r.optBoolean("prerelease")
                                        ? " · PRE" : "")
                                + " · " + Ui.day(r.optString(
                                        "published_at", ""))
                                + (assetsLine.isEmpty()
                                        ? " · no assets"
                                        : " · " + assetsLine);
                        contentBox.addView(Ui.row(this, name, sub,
                                v -> {
                            if (link.isEmpty()) {
                                witness(ftag + " carries no APK"
                                        + " - nothing to link");
                                return;
                            }
                            Intent send = new Intent(
                                    Intent.ACTION_SEND);
                            send.setType("text/plain");
                            send.putExtra(Intent.EXTRA_TEXT,
                                    link);
                            startActivity(Intent.createChooser(
                                    send, "Share APK link"));
                            witness("apk link shared - " + ftag
                                    + " downloads directly");
                        }));
                        contentBox.addView(Ui.divider(this));
                    }
                    witness("releases in — " + arr.length());
                });
            } catch (Exception e) {
                final String m = String.valueOf(e.getMessage());
                runOnUiThread(() -> witness(
                        "releases failed: " + m));
            }
        }).start();
    }

    private void loadIssues() {
        witness("asking for issues…");
        contentBox.removeAllViews();
        new Thread(() -> {
            try {
                JSONArray arr = new JSONArray(Api.get(this,
                        "/repos/" + fullName
                                + "/issues?per_page=50&state=all"));
                runOnUiThread(() -> {
                    contentBox.removeAllViews();
                    int shown = 0;
                    for (int i = 0; i < arr.length(); i++) {
                        try {
                            final JSONObject it =
                                    arr.getJSONObject(i);
                            // The issues road also carries pull
                            // requests; they have their own house
                            // and are set aside here.
                            if (it.has("pull_request")) continue;
                            String title = it.optString("title", "");
                            int num = it.optInt("number", 0);
                            String state = it.optString("state", "");
                            JSONObject user = it.optJSONObject("user");
                            String login = user == null ? ""
                                    : user.optString("login", "");
                            String sub = "#" + num + " · " + state
                                    + (login.isEmpty() ? ""
                                            : " · " + login)
                                    + " · " + Ui.day(it.optString(
                                            "created_at", ""));
                            JSONArray labels = it.optJSONArray(
                                    "labels");
                            if (labels != null && labels.length() > 0) {
                                StringBuilder lb = new StringBuilder();
                                for (int j = 0; j < labels.length();
                                        j++) {
                                    JSONObject l = labels
                                            .optJSONObject(j);
                                    if (l == null) continue;
                                    if (lb.length() > 0) {
                                        lb.append(", ");
                                    }
                                    lb.append(l.optString("name", ""));
                                }
                                if (lb.length() > 0) {
                                    sub += "\n" + lb;
                                }
                            }
                            final int fNum = num;
                            contentBox.addView(Ui.row(this, title, sub,
                                    v -> showIssueBody(it, fNum)));
                            contentBox.addView(Ui.divider(this));
                            shown++;
                        } catch (Exception ignored) {
                        }
                    }
                    if (shown == 0) {
                        contentBox.addView(Ui.text(this,
                                "No issues — this repo's board"
                                        + " is clean.",
                                13, false, Ui.SUB));
                    }
                    witness("issues in — " + shown);
                });
            } catch (Exception e) {
                final String msg = e.getMessage();
                runOnUiThread(() -> witness("GitHub refused: "
                        + msg));
            }
        }).start();
    }

    private void showIssueBody(JSONObject it, int num) {
        contentBox.removeAllViews();
        String title = it.optString("title", "");
        contentBox.addView(Ui.text(this, "#" + num + "  " + title,
                14, true, Ui.INK));
        String body = it.optString("body", "");
        if ("null".equals(body) || body.trim().isEmpty()) {
            body = "(no body written)";
        }
        TextView tv = Ui.text(this, body, 13, false, Ui.INK);
        tv.setTextIsSelectable(true);
        contentBox.addView(tv);
        witness("reading issue #" + num
                + " — tap Issues to return to the board");
    }

    private void loadBranches() {
        witness("asking for branches…");
        contentBox.removeAllViews();
        new Thread(() -> {
            try {
                JSONArray arr = new JSONArray(Api.get(this,
                        "/repos/" + fullName
                                + "/branches?per_page=100"));
                runOnUiThread(() -> {
                    contentBox.removeAllViews();
                    if (arr.length() == 0) {
                        contentBox.addView(Ui.text(this,
                                "No branches.", 13, false, Ui.SUB));
                    }
                    for (int i = 0; i < arr.length(); i++) {
                        try {
                            JSONObject b = arr.getJSONObject(i);
                            String sub = b.optBoolean("protected",
                                    false) ? "protected" : "";
                            contentBox.addView(Ui.row(this,
                                    b.optString("name", ""), sub,
                                    null));
                            contentBox.addView(Ui.divider(this));
                        } catch (Exception ignored) {
                        }
                    }
                    witness("branches in — " + arr.length());
                });
            } catch (Exception e) {
                final String msg = e.getMessage();
                runOnUiThread(() -> witness("GitHub refused: "
                        + msg));
            }
        }).start();
    }
}

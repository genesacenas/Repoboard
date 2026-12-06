package com.bainamigo.repoboard;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.provider.MediaStore;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.OutputStream;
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
    private volatile boolean repoPrivate = false;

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
        Button cloneBtn = Theme.button(this, "Clone command");
        cloneBtn.setOnClickListener(v -> copyCloneCommand());
        root.addView(cloneBtn);
        Button shareRepoBtn = Theme.button(this,
                "Share repository");
        shareRepoBtn.setOnClickListener(v -> shareRepository());
        root.addView(shareRepoBtn);
        Button shareApkBtn = Theme.button(this, "Share APK link");
        shareApkBtn.setOnClickListener(v -> doShareApk());
        root.addView(shareApkBtn);
        // Secrets & Variables: the repo's Actions configuration
        // kept from the phone - a secret is sealed here before
        // it travels, so no web page can stick or clip it.
        Button secretsBtn = Theme.button(this,
                "Secrets & Variables");
        secretsBtn.setOnClickListener(v -> {
            Intent in = new Intent(this, SecretsActivity.class);
            in.putExtra("full_name", fullName);
            startActivity(in);
        });
        root.addView(secretsBtn);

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

    // Share APK sends a LINK, never the file. Messenger and Gmail
    // refuse APK attachments, and a build artifact cannot be a link
    // (GitHub asks every downloader to sign in), so the shelf here
    // is the repo's published releases. Nothing is downloaded: the
    // tap on a release opens the choice of what to send, and the
    // share sheet receives plain text.
    private void doShareApk() {
        final String owner = fullName.contains("/")
                ? fullName.substring(0, fullName.indexOf('/'))
                : fullName;
        final String repo = fullName.contains("/")
                ? fullName.substring(fullName.indexOf('/') + 1)
                : fullName;
        final ApkDownloader d = new ApkDownloader(this,
                Api.token(this));
        witness("asking for released APKs\u2026");
        d.listReleases(owner, repo, new ApkDownloader.ReleaseCallback() {
            public void onReleases(List<ApkDownloader.Release> list) {
                showReleaseShelf(list);
            }
            public void onError(String m) {
                witness("could not read the releases: " + m);
            }
        });
    }

    private void showReleaseShelf(
            final List<ApkDownloader.Release> list) {
        contentBox.removeAllViews();
        if (list.isEmpty()) {
            contentBox.addView(Ui.text(this,
                    "No release with an APK yet.", 14, true, Ui.INK));
            contentBox.addView(Ui.text(this,
                    "A link can only point at a published release."
                            + " Build artifacts need a GitHub sign-in,"
                            + " so they cannot travel as links. Tag a"
                            + " release and the workflow publishes the"
                            + " APK:\n\ngit tag v1.0.0\n"
                            + "git push origin v1.0.0",
                    13, false, Ui.SUB));
            witness("no released APK to link");
            return;
        }
        contentBox.addView(Ui.text(this,
                "Released APKs \u2014 newest first. Tap one to share"
                        + " its link."
                        + (repoPrivate
                                ? " This repo is private: the link"
                                        + " opens only for people who"
                                        + " are signed in to GitHub"
                                        + " with access to it."
                                : ""),
                13, false, Ui.SUB));
        contentBox.addView(Ui.divider(this));
        for (final ApkDownloader.Release r : list) {
            ApkDownloader.ApkAsset first = r.apks.get(0);
            String title = r.tag
                    + (!r.title.isEmpty() && !r.title.equals(r.tag)
                            ? " \u2014 " + r.title : "")
                    + (r.prerelease ? " (pre-release)" : "");
            String sub = Ui.day(r.publishedAt) + " \u00b7 "
                    + first.name + " \u00b7 "
                    + (first.sizeBytes / 1024) + " KB"
                    + (r.apks.size() > 1
                            ? " \u00b7 +" + (r.apks.size() - 1)
                                    + " more APK"
                                    + (r.apks.size() > 2 ? "s" : "")
                            : "");
            contentBox.addView(Ui.row(this, title, sub,
                    v -> pickAsset(r)));
            contentBox.addView(Ui.divider(this));
        }
        witness("releases in \u2014 " + list.size()
                + " with an APK");
    }

    // A release with several APKs asks which one; with one, it
    // goes straight to the choice of what to send.
    private void pickAsset(final ApkDownloader.Release r) {
        if (r.apks.size() == 1) {
            shareChoices(r, r.apks.get(0));
            return;
        }
        final String[] names = new String[r.apks.size()];
        for (int i = 0; i < names.length; i++) {
            ApkDownloader.ApkAsset a = r.apks.get(i);
            names[i] = a.name + "  (" + (a.sizeBytes / 1024) + " KB)";
        }
        Theme.dialog(this)
                .setTitle("Which APK of " + r.tag + "?")
                .setItems(names, (dlg, which) ->
                        shareChoices(r, r.apks.get(which)))
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void shareChoices(final ApkDownloader.Release r,
            final ApkDownloader.ApkAsset apk) {
        final String repoName = fullName.contains("/")
                ? fullName.substring(fullName.indexOf('/') + 1)
                : fullName;
        final String label = repoName + " " + r.tag;
        final String[] items = {
                "Download link + release page",
                "Download link only",
                "Release page only",
                "Copy download link",
                "QR code \u2014 download link",
                "QR code \u2014 release page"};
        Theme.dialog(this)
                .setTitle("Share " + label)
                .setItems(items, (dlg, which) -> {
                    if (which == 3) {
                        copyText("APK link", apk.url);
                        witness("download link copied \u2014 paste it"
                                + " in any message");
                        return;
                    }
                    if (which == 4) {
                        showQr(label + " \u2014 download", apk.url);
                        return;
                    }
                    if (which == 5) {
                        showQr(label + " \u2014 release page",
                                r.pageUrl);
                        return;
                    }
                    String text;
                    if (which == 0) {
                        text = label + " (APK, "
                                + (apk.sizeBytes / 1024) + " KB)\n"
                                + "Download: " + apk.url + "\n"
                                + "Release page: " + r.pageUrl
                                + (apk.sha256.isEmpty() ? ""
                                        : "\nSHA-256: " + apk.sha256);
                    } else if (which == 1) {
                        text = label + " APK: " + apk.url
                                + (apk.sha256.isEmpty() ? ""
                                        : "\nSHA-256: " + apk.sha256);
                    } else {
                        text = label + " release page: " + r.pageUrl;
                    }
                    sendText(label, text);
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    // The link as a QR code, for a friend standing next to you:
    // their camera reads it and opens the link. Always dark on
    // white with the quiet border the scanner needs, whatever the
    // app's theme.
    private void showQr(final String title, final String link) {
        final Bitmap bmp;
        try {
            bmp = qrBitmap(link, 720);
        } catch (Exception e) {
            witness("this link is too long for a QR code");
            return;
        }
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(android.view.Gravity.CENTER_HORIZONTAL);
        int pad = Ui.dp(this, 16);
        box.setPadding(pad, pad, pad, pad);
        ImageView iv = new ImageView(this);
        iv.setImageBitmap(bmp);
        iv.setBackgroundColor(Color.WHITE);
        box.addView(iv, new LinearLayout.LayoutParams(
                Ui.dp(this, 280), Ui.dp(this, 280)));
        TextView cap = Ui.text(this, link, 12, false, Ui.SUB);
        cap.setGravity(android.view.Gravity.CENTER);
        cap.setPadding(0, Ui.dp(this, 10), 0, 0);
        cap.setTextIsSelectable(true);
        box.addView(cap);
        Theme.dialog(this)
                .setTitle(title)
                .setView(box)
                .setPositiveButton("Save",
                        (d, w) -> saveQr(title, link, false))
                .setNeutralButton("Share image",
                        (d, w) -> saveQr(title, link, true))
                .setNegativeButton("Close", null)
                .show();
        witness("QR code shown \u2014 let the other phone's camera"
                + " read it"
                + (repoPrivate ? " (private repo: only people with"
                        + " access can open it)" : ""));
    }

    // Saves the QR as a PNG in Pictures/RepoBoard (no permission
    // needed on this Android), then optionally hands that image to
    // the share sheet \u2014 Messenger and Gmail take pictures even
    // though they refuse APKs. The same code saved again replaces
    // its file instead of piling up copies.
    private void saveQr(String title, String link, boolean share) {
        try {
            Bitmap big = qrBitmap(link, 1000);
            String name = "QR-" + title.replaceAll("[^A-Za-z0-9.]+", "-")
                    .replaceAll("^-+|-+$", "") + ".png";
            String rel = Environment.DIRECTORY_PICTURES + "/RepoBoard";
            ContentResolver cr = getContentResolver();
            Uri uri = null;
            Cursor c = cr.query(
                    MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                    new String[]{MediaStore.Images.Media._ID},
                    MediaStore.Images.Media.DISPLAY_NAME + "=? AND "
                            + MediaStore.Images.Media.RELATIVE_PATH
                            + " LIKE ?",
                    new String[]{name, rel + "%"}, null);
            try {
                if (c != null && c.moveToFirst()) {
                    uri = ContentUris.withAppendedId(
                            MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                            c.getLong(0));
                }
            } finally {
                if (c != null) c.close();
            }
            if (uri == null) {
                ContentValues v = new ContentValues();
                v.put(MediaStore.Images.Media.DISPLAY_NAME, name);
                v.put(MediaStore.Images.Media.MIME_TYPE, "image/png");
                v.put(MediaStore.Images.Media.RELATIVE_PATH, rel);
                uri = cr.insert(
                        MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v);
            }
            if (uri == null) {
                throw new Exception("could not create the image");
            }
            OutputStream out = cr.openOutputStream(uri, "wt");
            try {
                big.compress(Bitmap.CompressFormat.PNG, 100, out);
            } finally {
                out.close();
            }
            witness("QR saved \u2014 " + rel + "/" + name);
            if (share) {
                Intent send = new Intent(Intent.ACTION_SEND);
                send.setType("image/png");
                send.putExtra(Intent.EXTRA_STREAM, uri);
                send.putExtra(Intent.EXTRA_TEXT, link);
                send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                startActivity(Intent.createChooser(send,
                        "Share QR image"));
            }
        } catch (Exception e) {
            witness("could not save the QR: " + e.getMessage());
        }
    }

    private Bitmap qrBitmap(String text, int target) {
        QrCode qr = QrCode.encode(text);
        int quiet = 4;
        int n = qr.size + 2 * quiet;
        int scale = Math.max(1, target / n);
        int px = n * scale;
        int[] pix = new int[px * px];
        for (int y = 0; y < px; y++) {
            for (int x = 0; x < px; x++) {
                boolean dark = qr.get(x / scale - quiet,
                        y / scale - quiet);
                pix[y * px + x] = dark ? Color.BLACK : Color.WHITE;
            }
        }
        Bitmap b = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888);
        b.setPixels(pix, 0, px, 0, 0, px, px);
        return b;
    }

    private void sendText(String subject, String text) {
        Intent send = new Intent(Intent.ACTION_SEND);
        send.setType("text/plain");
        send.putExtra(Intent.EXTRA_SUBJECT, subject);
        send.putExtra(Intent.EXTRA_TEXT, text);
        startActivity(Intent.createChooser(send, "Share APK link"));
        witness("share sheet opened \u2014 the link travels, not the"
                + " file");
    }

    private void copyText(String label, String text) {
        ClipboardManager cm = (ClipboardManager)
                getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm != null) {
            cm.setPrimaryClip(ClipData.newPlainText(label, text));
        }
    }

    private void loadFacts() {
        witness("asking for the repo's facts…");
        new Thread(() -> {
            try {
                JSONObject o = new JSONObject(Api.get(this,
                        "/repos/" + fullName));
                repoPrivate = o.optBoolean("private", false);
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
                    color = Theme.warn();
                } else if ("success".equals(verdict)) {
                    line = "Last build: \u2713 SUCCESS - " + name
                            + " #" + num + " - " + when;
                    color = Theme.ok();
                } else if ("failure".equals(verdict)) {
                    line = "Last build: \u2717 FAILED - " + name
                            + " #" + num + " - " + when;
                    color = Theme.bad();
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
                        apkCallbacks(d));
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
            final ApkDownloader.Callback cb) {
        contentBox.removeAllViews();
        if (list.isEmpty()) {
            contentBox.addView(Ui.text(this,
                    "No build artifacts on the shelf.",
                    13, false, Ui.SUB));
            witness("shelf empty — the release stands below");
        } else {
            contentBox.addView(Ui.text(this,
                    "Build artifacts — newest first. Tap one"
                            + " to download that build.",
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

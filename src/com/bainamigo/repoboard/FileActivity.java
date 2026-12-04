package com.bainamigo.repoboard;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ContentValues;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.provider.MediaStore;
import android.provider.OpenableColumns;
import android.text.Editable;
import android.text.InputType;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextWatcher;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.util.Base64;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.HorizontalScrollView;
import android.widget.ScrollView;
import android.widget.ImageView;
import android.widget.TextView;

import android.webkit.MimeTypeMap;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Browses one path of a repository. The API answers a
 *  directory with a list and a file with its base64 body; this
 *  face renders whichever arrived. Folders walk down by opening
 *  another copy of this same face — the back button walks up.
 *  Door 1 reads text files up to about a megabyte; anything
 *  bigger or non-text says so plainly instead of guessing.
 *  Door 2 (v1.2.0) writes: a text file can be edited and
 *  committed back, and a new text file can be created in the
 *  folder being browsed — always behind a confirm dialog,
 *  always carrying the blob sha GitHub demands for an update,
 *  so a file changed elsewhere refuses instead of being
 *  silently overwritten. Commits land on the default branch.
 *  Door 3 (v1.3.0) moves bytes: DOWNLOAD saves the open file
 *  to the phone's Downloads (any kind, any size — it streams
 *  the raw URL, never the base64 body); IMPORT brings a file
 *  from the phone into the folder as a commit, binary and
 *  all, creating or replacing by the same sha rule.
 *  Extract (v1.5.0) opens zips: EXTRACT on a zip file
 *  downloads it to a private staging file and unpacks it
 *  into Downloads/RepoBoard/<archive name>/ through
 *  MediaStore — the return leg of the custody road, a source
 *  zip becoming working files on the phone again, with no
 *  command line in the middle. Entries that would escape
 *  the folder are skipped and counted, never written. */
public class FileActivity extends Activity {

    private String fullName;
    private String path;
    private TextView witnessView;
    private LinearLayout contentBox;
    private String fileSha;
    private String fileText;
    private String fileName;
    private boolean firstResume = true;
    private boolean importBusy = false;
    private WebView renderView;
    private boolean rendered = false;
    private static final int REQ_IMPORT = 41;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Theme.apply(this);
        paintCodeColors();
        fullName = getIntent().getStringExtra("full_name");
        if (fullName == null) fullName = "";
        path = getIntent().getStringExtra("path");
        if (path == null) path = "";
        buildUi();
        load();
    }

    @Override
    protected void onResume() {
        super.onResume();
        // Returning to a face reloads it, so a folder shows what
        // a commit just changed instead of its stale listing.
        if (firstResume) {
            firstResume = false;
            return;
        }
        // But the reload must never wipe a staged import: the
        // picker returns through this same door, and its form
        // races the listing (field report, v1.3.0).
        if (importBusy) return;
        load();
    }

    private void buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(Ui.dp(this, 12), Ui.dp(this, 10),
                Ui.dp(this, 12), Ui.dp(this, 8));

        TextView crumb = Ui.text(this,
                fullName + (path.isEmpty() ? " /" : " / " + path),
                14, true, Ui.INK);
        root.addView(crumb);
        witnessView = Ui.text(this, "Files: standing by", 12, false,
                Ui.SUB);
        root.addView(witnessView);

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
        witnessView.setText("Files: " + msg + " · " + time);
    }

    private void load() {
        witness("asking…");
        final String url = "/repos/" + fullName + "/contents"
                + (path.isEmpty() ? "" : "/" + Api.encPath(path));
        new Thread(() -> {
            try {
                String body = Api.get(this, url);
                if (body.trim().startsWith("[")) {
                    showDir(new JSONArray(body));
                } else {
                    showFile(new JSONObject(body));
                }
            } catch (Exception e) {
                final String msg = e.getMessage();
                runOnUiThread(() -> witness("GitHub refused: "
                        + msg));
            }
        }).start();
    }

    private void showDir(JSONArray arr) {
        final List<JSONObject> dirs = new ArrayList<>();
        final List<JSONObject> files = new ArrayList<>();
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o == null) continue;
            if ("dir".equals(o.optString("type"))) dirs.add(o);
            else files.add(o);
        }
        Collections.sort(dirs, (a, b) -> a.optString("name")
                .compareToIgnoreCase(b.optString("name")));
        Collections.sort(files, (a, b) -> a.optString("name")
                .compareToIgnoreCase(b.optString("name")));
        runOnUiThread(() -> {
            contentBox.removeAllViews();
            for (JSONObject o : dirs) addEntry(o, true);
            for (JSONObject o : files) addEntry(o, false);
            if (dirs.isEmpty() && files.isEmpty()) {
                contentBox.addView(Ui.text(this, "Empty folder.",
                        13, false, Ui.SUB));
            }
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            Button newBtn = Theme.button(this, "New file here");
            newBtn.setOnClickListener(v -> openCreator());
            row.addView(newBtn, new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            Button impBtn = Theme.button(this, "Import a file");
            impBtn.setOnClickListener(v -> startImport());
            row.addView(impBtn, new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            contentBox.addView(row);
            witness("folder in — " + (dirs.size() + files.size())
                    + " entries");
        });
    }

    private void addEntry(JSONObject o, boolean isDir) {
        String name = o.optString("name", "");
        String p = o.optString("path", "");
        long size = o.optLong("size", 0);
        String sub = isDir ? "folder" : humanSize(size);
        contentBox.addView(Ui.row(this, isDir ? name + "/" : name,
                sub, v -> {
                    Intent in = new Intent(this, FileActivity.class);
                    in.putExtra("full_name", fullName);
                    in.putExtra("path", p);
                    startActivity(in);
                }));
        contentBox.addView(Ui.divider(this));
    }

    private void showFile(JSONObject o) {
        final String name = o.optString("name", "");
        final long size = o.optLong("size", 0);
        final String encoding = o.optString("encoding", "");
        final String content = o.optString("content", "");
        final String sha = o.optString("sha", "");
        final String dlUrl = o.optString("download_url", "");
        runOnUiThread(() -> {
            contentBox.removeAllViews();
            if (size > 1000000 || !"base64".equals(encoding)) {
                contentBox.addView(Ui.text(this,
                        name + " — " + humanSize(size)
                                + ". Door 1 reads text files up to"
                                + " about a megabyte; this one stands"
                                + " outside that door.",
                        13, false, Ui.SUB));
                if (isImageName(name)) addViewPhotoButton(name, dlUrl);
                addDownloadButton(name, dlUrl);
                if (isZipName(name)) addExtractButton(name, dlUrl);
                witness("file named, not read — outside Door 1");
                return;
            }
            byte[] raw;
            try {
                raw = Base64.decode(content, Base64.DEFAULT);
            } catch (Exception e) {
                raw = null;
            }
            if (raw == null) {
                contentBox.addView(Ui.text(this,
                        name + " could not be decoded.",
                        13, false, Ui.SUB));
                witness("file not read — decode failed");
                return;
            }
            String kind = binaryKind(raw);
            if ("a PNG image".equals(kind)
                    || "a JPEG image".equals(kind)
                    || "a GIF image".equals(kind)) {
                showImageBytes(name, raw);
                addDownloadButton(name, dlUrl);
                return;
            }
            if (kind != null) {
                contentBox.addView(Ui.text(this,
                        name + " — " + kind + ", "
                                + humanSize(size) + ".\n\n"
                                + "Door 1 reads text. This file's"
                                + " bytes are intact on GitHub;"
                                + " rendering it belongs to a"
                                + " later door.",
                        13, false, Ui.SUB));
                addDownloadButton(name, dlUrl);
                if ("a ZIP archive".equals(kind)) {
                    addExtractButton(name, dlUrl);
                }
                witness(name + " is binary — not text");
                return;
            }
            String decoded;
            try {
                decoded = new String(raw, "UTF-8");
            } catch (Exception e) {
                decoded = "(this file is not plain text)";
            }
            fileSha = sha;
            fileText = decoded;
            fileName = name;
            rendered = false;
            renderView = null;
            final View rawFace = codeFace(decoded, name);
            View occupant = rawFace;
            if (isMarkdownName(name)) {
                occupant = addRenderRow(rawFace, decoded, name,
                        dlUrl);
            }
            contentBox.addView(occupant);
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            Button editBtn = Theme.button(this, "Edit this file");
            editBtn.setOnClickListener(v -> openEditor());
            row.addView(editBtn, new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            Button dlBtn = Theme.button(this, "Download");
            dlBtn.setOnClickListener(v -> doDownload(dlUrl, name));
            row.addView(dlBtn, new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            contentBox.addView(row);
            witness("reading " + name + " — " + humanSize(size));
        });
    }

    // Image door: a photo in a repo is viewed as it is, on
    // this face — decoded from the bytes already in hand,
    // or fetched down the download road when the file
    // stands above the read gate.
    private static boolean isImageName(String name) {
        String n = name.toLowerCase(Locale.US);
        return n.endsWith(".jpg") || n.endsWith(".jpeg")
                || n.endsWith(".png") || n.endsWith(".gif")
                || n.endsWith(".webp") || n.endsWith(".bmp");
    }

    private static Bitmap decodeSampled(byte[] raw) {
        BitmapFactory.Options b = new BitmapFactory.Options();
        b.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(raw, 0, raw.length, b);
        int s = 1;
        while (b.outWidth / s > 2048 || b.outHeight / s > 2048) s *= 2;
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inSampleSize = s;
        return BitmapFactory.decodeByteArray(raw, 0, raw.length, o);
    }

    private static Bitmap decodeSampled(File f) {
        BitmapFactory.Options b = new BitmapFactory.Options();
        b.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(f.getAbsolutePath(), b);
        int s = 1;
        while (b.outWidth / s > 2048 || b.outHeight / s > 2048) s *= 2;
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inSampleSize = s;
        return BitmapFactory.decodeFile(f.getAbsolutePath(), o);
    }

    private void showImageBitmap(String name, Bitmap bmp) {
        if (bmp == null) {
            contentBox.addView(Ui.text(this,
                    name + " could not be rendered as a photo.",
                    13, false, Ui.SUB));
            witness(name + " — render failed");
            return;
        }
        contentBox.addView(Ui.text(this,
                name + " — " + bmp.getWidth() + " × "
                        + bmp.getHeight(),
                13, false, Ui.SUB));
        ImageView iv = new ImageView(this);
        iv.setImageBitmap(bmp);
        iv.setAdjustViewBounds(true);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        contentBox.addView(iv, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));
        witness("viewing " + name + " as it is");
    }

    private void showImageBytes(final String name, byte[] raw) {
        showImageBitmap(name, decodeSampled(raw));
    }

    private void addViewPhotoButton(final String name,
            final String dlUrl) {
        Button vBtn = Theme.button(this, "View photo");
        vBtn.setOnClickListener(v -> viewPhoto(name, dlUrl));
        contentBox.addView(vBtn);
    }

    private void viewPhoto(final String name, final String dlUrl) {
        if (dlUrl == null || dlUrl.isEmpty()
                || "null".equals(dlUrl)) {
            witness("GitHub gave no download road for " + name);
            return;
        }
        witness("fetching " + name + "…");
        new Thread(() -> {
            try {
                File stage = new File(getCacheDir(),
                        "view-" + name);
                Api.downloadToFile(this, dlUrl, stage);
                final Bitmap bmp = decodeSampled(stage);
                runOnUiThread(() -> {
                    contentBox.removeAllViews();
                    showImageBitmap(name, bmp);
                    addDownloadButton(name, dlUrl);
                });
            } catch (Exception e) {
                final String msg = e.getMessage();
                runOnUiThread(() -> witness("view refused: "
                        + msg));
            }
        }).start();
    }

    private void addDownloadButton(final String name,
            final String dlUrl) {
        Button dlBtn = Theme.button(this, "Download");
        dlBtn.setOnClickListener(v -> doDownload(dlUrl, name));
        contentBox.addView(dlBtn);
    }

    private void doDownload(final String url, final String name) {
        if (url == null || url.isEmpty()
                || "null".equals(url)) {
            witness("GitHub gave no download road for " + name);
            return;
        }
        witness("downloading " + name + "…");
        new Thread(() -> {
            try {
                long n = Api.download(this, url, false, name);
                final String s = humanSize(n);
                runOnUiThread(() -> witness("downloaded — "
                        + name + " · " + s + " → Downloads"));
            } catch (Exception e) {
                final String em = e.getMessage();
                runOnUiThread(() -> witness("download refused: "
                        + em));
            }
        }).start();
    }

    // The render door: a Markdown file can be read dressed,
    // the way GitHub shows it, or raw in the code face — the
    // reader's choice, one tap each way. Conversion happens
    // on the phone (Markdown.java, no library); the page's
    // pictures resolve against the raw folder the file was
    // read from, its links against the same folder's web face.
    // Markup GitHub itself renders (Markdown, reStructuredText,
    // AsciiDoc, Org, Textile, Creole, MediaWiki, POD, RDoc) plus
    // plain HTML pages, which are shown as written.
    private static boolean isMarkdownName(String name) {
        return markupKind(name) != null;
    }

    private static String markupKind(String name) {
        if (name == null) return null;
        String n = name.toLowerCase(Locale.US);
        if (n.endsWith(".md") || n.endsWith(".markdown")
                || n.endsWith(".mdown") || n.endsWith(".mkd")) {
            return "md";
        }
        if (n.endsWith(".html") || n.endsWith(".htm")) return "html";
        if (n.endsWith(".rst") || n.endsWith(".adoc")
                || n.endsWith(".asciidoc") || n.endsWith(".asc")
                || n.endsWith(".org") || n.endsWith(".textile")
                || n.endsWith(".creole") || n.endsWith(".mediawiki")
                || n.endsWith(".wiki") || n.endsWith(".pod")
                || n.endsWith(".rdoc")) {
            return "other";
        }
        return null;
    }

    private static String dirOf(String p) {
        if (p == null) return "";
        int s = p.lastIndexOf('/');
        return s >= 0 ? p.substring(0, s + 1) : "";
    }

    private View addRenderRow(final View rawFace,
            final String text, final String name,
            final String dlUrl) {
        final Button rBtn = Theme.button(this, "Render");
        // The face the file opens with: a quiet line, not
        // the raw text. The dressed page takes its place
        // when the render lands, so the raw face is never
        // flashed on the way. Raw restores the code face.
        final TextView ph = Ui.text(this, "Rendering " + name
                + "\u2026", 14, false, 0xFF616161);
        ph.setPadding(16, 32, 16, 32);
        rBtn.setOnClickListener(v -> {
            if (rendered) {
                int idx = contentBox.indexOfChild(renderView);
                contentBox.removeView(renderView);
                contentBox.addView(rawFace, idx);
                rendered = false;
                rBtn.setText("Render");
                witness("reading " + name + " raw");
                return;
            }
            if (renderView != null) {
                swapToRender(rawFace, rBtn, name, "rendered");
                return;
            }
            rBtn.setEnabled(false);
            witness("asking GitHub to render " + name + "…");
            // Folder the file lives in (pictures) and the repo root
            // (root-relative addresses), raw and web faces.
            String dirRaw = "";
            if (dlUrl != null) {
                int sl = dlUrl.indexOf('?') >= 0
                        ? dlUrl.lastIndexOf('/',
                                dlUrl.indexOf('?'))
                        : dlUrl.lastIndexOf('/');
                if (sl > 0) dirRaw = dlUrl.substring(0, sl + 1);
            }
            final String dir = dirOf(path);
            String rootRaw = dirRaw;
            int up = 0;
            for (String seg : dir.split("/")) {
                if (!seg.isEmpty()) up++;
            }
            for (int k = 0; k < up && rootRaw.length() > 1; k++) {
                int cut = rootRaw.lastIndexOf('/',
                        rootRaw.length() - 2);
                if (cut < 0) break;
                rootRaw = rootRaw.substring(0, cut + 1);
            }
            final String fDirRaw = dirRaw;
            final String fRootRaw = rootRaw;
            final String rootBlob = "https://github.com/" + fullName
                    + "/blob/HEAD/";
            final String dirBlob = rootBlob + dir;
            final String fileUrl = "/repos/" + fullName + "/contents/"
                    + Api.encPath(path);
            final String kind = markupKind(name);
            final boolean night = Theme.DARK;
            new Thread(() -> {
                String html;
                String how;
                if ("html".equals(kind)) {
                    // A web page: shown as written, addresses fixed.
                    html = Markdown.htmlPage(text, fDirRaw, fRootRaw,
                            dirBlob, rootBlob, night);
                    how = "HTML page, script off";
                } else {
                    try {
                        String gh = Api.getHtml(this, fileUrl);
                        html = Markdown.fromGithubHtml(gh, fDirRaw,
                                fRootRaw, dirBlob, rootBlob, night);
                        how = "rendered by GitHub";
                    } catch (Exception e) {
                        if ("md".equals(kind)) {
                            html = Markdown.toHtml(text, fDirRaw,
                                    fRootRaw, dirBlob, rootBlob,
                                    night);
                            how = "GitHub unreachable ("
                                    + e.getMessage()
                                    + ") — rendered locally";
                        } else {
                            html = Markdown.plain(text, night);
                            how = "GitHub unreachable ("
                                    + e.getMessage() + ") — "
                                    + "this markup needs GitHub; "
                                    + "showing plain text";
                        }
                    }
                }
                final String page = html;
                final String note = how;
                runOnUiThread(() -> {
                    rBtn.setEnabled(true);
                    // A render that lands after another file
                    // has opened belongs to a face that is
                    // gone; never install it over the new one.
                    if (rendered || isFinishing()
                            || !name.equals(fileName)) return;
                    renderView = makeRenderView(fDirRaw, page, night);
                    swapToRender(ph, rBtn, name, note);
                });
            }).start();
        });
        contentBox.addView(rBtn);
        // One step, not two: a markup file opens dressed.
        // The button now only carries the way back to raw,
        // and tapping Render again re-shows the same page.
        rBtn.post(() -> {
            if (!isFinishing()) rBtn.performClick();
        });
        return ph;
    }

    private void swapToRender(View occupant, Button rBtn,
            String name, String how) {
        int idx = contentBox.indexOfChild(occupant);
        if (idx < 0) return;
        contentBox.removeView(occupant);
        // Height follows the content, so the whole file shows and
        // the page's own scroll does the scrolling.
        contentBox.addView(renderView, idx,
                new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT));
        rendered = true;
        rBtn.setText("Raw");
        witness(name + " — " + how + " — Raw returns the code face");
    }

    // The render face: script off, no file or content access.
    // Links open in the browser; in-page anchors stay in the page.
    // Pictures from raw.githubusercontent.com ride the token, so a
    // private repo's README shows its own images.
    private WebView makeRenderView(final String base,
            String page, boolean night) {
        WebView wv = new WebView(this);
        wv.setBackgroundColor(night ? 0xFF0D1117 : 0xFFFFFFFF);
        WebSettings st = wv.getSettings();
        st.setJavaScriptEnabled(false);
        st.setAllowFileAccess(false);
        st.setAllowContentAccess(false);
        // The page carries its own palette; keep WebView from
        // inverting it a second time.
        st.setForceDark(WebSettings.FORCE_DARK_OFF);
        // Pinch to magnify the dressed page; the zoom
        // buttons stay hidden, the gesture is enough.
        st.setSupportZoom(true);
        st.setBuiltInZoomControls(true);
        st.setDisplayZoomControls(false);
        wv.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view,
                    WebResourceRequest req) {
                String u = req.getUrl().toString();
                if (u.startsWith(base + "#")) return false;
                String sch = req.getUrl().getScheme();
                if ("http".equals(sch) || "https".equals(sch)) {
                    try {
                        startActivity(new Intent(Intent.ACTION_VIEW,
                                req.getUrl()));
                    } catch (Exception ignored) {
                    }
                }
                return true;
            }

            @Override
            public WebResourceResponse shouldInterceptRequest(
                    WebView view, WebResourceRequest req) {
                Uri u = req.getUrl();
                String tok = Api.token(FileActivity.this);
                if (tok.isEmpty() || !"https".equals(u.getScheme())
                        || !"raw.githubusercontent.com"
                                .equals(u.getHost())) {
                    return null;
                }
                try {
                    HttpURLConnection c = (HttpURLConnection)
                            new URL(u.toString()).openConnection();
                    c.setConnectTimeout(15000);
                    c.setReadTimeout(30000);
                    c.setRequestProperty("Authorization",
                            "Bearer " + tok);
                    c.setRequestProperty("User-Agent",
                            "RepoBoard/1.0");
                    if (c.getResponseCode() != 200) return null;
                    String ct = c.getContentType();
                    if (ct == null) ct = "application/octet-stream";
                    int semi = ct.indexOf(';');
                    if (semi > 0) ct = ct.substring(0, semi).trim();
                    return new WebResourceResponse(ct, null,
                            c.getInputStream());
                } catch (Exception e) {
                    return null;
                }
            }
        });
        wv.loadDataWithBaseURL(base, page, "text/html", "UTF-8",
                null);
        return wv;
    }

    private static boolean isZipName(String name) {
        return name != null
                && name.toLowerCase(Locale.US).endsWith(".zip");
    }

    private void addExtractButton(final String name,
            final String dlUrl) {
        Button exBtn = Theme.button(this, "Extract…");
        exBtn.setOnClickListener(v -> confirmExtract(dlUrl, name));
        contentBox.addView(exBtn);
    }

    private void confirmExtract(final String url,
            final String name) {
        if (url == null || url.isEmpty()
                || "null".equals(url)) {
            witness("GitHub gave no download road for " + name);
            return;
        }
        final String base = zipBase(name);
        Theme.dialog(this)
                .setTitle("Extract this archive?")
                .setMessage(name + "\nwill be downloaded and"
                        + " unpacked into\nDownloads/RepoBoard/"
                        + base + "/\n\nFiles inside land as they"
                        + " stand in the archive. Entries that"
                        + " point outside the folder are skipped"
                        + " and counted.")
                .setPositiveButton("Extract",
                        (d, w) -> doExtract(url, name, base))
                .setNegativeButton("Cancel", null)
                .show();
    }

    private static String zipBase(String name) {
        String b = name == null ? "" : name;
        if (b.toLowerCase(Locale.US).endsWith(".zip")) {
            b = b.substring(0, b.length() - 4);
        }
        b = b.replaceAll("[^A-Za-z0-9._-]", "_");
        return b.isEmpty() ? "archive" : b;
    }

    private void doExtract(final String url, final String name,
            final String base) {
        witness("downloading " + name + " to open it…");
        new Thread(() -> {
            File tmp = new File(getCacheDir(), "extract.zip");
            try {
                Api.downloadToFile(this, url, tmp);
                final int[] counts = extractZip(tmp, base);
                runOnUiThread(() -> {
                    contentBox.removeAllViews();
                    contentBox.addView(Ui.text(this,
                            "Extracted " + name + "\n"
                                    + counts[0] + " files into"
                                    + " Downloads/RepoBoard/"
                                    + base + "/"
                                    + (counts[1] > 0
                                            ? "\n" + counts[1]
                                                    + " entries skipped"
                                                    + " — pointing"
                                                    + " outside the"
                                                    + " folder"
                                            : "")
                                    + "\n\nBack returns to the"
                                    + " file.",
                            13, false, Ui.INK));
                    witness("extracted — " + counts[0]
                            + " files → Downloads/RepoBoard/"
                            + base);
                });
            } catch (Exception e) {
                final String em = e.getMessage();
                runOnUiThread(() -> witness("extract refused: "
                        + em));
            } finally {
                tmp.delete();
            }
        }).start();
    }

    // Unpacks the staged zip into Downloads/RepoBoard/<base>/
    // through MediaStore, one entry at a time, streaming — the
    // archive is never held whole in memory. Returns
    // {files written, entries skipped}.
    private int[] extractZip(File zip, String base)
            throws Exception {
        int files = 0;
        int skipped = 0;
        ZipInputStream zin = new ZipInputStream(
                new FileInputStream(zip));
        byte[] buf = new byte[16384];
        ZipEntry e;
        while ((e = zin.getNextEntry()) != null) {
            String en = e.getName().replace('\\', '/');
            if (e.isDirectory() || en.isEmpty()) continue;
            // No entry may escape the folder: no leading
            // slash, no ".." segment anywhere in its path.
            boolean bad = en.startsWith("/");
            if (!bad) {
                for (String seg : en.split("/")) {
                    if (seg.equals("..")) {
                        bad = true;
                        break;
                    }
                }
            }
            if (bad) {
                skipped++;
                continue;
            }
            int slash = en.lastIndexOf('/');
            String fileName = slash >= 0
                    ? en.substring(slash + 1) : en;
            String sub = slash >= 0
                    ? en.substring(0, slash) : "";
            if (fileName.isEmpty()) {
                skipped++;
                continue;
            }
            String rel = "Download/RepoBoard/" + base
                    + (sub.isEmpty() ? "" : "/" + sub);
            String mime = "application/octet-stream";
            int dot = fileName.lastIndexOf('.');
            if (dot > 0) {
                String ext = fileName.substring(dot + 1)
                        .toLowerCase(Locale.US);
                String m = MimeTypeMap.getSingleton()
                        .getMimeTypeFromExtension(ext);
                if (m != null) mime = m;
            }
            ContentValues v = new ContentValues();
            v.put(MediaStore.Downloads.DISPLAY_NAME, fileName);
            v.put(MediaStore.Downloads.MIME_TYPE, mime);
            v.put(MediaStore.Downloads.RELATIVE_PATH, rel);
            Uri uri = getContentResolver().insert(
                    MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
            if (uri == null) {
                skipped++;
                continue;
            }
            OutputStream out = getContentResolver()
                    .openOutputStream(uri);
            int n;
            while ((n = zin.read(buf)) > 0) {
                out.write(buf, 0, n);
            }
            out.close();
            files++;
        }
        zin.close();
        return new int[]{files, skipped};
    }

    private void startImport() {
        Intent in = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        in.addCategory(Intent.CATEGORY_OPENABLE);
        in.setType("*/*");
        try {
            startActivityForResult(in, REQ_IMPORT);
        } catch (Exception e) {
            witness("no file picker answered on this phone");
        }
    }

    @Override
    protected void onActivityResult(int req, int result,
            Intent data) {
        super.onActivityResult(req, result, data);
        if (req != REQ_IMPORT || result != RESULT_OK
                || data == null || data.getData() == null) {
            return;
        }
        importBusy = true;
        final Uri uri = data.getData();
        witness("reading the picked file…");
        new Thread(() -> {
            try {
                String name = "imported-file";
                Cursor cur = getContentResolver().query(uri,
                        null, null, null, null);
                if (cur != null) {
                    if (cur.moveToFirst()) {
                        int ix = cur.getColumnIndex(
                                OpenableColumns.DISPLAY_NAME);
                        if (ix >= 0) {
                            String dn = cur.getString(ix);
                            if (dn != null && !dn.trim().isEmpty()) {
                                name = dn.trim();
                            }
                        }
                    }
                    cur.close();
                }
                InputStream in = getContentResolver()
                        .openInputStream(uri);
                if (in == null) {
                    throw new Exception("the phone would not"
                            + " open the picked file");
                }
                ByteArrayOutputStream out =
                        new ByteArrayOutputStream();
                byte[] buf = new byte[16384];
                int n;
                long total = 0;
                while ((n = in.read(buf)) > 0) {
                    out.write(buf, 0, n);
                    total += n;
                    if (total > 1000000) {
                        in.close();
                        throw new Exception("TOO_BIG");
                    }
                }
                in.close();
                final String fName = name;
                final byte[] bytes = out.toByteArray();
                runOnUiThread(() -> openImportConfirm(fName, bytes));
            } catch (Exception e) {
                final String em = e.getMessage();
                runOnUiThread(() -> {
                    importBusy = false;
                    if ("TOO_BIG".equals(em)) {
                        Theme.dialog(this)
                                .setTitle("Too large for this door")
                                .setMessage("The contents road"
                                        + " carries about a"
                                        + " megabyte per file."
                                        + " Nothing was imported.")
                                .setPositiveButton("OK", null)
                                .show();
                        witness("import stopped — file over"
                                + " the megabyte line");
                    } else {
                        witness("import refused: " + em);
                    }
                });
            }
        }).start();
    }

    private void openImportConfirm(final String name,
            final byte[] bytes) {
        contentBox.removeAllViews();
        final String target = path.isEmpty() ? name
                : path + "/" + name;
        contentBox.addView(Ui.text(this, "Import " + name
                + " — " + humanSize(bytes.length) + "\ninto "
                + fullName + " / "
                + (path.isEmpty() ? "(repo root)" : path),
                13, true, Ui.INK));
        contentBox.addView(Ui.text(this, "Commit message",
                12, false, Ui.SUB));
        final EditText msgEt = editorField(
                "Import " + name + " via RepoBoard", false);
        contentBox.addView(msgEt);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        Button goBtn = Theme.button(this, "Import…");
        goBtn.setOnClickListener(v -> checkImportTarget(target,
                bytes, msgEt.getText().toString()));
        row.addView(goBtn, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        Button cancelBtn = Theme.button(this, "Cancel");
        cancelBtn.setOnClickListener(v -> {
            importBusy = false;
            load();
        });
        row.addView(cancelBtn, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        contentBox.addView(row);
        witness("import staged — nothing is written until you"
                + " confirm the commit");
    }

    // Whether the target already stands in the repo decides the
    // verb and the sha: create carries none, replace carries
    // the standing file's, under the same rule as an edit.
    private void checkImportTarget(final String target,
            final byte[] bytes, final String message) {
        String m = message == null ? "" : message.trim();
        if (m.isEmpty()) {
            witness("the commit needs its message first");
            return;
        }
        final String msg = m;
        witness("checking whether the file already stands here…");
        new Thread(() -> {
            String sha = null;
            try {
                JSONObject o = new JSONObject(Api.get(this,
                        "/repos/" + fullName + "/contents/"
                                + Api.encPath(target)));
                sha = o.optString("sha", "");
                if (sha.isEmpty()) sha = null;
            } catch (Exception ignored) {
                // A refusal here reads as "not standing" — the
                // commit itself will testify if that was wrong.
            }
            final String fSha = sha;
            runOnUiThread(() -> Theme.dialog(this)
                    .setTitle(fSha == null ? "Import this file?"
                            : "Replace the standing file?")
                    .setMessage((fSha == null ? "Create " : "Replace ")
                            + target + "\non " + fullName
                            + " (default branch)\n\n“" + msg + "”")
                    .setPositiveButton("Import",
                            (d, w) -> doImportCommit(target, bytes,
                                    msg, fSha))
                    .setNegativeButton("Cancel", null)
                    .show());
        }).start();
    }

    private void doImportCommit(final String target,
            final byte[] bytes, final String message,
            final String sha) {
        witness("committing the import…");
        new Thread(() -> {
            try {
                JSONObject payload = new JSONObject();
                payload.put("message", message);
                payload.put("content", Base64.encodeToString(
                        bytes, Base64.NO_WRAP));
                if (sha != null) payload.put("sha", sha);
                String resp = Api.put(this, "/repos/" + fullName
                        + "/contents/" + Api.encPath(target),
                        payload.toString());
                JSONObject o = new JSONObject(resp);
                JSONObject commit = o.optJSONObject("commit");
                String cs = commit == null ? ""
                        : commit.optString("sha", "");
                if (cs.length() > 7) cs = cs.substring(0, 7);
                final String fCs = cs;
                runOnUiThread(() -> {
                    importBusy = false;
                    contentBox.removeAllViews();
                    contentBox.addView(Ui.text(this,
                            "Imported " + target + "\ncommit "
                                    + fCs + " — “" + message + "”"
                                    + "\n\nBack returns to the"
                                    + " folder, refreshed.",
                            13, false, Ui.INK));
                    witness("imported — " + fCs);
                });
            } catch (Exception e) {
                final String em = e.getMessage();
                runOnUiThread(() -> {
                    importBusy = false;
                    witness("GitHub refused: " + em);
                });
            }
        }).start();
    }

    private EditText editorField(String text, boolean multi) {
        EditText et = new EditText(this);
        et.setText(text);
        et.setTextSize(multi ? 12 : 13);
        et.setTextColor(Ui.INK);
        if (multi) {
            et.setTypeface(Typeface.MONOSPACE);
            et.setGravity(Gravity.TOP);
            et.setInputType(InputType.TYPE_CLASS_TEXT
                    | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                    | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
            et.setMinLines(10);
        } else {
            et.setSingleLine(true);
        }
        return et;
    }


    // The code face, shared by the reader and the editor: a
    // line-number gutter at the left and text that never wraps
    // — long lines run whole and scroll sideways, the way a
    // programming editor holds code. Gutter and text share
    // size and typeface, so their lines stand level.
    private static int CODE_KEYWORD = Ui.TEAL;
    private static int CODE_STRING = Color.rgb(191, 87, 0);
    private static int CODE_COMMENT = Color.rgb(117, 117, 117);
    private static int CODE_ATTR = Color.rgb(21, 101, 192);
    private static int CODE_NUMBER = Color.rgb(123, 31, 162);
    private static int CODE_GUTTER_BG = Color.rgb(238, 238, 238);

    // The code face follows the dress: GitHub-dark colors on a
    // dark theme, the original light set otherwise.
    private static void paintCodeColors() {
        if (Theme.DARK) {
            CODE_KEYWORD = Color.rgb(255, 123, 114);
            CODE_STRING = Color.rgb(165, 214, 255);
            CODE_COMMENT = Color.rgb(139, 148, 158);
            CODE_ATTR = Color.rgb(121, 192, 255);
            CODE_NUMBER = Color.rgb(210, 168, 255);
            CODE_GUTTER_BG = Color.rgb(33, 38, 45);
        } else {
            CODE_KEYWORD = Ui.TEAL;
            CODE_STRING = Color.rgb(191, 87, 0);
            CODE_COMMENT = Color.rgb(117, 117, 117);
            CODE_ATTR = Color.rgb(21, 101, 192);
            CODE_NUMBER = Color.rgb(123, 31, 162);
            CODE_GUTTER_BG = Color.rgb(238, 238, 238);
        }
    }

    private String lineNumbers(int count) {
        StringBuilder sb = new StringBuilder();
        for (int i = 1; i <= count; i++) {
            if (i > 1) sb.append('\n');
            sb.append(i);
        }
        return sb.toString();
    }

    private TextView gutterFor(String text) {
        TextView g = new TextView(this);
        int lines = text.isEmpty() ? 1
                : text.split("\n", -1).length;
        g.setText(lineNumbers(lines));
        g.setTextSize(12);
        g.setTypeface(Typeface.MONOSPACE);
        g.setTextColor(Ui.SUB);
        g.setGravity(Gravity.RIGHT);
        g.setBackgroundColor(CODE_GUTTER_BG);
        int pad = Ui.dp(this, 8);
        g.setPadding(pad, pad, pad, pad);
        return g;
    }

    private HorizontalScrollView codeShell(View gutter, View body) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.addView(gutter);
        row.addView(body);
        HorizontalScrollView hsv = new HorizontalScrollView(this);
        hsv.addView(row);
        return hsv;
    }

    private View codeFace(String text, String name) {
        TextView body = new TextView(this);
        body.setText(highlightCode(text, name));
        body.setTextSize(12);
        body.setTextColor(Ui.INK);
        body.setTypeface(Typeface.MONOSPACE);
        body.setHorizontallyScrolling(true);
        body.setTextIsSelectable(true);
        int pad = Ui.dp(this, 8);
        body.setPadding(pad, pad, pad, pad);
        return codeShell(gutterFor(text), body);
    }

    private View codeEditor(final EditText bodyEt) {
        bodyEt.setHorizontallyScrolling(true);
        bodyEt.setBackground(null);
        int pad = Ui.dp(this, 8);
        bodyEt.setPadding(pad, pad, pad, pad);
        final TextView gutter = gutterFor(bodyEt.getText().toString());
        bodyEt.addTextChangedListener(new TextWatcher() {
            private int last = -1;
            public void beforeTextChanged(CharSequence s, int a,
                    int b, int c) { }
            public void onTextChanged(CharSequence s, int a,
                    int b, int c) { }
            public void afterTextChanged(Editable s) {
                int lines = s.toString().split("\n", -1).length;
                if (lines != last) {
                    last = lines;
                    gutter.setText(lineNumbers(lines));
                }
            }
        });
        return codeShell(gutter, bodyEt);
    }

    // Light syntax coloring for the reader, by file kind.
    // Comments and strings are protected first — nothing
    // inside them takes another color. Any failure falls
    // back to the plain text: coloring is a courtesy,
    // never a gate.
    private CharSequence highlightCode(String text, String name) {
        if (text == null || text.length() > 262144) return text;
        String n = name.toLowerCase(Locale.US);
        int kind = n.endsWith(".xml") || n.endsWith(".html")
                || n.endsWith(".htm") ? 1
                : n.endsWith(".java") ? 2
                : n.endsWith(".sh") ? 3 : 0;
        if (kind == 0) return text;
        try {
            SpannableStringBuilder sb =
                    new SpannableStringBuilder(text);
            List<int[]> solid = new ArrayList<int[]>();
            if (kind == 1) {
                paint(sb, "<!--[\\s\\S]*?-->", CODE_COMMENT,
                        false, true, null, solid);
                paint(sb, "\"[^\"\n]*\"", CODE_STRING,
                        false, false, null, solid);
                paint(sb, "[A-Za-z_][\\w.:-]*(?==)", CODE_ATTR,
                        false, false, solid, null);
                paint(sb, "</?[A-Za-z][\\w.:-]*", CODE_KEYWORD,
                        true, false, solid, null);
                paint(sb, "\\?>|/>|>", CODE_KEYWORD,
                        true, false, solid, null);
            } else if (kind == 2) {
                paint(sb, "/\\*[\\s\\S]*?\\*/", CODE_COMMENT,
                        false, true, null, solid);
                paint(sb, "//[^\n]*", CODE_COMMENT,
                        false, true, null, solid);
                paint(sb, "\"[^\"\n]*\"", CODE_STRING,
                        false, false, null, solid);
                paint(sb, "'[^'\n]*'", CODE_STRING,
                        false, false, null, solid);
                paint(sb, "@[A-Za-z]\\w*", CODE_ATTR,
                        false, false, solid, null);
                paint(sb, "\\b(package|import|public|private|"
                        + "protected|class|interface|enum|extends|"
                        + "implements|static|final|abstract|void|"
                        + "int|long|boolean|byte|short|char|float|"
                        + "double|new|return|if|else|for|while|do|"
                        + "switch|case|default|break|continue|try|"
                        + "catch|finally|throw|throws|this|super|"
                        + "null|true|false|instanceof|synchronized|"
                        + "volatile|transient|native)\\b", CODE_KEYWORD,
                        true, false, solid, null);
                paint(sb, "\\b\\d[\\d_]*(\\.[\\d_]+)?[lLfFdD]?\\b",
                        CODE_NUMBER, false, false, solid, null);
            } else {
                paint(sb, "\"[^\"\n]*\"", CODE_STRING,
                        false, false, null, solid);
                paint(sb, "'[^'\n]*'", CODE_STRING,
                        false, false, null, solid);
                paint(sb, "#[^\n]*", CODE_COMMENT,
                        false, true, solid, null);
            }
            return sb;
        } catch (Exception e) {
            return text;
        }
    }

    // Paints one pattern's matches. A match starting inside
    // a skipped range is left alone; painted ranges can be
    // collected so later patterns skip them.
    private void paint(SpannableStringBuilder sb, String regex,
            int color, boolean bold, boolean italic,
            List<int[]> skip, List<int[]> collect) {
        Matcher m = Pattern.compile(regex).matcher(sb);
        while (m.find()) {
            if (skip != null && inside(skip, m.start())) continue;
            sb.setSpan(new ForegroundColorSpan(color), m.start(),
                    m.end(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            if (bold || italic) {
                sb.setSpan(new StyleSpan(bold && italic
                        ? Typeface.BOLD_ITALIC
                        : bold ? Typeface.BOLD : Typeface.ITALIC),
                        m.start(), m.end(),
                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
            if (collect != null) {
                collect.add(new int[]{m.start(), m.end()});
            }
        }
    }

    private boolean inside(List<int[]> ranges, int pos) {
        for (int[] r : ranges) {
            if (pos >= r[0] && pos < r[1]) return true;
        }
        return false;
    }

    private void openEditor() {
        contentBox.removeAllViews();
        contentBox.addView(Ui.text(this, "Editing " + path,
                13, true, Ui.INK));
        final EditText bodyEt = editorField(fileText, true);
        contentBox.addView(codeEditor(bodyEt));
        contentBox.addView(Ui.text(this, "Commit message",
                12, false, Ui.SUB));
        final EditText msgEt = editorField(
                "Update " + fileName + " via RepoBoard", false);
        contentBox.addView(msgEt);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        Button commitBtn = Theme.button(this, "Commit…");
        commitBtn.setOnClickListener(v -> confirmCommit(false,
                path, bodyEt.getText().toString(),
                msgEt.getText().toString()));
        row.addView(commitBtn, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        Button cancelBtn = Theme.button(this, "Cancel");
        cancelBtn.setOnClickListener(v -> load());
        row.addView(cancelBtn, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        contentBox.addView(row);
        witness("editing " + fileName + " — nothing is written"
                + " until you confirm the commit");
    }

    private void openCreator() {
        contentBox.removeAllViews();
        contentBox.addView(Ui.text(this, "New file in "
                + (path.isEmpty() ? "the repo root" : path),
                13, true, Ui.INK));
        contentBox.addView(Ui.text(this, "File name",
                12, false, Ui.SUB));
        final EditText nameEt = editorField("", false);
        nameEt.setHint("e.g. README.md");
        contentBox.addView(nameEt);
        contentBox.addView(Ui.text(this, "Content",
                12, false, Ui.SUB));
        final EditText bodyEt = editorField("", true);
        contentBox.addView(codeEditor(bodyEt));
        contentBox.addView(Ui.text(this, "Commit message",
                12, false, Ui.SUB));
        final EditText msgEt = editorField("", false);
        msgEt.setHint("e.g. Add README via RepoBoard");
        contentBox.addView(msgEt);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        Button createBtn = Theme.button(this, "Create…");
        createBtn.setOnClickListener(v -> {
            String n = nameEt.getText().toString().trim();
            if (n.isEmpty() || n.contains("/")
                    || n.contains("..")) {
                // The stop must stand where the tap happened:
                // a witness line at the top of a long form is
                // a silent stop (field report, v1.2.0).
                Theme.dialog(this)
                        .setTitle("Name the file first")
                        .setMessage("Type a plain file name at"
                                + " the top of the form — e.g."
                                + " README.md — with no folders"
                                + " in it. Nothing was created.")
                        .setPositiveButton("OK", null)
                        .show();
                return;
            }
            String target = path.isEmpty() ? n : path + "/" + n;
            String m = msgEt.getText().toString().trim();
            if (m.isEmpty()) m = "Add " + n + " via RepoBoard";
            confirmCommit(true, target,
                    bodyEt.getText().toString(), m);
        });
        row.addView(createBtn, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        Button cancelBtn = Theme.button(this, "Cancel");
        cancelBtn.setOnClickListener(v -> load());
        row.addView(cancelBtn, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        contentBox.addView(row);
        witness("new file — nothing is written until you"
                + " confirm the commit");
    }

    private void confirmCommit(final boolean create,
            final String target, final String text,
            final String message) {
        String m = message == null ? "" : message.trim();
        if (m.isEmpty()) {
            Theme.dialog(this)
                    .setTitle("The commit needs its message")
                    .setMessage("Every commit carries a message"
                            + " — type one in the Commit message"
                            + " field. Nothing was written.")
                    .setPositiveButton("OK", null)
                    .show();
            return;
        }
        final String msg = m;
        Theme.dialog(this)
                .setTitle(create ? "Create this file?"
                        : "Commit this change?")
                .setMessage((create ? "Create " : "Update ")
                        + target + "\non " + fullName
                        + " (default branch)\n\n“" + msg + "”")
                .setPositiveButton(create ? "Create" : "Commit",
                        (d, w) -> doCommit(create, target, text, msg))
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void doCommit(final boolean create, final String target,
            final String text, final String message) {
        witness("committing…");
        new Thread(() -> {
            try {
                JSONObject payload = new JSONObject();
                payload.put("message", message);
                payload.put("content", Base64.encodeToString(
                        text.getBytes("UTF-8"), Base64.NO_WRAP));
                if (!create) payload.put("sha", fileSha);
                String resp = Api.put(this, "/repos/" + fullName
                        + "/contents/" + Api.encPath(target),
                        payload.toString());
                JSONObject o = new JSONObject(resp);
                JSONObject commit = o.optJSONObject("commit");
                String sha = commit == null ? ""
                        : commit.optString("sha", "");
                if (sha.length() > 7) sha = sha.substring(0, 7);
                final String fSha = sha;
                runOnUiThread(() -> {
                    contentBox.removeAllViews();
                    contentBox.addView(Ui.text(this,
                            (create ? "Created " : "Updated ")
                                    + target + "\ncommit " + fSha
                                    + " — “" + message + "”\n\n"
                                    + "Back returns to the folder,"
                                    + " refreshed.",
                            13, false, Ui.INK));
                    witness("committed — " + fSha);
                });
            } catch (Exception e) {
                final String em = e.getMessage();
                runOnUiThread(() -> witness("GitHub refused: "
                        + em));
            }
        }).start();
    }

    // Names a binary file by its signature, or proves it binary by
    // its bytes; returns null when the content reads as text.
    private static String binaryKind(byte[] b) {
        if (b.length >= 4 && b[0] == '%' && b[1] == 'P'
                && b[2] == 'D' && b[3] == 'F') {
            return "a PDF document";
        }
        if (b.length >= 4 && b[0] == 'P' && b[1] == 'K'
                && b[2] == 3 && b[3] == 4) {
            return "a ZIP archive";
        }
        if (b.length >= 4 && (b[0] & 0xFF) == 0x89 && b[1] == 'P'
                && b[2] == 'N' && b[3] == 'G') {
            return "a PNG image";
        }
        if (b.length >= 2 && (b[0] & 0xFF) == 0xFF
                && (b[1] & 0xFF) == 0xD8) {
            return "a JPEG image";
        }
        if (b.length >= 4 && b[0] == 'G' && b[1] == 'I'
                && b[2] == 'F' && b[3] == '8') {
            return "a GIF image";
        }
        int n = Math.min(b.length, 4096);
        int bad = 0;
        for (int i = 0; i < n; i++) {
            int c = b[i] & 0xFF;
            if (c == 0) return "a binary file";
            if (c < 0x09 || (c > 0x0D && c < 0x20)) bad++;
        }
        if (n > 0 && bad * 10 > n) return "a binary file";
        return null;
    }

    private static String humanSize(long b) {
        if (b < 1024) return b + " B";
        if (b < 1024 * 1024) return (b / 1024) + " KB";
        return String.format(Locale.US, "%.1f MB", b / 1048576.0);
    }
}

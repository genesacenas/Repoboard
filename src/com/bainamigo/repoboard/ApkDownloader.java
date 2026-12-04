package com.bainamigo.repoboard;

import android.app.Activity;
import android.content.ContentValues;
import android.content.Intent;
import android.net.Uri;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.provider.Settings;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Downloads the newest APK from a GitHub repo and starts the installer.
 *  - downloadLatestArtifact: newest non-expired Actions artifact (zip with the APK inside).
 *    Needs a token with Actions read access (classic "repo" scope, or fine-grained Actions: read).
 *  - downloadLatestRelease: newest release asset ending in .apk (public repos work without a token).
 *
 * Manifest needs: INTERNET and REQUEST_INSTALL_PACKAGES permissions.
 * minSdk 29 (uses MediaStore.Downloads). No FileProvider or androidx needed.
 */
public class ApkDownloader {

    public interface Callback {
        void onStatus(String message);   // runs on the main thread
        void onDone(Uri apk);            // runs on the main thread
        void onError(String message);    // runs on the main thread
    }

    public interface ListCallback {
        void onArtifacts(List<Artifact> artifacts);   // main thread
        void onError(String message);                 // main thread
    }

    /** One build artifact on the shelf, as GitHub lists it. */
    public static class Artifact {
        public long id;
        public String name = "";
        public long sizeBytes;
        public String createdAt = "";
        public boolean expired;
        public String zipUrl = "";
        public String sha = "";
    }

    /** One APK attached to a release. url is the public download address. */
    public static class ApkAsset {
        public String name = "";
        public long sizeBytes;
        public String url = "";
        public int downloads;
        public String sha256 = "";
    }

    /** One published release that carries at least one APK. */
    public static class Release {
        public String tag = "";
        public String title = "";
        public String pageUrl = "";
        public String publishedAt = "";
        public boolean prerelease;
        public List<ApkAsset> apks = new ArrayList<ApkAsset>();
    }

    public interface ReleaseCallback {
        void onReleases(List<Release> releases);   // main thread
        void onError(String message);              // main thread
    }

    private static final String API = "https://api.github.com";
    private static final String APK_MIME = "application/vnd.android.package-archive";

    private final Activity act;
    private final String token;
    private final Handler ui = new Handler(Looper.getMainLooper());

    public ApkDownloader(Activity activity, String token) {
        this.act = activity;
        this.token = token;
    }

    // ---------- public entry points ----------

    /** Newest Actions artifact named artifactName (for example "repoboard-apk"). */
    public void downloadLatestArtifact(final String owner, final String repo,
                                       final String artifactName, final Callback cb) {
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    status(cb, "Looking for the newest build...");
                    String json = getText(API + "/repos/" + owner + "/" + repo
                            + "/actions/artifacts?per_page=20"
                            + (artifactName == null ? "" : "&name=" + artifactName), true);
                    JSONArray list = new JSONObject(json).getJSONArray("artifacts");
                    String zipUrl = null;
                    String sha = "";
                    for (int i = 0; i < list.length(); i++) {
                        JSONObject a = list.getJSONObject(i);
                        if (!a.optBoolean("expired", false)) {
                            zipUrl = a.getString("archive_download_url");
                            JSONObject wr = a.optJSONObject("workflow_run");
                            if (wr != null) sha = wr.optString("head_sha", "");
                            break;
                        }
                    }
                    if (zipUrl == null) throw new Exception("No unexpired artifact named " + artifactName);

                    // latest release tag, used only for the file name
                    String tag = "";
                    try {
                        tag = new JSONObject(getText(API + "/repos/" + owner + "/" + repo
                                + "/releases/latest", true)).optString("tag_name", "");
                    } catch (Exception ignore) { }

                    status(cb, "Downloading build...");
                    InputStream in = openFollow(zipUrl, "application/vnd.github+json", true);
                    Uri saved = null;
                    try {
                        ZipInputStream zin = new ZipInputStream(in);
                        ZipEntry e;
                        while ((e = zin.getNextEntry()) != null) {
                            String n = e.getName();
                            if (!e.isDirectory() && n.endsWith(".apk")) {
                                saved = saveApk(tagged(n.substring(n.lastIndexOf('/') + 1), tag, sha), zin);
                                break;
                            }
                        }
                    } finally {
                        in.close();
                    }
                    if (saved == null) throw new Exception("No .apk inside the artifact");
                    done(cb, saved);
                } catch (Exception ex) {
                    error(cb, ex.getMessage());
                }
            }
        }).start();
    }

    /** The repo's build artifacts, newest first — the shelf to pick from. */
    public void listArtifacts(final String owner, final String repo,
                              final ListCallback cb) {
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    String json = getText(API + "/repos/" + owner + "/" + repo
                            + "/actions/artifacts?per_page=30", true);
                    JSONArray list = new JSONObject(json).getJSONArray("artifacts");
                    final List<Artifact> out = new ArrayList<Artifact>();
                    for (int i = 0; i < list.length(); i++) {
                        JSONObject a = list.getJSONObject(i);
                        Artifact t = new Artifact();
                        t.id = a.optLong("id", 0);
                        t.name = a.optString("name", "");
                        t.sizeBytes = a.optLong("size_in_bytes", 0);
                        t.createdAt = a.optString("created_at", "");
                        t.expired = a.optBoolean("expired", false);
                        t.zipUrl = a.optString("archive_download_url", "");
                        JSONObject wr = a.optJSONObject("workflow_run");
                        if (wr != null) t.sha = wr.optString("head_sha", "");
                        out.add(t);
                    }
                    ui.post(new Runnable() { @Override public void run() { cb.onArtifacts(out); } });
                } catch (Exception ex) {
                    final String m = ex.getMessage();
                    ui.post(new Runnable() { @Override public void run() { cb.onError(m == null ? "Artifact list failed" : m); } });
                }
            }
        }).start();
    }

    /**
     * The repo's published releases that carry an APK, newest first: the
     * shelf to pick a SHARE LINK from. Nothing is downloaded. Only release
     * assets can travel as links; build artifacts need a GitHub sign-in.
     */
    public void listReleases(final String owner, final String repo,
                             final ReleaseCallback cb) {
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    String json = getText(API + "/repos/" + owner + "/" + repo
                            + "/releases?per_page=20", true);
                    JSONArray arr = new JSONArray(json);
                    final List<Release> out = new ArrayList<Release>();
                    for (int i = 0; i < arr.length(); i++) {
                        JSONObject r = arr.getJSONObject(i);
                        if (r.optBoolean("draft", false)) continue;
                        Release x = new Release();
                        x.tag = r.optString("tag_name", "");
                        x.title = r.optString("name", "");
                        if ("null".equals(x.title)) x.title = "";
                        x.pageUrl = r.optString("html_url", "");
                        x.publishedAt = r.optString("published_at", "");
                        x.prerelease = r.optBoolean("prerelease", false);
                        JSONArray assets = r.optJSONArray("assets");
                        if (assets != null) {
                            for (int j = 0; j < assets.length(); j++) {
                                JSONObject a = assets.getJSONObject(j);
                                String n = a.optString("name", "");
                                String u = a.optString("browser_download_url", "");
                                if (u.length() == 0) continue;
                                if (!n.toLowerCase(Locale.US).endsWith(".apk")) continue;
                                ApkAsset t = new ApkAsset();
                                t.name = n;
                                t.url = u;
                                t.sizeBytes = a.optLong("size", 0);
                                t.downloads = a.optInt("download_count", 0);
                                String dg = a.optString("digest", "");
                                if (dg.startsWith("sha256:")) t.sha256 = dg.substring(7);
                                x.apks.add(t);
                            }
                        }
                        if (!x.apks.isEmpty()) out.add(x);
                    }
                    ui.post(new Runnable() { @Override public void run() { cb.onReleases(out); } });
                } catch (Exception ex) {
                    final String m = ex.getMessage();
                    ui.post(new Runnable() { @Override public void run() { cb.onError(m == null ? "Release list failed" : m); } });
                }
            }
        }).start();
    }

    /** Downloads one chosen artifact and saves the APK inside it. */
    public void downloadArtifact(final String owner, final String repo,
                                 final Artifact art, final Callback cb) {
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    if (art.expired) throw new Exception("That artifact has expired");
                    if (art.zipUrl == null || art.zipUrl.length() == 0)
                        throw new Exception("GitHub gave no download road for this artifact");
                    // latest release tag, used only for the file name
                    String tag = "";
                    try {
                        tag = new JSONObject(getText(API + "/repos/" + owner + "/" + repo
                                + "/releases/latest", true)).optString("tag_name", "");
                    } catch (Exception ignore) { }

                    status(cb, "Downloading " + art.name + "...");
                    InputStream in = openFollow(art.zipUrl, "application/vnd.github+json", true);
                    Uri saved = null;
                    try {
                        ZipInputStream zin = new ZipInputStream(in);
                        ZipEntry e;
                        while ((e = zin.getNextEntry()) != null) {
                            String n = e.getName();
                            if (!e.isDirectory() && n.endsWith(".apk")) {
                                saved = saveApk(tagged(n.substring(n.lastIndexOf('/') + 1), tag, art.sha), zin);
                                break;
                            }
                        }
                    } finally {
                        in.close();
                    }
                    if (saved == null) throw new Exception("No .apk inside the artifact");
                    done(cb, saved);
                } catch (Exception ex) {
                    error(cb, ex.getMessage());
                }
            }
        }).start();
    }

    /** Newest GitHub release; picks the first asset whose name ends in .apk. */
    public void downloadLatestRelease(final String owner, final String repo, final Callback cb) {
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    status(cb, "Looking for the newest release...");
                    String json = getText(API + "/repos/" + owner + "/" + repo + "/releases/latest", true);
                    JSONArray assets = new JSONObject(json).getJSONArray("assets");
                    String assetUrl = null, name = null;
                    for (int i = 0; i < assets.length(); i++) {
                        JSONObject a = assets.getJSONObject(i);
                        if (a.getString("name").endsWith(".apk")) {
                            assetUrl = a.getString("url");
                            name = a.getString("name");
                            break;
                        }
                    }
                    if (assetUrl == null) throw new Exception("No .apk asset in the latest release");

                    status(cb, "Downloading " + name + "...");
                    InputStream in = openFollow(assetUrl, "application/octet-stream", true);
                    Uri saved;
                    try {
                        saved = saveApk(name, in);
                    } finally {
                        in.close();
                    }
                    done(cb, saved);
                } catch (Exception ex) {
                    error(cb, ex.getMessage());
                }
            }
        }).start();
    }

    /** Opens the system installer for a downloaded APK. Call on the main thread. */
    public void install(Uri apk) {
        if (!act.getPackageManager().canRequestPackageInstalls()) {
            Intent s = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:" + act.getPackageName()));
            act.startActivity(s);   // user allows installs, then taps Install again
            return;
        }
        Intent i = new Intent(Intent.ACTION_VIEW);
        i.setDataAndType(apk, APK_MIME);
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
        act.startActivity(i);
    }

    /** repoboard.apk + v1.6.1 + 9ef8879abc... -> repoboard-v1.6.1-9ef8879.apk */
    private String tagged(String fileName, String tag, String sha) {
        String base = fileName.endsWith(".apk")
                ? fileName.substring(0, fileName.length() - 4) : fileName;
        if (tag != null && tag.length() > 0) base += "-" + tag;
        if (sha != null && sha.length() >= 7) base += "-" + sha.substring(0, 7);
        return base + ".apk";
    }

    // ---------- HTTP ----------

    private HttpURLConnection open(String url, String accept, boolean auth) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setInstanceFollowRedirects(false);          // we follow manually to drop the token
        c.setConnectTimeout(15000);
        c.setReadTimeout(60000);
        c.setRequestProperty("Accept", accept);
        c.setRequestProperty("User-Agent", "RepoBoard");
        c.setRequestProperty("X-GitHub-Api-Version", "2022-11-28");
        if (auth && token != null && token.length() > 0) {
            c.setRequestProperty("Authorization", "Bearer " + token);
        }
        return c;
    }

    private String getText(String url, boolean auth) throws Exception {
        HttpURLConnection c = open(url, "application/vnd.github+json", auth);
        int code = c.getResponseCode();
        if (code != 200) throw new Exception(httpMessage(code));
        InputStream in = c.getInputStream();
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            return out.toString("UTF-8");
        } finally {
            in.close();
            c.disconnect();
        }
    }

    /** GitHub answers with a 302 to a signed URL; follow it without the Authorization header. */
    private InputStream openFollow(String url, String accept, boolean auth) throws Exception {
        for (int hop = 0; hop < 5; hop++) {
            HttpURLConnection c = open(url, accept, auth);
            int code = c.getResponseCode();
            if (code == 200) return c.getInputStream();
            if (code == 301 || code == 302 || code == 303 || code == 307 || code == 308) {
                url = c.getHeaderField("Location");
                c.disconnect();
                auth = false;
                continue;
            }
            throw new Exception(httpMessage(code));
        }
        throw new Exception("Too many redirects");
    }

    private String httpMessage(int code) {
        if (code == 401) return "Not signed in or token rejected (HTTP 401)";
        if (code == 403) return "Access denied or rate limited (HTTP 403)";
        if (code == 404) return "Not found, or the token cannot see this repo (HTTP 404)";
        return "HTTP " + code;
    }

    // ---------- storage ----------

    /** Saves into the public Downloads folder; does not close the input stream. */
    private Uri saveApk(String fileName, InputStream in) throws Exception {
        ContentValues v = new ContentValues();
        v.put(MediaStore.Downloads.DISPLAY_NAME, fileName);
        v.put(MediaStore.Downloads.MIME_TYPE, APK_MIME);
        v.put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS);
        Uri uri = act.getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
        if (uri == null) throw new Exception("Could not create the file in Downloads");
        OutputStream out = act.getContentResolver().openOutputStream(uri);
        try {
            byte[] buf = new byte[16384];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        } finally {
            out.close();
        }
        return uri;
    }

    // ---------- callbacks on the main thread ----------

    private void status(final Callback cb, final String m) {
        ui.post(new Runnable() { @Override public void run() { cb.onStatus(m); } });
    }
    private void done(final Callback cb, final Uri u) {
        ui.post(new Runnable() { @Override public void run() { cb.onDone(u); } });
    }
    private void error(final Callback cb, final String m) {
        ui.post(new Runnable() { @Override public void run() { cb.onError(m == null ? "Download failed" : m); } });
    }
}

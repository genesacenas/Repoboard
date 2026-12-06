package com.bainamigo.repoboard;

import android.content.Context;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;

import android.content.ContentValues;
import android.net.Uri;
import android.os.Build;
import android.provider.MediaStore;
import android.webkit.MimeTypeMap;

/** The one road in and out: GitHub's own API, plain HTTPS + JSON.
 *  The token is the user's own personal access token, held in
 *  app-private preferences, sent only to api.github.com. Errors
 *  keep GitHub's own message, so the witness can testify with the
 *  server's words, not a guess. */
public class Api {

    public static final String BASE = "https://api.github.com";

    public static String token(Context ctx) {
        return ctx.getSharedPreferences("repoboard",
                Context.MODE_PRIVATE).getString("token", "");
    }

    public static void saveToken(Context ctx, String t) {
        ctx.getSharedPreferences("repoboard", Context.MODE_PRIVATE)
                .edit().putString("token", t == null ? "" : t.trim())
                .apply();
    }

    public static String get(Context ctx, String path)
            throws Exception {
        HttpURLConnection c = (HttpURLConnection)
                new URL(BASE + path).openConnection();
        c.setConnectTimeout(15000);
        c.setReadTimeout(25000);
        c.setRequestProperty("Accept", "application/vnd.github+json");
        c.setRequestProperty("X-GitHub-Api-Version", "2022-11-28");
        c.setRequestProperty("User-Agent", "RepoBoard/1.0");
        String tok = token(ctx);
        if (!tok.isEmpty()) {
            c.setRequestProperty("Authorization", "Bearer " + tok);
        }
        int code = c.getResponseCode();
        InputStream in = (code >= 200 && code < 300)
                ? c.getInputStream() : c.getErrorStream();
        String body = readAll(in);
        if (code < 200 || code >= 300) {
            String msg = "";
            try {
                msg = new JSONObject(body).optString("message", "");
            } catch (Exception ignored) {
            }
            throw new Exception("HTTP " + code
                    + (msg.isEmpty() ? "" : " — " + msg));
        }
        return body;
    }

    // The write road (Door 2, v1.2.0): PUT a JSON body — the
    // contents API's create-or-update call. Same posture and
    // same honest errors as get().
    public static String put(Context ctx, String path, String json)
            throws Exception {
        HttpURLConnection c = (HttpURLConnection)
                new URL(BASE + path).openConnection();
        c.setConnectTimeout(15000);
        c.setReadTimeout(25000);
        c.setRequestMethod("PUT");
        c.setRequestProperty("Accept", "application/vnd.github+json");
        c.setRequestProperty("X-GitHub-Api-Version", "2022-11-28");
        c.setRequestProperty("User-Agent", "RepoBoard/1.0");
        c.setRequestProperty("Content-Type",
                "application/json; charset=utf-8");
        String tok = token(ctx);
        if (!tok.isEmpty()) {
            c.setRequestProperty("Authorization", "Bearer " + tok);
        }
        c.setDoOutput(true);
        OutputStream os = c.getOutputStream();
        os.write(json.getBytes("UTF-8"));
        os.close();
        int code = c.getResponseCode();
        InputStream in = (code >= 200 && code < 300)
                ? c.getInputStream() : c.getErrorStream();
        String body = readAll(in);
        if (code < 200 || code >= 300) {
            String msg = "";
            try {
                msg = new JSONObject(body).optString("message", "");
            } catch (Exception ignored) {
            }
            throw new Exception("HTTP " + code
                    + (msg.isEmpty() ? "" : " — " + msg));
        }
        return body;
    }

    public static String post(Context ctx, String path,
            String jsonBody) throws Exception {
        HttpURLConnection c = (HttpURLConnection)
                new URL(BASE + path).openConnection();
        c.setConnectTimeout(15000);
        c.setReadTimeout(30000);
        c.setRequestMethod("POST");
        c.setDoOutput(true);
        c.setRequestProperty("Accept",
                "application/vnd.github+json");
        c.setRequestProperty("X-GitHub-Api-Version", "2022-11-28");
        c.setRequestProperty("Content-Type", "application/json");
        String tok = token(ctx);
        if (!tok.isEmpty()) {
            c.setRequestProperty("Authorization", "Bearer " + tok);
        }
        c.setRequestProperty("User-Agent", "RepoBoard/1.0");
        byte[] bytes = jsonBody.getBytes("UTF-8");
        OutputStream out = c.getOutputStream();
        out.write(bytes);
        out.close();
        int code = c.getResponseCode();
        InputStream in = code >= 200 && code < 300
                ? c.getInputStream() : c.getErrorStream();
        String body = readAll(in);
        if (code < 200 || code >= 300) {
            String msg = "";
            try {
                msg = new JSONObject(body).optString("message", "");
            } catch (Exception ignored) {
            }
            throw new Exception("HTTP " + code
                    + (msg.isEmpty() ? "" : " — " + msg));
        }
        return body;
    }

    // The variables door (Secrets & Variables): PATCH updates a
    // variable in place. Same posture and honest errors as put().
    public static String patch(Context ctx, String path,
            String json) throws Exception {
        HttpURLConnection c = (HttpURLConnection)
                new URL(BASE + path).openConnection();
        c.setConnectTimeout(15000);
        c.setReadTimeout(25000);
        c.setRequestMethod("PATCH");
        c.setRequestProperty("Accept", "application/vnd.github+json");
        c.setRequestProperty("X-GitHub-Api-Version", "2022-11-28");
        c.setRequestProperty("User-Agent", "RepoBoard/1.0");
        c.setRequestProperty("Content-Type",
                "application/json; charset=utf-8");
        String tok = token(ctx);
        if (!tok.isEmpty()) {
            c.setRequestProperty("Authorization", "Bearer " + tok);
        }
        c.setDoOutput(true);
        OutputStream os = c.getOutputStream();
        os.write(json.getBytes("UTF-8"));
        os.close();
        int code = c.getResponseCode();
        InputStream in = (code >= 200 && code < 300)
                ? c.getInputStream() : c.getErrorStream();
        String body = readAll(in);
        if (code < 200 || code >= 300) {
            String msg = "";
            try {
                msg = new JSONObject(body).optString("message", "");
            } catch (Exception ignored) {
            }
            throw new Exception("HTTP " + code
                    + (msg.isEmpty() ? "" : " — " + msg));
        }
        return body;
    }

    // Deleting a secret or a variable. GitHub answers 204 with
    // no body; anything else keeps its own words, as everywhere.
    public static void delete(Context ctx, String path)
            throws Exception {
        HttpURLConnection c = (HttpURLConnection)
                new URL(BASE + path).openConnection();
        c.setConnectTimeout(15000);
        c.setReadTimeout(25000);
        c.setRequestMethod("DELETE");
        c.setRequestProperty("Accept", "application/vnd.github+json");
        c.setRequestProperty("X-GitHub-Api-Version", "2022-11-28");
        c.setRequestProperty("User-Agent", "RepoBoard/1.0");
        String tok = token(ctx);
        if (!tok.isEmpty()) {
            c.setRequestProperty("Authorization", "Bearer " + tok);
        }
        int code = c.getResponseCode();
        if (code < 200 || code >= 300) {
            String body = readAll(c.getErrorStream());
            String msg = "";
            try {
                msg = new JSONObject(body).optString("message", "");
            } catch (Exception ignored) {
            }
            throw new Exception("HTTP " + code
                    + (msg.isEmpty() ? "" : " — " + msg));
        }
    }

    // One road for every byte download. Redirects are followed by
    // hand so the token is dropped the moment the host changes (a
    // signed storage URL must never receive it), and a hop to
    // plain http is refused.
    private static HttpURLConnection openFollow(Context ctx,
            String url, boolean apiUrl) throws Exception {
        String tok = token(ctx);
        boolean auth = !tok.isEmpty();
        for (int hop = 0; hop < 6; hop++) {
            URL u = new URL(url);
            HttpURLConnection c = (HttpURLConnection)
                    u.openConnection();
            c.setInstanceFollowRedirects(false);
            c.setConnectTimeout(20000);
            c.setReadTimeout(60000);
            if (apiUrl) {
                c.setRequestProperty("Accept",
                        "application/vnd.github+json");
                c.setRequestProperty("X-GitHub-Api-Version",
                        "2022-11-28");
            }
            if (auth) {
                c.setRequestProperty("Authorization",
                        "Bearer " + tok);
            }
            c.setRequestProperty("User-Agent", "RepoBoard/1.0");
            int code = c.getResponseCode();
            if (code == 301 || code == 302 || code == 303
                    || code == 307 || code == 308) {
                String loc = c.getHeaderField("Location");
                c.disconnect();
                if (loc == null || loc.isEmpty()) {
                    throw new Exception("redirect without a place");
                }
                URL next = new URL(u, loc);
                if (!"https".equals(next.getProtocol())) {
                    throw new Exception("refused a redirect to "
                            + "plain http");
                }
                if (!next.getHost().equalsIgnoreCase(u.getHost())) {
                    auth = false;
                }
                url = next.toString();
                continue;
            }
            return c;
        }
        throw new Exception("too many redirects");
    }

    // GitHub's own rendering of a file (v1.9.1): the contents API
    // asked for HTML hands back exactly what github.com shows.
    public static String getHtml(Context ctx, String path)
            throws Exception {
        HttpURLConnection c = (HttpURLConnection)
                new URL(BASE + path).openConnection();
        c.setConnectTimeout(15000);
        c.setReadTimeout(25000);
        c.setRequestProperty("Accept",
                "application/vnd.github.html+json");
        c.setRequestProperty("X-GitHub-Api-Version", "2022-11-28");
        c.setRequestProperty("User-Agent", "RepoBoard/1.0");
        String tok = token(ctx);
        if (!tok.isEmpty()) {
            c.setRequestProperty("Authorization", "Bearer " + tok);
        }
        int code = c.getResponseCode();
        InputStream in = (code >= 200 && code < 300)
                ? c.getInputStream() : c.getErrorStream();
        String body = readAll(in);
        if (code < 200 || code >= 300) {
            throw new Exception("HTTP " + code);
        }
        return body;
    }

    // Door 3 (v1.3.0): stream a URL straight into the phone's
    // Downloads through MediaStore — no permission needed on
    // modern Android. apiUrl selects the API posture (headers,
    // GitHub's own error words); a raw download_url rides the
    // same stream. Returns the byte count written.
    public static long download(Context ctx, String url,
            boolean apiUrl, String displayName) throws Exception {
        HttpURLConnection c = openFollow(ctx, url, apiUrl);
        int code = c.getResponseCode();
        if (code < 200 || code >= 300) {
            String body = readAll(c.getErrorStream());
            String msg = "";
            try {
                msg = new JSONObject(body).optString("message", "");
            } catch (Exception ignored) {
            }
            throw new Exception("HTTP " + code
                    + (msg.isEmpty() ? "" : " — " + msg));
        }
        String ext = "";
        int dot = displayName.lastIndexOf('.');
        if (dot > 0) ext = displayName.substring(dot + 1)
                .toLowerCase(java.util.Locale.US);
        String mime = ext.isEmpty() ? "application/octet-stream"
                : MimeTypeMap.getSingleton()
                        .getMimeTypeFromExtension(ext);
        if (mime == null) mime = "application/octet-stream";
        ContentValues v = new ContentValues();
        v.put(MediaStore.Downloads.DISPLAY_NAME, displayName);
        v.put(MediaStore.Downloads.MIME_TYPE, mime);
        if (Build.VERSION.SDK_INT >= 29) {
            v.put(MediaStore.Downloads.RELATIVE_PATH,
                    "Download");
        }
        Uri uri = ctx.getContentResolver().insert(
                MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
        if (uri == null) {
            throw new Exception("the phone refused the download"
                    + " slot");
        }
        InputStream in = c.getInputStream();
        OutputStream out = ctx.getContentResolver()
                .openOutputStream(uri);
        byte[] buf = new byte[16384];
        long total = 0;
        int n;
        while ((n = in.read(buf)) > 0) {
            out.write(buf, 0, n);
            total += n;
        }
        out.close();
        in.close();
        return total;
    }

    // Extract (v1.5.0): the same road as download(), but the
    // bytes land in a local file the caller names — the zip's
    // staging ground before it is opened. Returns the byte
    // count written.
    public static long downloadToFile(Context ctx, String url,
            java.io.File dest) throws Exception {
        HttpURLConnection c = openFollow(ctx, url, false);
        int code = c.getResponseCode();
        if (code < 200 || code >= 300) {
            String body = readAll(c.getErrorStream());
            String msg = "";
            try {
                msg = new JSONObject(body).optString("message", "");
            } catch (Exception ignored) {
            }
            throw new Exception("HTTP " + code
                    + (msg.isEmpty() ? "" : " — " + msg));
        }
        InputStream in = c.getInputStream();
        OutputStream out = new java.io.FileOutputStream(dest);
        byte[] buf = new byte[16384];
        long total = 0;
        int n;
        while ((n = in.read(buf)) > 0) {
            out.write(buf, 0, n);
            total += n;
        }
        out.close();
        in.close();
        return total;
    }

    private static String readAll(InputStream in) throws Exception {
        if (in == null) return "";
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        in.close();
        return new String(out.toByteArray(), "UTF-8");
    }

    /** Encodes a repo file path segment by segment, keeping the
     *  slashes that give it shape. */
    public static String encPath(String path) {
        if (path == null || path.isEmpty()) return "";
        try {
            String[] parts = path.split("/");
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < parts.length; i++) {
                if (i > 0) sb.append('/');
                sb.append(URLEncoder.encode(parts[i], "UTF-8")
                        .replace("+", "%20"));
            }
            return sb.toString();
        } catch (Exception e) {
            return path;
        }
    }
}

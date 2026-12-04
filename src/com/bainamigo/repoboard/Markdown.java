package com.bainamigo.repoboard;

import org.commonmark.Extension;
import org.commonmark.ext.gfm.strikethrough.StrikethroughExtension;
import org.commonmark.ext.gfm.tables.TablesExtension;
import org.commonmark.node.Node;
import org.commonmark.parser.Parser;
import org.commonmark.renderer.html.HtmlRenderer;

import java.net.URL;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The render door's page maker. Two roads lead to one page:
 *
 *  1. GitHub's own renderer (v1.9.1): the contents API, asked for
 *     application/vnd.github.html+json, hands back the exact HTML
 *     GitHub shows on the web (task lists, alerts, emoji, footnotes,
 *     highlighted code, heading anchors). fromGithubHtml() wraps it.
 *  2. The local fallback: the CommonMark reference parser with the
 *     GFM tables and strikethrough extensions, used only when
 *     GitHub cannot be asked (offline, rate limit).
 *
 *  Both roads then pass through the same address repair: every
 *  relative src / href / srcset — in Markdown syntax or in raw HTML
 *  such as <img src="docs/a.png"> — is resolved against the folder
 *  the file was read from (dirRaw for pictures, dirBlob for links);
 *  root-relative addresses ("/docs/a.png") resolve against the repo
 *  root (rootRaw / rootBlob), and "../" is normalised. */
public class Markdown {

    /** Local fallback: Markdown text to a whole HTML page. */
    public static String toHtml(String md, String dirRaw,
            String rootRaw, String dirBlob, String rootBlob,
            boolean dark) {
        List<Extension> extensions = Arrays.asList(
                TablesExtension.create(),
                StrikethroughExtension.create());
        Parser parser = Parser.builder()
                .extensions(extensions)
                .build();
        Node doc = parser.parse(md == null ? "" : md);
        String body = HtmlRenderer.builder()
                .extensions(extensions)
                .build()
                .render(doc);
        return page(repair(body, dirRaw, rootRaw, dirBlob, rootBlob),
                dark);
    }

    /** GitHub's own rendering of the file, wrapped as a page. */
    public static String fromGithubHtml(String html, String dirRaw,
            String rootRaw, String dirBlob, String rootBlob,
            boolean dark) {
        String body = html == null ? "" : html;
        body = fixAnchors(body);
        return page(repair(body, dirRaw, rootRaw, dirBlob, rootBlob),
                dark);
    }

    /** An HTML file shown as written (script is off in the view),
     *  with relative addresses repaired. */
    public static String htmlPage(String htmlText, String dirRaw,
            String rootRaw, String dirBlob, String rootBlob,
            boolean dark) {
        return page(repair(htmlText == null ? "" : htmlText, dirRaw,
                rootRaw, dirBlob, rootBlob), dark);
    }

    /** Last resort for markup only GitHub can render. */
    public static String plain(String text, boolean dark) {
        String t = text == null ? "" : text;
        t = t.replace("&", "&amp;").replace("<", "&lt;")
                .replace(">", "&gt;");
        return page("<pre style=\"white-space:pre-wrap\">" + t
                + "</pre>", dark);
    }

    // ---------- address repair ----------

    private static final Pattern ATTR = Pattern.compile(
            "(\\s)(src|href|poster|srcset)\\s*=\\s*"
                    + "(\"([^\"]*)\"|'([^']*)')",
            Pattern.CASE_INSENSITIVE);

    static String repair(String html, String dirRaw, String rootRaw,
            String dirBlob, String rootBlob) {
        Matcher m = ATTR.matcher(html);
        StringBuffer sb = new StringBuffer();
        while (m.find()) {
            String attr = m.group(2).toLowerCase(java.util.Locale.US);
            String val = m.group(4) != null ? m.group(4) : m.group(5);
            String out;
            if (attr.equals("srcset")) {
                out = repairSrcset(val, dirRaw, rootRaw);
            } else if (attr.equals("href")) {
                out = resolve(val, dirBlob, rootBlob);
            } else {
                out = resolve(val, dirRaw, rootRaw);
            }
            String repl = m.group(1) + attr + "=\""
                    + out.replace("\"", "&quot;") + "\"";
            m.appendReplacement(sb, Matcher.quoteReplacement(repl));
        }
        m.appendTail(sb);
        return sb.toString();
    }

    private static String repairSrcset(String v, String dir,
            String root) {
        StringBuilder sb = new StringBuilder();
        for (String part : v.split(",")) {
            String p = part.trim();
            if (p.isEmpty()) continue;
            int sp = p.indexOf(' ');
            String u = sp < 0 ? p : p.substring(0, sp);
            String rest = sp < 0 ? "" : p.substring(sp);
            if (sb.length() > 0) sb.append(", ");
            sb.append(resolve(u, dir, root)).append(rest);
        }
        return sb.toString();
    }

    /** GitHub's API html writes heading anchors as
     *  href="#title" over id="user-content-title"; its web page
     *  maps them with script. With script off, point the href at
     *  the id that really exists. */
    private static String fixAnchors(String html) {
        Matcher m = Pattern.compile(
                "href=\"#(?!user-content-)([^\"]+)\"").matcher(html);
        StringBuffer sb = new StringBuffer();
        while (m.find()) {
            String id = m.group(1);
            String repl = html.contains("id=\"user-content-" + id + "\"")
                    ? "href=\"#user-content-" + id + "\""
                    : m.group();
            m.appendReplacement(sb, Matcher.quoteReplacement(repl));
        }
        m.appendTail(sb);
        return sb.toString();
    }

    static String resolve(String url, String dirBase, String rootBase) {
        if (url == null || url.isEmpty()) return url;
        // Absolute (any scheme), protocol-relative, or in-page.
        if (url.startsWith("#") || url.startsWith("//")
                || Pattern.compile("^[a-zA-Z][a-zA-Z0-9+.-]*:")
                        .matcher(url).find()) {
            return url;
        }
        if (url.startsWith("/")) {
            return (rootBase == null || rootBase.isEmpty())
                    ? url : rootBase + url.substring(1);
        }
        if (dirBase == null || dirBase.isEmpty()) return url;
        try {
            return new URL(new URL(dirBase), url).toString();
        } catch (Exception e) {
            String u = url.startsWith("./") ? url.substring(2) : url;
            return dirBase + u;
        }
    }

    // ---------- the page ----------

    // Same page, dark palette (GitHub-dark colours) when the phone
    // is in night mode. Decided in Java, not by the WebView, so it
    // never depends on WebView's own dark-mode switch.
    private static final String DARK_CSS =
            "body{color:#e6edf3;background:#0d1117}"
            + "pre{background:#161b22}"
            + "code,tt{background:#262c36}"
            + "pre code{background:transparent}"
            + "th,td{border-color:#30363d}"
            + "blockquote{border-left-color:#3d444d;color:#9198a1}"
            + "a{color:#4493f8}"
            + "h1,h2{border-bottom-color:#30363d}"
            + "hr{border-top-color:#30363d}"
            + "kbd{border-color:#3d444d}"
            + ".markdown-alert{background:#161b22}"
            + ".markdown-alert-tip{border-color:#3fb950}"
            + ".markdown-alert-important{border-color:#ab7df8}"
            + ".markdown-alert-warning{border-color:#d29922}"
            + ".markdown-alert-caution{border-color:#f85149}"
            + ".pl-k{color:#ff7b72}.pl-c{color:#8b949e}"
            + ".pl-s,.pl-pds{color:#a5d6ff}"
            + ".pl-c1,.pl-mi,.pl-mf{color:#79c0ff}"
            + ".pl-en,.pl-e{color:#d2a8ff}"
            + ".pl-v,.pl-smi{color:#ffa657}"
            + ".pl-ent{color:#7ee787}";

    /** Wide tables scroll sideways inside their own frame
     *  instead of crushing their cells to fit the screen \u2014
     *  the same road GitHub's web takes. Tables never nest in
     *  rendered markup, so the wrap is a plain exchange. */
    private static String wrapTables(String html) {
        return html.replace("<table",
                        "<div class=\"tbl\"><table")
                .replace("</table>", "</table></div>");
    }

    static String page(String body, boolean dark) {
        return "<!DOCTYPE html><html><head>"
                + "<meta charset=\"utf-8\">"
                + "<meta name=\"color-scheme\" content=\""
                + (dark ? "dark" : "light") + "\">"
                + "<meta name=\"viewport\" content=\"width="
                + "device-width, initial-scale=1\">"
                + "<style>"
                + "body{font-family:sans-serif;margin:12px;"
                + "color:#212121;background:#ffffff;"
                + "line-height:1.5;word-wrap:break-word}"
                + "img,video{max-width:100%;height:auto}"
                + "pre{background:#f6f8fa;padding:10px;"
                + "overflow-x:auto;border-radius:6px}"
                + "code,tt{background:#f0f2f4;padding:1px 4px;"
                + "font-family:monospace;font-size:90%}"
                + "pre code{background:transparent;padding:0}"
                + "table{border-collapse:collapse;width:auto;"
                + "min-width:100%;font-size:90%}"
                + ".tbl{overflow-x:auto;margin:8px 0}"
                + "th,td{border:1px solid #bdbdbd;padding:4px 6px;"
                + "vertical-align:top}"
                + "td code,th code{word-break:break-all}"
                + "blockquote{border-left:4px solid #bdbdbd;"
                + "margin:8px 0;padding:2px 10px;color:#616161}"
                + "a{color:#0969da}"
                + "h1,h2{border-bottom:1px solid #e0e0e0;"
                + "padding-bottom:4px}"
                + "hr{border:0;border-top:1px solid #d0d7de}"
                + "a.anchor{display:none}"
                + "svg.octicon{width:16px;height:16px;"
                + "fill:currentColor;vertical-align:text-bottom}"
                + "ul.contains-task-list,.task-list-item{"
                + "list-style:none}"
                + "ul.contains-task-list{padding-left:4px}"
                + "input[type=checkbox]{margin-right:6px}"
                + "kbd{border:1px solid #bdbdbd;border-radius:4px;"
                + "padding:0 4px;font-family:monospace}"
                + "details{margin:6px 0}summary{cursor:pointer}"
                + ".markdown-alert{border-left:4px solid #0969da;"
                + "background:#f6f8fa;padding:4px 12px;margin:8px 0}"
                + ".markdown-alert-title{font-weight:bold;"
                + "margin:0 0 4px}"
                + ".markdown-alert-tip{border-color:#1a7f37}"
                + ".markdown-alert-important{border-color:#8250df}"
                + ".markdown-alert-warning{border-color:#9a6700}"
                + ".markdown-alert-caution{border-color:#cf222e}"
                + ".pl-k{color:#cf222e}.pl-c{color:#6e7781}"
                + ".pl-s,.pl-pds{color:#0a3069}"
                + ".pl-c1,.pl-mi,.pl-mf{color:#0550ae}"
                + ".pl-en,.pl-e{color:#8250df}"
                + ".pl-v,.pl-smi{color:#953800}"
                + ".pl-ent{color:#116329}"
                + (dark ? DARK_CSS : "")
                + "</style></head><body>"
                + wrapTables(body)
                + "</body></html>";
    }
}

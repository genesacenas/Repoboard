package com.bainamigo.repoboard;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** A small Markdown-to-HTML converter, hand-written for
 *  README files — the subset README writing actually uses:
 *  headings, bold and italic, inline code and fenced blocks,
 *  links and images, lists (nested, numbered, task items),
 *  quotes, tables, rules, and raw HTML blocks passed through
 *  untouched. Anything outside the subset degrades to plain
 *  text rather than breaking the page.
 *
 *  Relative image addresses resolve against rawBase (the
 *  raw folder the file itself was read from, so a README's
 *  screenshots load); relative links resolve against
 *  blobBase (the same folder on the web face). No library
 *  rides along — the converter is plain Java, readable end
 *  to end, like the rest of the app. */
public class Markdown {

    private static final Pattern P_FENCE =
            Pattern.compile("^\\s*(```|~~~).*$");
    private static final Pattern P_HEADING =
            Pattern.compile("^(#{1,6})\\s+(.*?)\\s*#*\\s*$");
    private static final Pattern P_HR = Pattern.compile(
            "^\\s{0,3}((-\\s*){3,}|(\\*\\s*){3,}|(_\\s*){3,})$");
    private static final Pattern P_TABLE_SEP = Pattern.compile(
            "^\\s*\\|?[\\s:|-]+\\|?\\s*$");
    private static final Pattern P_ITEM = Pattern.compile(
            "^(\\s*)([-*+]|\\d{1,9}[.)])\\s+(.*)$");
    private static final Pattern P_CODE_SPAN =
            Pattern.compile("`([^`\\n]+)`");
    private static final Pattern P_TAG =
            Pattern.compile("<[a-zA-Z/][^>\\n]*>");
    private static final Pattern P_IMAGE = Pattern.compile(
            "!\\[([^\\]]*)\\]\\(([^)\\s]+)(?:\\s+\"[^\"]*\")?\\)");
    private static final Pattern P_LINK = Pattern.compile(
            "\\[([^\\]]+)\\]\\(([^)\\s]+)(?:\\s+\"[^\"]*\")?\\)");
    private static final Pattern P_BOLD =
            Pattern.compile("\\*\\*([^*]+)\\*\\*|__([^_]+)__");
    private static final Pattern P_ITALIC =
            Pattern.compile("\\*([^*\\n]+)\\*");
    private static final Pattern P_STRIKE =
            Pattern.compile("~~([^~]+)~~");

    private final String rawBase;
    private final String blobBase;

    private Markdown(String rawBase, String blobBase) {
        this.rawBase = rawBase == null ? "" : rawBase;
        this.blobBase = blobBase == null ? "" : blobBase;
    }

    /** Renders one Markdown document as a whole HTML page. */
    public static String toHtml(String md, String rawBase,
            String blobBase) {
        Markdown m = new Markdown(rawBase, blobBase);
        String body = m.blocks(md == null ? "" : md);
        return "<!DOCTYPE html><html><head>"
                + "<meta charset=\"utf-8\">"
                + "<meta name=\"viewport\" content=\"width="
                + "device-width, initial-scale=1\">"
                + "<style>"
                + "body{font-family:sans-serif;margin:12px;"
                + "color:#212121;background:#ffffff;"
                + "line-height:1.45;word-wrap:break-word}"
                + "img{max-width:100%}"
                + "pre{background:#f5f5f5;padding:10px;"
                + "overflow-x:auto}"
                + "code{background:#f5f5f5;padding:1px 4px;"
                + "font-family:monospace}"
                + "pre code{background:transparent;padding:0}"
                + "table{border-collapse:collapse}"
                + "th,td{border:1px solid #bdbdbd;"
                + "padding:4px 8px}"
                + "blockquote{border-left:4px solid #009688;"
                + "margin:8px 0;padding:2px 10px;"
                + "color:#616161}"
                + "a{color:#00695c}"
                + "h1,h2{border-bottom:1px solid #e0e0e0;"
                + "padding-bottom:4px}"
                + "</style></head><body>"
                + body
                + "</body></html>";
    }

    private String blocks(String md) {
        String[] lines = md.replace("\r\n", "\n")
                .replace("\r", "\n").split("\n", -1);
        StringBuilder out = new StringBuilder();
        int i = 0;
        while (i < lines.length) {
            String line = lines[i];
            String trim = line.trim();
            if (trim.isEmpty()) {
                i++;
                continue;
            }
            if (P_FENCE.matcher(line).find()) {
                StringBuilder code = new StringBuilder();
                i++;
                while (i < lines.length
                        && !P_FENCE.matcher(lines[i]).find()) {
                    if (code.length() > 0) code.append('\n');
                    code.append(lines[i]);
                    i++;
                }
                i++;
                out.append("<pre><code>")
                        .append(esc(code.toString()))
                        .append("</code></pre>\n");
                continue;
            }
            Matcher h = P_HEADING.matcher(line);
            if (h.find()) {
                int lvl = h.group(1).length();
                out.append("<h").append(lvl).append('>')
                        .append(inline(h.group(2)))
                        .append("</h").append(lvl).append(">\n");
                i++;
                continue;
            }
            if (P_HR.matcher(line).find()) {
                out.append("<hr>\n");
                i++;
                continue;
            }
            if (trim.startsWith("<")
                    && P_TAG.matcher(trim).find()) {
                while (i < lines.length
                        && !lines[i].trim().isEmpty()) {
                    out.append(lines[i]).append('\n');
                    i++;
                }
                continue;
            }
            if (trim.startsWith(">")) {
                StringBuilder q = new StringBuilder();
                while (i < lines.length
                        && lines[i].trim().startsWith(">")) {
                    String s = lines[i].trim().substring(1);
                    if (s.startsWith(" ")) s = s.substring(1);
                    if (q.length() > 0) q.append('\n');
                    q.append(s);
                    i++;
                }
                out.append("<blockquote><p>")
                        .append(inline(q.toString()))
                        .append("</p></blockquote>\n");
                continue;
            }
            if (trim.contains("|") && i + 1 < lines.length
                    && isTableSep(lines[i + 1])) {
                i = table(lines, i, out);
                continue;
            }
            if (P_ITEM.matcher(line).find()) {
                i = list(lines, i, out);
                continue;
            }
            // A paragraph: gather until a blank line or the
            // start of another block; a === or --- line right
            // under it turns it into a heading instead.
            StringBuilder p = new StringBuilder();
            int setext = 0;
            while (i < lines.length) {
                String l = lines[i];
                String t = l.trim();
                if (t.isEmpty()) break;
                if (p.length() > 0) {
                    if (t.matches("=+")) {
                        setext = 1;
                        i++;
                        break;
                    }
                    if (t.matches("-+")) {
                        setext = 2;
                        i++;
                        break;
                    }
                    if (startsBlock(l)) break;
                }
                if (p.length() > 0) p.append('\n');
                p.append(l);
                i++;
            }
            if (setext > 0) {
                out.append("<h").append(setext).append('>')
                        .append(inline(p.toString()))
                        .append("</h").append(setext).append(">\n");
            } else {
                out.append("<p>").append(inline(p.toString()))
                        .append("</p>\n");
            }
        }
        return out.toString();
    }

    private boolean startsBlock(String line) {
        String t = line.trim();
        return P_FENCE.matcher(line).find()
                || P_HEADING.matcher(line).find()
                || P_HR.matcher(line).find()
                || t.startsWith(">")
                || P_ITEM.matcher(line).find()
                || (t.startsWith("<") && P_TAG.matcher(t).find());
    }

    private boolean isTableSep(String line) {
        return line.contains("-")
                && P_TABLE_SEP.matcher(line).find();
    }

    private String[] cells(String line) {
        String t = line.trim();
        if (t.startsWith("|")) t = t.substring(1);
        if (t.endsWith("|")) t = t.substring(0, t.length() - 1);
        String[] parts = t.split("\\|", -1);
        for (int k = 0; k < parts.length; k++) {
            parts[k] = parts[k].trim();
        }
        return parts;
    }

    private int table(String[] lines, int i, StringBuilder out) {
        String[] head = cells(lines[i]);
        i += 2;
        out.append("<table><thead><tr>");
        for (String c : head) {
            out.append("<th>").append(inline(c)).append("</th>");
        }
        out.append("</tr></thead><tbody>");
        while (i < lines.length
                && lines[i].trim().contains("|")
                && !lines[i].trim().isEmpty()) {
            String[] row = cells(lines[i]);
            out.append("<tr>");
            for (String c : row) {
                out.append("<td>").append(inline(c))
                        .append("</td>");
            }
            out.append("</tr>");
            i++;
        }
        out.append("</tbody></table>\n");
        return i;
    }

    // A run of list items, nested by indent. The stack holds
    // one frame per open list; an item deeper than the top
    // opens a new list inside the still-open item above it.
    private int list(String[] lines, int i, StringBuilder out) {
        List<Integer> indents = new ArrayList<>();
        List<Boolean> ordered = new ArrayList<>();
        while (i < lines.length) {
            Matcher m = P_ITEM.matcher(lines[i]);
            if (!m.find()) break;
            int indent = m.group(1).length();
            boolean ord = Character.isDigit(m.group(2).charAt(0));
            String content = m.group(3);
            while (!indents.isEmpty()
                    && indents.get(indents.size() - 1) > indent) {
                out.append("</li>");
                out.append(ordered.remove(ordered.size() - 1)
                        ? "</ol>" : "</ul>");
                indents.remove(indents.size() - 1);
            }
            if (indents.isEmpty()
                    || indents.get(indents.size() - 1) < indent) {
                out.append(ord ? "<ol>" : "<ul>");
                indents.add(indent);
                ordered.add(ord);
            } else if (ordered.get(ordered.size() - 1) != ord) {
                out.append("</li>");
                out.append(ordered.get(ordered.size() - 1)
                        ? "</ol>" : "</ul>");
                out.append(ord ? "<ol>" : "<ul>");
                ordered.set(ordered.size() - 1, ord);
            } else {
                out.append("</li>");
            }
            if (content.startsWith("[ ] ")) {
                content = "☐ " + content.substring(4);
            } else if (content.startsWith("[x] ")
                    || content.startsWith("[X] ")) {
                content = "☑ " + content.substring(4);
            }
            out.append("<li>").append(inline(content));
            i++;
        }
        while (!indents.isEmpty()) {
            out.append("</li>");
            out.append(ordered.remove(ordered.size() - 1)
                    ? "</ol>" : "</ul>");
            indents.remove(indents.size() - 1);
        }
        out.append('\n');
        return i;
    }

    // Inline dressing. Code spans and raw tags are protected
    // first — nothing inside them is dressed or escaped —
    // then the text is escaped, then images, links, bold,
    // italic and strike are painted, then the protected
    // pieces are put back.
    private String inline(String s) {
        List<String> safe = new ArrayList<>();
        s = protect(s, P_CODE_SPAN, safe, true);
        s = protect(s, P_TAG, safe, false);
        s = esc(s);
        s = sub(s, P_IMAGE, m -> "<img alt=\"" + m.group(1)
                + "\" src=\"" + resolve(m.group(2), true) + "\">");
        s = sub(s, P_LINK, m -> "<a href=\""
                + resolve(m.group(2), false) + "\">"
                + m.group(1) + "</a>");
        s = sub(s, P_BOLD, m -> "<strong>"
                + (m.group(1) != null ? m.group(1) : m.group(2))
                + "</strong>");
        s = sub(s, P_ITALIC, m -> "<em>" + m.group(1) + "</em>");
        s = sub(s, P_STRIKE, m -> "<del>" + m.group(1) + "</del>");
        for (int k = 0; k < safe.size(); k++) {
            s = s.replace("\u0001" + k + "\u0002", safe.get(k));
        }
        return s;
    }

    private interface Repl {
        String get(Matcher m);
    }

    private String sub(String s, Pattern p, Repl r) {
        Matcher m = p.matcher(s);
        StringBuffer sb = new StringBuffer();
        while (m.find()) {
            m.appendReplacement(sb,
                    Matcher.quoteReplacement(r.get(m)));
        }
        m.appendTail(sb);
        return sb.toString();
    }

    private String protect(String s, Pattern p, List<String> safe,
            boolean code) {
        Matcher m = p.matcher(s);
        StringBuffer sb = new StringBuffer();
        while (m.find()) {
            String piece = code
                    ? "<code>" + esc(m.group(1)) + "</code>"
                    : m.group();
            safe.add(piece);
            m.appendReplacement(sb, "\u0001" + (safe.size() - 1)
                    + "\u0002");
        }
        m.appendTail(sb);
        return sb.toString();
    }

    private String resolve(String url, boolean image) {
        if (url.startsWith("http://") || url.startsWith("https://")
                || url.startsWith("mailto:") || url.startsWith("#")
                || url.startsWith("data:")) {
            return url;
        }
        String base = image ? rawBase : blobBase;
        if (base.isEmpty()) return url;
        String u = url.startsWith("./") ? url.substring(2) : url;
        return base + u;
    }

    private static String esc(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;")
                .replace(">", "&gt;");
    }
}

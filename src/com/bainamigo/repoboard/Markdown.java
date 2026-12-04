package com.bainamigo.repoboard;

import org.commonmark.Extension;
import org.commonmark.ext.gfm.strikethrough.StrikethroughExtension;
import org.commonmark.ext.gfm.tables.TablesExtension;
import org.commonmark.node.Image;
import org.commonmark.node.Link;
import org.commonmark.node.Node;
import org.commonmark.parser.Parser;
import org.commonmark.renderer.html.AttributeProvider;
import org.commonmark.renderer.html.HtmlRenderer;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

/** The render door's engine, library way: the CommonMark
 *  reference parser (org.commonmark) with the GitHub tables
 *  and strikethrough extensions, rendering a README the way
 *  GitHub itself renders it. The class face is unchanged
 *  from the first version of this door — same toHtml call —
 *  so the reader swaps engines without moving a joint.
 *
 *  Relative image addresses resolve against rawBase (the
 *  raw folder the file itself was read from, so a README's
 *  screenshots load); relative links resolve against
 *  blobBase (the same folder on the web face). The jars live
 *  in libs/ and ride the manual build like the app's own
 *  classes. */
public class Markdown {

    /** Renders one Markdown document as a whole HTML page. */
    public static String toHtml(String md, final String rawBase,
            final String blobBase) {
        List<Extension> extensions = Arrays.asList(
                TablesExtension.create(),
                StrikethroughExtension.create());
        Parser parser = Parser.builder()
                .extensions(extensions)
                .build();
        Node doc = parser.parse(md == null ? "" : md);
        HtmlRenderer renderer = HtmlRenderer.builder()
                .extensions(extensions)
                .attributeProviderFactory(context ->
                        new AttributeProvider() {
                            @Override
                            public void setAttributes(Node node,
                                    String tagName,
                                    Map<String, String> attrs) {
                                if (node instanceof Image) {
                                    String src = attrs.get("src");
                                    if (src != null) {
                                        attrs.put("src", resolve(
                                                src, rawBase));
                                    }
                                } else if (node instanceof Link) {
                                    String href = attrs.get("href");
                                    if (href != null) {
                                        attrs.put("href", resolve(
                                                href, blobBase));
                                    }
                                }
                            }
                        })
                .build();
        String body = renderer.render(doc);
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

    private static String resolve(String url, String base) {
        if (url == null || url.startsWith("http://")
                || url.startsWith("https://")
                || url.startsWith("mailto:")
                || url.startsWith("#")
                || url.startsWith("data:")) {
            return url;
        }
        if (base == null || base.isEmpty()) return url;
        String u = url.startsWith("./") ? url.substring(2) : url;
        return base + u;
    }
}

// 86线报 — 页面解析与链接提取（对齐线报酷拉取）

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

String xbDecodeHtmlEntities(String s) {
    if (s == null) return "";
    s = s.replace("&amp;", "&");
    s = s.replace("&lt;", "<");
    s = s.replace("&gt;", ">");
    s = s.replace("&quot;", "\"");
    s = s.replace("&apos;", "'");
    s = s.replace("&#x0A;", "\n");
    s = s.replace("&#x0a;", "\n");
    s = s.replace("&#x0D;", "");
    s = s.replace("&#x0d;", "");
    s = s.replace("&#x20;", " ");
    s = s.replace("&#10;", "\n");
    s = s.replace("&#13;", "");
    s = s.replace("&nbsp;", " ");
    return s;
}

int xbFindOpenTag(String lower, String open, int from) {
    int p = from;
    int openLen = open.length();
    while (true) {
        p = xbIndexOfFrom(lower, open, p);
        if (p < from) return -1;
        int next = p + openLen;
        if (next >= lower.length()) return p;
        char c = lower.charAt(next);
        if (c == '>' || c == '/' || c == ' ' || c == '\t' || c == '\n' || c == '\r') return p;
        p = next;
    }
}

String xbReplaceOpenTags(String html, String tag, String replacement) {
    if (html == null || html.isEmpty()) return html == null ? "" : html;
    String lower = html.toLowerCase();
    String open = "<" + tag.toLowerCase();
    StringBuilder out = new StringBuilder();
    int i = 0;
    while (i < html.length()) {
        int p = xbFindOpenTag(lower, open, i);
        if (p < 0) {
            out.append(html.substring(i));
            break;
        }
        int gt = html.indexOf(">", p);
        if (gt < 0) {
            out.append(html.substring(i));
            break;
        }
        out.append(html.substring(i, p));
        out.append(replacement);
        i = gt + 1;
    }
    return out.toString();
}

String xbRemoveElements(String html, String tag, String replacement) {
    if (html == null || html.isEmpty()) return html == null ? "" : html;
    String lower = html.toLowerCase();
    String open = "<" + tag.toLowerCase();
    String close = "</" + tag.toLowerCase();
    StringBuilder out = new StringBuilder();
    int i = 0;
    while (i < html.length()) {
        int p = xbFindOpenTag(lower, open, i);
        if (p < 0) {
            out.append(html.substring(i));
            break;
        }
        int gt = html.indexOf(">", p);
        if (gt < 0) {
            out.append(html.substring(i));
            break;
        }
        out.append(html.substring(i, p));
        String openTag = html.substring(p, gt + 1);
        if (openTag.endsWith("/>")) {
            out.append(replacement);
            i = gt + 1;
            continue;
        }
        int cpos = xbIndexOfFrom(lower, close, gt + 1);
        if (cpos < gt) {
            out.append(replacement);
            i = gt + 1;
            continue;
        }
        int cgt = html.indexOf(">", cpos);
        if (cgt < 0) {
            out.append(replacement);
            i = gt + 1;
            continue;
        }
        out.append(replacement);
        i = cgt + 1;
    }
    return out.toString();
}

String xbStripRemainingTags(String html) {
    if (html == null) return "";
    StringBuilder out = new StringBuilder();
    int i = 0;
    int n = html.length();
    while (i < n) {
        int lt = xbIndexOfFrom(html, "<", i);
        if (lt < i) {
            out.append(html.substring(i));
            break;
        }
        out.append(html.substring(i, lt));
        int gt = html.indexOf(">", lt + 1);
        if (gt < 0) break;
        i = gt + 1;
    }
    return out.toString();
}

String xbStripTags(String html) {
    if (html == null) return "";
    String s = html;
    s = xbRemoveElements(s, "script", " ");
    s = xbRemoveElements(s, "style", " ");
    s = xbReplaceOpenTags(s, "br", "\n");
    s = xbReplaceOpenTags(s, "p", "");
    s = xbReplaceOpenTags(s, "/p", "\n");
    s = xbReplaceOpenTags(s, "/div", "\n");
    s = xbReplaceOpenTags(s, "img", " ");
    s = xbStripRemainingTags(s);
    s = xbDecodeHtmlEntities(s);
    s = s.replaceAll("[ \\t\\f\\v]+", " ");
    s = s.replaceAll(" *\\n[ \\n]*", "\n");
    return s.trim();
}

String xbJoinNonEmptyLines(String text) {
    if (text == null) return "";
    String s = text.replace("\r\n", "\n").replace("\r", "\n");
    StringBuilder sb = new StringBuilder();
    int start = 0;
    int n = s.length();
    while (start <= n) {
        int nl = start < n ? xbIndexOfFrom(s, "\n", start) : -1;
        if (nl >= 0 && nl < start) break;
        int end = nl < 0 ? n : nl;
        String line = s.substring(start, end).replaceAll("[ \\t\\f\\v]+", " ").trim();
        if (line.length() > 0) {
            if (sb.length() > 0) sb.append("\n");
            sb.append(line);
        }
        if (nl < 0) break;
        start = nl + 1;
    }
    return sb.toString();
}

String xbStripUrlsFromText(String text) {
    if (text == null) return "";
    String s = text;
    s = s.replaceAll("(?i)https?(?:://|//)[^\\s<>\"']+", " ");
    s = s.replaceAll("(?i)mp://[A-Za-z0-9._-]+", " ");
    s = s.replaceAll("#小程序[：:](?:[/]{2})?[^/\\s<>\"']+/[A-Za-z0-9]+", " ");
    return xbJoinNonEmptyLines(s);
}

String xbRemoveExtractedLinksFromText(String text, List links) {
    if (text == null) return "";
    String s = text;
    if (links != null) {
        for (int i = 0; i < links.size(); i++) {
            String link = (String) links.get(i);
            if (link == null || link.length() == 0) continue;
            int idx = 0;
            while (true) {
                int p = xbIndexOfFrom(s, link, idx);
                if (p < idx) break;
                s = s.substring(0, p) + " " + s.substring(p + link.length());
                idx = p + 1;
            }
        }
    }
    return xbStripUrlsFromText(s);
}

String xbHrefFromOpenTag(String openTag) {
    if (openTag == null) return "";
    String lower = openTag.toLowerCase();
    int p = lower.indexOf("href");
    if (p < 0) return "";
    int eq = openTag.indexOf("=", p);
    if (eq < 0) return "";
    int i = eq + 1;
    while (i < openTag.length()) {
        char c = openTag.charAt(i);
        if (c == ' ' || c == '\t' || c == '\n' || c == '\r') {
            i++;
            continue;
        }
        break;
    }
    if (i >= openTag.length()) return "";
    char q = openTag.charAt(i);
    if (q == '"' || q == '\'') {
        int end = xbIndexOfFrom(openTag, String.valueOf(q), i + 1);
        if (end < 0) return "";
        return xbTrimLinkTrailingPunct(xbDecodeHtmlEntities(openTag.substring(i + 1, end).trim()));
    }
    int end = i;
    while (end < openTag.length()) {
        char c = openTag.charAt(end);
        if (c == ' ' || c == '>' || c == '/') break;
        end++;
    }
    return xbTrimLinkTrailingPunct(xbDecodeHtmlEntities(openTag.substring(i, end).trim()));
}

String xbAnchorInnerText(String html, int innerStart, int closeStart) {
    if (html == null || innerStart < 0 || closeStart < innerStart || closeStart > html.length()) return "";
    String inner = html.substring(innerStart, closeStart);
    inner = xbStripTags(inner);
    inner = xbDecodeHtmlEntities(inner);
    inner = inner.replace('\n', ' ').replace('\r', ' ').trim();
    return inner;
}

String xbAnchorReplacement(String href, String inner) {
    String t = inner == null ? "" : inner.trim();
    if (t.length() > 0) return t;
    String h = href == null ? "" : href.trim();
    if (h.length() > 0 && !xbShouldSkipExtractedLink(h)) return h;
    return "";
}

/** / 网页链接 / → /网页链接/ */
String xbCompactWebLinkMarks(String text) {
    if (text == null || text.isEmpty()) return "";
    String label = "网页链接";
    StringBuilder out = new StringBuilder();
    int i = 0;
    int n = text.length();
    while (i < n) {
        int slash = xbIndexOfFrom(text, "/", i);
        if (slash < i) {
            out.append(text.substring(i));
            break;
        }
        out.append(text.substring(i, slash));
        int j = slash + 1;
        while (j < n && (text.charAt(j) == ' ' || text.charAt(j) == '\t')) j++;
        if (j + label.length() <= n && text.substring(j, j + label.length()).equals(label)) {
            int k = j + label.length();
            while (k < n && (text.charAt(k) == ' ' || text.charAt(k) == '\t')) k++;
            if (k < n && text.charAt(k) == '/') {
                out.append("/").append(label).append("/");
                i = k + 1;
                continue;
            }
        }
        out.append('/');
        i = slash + 1;
    }
    return out.toString();
}

String xbReplaceAnchorsWithHref(String html) {
    if (html == null || html.isEmpty()) return html == null ? "" : html;
    String lower = html.toLowerCase();
    String open = "<a";
    String close = "</a";
    StringBuilder out = new StringBuilder();
    int i = 0;
    while (i < html.length()) {
        int p = xbFindOpenTag(lower, open, i);
        if (p < 0) {
            out.append(html.substring(i));
            break;
        }
        int gt = html.indexOf(">", p);
        if (gt < 0) {
            out.append(html.substring(i));
            break;
        }
        out.append(html.substring(i, p));
        String openTag = html.substring(p, gt + 1);
        String href = xbHrefFromOpenTag(openTag);
        if (openTag.endsWith("/>")) {
            out.append(xbAnchorReplacement(href, ""));
            i = gt + 1;
            continue;
        }
        int cpos = xbIndexOfFrom(lower, close, gt + 1);
        if (cpos < gt) {
            out.append(xbAnchorReplacement(href, ""));
            i = gt + 1;
            continue;
        }
        int cgt = html.indexOf(">", cpos);
        if (cgt < 0) {
            out.append(xbAnchorReplacement(href, ""));
            i = gt + 1;
            continue;
        }
        String inner = xbAnchorInnerText(html, gt + 1, cpos);
        out.append(xbAnchorReplacement(href, inner));
        i = cgt + 1;
    }
    return out.toString();
}

String xbHtmlPlainLines(String html) {
    if (html == null || html.isEmpty()) return "";
    String s = html;
    s = xbRemoveElements(s, "script", " ");
    s = xbRemoveElements(s, "style", " ");
    s = xbReplaceOpenTags(s, "br", "\n");
    s = xbReplaceOpenTags(s, "p", "");
    s = xbReplaceOpenTags(s, "/p", "\n");
    s = xbReplaceOpenTags(s, "/div", "\n");
    s = xbReplaceOpenTags(s, "img", "");
    s = xbStripRemainingTags(s);
    s = xbDecodeHtmlEntities(s);
    return xbJoinNonEmptyLines(s);
}

/** 正文摘要：按 br 换行，去掉 a 标签与提取出的链接 */
String xbHtmlToSummary(String html, List links) {
    if (html == null || html.isEmpty()) return "";
    String s = xbHtmlPlainLines(xbRemoveElements(html, "a", "\n"));
    s = xbRemoveExtractedLinksFromText(s, links);
    xbLog("extract", 339, "summaryLen=" + s.length()
            + " preview=" + xbBodyPreview(s.replace("\n", "\\n"), 160));
    return s;
}

/** 正文摘要：保留 a 的 href，供短文内嵌链接 */
String xbHtmlToSummaryKeepLinks(String html) {
    if (html == null || html.isEmpty()) return "";
    String s = xbHtmlPlainLines(xbReplaceAnchorsWithHref(html));
    s = xbCompactWebLinkMarks(s);
    xbLog("extract", 349, "inlineLen=" + s.length()
            + " preview=" + xbBodyPreview(s.replace("\n", "\\n"), 160));
    return s;
}

String xbNormalizeContentForExtract(String content) {
    if (content == null) return "";
    String s = content;
    StringBuilder hrefAppend = new StringBuilder();
    java.util.regex.Matcher hrefM = java.util.regex.Pattern.compile(
            "href\\s*=\\s*[\"']([^\"']+)[\"']", java.util.regex.Pattern.CASE_INSENSITIVE
    ).matcher(s);
    while (hrefM.find()) {
        hrefAppend.append("\n").append(xbDecodeHtmlEntities(hrefM.group(1)));
    }
    s = xbStripTags(s);
    s = s + hrefAppend.toString();
    s = s.replaceAll("[ \\t\\f\\v]+", " ");
    s = s.replaceAll("\\n+", "\n");
    return s.trim();
}

String xbTrimLinkTrailingPunct(String url) {
    if (url == null || url.isEmpty()) return url;
    while (url.length() > 0) {
        char c = url.charAt(url.length() - 1);
        if (c == '.' || c == ',' || c == ';' || c == '，' || c == '。' || c == '；'
                || c == ')' || c == ']' || c == '>' || c == '"' || c == '\'') {
            url = url.substring(0, url.length() - 1);
        } else if (c > 127) {
            url = url.substring(0, url.length() - 1);
        } else {
            break;
        }
    }
    return url;
}

String xbNormalizeMpLink(String s) {
    if (s == null) return "";
    java.util.regex.Matcher m = java.util.regex.Pattern.compile(
            "(?i)^(mp://[A-Za-z0-9._-]+)"
    ).matcher(s.trim());
    if (!m.find()) return s;
    String idOnly = m.group(1);
    if (!idOnly.equals(s)) {
        xbLog("extract", 395, "mpTrim raw=" + xbBodyPreview(s, 80) + " -> " + idOnly);
    }
    return idOnly;
}

String xbNormalizeExtractedLink(String link) {
    if (link == null) return "";
    String s = link.trim();
    s = xbDecodeHtmlEntities(s);
    if (s.endsWith("amp") && s.length() >= 4 && s.charAt(s.length() - 4) == '&') {
        s = s.substring(0, s.length() - 3);
    }
    if (s.startsWith("#小程序")) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile(
                "#小程序[：:](?:[/]{2})?[^/\\s<>\"']+/[A-Za-z0-9]+"
        ).matcher(s);
        if (m.find()) return m.group();
        return s;
    }
    if (s.length() >= 5 && s.toLowerCase().startsWith("mp://")) {
        return xbNormalizeMpLink(s);
    }
    String lower = s.toLowerCase();
    if (lower.startsWith("http://") || lower.startsWith("https://")) return s;
    java.util.regex.Matcher m = java.util.regex.Pattern.compile(
            "^(?i)https?//(.+)$"
    ).matcher(s);
    if (m.matches()) return "https://" + m.group(1).trim();
    return s;
}

void xbAddUniqueLink(List out, Set seen, String link) {
    if (link == null) return;
    String raw = link;
    link = xbNormalizeExtractedLink(link);
    link = xbTrimLinkTrailingPunct(link.trim());
    if (link.isEmpty()) return;
    if (seen.contains(link)) {
        xbLog("extract", 433, "dedup skip=" + xbBodyPreview(raw, 80) + " keep=" + link);
        return;
    }
    seen.add(link);
    out.add(link);
}

boolean xbIsLinkSubsumedByExisting(String link, Set seen) {
    if (link == null || seen == null || seen.isEmpty()) return false;
    for (Object existing : seen) {
        String e = (String) existing;
        if (e != null && e.contains(link)) return true;
    }
    return false;
}

List xbExtractLinksFromContent(String content) {
    List out = new ArrayList();
    Set seen = new LinkedHashSet();
    String text = xbNormalizeContentForExtract(content);
    if (text.isEmpty()) return out;

    java.util.regex.Matcher mpWx = java.util.regex.Pattern.compile(
            "#小程序[：:](?:[/]{2})?[^/\\s<>\"']+/[A-Za-z0-9]+"
    ).matcher(text);
    while (mpWx.find()) {
        xbAddUniqueLink(out, seen, mpWx.group());
    }

    java.util.regex.Matcher httpM = java.util.regex.Pattern.compile(
            "https?(?:://|//)[^\\s<>\"']+", java.util.regex.Pattern.CASE_INSENSITIVE
    ).matcher(text);
    while (httpM.find()) {
        xbAddUniqueLink(out, seen, httpM.group());
    }

    java.util.regex.Matcher mpM = java.util.regex.Pattern.compile(
            "mp://[A-Za-z0-9._-]+", java.util.regex.Pattern.CASE_INSENSITIVE
    ).matcher(text);
    while (mpM.find()) {
        xbAddUniqueLink(out, seen, mpM.group());
    }

    java.util.regex.Matcher domainM = java.util.regex.Pattern.compile(
            "(?<![.\\w:/])([a-z0-9][-a-z0-9]*(?:\\.[-a-z0-9]+)+\\.[a-z]{2,}(?:/[^\\s<>\"']*)?)",
            java.util.regex.Pattern.CASE_INSENSITIVE
    ).matcher(text);
    while (domainM.find()) {
        int start = domainM.start(1);
        if (start > 0 && text.charAt(start - 1) == '@') continue;
        String domainLink = domainM.group(1);
        if (xbIsLinkSubsumedByExisting(domainLink, seen)) continue;
        xbAddUniqueLink(out, seen, domainLink);
    }
    return out;
}

boolean xbIsImageLink(String link) {
    if (link == null) return true;
    String u = link.toLowerCase();
    int q = u.indexOf('?');
    String path = q >= 0 ? u.substring(0, q) : u;
    return path.endsWith(".jpg") || path.endsWith(".jpeg") || path.endsWith(".png")
            || path.endsWith(".gif") || path.endsWith(".webp") || path.endsWith(".bmp")
            || path.endsWith(".svg") || path.endsWith(".ico");
}

boolean xbShouldSkipExtractedLink(String link) {
    if (link == null || link.isEmpty()) return true;
    String lower = link.toLowerCase().trim();
    if (lower.startsWith("/")) return true;
    if (lower.startsWith("javascript:")) return true;
    if (lower.startsWith("data:")) return true;
    if (lower.equals("#") || (lower.startsWith("#") && !lower.startsWith("#小程序"))) return true;
    if (lower.indexOf("jiujiuxb.com") >= 0) return true;
    if (lower.indexOf("360buyimg.com") >= 0) return true;
    if (lower.indexOf("kanongyun.com") >= 0) return true;
    if (xbIsImageLink(lower)) return true;
    return false;
}

/** detail-body 的 a href：丢掉 js/#/图片，保留 kl.php 等站内跳转 */
boolean xbShouldSkipAnchorHref(String link) {
    if (link == null || link.isEmpty()) return true;
    String lower = link.toLowerCase().trim();
    if (lower.startsWith("/")) return true;
    if (lower.startsWith("javascript:")) return true;
    if (lower.startsWith("data:")) return true;
    if (lower.equals("#") || (lower.startsWith("#") && !lower.startsWith("#小程序"))) return true;
    if (lower.indexOf("360buyimg.com") >= 0) return true;
    if (lower.indexOf("kanongyun.com") >= 0) return true;
    if (xbIsImageLink(lower)) return true;
    if (!lower.startsWith("http://") && !lower.startsWith("https://") && !lower.startsWith("mp://")
            && !lower.startsWith("#小程序")) {
        return true;
    }
    return false;
}

boolean xbHrefEqualsInner(String href, String inner) {
    String h = xbTrimLinkTrailingPunct(href == null ? "" : href.trim());
    String t = xbTrimLinkTrailingPunct(inner == null ? "" : inner.trim());
    if (h.isEmpty() || t.isEmpty()) return false;
    return h.equalsIgnoreCase(t);
}

void xbAddLinkIfNew(List out, Set seen, String href) {
    if (href == null || href.isEmpty()) return;
    if (seen.contains(href)) return;
    seen.add(href);
    out.add(href);
}

Map xbCollectAnchorGroups(String html) {
    HashMap out = new HashMap();
    List diff = new ArrayList();
    List same = new ArrayList();
    out.put("diff", diff);
    out.put("same", same);
    if (html == null || html.isEmpty()) return out;
    Set seenDiff = new LinkedHashSet();
    Set seenSame = new LinkedHashSet();
    String lower = html.toLowerCase();
    String open = "<a";
    String close = "</a";
    int i = 0;
    while (i < html.length()) {
        int p = xbFindOpenTag(lower, open, i);
        if (p < 0) break;
        int gt = html.indexOf(">", p);
        if (gt < 0) break;
        String openTag = html.substring(p, gt + 1);
        String href = xbHrefFromOpenTag(openTag);
        href = xbNormalizeExtractedLink(href);
        href = xbTrimLinkTrailingPunct(href == null ? "" : href.trim());
        String inner = "";
        int nextI = gt + 1;
        if (!openTag.endsWith("/>")) {
            int cpos = xbIndexOfFrom(lower, close, gt + 1);
            if (cpos >= gt) {
                int cgt = html.indexOf(">", cpos);
                inner = xbAnchorInnerText(html, gt + 1, cpos);
                if (cgt >= 0) nextI = cgt + 1;
            }
        }
        if (nextI <= i) break;
        i = nextI;
        if (href.isEmpty() || xbShouldSkipAnchorHref(href)) continue;
        if (xbHrefEqualsInner(href, inner)) xbAddLinkIfNew(same, seenSame, href);
        else xbAddLinkIfNew(diff, seenDiff, href);
    }
    xbLog("extract", 584, "anchor diff=" + diff.size() + " same=" + same.size());
    return out;
}

List xbCollapsePrefixLinks(List links) {
    List out = new ArrayList();
    if (links == null) return out;
    for (int i = 0; i < links.size(); i++) {
        String a = (String) links.get(i);
        if (a == null) continue;
        boolean subsumed = false;
        for (int j = 0; j < links.size(); j++) {
            if (i == j) continue;
            String b = (String) links.get(j);
            if (b == null) continue;
            if (b.length() > a.length() && b.startsWith(a)) {
                subsumed = true;
                break;
            }
        }
        if (!subsumed) out.add(a);
    }
    return out;
}

List xbFilterExtractedLinks(List links) {
    List filtered = new ArrayList();
    if (links == null) return filtered;
    Set seen = new LinkedHashSet();
    for (int i = 0; i < links.size(); i++) {
        String link = (String) links.get(i);
        if (xbShouldSkipExtractedLink(link)) continue;
        if (seen.contains(link)) continue;
        seen.add(link);
        filtered.add(link);
    }
    return xbCollapsePrefixLinks(filtered);
}

String xbExtractDivInnerByClass(String html, String cls) {
    if (html == null || html.isEmpty() || cls == null || cls.isEmpty()) return "";
    java.util.regex.Matcher open = java.util.regex.Pattern.compile(
            "<div\\b[^>]*class=[\"']" + java.util.regex.Pattern.quote(cls) + "[\"'][^>]*>",
            java.util.regex.Pattern.CASE_INSENSITIVE
    ).matcher(html);
    if (!open.find()) return "";
    int innerStart = open.end();
    int depth = 1;
    int i = innerStart;
    int n = html.length();
    while (i < n && depth > 0) {
        int nextOpen = xbJavaIndexOf(html, "<div", i);
        int nextClose = xbJavaIndexOf(html, "</div", i);
        if (nextClose < 0) break;
        if (nextOpen >= 0 && nextOpen < nextClose) {
            depth++;
            i = nextOpen + 4;
        } else {
            depth--;
            if (depth == 0) return html.substring(innerStart, nextClose);
            i = nextClose + 5;
        }
    }
    return html.substring(innerStart);
}

String xbPlainInner(String html, int start, int end) {
    if (html == null || start < 0 || end < start || end > html.length()) return "";
    StringBuilder sb = new StringBuilder();
    int i = start;
    while (i < end) {
        int lt = xbIndexOfFrom(html, "<", i);
        if (lt < i || lt >= end) {
            sb.append(html.substring(i, end));
            break;
        }
        if (lt > i) sb.append(html.substring(i, lt));
        int gt = xbIndexOfFrom(html, ">", lt + 1);
        if (gt < 0 || gt >= end) break;
        i = gt + 1;
    }
    String s = xbDecodeHtmlEntities(sb.toString());
    s = s.replace('\n', ' ').replace('\r', ' ');
    return s.replaceAll("[ \\t\\f\\v]+", " ").trim();
}

/** 正文和链接一次扫完。不要 toLowerCase 整段，也不要按标签反复复制。 */
Map xbWalkDetail(String html) {
    HashMap out = new HashMap();
    List diff = new ArrayList();
    List same = new ArrayList();
    out.put("diff", diff);
    out.put("same", same);
    out.put("content", "");
    if (html == null || html.isEmpty()) return out;
    Set seenDiff = new LinkedHashSet();
    Set seenSame = new LinkedHashSet();
    StringBuilder text = new StringBuilder();
    int i = 0;
    int n = html.length();
    while (i < n) {
        int lt = xbIndexOfFrom(html, "<", i);
        if (lt < i) {
            text.append(html.substring(i));
            break;
        }
        if (lt > i) text.append(html.substring(i, lt));
        int gt = xbIndexOfFrom(html, ">", lt + 1);
        if (gt < 0) break;
        boolean close = lt + 1 < n && html.charAt(lt + 1) == '/';
        int nameAt = close ? lt + 2 : lt + 1;
        if (nameAt < n && (html.charAt(nameAt) == '!' || html.charAt(nameAt) == '?')) {
            i = gt + 1;
            continue;
        }
        int nameEnd = nameAt;
        while (nameEnd < gt) {
            char nc = html.charAt(nameEnd);
            if (nc == '/' || nc == ' ' || nc == '\t' || nc == '\n' || nc == '\r') break;
            nameEnd++;
        }
        String name = html.substring(nameAt, nameEnd);
        boolean selfClose = gt > lt && html.charAt(gt - 1) == '/';
        if (name.equalsIgnoreCase("script") || name.equalsIgnoreCase("style")) {
            if (!close && !selfClose) {
                String endTag = name.equalsIgnoreCase("script") ? "</script" : "</style";
                int cpos = xbJavaIndexOf(html, endTag, gt + 1);
                if (cpos < 0) break;
                int cgt = xbIndexOfFrom(html, ">", cpos + 1);
                i = cgt < 0 ? n : cgt + 1;
            } else {
                i = gt + 1;
            }
            continue;
        }
        if (name.equalsIgnoreCase("br")) {
            text.append('\n');
            i = gt + 1;
            continue;
        }
        if (close && (name.equalsIgnoreCase("p") || name.equalsIgnoreCase("div"))) {
            text.append('\n');
            i = gt + 1;
            continue;
        }
        if (!close && name.equalsIgnoreCase("a") && !selfClose) {
            String openTag = html.substring(lt, gt + 1);
            String href = xbHrefFromOpenTag(openTag);
            href = xbNormalizeExtractedLink(href);
            href = xbTrimLinkTrailingPunct(href == null ? "" : href.trim());
            int closeA = xbJavaIndexOf(html, "</a", gt + 1);
            String inner = "";
            int next = gt + 1;
            if (closeA >= gt) {
                inner = xbPlainInner(html, gt + 1, closeA);
                int cgt = xbIndexOfFrom(html, ">", closeA + 1);
                next = cgt < 0 ? n : cgt + 1;
            }
            text.append(xbAnchorReplacement(href, inner));
            if (next <= lt) break;
            i = next;
            if (!href.isEmpty() && !xbShouldSkipAnchorHref(href)) {
                if (xbHrefEqualsInner(href, inner)) xbAddLinkIfNew(same, seenSame, href);
                else xbAddLinkIfNew(diff, seenDiff, href);
            }
            continue;
        }
        i = gt + 1;
    }
    String content = xbCompactWebLinkMarks(xbJoinNonEmptyLines(xbDecodeHtmlEntities(text.toString())));
    out.put("content", content == null ? "" : content);
    xbLog("extract", 755, "walk len=" + n
            + " contentLen=" + (content == null ? 0 : content.length())
            + " diff=" + diff.size()
            + " same=" + same.size());
    return out;
}

String xbExtractH1(String html) {
    if (html == null || html.isEmpty()) return "";
    java.util.regex.Matcher m = java.util.regex.Pattern.compile(
            "<h1[^>]*>(.*?)</h1>",
            java.util.regex.Pattern.DOTALL | java.util.regex.Pattern.CASE_INSENSITIVE
    ).matcher(html);
    if (!m.find()) return "";
    return xbStripTags(m.group(1)).replace('\n', ' ').trim();
}

String xbFormatLinkList(List links) {
    if (links == null || links.isEmpty()) return "";
    StringBuilder sb = new StringBuilder();
    for (int i = 0; i < links.size(); i++) {
        if (i > 0) sb.append("\n");
        sb.append(i + 1).append("、").append(links.get(i));
    }
    return sb.toString();
}

/** 从文章 HTML 提取 title / content / links */
Map xbParseArticleHtml(String html) {
    HashMap out = new HashMap();
    out.put("title", "");
    out.put("content", "");
    out.put("links", new ArrayList());
    if (html == null || html.isEmpty()) return out;

    String title = xbExtractH1(html);
    String bodyHtml = xbExtractDivInnerByClass(html, "detail-body");
    if (bodyHtml == null) bodyHtml = "";
    Map walked = xbWalkDetail(bodyHtml);
    bodyHtml = null;
    String content = walked == null ? "" : (String) walked.get("content");
    int contentLen = content == null ? 0 : content.length();
    List diff = walked == null ? null : (List) walked.get("diff");
    List same = walked == null ? null : (List) walked.get("same");
    if (diff == null) diff = new ArrayList();
    if (same == null) same = new ArrayList();
    List sendLinks = new ArrayList();
    Set seen = new LinkedHashSet();
    int i;
    for (i = 0; i < diff.size(); i++) xbAddLinkIfNew(sendLinks, seen, (String) diff.get(i));
    if (contentLen > 500) {
        for (i = 0; i < same.size(); i++) xbAddLinkIfNew(sendLinks, seen, (String) same.get(i));
    }

    out.put("title", title != null ? title : "");
    out.put("content", content != null ? content : "");
    out.put("links", sendLinks);
    xbLog("extract", 812, "titleLen=" + (title == null ? 0 : title.length())
            + " bodyHtmlLen=" + bodyHtml.length()
            + " contentLen=" + (content == null ? 0 : content.length())
            + " rawLen=" + contentLen
            + " over500=" + (contentLen > 500)
            + " diff=" + diff.size()
            + " same=" + same.size()
            + " linkCount=" + sendLinks.size()
            + " title=" + xbBodyPreview(title, 40)
            + " summary=" + xbBodyPreview(content == null ? "" : content.replace("\n", "\\n"), 120));
    return out;
}

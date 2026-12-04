import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;

int XB_MAX_LEN = 500;
int XB_TITLE_MAX = 11;
String XB_INDENT = "  ";
long XB_SEND_INTERVAL_MS = 800L;

void xbLog(String action, int line, String detail) {
    if (!xbGetLogEnabled()) return;
    StringBuilder sb = new StringBuilder();
    sb.append("[86线报]");
    if (action != null && !action.isEmpty()) {
        sb.append("[").append(action).append("]");
    }
    sb.append(" t=").append(System.currentTimeMillis());
    sb.append(" line=").append(line);
    if (detail != null && !detail.isEmpty()) {
        sb.append(" ").append(detail);
    }
    log(sb.toString());
}

loadJava("http.java");
loadJava("extract.java");

// -------------------- 配置 --------------------

String xbTrim(String s) {
    return s == null ? "" : s.trim();
}

String xbEcho(String s, int max) {
    String t = xbTrim(s);
    if (t.isEmpty()) return "(未设置)";
    if (t.length() <= max) return t;
    return t.substring(0, max) + "...";
}

// 配置每次 getString/getBoolean 都会抢文件锁重读 config.prop。缓存后，每条微信消息只在第一次读盘。
boolean xbCfgReady = false;
boolean xbCfgEnabled = false;
boolean xbCfgLog = false;
String xbCfgTalker = "";
String xbCfgSender = "";
String xbCfgTarget = "";
String xbCfgMatch = "";
String xbCfgBlock = "";
java.util.regex.Pattern xbPatMatch = null;
java.util.regex.Pattern xbPatBlock = null;
String xbPatMatchSrc = "";
String xbPatBlockSrc = "";
boolean xbPatMatchBad = false;
boolean xbPatBlockBad = false;

void xbReloadCfg() {
    xbCfgEnabled = getBoolean("enabled", false);
    xbCfgLog = getBoolean("log_enabled", false);
    xbCfgTalker = xbTrim(getString("source_talker", ""));
    xbCfgSender = xbTrim(getString("source_sender", ""));
    xbCfgTarget = xbTrim(getString("target", ""));
    xbCfgMatch = xbTrim(getString("match_kw", ""));
    xbCfgBlock = xbTrim(getString("block_kw", ""));
    xbCfgReady = true;
}

boolean xbGetEnabled() {
    if (!xbCfgReady) xbReloadCfg();
    return xbCfgEnabled;
}

void xbSetEnabled(boolean v) {
    putBoolean("enabled", v);
    xbCfgReady = false;
}

boolean xbGetLogEnabled() {
    if (!xbCfgReady) xbReloadCfg();
    return xbCfgLog;
}

void xbSetLogEnabled(boolean v) {
    putBoolean("log_enabled", v);
    xbCfgReady = false;
}

String xbGetSourceTalker() {
    if (!xbCfgReady) xbReloadCfg();
    return xbCfgTalker;
}

void xbSetSourceTalker(String v) {
    putString("source_talker", xbTrim(v));
    xbCfgReady = false;
}

String xbGetSourceSender() {
    if (!xbCfgReady) xbReloadCfg();
    return xbCfgSender;
}

void xbSetSourceSender(String v) {
    putString("source_sender", xbTrim(v));
    xbCfgReady = false;
}

String xbGetTarget() {
    if (!xbCfgReady) xbReloadCfg();
    return xbCfgTarget;
}

void xbSetTarget(String v) {
    putString("target", xbTrim(v));
    xbCfgReady = false;
}

String xbGetMatchKeywords() {
    if (!xbCfgReady) xbReloadCfg();
    return xbCfgMatch;
}

void xbSetMatchKeywords(String v) {
    putString("match_kw", xbTrim(v));
    xbCfgReady = false;
}

String xbGetBlockKeywords() {
    if (!xbCfgReady) xbReloadCfg();
    return xbCfgBlock;
}

void xbSetBlockKeywords(String v) {
    putString("block_kw", xbTrim(v));
    xbCfgReady = false;
}

boolean xbMatchesKeywords(String content) {
    String kw = xbGetMatchKeywords();
    if (kw == null || kw.isEmpty()) return true;
    if (!kw.equals(xbPatMatchSrc)) {
        xbPatMatchSrc = kw;
        xbPatMatch = null;
        xbPatMatchBad = false;
        try {
            xbPatMatch = java.util.regex.Pattern.compile(kw);
        } catch (Exception e) {
            xbPatMatchBad = true;
            xbLog("filter", 166, "match regex error kw=" + xbEcho(kw, 40) + " err=" + e);
            return true;
        }
    }
    if (xbPatMatchBad || xbPatMatch == null) return true;
    try {
        return xbPatMatch.matcher(content == null ? "" : content).find();
    } catch (Exception e) {
        xbLog("filter", 174, "match regex error kw=" + xbEcho(kw, 40) + " err=" + e);
        return true;
    }
}

boolean xbIsBlocked(String content) {
    String kw = xbGetBlockKeywords();
    if (kw == null || kw.isEmpty()) return false;
    if (!kw.equals(xbPatBlockSrc)) {
        xbPatBlockSrc = kw;
        xbPatBlock = null;
        xbPatBlockBad = false;
        try {
            xbPatBlock = java.util.regex.Pattern.compile(kw);
        } catch (Exception e) {
            xbPatBlockBad = true;
            xbLog("filter", 190, "block regex error kw=" + xbEcho(kw, 40) + " err=" + e);
            return false;
        }
    }
    if (xbPatBlockBad || xbPatBlock == null) return false;
    try {
        return xbPatBlock.matcher(content == null ? "" : content).find();
    } catch (Exception e) {
        xbLog("filter", 198, "block regex error kw=" + xbEcho(kw, 40) + " err=" + e);
        return false;
    }
}

boolean xbShouldForward(String content) {
    return xbMatchesKeywords(content) && !xbIsBlocked(content);
}

String xbFilterText(String fallbackTitle, Map article) {
    StringBuilder sb = new StringBuilder();
    if (fallbackTitle != null) sb.append(fallbackTitle).append("\n");
    if (article != null) {
        String title = (String) article.get("title");
        String content = (String) article.get("content");
        List links = (List) article.get("links");
        if (title != null) sb.append(title).append("\n");
        if (content != null) sb.append(content).append("\n");
        if (links != null) {
            for (int i = 0; i < links.size(); i++) {
                sb.append(links.get(i)).append("\n");
            }
        }
    }
    return sb.toString();
}

boolean xbMatchSource(String talker, String sender) {
    String st = xbGetSourceTalker();
    String ss = xbGetSourceSender();
    if (st.isEmpty() && ss.isEmpty()) return false;
    if (!st.isEmpty() && !st.equals(xbTrim(talker))) return false;
    if (!ss.isEmpty() && !ss.equals(xbTrim(sender))) return false;
    return true;
}

boolean xbIsJiujiuUrl(String url) {
    if (url == null) return false;
    String u = url.toLowerCase();
    return u.indexOf("z.jiujiuxb.com") >= 0 || u.indexOf("v.jiujiuxb.com") >= 0;
}

String xbStripGroupPrefix(String content, boolean isGroup) {
    if (!isGroup || content == null) return content == null ? "" : content;
    int idx = content.indexOf(":\n");
    if (idx > 0 && idx < 80) {
        String head = content.substring(0, idx);
        if (head.indexOf(' ') < 0 && head.indexOf('\n') < 0) {
            return content.substring(idx + 2);
        }
    }
    return content;
}

// -------------------- 解析 / 抓取 / 组装 --------------------

// BeanShell 对 String.indexOf(char, from) 会落到单参数重载，from 被丢掉。
// 不能用 substring 再 indexOf：每找一次都复制后半段，整页 HTML 会堆出大量垃圾，内存紧的时候微信就卡。
int xbIndexOfFrom(String s, String token, int from) {
    if (s == null || token == null) return -1;
    int tlen = token.length();
    if (tlen == 0) return -1;
    int n = s.length();
    if (from < 0) from = 0;
    int last = n - tlen;
    if (from > last) return -1;
    if (tlen == 1) {
        char want = token.charAt(0);
        for (int i = from; i < n; i++) {
            if (s.charAt(i) == want) return i;
        }
        return -1;
    }
    char first = token.charAt(0);
    for (int i = from; i <= last; i++) {
        if (s.charAt(i) != first) continue;
        int j = 1;
        while (j < tlen && s.charAt(i + j) == token.charAt(j)) j++;
        if (j == tlen) return i;
    }
    return -1;
}

// 多字符的 indexOf(token, from) 必须走 Java 方法。BeanShell 会把带 from 的 indexOf 配错重载。
java.lang.reflect.Method xbStrIndexOf = null;
boolean xbStrIndexOfFailed = false;

int xbJavaIndexOf(String s, String token, int from) {
    if (s == null || token == null || token.length() == 0) return -1;
    int n = s.length();
    if (from < 0) from = 0;
    if (from > n) return -1;
    try {
        if (xbStrIndexOf == null) {
            Class[] types = new Class[2];
            types[0] = String.class;
            types[1] = Integer.TYPE;
            xbStrIndexOf = String.class.getMethod("indexOf", types);
        }
        Object found = xbStrIndexOf.invoke(s, new Object[] { token, Integer.valueOf(from) });
        return ((Integer) found).intValue();
    } catch (Throwable e) {
        if (!xbStrIndexOfFailed) {
            xbStrIndexOfFailed = true;
            xbLog("extract", 302, "indexOf reflect err=" + e);
        }
        return -1;
    }
}

int xbFindBlockStart(String s, int from) {
    if (s == null || from < 0) return -1;
    int n = s.length();
    int p = from;
    while (p < n) {
        int lb = xbIndexOfFrom(s, "[", p);
        if (lb < p) return -1;
        int rb = xbIndexOfFrom(s, "]", lb + 1);
        if (rb < lb) return -1;
        if (rb > lb + 1 && rb + 2 < n && s.charAt(rb + 1) == '-' && s.charAt(rb + 2) == '-') {
            boolean digits = true;
            for (int k = lb + 1; k < rb; k++) {
                char c = s.charAt(k);
                if (c < '0' || c > '9') {
                    digits = false;
                    break;
                }
            }
            if (digits) return lb;
        }
        int nextP = lb + 1;
        if (nextP <= p) return -1;
        p = nextP;
    }
    return -1;
}

String xbExtractLUrl(String chunk) {
    if (chunk == null || chunk.isEmpty()) return "";
    String lower = chunk.toLowerCase();
    int from = 0;
    while (from < chunk.length()) {
        int p = xbIndexOfFrom(lower, "l:", from);
        if (p < from) return "";
        boolean lineStart = (p == 0);
        if (!lineStart) {
            char prev = chunk.charAt(p - 1);
            if (prev == '\n' || prev == '\r') lineStart = true;
        }
        if (!lineStart) {
            from = p + 2;
            continue;
        }
        int i = p + 2;
        while (i < chunk.length()) {
            char c = chunk.charAt(i);
            if (c == ' ' || c == '\t') i++;
            else break;
        }
        if (i >= chunk.length()) return "";
        String rest = chunk.substring(i);
        String restLower = rest.toLowerCase();
        if (!restLower.startsWith("http://") && !restLower.startsWith("https://")) {
            from = p + 2;
            continue;
        }
        int end = 0;
        while (end < rest.length()) {
            char c = rest.charAt(end);
            if (c == ' ' || c == '\t' || c == '\n' || c == '\r' || c == '<' || c == '>') break;
            end++;
        }
        return xbTrimLinkTrailingPunct(xbTrim(rest.substring(0, end)));
    }
    return "";
}

List xbParseBlocks(String content) {
    List blocks = new ArrayList();
    if (content == null || content.isEmpty()) return blocks;
    String s = content.replace("\r\n", "\n").replace("\r", "\n");
    int pos = 0;
    int incomplete = 0;
    int skippedUrl = 0;
    while (pos < s.length()) {
        int start = xbFindBlockStart(s, pos);
        if (start < pos) break;
        int next = xbFindBlockStart(s, start + 1);
        if (next >= 0 && next <= start) {
            xbLog("parse", 387, "stop no-progress start=" + start + " len=" + s.length());
            break;
        }
        int end = next < 0 ? s.length() : next;
        String chunk = s.substring(start, end);
        int rb = chunk.indexOf(']');
        String cat = "";
        if (rb > 1) cat = xbTrim(chunk.substring(1, rb));
        int dash = chunk.indexOf("--");
        String title = "";
        if (dash >= 0) {
            int tStart = dash + 2;
            int nl = xbIndexOfFrom(chunk, "\n", tStart);
            if (nl < 0) title = xbTrim(chunk.substring(tStart));
            else title = xbTrim(chunk.substring(tStart, nl));
        }
        String url = xbExtractLUrl(chunk);
        if (!title.isEmpty() && !url.isEmpty()) {
            if (!xbIsJiujiuUrl(url)) {
                skippedUrl++;
            } else {
                HashMap item = new HashMap();
                item.put("title", title);
                item.put("url", url);
                item.put("cat", cat);
                blocks.add(item);
            }
        } else {
            incomplete++;
        }
        if (next < 0) break;
        pos = next;
    }
    xbLog("parse", 420, "blocks=" + blocks.size()
            + " incomplete=" + incomplete
            + " skippedUrl=" + skippedUrl
            + " len=" + s.length());
    return blocks;
}

String xbClipTitle(String title) {
    String t = xbTrim(title);
    if (t.isEmpty()) return "";
    if (t.length() <= XB_TITLE_MAX) return t;
    return t.substring(0, XB_TITLE_MAX) + "...";
}

String xbHttpFinalUrl(String[] res, String fallback) {
    if (res != null && res.length > 2 && res[2] != null && !res[2].trim().isEmpty()) {
        return res[2].trim();
    }
    return fallback == null ? "" : fallback;
}

String xbCanonicalUrl(String html, String fallback) {
    if (html != null && html.length() > 0) {
        try {
            java.util.regex.Matcher m = java.util.regex.Pattern.compile(
                "<link[^>]+rel=[\"']canonical[\"'][^>]+href=[\"']([^\"']+)[\"']",
                java.util.regex.Pattern.CASE_INSENSITIVE
            ).matcher(html);
            if (!m.find()) {
                m = java.util.regex.Pattern.compile(
                    "href=[\"']([^\"']+)[\"'][^>]+rel=[\"']canonical[\"']",
                    java.util.regex.Pattern.CASE_INSENSITIVE
                ).matcher(html);
            }
            if (m.find()) {
                String href = m.group(1).trim();
                if (href.startsWith("http://") || href.startsWith("https://")) return href;
            }
        } catch (Throwable ignored) {}
    }
    return fallback == null ? "" : fallback;
}

Map xbArticleFromBody(String url, String fallbackTitle, String body) {
    HashMap item = new HashMap();
    String title = fallbackTitle == null ? "" : fallbackTitle;
    String content = "";
    List links = new ArrayList();
    String source = url == null ? "" : url;
    item.put("title", title);
    item.put("content", content);
    item.put("links", links);
    item.put("source", source);
    if (body == null || body.trim().isEmpty()) {
        xbLog("fetch", 474, "fail url=" + url + " bodyEmpty=true");
        return item;
    }
    source = xbCanonicalUrl(body, url);
    item.put("source", source);
    try {
        Map parsed = xbParseArticleHtml(body);
        body = null;
        String pageTitle = xbTrim((String) parsed.get("title"));
        String pageContent = xbTrim((String) parsed.get("content"));
        List pageLinks = (List) parsed.get("links");
        if (!pageTitle.isEmpty()) title = pageTitle;
        if (pageContent != null) content = pageContent;
        if (pageLinks != null) links = pageLinks;
        item.put("title", title);
        item.put("content", content);
        item.put("links", links);
        xbLog("fetch", 491, "ok url=" + url + " final=" + source
                + " title=" + xbBodyPreview(title, 40)
                + " contentLen=" + content.length()
                + " linkCount=" + links.size());
    } catch (Throwable e) {
        xbLog("fetch", 496, "err url=" + url + " " + e);
    }
    return item;
}

Map xbFetchArticle(String url, String fallbackTitle) {
    HashMap item = new HashMap();
    String title = fallbackTitle == null ? "" : fallbackTitle;
    String content = "";
    List links = new ArrayList();
    item.put("title", title);
    item.put("content", content);
    item.put("links", links);
    item.put("source", url);
    if (url == null || url.isEmpty()) return item;
    try {
        String[] res = xbHttpGetSyncDefault(url);
        int code = Integer.parseInt(res[0]);
        String body = res[1];
        String finalUrl = xbHttpFinalUrl(res, url);
        item.put("source", finalUrl);
        if (code != 200 || body == null || body.trim().isEmpty()) {
            xbLog("fetch", 518, "fail url=" + url + " final=" + finalUrl + " http=" + code
                    + " bodyEmpty=" + (body == null || body.trim().isEmpty())
                    + " preview=" + xbBodyPreview(body, 80));
            return item;
        }
        Map parsed = xbParseArticleHtml(body);
        body = null;
        String pageTitle = xbTrim((String) parsed.get("title"));
        String pageContent = xbTrim((String) parsed.get("content"));
        List pageLinks = (List) parsed.get("links");
        if (!pageTitle.isEmpty()) title = pageTitle;
        if (pageContent != null) content = pageContent;
        if (pageLinks != null) links = pageLinks;
        item.put("title", title);
        item.put("content", content);
        item.put("links", links);
        xbLog("fetch", 534, "ok url=" + url + " final=" + finalUrl
                + " title=" + xbBodyPreview(title, 40)
                + " contentLen=" + content.length()
                + " linkCount=" + links.size());
    } catch (Throwable e) {
        xbLog("fetch", 539, "err url=" + url + " " + e);
    }
    return item;
}

String xbIndentLines(String text) {
    if (text == null) return "";
    String s = text.replace("\r\n", "\n").replace("\r", "\n");
    if (s.length() == 0) return "";
    StringBuilder sb = new StringBuilder();
    int start = 0;
    int n = s.length();
    while (start <= n) {
        int nl = start < n ? xbIndexOfFrom(s, "\n", start) : -1;
        int end = nl < 0 ? n : nl;
        String line = s.substring(start, end);
        if (line.length() > 0) {
            if (sb.length() > 0) sb.append("\n");
            sb.append(XB_INDENT).append(line);
        }
        if (nl < 0) break;
        start = nl + 1;
    }
    return sb.toString();
}

String xbAssembleItemBody(String titleLine, String contentIndented, String linkBlock, boolean includeContent) {
    StringBuilder sb = new StringBuilder();
    if (titleLine != null && !titleLine.isEmpty()) {
        sb.append("标题：").append(titleLine).append("\n");
    }
    if (includeContent && contentIndented != null && !contentIndented.isEmpty()) {
        sb.append("内容：\n").append(contentIndented).append("\n");
    }
    if (linkBlock != null && !linkBlock.isEmpty()) {
        sb.append("提取链接：\n").append(linkBlock).append("\n");
    }
    return sb.toString();
}

String xbJoinBodyAndSource(String body, String sourceLine) {
    String sep = (body == null || body.isEmpty()) ? "" : "\n";
    return (body == null ? "" : body) + sep + sourceLine;
}

String xbBuildItemText(String title, String content, List links, String source) {
    String titleLine = xbClipTitle(title);
    String c = xbIndentLines(content == null ? "" : content.trim());
    String src = source == null ? "" : source.trim();
    String linkBlock = xbIndentLines(xbFormatLinkList(links));
    String sourceLine = "来源：" + src;

    if (c.isEmpty()) {
        String noContent = xbJoinBodyAndSource(xbAssembleItemBody(titleLine, c, linkBlock, false), sourceLine);
        xbLog("build", 593, "noContent len=" + noContent.length()
                + " title=" + xbBodyPreview(titleLine, 30)
                + " source=" + src);
        return noContent;
    }

    String full = xbJoinBodyAndSource(xbAssembleItemBody(titleLine, c, linkBlock, true), sourceLine);
    if (full.length() <= XB_MAX_LEN) {
        xbLog("build", 601, "fit len=" + full.length()
                + " title=" + xbBodyPreview(titleLine, 30)
                + " source=" + src);
        return full;
    }

    int withoutSummary = full.length() - c.length();
    int budget = XB_MAX_LEN - withoutSummary;
    if (budget <= 3) {
        String omitted = xbJoinBodyAndSource(xbAssembleItemBody(titleLine, c, linkBlock, false), sourceLine);
        xbLog("build", 611, "omitSummary without=" + withoutSummary + " outLen=" + omitted.length()
                + " title=" + xbBodyPreview(titleLine, 30));
        return omitted;
    }
    int cut = budget - 3;
    if (cut > c.length()) cut = c.length();
    if (cut < 1) {
        String omitted = xbJoinBodyAndSource(xbAssembleItemBody(titleLine, c, linkBlock, false), sourceLine);
        xbLog("build", 619, "cutInvalid omit outLen=" + omitted.length());
        return omitted;
    }
    String truncated = c.substring(0, cut) + "...";
    String out = xbJoinBodyAndSource(xbAssembleItemBody(titleLine, truncated, linkBlock, true), sourceLine);
    xbLog("build", 624, "truncate summaryFrom=" + c.length() + " to=" + truncated.length()
            + " outLen=" + out.length() + " title=" + xbBodyPreview(titleLine, 30));
    return out;
}

List xbPackBatches(List itemTexts) {
    List batches = new ArrayList();
    if (itemTexts == null || itemTexts.isEmpty()) return batches;
    String current = "";
    for (int i = 0; i < itemTexts.size(); i++) {
        String text = (String) itemTexts.get(i);
        if (text == null || text.isEmpty()) continue;
        if (current.isEmpty()) {
            current = text;
            continue;
        }
        int merged = current.length() + 2 + text.length();
        if (merged <= XB_MAX_LEN) {
            current = current + "\n\n" + text;
        } else {
            batches.add(current);
            current = text;
        }
    }
    if (!current.isEmpty()) batches.add(current);
    xbLog("pack", 649, "items=" + itemTexts.size() + " batches=" + batches.size());
    return batches;
}

boolean xbSendBatches(String target, List batches) {
    if (target == null || target.isEmpty()) {
        xbLog("send", 655, "target empty skip");
        return false;
    }
    if (batches == null || batches.isEmpty()) return true;
    boolean allOk = true;
    for (int i = 0; i < batches.size(); i++) {
        String text = (String) batches.get(i);
        if (text == null || text.isEmpty()) continue;
        try {
            sendText(target, text);
            xbLog("send", 665, "ok i=" + (i + 1) + "/" + batches.size()
                    + " target=" + target + " len=" + text.length()
                    + " preview=" + xbBodyPreview(text, 60));
        } catch (Throwable e) {
            allOk = false;
            xbLog("send", 670, "fail i=" + (i + 1) + "/" + batches.size()
                    + " target=" + target + " err=" + e);
        }
        if (i < batches.size() - 1) {
            try {
                Thread.sleep(XB_SEND_INTERVAL_MS);
            } catch (Throwable ignored) {}
        }
    }
    return allOk;
}

boolean xbProcessMessage(String talker, String sender, String content, long msgId, boolean isGroup) {
    String text = xbStripGroupPrefix(content, isGroup);
    if (text == null) text = "";
    text = text.replace("\r\n", "\n").replace("\r", "\n");
    List blocks = xbParseBlocks(text);
    xbLog("process", 687, "msgId=" + msgId + " talker=" + talker + " sender=" + sender
            + " isGroup=" + isGroup + " blocks=" + blocks.size()
            + " contentLen=" + (text == null ? 0 : text.length()));
    if (blocks.isEmpty()) return true;

    String target = xbGetTarget();
    if (target.isEmpty()) {
        xbLog("process", 694, "target empty keep pending msgId=" + msgId);
        return false;
    }

    List itemTexts = new ArrayList();
    for (int i = 0; i < blocks.size(); i++) {
        Map block = (Map) blocks.get(i);
        String url = (String) block.get("url");
        String fallbackTitle = (String) block.get("title");
        xbLog("process", 703, "fetch i=" + (i + 1) + "/" + blocks.size() + " url=" + url);
        Map article = xbFetchArticle(url, fallbackTitle);
        String filterText = xbFilterText(fallbackTitle, article);
        if (!xbShouldForward(filterText)) {
            xbLog("filter", 707, "skip i=" + (i + 1) + "/" + blocks.size()
                    + " url=" + url
                    + " matchKw=" + xbEcho(xbGetMatchKeywords(), 30)
                    + " blockKw=" + xbEcho(xbGetBlockKeywords(), 30)
                    + " title=" + xbBodyPreview(fallbackTitle, 40)
                    + " preview=" + xbBodyPreview(filterText, 80));
            continue;
        }
        String built = xbBuildItemText(
                (String) article.get("title"),
                (String) article.get("content"),
                (List) article.get("links"),
                (String) article.get("source")
        );
        if (built != null && !built.isEmpty()) itemTexts.add(built);
    }
    xbLog("filter", 723, "kept=" + itemTexts.size() + " total=" + blocks.size()
            + " matchKw=" + xbEcho(xbGetMatchKeywords(), 30)
            + " blockKw=" + xbEcho(xbGetBlockKeywords(), 30));
    if (itemTexts.isEmpty()) {
        xbLog("filter", 727, "all skipped msgId=" + msgId);
        return true;
    }
    List batches = xbPackBatches(itemTexts);
    return xbSendBatches(target, batches);
}

loadJava("queue.java");

// -------------------- 设置 --------------------

void xbAddLabel(LinearLayout parent, Context ctx, String text) {
    TextView tv = new TextView(ctx);
    tv.setText(text);
    tv.setTextColor(Color.parseColor("#555555"));
    tv.setTextSize(13);
    tv.setPadding(10, 0, 0, 10);
    parent.addView(tv);
}

EditText xbCreateInput(Context ctx, String hint, String value, LinearLayout.LayoutParams params) {
    EditText et = new EditText(ctx);
    et.setHint(hint);
    if (value != null) et.setText(value);
    et.setInputType(InputType.TYPE_CLASS_TEXT);
    et.setSingleLine(true);
    et.setTextSize(14);
    et.setPadding(40, 35, 40, 35);
    et.setTextColor(Color.BLACK);
    et.setHintTextColor(Color.parseColor("#B0B0B0"));
    GradientDrawable bg = new GradientDrawable();
    bg.setColor(Color.WHITE);
    bg.setCornerRadius(20);
    bg.setStroke(2, Color.parseColor("#E5E5E5"));
    et.setBackgroundDrawable(bg);
    et.setLayoutParams(params);
    return et;
}

void xbMakeMultiLine(EditText et) {
    et.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
    et.setSingleLine(false);
    et.setMinLines(3);
    et.setMaxLines(6);
    et.setHorizontallyScrolling(false);
}

LinearLayout xbCreateCard(Context ctx) {
    LinearLayout card = new LinearLayout(ctx);
    card.setOrientation(LinearLayout.VERTICAL);
    card.setPadding(40, 40, 40, 40);
    GradientDrawable bg = new GradientDrawable();
    bg.setColor(Color.WHITE);
    bg.setCornerRadius(25);
    card.setBackgroundDrawable(bg);
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
    lp.setMargins(0, 0, 0, 30);
    card.setLayoutParams(lp);
    return card;
}

Button xbCreateButton(Context ctx, String text, String bgColor, String textColor) {
    Button btn = new Button(ctx);
    btn.setText(text);
    btn.setTextColor(Color.parseColor(textColor));
    btn.setTextSize(14);
    btn.setAllCaps(false);
    GradientDrawable bg = new GradientDrawable();
    bg.setColor(Color.parseColor(bgColor));
    bg.setCornerRadius(20);
    btn.setBackgroundDrawable(bg);
    return btn;
}

void xbShowSettings(final Context context) {
    new Handler(Looper.getMainLooper()).post(new Runnable() {
        public void run() {
            try {
                ScrollView scroll = new ScrollView(context);
                GradientDrawable rootBg = new GradientDrawable();
                rootBg.setColor(Color.parseColor("#F2F2F2"));
                rootBg.setCornerRadius(30);
                scroll.setBackgroundDrawable(rootBg);

                LinearLayout layout = new LinearLayout(context);
                layout.setOrientation(LinearLayout.VERTICAL);
                layout.setPadding(60, 40, 60, 40);
                scroll.addView(layout);

                TextView tip = new TextView(context);
                tip.setText("来源会话和发件人至少填一项。关键词、屏蔽词是正则，用 | 分隔。关键词留空则全部转发。待处理 " + xbPendingCount() + " 条。");
                tip.setTextColor(Color.parseColor("#777777"));
                tip.setTextSize(13);
                tip.setPadding(10, 0, 0, 20);
                layout.addView(tip);

                LinearLayout card = xbCreateCard(context);
                LinearLayout.LayoutParams inputParams = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                inputParams.setMargins(0, 0, 0, 25);
                LinearLayout.LayoutParams btnLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                btnLp.setMargins(0, 10, 0, 15);

                final Switch swEnabled = new Switch(context);
                swEnabled.setText("开启转发 ");
                swEnabled.setTextColor(Color.parseColor("#555555"));
                swEnabled.setTextSize(14);
                swEnabled.setChecked(xbGetEnabled());
                card.addView(swEnabled);

                xbAddLabel(card, context, "来源会话（wxid / 群ID / 公众号，空=不限）");
                final EditText inputTalker = xbCreateInput(context, "wxid / xxx@chatroom，空=不限", xbGetSourceTalker(), inputParams);
                card.addView(inputTalker);

                xbAddLabel(card, context, "发件人（空=该会话内不限发件人）");
                final EditText inputSender = xbCreateInput(context, "发件人 ID，空=不限", xbGetSourceSender(), inputParams);
                card.addView(inputSender);

                xbAddLabel(card, context, "目标会话");
                final EditText inputTarget = xbCreateInput(context, "wxid / xxx@chatroom", xbGetTarget(), inputParams);
                card.addView(inputTarget);

                xbAddLabel(card, context, "转发关键词（正则，用 | 分隔，留空=全部转发）");
                final EditText inputMatch = xbCreateInput(context, "京东|淘宝|拼多多", xbGetMatchKeywords(), inputParams);
                xbMakeMultiLine(inputMatch);
                card.addView(inputMatch);

                xbAddLabel(card, context, "屏蔽词（正则，用 | 分隔，匹配则不转发）");
                final EditText inputBlock = xbCreateInput(context, "广告|测试", xbGetBlockKeywords(), inputParams);
                xbMakeMultiLine(inputBlock);
                card.addView(inputBlock);

                final Switch swLog = new Switch(context);
                swLog.setText("开启日志 ");
                swLog.setTextColor(Color.parseColor("#555555"));
                swLog.setTextSize(14);
                swLog.setChecked(xbGetLogEnabled());
                card.addView(swLog);

                Button btnScan = xbCreateButton(context, "回扫最近消息", "#576B95", "#FFFFFF");
                btnScan.setLayoutParams(btnLp);
                card.addView(btnScan);

                Button btnSave = xbCreateButton(context, "保存", "#07C160", "#FFFFFF");
                btnSave.setLayoutParams(btnLp);
                card.addView(btnSave);
                layout.addView(card);

                AlertDialog.Builder builder = new AlertDialog.Builder(context);
                TextView titleView = new TextView(context);
                titleView.setText("86线报");
                titleView.setPadding(60, 50, 60, 10);
                titleView.setTextSize(17);
                titleView.setTextColor(Color.parseColor("#333333"));
                titleView.setTypeface(Typeface.DEFAULT_BOLD);
                builder.setCustomTitle(titleView);
                builder.setView(scroll);
                builder.setNegativeButton("关闭", null);
                final AlertDialog dialog = builder.show();
                dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
                dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setTextColor(Color.parseColor("#576B95"));

                btnScan.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) {
                        toast("正在回扫最近消息");
                        xbLog("settings", 894, "manual scan");
                        xbKickScanAndDrain();
                    }
                });
                btnSave.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) {
                        boolean enabled = swEnabled.isChecked();
                        xbSetEnabled(enabled);
                        xbSetSourceTalker(inputTalker.getText().toString());
                        xbSetSourceSender(inputSender.getText().toString());
                        xbSetTarget(inputTarget.getText().toString());
                        xbSetMatchKeywords(inputMatch.getText().toString());
                        xbSetBlockKeywords(inputBlock.getText().toString());
                        xbSetLogEnabled(swLog.isChecked());
                        xbLog("settings", 908, "saved enabled=" + enabled
                                + " log=" + swLog.isChecked()
                                + " matchLen=" + xbGetMatchKeywords().length()
                                + " blockLen=" + xbGetBlockKeywords().length()
                                + " target=" + xbEcho(xbGetTarget(), 24));
                        toast("已保存");
                        if (enabled) xbKickScanAndDrain();
                        dialog.dismiss();
                    }
                });
            } catch (Throwable e) {
                toast("打开设置失败");
                xbLog("settings", 920, "err=" + e);
            }
        }
    });
}


// -------------------- 生命周期 / 消息 --------------------

void onLoad() {
    xbEnsureQueueDirs();
    xbLog("onLoad", 931, "插件已加载 enabled=" + xbGetEnabled()
            + " logEnabled=" + xbGetLogEnabled()
            + " sourceTalker=" + xbEcho(xbGetSourceTalker(), 24)
            + " sourceSender=" + xbEcho(xbGetSourceSender(), 24)
            + " target=" + xbEcho(xbGetTarget(), 24)
            + " matchKw=" + xbEcho(xbGetMatchKeywords(), 24)
            + " blockKw=" + xbEcho(xbGetBlockKeywords(), 24)
            + " pending=" + xbPendingCount());
    if (xbGetEnabled()) xbKickScanAndDrain();
}

void onUnload() {
    xbEpoch++;
    xbBusy = false;
    xbLog("onUnload", 945, "插件已卸载");
}

void openSettings() {
    try {
        Object act = getTopActivity();
        if (act == null) {
            toast("没有可用页面，稍后再打开设置");
            xbLog("openSettings", 953, "getTopActivity 为空");
            return;
        }
        xbShowSettings((Context) act);
    } catch (Throwable e) {
        toast("打开设置失败");
        xbLog("openSettings", 959, "err=" + e);
    }
}

boolean onClickSendBtn(String text) {
    try {
        if (text == null) return false;
        String t = text.trim();
        if ("#86线报".equals(t) || "#线报转发".equals(t)) {
            xbLog("onClickSendBtn", 968, "打开设置");
            openSettings();
            return true;
        }
    } catch (Throwable e) {
        xbLog("onClickSendBtn", 973, "error: " + e);
    }
    return false;
}

void onHandleMsg(Object msg) {
    try {
        if (!xbGetEnabled()) return;
        if (msg == null) return;
        if (msg.isSend()) return;
        if (!msg.isText()) return;

        String talker = msg.getTalker();
        String sender = msg.getSendTalker();
        if (sender == null || sender.isEmpty()) {
            try { sender = msg.getSender(); } catch (Throwable ignored) {}
        }
        if (!xbMatchSource(talker, sender)) return;

        String content = msg.getContent();
        if (content == null || content.isEmpty()) return;
        if (!xbLooksLikeXianbao(content)) return;

        long msgId = 0L;
        try { msgId = msg.getMsgId(); } catch (Throwable ignored) {}
        long createTime = 0L;
        try { createTime = msg.getCreateTime(); } catch (Throwable ignored) {}
        boolean isGroup = false;
        try { isGroup = msg.isGroupChat(); } catch (Throwable ignored) {}

        xbLog("onHandleMsg", 1003, "match msgId=" + msgId + " talker=" + talker
                + " sender=" + (sender == null ? "" : sender) + " isGroup=" + isGroup
                + " contentLen=" + content.length());
        boolean added = xbEnqueuePending(msgId, talker, sender == null ? "" : sender,
                createTime, isGroup, content);
        if (!added && xbPendingExists(msgId)) {
            xbLog("onHandleMsg", 1009, "already pending msgId=" + msgId);
        }
        xbKickDrain();
    } catch (Throwable e) {
        xbLog("onHandleMsg", 1013, "error: " + e);
    }
}

// ==================== 赚客吧线报（Hchat） ====================
// 存储：putString/getString、putBoolean/getBoolean、putInt/getInt
// 入口：openSettings 打开配置；发送 #赚客吧线报 / #线报配置 / #线报状态 亦可

loadJava("api/http.java");

import java.io.*;
import java.util.*;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;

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

/** 文章链接前缀（线报酷已跳转至 xianbao.fun，旧域名仍会 302） */
String IXBK_BASE = "https://new.xianbao.fun";
String KP = "ixbk_";
int MIN_INTERVAL_SEC = 10;
int DEFAULT_INTERVAL_SEC = 20;
int SEEN_IDS_MAX = 5000;
int DEFAULT_MAX_AGE_SEC = 7200;
int MIN_MAX_AGE_SEC = 60;
int HTTP_CONNECT_MS = 10000;
int HTTP_READ_MS = 15000;

/** 线报源：key=编号，value=名称；URL = IXBK_BASE + /plus/json/push_{key}.json */
Map FEED_NAMES = new LinkedHashMap();
FEED_NAMES.put("16", "赚客吧");
FEED_NAMES.put("18", "新赚吧");
FEED_NAMES.put("3", "小刀");
FEED_NAMES.put("11", "小嘀咕");
FEED_NAMES.put("20", "葫芦侠");

String ixbkFeedUrl(String feedKey) {
    return IXBK_BASE + "/plus/json/push_" + feedKey + ".json";
}

long IXBK_SEND_INTERVAL_MS = 1000L;
int IXBK_PENDING_MAX = 500;
int IXBK_BATCH_MAX_ITEMS = 4;

long ixbkEpoch = 0;
boolean ixbkSendBusy = false;
long ixbkPollEpoch = 0;
String ixbkPollTarget = "";
List ixbkPollEligible = null;
Set ixbkPollDedup = null;
int ixbkPollFetched = 0;
int ixbkPollPass = 0;
int ixbkPollSkipSeen = 0;
int ixbkPollSkipAge = 0;
int ixbkPollSkipFilter = 0;
Object[] ixbkPollKeys = null;
int ixbkPollKeyIndex = 0;
int ixbkCrawlIndex = 0;

Object ixbkSeenLock = new Object();
Set ixbkSeenIds = new LinkedHashSet();
boolean ixbkSeenLoaded = false;
boolean ixbkPollRunning = false;

Object ixbkPendingLock = new Object();
List ixbkPendingQueue = new LinkedList();
Set ixbkPendingKeys = new HashSet();

String k(String key) {
    return KP + key;
}

// ==================== 路径与日志 ====================

String ixbkLogDir() {
    File d = new File(pluginDir, "log");
    d.mkdirs();
    return d.getAbsolutePath();
}

File ixbkSeenFile() {
    return new File(ixbkLogDir(), "seen_ids.txt");
}

boolean isIxbkLogEnabled() {
    return getBoolean(k("log_enabled"), true);
}

void saveIxbkLogEnabled(boolean enabled) {
    putBoolean(k("log_enabled"), enabled);
}

void ixbkLog(String tag, int line, String msg) {
    if (!isIxbkLogEnabled()) return;
    log("[赚客吧线报][" + tag + "] t=" + System.currentTimeMillis() + " line=" + line + " " + msg);
}

// ==================== 配置 ====================

boolean isIxbkEnabled() {
    return getBoolean(k("enabled"), false);
}

void saveIxbkEnabled(boolean enabled) {
    putBoolean(k("enabled"), enabled);
}

int getIxbkIntervalSec() {
    int v = getInt(k("interval_sec"), DEFAULT_INTERVAL_SEC);
    if (v < MIN_INTERVAL_SEC) v = MIN_INTERVAL_SEC;
    return v;
}

void saveIxbkIntervalSec(int sec) {
    if (sec < MIN_INTERVAL_SEC) sec = MIN_INTERVAL_SEC;
    putInt(k("interval_sec"), sec);
}

String getIxbkSendTarget() {
    String t = getString(k("send_target"), "");
    return t != null ? t.trim() : "";
}

void saveIxbkSendTarget(String target) {
    putString(k("send_target"), target != null ? target.trim() : "");
}

String getIxbkWhitelist() {
    String s = getString(k("whitelist"), "");
    return s != null ? s.trim() : "";
}

void saveIxbkWhitelist(String kw) {
    putString(k("whitelist"), kw != null ? kw.trim() : "");
}

String getIxbkBlacklist() {
    String s = getString(k("blacklist"), "");
    return s != null ? s.trim() : "";
}

void saveIxbkBlacklist(String kw) {
    putString(k("blacklist"), kw != null ? kw.trim() : "");
}

int getIxbkMaxAgeSec() {
    int v = getInt(k("max_age_sec"), DEFAULT_MAX_AGE_SEC);
    if (v < MIN_MAX_AGE_SEC) v = MIN_MAX_AGE_SEC;
    return v;
}

void saveIxbkMaxAgeSec(int sec) {
    if (sec < MIN_MAX_AGE_SEC) sec = MIN_MAX_AGE_SEC;
    putInt(k("max_age_sec"), sec);
}

int getIxbkMaxAgeMin() {
    int sec = getIxbkMaxAgeSec();
    int min = sec / 60;
    if (min < 1) min = 1;
    return min;
}

// ==================== 已发送 ID ====================

String ixbkSeenKey(String feedKey, long id) {
    return feedKey + ":" + String.valueOf(id);
}

void ixbkEnsureSeenLoaded() {
    if (ixbkSeenLoaded) return;
    synchronized (ixbkSeenLock) {
        if (ixbkSeenLoaded) return;
        ixbkSeenIds.clear();
        File f = ixbkSeenFile();
        if (!f.exists()) {
            ixbkSeenLoaded = true;
            return;
        }
        BufferedReader br = null;
        try {
            br = new BufferedReader(new FileReader(f));
            String line;
            while ((line = br.readLine()) != null) {
                String t = line.trim();
                if (!t.isEmpty()) ixbkSeenIds.add(t);
            }
        } catch (Throwable e) {
            ixbkLog("seenLoad", 199, "读取失败 err=" + e);
        } finally {
            if (br != null) try { br.close(); } catch (Throwable ignored) {}
        }
        ixbkSeenLoaded = true;
        ixbkLog("seenLoad", 204, "已加载 count=" + ixbkSeenIds.size());
    }
}

boolean ixbkIsSeen(String feedKey, long id) {
    ixbkEnsureSeenLoaded();
    return ixbkSeenIds.contains(ixbkSeenKey(feedKey, id));
}

void ixbkMarkSeen(String feedKey, long id) {
    String key = ixbkSeenKey(feedKey, id);
    synchronized (ixbkSeenLock) {
        ixbkEnsureSeenLoaded();
        if (ixbkSeenIds.contains(key)) return;
        ixbkSeenIds.add(key);
        while (ixbkSeenIds.size() > SEEN_IDS_MAX) {
            Iterator it = ixbkSeenIds.iterator();
            if (it.hasNext()) {
                it.next();
                it.remove();
            } else {
                break;
            }
        }
        FileWriter fw = null;
        try {
            fw = new FileWriter(ixbkSeenFile(), true);
            fw.write(key);
            fw.write("\n");
            fw.flush();
        } catch (Throwable e) {
            ixbkLog("seenAppend", 235, "写入失败 key=" + key + " err=" + e);
        } finally {
            if (fw != null) try { fw.close(); } catch (Throwable ignored) {}
        }
    }
}

void ixbkClearSeen() {
    synchronized (ixbkSeenLock) {
        ixbkSeenIds.clear();
        ixbkSeenLoaded = true;
        File f = ixbkSeenFile();
        if (f.exists()) {
            try {
                if (!f.delete()) {
                    FileWriter fw = new FileWriter(f, false);
                    fw.write("");
                    fw.close();
                }
            } catch (Throwable e) {
                ixbkLog("seenClear", 255, "清空失败 err=" + e);
            }
        }
    }
    ixbkLog("seenClear", 259, "已清空已记录ID");
}

// ==================== 发送队列（独立线程，最多 1 条/秒） ====================

boolean ixbkIsPending(String feedKey, long id) {
    synchronized (ixbkPendingLock) {
        return ixbkPendingKeys.contains(ixbkSeenKey(feedKey, id));
    }
}

int ixbkPendingSize() {
    synchronized (ixbkPendingLock) {
        return ixbkPendingQueue.size();
    }
}

void ixbkPendingKeysAddAll(List batchItems) {
    if (batchItems == null) return;
    for (int i = 0; i < batchItems.size(); i++) {
        Map it = (Map) batchItems.get(i);
        String dedupKey = (String) it.get("dedupKey");
        if (dedupKey != null) ixbkPendingKeys.add(dedupKey);
    }
}

void ixbkPendingKeysRemoveAll(List batchItems) {
    if (batchItems == null) return;
    for (int i = 0; i < batchItems.size(); i++) {
        Map it = (Map) batchItems.get(i);
        String dedupKey = (String) it.get("dedupKey");
        if (dedupKey != null) ixbkPendingKeys.remove(dedupKey);
    }
}

List ixbkFilterBatchForEnqueue(List batchItems) {
    List out = new ArrayList();
    if (batchItems == null) return out;
    for (int i = 0; i < batchItems.size(); i++) {
        Map it = (Map) batchItems.get(i);
        String feedKey = (String) it.get("feedKey");
        long id = ((Long) it.get("id")).longValue();
        if (ixbkIsSeen(feedKey, id)) continue;
        if (ixbkIsPending(feedKey, id)) continue;
        out.add(it);
    }
    return out;
}

void ixbkEnqueueBatch(String sendTarget, List batchItems, String combinedMsg) {
    if (sendTarget == null || sendTarget.isEmpty()) return;
    if (batchItems == null || batchItems.isEmpty()) return;
    List toSend = ixbkFilterBatchForEnqueue(batchItems);
    if (toSend.isEmpty()) return;
    String msg = ixbkBuildBatchMsg(toSend);
    if (msg == null || msg.isEmpty()) return;
    synchronized (ixbkPendingLock) {
        if (ixbkPendingQueue.size() >= IXBK_PENDING_MAX) {
            ixbkLog("enqueueBatch", 317, "队列已满 max=" + IXBK_PENDING_MAX + " 丢弃 batchSize=" + toSend.size());
            return;
        }
        Map pending = new HashMap();
        pending.put("sendTarget", sendTarget);
        pending.put("msg", msg);
        pending.put("items", toSend);
        ixbkPendingQueue.add(pending);
        ixbkPendingKeysAddAll(toSend);
        ixbkLog("enqueueBatch", 326, "batchSize=" + toSend.size() + " queueBatches=" + ixbkPendingQueue.size());
    }
}

void ixbkSendWorkerTick() {
    Map pending = null;
    synchronized (ixbkPendingLock) {
        if (ixbkPendingQueue.isEmpty()) return;
        pending = (Map) ixbkPendingQueue.remove(0);
    }
    if (pending == null) return;

    String sendTarget = (String) pending.get("sendTarget");
    String msg = (String) pending.get("msg");
    List batchItems = (List) pending.get("items");
    if (batchItems == null || batchItems.isEmpty()) return;

    boolean allSeen = true;
    for (int i = 0; i < batchItems.size(); i++) {
        Map it = (Map) batchItems.get(i);
        String feedKey = (String) it.get("feedKey");
        long id = ((Long) it.get("id")).longValue();
        if (!ixbkIsSeen(feedKey, id)) {
            allSeen = false;
            break;
        }
    }
    if (allSeen) {
        ixbkPendingKeysRemoveAll(batchItems);
        ixbkLog("sendWorker", 355, "本批均已发送过，跳过 batchSize=" + batchItems.size());
        return;
    }

    try {
        ixbkLog("track", 360, "sendText 开始 target=" + sendTarget
            + " batchSize=" + batchItems.size()
            + " len=" + (msg == null ? 0 : msg.length())
            + " preview=" + ixbkBodyPreview(msg, 80));
        sendText(sendTarget, msg);
        for (int i = 0; i < batchItems.size(); i++) {
            Map it = (Map) batchItems.get(i);
            String feedKey = (String) it.get("feedKey");
            long id = ((Long) it.get("id")).longValue();
            ixbkMarkSeen(feedKey, id);
        }
        ixbkPendingKeysRemoveAll(batchItems);
        ixbkLog("track", 372, "sendText 成功 target=" + sendTarget
            + " batchSize=" + batchItems.size()
            + " remainBatches=" + ixbkPendingSize());
    } catch (Throwable e) {
        ixbkLog("track", 376, "sendText 失败 target=" + sendTarget
            + " batchSize=" + batchItems.size() + " err=" + e + " 重新入队");
        synchronized (ixbkPendingLock) {
            if (ixbkPendingQueue.size() < IXBK_PENDING_MAX) {
                ixbkPendingQueue.add(0, pending);
            }
        }
    }
}

void ixbkPumpSend() {
    if (ixbkSendBusy) return;
    if (ixbkPendingSize() <= 0) return;
    ixbkSendBusy = true;
    final long epoch = ixbkEpoch;
    delay(0, new Runnable() {
        public void run() {
            if (epoch != ixbkEpoch) {
                ixbkSendBusy = false;
                return;
            }
            ixbkSendOne(epoch);
        }
    });
}

void ixbkSendOne(final long epoch) {
    if (epoch != ixbkEpoch) {
        ixbkSendBusy = false;
        return;
    }
    ixbkSendWorkerTick();
    if (epoch != ixbkEpoch || ixbkPendingSize() <= 0) {
        ixbkSendBusy = false;
        return;
    }
    delay(IXBK_SEND_INTERVAL_MS, new Runnable() {
        public void run() {
            ixbkSendOne(epoch);
        }
    });
}

void ixbkStartSendWorker() {
    ixbkLog("sendWorker", 420, "已启动 intervalMs=" + IXBK_SEND_INTERVAL_MS);
    ixbkPumpSend();
}

void ixbkStopSendWorker() {
    ixbkSendBusy = false;
    ixbkLog("sendWorker", 426, "已停止 remain=" + ixbkPendingSize());
}

// ==================== 过滤 ====================

boolean ixbkPassesFilter(String title, String content) {
    return ixbkFilterSkipReason(title, content) == null;
}

/** 通过返回 null；否则返回 skip 原因（whitelistMiss / blacklist hit=xxx） */
String ixbkFilterSkipReason(String title, String content) {
    String text = (title != null ? title : "") + " " + (content != null ? content : "");
    String wl = getIxbkWhitelist();
    if (wl != null && !wl.isEmpty()) {
        try {
            java.util.regex.Matcher wm = java.util.regex.Pattern.compile(
                wl, java.util.regex.Pattern.CASE_INSENSITIVE
            ).matcher(text);
            if (!wm.find()) return "whitelistMiss";
        } catch (Throwable e) {
            ixbkLog("filter", 446, "白名单正则异常: " + e);
        }
    }
    String bl = getIxbkBlacklist();
    if (bl != null && !bl.isEmpty()) {
        try {
            java.util.regex.Matcher bm = java.util.regex.Pattern.compile(
                bl, java.util.regex.Pattern.CASE_INSENSITIVE
            ).matcher(text);
            if (bm.find()) {
                String hit = bm.group();
                if (hit == null) hit = "";
                return "blacklist hit=" + ixbkBodyPreview(hit, 20);
            }
        } catch (Throwable e) {
            ixbkLog("filter", 461, "黑名单正则异常: " + e);
        }
    }
    return null;
}

String ixbkFeedName(String feedKey) {
    if (feedKey == null) return "";
    Object n = FEED_NAMES.get(feedKey);
    return n == null ? feedKey : String.valueOf(n);
}

String ixbkBuildFullUrl(String path) {
    if (path == null || path.trim().isEmpty()) return "";
    String p = path.trim();
    if (p.startsWith("http://") || p.startsWith("https://")) return p;
    if (!p.startsWith("/")) p = "/" + p;
    return IXBK_BASE + p;
}

// ==================== 内容提取（小程序/链接） ====================

String ixbkDecodeHtmlEntities(String s) {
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
    return s;
}

String ixbkNormalizeContentForExtract(String content) {
    if (content == null) return "";
    String s = content;
    StringBuilder hrefAppend = new StringBuilder();
    java.util.regex.Matcher hrefM = java.util.regex.Pattern.compile(
        "href\\s*=\\s*[\"']([^\"']+)[\"']", java.util.regex.Pattern.CASE_INSENSITIVE
    ).matcher(s);
    while (hrefM.find()) {
        hrefAppend.append("\n").append(ixbkDecodeHtmlEntities(hrefM.group(1)));
    }
    s = s.replaceAll("(?i)<br\\s*/?>", "\n");
    s = s.replaceAll("(?i)</p>", "\n");
    s = s.replaceAll("(?i)<p>", "");
    s = s.replaceAll("<[^>]+>", " ");
    s = ixbkDecodeHtmlEntities(s);
    s = s + hrefAppend.toString();
    s = s.replaceAll("[ \\t\\f\\v]+", " ");
    s = s.replaceAll("\\n+", "\n");
    return s.trim();
}

String ixbkTrimLinkTrailingPunct(String url) {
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

/**
 * #小程序 路径：最后一个 / 后只取 ID；遇粘连的 mp:// 或 http(s):// 截断。
 * (?!://) 避免 greedy 把 mp 吃掉后把后面的 :// 当成“非字母结束符”。
 */
String IXBK_WXAPP_LINK_RE =
    "#小程序[：:](?:[/]{2})?[^/\\s<>\"']+/\\s*[A-Za-z0-9]+(?=(?i:mp://|https?://)|(?!://)[^A-Za-z0-9]|$)";

/** 去掉小程序最后一个 / 之后的空白 */
String ixbkStripWxAppIdSpaces(String s) {
    if (s == null || s.isEmpty()) return s;
    int lastSlash = s.lastIndexOf('/');
    if (lastSlash < 0) return s;
    String id = s.substring(lastSlash + 1).replaceAll("\\s+", "");
    return s.substring(0, lastSlash + 1) + id;
}

/** #小程序 只保留路径 ID 段，并与粘连的下一链接切开 */
String ixbkNormalizeWxAppLink(String s) {
    if (s == null) return "";
    java.util.regex.Matcher m = java.util.regex.Pattern.compile(IXBK_WXAPP_LINK_RE).matcher(s);
    if (!m.find()) return ixbkStripWxAppIdSpaces(s);
    String out = ixbkStripWxAppIdSpaces(m.group());
    if (!out.equals(s)) {
        ixbkLog("extract", 560, "line=wxappTrim raw=" + ixbkBodyPreview(s, 80) + " -> " + out);
    }
    return out;
}

/** mp:// 只保留短链 ID，去掉粘连的中文说明 */
String ixbkNormalizeMpLink(String s) {
    if (s == null) return "";
    java.util.regex.Matcher m = java.util.regex.Pattern.compile(
        "(?i)^(mp://[A-Za-z0-9._-]+)"
    ).matcher(s.trim());
    if (!m.find()) return s;
    String idOnly = m.group(1);
    if (!idOnly.equals(s)) {
        ixbkLog("extract", 574, "line=mpTrim raw=" + ixbkBodyPreview(s, 80) + " -> " + idOnly);
    }
    return idOnly;
}

/** 链接归一化：解码实体、裁掉末尾残缺 &amp、小程序只保留路径 ID 段 */
String ixbkNormalizeExtractedLink(String link) {
    if (link == null) return "";
    String s = link.trim();
    s = ixbkDecodeHtmlEntities(s);
    if (s.endsWith("amp") && s.length() >= 4 && s.charAt(s.length() - 4) == '&') {
        s = s.substring(0, s.length() - 3);
    }
    if (s.startsWith("#小程序")) {
        return ixbkNormalizeWxAppLink(s);
    }
    if (s.length() >= 5 && s.toLowerCase().startsWith("mp://")) {
        return ixbkNormalizeMpLink(s);
    }
    String lower = s.toLowerCase();
    if (lower.startsWith("http://") || lower.startsWith("https://")) return s;
    java.util.regex.Matcher m = java.util.regex.Pattern.compile(
        "^(?i)https?//(.+)$"
    ).matcher(s);
    if (m.matches()) return m.group(1).trim();
    return s;
}

void ixbkAddUniqueLink(List out, Set seen, String link) {
    if (link == null) return;
    String raw = link;
    link = ixbkNormalizeExtractedLink(link);
    link = ixbkTrimLinkTrailingPunct(link.trim());
    if (link.isEmpty()) return;
    if (seen.contains(link)) {
        ixbkLog("extract", 609, "line=dedup skip=" + ixbkBodyPreview(raw, 80) + " keep=" + link);
        return;
    }
    seen.add(link);
    out.add(link);
}

boolean ixbkIsLinkSubsumedByExisting(String link, Set seen) {
    if (link == null || seen == null || seen.isEmpty()) return false;
    for (Object existing : seen) {
        String e = (String) existing;
        if (e != null && e.contains(link)) return true;
    }
    return false;
}

/** 从 content 提取小程序与链接，去重保序 */
List ixbkExtractLinksFromContent(String content) {
    List out = new ArrayList();
    Set seen = new LinkedHashSet();
    String text = ixbkNormalizeContentForExtract(content);
    if (text.isEmpty()) return out;

    java.util.regex.Matcher mpWx = java.util.regex.Pattern.compile(IXBK_WXAPP_LINK_RE).matcher(text);
    while (mpWx.find()) {
        String hit = mpWx.group();
        int end = mpWx.end();
        if (end < text.length()) {
            String tail = text.substring(end, Math.min(end + 8, text.length()));
            String tailLow = tail.toLowerCase();
            if (tailLow.startsWith("mp://") || tailLow.startsWith("http")) {
                ixbkLog("extract", 640, "line=wxappSplit hit=" + hit + " tail=" + tail);
            }
        }
        ixbkAddUniqueLink(out, seen, hit);
    }

    java.util.regex.Matcher httpM = java.util.regex.Pattern.compile(
        "https?(?:://|//)[^\\s<>\"']+", java.util.regex.Pattern.CASE_INSENSITIVE
    ).matcher(text);
    while (httpM.find()) {
        ixbkAddUniqueLink(out, seen, httpM.group());
    }

    java.util.regex.Matcher mpM = java.util.regex.Pattern.compile(
        "mp://[A-Za-z0-9._-]+", java.util.regex.Pattern.CASE_INSENSITIVE
    ).matcher(text);
    while (mpM.find()) {
        ixbkAddUniqueLink(out, seen, mpM.group());
    }

    java.util.regex.Matcher domainM = java.util.regex.Pattern.compile(
        "(?<![.\\w:/])([a-z0-9][-a-z0-9]*(?:\\.[-a-z0-9]+)+\\.[a-z]{2,}(?:/[^\\s<>\"']*)?)",
        java.util.regex.Pattern.CASE_INSENSITIVE
    ).matcher(text);
    while (domainM.find()) {
        int start = domainM.start(1);
        if (start > 0 && text.charAt(start - 1) == '@') continue;
        String domainLink = domainM.group(1);
        if (ixbkIsLinkSubsumedByExisting(domainLink, seen)) continue;
        ixbkAddUniqueLink(out, seen, domainLink);
    }

    return out;
}

/** 从文章页 HTML 截取 art-content 内 article-content（可带 xb-linked）正文 */
String ixbkExtractArticleContentHtml(String html) {
    if (html == null || html.isEmpty()) return "";
    java.util.regex.Matcher m = java.util.regex.Pattern.compile(
        "<div\\s+class=\"art-content\"[^>]*>\\s*<div\\s+class=\"article-content(?:\\s+[^\"]*)?\"[^>]*>(.*?)</div>",
        java.util.regex.Pattern.DOTALL | java.util.regex.Pattern.CASE_INSENSITIVE
    ).matcher(html);
    if (m.find()) return m.group(1);
    m = java.util.regex.Pattern.compile(
        "<div\\s+class=\"article-content(?:\\s+[^\"]*)?\"[^>]*>(.*?)</div>",
        java.util.regex.Pattern.DOTALL | java.util.regex.Pattern.CASE_INSENSITIVE
    ).matcher(html);
    if (m.find()) return m.group(1);
    return "";
}

/** 爬取结果噪声链接过滤 */
boolean ixbkShouldSkipCrawledLink(String link) {
    if (link == null || link.isEmpty()) return true;
    String lower = link.toLowerCase().trim();
    if (lower.startsWith("/")) return true;
    if (lower.contains("xianbao.fun") || lower.contains("ixbk.")) return true;
    if (lower.contains("m.weibo.cn/detail")) return true;
    if (lower.contains("zblogcn.com")) return true;
    if (lower.contains("beian.miit.gov.cn")) return true;
    return false;
}

List ixbkFilterCrawledLinks(List links) {
    List out = new ArrayList();
    if (links == null) return out;
    for (int i = 0; i < links.size(); i++) {
        String link = (String) links.get(i);
        if (!ixbkShouldSkipCrawledLink(link)) out.add(link);
    }
    return out;
}

/** 从文章页 HTML 提取直达链接 */
List ixbkExtractLinksFromArticleHtml(String html) {
    String snippet = ixbkExtractArticleContentHtml(html);
    if (snippet == null || snippet.isEmpty()) return new ArrayList();
    return ixbkFilterCrawledLinks(ixbkExtractLinksFromContent(snippet));
}

/** content 无链接时爬取原文页再提取 */
List ixbkResolveExtractedLinks(String content, String fullUrl) {
    List links = ixbkExtractLinksFromContent(content);
    if (links != null && !links.isEmpty()) return links;
    if (fullUrl == null || fullUrl.trim().isEmpty()) return links != null ? links : new ArrayList();
    try {
        String[] res = ixbkHttpGetSync(fullUrl.trim(), HTTP_CONNECT_MS, HTTP_READ_MS);
        int code = Integer.parseInt(res[0]);
        String body = res[1];
        if (code != 200 || body == null || body.trim().isEmpty()) {
            ixbkLog("crawl", 730, "fail url=" + fullUrl + " http=" + code
                + " bodyEmpty=" + (body == null || body.isEmpty()));
            return new ArrayList();
        }
        List crawled = ixbkExtractLinksFromArticleHtml(body);
        if (crawled.isEmpty()) {
            ixbkLog("crawl", 736, "empty url=" + fullUrl + " snippetLen="
                + ixbkExtractArticleContentHtml(body).length());
        } else {
            ixbkLog("crawl", 739, "ok url=" + fullUrl + " count=" + crawled.size()
                + " preview=" + ixbkBodyPreview(ixbkFormatExtractedContent(crawled), 100));
        }
        return crawled;
    } catch (Throwable e) {
        ixbkLog("crawl", 744, "err url=" + fullUrl + " " + e);
        return new ArrayList();
    }
}

/** 格式化为 1、2、3、 换行列表；无内容返回空串 */
String ixbkFormatExtractedContent(List links) {
    if (links == null || links.isEmpty()) return "";
    StringBuilder sb = new StringBuilder();
    for (int i = 0; i < links.size(); i++) {
        if (i > 0) sb.append("\n");
        sb.append(i + 1).append("、").append(links.get(i));
    }
    return sb.toString();
}

String ixbkBuildSendMsg(String title, String catename, String fullUrl, String extractedContent) {
    String t = title != null ? title.trim() : "";
    String c = catename != null ? catename.trim() : "";
    String u = fullUrl != null ? fullUrl.trim() : "";
    String ext = extractedContent != null ? extractedContent.trim() : "";
    StringBuilder sb = new StringBuilder();
    sb.append("标题：").append(t);
    sb.append("\n来源：").append(c);
    if (!ext.isEmpty()) {
        sb.append("\n直达链接：\n").append(ext).append("\n");
    }
    sb.append("\n原文链接：").append(u);
    return sb.toString();
}

String ixbkBuildBatchMsg(List batchItems) {
    if (batchItems == null || batchItems.isEmpty()) return "";
    StringBuilder sb = new StringBuilder();
    for (int i = 0; i < batchItems.size(); i++) {
        Map it = (Map) batchItems.get(i);
        String title = (String) it.get("title");
        String feedKey = (String) it.get("feedKey");
        String fullUrl = (String) it.get("fullUrl");
        String extractedContent = (String) it.get("extractedContent");
        if (i > 0) sb.append("\n\n");
        sb.append(ixbkBuildSendMsg(title, ixbkFeedName(feedKey), fullUrl, extractedContent));
    }
    return sb.toString();
}

// ==================== 拉取与推送 ====================

List ixbkFetchFeed(String feedKey, String feedUrl) {
    List items = new ArrayList();
    ixbkLog("track", 794, "拉取url feed=" + feedKey
        + " name=" + ixbkFeedName(feedKey)
        + " url=" + feedUrl);
    try {
        String[] res = ixbkHttpGetSync(feedUrl, HTTP_CONNECT_MS, HTTP_READ_MS);
        int code = Integer.parseInt(res[0]);
        String body = res[1];
        if (code != 200 || body == null || body.trim().isEmpty()) {
            ixbkLog("track", 802, "拉取条数 feed=" + feedKey
                + " name=" + ixbkFeedName(feedKey)
                + " count=0 http=" + code
                + " bodyEmpty=" + (body == null || body.isEmpty())
                + " preview=" + ixbkBodyPreview(body, 120));
            return items;
        }
        JSONArray arr = JSONArray.parse(body);
        if (arr == null) {
            ixbkLog("track", 811, "拉取条数 feed=" + feedKey
                + " name=" + ixbkFeedName(feedKey)
                + " count=0 http=" + code + " parse=fail"
                + " preview=" + ixbkBodyPreview(body, 120));
            return items;
        }
        for (int i = 0; i < arr.size(); i++) {
            try {
                JSONObject o = arr.getJSONObject(i);
                if (o == null) continue;
                long id = o.getLongValue("id");
                if (id <= 0) continue;
                String title = o.getString("title");
                if (title == null) title = "";
                String content = o.getString("content");
                if (content == null) content = "";
                String catename = o.getString("catename");
                if (catename == null) catename = "";
                String urlPath = o.getString("url");
                if (urlPath == null) urlPath = "";
                long shijianchuo = o.getLongValue("shijianchuo");
                Map item = new HashMap();
                item.put("id", Long.valueOf(id));
                item.put("title", title);
                item.put("content", content);
                item.put("catename", catename);
                item.put("urlPath", urlPath);
                item.put("shijianchuo", Long.valueOf(shijianchuo));
                item.put("feedKey", feedKey);
                items.add(item);
            } catch (Throwable itemE) {
                ixbkLog("parse", 842, "feed=" + feedKey + " itemIdx=" + i + " err=" + itemE);
            }
        }
        ixbkLog("track", 845, "拉取条数 feed=" + feedKey
            + " name=" + ixbkFeedName(feedKey)
            + " count=" + items.size() + " http=" + code);
    } catch (Throwable e) {
        ixbkLog("track", 849, "拉取条数 feed=" + feedKey
            + " name=" + ixbkFeedName(feedKey)
            + " count=" + items.size() + " err=" + e);
    }
    return items;
}

/** 入队成功返回 null；否则返回 skip 原因 */
String ixbkTryCollectItem(Map item, List eligible, Set pollDedup) {
    String feedKey = (String) item.get("feedKey");
    long id = ((Long) item.get("id")).longValue();
    String title = (String) item.get("title");
    String content = (String) item.get("content");
    String dedupKey = ixbkSeenKey(feedKey, id);
    String titlePrev = ixbkBodyPreview(title, 40);
    if (pollDedup != null && pollDedup.contains(dedupKey)) {
        return "pollDedup";
    }
    if (ixbkIsSeen(feedKey, id)) {
        return "seen";
    }
    if (ixbkIsPending(feedKey, id)) {
        return "pending";
    }

    long ts = 0;
    try {
        ts = ((Long) item.get("shijianchuo")).longValue();
    } catch (Throwable ignored) {}
    int maxAgeSec = getIxbkMaxAgeSec();
    long ageSec = 0;
    if (ts > 0) {
        ageSec = (System.currentTimeMillis() / 1000L) - ts;
        if (ageSec > maxAgeSec) {
            ixbkMarkSeen(feedKey, id);
            ixbkLog("filterSkip", 884, "reason=tooOld feed=" + feedKey
                + " id=" + id + " ageSec=" + ageSec + " maxAgeSec=" + maxAgeSec
                + " title=" + titlePrev);
            return "tooOld";
        }
    }

    String filterReason = ixbkFilterSkipReason(title, content);
    if (filterReason != null) {
        ixbkMarkSeen(feedKey, id);
        ixbkLog("filterSkip", 894, "reason=" + filterReason + " feed=" + feedKey
            + " id=" + id + " ageSec=" + ageSec + " title=" + titlePrev);
        return filterReason;
    }

    String fullUrl = ixbkBuildFullUrl((String) item.get("urlPath"));
    List links = ixbkExtractLinksFromContent(content);
    if (links == null) links = new ArrayList();
    boolean needCrawl = links.isEmpty() && fullUrl != null && !fullUrl.trim().isEmpty();
    String extractedContent = ixbkFormatExtractedContent(links);
    if (!extractedContent.isEmpty()) {
        ixbkLog("extract", 905, "feed=" + feedKey + " id=" + id + " count=" + links.size()
            + " preview=" + ixbkBodyPreview(extractedContent, 100));
    }
    Map collected = new HashMap();
    collected.put("feedKey", feedKey);
    collected.put("id", Long.valueOf(id));
    collected.put("dedupKey", dedupKey);
    collected.put("title", title);
    collected.put("fullUrl", fullUrl);
    collected.put("needCrawl", needCrawl ? "1" : "0");
    collected.put("extractedContent", extractedContent);
    eligible.add(collected);
    if (pollDedup != null) pollDedup.add(dedupKey);
    ixbkLog("filterPass", 918, "feed=" + feedKey + " id=" + id
        + " ageSec=" + ageSec + " title=" + titlePrev);
    return null;
}

void ixbkEnqueueEligibleBatches(String sendTarget, List eligible) {
    if (eligible == null || eligible.isEmpty()) return;
    int total = eligible.size();
    int batchCount = 0;
    for (int start = 0; start < total; start += IXBK_BATCH_MAX_ITEMS) {
        int end = Math.min(start + IXBK_BATCH_MAX_ITEMS, total);
        List chunk = new ArrayList();
        for (int i = start; i < end; i++) {
            chunk.add(eligible.get(i));
        }
        ixbkEnqueueBatch(sendTarget, chunk, null);
        batchCount++;
    }
    ixbkLog("poll", 936, "eligible=" + total + " enqueueBatches=" + batchCount);
}

Map ixbkHttpHeaders() {
    HashMap headers = new HashMap();
    headers.put("Accept", "application/json,text/html,*/*");
    headers.put("User-Agent", "Hchat-Plugin/ixbk/1.0");
    return headers;
}

List ixbkParseFeedBody(String feedKey, String body) {
    List items = new ArrayList();
    if (body == null || body.trim().isEmpty()) {
        ixbkLog("track", 949, "拉取条数 feed=" + feedKey
            + " name=" + ixbkFeedName(feedKey)
            + " count=0 bodyEmpty=true");
        return items;
    }
    try {
        JSONArray arr = JSONArray.parse(body);
        if (arr == null) {
            ixbkLog("track", 957, "拉取条数 feed=" + feedKey
                + " name=" + ixbkFeedName(feedKey)
                + " count=0 parse=fail preview=" + ixbkBodyPreview(body, 120));
            return items;
        }
        for (int i = 0; i < arr.size(); i++) {
            try {
                JSONObject o = arr.getJSONObject(i);
                if (o == null) continue;
                long id = o.getLongValue("id");
                if (id <= 0) continue;
                String title = o.getString("title");
                if (title == null) title = "";
                String content = o.getString("content");
                if (content == null) content = "";
                String catename = o.getString("catename");
                if (catename == null) catename = "";
                String urlPath = o.getString("url");
                if (urlPath == null) urlPath = "";
                long shijianchuo = o.getLongValue("shijianchuo");
                Map item = new HashMap();
                item.put("id", Long.valueOf(id));
                item.put("title", title);
                item.put("content", content);
                item.put("catename", catename);
                item.put("urlPath", urlPath);
                item.put("shijianchuo", Long.valueOf(shijianchuo));
                item.put("feedKey", feedKey);
                items.add(item);
            } catch (Throwable itemE) {
                ixbkLog("parse", 987, "feed=" + feedKey + " itemIdx=" + i + " err=" + itemE);
            }
        }
        ixbkLog("track", 990, "拉取条数 feed=" + feedKey
            + " name=" + ixbkFeedName(feedKey)
            + " count=" + items.size());
    } catch (Throwable e) {
        ixbkLog("track", 994, "拉取条数 feed=" + feedKey
            + " name=" + ixbkFeedName(feedKey)
            + " count=" + items.size() + " err=" + e);
    }
    return items;
}

void ixbkConsumeFeed(String feedKey, String body) {
    int before = ixbkPollEligible == null ? 0 : ixbkPollEligible.size();
    int skipSeen = 0;
    int skipAge = 0;
    int skipFilter = 0;
    int skipOther = 0;
    List items = ixbkParseFeedBody(feedKey, body);
    ixbkPollFetched += items.size();
    if (!items.isEmpty()) {
        for (int i = items.size() - 1; i >= 0; i--) {
            String reason = ixbkTryCollectItem((Map) items.get(i), ixbkPollEligible, ixbkPollDedup);
            if (reason == null) continue;
            if ("seen".equals(reason) || "pollDedup".equals(reason) || "pending".equals(reason)) {
                skipSeen++;
            } else if ("tooOld".equals(reason)) {
                skipAge++;
            } else if (reason.startsWith("whitelist") || reason.startsWith("blacklist")) {
                skipFilter++;
            } else {
                skipOther++;
            }
        }
    }
    int feedEligible = (ixbkPollEligible == null ? 0 : ixbkPollEligible.size()) - before;
    ixbkPollPass += feedEligible;
    ixbkPollSkipSeen += skipSeen;
    ixbkPollSkipAge += skipAge;
    ixbkPollSkipFilter += skipFilter;
    ixbkLog("track", 1029, "本源结果 feed=" + feedKey
        + " name=" + ixbkFeedName(feedKey)
        + " fetched=" + items.size()
        + " eligible=" + feedEligible
        + " skipSeen=" + skipSeen
        + " skipAge=" + skipAge
        + " skipFilter=" + skipFilter
        + " skipOther=" + skipOther);
}

void ixbkBeginPoll(final long epoch) {
    if (epoch != ixbkEpoch || !isIxbkEnabled()) return;
    String sendTarget = getIxbkSendTarget();
    if (sendTarget.isEmpty()) {
        ixbkLog("poll", 1043, "发送目标为空，跳过");
        ixbkArmPoll(epoch, ((long) getIxbkIntervalSec()) * 1000L);
        return;
    }
    if (ixbkPollRunning) {
        ixbkLog("poll", 1048, "上一轮未完成，跳过");
        return;
    }
    ixbkPollRunning = true;
    ixbkPollEpoch = epoch;
    ixbkPollTarget = sendTarget;
    ixbkPollEligible = new ArrayList();
    ixbkPollDedup = new HashSet();
    ixbkPollFetched = 0;
    ixbkPollPass = 0;
    ixbkPollSkipSeen = 0;
    ixbkPollSkipAge = 0;
    ixbkPollSkipFilter = 0;
    ixbkPollKeys = FEED_NAMES.keySet().toArray();
    ixbkPollKeyIndex = 0;
    ixbkLog("poll", 1063, "开始 sendTarget=" + sendTarget
        + " maxAgeSec=" + getIxbkMaxAgeSec()
        + " wl=" + ixbkEcho(getIxbkWhitelist(), 80)
        + " bl=" + ixbkEcho(getIxbkBlacklist(), 40));
    ixbkFetchNextFeed(epoch);
}

void ixbkFetchNextFeed(final long epoch) {
    if (epoch != ixbkEpoch) {
        ixbkPollRunning = false;
        return;
    }
    if (ixbkPollKeys == null || ixbkPollKeyIndex >= ixbkPollKeys.length) {
        ixbkCrawlIndex = 0;
        ixbkCrawlNext(epoch);
        return;
    }
    final String feedKey = String.valueOf(ixbkPollKeys[ixbkPollKeyIndex]);
    final String url = ixbkFeedUrl(feedKey);
    ixbkLog("track", 1082, "拉取url feed=" + feedKey
        + " name=" + ixbkFeedName(feedKey)
        + " url=" + url);
    get(url, ixbkHttpHeaders(), 15L, new Consumer() {
        public void accept(Object body) {
            final String text = body == null ? "" : String.valueOf(body);
            delay(0, new Runnable() {
                public void run() {
                    if (epoch != ixbkEpoch) return;
                    try {
                        ixbkConsumeFeed(feedKey, text);
                    } catch (Throwable e) {
                        ixbkLog("poll", 1094, "feed=" + feedKey + " err=" + e);
                    }
                    ixbkPollKeyIndex++;
                    ixbkFetchNextFeed(epoch);
                }
            });
        }
    });
}

void ixbkCrawlNext(final long epoch) {
    if (epoch != ixbkEpoch) {
        ixbkPollRunning = false;
        return;
    }
    while (ixbkPollEligible != null && ixbkCrawlIndex < ixbkPollEligible.size()) {
        Map it = (Map) ixbkPollEligible.get(ixbkCrawlIndex);
        if (!"1".equals(String.valueOf(it.get("needCrawl")))) {
            ixbkCrawlIndex++;
            continue;
        }
        final String fullUrl = (String) it.get("fullUrl");
        final int idx = ixbkCrawlIndex;
        get(fullUrl, ixbkHttpHeaders(), 15L, new Consumer() {
            public void accept(Object body) {
                final String html = body == null ? "" : String.valueOf(body);
                delay(0, new Runnable() {
                    public void run() {
                        if (epoch != ixbkEpoch || ixbkPollEligible == null) return;
                        if (idx < 0 || idx >= ixbkPollEligible.size()) return;
                        List crawled = new ArrayList();
                        if (html.trim().length() > 0) {
                            try { crawled = ixbkExtractLinksFromArticleHtml(html); } catch (Throwable ignored) {}
                        }
                        if (crawled == null) crawled = new ArrayList();
                        Map item = (Map) ixbkPollEligible.get(idx);
                        item.put("needCrawl", "0");
                        item.put("extractedContent", ixbkFormatExtractedContent(crawled));
                        if (crawled.isEmpty()) {
                            ixbkLog("crawl", 1133, "empty url=" + fullUrl);
                        } else {
                            ixbkLog("crawl", 1135, "ok url=" + fullUrl + " count=" + crawled.size()
                                + " preview=" + ixbkBodyPreview(ixbkFormatExtractedContent(crawled), 100));
                        }
                        ixbkCrawlIndex = idx + 1;
                        ixbkCrawlNext(epoch);
                    }
                });
            }
        });
        return;
    }
    ixbkFinishPoll(epoch);
}

void ixbkFinishPoll(long epoch) {
    if (epoch != ixbkEpoch) {
        ixbkPollRunning = false;
        return;
    }
    int eligible = ixbkPollEligible == null ? 0 : ixbkPollEligible.size();
    ixbkLog("track", 1155, "本轮汇总 totalFetched=" + ixbkPollFetched
        + " totalEligible=" + ixbkPollPass
        + " skipSeen=" + ixbkPollSkipSeen
        + " skipAge=" + ixbkPollSkipAge
        + " skipFilter=" + ixbkPollSkipFilter);
    if (eligible > 0) {
        ixbkEnqueueEligibleBatches(ixbkPollTarget, ixbkPollEligible);
        ixbkPumpSend();
    } else {
        ixbkLog("poll", 1164, "本轮无满足条件条目，不发送 sendText");
    }
    ixbkLog("poll", 1166, "结束 eligible=" + eligible + " fetched=" + ixbkPollFetched);
    ixbkPollRunning = false;
    ixbkArmPoll(epoch, ((long) getIxbkIntervalSec()) * 1000L);
}

void ixbkArmPoll(final long epoch, long delayMs) {
    delay(delayMs, new Runnable() {
        public void run() {
            if (epoch != ixbkEpoch || !isIxbkEnabled()) return;
            ixbkBeginPoll(epoch);
        }
    });
}

void ixbkStopScheduler() {
    ixbkEpoch++;
    ixbkPollRunning = false;
    ixbkSendBusy = false;
    ixbkLog("scheduler", 1184, "已停止");
}

void ixbkStartScheduler() {
    ixbkStopScheduler();
    if (!isIxbkEnabled()) return;
    final long epoch = ixbkEpoch;
    int sec = getIxbkIntervalSec();
    ixbkLog("scheduler", 1192, "已启动 intervalSec=" + sec);
    ixbkPumpSend();
    ixbkArmPoll(epoch, 2000L);
}

void ixbkRestartScheduler() {
    ixbkStartScheduler();
}

// ==================== 配置 UI ====================

String ixbkTrim(String s) {
    return s == null ? "" : s.trim();
}

String ixbkEcho(String s, int max) {
    String t = ixbkTrim(s);
    if (t.isEmpty()) return "(未设置)";
    if (t.length() <= max) return t;
    return t.substring(0, max) + "...";
}

void ixbkAddLabel(LinearLayout parent, Context ctx, String text) {
    TextView tv = new TextView(ctx);
    tv.setText(text);
    tv.setTextColor(Color.parseColor("#555555"));
    tv.setTextSize(13);
    tv.setPadding(10, 0, 0, 10);
    parent.addView(tv);
}

EditText ixbkCreateInput(Context ctx, String hint, String value, LinearLayout.LayoutParams params) {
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

void ixbkMakeMultiLine(EditText et) {
    et.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
    et.setSingleLine(false);
    et.setMinLines(3);
    et.setMaxLines(6);
    et.setHorizontallyScrolling(false);
}

LinearLayout ixbkCreateCard(Context ctx) {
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

Button ixbkCreateButton(Context ctx, String text, String bgColor, String textColor) {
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

int ixbkParseInt(String raw, int fallback) {
    try {
        return Integer.parseInt(ixbkTrim(raw));
    } catch (Throwable ignored) {
        return fallback;
    }
}

void ixbkShowSettings(final Context context) {
    new Handler(Looper.getMainLooper()).post(new Runnable() {
        public void run() {
            try {
                ixbkEnsureSeenLoaded();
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
                tip.setText("需填写发送目标后才会推送。白名单、黑名单是正则，用 | 分隔。白名单留空则不过滤。已记录 " + ixbkSeenIds.size() + " 条，待发送 " + ixbkPendingSize() + " 批。");
                tip.setTextColor(Color.parseColor("#777777"));
                tip.setTextSize(13);
                tip.setPadding(10, 0, 0, 20);
                layout.addView(tip);

                LinearLayout card = ixbkCreateCard(context);
                LinearLayout.LayoutParams inputParams = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                inputParams.setMargins(0, 0, 0, 25);
                LinearLayout.LayoutParams btnLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                btnLp.setMargins(0, 10, 0, 15);

                final Switch swEnabled = new Switch(context);
                swEnabled.setText("开启拉取 ");
                swEnabled.setTextColor(Color.parseColor("#555555"));
                swEnabled.setTextSize(14);
                swEnabled.setChecked(isIxbkEnabled());
                card.addView(swEnabled);

                ixbkAddLabel(card, context, "拉取间隔（秒，最小 " + MIN_INTERVAL_SEC + "）");
                final EditText inputInterval = ixbkCreateInput(context, String.valueOf(DEFAULT_INTERVAL_SEC), String.valueOf(getIxbkIntervalSec()), inputParams);
                inputInterval.setInputType(InputType.TYPE_CLASS_NUMBER);
                card.addView(inputInterval);

                ixbkAddLabel(card, context, "最大时效（分钟，超过则不转发）");
                final EditText inputAge = ixbkCreateInput(context, String.valueOf(DEFAULT_MAX_AGE_SEC / 60), String.valueOf(getIxbkMaxAgeMin()), inputParams);
                inputAge.setInputType(InputType.TYPE_CLASS_NUMBER);
                card.addView(inputAge);

                ixbkAddLabel(card, context, "发送目标");
                final EditText inputTarget = ixbkCreateInput(context, "wxid / xxx@chatroom", getIxbkSendTarget(), inputParams);
                card.addView(inputTarget);

                ixbkAddLabel(card, context, "白名单关键词（正则，用 | 分隔，留空=不过滤）");
                final EditText inputWhite = ixbkCreateInput(context, "京东|淘宝|招行", getIxbkWhitelist(), inputParams);
                ixbkMakeMultiLine(inputWhite);
                card.addView(inputWhite);

                ixbkAddLabel(card, context, "黑名单屏蔽词（正则，用 | 分隔，匹配则不转发）");
                final EditText inputBlack = ixbkCreateInput(context, "广告|测试", getIxbkBlacklist(), inputParams);
                ixbkMakeMultiLine(inputBlack);
                card.addView(inputBlack);

                final Switch swLog = new Switch(context);
                swLog.setText("开启日志 ");
                swLog.setTextColor(Color.parseColor("#555555"));
                swLog.setTextSize(14);
                swLog.setChecked(isIxbkLogEnabled());
                card.addView(swLog);

                final Button btnClear = ixbkCreateButton(context, "清空已记录ID（" + ixbkSeenIds.size() + "）", "#576B95", "#FFFFFF");
                btnClear.setLayoutParams(btnLp);
                card.addView(btnClear);

                Button btnSave = ixbkCreateButton(context, "保存", "#07C160", "#FFFFFF");
                btnSave.setLayoutParams(btnLp);
                card.addView(btnSave);
                layout.addView(card);

                AlertDialog.Builder builder = new AlertDialog.Builder(context);
                TextView titleView = new TextView(context);
                titleView.setText("赚客吧线报");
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

                btnClear.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) {
                        ixbkClearSeen();
                        btnClear.setText("清空已记录ID（0）");
                        toast("已清空已记录ID，下一轮将重新过滤");
                        ixbkLog("settings", 1383, "clear seen");
                    }
                });
                btnSave.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) {
                        boolean enabled = swEnabled.isChecked();
                        saveIxbkEnabled(enabled);
                        int sec = ixbkParseInt(inputInterval.getText().toString(), DEFAULT_INTERVAL_SEC);
                        saveIxbkIntervalSec(sec);
                        int min = ixbkParseInt(inputAge.getText().toString(), DEFAULT_MAX_AGE_SEC / 60);
                        if (min < 1) min = 1;
                        saveIxbkMaxAgeSec(min * 60);
                        saveIxbkSendTarget(inputTarget.getText().toString());
                        saveIxbkWhitelist(inputWhite.getText().toString());
                        saveIxbkBlacklist(inputBlack.getText().toString());
                        saveIxbkLogEnabled(swLog.isChecked());
                        ixbkRestartScheduler();
                        ixbkLog("settings", 1400, "saved enabled=" + enabled
                                + " log=" + swLog.isChecked()
                                + " intervalSec=" + getIxbkIntervalSec()
                                + " maxAgeSec=" + getIxbkMaxAgeSec()
                                + " target=" + ixbkEcho(getIxbkSendTarget(), 24)
                                + " wlLen=" + getIxbkWhitelist().length()
                                + " blLen=" + getIxbkBlacklist().length());
                        toast("已保存");
                        dialog.dismiss();
                    }
                });
            } catch (Throwable e) {
                toast("打开设置失败");
                ixbkLog("settings", 1413, "err=" + e);
            }
        }
    });
}

String ixbkStatusText() {
    StringBuilder sb = new StringBuilder();
    sb.append("【赚客吧线报】\n");
    sb.append("状态: ").append(isIxbkEnabled() ? "运行中" : "已停止").append("\n");
    sb.append("间隔: ").append(getIxbkIntervalSec()).append(" 秒\n");
    sb.append("最大时效: ").append(getIxbkMaxAgeMin()).append(" 分钟\n");
    sb.append("目标: ").append(getIxbkSendTarget().isEmpty() ? "(未设置)" : getIxbkSendTarget()).append("\n");
    sb.append("白名单: ").append(getIxbkWhitelist().isEmpty() ? "(无)" : getIxbkWhitelist()).append("\n");
    sb.append("黑名单: ").append(getIxbkBlacklist().isEmpty() ? "(无)" : getIxbkBlacklist()).append("\n");
    sb.append("日志: ").append(isIxbkLogEnabled() ? "开" : "关").append("\n");
    ixbkEnsureSeenLoaded();
    sb.append("已记录ID数: ").append(ixbkSeenIds.size()).append("\n");
    sb.append("待发送批次数: ").append(ixbkPendingSize()).append("（每批最多").append(IXBK_BATCH_MAX_ITEMS).append("条）");
    return sb.toString();
}

// ==================== 生命周期 ====================

void onLoad() {
    ixbkLog("onLoad", 1438, "插件加载 enabled=" + isIxbkEnabled()
        + " logEnabled=" + isIxbkLogEnabled()
        + " target=" + getIxbkSendTarget()
        + " intervalSec=" + getIxbkIntervalSec()
        + " maxAgeSec=" + getIxbkMaxAgeSec()
        + " wl=" + ixbkEcho(getIxbkWhitelist(), 80)
        + " bl=" + ixbkEcho(getIxbkBlacklist(), 40));
    ixbkEnsureSeenLoaded();
    ixbkStartSendWorker();
    if (isIxbkEnabled()) {
        ixbkStartScheduler();
    }
}

void onUnload() {
    ixbkStopScheduler();
    ixbkStopSendWorker();
    ixbkLog("onUnload", 1455, "插件卸载");
}

void openSettings() {
    try {
        Object act = getTopActivity();
        if (act == null) {
            toast("没有可用页面，稍后再打开设置");
            ixbkLog("openSettings", 1463, "getTopActivity 为空");
            return;
        }
        ixbkShowSettings((Context) act);
    } catch (Throwable e) {
        ixbkLog("openSettings", 1468, "error: " + e);
        toast("打开设置失败");
    }
}

boolean onClickSendBtn(String text) {
    try {
        if (text == null) return false;
        String t = text.trim();
        if ("#赚客吧线报".equals(t) || "#线报配置".equals(t)) {
            ixbkLog("onClickSendBtn", 1478, "打开设置");
            openSettings();
            return true;
        }
        if ("#线报状态".equals(t)) {
            ixbkLog("onClickSendBtn", 1483, "查看状态");
            boolean ok = showModuleDialog("赚客吧线报状态", ixbkStatusText());
            if (!ok) toast("无法打开状态（微信需在前台）");
            return true;
        }
    } catch (Throwable e) {
        ixbkLog("onClickSendBtn", 1489, "error: " + e);
    }
    return false;
}

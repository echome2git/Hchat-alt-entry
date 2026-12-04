import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.io.StringReader;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.DocumentBuilder;
import org.xml.sax.InputSource;

// ==================== Constants / Defaults ====================

String KP = "kwar_";

/** 默认通知群（可在面板「高级配置」覆盖） */
String DEF_NOTIFY_GROUP = "57985298123@chatroom";

/** 转链 API 端点：按顺序尝试；单端点 301/空内容/HTTP 失败时继续下一端点 */
String[] LC_ENDPOINTS = new String[] {
    "http://api.zhetaoke.com:20000/api/open_gaoyongzhuanlian_tkl_piliang.ashx",
    "http://api.zhetaoke.com:10000/api/open_gaoyongzhuanlian_tkl_piliang.ashx",
    "http://api.zhetaoke.cn:10000/api/open_gaoyongzhuanlian_tkl_piliang.ashx"
};

String DEF_LC_APPKEY = "bb5969c93eec461cbeec9dc925a6e775";
String DEF_LC_SID = "188826";
String DEF_LC_PID = "mm_6572055183_3098250492_116244550232";
String DEF_LC_UNION_ID = "2038153118";
String DEF_IQFK_API_KEY = "35bf0f7d4b09e57d";

/** 兼容旧代码引用；运行时请用 getNotifyGroup() 等 getter */
String NOTIFY_GROUP = DEF_NOTIFY_GROUP;
String LC_APPKEY = DEF_LC_APPKEY;
String LC_SID = DEF_LC_SID;
String LC_PID = DEF_LC_PID;
String LC_UNION_ID = DEF_LC_UNION_ID;

String k(String key) {
    return KP + key;
}

// ==================== SendXml 薄封装 ====================

boolean sendXmlCompat(String talker, String xmlContent) {
    try {
        sendXmlMsg(talker, xmlContent);
        return true;
    } catch (Throwable e) {
        try {
            gcaLog("main", "sendXmlCompat", 62, "err=" + e + " talker=" + talker);
        } catch (Throwable ignored) {}
        return false;
    }
}

boolean isXML(String text) {
    if (text == null || text.trim().isEmpty()) return false;
    try {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        DocumentBuilder builder = factory.newDocumentBuilder();
        InputSource inputSource = new InputSource(new StringReader(text));
        builder.parse(inputSource);
        return true;
    } catch (Throwable e) {
        return false;
    }
}

// ==================== Load Modules ====================

loadJava("utils.java");
loadJava("http_util.java");
loadJava("chat_record_xml.java");
loadJava("convert_util.java");
loadJava("config.java");
loadJava("auto_reply.java");
loadJava("auto_join.java");
loadJava("forward.java");
loadJava("iqfk_support.java");
loadJava("quote_screenshot.java");
loadJava("ui.java");

// ==================== Lifecycle ====================

String gcaLoginWxid = "";
String gcaLoginNick = "";
String gcaLoginAvatar = "";

ExecutorService gcaMsgWorkerPool;

void gcaRefreshLoginProfile() {
    gcaLoginWxid = "";
    gcaLoginNick = "";
    gcaLoginAvatar = "";
    try {
        String wxid = getLoginWxid();
        if (wxid == null || wxid.trim().isEmpty()) {
            gcaLog("main", "profile", 105, "wxid empty");
            return;
        }
        gcaLoginWxid = wxid.trim();
        String nick = "";
        try {
            nick = getFriendNickName(gcaLoginWxid);
        } catch (Throwable e) {
            gcaLog("main", "profile", 113, "getFriendNickName err=" + e);
        }
        if (nick != null) gcaLoginNick = nick.trim();
        try {
            String avatar = getAvatarUrl(gcaLoginWxid, true);
            if (avatar != null) gcaLoginAvatar = avatar.trim();
        } catch (Throwable e3) {
            gcaLog("main", "profile", 120, "getAvatarUrl err=" + e3);
        }
        gcaLog("main", "profile", 122, "wxid=" + gcaLoginWxid + " nick=" + gcaLoginNick + " avatarLen=" + gcaLoginAvatar.length());
    } catch (Throwable e) {
        gcaLog("main", "profile", 124, "err=" + e);
    }
}

void gcaRefreshRuntimeConfigCache() {
    try {
        NOTIFY_GROUP = getNotifyGroup();
        LC_APPKEY = getLcAppkey();
        LC_SID = getLcSid();
        LC_PID = getLcPid();
        LC_UNION_ID = getLcUnionId();
    } catch (Throwable e) {
        gcaLog("main", "cfgCache", 136, "err=" + e);
    }
}

void onLoad() {
    gcaRefreshRuntimeConfigCache();
    gcaLog("main", "onLoad", 142, "GroupChatAssistant loaded");
    try {
        gcaMsgWorkerPool = Executors.newSingleThreadExecutor();
    } catch (Throwable e) {
        gcaLog("main", "onLoad", 146, "msgWorkerPool error: " + e);
    }
    try {
        gcaRefreshLoginProfile();
    } catch (Throwable e) {
        gcaLog("main", "onLoad", 151, "profile error: " + e);
    }
    try {
        iqfkSupportOnLoad();
    } catch (Throwable iqfkE) {
        gcaLog("main", "onLoad", 156, "iqfkSupportOnLoad error: " + iqfkE);
    }
    try {
        forwardInit();
    } catch (Throwable e) {
        gcaLog("main", "onLoad", 161, "forward error: " + e);
    }
    try {
        linkConvertInit();
    } catch (Throwable e) {
        gcaLog("main", "onLoad", 166, "linkConvertInit error: " + e);
    }
}

void onUnload() {
    try {
        mutePendingKeys.clear();
        muteUserMsgIds.clear();
        mutePendingSnippets.clear();
    } catch (Throwable e) {
        gcaLog("mute", "onUnload", 168, "clear pending/msgIds err=" + e);
    }
    try {
        if (gcaMsgWorkerPool != null) {
            gcaMsgWorkerPool.shutdown();
            try {
                gcaMsgWorkerPool.awaitTermination(3, TimeUnit.SECONDS);
            } catch (Throwable e) {
                gcaLog("main", "onUnload", 174, "msgWorker await: " + e);
            }
            gcaMsgWorkerPool = null;
        }
    } catch (Throwable e) {
        gcaLog("main", "onUnload", 179, "msgWorker shutdown error: " + e);
    }
    try {
        linkConvertShutdown();
    } catch (Throwable e) {
        gcaLog("main", "onUnload", 184, "linkConvertShutdown error: " + e);
    }
    try {
        forwardShutdown();
    } catch (Throwable e) {
        gcaLog("main", "onUnload", 189, "forward error: " + e);
    }
    try {
        iqfkSupportOnUnload();
    } catch (Throwable iqfkE) {
        gcaLog("main", "onUnload", 194, "iqfkSupportOnUnload error: " + iqfkE);
    }
    gcaLog("main", "onUnload", 196, "GroupChatAssistant unloaded");
}

void openSettings() {
    try {
        String currentTalker = "";
        try { currentTalker = getTargetTalker(); } catch (Throwable e) {}
        showAssistantUI(getTopActivity(), currentTalker);
    } catch (Throwable e) {
        toast("无法打开面板");
        gcaLog("main", "openSettings", 209, "error: " + e);
    }
}

// ==================== Mute：禁言判撤 ====================
//
// 不再 Hook 撤回入口。判撤走实时消息观察和定时 SQL：
// 催撤后每 1 分钟查 pending；满 3 分钟仍未撤 → 警告/踢。

/** 检查间隔（秒）：1 分钟查一次是否已撤回 */
int MUTE_CHECK_INTERVAL_SEC = 60;
/** 超过该秒数仍未撤 → 警告/踢 */
int MUTE_KICK_AFTER_SEC = 180;

long muteCheckIntervalMs() {
    return ((long) MUTE_CHECK_INTERVAL_SEC) * 1000L;
}

long muteKickAfterMs() {
    return ((long) MUTE_KICK_AFTER_SEC) * 1000L;
}

/**
 * 判撤诊断：复现问题时改 true，把日志里 [mute][diag] 整段贴出。
 */
boolean MUTE_DIAG = false;

/** pending key = talker|msgId，防止同一条消息重复调度 delay */
Set mutePendingKeys = Collections.synchronizedSet(new HashSet());

/**
 * 按群+用户记录待撤条目。
 * key = chatroomId|wxid → Set&lt;String "msgId|msgSvrId"&gt;
 */
Map muteUserMsgIds = Collections.synchronizedMap(new HashMap());

/** key = talker|msgId → 正文摘要（匹配防撤回提示「撤回了上一条消息 {content}」） */
Map mutePendingSnippets = Collections.synchronizedMap(new HashMap());

String mutePendingKey(String talker, long msgId) {
    return talker + "|" + msgId;
}

String muteUserKey(String talker, String wxid) {
    return talker + "|" + wxid;
}

String mutePendingEntry(long msgId, long msgSvrId) {
    return msgId + "|" + msgSvrId;
}

long muteEntryMsgId(String entry) {
    if (entry == null) return 0L;
    int p = entry.indexOf('|');
    if (p < 0) return muteToLongId(entry);
    return muteToLongId(entry.substring(0, p));
}

long muteEntrySvrId(String entry) {
    if (entry == null) return 0L;
    int p = entry.indexOf('|');
    if (p < 0) return 0L;
    return muteToLongId(entry.substring(p + 1));
}

long muteToLongId(Object v) {
    if (v == null) return 0L;
    try {
        if (v instanceof Number) return ((Number) v).longValue();
        String s = String.valueOf(v).trim();
        if (s.isEmpty() || "null".equals(s)) return 0L;
        return Long.parseLong(s);
    } catch (Throwable e) {
        return 0L;
    }
}

boolean muteIsRecordableSender(String talker, String sender) {
    if (talker == null || sender == null || sender.isEmpty()) return false;
    if (sender.equals(talker) || sender.endsWith("@chatroom")) return false;
    try {
        if (getMuteWhitelist(talker).contains(sender)) return false;
    } catch (Throwable e) {
        return false;
    }
    return true;
}

String muteSnippetOf(String content) {
    if (content == null) return "";
    // 与宿主提示条一致：换行压空格后再截断
    String s = content.replace('\n', ' ').replace('\r', ' ').trim();
    while (s.indexOf("  ") >= 0) s = s.replace("  ", " ");
    if (s.length() > 80) s = s.substring(0, 80);
    return s;
}

/** createTime 统一成毫秒（库里可能是秒） */
long muteCreateTimeMs(long createTime) {
    if (createTime <= 0L) return 0L;
    if (createTime > 100000000000L) return createTime;
    return createTime * 1000L;
}

/**
 * 宿主插提示：createTime = 原消息毫秒时间 + 1。
 * 允许 0..10ms 误差，兼容秒级原行换算。
 */
boolean muteNoticeTimeMatches(long origCreateTime, long tipCreateTime) {
    long origMs = muteCreateTimeMs(origCreateTime);
    long tipMs = muteCreateTimeMs(tipCreateTime);
    if (origMs <= 0L || tipMs <= 0L) return false;
    long d = tipMs - origMs;
    return d >= 0L && d <= 10L;
}

boolean muteIsRecallTipText(String content) {
    if (content == null || content.isEmpty()) return false;
    return content.indexOf("撤回了上一条") >= 0
        || content.indexOf("撤回了一条") >= 0
        || content.indexOf("撤回了") >= 0;
}

void mutePutSnippet(String talker, long msgId, String content) {
    if (talker == null || msgId <= 0L) return;
    String sn = muteSnippetOf(content);
    if (sn.isEmpty()) return;
    mutePendingSnippets.put(mutePendingKey(talker, msgId), sn);
}

String muteGetSnippet(String talker, long msgId) {
    if (talker == null || msgId <= 0L) return "";
    Object o = mutePendingSnippets.get(mutePendingKey(talker, msgId));
    return o == null ? "" : String.valueOf(o);
}

void muteAddUserPending(String talker, String wxid, long msgId, long msgSvrId, String content) {
    if (talker == null || wxid == null || msgId <= 0L) return;
    String uk = muteUserKey(talker, wxid);
    String entry = mutePendingEntry(msgId, msgSvrId);
    synchronized (muteUserMsgIds) {
        Object o = muteUserMsgIds.get(uk);
        Set s;
        if (o instanceof Set) {
            s = (Set) o;
        } else {
            s = Collections.synchronizedSet(new HashSet());
            muteUserMsgIds.put(uk, s);
        }
        Object[] arr = s.toArray();
        for (int i = 0; i < arr.length; i++) {
            if (arr[i] != null && muteEntryMsgId(String.valueOf(arr[i])) == msgId) {
                s.remove(arr[i]);
            }
        }
        s.add(entry);
    }
    mutePutSnippet(talker, msgId, content);
}

List muteListUserPending(String talker, String wxid) {
    List out = new ArrayList();
    if (talker == null || wxid == null) return out;
    try {
        String uk = muteUserKey(talker, wxid);
        Object o = muteUserMsgIds.get(uk);
        if (!(o instanceof Set)) return out;
        Object[] arr = ((Set) o).toArray();
        for (int i = 0; i < arr.length; i++) {
            if (arr[i] != null) out.add(String.valueOf(arr[i]));
        }
    } catch (Throwable ignored) {}
    return out;
}

void muteSetUserPending(String talker, String wxid, List entries) {
    if (talker == null || wxid == null) return;
    String uk = muteUserKey(talker, wxid);
    if (entries == null || entries.isEmpty()) {
        muteUserMsgIds.remove(uk);
        return;
    }
    Set s = Collections.synchronizedSet(new HashSet());
    for (int i = 0; i < entries.size(); i++) {
        Object x = entries.get(i);
        if (x != null) s.add(String.valueOf(x));
    }
    muteUserMsgIds.put(uk, s);
}

void muteClearUserMsgIds(String talker, String wxid) {
    if (talker == null || wxid == null) return;
    String cleared = "";
    try {
        List list = muteListUserPending(talker, wxid);
        cleared = muteJoinMsgIds(list);
        for (int i = 0; i < list.size(); i++) {
            String entry = String.valueOf(list.get(i));
            long mid = muteEntryMsgId(entry);
            if (mid > 0L) {
                mutePendingSnippets.remove(mutePendingKey(talker, mid));
                mutePendingKeys.remove(mutePendingKey(talker, mid));
            }
        }
    } catch (Throwable ignored) {}
    muteUserMsgIds.remove(muteUserKey(talker, wxid));
    gcaLog("mute", "clearMsgIds", 620, "talker=" + talker + " wxid=" + wxid
        + " clearedEntries=" + cleared);
}

String muteJoinMsgIds(List ids) {
    if (ids == null || ids.isEmpty()) return "";
    StringBuilder sb = new StringBuilder();
    for (int i = 0; i < ids.size(); i++) {
        if (i > 0) sb.append(",");
        sb.append(ids.get(i));
    }
    return sb.toString();
}

String muteMsgTypeStr(Object item) {
    if (item == null) return "";
    try {
        return String.valueOf(item.getMsgType()).trim();
    } catch (Throwable t1) {
        try {
            return String.valueOf(item.getType()).trim();
        } catch (Throwable t2) {
            return "";
        }
    }
}

String muteMsgContent(Object item) {
    if (item == null) return "";
    try {
        String c = item.getContent();
        return c != null ? c : "";
    } catch (Throwable e) {
        return "";
    }
}

String muteMsgXml(Object item) {
    if (item == null) return "";
    try {
        String x = item.getXml();
        return x != null ? x : "";
    } catch (Throwable e) {
        return "";
    }
}

/** content 优先，空则回退 xml（部分撤回条正文在 xml） */
String muteMsgBody(Object item) {
    String c = muteMsgContent(item);
    if (c != null && c.length() > 0) return c;
    return muteMsgXml(item);
}

long muteParseXmlLongTag(String xml, String tag) {
    if (xml == null || tag == null || tag.isEmpty()) return 0L;
    try {
        String open = "<" + tag + ">";
        String close = "</" + tag + ">";
        int a = xml.indexOf(open);
        if (a < 0) {
            // 兼容带属性：<newmsgid xxx>
            open = "<" + tag;
            a = xml.indexOf(open);
            if (a < 0) return 0L;
            int gt = xml.indexOf('>', a);
            if (gt < 0) return 0L;
            close = "</" + tag + ">";
            int b = xml.indexOf(close, gt + 1);
            if (b < 0) return 0L;
            return muteToLongId(xml.substring(gt + 1, b).trim());
        }
        int b = xml.indexOf(close, a + open.length());
        if (b < 0) return 0L;
        return muteToLongId(xml.substring(a + open.length(), b).trim());
    } catch (Throwable e) {
        return 0L;
    }
}

/** 宿主防撤回识别的「已撤回占位」type（保留正文时） */
boolean muteIsAntiRecallKeptType(String type) {
    return "268445456".equals(type) || "268445458".equals(type) || "285222674".equals(type);
}

/**
 * 是否撤回相关事件（用于实时 observe）。
 * 认 revokemsg / 10002 / 系统「撤回了一条」/ 宿主防撤回提示「撤回了上一条」。
 * 催撤文案是「撤回该消息」（无「撤回了」），不会误匹配。
 */
boolean muteLooksLikeRecallEvent(Object data) {
    if (data == null) return false;
    try {
        String type = muteMsgTypeStr(data);
        String body = muteMsgBody(data);
        if (body.indexOf("revokemsg") >= 0 || body.indexOf("<revokemsg") >= 0
            || body.indexOf("revoke_msg") >= 0) {
            return true;
        }
        if (muteIsAntiRecallKeptType(type) || "10002".equals(type)) return true;
        if (body.indexOf("撤回了") >= 0) return true;
        return false;
    } catch (Throwable e) {
        return false;
    }
}

/** 文档：getDatabaseApi() + messageTableForTalker / query / queryFirstString */
Object muteDb() {
    try {
        Object database = getDatabaseApi();
        if (database == null) return null;
        boolean ok = false;
        try { ok = database.isAvailable(); } catch (Throwable ignored) {}
        if (!ok) {
            try { ok = database.isReady(); } catch (Throwable ignored) {}
        }
        return ok ? database : null;
    } catch (Throwable e) {
        return null;
    }
}

String muteSqlTable(String talker) {
    try {
        Object database = muteDb();
        if (database == null) return "message";
        String table = database.messageTableForTalker(talker);
        if (table != null && table.trim().length() > 0) return table.trim();
    } catch (Throwable ignored) {}
    return "message";
}

boolean muteSqlNeedTalker(String table) {
    return table == null || "message".equals(table);
}

List muteSqlQuery(String sql, String[] args) {
    try {
        Object database = muteDb();
        if (database == null) return null;
        return database.query(sql, args);
    } catch (Throwable e) {
        gcaLog("mute", "sql", 762, "err=" + e);
        return null;
    }
}

String muteMapStr(Map row, String key) {
    if (row == null || key == null) return "";
    Object v = null;
    try { v = row.get(key); } catch (Throwable ignored) {}
    if (v == null) {
        // 与「记录消息」一致：Cursor 列名大小写可能不一致
        try {
            Object[] ks = row.keySet().toArray();
            for (int i = 0; i < ks.length; i++) {
                if (ks[i] != null && key.equalsIgnoreCase(String.valueOf(ks[i]))) {
                    v = row.get(ks[i]);
                    break;
                }
            }
        } catch (Throwable ignored) {}
    }
    return v == null ? "" : String.valueOf(v);
}

long muteMapLong(Map row, String key) {
    return muteToLongId(muteMapStr(row, key));
}

String muteDiagClip(String s, int maxLen) {
    if (s == null) return "";
    String t = s.replace('\n', ' ').replace('\r', ' ');
    if (maxLen > 0 && t.length() > maxLen) return t.substring(0, maxLen) + "...";
    return t;
}

/** 倾印原消息后若干行，看提示条真实 type/createTime/content */
void muteDiagDumpNeighbors(String talker, long msgId, long createTime, String tag) {
    if (!MUTE_DIAG || talker == null) return;
    try {
        String table = muteSqlTable(talker);
        boolean needTalker = muteSqlNeedTalker(table);
        long origMs = muteCreateTimeMs(createTime);
        gcaLog("mute", "diag", 804, tag + " table=" + table
            + " needTalker=" + needTalker
            + " msgId=" + msgId
            + " rawCreateTime=" + createTime
            + " origMs=" + origMs
            + " expectTipCt=" + (origMs + 1L)
            + " keysHint=msgId/type/createTime/content");
        // 1) 精确 +1
        String sql = "SELECT msgId, msgSvrId, type, content, createTime, isSend FROM " + table
            + " WHERE" + (needTalker ? " talker=? AND" : "")
            + " createTime=? LIMIT 3";
        String[] args = needTalker
            ? new String[]{talker, String.valueOf(origMs + 1L)}
            : new String[]{String.valueOf(origMs + 1L)};
        List exact = muteSqlQuery(sql, args);
        gcaLog("mute", "diag", 819, tag + " exact+1 rows="
            + (exact == null ? -1 : exact.size()));
        if (exact != null) {
            for (int i = 0; i < exact.size(); i++) {
                if (!(exact.get(i) instanceof Map)) continue;
                Map er = (Map) exact.get(i);
                gcaLog("mute", "diag", 825, tag + " exact+1[" + i + "]"
                    + " msgId=" + muteMapStr(er, "msgId")
                    + " msgSvrId=" + muteMapStr(er, "msgSvrId")
                    + " type=" + muteMapStr(er, "type")
                    + " createTime=" + muteMapStr(er, "createTime")
                    + " isSend=" + muteMapStr(er, "isSend")
                    + " content=" + muteDiagClip(muteMapStr(er, "content"), 120));
            }
        }
        // 2) 原消息之后按 createTime 扫 15 条（毫秒窗 + 秒窗）
        long endMs = System.currentTimeMillis() + 5000L;
        sql = "SELECT msgId, msgSvrId, type, content, createTime, isSend FROM " + table
            + " WHERE" + (needTalker ? " talker=? AND" : "")
            + " ((createTime>=? AND createTime<?) OR (createTime>=? AND createTime<?))"
            + " ORDER BY createTime ASC, msgId ASC LIMIT 15";
        args = needTalker
            ? new String[]{talker,
                String.valueOf(origMs > 0L ? origMs : 0L), String.valueOf(endMs),
                String.valueOf(origMs / 1000L), String.valueOf(endMs / 1000L)}
            : new String[]{
                String.valueOf(origMs > 0L ? origMs : 0L), String.valueOf(endMs),
                String.valueOf(origMs / 1000L), String.valueOf(endMs / 1000L)};
        List win = muteSqlQuery(sql, args);
        gcaLog("mute", "diag", 848, tag + " afterOrig rows="
            + (win == null ? -1 : win.size())
            + " endMs=" + endMs);
        if (win != null) {
            for (int i = 0; i < win.size(); i++) {
                if (!(win.get(i) instanceof Map)) continue;
                Map er = (Map) win.get(i);
                gcaLog("mute", "diag", 855, tag + " after[" + i + "]"
                    + " msgId=" + muteMapStr(er, "msgId")
                    + " msgSvrId=" + muteMapStr(er, "msgSvrId")
                    + " type=" + muteMapStr(er, "type")
                    + " createTime=" + muteMapStr(er, "createTime")
                    + " isSend=" + muteMapStr(er, "isSend")
                    + " content=" + muteDiagClip(muteMapStr(er, "content"), 120));
            }
        }
        // 3) 最近含「撤回了」的几条
        sql = "SELECT msgId, msgSvrId, type, content, createTime, isSend FROM " + table
            + " WHERE" + (needTalker ? " talker=? AND" : "")
            + " content LIKE '%撤回了%' ORDER BY msgId DESC LIMIT 5";
        args = needTalker ? new String[]{talker} : new String[]{};
        List tips = muteSqlQuery(sql, args);
        gcaLog("mute", "diag", 870, tag + " recent撤回了 rows="
            + (tips == null ? -1 : tips.size()));
        if (tips != null) {
            for (int i = 0; i < tips.size(); i++) {
                if (!(tips.get(i) instanceof Map)) continue;
                Map er = (Map) tips.get(i);
                gcaLog("mute", "diag", 876, tag + " tipLike[" + i + "]"
                    + " msgId=" + muteMapStr(er, "msgId")
                    + " type=" + muteMapStr(er, "type")
                    + " createTime=" + muteMapStr(er, "createTime")
                    + " deltaMs=" + (muteCreateTimeMs(muteMapLong(er, "createTime")) - origMs)
                    + " content=" + muteDiagClip(muteMapStr(er, "content"), 120));
            }
        }
    } catch (Throwable e) {
        gcaLog("mute", "diag", 885, tag + " dump err=" + e);
    }
}

/** 单次判撤结果摘要；miss 且 verbose 时倾印邻居 */
boolean muteCheckPendingRecalledDiag(String talker, String sender, long msgId, long msgSvrId,
        String phase, boolean verboseOnMiss) {
    boolean ok = false;
    String why = "init";
    try {
        Map row = muteSqlGetMsgRow(talker, msgId, msgSvrId);
        if (row == null) {
            why = "origRowMissing→recalled";
            ok = true;
        } else {
            if (msgSvrId <= 0L) {
                long sid = muteMapLong(row, "msgSvrId");
                if (sid > 0L) msgSvrId = sid;
            }
            long typeNum = muteToLongId(muteMapStr(row, "type"));
            String rowContent = muteMapStr(row, "content");
            long createTime = muteMapLong(row, "createTime");
            if (MUTE_DIAG) {
                gcaLog("mute", "diag", 908, phase + " orig msgId=" + msgId
                    + " msgSvrId=" + msgSvrId
                    + " type=" + muteMapStr(row, "type")
                    + " createTime=" + createTime
                    + " origMs=" + muteCreateTimeMs(createTime)
                    + " snippet=" + muteGetSnippet(talker, msgId)
                    + " content=" + muteDiagClip(rowContent, 80)
                    + " rowKeys=" + (row.keySet() == null ? "?" : String.valueOf(row.keySet())));
            }
            if (muteTypeIsRecallForm(typeNum, rowContent)
                || ((rowContent.indexOf("撤回了一条") >= 0 || rowContent.indexOf("撤回了") >= 0)
                    && muteContentMentionsSender(talker, rowContent, sender))) {
                why = "origRowRecallForm";
                ok = true;
            } else {
                Map tip = muteSqlFindAntiRecallTip(talker, createTime, msgId);
                if (tip != null) {
                    why = "tipByCreateTime+1 msgId=" + muteMapStr(tip, "msgId")
                        + " tipCt=" + muteMapStr(tip, "createTime")
                        + " tipType=" + muteMapStr(tip, "type");
                    ok = true;
                } else {
                    List evidence = muteSqlFetchRecallEvidence(talker, msgSvrId, createTime);
                    int evN = evidence == null ? -1 : evidence.size();
                    if (evidence != null) {
                        for (int i = 0; i < evidence.size(); i++) {
                            Object o = evidence.get(i);
                            if (!(o instanceof Map)) continue;
                            Map er = (Map) o;
                            String c = muteMapStr(er, "content");
                            if (muteEvidenceMatches(talker, msgId, msgSvrId, sender, c,
                                    createTime, muteMapLong(er, "createTime"))) {
                                why = "evidenceHit i=" + i
                                    + " evMsgId=" + muteMapStr(er, "msgId")
                                    + " evType=" + muteMapStr(er, "type")
                                    + " evCt=" + muteMapStr(er, "createTime");
                                ok = true;
                                break;
                            }
                        }
                    }
                    if (!ok) {
                        why = "miss tipNull evidenceN=" + evN;
                        if (verboseOnMiss) {
                            muteDiagDumpNeighbors(talker, msgId, createTime, phase + ".miss");
                        }
                    }
                }
            }
        }
    } catch (Throwable e) {
        why = "err=" + e;
        ok = false;
    }
    if (MUTE_DIAG) {
        gcaLog("mute", "diag", 963, phase + " result=" + ok + " why=" + why
            + " talker=" + talker + " sender=" + sender
            + " msgId=" + msgId + " msgSvrId=" + msgSvrId);
    }
    return ok;
}

boolean muteTypeIsRecallForm(long typeNum, String content) {
    if (typeNum == 10002L || typeNum == 268445456L || typeNum == 268445458L
        || typeNum == 285222674L || (typeNum & 65535L) == 10002L) {
        return true;
    }
    if (content == null) content = "";
    return content.indexOf("revokemsg") >= 0 || content.indexOf("revoke_msg") >= 0;
}

/**
 * 对齐 WeKit：按 msgId 或 msgSvrId 定点取一行。
 * SELECT msgId,msgSvrId,type,content,createTime,isSend FROM table WHERE ...
 */
Map muteSqlGetMsgRow(String talker, long msgId, long msgSvrId) {
    if (talker == null) return null;
    String table = muteSqlTable(talker);
    boolean needTalker = muteSqlNeedTalker(table);
    List rows = null;
    if (msgId > 0L) {
        String sql = "SELECT msgId, msgSvrId, type, content, createTime, isSend FROM " + table
            + " WHERE" + (needTalker ? " talker=? AND" : "") + " msgId=? LIMIT 1";
        String[] args = needTalker
            ? new String[]{talker, String.valueOf(msgId)}
            : new String[]{String.valueOf(msgId)};
        rows = muteSqlQuery(sql, args);
    }
    if ((rows == null || rows.isEmpty()) && msgSvrId > 0L) {
        // WeKit AntiMessageRecall 主路径
        String sql = "SELECT msgId, msgSvrId, type, content, createTime, isSend FROM " + table
            + " WHERE" + (needTalker ? " talker=? AND" : "") + " msgSvrId=? LIMIT 1";
        String[] args = needTalker
            ? new String[]{talker, String.valueOf(msgSvrId)}
            : new String[]{String.valueOf(msgSvrId)};
        rows = muteSqlQuery(sql, args);
    }
    if (rows == null || rows.isEmpty()) return null;
    Object first = rows.get(0);
    return first instanceof Map ? (Map) first : null;
}

/** 计算查库时间窗，List 顺序：startMs,endMs,startSec,endSec（BeanShell 不用 long[]） */
List muteSqlTimeWindow(long createTime) {
    long now = System.currentTimeMillis();
    long winMs = muteKickAfterMs() + 60000L;
    long endMs = now + 5000L;
    long startMs;
    if (createTime > 100000000000L) {
        startMs = createTime - 2000L;
    } else if (createTime > 0L) {
        startMs = createTime * 1000L - 2000L;
    } else {
        startMs = endMs - winMs;
    }
    if (startMs < endMs - winMs - 120000L) {
        startMs = endMs - winMs;
    }
    if (startMs >= endMs) {
        startMs = endMs - winMs;
    }
    List w = new ArrayList();
    w.add(Long.valueOf(startMs));
    w.add(Long.valueOf(endMs));
    w.add(Long.valueOf(startMs / 1000L));
    w.add(Long.valueOf(endMs / 1000L));
    return w;
}

long muteWindowAt(List w, int i) {
    if (w == null || i < 0 || i >= w.size()) return 0L;
    return muteToLongId(w.get(i));
}

/**
 * 原消息 createTime 之后一段窗口内的撤回证据。
 * 注意：不能写成 createTime&gt;=毫秒/1000（无上界）——毫秒时间戳会全部误命中历史撤回条。
 * 与「记录消息」一样，毫秒/秒两套区间分开约束。
 */
List muteSqlFetchRecallEvidence(String talker, long msgSvrId, long createTime) {
    if (talker == null) return null;
    String table = muteSqlTable(talker);
    boolean needTalker = muteSqlNeedTalker(table);
    List w = muteSqlTimeWindow(createTime);
    long startMs = muteWindowAt(w, 0);
    long endMs = muteWindowAt(w, 1);
    long startSec = muteWindowAt(w, 2);
    long endSec = muteWindowAt(w, 3);
    StringBuilder sb = new StringBuilder();
    sb.append("SELECT msgId, msgSvrId, type, content, createTime, isSend FROM ").append(table);
    sb.append(" WHERE");
    if (needTalker) sb.append(" talker=? AND");
    sb.append(" (");
    if (msgSvrId > 0L) {
        sb.append(" content LIKE ? OR content LIKE ? OR");
    }
    sb.append(" content LIKE '%revokemsg%'");
    sb.append(" OR content LIKE '%撤回了%'");
    sb.append(" OR content LIKE '%撤回了一条%'");
    sb.append(" OR type=10002 OR type=10000");
    sb.append(" OR type=268445456 OR type=268445458 OR type=285222674");
    sb.append(" OR (type & 65535)=10002 OR (type & 65535)=10000");
    sb.append(" )");
    sb.append(" AND ((createTime>=? AND createTime<?) OR (createTime>=? AND createTime<?))");
    sb.append(" ORDER BY createTime DESC LIMIT 40");
    List argsList = new ArrayList();
    if (needTalker) argsList.add(talker);
    if (msgSvrId > 0L) {
        argsList.add("%<newmsgid>" + msgSvrId + "</newmsgid>%");
        argsList.add("%" + msgSvrId + "%");
    }
    argsList.add(String.valueOf(startMs));
    argsList.add(String.valueOf(endMs));
    argsList.add(String.valueOf(startSec));
    argsList.add(String.valueOf(endSec));
    String[] args = new String[argsList.size()];
    for (int i = 0; i < argsList.size(); i++) args[i] = String.valueOf(argsList.get(i));
    return muteSqlQuery(sb.toString(), args);
}

boolean muteContentMentionsSender(String talker, String content, String sender) {
    if (content == null || sender == null || sender.isEmpty()) return false;
    if (content.indexOf(sender) >= 0) return true;
    try {
        String nick = getFriendNickName(sender);
        if (nick != null) {
            nick = nick.trim();
            if (nick.length() >= 1 && content.indexOf(nick) >= 0) return true;
        }
    } catch (Throwable ignored) {}
    try {
        if (talker != null) {
            String gNick = getGroupNickName(talker, sender);
            if (gNick != null) {
                gNick = gNick.trim();
                if (gNick.length() >= 1 && content.indexOf(gNick) >= 0) return true;
            }
        }
    } catch (Throwable ignored) {}
    return false;
}

/** 提示条正文区是否命中 pending 摘要（支持单字，如「1」） */
boolean muteSnippetMatchesTip(String talker, long msgId, String content) {
    if (content == null) return false;
    String sn = muteGetSnippet(talker, msgId);
    if (sn.isEmpty()) return false;
    String tip = content.replace('\n', ' ').replace('\r', ' ').trim();
    String marker = "撤回了上一条消息";
    int p = tip.indexOf(marker);
    if (p >= 0) {
        String after = tip.substring(p + marker.length()).trim();
        if (after.equals(sn)) return true;
        if (after.endsWith(sn)) {
            int at = after.length() - sn.length();
            if (at == 0) return true;
            char ch = after.charAt(at - 1);
            if (ch == ' ' || ch == ':' || ch == '：') return true;
        }
    }
    // 较长摘要才允许全文 contains，避免单字误伤时间戳
    if (sn.length() >= 2 && tip.indexOf(sn) >= 0) return true;
    return false;
}

/**
 * 证据行是否对应本次待撤。
 * 优先：宿主提示 createTime=原消息+1ms；其次 newmsgid；再次 昵称/摘要。
 */
boolean muteEvidenceMatches(String talker, long msgId, long msgSvrId, String sender,
        String content, long origCreateTime, long evidenceCreateTime) {
    if (content == null || content.isEmpty()) return false;
    if (content.indexOf("revokemsg") >= 0 || content.indexOf("newmsgid") >= 0
        || content.indexOf("revoke_msg") >= 0) {
        long nm = muteParseXmlLongTag(content, "newmsgid");
        long xm = muteParseXmlLongTag(content, "msgid");
        if ((msgSvrId > 0L && (nm == msgSvrId || xm == msgSvrId))
            || (msgId > 0L && (nm == msgId || xm == msgId))) {
            return true;
        }
        if (msgSvrId > 0L && content.indexOf(String.valueOf(msgSvrId)) >= 0
            && content.indexOf("revokemsg") >= 0) {
            return true;
        }
    }
    if (!muteIsRecallTipText(content)) return false;

    // APK：LocalMessage 插入提示 createTime = 原消息 ms + 1
    if (muteNoticeTimeMatches(origCreateTime, evidenceCreateTime)) {
        return true;
    }
    if (muteContentMentionsSender(talker, content, sender)) return true;
    if (muteSnippetMatchesTip(talker, msgId, content)) return true;
    return false;
}

/** observe：提示文案能否对齐某条 pending（昵称 / 摘要 / 无 id 时的兜底） */
boolean muteHitRecallTip(String talker, String sender, long msgId, String bodyOrContent) {
    if (!muteIsRecallTipText(bodyOrContent)) return false;
    if (muteContentMentionsSender(talker, bodyOrContent, sender)) return true;
    if (muteSnippetMatchesTip(talker, msgId, bodyOrContent)) return true;
    return false;
}

/**
 * 按防撤回提示条剔除 pending。
 * tipCreateTime&gt;0 时优先用「原消息 createTime+1」对齐（与宿主插入一致）。
 */
int muteRemovePendingByTip(String talker, String body, long tipCreateTime) {
    if (talker == null || !muteIsRecallTipText(body)) return 0;
    int removed = 0;
    try {
        Object[] keys = muteUserMsgIds.keySet().toArray();
        for (int k = 0; k < keys.length; k++) {
            String uk = String.valueOf(keys[k]);
            if (uk == null || !uk.startsWith(talker + "|")) continue;
            String wxid = uk.substring(talker.length() + 1);
            List list = muteListUserPending(talker, wxid);
            if (list.isEmpty()) continue;
            List still = new ArrayList();
            boolean senderHit = muteContentMentionsSender(talker, body, wxid);
            for (int i = 0; i < list.size(); i++) {
                String entry = String.valueOf(list.get(i));
                long mid = muteEntryMsgId(entry);
                long sid = muteEntrySvrId(entry);
                boolean hit = muteHitRecallTip(talker, wxid, mid, body);
                if (!hit && senderHit && list.size() == 1) hit = true;
                if (!hit && tipCreateTime > 0L) {
                    try {
                        Map row = muteSqlGetMsgRow(talker, mid, sid);
                        if (row != null
                            && muteNoticeTimeMatches(muteMapLong(row, "createTime"), tipCreateTime)) {
                            hit = true;
                        }
                    } catch (Throwable ignored) {}
                }
                if (hit) {
                    removed++;
                    mutePendingSnippets.remove(mutePendingKey(talker, mid));
                    mutePendingKeys.remove(mutePendingKey(talker, mid));
                    gcaLog("mute", "recalled", 1213, "提示条确认已撤回 entry=" + entry
                        + " talker=" + talker + " sender=" + wxid
                        + " tipCt=" + tipCreateTime);
                } else {
                    still.add(entry);
                }
            }
            muteSetUserPending(talker, wxid, still);
        }
    } catch (Throwable e) {
        gcaLog("mute", "recallHit", 1218, "tip remove err=" + e);
    }
    return removed;
}

boolean muteIdsMatchPending(long msgId, long msgSvrId, long a, long b, long c, long d) {
    if (msgId > 0L && (msgId == a || msgId == b || msgId == c || msgId == d)) return true;
    if (msgSvrId > 0L && (msgSvrId == a || msgSvrId == b || msgSvrId == c || msgSvrId == d)) return true;
    return false;
}

/**
 * 从 pending 里剔除与撤回事件对齐的条目。
 * 对齐字段与宿主一致：newmsgid(=原 msgSvrId)、msgid、以及原地撤回时的自身 msgId。
 */
int muteRemovePendingByRevokeIds(String talker, String preferSender,
        long selfMsgId, long selfSvrId, long newmsgid, long xmlMsgid) {
    int removed = 0;
    try {
        Object[] keys = muteUserMsgIds.keySet().toArray();
        for (int k = 0; k < keys.length; k++) {
            String uk = String.valueOf(keys[k]);
            if (uk == null || !uk.startsWith(talker + "|")) continue;
            String wxid = uk.substring(talker.length() + 1);
            if (preferSender != null && preferSender.length() > 0
                && muteIsRecordableSender(talker, preferSender)
                && !preferSender.equals(wxid)) {
                continue;
            }
            List list = muteListUserPending(talker, wxid);
            if (list.isEmpty()) continue;
            List still = new ArrayList();
            for (int i = 0; i < list.size(); i++) {
                String entry = String.valueOf(list.get(i));
                long mid = muteEntryMsgId(entry);
                long sid = muteEntrySvrId(entry);
                if (muteIdsMatchPending(mid, sid, selfMsgId, selfSvrId, newmsgid, xmlMsgid)) {
                    removed++;
                    mutePendingSnippets.remove(mutePendingKey(talker, mid));
                    mutePendingKeys.remove(mutePendingKey(talker, mid));
                    gcaLog("mute", "recalled", 1263, "Hook确认已撤回 entry=" + entry
                        + " talker=" + talker + " sender=" + wxid
                        + " newmsgid=" + newmsgid + " xmlMsgid=" + xmlMsgid
                        + " selfMsgId=" + selfMsgId);
                } else {
                    still.add(entry);
                }
            }
            muteSetUserPending(talker, wxid, still);
        }
    } catch (Throwable e) {
        gcaLog("mute", "recallHit", 1269, "remove err=" + e);
    }
    return removed;
}

/**
 * 实时收到撤回事件或防撤回提示时，用 newmsgid 或正文摘要对齐 pending。
 * 同 msgId 的 update 常被宿主去重，对不上时靠定时 SQL。
 */
void muteObservePossibleRevoke(Object data, String talker) {
    if (data == null || talker == null) return;
    try {
        if (!muteLooksLikeRecallEvent(data)) return;
        String body = muteMsgBody(data);
        long newmsgid = muteParseXmlLongTag(body, "newmsgid");
        long xmlMsgid = muteParseXmlLongTag(body, "msgid");
        long selfMsgId = 0L;
        long selfSvrId = 0L;
        long tipCreateTime = 0L;
        try { selfMsgId = muteToLongId(data.getMsgId()); } catch (Throwable ignored) {}
        try { selfSvrId = muteToLongId(data.getMsgSvrId()); } catch (Throwable ignored) {}
        try { tipCreateTime = muteToLongId(data.getCreateTime()); } catch (Throwable ignored) {}
        if (tipCreateTime <= 0L) {
            try { tipCreateTime = muteToLongId(data.getMsgCreateTime()); } catch (Throwable ignored) {}
        }
        String sender = null;
        try { sender = data.getSendTalker(); } catch (Throwable ignored) {}
        if (MUTE_DIAG) {
            gcaLog("mute", "diag", 1297, "observe.in type=" + muteMsgTypeStr(data)
                + " talker=" + talker + " sender=" + sender
                + " selfMsgId=" + selfMsgId + " selfSvrId=" + selfSvrId
                + " newmsgid=" + newmsgid + " xmlMsgid=" + xmlMsgid
                + " tipCt=" + tipCreateTime
                + " body=" + muteDiagClip(body, 160));
        }
        int n = muteRemovePendingByRevokeIds(talker, sender,
            selfMsgId, selfSvrId, newmsgid, xmlMsgid);
        if (n <= 0) {
            n = muteRemovePendingByRevokeIds(talker, null,
                selfMsgId, selfSvrId, newmsgid, xmlMsgid);
        }
        if (n <= 0) {
            n = muteRemovePendingByTip(talker, body, tipCreateTime);
        }
        if (MUTE_DIAG || n > 0) {
            gcaLog("mute", "diag", 1314, "observe.out matched=" + n
                + " talker=" + talker + " newmsgid=" + newmsgid
                + " tipCt=" + tipCreateTime);
        }
    } catch (Throwable e) {
        gcaLog("mute", "observe", 1319, "err=" + e);
    }
}

/** SQL 按 msgId 回填 msgSvrId（对齐 WeKit / 文档 getDatabaseApi） */
long muteLookupMsgSvrId(String talker, long msgId) {
    if (talker == null || msgId <= 0L) return 0L;
    try {
        Map row = muteSqlGetMsgRow(talker, msgId, 0L);
        if (row == null) return 0L;
        return muteMapLong(row, "msgSvrId");
    } catch (Throwable e) {
        gcaLog("mute", "lookupSvr", 1331, "err=" + e + " msgId=" + msgId);
        return 0L;
    }
}

/**
 * 宿主提示条定位：type=10000 且 createTime=原消息ms+1（APK 唯一硬关联，提示 msgSvrId 恒为 0）。
 */
Map muteSqlFindAntiRecallTip(String talker, long origCreateTime, long excludeMsgId) {
    if (talker == null) return null;
    long origMs = muteCreateTimeMs(origCreateTime);
    if (origMs <= 0L) return null;
    try {
        String table = muteSqlTable(talker);
        boolean needTalker = muteSqlNeedTalker(table);
        // 精确 +1，再放宽到 +10ms；兼容秒/毫秒两种原 createTime
        long[] candidates = new long[]{
            origMs + 1L, origMs + 2L,
            origCreateTime + 1L, origCreateTime + 2L
        };
        for (int i = 0; i < candidates.length; i++) {
            long ct = candidates[i];
            if (ct <= 0L) continue;
            String sql = "SELECT msgId, msgSvrId, type, content, createTime, isSend FROM " + table
                + " WHERE" + (needTalker ? " talker=? AND" : "")
                + " type=10000 AND createTime=? LIMIT 1";
            String[] args = needTalker
                ? new String[]{talker, String.valueOf(ct)}
                : new String[]{String.valueOf(ct)};
            List rows = muteSqlQuery(sql, args);
            if (rows == null || rows.isEmpty()) continue;
            Object o = rows.get(0);
            if (!(o instanceof Map)) continue;
            Map er = (Map) o;
            if (excludeMsgId > 0L && muteMapLong(er, "msgId") == excludeMsgId) continue;
            return er;
        }
        // 回退：原 ms ~ +10 窗口内含「撤回了」的行（不限 type）
        String sql2 = "SELECT msgId, msgSvrId, type, content, createTime, isSend FROM " + table
            + " WHERE" + (needTalker ? " talker=? AND" : "")
            + " createTime>? AND createTime<=? ORDER BY createTime ASC LIMIT 5";
        String[] args2 = needTalker
            ? new String[]{talker, String.valueOf(origMs), String.valueOf(origMs + 10L)}
            : new String[]{String.valueOf(origMs), String.valueOf(origMs + 10L)};
        List near = muteSqlQuery(sql2, args2);
        if (near != null) {
            for (int i = 0; i < near.size(); i++) {
                Object o = near.get(i);
                if (!(o instanceof Map)) continue;
                Map er = (Map) o;
                if (excludeMsgId > 0L && muteMapLong(er, "msgId") == excludeMsgId) continue;
                if (muteIsRecallTipText(muteMapStr(er, "content"))) return er;
            }
        }
        // 摘要 + createTime=原+1（提示晚到后的二次确认）
        if (excludeMsgId > 0L) {
            String sn = muteGetSnippet(talker, excludeMsgId);
            if (sn.length() >= 1) {
                String sql3 = "SELECT msgId, msgSvrId, type, content, createTime, isSend FROM " + table
                    + " WHERE" + (needTalker ? " talker=? AND" : "")
                    + " createTime=? AND content LIKE ? LIMIT 3";
                String[] args3 = needTalker
                    ? new String[]{talker, String.valueOf(origMs + 1L), "%" + sn + "%"}
                    : new String[]{String.valueOf(origMs + 1L), "%" + sn + "%"};
                List bySn = muteSqlQuery(sql3, args3);
                if (bySn != null) {
                    for (int i = 0; i < bySn.size(); i++) {
                        Object o = bySn.get(i);
                        if (!(o instanceof Map)) continue;
                        Map er = (Map) o;
                        if (muteIsRecallTipText(muteMapStr(er, "content"))) return er;
                    }
                }
            }
        }
    } catch (Throwable e) {
        gcaLog("mute", "tipFind", 1407, "err=" + e);
    }
    return null;
}

/** 定时 SQL 判撤：按 newmsgid、提示条或时间窗核对 pending */
boolean muteCheckPendingRecalled(String talker, String sender, long msgId, long msgSvrId) {
    return muteCheckPendingRecalledDiag(talker, sender, msgId, msgSvrId, "check", false);
}

/**
 * 超时：检查该群该用户所有待撤条目，已撤的剔除。
 * 返回仍未撤回的数量（0=全部已撤）。
 */
int mutePrunePendingMsgIds(String talker, String sender) {
    List ids = muteListUserPending(talker, sender);
    if (ids.isEmpty()) return 0;
    List still = new ArrayList();
    int recalled = 0;
    for (int i = 0; i < ids.size(); i++) {
        String entry = String.valueOf(ids.get(i));
        long mid = muteEntryMsgId(entry);
        long sid = muteEntrySvrId(entry);
        if (mid <= 0L) continue;
        if (muteCheckPendingRecalledDiag(talker, sender, mid, sid, "prune", true)) {
            recalled++;
            mutePendingSnippets.remove(mutePendingKey(talker, mid));
            mutePendingKeys.remove(mutePendingKey(talker, mid));
            // SQL/定时检查确认已撤（Hook 未命中时也会走这里）
            gcaLog("mute", "recalled", 1442, "SQL确认已撤回 entry=" + entry
                + " talker=" + talker + " sender=" + sender);
        } else {
            if (sid <= 0L) {
                long looked = muteLookupMsgSvrId(talker, mid);
                if (looked > 0L) entry = mutePendingEntry(mid, looked);
            }
            still.add(entry);
        }
    }
    muteSetUserPending(talker, sender, still);
    if (recalled > 0 || MUTE_DIAG) {
        gcaLog("mute", "prune", 1453, "talker=" + talker + " sender=" + sender
            + " total=" + ids.size() + " recalled=" + recalled
            + " still=" + still.size() + " stillIds=" + muteJoinMsgIds(still));
    }
    return still.size();
}

boolean muteIsStillMember(String talker, String sender) {
    try {
        List members = getGroupMemberList(talker);
        if (members == null) return true;
        for (int i = 0; i < members.size(); i++) {
            Object m = members.get(i);
            if (m != null && sender.equals(String.valueOf(m))) return true;
        }
        return false;
    } catch (Throwable e) {
        gcaLog("mute", "kick", 1459, "getGroupMemberList err=" + e);
        return true;
    }
}

boolean muteDelMemberSubmit(String talker, String sender) {
    if (talker == null || talker.isEmpty() || sender == null || sender.isEmpty()) {
        gcaLog("mute", "kick", 1466, "empty talker/sender");
        return false;
    }
    // BeanShell：delChatroomMember 返回 void，不能 boolean ok = ...
    try {
        delChatroomMember(talker, sender);
        gcaLog("mute", "kick", 1472, "delChatroomMember(String) submitted"
            + " talker=" + talker + " sender=" + sender);
        return true;
    } catch (Throwable e1) {
        gcaLog("mute", "kick", 1476, "delChatroomMember(String) err=" + e1);
    }
    try {
        List one = new ArrayList();
        one.add(sender);
        delChatroomMember(talker, one);
        gcaLog("mute", "kick", 1482, "delChatroomMember(List) submitted"
            + " talker=" + talker + " sender=" + sender);
        return true;
    } catch (Throwable e2) {
        gcaLog("mute", "kick", 1486, "delChatroomMember(List) err=" + e2);
        return false;
    }
}

void muteVerifyRemoved(String talker, String sender, int warns, int maxWarns, long msgId) {
    final String fTalker = talker;
    final String fSender = sender;
    final int fWarns = warns;
    final int fMax = maxWarns;
    final long fMsgId = msgId;
    try {
        delay(2500L, new Runnable() {
            public void run() {
                try {
                    boolean still = muteIsStillMember(fTalker, fSender);
                    if (still) {
                        gcaLog("mute", "kick", 1503, "VERIFY_FAIL still in group talker=" + fTalker
                            + " sender=" + fSender + " warns=" + fWarns + "/" + fMax
                            + " msgId=" + fMsgId);
                    } else {
                        gcaLog("mute", "kick", 1507, "VERIFY_OK removed talker=" + fTalker
                            + " sender=" + fSender + " warns=" + fWarns + "/" + fMax
                            + " msgId=" + fMsgId);
                    }
                } catch (Throwable e) {
                    gcaLog("mute", "kick", 1512, "verify err=" + e);
                }
            }
        });
    } catch (Throwable e) {
        gcaLog("mute", "kick", 1517, "verify delay err=" + e);
    }
}

/** 等待结束仍未撤 → 累计警告 / 踢人；踢出成功后清除未撤回的 msgSvrId */
void mutePunishUnrecalled(String talker, String sender, long msgId) {
    List remain = muteListUserPending(talker, sender);
    int still = remain.size();
    String detail = "talker=" + talker + " sender=" + sender
        + " triggerMsgId=" + msgId + " still=" + still
        + " stillIds=" + muteJoinMsgIds(remain);
    if (still <= 0) {
        muteClearUserMsgIds(talker, sender);
        gcaLog("mute", "timeout", 1530, "punish skip already clear " + detail);
        return;
    }
    try {
        for (int i = 0; i < remain.size(); i++) {
            String ent = String.valueOf(remain.get(i));
            long mid = muteEntryMsgId(ent);
            long sid = muteEntrySvrId(ent);
            Map r = muteSqlGetMsgRow(talker, mid, sid);
            String rc = muteMapStr(r, "content").replace('\n', ' ');
            if (rc.length() > 80) rc = rc.substring(0, 80);
            gcaLog("mute", "timeout", 1541, "unrecalledDiag entry=" + ent
                + " type=" + muteMapStr(r, "type")
                + " createTime=" + muteMapStr(r, "createTime")
                + " snippet=" + muteGetSnippet(talker, mid)
                + " content=" + rc);
        }
    } catch (Throwable diagE) {
        gcaLog("mute", "timeout", 1548, "unrecalledDiag err=" + diagE);
    }
    gcaLog("mute", "timeout", 1550, "超时未撤回 " + detail);
    int warns = addMuteWarn(talker, sender);
    int maxWarns = getMuteMaxWarns(talker);
    if (warns >= maxWarns) {
        String kickDetail = detail + " warns=" + warns + "/" + maxWarns;
        gcaLog("mute", "kickCount", 1555, kickDetail);
        boolean submitted = muteDelMemberSubmit(talker, sender);
        if (submitted) {
            // 踢完清除未撤回的 msgId|msgSvrId（含 pendingKeys / snippets）
            muteClearUserMsgIds(talker, sender);
            resetMuteWarn(talker, sender);
            gcaLog("mute", "kick", 1561, "踢出已提交+已清未撤回msgSvrId " + kickDetail);
            muteVerifyRemoved(talker, sender, warns, maxWarns, msgId);
        } else {
            gcaLog("mute", "kick", 1564, "SUBMIT_FAIL " + kickDetail);
        }
    } else {
        gcaLog("mute", "warn", 1567, detail + " warns=" + warns + "/" + maxWarns);
    }
}

/**
 * 周期性检查：判撤只看 pending（Hook/SQL）；满 KICK_AFTER 仍未撤才罚。
 * startMs 仅用于「是否已到踢人门槛」，不用于判定是否已撤回。
 */
void muteScheduleCheck(String talker, String sender, long msgId, long startMs) {
    final String fTalker = talker;
    final String fSender = sender;
    final long fMsgId = msgId;
    final long fStart = startMs;
    final String key = mutePendingKey(talker, msgId);
    try {
        delay(muteCheckIntervalMs(), new Runnable() {
            public void run() {
                try {
                    if (!mutePendingKeys.contains(key)) return;
                    if (!isMuteEnabled(fTalker)) {
                        mutePendingKeys.remove(key);
                        gcaLog("mute", "check", 1596, "mute disabled skip talker=" + fTalker
                            + " msgId=" + fMsgId);
                        return;
                    }
                    int still = mutePrunePendingMsgIds(fTalker, fSender);
                    List remain = muteListUserPending(fTalker, fSender);
                    if (still <= 0) {
                        mutePendingKeys.remove(key);
                        muteClearUserMsgIds(fTalker, fSender);
                        gcaLog("mute", "check", 1605, "all pending recalled talker=" + fTalker
                            + " sender=" + fSender + " msgId=" + fMsgId);
                        return;
                    }
                    boolean stillMine = false;
                    for (int i = 0; i < remain.size(); i++) {
                        if (muteEntryMsgId(String.valueOf(remain.get(i))) == fMsgId) {
                            stillMine = true;
                            break;
                        }
                    }
                    if (!stillMine) {
                        mutePendingKeys.remove(key);
                        gcaLog("mute", "check", 1618, "this msg recalled early msgId=" + fMsgId
                            + " talker=" + fTalker + " sender=" + fSender);
                        return;
                    }
                    long elapsed = System.currentTimeMillis() - fStart;
                    String detail = "talker=" + fTalker + " sender=" + fSender
                        + " msgId=" + fMsgId + " elapsedMs=" + elapsed
                        + " still=" + still + " stillIds=" + muteJoinMsgIds(remain)
                        + " kickAfterSec=" + MUTE_KICK_AFTER_SEC;
                    if (elapsed >= muteKickAfterMs()) {
                        mutePendingKeys.remove(key);
                        gcaLog("mute", "timeout", 1629, "超过" + MUTE_KICK_AFTER_SEC
                            + "秒未撤回 " + detail);
                        mutePunishUnrecalled(fTalker, fSender, fMsgId);
                        return;
                    }
                    gcaLog("mute", "check", 1634, "未满踢人门槛，继续等 " + detail);
                    muteScheduleCheck(fTalker, fSender, fMsgId, fStart);
                } catch (Throwable e) {
                    gcaLog("mute", "check", 1637, "err=" + e + " msgId=" + fMsgId);
                    try {
                        mutePendingKeys.remove(key);
                        mutePunishUnrecalled(fTalker, fSender, fMsgId);
                    } catch (Throwable ignored) {}
                }
            }
        });
    } catch (Throwable e) {
        mutePendingKeys.remove(key);
        gcaLog("mute", "check", 1647, "schedule err=" + e + " msgId=" + msgId);
    }
}

/** 违规发言：记录 msgId|msgSvrId，艾特催撤；每 1 分钟查一次，满 3 分钟未撤则罚 */
void muteHandleViolation(String talker, String sender, long msgId, long msgSvrId, String content) {
    String key = mutePendingKey(talker, msgId);
    if (!mutePendingKeys.add(key)) {
        gcaLog("mute", "trigger", 1655, "already pending skip msgId=" + msgId + " talker=" + talker);
        return;
    }
    if (msgSvrId <= 0L) {
        msgSvrId = muteLookupMsgSvrId(talker, msgId);
    }
    muteAddUserPending(talker, sender, msgId, msgSvrId, content);
    List all = muteListUserPending(talker, sender);
    long startMs = System.currentTimeMillis();
    String countDetail = "talker=" + talker + " sender=" + sender
        + " msgId=" + msgId + " msgSvrId=" + msgSvrId
        + " snippetLen=" + muteGetSnippet(talker, msgId).length()
        + " pendingCount=" + all.size()
        + " pendingIds=" + muteJoinMsgIds(all)
        + " checkSec=" + MUTE_CHECK_INTERVAL_SEC
        + " kickAfterSec=" + MUTE_KICK_AFTER_SEC;
    gcaLog("mute", "remindCount", 1464, countDetail);
    try {
        int maxWarns = getMuteMaxWarns(talker);
        sendText(talker, "[AtWx=" + sender + "]\n当前为禁言状态，请及时撤回该消息；未及时撤回将累计警告，超过"
            + maxWarns + "次将被踢出群聊");
        gcaLog("mute", "remind", 1676, "催撤回已发送 " + countDetail);
    } catch (Throwable sendE) {
        gcaLog("mute", "remind", 1678, "sendText err=" + sendE + " " + countDetail);
    }
    muteScheduleCheck(talker, sender, msgId, startMs);
}

// ==================== 艾特所有人 ====================
// 群管理开关默认关闭。开启后，正文以 @所有人 开头就发送真正的 @全体，并带上后面的文字。
// @所有人 和正文之间可以没有空格，也可以有空格。已带微信艾特分隔符 U+2005 的不再重发。

String AT_ALL_MARK = "@所有人";
String atAllRecentKey = "";
long atAllRecentAt = 0L;
boolean atAllExpectPending = false;
String atAllExpectTalker = "";
String atAllExpectRest = "";
long atAllExpectUntil = 0L;

/** 去掉正文前的普通空格、全角空格和制表符，换行保留。 */
String atAllStripLeadSpace(String text) {
    if (text == null || text.isEmpty()) return "";
    int i = 0;
    while (i < text.length()) {
        char c = text.charAt(i);
        if (c == ' ' || c == '\u3000' || c == '\t') i++;
        else break;
    }
    return text.substring(i);
}

boolean atAllHandleCommand(Object data) {
    try {
        if (data == null) return false;
        if (!data.isGroupChat() || !data.isText()) return false;
        String talker = data.getTalker();
        if (talker == null || talker.isEmpty()) return false;
        if (!talker.endsWith("@chatroom") && !talker.endsWith("@im.chatroom")) return false;
        if (!isAtAllEnabled(talker)) return false;

        String content = data.getContent();
        if (content == null) content = "";
        String sender = "";
        try { sender = data.getSendTalker(); } catch (Throwable ignored) {}
        if (sender != null) sender = fwdStripInvisible(sender);
        boolean senderMissing = sender == null || sender.isEmpty() || sender.equals(talker);
        if (senderMissing) {
            String prefixSender = fwdPrefixSender(content);
            if (prefixSender != null && !prefixSender.isEmpty()) sender = prefixSender;
        }
        if (sender != null && !sender.isEmpty()) {
            String prefixCrlf = sender + ":\r\n";
            String prefixLf = sender + ":\n";
            if (content.startsWith(prefixCrlf)) content = content.substring(prefixCrlf.length());
            else if (content.startsWith(prefixLf)) content = content.substring(prefixLf.length());
        }
        content = content.trim();
        if (!content.startsWith(AT_ALL_MARK)) return false;

        String rest = content.substring(AT_ALL_MARK.length());
        boolean selfSend = false;
        try { selfSend = data.isSend(); } catch (Throwable ignored) {}
        long now = System.currentTimeMillis();
        // 微信真实 @全体 的展示是 @所有人 + U+2005。这是已发出的艾特，不能再发一次。
        if (rest.length() > 0 && rest.charAt(0) == (char) 0x2005) {
            String mentionRest = atAllStripLeadSpace(rest.substring(1));
            if (selfSend && atAllExpectPending && talker.equals(atAllExpectTalker)
                && mentionRest.equals(atAllExpectRest) && now <= atAllExpectUntil) {
                atAllExpectPending = false;
                gcaLog("at_all", "skipEcho", 1798, "talker=" + talker
                    + " sender=" + sender + " restLen=" + mentionRest.length());
            }
            return false;
        }
        rest = atAllStripLeadSpace(rest);

        long msgId = 0L;
        try { msgId = muteToLongId(data.getMsgId()); } catch (Throwable ignored) {}
        String dedupeKey = talker + "|" + msgId + "|" + sender;
        if (dedupeKey.equals(atAllRecentKey) && now - atAllRecentAt < 15000L) {
            gcaLog("at_all", "skipDup", 1809, "talker=" + talker
                + " msgId=" + msgId + " sender=" + sender);
            return true;
        }
        // 自己发出的 @全体 若回传时丢掉了分隔符，只吞掉紧接着的那一条。
        if (selfSend && atAllExpectPending && talker.equals(atAllExpectTalker)
            && rest.equals(atAllExpectRest) && now <= atAllExpectUntil) {
            atAllExpectPending = false;
            atAllRecentKey = dedupeKey;
            atAllRecentAt = now;
            gcaLog("at_all", "skipEcho", 1819, "talker=" + talker
                + " msgId=" + msgId + " sender=" + sender + " restLen=" + rest.length());
            return true;
        }

        String payload = "[AtWx=notify@all]";
        if (rest.length() > 0) payload = payload + rest;
        atAllExpectPending = true;
        atAllExpectTalker = talker;
        atAllExpectRest = rest;
        atAllExpectUntil = now + 8000L;
        atAllRecentKey = dedupeKey;
        atAllRecentAt = now;
        sendText(talker, payload);
        gcaLog("at_all", "send", 1833, "talker=" + talker
            + " msgId=" + msgId + " sender=" + sender + " restLen=" + rest.length());
        return true;
    } catch (Throwable e) {
        gcaLog("at_all", "err", 1837, "err=" + e);
        return false;
    }
}

// ==================== Message Handling ====================

void onHandleMsg(Object data) {
    try {
        if (data == null) return;
        final Object msg = data;
        if (gcaMsgWorkerPool != null) {
            try {
                gcaMsgWorkerPool.execute(new Runnable() {
                    public void run() {
                        try {
                            gcaHandleMsgHeavy(msg);
                        } catch (Throwable e) {
                            gcaLog("main", "onHandleMsg", 225, "worker error: " + e);
                        }
                    }
                });
                return;
            } catch (Throwable e) {
                gcaLog("main", "onHandleMsg", 231, "submit error, fallback sync: " + e);
            }
        }
        gcaHandleMsgHeavy(msg);
    } catch (Throwable e) {
        gcaLog("main", "onHandleMsg", 236, "error: " + e);
    }
}

void gcaHandleMsgHeavy(Object data) {
    try {
        if (data == null) return;

        String talker = data.getTalker();
        if (talker == null) return;

        // 语录截图 / 表情合成：语录需全局总开关；表情合成自己发的始终触发，他人需群开关
        try {
            if (data.isQuote()) {
                boolean isSelf = data.isSend();
                boolean inGroup = data.isGroupChat();

                boolean qeRun = isSelf || (inGroup && isQuoteEmojiEnabled(talker));
                if (qeRun) {
                    try {
                        iqfkOnHandleMsgGroupChat(data);
                    } catch (Throwable qee) {
                        gcaLog("main", "iqfk_quote", 256, "err=" + qee);
                    }
                }

                boolean qsRun = isQuoteSsGlobalEnabled()
                    && (isSelf || (inGroup && isQuoteSsEnabled(talker)));
                if (qsRun) {
                    try {
                        quoteScreenshotHandle(data);
                    } catch (Throwable qse) {
                        gcaLog("main", "quote_screenshot", 265, "err=" + qse);
                    }
                }
            }
        } catch (Throwable qDispatchE) {
            gcaLog("main", "quote_dispatch", 269, "err=" + qDispatchE);
        }

        // 禁言：对齐宿主防撤回，用 newmsgid/msgSvrId observe（放在 isSend 前）
        try {
            if (talker.endsWith("@chatroom") && isMuteEnabled(talker)) {
                muteObservePossibleRevoke(data, talker);
            }
        } catch (Throwable obsE) {
            gcaLog("mute", "observe", 1816, "dispatch err=" + obsE);
        }

        // 艾特所有人：开关开启且正文以 @所有人 开头时 @全体，并带上后续文字
        try {
            if (atAllHandleCommand(data)) return;
        } catch (Throwable atAllE) {
            gcaLog("at_all", "dispatch", 1919, "err=" + atAllE);
        }

        if (data.isSend()) return;

        boolean isGroup = data.isGroupChat();
        boolean isText = data.isText();
        String content = data.getContent();
        if (content == null) content = "";
        String sendTalkerRaw = data.getSendTalker();
        if (sendTalkerRaw != null) sendTalkerRaw = fwdStripInvisible(sendTalkerRaw);
        if (isGroup) {
            boolean senderMissing = sendTalkerRaw == null || sendTalkerRaw.isEmpty()
                || sendTalkerRaw.equals(talker);
            if (senderMissing) {
                String prefixSender = fwdPrefixSender(content);
                if (!prefixSender.isEmpty()) {
                    gcaLog("main", "senderRecover", 1823, "talker=" + talker + " sender=" + prefixSender);
                    sendTalkerRaw = prefixSender;
                }
            }
            if (sendTalkerRaw != null && !sendTalkerRaw.isEmpty()) {
                String prefixCrlf = sendTalkerRaw + ":\r\n";
                String prefixLf = sendTalkerRaw + ":\n";
                if (content.startsWith(prefixCrlf)) content = content.substring(prefixCrlf.length());
                else if (content.startsWith(prefixLf)) content = content.substring(prefixLf.length());
            }
        }
        content = content.trim();

        boolean isSystemMsg = false;
        try {
            isSystemMsg = data.isSystem();
        } catch (Throwable sysE) {
            gcaLog("main", "isSystem", 1825, "err=" + sysE);
        }

        // type=49 入群邀请 sysmsgtemplate：不当系统消息，但也不转发、不进禁言
        if (fwdIsInviteSysmsg(data, content)) {
            fwdLogSkipInvite(data, talker, sendTalkerRaw, content, 1830);
            return;
        }
        // 拍一拍：不转发、不进禁言
        if (fwdIsPat(data)) {
            fwdLogSkipPat(data, talker, sendTalkerRaw, 1835);
            return;
        }

        if (!isGroup) {
            if (isText && !content.isEmpty()) {
                try {
                    if (autoJoinHandlePrivateText(talker, content)) {
                        gcaLog("auto_join", "dispatch", 1832, "handled talker=" + talker);
                        return;
                    }
                } catch (Throwable ajE) {
                    gcaLog("auto_join", "dispatch", 1836, "err=" + ajE + " talker=" + talker);
                }
            }
            if (crIsChatRecordXml(content)) {
                if (!isSystemMsg) {
                    forwardHandleNonText(data, talker, content, sendTalkerRaw, data.isImage());
                }
            } else if (isText && !content.isEmpty()) {
                if (isPrivateLinkConvertEnabled() && containsConvertDomain(content)) {
                    gcaLog("linkConvert", "trigger", 288, "path=privateLinkConvert talker=" + talker + " contentLen=" + content.length());
                    try {
                        convertLink(talker, content);
                    } catch (Throwable e) {
                        gcaLog("linkConvert", "trigger", 292, "path=privateLinkConvert error: " + e);
                    }
                }
                forwardHandleText(talker, content, sendTalkerRaw, isSystemMsg);
            } else if (!isText) {
                if (!isSystemMsg) {
                    forwardHandleNonText(data, talker, content, sendTalkerRaw, data.isImage());
                }
            }
            return;
        }

        // 禁言：非撤回形态的违规发言 → 记录 msgId|msgSvrId + 催撤回
        // 不用 data.isRecalled()：催撤文案含「撤回」会被宿主误判
        if (talker.endsWith("@chatroom") && isMuteEnabled(talker) && !isSystemMsg
            && !muteLooksLikeRecallEvent(data)
            && muteIsRecordableSender(talker, sendTalkerRaw)) {
            long msgId = 0L;
            long msgSvrId = 0L;
            try { msgId = muteToLongId(data.getMsgId()); } catch (Throwable ignored) {}
            try { msgSvrId = muteToLongId(data.getMsgSvrId()); } catch (Throwable ignored) {}
            muteHandleViolation(talker, sendTalkerRaw, msgId, msgSvrId, content);
            return;
        }

        if (!isText) {
            if (!isSystemMsg) {
                forwardHandleNonText(data, talker, content, sendTalkerRaw, data.isImage());
            }
            return;
        }

        if (content.isEmpty()) return;

        if (isLinkMonitorEnabled(talker) && containsConvertDomain(content)) {
            Set linkWl = getLinkMonitorWhitelist(talker);
            boolean whitelisted = sendTalkerRaw != null && !sendTalkerRaw.isEmpty() && linkWl.contains(sendTalkerRaw);
            gcaLog("linkConvert", "trigger", 340, "path=linkMonitor talker=" + talker + " sender=" + sendTalkerRaw + " whitelisted=" + whitelisted + " contentLen=" + content.length());
            if (!whitelisted) {
                try {
                    convertLink(talker, content);
                } catch (Throwable e) {
                    gcaLog("linkConvert", "trigger", 345, "convertLink error: " + e);
                }
            }
        }

        Set taskIds = getTaskIds();
        if (!taskIds.isEmpty()) {
            List sortedIds = new ArrayList(taskIds);
            Collections.sort(sortedIds);

            for (Object idObj : sortedIds) {
                String id = (String) idObj;
                if (!isTaskEnabled(id)) continue;

                Set keywords = getTaskKeywords(id);
                if (keywords.isEmpty()) continue;

                Set wl = getTaskWhitelist(id);
                if (wl.isEmpty() || !wl.contains(talker)) continue;

                Set userWl = getTaskUserWhitelist(id);
                if (!userWl.isEmpty() && (sendTalkerRaw == null || !userWl.contains(sendTalkerRaw))) {
                    gcaLog("auto_reply", "userWlSkip", 365, "task=" + id + " sendTalker=" + sendTalkerRaw);
                    continue;
                }

                String mode = getTaskMatchMode(id);
                boolean matched;

                if ("OR".equals(mode)) {
                    matched = false;
                    for (Object kwObj : keywords) {
                        if (content.contains((String) kwObj)) {
                            matched = true;
                            break;
                        }
                    }
                } else {
                    matched = true;
                    for (Object kwObj : keywords) {
                        if (!content.contains((String) kwObj)) {
                            matched = false;
                            break;
                        }
                    }
                }

                if (matched) {
                    sendText(talker, getTaskReply(id));
                    String notifyPerson = getTaskNotifyPerson(id);
                    if (!notifyPerson.isEmpty()) {
                        String senderName = sendTalkerRaw;
                        if (senderName == null || senderName.isEmpty()) senderName = "未知";
                        String notifyMsg = "[AtWx=" + notifyPerson + "]" +
                            "\n【关键词匹配通知 - 任务#" + id + "】" +
                            "\n来源群: " + safeGroupName(talker) +
                            "\n发送人: " + senderName +
                            "\n消息内容: " + content;
                        sendText(getNotifyGroup(), notifyMsg);
                    }
                    gcaLog("auto_reply", "hit", 398, "task=" + id + " talker=" + talker);
                    break;
                }
            }
        }

        forwardHandleText(talker, content, sendTalkerRaw, isSystemMsg);
    } catch (Throwable e) {
        gcaLog("main", "gcaHandleMsgHeavy", 406, "error: " + e);
    }
}

// ==================== Member Change ====================

void onMemberChange(String type, String groupWxid, String userWxid, String userName) {
    try {
        if (groupWxid == null || groupWxid.isEmpty()) return;
        if (userName == null || userName.isEmpty()) {
            try { userName = getFriendName(userWxid, groupWxid); } catch (Throwable e) {}
        }
        if (userName == null || userName.isEmpty()) {
            try { userName = getFriendName(userWxid); } catch (Throwable e) {}
        }
        if (userName == null || userName.isEmpty()) userName = userWxid;

        if ("join".equals(type)) {
            if (isWelcomeEnabled(groupWxid)) {
                String welcomeMsg = getWelcomeMsg(groupWxid);
                if (userWxid != null && !userWxid.isEmpty()) {
                    sendText(groupWxid, "[AtWx=" + userWxid + "]\n" + welcomeMsg);
                }
            }
        } else if ("left".equals(type)) {
            if (isLeaveNotifyEnabled(groupWxid)) {
                String leaveMsg = getLeaveMsg(groupWxid).replace("{name}", userName);
                if (userWxid != null && !userWxid.isEmpty()) {
                    sendText(groupWxid, "【退群通知】\n" + "[AtWx=" + userWxid + "]\n" + leaveMsg);
                } else {
                    sendText(groupWxid, leaveMsg);
                }
            }
        }
    } catch (Throwable e) {
        gcaLog("main", "onMemberChange", 443, "error: " + e);
    }
}

// ==================== New Friend ====================

void onNewFriend(String wxid, String ticket, int scene) {
    try {
        autoJoinOnNewFriend(wxid, ticket, scene);
    } catch (Throwable e) {
        gcaLog("main", "onNewFriend", 2004, "err=" + e + " wxid=" + wxid + " scene=" + scene);
    }
}

// ==================== Send Button ====================

boolean onClickSendBtn(String content) {
    try {
        if (content == null) return false;
        content = content.trim();
        if (!"#群聊助手面板".equals(content)) return false;

        String currentTalker = "";
        try { currentTalker = getTargetTalker(); } catch (Throwable e) {}
        try {
            showAssistantUI(getTopActivity(), currentTalker);
        } catch (Throwable e) {
            toast("无法打开面板");
        }
        return true;
    } catch (Throwable e) {
        gcaLog("main", "onClickSendBtn", 463, "error: " + e);
    }
    return false;
}

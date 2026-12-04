import java.util.Calendar;
import java.util.HashSet;
import java.util.TimeZone;

// ==================== 统计公告 ====================

void rmLog(String action, int line, String detail) {
    StringBuilder sb = new StringBuilder();
    sb.append("[统计公告]");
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

boolean rmIsGroupTalker(String talker) {
    return talker != null && talker.indexOf("@chatroom") >= 0;
}

/** yyyymmdd -> 当天 00:00:00（上海时区）毫秒；非法返回 -1 */
long rmDayStartMs(String yyyymmdd) {
    if (yyyymmdd == null || yyyymmdd.length() != 8) return -1L;
    for (int i = 0; i < 8; i++) {
        char c = yyyymmdd.charAt(i);
        if (c < '0' || c > '9') return -1L;
    }
    try {
        int y = Integer.parseInt(yyyymmdd.substring(0, 4));
        int m = Integer.parseInt(yyyymmdd.substring(4, 6));
        int d = Integer.parseInt(yyyymmdd.substring(6, 8));
        Calendar cal = Calendar.getInstance(TimeZone.getTimeZone("Asia/Shanghai"));
        cal.setLenient(false);
        cal.set(Calendar.YEAR, y);
        cal.set(Calendar.MONTH, m - 1);
        cal.set(Calendar.DAY_OF_MONTH, d);
        cal.set(Calendar.HOUR_OF_DAY, 0);
        cal.set(Calendar.MINUTE, 0);
        cal.set(Calendar.SECOND, 0);
        cal.set(Calendar.MILLISECOND, 0);
        return cal.getTimeInMillis();
    } catch (Throwable e) {
        return -1L;
    }
}

long rmYesterdayStartMs() {
    Calendar cal = Calendar.getInstance(TimeZone.getTimeZone("Asia/Shanghai"));
    cal.set(Calendar.HOUR_OF_DAY, 0);
    cal.set(Calendar.MINUTE, 0);
    cal.set(Calendar.SECOND, 0);
    cal.set(Calendar.MILLISECOND, 0);
    cal.add(Calendar.DAY_OF_MONTH, -1);
    return cal.getTimeInMillis();
}

String rmFormatYmd(long ms) {
    Calendar cal = Calendar.getInstance(TimeZone.getTimeZone("Asia/Shanghai"));
    cal.setTimeInMillis(ms);
    int y = cal.get(Calendar.YEAR);
    int m = cal.get(Calendar.MONTH) + 1;
    int d = cal.get(Calendar.DAY_OF_MONTH);
    return "" + y
            + (m < 10 ? "0" : "") + m
            + (d < 10 ? "0" : "") + d;
}

String rmRowStr(Map row, String key) {
    if (row == null || key == null) return "";
    Object v = null;
    try { v = row.get(key); } catch (Throwable e) {}
    if (v == null) {
        try {
            for (Object k : row.keySet()) {
                if (k != null && key.equalsIgnoreCase(String.valueOf(k))) {
                    v = row.get(k);
                    break;
                }
            }
        } catch (Throwable e) {}
    }
    return v == null ? "" : String.valueOf(v);
}

boolean rmIsUsableTable(String table) {
    if (table == null) return false;
    table = table.trim();
    if (table.isEmpty()) return false;
    for (int i = 0; i < table.length(); i++) {
        char c = table.charAt(i);
        if (!(c >= 'a' && c <= 'z')
                && !(c >= 'A' && c <= 'Z')
                && !(c >= '0' && c <= '9')
                && c != '_') {
            return false;
        }
    }
    return true;
}

String rmResolveMsgTable(Object database, String talker) {
    String table = "";
    try {
        table = database.messageTableForTalker(talker);
    } catch (Throwable e) {
        rmLog("sql", 110, "messageTableForTalker 异常 err=" + e);
    }
    if (rmIsUsableTable(table)) return table;
    return "message";
}

/**
 * SQL：按时间 + type(10000/10002) 过滤，不限制条数。
 * queryHistoryMsg 在模块内硬限制最多 200，所以改走数据库。
 */
List rmSqlQuerySystemMsgs(String talker, long startMs, long endMs) {
    Object database = getDatabaseApi();
    if (database == null || !database.isAvailable()) {
        throw new IllegalStateException("微信数据库尚未就绪");
    }
    String table = rmResolveMsgTable(database, talker);
    long startSec = startMs > 100000000000L ? startMs / 1000L : startMs;
    long endSec = endMs > 100000000000L ? endMs / 1000L : endMs;

    boolean needTalker = "message".equals(table);
    String sql = "SELECT msgId, type, createTime, talker, content, isSend FROM " + table
            + " WHERE"
            + (needTalker ? " talker=? AND" : "")
            + " (type=10000 OR type=10002 OR (type & 65535)=10000 OR (type & 65535)=10002)"
            + " AND ((createTime>=? AND createTime<?) OR (createTime>=? AND createTime<?))"
            + " ORDER BY createTime ASC, msgId ASC";

    String[] args = needTalker
            ? new String[]{
                talker,
                String.valueOf(startMs), String.valueOf(endMs),
                String.valueOf(startSec), String.valueOf(endSec)
            }
            : new String[]{
                String.valueOf(startMs), String.valueOf(endMs),
                String.valueOf(startSec), String.valueOf(endSec)
            };

    rmLog("sql", 145, "table=" + table + " sql=" + sql
            + " startMs=" + startMs + " endMs=" + endMs
            + " startSec=" + startSec + " endSec=" + endSec);
    List rows = database.query(sql, args);
    rmLog("sql", 148, "rows=" + (rows == null ? 0 : rows.size()));
    return rows;
}

boolean rmIsValidMemberWxid(String wxid) {
    if (wxid == null) return false;
    wxid = wxid.trim();
    if (wxid.isEmpty()) return false;
    if (wxid.indexOf("@chatroom") >= 0) return false;
    if (wxid.indexOf("roomannouncement") >= 0) return false;
    if (wxid.indexOf("@app") >= 0) return false;
    return true;
}

String rmStripXmlTags(String s) {
    if (s == null || s.isEmpty()) return "";
    StringBuilder sb = new StringBuilder();
    boolean inTag = false;
    for (int i = 0; i < s.length(); i++) {
        char c = s.charAt(i);
        if (c == '<') {
            inTag = true;
            continue;
        }
        if (c == '>') {
            inTag = false;
            continue;
        }
        if (!inTag) sb.append(c);
    }
    return sb.toString().trim();
}

String rmExtractUsernameFromText(String text) {
    if (text == null || text.isEmpty()) return "";
    int idx = 0;
    while (idx < text.length()) {
        int p = text.indexOf("username=", idx);
        if (p < 0) break;
        int start = p + 9;
        int end = start;
        while (end < text.length()) {
            char c = text.charAt(end);
            if (c == '&' || c == '"' || c == '\'' || c == ' ' || c == '<' || c == '>' || c == '/') break;
            end++;
        }
        String u = text.substring(start, end).trim();
        if (rmIsValidMemberWxid(u)) return u;
        idx = end > start ? end : p + 9;
    }
    String key = "weixin://contacts/profile/";
    int p2 = text.indexOf(key);
    if (p2 >= 0) {
        int start = p2 + key.length();
        int end = start;
        while (end < text.length()) {
            char c = text.charAt(end);
            if (c == '&' || c == '"' || c == '\'' || c == ' ' || c == '<' || c == '>' || c == '/') break;
            end++;
        }
        String u = text.substring(start, end).trim();
        if (rmIsValidMemberWxid(u)) return u;
    }
    return "";
}

/**
 * completer：从 content「完成了」前解析 username / 昵称。
 * SQL 行没有可用成员 sendTalker（多为群 ID），以 content 为准。
 */
String rmResolveCompleterId(String content) {
    if (content == null) content = "";
    int doneIdx = content.indexOf("完成了");
    String head = doneIdx > 0 ? content.substring(0, doneIdx) : content;
    String fromHead = rmExtractUsernameFromText(head);
    if (rmIsValidMemberWxid(fromHead)) return fromHead;
    String fromAll = rmExtractUsernameFromText(content);
    if (rmIsValidMemberWxid(fromAll)) return fromAll;
    String name = rmStripXmlTags(head);
    if (name != null) name = name.trim();
    if (name != null && !name.isEmpty()) return "name:" + name;
    return "";
}

boolean rmMatchAnnounceDone(String content) {
    if (content == null || content.isEmpty()) return false;
    return content.indexOf("完成了") >= 0 && content.indexOf("群公告") >= 0;
}

void rmStatAnnounce(String talker, String dateYmd) {
    try {
        if (!rmIsGroupTalker(talker)) {
            rmLog("stat", 230, "非群聊 talker=" + talker);
            toast("请在群聊中使用统计公告");
            return;
        }

        long startMs;
        long endMs;
        String usedYmd;
        if (dateYmd != null && !dateYmd.isEmpty()) {
            startMs = rmDayStartMs(dateYmd);
            if (startMs < 0L) {
                rmLog("stat", 240, "日期非法 date=" + dateYmd);
                toast("日期格式错误，请用 yyyymmdd");
                return;
            }
            usedYmd = dateYmd;
            endMs = System.currentTimeMillis();
        } else {
            startMs = rmYesterdayStartMs();
            usedYmd = rmFormatYmd(startMs);
            endMs = System.currentTimeMillis();
        }

        rmLog("stat", 251, "talker=" + talker + " date=" + usedYmd
                + " startMs=" + startMs + " endMs=" + endMs);

        List rows = rmSqlQuerySystemMsgs(talker, startMs, endMs);
        int rowCount = rows == null ? 0 : rows.size();

        HashSet doneSet = new HashSet();
        int matched = 0;
        for (int i = 0; i < rowCount; i++) {
            Map row = (Map) rows.get(i);
            String content = rmRowStr(row, "content");
            if (!rmMatchAnnounceDone(content)) continue;

            matched++;
            String completer = rmResolveCompleterId(content);
            if (completer == null || completer.isEmpty()) {
                rmLog("stat", 266, "无 completer msgId=" + rmRowStr(row, "msgId")
                        + " content=" + content);
                continue;
            }
            doneSet.add(completer);
            rmLog("stat", 271, "hit completer=" + completer
                    + " msgId=" + rmRowStr(row, "msgId")
                    + " type=" + rmRowStr(row, "type")
                    + " createTime=" + rmRowStr(row, "createTime"));
        }

        int doneCount = doneSet.size();
        StringBuilder nameList = new StringBuilder();
        int nameIdx = 0;
        for (Object item : doneSet) {
            nameIdx++;
            if (nameList.length() > 0) nameList.append(", ");
            nameList.append(item);
            rmLog("list", 282, "completer[" + nameIdx + "/" + doneCount + "]=" + item);
        }
        rmLog("list", 284, "completer名单 count=" + doneCount + " list=" + nameList.toString());

        int memberCount = 0;
        try {
            memberCount = getGroupMemberCount(talker);
        } catch (Throwable e) {
            rmLog("stat", 290, "getGroupMemberCount 异常 err=" + e);
        }
        if (memberCount < 0) memberCount = 0;

        int undoneCount = memberCount - doneCount;
        if (undoneCount < 0) undoneCount = 0;

        String result = "【公告统计】" + usedYmd
                + "\n群人数：" + memberCount
                + "\n已完成：" + doneCount
                + "\n未完成：" + undoneCount;

        rmLog("stat", 302, "sqlRows=" + rowCount + " matched=" + matched
                + " completerN=" + doneCount
                + " member=" + memberCount + " undone=" + undoneCount
                + " " + result.replace("\n", " "));

        sendText(talker, result);
        toast("已发送统计");
    } catch (Throwable e) {
        rmLog("stat", 310, "异常 talker=" + talker + " err=" + e);
        toast("统计公告失败");
    }
}

/** null=非本命令；[0]=日期；[1]=bad 日期非法 */
String[] rmParseCommand(String text) {
    if (text == null) return null;
    text = text.trim();
    if (text.isEmpty()) return null;
    if ("统计公告".equals(text)) return new String[]{"", ""};
    if (text.startsWith("统计公告")) {
        String rest = text.substring("统计公告".length()).trim();
        if (rest.isEmpty()) return new String[]{"", ""};
        if (rest.length() == 8) {
            for (int i = 0; i < 8; i++) {
                char c = rest.charAt(i);
                if (c < '0' || c > '9') return new String[]{"", "bad"};
            }
            return new String[]{rest, ""};
        }
        return new String[]{"", "bad"};
    }
    return null;
}

void onLoad() {
    rmLog("onLoad", 305, "插件已加载");
}

void onUnload() {
    rmLog("onUnload", 309, "插件已卸载");
}

boolean onClickSendBtn(String text) {
    try {
        String[] parsed = rmParseCommand(text);
        if (parsed == null) return false;
        if ("bad".equals(parsed[1])) {
            toast("日期格式错误，请用：统计公告 或 统计公告 yyyymmdd");
            return true;
        }

        final String dateYmd = parsed[0];
        String currentTalker = "";
        try {
            currentTalker = getTargetTalker();
        } catch (Throwable e) {
            rmLog("onClickSendBtn", 325, "getTargetTalker 异常 err=" + e);
        }
        if (currentTalker == null) currentTalker = "";
        final String talker = currentTalker;

        rmLog("onClickSendBtn", 330, "触发 talker=" + talker + " date=" + dateYmd);
        new Thread(new Runnable() {
            public void run() {
                rmStatAnnounce(talker, dateYmd);
            }
        }).start();
        return true;
    } catch (Throwable e) {
        rmLog("onClickSendBtn", 339, "error: " + e);
    }
    return false;
}

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.HashMap;
import java.util.Set;

// 活动配置、发生时间、待发送记录。

String AR_PREFIX = "ar_";
int AR_ADVANCE_MAX = 10080;
long arEmptyLogAt = 0;

String ark(String key) {
    return AR_PREFIX + key;
}

void arLog(String module, String action, int line, String detail) {
    StringBuilder sb = new StringBuilder();
    sb.append("[活动提醒]");
    if (module != null && module.length() > 0) {
        sb.append("[").append(module).append("]");
    }
    if (action != null && action.length() > 0) {
        sb.append("[").append(action).append("]");
    }
    sb.append(" t=").append(System.currentTimeMillis());
    sb.append(" line=").append(line);
    if (detail != null && detail.length() > 0) {
        sb.append(" ").append(detail);
    }
    log(sb.toString());
}

String arTrim(String s) {
    if (s == null) return "";
    return s.trim();
}

String arTwo(int n) {
    if (n < 0) n = 0;
    if (n < 10) return "0" + n;
    return String.valueOf(n);
}

String arFmt(long ms, String pattern) {
    try {
        return new SimpleDateFormat(pattern).format(new Date(ms));
    } catch (Throwable e) {
        return "";
    }
}

int arParseBound(String raw, int min, int max) {
    String s = arTrim(raw);
    if (s.length() == 0) return -1;
    try {
        int n = Integer.parseInt(s);
        if (n < min || n > max) return -1;
        return n;
    } catch (Throwable e) {
        return -1;
    }
}

String arNormNumCsv(String raw, int min, int max) {
    Set hit = new HashSet();
    String s = arTrim(raw);
    if (s.length() == 0) return "";
    s = s.replace("，", ",").replace("、", ",").replace(" ", ",")
        .replace(";", ",").replace("；", ",").replace("\n", ",");
    String[] parts = s.split(",");
    for (int i = 0; i < parts.length; i++) {
        int n = arParseBound(parts[i], min, max);
        if (n >= min) hit.add(String.valueOf(n));
    }
    StringBuilder sb = new StringBuilder();
    for (int n = min; n <= max; n++) {
        if (!hit.contains(String.valueOf(n))) continue;
        if (sb.length() > 0) sb.append(",");
        sb.append(n);
    }
    return sb.toString();
}

boolean arHasNum(String csv, int n) {
    if (csv == null || csv.length() == 0) return false;
    String[] parts = csv.split(",");
    String expect = String.valueOf(n);
    for (int i = 0; i < parts.length; i++) {
        if (expect.equals(parts[i].trim())) return true;
    }
    return false;
}

String arNormDate(String raw) {
    String s = arTrim(raw).replace("/", "-").replace(".", "-");
    if (s.length() == 0) return "";
    String[] p = s.split("-");
    if (p.length != 3) return "";
    try {
        int y = Integer.parseInt(p[0].trim());
        int m = Integer.parseInt(p[1].trim());
        int d = Integer.parseInt(p[2].trim());
        if (y < 2000 || y > 2100) return "";
        Calendar c = Calendar.getInstance();
        c.setLenient(false);
        c.set(Calendar.YEAR, y);
        c.set(Calendar.MONTH, m - 1);
        c.set(Calendar.DAY_OF_MONTH, d);
        c.set(Calendar.HOUR_OF_DAY, 0);
        c.set(Calendar.MINUTE, 0);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        c.get(Calendar.DAY_OF_MONTH);
        return new SimpleDateFormat("yyyy-MM-dd").format(c.getTime());
    } catch (Throwable e) {
        return "";
    }
}

String arTarget() {
    return arTrim(getString(ark("target"), ""));
}

int arDigestHour() {
    int h = getInt(ark("digest_hour"), 8);
    if (h < 0 || h > 23) return 8;
    return h;
}

int arDigestMinute() {
    int m = getInt(ark("digest_minute"), 0);
    if (m < 0 || m > 59) return 0;
    return m;
}

int arAdvanceMin() {
    int n = getInt(ark("advance"), 30);
    if (n < 0) return 0;
    if (n > AR_ADVANCE_MAX) return AR_ADVANCE_MAX;
    return n;
}

String arSaveNotify(String target, int hour, int minute, int advance) {
    if (hour < 0 || hour > 23 || minute < 0 || minute > 59) return "请填写正确的定时小时和分钟";
    if (advance < 0 || advance > AR_ADVANCE_MAX) return "提前分钟需在 0 到 10080 之间";
    synchronized (arLock) {
        putString(ark("target"), arTrim(target));
        putInt(ark("digest_hour"), hour);
        putInt(ark("digest_minute"), minute);
        putInt(ark("advance"), advance);
        arLog("store.java", "saveNotify", 157, "target=" + arTrim(target) + " digest=" + arTwo(hour) + ":" + arTwo(minute) + " advance=" + advance);
    }
    return "已保存";
}

Set arItemIds() {
    Set ids = getStringSet(ark("ids"), null);
    return ids != null ? new LinkedHashSet(ids) : new LinkedHashSet();
}

List arSortedItemIds() {
    List sorted = new ArrayList(arItemIds());
    for (int i = 0; i < sorted.size(); i++) {
        for (int j = i + 1; j < sorted.size(); j++) {
            long a = 0;
            long b = 0;
            try {
                a = Long.parseLong(String.valueOf(sorted.get(i)));
            } catch (Throwable e) {}
            try {
                b = Long.parseLong(String.valueOf(sorted.get(j)));
            } catch (Throwable e) {}
            if (a > b) {
                Object tmp = sorted.get(i);
                sorted.set(i, sorted.get(j));
                sorted.set(j, tmp);
            }
        }
    }
    return sorted;
}

String arItemContent(String id) {
    return arTrim(getString(ark("item_" + id + "_content"), ""));
}

String arItemPath(String id) {
    return arTrim(getString(ark("item_" + id + "_path"), ""));
}

String arItemCycle(String id) {
    String c = arTrim(getString(ark("item_" + id + "_cycle"), "day"));
    if ("week".equals(c) || "month".equals(c) || "once".equals(c)) return c;
    return "day";
}

int arItemHour(String id) {
    int h = getInt(ark("item_" + id + "_hour"), 9);
    if (h < 0 || h > 23) return 9;
    return h;
}

int arItemMinute(String id) {
    int m = getInt(ark("item_" + id + "_minute"), 0);
    if (m < 0 || m > 59) return 0;
    return m;
}

String arItemWeekdays(String id) {
    return arNormNumCsv(getString(ark("item_" + id + "_week"), ""), 1, 7);
}

String arItemMonthDays(String id) {
    return arNormNumCsv(getString(ark("item_" + id + "_month"), ""), 1, 31);
}

String arItemDate(String id) {
    return arNormDate(getString(ark("item_" + id + "_date"), ""));
}

String arWeekText(Set weekSel) {
    String[] names = new String[] {"", "周一", "周二", "周三", "周四", "周五", "周六", "周日"};
    StringBuilder sb = new StringBuilder();
    if (weekSel == null) return "未选择";
    for (int i = 1; i <= 7; i++) {
        if (!weekSel.contains(String.valueOf(i))) continue;
        if (sb.length() > 0) sb.append("、");
        sb.append(names[i]);
    }
    if (sb.length() == 0) return "未选择";
    return sb.toString();
}

String arWeekShort(String csv) {
    String[] names = new String[] {"", "一", "二", "三", "四", "五", "六", "日"};
    StringBuilder sb = new StringBuilder();
    for (int i = 1; i <= 7; i++) {
        if (!arHasNum(csv, i)) continue;
        sb.append(names[i]);
    }
    if (sb.length() == 0) return "未选";
    return sb.toString();
}

String arItemSummary(String id) {
    String cycle = arItemCycle(id);
    String hm = arTwo(arItemHour(id)) + ":" + arTwo(arItemMinute(id));
    String cycleLabel = "";
    if ("week".equals(cycle)) cycleLabel = "每周" + arWeekShort(arItemWeekdays(id)) + " " + hm;
    else if ("month".equals(cycle)) cycleLabel = "每月" + arItemMonthDays(id) + "日 " + hm;
    else if ("once".equals(cycle)) cycleLabel = arItemDate(id) + " " + hm;
    else cycleLabel = "每天 " + hm;
    String content = arItemContent(id);
    if (content.length() > 16) content = content.substring(0, 16) + "…";
    return cycleLabel + " " + content;
}

String arSaveItem(String editId, String content, String path, String cycle, int hour, int minute, String weekdays, String monthDays, String date) {
    content = arTrim(content);
    if (content.length() == 0) return "请填写活动内容";
    if (content.length() > 500) return "活动内容过长";
    path = arTrim(path);
    if (path.length() > 500) return "路径或应用过长";
    if (hour < 0 || hour > 23 || minute < 0 || minute > 59) return "请填写正确的小时和分钟";
    if ("week".equals(cycle)) {
        weekdays = arNormNumCsv(weekdays, 1, 7);
        if (weekdays.length() == 0) return "请选择周几";
        monthDays = "";
        date = "";
    } else if ("month".equals(cycle)) {
        monthDays = arNormNumCsv(monthDays, 1, 31);
        if (monthDays.length() == 0) return "请填写每月几日";
        weekdays = "";
        date = "";
    } else if ("once".equals(cycle)) {
        date = arNormDate(date);
        if (date.length() == 0) return "请填写正确的日期";
        weekdays = "";
        monthDays = "";
    } else {
        cycle = "day";
        weekdays = "";
        monthDays = "";
        date = "";
    }
    synchronized (arLock) {
        String id = arTrim(editId);
        boolean created = false;
        if (id.length() == 0) {
            long seq = getLong(ark("seq"), 0) + 1;
            putLong(ark("seq"), seq);
            id = String.valueOf(seq);
            Set ids = arItemIds();
            ids.add(id);
            putStringSet(ark("ids"), ids);
            created = true;
        }
        putString(ark("item_" + id + "_content"), content);
        putString(ark("item_" + id + "_path"), path);
        putString(ark("item_" + id + "_cycle"), cycle);
        putInt(ark("item_" + id + "_hour"), hour);
        putInt(ark("item_" + id + "_minute"), minute);
        putString(ark("item_" + id + "_week"), weekdays);
        putString(ark("item_" + id + "_month"), monthDays);
        putString(ark("item_" + id + "_date"), date);
        arLog("store.java", "saveItem", 312, "id=" + id + " created=" + created + " cycle=" + cycle + " hm=" + arTwo(hour) + ":" + arTwo(minute));
        return "已保存";
    }
}

void arDeleteItem(String id) {
    id = arTrim(id);
    if (id.length() == 0) return;
    synchronized (arLock) {
        Set ids = arItemIds();
        ids.remove(id);
        putStringSet(ark("ids"), ids);
        putString(ark("item_" + id + "_content"), "");
        putString(ark("item_" + id + "_path"), "");
        putString(ark("item_" + id + "_cycle"), "");
        putString(ark("item_" + id + "_week"), "");
        putString(ark("item_" + id + "_month"), "");
        putString(ark("item_" + id + "_date"), "");
        arLog("store.java", "deleteItem", 330, "id=" + id);
    }
}

long arDayStart(long ms) {
    Calendar c = Calendar.getInstance();
    c.setTimeInMillis(ms);
    c.set(Calendar.HOUR_OF_DAY, 0);
    c.set(Calendar.MINUTE, 0);
    c.set(Calendar.SECOND, 0);
    c.set(Calendar.MILLISECOND, 0);
    return c.getTimeInMillis();
}

int arIsoDow(Calendar day) {
    int dow = day.get(Calendar.DAY_OF_WEEK);
    if (dow == Calendar.SUNDAY) return 7;
    return dow - 1;
}

boolean arMatchDay(String id, Calendar day) {
    String cycle = arItemCycle(id);
    if ("week".equals(cycle)) return arHasNum(arItemWeekdays(id), arIsoDow(day));
    if ("month".equals(cycle)) {
        int d = day.get(Calendar.DAY_OF_MONTH);
        int max = day.getActualMaximum(Calendar.DAY_OF_MONTH);
        if (d > max) return false;
        return arHasNum(arItemMonthDays(id), d);
    }
    if ("once".equals(cycle)) {
        String date = arItemDate(id);
        if (date.length() == 0) return false;
        String cur = new SimpleDateFormat("yyyy-MM-dd").format(day.getTime());
        return date.equals(cur);
    }
    return true;
}

List arCollect(long fromMs, long toMs, boolean toInclusive) {
    List out = new ArrayList();
    Calendar cursor = Calendar.getInstance();
    cursor.setTimeInMillis(arDayStart(fromMs));
    Calendar last = Calendar.getInstance();
    last.setTimeInMillis(toMs);
    Set ids = arItemIds();
    int guard = 0;
    while (!cursor.after(last) && guard < 40) {
        guard++;
        for (Object o : ids) {
            String id = String.valueOf(o);
            if (!arMatchDay(id, cursor)) continue;
            Calendar occ = Calendar.getInstance();
            occ.setTimeInMillis(cursor.getTimeInMillis());
            occ.set(Calendar.HOUR_OF_DAY, arItemHour(id));
            occ.set(Calendar.MINUTE, arItemMinute(id));
            occ.set(Calendar.SECOND, 0);
            occ.set(Calendar.MILLISECOND, 0);
            long t = occ.getTimeInMillis();
            if (t < fromMs) continue;
            if (toInclusive) {
                if (t > toMs) continue;
            } else if (t >= toMs) {
                continue;
            }
            Map row = new HashMap();
            row.put("id", id);
            row.put("time", Long.valueOf(t));
            out.add(row);
        }
        cursor.add(Calendar.DAY_OF_MONTH, 1);
    }
    return out;
}

long arRowTime(Map row) {
    if (row == null) return 0;
    Object v = row.get("time");
    if (v instanceof Number) return ((Number) v).longValue();
    return 0;
}

void arSortOcc(List rows) {
    for (int i = 0; i < rows.size(); i++) {
        for (int j = i + 1; j < rows.size(); j++) {
            long a = arRowTime((Map) rows.get(i));
            long b = arRowTime((Map) rows.get(j));
            if (a > b) {
                Object tmp = rows.get(i);
                rows.set(i, rows.get(j));
                rows.set(j, tmp);
            }
        }
    }
}

String arOccNtfId(String itemId, long occMs) {
    return "i" + itemId + "_" + arFmt(occMs, "yyyyMMddHHmm");
}

String arRemindBody(String itemId, long occMs) {
    StringBuilder sb = new StringBuilder();
    sb.append("活动提醒\n");
    sb.append(arFmt(occMs, "MM-dd HH:mm"));
    sb.append(" ").append(arItemContent(itemId));
    String path = arItemPath(itemId);
    if (path.length() > 0) sb.append("\n").append(path);
    int adv = arAdvanceMin();
    if (adv > 0) sb.append("\n").append(adv).append("分钟后开始");
    else sb.append("\n即将开始");
    return sb.toString();
}

String arDigestBody() {
    long from = arDayStart(System.currentTimeMillis());
    Calendar end = Calendar.getInstance();
    end.setTimeInMillis(from);
    end.add(Calendar.DAY_OF_MONTH, 2);
    List rows = arCollect(from, end.getTimeInMillis(), false);
    arSortOcc(rows);
    StringBuilder sb = new StringBuilder();
    sb.append("活动提醒\n");
    if (rows.isEmpty()) {
        sb.append("今天和明天没有活动");
        return sb.toString();
    }
    sb.append("今天和明天：");
    for (int i = 0; i < rows.size(); i++) {
        Map row = (Map) rows.get(i);
        String itemId = String.valueOf(row.get("id"));
        long t = arRowTime(row);
        sb.append("\n").append(i + 1).append(". ");
        sb.append(arFmt(t, "MM-dd HH:mm"));
        sb.append(" ").append(arItemContent(itemId));
        String path = arItemPath(itemId);
        if (path.length() > 0) sb.append("\n   ").append(path);
    }
    return sb.toString();
}

Set arNtfIds() {
    Set ids = getStringSet(ark("ntf_ids"), null);
    return ids != null ? new LinkedHashSet(ids) : new LinkedHashSet();
}

void arSaveNtfIds(Set ids) {
    putStringSet(ark("ntf_ids"), ids != null ? ids : new LinkedHashSet());
}

long arNtfFire(String id) {
    return getLong(ark("ntf_" + id + "_fire"), 0);
}

String arNtfBody(String id) {
    return getString(ark("ntf_" + id + "_body"), "");
}

void arNtfWrite(String id, long fire, String body) {
    putLong(ark("ntf_" + id + "_fire"), fire);
    putString(ark("ntf_" + id + "_body"), body == null ? "" : body);
}

void arNtfClear(String id) {
    putLong(ark("ntf_" + id + "_fire"), 0);
    putString(ark("ntf_" + id + "_body"), "");
}

Set arSentIds() {
    Set ids = getStringSet(ark("sent"), null);
    return ids != null ? new LinkedHashSet(ids) : new LinkedHashSet();
}

void arMarkSent(String id) {
    Set sent = arSentIds();
    sent.add(id);
    putStringSet(ark("sent"), sent);
}

String arSentYmd(String id) {
    if (id == null) return "";
    if (id.startsWith("d") && id.length() == 9) return id.substring(1);
    int u = id.lastIndexOf('_');
    if (u >= 0 && id.length() >= u + 9) return id.substring(u + 1, u + 9);
    return "";
}

void arPruneSent() {
    Set sent = arSentIds();
    if (sent.isEmpty()) return;
    Calendar c = Calendar.getInstance();
    c.add(Calendar.DAY_OF_MONTH, -3);
    String cutoff = arFmt(c.getTimeInMillis(), "yyyyMMdd");
    Set keep = new LinkedHashSet();
    int removed = 0;
    for (Object o : sent) {
        String id = String.valueOf(o);
        String ymd = arSentYmd(id);
        if (ymd.length() == 8 && ymd.compareTo(cutoff) < 0) {
            removed++;
            continue;
        }
        keep.add(id);
    }
    if (removed > 0) {
        putStringSet(ark("sent"), keep);
        arLog("store.java", "pruneSent", 534, "removed=" + removed + " cutoff=" + cutoff);
    }
}

long arDigestFire(long now) {
    Calendar c = Calendar.getInstance();
    c.setTimeInMillis(now);
    c.set(Calendar.HOUR_OF_DAY, arDigestHour());
    c.set(Calendar.MINUTE, arDigestMinute());
    c.set(Calendar.SECOND, 0);
    c.set(Calendar.MILLISECOND, 0);
    return c.getTimeInMillis();
}

void arPutDesired(Map fireMap, Map bodyMap, String id, long fire, String body) {
    fireMap.put(id, Long.valueOf(fire));
    bodyMap.put(id, body == null ? "" : body);
}

void arFillDesired(Map fireMap, Map bodyMap) {
    long now = System.currentTimeMillis();
    Set sent = arSentIds();
    String digestId = "d" + arFmt(now, "yyyyMMdd");
    if (!sent.contains(digestId)) {
        arPutDesired(fireMap, bodyMap, digestId, arDigestFire(now), arDigestBody());
    }
    Calendar from = Calendar.getInstance();
    from.setTimeInMillis(now);
    from.add(Calendar.DAY_OF_MONTH, -1);
    Calendar to = Calendar.getInstance();
    to.setTimeInMillis(now);
    to.add(Calendar.DAY_OF_MONTH, 8);
    List rows = arCollect(from.getTimeInMillis(), to.getTimeInMillis(), true);
    int adv = arAdvanceMin();
    for (int i = 0; i < rows.size(); i++) {
        Map row = (Map) rows.get(i);
        String itemId = String.valueOf(row.get("id"));
        long t = arRowTime(row);
        String id = arOccNtfId(itemId, t);
        if (sent.contains(id)) continue;
        long fire = t - (long) adv * 60L * 1000L;
        arPutDesired(fireMap, bodyMap, id, fire, arRemindBody(itemId, t));
    }
}

void arSyncPending() {
    arPruneSent();
    Map fireMap = new HashMap();
    Map bodyMap = new HashMap();
    arFillDesired(fireMap, bodyMap);
    Set existing = arNtfIds();
    Set sent = arSentIds();
    Set keep = new LinkedHashSet();
    int added = 0;
    int updated = 0;
    int removed = 0;
    for (Object o : fireMap.keySet()) {
        String id = String.valueOf(o);
        if (sent.contains(id)) continue;
        keep.add(id);
        long fire = ((Number) fireMap.get(id)).longValue();
        String body = String.valueOf(bodyMap.get(id));
        boolean exists = existing.contains(id);
        long oldFire = exists ? arNtfFire(id) : -1;
        String oldBody = exists ? arNtfBody(id) : null;
        if (!exists || oldFire != fire || oldBody == null || !oldBody.equals(body)) {
            arNtfWrite(id, fire, body);
            if (exists) updated++;
            else added++;
        }
    }
    for (Object o : existing) {
        String id = String.valueOf(o);
        if (keep.contains(id)) continue;
        arNtfClear(id);
        removed++;
    }
    if (added > 0 || updated > 0 || removed > 0 || existing.size() != keep.size()) {
        arSaveNtfIds(keep);
        arLog("store.java", "sync", 613, "add=" + added + " upd=" + updated + " del=" + removed + " keep=" + keep.size());
    }
}

void arSendDue() {
    String target = arTarget();
    long now = System.currentTimeMillis();
    Set ids = arNtfIds();
    List due = new ArrayList();
    for (Object o : ids) {
        String id = String.valueOf(o);
        if (arNtfFire(id) <= now) due.add(id);
    }
    if (due.isEmpty()) return;
    if (target.length() == 0) {
        if (now - arEmptyLogAt > 3600000) {
            arEmptyLogAt = now;
            arLog("store.java", "sendDue", 630, "目标为空 due=" + due.size());
        }
        return;
    }
    for (int i = 0; i < due.size(); i++) {
        String id = String.valueOf(due.get(i));
        String body = arNtfBody(id);
        if (body == null) body = "";
        if (body.trim().length() == 0) {
            arLog("store.java", "sendDue", 639, "正文为空，保留 id=" + id);
            continue;
        }
        try {
            sendText(target, body);
        } catch (Throwable e) {
            arLog("store.java", "sendDue", 645, "调用前失败，保留 id=" + id + " err=" + e);
            continue;
        }
        try {
            arMarkSent(id);
            arNtfClear(id);
            Set left = arNtfIds();
            left.remove(id);
            arSaveNtfIds(left);
            arLog("store.java", "sendDue", 654, "已调用发送 id=" + id + " len=" + body.length());
        } catch (Throwable e) {
            arLog("store.java", "sendDue", 656, "已调用发送，但删除记录失败 id=" + id + " err=" + e);
        }
    }
}

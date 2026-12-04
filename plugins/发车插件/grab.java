import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

// 抢单：来源和白名单命中后，按顺序用选中的提取正则判断，命中一条就停；可回复提取结果或固定文字。提取正则单独维护，规则保存选用编号的顺序。排除正则命中则不回复。成功回复达到次数后停止，拨动开关从 0 重计。漏抢开启时，每 N 次里随机有 1 次晚 2 到 3 秒再发。
int FC_GRAB_REPLY_MAX = 200;
int FC_GRAB_TIMES_MAX = 999;
int FC_GRAB_LEAK_MAX = 99;
int FC_GRAB_RX_MAX = 30;
int FC_GRAB_RX_NAME_MAX = 20;
int FC_GRAB_RX_PAT_MAX = 500;
int FC_GRAB_LEAK_DELAY_MIN = 2000;
int FC_GRAB_LEAK_DELAY_SPAN = 1001;
Object fcGrabCountLock = new Object();
boolean fcGrabUiRefreshing = false;
ScheduledExecutorService fcGrabDelayPool = null;
Object fcGrabDelayLock = new Object();
Random fcGrabRandom = new Random();

Set fcGrabIds() {
    Set ids = getStringSet(fck("grab_ids"), null);
    return ids != null ? new HashSet(ids) : new HashSet();
}

void fcGrabSaveIds(Set ids) {
    putStringSet(fck("grab_ids"), ids);
}

int fcGrabNextId() {
    return getInt(fck("grab_next_id"), 1);
}

void fcGrabSaveNextId(int nextId) {
    putInt(fck("grab_next_id"), nextId);
}

boolean fcGrabEnabled(String rid) {
    return getBoolean(fck("grab_" + rid + "_enabled"), false);
}

int fcGrabTimes(String rid) {
    int n = getInt(fck("grab_" + rid + "_times"), 1);
    if (n < 1) return 1;
    if (n > FC_GRAB_TIMES_MAX) return FC_GRAB_TIMES_MAX;
    return n;
}

int fcGrabUsed(String rid) {
    int n = getInt(fck("grab_" + rid + "_used"), 0);
    if (n < 0) return 0;
    return n;
}

void fcGrabResetUsed(String rid) {
    putInt(fck("grab_" + rid + "_used"), 0);
}

int fcGrabLeakEvery(String rid) {
    int n = getInt(fck("grab_" + rid + "_leak"), 0);
    if (n < 0) return 0;
    if (n > FC_GRAB_LEAK_MAX) return FC_GRAB_LEAK_MAX;
    return n;
}

int fcGrabParseLeak(String raw) {
    if (raw == null) return -1;
    String s = raw.trim();
    if (s.length() == 0) return 0;
    try {
        int n = Integer.parseInt(s);
        if (n < 0 || n > FC_GRAB_LEAK_MAX) return -1;
        return n;
    } catch (Throwable e) {
        return -1;
    }
}

int fcGrabEpoch(String rid) {
    int n = getInt(fck("grab_" + rid + "_epoch"), 0);
    if (n < 0) return 0;
    return n;
}

void fcGrabBumpEpoch(String rid) {
    int n = fcGrabEpoch(rid) + 1;
    if (n > 1000000000) n = 1;
    putInt(fck("grab_" + rid + "_epoch"), n);
}

void fcGrabResetLeak(String rid) {
    putInt(fck("grab_" + rid + "_leak_seq"), 0);
    putInt(fck("grab_" + rid + "_leak_pick"), -1);
}

// 调用方需持有 fcGrabCountLock。返回 [delayMs, leakSeq]。0 表示这次马上发。
int[] fcGrabReserveDelay(String rid) {
    int every = fcGrabLeakEvery(rid);
    if (every < 1) return new int[] {0, 0};
    int seq = getInt(fck("grab_" + rid + "_leak_seq"), 0);
    if (seq < 0) seq = 0;
    int pick = getInt(fck("grab_" + rid + "_leak_pick"), -1);
    int slot = seq % every;
    if (slot == 0 || pick < 0 || pick >= every) {
        pick = fcGrabRandom.nextInt(every);
        putInt(fck("grab_" + rid + "_leak_pick"), pick);
    }
    int next = seq + 1;
    putInt(fck("grab_" + rid + "_leak_seq"), next);
    if (slot != pick) {
        fcLog("grab.java", "fcGrabReserveDelay", 117, "rid=" + rid + " leak=0 seq=" + next
            + " every=" + every + " slot=" + slot + " pick=" + pick);
        return new int[] {0, next};
    }
    int ms = FC_GRAB_LEAK_DELAY_MIN + fcGrabRandom.nextInt(FC_GRAB_LEAK_DELAY_SPAN);
    fcLog("grab.java", "fcGrabReserveDelay", 122, "rid=" + rid + " leak=1 delayMs=" + ms
        + " seq=" + next + " every=" + every + " slot=" + slot + " pick=" + pick);
    return new int[] {ms, next};
}

int fcGrabParseTimes(String raw) {
    if (raw == null) return -1;
    String s = raw.trim();
    if (s.length() == 0) return -1;
    try {
        int n = Integer.parseInt(s);
        if (n < 1 || n > FC_GRAB_TIMES_MAX) return -1;
        return n;
    } catch (Throwable e) {
        return -1;
    }
}

void fcGrabSetEnabled(String rid, boolean enabled) {
    putBoolean(fck("grab_" + rid + "_enabled"), enabled);
    fcGrabResetUsed(rid);
    fcGrabResetLeak(rid);
    fcGrabBumpEpoch(rid);
    fcLog("grab.java", "fcGrabSetEnabled", 145, "rid=" + rid + " enabled=" + enabled
        + " used=0 times=" + fcGrabTimes(rid) + " leak=" + fcGrabLeakEvery(rid)
        + " epoch=" + fcGrabEpoch(rid));
}

String fcGrabSource(String rid) {
    String v = getString(fck("grab_" + rid + "_source"), "");
    return v == null ? "" : v.trim();
}

Set fcGrabWhitelist(String rid) {
    Set raw = getStringSet(fck("grab_" + rid + "_wl"), null);
    Set out = new LinkedHashSet();
    if (raw == null) return out;
    for (Object o : raw) {
        if (o == null) continue;
        String s = String.valueOf(o).trim();
        if (s.length() > 0) out.add(s);
    }
    return out;
}

String fcGrabRuleRxRaw(String rid) {
    if (rid == null || rid.length() == 0) return "";
    String v = getString(fck("grab_" + rid + "_rx"), "");
    if (v == null) return "";
    return v.trim();
}

List fcGrabSplitRx(String raw) {
    List out = new ArrayList();
    if (raw == null || raw.length() == 0 || "null".equals(raw)) return out;
    String[] parts = raw.split(",");
    Set seen = new HashSet();
    for (int i = 0; i < parts.length; i++) {
        String s = parts[i] == null ? "" : parts[i].trim();
        if (s.length() == 0 || seen.contains(s)) continue;
        seen.add(s);
        out.add(s);
    }
    return out;
}

String fcGrabJoinRx(List ids) {
    StringBuilder sb = new StringBuilder();
    if (ids == null) return "";
    for (int i = 0; i < ids.size(); i++) {
        if (i > 0) sb.append(',');
        sb.append(String.valueOf(ids.get(i)));
    }
    return sb.toString();
}

boolean fcGrabRxTokenLib(String token) {
    if (token == null || token.length() == 0) return false;
    for (int i = 0; i < token.length(); i++) {
        char c = token.charAt(i);
        if (c < '0' || c > '9') return false;
    }
    return true;
}

String fcGrabFrozenPat(String rid, String token) {
    if (rid == null || rid.length() == 0 || token == null || token.length() == 0) return "";
    String v = getString(fck("grab_" + rid + "_fp_" + token), "");
    return v == null ? "" : v;
}

String fcGrabTokenPat(String rid, String token) {
    if (token == null || token.length() == 0) return "";
    if (fcGrabRxTokenLib(token)) {
        if (!fcGrabRxExists(token)) return "";
        String pat = fcGrabRxPat(token);
        return pat == null ? "" : pat.trim();
    }
    String pat = fcGrabFrozenPat(rid, token);
    return pat == null ? "" : pat.trim();
}

List fcGrabNormalizeRxTokens(String rid, String raw) {
    List src = fcGrabSplitRx(raw);
    List out = new ArrayList();
    for (int i = 0; i < src.size(); i++) {
        String token = String.valueOf(src.get(i));
        if (fcGrabTokenPat(rid, token).length() == 0) continue;
        out.add(token);
    }
    return out;
}

String fcGrabNormalizeRxRaw(String rid, String raw) {
    return fcGrabJoinRx(fcGrabNormalizeRxTokens(rid, raw));
}

int fcGrabParseIndex(Object value) {
    try {
        if (value instanceof Number) return ((Number) value).intValue();
        return Integer.parseInt(String.valueOf(value));
    } catch (Throwable e) {
        return -1;
    }
}

String fcGrabMergeRxPick(String rid, String currentRaw, List sortedIds, Set chosenIndexes) {
    Set chosenIds = new HashSet();
    if (chosenIndexes != null && sortedIds != null) {
        for (Object o : chosenIndexes) {
            int i = fcGrabParseIndex(o);
            if (i < 0 || i >= sortedIds.size()) continue;
            chosenIds.add(String.valueOf(sortedIds.get(i)));
        }
    }
    if (chosenIds.isEmpty()) return "";
    List cur = fcGrabSplitRx(currentRaw);
    List next = new ArrayList();
    Set kept = new HashSet();
    for (int i = 0; i < cur.size(); i++) {
        String token = String.valueOf(cur.get(i));
        if (!fcGrabRxTokenLib(token)) {
            if (fcGrabTokenPat(rid, token).length() > 0) next.add(token);
            continue;
        }
        if (!chosenIds.contains(token)) continue;
        next.add(token);
        kept.add(token);
    }
    if (sortedIds != null) {
        for (int i = 0; i < sortedIds.size(); i++) {
            String id = String.valueOf(sortedIds.get(i));
            if (!chosenIds.contains(id) || kept.contains(id)) continue;
            next.add(id);
        }
    }
    return fcGrabJoinRx(next);
}

String fcGrabMoveRxToken(String raw, int index, int delta) {
    List ids = fcGrabSplitRx(raw);
    int j = index + delta;
    if (index < 0 || index >= ids.size() || j < 0 || j >= ids.size()) return raw == null ? "" : raw;
    Object cur = ids.get(index);
    ids.set(index, ids.get(j));
    ids.set(j, cur);
    return fcGrabJoinRx(ids);
}

String fcGrabRemoveRxToken(String raw, int index) {
    List ids = fcGrabSplitRx(raw);
    if (index < 0 || index >= ids.size()) return raw == null ? "" : raw;
    ids.remove(index);
    return fcGrabJoinRx(ids);
}

void fcGrabClearFrozenExcept(String rid, List keep) {
    if (rid == null || rid.length() == 0) return;
    for (int i = 1; i <= FC_GRAB_RX_MAX; i++) {
        String token = "f" + i;
        if (keep != null && keep.contains(token)) continue;
        putString(fck("grab_" + rid + "_fp_" + token), "");
    }
}

String fcGrabAllocFrozen(String rid) {
    for (int i = 1; i <= FC_GRAB_RX_MAX; i++) {
        String token = "f" + i;
        if (fcGrabFrozenPat(rid, token).trim().length() == 0) return token;
    }
    return "";
}

List fcGrabPatternsFromRaw(String rid, String raw, String fallback) {
    List tokens = fcGrabNormalizeRxTokens(rid, raw);
    List pats = new ArrayList();
    for (int i = 0; i < tokens.size(); i++) {
        String pat = fcGrabTokenPat(rid, String.valueOf(tokens.get(i)));
        if (pat.length() > 0) pats.add(pat);
    }
    if (pats.isEmpty()) {
        String one = fallback == null ? "" : fallback.trim();
        if (one.length() > 0) pats.add(one);
    }
    return pats;
}

List fcGrabRulePatterns(String rid) {
    return fcGrabPatternsFromRaw(rid, fcGrabRuleRxRaw(rid), fcGrabStoredRegex(rid));
}

String fcGrabStoredRegex(String rid) {
    String v = getString(fck("grab_" + rid + "_regex"), "");
    return v == null ? "" : v;
}

String fcGrabRegex(String rid) {
    List pats = fcGrabRulePatterns(rid);
    if (pats.isEmpty()) return "";
    return String.valueOf(pats.get(0));
}

String fcGrabExclude(String rid) {
    String v = getString(fck("grab_" + rid + "_exclude"), "");
    return v == null ? "" : v;
}

Set fcGrabRxIds() {
    Set ids = getStringSet(fck("grab_rx_ids"), null);
    return ids != null ? new HashSet(ids) : new HashSet();
}

void fcGrabRxSaveIds(Set ids) {
    putStringSet(fck("grab_rx_ids"), ids);
}

int fcGrabRxNextId() {
    int n = getInt(fck("grab_rx_next"), 1);
    if (n < 1) return 1;
    return n;
}

int fcGrabRxIdNum(String id) {
    try {
        return Integer.parseInt(id);
    } catch (Throwable e) {
        return 0;
    }
}

List fcGrabRxSorted() {
    List sorted = new ArrayList(fcGrabRxIds());
    for (int i = 1; i < sorted.size(); i++) {
        String cur = String.valueOf(sorted.get(i));
        int c = fcGrabRxIdNum(cur);
        int j = i - 1;
        while (j >= 0 && fcGrabRxIdNum(String.valueOf(sorted.get(j))) > c) {
            sorted.set(j + 1, sorted.get(j));
            j--;
        }
        sorted.set(j + 1, cur);
    }
    return sorted;
}

boolean fcGrabRxExists(String id) {
    if (id == null || id.length() == 0) return false;
    return fcGrabRxIds().contains(id);
}

String fcGrabRxName(String id) {
    String v = getString(fck("grab_rx_" + id + "_name"), "");
    return v == null ? "" : v;
}

String fcGrabRxPat(String id) {
    String v = getString(fck("grab_rx_" + id + "_pat"), "");
    return v == null ? "" : v;
}

String fcGrabRxShort(String s, int n) {
    if (s == null) return "";
    String t = s.replace("\n", " ");
    if (t.length() <= n) return t;
    if (n <= 1) return "…";
    return t.substring(0, n - 1) + "…";
}

String fcGrabRegexLabel(String rid) {
    List pats = fcGrabRulePatterns(rid);
    if (pats.isEmpty()) return "";
    if (pats.size() == 1) return fcGrabRxShort(String.valueOf(pats.get(0)), 40);
    return fcGrabRxShort(String.valueOf(pats.get(0)), 16) + " 等" + pats.size() + "条";
}

String fcGrabRxOrderLabel(String rid, String token, int index) {
    String pat = fcGrabTokenPat(rid, token);
    if (pat.length() == 0) pat = "空正则";
    return (index + 1) + ". " + fcGrabRxShort(pat, 36);
}

String fcGrabRxChoiceLabel(String id) {
    String name = fcGrabRxName(id).trim();
    if (name.length() == 0) name = "未命名";
    return "#" + id + " " + name + "  " + fcGrabRxShort(fcGrabRxPat(id), 28);
}

String fcGrabRxShowText(String rid, String raw, String fallback) {
    List tokens = fcGrabNormalizeRxTokens(rid, raw);
    if (!tokens.isEmpty()) {
        if (tokens.size() == 1) return fcGrabTokenPat(rid, String.valueOf(tokens.get(0)));
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < tokens.size(); i++) {
            if (i > 0) sb.append("\n\n");
            sb.append(i + 1).append(".\n");
            sb.append(fcGrabTokenPat(rid, String.valueOf(tokens.get(i))));
        }
        return sb.toString();
    }
    String pat = fallback == null ? "" : fallback.trim();
    if (pat.length() == 0) return "未选择。请先点「维护正则」添加，再点「选择正则」。可多选，按顺序匹配。";
    return "未从正则库选择，仍使用原来的正则：\n" + pat;
}

int fcGrabRxUseCount(String rxId) {
    if (rxId == null || rxId.length() == 0) return 0;
    int n = 0;
    Set ids = fcGrabIds();
    for (Object o : ids) {
        if (fcGrabSplitRx(fcGrabRuleRxRaw(String.valueOf(o))).contains(rxId)) n++;
    }
    return n;
}

void fcGrabRxSyncRules(String rxId, String pattern) {
    if (rxId == null || rxId.length() == 0) return;
    int n = fcGrabRxUseCount(rxId);
    int len = pattern == null ? 0 : pattern.length();
    fcLog("grab.java", "fcGrabRxSyncRules", 460, "rx=" + rxId + " rules=" + n + " len=" + len);
}

String fcGrabRxSave(String id, String name, String regex) {
    String n = name == null ? "" : name.trim();
    if (n.length() == 0) return "请填写名称";
    if (n.length() > FC_GRAB_RX_NAME_MAX) return "名称最多 " + FC_GRAB_RX_NAME_MAX + " 个字";
    String pattern = regex == null ? "" : regex.trim();
    if (pattern.length() > FC_GRAB_RX_PAT_MAX) return "正则最多 " + FC_GRAB_RX_PAT_MAX + " 个字符";
    String bad = fcGrabCheckPattern(pattern);
    if (bad.length() > 0) {
        fcLog("grab.java", "fcGrabRxSave", 471, "提取正则无效 regex=" + pattern + " err=" + bad);
        return bad;
    }
    boolean isNew = (id == null || id.length() == 0);
    if (isNew) {
        if (fcGrabRxIds().size() >= FC_GRAB_RX_MAX) return "提取正则最多 " + FC_GRAB_RX_MAX + " 条";
        int nextId = fcGrabRxNextId();
        id = String.valueOf(nextId);
        Set ids = fcGrabRxIds();
        ids.add(id);
        fcGrabRxSaveIds(ids);
        putInt(fck("grab_rx_next"), nextId + 1);
    } else if (!fcGrabRxExists(id)) {
        return "这条正则已经不存在";
    }
    putString(fck("grab_rx_" + id + "_name"), n);
    putString(fck("grab_rx_" + id + "_pat"), pattern);
    fcGrabRxSyncRules(id, pattern);
    String action = isNew ? "已添加" : "已更新";
    fcLog("grab.java", "fcGrabRxSave", 490, "rx=" + id + " action=" + action + " name=" + n + " regex=" + pattern);
    return action + "正则#" + id;
}

void fcGrabRxDelete(String id) {
    if (id == null || id.length() == 0 || !fcGrabRxExists(id)) return;
    String name = fcGrabRxName(id);
    String pat = fcGrabRxPat(id);
    Set rids = fcGrabIds();
    int n = 0;
    for (Object o : rids) {
        String rid = String.valueOf(o);
        List tokens = fcGrabSplitRx(fcGrabRuleRxRaw(rid));
        int at = tokens.indexOf(id);
        if (at < 0) continue;
        if (tokens.size() == 1) {
            putString(fck("grab_" + rid + "_regex"), pat);
            putString(fck("grab_" + rid + "_rx"), "");
            fcGrabClearFrozenExcept(rid, new ArrayList());
        } else {
            String frozen = fcGrabAllocFrozen(rid);
            if (frozen.length() == 0) {
                tokens.remove(at);
                fcLog("grab.java", "fcGrabRxDelete", 513, "冻结失败，已移出 rid=" + rid + " rx=" + id);
            } else {
                putString(fck("grab_" + rid + "_fp_" + frozen), pat);
                tokens.set(at, frozen);
            }
            putString(fck("grab_" + rid + "_regex"), "");
            putString(fck("grab_" + rid + "_rx"), fcGrabJoinRx(tokens));
        }
        n++;
        int left = tokens.contains(id) ? 0 : tokens.size();
        fcLog("grab.java", "fcGrabRxDelete", 523, "解除规则 rid=" + rid + " rx=" + id + " name=" + name + " left=" + left);
    }
    Set ids = fcGrabRxIds();
    ids.remove(id);
    fcGrabRxSaveIds(ids);
    putString(fck("grab_rx_" + id + "_name"), "");
    putString(fck("grab_rx_" + id + "_pat"), "");
    fcLog("grab.java", "fcGrabRxDelete", 530, "rx=" + id + " name=" + name + " detached=" + n);
}

String fcGrabCheckPattern(String regex) {
    if (regex == null) return "表达式为空";
    String s = regex.trim();
    if (s.length() == 0) return "表达式为空";
    try {
        java.util.regex.Pattern.compile(s);
        return "";
    } catch (Throwable e) {
        String msg = e.getMessage();
        if (msg == null || msg.length() == 0) msg = String.valueOf(e);
        return "正则无效：" + msg;
    }
}

boolean fcGrabAmtOn(String rid) {
    return getBoolean(fck("grab_" + rid + "_amt"), false);
}

String fcGrabAmtMinRaw(String rid) {
    String v = getString(fck("grab_" + rid + "_amt_min"), "");
    return v == null ? "" : v.trim();
}

boolean fcGrabReplyFixed(String rid) {
    return getBoolean(fck("grab_" + rid + "_reply_fixed"), false);
}

String fcGrabReplyRaw(String rid) {
    String v = getString(fck("grab_" + rid + "_reply_text"), "");
    if (v == null || v.trim().length() == 0) return "1";
    return v.trim();
}

String fcGrabChooseReply(String extracted, boolean fixedOn, String fixedText) {
    if (!fixedOn) return extracted == null ? "" : extracted;
    String text = fixedText == null ? "" : fixedText.trim();
    if (text.length() == 0) return "";
    return fcGrabLimit(text);
}

String fcGrabSave(String rid, String source, Set whitelist, String regex, String regexId, String exclude, int times, boolean amtOn, String amtMin, boolean replyFixed, String replyText, int leakEvery) {
    if (times < 1 || times > FC_GRAB_TIMES_MAX) return "抢回次数请填 1 到 999 的整数";
    if (leakEvery < 0 || leakEvery > FC_GRAB_LEAK_MAX) return "漏抢请填 0 到 99 的整数，0 表示关闭";
    String minText = amtMin == null ? "" : amtMin.trim();
    if (amtOn && fcGrabParseCents(minText) < 0L) return "总额请填 0 或正数，最多两位小数";
    String replyBody = replyText == null ? "" : replyText.trim();
    if (replyFixed && replyBody.length() == 0) return "请填写固定回复";
    String holdRid = rid == null ? "" : rid;
    String rxRaw = fcGrabNormalizeRxRaw(holdRid, regexId);
    List tokens = fcGrabNormalizeRxTokens(holdRid, rxRaw);
    String pattern = regex == null ? "" : regex.trim();
    if (!tokens.isEmpty()) {
        pattern = fcGrabTokenPat(holdRid, String.valueOf(tokens.get(0)));
        for (int i = 0; i < tokens.size(); i++) {
            String one = fcGrabTokenPat(holdRid, String.valueOf(tokens.get(i)));
            String badRx = fcGrabCheckPattern(one);
            if (badRx.length() > 0) {
                fcLog("grab.java", "fcGrabSave", 590, "提取正则无效 rx=" + tokens.get(i) + " regex=" + one + " err=" + badRx);
                return "第" + (i + 1) + "条" + badRx;
            }
        }
    } else if (pattern.length() == 0) {
        return "请选择提取正则";
    }
    String skip = exclude == null ? "" : exclude.trim();
    if (tokens.isEmpty()) {
        String bad = fcGrabCheckPattern(pattern);
        if (bad.length() > 0) {
            fcLog("grab.java", "fcGrabSave", 601, "提取正则无效 rx=" + rxRaw + " regex=" + pattern + " err=" + bad);
            return bad;
        }
    }
    if (skip.length() > 0) {
        String badSkip = fcGrabCheckPattern(skip);
        if (badSkip.length() > 0) {
            fcLog("grab.java", "fcGrabSave", 608, "排除正则无效 exclude=" + skip + " err=" + badSkip);
            return "排除" + badSkip;
        }
    }
    boolean isNew = (rid == null || rid.length() == 0);
    int oldLeak = -1;
    if (isNew) {
        int nextId = fcGrabNextId();
        rid = String.valueOf(nextId);
        Set ids = fcGrabIds();
        ids.add(rid);
        fcGrabSaveIds(ids);
        fcGrabSaveNextId(nextId + 1);
        putBoolean(fck("grab_" + rid + "_enabled"), false);
    } else {
        oldLeak = fcGrabLeakEvery(rid);
    }
    putString(fck("grab_" + rid + "_source"), source == null ? "" : source.trim());
    putStringSet(fck("grab_" + rid + "_wl"), whitelist != null ? whitelist : new HashSet());
    putString(fck("grab_" + rid + "_regex"), tokens.isEmpty() ? pattern : "");
    putString(fck("grab_" + rid + "_rx"), rxRaw);
    fcGrabClearFrozenExcept(rid, tokens);
    putString(fck("grab_" + rid + "_exclude"), skip);
    putInt(fck("grab_" + rid + "_times"), times);
    putBoolean(fck("grab_" + rid + "_amt"), amtOn);
    putString(fck("grab_" + rid + "_amt_min"), minText);
    putBoolean(fck("grab_" + rid + "_reply_fixed"), replyFixed);
    putString(fck("grab_" + rid + "_reply_text"), replyBody);
    putInt(fck("grab_" + rid + "_leak"), leakEvery);
    if (isNew || oldLeak != leakEvery) fcGrabResetLeak(rid);
    String action = isNew ? "已添加" : "已更新";
    int wlSize = whitelist == null ? 0 : whitelist.size();
    fcLog("grab.java", "fcGrabSave", 640, "rid=" + rid + " action=" + action
        + " source=" + source + " wl=" + wlSize + " rx=" + rxRaw + " n=" + tokens.size() + " regex=" + pattern + " exclude=" + skip
        + " times=" + times + " used=" + fcGrabUsed(rid)
        + " amtOn=" + amtOn + " amtMin=" + minText
        + " replyFixed=" + replyFixed + " replyText=" + replyBody
        + " leak=" + leakEvery + " leakReset=" + (isNew || oldLeak != leakEvery ? 1 : 0));
    if (isNew) return action + "抢单规则#" + rid + "，打开开关后生效";
    return action + "抢单规则#" + rid;
}

void fcGrabDelete(String rid) {
    if (rid == null || rid.length() == 0) return;
    Set ids = fcGrabIds();
    ids.remove(rid);
    fcGrabSaveIds(ids);
    putBoolean(fck("grab_" + rid + "_enabled"), false);
    putString(fck("grab_" + rid + "_source"), "");
    putStringSet(fck("grab_" + rid + "_wl"), new HashSet());
    putString(fck("grab_" + rid + "_regex"), "");
    putString(fck("grab_" + rid + "_rx"), "");
    fcGrabClearFrozenExcept(rid, new ArrayList());
    putString(fck("grab_" + rid + "_exclude"), "");
    putInt(fck("grab_" + rid + "_times"), 0);
    putBoolean(fck("grab_" + rid + "_amt"), false);
    putString(fck("grab_" + rid + "_amt_min"), "");
    putBoolean(fck("grab_" + rid + "_reply_fixed"), false);
    putString(fck("grab_" + rid + "_reply_text"), "");
    putInt(fck("grab_" + rid + "_leak"), 0);
    fcGrabResetUsed(rid);
    fcGrabResetLeak(rid);
    fcGrabBumpEpoch(rid);
    fcLog("grab.java", "fcGrabDelete", 671, "rid=" + rid + " epoch=" + fcGrabEpoch(rid));
}

boolean fcGrabWhitelistOk(String rid, String talker, String sender) {
    Set wl = fcGrabWhitelist(rid);
    if (wl.isEmpty()) return true;
    if (sender != null && sender.length() > 0 && wl.contains(sender)) return true;
    if (talker != null && talker.length() > 0 && wl.contains(talker)) return true;
    return false;
}

boolean fcGrabHit(String regex, String content) {
    return java.util.regex.Pattern.compile(regex).matcher(content == null ? "" : content).find();
}

String fcGrabLimit(String text) {
    if (text == null) return "";
    String s = text.trim();
    if (s.length() <= FC_GRAB_REPLY_MAX) return s;
    fcLog("grab.java", "fcGrabLimit", 690, "reply truncated from=" + s.length() + " max=" + FC_GRAB_REPLY_MAX);
    return s.substring(0, FC_GRAB_REPLY_MAX);
}

String fcGrabExtract(String regex, String content) {
    java.util.regex.Matcher matcher = java.util.regex.Pattern.compile(regex).matcher(content == null ? "" : content);
    if (!matcher.find()) return "";
    int groups = matcher.groupCount();
    if (groups >= 1) {
        for (int i = 1; i <= groups; i++) {
            String g = matcher.group(i);
            if (g == null) continue;
            g = g.trim();
            if (g.length() > 0) return fcGrabLimit(g);
        }
        return "";
    }
    String all = matcher.group();
    if (all == null) return "";
    return fcGrabLimit(all);
}

long fcGrabParseCents(String raw) {
    if (raw == null) return -1L;
    String s = raw.trim();
    if (s.length() == 0) return -1L;
    int dot = s.indexOf('.');
    String whole = s;
    String frac = "";
    if (dot >= 0) {
        whole = s.substring(0, dot);
        frac = s.substring(dot + 1);
        if (frac.indexOf('.') >= 0) return -1L;
        if (frac.length() > 2) return -1L;
    }
    if (whole.length() == 0) whole = "0";
    if (whole.length() > 9) return -1L;
    for (int i = 0; i < whole.length(); i++) {
        char c = whole.charAt(i);
        if (c < '0' || c > '9') return -1L;
    }
    for (int i = 0; i < frac.length(); i++) {
        char c = frac.charAt(i);
        if (c < '0' || c > '9') return -1L;
    }
    while (frac.length() < 2) frac = frac + "0";
    try {
        long yuan = Long.parseLong(whole);
        long cents = Long.parseLong(frac);
        if (yuan < 0L || yuan > 100000000L) return -1L;
        return yuan * 100L + cents;
    } catch (Throwable e) {
        return -1L;
    }
}

String fcGrabMoneyText(long cents) {
    if (cents < 0L) return "";
    long yuan = cents / 100L;
    long frac = cents % 100L;
    String tail = String.valueOf(frac);
    if (tail.length() < 2) tail = "0" + tail;
    return yuan + "." + tail;
}

long fcGrabAmountCents(String content) {
    if (content == null || content.length() == 0) return -1L;
    long plus = fcGrabPlusAmountCents(content);
    if (plus >= 0L) return plus;
    return fcGrabFareAmountCents(content);
}

long fcGrabPlusAmountCents(String content) {
    java.util.regex.Matcher matcher = java.util.regex.Pattern.compile(
        "金额[\\s\\u3000:：]*(\\d+(?:\\.\\d+)?(?:[\\s\\u3000]*[+＋][\\s\\u3000]*\\d+(?:\\.\\d+)?)+)"
    ).matcher(content);
    if (!matcher.find()) return -1L;
    String expr = matcher.group(1);
    expr = expr.replace("＋", "+").replace(" ", "").replace("\u3000", "").replace("\t", "");
    String[] parts = expr.split("\\+");
    long sum = 0L;
    for (int i = 0; i < parts.length; i++) {
        long one = fcGrabParseCents(parts[i]);
        if (one < 0L) return -1L;
        sum = sum + one;
    }
    return sum;
}

long fcGrabLabelCents(String content, String label) {
    java.util.regex.Matcher matcher = java.util.regex.Pattern.compile(
        "(?m)^[\\s\\u3000]*" + label + "[\\s\\u3000:：]*(\\d+(?:\\.\\d+)?)"
    ).matcher(content == null ? "" : content);
    long sum = 0L;
    boolean found = false;
    while (matcher.find()) {
        long one = fcGrabParseCents(matcher.group(1));
        if (one < 0L) return -2L;
        sum = sum + one;
        found = true;
    }
    if (!found) return -1L;
    return sum;
}

long fcGrabFareAmountCents(String content) {
    long fare = fcGrabLabelCents(content, "票面价(?:格)?");
    if (fare < 0L) {
        if (fare < -1L) fcLog("grab.java", "fcGrabFareAmountCents", 798, "票面价无效");
        return -1L;
    }
    long tax = fcGrabLabelCents(content, "基建(?:费)?");
    long fuel = fcGrabLabelCents(content, "燃油(?:费)?");
    if (tax < -1L || fuel < -1L) {
        fcLog("grab.java", "fcGrabFareAmountCents", 804, "基建或燃油无效 tax=" + tax + " fuel=" + fuel);
        return -1L;
    }
    if (tax < 0L) tax = 0L;
    if (fuel < 0L) fuel = 0L;
    long sum = fare + tax + fuel;
    fcLog("grab.java", "fcGrabFareAmountCents", 810, "票面=" + fcGrabMoneyText(fare)
        + " 基建=" + fcGrabMoneyText(tax) + " 燃油=" + fcGrabMoneyText(fuel)
        + " sum=" + fcGrabMoneyText(sum));
    return sum;
}

String fcGrabAmountGate(String content, boolean amtOn, String amtMin) {
    if (!amtOn) return "";
    long min = fcGrabParseCents(amtMin);
    if (min < 0L) return "请填写大于金额";
    long sum = fcGrabAmountCents(content);
    if (sum < 0L) {
        fcLog("grab.java", "fcGrabAmountGate", 822, "没有金额 len=" + (content == null ? 0 : content.length()));
        return "没有提取到金额";
    }
    if (sum <= min) {
        fcLog("grab.java", "fcGrabAmountGate", 826, "总额未超过 sum=" + fcGrabMoneyText(sum) + " min=" + fcGrabMoneyText(min));
        return "总额未超过";
    }
    fcLog("grab.java", "fcGrabAmountGate", 829, "金额通过 sum=" + fcGrabMoneyText(sum) + " min=" + fcGrabMoneyText(min));
    return "";
}

String fcGrabPreview(String regex, String exclude, String content, boolean amtOn, String amtMin, boolean replyFixed, String replyText) {
    List one = new ArrayList();
    if (regex != null && regex.trim().length() > 0) one.add(regex.trim());
    return fcGrabPreviewList(one, exclude, content, amtOn, amtMin, replyFixed, replyText);
}

String fcGrabPreviewList(List patterns, String exclude, String content, boolean amtOn, String amtMin, boolean replyFixed, String replyText) {
    try {
        String skip = exclude == null ? "" : exclude.trim();
        String text = content == null ? "" : content;
        if (text.trim().length() == 0) return "请先粘贴一条消息";
        if (patterns == null || patterns.isEmpty()) return "请先填写提取正则";
        if (skip.length() > 0) {
            String badSkip = fcGrabCheckPattern(skip);
            if (badSkip.length() > 0) return "排除" + badSkip;
            if (fcGrabHit(skip, text)) return "没有提取到序号";
        }
        for (int i = 0; i < patterns.size(); i++) {
            String pattern = patterns.get(i) == null ? "" : String.valueOf(patterns.get(i)).trim();
            if (pattern.length() == 0) continue;
            String bad = fcGrabCheckPattern(pattern);
            if (bad.length() > 0) return "第" + (i + 1) + "条" + bad;
            String reply = fcGrabExtract(pattern, text);
            if (reply.length() == 0) continue;
            String gate = fcGrabAmountGate(text, amtOn, amtMin);
            if (gate.length() > 0) return gate;
            String chosen = fcGrabChooseReply(reply, replyFixed, replyText);
            if (chosen.length() == 0) return "请填写固定回复";
            return chosen;
        }
        return "没有提取到序号";
    } catch (Throwable e) {
        fcLog("grab.java", "fcGrabPreviewList", 865, "err=" + e);
        return "测试失败：" + e;
    }
}

String fcGrabSampleText() {
    return "133东航\n深圳(宝安国际机场)(SZX)\n昆明长水 [KMG]\n2026-11-09 11:20\nMU5758\n金额555.00+190.00\n联系手机：手机号";
}

String fcGrabSampleVoidText() {
    return fcGrabSampleText() + "  作废";
}

String fcGrabSampleFareText() {
    return "48\n航班号: MU5816\n起降时间: 2026-12-10 11:25:00 ~ 2026-12-10 15:15:00\n城市对: 上海(浦东国际机场) - 昆明(长水国际机场)\n\n名字:  张三\n身份证:  身份证号\n票面价: 870.00\n基建: 50.00\n燃油: 140.00\n舱位: V\n订单联系号码:手机号\n乘机人信息号码:手机号";
}

void fcGrabHandle(Object msg, String talker, String sender, String content) {
    if (msg == null || talker == null || talker.length() == 0) return;
    if (content == null || content.length() == 0) return;
    Set ids = fcGrabIds();
    if (ids.isEmpty()) return;
    List sorted = new ArrayList(ids);
    Collections.sort(sorted);
    Set sentReply = new HashSet();
    for (int i = 0; i < sorted.size(); i++) {
        String rid = String.valueOf(sorted.get(i));
        if (!fcGrabEnabled(rid)) continue;
        if (!talker.equals(fcGrabSource(rid))) continue;
        if (!fcGrabWhitelistOk(rid, talker, sender)) {
            fcLog("grab.java", "skipWhitelist", 895, "rid=" + rid + " talker=" + talker + " sender=" + sender);
            continue;
        }
        String exclude = fcGrabExclude(rid).trim();
        if (exclude.length() > 0) {
            try {
                if (fcGrabHit(exclude, content)) {
                    fcLog("grab.java", "skipExclude", 902, "rid=" + rid + " talker=" + talker
                        + " sender=" + sender + " msgId=" + fcMsgId(msg) + " exclude=" + exclude
                        + " len=" + content.length());
                    continue;
                }
            } catch (Throwable e) {
                fcLog("grab.java", "skipExclude", 908, "rid=" + rid + " 排除正则无效 err=" + e + " exclude=" + exclude);
                continue;
            }
        }
        List pats = fcGrabRulePatterns(rid);
        String rxRaw = fcGrabRuleRxRaw(rid);
        if (pats.isEmpty()) {
            fcLog("grab.java", "skipRegex", 915, "rid=" + rid + " rx=" + rxRaw + " 提取正则为空");
            continue;
        }
        String reply = "";
        int hitAt = -1;
        for (int p = 0; p < pats.size(); p++) {
            String regex = String.valueOf(pats.get(p)).trim();
            if (regex.length() == 0) continue;
            try {
                String one = fcGrabExtract(regex, content);
                if (one.length() == 0) continue;
                reply = one;
                hitAt = p;
                break;
            } catch (Throwable e) {
                fcLog("grab.java", "skipRegex", 930, "rid=" + rid + " rx=" + rxRaw + " index=" + p
                    + " 提取正则无效 err=" + e + " regex=" + regex);
            }
        }
        if (reply.length() == 0) {
            fcLog("grab.java", "skipMatch", 935, "rid=" + rid + " talker=" + talker
                + " sender=" + sender + " msgId=" + fcMsgId(msg) + " rx=" + rxRaw
                + " n=" + pats.size() + " len=" + content.length());
            continue;
        }
        fcLog("grab.java", "hitRegex", 940, "rid=" + rid + " index=" + hitAt + " n=" + pats.size()
            + " rx=" + rxRaw + " reply=" + reply);
        if (fcGrabAmtOn(rid)) {
            String gate = fcGrabAmountGate(content, true, fcGrabAmtMinRaw(rid));
            if (gate.length() > 0) {
                fcLog("grab.java", "skipAmount", 945, "rid=" + rid + " talker=" + talker
                    + " sender=" + sender + " msgId=" + fcMsgId(msg) + " gate=" + gate
                    + " len=" + content.length());
                continue;
            }
        }
        String chosen = fcGrabChooseReply(reply, fcGrabReplyFixed(rid), fcGrabReplyRaw(rid));
        if (chosen.length() == 0) {
            fcLog("grab.java", "skipReply", 953, "rid=" + rid + " 固定回复为空");
            continue;
        }
        reply = chosen;
        boolean grabFull = false;
        synchronized (fcGrabCountLock) {
            int used = fcGrabUsed(rid);
            int times = fcGrabTimes(rid);
            if (used >= times) {
                grabFull = true;
                fcLog("grab.java", "skipTimes", 963, "rid=" + rid + " talker=" + talker
                    + " sender=" + sender + " msgId=" + fcMsgId(msg)
                    + " used=" + used + " times=" + times);
            }
        }
        if (grabFull) continue;
        String key = "grab\t" + rid + "\t" + fcDedupKey(msg, talker);
        if (!fcTryMark(key)) {
            fcLog("grab.java", "skipDedup", 971, "rid=" + rid + " talker=" + talker + " msgId=" + fcMsgId(msg));
            continue;
        }
        if (sentReply.contains(reply)) {
            fcLog("grab.java", "skipSameReply", 975, "rid=" + rid + " talker=" + talker
                + " msgId=" + fcMsgId(msg) + " reply=" + reply);
            continue;
        }
        sentReply.add(reply);
        int usedNow = 0;
        boolean grabFullNow = false;
        int delayMs = 0;
        int leakSeq = 0;
        int epoch = 0;
        synchronized (fcGrabCountLock) {
            if (!fcGrabEnabled(rid)) {
                grabFullNow = true;
                fcLog("grab.java", "skipDisabled", 988, "rid=" + rid + " talker=" + talker
                    + " sender=" + sender + " msgId=" + fcMsgId(msg) + " reserved=0");
            } else {
                int used = fcGrabUsed(rid);
                int times = fcGrabTimes(rid);
                if (used >= times) {
                    grabFullNow = true;
                    fcLog("grab.java", "skipTimes", 995, "rid=" + rid + " talker=" + talker
                        + " sender=" + sender + " msgId=" + fcMsgId(msg)
                        + " used=" + used + " times=" + times + " reserved=0");
                } else {
                    usedNow = used + 1;
                    putInt(fck("grab_" + rid + "_used"), usedNow);
                    int[] leak = fcGrabReserveDelay(rid);
                    delayMs = leak[0];
                    leakSeq = leak[1];
                    epoch = fcGrabEpoch(rid);
                }
            }
        }
        if (grabFullNow) continue;
        fcGrabDispatch(rid, talker, sender, String.valueOf(fcMsgId(msg)), reply, content.length(), usedNow, leakSeq, epoch, delayMs);
    }
}

void fcGrabEnsureDelayPool() {
    if (fcGrabDelayPool != null) return;
    synchronized (fcGrabDelayLock) {
        if (fcGrabDelayPool != null) return;
        fcGrabDelayPool = Executors.newSingleThreadScheduledExecutor();
        fcLog("grab.java", "fcGrabEnsureDelayPool", 1018, "漏抢延迟线程已启动");
    }
}

void fcGrabShutdown() {
    ScheduledExecutorService pool;
    synchronized (fcGrabDelayLock) {
        pool = fcGrabDelayPool;
        fcGrabDelayPool = null;
    }
    if (pool == null) return;
    try {
        pool.shutdownNow();
        fcLog("grab.java", "fcGrabShutdown", 1031, "漏抢延迟线程已停止");
    } catch (Throwable e) {
        fcLog("grab.java", "fcGrabShutdown", 1033, "停止漏抢延迟线程失败 err=" + e);
    }
}

void fcGrabDispatch(final String rid, final String talker, final String sender, final String msgId, final String reply, final int contentLen, final int usedNow, final int leakSeq, final int epoch, final int delayMs) {
    if (delayMs <= 0) {
        fcGrabSend(rid, talker, sender, msgId, reply, contentLen, usedNow, leakSeq, epoch, 0);
        return;
    }
    try {
        synchronized (fcGrabDelayLock) {
            fcGrabEnsureDelayPool();
            fcGrabDelayPool.schedule(new Runnable() {
                public void run() {
                    try {
                        fcGrabSend(rid, talker, sender, msgId, reply, contentLen, usedNow, leakSeq, epoch, delayMs);
                    } catch (Throwable e) {
                        fcLog("grab.java", "fcGrabDispatch", 1050, "rid=" + rid + " 延迟发送失败 err=" + e
                            + " msgId=" + msgId + " reply=" + reply + " delayMs=" + delayMs);
                    }
                }
            }, (long) delayMs, TimeUnit.MILLISECONDS);
        }
        fcLog("grab.java", "fcGrabDispatch", 1056, "rid=" + rid + " 已排队晚发 delayMs=" + delayMs
            + " talker=" + talker + " sender=" + sender + " msgId=" + msgId
            + " reply=" + reply + " used=" + usedNow + " seq=" + leakSeq);
    } catch (Throwable e) {
        fcLog("grab.java", "fcGrabDispatch", 1060, "rid=" + rid + " 延迟排队失败，改为马上发 err=" + e
            + " msgId=" + msgId + " reply=" + reply);
        fcGrabSend(rid, talker, sender, msgId, reply, contentLen, usedNow, leakSeq, epoch, 0);
    }
}

void fcGrabSend(String rid, String talker, String sender, String msgId, String reply, int contentLen, int usedNow, int leakSeq, int epoch, int delayMs) {
    if (delayMs > 0 && fcGrabEpoch(rid) != epoch) {
        fcLog("grab.java", "fcGrabSend", 1068, "rid=" + rid + " 延迟发送取消，规则已重置 talker=" + talker
            + " sender=" + sender + " msgId=" + msgId + " reply=" + reply
            + " delayMs=" + delayMs + " used=" + usedNow + " epoch=" + epoch);
        return;
    }
    try {
        sendText(talker, reply);
        fcLog("grab.java", "sendText", 1075, "rid=" + rid + " talker=" + talker
            + " sender=" + sender + " msgId=" + msgId
            + " reply=" + reply + " len=" + contentLen
            + " used=" + usedNow + " times=" + fcGrabTimes(rid)
            + " rx=" + fcGrabRuleRxRaw(rid)
            + " delayMs=" + delayMs);
    } catch (Throwable e) {
        boolean rolled = false;
        synchronized (fcGrabCountLock) {
            if (fcGrabEpoch(rid) == epoch) {
                int cur = fcGrabUsed(rid);
                if (cur > 0) {
                    putInt(fck("grab_" + rid + "_used"), cur - 1);
                    rolled = true;
                }
                int seq = getInt(fck("grab_" + rid + "_leak_seq"), 0);
                if (leakSeq > 0 && seq == leakSeq) putInt(fck("grab_" + rid + "_leak_seq"), seq - 1);
            }
        }
        fcLog("grab.java", "sendText", 1094, "rid=" + rid + " err=" + e + " talker=" + talker
            + " reply=" + reply + " rollback=" + (rolled ? 1 : 0) + " delayMs=" + delayMs);
    }
}

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

// 收单：项目配置、私聊交单、交单汇总。账单图片不再在插件里识别。
Set fcSoIds() {
    Set ids = getStringSet(fck("so_ids"), null);
    return ids != null ? new HashSet(ids) : new HashSet();
}

void fcSoSaveIds(Set ids) {
    putStringSet(fck("so_ids"), ids);
}

List fcSoSortedIds() {
    List sorted = new ArrayList(fcSoIds());
    for (int i = 0; i < sorted.size(); i++) {
        for (int j = i + 1; j < sorted.size(); j++) {
            int a = 0;
            int b = 0;
            try {
                a = Integer.parseInt(String.valueOf(sorted.get(i)));
            } catch (Throwable e) {}
            try {
                b = Integer.parseInt(String.valueOf(sorted.get(j)));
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

String fcSoDate(String pid) {
    String v = getString(fck("so_" + pid + "_date"), "");
    return v == null ? "" : v.trim();
}

String fcSoShortDate(String date) {
    if (date == null) return "";
    date = date.trim();
    if (date.length() == 10 && date.charAt(4) == '-' && date.charAt(7) == '-') return date.substring(2);
    return date;
}

String fcSoNameOf(String pid) {
    String v = getString(fck("so_" + pid + "_name"), "");
    return v == null ? "" : v.trim();
}

boolean fcSoOn(String pid) {
    return getBoolean(fck("so_" + pid + "_on"), false);
}

void fcSoSetOn(String pid, boolean on) {
    putBoolean(fck("so_" + pid + "_on"), on);
    fcLog("order.java", "fcSoSetOn", 67, "pid=" + pid + " on=" + on);
}

boolean fcSoQtyOn(String pid) {
    return getBoolean(fck("so_" + pid + "_qty_on"), true);
}

boolean fcSoAmtOn(String pid) {
    return getBoolean(fck("so_" + pid + "_amt_on"), false);
}

boolean fcSoImgOn(String pid) {
    return getBoolean(fck("so_" + pid + "_img_on"), false);
}

String fcSoClean(String text) {
    if (text == null) return "";
    return text.replace('\t', ' ').replace('\n', ' ').replace('\r', ' ').trim();
}

String fcSoSaveProject(String pid, String date, String name, boolean on, boolean qtyOn, boolean amtOn, boolean imgOn) {
    boolean isNew = (pid == null || pid.length() == 0);
    date = fcSoClean(date);
    name = fcSoClean(name);
    if (date.length() == 8 && date.charAt(2) == '-' && date.charAt(5) == '-') date = "20" + date;
    if (date.length() == 0 || name.length() == 0) return "请填写日期和项目名";
    if (qtyOn || amtOn) imgOn = false;
    if (!qtyOn && !amtOn) {
        if (imgOn) return "请改为交单数量或交单金额。这个项目原来按图片交单，插件已不再识别账单";
        return "请选择交单数量或交单金额";
    }
    if (isNew) {
        int nextId = getInt(fck("so_next"), 1);
        pid = String.valueOf(nextId);
        Set ids = fcSoIds();
        ids.add(pid);
        fcSoSaveIds(ids);
        putInt(fck("so_next"), nextId + 1);
    }
    putString(fck("so_" + pid + "_date"), date);
    putString(fck("so_" + pid + "_name"), name);
    putBoolean(fck("so_" + pid + "_on"), on);
    putBoolean(fck("so_" + pid + "_qty_on"), qtyOn);
    putBoolean(fck("so_" + pid + "_amt_on"), amtOn);
    putBoolean(fck("so_" + pid + "_img_on"), imgOn);
    fcLog("order.java", "fcSoSaveProject", 108, "pid=" + pid + " new=" + isNew
        + " date=" + date + " name=" + name + " on=" + on + " qty=" + qtyOn + " amt=" + amtOn + " img=" + imgOn);
    if (isNew) return "已添加交单项目#" + pid + "，打开开关后才收单";
    return "已更新交单项目#" + pid;
}

void fcSoDeleteProject(String pid) {
    if (pid == null || pid.length() == 0) return;
    Set ids = fcSoIds();
    ids.remove(pid);
    fcSoSaveIds(ids);
    putString(fck("so_" + pid + "_date"), "");
    putString(fck("so_" + pid + "_name"), "");
    putBoolean(fck("so_" + pid + "_on"), false);
    putBoolean(fck("so_" + pid + "_qty_on"), false);
    putBoolean(fck("so_" + pid + "_amt_on"), false);
    putBoolean(fck("so_" + pid + "_img_on"), false);
    putString(fck("so_" + pid + "_rows"), "");
    putString(fck("so_" + pid + "_bills"), "");
    fcLog("order.java", "fcSoDeleteProject", 127, "pid=" + pid);
}

List fcSoRows(String pid) {
    List out = new ArrayList();
    String raw = getString(fck("so_" + pid + "_rows"), "");
    if (raw == null || raw.length() == 0) return out;
    String[] lines = raw.split("\n");
    for (int i = 0; i < lines.length; i++) {
        String line = lines[i];
        if (line == null || line.length() == 0) continue;
        String[] parts = line.split("\t", 4);
        if (parts.length < 3) continue;
        String wxid = parts[0].trim();
        if (wxid.length() == 0) continue;
        Map row = new HashMap();
        row.put("wxid", wxid);
        row.put("name", parts[1]);
        row.put("qty", parts[2].trim());
        row.put("amt", parts.length > 3 ? parts[3].trim() : "");
        out.add(row);
    }
    return out;
}

void fcSoWriteRows(String pid, List rows) {
    StringBuilder sb = new StringBuilder();
    for (int i = 0; i < rows.size(); i++) {
        Map row = (Map) rows.get(i);
        if (i > 0) sb.append('\n');
        sb.append(String.valueOf(row.get("wxid"))).append('\t');
        sb.append(fcSoClean(String.valueOf(row.get("name")))).append('\t');
        sb.append(String.valueOf(row.get("qty"))).append('\t');
        String amt = row.get("amt") == null ? "" : String.valueOf(row.get("amt"));
        if ("null".equals(amt)) amt = "";
        sb.append(fcSoClean(amt));
    }
    putString(fck("so_" + pid + "_rows"), sb.toString());
}

int fcSoQtyOf(String pid, String wxid) {
    List rows = fcSoRows(pid);
    for (int i = 0; i < rows.size(); i++) {
        Map row = (Map) rows.get(i);
        if (wxid.equals(String.valueOf(row.get("wxid")))) {
            try {
                return Integer.parseInt(String.valueOf(row.get("qty")));
            } catch (Throwable e) {
                return 0;
            }
        }
    }
    return 0;
}

String fcSoAmtOf(String pid, String wxid) {
    List rows = fcSoRows(pid);
    for (int i = 0; i < rows.size(); i++) {
        Map row = (Map) rows.get(i);
        if (wxid.equals(String.valueOf(row.get("wxid")))) {
            Object v = row.get("amt");
            if (v == null) return "";
            String s = String.valueOf(v).trim();
            if ("null".equals(s)) return "";
            return s;
        }
    }
    return "";
}

void fcSoSaveUser(String pid, String wxid, String name, boolean setQty, int qty, boolean setAmt, String detail) {
    synchronized (fcSoLock) {
    List rows = fcSoRows(pid);
    boolean found = false;
    int oldQty = 0;
    String oldAmt = "";
    for (int i = 0; i < rows.size(); i++) {
        Map row = (Map) rows.get(i);
        if (!wxid.equals(String.valueOf(row.get("wxid")))) continue;
        found = true;
        try {
            oldQty = Integer.parseInt(String.valueOf(row.get("qty")));
        } catch (Throwable e) {}
        Object av = row.get("amt");
        if (av != null && !"null".equals(String.valueOf(av))) oldAmt = String.valueOf(av).trim();
        break;
    }
    int newQty = setQty ? qty : oldQty;
    String newAmt = setAmt ? (detail == null ? "" : detail) : oldAmt;
    if (newQty < 0) newQty = 0;
    if (newAmt == null || "null".equals(newAmt)) newAmt = "";
    boolean keep = newQty > 0 || newAmt.length() > 0;
    List next = new ArrayList();
    boolean written = false;
    for (int i = 0; i < rows.size(); i++) {
        Map row = (Map) rows.get(i);
        if (wxid.equals(String.valueOf(row.get("wxid")))) {
            if (keep && !written) {
                Map saved = new HashMap();
                saved.put("wxid", wxid);
                saved.put("name", fcSoClean(name));
                saved.put("qty", String.valueOf(newQty));
                saved.put("amt", fcSoClean(newAmt));
                next.add(saved);
                written = true;
            }
        } else {
            next.add(row);
        }
    }
    if (keep && !written) {
        Map saved = new HashMap();
        saved.put("wxid", wxid);
        saved.put("name", fcSoClean(name));
        saved.put("qty", String.valueOf(newQty));
        saved.put("amt", fcSoClean(newAmt));
        next.add(saved);
    }
    fcSoWriteRows(pid, next);
    fcLog("order.java", "fcSoSaveUser", 246, "pid=" + pid + " wxid=" + wxid
        + " found=" + found + " qty=" + newQty + " amt=" + newAmt);
    }
}

long fcSoPartCents(String p) {
    if (p == null || p.length() == 0 || p.length() > 9) return -1;
    int dot = p.indexOf('.');
    String whole = dot < 0 ? p : p.substring(0, dot);
    String frac = dot < 0 ? "" : p.substring(dot + 1);
    if (dot >= 0 && (frac.length() == 0 || frac.length() > 2)) return -1;
    if (whole.length() == 0 || whole.length() > 6) return -1;
    if (whole.charAt(0) == '0' && whole.length() > 1) return -1;
    for (int c = 0; c < whole.length(); c++) {
        char ch = whole.charAt(c);
        if (ch < '0' || ch > '9') return -1;
    }
    for (int c = 0; c < frac.length(); c++) {
        char ch = frac.charAt(c);
        if (ch < '0' || ch > '9') return -1;
    }
    long yuan = 0;
    long fen = 0;
    try {
        yuan = Long.parseLong(whole);
        if (frac.length() == 1) fen = Long.parseLong(frac) * 10;
        else if (frac.length() == 2) fen = Long.parseLong(frac);
    } catch (Throwable e) {
        return -1;
    }
    if (yuan > 999999) return -1;
    long cents = yuan * 100 + fen;
    if (cents <= 0) return -1;
    return cents;
}

String fcSoMoney(long cents) {
    if (cents < 0) cents = 0;
    long yuan = cents / 100;
    int fen = (int) (cents % 100);
    if (fen == 0) return String.valueOf(yuan);
    if (fen % 10 == 0) return yuan + "." + (fen / 10);
    String frac = fen < 10 ? "0" + fen : String.valueOf(fen);
    return yuan + "." + frac;
}

String fcSoNormAmt(String text) {
    if (text == null) return null;
    text = text.trim().replace('＋', '+').replace('．', '.').replace(" ", "");
    if (text.length() == 0 || text.length() > 800) return null;
    String[] parts = text.split("\\+", -1);
    if (parts.length == 0 || parts.length > 100) return null;
    StringBuilder sb = new StringBuilder();
    for (int i = 0; i < parts.length; i++) {
        long cents = fcSoPartCents(parts[i]);
        if (cents < 0) return null;
        if (i > 0) sb.append('+');
        sb.append(fcSoMoney(cents));
    }
    return sb.toString();
}

long fcSoAmtSum(String detail) {
    if (detail == null || detail.length() == 0) return 0;
    String[] parts = detail.split("\\+");
    long sum = 0;
    for (int i = 0; i < parts.length; i++) {
        long cents = fcSoPartCents(parts[i]);
        if (cents > 0) sum += cents;
    }
    return sum;
}

String fcSoAmtText(String detail) {
    if (detail == null) return "";
    detail = detail.trim();
    if (detail.length() == 0 || "null".equals(detail)) return "";
    if (detail.indexOf('+') < 0) return detail;
    return detail + "=" + fcSoMoney(fcSoAmtSum(detail));
}

String fcSoUserName(String wxid, String talker, String fallback) {
    try {
        String n = null;
        if (talker != null && talker.endsWith("@chatroom")) n = getFriendName(wxid, talker);
        else n = getFriendName(wxid);
        if (n != null) {
            n = n.trim();
            if (n.length() > 0 && !"null".equalsIgnoreCase(n)) return n;
        }
    } catch (Throwable e) {}
    if (fallback != null) {
        String n = fallback.trim();
        if (n.length() > 0 && !"null".equalsIgnoreCase(n)) return n;
    }
    return wxid == null ? "" : wxid;
}

String fcSoWaitKey(String talker, String sender) {
    return talker + "\n" + sender;
}

void fcSoPutWait(String talker, String sender, String mode, String phase, List ids, String pid, String qty) {
    Map wait = new HashMap();
    wait.put("mode", mode);
    wait.put("phase", phase);
    wait.put("ids", ids);
    wait.put("pid", pid == null ? "" : pid);
    wait.put("qty", qty == null ? "" : qty);
    wait.put("t", Long.valueOf(System.currentTimeMillis()));
    wait.put("busy", Integer.valueOf(0));
    wait.put("end", Boolean.FALSE);
    synchronized (fcSoLock) {
        int gen = 1;
        Object old = fcSoWait.get(fcSoWaitKey(talker, sender));
        if (old instanceof Map) {
            Object gv = ((Map) old).get("gen");
            if (gv instanceof Integer) gen = ((Integer) gv).intValue() + 1;
            if (gen > 1000000) gen = 1;
        }
        wait.put("gen", Integer.valueOf(gen));
        fcSoWait.put(fcSoWaitKey(talker, sender), wait);
    }
}

Map fcSoGetWait(String talker, String sender, boolean dropExpired) {
    String key = fcSoWaitKey(talker, sender);
    synchronized (fcSoLock) {
        Object v = fcSoWait.get(key);
        if (!(v instanceof Map)) return null;
        Map wait = (Map) v;
        long saved = 0;
        Object tv = wait.get("t");
        if (tv instanceof Number) saved = ((Number) tv).longValue();
        long limit = FC_SO_WAIT_MS;
        int busy = 0;
        if ("img".equals(String.valueOf(wait.get("phase")))) {
            limit = FC_SO_IMG_WAIT_MS;
            Object bv = wait.get("busy");
            if (bv instanceof Integer) busy = ((Integer) bv).intValue();
        }
        if (busy <= 0 && System.currentTimeMillis() - saved > limit) {
            if (dropExpired) fcSoWait.remove(key);
            return null;
        }
        return wait;
    }
}

void fcSoClearWait(String talker, String sender) {
    synchronized (fcSoLock) {
        fcSoWait.remove(fcSoWaitKey(talker, sender));
    }
}

void fcSoReply(String talker, String sender, String body) {
    String text = body == null ? "" : body;
    sendText(talker, text);
    fcLog("order.java", "fcSoReply", 404, "talker=" + talker + " sender=" + sender + " len=" + text.length());
}

boolean fcSoDigits(String text) {
    if (text == null || text.length() == 0 || text.length() > 9) return false;
    for (int i = 0; i < text.length(); i++) {
        char c = text.charAt(i);
        if (c < '0' || c > '9') return false;
    }
    return true;
}

String fcSoProjectLine(String pid) {
    String date = fcSoShortDate(fcSoDate(pid));
    String name = fcSoNameOf(pid);
    if (date.length() == 0) date = "未填日期";
    if (name.length() == 0) name = "未填项目";
    return date + " " + name;
}

String fcSoTitle(String pid) {
    String name = fcSoNameOf(pid);
    if (name.length() == 0) name = "未填项目";
    return "【" + name + "】";
}

void fcSoStartNew(String talker, String sender) {
    List ids = fcSoSortedIds();
    List open = new ArrayList();
    for (int i = 0; i < ids.size(); i++) {
        String pid = String.valueOf(ids.get(i));
        if (fcSoOn(pid)) open.add(pid);
    }
    if (open.isEmpty()) {
        fcSoClearWait(talker, sender);
        fcSoReply(talker, sender, "当前没有开放的交单项目");
        return;
    }
    StringBuilder sb = new StringBuilder();
    sb.append("交单项目：\n");
    for (int i = 0; i < open.size(); i++) {
        sb.append("\n").append(i + 1).append(". ").append(fcSoProjectLine(String.valueOf(open.get(i))));
    }
    sb.append("\n\n请回复序号，例如 1");
    sb.append("\n\n每次只能交单一个项目，需要查看发送【我的交单】，需要删除发送【删除交单】");
    fcSoPutWait(talker, sender, "new", "pick", open, "", "");
    fcSoReply(talker, sender, sb.toString());
    fcLog("order.java", "fcSoStartNew", 451, "sender=" + sender + " open=" + open.size());
}

void fcSoStartMine(String talker, String sender) {
    List mine = fcSoSubmitted(sender);
    if (mine.isEmpty()) {
        fcSoClearWait(talker, sender);
        fcSoReply(talker, sender, "你还没有交单");
        fcLog("order.java", "fcSoStartMine", 459, "sender=" + sender + " projects=0");
        return;
    }
    StringBuilder sb = new StringBuilder();
    sb.append("我的交单：");
    for (int i = 0; i < mine.size(); i++) {
        String pid = String.valueOf(mine.get(i));
        String date = fcSoShortDate(fcSoDate(pid));
        String name = fcSoNameOf(pid);
        if (date.length() == 0) date = "未填日期";
        if (name.length() == 0) name = "未填项目";
        sb.append("\n\n").append(i + 1).append(". 【").append(date).append(" ").append(name).append("】");
        if (!fcSoOn(pid)) sb.append(" [已关闭交单]");
        int qty = fcSoQtyOf(pid, sender);
        if (qty > 0) sb.append("\n数量：").append(qty);
        String amt = fcSoAmtOf(pid, sender);
        if (amt.length() > 0) sb.append("\n本金：").append(fcSoAmtText(amt));
        List imgMine = fcSoUserBills(pid, sender);
        if (imgMine.size() > 0) sb.append("\n").append(fcSoImgReport(imgMine));
    }
    sb.append("\n\n回复项目的序号，可修改交单内容，例如：1");
    fcSoPutWait(talker, sender, "edit", "pick", mine, "", "");
    fcSoReply(talker, sender, sb.toString());
    fcLog("order.java", "fcSoStartMine", 482, "sender=" + sender + " projects=" + mine.size());
}

List fcSoSubmitted(String sender) {
    List ids = fcSoSortedIds();
    List mine = new ArrayList();
    for (int i = 0; i < ids.size(); i++) {
        String pid = String.valueOf(ids.get(i));
        if (fcSoQtyOf(pid, sender) > 0 || fcSoAmtOf(pid, sender).length() > 0 || fcSoUserBills(pid, sender).size() > 0) mine.add(pid);
    }
    return mine;
}

void fcSoStartDelete(String talker, String sender) {
    List mine = fcSoSubmitted(sender);
    if (mine.isEmpty()) {
        fcSoClearWait(talker, sender);
        fcSoReply(talker, sender, "你还没有交单");
        fcLog("order.java", "fcSoStartDelete", 500, "sender=" + sender + " projects=0");
        return;
    }
    StringBuilder sb = new StringBuilder();
    sb.append("删除交单：\n");
    for (int i = 0; i < mine.size(); i++) {
        String pid = String.valueOf(mine.get(i));
        sb.append("\n").append(i + 1).append(". ").append(fcSoProjectLine(pid));
        int qty = fcSoQtyOf(pid, sender);
        if (qty > 0) sb.append(" 已交数量 ").append(qty);
        String amt = fcSoAmtOf(pid, sender);
        if (amt.length() > 0) sb.append(" 已交金额 ").append(amt);
        int imgCount = fcSoUserBills(pid, sender).size();
        if (imgCount > 0) sb.append(" 已交图片 ").append(imgCount).append(" 单");
    }
    sb.append("\n\n请回复要删除的序号");
    fcSoPutWait(talker, sender, "del", "pick", mine, "", "");
    fcSoReply(talker, sender, sb.toString());
    fcLog("order.java", "fcSoStartDelete", 518, "sender=" + sender + " projects=" + mine.size());
}

String fcSoQtyAsk(String pid, String mode) {
    String ask = fcSoTitle(pid) + "\n请输入交单数量，毕业几单就输入几，正整数，例如1";
    if ("edit".equals(mode)) ask = ask + "\n回复 0 取消该项目交单";
    return ask;
}

String fcSoPairAsk(String pid, String mode) {
    String ask = fcSoTitle(pid) + "\n请输入数量和每单的本金金额，毕业几单就输入几，格式：数量，每单本金相加。\n例如\n3，100+200+300\n2，50+60";
    if ("edit".equals(mode)) ask = ask + "\n回复 0 取消该项目交单";
    return ask;
}

String fcSoPairBad(String pid) {
    return fcSoTitle(pid) + "\n格式不对，请修改。毕业几单就输入几，格式：数量，每单本金相加。逗号可以用英文或中文。\n例如\n3，100+200+300";
}

int fcSoCommaAt(String text) {
    int en = text.indexOf(',');
    int cn = text.indexOf('，');
    if (en < 0) return cn;
    if (cn < 0) return en;
    return en < cn ? en : cn;
}

String fcSoAmtAsk(String pid, String mode) {
    String ask = fcSoTitle(pid) + "\n请输入每单的本金金额，多项用加号连接，例如 1+2+3，小数最多两位";
    if ("edit".equals(mode)) ask = ask + "\n回复 0 取消该项目交单";
    return ask;
}

String fcSoAmtBad(String pid) {
    return fcSoTitle(pid) + "\n格式不对，请修改。请填写每单的本金金额，用加号连接，小数最多两位，例如 1+2+3";
}

void fcSoReplyDone(String talker, String sender, String pid, String mode, boolean cancelled, int qty, String detail) {
    StringBuilder sb = new StringBuilder();
    sb.append(fcSoTitle(pid)).append("\n");
    if (cancelled) sb.append("已取消交单");
    else if ("edit".equals(mode)) sb.append("已修改交单");
    else sb.append("交单成功");
    sb.append("\n交单日期：").append(fcSoShortDate(fcSoDate(pid)));
    if (!cancelled && fcSoQtyOn(pid)) sb.append("\n交单数量：").append(qty);
    if (!cancelled && fcSoAmtOn(pid)) sb.append("\n交单金额：").append(fcSoAmtText(detail));
    if (!cancelled && !"edit".equals(mode)) {
        sb.append("\n\n可以发送「我的交单」或「删除交单」");
    }
    fcSoReply(talker, sender, sb.toString());
}

boolean fcSoAskAfterPick(String talker, String sender, String mode, List ids, String pid) {
    if (fcSoImgOn(pid) && !fcSoQtyOn(pid) && !fcSoAmtOn(pid)) {
        fcSoClearWait(talker, sender);
        fcSoReply(talker, sender, fcSoTitle(pid) + "\n这个项目原来按图片交单。插件已不再识别账单，请使用「订单识别」应用");
        fcLog("order.java", "fcSoAskAfterPick", 574, "图片交单已移除 sender=" + sender + " pid=" + pid);
        return true;
    }
    if (!fcSoQtyOn(pid) && !fcSoAmtOn(pid)) {
        fcSoClearWait(talker, sender);
        fcSoReply(talker, sender, fcSoTitle(pid) + "\n该项目未设置交单数量或交单金额");
        return true;
    }
    if (fcSoQtyOn(pid) && fcSoAmtOn(pid)) {
        fcSoPutWait(talker, sender, mode, "pair", ids, pid, "");
        fcSoReply(talker, sender, fcSoPairAsk(pid, mode));
        return true;
    }
    if (fcSoQtyOn(pid)) {
        fcSoPutWait(talker, sender, mode, "qty", ids, pid, "");
        fcSoReply(talker, sender, fcSoQtyAsk(pid, mode));
        return true;
    }
    fcSoPutWait(talker, sender, mode, "amt", ids, pid, "");
    fcSoReply(talker, sender, fcSoAmtAsk(pid, mode));
    return true;
}

boolean fcSoApplyNumber(String talker, String sender, String text) {
    Map wait = fcSoGetWait(talker, sender, true);
    if (wait == null) return false;
    String mode = String.valueOf(wait.get("mode"));
    String phase = String.valueOf(wait.get("phase"));
    List ids = (List) wait.get("ids");
    if (ids == null) ids = new ArrayList();
    int num = 0;
    try {
        num = Integer.parseInt(text);
    } catch (Throwable e) {
        fcSoReply(talker, sender, "请回复数字");
        return true;
    }
    if ("pick".equals(phase)) {
        if (num < 1 || num > ids.size()) {
            fcSoPutWait(talker, sender, mode, "pick", ids, "", "");
            fcSoReply(talker, sender, "请回复列表中的序号");
            return true;
        }
        String pid = String.valueOf(ids.get(num - 1));
        if ("del".equals(mode)) {
            String who = fcSoUserName(sender, talker, "");
            fcSoSaveUser(pid, sender, who, true, 0, true, "");
            fcSoClearUserBills(pid, sender);
            fcSoClearWait(talker, sender);
            fcSoReply(talker, sender, fcSoTitle(pid) + "\n已删除交单");
            fcLog("order.java", "fcSoApplyNumber", 628, "phase=pick delete sender=" + sender + " pid=" + pid);
            return true;
        }
        if ("edit".equals(mode) && !fcSoOn(pid)) {
            fcSoPutWait(talker, sender, mode, "pick", ids, "", "");
            fcSoReply(talker, sender, "该项目已停止收单，不能修改");
            return true;
        }
        fcSoAskAfterPick(talker, sender, mode, ids, pid);
        fcLog("order.java", "fcSoApplyNumber", 637, "phase=pick sender=" + sender + " pid=" + pid);
        return true;
    }
    if (!"qty".equals(phase)) return false;
    String pid = String.valueOf(wait.get("pid"));
    if (num > 999999) {
        fcSoPutWait(talker, sender, mode, "qty", ids, pid, "");
        fcSoReply(talker, sender, "数量过大");
        return true;
    }
    if (!"edit".equals(mode) && num <= 0) {
        fcSoPutWait(talker, sender, mode, "qty", ids, pid, "");
        fcSoReply(talker, sender, fcSoQtyAsk(pid, mode));
        return true;
    }
    if (!fcSoOn(pid)) {
        fcSoClearWait(talker, sender);
        fcSoReply(talker, sender, "该项目已停止收单");
        return true;
    }
    String who = fcSoUserName(sender, talker, "");
    if (num <= 0) {
        fcSoSaveUser(pid, sender, who, true, 0, true, "");
        fcSoClearUserBills(pid, sender);
        fcSoClearWait(talker, sender);
        fcSoReplyDone(talker, sender, pid, mode, true, 0, "");
        fcLog("order.java", "fcSoApplyNumber", 663, "phase=qty cancel sender=" + sender + " pid=" + pid);
        return true;
    }
    fcSoSaveUser(pid, sender, who, true, num, false, "");
    fcSoClearWait(talker, sender);
    fcSoReplyDone(talker, sender, pid, mode, false, num, "");
    fcLog("order.java", "fcSoApplyNumber", 669, "phase=qty sender=" + sender + " pid=" + pid + " qty=" + num);
    return true;
}

boolean fcSoApplyAmount(String talker, String sender, String text) {
    Map wait = fcSoGetWait(talker, sender, true);
    if (wait == null) return false;
    if (!"amt".equals(String.valueOf(wait.get("phase")))) return false;
    String mode = String.valueOf(wait.get("mode"));
    String pid = String.valueOf(wait.get("pid"));
    List ids = (List) wait.get("ids");
    if (ids == null) ids = new ArrayList();
    String qtyText = wait.get("qty") == null ? "" : String.valueOf(wait.get("qty"));
    if ("null".equals(qtyText)) qtyText = "";
    int qty = 0;
    try {
        if (qtyText.length() > 0) qty = Integer.parseInt(qtyText);
    } catch (Throwable e) {}
    if (!fcSoOn(pid)) {
        fcSoClearWait(talker, sender);
        fcSoReply(talker, sender, "该项目已停止收单");
        return true;
    }
    String raw = text == null ? "" : text.trim();
    if ("edit".equals(mode) && "0".equals(raw)) {
        String who = fcSoUserName(sender, talker, "");
        fcSoSaveUser(pid, sender, who, true, 0, true, "");
        fcSoClearUserBills(pid, sender);
        fcSoClearWait(talker, sender);
        fcSoReplyDone(talker, sender, pid, mode, true, 0, "");
        fcLog("order.java", "fcSoApplyAmount", 699, "cancel sender=" + sender + " pid=" + pid);
        return true;
    }
    String detail = fcSoNormAmt(raw);
    if (detail == null) {
        fcSoPutWait(talker, sender, mode, "amt", ids, pid, qtyText);
        fcSoReply(talker, sender, fcSoAmtBad(pid));
        fcLog("order.java", "fcSoApplyAmount", 706, "bad sender=" + sender + " pid=" + pid + " text=" + raw);
        return true;
    }
    if (fcSoQtyOn(pid) && qty > 0) {
        int count = 1;
        for (int i = 0; i < detail.length(); i++) {
            if (detail.charAt(i) == '+') count++;
        }
        if (count != qty) {
            fcSoPutWait(talker, sender, mode, "amt", ids, pid, qtyText);
            fcSoReply(talker, sender, fcSoTitle(pid) + "\n数量是 " + qty + "，每单本金有 " + count + " 笔，请修改");
            fcLog("order.java", "fcSoApplyAmount", 717, "count sender=" + sender + " pid=" + pid + " qty=" + qty + " count=" + count);
            return true;
        }
    }
    String who = fcSoUserName(sender, talker, "");
    boolean setQty = fcSoQtyOn(pid);
    fcSoSaveUser(pid, sender, who, setQty, qty, true, detail);
    fcSoClearWait(talker, sender);
    fcSoReplyDone(talker, sender, pid, mode, false, qty, detail);
    fcLog("order.java", "fcSoApplyAmount", 726, "ok sender=" + sender + " pid=" + pid + " qty=" + qty + " amt=" + detail + " sum=" + fcSoMoney(fcSoAmtSum(detail)));
    return true;
}

boolean fcSoApplyPair(String talker, String sender, String text) {
    Map wait = fcSoGetWait(talker, sender, true);
    if (wait == null) return false;
    if (!"pair".equals(String.valueOf(wait.get("phase")))) return false;
    String mode = String.valueOf(wait.get("mode"));
    String pid = String.valueOf(wait.get("pid"));
    List ids = (List) wait.get("ids");
    if (ids == null) ids = new ArrayList();
    if (!fcSoOn(pid)) {
        fcSoClearWait(talker, sender);
        fcSoReply(talker, sender, "该项目已停止收单");
        return true;
    }
    String raw = text == null ? "" : text.trim();
    if ("edit".equals(mode) && "0".equals(raw)) {
        String who = fcSoUserName(sender, talker, "");
        fcSoSaveUser(pid, sender, who, true, 0, true, "");
        fcSoClearUserBills(pid, sender);
        fcSoClearWait(talker, sender);
        fcSoReplyDone(talker, sender, pid, mode, true, 0, "");
        fcLog("order.java", "fcSoApplyPair", 750, "cancel sender=" + sender + " pid=" + pid);
        return true;
    }
    int comma = fcSoCommaAt(raw);
    String left = "";
    String right = "";
    if (comma > 0 && comma < raw.length() - 1) {
        left = raw.substring(0, comma).trim();
        right = raw.substring(comma + 1).trim();
    }
    int num = 0;
    boolean qtyOk = fcSoDigits(left);
    if (qtyOk) {
        try {
            num = Integer.parseInt(left);
        } catch (Throwable e) {
            qtyOk = false;
        }
    }
    String detail = qtyOk ? fcSoNormAmt(right) : null;
    if (!qtyOk || num <= 0 || num > 999999 || detail == null) {
        fcSoPutWait(talker, sender, mode, "pair", ids, pid, "");
        fcSoReply(talker, sender, fcSoPairBad(pid));
        fcLog("order.java", "fcSoApplyPair", 773, "bad sender=" + sender + " pid=" + pid + " text=" + raw);
        return true;
    }
    int count = 1;
    for (int i = 0; i < detail.length(); i++) {
        if (detail.charAt(i) == '+') count++;
    }
    if (count != num) {
        fcSoPutWait(talker, sender, mode, "pair", ids, pid, "");
        fcSoReply(talker, sender, fcSoTitle(pid) + "\n数量是 " + num + "，每单本金有 " + count + " 笔，请修改");
        fcLog("order.java", "fcSoApplyPair", 783, "count sender=" + sender + " pid=" + pid + " qty=" + num + " count=" + count);
        return true;
    }
    String who = fcSoUserName(sender, talker, "");
    fcSoSaveUser(pid, sender, who, true, num, true, detail);
    fcSoClearWait(talker, sender);
    fcSoReplyDone(talker, sender, pid, mode, false, num, detail);
    fcLog("order.java", "fcSoApplyPair", 790, "ok sender=" + sender + " pid=" + pid + " qty=" + num + " amt=" + detail);
    return true;
}

String fcSoField(String text) {
    String s = fcSoClean(text);
    if ("null".equals(s)) return "";
    return s;
}

List fcSoBills(String pid) {
    List out = new ArrayList();
    String raw = getString(fck("so_" + pid + "_bills"), "");
    if (raw == null || raw.length() == 0) return out;
    String[] lines = raw.split("\n");
    for (int i = 0; i < lines.length; i++) {
        String line = lines[i];
        if (line == null || line.length() == 0) continue;
        String[] parts = line.split("\t", 7);
        if (parts.length < 5) continue;
        String wxid = parts[0].trim();
        if (wxid.length() == 0) continue;
        Map bill = new HashMap();
        bill.put("wxid", wxid);
        bill.put("name", parts[1]);
        bill.put("origin", parts[2].trim());
        bill.put("paid", parts[3].trim());
        bill.put("card", parts[4].trim());
        bill.put("time", parts.length > 5 ? parts[5].trim() : "");
        bill.put("title", parts.length > 6 ? parts[6].trim() : "");
        out.add(bill);
    }
    return out;
}

void fcSoWriteBills(String pid, List bills) {
    StringBuilder sb = new StringBuilder();
    for (int i = 0; i < bills.size(); i++) {
        Map bill = (Map) bills.get(i);
        if (i > 0) sb.append('\n');
        sb.append(fcSoField(String.valueOf(bill.get("wxid")))).append('\t');
        sb.append(fcSoField(String.valueOf(bill.get("name")))).append('\t');
        sb.append(fcSoField(String.valueOf(bill.get("origin")))).append('\t');
        sb.append(fcSoField(String.valueOf(bill.get("paid")))).append('\t');
        sb.append(fcSoField(String.valueOf(bill.get("card")))).append('\t');
        sb.append(fcSoField(String.valueOf(bill.get("time")))).append('\t');
        sb.append(fcSoField(String.valueOf(bill.get("title"))));
    }
    putString(fck("so_" + pid + "_bills"), sb.toString());
}

List fcSoUserBills(String pid, String wxid) {
    List all = fcSoBills(pid);
    List out = new ArrayList();
    for (int i = 0; i < all.size(); i++) {
        Map bill = (Map) all.get(i);
        if (wxid.equals(String.valueOf(bill.get("wxid")))) out.add(bill);
    }
    return out;
}

void fcSoClearUserBills(String pid, String wxid) {
    synchronized (fcSoLock) {
        List all = fcSoBills(pid);
        List next = new ArrayList();
        for (int i = 0; i < all.size(); i++) {
            Map bill = (Map) all.get(i);
            if (!wxid.equals(String.valueOf(bill.get("wxid")))) next.add(bill);
        }
        fcSoWriteBills(pid, next);
        fcLog("order.java", "fcSoClearUserBills", 860, "pid=" + pid + " wxid=" + wxid + " left=" + next.size());
    }
}

long fcSoBillCents(String amount) {
    if (amount == null) return 0L;
    String s = amount.trim();
    int dot = s.indexOf('.');
    String whole = dot >= 0 ? s.substring(0, dot) : s;
    String frac = dot >= 0 ? s.substring(dot + 1) : "";
    long yuan = 0L;
    boolean any = false;
    for (int i = 0; i < whole.length(); i++) {
        char c = whole.charAt(i);
        if (c < '0' || c > '9') continue;
        any = true;
        yuan = yuan * 10L + (c - '0');
    }
    long fen = 0L;
    int fracDigits = 0;
    for (int i = 0; i < frac.length() && fracDigits < 3; i++) {
        char c = frac.charAt(i);
        if (c < '0' || c > '9') continue;
        any = true;
        if (fracDigits < 2) fen = fen * 10L + (c - '0');
        fracDigits++;
        if (fracDigits == 3 && c >= '5') fen++;
    }
    if (!any) return 0L;
    if (fracDigits == 0) fen = 0L;
    else if (fracDigits == 1) fen = fen * 10L;
    if (fen >= 100L) {
        yuan += fen / 100L;
        fen = fen % 100L;
    }
    return yuan * 100L + fen;
}

String fcSoBillMoney(long cents) {
    if (cents < 0) cents = -cents;
    long yuan = cents / 100L;
    long fen = cents % 100L;
    String frac = fen < 10L ? "0" + fen : String.valueOf(fen);
    return yuan + "." + frac;
}

String fcSoFormula(List bills, String key) {
    StringBuilder sb = new StringBuilder();
    long sum = 0L;
    int n = bills == null ? 0 : bills.size();
    for (int i = 0; i < n; i++) {
        Map bill = (Map) bills.get(i);
        String num = fcSoField(String.valueOf(bill.get(key)));
        if (num.length() == 0) num = "0.00";
        if (sb.length() > 0) sb.append('+');
        sb.append(num);
        sum += fcSoBillCents(num);
    }
    if (sb.length() == 0) sb.append("0.00");
    String total = fcSoBillMoney(sum);
    sb.append('=').append(total);
    return sb.toString();
}

int fcSoImgMissing(List bills) {
    int miss = 0;
    if (bills == null) return 0;
    for (int i = 0; i < bills.size(); i++) {
        Map bill = (Map) bills.get(i);
        if (fcSoField(String.valueOf(bill.get("origin"))).length() == 0) miss++;
        if (fcSoField(String.valueOf(bill.get("paid"))).length() == 0) miss++;
    }
    return miss;
}

String fcSoImgReport(List bills) {
    int n = bills == null ? 0 : bills.size();
    String text = "原价：" + fcSoFormula(bills, "origin")
        + "\n实付价：" + fcSoFormula(bills, "paid")
        + "\n单数：" + n;
    int miss = fcSoImgMissing(bills);
    if (miss > 0) text = text + "\n未识别金额：" + miss + " 处，按 0 计入";
    return text;
}

boolean fcSoHandle(String talker, String sender, String content) {
    if (talker == null || talker.endsWith("@chatroom")) return false;
    if (fcSoSortedIds().isEmpty()) return false;
    if (sender == null) sender = "";
    String text = content == null ? "" : content.trim();
    if ("交单".equals(text)) {
        fcSoStartNew(talker, sender);
        return true;
    }
    if ("我的交单".equals(text) || "我的订单".equals(text)) {
        fcSoStartMine(talker, sender);
        return true;
    }
    if ("删除交单".equals(text)) {
        fcSoStartDelete(talker, sender);
        return true;
    }
    Map wait = fcSoGetWait(talker, sender, false);
    if (wait != null && "img".equals(String.valueOf(wait.get("phase")))) {
        fcSoClearWait(talker, sender);
        fcSoReply(talker, sender, "插件已不再识别账单图片，请使用「订单识别」应用");
        fcLog("order.java", "fcSoHandle", 962, "结束遗留的图片交单 sender=" + sender);
        return true;
    }
    if (wait != null && "pair".equals(String.valueOf(wait.get("phase")))) {
        return fcSoApplyPair(talker, sender, text);
    }
    if (wait != null && "amt".equals(String.valueOf(wait.get("phase")))) {
        return fcSoApplyAmount(talker, sender, text);
    }
    if (!fcSoDigits(text)) return false;
    return fcSoApplyNumber(talker, sender, text);
}

String fcSoSummaryRoom() {
    String room = "";
    try {
        room = getTargetTalker();
    } catch (Throwable e) {
        fcLog("order.java", "fcSoSummaryRoom", 1365, "getTargetTalker err=" + e);
    }
    if (room == null) room = "";
    return room.trim();
}

void fcSoSummary() {
    String room = fcSoSummaryRoom();
    if (room.length() == 0) {
        toast("没有当前会话，无法发送汇总");
        fcLog("order.java", "fcSoSummary", 1375, "当前会话为空");
        return;
    }
    List ids = fcSoSortedIds();
    if (ids.isEmpty()) {
        sendText(room, "还没有交单项目");
        fcLog("order.java", "fcSoSummary", 1381, "没有项目");
        return;
    }
    for (int i = 0; i < ids.size(); i++) {
        fcSoSendSummary(room, String.valueOf(ids.get(i)));
    }
    fcLog("order.java", "fcSoSummary", 1387, "projects=" + ids.size());
}

boolean fcSoSummaryDirect(String text) {
    if (text == null || !text.startsWith("交单汇总") || "交单汇总".equals(text)) return false;
    String rest = text.substring("交单汇总".length()).trim();
    if (!fcSoDigits(rest)) return false;
    String room = fcSoSummaryRoom();
    if (room.length() == 0) {
        toast("没有当前会话，无法发送汇总");
        fcLog("order.java", "fcSoSummaryDirect", 1397, "当前会话为空 text=" + text);
        return true;
    }
    List ids = fcSoSortedIds();
    int num = 0;
    try {
        num = Integer.parseInt(rest);
    } catch (Throwable e) {}
    if (num < 1 || num > ids.size()) {
        if (ids.isEmpty()) sendText(room, "还没有交单项目");
        else sendText(room, "没有这个序号");
        fcLog("order.java", "fcSoSummaryDirect", 1408, "序号无效 text=" + text + " size=" + ids.size());
        return true;
    }
    fcSoSendSummary(room, String.valueOf(ids.get(num - 1)));
    fcLog("order.java", "fcSoSummaryDirect", 1412, "text=" + text + " num=" + num);
    return true;
}

String fcSoNickName(String wxid, String fallback) {
    try {
        String n = getFriendNickName(wxid);
        if (n != null) {
            n = n.trim();
            if (n.length() > 0 && !"null".equalsIgnoreCase(n)) return n;
        }
    } catch (Throwable e) {}
    if (fallback != null) {
        String n = fallback.trim();
        if (n.length() > 0 && !"null".equalsIgnoreCase(n)) return n;
    }
    return wxid == null ? "" : wxid;
}

void fcSoSendSummary(String room, String pid) {
    List rows = fcSoRows(pid);
    StringBuilder sb = new StringBuilder();
    sb.append("日期：").append(fcSoShortDate(fcSoDate(pid)));
    sb.append(" 项目：").append(fcSoNameOf(pid));
    boolean qtyOn = fcSoQtyOn(pid);
    boolean amtOn = fcSoAmtOn(pid);
    boolean imgOn = fcSoImgOn(pid);
    if (imgOn && !qtyOn && !amtOn) sb.append("\n\n交单列表：原价，实付价");
    else sb.append("\n\n交单列表：数量，本金");
    int qtyTotal = 0;
    long amtTotal = 0;
    int people = 0;
    int amtPeople = 0;
    StringBuilder amtParts = new StringBuilder();
    for (int r = 0; r < rows.size(); r++) {
        Map row = (Map) rows.get(r);
        int qty = 0;
        try {
            qty = Integer.parseInt(String.valueOf(row.get("qty")));
        } catch (Throwable e) {}
        String detail = row.get("amt") == null ? "" : String.valueOf(row.get("amt")).trim();
        if ("null".equals(detail)) detail = "";
        boolean showQty = qtyOn && qty > 0;
        boolean showAmt = amtOn && detail.length() > 0;
        if (!showQty && !showAmt) continue;
        String wxid = String.valueOf(row.get("wxid"));
        String name = fcSoNickName(wxid, String.valueOf(row.get("name")));
        sb.append("\n").append(people + 1).append(". ").append(name).append(" ： ");
        if (showQty) sb.append(qty);
        if (showQty && showAmt) sb.append(" ， ");
        if (showAmt) sb.append(fcSoAmtText(detail));
        if (showQty) qtyTotal += qty;
        if (showAmt) {
            if (amtParts.length() > 0) amtParts.append('+');
            amtParts.append(detail);
            amtTotal += fcSoAmtSum(detail);
            amtPeople++;
        }
        people++;
    }
    List imgBills = fcSoBills(pid);
    int imgPeople = 0;
    if (imgBills.size() > 0) {
        List imgIds = new ArrayList();
        for (int i = 0; i < imgBills.size(); i++) {
            String wxid = String.valueOf(((Map) imgBills.get(i)).get("wxid"));
            if (!imgIds.contains(wxid)) imgIds.add(wxid);
        }
        if (people > 0) sb.append("\n");
        for (int i = 0; i < imgIds.size(); i++) {
            String wxid = String.valueOf(imgIds.get(i));
            List mine = new ArrayList();
            String savedName = "";
            for (int j = 0; j < imgBills.size(); j++) {
                Map bill = (Map) imgBills.get(j);
                if (!wxid.equals(String.valueOf(bill.get("wxid")))) continue;
                mine.add(bill);
                savedName = String.valueOf(bill.get("name"));
            }
            sb.append("\n").append(people + imgPeople + 1).append(". ").append(fcSoNickName(wxid, savedName));
            sb.append("\n").append(fcSoImgReport(mine));
            imgPeople++;
        }
    }
    if (people == 0 && imgPeople == 0) sb.append("\n暂无交单");
    else {
        sb.append("\n");
        if (qtyOn && qtyTotal > 0) sb.append("\n总数量：").append(qtyTotal);
        if (amtOn && amtPeople > 0) {
            sb.append("\n总金额：\n").append(amtParts.toString()).append("=").append(fcSoMoney(amtTotal));
        }
        if (imgPeople > 1) {
            sb.append("\n").append(fcSoImgReport(imgBills).replace("单数：", "总单数："));
        }
    }
    sendText(room, sb.toString());
    fcLog("order.java", "fcSoSendSummary", 1508, "pid=" + pid + " people=" + people + " qty=" + qtyTotal + " amt=" + amtTotal);
}

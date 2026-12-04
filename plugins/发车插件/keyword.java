import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import android.os.Handler;
import android.os.Looper;

// 关键词触发后，转发后面其他人发来的图片。
int FC_KW_MAX = 20;
long FC_KW_WAIT_MS = 10 * 60 * 1000;
Object fcKwLock = new Object();
Map fcKwArmed = new HashMap();
List fcKwKicks = new ArrayList();

boolean fcKwOn(String rid) {
    return getBoolean(fck("rule_" + rid + "_kw_on"), false);
}

String fcKeyword(String rid) {
    String v = getString(fck("rule_" + rid + "_kw"), "");
    return v == null ? "" : v.trim();
}

Set fcKwWhitelist(String rid) {
    Set raw = getStringSet(fck("rule_" + rid + "_kw_wl"), null);
    Set out = new LinkedHashSet();
    if (raw == null) return out;
    for (Object o : raw) {
        if (o == null) continue;
        String s = String.valueOf(o).trim();
        if (s.length() > 0) out.add(s);
    }
    return out;
}

int fcKwCount(String rid) {
    int n = getInt(fck("rule_" + rid + "_kw_n"), 1);
    if (n < 1) return 1;
    if (n > FC_KW_MAX) return FC_KW_MAX;
    return n;
}

int fcParseKwCount(String raw) {
    if (raw == null) return 1;
    String s = raw.trim();
    if (s.length() == 0) return 1;
    int n = 1;
    try {
        n = Integer.parseInt(s);
    } catch (Throwable e) {
        fcLog("keyword.java", "fcParseKwCount", 55, "非法数量 raw=" + raw);
        return 1;
    }
    if (n < 1) return 1;
    if (n > FC_KW_MAX) return FC_KW_MAX;
    return n;
}

void fcSaveKeyword(String rid, boolean on, String keyword, Set whitelist, int count) {
    if (rid == null || rid.length() == 0) {
        fcLog("keyword.java", "fcSaveKeyword", 65, "rid 为空");
        return;
    }
    int n = count;
    if (n < 1) n = 1;
    if (n > FC_KW_MAX) n = FC_KW_MAX;
    String kw = keyword == null ? "" : keyword.trim();
    putBoolean(fck("rule_" + rid + "_kw_on"), on);
    putString(fck("rule_" + rid + "_kw"), kw);
    putStringSet(fck("rule_" + rid + "_kw_wl"), whitelist != null ? whitelist : new HashSet());
    putInt(fck("rule_" + rid + "_kw_n"), n);
    int wlSize = whitelist == null ? 0 : whitelist.size();
    fcLog("keyword.java", "fcSaveKeyword", 77, "rid=" + rid + " on=" + on
        + " keyword=" + kw + " count=" + n + " wl=" + wlSize);
}

void fcClearKeyword(String rid) {
    if (rid == null || rid.length() == 0) return;
    putBoolean(fck("rule_" + rid + "_kw_on"), false);
    putString(fck("rule_" + rid + "_kw"), "");
    putStringSet(fck("rule_" + rid + "_kw_wl"), new HashSet());
    putInt(fck("rule_" + rid + "_kw_n"), 1);
    synchronized (fcKwLock) {
        fcKwArmed.remove(rid);
    }
    fcLog("keyword.java", "fcClearKeyword", 90, "rid=" + rid);
}

String fcLoginId() {
    try {
        String me = getLoginWxid();
        if (me == null || "null".equals(me)) return "";
        return me.trim();
    } catch (Throwable e) {
        fcLog("keyword.java", "fcLoginId", 99, "err=" + e);
        return "";
    }
}

long fcLongId(Object msg) {
    try {
        return Long.parseLong(fcMsgId(msg));
    } catch (Throwable e) {
        return 0L;
    }
}

boolean fcKwIsSelf(boolean self, String sender) {
    if (self) return true;
    String me = fcLoginId();
    return me.length() > 0 && sender != null && me.equals(sender);
}

boolean fcKwTriggerOk(String rid, boolean self, String talker, String sender) {
    if (fcKwIsSelf(self, sender)) return true;
    Set wl = fcKwWhitelist(rid);
    if (wl.isEmpty()) return false;
    if (sender != null && sender.length() > 0 && wl.contains(sender)) return true;
    if (talker != null && talker.length() > 0 && !talker.endsWith("@chatroom") && wl.contains(talker)) return true;
    return false;
}

boolean fcKwOtherImage(Object item, boolean triggerSelf, String triggerSender) {
    boolean itemSelf = false;
    try {
        itemSelf = item.isSend();
    } catch (Throwable e) {}
    String itemSender = fcSender(item);
    if (fcKwIsSelf(triggerSelf, triggerSender)) {
        if (itemSelf) return false;
        String me = fcLoginId();
        if (me.length() > 0 && me.equals(itemSender)) return false;
        if (triggerSender != null && triggerSender.length() > 0 && triggerSender.equals(itemSender)) return false;
        return true;
    }
    if (triggerSender != null && triggerSender.length() > 0 && triggerSender.equals(itemSender)) return false;
    return true;
}

Set fcKwHandle(Object msg, String talker, String sender, String content, boolean self) {
    Set hit = new HashSet();
    String text = content == null ? "" : content.trim();
    if (text.length() == 0 || talker == null || talker.length() == 0) return hit;
    Set ids = fcRuleIds();
    if (ids.isEmpty()) return hit;
    List sorted = new ArrayList(ids);
    try {
        java.util.Collections.sort(sorted);
    } catch (Throwable e) {}
    for (int i = 0; i < sorted.size(); i++) {
        String rid = String.valueOf(sorted.get(i));
        if (!fcEnabled(rid) || !fcKwOn(rid)) continue;
        if (!talker.equals(fcSource(rid))) continue;
        String kw = fcKeyword(rid);
        if (kw.length() == 0 || !kw.equals(text)) continue;
        if (!fcKwTriggerOk(rid, self, talker, sender)) {
            fcLog("keyword.java", "skipKwTrigger", 161, "rid=" + rid + " talker=" + talker
                + " sender=" + sender + " self=" + self);
            continue;
        }
        String target = fcTarget(rid);
        if (target.length() == 0 || target.equals(talker)) {
            fcLog("keyword.java", "skipKwTarget", 167, "rid=" + rid + " target=" + target + " talker=" + talker);
            hit.add(rid);
            continue;
        }
        String mark = "kwtrig\t" + fcMsgId(msg) + "\t" + fcMsgSec(msg) + "\t" + rid;
        if (!fcTryMark(mark)) {
            fcLog("keyword.java", "skipKwDedup", 173, "rid=" + rid + " msgId=" + fcMsgId(msg));
            hit.add(rid);
            continue;
        }
        hit.add(rid);
        try {
            fcKwArm(msg, rid, target, sender, self, kw);
        } catch (Throwable e) {
            fcLog("keyword.java", "fcKwHandle", 181, "rid=" + rid + " err=" + e);
        }
    }
    return hit;
}

int fcKwMapInt(Map state, String key) {
    if (state == null || key == null) return 0;
    try {
        Object v = state.get(key);
        if (v == null) return 0;
        if (v instanceof Number) return ((Number) v).intValue();
        return Integer.parseInt(String.valueOf(v).trim());
    } catch (Throwable e) {
        return 0;
    }
}

long fcKwMapLong(Map state, String key) {
    if (state == null || key == null) return 0L;
    try {
        Object v = state.get(key);
        if (v == null) return 0L;
        if (v instanceof Number) return ((Number) v).longValue();
        return Long.parseLong(String.valueOf(v).trim());
    } catch (Throwable e) {
        return 0L;
    }
}

boolean fcKwExpired(Map state) {
    long expireAt = fcKwMapLong(state, "expireAt");
    return expireAt > 0L && System.currentTimeMillis() > expireAt;
}

boolean fcKwAlive(Map state, int gen) {
    if (state == null) return false;
    if (fcKwMapInt(state, "gen") != gen) return false;
    String rid = String.valueOf(state.get("rid"));
    if (rid == null || rid.length() == 0 || "null".equals(rid)) return false;
    return fcEnabled(rid) && fcKwOn(rid);
}

boolean fcKwAfter(Object item, long kwSec, long kwIdNum, String kwId) {
    String id = fcMsgId(item);
    if (kwId != null && kwId.length() > 0 && kwId.equals(id)) return false;
    long sec = fcMsgSec(item);
    long idNum = fcLongId(item);
    if (kwSec > 0L && sec > kwSec) return true;
    if (kwSec > 0L && sec == kwSec) {
        if (kwIdNum <= 0L) return true;
        return idNum > kwIdNum;
    }
    if (kwSec > 0L && sec > 0L && sec < kwSec) return false;
    if (kwIdNum > 0L) return idNum > kwIdNum;
    return sec <= 0L;
}

void fcKwArm(Object msg, String rid, String target, String sender, boolean self, String keyword) {
    int want = fcKwCount(rid);
    int gen = 1;
    synchronized (fcKwLock) {
        Map old = (Map) fcKwArmed.get(rid);
        if (old != null) gen = fcKwMapInt(old, "gen") + 1;
        if (gen < 1) gen = 1;
        Map state = new HashMap();
        state.put("rid", rid);
        state.put("gen", Integer.valueOf(gen));
        state.put("want", Integer.valueOf(want));
        state.put("sent", Integer.valueOf(0));
        state.put("expireAt", Long.valueOf(System.currentTimeMillis() + FC_KW_WAIT_MS));
        state.put("kwSec", Long.valueOf(fcMsgSec(msg)));
        state.put("kwIdNum", Long.valueOf(fcLongId(msg)));
        state.put("kwId", fcMsgId(msg));
        state.put("triggerSelf", self ? "1" : "0");
        state.put("triggerSender", sender == null ? "" : sender);
        state.put("target", target);
        state.put("keyword", keyword == null ? "" : keyword);
        state.put("busy", "0");
        state.put("queue", new ArrayList());
        fcKwArmed.put(rid, state);
    }
    boolean qrOnly = fcQrOnly(rid);
    fcLog("keyword.java", "fcKwArm", 264, "rid=" + rid + " target=" + target
        + " keyword=" + keyword + " want=" + want + " qrOnly=" + qrOnly
        + " sender=" + sender + " self=" + self + " gen=" + gen
        + " msgId=" + fcMsgId(msg) + " waitMs=" + FC_KW_WAIT_MS);
    if (qrOnly) toast("等待后面 " + want + " 张二维码图片");
    else toast("等待后面 " + want + " 张图片");
}

int fcKwOffer(Object msg, String rid, String talker, String sender, boolean self) {
    synchronized (fcKwLock) {
        Map state = (Map) fcKwArmed.get(rid);
        if (state == null) return 0;
        if (!fcEnabled(rid) || !fcKwOn(rid) || !talker.equals(fcSource(rid))) {
            fcKwArmed.remove(rid);
            fcLog("keyword.java", "fcKwOffer", 278, "规则已关闭或来源已变 rid=" + rid + " talker=" + talker);
            return 0;
        }
        if (fcKwExpired(state)) {
            fcLog("keyword.java", "fcKwOffer", 282, "等待超时 rid=" + rid
                + " sent=" + fcKwMapInt(state, "sent") + " want=" + fcKwMapInt(state, "want"));
            fcKwArmed.remove(rid);
            return 0;
        }
        boolean triggerSelf = "1".equals(String.valueOf(state.get("triggerSelf")));
        String triggerSender = String.valueOf(state.get("triggerSender"));
        if (triggerSender == null || "null".equals(triggerSender)) triggerSender = "";
        if (!fcKwOtherImage(msg, triggerSelf, triggerSender)) {
            fcLog("keyword.java", "skipKwSelf", 291, "rid=" + rid + " 跳过触发者自己的图片 sender=" + sender
                + " msgId=" + fcMsgId(msg));
            return 0;
        }
        String kwId = String.valueOf(state.get("kwId"));
        if (kwId == null || "null".equals(kwId)) kwId = "";
        if (!fcKwAfter(msg, fcKwMapLong(state, "kwSec"), fcKwMapLong(state, "kwIdNum"), kwId)) {
            fcLog("keyword.java", "skipKwAfter", 298, "rid=" + rid + " 不是关键词之后的图片 msgId=" + fcMsgId(msg)
                + " sec=" + fcMsgSec(msg));
            return 0;
        }
        String seen = "kwseen\t" + fcMsgId(msg) + "\t" + fcMsgSec(msg) + "\t" + rid;
        if (!fcTryMark(seen)) {
            fcLog("keyword.java", "skipKwSeen", 304, "rid=" + rid + " 重复图片 msgId=" + fcMsgId(msg));
            return 0;
        }
        List queue = (List) state.get("queue");
        if (queue == null) {
            queue = new ArrayList();
            state.put("queue", queue);
        }
        if (queue.size() >= 50) {
            fcLog("keyword.java", "fcKwOffer", 313, "队列已满 rid=" + rid + " size=" + queue.size());
            return 0;
        }
        queue.add(msg);
        int gen = fcKwMapInt(state, "gen");
        boolean start = !"1".equals(String.valueOf(state.get("busy")));
        if (start) {
            state.put("busy", "1");
            fcKwKicks.add(rid + "\t" + gen);
        }
        fcLog("keyword.java", "fcKwOffer", 323, "rid=" + rid + " 已排队 msgId=" + fcMsgId(msg)
            + " sender=" + sender + " self=" + self + " queued=" + queue.size()
            + " sent=" + fcKwMapInt(state, "sent") + " want=" + fcKwMapInt(state, "want")
            + " start=" + start + " gen=" + gen);
        return 0;
    }
}

void fcKwKick() {
    List kicks;
    synchronized (fcKwLock) {
        if (fcKwKicks.isEmpty()) return;
        kicks = fcKwKicks;
        fcKwKicks = new ArrayList();
    }
    for (int i = 0; i < kicks.size(); i++) {
        String item = String.valueOf(kicks.get(i));
        int tab = item.indexOf("\t");
        if (tab <= 0) continue;
        String rid = item.substring(0, tab);
        int gen = 0;
        try {
            gen = Integer.parseInt(item.substring(tab + 1));
        } catch (Throwable e) {
            fcLog("keyword.java", "fcKwKick", 347, "代次解析失败 item=" + item + " err=" + e);
            continue;
        }
        fcLog("keyword.java", "fcKwKick", 350, "rid=" + rid + " gen=" + gen);
        fcKwPump(rid, gen);
    }
}

void fcKwCollect(Object msg, String talker, String sender, boolean self) {
    if (msg == null || talker == null || talker.length() == 0) return;
    Set ids = fcRuleIds();
    if (ids.isEmpty()) return;
    List sorted = new ArrayList(ids);
    try {
        java.util.Collections.sort(sorted);
    } catch (Throwable e) {}
    for (int i = 0; i < sorted.size(); i++) {
        String rid = String.valueOf(sorted.get(i));
        try {
            fcKwOffer(msg, rid, talker, sender, self);
        } catch (Throwable e) {
            fcLog("keyword.java", "fcKwCollect", 368, "rid=" + rid + " err=" + e);
        }
    }
}

Object fcKwTake(String rid, int gen) {
    synchronized (fcKwLock) {
        Map state = (Map) fcKwArmed.get(rid);
        if (!fcKwAlive(state, gen)) return null;
        if (fcKwExpired(state)) {
            fcLog("keyword.java", "fcKwTake", 378, "等待超时 rid=" + rid
                + " sent=" + fcKwMapInt(state, "sent") + " want=" + fcKwMapInt(state, "want"));
            fcKwArmed.remove(rid);
            return null;
        }
        int sent = fcKwMapInt(state, "sent");
        int want = fcKwMapInt(state, "want");
        if (sent >= want) {
            fcKwArmed.remove(rid);
            fcLog("keyword.java", "fcKwTake", 387, "已满 rid=" + rid + " sent=" + sent + " want=" + want);
            return null;
        }
        List queue = (List) state.get("queue");
        if (queue == null || queue.isEmpty()) {
            state.put("busy", "0");
            return null;
        }
        return queue.remove(0);
    }
}

void fcKwPump(final String rid, final int gen) {
    final Object one;
    try {
        one = fcKwTake(rid, gen);
    } catch (Throwable e) {
        fcLog("keyword.java", "fcKwPump", 404, "rid=" + rid + " err=" + e);
        return;
    }
    if (one == null) return;
    fcKwLoad(rid, gen, one, 0);
}

void fcKwRelease(String inflight, boolean held) {
    if (!held || inflight == null || inflight.length() == 0) return;
    synchronized (fcInflightLock) {
        fcInflight.remove(inflight);
    }
}

void fcKwRetry(final String rid, final int gen, final Object one, final int retry) {
    new Handler(Looper.getMainLooper()).postDelayed(new Runnable() {
        public void run() {
            Runnable task = new Runnable() {
                public void run() {
                    fcKwLoad(rid, gen, one, retry);
                }
            };
            if (fcPool == null) {
                task.run();
                return;
            }
            try {
                fcPool.execute(task);
            } catch (Throwable e) {
                fcLog("keyword.java", "fcKwRetry", 433, "提交失败 err=" + e);
                task.run();
            }
        }
    }, 500);
}

void fcKwLoad(final String rid, final int gen, final Object one, final int retry) {
    final String path = new File(fcImgDir(), fcImageFileName(one)).getAbsolutePath();
    final String inflight = fcDedupKey(one, "*img*");
    File exist = new File(path);
    if (exist.exists() && exist.length() > 0) {
        fcLog("keyword.java", "fcKwLoad", 445, "已有文件 rid=" + rid + " msgId=" + fcMsgId(one)
            + " path=" + path + " len=" + exist.length());
        fcKwOnReady(rid, gen, one, path, false, inflight);
        return;
    }
    boolean held = false;
    synchronized (fcInflightLock) {
        if (!fcInflight.contains(inflight)) {
            fcInflight.add(inflight);
            held = true;
        }
    }
    if (!held) {
        if (retry >= 20) {
            fcLog("keyword.java", "fcKwLoad", 459, "等待下载超时，跳过 rid=" + rid
                + " msgId=" + fcMsgId(one) + " retry=" + retry);
            fcKwPump(rid, gen);
            return;
        }
        fcLog("keyword.java", "fcKwLoad", 464, "图片下载中 rid=" + rid + " msgId=" + fcMsgId(one)
            + " retry=" + retry);
        fcKwRetry(rid, gen, one, retry + 1);
        return;
    }
    Object imageMsg = null;
    try {
        imageMsg = one.getImageMsg();
    } catch (Throwable e) {
        fcLog("keyword.java", "fcKwLoad", 473, "getImageMsg err=" + e + " msgId=" + fcMsgId(one));
    }
    if (imageMsg == null) {
        fcKwRelease(inflight, true);
        fcLog("keyword.java", "fcKwLoad", 477, "getImageMsg 为空，跳过 msgId=" + fcMsgId(one));
        fcKwPump(rid, gen);
        return;
    }
    final Object img = imageMsg;
    try {
        fcLog("keyword.java", "fcKwLoad", 483, "开始下载 rid=" + rid + " msgId=" + fcMsgId(one)
            + " path=" + path);
        downloadImg(img, path, new PluginCallBack.DownloadCallback() {
            public void onSuccess(File file) {
                String p = path;
                try {
                    if (file != null && file.exists() && file.length() > 0) p = file.getAbsolutePath();
                } catch (Throwable e) {
                    fcLog("keyword.java", "imageDownload", 491, "读文件失败 err=" + e);
                }
                fcLog("keyword.java", "imageDownload", 493, "成功 rid=" + rid + " path=" + p);
                fcKwOnReady(rid, gen, one, p, true, inflight);
            }

            public void onError(Exception e) {
                fcLog("keyword.java", "imageDownload", 498, "失败 rid=" + rid
                    + " msgId=" + fcMsgId(one) + " err=" + e);
                fcKwRelease(inflight, true);
                fcKwPump(rid, gen);
            }
        });
    } catch (Throwable e) {
        fcLog("keyword.java", "fcKwLoad", 505, "downloadImg err=" + e + " msgId=" + fcMsgId(one));
        fcKwRelease(inflight, true);
        fcKwPump(rid, gen);
    }
}

void fcKwOnReady(final String rid, final int gen, final Object one, final String path, final boolean held, final String inflight) {
    Runnable task = new Runnable() {
        public void run() {
            try {
                fcKwDecide(rid, gen, one, path, held, inflight);
            } catch (Throwable e) {
                fcLog("keyword.java", "fcKwOnReady", 517, "rid=" + rid + " err=" + e + " path=" + path);
                fcKwRelease(inflight, held);
                fcKwPump(rid, gen);
            }
        }
    };
    if (fcImgPool == null) {
        fcLog("keyword.java", "fcKwOnReady", 524, "图片线程未就绪，当前线程处理 path=" + path);
        task.run();
        return;
    }
    try {
        fcImgPool.execute(task);
    } catch (Throwable e) {
        fcLog("keyword.java", "fcKwOnReady", 531, "入队失败 err=" + e + " path=" + path);
        task.run();
    }
}

void fcKwDecide(String rid, int gen, Object one, String path, boolean held, String inflight) {
    fcKwRelease(inflight, held);
    synchronized (fcKwLock) {
        Map state = (Map) fcKwArmed.get(rid);
        if (!fcKwAlive(state, gen)) {
            fcLog("keyword.java", "fcKwDecide", 541, "等待已结束，放弃图片 rid=" + rid
                + " msgId=" + fcMsgId(one));
            return;
        }
    }
    String sendPath = fcEnsureJpg(path);
    boolean qrOnly = fcQrOnly(rid);
    if (qrOnly) {
        boolean hasQr = false;
        try {
            hasQr = fcHasQr(sendPath);
        } catch (Throwable e) {
            fcLog("keyword.java", "fcKwDecide", 553, "二维码判断失败 rid=" + rid + " err=" + e
                + " path=" + sendPath);
            fcKwPump(rid, gen);
            return;
        }
        fcLog("keyword.java", "fcKwDecide", 558, "rid=" + rid + " qrOnly=1 hasQr=" + hasQr
            + " msgId=" + fcMsgId(one) + " path=" + sendPath);
        if (!hasQr) {
            fcLog("keyword.java", "skipKwQr", 561, "rid=" + rid + " 没有二维码，不占用条数 msgId=" + fcMsgId(one));
            fcKwPump(rid, gen);
            return;
        }
    }
    String target = "";
    int sent = 0;
    int want = 0;
    boolean done = false;
    synchronized (fcKwLock) {
        Map state = (Map) fcKwArmed.get(rid);
        if (!fcKwAlive(state, gen)) {
            fcLog("keyword.java", "fcKwDecide", 573, "判断期间等待已结束 rid=" + rid
                + " msgId=" + fcMsgId(one));
            return;
        }
        if (fcKwExpired(state)) {
            fcLog("keyword.java", "fcKwDecide", 578, "等待超时 rid=" + rid
                + " sent=" + fcKwMapInt(state, "sent") + " want=" + fcKwMapInt(state, "want"));
            fcKwArmed.remove(rid);
            return;
        }
        sent = fcKwMapInt(state, "sent") + 1;
        want = fcKwMapInt(state, "want");
        state.put("sent", Integer.valueOf(sent));
        target = String.valueOf(state.get("target"));
        if (target == null || "null".equals(target)) target = "";
        done = sent >= want;
        if (done) fcKwArmed.remove(rid);
    }
    if (target.length() == 0) {
        fcLog("keyword.java", "fcKwDecide", 592, "目标为空 rid=" + rid + " msgId=" + fcMsgId(one));
        if (!done) fcKwPump(rid, gen);
        return;
    }
    List jobs = new ArrayList();
    Map job = new HashMap();
    job.put("rid", rid);
    job.put("target", target);
    job.put("key", fcDedupKey(one, target));
    job.put("qr", "0");
    jobs.add(job);
    String sendInflight = "kwsend\t" + fcDedupKey(one, target);
    synchronized (fcInflightLock) {
        fcInflight.add(sendInflight);
    }
    try {
        fcDeliverImage(sendPath, jobs, sendInflight);
    } catch (Throwable e) {
        fcLog("keyword.java", "fcKwDecide", 610, "发送失败 rid=" + rid + " err=" + e + " target=" + target);
        synchronized (fcInflightLock) {
            fcInflight.remove(sendInflight);
        }
    }
    fcLog("keyword.java", "fcKwDecide", 615, "已计入 rid=" + rid + " sent=" + sent + " want=" + want
        + " qrOnly=" + qrOnly + " msgId=" + fcMsgId(one) + " sender=" + fcSender(one)
        + " target=" + target);
    if (done) toast("已转发 " + want + " 张图片");
    else fcKwPump(rid, gen);
}

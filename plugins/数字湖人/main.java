import android.os.Handler;
import android.os.Looper;
import java.util.Calendar;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.TimeZone;
import java.util.concurrent.atomic.AtomicBoolean;
import org.json.JSONArray;
import org.json.JSONObject;

// ==================== 数字湖人 库存监控 ====================

String SZHR_DEFAULT_URL = "https://vtravel.link2shops.com/vfuliApi/api/client/localife/goods/recommendNewList";

String SZHR_DEFAULT_PAYLOAD = "{"
        + "\"pageTag\":\"szcr\","
        + "\"platformType\":\"小程序\","
        + "\"terminalType\":\"android\","
        + "\"zxId\":\"\","
        + "\"hxId\":\"\","
        + "\"appId\":\"wxdf6dfe1316e2bc72\""
        + "}";

String SZHR_DEFAULT_HEADERS = "content-type: application/json;charset=utf-8\n"
        + "token: eyJ0eXAiOiJKV1QiLCJhbGciOiJIUzUxMiJ9.eyJzdWIiOiIyZDBiNDMwZDgyMjY0MmRlYjc3NjQzMjE0MTdmODZhYS0yNDM1MjMzYzI1ZDVkZDMzZDhkZWM1NDJiMGE0NTY3OSIsImlhdCI6MTc4NTc1NjU1MSwiZXhwIjoxNzkzNTMyNTUxfQ.uluzV8zigv94VX-6slAbOql1-ILUEflL2wdtuPQAnpltOojKXPNQsyr11FcqiO3krL9y9VngH8WiKKeHQxUejA\n"
        + "charset: utf-8\n"
        + "Referer: https://servicewechat.com/wxdf6dfe1316e2bc72/71/page-frame.html\n"
        + "User-Agent: Mozilla/5.0 (Linux; Android 16; PJZ110 Build/BP2A.250605.015; wv) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/150.0.7871.181 Mobile Safari/537.36 XWEB/1500047 MMWEBSDK/20260404 MMWEBID/480 MicroMessenger/8.0.72.3100(0x28004835) WeChat/arm64 Weixin Android Tablet NetType/5G Language/zh_CN ABI/arm64 MiniProgramEnv/android";

long SZHR_ERR_COOLDOWN_MS = 10L * 60L * 1000L;
/** 有货通知成功后，同一商品半小时内不再通知 */
long SZHR_STOCK_COOLDOWN_MS = 30L * 60L * 1000L;

AtomicBoolean szhrRunning = new AtomicBoolean(false);
AtomicBoolean szhrPolling = new AtomicBoolean(false);
/** goodsKey -> Boolean inStock（仅状态/日志用；有货通知不依赖边沿） */
HashMap szhrStockState = new HashMap();
/** goodsKey -> Long 上次有货通知成功时间 */
HashMap szhrLastStockNotifyMs = new HashMap();
long szhrLastErrNotifyMs = 0L;
String szhrLastErrKey = "";
/** 勾选弹窗用：与 choices 下标对应的商品 id 列表 */
java.util.ArrayList szhrPickGoodsIds = new java.util.ArrayList();
AtomicBoolean szhrFetchingPick = new AtomicBoolean(false);

void szhrLog(String action, int line, String detail) {
    StringBuilder sb = new StringBuilder();
    sb.append("[数字湖人]");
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

// -------------------- 配置 --------------------

boolean szhrGetEnabled() {
    return getBoolean("enabled", false);
}

void szhrSetEnabled(boolean v) {
    putBoolean("enabled", v);
}

String szhrGetStartTime() {
    return getString("start_time", "08:00");
}

String szhrGetEndTime() {
    return getString("end_time", "22:00");
}

int szhrGetIntervalSec() {
    int v = getInt("interval_sec", 30);
    if (v < 5) v = 5;
    if (v > 3600) v = 3600;
    return v;
}

String szhrGetUrl() {
    return getString("url", SZHR_DEFAULT_URL);
}

String szhrGetPayload() {
    return getString("payload", SZHR_DEFAULT_PAYLOAD);
}

/** 多行 headers 优先读插件目录 headers.txt，其次 config.prop */
String szhrGetHeaders() {
    try {
        File f = new File(pluginDir, "headers.txt");
        if (f.exists() && f.isFile() && f.length() > 0) {
            String fromFile = szhrReadTextFile(f);
            if (fromFile != null && !szhrTrim(fromFile).isEmpty()) {
                return szhrNormalizeMultiline(fromFile);
            }
        }
    } catch (Throwable e) {
        szhrLog("config", 90, "读 headers.txt 失败 err=" + e);
    }
    return szhrNormalizeMultiline(getString("headers", SZHR_DEFAULT_HEADERS));
}

void szhrSetHeaders(String text) {
    text = szhrNormalizeMultiline(text == null ? "" : text);
    try {
        File f = new File(pluginDir, "headers.txt");
        szhrWriteTextFile(f, text);
        szhrLog("config", 100, "已写 headers.txt len=" + text.length());
    } catch (Throwable e) {
        szhrLog("config", 102, "写 headers.txt 失败 err=" + e);
    }
    // config.prop 同步一份（Properties 会转义换行）
    putString("headers", text);
}

String szhrReadTextFile(File f) throws Exception {
    java.io.FileInputStream fis = null;
    java.io.ByteArrayOutputStream bos = null;
    try {
        fis = new java.io.FileInputStream(f);
        bos = new java.io.ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        int n;
        while ((n = fis.read(buf)) >= 0) {
            if (n > 0) bos.write(buf, 0, n);
        }
        return new String(bos.toByteArray(), "UTF-8");
    } finally {
        if (fis != null) try { fis.close(); } catch (Throwable ignored) {}
        if (bos != null) try { bos.close(); } catch (Throwable ignored) {}
    }
}

void szhrWriteTextFile(File f, String text) throws Exception {
    java.io.FileOutputStream fos = null;
    try {
        File parent = f.getParentFile();
        if (parent != null && !parent.exists()) parent.mkdirs();
        fos = new java.io.FileOutputStream(f);
        fos.write((text == null ? "" : text).getBytes("UTF-8"));
        fos.flush();
    } finally {
        if (fos != null) try { fos.close(); } catch (Throwable ignored) {}
    }
}

/** 统一换行；并把字面量 \\n 还原成真实换行（单行输入框用） */
String szhrNormalizeMultiline(String text) {
    if (text == null) return "";
    text = text.replace("\r\n", "\n").replace('\r', '\n');
    if (text.indexOf('\\') >= 0 && text.indexOf("\\n") >= 0) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '\\' && i + 1 < text.length() && text.charAt(i + 1) == 'n') {
                sb.append('\n');
                i++;
            } else {
                sb.append(c);
            }
        }
        text = sb.toString();
    }
    return text;
}

/** 真实换行 -> 字面量 \\n，供单行输入框编辑/回显 */
String szhrToOneLine(String text) {
    if (text == null) return "";
    text = text.replace("\r\n", "\n").replace('\r', '\n');
    return text.replace("\n", "\\n");
}

/** 菜单回显：换行压成空格后截断 */
String szhrEcho(String text, int max) {
    if (text == null) text = "";
    text = text.replace("\r\n", " ").replace('\n', ' ').replace('\r', ' ');
    while (text.indexOf("  ") >= 0) text = text.replace("  ", " ");
    return szhrTruncate(szhrTrim(text), max);
}

String szhrGetNotifyTargets() {
    return getString("notify_targets", "");
}

String szhrGetWatchItems() {
    return getString("watch_items", "");
}

// -------------------- 工具 --------------------

String szhrTrim(String s) {
    return s == null ? "" : s.trim();
}

/** 解析 HH:mm -> 当天分钟数；非法返回 -1 */
int szhrParseHmToMinutes(String hm) {
    hm = szhrTrim(hm);
    if (hm.length() < 3) return -1;
    int colon = hm.indexOf(':');
    if (colon <= 0 || colon >= hm.length() - 1) return -1;
    try {
        int h = Integer.parseInt(hm.substring(0, colon));
        int m = Integer.parseInt(hm.substring(colon + 1));
        if (h < 0 || h > 23 || m < 0 || m > 59) return -1;
        return h * 60 + m;
    } catch (Throwable e) {
        return -1;
    }
}

int szhrNowMinutesShanghai() {
    Calendar cal = Calendar.getInstance(TimeZone.getTimeZone("Asia/Shanghai"));
    return cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE);
}

/** start <= now < end；start > end 视为跨午夜 */
boolean szhrInTimeWindow() {
    int start = szhrParseHmToMinutes(szhrGetStartTime());
    int end = szhrParseHmToMinutes(szhrGetEndTime());
    if (start < 0 || end < 0) {
        szhrLog("time", 118, "时段非法 start=" + szhrGetStartTime() + " end=" + szhrGetEndTime());
        return false;
    }
    int now = szhrNowMinutesShanghai();
    if (start == end) return true;
    if (start < end) {
        return now >= start && now < end;
    }
    return now >= start || now < end;
}

java.util.ArrayList szhrSplitCsv(String raw) {
    java.util.ArrayList list = new java.util.ArrayList();
    raw = szhrTrim(raw);
    if (raw.isEmpty()) return list;
    String[] parts = raw.split(",");
    for (int i = 0; i < parts.length; i++) {
        String p = szhrTrim(parts[i]);
        if (!p.isEmpty()) list.add(p);
    }
    return list;
}

HashMap szhrParseHeaders(String text) {
    HashMap map = new HashMap();
    text = szhrNormalizeMultiline(text);
    String[] lines = text.split("\n");
    for (int i = 0; i < lines.length; i++) {
        String line = szhrTrim(lines[i]);
        if (line.isEmpty()) continue;
        int idx = line.indexOf(':');
        if (idx <= 0) continue;
        String key = szhrTrim(line.substring(0, idx));
        String val = szhrTrim(line.substring(idx + 1));
        if (key.isEmpty()) continue;
        String keyLower = key.toLowerCase();
        if ("host".equals(keyLower)
                || "content-length".equals(keyLower)
                || "connection".equals(keyLower)
                || "accept-encoding".equals(keyLower)) {
            continue;
        }
        map.put(key, val);
    }
    if (!map.containsKey("content-type") && !map.containsKey("Content-Type")) {
        map.put("content-type", "application/json;charset=utf-8");
    }
    return map;
}

HashMap szhrPayloadToMap(String payloadText) {
    HashMap map = new HashMap();
    payloadText = szhrTrim(payloadText);
    if (payloadText.isEmpty()) return map;
    try {
        JSONObject obj = new JSONObject(payloadText);
        Iterator it = obj.keys();
        while (it.hasNext()) {
            Object k = it.next();
            if (k == null) continue;
            String key = String.valueOf(k);
            Object v = obj.opt(key);
            map.put(key, v == null ? "" : String.valueOf(v));
        }
    } catch (Throwable e) {
        szhrLog("payload", 290, "解析失败 err=" + e);
    }
    return map;
}

boolean szhrIsInStock(int stock, String stockStatus) {
    return stock > 0 && "0".equals(szhrTrim(stockStatus));
}

String szhrTruncate(String s, int max) {
    if (s == null) return "";
    if (s.length() <= max) return s;
    return s.substring(0, max) + "...";
}

// -------------------- 通知 --------------------

boolean szhrSendToTargets(String content) {
    java.util.ArrayList targets = szhrSplitCsv(szhrGetNotifyTargets());
    if (targets.isEmpty()) {
        szhrLog("notify", 314, "通知对象为空，跳过 content=" + szhrTruncate(content, 80));
        return false;
    }
    boolean anyOk = false;
    for (int i = 0; i < targets.size(); i++) {
        String talker = String.valueOf(targets.get(i));
        String body = content;
        boolean atAll = talker.endsWith("@chatroom") || talker.endsWith("@im.chatroom");
        if (atAll) {
            body = "[AtWx=notify@all]\n" + content;
        }
        try {
            sendText(talker, body);
            anyOk = true;
            szhrLog("notify", 327, "已发送 talker=" + talker + " atAll=" + atAll);
        } catch (Throwable e) {
            szhrLog("notify", 329, "发送失败 talker=" + talker + " err=" + e);
        }
    }
    return anyOk;
}

/** 仅 Token/鉴权类失败发通知；网络/HTTP(404等)只打日志不通知 */
void szhrNotifyError(String errKey, String reason) {
    long now = System.currentTimeMillis();
    if (errKey != null && errKey.equals(szhrLastErrKey)
            && now - szhrLastErrNotifyMs < SZHR_ERR_COOLDOWN_MS) {
        szhrLog("notifyErr", 328, "冷却中跳过 key=" + errKey
                + " remainMs=" + (SZHR_ERR_COOLDOWN_MS - (now - szhrLastErrNotifyMs)));
        return;
    }
    szhrLastErrKey = errKey == null ? "" : errKey;
    szhrLastErrNotifyMs = now;
    String msg = "【数字湖人】Token/鉴权异常\n原因：" + szhrTruncate(reason, 400)
            + "\n请检查 token";
    szhrLog("notifyErr", 338, "key=" + errKey + " reason=" + szhrTruncate(reason, 200));
    szhrSendToTargets(msg);
}

boolean szhrIsAuthFailure(int code, String msg, String response) {
    if (code == 401 || code == 403) return true;
    String lower = ((msg == null ? "" : msg) + " " + (response == null ? "" : response)).toLowerCase();
    return lower.indexOf("token") >= 0
            || lower.indexOf("登录") >= 0
            || lower.indexOf("未授权") >= 0
            || lower.indexOf("auth") >= 0
            || lower.indexOf("过期") >= 0;
}

boolean szhrInStockCooldown(String key) {
    if (key == null || key.isEmpty()) return false;
    Object t = szhrLastStockNotifyMs.get(key);
    if (!(t instanceof Long) && !(t instanceof Number)) return false;
    long last = t instanceof Long ? ((Long) t).longValue() : ((Number) t).longValue();
    long now = System.currentTimeMillis();
    return now - last < SZHR_STOCK_COOLDOWN_MS;
}

long szhrStockCooldownRemainMs(String key) {
    if (key == null || key.isEmpty()) return 0L;
    Object t = szhrLastStockNotifyMs.get(key);
    if (!(t instanceof Long) && !(t instanceof Number)) return 0L;
    long last = t instanceof Long ? ((Long) t).longValue() : ((Number) t).longValue();
    long remain = SZHR_STOCK_COOLDOWN_MS - (System.currentTimeMillis() - last);
    return remain > 0L ? remain : 0L;
}

void szhrMarkStockNotified(String key) {
    if (key == null || key.isEmpty()) return;
    szhrLastStockNotifyMs.put(key, Long.valueOf(System.currentTimeMillis()));
}

boolean szhrNotifyInStock(String goodsId, String goodsName, int stock, String stockStatus) {
    String msg = "【数字湖人】有库存\n商品：" + goodsName
            + "\nid：" + goodsId
            + "\nstock：" + stock + " stockStatus：" + stockStatus
            + "\nurl：https://vtravel.link2shops.com/yiyuan";
    szhrLog("notifyStock", 380, "id=" + goodsId + " name=" + goodsName
            + " stock=" + stock + " stockStatus=" + stockStatus);
    return szhrSendToTargets(msg);
}

// -------------------- 解析与匹配 --------------------

/** 展开 data[].list 为商品 ArrayList<JSONObject> */
java.util.ArrayList szhrFlattenGoods(JSONArray dataArr) {
    java.util.ArrayList goods = new java.util.ArrayList();
    if (dataArr == null) return goods;
    for (int i = 0; i < dataArr.length(); i++) {
        JSONObject block = dataArr.optJSONObject(i);
        if (block == null) continue;
        JSONArray list = block.optJSONArray("list");
        if (list == null) continue;
        for (int j = 0; j < list.length(); j++) {
            JSONObject item = list.optJSONObject(j);
            if (item != null) goods.add(item);
        }
    }
    return goods;
}

boolean szhrMatchWatch(JSONObject item, java.util.ArrayList watch) {
    if (item == null || watch == null || watch.isEmpty()) return false;
    String id = szhrTrim(item.optString("id", ""));
    String name = szhrTrim(item.optString("name", ""));
    for (int i = 0; i < watch.size(); i++) {
        String w = szhrTrim(String.valueOf(watch.get(i)));
        if (w.isEmpty()) continue;
        if (!id.isEmpty() && w.equals(id)) return true;
        if (!name.isEmpty() && w.equals(name)) return true;
    }
    return false;
}

void szhrHandleGoodsList(java.util.ArrayList goods) {
    java.util.ArrayList watch = szhrSplitCsv(szhrGetWatchItems());
    if (watch.isEmpty()) {
        szhrLog("poll", 385, "监控项为空，仅记录全部库存快照 count=" + goods.size());
        for (int i = 0; i < goods.size(); i++) {
            JSONObject item = (JSONObject) goods.get(i);
            int stock = item.optInt("stock", 0);
            String stockStatus = szhrTrim(item.optString("stockStatus", ""));
            boolean inStock = szhrIsInStock(stock, stockStatus);
            szhrLog("stock", 392, "id=" + item.optString("id", "")
                    + " name=" + item.optString("name", "")
                    + " stock=" + stock + " stockStatus=" + stockStatus
                    + " inStock=" + inStock);
        }
        return;
    }

    HashSet seen = new HashSet();
    for (int i = 0; i < goods.size(); i++) {
        JSONObject item = (JSONObject) goods.get(i);
        if (!szhrMatchWatch(item, watch)) continue;
        String goodsId = szhrTrim(item.optString("id", ""));
        String goodsName = szhrTrim(item.optString("name", ""));
        String key = !goodsId.isEmpty() ? goodsId : goodsName;
        if (key.isEmpty()) continue;
        if (!goodsId.isEmpty()) seen.add(goodsId);
        if (!goodsName.isEmpty()) seen.add(goodsName);

        int stock = item.optInt("stock", 0);
        String stockStatus = szhrTrim(item.optString("stockStatus", ""));
        boolean inStock = szhrIsInStock(stock, stockStatus);
        Object prevObj = szhrStockState.get(key);
        Boolean prev = prevObj instanceof Boolean ? (Boolean) prevObj : null;

        szhrLog("stock", 427, "key=" + key + " name=" + goodsName
                + " stock=" + stock + " stockStatus=" + stockStatus
                + " inStock=" + inStock + " prev=" + prev);

        // 勾选监控项：有货则通知；同一商品通知成功后半小时内不再发
        if (inStock) {
            if (szhrInStockCooldown(key)) {
                szhrLog("notifyStock", 457, "冷却中跳过 key=" + key
                        + " remainMs=" + szhrStockCooldownRemainMs(key));
            } else {
                boolean sent = szhrNotifyInStock(goodsId, goodsName, stock, stockStatus);
                if (sent) {
                    szhrMarkStockNotified(key);
                    szhrLog("notifyStock", 464, "已通知并进入冷却 key=" + key
                            + " cooldownMs=" + SZHR_STOCK_COOLDOWN_MS);
                } else {
                    szhrLog("notifyStock", 467, "发送未成功，不进入冷却 key=" + key);
                }
            }
            szhrStockState.put(key, Boolean.TRUE);
        } else {
            szhrStockState.put(key, Boolean.FALSE);
        }
    }

    for (int i = 0; i < watch.size(); i++) {
        String w = szhrTrim(String.valueOf(watch.get(i)));
        if (w.isEmpty()) continue;
        if (!seen.contains(w)) {
            szhrLog("stock", 435, "监控项未在列表中找到 watch=" + w);
        }
    }
}

void szhrOnResponse(String response) {
    if (response == null || szhrTrim(response).isEmpty()) {
        szhrLog("poll", 455, "响应为空，不通知");
        return;
    }
    try {
        JSONObject root = new JSONObject(response);
        int code = root.optInt("code", -1);
        String msg = szhrTrim(root.optString("msg", ""));
        szhrLog("poll", 461, "code=" + code + " msg=" + msg
                + " bodyLen=" + response.length());
        if (code != 0) {
            String reason = "code=" + code + " msg=" + msg;
            if (szhrIsAuthFailure(code, msg, response)) {
                szhrNotifyError("biz_" + code, reason + "\n" + szhrTruncate(response, 200));
            } else {
                szhrLog("poll", 468, "业务失败不通知 reason=" + reason);
            }
            return;
        }
        JSONArray data = root.optJSONArray("data");
        java.util.ArrayList goods = szhrFlattenGoods(data);
        szhrLog("poll", 474, "goodsCount=" + goods.size());
        szhrHandleGoodsList(goods);
    } catch (Throwable e) {
        szhrLog("poll", 477, "处理响应异常(不通知) err=" + e);
    }
}

// -------------------- 轮询 --------------------

void szhrDoPoll() {
    if (!szhrGetEnabled()) {
        szhrLog("poll", 362, "未启用，跳过");
        return;
    }
    if (!szhrInTimeWindow()) {
        szhrLog("poll", 366, "不在时段内 start=" + szhrGetStartTime()
                + " end=" + szhrGetEndTime() + " nowMin=" + szhrNowMinutesShanghai());
        return;
    }
    if (!szhrPolling.compareAndSet(false, true)) {
        szhrLog("poll", 371, "上一轮未结束，跳过");
        return;
    }
    boolean submitted = false;
    try {
        final String url = szhrTrim(szhrGetUrl());
        if (url.isEmpty()) {
            szhrLog("poll", 500, "URL 为空，不通知");
            return;
        }
        HashMap headers = szhrParseHeaders(szhrGetHeaders());
        HashMap params = szhrPayloadToMap(szhrGetPayload());
        if (params.isEmpty()) {
            szhrLog("poll", 506, "payload 无效，不通知");
            return;
        }
        szhrLog("poll", 509, "开始请求 url=" + url + " paramKeys=" + params.keySet()
                + " headerKeys=" + headers.keySet());
        post(url, params, headers, 30L, new PluginCallBack.HttpCallback() {
            public void onSuccess(int statusCode, String response) {
                try {
                    szhrLog("poll", 514, "HTTP status=" + statusCode
                            + " len=" + (response == null ? 0 : response.length()));
                    if (statusCode < 200 || statusCode >= 300) {
                        // 404/5xx 等网络或网关问题：只记日志，不通知
                        szhrLog("poll", 518, "HTTP 失败不通知 status=" + statusCode
                                + " body=" + szhrTruncate(response, 200));
                        return;
                    }
                    szhrOnResponse(response);
                } catch (Throwable e) {
                    szhrLog("poll", 524, "onSuccess 异常(不通知) err=" + e);
                } finally {
                    szhrPolling.set(false);
                }
            }

            public void onError(Exception e) {
                try {
                    String reason = e == null ? "unknown" : String.valueOf(e);
                    szhrLog("poll", 532, "HTTP onError 不通知 err=" + reason);
                } finally {
                    szhrPolling.set(false);
                }
            }
        });
        submitted = true;
    } catch (Throwable e) {
        szhrLog("poll", 540, "发起请求异常(不通知) err=" + e);
    } finally {
        if (!submitted) szhrPolling.set(false);
    }
}

void szhrScheduleNext() {
    if (!szhrRunning.get()) {
        szhrLog("schedule", 426, "已停止，不再调度");
        return;
    }
    long intervalMs = ((long) szhrGetIntervalSec()) * 1000L;
    delay(intervalMs, new Runnable() {
        public void run() {
            try {
                if (!szhrRunning.get()) return;
                szhrDoPoll();
            } catch (Throwable e) {
                szhrLog("schedule", 435, "tick 异常 err=" + e);
            } finally {
                szhrScheduleNext();
            }
        }
    });
    szhrLog("schedule", 441, "已安排下次 intervalMs=" + intervalMs);
}

void szhrStartLoop() {
    if (!szhrRunning.compareAndSet(false, true)) {
        szhrLog("schedule", 446, "调度已在运行");
        return;
    }
    szhrLog("schedule", 449, "启动调度 enabled=" + szhrGetEnabled()
            + " interval=" + szhrGetIntervalSec());
    // 先立即尝试一轮，再进入间隔调度
    delay(500L, new Runnable() {
        public void run() {
            try {
                if (!szhrRunning.get()) return;
                szhrDoPoll();
            } catch (Throwable e) {
                szhrLog("schedule", 458, "首次 poll 异常 err=" + e);
            } finally {
                szhrScheduleNext();
            }
        }
    });
}

void szhrStopLoop() {
    szhrRunning.set(false);
    szhrLog("schedule", 468, "停止调度");
}

// -------------------- 设置 UI --------------------

void szhrRunOnMain(Runnable action) {
    if (action == null) return;
    try {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            action.run();
        } else {
            new Handler(Looper.getMainLooper()).post(action);
        }
    } catch (Throwable e) {
        szhrLog("ui", 500, "切主线程失败 err=" + e);
        try { action.run(); } catch (Throwable e2) {}
    }
}

/** 去重后的商品列表（按 id） */
java.util.ArrayList szhrDedupGoods(java.util.ArrayList goods) {
    java.util.ArrayList out = new java.util.ArrayList();
    HashSet seen = new HashSet();
    if (goods == null) return out;
    for (int i = 0; i < goods.size(); i++) {
        JSONObject item = (JSONObject) goods.get(i);
        if (item == null) continue;
        String id = szhrTrim(item.optString("id", ""));
        String name = szhrTrim(item.optString("name", ""));
        String key = !id.isEmpty() ? id : name;
        if (key.isEmpty() || seen.contains(key)) continue;
        seen.add(key);
        out.add(item);
    }
    return out;
}

void szhrShowGoodsPickDialog(java.util.ArrayList goods) {
    goods = szhrDedupGoods(goods);
    if (goods.isEmpty()) {
        toast("未获取到商品");
        szhrLog("pick", 630, "商品列表为空");
        szhrShowSettingsMenu();
        return;
    }

    java.util.ArrayList labels = new java.util.ArrayList();
    szhrPickGoodsIds = new java.util.ArrayList();
    java.util.ArrayList watch = szhrSplitCsv(szhrGetWatchItems());
    HashSet initial = new HashSet();

    for (int i = 0; i < goods.size(); i++) {
        JSONObject item = (JSONObject) goods.get(i);
        String id = szhrTrim(item.optString("id", ""));
        String name = szhrTrim(item.optString("name", ""));
        int stock = item.optInt("stock", 0);
        String stockStatus = szhrTrim(item.optString("stockStatus", ""));
        boolean inStock = szhrIsInStock(stock, stockStatus);
        String label = (name.isEmpty() ? id : name)
                + (inStock ? " [有库存]" : " [无库存]");
        labels.add(label);
        szhrPickGoodsIds.add(id.isEmpty() ? name : id);

        for (int w = 0; w < watch.size(); w++) {
            String wv = szhrTrim(String.valueOf(watch.get(w)));
            if (wv.isEmpty()) continue;
            if ((!id.isEmpty() && wv.equals(id)) || (!name.isEmpty() && wv.equals(name))) {
                initial.add(Integer.valueOf(i));
                break;
            }
        }
    }

    szhrLog("pick", 560, "弹窗商品数=" + labels.size() + " 预选=" + initial.size());
    boolean ok = showModuleMultiChoiceDialog(
            "选择监控商品",
            "勾选要监控的商品（可多选，确认后保存）",
            labels,
            initial,
            new Consumer() {
                public void accept(Object selectedObj) {
                    try {
                        HashSet idxStr = new HashSet();
                        if (selectedObj instanceof Set) {
                            for (Object o : (Set) selectedObj) {
                                if (o != null) idxStr.add(String.valueOf(o));
                            }
                        } else if (selectedObj != null) {
                            idxStr.add(String.valueOf(selectedObj));
                        }
                        StringBuilder csv = new StringBuilder();
                        int n = 0;
                        for (int i = 0; i < szhrPickGoodsIds.size(); i++) {
                            if (!idxStr.contains(String.valueOf(i))) continue;
                            String gid = szhrTrim(String.valueOf(szhrPickGoodsIds.get(i)));
                            if (gid.isEmpty()) continue;
                            if (csv.length() > 0) csv.append(",");
                            csv.append(gid);
                            n++;
                        }
                        putString("watch_items", csv.toString());
                        toast("已保存 " + n + " 个监控商品");
                        szhrLog("pick", 610, "保存监控项 count=" + n + " items=" + csv.toString());
                    } catch (Throwable e) {
                        szhrLog("pick", 612, "保存失败 err=" + e);
                        toast("保存失败");
                    }
                    szhrShowSettingsMenu();
                }
            });
    if (!ok) {
        toast("无法打开多选框（微信需在前台）");
        szhrShowSettingsMenu();
    }
}

void szhrFetchAndPickGoods() {
    if (!szhrFetchingPick.compareAndSet(false, true)) {
        toast("正在获取中，请稍候");
        return;
    }
    toast("正在获取商品…");
    try {
        final String url = szhrTrim(szhrGetUrl());
        if (url.isEmpty()) {
            szhrFetchingPick.set(false);
            toast("请先配置 URL");
            return;
        }
        HashMap headers = szhrParseHeaders(szhrGetHeaders());
        HashMap params = szhrPayloadToMap(szhrGetPayload());
        if (params.isEmpty()) {
            szhrFetchingPick.set(false);
            toast("请先配置有效 Payload");
            return;
        }
        szhrLog("pick", 640, "拉取商品列表 url=" + url);
        post(url, params, headers, 30L, new PluginCallBack.HttpCallback() {
            public void onSuccess(int statusCode, String response) {
                try {
                    szhrLog("pick", 645, "status=" + statusCode
                            + " len=" + (response == null ? 0 : response.length()));
                    final int httpCode = statusCode;
                    if (httpCode < 200 || httpCode >= 300) {
                        szhrRunOnMain(new Runnable() {
                            public void run() {
                                toast("获取失败 HTTP " + httpCode);
                                szhrShowSettingsMenu();
                            }
                        });
                        return;
                    }
                    if (response == null || szhrTrim(response).isEmpty()) {
                        szhrRunOnMain(new Runnable() {
                            public void run() {
                                toast("响应为空");
                                szhrShowSettingsMenu();
                            }
                        });
                        return;
                    }
                    JSONObject root = new JSONObject(response);
                    final int bizCode = root.optInt("code", -1);
                    if (bizCode != 0) {
                        final String msg = szhrTrim(root.optString("msg", ""));
                        szhrRunOnMain(new Runnable() {
                            public void run() {
                                toast("接口失败 code=" + bizCode + " " + msg);
                                szhrShowSettingsMenu();
                            }
                        });
                        return;
                    }
                    final java.util.ArrayList goods = szhrFlattenGoods(root.optJSONArray("data"));
                    szhrRunOnMain(new Runnable() {
                        public void run() {
                            szhrShowGoodsPickDialog(goods);
                        }
                    });
                } catch (Throwable e) {
                    szhrLog("pick", 690, "处理失败 err=" + e);
                    szhrRunOnMain(new Runnable() {
                        public void run() {
                            toast("处理商品列表失败");
                            szhrShowSettingsMenu();
                        }
                    });
                } finally {
                    szhrFetchingPick.set(false);
                }
            }

            public void onError(Exception e) {
                try {
                    szhrLog("pick", 705, "网络错误 err=" + e);
                    szhrRunOnMain(new Runnable() {
                        public void run() {
                            toast("获取失败：网络错误");
                            szhrShowSettingsMenu();
                        }
                    });
                } finally {
                    szhrFetchingPick.set(false);
                }
            }
        });
    } catch (Throwable e) {
        szhrFetchingPick.set(false);
        szhrLog("pick", 718, "发起失败 err=" + e);
        toast("获取失败");
    }
}

void szhrEditString(String title, String key, String defValue, String placeholder) {
    String cur = getString(key, defValue);
    boolean ok = showModuleInputDialog(title, "当前值可编辑后保存", cur, placeholder, new Consumer() {
        public void accept(Object value) {
            String v = value == null ? "" : String.valueOf(value);
            putString(key, v);
            toast("已保存：" + title);
            szhrLog("settings", 740, "保存 key=" + key + " len=" + v.length());
            szhrShowSettingsMenu();
        }
    });
    if (!ok) toast("无法打开输入框（微信需在前台）");
}

/** 多行文本（headers）：单行框用 \\n 表示换行，保存到 headers.txt */
void szhrEditHeaders() {
    String cur = szhrToOneLine(szhrGetHeaders());
    boolean ok = showModuleInputDialog(
            "Headers 文本",
            "多行请用 \\n 分隔，例如：content-type: application/json\\ntoken: xxx",
            cur,
            "Key: Value\\nKey2: Value2",
            new Consumer() {
                public void accept(Object value) {
                    String v = value == null ? "" : String.valueOf(value);
                    szhrSetHeaders(v);
                    toast("已保存 Headers");
                    szhrLog("settings", 760, "保存 headers len=" + szhrGetHeaders().length()
                            + " lines=" + szhrGetHeaders().split("\n").length);
                    szhrShowSettingsMenu();
                }
            });
    if (!ok) toast("无法打开输入框（微信需在前台）");
}

void szhrEditPayload() {
    String cur = szhrToOneLine(szhrGetPayload());
    boolean ok = showModuleInputDialog(
            "Payload JSON",
            "可一行粘贴；若含换行请用 \\n",
            cur,
            "{...}",
            new Consumer() {
                public void accept(Object value) {
                    String v = szhrNormalizeMultiline(value == null ? "" : String.valueOf(value));
                    // JSON 一般单行，去掉多余换行空白不影响 parse
                    putString("payload", v);
                    toast("已保存 Payload");
                    szhrLog("settings", 780, "保存 payload len=" + v.length());
                    szhrShowSettingsMenu();
                }
            });
    if (!ok) toast("无法打开输入框（微信需在前台）");
}

void szhrEditInt(String title, String key, int defValue) {
    String cur = String.valueOf(getInt(key, defValue));
    boolean ok = showModuleInputDialog(title, "请输入整数", cur, String.valueOf(defValue), new Consumer() {
        public void accept(Object value) {
            try {
                int v = Integer.parseInt(szhrTrim(String.valueOf(value)));
                putInt(key, v);
                toast("已保存：" + title + "=" + v);
                szhrLog("settings", 495, "保存 key=" + key + " value=" + v);
            } catch (Throwable e) {
                toast("请输入合法整数");
            }
            szhrShowSettingsMenu();
        }
    });
    if (!ok) toast("无法打开输入框（微信需在前台）");
}

void szhrShowSettingsMenu() {
    java.util.ArrayList choices = new java.util.ArrayList();
    choices.add((szhrGetEnabled() ? "关闭监控" : "开启监控") + "（当前：" + (szhrGetEnabled() ? "开" : "关") + "）");
    choices.add("开始时间：" + szhrGetStartTime());
    choices.add("结束时间：" + szhrGetEndTime());
    choices.add("轮询间隔(秒)：" + szhrGetIntervalSec());
    choices.add("请求 URL：" + szhrEcho(szhrGetUrl(), 36));
    choices.add("Payload：" + szhrEcho(szhrGetPayload(), 36));
    choices.add("Headers：" + szhrEcho(szhrGetHeaders(), 36));
    choices.add("通知对象：" + szhrEcho(szhrGetNotifyTargets(), 24));
    choices.add("获取商品并勾选");
    choices.add("监控商品（手动）：" + szhrEcho(szhrGetWatchItems(), 20));
    choices.add("立即测一次");
    choices.add("查看完整配置");

    boolean ok = showModuleChoiceDialog("数字湖人设置", "选择要配置的项", choices, new Consumer() {
        public void accept(Object indexObj) {
            int idx = -1;
            try {
                idx = ((Number) indexObj).intValue();
            } catch (Throwable e) {
                try { idx = Integer.parseInt(String.valueOf(indexObj)); } catch (Throwable e2) {}
            }
            szhrLog("settings", 760, "选择 idx=" + idx);
            if (idx == 0) {
                boolean next = !szhrGetEnabled();
                szhrSetEnabled(next);
                if (next) {
                    if (!szhrRunning.get()) szhrStartLoop();
                    toast("已开启监控");
                } else {
                    toast("已关闭监控（调度仍在，时段内不请求）");
                }
                szhrShowSettingsMenu();
            } else if (idx == 1) {
                szhrEditString("开始时间 HH:mm", "start_time", "08:00", "08:00");
            } else if (idx == 2) {
                szhrEditString("结束时间 HH:mm", "end_time", "22:00", "22:00");
            } else if (idx == 3) {
                szhrEditInt("轮询间隔(秒)", "interval_sec", 30);
            } else if (idx == 4) {
                szhrEditString("请求 URL", "url", SZHR_DEFAULT_URL, "https://...");
            } else if (idx == 5) {
                szhrEditPayload();
            } else if (idx == 6) {
                szhrEditHeaders();
            } else if (idx == 7) {
                szhrEditString("通知对象", "notify_targets", "", "wxid 或 xxx@chatroom，逗号分隔");
            } else if (idx == 8) {
                szhrFetchAndPickGoods();
            } else if (idx == 9) {
                szhrEditString("监控商品", "watch_items", "", "商品 id 或 name，逗号分隔");
            } else if (idx == 10) {
                toast("正在请求…");
                new Thread(new Runnable() {
                    public void run() {
                        try {
                            szhrForcePollOnce();
                        } catch (Throwable e) {
                            szhrLog("settings", 860, "立即测一次异常 err=" + e);
                        }
                    }
                }).start();
            } else if (idx == 11) {
                String hdr = szhrGetHeaders();
                String summary = "enabled=" + szhrGetEnabled()
                        + "\n时段=" + szhrGetStartTime() + "-" + szhrGetEndTime()
                        + "\n间隔=" + szhrGetIntervalSec() + "s"
                        + "\ninWindow=" + szhrInTimeWindow()
                        + "\nrunning=" + szhrRunning.get()
                        + "\nurl=" + szhrGetUrl()
                        + "\npayload=" + szhrGetPayload()
                        + "\nheaders=\n" + hdr
                        + "\nwatch=" + szhrGetWatchItems()
                        + "\nnotify=" + szhrGetNotifyTargets()
                        + "\nstateSize=" + szhrStockState.size();
                showModuleDialog("数字湖人完整配置", summary);
            }
        }
    });
    if (!ok) toast("无法打开设置（微信需在前台）");
}

/** 设置里「立即测一次」：不检查 enabled/时段 */
void szhrForcePollOnce() {
    if (!szhrPolling.compareAndSet(false, true)) {
        toast("上一轮请求进行中");
        return;
    }
    boolean submitted = false;
    try {
        final String url = szhrTrim(szhrGetUrl());
        if (url.isEmpty()) {
            toast("URL 为空");
            return;
        }
        HashMap headers = szhrParseHeaders(szhrGetHeaders());
        HashMap params = szhrPayloadToMap(szhrGetPayload());
        if (params.isEmpty()) {
            toast("payload 无效");
            return;
        }
        szhrLog("force", 620, "立即请求 url=" + url);
        post(url, params, headers, 30L, new PluginCallBack.HttpCallback() {
            public void onSuccess(int statusCode, String response) {
                try {
                    szhrLog("force", 625, "status=" + statusCode);
                    if (statusCode < 200 || statusCode >= 300) {
                        szhrLog("force", 978, "HTTP 失败不通知 status=" + statusCode);
                        toast("请求失败 HTTP " + statusCode);
                        return;
                    }
                    szhrOnResponse(response);
                    toast("请求完成，见日志/通知");
                } finally {
                    szhrPolling.set(false);
                }
            }

            public void onError(Exception e) {
                try {
                    szhrLog("force", 990, "网络错误不通知 err=" + e);
                    toast("请求失败");
                } finally {
                    szhrPolling.set(false);
                }
            }
        });
        submitted = true;
    } catch (Throwable e) {
        szhrLog("force", 650, "异常 err=" + e);
        toast("请求异常");
    } finally {
        if (!submitted) szhrPolling.set(false);
    }
}

// -------------------- 生命周期 --------------------

void onLoad() {
    // 将 config.prop 中的 headers 迁移到 headers.txt，保证多行不丢
    try {
        File hf = new File(pluginDir, "headers.txt");
        if (!hf.exists() || hf.length() == 0) {
            String fromProp = getString("headers", "");
            if (!szhrTrim(fromProp).isEmpty()) {
                szhrSetHeaders(fromProp);
                szhrLog("onLoad", 980, "已迁移 headers -> headers.txt");
            }
        }
    } catch (Throwable e) {
        szhrLog("onLoad", 983, "headers 迁移失败 err=" + e);
    }
    szhrLog("onLoad", 985, "插件已加载 enabled=" + szhrGetEnabled()
            + " interval=" + szhrGetIntervalSec()
            + " url=" + szhrEcho(szhrGetUrl(), 40)
            + " headersLen=" + szhrGetHeaders().length()
            + " watch=" + szhrGetWatchItems());
    szhrStartLoop();
}

void onUnload() {
    szhrStopLoop();
    szhrLog("onUnload", 628, "插件已卸载");
}

void openSettings() {
    try {
        szhrShowSettingsMenu();
    } catch (Throwable e) {
        szhrLog("openSettings", 635, "error: " + e);
        toast("打开设置失败");
    }
}

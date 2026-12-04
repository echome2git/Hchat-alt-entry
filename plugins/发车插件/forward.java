import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ThreadPoolExecutor;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Paint;
import android.graphics.Rect;

// 转发规则、二维码判断、下载和发送。
String fcNormalizeType(String mode) {
    if (mode == null) return "all";
    String m = mode.trim();
    if ("text".equals(m) || "image".equals(m)) return m;
    return "all";
}

String fcTypeLabel(String mode) {
    if ("text".equals(mode)) return "文本";
    if ("image".equals(mode)) return "图片";
    return "全部";
}

Set fcRuleIds() {
    Set ids = getStringSet(fck("rule_ids"), null);
    return ids != null ? new HashSet(ids) : new HashSet();
}

void fcSaveRuleIds(Set ids) {
    putStringSet(fck("rule_ids"), ids);
}

int fcNextRuleId() {
    return getInt(fck("next_id"), 1);
}

void fcSaveNextRuleId(int nextId) {
    putInt(fck("next_id"), nextId);
}

boolean fcEnabled(String rid) {
    return getBoolean(fck("rule_" + rid + "_enabled"), false);
}

void fcSetEnabled(String rid, boolean enabled) {
    putBoolean(fck("rule_" + rid + "_enabled"), enabled);
}

String fcSource(String rid) {
    String v = getString(fck("rule_" + rid + "_source"), "");
    return v == null ? "" : v.trim();
}

String fcTarget(String rid) {
    String v = getString(fck("rule_" + rid + "_target"), "");
    return v == null ? "" : v.trim();
}

Set fcWhitelist(String rid) {
    Set raw = getStringSet(fck("rule_" + rid + "_wl"), null);
    Set out = new LinkedHashSet();
    if (raw == null) return out;
    for (Object o : raw) {
        if (o == null) continue;
        String s = String.valueOf(o).trim();
        if (s.length() > 0) out.add(s);
    }
    return out;
}

String fcType(String rid) {
    return fcNormalizeType(getString(fck("rule_" + rid + "_type"), "all"));
}

boolean fcQrOnly(String rid) {
    return getBoolean(fck("rule_" + rid + "_qr"), false);
}

String fcSaveRule(String rid, String source, String target, Set whitelist, String typeMode, boolean qrOnly, boolean kwOn, String keyword, Set kwWhitelist, int kwCount) {
    boolean isNew = (rid == null || rid.length() == 0);
    if (isNew) {
        int nextId = fcNextRuleId();
        rid = String.valueOf(nextId);
        Set ids = fcRuleIds();
        ids.add(rid);
        fcSaveRuleIds(ids);
        fcSaveNextRuleId(nextId + 1);
        fcSetEnabled(rid, false);
    }
    putString(fck("rule_" + rid + "_source"), source == null ? "" : source.trim());
    putString(fck("rule_" + rid + "_target"), target == null ? "" : target.trim());
    putStringSet(fck("rule_" + rid + "_wl"), whitelist != null ? whitelist : new HashSet());
    String mode = fcNormalizeType(typeMode);
    putString(fck("rule_" + rid + "_type"), mode);
    putBoolean(fck("rule_" + rid + "_qr"), qrOnly);
    fcSaveKeyword(rid, kwOn, keyword, kwWhitelist, kwCount);
    String action = isNew ? "已添加" : "已更新";
    int wlSize = whitelist == null ? 0 : whitelist.size();
    int kwSize = kwWhitelist == null ? 0 : kwWhitelist.size();
    fcLog("forward.java", "fcSaveRule", 113, "rid=" + rid + " action=" + action
        + " type=" + mode + " qrOnly=" + qrOnly
        + " kwOn=" + kwOn + " keyword=" + keyword + " kwCount=" + kwCount + " kwWl=" + kwSize
        + " source=" + source + " target=" + target + " wl=" + wlSize);
    if (isNew) return action + "转发规则#" + rid + "，打开开关后生效";
    return action + "转发规则#" + rid;
}

void fcDeleteRule(String rid) {
    if (rid == null || rid.length() == 0) return;
    Set ids = fcRuleIds();
    ids.remove(rid);
    fcSaveRuleIds(ids);
    putBoolean(fck("rule_" + rid + "_enabled"), false);
    putString(fck("rule_" + rid + "_source"), "");
    putString(fck("rule_" + rid + "_target"), "");
    putStringSet(fck("rule_" + rid + "_wl"), new HashSet());
    putString(fck("rule_" + rid + "_type"), "");
    putBoolean(fck("rule_" + rid + "_qr"), false);
    fcClearKeyword(rid);
    fcLog("forward.java", "fcDeleteRule", 133, "rid=" + rid);
}

boolean fcWhitelistOk(String rid, String talker, String sender) {
    Set wl = fcWhitelist(rid);
    if (wl.isEmpty()) return true;
    if (sender != null && sender.length() > 0 && wl.contains(sender)) return true;
    if (talker != null && talker.length() > 0 && wl.contains(talker)) return true;
    return false;
}

boolean fcIsMarked(String key) {
    if (key == null || key.length() == 0) return false;
    synchronized (fcSentLock) {
        return fcSentSet.contains(key);
    }
}

boolean fcTryMark(String key) {
    if (key == null || key.length() == 0) return true;
    synchronized (fcSentLock) {
        if (fcSentSet.contains(key)) return false;
        fcSentSet.add(key);
        while (fcSentSet.size() > FC_SENT_MAX) {
            Iterator it = fcSentSet.iterator();
            if (!it.hasNext()) break;
            it.next();
            it.remove();
        }
        return true;
    }
}

String fcMsgId(Object msg) {
    try {
        String id = String.valueOf(msg.getMsgId());
        if (id == null || id.length() == 0 || "null".equals(id)) return "";
        return id;
    } catch (Throwable e) {
        return "";
    }
}

long fcMsgSec(Object msg) {
    long t = 0L;
    try {
        t = msg.getCreateTimeSeconds();
    } catch (Throwable e) {
        return 0L;
    }
    if (t > 100000000000L) t = t / 1000L;
    return t;
}

String fcDedupKey(Object msg, String target) {
    return fcMsgId(msg) + "\t" + fcMsgSec(msg) + "\t" + (target == null ? "" : target);
}

String fcSender(Object msg) {
    String sender = "";
    try {
        sender = msg.getSendTalker();
    } catch (Throwable e) {
        sender = "";
    }
    if (sender == null || sender.length() == 0 || "null".equals(sender)) {
        try {
            sender = msg.getSender();
        } catch (Throwable e) {
            sender = "";
        }
    }
    if (sender == null || "null".equals(sender)) return "";
    return sender.trim();
}

String fcStripSenderPrefix(String content, String sender) {
    if (content == null) return "";
    if (sender != null && sender.length() > 0 && content.startsWith(sender + ":\n")) {
        content = content.substring(sender.length() + 2);
    }
    return content.trim();
}

boolean fcIsInvite(String content) {
    if (content == null || content.length() == 0) return false;
    if (content.indexOf("sysmsgtemplate") < 0) return false;
    String lower = content.toLowerCase();
    boolean invite = content.indexOf("邀请") >= 0 || lower.indexOf("invited") >= 0;
    boolean joined = content.indexOf("加入了群聊") >= 0
        || lower.indexOf("joined the group") >= 0
        || lower.indexOf("join the group") >= 0;
    return invite && joined;
}

File fcImgDir() {
    File dir = new File(pluginDirFile, "img");
    if (!dir.exists()) dir.mkdirs();
    return dir;
}

void fcCleanupImg() {
    try {
        File dir = fcImgDir();
        File[] files = dir.listFiles();
        if (files == null) {
            fcLog("forward.java", "fcCleanupImg", 239, "目录为空");
            return;
        }
        long cutoff = System.currentTimeMillis() - (long) FC_IMG_KEEP_MS;
        int deleted = 0;
        for (int i = 0; i < files.length; i++) {
            File f = files[i];
            if (f != null && f.isFile() && f.lastModified() < cutoff) {
                if (f.delete()) deleted++;
            }
        }
        fcLog("forward.java", "fcCleanupImg", 250, "deleted=" + deleted + " keepMs=" + FC_IMG_KEEP_MS);
    } catch (Throwable e) {
        fcLog("forward.java", "fcCleanupImg", 252, "err=" + e);
    }
}

String fcImageFileName(Object msg) {
    String id = fcMsgId(msg);
    if (id.length() > 0 && !"0".equals(id)) return id + "_" + fcMsgSec(msg) + ".jpg";
    try {
        Object imageMsg = msg.getImageMsg();
        if (imageMsg != null) {
            String md5 = String.valueOf(imageMsg.getMd5());
            if (md5 != null && md5.length() > 0 && !"null".equals(md5)) return md5 + ".jpg";
        }
    } catch (Throwable e) {
        fcLog("forward.java", "fcImageFileName", 266, "err=" + e);
    }
    return String.valueOf(System.currentTimeMillis()) + ".jpg";
}

String fcEnsureJpg(String path) {
    if (path == null || path.length() == 0) return "";
    String lower = path.toLowerCase();
    if (lower.endsWith(".jpg") || lower.endsWith(".jpeg") || lower.endsWith(".png")
        || lower.endsWith(".webp") || lower.endsWith(".gif") || lower.endsWith(".bmp")) {
        return path;
    }
    File src = new File(path);
    File parent = src.getParentFile();
    if (parent == null) return path;
    File dst = new File(parent, src.getName() + ".jpg");
    if (dst.exists() && dst.length() > 0) return dst.getAbsolutePath();
    FileInputStream in = null;
    FileOutputStream out = null;
    try {
        in = new FileInputStream(src);
        out = new FileOutputStream(dst);
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) {
            out.write(buf, 0, n);
        }
        fcLog("forward.java", "fcEnsureJpg", 293, "copied=" + dst.getAbsolutePath());
        return dst.getAbsolutePath();
    } catch (Throwable e) {
        fcLog("forward.java", "fcEnsureJpg", 296, "err=" + e + " path=" + path);
        return path;
    } finally {
        try {
            if (in != null) in.close();
        } catch (Throwable e) {}
        try {
            if (out != null) out.close();
        } catch (Throwable e) {}
    }
}

// ==================== 二维码定位图案 ====================

boolean fcFoundPattern(int[] s) {
    int total = s[0] + s[1] + s[2] + s[3] + s[4];
    if (total < 7) return false;
    float module = total / 7.0f;
    float maxVar = module / 2.0f;
    return Math.abs(module - s[0]) < maxVar
        && Math.abs(module - s[1]) < maxVar
        && Math.abs(3.0f * module - s[2]) < 3.0f * maxVar
        && Math.abs(module - s[3]) < maxVar
        && Math.abs(module - s[4]) < maxVar;
}

boolean fcConfirmVertical(int[] pixels, int width, int height, int cx, int cy) {
    if (cx < 0 || cy < 0 || cx >= width || cy >= height) return false;
    if ((pixels[cy * width + cx] & 255) >= 128) return false;
    int[] s = new int[] {0, 0, 0, 0, 0};
    int y = cy;
    while (y >= 0 && (pixels[y * width + cx] & 255) < 128) {
        s[2]++;
        y--;
    }
    if (s[2] == 0) return false;
    while (y >= 0 && (pixels[y * width + cx] & 255) >= 128 && s[1] <= s[2]) {
        s[1]++;
        y--;
    }
    if (s[1] == 0) return false;
    while (y >= 0 && (pixels[y * width + cx] & 255) < 128 && s[0] <= s[2]) {
        s[0]++;
        y--;
    }
    y = cy + 1;
    while (y < height && (pixels[y * width + cx] & 255) < 128) {
        s[2]++;
        y++;
    }
    while (y < height && (pixels[y * width + cx] & 255) >= 128 && s[3] <= s[2]) {
        s[3]++;
        y++;
    }
    if (s[3] == 0) return false;
    while (y < height && (pixels[y * width + cx] & 255) < 128 && s[4] <= s[2]) {
        s[4]++;
        y++;
    }
    return s[0] > 0 && s[4] > 0 && fcFoundPattern(s);
}

void fcAddCenter(List centers, int x, int y, int total) {
    int limit = total * 3 / 2;
    if (limit < 8) limit = 8;
    int limit2 = limit * limit;
    for (int i = 0; i < centers.size(); i++) {
        int[] c = (int[]) centers.get(i);
        int dx = c[0] - x;
        int dy = c[1] - y;
        if (dx * dx + dy * dy <= limit2) return;
    }
    centers.add(new int[] {x, y, total});
}

Bitmap fcScaleByCanvas(Bitmap src, int nw, int nh) {
    Bitmap dst = Bitmap.createBitmap(nw, nh, Bitmap.Config.ARGB_8888);
    Canvas canvas = new Canvas(dst);
    Paint paint = new Paint();
    paint.setFilterBitmap(true);
    canvas.drawBitmap(src,
        new Rect(0, 0, src.getWidth(), src.getHeight()),
        new Rect(0, 0, nw, nh),
        paint);
    try {
        src.recycle();
    } catch (Throwable e) {}
    return dst;
}

Bitmap fcCanvasThreshold(Bitmap src) {
    int w = src.getWidth();
    int h = src.getHeight();
    int bands = 8;
    if (h < bands) bands = h;
    if (bands < 1) return null;
    int[] pixels = new int[w * h];
    src.getPixels(pixels, 0, w, 0, 0, w, h);
    int[] sum = new int[bands];
    int[] cnt = new int[bands];
    int min = 255;
    int max = 0;
    int step = 8;
    for (int y = 0; y < h; y += step) {
        int b = y * bands / h;
        if (b >= bands) b = bands - 1;
        if (b < 0) b = 0;
        int row = y * w;
        for (int x = 0; x < w; x += step) {
            int c = pixels[row + x];
            int l = (((c >> 16) & 255) * 299 + ((c >> 8) & 255) * 587 + (c & 255) * 114) / 1000;
            if (l < min) min = l;
            if (l > max) max = l;
            sum[b] += l;
            cnt[b]++;
        }
    }
    if (max - min < 25) return null;
    int[] th = new int[bands];
    for (int b = 0; b < bands; b++) {
        th[b] = cnt[b] == 0 ? 128 : sum[b] / cnt[b];
    }
    Bitmap dst = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
    Canvas canvas = new Canvas(dst);
    canvas.drawColor(Color.WHITE);
    Paint paint = new Paint();
    paint.setFilterBitmap(false);
    for (int b = 0; b < bands; b++) {
        int y0 = b * h / bands;
        int y1 = (b + 1) * h / bands;
        if (b == bands - 1) y1 = h;
        float s = 12.0f;
        float rr = 0.299f * s;
        float gg = 0.587f * s;
        float bb = 0.114f * s;
        float bias = 128.0f - th[b] * s;
        paint.setColorFilter(new ColorMatrixColorFilter(new ColorMatrix(new float[] {
            rr, gg, bb, 0.0f, bias,
            rr, gg, bb, 0.0f, bias,
            rr, gg, bb, 0.0f, bias,
            0.0f, 0.0f, 0.0f, 1.0f, 0.0f
        })));
        canvas.save();
        canvas.clipRect(0, y0, w, y1);
        canvas.drawBitmap(src, 0, 0, paint);
        canvas.restore();
    }
    try {
        src.recycle();
    } catch (Throwable e) {}
    return dst;
}

int fcSimilarFinderCount(List centers) {
    int best = 0;
    for (int i = 0; i < centers.size(); i++) {
        int total = ((int[]) centers.get(i))[2];
        int n = 0;
        for (int j = 0; j < centers.size(); j++) {
            int other = ((int[]) centers.get(j))[2];
            int hi = total > other ? total : other;
            int lo = total < other ? total : other;
            if (lo * 5 >= hi * 3) n++;
        }
        if (n > best) best = n;
    }
    return best;
}

int fcCountFinders(int[] pixels, int width, int height) {
    ArrayList centers = new ArrayList();
    int step = 1;
    if (height > 360) step = 3;
    else if (height > 160) step = 2;
    for (int y = 0; y < height; y += step) {
        int[] state = new int[] {0, 0, 0, 0, 0};
        int current = 0;
        int row = y * width;
        for (int x = 0; x < width; x++) {
            boolean isBlack = (pixels[row + x] & 255) < 128;
            if (isBlack) {
                if ((current & 1) == 1) current++;
                if (current > 4) current = 4;
                state[current]++;
            } else if ((current & 1) == 1) {
                state[current]++;
            } else if (current == 4) {
                if (fcFoundPattern(state)) {
                    int total = state[0] + state[1] + state[2] + state[3] + state[4];
                    int cx = x - state[4] - state[3] - state[2] / 2;
                    if (fcConfirmVertical(pixels, width, height, cx, y)) {
                        fcAddCenter(centers, cx, y, total);
                        if (fcSimilarFinderCount(centers) >= 3) return 3;
                        current = 0;
                        state[0] = 0;
                        state[1] = 0;
                        state[2] = 0;
                        state[3] = 0;
                        state[4] = 0;
                    } else {
                        state[0] = state[2];
                        state[1] = state[3];
                        state[2] = state[4];
                        state[3] = 1;
                        state[4] = 0;
                        current = 3;
                    }
                } else {
                    state[0] = state[2];
                    state[1] = state[3];
                    state[2] = state[4];
                    state[3] = 1;
                    state[4] = 0;
                    current = 3;
                }
            } else {
                current++;
                state[current]++;
            }
        }
        if (current == 4 && fcFoundPattern(state)) {
            int cx = width - state[4] - state[3] - state[2] / 2;
            if (fcConfirmVertical(pixels, width, height, cx, y)) {
                int total = state[0] + state[1] + state[2] + state[3] + state[4];
                fcAddCenter(centers, cx, y, total);
                if (fcSimilarFinderCount(centers) >= 3) return 3;
            }
        }
    }
    return centers.size();
}

// 只看定位图案，不解码、不调用微信扫码，避免付款码/收款码被扫一次就失效。
boolean fcHasQr(String path) {
    long start = System.currentTimeMillis();
    long mark = start;
    long boundsMs = 0;
    long decodeMs = 0;
    long scaleMs = 0;
    long blackMs = 0;
    long scanMs = 0;
    int srcW = 0;
    int srcH = 0;
    int sample = 1;
    int w = 0;
    int h = 0;
    int finders = -1;
    boolean hit = false;
    String reason = "ok";
    Bitmap bmp = null;
    try {
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(path, bounds);
        boundsMs = System.currentTimeMillis() - mark;
        srcW = bounds.outWidth;
        srcH = bounds.outHeight;
        if (srcW <= 0 || srcH <= 0) {
            reason = "尺寸无效";
            return false;
        }
        long srcPixels = (long) srcW * srcH;
        while (sample < 32 && srcPixels / ((long) sample * sample) > FC_QR_MAX_PIXELS) sample *= 2;
        mark = System.currentTimeMillis();
        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inSampleSize = sample;
        opts.inPreferredConfig = Bitmap.Config.RGB_565;
        bmp = BitmapFactory.decodeFile(path, opts);
        decodeMs = System.currentTimeMillis() - mark;
        if (bmp == null) {
            reason = "解码失败";
            return false;
        }
        w = bmp.getWidth();
        h = bmp.getHeight();
        mark = System.currentTimeMillis();
        if ((long) w * h > FC_QR_MAX_PIXELS) {
            double scale = Math.sqrt((double) FC_QR_MAX_PIXELS / ((long) w * h));
            int nw = (int) (w * scale);
            int nh = (int) (h * scale);
            if (nw < 1) nw = 1;
            if (nh < 1) nh = 1;
            bmp = fcScaleByCanvas(bmp, nw, nh);
            w = bmp.getWidth();
            h = bmp.getHeight();
        }
        scaleMs = System.currentTimeMillis() - mark;
        if (w <= 20 || h <= 20) {
            reason = "尺寸过小";
            return false;
        }
        mark = System.currentTimeMillis();
        Bitmap binary = fcCanvasThreshold(bmp);
        if (binary == null) {
            blackMs = System.currentTimeMillis() - mark;
            reason = "对比度不足";
            return false;
        }
        bmp = binary;
        int[] pixels = new int[w * h];
        bmp.getPixels(pixels, 0, w, 0, 0, w, h);
        blackMs = System.currentTimeMillis() - mark;
        mark = System.currentTimeMillis();
        finders = fcCountFinders(pixels, w, h);
        scanMs = System.currentTimeMillis() - mark;
        hit = finders >= 3;
        return hit;
    } catch (Throwable e) {
        reason = "err=" + e;
        return false;
    } finally {
        if (bmp != null) {
            try {
                bmp.recycle();
            } catch (Throwable e) {}
        }
        fcLog("forward.java", "qrCost", 612, "hit=" + hit
            + " reason=" + reason
            + " finders=" + finders
            + " src=" + srcW + "x" + srcH
            + " sample=" + sample
            + " out=" + w + "x" + h
            + " rowStep=" + (h > 360 ? 3 : (h > 160 ? 2 : 1))
            + " boundsMs=" + boundsMs
            + " decodeMs=" + decodeMs
            + " scaleMs=" + scaleMs
            + " blackMs=" + blackMs
            + " scanMs=" + scanMs
            + " costMs=" + (System.currentTimeMillis() - start)
            + " path=" + path);
    }
}

// ==================== 转发 ====================

void fcDeliverImage(String path, List jobs, String inflight) {
    try {
        String sendPath = fcEnsureJpg(path);
        File f = new File(sendPath);
        if (!f.exists() || f.length() <= 0) {
            fcLog("forward.java", "fcDeliverImage", 636, "文件无效 path=" + sendPath);
            return;
        }
        boolean checked = false;
        boolean hasQr = false;
        for (int i = 0; i < jobs.size(); i++) {
            Map job = (Map) jobs.get(i);
            String rid = String.valueOf(job.get("rid"));
            String target = String.valueOf(job.get("target"));
            String key = String.valueOf(job.get("key"));
            boolean qrOnly = "1".equals(String.valueOf(job.get("qr")));
            if (qrOnly) {
                if (!checked) {
                    hasQr = fcHasQr(sendPath);
                    checked = true;
                }
                if (!hasQr) {
                    fcTryMark(key);
                    fcLog("forward.java", "skipQr", 654, "rid=" + rid + " target=" + target
                        + " path=" + sendPath + " len=" + f.length());
                    continue;
                }
            }
            if (!fcTryMark(key)) {
                fcLog("forward.java", "skipDedup", 660, "rid=" + rid + " kind=image target=" + target);
                continue;
            }
            boolean ok = false;
            try {
                synchronized (fcSendLock) {
                    ok = sendImage(target, sendPath);
                }
            } catch (Throwable e) {
                fcLog("forward.java", "sendImage", 669, "rid=" + rid + " err=" + e + " target=" + target);
            }
            fcLog("forward.java", "sendImage", 671, "rid=" + rid + " ok=" + ok
                + " target=" + target + " len=" + f.length() + " path=" + sendPath);
        }
    } catch (Throwable e) {
        fcLog("forward.java", "fcDeliverImage", 675, "err=" + e + " path=" + path);
    } finally {
        synchronized (fcInflightLock) {
            fcInflight.remove(inflight);
        }
    }
}

void fcEnqueueImage(final String path, final List jobs, final String inflight) {
    if (fcImgPool == null) {
        fcLog("forward.java", "fcEnqueueImage", 685, "图片线程未就绪，当前线程处理 path=" + path);
        fcDeliverImage(path, jobs, inflight);
        return;
    }
    try {
        fcImgPool.execute(new Runnable() {
            public void run() {
                try {
                    fcDeliverImage(path, jobs, inflight);
                } catch (Throwable e) {
                    fcLog("forward.java", "fcEnqueueImage", 695, "worker err=" + e + " path=" + path);
                    synchronized (fcInflightLock) {
                        fcInflight.remove(inflight);
                    }
                }
            }
        });
        int queued = -1;
        int active = -1;
        try {
            ThreadPoolExecutor pool = (ThreadPoolExecutor) fcImgPool;
            queued = pool.getQueue().size();
            active = pool.getActiveCount();
        } catch (Throwable e) {}
        fcLog("forward.java", "fcEnqueueImage", 709, "已入队 active=" + active + " queued=" + queued
            + " jobs=" + jobs.size() + " path=" + path);
    } catch (Throwable e) {
        fcLog("forward.java", "fcEnqueueImage", 712, "入队失败，当前线程处理 err=" + e + " path=" + path);
        fcDeliverImage(path, jobs, inflight);
    }
}

void fcScheduleImage(final Object msg, final List jobs) {
    final String inflight = fcDedupKey(msg, "*img*");
    synchronized (fcInflightLock) {
        if (fcInflight.contains(inflight)) {
            fcLog("forward.java", "fcScheduleImage", 721, "已在下载 inflight=" + inflight + " jobs=" + jobs.size());
            return;
        }
        fcInflight.add(inflight);
    }
    Object imageMsg = null;
    try {
        imageMsg = msg.getImageMsg();
    } catch (Throwable e) {
        fcLog("forward.java", "fcScheduleImage", 730, "getImageMsg err=" + e);
    }
    if (imageMsg == null) {
        fcLog("forward.java", "fcScheduleImage", 733, "getImageMsg 为空 msgId=" + fcMsgId(msg));
        synchronized (fcInflightLock) {
            fcInflight.remove(inflight);
        }
        return;
    }
    final String path = new File(fcImgDir(), fcImageFileName(msg)).getAbsolutePath();
    File exist = new File(path);
    if (exist.exists() && exist.length() > 0) {
        fcLog("forward.java", "fcScheduleImage", 742, "已有文件直接发送 path=" + path + " len=" + exist.length());
        fcEnqueueImage(path, jobs, inflight);
        return;
    }
    final Object img = imageMsg;
    try {
        fcLog("forward.java", "fcScheduleImage", 748, "开始下载 msgId=" + fcMsgId(msg) + " path=" + path + " jobs=" + jobs.size());
        downloadImg(img, path, new PluginCallBack.DownloadCallback() {
            public void onSuccess(File file) {
                String p = path;
                try {
                    if (file != null && file.exists() && file.length() > 0) p = file.getAbsolutePath();
                } catch (Throwable e) {
                    fcLog("forward.java", "imageDownload", 755, "读文件失败 err=" + e);
                }
                final String fp = p;
                fcLog("forward.java", "imageDownload", 758, "成功 path=" + fp);
                fcEnqueueImage(fp, jobs, inflight);
            }

            public void onError(Exception e) {
                fcLog("forward.java", "imageDownload", 763, "失败 msgId=" + fcMsgId(msg) + " err=" + e);
                synchronized (fcInflightLock) {
                    fcInflight.remove(inflight);
                }
            }
        });
    } catch (Throwable e) {
        fcLog("forward.java", "fcScheduleImage", 770, "downloadImg err=" + e + " msgId=" + fcMsgId(msg));
        synchronized (fcInflightLock) {
            fcInflight.remove(inflight);
        }
    }
}

void fcHandle(Object msg) {
    try {
        if (msg == null) return;
        boolean self = false;
        try {
            self = msg.isSend();
        } catch (Throwable e) {
            fcLog("forward.java", "fcHandle", 784, "isSend err=" + e);
        }
        boolean system = false;
        try {
            system = msg.isSystem();
        } catch (Throwable e) {
            fcLog("forward.java", "fcHandle", 790, "isSystem err=" + e);
        }
        if (system) return;

        try {
            if (msg.isPat()) return;
        } catch (Throwable e) {}

        String talker = "";
        try {
            talker = msg.getTalker();
        } catch (Throwable e) {
            fcLog("forward.java", "fcHandle", 802, "getTalker err=" + e);
        }
        if (talker == null) talker = "";
        talker = talker.trim();
        if (talker.length() == 0) return;

        String sender = fcSender(msg);
        String content = "";
        try {
            content = msg.getContent();
        } catch (Throwable e) {
            content = "";
        }
        content = fcStripSenderPrefix(content, sender);
        String xml = "";
        try {
            xml = msg.getXml();
        } catch (Throwable e) {
            xml = "";
        }
        if (fcIsInvite(content) || fcIsInvite(xml)) return;

        boolean isText = false;
        boolean isImage = false;
        try {
            isText = msg.isText();
        } catch (Throwable e) {}
        try {
            isImage = msg.isImage();
        } catch (Throwable e) {}

        if (isText && !self && fcSoHandle(talker, sender, content)) return;

        Set kwHit = new HashSet();
        if (isText) {
            try {
                Set hit = fcKwHandle(msg, talker, sender, content, self);
                if (hit != null) kwHit = hit;
            } catch (Throwable e) {
                fcLog("forward.java", "fcHandle", 856, "关键词处理失败 err=" + e);
            }
        }
        if (isImage) {
            try {
                fcKwCollect(msg, talker, sender, self);
            } catch (Throwable e) {
                fcLog("forward.java", "fcHandle", 863, "关键词图片失败 err=" + e);
            }
        }
        if (self) return;

        if (isText) {
            try {
                fcGrabHandle(msg, talker, sender, content);
            } catch (Throwable e) {
                fcLog("forward.java", "fcHandle", 872, "抢单失败 err=" + e);
            }
        }

        Set ids = fcRuleIds();
        if (ids.isEmpty()) return;
        List sorted = new ArrayList(ids);
        Collections.sort(sorted);

        boolean sourceHit = false;
        List imageJobs = new ArrayList();
        String typeStr = "";
        try {
            typeStr = String.valueOf(msg.getMsgType());
        } catch (Throwable e) {
            typeStr = "";
        }

        for (int i = 0; i < sorted.size(); i++) {
            String rid = String.valueOf(sorted.get(i));
            if (!fcEnabled(rid)) continue;
            if (!talker.equals(fcSource(rid))) continue;
            sourceHit = true;
            String target = fcTarget(rid);
            if (target.length() == 0) {
                fcLog("forward.java", "skip", 897, "rid=" + rid + " 目标为空 talker=" + talker);
                continue;
            }
            if (target.equals(talker)) {
                fcLog("forward.java", "skip", 901, "rid=" + rid + " 来源和目标相同 talker=" + talker);
                continue;
            }
            if (!fcWhitelistOk(rid, talker, sender)) {
                fcLog("forward.java", "skipWhitelist", 905, "rid=" + rid + " talker=" + talker + " sender=" + sender);
                continue;
            }
            String mode = fcType(rid);
            if (isText) {
                if (kwHit.contains(rid)) {
                    fcLog("forward.java", "skipKeyword", 911, "rid=" + rid + " 关键词已触发图片转发，跳过文本 sender=" + sender);
                    continue;
                }
                if (!"all".equals(mode) && !"text".equals(mode)) {
                    fcLog("forward.java", "skipType", 915, "rid=" + rid + " mode=" + mode + " kind=text sender=" + sender);
                    continue;
                }
                if (content.length() == 0) {
                    fcLog("forward.java", "skip", 919, "rid=" + rid + " 文本为空");
                    continue;
                }
                String key = fcDedupKey(msg, target);
                if (!fcTryMark(key)) {
                    fcLog("forward.java", "skipDedup", 924, "rid=" + rid + " kind=text target=" + target + " msgId=" + fcMsgId(msg));
                    continue;
                }
                try {
                    sendText(target, content);
                    fcLog("forward.java", "sendText", 929, "rid=" + rid + " target=" + target
                        + " sender=" + sender + " len=" + content.length() + " msgId=" + fcMsgId(msg));
                } catch (Throwable e) {
                    fcLog("forward.java", "sendText", 932, "rid=" + rid + " err=" + e + " target=" + target);
                }
            } else if (isImage) {
                if (fcKwOn(rid)) {
                    fcLog("forward.java", "skipKwImage", 936, "rid=" + rid
                        + " 关键词已开启，图片只按关键词之后的条数转发 msgId=" + fcMsgId(msg)
                        + " sender=" + sender);
                    continue;
                }
                if (!"all".equals(mode) && !"image".equals(mode)) {
                    fcLog("forward.java", "skipType", 942, "rid=" + rid + " mode=" + mode + " kind=image sender=" + sender);
                    continue;
                }
                String key = fcDedupKey(msg, target);
                if (fcIsMarked(key)) {
                    fcLog("forward.java", "skipDedup", 947, "rid=" + rid + " kind=image target=" + target + " msgId=" + fcMsgId(msg));
                    continue;
                }
                Map job = new HashMap();
                job.put("rid", rid);
                job.put("target", target);
                job.put("key", key);
                job.put("qr", fcQrOnly(rid) ? "1" : "0");
                imageJobs.add(job);
                fcLog("forward.java", "queueImage", 956, "rid=" + rid + " target=" + target
                    + " qrOnly=" + fcQrOnly(rid) + " sender=" + sender + " msgId=" + fcMsgId(msg));
            } else {
                fcLog("forward.java", "skipType", 959, "rid=" + rid + " mode=" + mode
                    + " kind=other msgType=" + typeStr + " sender=" + sender);
            }
        }
        if (sourceHit && !imageJobs.isEmpty()) fcScheduleImage(msg, imageJobs);
    } catch (Throwable e) {
        fcLog("forward.java", "fcHandle", 965, "err=" + e);
    } finally {
        try {
            fcKwKick();
        } catch (Throwable e2) {
            fcLog("forward.java", "fcHandle", 970, "关键词启动失败 err=" + e2);
        }
    }
}

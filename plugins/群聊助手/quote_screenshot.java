// ==================== Quote Screenshot（语录截图 子模块 v2） ====================
// 整合自 standalone 语录插件 v1.0.22 渲染引擎
// 由 main.onHandleMsg 根据全局总开关 + 群级开关 + 范围（self/all）调用 quoteScreenshotHandle(data)
// 触发条件：被引用消息 title.equals("语录")
// 文本：右侧 StaticLayout；图片(type=3)：downloadImg(imageMsg,path,callback) 后右侧 contain 嵌入

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.os.Handler;
import android.os.Looper;
import java.io.File;
import java.io.FileOutputStream;
import java.util.HashMap;
import java.util.List;
import me.hd.wauxv.plugin.api.callback.PluginCallBack;

QS_CANVAS_W = 1800;
QS_CANVAS_H = 720;
QS_AVATAR_SIZE = 720;
QS_CONTENT_X = 720;
QS_TEXT_LEFT_PAD = 56;
QS_TEXT_BOX_Y = 150;
QS_CONTENT_RIGHT_PAD = 40;
QS_NICK_BOTTOM_Y = 688;
QS_CONTENT_NICK_GAP = 16;
QS_BITMAP_CFG = Bitmap.Config.ARGB_8888;
QS_IMG_CONTENT_PAD = 16;
/** 图片语录右侧内容顶边（比文本 QS_TEXT_BOX_Y=150 更靠上，方便嵌套图） */
QS_IMG_BOX_Y = 28;

Handler qsMainHandler = new Handler(Looper.getMainLooper());

/** 供 downloadImg(imageMsg,...) 反射读取的轻量图片结构 */
class QsLiteImageMsg {
    String md5 = "";
    String bigImgUrl = "";
    String midImgUrl = "";
    String thumbUrl = "";
    String aesKey = "";
    int bigLength = 0;
    int midLength = 0;
    int thumbLength = 0;

    String getMd5() { return md5; }
    String getBigImgUrl() { return bigImgUrl; }
    String getMidImgUrl() { return midImgUrl; }
    String getThumbUrl() { return thumbUrl; }
    String getCdnUrl() { return thumbUrl; }
    String getAesKey() { return aesKey; }
    String getKey() { return aesKey; }
    int getBigLength() { return bigLength; }
    int getMidLength() { return midLength; }
    int getThumbLength() { return thumbLength; }
}

void qsLogErr(String tag, Throwable t) {
    gcaLog("quote_screenshot", "err", 0, tag + " " + t);
    try {
        java.io.StringWriter sw = new java.io.StringWriter();
        t.printStackTrace(new java.io.PrintWriter(sw));
        gcaLog("quote_screenshot", "err", 0, "stack=" + sw.toString());
    } catch (Throwable e2) {}
}

void qsRunOnMain(Runnable runnable) {
    Runnable wrapped = new Runnable() {
        public void run() {
            try {
                runnable.run();
            } catch (Throwable t) {
                qsLogErr("runOnMain 异常", t);
            }
        }
    };
    if (Looper.myLooper() == Looper.getMainLooper()) {
        wrapped.run();
    } else {
        qsMainHandler.post(wrapped);
    }
}

void qsCleanupTmp(String[] paths) {
    if (paths == null) return;
    for (int i = 0; i < paths.length; i++) {
        String p = paths[i];
        if (p == null || p.isEmpty()) continue;
        try {
            File f = new File(p);
            if (f.exists()) f.delete();
        } catch (Throwable e) {}
    }
}

Bitmap qsCreateGradientMask(int width, int height) {
    Bitmap mask = Bitmap.createBitmap(width, height, QS_BITMAP_CFG);
    Canvas maskCanvas = new Canvas(mask);
    LinearGradient gradient = new LinearGradient(
        0, 0, width, 0,
        new int[]{Color.BLACK, Color.TRANSPARENT},
        new float[]{0f, 1f},
        Shader.TileMode.CLAMP
    );
    Paint paint = new Paint();
    paint.setShader(gradient);
    maskCanvas.drawRect(0, 0, width, height, paint);
    return mask;
}

Bitmap qsApplyGradientToBitmap(Bitmap original, Bitmap gradientMask) {
    int oWidth = original.getWidth();
    int oHeight = original.getHeight();
    Bitmap result = Bitmap.createBitmap(oWidth, oHeight, QS_BITMAP_CFG);
    Canvas newCanvas = new Canvas(result);
    Paint newPaint = new Paint();
    newCanvas.drawBitmap(original, 0, 0, newPaint);
    newPaint.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_IN));
    newCanvas.drawBitmap(gradientMask, 0, 0, newPaint);
    newPaint.setXfermode(null);
    return result;
}

Bitmap qsEnsureSoftBitmap(Bitmap bmp) {
    if (bmp == null) return null;
    try {
        Bitmap.Config cfg = bmp.getConfig();
        if (cfg != null && String.valueOf(cfg).indexOf("HARDWARE") >= 0) {
            Bitmap soft = bmp.copy(QS_BITMAP_CFG, false);
            if (soft != null) {
                try { bmp.recycle(); } catch (Throwable e1) {}
                return soft;
            }
        }
    } catch (Throwable e) {}
    return bmp;
}

String qsNormalizeDisplayName(String displayName) {
    String name = displayName;
    if (name == null || name.trim().isEmpty() || "null".equalsIgnoreCase(name.trim())) {
        return "屌毛";
    }
    return name.trim();
}

HashMap qsMeasureNickLayout(String displayName, Paint namePaint, int contentW) {
    String nickText = "—— " + qsNormalizeDisplayName(displayName);
    TextPaint nickPaint = new TextPaint(namePaint);
    StaticLayout nickLayout = new StaticLayout(
        nickText, nickPaint, contentW,
        Layout.Alignment.ALIGN_OPPOSITE, 1.0f, 0f, false);
    int lastLine = nickLayout.getLineCount() - 1;
    if (lastLine < 0) lastLine = 0;
    int nickBaseline = nickLayout.getLineBaseline(lastLine);
    float nickTopY = (float) QS_NICK_BOTTOM_Y - (float) nickBaseline;
    int nickHeight = nickLayout.getHeight();
    HashMap info = new HashMap();
    info.put("nickLayout", nickLayout);
    info.put("nickTopY", Float.valueOf(nickTopY));
    info.put("nickHeight", Integer.valueOf(nickHeight));
    info.put("nickBaseline", Integer.valueOf(nickBaseline));
    return info;
}

HashMap qsCalcContentLayout(String displayName, Paint namePaint) {
    int contentTop = QS_TEXT_BOX_Y;
    int contentRight = QS_CANVAS_W - QS_CONTENT_RIGHT_PAD;
    int contentW = contentRight - QS_CONTENT_X;
    HashMap nickInfo = qsMeasureNickLayout(displayName, namePaint, contentW);
    float nickTopY = ((Float) nickInfo.get("nickTopY")).floatValue();
    float contentBottom = nickTopY - (float) QS_CONTENT_NICK_GAP;
    float minBottom = (float) contentTop + 40f;
    if (contentBottom < minBottom) contentBottom = minBottom;
    float contentH = contentBottom - (float) contentTop;
    HashMap layout = new HashMap();
    layout.put("left", Integer.valueOf(QS_CONTENT_X));
    layout.put("top", Integer.valueOf(contentTop));
    layout.put("right", Integer.valueOf(contentRight));
    layout.put("bottom", Float.valueOf(contentBottom));
    layout.put("contentW", Integer.valueOf(contentW));
    layout.put("contentH", Float.valueOf(contentH));
    layout.put("nickInfo", nickInfo);
    return layout;
}

void qsDrawNick(Canvas canvas, HashMap nickInfo) {
    StaticLayout nickLayout = (StaticLayout) nickInfo.get("nickLayout");
    int nickBaseline = ((Integer) nickInfo.get("nickBaseline")).intValue();
    canvas.save();
    canvas.translate((float) QS_CONTENT_X, (float) QS_NICK_BOTTOM_Y - (float) nickBaseline);
    nickLayout.draw(canvas);
    canvas.restore();
}

boolean qsDrawAvatarLeft(Canvas canvas, String avatarPath) {
    Bitmap avatar = BitmapFactory.decodeFile(avatarPath);
    if (avatar == null) {
        gcaLog("quote_screenshot", "canvas", 214, "头像解码失败 path=" + avatarPath);
        return false;
    }
    avatar = qsEnsureSoftBitmap(avatar);
    Bitmap scaledAvatar = Bitmap.createScaledBitmap(avatar, QS_AVATAR_SIZE, QS_AVATAR_SIZE, true);
    Bitmap gradientMask = qsCreateGradientMask(QS_AVATAR_SIZE, QS_AVATAR_SIZE);
    Bitmap gradientAvatar = qsApplyGradientToBitmap(scaledAvatar, gradientMask);
    canvas.drawBitmap(gradientAvatar, 0, 0, null);
    try { avatar.recycle(); } catch (Throwable ra) {}
    try { scaledAvatar.recycle(); } catch (Throwable rb) {}
    try { gradientMask.recycle(); } catch (Throwable rc) {}
    try { gradientAvatar.recycle(); } catch (Throwable rd) {}
    return true;
}

boolean qsSaveMsgToFile(String outputPath, String avatarPath, String displayName, String text) {
    try {
        String name = qsNormalizeDisplayName(displayName);
        String msg = text;
        if (msg == null || msg.trim().isEmpty() || "null".equalsIgnoreCase(msg.trim())) {
            msg = "空白";
        }

        Paint namePaint = new Paint();
        namePaint.setAntiAlias(true);
        namePaint.setColor(Color.BLACK);
        namePaint.setTextSize(50f);

        Paint msgPaint = new Paint();
        msgPaint.setAntiAlias(true);
        msgPaint.setColor(Color.BLACK);
        msgPaint.setTextSize(50f);

        HashMap contentLayout = qsCalcContentLayout(name, namePaint);
        int contentW = ((Integer) contentLayout.get("contentW")).intValue();
        int contentTop = ((Integer) contentLayout.get("top")).intValue();
        HashMap nickInfo = (HashMap) contentLayout.get("nickInfo");
        float contentH = ((Float) contentLayout.get("contentH")).floatValue();

        Bitmap canvasBitmap = Bitmap.createBitmap(QS_CANVAS_W, QS_CANVAS_H, QS_BITMAP_CFG);
        Canvas canvas = new Canvas(canvasBitmap);
        canvas.drawColor(Color.parseColor("#EDEDED"));

        if (!qsDrawAvatarLeft(canvas, avatarPath)) {
            try { canvasBitmap.recycle(); } catch (Throwable ignored) {}
            return false;
        }

        TextPaint textPaint = new TextPaint(msgPaint);
        int textContentW = contentW - QS_TEXT_LEFT_PAD;
        if (textContentW < 1) textContentW = 1;
        StaticLayout msgLayout = new StaticLayout(
            msg, textPaint, textContentW,
            Layout.Alignment.ALIGN_NORMAL, 1.2f, 0f, false);
        float textOffsetY = (float) contentTop + (contentH - (float) msgLayout.getHeight()) / 2f;
        if (textOffsetY < (float) contentTop) textOffsetY = (float) contentTop;
        canvas.save();
        canvas.translate((float) QS_CONTENT_X + (float) QS_TEXT_LEFT_PAD, textOffsetY);
        msgLayout.draw(canvas);
        canvas.restore();

        qsDrawNick(canvas, nickInfo);

        File outputFile = new File(outputPath);
        File parent = outputFile.getParentFile();
        if (parent != null && !parent.exists()) parent.mkdirs();
        FileOutputStream fos = new FileOutputStream(outputFile);
        canvasBitmap.compress(Bitmap.CompressFormat.PNG, 100, fos);
        fos.flush();
        fos.close();
        try { canvasBitmap.recycle(); } catch (Throwable ce) {}

        gcaLog("quote_screenshot", "canvas", 280, "文本合成完成 size=" + outputFile.length());
        return outputFile.exists() && outputFile.length() > 0;
    } catch (Throwable e) {
        qsLogErr("qsSaveMsgToFile 异常", e);
        return false;
    }
}

/** 右侧内容区等比 contain 嵌入被引图片 */
boolean qsSaveImageQuoteToFile(String outputPath, String avatarPath, String displayName, String contentImgPath) {
    try {
        String name = qsNormalizeDisplayName(displayName);

        Paint namePaint = new Paint();
        namePaint.setAntiAlias(true);
        namePaint.setColor(Color.BLACK);
        namePaint.setTextSize(50f);

        HashMap contentLayout = qsCalcContentLayout(name, namePaint);
        int contentW = ((Integer) contentLayout.get("contentW")).intValue();
        HashMap nickInfo = (HashMap) contentLayout.get("nickInfo");
        float nickTopY = ((Float) nickInfo.get("nickTopY")).floatValue();

        Bitmap canvasBitmap = Bitmap.createBitmap(QS_CANVAS_W, QS_CANVAS_H, QS_BITMAP_CFG);
        Canvas canvas = new Canvas(canvasBitmap);
        canvas.drawColor(Color.parseColor("#EDEDED"));

        if (!qsDrawAvatarLeft(canvas, avatarPath)) {
            try { canvasBitmap.recycle(); } catch (Throwable ignored) {}
            return false;
        }

        Bitmap contentBmp = BitmapFactory.decodeFile(contentImgPath);
        if (contentBmp == null) {
            gcaLog("quote_screenshot", "canvas", 315, "内容图解码失败，回退文案 path=" + contentImgPath);
            try { canvasBitmap.recycle(); } catch (Throwable ignored) {}
            return qsSaveMsgToFile(outputPath, avatarPath, displayName, "[图片]");
        }
        contentBmp = qsEnsureSoftBitmap(contentBmp);

        // 图片贴顶绘制：顶边 QS_IMG_BOX_Y，底边留到昵称上方
        int boxLeft = QS_CONTENT_X + QS_IMG_CONTENT_PAD;
        int boxTop = QS_IMG_BOX_Y;
        int boxW = contentW - QS_IMG_CONTENT_PAD * 2;
        int boxBottom = (int) (nickTopY - (float) QS_CONTENT_NICK_GAP);
        int boxH = boxBottom - boxTop;
        if (boxW < 1) boxW = 1;
        if (boxH < 1) boxH = 1;

        float scale = Math.min((float) boxW / (float) contentBmp.getWidth(),
            (float) boxH / (float) contentBmp.getHeight());
        int drawW = Math.max(1, (int) (contentBmp.getWidth() * scale));
        int drawH = Math.max(1, (int) (contentBmp.getHeight() * scale));
        // 水平居中，垂直贴顶
        float drawX = (float) boxLeft + (boxW - drawW) / 2f;
        float drawY = (float) boxTop;

        Paint bmpPaint = new Paint();
        bmpPaint.setAntiAlias(true);
        bmpPaint.setFilterBitmap(true);
        canvas.drawBitmap(contentBmp,
            new Rect(0, 0, contentBmp.getWidth(), contentBmp.getHeight()),
            new RectF(drawX, drawY, drawX + drawW, drawY + drawH),
            bmpPaint);
        try { contentBmp.recycle(); } catch (Throwable ignored) {}

        qsDrawNick(canvas, nickInfo);

        File outputFile = new File(outputPath);
        File parent = outputFile.getParentFile();
        if (parent != null && !parent.exists()) parent.mkdirs();
        FileOutputStream fos = new FileOutputStream(outputFile);
        canvasBitmap.compress(Bitmap.CompressFormat.PNG, 100, fos);
        fos.flush();
        fos.close();
        try { canvasBitmap.recycle(); } catch (Throwable ce) {}

        gcaLog("quote_screenshot", "canvas", 355, "图片合成完成 size=" + outputFile.length()
            + " drawW=" + drawW + " drawH=" + drawH);
        return outputFile.exists() && outputFile.length() > 0;
    } catch (Throwable e) {
        qsLogErr("qsSaveImageQuoteToFile 异常", e);
        return false;
    }
}

void qsFinishAndSend(long msgId, String talker, String outPath, String avatarTmp, String contentImgTmp) {
    File outFile = new File(outPath);
    if (!outFile.exists() || outFile.length() == 0) {
        gcaLog("quote_screenshot", "send", 368, "msgId=" + msgId + " 合成图不存在 path=" + outPath);
        qsCleanupTmp(new String[]{avatarTmp, outPath, contentImgTmp});
        return;
    }
    try {
        sendImage(talker, outPath);
        gcaLog("quote_screenshot", "send", 374, "msgId=" + msgId + " 发送成功 talker=" + talker);
    } catch (Throwable e) {
        qsLogErr("msgId=" + msgId + " sendImage 异常", e);
    } finally {
        qsCleanupTmp(new String[]{avatarTmp, outPath, contentImgTmp});
    }
}

void qsHandleTextQuote(long msgId, String talker, String avatarTmp, String displayName, String text) {
    final long finalMsgId = msgId;
    final String finalTalker = talker;
    final String finalAvatarTmp = avatarTmp;
    final String finalDisplayName = displayName;
    final String finalText = text;
    final String finalOutPath = cacheDir + "/qs_out_" + msgId + ".png";

    new Thread(new Runnable() {
        public void run() {
            try {
                boolean ok = qsSaveMsgToFile(finalOutPath, finalAvatarTmp, finalDisplayName, finalText);
                if (!ok) {
                    gcaLog("quote_screenshot", "text", 395, "msgId=" + finalMsgId + " 文本合成失败");
                    qsCleanupTmp(new String[]{finalAvatarTmp, finalOutPath});
                    return;
                }
                qsRunOnMain(new Runnable() {
                    public void run() {
                        qsFinishAndSend(finalMsgId, finalTalker, finalOutPath, finalAvatarTmp, null);
                    }
                });
            } catch (Throwable t) {
                qsLogErr("msgId=" + finalMsgId + " 文本合成异常", t);
                qsCleanupTmp(new String[]{finalAvatarTmp, finalOutPath});
            }
        }
    }).start();
}

// ==================== 引用图片下载（仅回调版 downloadImg） ====================

String qsStripGroupContentPrefix(String content) {
    if (content == null) return "";
    String c = content;
    int nl = c.indexOf(":\n");
    if (nl > 0 && nl < 80) {
        String head = c.substring(0, nl);
        if (head.indexOf('@') < 0 && head.indexOf('<') < 0) {
            c = c.substring(nl + 2);
        }
    }
    return c;
}

String qsUnescapeXml(String s) {
    if (s == null || s.isEmpty()) return "";
    String xml = s;
    // 多轮解码，兼容双重转义
    for (int i = 0; i < 3; i++) {
        if (xml.indexOf("&lt;") < 0 && xml.indexOf("&amp;") < 0
            && xml.indexOf("&#") < 0) break;
        xml = xml.replace("&lt;", "<").replace("&gt;", ">")
            .replace("&quot;", "\"").replace("&apos;", "'")
            .replace("&#39;", "'").replace("&#34;", "\"")
            .replace("&amp;", "&");
    }
    return xml;
}

String qsXmlTag(String xml, String tag) {
    if (xml == null || tag == null || tag.isEmpty()) return "";
    try {
        String open = "<" + tag + ">";
        String close = "</" + tag + ">";
        int a = xml.indexOf(open);
        if (a >= 0) {
            a += open.length();
            int b = xml.indexOf(close, a);
            if (b > a) return xml.substring(a, b).trim();
        }
        String attr = tag + "=\"";
        int c = xml.indexOf(attr);
        if (c >= 0) {
            c += attr.length();
            int d = xml.indexOf("\"", c);
            if (d > c) return xml.substring(c, d).trim();
        }
    } catch (Throwable e) {}
    return "";
}

/** 从转义/嵌套 appmsg XML 中取 title（引用别人的引用消息时 content 是内层 XML） */
String qsExtractNestedAppMsgTitle(String rawContent) {
    if (rawContent == null || rawContent.trim().isEmpty()) return "";
    String xml = qsStripGroupContentPrefix(rawContent.trim());
    boolean looksXml = xml.indexOf("&lt;") >= 0 || xml.indexOf("<msg") >= 0
        || xml.indexOf("<appmsg") >= 0 || xml.indexOf("<title") >= 0;
    if (!looksXml) return "";
    xml = qsUnescapeXml(xml);
    // content 已是被引消息正文：取第一个非空 title（可为「语录」，勿跳过）
    int from = 0;
    while (from < xml.length()) {
        int a = xml.indexOf("<title>", from);
        if (a < 0) break;
        a += 7;
        int b = xml.indexOf("</title>", a);
        if (b <= a) break;
        String t = xml.substring(a, b).trim();
        t = qsUnescapeXml(t);
        if (!t.isEmpty()) {
            return t;
        }
        from = b + 8;
    }
    return "";
}

/**
 * 语录右侧展示文案：
 * - 普通文本：直接用 quote.getContent()
 * - 被引本身是引用/appmsg(type 49/57 等)：从 content 内层 XML 取 title（如「试试看」）
 */
String qsResolveQuoteDisplayText(Object quote) {
    String content = "";
    try { content = quote.getContent(); } catch (Throwable e) {}
    if (content == null) content = "";

    String nestedTitle = qsExtractNestedAppMsgTitle(content);
    if (nestedTitle != null && !nestedTitle.isEmpty()) {
        gcaLog("quote_screenshot", "text", 480, "nestedTitle=" + nestedTitle
            + " type=" + quote.getType() + " contentLen=" + content.length());
        return nestedTitle;
    }

    String plain = qsStripGroupContentPrefix(content).trim();
    if (plain.isEmpty()) return "空白";
    // 仍是 XML 但没解析到 title：避免把整段 XML 画上去
    if (plain.indexOf("<msg") >= 0 || plain.indexOf("<appmsg") >= 0 || plain.indexOf("&lt;msg") >= 0) {
        gcaLog("quote_screenshot", "text", 490, "xml without title, fallback [引用消息] type=" + quote.getType());
        return "[引用消息]";
    }
    return plain;
}

int qsParseIntSafe(String s) {
    try {
        if (s == null || s.isEmpty()) return 0;
        return Integer.parseInt(s.trim());
    } catch (Throwable e) {
        return 0;
    }
}

QsLiteImageMsg qsBuildLiteImageMsgFromContent(String rawContent) {
    String xml = qsStripGroupContentPrefix(rawContent);
    if (xml == null || xml.isEmpty()) return null;
    xml = qsUnescapeXml(xml);
    String big = qsXmlTag(xml, "cdnbigimgurl");
    String mid = qsXmlTag(xml, "cdnmidimgurl");
    String thumb = qsXmlTag(xml, "cdnthumburl");
    String md5 = qsXmlTag(xml, "md5");
    String aes = qsXmlTag(xml, "aeskey");
    if ((big == null || big.isEmpty()) && (mid == null || mid.isEmpty()) && (thumb == null || thumb.isEmpty())) {
        return null;
    }
    QsLiteImageMsg lite = new QsLiteImageMsg();
    lite.md5 = md5 != null ? md5 : "";
    lite.bigImgUrl = big != null ? big : "";
    lite.midImgUrl = mid != null ? mid : "";
    lite.thumbUrl = thumb != null ? thumb : "";
    lite.aesKey = aes != null ? aes : "";
    lite.bigLength = qsParseIntSafe(qsXmlTag(xml, "hdlength"));
    lite.midLength = qsParseIntSafe(qsXmlTag(xml, "length"));
    lite.thumbLength = qsParseIntSafe(qsXmlTag(xml, "cdnthumblength"));
    return lite;
}

/** 引用 createtime 可能是秒或毫秒，统一成毫秒 */
long qsNormalizeCreateTimeMs(long t) {
    if (t <= 0L) return 0L;
    if (t < 100000000000L) return t * 1000L;
    return t;
}

/**
 * 按 svrId 在历史里找图片消息。
 * createTimeRaw 已知时：从 createTime 往前 QS_HISTORY_LOOKBACK_SEC 秒起查，缩小扫描范围。
 */
int QS_HISTORY_LOOKBACK_SEC = 8;
int QS_HISTORY_WINDOW_COUNT = 40;
int QS_HISTORY_FALLBACK_COUNT = 80;

Object qsScanHistoryForImage(String talker, long startTime, int count, long svrId) {
    try {
        List history = queryHistoryMsg(talker, startTime, count);
        if (history == null || history.isEmpty()) {
            gcaLog("quote_screenshot", "history", 570, "empty talker=" + talker
                + " svrId=" + svrId + " startTime=" + startTime + " count=" + count);
            return null;
        }
        for (int i = 0; i < history.size(); i++) {
            Object item = history.get(i);
            if (item == null) continue;
            try {
                long sid = item.getMsgSvrId();
                if (sid != svrId) continue;
                if (!item.isImage()) {
                    gcaLog("quote_screenshot", "history", 581, "svrId hit but not image type=" + item.getType());
                    continue;
                }
                Object imageMsg = item.getImageMsg();
                if (imageMsg != null) {
                    gcaLog("quote_screenshot", "history", 586, "hit svrId=" + svrId
                        + " startTime=" + startTime + " idx=" + i + " md5=" + imageMsg.getMd5());
                    return imageMsg;
                }
            } catch (Throwable eItem) {
                gcaLog("quote_screenshot", "history", 591, "item err=" + eItem);
            }
        }
        gcaLog("quote_screenshot", "history", 594, "miss svrId=" + svrId
            + " startTime=" + startTime + " scanned=" + history.size());
    } catch (Throwable e) {
        gcaLog("quote_screenshot", "history", 597, "query err=" + e + " startTime=" + startTime);
    }
    return null;
}

Object qsFindImageMsgFromHistory(String talker, long svrId, long createTimeRaw) {
    if (talker == null || talker.isEmpty() || svrId <= 0L) return null;

    long createMs = qsNormalizeCreateTimeMs(createTimeRaw);
    // 优先：从引用消息时间往前几秒起正序查
    if (createMs > 0L) {
        long startMs = createMs - ((long) QS_HISTORY_LOOKBACK_SEC) * 1000L;
        if (startMs < 1L) startMs = 1L;
        Object hit = qsScanHistoryForImage(talker, startMs, QS_HISTORY_WINDOW_COUNT, svrId);
        if (hit != null) return hit;
        gcaLog("quote_screenshot", "history", 611, "window miss, fallback recent svrId=" + svrId
            + " createMs=" + createMs + " startMs=" + startMs);
    }

    // 回退：最近 N 条
    return qsScanHistoryForImage(talker, 0L, QS_HISTORY_FALLBACK_COUNT, svrId);
}

Object qsResolveQuotedImageMsg(Object quote, String sessionTalker) {
    long svrId = 0L;
    try { svrId = quote.getSvrId(); } catch (Throwable e) {}
    long createTimeRaw = 0L;
    try { createTimeRaw = quote.getCreateTime(); } catch (Throwable e) {}
    String quoteTalker = "";
    try { quoteTalker = quote.getTalker(); } catch (Throwable e) {}

    Object imageMsg = qsFindImageMsgFromHistory(sessionTalker, svrId, createTimeRaw);
    if (imageMsg == null && quoteTalker != null && !quoteTalker.isEmpty()
        && !quoteTalker.equals(sessionTalker)) {
        imageMsg = qsFindImageMsgFromHistory(quoteTalker, svrId, createTimeRaw);
    }
    if (imageMsg != null) {
        gcaLog("quote_screenshot", "resolve", 640, "source=history svrId=" + svrId
            + " createTime=" + createTimeRaw);
        return imageMsg;
    }

    String content = "";
    try { content = quote.getContent(); } catch (Throwable e) {}
    QsLiteImageMsg lite = qsBuildLiteImageMsgFromContent(content);
    if (lite != null) {
        gcaLog("quote_screenshot", "resolve", 533, "source=xml svrId=" + svrId
            + " bigLen=" + (lite.bigImgUrl != null ? lite.bigImgUrl.length() : 0)
            + " midLen=" + (lite.midImgUrl != null ? lite.midImgUrl.length() : 0));
        return lite;
    }
    gcaLog("quote_screenshot", "resolve", 538, "fail svrId=" + svrId + " contentLen="
        + (content != null ? content.length() : 0));
    return null;
}

void qsComposeAndSendImageQuote(long msgId, String talker, String avatarTmp, String displayName, String contentImgPath) {
    final long finalMsgId = msgId;
    final String finalTalker = talker;
    final String finalAvatarTmp = avatarTmp;
    final String finalDisplayName = displayName;
    final String finalContentImg = contentImgPath;
    final String finalOutPath = cacheDir + "/qs_out_" + msgId + ".png";

    new Thread(new Runnable() {
        public void run() {
            try {
                boolean ok = qsSaveImageQuoteToFile(finalOutPath, finalAvatarTmp, finalDisplayName, finalContentImg);
                if (!ok) {
                    gcaLog("quote_screenshot", "image", 556, "msgId=" + finalMsgId + " 图片合成失败");
                    qsCleanupTmp(new String[]{finalAvatarTmp, finalOutPath, finalContentImg});
                    return;
                }
                qsRunOnMain(new Runnable() {
                    public void run() {
                        qsFinishAndSend(finalMsgId, finalTalker, finalOutPath, finalAvatarTmp, finalContentImg);
                    }
                });
            } catch (Throwable t) {
                qsLogErr("msgId=" + finalMsgId + " 图片合成异常", t);
                qsCleanupTmp(new String[]{finalAvatarTmp, finalOutPath, finalContentImg});
            }
        }
    }).start();
}

void qsHandleImageQuote(long msgId, String talker, String avatarTmp, String displayName, Object quote) {
    final long finalMsgId = msgId;
    final String finalTalker = talker;
    final String finalAvatarTmp = avatarTmp;
    final String finalDisplayName = displayName;
    final String imgTmpPath = cacheDir + "/qs_img_" + msgId + ".jpg";

    Object imageMsg = qsResolveQuotedImageMsg(quote, talker);
    if (imageMsg == null) {
        gcaLog("quote_screenshot", "image", 582, "msgId=" + msgId + " 无法解析图片，回退文案");
        qsHandleTextQuote(msgId, talker, avatarTmp, displayName, "[图片]");
        return;
    }

    try {
        File done = new File(imgTmpPath);
        File parent = done.getParentFile();
        if (parent != null && !parent.exists()) parent.mkdirs();

        gcaLog("quote_screenshot", "image", 591, "msgId=" + msgId + " 开始 downloadImg callback -> " + imgTmpPath);
        downloadImg(imageMsg, imgTmpPath, new PluginCallBack.DownloadCallback() {
            public void onSuccess(File file) {
                try {
                    String path = imgTmpPath;
                    if (file != null && file.exists() && file.length() > 0) {
                        path = file.getAbsolutePath();
                    }
                    File f = new File(path);
                    if (!f.exists() || f.length() == 0) {
                        gcaLog("quote_screenshot", "image", 602, "msgId=" + finalMsgId + " onSuccess 文件无效");
                        qsHandleTextQuote(finalMsgId, finalTalker, finalAvatarTmp, finalDisplayName, "[图片]");
                        return;
                    }
                    gcaLog("quote_screenshot", "image", 606, "msgId=" + finalMsgId
                        + " downloadImg onSuccess size=" + f.length() + " path=" + path);
                    qsComposeAndSendImageQuote(finalMsgId, finalTalker, finalAvatarTmp, finalDisplayName, path);
                } catch (Throwable e) {
                    qsLogErr("msgId=" + finalMsgId + " onSuccess 异常", e);
                    qsCleanupTmp(new String[]{finalAvatarTmp, imgTmpPath});
                }
            }
            public void onError(Exception e) {
                gcaLog("quote_screenshot", "image", 616, "msgId=" + finalMsgId + " downloadImg onError: " + e);
                qsCleanupTmp(new String[]{imgTmpPath});
                qsHandleTextQuote(finalMsgId, finalTalker, finalAvatarTmp, finalDisplayName, "[图片]");
            }
        });
    } catch (Throwable e) {
        qsLogErr("msgId=" + msgId + " downloadImg 提交异常", e);
        qsHandleTextQuote(msgId, talker, avatarTmp, displayName, "[图片]");
    }
}

boolean qsIsImageQuoteType(Object quote) {
    try {
        Object t = quote.getType();
        if (t == null) return false;
        return "3".equals(String.valueOf(t).trim());
    } catch (Throwable e) {
        return false;
    }
}

/** 入口：群聊助手 onHandleMsg 已根据开关与范围决定是否调用 */
void quoteScreenshotHandle(Object msgInfoBean) {
    if (msgInfoBean == null) return;
    if (!msgInfoBean.isQuote()) return;

    try {
        var quote = msgInfoBean.getQuoteMsg();
        if (quote == null) {
            gcaLog("quote_screenshot", "handle", 642, "引用数据为空");
            return;
        }

        var title = quote.getTitle();
        if (title == null || !title.equals("语录")) return;

        var talker = msgInfoBean.getTalker();
        var msgId = msgInfoBean.getMsgId();
        var quoteMsgSendTalker = quote.getSendTalker();
        var quoteMsgAvatarUrl = getAvatarUrl(quoteMsgSendTalker, true);
        var quoteMsgDisplayName = quote.getDisplayName();
        boolean isImageQuote = qsIsImageQuoteType(quote);
        long quoteSvrId = 0L;
        try { quoteSvrId = quote.getSvrId(); } catch (Throwable e) {}

        gcaLog("quote_screenshot", "handle", 657, "msgId=" + msgId
            + " type=" + quote.getType()
            + " isImage=" + isImageQuote
            + " svrId=" + quoteSvrId
            + " quoteSendTalker=" + quoteMsgSendTalker
            + " name=" + quoteMsgDisplayName);

        if (quoteMsgAvatarUrl == null || quoteMsgAvatarUrl.equals("")) {
            gcaLog("quote_screenshot", "handle", 665, "msgId=" + msgId + " 头像为空，跳过");
            return;
        }

        String quoteMsgContent = qsResolveQuoteDisplayText(quote);

        final String avatarTmpPath = cacheDir + "/qs_avatar_" + msgId + ".png";
        final long msgIdFinal = msgId;
        final String talkerFinal = talker;
        final String displayNameFinal = quoteMsgDisplayName;
        final String contentFinal = quoteMsgContent;
        final boolean imageFinal = isImageQuote;
        final Object quoteFinal = quote;

        gcaLog("quote_screenshot", "handle", 682, "msgId=" + msgId
            + " displayText=" + quoteMsgContent
            + " 开始下载头像 -> " + avatarTmpPath);

        download(quoteMsgAvatarUrl, avatarTmpPath, null, file -> {
            try {
                if (file == null || !file.exists() || file.length() == 0) {
                    gcaLog("quote_screenshot", "handle", 687, "msgId=" + msgIdFinal + " 头像下载失败");
                    return;
                }
                if (imageFinal) {
                    qsHandleImageQuote(msgIdFinal, talkerFinal, avatarTmpPath, displayNameFinal, quoteFinal);
                } else {
                    qsHandleTextQuote(msgIdFinal, talkerFinal, avatarTmpPath, displayNameFinal, contentFinal);
                }
            } catch (Throwable e) {
                qsLogErr("msgId=" + msgIdFinal + " 头像回调异常", e);
                qsCleanupTmp(new String[]{avatarTmpPath});
            }
        });
    } catch (Throwable e) {
        qsLogErr("handle 异常", e);
    }
}

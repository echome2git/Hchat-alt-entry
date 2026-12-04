package h.fcocr;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.provider.Settings;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

final class License {
    static final int CODE_LEN = 16;
    static final int SIG_LEN = 32;
    static final int TRIAL_HOURS = 3;
    static final String TRIAL = "trial";
    private static final long HOUR_MS = 3600_000L;

    private static boolean notedOldFile;
    private static boolean loggedOk;
    private static boolean loggedExpired;
    private static boolean loggedRollback;

    private License() {}

    static final class Card {
        String code = "";
        String sign = "";
        String canonical = "";
        String payload = "";
    }

    static final class Row {
        String card = "";
        long activatedAt;
        long lastSeen;
    }

    static String deviceCode(Context context) {
        String androidId = androidId(context);
        return codeOf(androidId);
    }

    static String codeOf(String androidId) {
        byte[] hash = sha256((androidId == null ? "" : androidId).getBytes(StandardCharsets.UTF_8));
        return hex(hash).substring(0, CODE_LEN);
    }

    static String showCode(String code) {
        String norm = normalizeHex(code);
        if (norm.length() != CODE_LEN) return norm;
        return norm.substring(0, 4) + "-" + norm.substring(4, 8) + "-"
            + norm.substring(8, 12) + "-" + norm.substring(12, 16);
    }

    static String fixedCanonical(byte[] secret, String code) {
        String norm = normalizeHex(code);
        if (norm.length() != CODE_LEN) return "";
        String payload = "F." + norm;
        return norm + "." + sign(secret, payload);
    }

    static Card parseCard(String raw) {
        String hex = normalizeHex(raw);
        if (hex.length() != CODE_LEN + SIG_LEN) return null;
        Card card = new Card();
        card.code = hex.substring(0, CODE_LEN);
        card.sign = hex.substring(CODE_LEN);
        card.canonical = card.code + "." + card.sign;
        card.payload = "F." + card.code;
        return card;
    }

    static String judge(byte[] secret, String cardText, String deviceCode) {
        if (cardText == null || cardText.trim().length() == 0) return "empty";
        Card card = parseCard(cardText);
        if (card == null) return "bad";
        String device = normalizeHex(deviceCode);
        if (!card.code.equals(device)) return "device";
        if (!eq(card.sign, sign(secret, card.payload))) return "bad";
        return "ok";
    }

    static String trialJudge(long nowMillis, long activatedAt, long lastSeen) {
        if (activatedAt <= 0) return "bad";
        long effective = Math.max(nowMillis, lastSeen);
        if (effective >= activatedAt + TRIAL_HOURS * HOUR_MS) return "expired";
        return "ok";
    }

    static boolean activated(Context context) {
        noteOldFile(context);
        Row row = read(context);
        long now = System.currentTimeMillis();
        String device = deviceCode(context);
        if (row == null) {
            if (!remember(context, TRIAL, now, now)) return false;
            FcLog.i("开始试用 device=" + showCode(device) + " hours=" + TRIAL_HOURS + " expire=" + stamp(now + TRIAL_HOURS * HOUR_MS));
            loggedOk = true;
            return true;
        }
        if (TRIAL.equals(row.card)) return trialOpen(context, row, device, now);
        return permanentOpen(context, row, device, now);
    }

    static String activate(Context context, String cardText) {
        noteOldFile(context);
        String device = deviceCode(context);
        String why = judge(secret(context), cardText, device);
        if ("empty".equals(why)) {
            FcLog.i("卡密为空 device=" + showCode(device));
            return "请填写卡密";
        }
        if ("device".equals(why)) {
            String hex = normalizeHex(cardText);
            String cardDevice = hex.length() >= CODE_LEN ? hex.substring(0, CODE_LEN) : hex;
            FcLog.i("设备不匹配 device=" + showCode(device) + " cardDevice=" + showCode(cardDevice));
            return "这张卡密不是这台设备的";
        }
        Card card = parseCard(cardText);
        if (!"ok".equals(why) || card == null) {
            FcLog.i("签名失败 device=" + showCode(device));
            return "卡密无效";
        }
        long now = System.currentTimeMillis();
        if (!remember(context, card.canonical, now, now)) return "保存失败";
        loggedOk = false;
        loggedExpired = false;
        FcLog.i("激活成功 device=" + showCode(device) + " kind=fixed");
        return "";
    }

    static String successText(Context context) {
        return "已激活";
    }

    static String savedStatus(Context context) {
        Row row = read(context);
        if (row == null || !TRIAL.equals(row.card)) return "";
        long now = System.currentTimeMillis();
        if (!"expired".equals(trialJudge(now, row.activatedAt, row.lastSeen))) return "";
        return "试用已于 " + stamp(row.activatedAt + TRIAL_HOURS * HOUR_MS) + " 结束，请填写永久卡密";
    }

    static String barText(Context context) {
        Row row = read(context);
        if (row == null || !TRIAL.equals(row.card)) return "";
        return "试用至 " + stamp(row.activatedAt + TRIAL_HOURS * HOUR_MS);
    }

    private static boolean trialOpen(Context context, Row row, String device, long now) {
        String why = trialJudge(now, row.activatedAt, row.lastSeen);
        if (!"ok".equals(why)) {
            if (!loggedExpired) {
                loggedExpired = true;
                FcLog.i("试用已结束 device=" + showCode(device)
                    + " hours=" + TRIAL_HOURS
                    + " expire=" + stamp(row.activatedAt + TRIAL_HOURS * HOUR_MS)
                    + " now=" + stamp(now)
                    + " lastSeen=" + stamp(row.lastSeen));
            }
            return false;
        }
        noteClock(device, now, row.lastSeen);
        if (now > row.lastSeen) remember(context, row.card, row.activatedAt, now);
        if (!loggedOk) {
            loggedOk = true;
            FcLog.i("试用有效 device=" + showCode(device) + " hours=" + TRIAL_HOURS + " expire=" + stamp(row.activatedAt + TRIAL_HOURS * HOUR_MS));
        }
        return true;
    }

    private static boolean permanentOpen(Context context, Row row, String device, long now) {
        String why = judge(secret(context), row.card, device);
        if (!"ok".equals(why)) {
            FcLog.i("本地卡密无效 reason=" + why + " device=" + showCode(device));
            return false;
        }
        noteClock(device, now, row.lastSeen);
        if (now > row.lastSeen) remember(context, row.card, row.activatedAt, now);
        if (!loggedOk) {
            loggedOk = true;
            FcLog.i("卡密有效 device=" + showCode(device) + " kind=fixed");
        }
        return true;
    }

    private static void noteClock(String device, long now, long lastSeen) {
        if (now + 120_000L < lastSeen && !loggedRollback) {
            loggedRollback = true;
            FcLog.i("时间回拨 device=" + showCode(device) + " now=" + stamp(now) + " lastSeen=" + stamp(lastSeen));
        }
    }

    static boolean enter(android.app.Activity activity) {
        if (activated(activity)) return true;
        FcLog.i("未激活，打开激活页 from=" + activity.getClass().getSimpleName());
        android.content.Intent intent = new android.content.Intent(activity, LicenseActivity.class);
        intent.addFlags(android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP | android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP);
        activity.startActivity(intent);
        activity.finish();
        return false;
    }

    static String sign(byte[] secret, String payload) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret == null ? new byte[0] : secret, "HmacSHA256"));
            byte[] out = mac.doFinal((payload == null ? "" : payload).getBytes(StandardCharsets.UTF_8));
            return hex(out).substring(0, SIG_LEN);
        } catch (Throwable e) {
            FcLog.err("计算卡密签名失败", e);
            return "";
        }
    }

    static String normalizeHex(String raw) {
        if (raw == null) return "";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if (c >= 'a' && c <= 'f') c = (char) (c - 32);
            if ((c >= '0' && c <= '9') || (c >= 'A' && c <= 'F')) sb.append(c);
        }
        return sb.toString();
    }

    private static boolean remember(Context context, String canonical, long activatedAt, long lastSeen) {
        try {
            SQLiteDatabase db = AppDb.open(context).getWritableDatabase();
            ContentValues values = new ContentValues();
            values.put("id", 1);
            values.put("card", canonical);
            values.put("activated_at", activatedAt);
            values.put("last_seen", lastSeen);
            db.insertWithOnConflict("license", null, values, SQLiteDatabase.CONFLICT_REPLACE);
            return true;
        } catch (Throwable e) {
            FcLog.err("保存卡密失败", e);
            return false;
        }
    }

    private static Row read(Context context) {
        Cursor cursor = null;
        try {
            SQLiteDatabase db = AppDb.open(context).getWritableDatabase();
            cursor = db.rawQuery("SELECT card, activated_at, last_seen FROM license WHERE id=1", null);
            if (!cursor.moveToFirst()) return null;
            Row row = new Row();
            row.card = cursor.getString(0);
            row.activatedAt = cursor.getLong(1);
            row.lastSeen = cursor.getLong(2);
            return row;
        } catch (Throwable e) {
            FcLog.err("读取卡密失败", e);
            return null;
        } finally {
            if (cursor != null) cursor.close();
        }
    }

    private static void noteOldFile(Context context) {
        if (notedOldFile) return;
        notedOldFile = true;
        File old = new File(context.getApplicationContext().getFilesDir(), "license.bin");
        if (old.isFile()) {
            FcLog.i("忽略旧卡密文件 path=" + old.getAbsolutePath() + " len=" + old.length());
        }
    }

    private static String androidId(Context context) {
        String androidId = "";
        try {
            androidId = Settings.Secure.getString(context.getContentResolver(), Settings.Secure.ANDROID_ID);
        } catch (Throwable e) {
            FcLog.err("读取设备号失败", e);
        }
        return androidId == null ? "" : androidId;
    }

    private static byte[] secret(Context context) {
        InputStream in = null;
        try {
            in = context.getApplicationContext().getAssets().open("license_secret.txt");
            ByteArrayOutputStream buf = new ByteArrayOutputStream();
            byte[] tmp = new byte[128];
            int n;
            while ((n = in.read(tmp)) > 0) buf.write(tmp, 0, n);
            String text = new String(buf.toByteArray(), StandardCharsets.UTF_8).trim();
            return decodeHex(text);
        } catch (Throwable e) {
            FcLog.err("读取验签密钥失败", e);
            return new byte[32];
        } finally {
            try {
                if (in != null) in.close();
            } catch (Throwable e) {
                FcLog.i("关闭密钥文件失败 err=" + e);
            }
        }
    }

    private static String stamp(long millis) {
        if (millis <= 0) return "-";
        return new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.CHINA).format(new Date(millis));
    }

    private static boolean eq(String a, String b) {
        if (a == null || b == null || a.length() != b.length()) return false;
        int diff = 0;
        for (int i = 0; i < a.length(); i++) diff |= a.charAt(i) ^ b.charAt(i);
        return diff == 0;
    }

    private static byte[] sha256(byte[] data) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(data);
        } catch (Throwable e) {
            FcLog.err("SHA-256 失败", e);
            return new byte[32];
        }
    }

    private static String hex(byte[] data) {
        char[] digits = "0123456789ABCDEF".toCharArray();
        StringBuilder sb = new StringBuilder(data.length * 2);
        for (int i = 0; i < data.length; i++) {
            int v = data[i] & 0xff;
            sb.append(digits[v >>> 4]);
            sb.append(digits[v & 0x0f]);
        }
        return sb.toString();
    }

    static byte[] decodeHex(String text) {
        String hex = normalizeHex(text);
        if ((hex.length() & 1) == 1) hex = "0" + hex;
        byte[] out = new byte[hex.length() / 2];
        for (int i = 0; i < out.length; i++) {
            out[i] = (byte) Integer.parseInt(hex.substring(i * 2, i * 2 + 2), 16);
        }
        return out;
    }
}

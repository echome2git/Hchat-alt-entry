import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import org.json.JSONArray;
import org.json.JSONObject;

// 云函数调用。签名和客户端凭证与页面里的 uniCloud 客户端一致，用户登录态单独保存。

String TK_SPACE = "env-00jy6ghz9cbt";
String TK_APP = "2021006167672446";
String TK_ACCESS = "LXWtx1MdsyBcirni";
String TK_SECRET = "3sih3FZn7c8oRGT9";
String TK_ENDPOINT = "https://env-00jy6ghz9cbt.api-hz.cloudbasefunction.cn";
String TK_ROUTER = "shopping-uni-cloud-router";
String TK_UNI_ID = "uni-id-co";
String TK_HOST = "https://1278.liaowenhui.top";
String TK_OAUTH_APP = "wxe25c2c41415348bb";
String TK_REDIRECT = "https://1278.liaowenhui.top/#/pages/wxlogin/wxlogin";

String tkHex(byte[] data) {
    char[] hex = "0123456789abcdef".toCharArray();
    char[] out = new char[data.length * 2];
    for (int i = 0; i < data.length; i++) {
        int v = data[i] & 255;
        out[i * 2] = hex[v >>> 4];
        out[i * 2 + 1] = hex[v & 15];
    }
    return new String(out);
}

String tkSha256(String s) throws Exception {
    MessageDigest md = MessageDigest.getInstance("SHA-256");
    return tkHex(md.digest(s.getBytes("UTF-8")));
}

String tkHmac(String data, String key) throws Exception {
    Mac mac = Mac.getInstance("HmacSHA256");
    mac.init(new SecretKeySpec(key.getBytes("UTF-8"), "HmacSHA256"));
    return tkHex(mac.doFinal(data.getBytes("UTF-8")));
}

String tkHeader(String name, String functionName, String timestamp) {
    if ("x-client-timestamp".equals(name) || "x-from-instance-id".equals(name)) return timestamp;
    if ("x-from-app-id".equals(name)) return TK_APP;
    if ("x-from-env-id".equals(name) || "x-to-env-id".equals(name)) return TK_SPACE;
    if ("x-from-function-name".equals(name) || "x-to-function-name".equals(name)) return functionName;
    return "";
}

String tkAuthorization(String functionName, String timestamp, String body) throws Exception {
    String[] keys = new String[] {
        "x-client-timestamp",
        "x-from-app-id",
        "x-from-env-id",
        "x-from-function-name",
        "x-from-instance-id",
        "x-to-env-id",
        "x-to-function-name"
    };
    StringBuilder block = new StringBuilder();
    StringBuilder names = new StringBuilder();
    for (int i = 0; i < keys.length; i++) {
        if (i > 0) names.append(";");
        names.append(keys[i]);
        block.append(keys[i]).append(":").append(tkHeader(keys[i], functionName, timestamp)).append("\n");
    }
    String signed = names.toString();
    String canonical = "POST\n/functions/invokeFunction\n\n" + block.toString() + "\n" + signed + "\n" + tkSha256(body) + "\n";
    String toSign = "HMAC-SHA256\n" + timestamp + "\n" + tkSha256(canonical) + "\n";
    String sig = tkHmac(toSign, TK_SECRET);
    return "HMAC-SHA256 Credential=" + TK_ACCESS + ", SignedHeaders=" + signed + ", Signature=" + sig;
}

JSONObject tkClient() {
    JSONObject o = new JSONObject();
    try {
        o.put("PLATFORM", "web");
        o.put("OS", "android");
        o.put("APPID", "__UNI__6D7061B");
        o.put("uniPlatform", "web");
        o.put("locale", "zh-Hans");
        o.put("LOCALE", "zh-Hans");
    } catch (Throwable e) {
        tkLog("api.java", "client", 92, "err=" + e);
    }
    return o;
}

String tkReadStream(InputStream is) throws Exception {
    if (is == null) return "";
    BufferedReader reader = null;
    try {
        reader = new BufferedReader(new InputStreamReader(is, "UTF-8"));
        StringBuilder sb = new StringBuilder();
        String line;
        while ((line = reader.readLine()) != null) sb.append(line).append("\n");
        return sb.toString();
    } finally {
        try { reader.close(); } catch (Throwable e) {}
        try { is.close(); } catch (Throwable e) {}
    }
}

JSONObject tkPost(String functionName, JSONObject payload) throws Exception {
    String body = payload == null ? "{}" : payload.toString();
    String timestamp = String.valueOf(System.currentTimeMillis());
    String rid = java.util.UUID.randomUUID().toString();
    String auth = tkAuthorization(functionName, timestamp, body);
    HttpURLConnection conn = null;
    try {
        conn = (HttpURLConnection) new URL(TK_ENDPOINT + "/functions/invokeFunction").openConnection();
        conn.setRequestMethod("POST");
        conn.setConnectTimeout(15000);
        conn.setReadTimeout(20000);
        conn.setDoOutput(true);
        conn.setUseCaches(false);
        conn.setRequestProperty("Content-Type", "application/json");
        conn.setRequestProperty("User-Agent", "Mozilla/5.0 MicroMessenger/8.0.78");
        conn.setRequestProperty("Origin", TK_HOST);
        conn.setRequestProperty("Referer", TK_HOST + "/");
        conn.setRequestProperty("x-request-id", rid);
        conn.setRequestProperty("x-trace-id", rid);
        conn.setRequestProperty("x-alipay-callid", rid);
        conn.setRequestProperty("x-alipay-source", "client");
        conn.setRequestProperty("Authorization", auth);
        String[] keys = new String[] {
            "x-client-timestamp", "x-from-app-id", "x-from-env-id", "x-from-function-name",
            "x-from-instance-id", "x-to-env-id", "x-to-function-name"
        };
        for (int i = 0; i < keys.length; i++) {
            conn.setRequestProperty(keys[i], tkHeader(keys[i], functionName, timestamp));
        }
        OutputStream os = conn.getOutputStream();
        os.write(body.getBytes("UTF-8"));
        os.flush();
        os.close();
        int code = conn.getResponseCode();
        InputStream is;
        try {
            is = code >= 400 ? conn.getErrorStream() : conn.getInputStream();
        } catch (Throwable e) {
            is = conn.getErrorStream();
        }
        String text = tkReadStream(is);
        tkLog("api.java", "post", 153, "fn=" + functionName + " http=" + code + " bodyLen=" + text.length());
        if (code >= 400) {
            throw new Exception("http " + code + " " + tkCompact(text).substring(0, Math.min(180, tkCompact(text).length())));
        }
        if (tkTrim(text).length() == 0) return new JSONObject();
        return new JSONObject(text);
    } finally {
        if (conn != null) try { conn.disconnect(); } catch (Throwable e) {}
    }
}

JSONObject tkRouter(String action, JSONObject data) throws Exception {
    JSONObject body = new JSONObject();
    body.put("action", action);
    body.put("data", data == null ? new JSONObject() : data);
    body.put("clientInfo", tkClient());
    String token = tkToken();
    if (token.length() > 0) body.put("uniIdToken", token);
    return tkPost(TK_ROUTER, body);
}

String tkPickToken(JSONObject o) {
    if (o == null) return "";
    JSONObject neu = o.optJSONObject("newToken");
    if (neu != null) {
        String t = tkTrim(neu.optString("token", ""));
        if (t.length() > 0) return t;
    }
    String t = tkTrim(o.optString("token", ""));
    if (t.indexOf(".") > 0) return t;
    JSONObject result = o.optJSONObject("result");
    if (result != null) {
        String nested = tkPickToken(result);
        if (nested.length() > 0) return nested;
    }
    return "";
}

long tkPickExpired(JSONObject o) {
    if (o == null) return 0L;
    JSONObject neu = o.optJSONObject("newToken");
    if (neu != null && neu.has("tokenExpired")) return neu.optLong("tokenExpired", 0L);
    if (o.has("tokenExpired")) return o.optLong("tokenExpired", 0L);
    JSONObject result = o.optJSONObject("result");
    if (result != null) return tkPickExpired(result);
    return 0L;
}

boolean tkErrOk(JSONObject o) {
    if (o == null) return false;
    if (!o.has("errCode")) return tkPickToken(o).length() > 0;
    String s = String.valueOf(o.opt("errCode"));
    return "0".equals(s);
}

String tkLoginByCode(String code) throws Exception {
    String c = tkTrim(code);
    if (c.length() == 0) throw new Exception("授权码为空");
    JSONObject arg = new JSONObject();
    arg.put("code", c);
    JSONArray params = new JSONArray();
    params.put(arg);
    JSONObject body = new JSONObject();
    body.put("method", "loginByWeixin");
    body.put("params", params);
    body.put("clientInfo", tkClient());
    tkLog("api.java", "loginByCode", 219, "开始换取登录态 codeLen=" + c.length());
    JSONObject res = tkPost(TK_UNI_ID, body);
    if (!tkErrOk(res)) {
        String err = res.optString("errMsg", res.optString("message", "授权失败"));
        tkLog("api.java", "loginByCode", 223, "失败 errCode=" + res.opt("errCode") + " msg=" + tkCompact(err));
        throw new Exception(tkCompact(err));
    }
    String token = tkPickToken(res);
    if (token.length() == 0) {
        tkLog("api.java", "loginByCode", 228, "返回里没有 token");
        throw new Exception("授权成功但没有返回登录态");
    }
    long expired = tkPickExpired(res);
    String uid = tkTrim(res.optString("uid", ""));
    tkSaveSession(token, expired, uid, "");
    try {
        JSONObject user = tkRouter("user/login", new JSONObject());
        if (user.optInt("code", 0) == 200) {
            JSONObject data = user.optJSONObject("data");
            if (data != null) {
                String nick = tkTrim(data.optString("nickName", ""));
                if (nick.length() == 0) nick = tkTrim(data.optString("name", ""));
                String uid2 = tkTrim(data.optString("uid", ""));
                if (uid2.length() == 0) uid2 = uid;
                tkSaveSession(token, expired, uid2, nick);
            }
        } else {
            tkLog("api.java", "loginByCode", 246, "user/login code=" + user.opt("code") + " msg=" + tkCompact(user.optString("message", "")));
        }
    } catch (Throwable e) {
        tkLog("api.java", "loginByCode", 249, "user/login err=" + e);
    }
    tkLog("api.java", "loginByCode", 251, "登录完成 nick=" + tkNick());
    return tkNick().length() > 0 ? tkNick() : "已登录";
}

String tkAdoptPageToken(String token) throws Exception {
    String t = tkTrim(token);
    if (t.length() == 0) throw new Exception("页面登录态为空");
    tkLog("api.java", "adopt", 258, "读取页面登录态 tokenLen=" + t.length());
    tkSaveSession(t, 0L, "", "");
    JSONObject user = tkRouter("user/login", new JSONObject());
    int code = user.optInt("code", 0);
    if (code != 200) {
        tkClearSession();
        String msg = tkCompact(user.optString("message", "登录态无效"));
        tkLog("api.java", "adopt", 265, "user/login code=" + code + " msg=" + msg);
        throw new Exception(msg.length() > 0 ? msg : "登录态无效");
    }
    JSONObject data = user.optJSONObject("data");
    String nick = "";
    String uid = "";
    if (data != null) {
        nick = tkTrim(data.optString("nickName", ""));
        if (nick.length() == 0) nick = tkTrim(data.optString("name", ""));
        uid = tkTrim(data.optString("uid", ""));
    }
    tkSaveSession(t, 0L, uid, nick);
    tkLog("api.java", "adopt", 277, "登录完成 nick=" + nick + " uid=" + uid);
    return nick.length() > 0 ? nick : "已登录";
}

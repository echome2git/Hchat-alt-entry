// 赚客吧线报 — HTTP（手动跟随重定向，对齐 WA 行为）

import java.io.*;
import java.net.*;

int IXBK_HTTP_CONNECT_MS = 10000;
int IXBK_HTTP_READ_MS = 15000;
int IXBK_HTTP_MAX_REDIRECTS = 5;

void ixbkHttpLog(int line, String msg) {
    try {
        if (!isIxbkLogEnabled()) return;
    } catch (Throwable ignored) {}
    log("[赚客吧线报][http] t=" + System.currentTimeMillis() + " line=" + line + " " + msg);
}

String ixbkBodyPreview(String body, int maxLen) {
    if (body == null) return "(null)";
    String s = body.replaceAll("\\s+", " ").trim();
    if (s.isEmpty()) return "(empty)";
    if (s.length() <= maxLen) return s;
    return s.substring(0, maxLen) + "...";
}

String ixbkResolveRedirectUrl(String baseUrl, String location) throws Exception {
    if (location == null) return null;
    String loc = location.trim();
    if (loc.isEmpty()) return null;
    if (loc.startsWith("http://") || loc.startsWith("https://")) return loc;
    return new URL(new URL(baseUrl), loc).toString();
}

void ixbkHttpCloseQuiet(InputStream is, BufferedReader reader, HttpURLConnection conn) {
    if (reader != null) try { reader.close(); } catch (Throwable ignored) {}
    if (is != null) try { is.close(); } catch (Throwable ignored) {}
    if (conn != null) try { conn.disconnect(); } catch (Throwable ignored) {}
}

String ixbkHttpReadBody(HttpURLConnection conn) throws Exception {
    InputStream is = null;
    BufferedReader reader = null;
    try {
        try {
            is = conn.getInputStream();
        } catch (Throwable ee) {
            is = conn.getErrorStream();
        }
        StringBuilder sb = new StringBuilder();
        if (is != null) {
            reader = new BufferedReader(new InputStreamReader(is, "UTF-8"));
            String line;
            while ((line = reader.readLine()) != null) {
                sb.append(line);
            }
        }
        return sb.toString();
    } finally {
        ixbkHttpCloseQuiet(is, reader, null);
    }
}

/** 同步 GET：手动跟随 301/302/307/308，返回 String[]{最终状态码, 响应体} */
String[] ixbkHttpGetSync(String url, int connectMs, int readMs) throws Exception {
    String currentUrl = url;
    for (int hop = 0; hop <= IXBK_HTTP_MAX_REDIRECTS; hop++) {
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(currentUrl).openConnection();
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(connectMs);
            conn.setReadTimeout(readMs);
            conn.setInstanceFollowRedirects(false);
            conn.setUseCaches(false);
            conn.setRequestProperty("Accept", "application/json,*/*");
            conn.setRequestProperty("User-Agent", "Hchat-Plugin/ixbk/1.0");
            conn.connect();
            int respCode = conn.getResponseCode();
            if (respCode == 301 || respCode == 302 || respCode == 303 || respCode == 307 || respCode == 308) {
                String location = conn.getHeaderField("Location");
                if (location == null) location = conn.getHeaderField("location");
                String nextUrl = ixbkResolveRedirectUrl(currentUrl, location);
                ixbkHttpLog(79, "redirect hop=" + hop + " code=" + respCode + " from=" + currentUrl
                    + " location=" + (location != null ? location : "(null)")
                    + " next=" + (nextUrl != null ? nextUrl : "(unresolved)"));
                ixbkHttpCloseQuiet(null, null, conn);
                conn = null;
                if (nextUrl == null || nextUrl.isEmpty()) {
                    return new String[] { String.valueOf(respCode), "" };
                }
                if (hop >= IXBK_HTTP_MAX_REDIRECTS) {
                    ixbkHttpLog(88, "redirect 超过最大次数 max=" + IXBK_HTTP_MAX_REDIRECTS + " last=" + nextUrl);
                    return new String[] { String.valueOf(respCode), "" };
                }
                currentUrl = nextUrl;
                continue;
            }
            String body = ixbkHttpReadBody(conn);
            if (hop > 0) {
                ixbkHttpLog(96, "redirect done hops=" + hop + " finalCode=" + respCode + " url=" + currentUrl
                    + " bodyLen=" + (body != null ? body.length() : 0));
            }
            return new String[] { String.valueOf(respCode), body != null ? body : "" };
        } finally {
            if (conn != null) ixbkHttpCloseQuiet(null, null, conn);
        }
    }
    return new String[] { "0", "" };
}

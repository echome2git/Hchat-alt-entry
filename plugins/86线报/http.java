// 86线报 — HTTP 同步 GET（手动跟随重定向）

import java.io.*;
import java.net.*;

int XB_HTTP_CONNECT_MS = 10000;
int XB_HTTP_READ_MS = 15000;
int XB_HTTP_MAX_REDIRECTS = 5;

String xbHttpUa() {
    return "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36";
}

String xbBodyPreview(String body, int maxLen) {
    if (body == null) return "(null)";
    String s = body.replaceAll("\\s+", " ").trim();
    if (s.isEmpty()) return "(empty)";
    if (s.length() <= maxLen) return s;
    return s.substring(0, maxLen) + "...";
}

String xbResolveRedirectUrl(String baseUrl, String location) throws Exception {
    if (location == null) return null;
    String loc = location.trim();
    if (loc.isEmpty()) return null;
    if (loc.startsWith("http://") || loc.startsWith("https://")) return loc;
    return new URL(new URL(baseUrl), loc).toString();
}

void xbHttpCloseQuiet(InputStream is, BufferedReader reader, HttpURLConnection conn) {
    if (reader != null) try { reader.close(); } catch (Throwable ignored) {}
    if (is != null) try { is.close(); } catch (Throwable ignored) {}
    if (conn != null) try { conn.disconnect(); } catch (Throwable ignored) {}
}

String xbHttpReadBody(HttpURLConnection conn) throws Exception {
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
                sb.append(line).append("\n");
            }
        }
        return sb.toString();
    } finally {
        xbHttpCloseQuiet(is, reader, null);
    }
}

/** 同步 GET：手动跟随 301/302/307/308，返回 String[]{最终状态码, 响应体, 最终URL} */
String[] xbHttpGetSync(String url, int connectMs, int readMs) throws Exception {
    String currentUrl = url;
    for (int hop = 0; hop <= XB_HTTP_MAX_REDIRECTS; hop++) {
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(currentUrl).openConnection();
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(connectMs);
            conn.setReadTimeout(readMs);
            conn.setInstanceFollowRedirects(false);
            conn.setUseCaches(false);
            conn.setRequestProperty("Accept", "text/html,application/xhtml+xml,*/*");
            conn.setRequestProperty("User-Agent", xbHttpUa());
            conn.connect();
            int respCode = conn.getResponseCode();
            if (respCode == 301 || respCode == 302 || respCode == 303 || respCode == 307 || respCode == 308) {
                String location = conn.getHeaderField("Location");
                if (location == null) location = conn.getHeaderField("location");
                String nextUrl = xbResolveRedirectUrl(currentUrl, location);
                xbLog("http", 79, "redirect hop=" + hop + " code=" + respCode + " from=" + currentUrl
                        + " location=" + (location != null ? location : "(null)")
                        + " next=" + (nextUrl != null ? nextUrl : "(unresolved)"));
                xbHttpCloseQuiet(null, null, conn);
                conn = null;
                if (nextUrl == null || nextUrl.isEmpty()) {
                    return new String[] { String.valueOf(respCode), "", currentUrl };
                }
                if (hop >= XB_HTTP_MAX_REDIRECTS) {
                    xbLog("http", 88, "redirect 超过最大次数 max=" + XB_HTTP_MAX_REDIRECTS + " last=" + nextUrl);
                    return new String[] { String.valueOf(respCode), "", nextUrl };
                }
                currentUrl = nextUrl;
                continue;
            }
            String body = xbHttpReadBody(conn);
            xbLog("http", 95, "done hops=" + hop + " code=" + respCode + " url=" + currentUrl
                    + " bodyLen=" + (body != null ? body.length() : 0));
            return new String[] { String.valueOf(respCode), body != null ? body : "", currentUrl };
        } finally {
            if (conn != null) xbHttpCloseQuiet(null, null, conn);
        }
    }
    return new String[] { "0", "", currentUrl != null ? currentUrl : "" };
}

String[] xbHttpGetSyncDefault(String url) throws Exception {
    return xbHttpGetSync(url, XB_HTTP_CONNECT_MS, XB_HTTP_READ_MS);
}

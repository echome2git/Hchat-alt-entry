// ==================== HTTP Util ====================

import java.net.URL;
import java.net.HttpURLConnection;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.BufferedReader;

int HTTP_CONNECT_TIMEOUT_MS = 10000;
int HTTP_READ_TIMEOUT_MS = 15000;

/** 同步 GET：返回 String[]{respCode, respBody}；网络/IO 异常向上抛出 */
String[] httpGetSync(String url, int connectTimeoutMs, int readTimeoutMs) throws Exception {
    HttpURLConnection conn = null;
    InputStream is = null;
    BufferedReader reader = null;
    try {
        URL u = new URL(url);
        conn = (HttpURLConnection) u.openConnection();
        conn.setRequestMethod("GET");
        conn.setConnectTimeout(connectTimeoutMs);
        conn.setReadTimeout(readTimeoutMs);
        conn.setInstanceFollowRedirects(true);
        conn.setUseCaches(false);
        conn.setRequestProperty("Accept", "*/*");
        conn.setRequestProperty("User-Agent", "WAuxiliary-Plugin/1.0");
        conn.connect();
        int respCode = conn.getResponseCode();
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
        return new String[] { String.valueOf(respCode), sb.toString() };
    } finally {
        if (reader != null) try { reader.close(); } catch (Throwable ignored) {}
        if (is != null) try { is.close(); } catch (Throwable ignored) {}
        if (conn != null) try { conn.disconnect(); } catch (Throwable ignored) {}
    }
}

/** 同步 GET（使用默认超时） */
String[] httpGetSyncDefault(String url) throws Exception {
    return httpGetSync(url, HTTP_CONNECT_TIMEOUT_MS, HTTP_READ_TIMEOUT_MS);
}

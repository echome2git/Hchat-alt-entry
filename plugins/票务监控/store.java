import java.io.FileOutputStream;

// 登录态和日志。登录态是授权接口返回的，不是抓包粘贴的 token。

String TK_PREFIX = "tk_";
Object tkLock = new Object();
int TK_LOG_MAX = 512 * 1024;

String tkKey(String key) {
    return TK_PREFIX + key;
}

String tkTrim(String s) {
    if (s == null) return "";
    return s.trim();
}

String tkCompact(String s) {
    if (s == null) return "";
    return s.replaceAll("\\s+", " ").trim();
}

void tkLog(String file, String action, int line, String detail) {
    StringBuilder sb = new StringBuilder();
    sb.append("[票务监控]");
    if (file != null && file.length() > 0) sb.append("[").append(file).append("]");
    if (action != null && action.length() > 0) sb.append("[").append(action).append("]");
    sb.append(" t=").append(System.currentTimeMillis());
    sb.append(" line=").append(line);
    if (detail != null && detail.length() > 0) sb.append(" ").append(detail);
    String text = sb.toString();
    try {
        log(text);
    } catch (Throwable e) {
    }
    synchronized (tkLock) {
        FileOutputStream fos = null;
        try {
            File f = new File(pluginDir, "log.txt");
            if (f.exists() && f.length() > TK_LOG_MAX) {
                File bak = new File(pluginDir, "log.prev.txt");
                if (bak.exists()) bak.delete();
                f.renameTo(bak);
                f = new File(pluginDir, "log.txt");
            }
            fos = new FileOutputStream(f, true);
            fos.write((text + "\n").getBytes("UTF-8"));
        } catch (Throwable e) {
        } finally {
            if (fos != null) try { fos.close(); } catch (Throwable e) {}
        }
    }
}

String tkToken() {
    return tkTrim(getString(tkKey("token"), ""));
}

long tkTokenExpired() {
    return getLong(tkKey("token_expired"), 0L);
}

String tkUid() {
    return tkTrim(getString(tkKey("uid"), ""));
}

String tkNick() {
    return tkTrim(getString(tkKey("nick"), ""));
}

void tkSaveSession(String token, long expired, String uid, String nick) {
    putString(tkKey("token"), token == null ? "" : token);
    putLong(tkKey("token_expired"), expired);
    putString(tkKey("uid"), uid == null ? "" : uid);
    putString(tkKey("nick"), nick == null ? "" : nick);
    tkLog("store.java", "saveSession", 76, "uid=" + tkTrim(uid) + " nick=" + tkTrim(nick)
            + " tokenLen=" + (token == null ? 0 : token.length()) + " expired=" + expired);
}

void tkClearSession() {
    String uid = tkUid();
    putString(tkKey("token"), "");
    putLong(tkKey("token_expired"), 0L);
    putString(tkKey("uid"), "");
    putString(tkKey("nick"), "");
    tkLog("store.java", "clearSession", 86, "已清除登录态 uid=" + uid);
}

String tkLoginText() {
    if (tkToken().length() == 0) return "未登录。点「微信授权登录」。";
    String nick = tkNick();
    if (nick.length() == 0) nick = tkUid();
    if (nick.length() == 0) nick = "已登录";
    return "已登录：" + nick + "。点「发到文件传输助手」后，把那条消息粘贴到电脑脚本。";
}

import java.io.FileInputStream;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.util.ArrayList;

import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLDecoder;
import java.net.URLEncoder;

import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

// 已授权页面会把登录态写进网页存储。插件打开这个页面后读出来，不再拦跳转、不再抢授权码。

boolean tkAuthWaiting = false;
long tkAuthUntil = 0L;
boolean tkHooksReady = false;
int tkAuthGen = 0;
String tkLastCode = "";
long tkPageOpenedAt = 0L;
ArrayList tkHookHandles = new ArrayList();
int tkScanCount = 0;
boolean tkOauthOpened = false;
String tkReadingToken = "";
String tkRejectedToken = "";
String TK_HOME = "https://1278.liaowenhui.top/index.html#/pages/index/index";
TextView tkLoginLabel = null;

String tkOauthUrl() {
    try {
        return "https://open.weixin.qq.com/connect/oauth2/authorize?appid=" + TK_OAUTH_APP
                + "&redirect_uri=" + URLEncoder.encode(TK_REDIRECT, "UTF-8")
                + "&response_type=code&scope=snsapi_userinfo&state=tk#wechat_redirect";
    } catch (Throwable e) {
        tkLog("auth.java", "oauthUrl", 46, "err=" + e);
        return "";
    }
}

String tkQueryParam(String query, String name) {
    if (query == null || name == null) return "";
    String[] parts = query.split("&");
    for (int i = 0; i < parts.length; i++) {
        int eq = parts[i].indexOf("=");
        if (eq <= 0) continue;
        if (!name.equals(parts[i].substring(0, eq))) continue;
        String v = parts[i].substring(eq + 1);
        try {
            return URLDecoder.decode(v, "UTF-8");
        } catch (Throwable e) {
            return v;
        }
    }
    return "";
}

String tkExtractCode(String url) {
    String s = tkTrim(url);
    if (s.length() == 0) return "";
    int hash = s.indexOf("#");
    String before = hash >= 0 ? s.substring(0, hash) : s;
    String after = hash >= 0 ? s.substring(hash + 1) : "";
    int q1 = before.indexOf("?");
    if (q1 >= 0) {
        String code = tkTrim(tkQueryParam(before.substring(q1 + 1), "code"));
        if (code.length() > 0 && !"undefined".equals(code)) return code;
    }
    int q2 = after.indexOf("?");
    if (q2 >= 0) {
        String code = tkTrim(tkQueryParam(after.substring(q2 + 1), "code"));
        if (code.length() > 0 && !"undefined".equals(code)) return code;
    }
    return "";
}

Class tkClass(String name) {
    try {
        Class c = findClass(name);
        if (c != null) return c;
    } catch (Throwable e) {
    }
    try {
        return Class.forName(name);
    } catch (Throwable e) {
        return null;
    }
}

String tkUrlFromArgs(Object[] args) {
    if (args == null) return "";
    for (int i = 0; i < args.length; i++) {
        Object a = args[i];
        if (a == null) continue;
        if (a instanceof String) {
            String s = (String) a;
            if (s.indexOf("http") >= 0 || s.indexOf("code=") >= 0) return s;
        }
        try {
            Object u = a.getClass().getMethod("getUrl").invoke(a);
            if (u != null) {
                String s = String.valueOf(u);
                if (s.indexOf("http") >= 0 || s.indexOf("code=") >= 0) return s;
            }
        } catch (Throwable e) {
        }
    }
    return "";
}

void tkRunAsync(Runnable job) {
    if (job == null) return;
    try {
        Thread thread = new Thread(job);
        thread.start();
    } catch (Throwable e) {
        tkLog("auth.java", "runAsync", 127, "err=" + e);
        try { job.run(); } catch (Throwable e2) {
            tkLog("auth.java", "runAsync", 129, "run err=" + e2);
        }
    }
}

void tkAcceptCode(String code) {
    String c = tkTrim(code);
    if (c.length() == 0) return;
    int clearGen = 0;
    synchronized (tkLock) {
        if (!tkAuthWaiting) return;
        if (System.currentTimeMillis() > tkAuthUntil) {
            tkAuthWaiting = false;
            return;
        }
        if (c.equals(tkLastCode)) return;
        tkLastCode = c;
        tkAuthWaiting = false;
        tkAuthGen = tkAuthGen + 1;
        clearGen = tkAuthGen;
    }
    final int keepGen = clearGen;
    try {
        delay(400, new Runnable() {
            public void run() {
                if (keepGen != tkAuthGen) return;
                tkClearHooks();
            }
        });
    } catch (Throwable e) {
        tkLog("auth.java", "acceptCode", 159, "delay err=" + e);
        tkClearHooks();
    }
    tkLog("auth.java", "acceptCode", 162, "接到授权码 len=" + c.length());
    tkToast("正在用授权码登录");
    final String use = c;
    tkRunAsync(new Runnable() {
        public void run() {
            tkExchange(use);
        }
    });
}

void tkRememberWebView(Object view) {
    if (view == null) return;
    String name = view.getClass().getName();
    if (name.indexOf("WebView") < 0) return;
    tkLastWebView = view;
}

Object tkLastWebView = null;
Object tkWebAct = null;
String tkFileToken = "";
long tkFileTokenTime = 0L;
int tkFileChecked = 0;
int tkPacketLogs = 0;

void tkOnHook(Object value) {
    try {
        if (!tkAuthWaiting) return;
        XC_MethodHook.MethodHookParam param = (XC_MethodHook.MethodHookParam) value;
        tkRememberWebView(param.thisObject);
        if (param.args != null) {
            for (int i = 0; i < param.args.length; i++) {
                Object a = param.args[i];
                if (a == null) continue;
                tkRememberWebView(a);
                if (!(a instanceof String)) continue;
                String s = (String) a;
                if (s.startsWith("TKTOKEN:")) {
                    String rest = s.substring("TKTOKEN:".length());
                    if (rest.length() > 0) tkOnJsToken(rest);
                }
            }
        }
        String url = tkUrlFromArgs(param.args);
        if (url.indexOf("liaowenhui.top") >= 0) {
            tkLog("auth.java", "onHook", 206, "业务页已打开 hasCode=" + (tkExtractCode(url).length() > 0));
        }
    } catch (Throwable e) {
        tkLog("auth.java", "onHook", 209, "err=" + e);
    }
}

void tkHookUrlMethods(String className) {
    Class clazz = tkClass(className);
    if (clazz == null) {
        tkLog("auth.java", "hook", 216, "未找到 " + className);
        return;
    }
    Method[] methods;
    try {
        methods = clazz.getDeclaredMethods();
    } catch (Throwable e) {
        tkLog("auth.java", "hook", 223, className + " methods err=" + e);
        return;
    }
    int n = 0;
    for (int i = 0; i < methods.length; i++) {
        final Method method = methods[i];
        final String name = method.getName();
        if (!"shouldOverrideUrlLoading".equals(name) && !"onPageStarted".equals(name)
                && !"onPageFinished".equals(name) && !"loadUrl".equals(name)
                && !"onReceivedTitle".equals(name)) continue;
        try {
            Object handle = hookBefore(method, new Consumer() {
                public void accept(Object value) {
                    tkOnHook(value);
                }
            });
            if (handle != null) tkHookHandles.add(handle);
            n = n + 1;
        } catch (Throwable e) {
            tkLog("auth.java", "hook", 242, className + "." + name + " err=" + e);
        }
    }
    tkLog("auth.java", "hook", 245, className + " hooked=" + n);
}

void tkClearHooks() {
    ArrayList copy;
    synchronized (tkLock) {
        copy = new ArrayList(tkHookHandles);
        tkHookHandles.clear();
        tkHooksReady = false;
    }
    for (int i = 0; i < copy.size(); i++) {
        try {
            unhook(copy.get(i));
        } catch (Throwable e) {
            tkLog("auth.java", "clearHooks", 259, "err=" + e);
        }
    }
    tkLog("auth.java", "clearHooks", 262, "removed=" + copy.size());
}

void tkInstallHooks() {
    if (tkHooksReady && tkHookHandles.size() > 0) return;
    tkHooksReady = true;
    tkHookUrlMethods("android.webkit.WebViewClient");
    tkHookUrlMethods("android.webkit.WebView");
    tkHookUrlMethods("com.tencent.xweb.WebViewClient");
    tkHookUrlMethods("com.tencent.xweb.WebView");
    tkHookUrlMethods("com.tencent.smtt.sdk.WebViewClient");
    tkHookUrlMethods("com.tencent.smtt.sdk.WebView");
    tkHookUrlMethods("android.webkit.WebChromeClient");
    tkHookUrlMethods("com.tencent.xweb.WebChromeClient");
    tkHookUrlMethods("com.tencent.smtt.sdk.WebChromeClient");
    tkHookActivityResume();
}

void tkHookActivityResume() {
    Class clazz = tkClass("android.app.Activity");
    if (clazz == null) {
        tkLog("auth.java", "hook", 283, "未找到 Activity");
        return;
    }
    Method method = null;
    try {
        method = clazz.getDeclaredMethod("onResume", new Class[0]);
    } catch (Throwable e) {
        tkLog("auth.java", "hook", 290, "Activity.onResume err=" + e);
        return;
    }
    try {
        Object handle = hookAfter(method, new Consumer() {
            public void accept(Object value) {
                tkOnActivityResume(value);
            }
        });
        if (handle != null) tkHookHandles.add(handle);
        tkLog("auth.java", "hook", 300, "已挂钩 Activity.onResume");
    } catch (Throwable e) {
        tkLog("auth.java", "hook", 302, "挂钩 Activity.onResume 失败 err=" + e);
    }
}

void tkOnActivityResume(Object value) {
    try {
        if (!tkAuthWaiting) return;
        XC_MethodHook.MethodHookParam param = (XC_MethodHook.MethodHookParam) value;
        Object act = param.thisObject;
        if (!(act instanceof Activity)) return;
        String name = act.getClass().getName();
        String low = name.toLowerCase();
        if (low.indexOf("webview") < 0 && low.indexOf("xweb") < 0) return;
        tkWebAct = act;
        tkLog("auth.java", "activity", 316, "看到授权页 " + name);
        final Object page = act;
        new Handler(Looper.getMainLooper()).post(new Runnable() {
            public void run() {
                tkScanOneActivity(page, "resume");
            }
        });
    } catch (Throwable e) {
        tkLog("auth.java", "activity", 324, "err=" + e);
    }
}

String tkFindJwt(String raw) {
    if (raw == null) return "";
    int i = raw.indexOf("eyJ");
    if (i < 0) return "";
    int j = i;
    while (j < raw.length()) {
        char c = raw.charAt(j);
        boolean ok = (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9') || c == '-' || c == '_' || c == '.';
        if (!ok) break;
        j = j + 1;
    }
    String t = raw.substring(i, j);
    int dots = 0;
    for (int k = 0; k < t.length(); k++) {
        if (t.charAt(k) == '.') dots = dots + 1;
    }
    if (dots != 2 || t.length() < 20) return "";
    return t;
}

void tkOnJsToken(String raw) {
    final String token = tkFindJwt(raw);
    if (token.length() == 0) return;
    synchronized (tkLock) {
        if (token.equals(tkToken()) || token.equals(tkReadingToken) || token.equals(tkRejectedToken)) return;
        tkReadingToken = token;
    }
    tkLog("auth.java", "onJsToken", 355, "读到页面登录态 tokenLen=" + token.length());
    Runnable job = new Runnable() {
        public void run() {
            try {
                String nick = tkAdoptPageToken(token);
                final int keepGen;
                synchronized (tkLock) {
                    tkAuthWaiting = false;
                    tkAuthGen = tkAuthGen + 1;
                    tkReadingToken = "";
                    keepGen = tkAuthGen;
                }
                tkToast("登录成功：" + nick);
                tkRefreshLabels();
                final int gen = keepGen;
                try {
                    delay(400, new Runnable() {
                        public void run() {
                            if (gen != tkAuthGen) return;
                            tkClearHooks();
                        }
                    });
                } catch (Throwable ignored) {
                }
            } catch (Throwable e) {
                String msg = e.getMessage() == null ? String.valueOf(e) : e.getMessage();
                boolean invalid = msg.indexOf("登录") >= 0 || msg.indexOf("失效") >= 0 || msg.indexOf("401") >= 0;
                synchronized (tkLock) {
                    tkReadingToken = "";
                    if (invalid) tkRejectedToken = token;
                }
                tkLog("auth.java", "onJsToken", 386, "确认登录态失败 invalid=" + invalid + " err=" + msg);
                if (invalid) {
                    tkOauthOpened = false;
                    tkToast("页面登录态无效，正在打开微信授权");
                    final int failGen = tkAuthGen;
                    new Handler(Looper.getMainLooper()).post(new Runnable() {
                        public void run() {
                            if (failGen != tkAuthGen || tkToken().length() > 0) return;
                            tkOauthOpened = true;
                            tkOpenUrl(tkOauthUrl(), "");
                            tkScheduleRead(failGen);
                        }
                    });
                }
            }
        }
    };
    tkRunAsync(job);
}

String tkViewUrl(Object view) {
    if (view == null) return "";
    String[] names = new String[] { "getUrl", "getOriginalUrl" };
    for (int i = 0; i < names.length; i++) {
        try {
            Method m = view.getClass().getMethod(names[i]);
            Object u = m.invoke(view);
            if (u != null) {
                String s = String.valueOf(u);
                if (s.length() > 0 && !"null".equals(s)) return s;
            }
        } catch (Throwable e) {
        }
    }
    return "";
}

void tkCollectWebViews(View v, ArrayList out) {
    if (v == null) return;
    if (v.getClass().getName().indexOf("WebView") >= 0) out.add(v);
    if (v instanceof ViewGroup) {
        ViewGroup g = (ViewGroup) v;
        int n = g.getChildCount();
        for (int i = 0; i < n; i++) tkCollectWebViews(g.getChildAt(i), out);
    }
}

boolean tkEvalToken(final Object view) {
    final String js = "(function(){try{var ks=['uni_id_token','uniIdToken'];for(var i=0;i<ks.length;i++){var v=localStorage.getItem(ks[i]);if(v)return v;}for(var n=0;n<localStorage.length;n++){var k=localStorage.key(n)||'';if(k.indexOf('token')<0&&k.indexOf('Token')<0)continue;var v2=localStorage.getItem(k)||'';if(v2.indexOf('eyJ')>=0)return v2;}return '';}catch(e){return '';}})()";
    Method[] methods;
    try {
        methods = view.getClass().getMethods();
    } catch (Throwable e) {
        tkLog("auth.java", "eval", 439, "methods err=" + e);
        return false;
    }
    for (int i = 0; i < methods.length; i++) {
        final Method method = methods[i];
        if (!"evaluateJavascript".equals(method.getName())) continue;
        Class[] pts = method.getParameterTypes();
        if (pts == null || pts.length != 2 || pts[0] != String.class || !pts[1].isInterface()) continue;
        try {
            Object cb = Proxy.newProxyInstance(pts[1].getClassLoader(), new Class[] { pts[1] }, new InvocationHandler() {
                public Object invoke(Object proxy, Method m, Object[] args) {
                    String n = m.getName();
                    if ("onReceiveValue".equals(n) && args != null && args.length > 0 && args[0] != null) {
                        tkOnJsToken(String.valueOf(args[0]));
                    } else if ("toString".equals(n)) {
                        return "tkValueCallback";
                    } else if ("hashCode".equals(n)) {
                        return Integer.valueOf(0);
                    } else if ("equals".equals(n)) {
                        return Boolean.FALSE;
                    }
                    return null;
                }
            });
            method.invoke(view, js, cb);
            return true;
        } catch (Throwable e) {
            tkLog("auth.java", "eval", 466, "evaluateJavascript err=" + e);
        }
    }
    try {
        Method load = view.getClass().getMethod("loadUrl", new Class[] { String.class });
        load.invoke(view, "javascript:void(document.title='TKTOKEN:'+(localStorage.getItem('uni_id_token')||localStorage.getItem('uniIdToken')||''))");
        tkLog("auth.java", "eval", 472, "改用标题回传 class=" + view.getClass().getName());
        return true;
    } catch (Throwable e) {
        tkLog("auth.java", "eval", 475, "无法读取页面 class=" + view.getClass().getName() + " err=" + e);
        return false;
    }
}

boolean tkInterestingDir(String name) {
    String n = name == null ? "" : name.toLowerCase();
    return n.indexOf("webview") >= 0 || n.indexOf("xweb") >= 0 || n.indexOf("x5") >= 0
            || n.indexOf("tbs") >= 0 || n.indexOf("local storage") >= 0 || n.indexOf("localstorage") >= 0
            || n.indexOf("leveldb") >= 0;
}

int tkIndexOfBytes(byte[] data, byte[] needle, int start) {
    if (data == null || needle == null || needle.length == 0 || data.length < needle.length) return -1;
    int last = data.length - needle.length;
    for (int i = start; i <= last; i++) {
        boolean ok = true;
        for (int j = 0; j < needle.length; j++) {
            if (data[i + j] != needle[j]) {
                ok = false;
                break;
            }
        }
        if (ok) return i;
    }
    return -1;
}

String tkJwtFromBytes(byte[] data, int start) {
    if (data == null) return "";
    int end = data.length;
    if (end > start + 6000) end = start + 6000;
    for (int i = start; i < end - 20; i++) {
        boolean ascii = data[i] == 101 && data[i + 1] == 121 && data[i + 2] == 74;
        boolean utf16 = i + 5 < end && data[i] == 101 && data[i + 1] == 0 && data[i + 2] == 121 && data[i + 3] == 0 && data[i + 4] == 74 && data[i + 5] == 0;
        if (!ascii && !utf16) continue;
        StringBuilder sb = new StringBuilder();
        if (ascii) {
            for (int j = i; j < end; j++) {
                int c = data[j] & 255;
                boolean ok = (c >= 97 && c <= 122) || (c >= 65 && c <= 90) || (c >= 48 && c <= 57) || c == 45 || c == 95 || c == 46;
                if (!ok) break;
                sb.append((char) c);
            }
        } else {
            for (int j = i; j + 1 < end; j = j + 2) {
                int c = data[j] & 255;
                if (data[j + 1] != 0) break;
                boolean ok = (c >= 97 && c <= 122) || (c >= 65 && c <= 90) || (c >= 48 && c <= 57) || c == 45 || c == 95 || c == 46;
                if (!ok) break;
                sb.append((char) c);
            }
        }
        String token = tkFindJwt(sb.toString());
        if (token.length() > 0) return token;
    }
    return "";
}

byte[] tkReadBytes(File file) {
    FileInputStream in = null;
    try {
        int n = (int) file.length();
        byte[] buf = new byte[n];
        in = new FileInputStream(file);
        int off = 0;
        while (off < n) {
            int r = in.read(buf, off, n - off);
            if (r < 0) break;
            off = off + r;
        }
        return buf;
    } catch (Throwable e) {
        return null;
    } finally {
        if (in != null) try { in.close(); } catch (Throwable e) {}
    }
}

void tkWalkTokenFiles(File dir, int depth, boolean interested) {
    if (dir == null || depth > 8 || tkFileChecked > 400) return;
    File[] kids = dir.listFiles();
    if (kids == null) return;
    for (int i = 0; i < kids.length; i++) {
        if (tkFileChecked > 400) return;
        File f = kids[i];
        if (f.isDirectory()) {
            boolean next = interested || tkInterestingDir(f.getName());
            if (next) {
                tkWalkTokenFiles(f, depth + 1, true);
                continue;
            }
            if (depth == 0) {
                String lowName = f.getName().toLowerCase();
                if ("files".equals(lowName) || "cache".equals(lowName) || "app_data".equals(lowName)) {
                    tkWalkTokenFiles(f, depth + 1, false);
                }
            }
            continue;
        }
        if (!interested) continue;
        String path = f.getAbsolutePath().toLowerCase();
        String name = f.getName().toLowerCase();
        boolean storage = path.indexOf("local storage") >= 0 || path.indexOf("localstorage") >= 0 || path.indexOf("leveldb") >= 0;
        if (!storage) continue;
        if (!(name.endsWith(".log") || name.endsWith(".ldb") || name.endsWith(".sst"))) continue;
        if (f.length() <= 0 || f.length() > 5L * 1024L * 1024L) continue;
        tkFileChecked = tkFileChecked + 1;
        byte[] data = tkReadBytes(f);
        if (data == null) continue;
        byte[] keyAscii = null;
        byte[] keyUtf16 = null;
        try {
            keyAscii = "uni_id_token".getBytes("UTF-8");
            keyUtf16 = "uni_id_token".getBytes("UTF-16LE");
        } catch (Throwable e) {
            return;
        }
        int at = tkIndexOfBytes(data, keyAscii, 0);
        if (at < 0) at = tkIndexOfBytes(data, keyUtf16, 0);
        if (at < 0) continue;
        String token = tkJwtFromBytes(data, at);
        if (token.length() == 0) continue;
        if (f.lastModified() >= tkFileTokenTime) {
            tkFileToken = token;
            tkFileTokenTime = f.lastModified();
        }
    }
}

void tkSearchSavedToken() {
    tkFileToken = "";
    tkFileTokenTime = 0L;
    tkFileChecked = 0;
    File root = null;
    try {
        root = new File(context.getApplicationInfo().dataDir);
    } catch (Throwable e) {
        tkLog("auth.java", "fileToken", 613, "dataDir err=" + e);
        return;
    }
    StringBuilder hits = new StringBuilder();
    File[] kids = root.listFiles();
    if (kids != null) {
        for (int i = 0; i < kids.length; i++) {
            if (!kids[i].isDirectory() || !tkInterestingDir(kids[i].getName())) continue;
            if (hits.length() > 0) hits.append(",");
            hits.append(kids[i].getName());
        }
    }
    tkLog("auth.java", "fileToken", 625, "开始查找网页登录态 root=" + root.getAbsolutePath() + " dirs=" + hits);
    tkWalkTokenFiles(root, 0, false);
    tkLog("auth.java", "fileToken", 627, "checked=" + tkFileChecked + " found=" + (tkFileToken.length() > 0));
    if (tkFileToken.length() > 0) tkOnJsToken(tkFileToken);
}

String tkCookieFromManager() {
    String[] classes = new String[] {
        "com.tencent.xweb.CookieManager",
        "com.tencent.smtt.sdk.CookieManager",
        "android.webkit.CookieManager"
    };
    String[] urls = new String[] { "https://open.weixin.qq.com", "https://mp.weixin.qq.com", "https://wx.qq.com" };
    for (int i = 0; i < classes.length; i++) {
        Class clazz = tkClass(classes[i]);
        if (clazz == null) {
            tkLog("auth.java", "cookie", 641, "未找到 " + classes[i]);
            continue;
        }
        try {
            Object inst = clazz.getMethod("getInstance", new Class[0]).invoke(null);
            if (inst == null) continue;
            Method getCookie = inst.getClass().getMethod("getCookie", new Class[] { String.class });
            for (int u = 0; u < urls.length; u++) {
                Object value = getCookie.invoke(inst, urls[u]);
                String cookie = value == null ? "" : String.valueOf(value).trim();
                tkLog("auth.java", "cookie", 651, classes[i] + " host=" + urls[u] + " len=" + cookie.length());
                if (cookie.length() > 0) return cookie;
            }
        } catch (Throwable e) {
            tkLog("auth.java", "cookie", 655, classes[i] + " err=" + e);
        }
    }
    return "";
}

String tkCookieFromDb() {
    File root = null;
    try {
        root = new File(context.getApplicationInfo().dataDir);
    } catch (Throwable e) {
        return "";
    }
    ArrayList files = new ArrayList();
    tkCollectCookieDbs(root, 0, false, files);
    tkLog("auth.java", "cookieDb", 670, "files=" + files.size());
    for (int i = 0; i < files.size(); i++) {
        File file = (File) files.get(i);
        SQLiteDatabase db = null;
        Cursor cursor = null;
        try {
            db = SQLiteDatabase.openDatabase(file.getAbsolutePath(), null, SQLiteDatabase.OPEN_READONLY);
            cursor = db.rawQuery("SELECT host_key, name, value FROM cookies WHERE host_key LIKE '%weixin.qq.com%'", null);
            StringBuilder sb = new StringBuilder();
            int rows = 0;
            int empty = 0;
            while (cursor.moveToNext()) {
                rows = rows + 1;
                String name = cursor.getString(1);
                String value = cursor.getString(2);
                if (name == null || value == null || value.length() == 0) {
                    empty = empty + 1;
                    continue;
                }
                if (sb.length() > 0) sb.append("; ");
                sb.append(name).append("=").append(value);
            }
            tkLog("auth.java", "cookieDb", 692, "file=" + file.getName() + " rows=" + rows + " empty=" + empty + " len=" + sb.length());
            if (sb.length() > 0) return sb.toString();
        } catch (Throwable e) {
            tkLog("auth.java", "cookieDb", 695, "file=" + file.getName() + " err=" + e);
        } finally {
            if (cursor != null) try { cursor.close(); } catch (Throwable e) {}
            if (db != null) try { db.close(); } catch (Throwable e) {}
        }
    }
    return "";
}

void tkCollectCookieDbs(File dir, int depth, boolean interested, ArrayList out) {
    if (dir == null || depth > 8 || out.size() >= 8) return;
    File[] kids = dir.listFiles();
    if (kids == null) return;
    for (int i = 0; i < kids.length; i++) {
        if (out.size() >= 8) return;
        File f = kids[i];
        if (f.isDirectory()) {
            boolean next = interested || tkInterestingDir(f.getName());
            if (!next) continue;
            tkCollectCookieDbs(f, depth + 1, true, out);
            continue;
        }
        if (!interested) continue;
        if ("cookies".equals(f.getName().toLowerCase())) out.add(f);
    }
}

String tkCodeByCookie(String cookie) {
    if (cookie == null || cookie.length() == 0) return "";
    String current = tkOauthUrl();
    for (int hop = 0; hop < 6; hop++) {
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(current).openConnection();
            conn.setInstanceFollowRedirects(false);
            conn.setConnectTimeout(12000);
            conn.setReadTimeout(12000);
            conn.setRequestProperty("User-Agent", "Mozilla/5.0 MicroMessenger/8.0.78");
            conn.setRequestProperty("Cookie", cookie);
            conn.connect();
            int code = conn.getResponseCode();
            String loc = conn.getHeaderField("Location");
            if (loc == null) loc = "";
            String fromHeader = tkExtractCode(loc);
            tkLog("auth.java", "cookieLogin", 739, "hop=" + hop + " http=" + code + " hasCode=" + (fromHeader.length() > 0));
            if (fromHeader.length() > 0) return fromHeader;
            if (code == 301 || code == 302 || code == 303 || code == 307 || code == 308) {
                if (loc.length() == 0) return "";
                if (loc.startsWith("http://") || loc.startsWith("https://")) current = loc;
                else current = new URL(new URL(current), loc).toString();
                continue;
            }
            return "";
        } catch (Throwable e) {
            tkLog("auth.java", "cookieLogin", 749, "err=" + e);
            return "";
        } finally {
            if (conn != null) try { conn.disconnect(); } catch (Throwable e) {}
        }
    }
    return "";
}

void tkTryCookieLogin() {
    if (tkToken().length() > 0 || !tkAuthWaiting) return;
    String cookie = tkCookieFromManager();
    if (cookie.length() == 0) cookie = tkCookieFromDb();
    if (cookie.length() == 0) {
        tkLog("auth.java", "cookieLogin", 763, "没有微信网页 Cookie");
        return;
    }
    String code = tkCodeByCookie(cookie);
    if (code.length() == 0) {
        tkLog("auth.java", "cookieLogin", 768, "Cookie 没有换到授权码");
        return;
    }
    tkAcceptCode(code);
}

Object tkFindWebActivity() {
    try {
        Class at = Class.forName("android.app.ActivityThread");
        Object thread = at.getMethod("currentActivityThread", new Class[0]).invoke(null);
        java.lang.reflect.Field field = at.getDeclaredField("mActivities");
        field.setAccessible(true);
        Object mapObj = field.get(thread);
        if (!(mapObj instanceof Map)) return null;
        Map map = (Map) mapObj;
        StringBuilder names = new StringBuilder();
        Object hit = null;
        java.util.Iterator it = map.values().iterator();
        while (it.hasNext()) {
            Object rec = it.next();
            if (rec == null) continue;
            java.lang.reflect.Field af = null;
            try {
                af = rec.getClass().getDeclaredField("activity");
            } catch (Throwable e) {
                continue;
            }
            af.setAccessible(true);
            Object act = af.get(rec);
            if (!(act instanceof Activity)) continue;
            String name = act.getClass().getName();
            if (names.length() < 400) {
                if (names.length() > 0) names.append(",");
                int dot = name.lastIndexOf('.');
                names.append(dot >= 0 ? name.substring(dot + 1) : name);
            }
            String low = name.toLowerCase();
            if (low.indexOf("webview") >= 0 || low.indexOf("xweb") >= 0) {
                hit = act;
                tkWebAct = act;
            }
        }
        if (tkScanCount <= 2) {
            tkLog("auth.java", "activities", 811, "count=" + map.size() + " hit=" + (hit != null) + " names=" + names);
        }
        return hit;
    } catch (Throwable e) {
        if (tkScanCount <= 2) tkLog("auth.java", "activities", 815, "err=" + e);
        return null;
    }
}

String tkChildNames(View v) {
    if (!(v instanceof ViewGroup)) return "";
    ViewGroup g = (ViewGroup) v;
    StringBuilder sb = new StringBuilder();
    int n = g.getChildCount();
    int limit = n > 8 ? 8 : n;
    for (int i = 0; i < limit; i++) {
        View c = g.getChildAt(i);
        if (c == null) continue;
        if (sb.length() > 0) sb.append(",");
        String name = c.getClass().getName();
        int dot = name.lastIndexOf('.');
        sb.append(dot >= 0 ? name.substring(dot + 1) : name);
    }
    if (n > limit) sb.append(",...");
    return sb.toString();
}

void tkScanViews(Object act, int[] stat) {
    stat[0] = 0;
    stat[1] = 0;
    if (!(act instanceof Activity)) return;
    View decor = ((Activity) act).getWindow().getDecorView();
    ArrayList views = new ArrayList();
    tkCollectWebViews(decor, views);
    if (tkLastWebView instanceof View) views.add(tkLastWebView);
    stat[0] = views.size();
    for (int i = 0; i < views.size(); i++) {
        Object v = views.get(i);
        String url = tkViewUrl(v);
        boolean hit = url.length() == 0 || url.indexOf("liaowenhui.top") >= 0 || url.indexOf("weixin.qq.com") >= 0;
        if (!hit) continue;
        tkLastWebView = v;
        if (tkEvalToken(v)) stat[1] = stat[1] + 1;
    }
    if (stat[0] == 0 && (tkScanCount <= 2 || tkScanCount == 8)) {
        tkLog("auth.java", "scan", 856, "无 WebView activity=" + act.getClass().getName() + " children=" + tkChildNames(decor));
    }
}

void tkScanOneActivity(Object page, String source) {
    if (!(page instanceof Activity)) return;
    int[] stat = new int[] { 0, 0 };
    try {
        tkScanViews(page, stat);
    } catch (Throwable e) {
        tkLog("auth.java", "scanOne", 866, source + " err=" + e);
        return;
    }
    tkLog("auth.java", "scanOne", 869, "source=" + source + " activity=" + page.getClass().getName() + " webviews=" + stat[0] + " eval=" + stat[1]);
}

void tkScanAndRead() {
    tkScanCount = tkScanCount + 1;
    int found = 0;
    int evaled = 0;
    String actName = "null";
    String source = "none";
    try {
        Object act = tkWebAct;
        source = "saved";
        if (!(act instanceof Activity)) {
            act = tkFindWebActivity();
            source = "thread";
        }
        if (!(act instanceof Activity)) {
            act = getTopActivity();
            source = "top";
        }
        actName = act == null ? "null" : act.getClass().getName();
        if (act instanceof Activity) {
            int[] stat = new int[] { 0, 0 };
            tkScanViews(act, stat);
            found = stat[0];
            evaled = stat[1];
        }
    } catch (Throwable e) {
        tkLog("auth.java", "scan", 897, "err=" + e);
    }
    tkLog("auth.java", "scan", 899, "count=" + tkScanCount + " source=" + source + " activity=" + actName + " webviews=" + found + " eval=" + evaled + " oauth=" + tkOauthOpened);
    if (tkToken().length() == 0 && tkReadingToken.length() == 0 && tkScanCount >= 8 && !tkOauthOpened) {
        tkOauthOpened = true;
        tkLog("auth.java", "scan", 902, "页面还没有登录态，打开微信授权");
        tkToast("还没读到登录态，打开微信授权页");
        final Object page = tkLastWebView;
        String oauth = tkOauthUrl();
        boolean loaded = false;
        if (page != null && oauth.length() > 0) {
            try {
                page.getClass().getMethod("loadUrl", new Class[] { String.class }).invoke(page, oauth);
                loaded = true;
                tkLog("auth.java", "scan", 911, "在当前页打开授权");
            } catch (Throwable e) {
                tkLog("auth.java", "scan", 913, "当前页打开授权失败 err=" + e);
            }
        }
        if (!loaded) tkOpenUrl(oauth, "");
    }
}

void tkScheduleRead(final int gen) {
    try {
        delay(800, new Runnable() {
            public void run() {
                if (gen != tkAuthGen) return;
                if (!tkAuthWaiting) return;
                if (tkToken().length() > 0) return;
                new Handler(Looper.getMainLooper()).post(new Runnable() {
                    public void run() {
                        if (gen != tkAuthGen || !tkAuthWaiting) return;
                        tkScanAndRead();
                    }
                });
                tkScheduleRead(gen);
            }
        });
    } catch (Throwable e) {
        tkLog("auth.java", "scheduleRead", 937, "err=" + e);
    }
}

void tkOpenUrl(String url, String tip) {
    if (url == null || url.length() == 0) {
        tkToast("地址为空");
        return;
    }
    Object act = null;
    try { act = getTopActivity(); } catch (Throwable e) {}
    Context ctx = act instanceof Context ? (Context) act : context;
    try {
        Intent intent = new Intent();
        intent.setClassName("com.tencent.mm", "com.tencent.mm.plugin.webview.ui.tools.WebViewUI");
        intent.putExtra("rawUrl", url);
        intent.putExtra("title", "授权登录");
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        ctx.startActivity(intent);
        tkPageOpenedAt = System.currentTimeMillis();
        tkLog("auth.java", "openUrl", 957, "已打开页面 len=" + url.length());
        if (tip != null && tip.length() > 0) tkToast(tip);
        return;
    } catch (Throwable e) {
        tkLog("auth.java", "openUrl", 961, "WebViewUI err=" + e);
    }
    try {
        Intent view = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
        view.setPackage("com.tencent.mm");
        view.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        ctx.startActivity(view);
        tkPageOpenedAt = System.currentTimeMillis();
        tkLog("auth.java", "openUrl", 969, "已用 ACTION_VIEW 打开");
        if (tip != null && tip.length() > 0) tkToast(tip);
    } catch (Throwable e) {
        tkLog("auth.java", "openUrl", 972, "ACTION_VIEW err=" + e);
        tkToast("打不开页面，可把回调链接用 #票务登录 发出");
    }
}

boolean tkBytesHas(byte[] data, byte[] needle, int start, int end) {
    int at = tkIndexOfBytes(data, needle, start);
    return at >= 0 && at < end;
}

byte[] tkAscii(String text) {
    try {
        return text.getBytes("UTF-8");
    } catch (Throwable e) {
        return new byte[0];
    }
}

String tkCodeFromBytes(byte[] data) {
    if (data == null || data.length < 12) return "";
    byte[] mark = tkAscii("code=");
    byte[] site = tkAscii("liaowenhui.top");
    byte[] app = tkAscii(TK_OAUTH_APP);
    int from = 0;
    while (from < data.length) {
        int at = tkIndexOfBytes(data, mark, from);
        if (at < 0) return "";
        int begin = at + mark.length;
        int end = begin;
        int limit = data.length;
        if (limit > begin + 128) limit = begin + 128;
        while (end < limit) {
            int c = data[end] & 255;
            boolean ok = (c >= 48 && c <= 57) || (c >= 65 && c <= 90) || (c >= 97 && c <= 122) || c == 45 || c == 95;
            if (!ok) break;
            end = end + 1;
        }
        if (end - begin >= 16) {
            int win = at - 1500;
            if (win < 0) win = 0;
            int winEnd = end + 200;
            if (winEnd > data.length) winEnd = data.length;
            if (tkBytesHas(data, site, win, winEnd) || tkBytesHas(data, app, win, winEnd)) {
                StringBuilder sb = new StringBuilder();
                for (int i = begin; i < end; i++) sb.append((char) (data[i] & 255));
                return sb.toString();
            }
        }
        from = at + mark.length;
    }
    return "";
}

void tkOnProtobufPacket(Object packet) {
    if (!tkAuthWaiting || packet == null) return;
    try {
        String uri = String.valueOf(packet.getUri());
        String low = uri.toLowerCase();
        int cgi = packet.getCgiId();
        boolean named = low.indexOf("a8key") >= 0 || low.indexOf("oauth") >= 0 || low.indexOf("authorize") >= 0 || low.indexOf("jslogin") >= 0;
        boolean known = cgi == 233 || cgi == 238 || cgi == 226 || cgi == 343 || cgi == 812 || cgi == 257;
        boolean unknown = uri.length() == 0 || "null".equals(low);
        if (!named && !known && !unknown) return;
        if (unknown && !packet.isResponse()) return;
        byte[] data = packet.getData();
        if (data != null && unknown && data.length > 65536) return;
        if (data != null && data.length > 400000) return;
        byte[] site = tkAscii("liaowenhui.top");
        byte[] app = tkAscii(TK_OAUTH_APP);
        boolean related = named || tkBytesHas(data, site, 0, data == null ? 0 : data.length) || tkBytesHas(data, app, 0, data == null ? 0 : data.length);
        if (!related) return;
        String code = tkCodeFromBytes(data);
        if (code.length() == 0 && named) {
            try {
                code = tkExtractCode(String.valueOf(packet.getJson()));
            } catch (Throwable e) {
                code = "";
            }
        }
        if (tkPacketLogs < 12 || code.length() > 0) {
            tkPacketLogs = tkPacketLogs + 1;
            tkLog("auth.java", "protobuf", 1053, "dir=" + packet.getDirection() + " uri=" + uri + " cgi=" + cgi + " len=" + packet.getLength() + " hasCode=" + (code.length() > 0));
        }
        if (code.length() > 0) tkAcceptCode(code);
    } catch (Throwable e) {
        tkLog("auth.java", "protobuf", 1057, "err=" + e);
    }
}

void tkStartLogin() {
    long now = System.currentTimeMillis();
    if (tkAuthWaiting && now - tkPageOpenedAt < 8000 && tkPageOpenedAt > 0) {
        tkToast("正在读取登录态");
        return;
    }
    tkPageOpenedAt = now;
    tkAuthWaiting = true;
    tkAuthUntil = now + 180000L;
    tkLastCode = "";
    tkScanCount = 0;
    tkOauthOpened = false;
    tkReadingToken = "";
    tkRejectedToken = "";
    tkAuthGen = tkAuthGen + 1;
    final int authGen = tkAuthGen;
    tkInstallHooks();
    tkPacketLogs = 0;
    tkOauthOpened = true;
    tkLog("auth.java", "startLogin", 1080, "开始读取已授权页面，并监听微信授权回包");
    String oauth = tkOauthUrl();
    tkOpenUrl(oauth, "");
    tkScheduleRead(authGen);
    try {
        delay(180000, new Runnable() {
            public void run() {
                if (authGen != tkAuthGen) return;
                tkAuthWaiting = false;
                tkClearHooks();
                tkLog("auth.java", "startLogin", 1090, "读取登录态超时");
                tkToast("没有读到页面登录态，请再点一次微信授权登录");
            }
        });
    } catch (Throwable e) {
        tkLog("auth.java", "startLogin", 1095, "timeout delay err=" + e);
    }
    tkToast("正在打开微信授权，并从回包读取授权码");
    Runnable lookup = new Runnable() {
        public void run() {
            tkLog("auth.java", "startLogin", 1100, "查找线程开始");
            try {
                tkSearchSavedToken();
            } catch (Throwable e) {
                tkLog("auth.java", "startLogin", 1104, "fileToken err=" + e);
            }
            if (tkToken().length() > 0 || tkReadingToken.length() > 0 || !tkAuthWaiting) {
                tkLog("auth.java", "startLogin", 1107, "本地登录态已提交确认");
                return;
            }
            try {
                tkTryCookieLogin();
            } catch (Throwable e) {
                tkLog("auth.java", "startLogin", 1113, "cookieLogin err=" + e);
            }
        }
    };
    tkRunAsync(lookup);
}

void tkExchange(String code) {
    try {
        String nick = tkLoginByCode(code);
        tkToast("登录成功：" + nick);
        tkRefreshLabels();
    } catch (Throwable e) {
        tkAuthWaiting = false;
        tkLog("auth.java", "exchange", 1127, "err=" + e);
        tkToast("登录失败：" + tkCompact(String.valueOf(e.getMessage())));
    }
}

void tkToast(final String text) {
    new Handler(Looper.getMainLooper()).post(new Runnable() {
        public void run() {
            try { toast(text); } catch (Throwable e) {}
        }
    });
}

void tkRefreshLabels() {
    new Handler(Looper.getMainLooper()).post(new Runnable() {
        public void run() {
            try {
                if (tkLoginLabel != null) tkLoginLabel.setText(tkLoginText());
            } catch (Throwable e) {
                tkLog("auth.java", "refreshLabels", 1146, "err=" + e);
            }
        }
    });
}

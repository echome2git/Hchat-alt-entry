import android.content.Context;

// 票务登录入口。授权在 auth.java，云函数在 api.java，配置在 store.java，设置页在 ui.java。

loadJava("store.java");
loadJava("api.java");
loadJava("auth.java");
loadJava("ui.java");

void onLoad() {
    tkLog("main.java", "onLoad", 11, "已加载 version=" + pluginVersion
            + " loggedIn=" + (tkToken().length() > 0) + " protobuf=on");
}

void onUnload() {
    tkAuthWaiting = false;
    try {
        tkClearHooks();
    } catch (Throwable e) {
        tkLog("main.java", "onUnload", 20, "清理授权钩子失败 err=" + e);
    }
    tkLog("main.java", "onUnload", 22, "已卸载");
}

void openSettings() {
    try {
        Object act = getTopActivity();
        if (act == null) {
            toast("没有可用页面，稍后再打开设置");
            tkLog("main.java", "openSettings", 30, "getTopActivity 为空");
            return;
        }
        tkLog("main.java", "openSettings", 33, "打开设置");
        tkShowMain((Context) act);
    } catch (Throwable e) {
        toast("无法打开设置");
        tkLog("main.java", "openSettings", 37, "err=" + e);
    }
}

boolean onClickSendBtn(String text) {
    try {
        if (text == null) return false;
        String t = text.trim();
        if (t.startsWith("\uFF03")) t = "#" + t.substring(1);
        if ("#票务监控".equals(t)) {
            tkLog("main.java", "sendBtn", 47, "打开配置");
            openSettings();
            return true;
        }
        if (t.startsWith("#票务登录")) {
            String rest = t.substring("#票务登录".length()).trim();
            String code = tkExtractCode(rest);
            if (code.length() == 0 && rest.indexOf("http") < 0 && rest.length() > 8) code = rest;
            if (code.length() == 0) {
                toast("没有找到授权码。打开授权页同意后，把回调链接接在命令后面。");
                tkLog("main.java", "sendBtn", 57, "票务登录没有 code");
                return true;
            }
            final String use = code;
            tkLog("main.java", "sendBtn", 61, "手动提交授权码 len=" + use.length());
            tkToast("正在用授权码登录");
            tkRunAsync(new Runnable() {
                public void run() {
                    tkExchange(use);
                }
            });
            return true;
        }
        return false;
    } catch (Throwable e) {
        tkLog("main.java", "sendBtn", 72, "err=" + e);
        return false;
    }
}

void onProtobufPacket(Object packet) {
    try {
        tkOnProtobufPacket(packet);
    } catch (Throwable e) {
        tkLog("main.java", "protobuf", 81, "err=" + e);
    }
}

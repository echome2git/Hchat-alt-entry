import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import android.content.Context;

// 活动提醒入口。配置在 store.java，设置页在 ui.java。

ExecutorService arPool = null;
Object arLock = new Object();
int arGen = 0;

loadJava("store.java");
loadJava("ui.java");

void onLoad() {
    arPool = Executors.newSingleThreadExecutor();
    arGen = arGen + 1;
    arLog("main.java", "onLoad", 18, "已加载 version=" + pluginVersion);
    arSchedule();
}

void onUnload() {
    arGen = arGen + 1;
    try {
        if (arPool != null) {
            arPool.shutdownNow();
            arPool = null;
        }
    } catch (Throwable e) {
        arLog("main.java", "onUnload", 30, "停止线程失败 err=" + e);
    }
    arLog("main.java", "onUnload", 32, "已卸载");
}

void arSchedule() {
    final int gen = arGen;
    if (arPool == null) return;
    try {
        arPool.execute(new Runnable() {
            public void run() {
                if (gen != arGen) return;
                arTickNow();
                if (gen != arGen) return;
                try {
                    delay(30000, new Runnable() {
                        public void run() {
                            if (gen != arGen) return;
                            arSchedule();
                        }
                    });
                } catch (Throwable e) {
                    arLog("main.java", "arSchedule", 52, "delay err=" + e);
                }
            }
        });
    } catch (Throwable e) {
        arLog("main.java", "arSchedule", 57, "submit err=" + e);
    }
}

void arTickNow() {
    synchronized (arLock) {
        try {
            arSyncPending();
            arSendDue();
        } catch (Throwable e) {
            arLog("main.java", "arTickNow", 67, "err=" + e);
        }
    }
}

void arKick() {
    if (arPool == null) {
        arTickNow();
        return;
    }
    try {
        arPool.execute(new Runnable() {
            public void run() {
                arTickNow();
            }
        });
    } catch (Throwable e) {
        arLog("main.java", "arKick", 84, "submit err=" + e);
        arTickNow();
    }
}

void openSettings() {
    try {
        Object act = getTopActivity();
        if (act == null) {
            toast("没有可用页面，稍后再打开设置");
            arLog("main.java", "openSettings", 94, "getTopActivity 为空");
            return;
        }
        String talker = "";
        try {
            talker = getTargetTalker();
        } catch (Throwable e) {
            arLog("main.java", "openSettings", 101, "getTargetTalker err=" + e);
        }
        if (talker == null) talker = "";
        arLog("main.java", "openSettings", 104, "talker=" + talker);
        arShowMain((Context) act, talker.trim());
    } catch (Throwable e) {
        toast("无法打开设置");
        arLog("main.java", "openSettings", 108, "err=" + e);
    }
}

boolean onClickSendBtn(String text) {
    try {
        if (text == null) return false;
        String t = text.trim();
        if (t.startsWith("\uFF03")) t = "#" + t.substring(1);
        if (!"#活动提醒".equals(t)) return false;
        arLog("main.java", "onClickSendBtn", 118, "打开配置");
        openSettings();
        return true;
    } catch (Throwable e) {
        arLog("main.java", "onClickSendBtn", 122, "err=" + e);
        return false;
    }
}

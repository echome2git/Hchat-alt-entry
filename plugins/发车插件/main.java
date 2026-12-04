import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import android.content.Context;

// 发车插件入口。转发在 forward.java，收单在 order.java，抢单在 grab.java，设置页在 ui.java。交单列表只显示日期和项目名，并提示每次只能交一个。账单识别不在插件里做。

String FC_PREFIX = "fc_";
int FC_SENT_MAX = 800;
int FC_IMG_KEEP_MS = 7 * 24 * 3600 * 1000;
int FC_QR_MAX_PIXELS = 300000;
int FC_IMG_THREADS = 4;
long FC_SO_WAIT_MS = 3 * 60 * 1000;

ExecutorService fcPool = null;
ExecutorService fcImgPool = null;
Object fcSentLock = new Object();
Object fcSendLock = new Object();
Set fcSentSet = new LinkedHashSet();
Object fcInflightLock = new Object();
Set fcInflight = new HashSet();
Object fcSoLock = new Object();
Map fcSoWait = new HashMap();
List fcBrightHooks = new ArrayList();
Set fcBrightSeen = new HashSet();
boolean fcBrightBusy = false;

String fck(String key) {
    return FC_PREFIX + key;
}

void fcLog(String module, String action, int line, String detail) {
    StringBuilder sb = new StringBuilder();
    sb.append("[发车插件]");
    if (module != null && module.length() > 0) {
        sb.append("[").append(module).append("]");
    }
    if (action != null && action.length() > 0) {
        sb.append("[").append(action).append("]");
    }
    sb.append(" t=").append(System.currentTimeMillis());
    sb.append(" line=").append(line);
    if (detail != null && detail.length() > 0) {
        sb.append(" ").append(detail);
    }
    log(sb.toString());
}

loadJava("forward.java");
loadJava("keyword.java");
loadJava("order.java");
loadJava("grab.java");
loadJava("ui.java");

void onLoad() {
    try {
        fcImgDir();
    } catch (Throwable e) {
        fcLog("main.java", "onLoad", 68, "创建图片目录失败 err=" + e);
    }
    fcPool = Executors.newFixedThreadPool(2);
    fcImgPool = Executors.newFixedThreadPool(FC_IMG_THREADS);
    fcPool.execute(new Runnable() {
        public void run() {
            fcCleanupImg();
        }
    });
    try {
        fcInstallNoForceBright();
    } catch (Throwable e) {
        fcLog("main.java", "onLoad", 80, "安装亮度钩子失败 err=" + e);
    }
    fcLog("main.java", "onLoad", 82, "已加载 version=" + pluginVersion);
}

void onUnload() {
    fcRemoveNoForceBright();
    try {
        fcGrabShutdown();
        if (fcPool != null) {
            fcPool.shutdownNow();
            fcPool = null;
        }
        if (fcImgPool != null) {
            fcImgPool.shutdownNow();
            fcImgPool = null;
        }
    } catch (Throwable e) {
        fcLog("main.java", "onUnload", 98, "停止线程失败 err=" + e);
    }
    fcLog("main.java", "onUnload", 100, "已卸载");
}

void onHandleMsg(Object msg) {
    if (msg == null) return;
    final Object data = msg;
    if (fcPool == null) {
        fcHandle(data);
        return;
    }
    try {
        fcPool.execute(new Runnable() {
            public void run() {
                try {
                    fcHandle(data);
                } catch (Throwable e) {
                    fcLog("main.java", "onHandleMsg", 116, "worker err=" + e);
                }
            }
        });
    } catch (Throwable e) {
        fcLog("main.java", "onHandleMsg", 121, "submit err=" + e);
        fcHandle(data);
    }
}

void openSettings() {
    try {
        Object act = getTopActivity();
        if (act == null) {
            toast("没有可用页面，稍后再打开设置");
            fcLog("main.java", "openSettings", 131, "getTopActivity 为空");
            return;
        }
        String talker = "";
        try {
            talker = getTargetTalker();
        } catch (Throwable e) {
            fcLog("main.java", "openSettings", 138, "getTargetTalker err=" + e);
        }
        if (talker == null) talker = "";
        fcLog("main.java", "openSettings", 141, "talker=" + talker);
        fcShowMain((Context) act, talker.trim());
    } catch (Throwable e) {
        toast("无法打开设置");
        fcLog("main.java", "openSettings", 145, "err=" + e);
    }
}

boolean onClickSendBtn(String text) {
    try {
        if (text == null) return false;
        String t = text.trim();
        if (t.startsWith("\uFF03")) t = "#" + t.substring(1);
        if ("交单汇总".equals(t)) {
            fcLog("main.java", "onClickSendBtn", 153, "交单汇总");
            fcSoSummary();
            return true;
        }
        if (fcSoSummaryDirect(t)) {
            fcLog("main.java", "onClickSendBtn", 158, "交单汇总序号 text=" + t);
            return true;
        }
        if (!"#发车".equals(t)) return false;
        fcLog("main.java", "onClickSendBtn", 162, "打开配置");
        openSettings();
        return true;
    } catch (Throwable e) {
        fcLog("main.java", "onClickSendBtn", 166, "err=" + e);
        return false;
    }
}

void fcInstallNoForceBright() {
    fcLog("main.java", "fcInstallNoForceBright", 193, "开始");
    fcRemoveNoForceBright();
    fcHookPageBright("com.tencent.mm.plugin.offline.ui.WalletOfflineCoinPurseUI");
    fcHookPageBright("com.tencent.mm.plugin.collect.ui.WalletCollectQrCodeUI");
    fcHookPageBright("com.tencent.mm.plugin.collect.ui.CollectMainUI");
    fcHookPageBright("com.tencent.mm.plugin.collect.reward.ui.QrRewardMainUI");
    fcHookPageBright("com.tencent.mm.plugin.luckymoney.f2f.ui.LuckyMoneyF2FQRCodeUI");
    fcHookPageBright("com.tencent.mm.plugin.address.ui.QrcodeInvoiceUI");
    fcLog("main.java", "fcInstallNoForceBright", 201, "hooks=" + fcBrightHooks.size());
    fcResetShownBright();
}

void fcHookPageBright(String className) {
    Class clazz = null;
    try {
        clazz = findClass(className);
    } catch (Throwable e) {
        fcLog("main.java", "fcHookPageBright", 210, "findClass err class=" + className + " " + e);
        return;
    }
    if (clazz == null) {
        fcLog("main.java", "fcHookPageBright", 214, "找不到 class=" + className);
        return;
    }
    int hooked = 0;
    Class cursor = clazz;
    while (cursor != null) {
        String cursorName = "";
        try {
            cursorName = cursor.getName();
        } catch (Throwable e) {
            fcLog("main.java", "fcHookPageBright", 224, "className err class=" + className + " " + e);
            break;
        }
        if (cursorName == null || !cursorName.startsWith("com.tencent.")) break;
        Method[] methods = null;
        try {
            methods = cursor.getDeclaredMethods();
        } catch (Throwable e) {
            fcLog("main.java", "fcHookPageBright", 232, "getDeclaredMethods err class=" + cursorName + " " + e);
            break;
        }
        if (methods != null) {
            for (int i = 0; i < methods.length; i++) {
                Method method = methods[i];
                if (method == null) continue;
                String name = method.getName();
                if (!"onCreate".equals(name) && !"onResume".equals(name) && !"onStart".equals(name) && !"onWindowFocusChanged".equals(name)) continue;
                String key = cursorName + "#" + name;
                try {
                    key = method.toGenericString();
                } catch (Throwable ignored) {}
                if (fcBrightSeen.contains(key)) {
                    fcLog("main.java", "fcHookPageBright", 246, "已有 " + key);
                    continue;
                }
                try {
                    Object handle = hookAfter(method, new Consumer() {
                        public void accept(Object value) {
                            fcAfterPageBright(value);
                        }
                    });
                    fcBrightSeen.add(key);
                    if (handle != null) {
                        fcBrightHooks.add(handle);
                        hooked++;
                    }
                    fcLog("main.java", "fcHookPageBright", 260, "hooked " + key);
                } catch (Throwable e) {
                    fcLog("main.java", "fcHookPageBright", 262, "hookAfter err class=" + cursorName + " name=" + name + " " + e);
                }
            }
        }
        try {
            cursor = cursor.getSuperclass();
        } catch (Throwable e) {
            fcLog("main.java", "fcHookPageBright", 269, "superclass err class=" + cursorName + " " + e);
            break;
        }
    }
    fcLog("main.java", "fcHookPageBright", 273, "class=" + className + " hooked=" + hooked);
}

java.lang.reflect.Field fcBrightField(Object lp) {
    Class cursor = lp == null ? null : lp.getClass();
    while (cursor != null) {
        try {
            java.lang.reflect.Field field = cursor.getDeclaredField("screenBrightness");
            field.setAccessible(true);
            return field;
        } catch (Throwable ignored) {}
        cursor = cursor.getSuperclass();
    }
    return null;
}

float fcReadBright(Object lp) {
    try {
        java.lang.reflect.Field field = fcBrightField(lp);
        if (field == null) return -1f;
        return field.getFloat(lp);
    } catch (Throwable e) {
        fcLog("main.java", "fcReadBright", 295, "err=" + e);
        return -1f;
    }
}

void fcWriteBright(Object lp, float value) {
    try {
        java.lang.reflect.Field field = fcBrightField(lp);
        if (field == null) return;
        field.setFloat(lp, value);
    } catch (Throwable e) {
        fcLog("main.java", "fcWriteBright", 306, "err=" + e);
    }
}

void fcAfterPageBright(Object value) {
    try {
        XC_MethodHook.MethodHookParam param = (XC_MethodHook.MethodHookParam) value;
        if (param == null || param.thisObject == null) return;
        fcFollowSystem(param.thisObject, param.thisObject.getClass().getName());
    } catch (Throwable e) {
        fcLog("main.java", "fcAfterPageBright", 316, "err=" + e);
    }
}

void fcFollowSystem(Object activity, String from) {
    if (activity == null || fcBrightBusy) return;
    try {
        Object window = invokeMethod(activity, "getWindow");
        if (window == null) {
            fcLog("main.java", "fcFollowSystem", 325, "没有窗口 from=" + from);
            return;
        }
        Object lp = invokeMethod(window, "getAttributes");
        if (lp == null) {
            fcLog("main.java", "fcFollowSystem", 330, "没有参数 from=" + from);
            return;
        }
        float brightness = fcReadBright(lp);
        if (brightness < 0.8f) {
            if (fcBrightPage(from)) {
                fcLog("main.java", "fcFollowSystem", 336, "未改 from=" + from + " brightness=" + brightness);
            }
            return;
        }
        fcBrightBusy = true;
        fcWriteBright(lp, -1f);
        invokeMethod(window, "setAttributes", 1, new Object[]{lp});
        fcBrightBusy = false;
        fcLog("main.java", "fcFollowSystem", 344, "已改回系统亮度 from=" + from + " brightness=" + brightness);
    } catch (Throwable e) {
        fcBrightBusy = false;
        fcLog("main.java", "fcFollowSystem", 347, "err from=" + from + " " + e);
    }
}

boolean fcBrightPage(String name) {
    if (name == null) return false;
    return name.indexOf("WalletOfflineCoinPurseUI") >= 0
            || name.indexOf("WalletCollectQrCodeUI") >= 0
            || name.indexOf("CollectMainUI") >= 0
            || name.indexOf("QrRewardMainUI") >= 0
            || name.indexOf("LuckyMoneyF2FQRCodeUI") >= 0
            || name.indexOf("QrcodeInvoiceUI") >= 0;
}

void fcRemoveNoForceBright() {
    try {
        for (int i = 0; i < fcBrightHooks.size(); i++) {
            try {
                unhook(fcBrightHooks.get(i));
            } catch (Throwable ignored) {}
        }
    } catch (Throwable e) {
        fcLog("main.java", "fcRemoveNoForceBright", 369, "err=" + e);
    }
    try {
        fcBrightHooks.clear();
    } catch (Throwable ignored) {}
    try {
        fcBrightSeen.clear();
    } catch (Throwable ignored) {}
}

void fcResetShownBright() {
    try {
        Object act = getTopActivity();
        if (act == null) {
            fcLog("main.java", "fcResetShownBright", 383, "当前没有页面");
            return;
        }
        String from = "当前页面";
        try {
            from = act.getClass().getName();
        } catch (Throwable ignored) {}
        fcFollowSystem(act, from);
    } catch (Throwable e) {
        fcLog("main.java", "fcResetShownBright", 392, "err=" + e);
    }
}

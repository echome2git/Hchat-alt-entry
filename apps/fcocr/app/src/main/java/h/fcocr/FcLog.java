package h.fcocr;

import android.util.Log;

import java.io.File;
import java.io.FileOutputStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

final class FcLog {
    private static final Object LOCK = new Object();
    private static File file;

    private FcLog() {}

    static void init(android.content.Context context) {
        if (context == null) return;
        file = new File(context.getApplicationContext().getFilesDir(), "log.txt");
        i("日志文件 path=" + file.getAbsolutePath());
    }

    static void i(String msg) {
        StackTraceElement hit = caller();
        String fileName = hit == null || hit.getFileName() == null ? "?" : hit.getFileName();
        String method = hit == null ? "?" : hit.getMethodName();
        int line = hit == null ? -1 : hit.getLineNumber();
        String time = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.CHINA).format(new Date());
        String text = "[订单识别][" + fileName + "][" + method + "] t=" + System.currentTimeMillis()
            + " time=" + time + " line=" + line + " " + (msg == null ? "" : msg);
        try {
            Log.i("FcOcr", text);
        } catch (Throwable ignored) {
        }
        append(text);
    }

    static void err(String msg, Throwable error) {
        StringWriter sw = new StringWriter();
        if (error != null) error.printStackTrace(new PrintWriter(sw));
        i((msg == null ? "" : msg) + " err=" + error + " stack=" + sw);
    }

    private static StackTraceElement caller() {
        StackTraceElement[] stack = Thread.currentThread().getStackTrace();
        for (int i = 0; i < stack.length; i++) {
            String name = stack[i].getClassName();
            if (name == null) continue;
            if (name.equals(FcLog.class.getName())) continue;
            if (name.startsWith("java.lang.Thread")) continue;
            if (name.startsWith("dalvik.system.VMStack")) continue;
            return stack[i];
        }
        return null;
    }

    private static void append(String text) {
        File target = file;
        if (target == null) return;
        synchronized (LOCK) {
            FileOutputStream out = null;
            try {
                if (target.isFile() && target.length() > 2_000_000L) {
                    File old = new File(target.getParentFile(), "log.old.txt");
                    if (old.exists() && !old.delete()) {
                        Log.i("FcOcr", "旧日志删不掉 path=" + old.getAbsolutePath());
                    }
                    if (!target.renameTo(old)) {
                        Log.i("FcOcr", "日志轮转失败 path=" + target.getAbsolutePath());
                    }
                }
                out = new FileOutputStream(target, true);
                out.write(text.getBytes("UTF-8"));
                out.write('\n');
                out.flush();
            } catch (Throwable ignored) {
            } finally {
                try {
                    if (out != null) out.close();
                } catch (Throwable ignored) {
                }
            }
        }
    }
}

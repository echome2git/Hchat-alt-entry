package h.fcocr;

import android.content.Context;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

final class Recognizer {
    static final int MAX = 200;

    interface Listener {
        void onMessage(String taskId, String message);
        void onChanged(String taskId);
    }

    private final Context app;
    private final TaskStore store;
    private final OcrEngineHolder engine = new OcrEngineHolder();
    private final Handler main = new Handler(Looper.getMainLooper());
    private final CopyOnWriteArrayList<Listener> listeners = new CopyOnWriteArrayList<Listener>();
    private final ExecutorService pool = Executors.newSingleThreadExecutor(new java.util.concurrent.ThreadFactory() {
        public Thread newThread(Runnable r) {
            Thread thread = new Thread(r, "fcocr");
            thread.setPriority(Thread.NORM_PRIORITY - 1);
            return thread;
        }
    });
    private volatile String runningId = "";
    private volatile int runningIndex;
    private volatile int runningTotal;

    Recognizer(Context context, TaskStore store) {
        this.app = context.getApplicationContext();
        this.store = store;
    }

    void addListener(Listener listener) {
        if (listener != null) listeners.add(listener);
    }

    void removeListener(Listener listener) {
        listeners.remove(listener);
    }

    boolean running(String taskId) {
        return taskId != null && taskId.equals(runningId);
    }

    int index() {
        return runningIndex;
    }

    int total() {
        return runningTotal;
    }

    void enqueue(final String taskId, List<Uri> uris) {
        if (taskId == null || uris == null || uris.isEmpty()) return;
        final ArrayList<Uri> copy = new ArrayList<Uri>(uris);
        pool.execute(new Runnable() {
            public void run() {
                recognize(taskId, copy);
            }
        });
    }

    private void recognize(String taskId, List<Uri> uris) {
        TaskStore.Task task = store.load(taskId);
        if (task == null) {
            FcLog.i("任务不存在 id=" + taskId);
            message(taskId, "任务不存在");
            return;
        }
        int room = MAX - task.bills.size();
        if (room <= 0) {
            FcLog.i("已达上限 id=" + taskId + " bills=" + task.bills.size());
            message(taskId, "单个任务最多 " + MAX + " 张");
            return;
        }
        if (uris.size() > room) {
            FcLog.i("截断图片 id=" + taskId + " picked=" + uris.size() + " room=" + room);
            message(taskId, "最多再收 " + room + " 张，多出的没有加入");
            uris = new ArrayList<Uri>(uris.subList(0, room));
        }
        String err = engine.ensure(app);
        if (err.length() > 0) {
            message(taskId, err);
            return;
        }
        runningId = taskId;
        runningTotal = uris.size();
        runningIndex = 0;
        changed(taskId);
        try {
            for (int i = 0; i < uris.size(); i++) {
                runningIndex = i + 1;
                changed(taskId);
                String rel = store.copyImage(taskId, uris.get(i), i);
                Bill bill;
                if (rel == null) {
                    bill = Bill.fail("图片读取失败");
                } else {
                    File file = store.imageFile(taskId, rel);
                    bill = engine.recognize(app, file.getAbsolutePath());
                    bill.image = rel;
                }
                synchronized (store) {
                    TaskStore.Task fresh = store.load(taskId);
                    if (fresh == null) {
                        FcLog.i("识别中任务被删 id=" + taskId);
                        return;
                    }
                    fresh.bills.add(bill);
                    Stats.apply(fresh.bills);
                    store.save(fresh);
                }
                FcLog.i("完成一张 id=" + taskId + " index=" + (i + 1) + "/" + uris.size()
                    + " duplicate=" + bill.duplicate + " counted=" + bill.counted
                    + " error=" + bill.error + " 商户=" + bill.title
                    + " 原价=" + bill.origin + " 实付价=" + bill.paid
                    + " 尾号=" + bill.tail + " 时间=" + bill.time);
                changed(taskId);
            }
        } catch (Throwable e) {
            FcLog.err("识别任务失败 id=" + taskId, e);
            message(taskId, "识别失败");
        } finally {
            if (taskId.equals(runningId)) runningId = "";
            changed(taskId);
        }
    }

    private void message(final String taskId, final String text) {
        main.post(new Runnable() {
            public void run() {
                for (Listener listener : listeners) listener.onMessage(taskId, text);
            }
        });
    }

    private void changed(final String taskId) {
        main.post(new Runnable() {
            public void run() {
                for (Listener listener : listeners) listener.onChanged(taskId);
            }
        });
    }
}

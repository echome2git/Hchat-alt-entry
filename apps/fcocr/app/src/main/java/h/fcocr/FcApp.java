package h.fcocr;

import android.app.Activity;
import android.app.Application;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;

public final class FcApp extends Application {
    private static FcApp instance;
    private TaskStore store;
    private Recognizer recognizer;
    private Activity front;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable tick = new Runnable() {
        public void run() {
            Activity activity = front;
            if (activity != null && !activity.isFinishing() && !(activity instanceof LicenseActivity)) {
                if (!License.activated(activity)) License.enter(activity);
            }
            handler.postDelayed(this, 30000);
        }
    };

    @Override
    public void onCreate() {
        super.onCreate();
        instance = this;
        FcLog.init(this);
        store = new TaskStore(this);
        recognizer = new Recognizer(this, store);
        registerActivityLifecycleCallbacks(new ActivityLifecycleCallbacks() {
            public void onActivityCreated(Activity activity, Bundle savedInstanceState) {}

            public void onActivityStarted(Activity activity) {}

            public void onActivityResumed(Activity activity) {
                front = activity;
                if (activity instanceof LicenseActivity || activity.isFinishing()) return;
                if (!License.activated(activity)) License.enter(activity);
            }

            public void onActivityPaused(Activity activity) {
                if (front == activity) front = null;
            }

            public void onActivityStopped(Activity activity) {}

            public void onActivitySaveInstanceState(Activity activity, Bundle outState) {}

            public void onActivityDestroyed(Activity activity) {
                if (front == activity) front = null;
            }
        });
        handler.postDelayed(tick, 30000);
        FcLog.i("应用启动");
    }

    static TaskStore store() {
        return instance.store;
    }

    static Recognizer recognizer() {
        return instance.recognizer;
    }
}

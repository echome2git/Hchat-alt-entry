package h.fcocr;

import android.content.Context;
import android.os.Build;

import com.benjaminwan.ocrlibrary.OcrEngine;

final class OcrEngineHolder {
    private final Object lock = new Object();
    private OcrEngine engine;
    private boolean loaded;
    private String fatal = "";

    String ensure(Context context) {
        synchronized (lock) {
            if (engine != null) return "";
            if (fatal.length() > 0) return fatal;
            if (!arm64()) {
                fatal = "当前设备不是 arm64，无法识别";
                FcLog.i(fatal);
                return fatal;
            }
            try {
                if (!loaded) {
                    FcLog.i("开始加载 libonnxruntime.so");
                    System.loadLibrary("onnxruntime");
                    FcLog.i("开始加载 libRapidOcr.so");
                    System.loadLibrary("RapidOcr");
                    loaded = true;
                }
                OcrEngine created = new OcrEngine();
                boolean ok = created.init(
                    context.getApplicationContext().getAssets(),
                    4,
                    "ch_PP-OCRv3_det_infer.onnx",
                    "ch_ppocr_mobile_v2.0_cls_infer.onnx",
                    "ch_PP-OCRv3_rec_infer.onnx",
                    "ppocr_keys_v1.txt"
                );
                FcLog.i("init=" + ok);
                if (!ok) return "识别引擎初始化失败";
                engine = created;
                return "";
            } catch (Throwable e) {
                FcLog.err("识别引擎加载失败", e);
                String msg = String.valueOf(e);
                if (msg.indexOf("page") >= 0 || msg.indexOf("align") >= 0) {
                    fatal = "识别引擎加载失败，系统页大小可能不兼容";
                } else {
                    fatal = "识别引擎加载失败";
                }
                return fatal;
            }
        }
    }

    Bill recognize(Context context, String path) {
        synchronized (lock) {
            String err = ensure(context);
            if (err.length() > 0) return Bill.fail(err);
            return BillParser.analyze(engine, path);
        }
    }

    private static boolean arm64() {
        try {
            if (Build.VERSION.SDK_INT >= 23 && !android.os.Process.is64Bit()) {
                FcLog.i("进程不是 64 位");
                return false;
            }
            String[] abis = Build.SUPPORTED_ABIS;
            String primary = abis != null && abis.length > 0 ? abis[0] : "";
            FcLog.i("primary=" + primary);
            return "arm64-v8a".equals(primary);
        } catch (Throwable e) {
            FcLog.err("读取 ABI 失败", e);
            return false;
        }
    }
}

package com.benjaminwan.ocrlibrary;

import android.content.res.AssetManager;
import android.graphics.Bitmap;

public class OcrEngine {
    public native boolean init(AssetManager assetManager, int numThread, String detName, String clsName,
                               String recName, String keysName);

    public native OcrResult detect(Bitmap input, Bitmap output, int padding, int maxSideLen,
                                   float boxScoreThresh, float boxThresh, float unClipRatio,
                                   boolean doAngle, boolean mostAngle);
}

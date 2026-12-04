package com.benjaminwan.ocrlibrary;

import android.graphics.Bitmap;

import java.util.ArrayList;

public class OcrResult {
    public double dbNetTime;
    public ArrayList textBlocks;
    public Bitmap boxImg;
    public double detectTime;
    public String strRes;

    public OcrResult(double dbNetTime, ArrayList textBlocks, Bitmap boxImg, double detectTime, String strRes) {
        this.dbNetTime = dbNetTime;
        this.textBlocks = textBlocks;
        this.boxImg = boxImg;
        this.detectTime = detectTime;
        this.strRes = strRes;
    }
}

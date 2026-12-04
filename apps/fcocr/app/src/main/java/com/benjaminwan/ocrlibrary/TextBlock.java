package com.benjaminwan.ocrlibrary;

import java.util.ArrayList;

public class TextBlock {
    public ArrayList boxPoint;
    public float boxScore;
    public int angleIndex;
    public float angleScore;
    public double angleTime;
    public String text;
    public float[] charScores;
    public double crnnTime;
    public double blockTime;

    public TextBlock(ArrayList boxPoint, float boxScore, int angleIndex, float angleScore,
                     double angleTime, String text, float[] charScores, double crnnTime, double blockTime) {
        this.boxPoint = boxPoint;
        this.boxScore = boxScore;
        this.angleIndex = angleIndex;
        this.angleScore = angleScore;
        this.angleTime = angleTime;
        this.text = text;
        this.charScores = charScores;
        this.crnnTime = crnnTime;
        this.blockTime = blockTime;
    }
}

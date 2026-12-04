package h.fcocr;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;

import com.benjaminwan.ocrlibrary.OcrEngine;
import com.benjaminwan.ocrlibrary.OcrResult;
import com.benjaminwan.ocrlibrary.Point;
import com.benjaminwan.ocrlibrary.TextBlock;

import java.util.ArrayList;

final class BillParser {
    private static final String[] LABELS = new String[] {
        "优惠信息", "订单金额", "当前状态", "付款方式", "订单时间",
        "交易流水号", "付款凭证号", "商户订单号",
        "支付时间", "支付方式", "商户全称", "收单机构",
        "交易单号", "商户单号", "转账说明", "收款方",
        "商品", "优惠", "原价", "实付金额", "支付金额", "实付", "交易时间",
        "银行卡号", "卡号"
    };

    private BillParser() {}

    static final class Row {
        int i;
        String text = "";
        String compact = "";
        int x;
        int y;
        int w;
        int h;
        boolean label;
        String name = "";
        String extra = "";
        boolean money;
    }

    static Bill analyze(OcrEngine engine, String path) {
        Bitmap src = null;
        Bitmap outBmp = null;
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(path, bounds);
            int sample = 1;
            long pixels = (long) bounds.outWidth * (long) bounds.outHeight;
            while (sample < 8 && pixels / ((long) sample * sample) > 4000000L) sample = sample * 2;
            FcLog.i("path=" + path + " bounds=" + bounds.outWidth + "x" + bounds.outHeight + " sample=" + sample);
            BitmapFactory.Options opt = new BitmapFactory.Options();
            opt.inSampleSize = sample;
            opt.inPreferredConfig = Bitmap.Config.ARGB_8888;
            src = BitmapFactory.decodeFile(path, opt);
            if (src == null) {
                FcLog.i("解码失败 path=" + path);
                return Bill.fail("图片解码失败");
            }
            if (src.getConfig() != Bitmap.Config.ARGB_8888) {
                Bitmap copy = src.copy(Bitmap.Config.ARGB_8888, false);
                src.recycle();
                src = copy;
            }
            if (src == null) return Bill.fail("图片解码失败");
            outBmp = Bitmap.createBitmap(src.getWidth(), src.getHeight(), Bitmap.Config.ARGB_8888);
            long t0 = System.currentTimeMillis();
            OcrResult result = engine.detect(src, outBmp, 50, 2560, 0.5f, 0.3f, 1.6f, true, true);
            FcLog.i("detect costMs=" + (System.currentTimeMillis() - t0)
                + " result=" + (result == null ? "null" : result.getClass().getName()));
            if (result == null) return Bill.fail("没有识别结果");
            ArrayList<Row> rows = rows(result, src.getWidth(), src.getHeight());
            return build(rows, src.getWidth(), src.getHeight());
        } catch (Throwable e) {
            FcLog.err("识别失败 path=" + path, e);
            return Bill.fail("识别失败");
        } finally {
            recycle(src, "原图");
            recycle(outBmp, "结果图");
        }
    }

    private static void recycle(Bitmap bitmap, String name) {
        try {
            if (bitmap != null && !bitmap.isRecycled()) bitmap.recycle();
        } catch (Throwable e) {
            FcLog.i("回收" + name + "失败 err=" + e);
        }
    }

    private static String labelName(String compact) {
        if (compact == null || compact.length() == 0) return "";
        for (int i = 0; i < LABELS.length; i++) {
            if (LABELS[i].equals(compact)) return LABELS[i];
            if (compact.startsWith(LABELS[i]) && compact.length() > LABELS[i].length()) return LABELS[i];
        }
        return "";
    }

    private static boolean moneyText(String compact) {
        if (compact == null || compact.length() == 0) return false;
        boolean currency = compact.indexOf("¥") >= 0 || compact.indexOf("￥") >= 0 || compact.indexOf("\u00a5") >= 0;
        int digits = 0;
        boolean dot = false;
        for (int i = 0; i < compact.length(); i++) {
            char c = compact.charAt(i);
            if (c >= '0' && c <= '9') {
                digits++;
                continue;
            }
            if (c == '-' || c == ',' || c == '，' || c == '－') continue;
            if (c == '.' || c == '．') {
                dot = true;
                continue;
            }
            if (currency && (c == '¥' || c == '￥' || c == '\u00a5')) continue;
            return false;
        }
        if (digits == 0) return false;
        if (!dot && !currency && digits > 8) return false;
        return true;
    }

    private static boolean chrome(String compact) {
        if (compact == null) return false;
        if (compact.indexOf("交易详情") >= 0) return true;
        if (compact.indexOf("账单详情") >= 0) return true;
        return "微信支付".equals(compact);
    }

    private static boolean noise(String compact) {
        if (compact == null) return false;
        if (compact.matches("\\d{1,2}:\\d{2}")) return true;
        return compact.matches("\\d{1,2}:\\d{2}:\\d{2}");
    }

    private static boolean statusBar(String compact) {
        if (compact == null || compact.length() == 0) return false;
        if (noise(compact)) return true;
        if (!compact.matches(".*\\d{1,2}:\\d{2}.*")) return false;
        for (int i = 0; i < compact.length(); i++) {
            char c = compact.charAt(i);
            if (c >= 0x4e00 && c <= 0x9fff) return false;
        }
        return true;
    }

    private static boolean realAmount(String compact) {
        if (!moneyText(compact)) return false;
        boolean currency = compact.indexOf("¥") >= 0 || compact.indexOf("￥") >= 0 || compact.indexOf("\u00a5") >= 0;
        boolean dot = compact.indexOf('.') >= 0 || compact.indexOf('．') >= 0;
        int digits = 0;
        for (int i = 0; i < compact.length(); i++) {
            char c = compact.charAt(i);
            if (c >= '0' && c <= '9') digits++;
        }
        return digits >= 2 && (currency || dot);
    }

    private static void sortRows(ArrayList<Row> rows) {
        for (int i = 1; i < rows.size(); i++) {
            Row cur = rows.get(i);
            int j = i;
            while (j > 0) {
                Row prev = rows.get(j - 1);
                if (cur.y > prev.y || (cur.y == prev.y && cur.x >= prev.x)) break;
                rows.set(j, prev);
                j--;
            }
            rows.set(j, cur);
        }
    }

    @SuppressWarnings("unchecked")
    private static ArrayList<Row> rows(OcrResult result, int imgW, int imgH) {
        ArrayList<Row> rows = new ArrayList<Row>();
        Object strObj = result.strRes;
        FcLog.i("img=" + imgW + "x" + imgH + " strRes=" + strObj);
        ArrayList blocks = result.textBlocks;
        if (blocks == null) {
            FcLog.i("textBlocks 为空");
            return rows;
        }
        for (int i = 0; i < blocks.size(); i++) {
            Object blockObj = blocks.get(i);
            if (!(blockObj instanceof TextBlock)) continue;
            TextBlock block = (TextBlock) blockObj;
            String text = block.text == null ? "" : block.text.trim();
            int minX = Integer.MAX_VALUE;
            int minY = Integer.MAX_VALUE;
            int maxX = 0;
            int maxY = 0;
            ArrayList pts = block.boxPoint;
            if (pts != null) {
                for (int p = 0; p < pts.size(); p++) {
                    Object pt = pts.get(p);
                    if (!(pt instanceof Point)) continue;
                    int x = ((Point) pt).x;
                    int y = ((Point) pt).y;
                    if (x < minX) minX = x;
                    if (y < minY) minY = y;
                    if (x > maxX) maxX = x;
                    if (y > maxY) maxY = y;
                }
            }
            if (minX == Integer.MAX_VALUE) minX = 0;
            if (minY == Integer.MAX_VALUE) minY = 0;
            int w = maxX - minX;
            int h = maxY - minY;
            if (w < 0) w = 0;
            if (h < 0) h = 0;
            String compact = Money.compact(text);
            String label = "";
            String extra = "";
            if (minX < imgW * 42 / 100) {
                label = labelName(compact);
                if (label.length() > 0 && compact.startsWith(label) && compact.length() > label.length()) {
                    extra = compact.substring(label.length());
                }
            }
            Row row = new Row();
            row.i = i;
            row.text = text;
            row.compact = compact;
            row.x = minX;
            row.y = minY;
            row.w = w;
            row.h = h;
            row.label = label.length() > 0;
            row.name = label;
            row.extra = extra;
            row.money = moneyText(compact);
            rows.add(row);
            FcLog.i("block i=" + i + " x=" + minX + " y=" + minY
                + " w=" + w + " h=" + h + " label=" + label + " money=" + row.money + " text=" + text);
        }
        sortRows(rows);
        return rows;
    }

    private static Row nextLabel(ArrayList<Row> rows, Row label) {
        Row best = null;
        for (int i = 0; i < rows.size(); i++) {
            Row row = rows.get(i);
            if (!row.label || row.i == label.i) continue;
            if (row.y < label.y || (row.y == label.y && row.x <= label.x)) continue;
            if (best == null || row.y < best.y || (row.y == best.y && row.x < best.x)) best = row;
        }
        return best;
    }

    private static String value(ArrayList<Row> rows, String name, int imgW) {
        Row label = null;
        for (int i = 0; i < rows.size(); i++) {
            Row row = rows.get(i);
            if (row.label && name.equals(row.name)) {
                label = row;
                break;
            }
        }
        if (label == null) return null;
        int fromY = label.y - label.h;
        if (fromY < 0) fromY = 0;
        int toY = Integer.MAX_VALUE;
        Row next = nextLabel(rows, label);
        if (next != null) toY = next.y;
        int minX = imgW * 18 / 100;
        StringBuilder sb = new StringBuilder();
        if (label.extra != null && label.extra.length() > 0) sb.append(label.extra);
        for (int i = 0; i < rows.size(); i++) {
            Row row = rows.get(i);
            if (row.label) continue;
            if (row.y < fromY || row.y >= toY) continue;
            if (row.x < minX) continue;
            String text = row.text == null ? "" : row.text.trim();
            if (text.length() == 0 || "null".equals(text)) continue;
            sb.append(text);
        }
        return sb.toString();
    }

    private static String pick(ArrayList<Row> rows, int imgW, String[] names) {
        if (names == null) return "";
        for (int i = 0; i < names.length; i++) {
            String value = value(rows, names[i], imgW);
            if (value != null && value.length() > 0) return value;
        }
        return "";
    }

    private static Row paidRow(ArrayList<Row> rows, int imgH) {
        int limitY = Integer.MAX_VALUE;
        int minCenter = imgH * 8 / 100;
        for (int i = 0; i < rows.size(); i++) {
            Row row = rows.get(i);
            if (!row.label) continue;
            if (row.y < limitY) limitY = row.y;
        }
        for (int kind = 0; kind < 2; kind++) {
            for (int pass = 0; pass < 2; pass++) {
                Row best = null;
                int bestH = -1;
                int bestY = Integer.MAX_VALUE;
                for (int i = 0; i < rows.size(); i++) {
                    Row row = rows.get(i);
                    if (!row.money) continue;
                    if (kind == 0 && !realAmount(row.compact)) continue;
                    int center = row.y + row.h / 2;
                    if (center < minCenter) continue;
                    if (pass == 0 && limitY != Integer.MAX_VALUE && center >= limitY) continue;
                    if (row.h > bestH || (row.h == bestH && row.y < bestY)) {
                        best = row;
                        bestH = row.h;
                        bestY = row.y;
                    }
                }
                if (best != null) {
                    FcLog.i("实付行 kind=" + kind + " text=" + best.text + " y=" + bestY + " h=" + bestH);
                    return best;
                }
            }
        }
        return null;
    }

    private static String title(ArrayList<Row> rows, int imgW, int imgH) {
        Row paid = paidRow(rows, imgH);
        int anchor = -1;
        if (paid != null) anchor = paid.y + paid.h / 2;
        if (anchor < 0) {
            for (int i = 0; i < rows.size(); i++) {
                Row row = rows.get(i);
                if (!row.label) continue;
                anchor = row.y;
                break;
            }
        }
        if (anchor < 0) anchor = imgH / 2;
        int top = Integer.MAX_VALUE;
        for (int i = 0; i < rows.size(); i++) {
            Row row = rows.get(i);
            String text = row.text == null ? "" : row.text.trim();
            if (text.length() == 0 || "null".equals(text)) continue;
            if (row.y < top) top = row.y;
        }
        if (top == Integer.MAX_VALUE) top = 0;
        int band = imgH * 4 / 100;
        int bandBottom = top;
        for (int i = 0; i < rows.size(); i++) {
            Row row = rows.get(i);
            if (row.y > top + band) continue;
            int bottom = row.y + row.h;
            if (bottom > bandBottom) bandBottom = bottom;
        }
        int gap = imgH * 6 / 100;
        int centerBand = imgW * 22 / 100;
        String title = "";
        int usedFloor = bandBottom;
        boolean centered = false;
        for (int pass = 0; pass < 3; pass++) {
            int floorY = pass < 2 ? bandBottom + gap : bandBottom;
            boolean needCenter = pass != 1;
            title = "";
            int best = Integer.MIN_VALUE;
            for (int i = 0; i < rows.size(); i++) {
                Row row = rows.get(i);
                if (row.label || row.money) continue;
                if (chrome(row.compact) || statusBar(row.compact)) continue;
                String text = row.text == null ? "" : row.text.trim();
                if (text.length() < 2 || "null".equals(text)) continue;
                int midY = row.y + row.h / 2;
                if (midY < floorY || midY >= anchor) continue;
                int dx = Math.abs(row.x + row.w / 2 - imgW / 2);
                if (needCenter && dx > centerBand) continue;
                int score = midY * 1000 - dx;
                if (score > best) {
                    best = score;
                    title = text;
                    usedFloor = floorY;
                    centered = needCenter;
                }
            }
            if (title.length() > 0) break;
        }
        FcLog.i("商户=" + title + " bandBottom=" + bandBottom
            + " floor=" + usedFloor + " anchor=" + anchor + " centered=" + centered);
        return title;
    }

    private static Bill build(ArrayList<Row> rows, int imgW, int imgH) {
        Row paidHit = paidRow(rows, imgH);
        String paidRaw = paidHit == null ? "" : paidHit.text;
        String merchant = title(rows, imgW, imgH);
        String originRaw = pick(rows, imgW, new String[] { "原价", "订单金额" });
        String paid = Money.amount(paidRaw);
        if (paid.length() == 0) {
            paid = Money.amount(pick(rows, imgW, new String[] { "实付金额", "支付金额", "实付" }));
        }
        String time = Money.time(pick(rows, imgW, new String[] { "支付时间", "订单时间", "交易时间" }));
        String pay = Money.show(pick(rows, imgW, new String[] { "付款方式", "支付方式" }));
        String cardLine = Money.show(pick(rows, imgW, new String[] { "银行卡号", "卡号" }));
        String tail = Money.tail(pay);
        if (tail.length() == 0) tail = Money.tail(cardLine);
        if (pay.length() == 0) pay = cardLine;
        String discount = Money.show(pick(rows, imgW, new String[] { "优惠信息", "优惠" }));
        Bill bill = new Bill();
        bill.title = merchant == null ? "" : merchant.trim();
        bill.paid = paid;
        bill.origin = Money.amount(originRaw);
        bill.time = time;
        bill.pay = pay;
        bill.tail = tail;
        bill.discount = discount;
        FcLog.i("项目=" + bill.title
            + " 实付价=" + bill.paid + " 原价=" + bill.origin
            + " 时间=" + bill.time + " 支付方式=" + bill.pay
            + " 卡号栏=" + cardLine
            + " 尾号=" + bill.tail + " 优惠=" + bill.discount);
        return bill;
    }
}

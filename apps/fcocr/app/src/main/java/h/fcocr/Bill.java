package h.fcocr;

import org.json.JSONObject;

final class Bill {
    String image = "";
    String title = "";
    String paid = "";
    String origin = "";
    String time = "";
    String pay = "";
    String tail = "";
    String discount = "";
    String error = "";
    boolean duplicate;
    boolean counted;

    static Bill fail(String error) {
        Bill bill = new Bill();
        bill.error = error == null || error.length() == 0 ? "识别失败" : error;
        return bill;
    }

    JSONObject toJson() throws Exception {
        JSONObject o = new JSONObject();
        o.put("image", image);
        o.put("title", title);
        o.put("paid", paid);
        o.put("origin", origin);
        o.put("time", time);
        o.put("pay", pay);
        o.put("tail", tail);
        o.put("discount", discount);
        o.put("error", error);
        return o;
    }

    static Bill fromJson(JSONObject o) {
        Bill bill = new Bill();
        if (o == null) return bill;
        bill.image = o.optString("image", "");
        bill.title = o.optString("title", "");
        bill.paid = o.optString("paid", "");
        bill.origin = o.optString("origin", "");
        bill.time = o.optString("time", "");
        bill.pay = o.optString("pay", "");
        bill.tail = o.optString("tail", "");
        bill.discount = o.optString("discount", "");
        bill.error = o.optString("error", "");
        return bill;
    }
}

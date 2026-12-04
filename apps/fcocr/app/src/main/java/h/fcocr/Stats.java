package h.fcocr;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;

final class Stats {
    private Stats() {}

    static String cardOf(Bill bill) {
        if (bill == null) return "";
        if (bill.tail != null && bill.tail.length() > 0) return bill.tail;
        String pay = bill.pay == null ? "" : bill.pay;
        if (pay.indexOf("余额") >= 0) return "余额";
        if (pay.indexOf("零钱") >= 0) return "零钱";
        return "";
    }

    static String amountOf(Bill bill) {
        if (bill == null) return "";
        if (bill.paid != null && bill.paid.length() > 0) return bill.paid;
        return bill.origin == null ? "" : bill.origin;
    }

    static String keyOf(Bill bill) {
        String card = cardOf(bill);
        String time = Money.keyTime(bill == null ? "" : bill.time);
        String amount = amountOf(bill);
        if (card.length() == 0 && time.length() == 0 && amount.length() == 0) return "";
        return card + "\n" + time + "\n" + amount;
    }

    static boolean unrecognized(Bill bill) {
        return !complete(bill);
    }

    static boolean complete(Bill bill) {
        if (bill == null) return false;
        if (bill.error != null && bill.error.length() > 0) return false;
        return bill.origin != null && bill.origin.length() > 0
            && bill.paid != null && bill.paid.length() > 0
            && bill.pay != null && bill.pay.length() > 0
            && bill.time != null && bill.time.length() > 0;
    }

    static void apply(List<Bill> bills) {
        HashSet<String> seen = new HashSet<String>();
        if (bills == null) return;
        for (int i = 0; i < bills.size(); i++) {
            Bill bill = bills.get(i);
            bill.duplicate = false;
            bill.counted = complete(bill);
            if (!bill.counted) continue;
            String key = keyOf(bill);
            if (key.length() == 0) continue;
            if (seen.contains(key)) {
                bill.duplicate = true;
                bill.counted = false;
                continue;
            }
            seen.add(key);
        }
    }

    static boolean matchTail(Bill bill, String query) {
        if (query == null) return true;
        String q = query.trim();
        if (q.length() == 0) return true;
        String tail = bill == null || bill.tail == null ? "" : bill.tail;
        String card = cardOf(bill);
        String pay = bill == null || bill.pay == null ? "" : bill.pay;
        boolean digits = true;
        for (int i = 0; i < q.length(); i++) {
            char c = q.charAt(i);
            if (c < '0' || c > '9') {
                digits = false;
                break;
            }
        }
        if (digits) return tail.endsWith(q) || card.endsWith(q);
        return card.indexOf(q) >= 0 || pay.indexOf(q) >= 0 || tail.indexOf(q) >= 0;
    }

    static String formula(List<Bill> bills, boolean origin) {
        StringBuilder sb = new StringBuilder();
        long sum = 0L;
        int n = bills == null ? 0 : bills.size();
        for (int i = 0; i < n; i++) {
            Bill bill = bills.get(i);
            String num = origin ? bill.origin : bill.paid;
            if (num == null || num.length() == 0) num = "0.00";
            if (sb.length() > 0) sb.append('+');
            sb.append(num);
            sum += Money.cents(num);
        }
        if (sb.length() == 0) sb.append("0.00");
        sb.append('=').append(Money.text(sum));
        return sb.toString();
    }

    static String report(List<Bill> bills, String tailQuery) {
        String q = tailQuery == null ? "" : tailQuery.trim();
        ArrayList<Bill> use = new ArrayList<Bill>();
        int removed = 0;
        int ignored = 0;
        int miss = 0;
        int n = bills == null ? 0 : bills.size();
        for (int i = 0; i < n; i++) {
            Bill bill = bills.get(i);
            if (!matchTail(bill, q)) continue;
            if (bill.duplicate) {
                removed++;
                continue;
            }
            if (!bill.counted) {
                ignored++;
                continue;
            }
            if (bill.origin == null || bill.origin.length() == 0) miss++;
            if (bill.paid == null || bill.paid.length() == 0) miss++;
            use.add(bill);
        }
        String text = "原价：" + formula(use, true)
            + "\n实付价：" + formula(use, false)
            + "\n单数：" + use.size()
            + "\n去重：去掉 " + removed + " 笔";
        if (ignored > 0) text = text + "\n未计入：" + ignored + " 张";
        if (miss > 0) text = text + "\n未识别金额：" + miss + " 处，按 0 计入";
        if (q.length() > 0) text = "尾号 " + q + "\n" + text;
        return text;
    }

    static String paidTotal(List<Bill> bills) {
        long sum = 0L;
        int n = bills == null ? 0 : bills.size();
        int count = 0;
        for (int i = 0; i < n; i++) {
            Bill bill = bills.get(i);
            if (!bill.counted) continue;
            count++;
            sum += Money.cents(bill.paid);
        }
        return count + " 单，实付 " + Money.text(sum);
    }
}

package h.fcocr;

import org.junit.Test;

import java.util.ArrayList;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class StatsTest {
    @Test
    public void moneyAndTail() {
        assertEquals(1234L, Money.cents("12.34"));
        assertEquals(1230L, Money.cents("12.3"));
        assertEquals(1235L, Money.cents("12.345"));
        assertEquals(1300L, Money.cents("12.995"));
        assertEquals("10.00", Money.amount("－¥10"));
        assertEquals("8102", Money.tail("建设银行银联信用卡[8102]"));
        assertEquals("8102", Money.tail("信用卡（8102）"));
        assertEquals("", Money.time("2026-12-02 08:10:09").contains("08:10:09") ? "" : "miss");
        String cut = Money.time("2026-12-02 08:10:091234567890");
        assertTrue(cut.endsWith("08:10:09"));
        assertFalse(cut.contains("123"));
    }

    @Test
    public void dedupAndReport() {
        Bill first = bill("10.00", "8.00", "信用卡[8102]", "2026-12-02 08:10:09", "8102");
        Bill again = bill("10.00", "8.00", "信用卡[8102]", "2026-12-02 08:10:09", "8102");
        Bill other = bill("3.00", "3.00", "零钱", "2026-12-02 09:00:00", "");
        Bill blank = new Bill();
        blank.pay = "余额";
        ArrayList<Bill> bills = new ArrayList<Bill>();
        bills.add(first);
        bills.add(again);
        bills.add(other);
        bills.add(blank);
        bills.add(blank);
        Stats.apply(bills);
        assertTrue(first.counted);
        assertTrue(again.duplicate);
        assertFalse(again.counted);
        assertTrue(other.counted);
        assertEquals("零钱", Stats.cardOf(other));
        assertFalse(blank.counted);
        assertFalse(blank.duplicate);
        assertTrue(Stats.unrecognized(blank));
        assertFalse(Stats.unrecognized(first));
        assertFalse(Stats.unrecognized(again));
        assertTrue(Stats.matchTail(first, "02"));
        assertFalse(Stats.matchTail(other, "8102"));
        assertTrue(Stats.matchTail(other, "零钱"));
        String report = Stats.report(bills, "");
        assertTrue(report.contains("原价：10.00+3.00=13.00"));
        assertTrue(report.contains("实付价：8.00+3.00=11.00"));
        assertTrue(report.contains("单数：2"));
        assertTrue(report.contains("去掉 1 笔"));
        assertTrue(report.contains("未计入：2 张"));
        String tail = Stats.report(bills, "8102");
        assertTrue(tail.startsWith("尾号 8102"));
        assertTrue(tail.contains("单数：1"));
        assertTrue(tail.contains("去掉 1 笔"));
    }

    private static Bill bill(String origin, String paid, String pay, String time, String tail) {
        Bill bill = new Bill();
        bill.origin = origin;
        bill.paid = paid;
        bill.pay = pay;
        bill.time = time;
        bill.tail = tail;
        bill.title = "商户";
        return bill;
    }
}

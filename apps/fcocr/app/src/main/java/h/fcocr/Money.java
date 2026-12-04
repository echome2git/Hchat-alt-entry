package h.fcocr;

final class Money {
    private Money() {}

    static char half(char c) {
        if (c >= '０' && c <= '９') return (char) ('0' + (c - '０'));
        if (c == '．') return '.';
        if (c == '－' || c == '—' || c == '–') return '-';
        return c;
    }

    static String halfText(String text) {
        if (text == null) return "";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < text.length(); i++) sb.append(half(text.charAt(i)));
        return sb.toString();
    }

    static String compact(String text) {
        if (text == null) return "";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == ' ' || c == '\n' || c == '\r' || c == '\t' || c == '\u3000') continue;
            sb.append(c);
        }
        return sb.toString();
    }

    static String show(String text) {
        if (text == null) return "";
        StringBuilder sb = new StringBuilder();
        boolean gap = false;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == ' ' || c == '\n' || c == '\r' || c == '\t' || c == '\u3000') {
                gap = sb.length() > 0;
                continue;
            }
            if (gap) {
                sb.append(' ');
                gap = false;
            }
            sb.append(c);
        }
        return sb.toString();
    }

    static String field(String text) {
        String s = show(text);
        if ("null".equals(s)) return "";
        return s;
    }

    static long cents(String amount) {
        if (amount == null) return 0L;
        String s = halfText(amount).trim();
        int dot = s.indexOf('.');
        String whole = dot >= 0 ? s.substring(0, dot) : s;
        String frac = dot >= 0 ? s.substring(dot + 1) : "";
        long yuan = 0L;
        boolean any = false;
        for (int i = 0; i < whole.length(); i++) {
            char c = whole.charAt(i);
            if (c < '0' || c > '9') continue;
            any = true;
            yuan = yuan * 10L + (c - '0');
        }
        long fen = 0L;
        int fracDigits = 0;
        for (int i = 0; i < frac.length() && fracDigits < 3; i++) {
            char c = frac.charAt(i);
            if (c < '0' || c > '9') continue;
            any = true;
            if (fracDigits < 2) fen = fen * 10L + (c - '0');
            fracDigits++;
            if (fracDigits == 3 && c >= '5') fen++;
        }
        if (!any) return 0L;
        if (fracDigits == 0) fen = 0L;
        else if (fracDigits == 1) fen = fen * 10L;
        if (fen >= 100L) {
            yuan += fen / 100L;
            fen = fen % 100L;
        }
        return yuan * 100L + fen;
    }

    static String text(long cents) {
        if (cents < 0) cents = -cents;
        long yuan = cents / 100L;
        long fen = cents % 100L;
        String frac = fen < 10L ? "0" + fen : String.valueOf(fen);
        return yuan + "." + frac;
    }

    static String amount(String raw) {
        if (raw == null) return "";
        String s = halfText(compact(raw));
        StringBuilder num = new StringBuilder();
        boolean started = false;
        boolean dot = false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '¥' || c == '￥' || c == '\u00a5' || c == ',' || c == '，') continue;
            if (!started && c == '-') continue;
            if (c >= '0' && c <= '9') {
                started = true;
                num.append(c);
                continue;
            }
            if (c == '.' && started && !dot) {
                dot = true;
                num.append('.');
                continue;
            }
            if (started) break;
        }
        if (!started) return "";
        return text(cents(num.toString()));
    }

    static String tail(String pay) {
        if (pay == null || pay.length() == 0) return "";
        String text = halfText(pay);
        int open = -1;
        char expect = 0;
        String tail = "";
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '[' || c == '(' || c == '（' || c == '【') {
                open = i;
                if (c == '[') expect = ']';
                else if (c == '(') expect = ')';
                else if (c == '（') expect = '）';
                else expect = '】';
                continue;
            }
            if (open < 0 || c != expect) continue;
            StringBuilder digits = new StringBuilder();
            for (int j = open + 1; j < i; j++) {
                char d = text.charAt(j);
                if (d >= '0' && d <= '9') digits.append(d);
            }
            if (digits.length() >= 2 && digits.length() <= 6) tail = digits.toString();
            open = -1;
        }
        return tail;
    }

    static String keyTime(String time) {
        String s = halfText(time == null ? "" : time);
        s = s.replace("上午", "").replace("下午", "");
        return compact(s);
    }

    private static boolean digit(char c) {
        return c >= '0' && c <= '9';
    }

    private static int skipGap(String s, int i) {
        while (i < s.length()) {
            char c = s.charAt(i);
            if (c == ' ' || c == '\n' || c == '\r' || c == '\t' || c == '\u3000') i++;
            else break;
        }
        return i;
    }

    private static int num(String s, int i, int max, int[] out) {
        if (i >= s.length() || !digit(s.charAt(i))) return -1;
        int v = 0;
        int n = 0;
        int end = i;
        while (end < s.length() && n < max && digit(s.charAt(end))) {
            v = v * 10 + (s.charAt(end) - '0');
            end++;
            n++;
        }
        out[0] = v;
        return end;
    }

    private static boolean colon(String s, int i) {
        if (i >= s.length()) return false;
        char c = s.charAt(i);
        return c == ':' || c == '：';
    }

    private static String two(int n) {
        if (n < 10) return "0" + n;
        return String.valueOf(n);
    }

    private static String timeAt(String s) {
        if (s == null || s.length() < 8) return "";
        int[] num = new int[1];
        int n = s.length();
        for (int i = 0; i + 8 <= n; i++) {
            if (s.charAt(i) != '2' || s.charAt(i + 1) != '0') continue;
            int p = num(s, i, 4, num);
            if (p < 0 || p - i != 4 || num[0] < 2000 || num[0] > 2099 || p >= n) continue;
            char sep = s.charAt(p);
            boolean cn = sep == '年';
            boolean sym = sep == '-' || sep == '/' || sep == '.';
            if (!cn && !sym) continue;
            p++;
            int monthEnd = num(s, p, 2, num);
            if (monthEnd < 0 || num[0] < 1 || num[0] > 12) continue;
            p = monthEnd;
            if (cn) {
                if (p >= n || s.charAt(p) != '月') continue;
                p++;
            } else {
                if (p >= n || s.charAt(p) != sep) continue;
                p++;
            }
            int dayEnd = num(s, p, 2, num);
            if (dayEnd < 0 || num[0] < 1 || num[0] > 31) continue;
            p = dayEnd;
            if (cn && p < n && s.charAt(p) == '日') p++;
            int afterDate = p;
            p = skipGap(s, p);
            String ap = "";
            if (p + 2 <= n && "上午".equals(s.substring(p, p + 2))) {
                ap = "上午";
                p = skipGap(s, p + 2);
            } else if (p + 2 <= n && "下午".equals(s.substring(p, p + 2))) {
                ap = "下午";
                p = skipGap(s, p + 2);
            }
            int hourEnd = num(s, p, 2, num);
            if (hourEnd < 0 || num[0] > 23) continue;
            int hour = num[0];
            p = hourEnd;
            if (!colon(s, p)) continue;
            p++;
            int minEnd = num(s, p, 2, num);
            if (minEnd < 0 || minEnd - p != 2 || num[0] > 59) continue;
            int minute = num[0];
            p = minEnd;
            int second = -1;
            if (colon(s, p)) {
                int secEnd = num(s, p + 1, 2, num);
                if (secEnd >= 0 && secEnd - (p + 1) == 2 && num[0] <= 59) second = num[0];
            }
            StringBuilder sb = new StringBuilder();
            sb.append(s.substring(i, afterDate));
            if (ap.length() > 0) sb.append(' ').append(ap);
            sb.append(' ').append(two(hour)).append(':').append(two(minute));
            if (second >= 0) sb.append(':').append(two(second));
            return sb.toString();
        }
        return "";
    }

    private static String timeCut(String s, String shown) {
        if (s == null) return shown;
        int[] num = new int[1];
        int n = s.length();
        for (int i = 0; i < n; i++) {
            int hourEnd = num(s, i, 2, num);
            if (hourEnd < 0 || num[0] > 23) continue;
            if (!colon(s, hourEnd)) continue;
            int minEnd = num(s, hourEnd + 1, 2, num);
            if (minEnd < 0 || minEnd - (hourEnd + 1) != 2 || num[0] > 59) continue;
            int end = minEnd;
            if (colon(s, minEnd)) {
                int secEnd = num(s, minEnd + 1, 2, num);
                if (secEnd >= 0 && secEnd - (minEnd + 1) == 2 && num[0] <= 59) end = secEnd;
            }
            if (end < n && digit(s.charAt(end))) return show(s.substring(0, end));
        }
        return shown;
    }

    static String time(String raw) {
        if (raw == null || raw.length() == 0) return "";
        String s = halfText(raw);
        String parsed = timeAt(s);
        String shown = show(s);
        String result = parsed.length() > 0 ? parsed : timeCut(s, shown);
        if (!result.equals(shown)) {
            FcLog.i("截断时间 raw=" + shown + " time=" + result);
        }
        return result;
    }
}

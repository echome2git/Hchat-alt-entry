// 86线报 — 待处理队列与按 msgId 回查

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

int XB_SENT_MAX = 300;
int XB_HISTORY_SCAN = 10;

long xbEpoch = 1;
boolean xbBusy = false;
boolean xbWorkerOn = false;
boolean xbNeedScan = false;
Object xbWorkerLock = new Object();
List xbSentList = null;

String xbQueueRoot() {
    return cacheDir + "/86线报";
}

String xbPendingDir() {
    return xbQueueRoot() + "/pending";
}

File xbSentFile() {
    return new File(xbQueueRoot(), "sent_ids.txt");
}

void xbEnsureQueueDirs() {
    try {
        new File(xbQueueRoot()).mkdirs();
        new File(xbPendingDir()).mkdirs();
    } catch (Throwable e) {
        xbLog("queue", 41, "mkdir err=" + e);
    }
}

File xbPendingFile(long msgId) {
    return new File(xbPendingDir(), String.valueOf(msgId) + ".txt");
}

boolean xbPendingExists(long msgId) {
    if (msgId <= 0L) return false;
    return xbPendingFile(msgId).isFile();
}

int xbPendingCount() {
    try {
        File dir = new File(xbPendingDir());
        File[] files = dir.listFiles();
        if (files == null) return 0;
        int n = 0;
        for (int i = 0; i < files.length; i++) {
            File f = files[i];
            if (f != null && f.isFile() && f.getName().endsWith(".txt")) n++;
        }
        return n;
    } catch (Throwable e) {
        return 0;
    }
}

String xbReadUtf8(File f) throws Exception {
    if (f == null || !f.isFile()) return "";
    BufferedReader reader = null;
    try {
        reader = new BufferedReader(new InputStreamReader(new FileInputStream(f), "UTF-8"));
        StringBuilder sb = new StringBuilder();
        String line;
        while ((line = reader.readLine()) != null) {
            if (sb.length() > 0) sb.append("\n");
            sb.append(line);
        }
        return sb.toString();
    } finally {
        if (reader != null) try { reader.close(); } catch (Throwable ignored) {}
    }
}

void xbWriteUtf8(File f, String text) throws Exception {
    File parent = f.getParentFile();
    if (parent != null) parent.mkdirs();
    OutputStreamWriter w = null;
    try {
        w = new OutputStreamWriter(new FileOutputStream(f), "UTF-8");
        w.write(text == null ? "" : text);
        w.flush();
    } finally {
        if (w != null) try { w.close(); } catch (Throwable ignored) {}
    }
}

boolean xbLooksLikeXianbao(String content) {
    if (content == null || content.isEmpty()) return false;
    if (content.indexOf("L:") < 0 && content.indexOf("l:") < 0) return false;
    String lower = content.toLowerCase();
    return lower.indexOf("jiujiuxb.com") >= 0;
}

long xbParseLong(String s, long def) {
    if (s == null) return def;
    String t = s.trim();
    if (t.isEmpty()) return def;
    try {
        return Long.parseLong(t);
    } catch (Throwable e) {
        return def;
    }
}

List xbReadSentIds() {
    List ids = new ArrayList();
    try {
        File f = xbSentFile();
        if (!f.isFile()) return ids;
        String raw = xbReadUtf8(f);
        if (raw == null || raw.isEmpty()) return ids;
        String[] lines = raw.split("\n");
        for (int i = 0; i < lines.length; i++) {
            long id = xbParseLong(lines[i], 0L);
            if (id > 0L) ids.add(Long.valueOf(id));
        }
    } catch (Throwable e) {
        xbLog("sent", 131, "read err=" + e);
    }
    return ids;
}

void xbWriteSentIds(List ids) {
    try {
        xbEnsureQueueDirs();
        StringBuilder sb = new StringBuilder();
        int start = 0;
        if (ids != null && ids.size() > XB_SENT_MAX) start = ids.size() - XB_SENT_MAX;
        if (ids != null) {
            for (int i = start; i < ids.size(); i++) {
                if (sb.length() > 0) sb.append("\n");
                sb.append(String.valueOf(ids.get(i)));
            }
        }
        xbWriteUtf8(xbSentFile(), sb.toString());
    } catch (Throwable e) {
        xbLog("sent", 150, "write err=" + e);
    }
}

void xbEnsureSentList() {
    if (xbSentList != null) return;
    xbSentList = xbReadSentIds();
}

boolean xbIsSent(long msgId) {
    if (msgId <= 0L) return false;
    xbEnsureSentList();
    for (int i = 0; i < xbSentList.size(); i++) {
        try {
            if (((Long) xbSentList.get(i)).longValue() == msgId) return true;
        } catch (Throwable ignored) {}
    }
    return false;
}

void xbMarkSent(long msgId) {
    if (msgId <= 0L) return;
    xbEnsureSentList();
    ArrayList next = new ArrayList();
    for (int i = 0; i < xbSentList.size(); i++) {
        try {
            if (((Long) xbSentList.get(i)).longValue() == msgId) continue;
        } catch (Throwable ignored) {}
        next.add(xbSentList.get(i));
    }
    next.add(Long.valueOf(msgId));
    xbWriteSentIds(next);
    int start = 0;
    if (next.size() > XB_SENT_MAX) start = next.size() - XB_SENT_MAX;
    if (start > 0) {
        ArrayList trimmed = new ArrayList();
        for (int i = start; i < next.size(); i++) trimmed.add(next.get(i));
        xbSentList = trimmed;
    } else {
        xbSentList = next;
    }
    xbLog("sent", 191, "mark msgId=" + msgId + " size=" + xbSentList.size());
}

boolean xbWritePending(long msgId, String talker, String sender, long createTime, boolean isGroup, String content) {
    if (msgId <= 0L) {
        xbLog("pending", 196, "skip msgId<=0 talker=" + talker);
        return false;
    }
    xbEnsureQueueDirs();
    File dest = xbPendingFile(msgId);
    if (dest.isFile()) {
        xbLog("pending", 202, "exists skip msgId=" + msgId);
        return false;
    }
    StringBuilder sb = new StringBuilder();
    sb.append("v1\n");
    sb.append("msgId=").append(msgId).append("\n");
    sb.append("talker=").append(talker == null ? "" : talker).append("\n");
    sb.append("sender=").append(sender == null ? "" : sender).append("\n");
    sb.append("createTime=").append(createTime).append("\n");
    sb.append("isGroup=").append(isGroup ? "1" : "0").append("\n");
    sb.append("---\n");
    sb.append(content == null ? "" : content);
    File tmp = new File(xbPendingDir(), String.valueOf(msgId) + ".tmp");
    try {
        xbWriteUtf8(tmp, sb.toString());
        if (dest.isFile()) {
            tmp.delete();
            xbLog("pending", 219, "race exists skip msgId=" + msgId);
            return false;
        }
        if (!tmp.renameTo(dest)) {
            xbWriteUtf8(dest, sb.toString());
            tmp.delete();
        }
        xbLog("pending", 226, "write msgId=" + msgId
                + " talker=" + talker
                + " sender=" + sender
                + " contentLen=" + (content == null ? 0 : content.length()));
        return true;
    } catch (Throwable e) {
        xbLog("pending", 232, "write err msgId=" + msgId + " " + e);
        try { tmp.delete(); } catch (Throwable ignored) {}
        return false;
    }
}

Map xbParsePendingText(String raw) {
    HashMap out = new HashMap();
    out.put("msgId", Long.valueOf(0L));
    out.put("talker", "");
    out.put("sender", "");
    out.put("createTime", Long.valueOf(0L));
    out.put("isGroup", Boolean.FALSE);
    out.put("content", "");
    if (raw == null || raw.isEmpty()) return out;
    String norm = raw.replace("\r\n", "\n").replace("\r", "\n");
    int sep = norm.indexOf("\n---\n");
    String head;
    String body;
    if (sep >= 0) {
        head = norm.substring(0, sep);
        body = norm.substring(sep + 5);
    } else {
        head = norm;
        body = "";
    }
    String[] lines = head.split("\n");
    for (int i = 0; i < lines.length; i++) {
        String line = lines[i];
        int eq = line.indexOf('=');
        if (eq <= 0) continue;
        String k = line.substring(0, eq).trim();
        String v = line.substring(eq + 1);
        if ("msgId".equals(k)) out.put("msgId", Long.valueOf(xbParseLong(v, 0L)));
        else if ("talker".equals(k)) out.put("talker", v);
        else if ("sender".equals(k)) out.put("sender", v);
        else if ("createTime".equals(k)) out.put("createTime", Long.valueOf(xbParseLong(v, 0L)));
        else if ("isGroup".equals(k)) out.put("isGroup", "1".equals(v.trim()) ? Boolean.TRUE : Boolean.FALSE);
    }
    out.put("content", body);
    return out;
}

Map xbReadPendingFile(File f) {
    try {
        return xbParsePendingText(xbReadUtf8(f));
    } catch (Throwable e) {
        xbLog("pending", 279, "read err file=" + (f == null ? "" : f.getName()) + " " + e);
        return null;
    }
}

boolean xbDeletePending(long msgId) {
    if (msgId <= 0L) return false;
    File f = xbPendingFile(msgId);
    try {
        boolean ok = !f.exists() || f.delete();
        xbLog("pending", 289, "delete msgId=" + msgId + " ok=" + ok);
        return ok;
    } catch (Throwable e) {
        xbLog("pending", 292, "delete err msgId=" + msgId + " " + e);
        return false;
    }
}

List xbListPendingFiles() {
    ArrayList out = new ArrayList();
    try {
        File dir = new File(xbPendingDir());
        File[] files = dir.listFiles();
        if (files == null) return out;
        for (int i = 0; i < files.length; i++) {
            File f = files[i];
            if (f == null || !f.isFile()) continue;
            String name = f.getName();
            if (name == null || !name.endsWith(".txt")) continue;
            out.add(f);
        }
        for (int i = 0; i < out.size(); i++) {
            for (int j = i + 1; j < out.size(); j++) {
                String a = ((File) out.get(i)).getName();
                String b = ((File) out.get(j)).getName();
                if (a.compareTo(b) > 0) {
                    Object tmp = out.get(i);
                    out.set(i, out.get(j));
                    out.set(j, tmp);
                }
            }
        }
    } catch (Throwable e) {
        xbLog("pending", 322, "list err=" + e);
    }
    return out;
}

boolean xbEnqueuePending(long msgId, String talker, String sender, long createTime, boolean isGroup, String content) {
    if (msgId > 0L && xbIsSent(msgId)) {
        xbLog("pending", 329, "already sent skip msgId=" + msgId);
        return false;
    }
    return xbWritePending(msgId, talker, sender, createTime, isGroup, content);
}

int xbScanRecentHistory() {
    String talker = xbGetSourceTalker();
    if (talker.isEmpty()) {
        xbLog("scan", 338, "sourceTalker empty skip");
        return 0;
    }
    int enqueued = 0;
    try {
        List history = queryHistoryMsg(talker, 0L, XB_HISTORY_SCAN);
        int total = history == null ? 0 : history.size();
        xbLog("scan", 345, "talker=" + talker + " total=" + total);
        if (history == null) return 0;
        for (int i = 0; i < history.size(); i++) {
            Object item = history.get(i);
            if (item == null) continue;
            try {
                try { if (item.isSend()) continue; } catch (Throwable ignored) {}
                try { if (!item.isText()) continue; } catch (Throwable ignored) {}
                String sender = "";
                try { sender = item.getSendTalker(); } catch (Throwable ignored) {}
                if (sender == null || sender.isEmpty()) {
                    try { sender = item.getSender(); } catch (Throwable ignored) {}
                }
                if (!xbMatchSource(talker, sender)) continue;
                String content = "";
                try { content = item.getContent(); } catch (Throwable ignored) {}
                if (!xbLooksLikeXianbao(content)) continue;
                long msgId = 0L;
                try { msgId = item.getMsgId(); } catch (Throwable ignored) {}
                if (msgId <= 0L) continue;
                if (xbIsSent(msgId) || xbPendingExists(msgId)) continue;
                long createTime = 0L;
                try { createTime = item.getCreateTime(); } catch (Throwable ignored) {}
                boolean isGroup = false;
                try { isGroup = item.isGroupChat(); } catch (Throwable ignored) {}
                if (xbEnqueuePending(msgId, talker, sender == null ? "" : sender, createTime, isGroup, content)) {
                    enqueued++;
                }
            } catch (Throwable e) {
                xbLog("scan", 374, "item err i=" + i + " " + e);
            }
        }
    } catch (Throwable e) {
        xbLog("scan", 378, "err talker=" + talker + " " + e);
    }
    xbLog("scan", 380, "enqueued=" + enqueued + " talker=" + talker);
    return enqueued;
}

void xbEnsureWorker() {
    synchronized (xbWorkerLock) {
        if (xbWorkerOn) return;
        xbWorkerOn = true;
    }
    final long born = xbEpoch;
    new Thread(new Runnable() {
        public void run() {
            xbWorkerLoop(born);
        }
    }).start();
}

void xbWorkerLoop(long born) {
    xbLog("drain", 398, "worker start epoch=" + born);
    while (born == xbEpoch) {
        try {
            if (!xbGetEnabled()) {
                Thread.sleep(500);
                continue;
            }
            if (xbNeedScan) {
                xbNeedScan = false;
                try {
                    int n = xbScanRecentHistory();
                    xbLog("scan", 409, "worker scan enqueued=" + n);
                } catch (Throwable e) {
                    xbLog("scan", 411, "worker scan err=" + e);
                }
            }
            if (xbPendingCount() > 0) xbDrainSync(born);
            else Thread.sleep(400);
        } catch (Throwable e) {
            xbLog("drain", 417, "worker err=" + e);
            try { Thread.sleep(800); } catch (Throwable ignored) {}
        }
    }
    xbLog("drain", 421, "worker stop epoch=" + born);
}

void xbDrainSync(long epoch) {
    if (epoch != xbEpoch) return;
    String target = xbGetTarget();
    if (target == null || target.isEmpty()) {
        xbLog("drain", 428, "target empty");
        try { Thread.sleep(1500); } catch (Throwable ignored) {}
        return;
    }
    List files = xbListPendingFiles();
    int total = files == null ? 0 : files.size();
    xbLog("drain", 434, "pending=" + total);
    if (total == 0) return;
    xbBusy = true;
    try {
        for (int i = 0; i < files.size(); i++) {
            if (epoch != xbEpoch || !xbGetEnabled()) return;
            File f = (File) files.get(i);
            Map rec = xbReadPendingFile(f);
            if (rec == null) {
                xbLog("drain", 443, "read fail file=" + (f == null ? "" : f.getName()));
                try { Thread.sleep(1500); } catch (Throwable ignored) {}
                return;
            }
            long msgId = 0L;
            try { msgId = ((Long) rec.get("msgId")).longValue(); } catch (Throwable ignored) {}
            if (msgId <= 0L) {
                xbLog("drain", 450, "bad file=" + (f == null ? "" : f.getName()));
                if (f != null) {
                    try { f.delete(); } catch (Throwable ignored) {}
                }
                continue;
            }
            if (xbIsSent(msgId)) {
                xbLog("drain", 457, "already sent delete msgId=" + msgId);
                xbDeletePending(msgId);
                continue;
            }
            String talker = xbTrim((String) rec.get("talker"));
            String sender = xbTrim((String) rec.get("sender"));
            String content = (String) rec.get("content");
            boolean isGroup = false;
            Object g = rec.get("isGroup");
            if (g != null) {
                String gs = String.valueOf(g);
                if ("true".equalsIgnoreCase(gs) || "1".equals(gs)) isGroup = true;
            }
            boolean ok = false;
            try {
                ok = xbProcessMessage(talker, sender, content, msgId, isGroup);
            } catch (Throwable e) {
                xbLog("drain", 474, "process err msgId=" + msgId + " " + e);
                ok = false;
            }
            if (!ok) {
                xbLog("drain", 478, "keep pending msgId=" + msgId);
                try { Thread.sleep(1500); } catch (Throwable ignored) {}
                return;
            }
            xbMarkSent(msgId);
            xbDeletePending(msgId);
            xbLog("drain", 484, "done delete msgId=" + msgId);
        }
    } finally {
        xbBusy = false;
    }
}

void xbRequestDrain() {
    xbEnsureWorker();
}

void xbKickDrain() {
    xbEnsureWorker();
}

void xbKickScanAndDrain() {
    xbNeedScan = true;
    xbEnsureWorker();
}


import java.io.File;
import java.io.BufferedReader;
import java.io.FileReader;
import java.io.FileWriter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;


// ==================== Forward Dedup（同一目标、同一发送人、正文完全相同才跳过） ====================

Map _fwdRecentByTarget = new HashMap();
int _FWD_DEDUP_MAX = 30;

String fwdDedupIdentity(String sender, String content) {
    String who = fwdStripInvisible(sender);
    String body = content == null ? "" : content.trim();
    return who + "\n" + body;
}

boolean fwdIsDuplicate(String target, String identity) {
    if (target == null || target.isEmpty() || identity == null) return false;
    synchronized (_fwdRecentByTarget) {
        List recent = (List) _fwdRecentByTarget.get(target);
        if (recent == null || recent.isEmpty()) return false;
        for (Object existing : recent) {
            if (identity.equals(existing)) return true;
        }
    }
    return false;
}

void fwdAddRecent(String target, String identity) {
    if (target == null || target.isEmpty() || identity == null) return;
    synchronized (_fwdRecentByTarget) {
        List recent = (List) _fwdRecentByTarget.get(target);
        if (recent == null) {
            recent = new ArrayList();
            _fwdRecentByTarget.put(target, recent);
        }
        recent.add(identity);
        while (recent.size() > _FWD_DEDUP_MAX) {
            recent.remove(0);
        }
    }
}

void fwdMaybeAddRecent(String ruleId, String target, String sender, String content) {
    if (!isFwdDedupEnabled(ruleId)) return;
    fwdAddRecent(target, fwdDedupIdentity(sender, content));
}

boolean fwdShouldSkipDuplicate(String ruleId, String target, String sender, String content) {
    if (!isFwdDedupEnabled(ruleId)) return false;
    String identity = fwdDedupIdentity(sender, content);
    if (!fwdIsDuplicate(target, identity)) return false;
    gcaLog("forward", "skipDup", 65, "rid=" + ruleId + " target=" + target
        + " sender=" + sender + " len=" + (content == null ? 0 : content.length()));
    return true;
}

boolean fwdMatchesKeywords(String ruleId, String content) {
    String kw = getFwdMatchKeywords(ruleId);
    if (kw == null || kw.trim().isEmpty()) return true;
    try {
        return java.util.regex.Pattern.compile(kw).matcher(content).find();
    } catch (Exception e) {
        gcaLog("forward", "fwdMatchesKeywords", "regex error: " + e);
        return true;
    }
}

boolean fwdIsBlocked(String ruleId, String content) {
    String kw = getFwdBlockKeywords(ruleId);
    if (kw == null || kw.trim().isEmpty()) return false;
    try {
        return java.util.regex.Pattern.compile(kw).matcher(content).find();
    } catch (Exception e) {
        gcaLog("forward", "fwdIsBlocked", "regex error: " + e);
        return false;
    }
}

boolean fwdShouldForward(String ruleId, String content) {
    return fwdMatchesKeywords(ruleId, content) && !fwdIsBlocked(ruleId, content);
}

/** 该转发规则是否配置了任一类关键词（match 或 block）；用于图片消息默认跳过 */
boolean fwdHasKeywords(String ruleId) {
    String mk = getFwdMatchKeywords(ruleId);
    String bk = getFwdBlockKeywords(ruleId);
    boolean mkOn = mk != null && !mk.trim().isEmpty();
    boolean bkOn = bk != null && !bk.trim().isEmpty();
    return mkOn || bkOn;
}

// ==================== Image Forward ====================

/** 按转发规则把群内图片下载后发到目标；工作目录在 pluginDir/down、img、state */

int GCA_IMG_FWD_DOWNLOAD_POOL = 2;
int GCA_IMG_FWD_SEND_POOL = 2;
int GCA_IMG_FWD_RETENTION_DAYS = 15;
int GCA_IMG_FWD_CLEANUP_INTERVAL_HOURS = 6;

// 使用 File 对象拼接路径，避免字符串拼接
File _gcaImgFwdWorkDir = null;
File _gcaImgFwdDownDir = null;
File _gcaImgFwdImgDir = null;
File _gcaImgFwdStateDir = null;

File gcaImgFwdWorkDir() {
    if (_gcaImgFwdWorkDir == null) {
        _gcaImgFwdWorkDir = pluginDirFile;
    }
    return _gcaImgFwdWorkDir;
}

File gcaImgFwdDownDir() {
    if (_gcaImgFwdDownDir == null) {
        _gcaImgFwdDownDir = new File(gcaImgFwdWorkDir(), "down");
    }
    return _gcaImgFwdDownDir;
}

File gcaImgFwdImgDir() {
    if (_gcaImgFwdImgDir == null) {
        _gcaImgFwdImgDir = new File(gcaImgFwdWorkDir(), "img");
    }
    return _gcaImgFwdImgDir;
}

File gcaImgFwdStateDir() {
    if (_gcaImgFwdStateDir == null) {
        _gcaImgFwdStateDir = new File(gcaImgFwdWorkDir(), "state");
    }
    return _gcaImgFwdStateDir;
}

File gcaImgFwdForwardedFile() {
    return new File(gcaImgFwdStateDir(), "forwarded.txt");
}

Object gcaImgFwdForwardedLock = new Object();
Object gcaImgFwdInflightLock = new Object();
Set gcaImgFwdInflight = new HashSet();

ExecutorService gcaImgFwdDownloadPool;
ExecutorService gcaImgFwdSendPool;
ScheduledExecutorService gcaImgFwdCleanupPool;

boolean gcaImgFwdHasImageSuffix(String fileName) {
    if (fileName == null) return false;
    String n = fileName.toLowerCase();
    return n.endsWith(".jpg") || n.endsWith(".jpeg") || n.endsWith(".png")
        || n.endsWith(".gif") || n.endsWith(".webp") || n.endsWith(".bmp");
}

File gcaImgFwdEnsureImageSuffixForSend(File f) throws Exception {
    if (gcaImgFwdHasImageSuffix(f.getName())) return f;
    java.io.File parent = f.getParentFile();
    if (parent == null) throw new Exception("无父目录: " + f.getAbsolutePath());
    File jpg = new File(parent, f.getName() + ".jpg");
    if (jpg.exists() && jpg.length() > 0) return jpg;
    if (!gcaImgFwdCopyFile(f, jpg)) throw new Exception("复制为 .jpg 失败");
    return jpg;
}

String gcaImgFwdSafeMd5(String md5) {
    if (md5 == null || md5.isEmpty()) return "unknown";
    return md5.replaceAll("[^a-fA-F0-9]", "");
}

String gcaImgFwdPathFinal(long msgId, String md5) {
    return new File(gcaImgFwdImgDir(), msgId + "_" + gcaImgFwdSafeMd5(md5) + ".jpg").getAbsolutePath();
}

void gcaImgFwdEnsureDirs() {
    gcaImgFwdDownDir().mkdirs();
    gcaImgFwdImgDir().mkdirs();
    gcaImgFwdStateDir().mkdirs();
}

boolean gcaImgFwdCopyFile(File from, File to) {
    java.io.FileInputStream fis = null;
    java.io.FileOutputStream fos = null;
    try {
        fis = new java.io.FileInputStream(from);
        fos = new java.io.FileOutputStream(to);
        byte[] buf = new byte[8192];
        int n;
        while ((n = fis.read(buf)) >= 0) {
            fos.write(buf, 0, n);
        }
        fos.flush();
        try {
            fos.getFD().sync();
        } catch (Throwable ignored) {}
        return true;
    } catch (Throwable e) {
        gcaLog("forward", "image_copyFile", "err=" + e);
        return false;
    } finally {
        if (fis != null) try { fis.close(); } catch (Throwable ignored) {}
        if (fos != null) try { fos.close(); } catch (Throwable ignored) {}
    }
}

/** 每行 msgId\ttargetTalker\ttimestampMs */
boolean gcaImgFwdIsRecorded(long msgId, String target) {
    if (target == null) return false;
    String tnorm = target.trim();
    if (tnorm.isEmpty()) return false;
    String needleId = String.valueOf(msgId);
    synchronized (gcaImgFwdForwardedLock) {
        File f = gcaImgFwdForwardedFile();
        if (!f.exists()) return false;
        BufferedReader br = null;
        try {
            br = new BufferedReader(new FileReader(f));
            String line;
            while ((line = br.readLine()) != null) {
                String t = line.trim();
                if (t.isEmpty()) continue;
                String[] parts = t.split("\t");
                if (parts.length >= 3) {
                    if (needleId.equals(parts[0].trim()) && tnorm.equals(parts[1].trim())) return true;
                }
            }
        } catch (Throwable ignored) {
        } finally {
            if (br != null) try { br.close(); } catch (Throwable ignored) {}
        }
        return false;
    }
}

void gcaImgFwdAppendRecorded(long msgId, String target) {
    if (target == null) return;
    String tnorm = target.trim();
    if (tnorm.isEmpty()) return;
    synchronized (gcaImgFwdForwardedLock) {
        FileWriter fw = null;
        try {
            fw = new FileWriter(gcaImgFwdForwardedFile(), true);
            fw.write(String.valueOf(msgId));
            fw.write("\t");
            fw.write(tnorm);
            fw.write("\t");
            fw.write(String.valueOf(System.currentTimeMillis()));
            fw.write("\n");
            fw.flush();
        } catch (Throwable e) {
            gcaLog("forward", "image_appendRecorded", "msgId=" + msgId + " target=" + tnorm + " err=" + e);
        } finally {
            if (fw != null) try { fw.close(); } catch (Throwable ignored) {}
        }
    }
}

void gcaImgFwdPruneForwarded(long expireBeforeMs) {
    synchronized (gcaImgFwdForwardedLock) {
        File f = gcaImgFwdForwardedFile();
        if (!f.exists()) return;
        List kept = new ArrayList();
        BufferedReader br = null;
        try {
            br = new BufferedReader(new FileReader(f));
            String line;
            while ((line = br.readLine()) != null) {
                String t = line.trim();
                if (t.isEmpty()) continue;
                String[] parts = t.split("\t");
                if (parts.length < 3) continue;
                try {
                    long ts = Long.parseLong(parts[2].trim());
                    if (ts >= expireBeforeMs) kept.add(t);
                } catch (Throwable ignored) {
                    kept.add(t);
                }
            }
        } catch (Throwable e) {
            gcaLog("forward", "image_pruneForwarded", "读取失败: " + e);
            return;
        } finally {
            if (br != null) try { br.close(); } catch (Throwable ignored) {}
        }
        File tmp = new File(gcaImgFwdStateDir(), "forwarded.prune.tmp");
        FileWriter fw = null;
        try {
            fw = new FileWriter(tmp, false);
            for (int i = 0; i < kept.size(); i++) {
                fw.write((String) kept.get(i));
                fw.write("\n");
            }
            fw.flush();
        } catch (Throwable e) {
            gcaLog("forward", "image_pruneForwarded", "写入失败: " + e);
            tmp.delete();
            return;
        } finally {
            if (fw != null) try { fw.close(); } catch (Throwable ignored) {}
        }
        if (f.exists() && !f.delete()) {
            gcaLog("forward", "image_pruneForwarded", "无法删除旧文件");
            tmp.delete();
            return;
        }
        if (!tmp.renameTo(f)) {
            if (!gcaImgFwdCopyFile(tmp, f)) {
                tmp.delete();
                return;
            }
            tmp.delete();
        }
        gcaLog("forward", "image_pruneForwarded", "保留行数=" + kept.size() + " cutoffMs=" + expireBeforeMs);
    }
}

int gcaImgFwdCleanupDir(File dir, long expireBeforeMs) {
    if (dir == null || !dir.isDirectory()) return 0;
    File[] arr = dir.listFiles();
    if (arr == null) return 0;
    int deleted = 0;
    for (int i = 0; i < arr.length; i++) {
        File f = arr[i];
        if (!f.isFile()) continue;
        try {
            if (f.lastModified() < expireBeforeMs) {
                if (f.delete()) deleted++;
                else gcaLog("forward", "image_cleanup", "删除失败 path=" + f.getAbsolutePath());
            }
        } catch (Throwable e) {
            gcaLog("forward", "image_cleanup", "删除异常 path=" + f.getAbsolutePath() + " err=" + e);
        }
    }
    return deleted;
}

void gcaImgFwdCleanupOldFiles() {
    try {
        long expireBefore = System.currentTimeMillis() - (long) GCA_IMG_FWD_RETENTION_DAYS * 24L * 3600L * 1000L;
        int delImg = gcaImgFwdCleanupDir(gcaImgFwdImgDir(), expireBefore);
        int delDown = gcaImgFwdCleanupDir(gcaImgFwdDownDir(), expireBefore);
        gcaImgFwdPruneForwarded(expireBefore);
        gcaLog("forward", "image_cleanup", "retentionDays=" + GCA_IMG_FWD_RETENTION_DAYS + " img=" + delImg + " down=" + delDown);
    } catch (Throwable e) {
        gcaLog("forward", "image_cleanup", "异常: " + e);
    }
}

void gcaImgFwdScheduleSend(final long msgId, final String path, final String targetTalker, final String inflightKey) {
    final String target = targetTalker == null ? "" : targetTalker.trim();
    if (target.isEmpty()) {
        synchronized (gcaImgFwdInflightLock) {
            gcaImgFwdInflight.remove(inflightKey);
        }
        return;
    }
    gcaImgFwdSendPool.execute(new Runnable() {
        public void run() {
            try {
                if (gcaImgFwdIsRecorded(msgId, target)) {
                    gcaLog("forward", "image_send", "msgId=" + msgId + " target=" + target + " 已记录，跳过");
                    return;
                }
                File f = new File(path);
                if (!f.exists() || f.length() == 0) {
                    gcaLog("forward", "image_send", "msgId=" + msgId + " 文件无效 path=" + path);
                    return;
                }
                File toSend = gcaImgFwdEnsureImageSuffixForSend(f);
                String sendPath = toSend.getAbsolutePath();
                long sendLen = toSend.exists() ? toSend.length() : 0;
                gcaLog("forward", "image_send", "msgId=" + msgId + " target=" + target + " sendPath=" + sendPath + " len=" + sendLen);
                if (!gcaImgFwdHasImageSuffix(toSend.getName())) {
                    gcaLog("forward", "image_send", "msgId=" + msgId + " 无合法图片后缀，跳过");
                    return;
                }
                sendImage(target, sendPath);
                gcaImgFwdAppendRecorded(msgId, target);
                gcaLog("forward", "image_send", "msgId=" + msgId + " 已发送 target=" + target + " len=" + sendLen);
            } catch (Throwable e) {
                gcaLog("forward", "image_send", "msgId=" + msgId + " 失败: " + e);
            } finally {
                synchronized (gcaImgFwdInflightLock) {
                    gcaImgFwdInflight.remove(inflightKey);
                }
            }
        }
    });
}

void gcaImgFwdScheduleDownload(final Object msgBean, final String targetTalker) {
    final String target = targetTalker == null ? "" : targetTalker.trim();
    if (target.isEmpty()) {
        gcaLog("forward", "image_schedule", "目标为空，跳过");
        return;
    }
    final long msgId;
    try {
        msgId = msgBean.getMsgId();
    } catch (Throwable e) {
        gcaLog("forward", "image_schedule", "取 msgId 失败: " + e);
        return;
    }
    final String inflightKey = String.valueOf(msgId) + "\t" + target;
    if (gcaImgFwdIsRecorded(msgId, target)) {
        gcaLog("forward", "image_schedule", "msgId=" + msgId + " target=" + target + " 已发送过，跳过");
        return;
    }
    synchronized (gcaImgFwdInflightLock) {
        if (gcaImgFwdInflight.contains(inflightKey)) {
            gcaLog("forward", "image_schedule", "msgId=" + msgId + " target=" + target + " 已在队列，跳过");
            return;
        }
        gcaImgFwdInflight.add(inflightKey);
    }
    try {
        Object imageMsg = msgBean.getImageMsg();
        if (imageMsg == null) {
            gcaLog("forward", "image_schedule", "msgId=" + msgId + " getImageMsg 为空");
            synchronized (gcaImgFwdInflightLock) {
                gcaImgFwdInflight.remove(inflightKey);
            }
            return;
        }
        final String md5 = imageMsg.getMd5();
        final String finalPath = gcaImgFwdPathFinal(msgId, md5);

        File done = new File(finalPath);
        if (done.exists() && done.length() > 0) {
            gcaLog("forward", "image_schedule", "msgId=" + msgId + " 已有成品，直接发送 len=" + done.length());
            gcaImgFwdScheduleSend(msgId, finalPath, target, inflightKey);
            return;
        }

        gcaImgFwdImgDir().mkdirs();
        gcaLog("forward", "image_schedule", "msgId=" + msgId + " 开始异步下载 finalPath=" + finalPath);
        downloadImg(imageMsg, finalPath, new PluginCallBack.DownloadCallback() {
            public void onSuccess(File file) {
                gcaLog("forward", "image_download", "msgId=" + msgId + " 下载成功 path=" + file.getAbsolutePath() + " size=" + file.length());
                gcaImgFwdScheduleSend(msgId, finalPath, target, inflightKey);
            }
            public void onError(Exception e) {
                gcaLog("forward", "image_download", "msgId=" + msgId + " 下载失败: " + e);
                synchronized (gcaImgFwdInflightLock) {
                    gcaImgFwdInflight.remove(inflightKey);
                }
            }
        });
    } catch (Throwable e) {
        gcaLog("forward", "image_schedule", "msgId=" + msgId + " 排队失败: " + e);
        synchronized (gcaImgFwdInflightLock) {
            gcaImgFwdInflight.remove(inflightKey);
        }
    }
}

void gcaImgFwdInitPools() {
    gcaImgFwdEnsureDirs();
    gcaImgFwdDownloadPool = Executors.newFixedThreadPool(GCA_IMG_FWD_DOWNLOAD_POOL);
    gcaImgFwdSendPool = Executors.newFixedThreadPool(GCA_IMG_FWD_SEND_POOL);
    gcaImgFwdCleanupPool = Executors.newSingleThreadScheduledExecutor();
    gcaImgFwdCleanupPool.scheduleAtFixedRate(new Runnable() {
        public void run() {
            gcaImgFwdCleanupOldFiles();
        }
    }, 30L, (long) GCA_IMG_FWD_CLEANUP_INTERVAL_HOURS * 3600L, TimeUnit.SECONDS);
    gcaLog("forward", "image_onLoad", "workBase=" + gcaImgFwdWorkDir().getAbsolutePath() + " forwarded=" + gcaImgFwdForwardedFile().getAbsolutePath());
}

void gcaImgFwdShutdownPools() {
    try {
        if (gcaImgFwdDownloadPool != null) {
            gcaImgFwdDownloadPool.shutdown();
            gcaImgFwdDownloadPool.awaitTermination(3, TimeUnit.SECONDS);
        }
    } catch (Throwable e) {
        gcaLog("forward", "image_onUnload", "downloadPool: " + e);
    }
    try {
        if (gcaImgFwdSendPool != null) {
            gcaImgFwdSendPool.shutdown();
            gcaImgFwdSendPool.awaitTermination(3, TimeUnit.SECONDS);
        }
    } catch (Throwable e) {
        gcaLog("forward", "image_onUnload", "sendPool: " + e);
    }
    try {
        if (gcaImgFwdCleanupPool != null) {
            gcaImgFwdCleanupPool.shutdownNow();
        }
    } catch (Throwable e) {
        gcaLog("forward", "image_onUnload", "cleanupPool: " + e);
    }
    gcaLog("forward", "image_onUnload", "已停止");
}


// ==================== Forward Dispatch ====================

void forwardInit() {
    gcaImgFwdInitPools();
}

void forwardShutdown() {
    gcaImgFwdShutdownPools();
}

/** 去掉粘贴带入的不换行空格、全角空格、零宽字符；普通空格仍留给分隔逻辑 */
String fwdStripInvisible(String raw) {
    if (raw == null) return "";
    StringBuilder sb = new StringBuilder(raw.length());
    for (int i = 0; i < raw.length(); i++) {
        char c = raw.charAt(i);
        if (c == '\u00A0' || c == '\u3000' || c == '\u200B' || c == '\u200C'
            || c == '\u200D' || c == '\uFEFF' || c == '\u2060') continue;
        sb.append(c);
    }
    return sb.toString().trim();
}

boolean fwdIsWxidSep(char c) {
    return c == ',' || c == '\uff0c' || c == '\u3001' || c == ';' || c == '\uff1b'
        || c == '|' || c == ' ' || c == '\n' || c == '\r' || c == '\t';
}

boolean fwdIsInvisibleWs(char c) {
    return c == '\u00A0' || c == '\u3000' || c == '\u200B' || c == '\u200C'
        || c == '\u200D' || c == '\uFEFF' || c == '\u2060';
}

void fwdCollectWxids(Set out, String text) {
    if (out == null || text == null || text.isEmpty()) return;
    StringBuilder cur = new StringBuilder();
    for (int i = 0; i < text.length(); i++) {
        char c = text.charAt(i);
        if (fwdIsWxidSep(c) || fwdIsInvisibleWs(c)) {
            String id = fwdStripInvisible(cur.toString());
            if (!id.isEmpty()) out.add(id);
            cur.setLength(0);
        } else {
            cur.append(c);
        }
    }
    String id = fwdStripInvisible(cur.toString());
    if (!id.isEmpty()) out.add(id);
}

/** 把逗号/空格/换行粘在一起的 wxid 拆开，并清掉不可见字符 */
Set fwdExpandUserIds(Set raw) {
    Set out = new LinkedHashSet();
    if (raw == null) return out;
    for (Object o : raw) {
        if (o == null) continue;
        fwdCollectWxids(out, String.valueOf(o));
    }
    return out;
}

boolean fwdLooksLikeWxid(String id) {
    if (id == null) return false;
    int n = id.length();
    if (n < 6 || n > 80) return false;
    for (int i = 0; i < n; i++) {
        char c = id.charAt(i);
        boolean ok = (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z')
            || (c >= '0' && c <= '9') || c == '_' || c == '-' || c == '.' || c == '@';
        if (!ok) return false;
    }
    return true;
}

/** 群消息正文仍带 wxid:\\n 或 wxid:\\r\\n 前缀时，取出发送人 */
String fwdPrefixSender(String content) {
    if (content == null || content.isEmpty()) return "";
    int nl = -1;
    for (int i = 0; i < content.length(); i++) {
        char c = content.charAt(i);
        if (c == '\n' || c == '\r') {
            nl = i;
            break;
        }
    }
    if (nl <= 0) return "";
    String first = fwdStripInvisible(content.substring(0, nl));
    if (first.endsWith(":")) first = fwdStripInvisible(first.substring(0, first.length() - 1));
    if (!fwdLooksLikeWxid(first)) return "";
    return first;
}

boolean fwdIdHit(Set userFilter, String raw) {
    if (userFilter == null || raw == null || raw.isEmpty()) return false;
    if (userFilter.contains(raw)) return true;
    String cleaned = fwdStripInvisible(raw);
    if (cleaned.isEmpty() || cleaned.equals(raw)) return false;
    if (!userFilter.contains(cleaned)) return false;
    gcaLog("forward", "userMatch", 603, "normalized sender=" + cleaned);
    return true;
}

/** 用户过滤：群聊按 sendTalker；私聊 sendTalker 可能为空时用 talker 匹配 */
boolean fwdMatchUserFilter(String talker, String sendTalkerRaw, Set userFilter) {
    if (userFilter == null || userFilter.isEmpty()) return true;
    if (fwdIdHit(userFilter, sendTalkerRaw)) return true;
    if (fwdIdHit(userFilter, talker)) return true;
    return false;
}

/** 入群邀请 sysmsgtemplate（常见 type=49），不转发 */
boolean fwdLooksLikeInviteSysmsg(String content) {
    if (content == null || content.isEmpty()) return false;
    if (content.indexOf("sysmsgtemplate") < 0) return false;
    String lower = content.toLowerCase();
    boolean invite = content.indexOf("邀请") >= 0 || lower.indexOf("invited") >= 0;
    boolean joined = content.indexOf("加入了群聊") >= 0
        || lower.indexOf("joined the group") >= 0
        || lower.indexOf("join the group") >= 0;
    return invite && joined;
}

boolean fwdIsInviteSysmsg(Object data, String content) {
    if (fwdLooksLikeInviteSysmsg(content)) return true;
    if (data == null) return false;
    try {
        if (fwdLooksLikeInviteSysmsg(data.getXml())) return true;
    } catch (Throwable ignored) {}
    return false;
}

void fwdLogSkipInvite(Object data, String talker, String sendTalkerRaw, String content, int line) {
    String typeStr = "";
    try {
        if (data != null) typeStr = String.valueOf(data.getType());
    } catch (Throwable ignored) {}
    int xmlLen = content == null ? 0 : content.length();
    gcaLog("forward", "skipInvite", line, "talker=" + talker
        + " type=" + typeStr + " sender=" + sendTalkerRaw + " xmlLen=" + xmlLen);
}

boolean fwdIsPat(Object data) {
    if (data == null) return false;
    try {
        if (data.isPat()) return true;
    } catch (Throwable ignored) {}
    try {
        return data.getPatMsg() != null;
    } catch (Throwable ignored) {}
    return false;
}

void fwdLogSkipPat(Object data, String talker, String sendTalkerRaw, int line) {
    String typeStr = "";
    try {
        if (data != null) typeStr = String.valueOf(data.getType());
    } catch (Throwable ignored) {}
    gcaLog("forward", "skipPat", line, "talker=" + talker
        + " type=" + typeStr + " sender=" + sendTalkerRaw);
}

boolean fwdLooksLikeXml(String text) {
    if (text == null) return false;
    String trimmed = text.trim();
    return trimmed.startsWith("<") && trimmed.indexOf('>') > 0;
}

/** 非文本消息转发（图片走 downloadImg + sendImage，其它 XML 走 sendXml，普通文本走 sendText） */
void forwardHandleNonText(Object data, String talker, String content, String sendTalkerRaw, boolean isImage) {
    try {
        if (data != null && data.isSystem()) {
            gcaLog("forward", "skip", 604, "system message nonText talker=" + talker);
            return;
        }
    } catch (Throwable e) {
        gcaLog("forward", "skip", 608, "isSystem check err=" + e);
    }
    if (fwdIsInviteSysmsg(data, content)) {
        fwdLogSkipInvite(data, talker, sendTalkerRaw, content, 611);
        return;
    }
    if (fwdIsPat(data)) {
        fwdLogSkipPat(data, talker, sendTalkerRaw, 615);
        return;
    }
    if (content.isEmpty() && !isImage) {
        String typeStr = "";
        try {
            if (data != null) typeStr = String.valueOf(data.getType());
        } catch (Throwable ignored) {}
        gcaLog("forward", "skipEmpty", 688, "talker=" + talker + " type=" + typeStr
            + " sender=" + sendTalkerRaw);
        return;
    }

    Set fwdIds = getFwdRuleIds();
    for (Object ridObj : fwdIds) {
        String rid = (String) ridObj;
        if (!isFwdRuleEnabled(rid)) continue;
        if (!talker.equals(getFwdSourceGroup(rid))) continue;
        Set userFilter = getFwdUserFilter(rid);
        if (!fwdMatchUserFilter(talker, sendTalkerRaw, userFilter)) continue;
        String target = getFwdTarget(rid);
        if (target.isEmpty()) continue;
        String fwdKind = isImage ? "image" : "other";
        if (!isImage) {
            try {
                if (data != null && data.isText()) fwdKind = "text";
            } catch (Throwable ignored) {}
            if (!fwdLooksLikeXml(content)) fwdKind = "text";
        }
        if (!isFwdTypeEnabled(rid, fwdKind)) {
            gcaLog("forward", "skipType", 636, "rid=" + rid + " kind=" + fwdKind
                + " src=" + talker + " sender=" + sendTalkerRaw);
            continue;
        }
        if (isImage) {
            if (fwdHasKeywords(rid)) {
                gcaLog("forward", "skipImage", "rid=" + rid + " hasKeywords=true src=" + talker + " sender=" + sendTalkerRaw);
                continue;
            }
        } else {
            boolean chatRecordConvert = isFwdConvertLink(rid) && crIsChatRecordXml(content);
            gcaLog("forward", "nonText", "rid=" + rid + " chatRecordConvert=" + chatRecordConvert + " convertLink=" + isFwdConvertLink(rid) + " contentLen=" + content.length());
            if (!chatRecordConvert && !fwdShouldForward(rid, content)) continue;
            if (chatRecordConvert && fwdIsBlocked(rid, content)) continue;
            if (fwdShouldSkipDuplicate(rid, target, sendTalkerRaw, content)) continue;
        }
        if (isImage) {
            gcaImgFwdScheduleDownload(data, target);
        } else if (isFwdConvertLink(rid) && crIsChatRecordXml(content)) {
            gcaLog("forward", "chatRecordXml", "enter rid=" + rid + " target=" + target);
            try {
                doConvertChatRecordXmlForward(target, content, rid, sendTalkerRaw);
            } catch (Throwable e) {
                gcaLog("forward", "chatRecordXml", "err=" + e);
                sendXmlCompat(target, content);
                fwdMaybeAddRecent(rid, target, sendTalkerRaw, content);
            }
        } else if (fwdLooksLikeXml(content)) {
            sendXmlCompat(target, content);
            fwdMaybeAddRecent(rid, target, sendTalkerRaw, content);
        } else {
            gcaLog("forward", "plainText", 734, "rid=" + rid + " typeFallback=text target=" + target
                + " contentLen=" + content.length());
            sendText(target, content);
            fwdMaybeAddRecent(rid, target, sendTalkerRaw, content);
        }
    }
}

/** 文本消息转发（系统消息不转发，由调用方传入 isSystem） */
void forwardHandleText(String talker, String content, String sendTalkerRaw) {
    forwardHandleText(talker, content, sendTalkerRaw, false);
}

void forwardHandleText(String talker, String content, String sendTalkerRaw, boolean isSystem) {
    if (isSystem) {
        gcaLog("forward", "skip", 642, "system message text talker=" + talker);
        return;
    }
    if (fwdLooksLikeInviteSysmsg(content)) {
        fwdLogSkipInvite(null, talker, sendTalkerRaw, content, 646);
        return;
    }
    Set fwdIds = getFwdRuleIds();
    if (fwdIds.isEmpty()) return;

    for (Object ridObj : fwdIds) {
        String rid = (String) ridObj;
        if (!isFwdRuleEnabled(rid)) continue;
        if (!talker.equals(getFwdSourceGroup(rid))) continue;
        Set userFilter = getFwdUserFilter(rid);
        if (!fwdMatchUserFilter(talker, sendTalkerRaw, userFilter)) continue;
        String target = getFwdTarget(rid);
        if (target.isEmpty()) continue;
        if (!isFwdTypeEnabled(rid, "text")) {
            gcaLog("forward", "skipType", 696, "rid=" + rid + " kind=text src=" + talker
                + " sender=" + sendTalkerRaw);
            continue;
        }

        if (isFwdConvertLink(rid) && crIsChatRecordXml(content)) {
            gcaLog("forward", "chatRecordXml", "enterFromText rid=" + rid + " target=" + target);
            try {
                doConvertChatRecordXmlForward(target, content, rid, sendTalkerRaw);
            } catch (Throwable e) {
                gcaLog("forward", "chatRecordXml", "enterFromText err=" + e);
                sendXmlCompat(target, content);
                fwdMaybeAddRecent(rid, target, sendTalkerRaw, content);
            }
            continue;
        }

        if (!fwdShouldForward(rid, content)) continue;
        if (fwdShouldSkipDuplicate(rid, target, sendTalkerRaw, content)) continue;

        boolean convertLink = isFwdConvertLink(rid);
        // 开启转链时脱敏：#公众号:名称 → #公众号:[已脱敏]
        String fwdContent = convertLink ? fwdMaskOfficialAccountTag(content) : content;

        if (convertLink && containsConvertDomain(fwdContent)) {
            try {
                doConvertLink(target, fwdContent, "");
            } catch (Throwable e) {
                gcaLog("forward", "convertLink", "err=" + e);
                sendText(target, fwdContent);
            }
        } else {
            sendText(target, fwdContent);
        }
        fwdMaybeAddRecent(rid, target, sendTalkerRaw, content);
    }
}

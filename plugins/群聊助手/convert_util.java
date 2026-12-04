// ==================== Link Convert Util ====================

import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.json.JSONObject;

int LC_RETRY_MAX = 1;
long LC_RETRY_INTERVAL_MS = 1000L;
/** GET URL 超过此长度易被网关打回 HTML，整段改走按行回退 */
int LC_GET_URL_MAX_LEN = 4096;

ExecutorService gcaLinkConvertPool;

void linkConvertInit() {
    try {
        gcaLinkConvertPool = Executors.newSingleThreadExecutor();
        gcaLog("linkConvert", "onLoad", 0, "pool=singleThread retryMax=" + LC_RETRY_MAX + " intervalMs=" + LC_RETRY_INTERVAL_MS);
    } catch (Throwable e) {
        gcaLog("linkConvert", "onLoad", 0, "init error: " + e);
    }
}

void linkConvertShutdown() {
    try {
        if (gcaLinkConvertPool != null) {
            gcaLinkConvertPool.shutdown();
            try {
                gcaLinkConvertPool.awaitTermination(3, TimeUnit.SECONDS);
            } catch (Throwable e) {
                gcaLog("linkConvert", "onUnload", 0, "awaitTermination: " + e);
            }
        }
        gcaLog("linkConvert", "onUnload", 0, "已停止");
    } catch (Throwable e) {
        gcaLog("linkConvert", "onUnload", 0, "shutdown error: " + e);
    }
}

/** 链接路径段内 ////、/// 规范为 /，保留协议部分的 :// */
String normalizeLinkSlashes(String url) {
    if (url == null || url.isEmpty()) return url;
    int idx = url.indexOf("://");
    String prefix;
    String rest;
    if (idx < 0) {
        prefix = "";
        rest = url;
    } else {
        prefix = url.substring(0, idx + 3);
        rest = url.substring(idx + 3);
    }
    while (rest.contains("////") || rest.contains("///")) {
        rest = rest.replace("////", "/").replace("///", "/");
    }
    return prefix + rest;
}

/** 文本中 http(s)/mp 链接内的多余斜杠规范为单斜杠 */
String normalizeLinkSlashInText(String text) {
    if (text == null || text.isEmpty()) return text;
    java.util.regex.Pattern p = java.util.regex.Pattern.compile(
        "(https?://[^\\s]+|mp://[^\\s]+)", java.util.regex.Pattern.CASE_INSENSITIVE);
    java.util.regex.Matcher m = p.matcher(text);
    StringBuffer sb = new StringBuffer();
    while (m.find()) {
        String fixed = normalizeLinkSlashes(m.group(1));
        m.appendReplacement(sb, java.util.regex.Matcher.quoteReplacement(fixed));
    }
    m.appendTail(sb);
    return sb.toString();
}

String buildConvertUrl(String content, String baseUrl) {
    try {
        String encoded = URLEncoder.encode(content, "UTF-8");
        return baseUrl
            + "?appkey=" + getLcAppkey()
            + "&sid=" + getLcSid()
            + "&pid=" + getLcPid()
            + "&unionId=" + getLcUnionId()
            + "&signurl=1"
            + "&tkl=" + encoded;
    } catch (Exception e) {
        gcaLog("linkConvert", "buildUrl", 90, "encode error: " + e + " baseUrl=" + baseUrl);
    }
    return null;
}

boolean isHtmlRespBody(String body) {
    if (body == null) return false;
    String t = body.trim().toLowerCase();
    if (t.indexOf("<!doctype") == 0) return true;
    if (t.indexOf("<html") == 0) return true;
    return false;
}

String respBodyPrefix(String body) {
    if (body == null || body.isEmpty()) return "";
    String t = body.trim().replace("\r", " ").replace("\n", " ");
    return t.length() > 80 ? t.substring(0, 80) : t;
}

void notifyConvertFailure(final String sendTo, final String content, final String forwardPrefix, final String reason) {
    notifyConvertFailure(sendTo, content, forwardPrefix, reason, false);
}

void notifyConvertFailure(final String sendTo, final String content, final String forwardPrefix, final String reason, final boolean skipFallback) {
    String pathLabel = (forwardPrefix != null) ? "forward" : "linkMonitor";
    String targetName;
    try {
        targetName = safeGroupName(sendTo);
    } catch (Throwable e) {
        targetName = sendTo;
    }
    String notifyMsg = "【转链失败通知】"
        + "\n原因: " + reason
        + "\n目标: " + targetName + " (" + sendTo + ")"
        + "\n路径: " + pathLabel
        + "\n内容:\n" + content;
    try {
        sendText(getNotifyGroup(), notifyMsg);
        gcaLog("linkConvert", "notify", 128, "reason=" + reason + " path=" + pathLabel + " target=" + sendTo + " contentLen=" + content.length() + " skipFallback=" + skipFallback);
    } catch (Throwable e) {
        gcaLog("linkConvert", "notify", 130, "sendText NOTIFY_GROUP error: " + e);
    }

    if (forwardPrefix != null && !skipFallback) {
        try {
            sendText(sendTo, forwardPrefix + content);
            gcaLog("linkConvert", "fallback", 0, "path=forward target=" + sendTo + " contentLen=" + content.length());
        } catch (Throwable e) {
            gcaLog("linkConvert", "fallback", 0, "sendText fallback error: " + e);
        }
    }
}

int _lcTryLastApiStatus = 0;
String _lcTryLastReason = "unknown";

void sendConvertResult(String sendTo, String body, String forwardPrefix, String logTag) {
    String msg = forwardPrefix != null ? forwardPrefix + body : body;
    try {
        sendText(sendTo, msg);
        gcaLog("linkConvert", logTag, 0, "sendTo=" + sendTo + " path=" + (forwardPrefix != null ? "forward" : "linkMonitor") + " outLen=" + msg.length());
    } catch (Throwable e) {
        gcaLog("linkConvert", logTag, 0, "sendText 异常: " + e);
    }
}

/** 尝试转链；成功返回转链文本，失败返回 null。失败信息见 _lcTryLastApiStatus / _lcTryLastReason */
String tryConvertContent(String content) {
    _lcTryLastApiStatus = 0;
    _lcTryLastReason = "unknown";

    if (LC_ENDPOINTS == null || LC_ENDPOINTS.length == 0) {
        _lcTryLastReason = "noEndpoint";
        return null;
    }

    int totalCycles = LC_RETRY_MAX + 1;
    int epCount = LC_ENDPOINTS.length;
    String lastReason = "unknown";
    boolean saw301 = false;
    String last301Msg = "";

    String probeUrl = buildConvertUrl(content, LC_ENDPOINTS[0]);
    if (probeUrl != null && probeUrl.length() > LC_GET_URL_MAX_LEN) {
        _lcTryLastReason = "urlTooLong=" + probeUrl.length();
        gcaLog("linkConvert", "skipWhole", 175, "urlLen=" + probeUrl.length()
            + " max=" + LC_GET_URL_MAX_LEN + " contentLen=" + content.length() + " skipGet=true");
        return null;
    }

    for (int cycle = 1; cycle <= totalCycles; cycle++) {
        int curCycle = cycle;
        String cycleReason = "noEndpointTried";

        for (int epIdx = 0; epIdx < epCount; epIdx++) {
            int curEp = epIdx + 1;
            String baseUrl = LC_ENDPOINTS[epIdx];
            String url = buildConvertUrl(content, baseUrl);
            if (url == null) {
                cycleReason = "ep" + curEp + ":urlEncode";
                continue;
            }

            int respCode = -1;
            String respBody = null;
            String fetchError = null;
            try {
                String[] res = httpGetSync(url, HTTP_CONNECT_TIMEOUT_MS, HTTP_READ_TIMEOUT_MS);
                respCode = Integer.parseInt(res[0]);
                respBody = res[1];
            } catch (Throwable e) {
                fetchError = e.getClass().getSimpleName() + ":" + e.getMessage();
            }

            String outcome = "unknown";
            String detail = "";
            String successContent = null;

            if (fetchError != null) {
                outcome = "http";
                detail = "fetch:" + fetchError;
            } else if (respCode != 200) {
                outcome = "http";
                detail = String.valueOf(respCode);
            } else {
                try {
                    JSONObject json = new JSONObject(respBody);
                    int status = json.optInt("status", 0);
                    String rawContent = json.optString("content", "");
                    if (status == 200) {
                        String converted = normalizeLinkSlashInText(rawContent);
                        if (converted != null && !converted.isEmpty()) {
                            outcome = "success";
                            successContent = converted;
                        } else {
                            outcome = "status200Empty";
                            detail = "200-emptyContent";
                        }
                    } else if (status == 301) {
                        outcome = "status301";
                        detail = rawContent != null && !rawContent.isEmpty() ? rawContent : "301";
                    } else {
                        outcome = "status";
                        detail = String.valueOf(status);
                    }
                } catch (Throwable e) {
                    outcome = "parse";
                    boolean html = isHtmlRespBody(respBody);
                    detail = e.getClass().getSimpleName() + ":" + e.getMessage();
                    gcaLog("linkConvert", "parseFail", 239, "ep=" + curEp
                        + " html=" + html
                        + " http=" + respCode
                        + " urlLen=" + url.length()
                        + " bodyLen=" + (respBody != null ? respBody.length() : 0)
                        + " prefix=" + respBodyPrefix(respBody)
                        + " err=" + detail);
                    if (html) {
                        outcome = "parseHtml";
                    }
                }
            }

            if ("success".equals(outcome)) {
                gcaLog("linkConvert", "ok", 0, "cycle=" + curCycle + " ep=" + curEp + " outLen=" + successContent.length());
                return successContent;
            }

            if ("status301".equals(outcome)) {
                saw301 = true;
                last301Msg = detail;
                cycleReason = "ep" + curEp + ":status301=" + (detail.length() > 80 ? detail.substring(0, 80) : detail);
                gcaLog("linkConvert", "ep301", 0, "cycle=" + curCycle + " ep=" + curEp + " msg=" + cycleReason + " tryNext=true");
                continue;
            }

            if ("status200Empty".equals(outcome)) {
                cycleReason = "ep" + curEp + ":status200Empty";
                gcaLog("linkConvert", "epEmpty", 0, "cycle=" + curCycle + " ep=" + curEp + " tryNext=true");
                continue;
            }

            if ("http".equals(outcome)) {
                cycleReason = "ep" + curEp + ":http=" + detail;
            } else if ("status".equals(outcome)) {
                cycleReason = "ep" + curEp + ":status=" + detail;
            } else if ("parseHtml".equals(outcome)) {
                cycleReason = "ep" + curEp + ":parseHtml=" + detail;
                lastReason = cycleReason;
                gcaLog("linkConvert", "epFail", 278, "cycle=" + curCycle + " ep=" + curEp
                    + " reason=" + cycleReason + " stopRetry=true");
                _lcTryLastReason = lastReason;
                return null;
            } else if ("parse".equals(outcome)) {
                cycleReason = "ep" + curEp + ":parse=" + detail;
            } else {
                cycleReason = "ep" + curEp + ":" + outcome + "=" + detail;
            }
            gcaLog("linkConvert", "epFail", 0, "cycle=" + curCycle + " ep=" + curEp + " reason=" + cycleReason);
        }

        lastReason = cycleReason;
        if (curCycle < totalCycles) {
            try {
                Thread.sleep(LC_RETRY_INTERVAL_MS);
            } catch (InterruptedException ie) {
                Thread.currentThread().interrupt();
                break;
            }
        }
    }

    if (saw301) {
        _lcTryLastApiStatus = 301;
        _lcTryLastReason = "status=301" + (last301Msg != null && !last301Msg.isEmpty()
            ? ":" + (last301Msg.length() > 60 ? last301Msg.substring(0, 60) : last301Msg) : "");
    } else {
        _lcTryLastReason = lastReason;
    }
    gcaLog("linkConvert", "allFail", 0, "reason=" + _lcTryLastReason + " saw301=" + saw301);
    return null;
}

/** 按行回退：含可转链域名或淘宝口令的行单独请求；返回 [merged, anyConverted] */
Object[] tryConvertByLines(String content) {
    if (content == null) content = "";
    String normalized = content.replace("\r\n", "\n").replace("\r", "");
    String[] lines = normalized.split("\n", -1);
    boolean anyConverted = false;
    int convertableCount = 0;
    StringBuilder sb = new StringBuilder();
    gcaLog("linkConvert", "lineFallback", 0, "totalLines=" + lines.length);

    for (int i = 0; i < lines.length; i++) {
        if (i > 0) sb.append("\n");
        String line = lines[i];
        if (containsConvertDomain(line)) {
            convertableCount++;
            String converted = tryConvertContent(line);
            if (converted != null && !converted.isEmpty()) {
                sb.append(converted);
                anyConverted = true;
                gcaLog("linkConvert", "lineOk", 0, "lineIdx=" + i + " outLen=" + converted.length());
            } else {
                sb.append(line);
                gcaLog("linkConvert", "lineFail", 0, "lineIdx=" + i + " keepOriginal reason=" + _lcTryLastReason);
            }
        } else {
            sb.append(line);
        }
    }

    gcaLog("linkConvert", "lineFallback", 0, "convertableLines=" + convertableCount + " anyConverted=" + anyConverted + " mergedLen=" + sb.length());
    return new Object[] { sb.toString(), Boolean.valueOf(anyConverted) };
}

/** 整段失败后：按行 → 文内 URL 回退；有转成功则发送合并结果，全失败再通知。 */
void handleConvertFallback(String sendTo, String content, String forwardPrefix, String triggerReason) {
    gcaLog("linkConvert", "fallback", 347, "trigger=" + triggerReason + " sendTo=" + sendTo
        + " contentLen=" + (content != null ? content.length() : 0));
    Object[] lineResult = tryConvertByLines(content);
    String merged = (String) lineResult[0];
    boolean anyConverted = ((Boolean) lineResult[1]).booleanValue();
    if (!anyConverted) {
        String urlMerged = fwdConvertUrlsInText(content);
        if (urlMerged != null && !urlMerged.equals(content)) {
            merged = urlMerged;
            anyConverted = true;
            gcaLog("linkConvert", "fallback", 357, "urlInText=true outLen=" + merged.length());
        }
    }
    sendConvertResult(sendTo, merged, forwardPrefix, anyConverted ? "fallbackSuccess" : "fallbackAllFail");
    if (!anyConverted) {
        notifyConvertFailure(sendTo, content, forwardPrefix, triggerReason + "-fallbackAllFail", true);
    }
}

void convertLink(final String talker, String content) {
    doConvertLink(talker, content, null);
}

void doConvertLink(final String sendTo, String content, final String forwardPrefix) {
    content = normalizeLinkSlashInText(content);
    final String normalizedContent = content;
    if (gcaLinkConvertPool == null) {
        gcaLog("linkConvert", "submit", 0, "pool 未初始化，直接当作失败处理 sendTo=" + sendTo);
        notifyConvertFailure(sendTo, normalizedContent, forwardPrefix, "poolNotReady");
        return;
    }
    gcaLog("linkConvert", "submit", 0, "sendTo=" + sendTo + " path=" + (forwardPrefix != null ? "forward" : "linkMonitor") + " contentLen=" + normalizedContent.length());
    try {
        gcaLinkConvertPool.execute(new Runnable() {
            public void run() {
                runConvertTask(sendTo, normalizedContent, forwardPrefix);
            }
        });
    } catch (Throwable e) {
        gcaLog("linkConvert", "submit", 0, "execute error: " + e);
        notifyConvertFailure(sendTo, normalizedContent, forwardPrefix, "submitError:" + e.getClass().getSimpleName());
    }
}

/** 工作线程内：整段转链；失败则按行/文内 URL 回退，合并后始终发送，全失败再通知。 */
void runConvertTask(final String sendTo, final String content, final String forwardPrefix) {
    if (LC_ENDPOINTS == null || LC_ENDPOINTS.length == 0) {
        gcaLog("linkConvert", "run", 0, "LC_ENDPOINTS 为空 sendTo=" + sendTo);
        notifyConvertFailure(sendTo, content, forwardPrefix, "noEndpoint");
        return;
    }

    gcaLog("linkConvert", "run", 0, "sendTo=" + sendTo + " contentLen=" + content.length());
    String result = tryConvertContent(content);
    if (result != null) {
        sendConvertResult(sendTo, result, forwardPrefix, "success");
        return;
    }

    String failReason = _lcTryLastReason != null ? _lcTryLastReason : "unknown";
    gcaLog("linkConvert", "wholeFail", 407, "reason=" + failReason + " sendTo=" + sendTo
        + " apiStatus=" + _lcTryLastApiStatus + " tryFallback=true");
    handleConvertFallback(sendTo, content, forwardPrefix, failReason);
}

/** 去掉 URL 末尾常见标点（保留原文中非 URL 部分） */
String fwdTrimUrlTrailingPunct(String url) {
    if (url == null || url.isEmpty()) return url;
    while (url.length() > 0) {
        char c = url.charAt(url.length() - 1);
        if (c == '.' || c == ',' || c == ';' || c == '，' || c == '。' || c == '；'
            || c == ')' || c == ']' || c == '>' || c == '"' || c == '\'' || c == '」' || c == '「') {
            url = url.substring(0, url.length() - 1);
        } else {
            break;
        }
    }
    return url;
}

/** 混合文案中提取 http(s)/mp 可转链 URL 并逐条替换 */
String fwdConvertUrlsInText(String text) {
    if (text == null || text.isEmpty()) return text;
    java.util.regex.Pattern pat = java.util.regex.Pattern.compile(
        "(https?://[^\\s<>\"']+|mp://[^\\s<>\"']+)", java.util.regex.Pattern.CASE_INSENSITIVE
    );
    java.util.regex.Matcher m = pat.matcher(text);
    StringBuffer sb = new StringBuffer();
    boolean any = false;
    while (m.find()) {
        String raw = m.group(1);
        String url = fwdTrimUrlTrailingPunct(raw);
        String replacement = raw;
        if (containsConvertDomain(url)) {
            String converted = tryConvertContent(url);
            if (converted != null && !converted.isEmpty() && !converted.equals(url)) {
                replacement = converted;
                if (raw.length() > url.length()) {
                    replacement = converted + raw.substring(url.length());
                }
                any = true;
                gcaLog("linkConvert", "urlInText", 0, "ok url=" + url);
            }
        }
        m.appendReplacement(sb, java.util.regex.Matcher.quoteReplacement(replacement));
    }
    if (!any) return text;
    m.appendTail(sb);
    return sb.toString();
}

/**
 * 转链转发脱敏：#公众号:平和味道 其他 → #公众号:[已脱敏] 其他
 * 名称到空白为止；与后续正文之间原有空格保留。
 */
String fwdMaskOfficialAccountTag(String text) {
    if (text == null || text.isEmpty()) return text;
    if (text.indexOf("#公众号") < 0) return text;
    try {
        String next = text.replaceAll("#公众号[:：][^\\s]*", "#公众号:[已脱敏]");
        if (!next.equals(text)) {
            gcaLog("forward", "maskOA", 0, "masked 公众号 tag inLen=" + text.length()
                + " outLen=" + next.length());
        }
        return next;
    } catch (Throwable e) {
        gcaLog("forward", "maskOA", 0, "err=" + e);
        return text;
    }
}

/** 单段文本转链；失败返回原文（按行 / 文内 URL 回退） */
String fwdTryConvertPlainText(String text) {
    if (text == null) text = "";
    text = normalizeLinkSlashInText(text);
    String result = tryConvertContent(text);
    if (result != null && !result.isEmpty() && !result.equals(text)) return result;

    Object[] lineResult = tryConvertByLines(text);
    String merged = (String) lineResult[0];
    if (((Boolean) lineResult[1]).booleanValue() && !merged.equals(text)) return merged;

    String urlMerged = fwdConvertUrlsInText(text);
    if (!urlMerged.equals(text)) return urlMerged;

    return text;
}

/** 聊天记录 XML：外层 des 发言人 → 解包 recorditem → 身份替换 → datadesc 转链 → 回写；有改动返回新 XML，否则 null */
String fwdConvertChatRecordXml(String xml) {
    if (xml == null || xml.isEmpty()) return null;

    String working = xml;
    boolean changed = false;
    Object[] desResult = new Object[] { working, Boolean.FALSE };
    Object[] titleResult = new Object[] { working, Boolean.FALSE };
    Object[] idResult = new Object[] { "", Boolean.FALSE };
    Object[] hashResult = new Object[] { "", Boolean.FALSE };
    Object[] innerDescResult = new Object[] { "", Boolean.FALSE };
    Object[] innerTitleResult = new Object[] { "", Boolean.FALSE };
    Object[] timeResult = new Object[] { "", Boolean.FALSE };
    Object[] datadescResult = new Object[] { "", Boolean.FALSE, Integer.valueOf(0) };
    Map unwrap = null;
    String inner = "";
    int datadescConverted = 0;

    try {
        desResult = crReplaceOuterAppmsgDes(working);
        working = (String) desResult[0];
        if (((Boolean) desResult[1]).booleanValue()) changed = true;
    } catch (Throwable e) {
        gcaLog("chatRecordXml", "outerDes", 0, "err=" + e);
    }

    try {
        titleResult = crReplaceOuterAppmsgTitle(working);
        working = (String) titleResult[0];
        if (((Boolean) titleResult[1]).booleanValue()) changed = true;
    } catch (Throwable e) {
        gcaLog("chatRecordXml", "outerTitle", 0, "err=" + e);
    }

    try {
        unwrap = crUnwrapChatRecord(working);
        inner = (String) unwrap.get("editable");
        if (inner == null) inner = "";
    } catch (Throwable e) {
        gcaLog("chatRecordXml", "unwrap", 0, "err=" + e);
        return null;
    }

    try {
        idResult = crReplaceAllSourceIdentity(inner);
        inner = (String) idResult[0];
        if (((Boolean) idResult[1]).booleanValue()) changed = true;
    } catch (Throwable e) {
        gcaLog("chatRecordXml", "identity", 0, "err=" + e);
    }

    try {
        hashResult = crReplaceAllHashUsername(inner);
        inner = (String) hashResult[0];
        if (((Boolean) hashResult[1]).booleanValue()) changed = true;
    } catch (Throwable e) {
        gcaLog("chatRecordXml", "hash", 0, "err=" + e);
    }

    try {
        innerDescResult = crReplaceRecordinfoDesc(inner);
        inner = (String) innerDescResult[0];
        if (((Boolean) innerDescResult[1]).booleanValue()) changed = true;
    } catch (Throwable e) {
        gcaLog("chatRecordXml", "innerDesc", 0, "err=" + e);
    }

    try {
        innerTitleResult = crReplaceRecordinfoTitle(inner);
        inner = (String) innerTitleResult[0];
        if (((Boolean) innerTitleResult[1]).booleanValue()) changed = true;
    } catch (Throwable e) {
        gcaLog("chatRecordXml", "innerTitle", 0, "err=" + e);
    }

    try {
        timeResult = crRandomBumpDataitemTimes(inner);
        inner = (String) timeResult[0];
        if (((Boolean) timeResult[1]).booleanValue()) changed = true;
    } catch (Throwable e) {
        gcaLog("chatRecordXml", "timeBump", 0, "err=" + e);
    }

    try {
        datadescResult = crConvertDatadescItems(inner);
        inner = (String) datadescResult[0];
        datadescConverted = ((Integer) datadescResult[2]).intValue();
        if (((Boolean) datadescResult[1]).booleanValue()) changed = true;
    } catch (Throwable e) {
        gcaLog("chatRecordXml", "datadesc", 0, "err=" + e);
    }

    gcaLog("chatRecordXml", "summary", 0, "outerDesChanged=" + ((Boolean) desResult[1]).booleanValue()
        + " outerTitleChanged=" + ((Boolean) titleResult[1]).booleanValue()
        + " innerDescChanged=" + ((Boolean) innerDescResult[1]).booleanValue()
        + " innerTitleChanged=" + ((Boolean) innerTitleResult[1]).booleanValue()
        + " timeBumpChanged=" + ((Boolean) timeResult[1]).booleanValue()
        + " hashChanged=" + ((Boolean) hashResult[1]).booleanValue()
        + " identityChanged=" + ((Boolean) idResult[1]).booleanValue()
        + " datadescConverted=" + datadescConverted + " changed=" + changed);

    String result = working;
    boolean innerChanged = ((Boolean) idResult[1]).booleanValue()
        || ((Boolean) hashResult[1]).booleanValue()
        || ((Boolean) innerDescResult[1]).booleanValue()
        || ((Boolean) innerTitleResult[1]).booleanValue()
        || ((Boolean) timeResult[1]).booleanValue()
        || ((Boolean) datadescResult[1]).booleanValue();
    if (innerChanged && unwrap != null) {
        try {
            result = crRepackChatRecord(unwrap, inner);
        } catch (Throwable e) {
            gcaLog("chatRecordXml", "repack", 0, "err=" + e);
            result = working;
        }
    }

    try {
        Object[] finalDes = crReplaceOuterAppmsgDes(result);
        result = (String) finalDes[0];
        if (((Boolean) finalDes[1]).booleanValue()) {
            changed = true;
            gcaLog("chatRecordXml", "outerDes", 0, "finalPatch=true");
        }
    } catch (Throwable e) {
        gcaLog("chatRecordXml", "outerDes", 0, "finalErr=" + e);
    }

    try {
        Object[] finalTitle = crReplaceOuterAppmsgTitle(result);
        result = (String) finalTitle[0];
        if (((Boolean) finalTitle[1]).booleanValue()) {
            changed = true;
            gcaLog("chatRecordXml", "outerTitle", 0, "finalPatch=true");
        }
    } catch (Throwable e) {
        gcaLog("chatRecordXml", "outerTitle", 0, "finalErr=" + e);
    }

    if (!changed || result == null) {
        gcaLog("chatRecordXml", "process", 0, "skip noChange xmlLen=" + xml.length() + " datadescConverted=" + datadescConverted);
        return null;
    }

    gcaLog("chatRecordXml", "process", 0, "done outerLen=" + result.length() + " datadescConverted=" + datadescConverted);
    return result;
}

void notifyConvertXmlFailure(String sendTo, String xml, String reason) {
    String targetName;
    try {
        targetName = safeGroupName(sendTo);
    } catch (Throwable e) {
        targetName = sendTo;
    }
    String notifyMsg = "【转链失败通知】"
        + "\n原因: " + reason
        + "\n目标: " + targetName + " (" + sendTo + ")"
        + "\n路径: forward-chatRecordXml"
        + "\n内容长度: " + (xml != null ? xml.length() : 0);
    try {
        sendText(getNotifyGroup(), notifyMsg);
        gcaLog("linkConvert", "chatRecordXmlFail", 596, "reason=" + reason + " target=" + sendTo + " notifyOk=true");
    } catch (Throwable e) {
        gcaLog("linkConvert", "chatRecordXmlFail", 598, "reason=" + reason + " notifyErr=" + e);
    }
    try {
        sendXmlCompat(sendTo, xml);
        gcaLog("linkConvert", "chatRecordXmlFail", 0, "fallback=originalXml target=" + sendTo);
    } catch (Throwable e) {
        gcaLog("linkConvert", "chatRecordXmlFail", 0, "sendXmlCompat err=" + e);
    }
}

void runChatRecordXmlConvertTask(String sendTo, String xml, String ruleId, String sender) {
    gcaLog("forward", "chatRecordXml", 670, "run sendTo=" + sendTo + " rid=" + ruleId + " xmlLen=" + xml.length());
    String result = fwdConvertChatRecordXml(xml);
    String toSend = result != null ? result : xml;
    try {
        sendXmlCompat(sendTo, toSend);
        gcaLog("forward", "chatRecordXml", 675, "sendXmlCompat ok target=" + sendTo
            + " changed=" + (result != null) + " outLen=" + toSend.length());
        fwdMaybeAddRecent(ruleId, sendTo, sender, xml);
    } catch (Throwable e) {
        gcaLog("forward", "chatRecordXml", 679, "sendXmlCompat err=" + e);
        notifyConvertXmlFailure(sendTo, xml, "sendXml:" + e.getClass().getSimpleName());
        fwdMaybeAddRecent(ruleId, sendTo, sender, xml);
    }
}

void doConvertChatRecordXmlForward(final String sendTo, final String xml, final String ruleId, final String sender) {
    if (xml == null || xml.isEmpty()) return;
    final String originalXml = xml;
    final String rid = ruleId != null ? ruleId : "";
    final String from = sender != null ? sender : "";
    if (gcaLinkConvertPool == null) {
        gcaLog("forward", "chatRecordXml", 691, "poolNotReady sendTo=" + sendTo);
        notifyConvertXmlFailure(sendTo, originalXml, "poolNotReady");
        fwdMaybeAddRecent(rid, sendTo, from, originalXml);
        return;
    }
    gcaLog("forward", "chatRecordXml", 696, "submit sendTo=" + sendTo + " rid=" + rid + " xmlLen=" + originalXml.length());
    try {
        gcaLinkConvertPool.execute(new Runnable() {
            public void run() {
                runChatRecordXmlConvertTask(sendTo, originalXml, rid, from);
            }
        });
    } catch (Throwable e) {
        gcaLog("forward", "chatRecordXml", 704, "submit err=" + e);
        notifyConvertXmlFailure(sendTo, originalXml, "submitError:" + e.getClass().getSimpleName());
        fwdMaybeAddRecent(rid, sendTo, from, originalXml);
    }
}

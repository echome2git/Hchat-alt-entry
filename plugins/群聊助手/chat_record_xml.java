// ==================== Chat Record XML (type=19) ====================

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** 聊天记录转发时统一的 hashusername，修改此处即可 */
String CR_HASH_USERNAME = "e6eefd6bcf4cdd370175b9b90e438aa6fffdc813b37bbcbdd1c0d0b5ba2ee7fb";

void crLog(String tag, String msg) {
    gcaLog("[群聊助手][chatRecordXml][" + tag + "] t=" + System.currentTimeMillis() + " " + msg);
}

boolean crIsChatRecordXml(String xml) {
    if (xml == null || xml.isEmpty()) return false;
    if (java.util.regex.Pattern.compile("<type>\\s*19\\s*</type>", java.util.regex.Pattern.CASE_INSENSITIVE).matcher(xml).find()) {
        return true;
    }
    String lower = xml.toLowerCase();
    return lower.contains("<recorditem") && lower.contains("<datalist") && lower.contains("<datadesc>");
}

/** 比较转链前后文本时统一换行 */
String crNormalizeTextLineEndings(String text) {
    if (text == null) return "";
    return text.replace("\r\n", "\n").replace('\r', '\n');
}

/** 解码 datadesc / recorditem 内常见 XML 实体 */
String crDecodeXmlText(String raw) {
    if (raw == null) return "";
    String s = raw;
    s = s.replace("&lt;", "<");
    s = s.replace("&gt;", ">");
    s = s.replace("&quot;", "\"");
    s = s.replace("&apos;", "'");
    s = s.replace("&#x0A;", "\n");
    s = s.replace("&#x0a;", "\n");
    s = s.replace("&#x0D;", "\r");
    s = s.replace("&#x0d;", "\r");
    s = s.replace("&#x20;", " ");
    s = s.replace("&#10;", "\n");
    s = s.replace("&#13;", "\r");
    s = s.replace("&amp;", "&");
    return s;
}

/** 写回标签正文前的 XML 安全编码 */
String crEncodeXmlText(String plain) {
    if (plain == null) return "";
    StringBuilder sb = new StringBuilder();
    for (int i = 0; i < plain.length(); i++) {
        char c = plain.charAt(i);
        if (c == '&') sb.append("&amp;");
        else if (c == '<') sb.append("&lt;");
        else if (c == '>') sb.append("&gt;");
        else if (c == '\n') sb.append("&#x0A;");
        else if (c == '\r') sb.append("");
        else sb.append(c);
    }
    return sb.toString();
}

/** recorditem 内层写回外层前的转义（仅 & < >） */
String crEncodeRecorditemInner(String inner) {
    if (inner == null) return "";
    StringBuilder sb = new StringBuilder();
    for (int i = 0; i < inner.length(); i++) {
        char c = inner.charAt(i);
        if (c == '&') sb.append("&amp;");
        else if (c == '<') sb.append("&lt;");
        else if (c == '>') sb.append("&gt;");
        else sb.append(c);
    }
    return sb.toString();
}

String crExtractAttr(String openTag, String attrName) {
    if (openTag == null || attrName == null) return "";
    java.util.regex.Matcher m = java.util.regex.Pattern.compile(
        attrName + "\\s*=\\s*[\"']([^\"']*)[\"']", java.util.regex.Pattern.CASE_INSENSITIVE
    ).matcher(openTag);
    return m.find() ? m.group(1) : "";
}

/** 解包 recorditem 转义层，得到可编辑内层 XML */
Map crUnwrapChatRecord(String xml) {
    Map out = new HashMap();
    out.put("outer", xml);
    out.put("hasRecorditem", Boolean.FALSE);
    out.put("escaped", Boolean.FALSE);
    out.put("editable", xml);
    if (xml == null || xml.isEmpty()) return out;

    java.util.regex.Matcher ri = java.util.regex.Pattern.compile(
        "<recorditem\\b[^>]*>(.*?)</recorditem>", java.util.regex.Pattern.DOTALL | java.util.regex.Pattern.CASE_INSENSITIVE
    ).matcher(xml);
    if (!ri.find()) return out;

    String rawInner = ri.group(1);
    out.put("hasRecorditem", Boolean.TRUE);
    out.put("riContentStart", Integer.valueOf(ri.start(1)));
    out.put("riContentEnd", Integer.valueOf(ri.end(1)));

    String editable = crExtractRecorditemEditable(rawInner);
    boolean escaped = rawInner.indexOf("&lt;") >= 0 || rawInner.indexOf("&gt;") >= 0;
    out.put("escaped", Boolean.valueOf(escaped));
    out.put("rawInner", rawInner);
    out.put("editable", editable);
    crLog("unwrap", "hasRecorditem=true escaped=" + escaped + " innerLen=" + editable.length());
    return out;
}

/** 从 recorditem 正文提取可编辑内层 XML（CDATA / HTML 转义 / 明文） */
String crExtractRecorditemEditable(String rawInner) {
    if (rawInner == null) return "";
    String s = rawInner.trim();

    java.util.regex.Matcher cdataM = java.util.regex.Pattern.compile(
        "<!\\[CDATA\\[(.*?)\\]\\]>", java.util.regex.Pattern.DOTALL
    ).matcher(s);
    StringBuilder cdataBody = new StringBuilder();
    boolean hasCdata = false;
    while (cdataM.find()) {
        String block = cdataM.group(1);
        if (block != null && !block.isEmpty()) {
            if (cdataBody.length() > 0) cdataBody.append('\n');
            cdataBody.append(block);
            hasCdata = true;
        }
    }
    if (hasCdata && cdataBody.length() > 0) {
        crLog("recorditem", "format=cdata innerLen=" + cdataBody.length());
        return cdataBody.toString();
    }

    if (s.startsWith("<![CDATA[]]>")) {
        String rest = s.substring("<![CDATA[]]>".length());
        crLog("recorditem", "format=cdataEmptyPrefix innerLen=" + rest.length());
        return rest;
    }

    if (s.indexOf("&lt;") >= 0 || s.indexOf("&gt;") >= 0) {
        String decoded = crDecodeXmlText(s);
        crLog("recorditem", "format=escaped innerLen=" + decoded.length());
        return decoded;
    }

    crLog("recorditem", "format=plain innerLen=" + s.length());
    return s;
}

String crRepackRecorditemInner(String rawInner, String editedInner, boolean escaped) {
    if (rawInner == null) rawInner = "";
    if (editedInner == null) editedInner = "";

    java.util.regex.Matcher cdataM = java.util.regex.Pattern.compile(
        "<!\\[CDATA\\[(.*?)\\]\\]>", java.util.regex.Pattern.DOTALL
    ).matcher(rawInner);
    if (cdataM.find()) {
        String prefix = rawInner.substring(0, cdataM.start());
        String suffix = rawInner.substring(cdataM.end());
        if (prefix.trim().isEmpty() && suffix.trim().isEmpty()) {
            return "<![CDATA[" + editedInner + "]]>";
        }
    }
    if (rawInner.startsWith("<![CDATA[]]>")) {
        return "<![CDATA[]]>" + (escaped ? crEncodeRecorditemInner(editedInner) : editedInner);
    }
    return escaped ? crEncodeRecorditemInner(editedInner) : editedInner;
}

String crRepackChatRecord(Map unwrap, String editedInner) {
    if (unwrap == null || editedInner == null) return editedInner;
    if (!((Boolean) unwrap.get("hasRecorditem")).booleanValue()) return editedInner;
    String outer = (String) unwrap.get("outer");
    String rawInner = (String) unwrap.get("rawInner");
    boolean escaped = ((Boolean) unwrap.get("escaped")).booleanValue();
    String newInner = crRepackRecorditemInner(rawInner, editedInner, escaped);
    int start = ((Integer) unwrap.get("riContentStart")).intValue();
    int end = ((Integer) unwrap.get("riContentEnd")).intValue();
    String result = outer.substring(0, start) + newInner + outer.substring(end);
    crLog("repack", "innerLen=" + editedInner.length() + " rawInnerLen=" + rawInner.length() + " outerLen=" + result.length());
    return result;
}

/** 解析 datalist 内全部 dataitem（需 datadesc），返回 innerStart/innerEnd 坐标 */
List crParseDatalistItems(String xml) {
    List out = new ArrayList();
    if (xml == null || xml.isEmpty()) return out;

    java.util.regex.Matcher dlM = java.util.regex.Pattern.compile(
        "<datalist\\b[^>]*>(.*?)</datalist>", java.util.regex.Pattern.DOTALL | java.util.regex.Pattern.CASE_INSENSITIVE
    ).matcher(xml);
    if (!dlM.find()) {
        crLog("parse", "datalist not found");
        return out;
    }

    String datalistBody = dlM.group(1);
    int datalistBodyStart = dlM.start(1);

    java.util.regex.Pattern itemPat = java.util.regex.Pattern.compile(
        "<dataitem\\b[^>]*>.*?</dataitem>", java.util.regex.Pattern.DOTALL | java.util.regex.Pattern.CASE_INSENSITIVE
    );
    java.util.regex.Matcher itemM = itemPat.matcher(datalistBody);

    int itemIndex = 0;
    while (itemM.find()) {
        String itemBlock = itemM.group(0);
        int itemBlockStartInXml = datalistBodyStart + itemM.start();

        java.util.regex.Matcher openM = java.util.regex.Pattern.compile(
            "<dataitem\\b[^>]*>", java.util.regex.Pattern.CASE_INSENSITIVE
        ).matcher(itemBlock);
        String openTag = openM.find() ? openM.group(0) : "";
        String datatype = crExtractAttr(openTag, "datatype");

        java.util.regex.Matcher descM = java.util.regex.Pattern.compile(
            "<datadesc>(.*?)</datadesc>", java.util.regex.Pattern.DOTALL | java.util.regex.Pattern.CASE_INSENSITIVE
        ).matcher(itemBlock);

        if (!descM.find()) {
            crLog("parse", "itemIdx=" + itemIndex + " datatype=" + datatype + " no datadesc skip");
            itemIndex++;
            continue;
        }

        String datadescRaw = crUnwrapCdataBody(descM.group(1));
        int innerStart = itemBlockStartInXml + descM.start(1);
        int innerEnd = itemBlockStartInXml + descM.end(1);

        Map item = new HashMap();
        item.put("itemIndex", Integer.valueOf(itemIndex));
        item.put("datatype", datatype);
        item.put("datadescRaw", datadescRaw);
        item.put("innerStart", Integer.valueOf(innerStart));
        item.put("innerEnd", Integer.valueOf(innerEnd));
        out.add(item);

        crLog("parse", "itemIdx=" + itemIndex + " datatype=" + datatype + " datadescLen=" + datadescRaw.length());
        itemIndex++;
    }

    crLog("parse", "itemCount=" + out.size());
    return out;
}

/** datalist 内全部 datadesc：转链（有域名或淘宝口令时）+ 公众号标签脱敏；返回 [inner, changed, convertedCount] */
Object[] crConvertDatadescItems(String inner) {
    if (inner == null || inner.isEmpty()) return new Object[] { inner, Boolean.FALSE, Integer.valueOf(0) };

    List items = crParseDatalistItems(inner);
    List patches = new ArrayList();
    int convertableCount = 0;
    int convertedCount = 0;
    int maskedCount = 0;

    for (int i = 0; i < items.size(); i++) {
        Map item = (Map) items.get(i);
        int itemIdx = ((Integer) item.get("itemIndex")).intValue();
        String datatype = (String) item.get("datatype");
        String datadescRaw = (String) item.get("datadescRaw");
        if (datadescRaw == null || datadescRaw.isEmpty()) continue;

        String decoded = crDecodeXmlText(datadescRaw);
        String normDecoded = crNormalizeTextLineEndings(decoded);
        String working = normDecoded;
        boolean linkChanged = false;

        if (containsConvertDomain(working)) {
            convertableCount++;
            crLog("datadesc", "itemIdx=" + itemIdx + " datatype=" + datatype + " hasDomain=true tryWhole inLen=" + working.length()
                + " preview=" + (working.length() > 80 ? working.substring(0, 80) : working));
            String converted = fwdTryConvertPlainText(working);
            if (converted != null && !crNormalizeTextLineEndings(converted).equals(working)) {
                working = converted;
                linkChanged = true;
                convertedCount++;
                crLog("datadesc", "itemIdx=" + itemIdx + " datatype=" + datatype + " converted=true outLen=" + working.length());
            } else {
                crLog("datadesc", "itemIdx=" + itemIdx + " datatype=" + datatype + " converted=false reason=" + _lcTryLastReason);
            }
        }

        String masked = fwdMaskOfficialAccountTag(working);
        boolean maskChanged = !crNormalizeTextLineEndings(masked).equals(crNormalizeTextLineEndings(working));
        if (maskChanged) {
            working = masked;
            maskedCount++;
            crLog("datadesc", "itemIdx=" + itemIdx + " datatype=" + datatype + " maskOA=true");
        }

        if (linkChanged || maskChanged) {
            if (!crNormalizeTextLineEndings(working).equals(normDecoded)) {
                Map patch = new HashMap();
                patch.put("innerStart", item.get("innerStart"));
                patch.put("innerEnd", item.get("innerEnd"));
                patch.put("newText", crEncodeXmlText(working));
                patches.add(patch);
            }
        } else if (!containsConvertDomain(normDecoded)) {
            crLog("datadesc", "itemIdx=" + itemIdx + " datatype=" + datatype + " hasDomain=false noMask skip");
        }
    }

    crLog("datadesc", "summary convertable=" + convertableCount + " converted=" + convertedCount
        + " maskedOA=" + maskedCount + " patches=" + patches.size());
    if (patches.isEmpty()) {
        return new Object[] { inner, Boolean.FALSE, Integer.valueOf(0) };
    }
    return new Object[] { crApplySpanPatches(inner, patches), Boolean.TRUE, Integer.valueOf(convertedCount) };
}

boolean crItemHasConvertDomain(Map item) {
    if (item == null) return false;
    String raw = (String) item.get("datadescRaw");
    if (raw == null || raw.isEmpty()) return false;
    String decoded = crDecodeXmlText(raw);
    return containsConvertDomain(decoded);
}

/** 按坐标从大到小替换 */
String crApplySpanPatches(String xml, List patches) {
    if (xml == null || patches == null || patches.isEmpty()) return xml;

    List sorted = new ArrayList(patches);
    Collections.sort(sorted, new Comparator() {
        public int compare(Object a, Object b) {
            int sa = ((Integer) ((Map) a).get("innerStart")).intValue();
            int sb = ((Integer) ((Map) b).get("innerStart")).intValue();
            return sb - sa;
        }
    });

    String result = xml;
    for (int i = 0; i < sorted.size(); i++) {
        Map p = (Map) sorted.get(i);
        int start = ((Integer) p.get("innerStart")).intValue();
        int end = ((Integer) p.get("innerEnd")).intValue();
        String newText = (String) p.get("newText");
        if (newText == null) newText = "";
        if (start < 0 || end > result.length() || start > end) {
            crLog("patch", "invalid span start=" + start + " end=" + end + " xmlLen=" + result.length());
            continue;
        }
        result = result.substring(0, start) + newText + result.substring(end);
    }
    return result;
}

/** 随机 1-5 秒增量 */
int crRandomBumpSeconds() {
    return 1 + (int) (Math.random() * 5.0);
}

/** sourcetime 正文增加秒数，保持 &#x20; 日期时间分隔格式 */
String crBumpSourceTimeRaw(String raw, int addSec) {
    if (raw == null || addSec <= 0) return raw;
    String decoded = crDecodeXmlText(raw).trim();
    java.util.regex.Matcher m = java.util.regex.Pattern.compile(
        "(\\d{4})-(\\d{1,2})-(\\d{1,2})[\\s\u00A0]+(\\d{1,2}):(\\d{1,2})(?::(\\d{1,2}))?"
    ).matcher(decoded);
    if (!m.find()) {
        crLog("timeBump", "sourcetime noMatch raw=" + decoded);
        return raw;
    }
    try {
        java.util.Calendar cal = java.util.Calendar.getInstance();
        cal.set(java.util.Calendar.MILLISECOND, 0);
        int sec = 0;
        if (m.group(6) != null && !m.group(6).isEmpty()) {
            sec = Integer.parseInt(m.group(6));
        }
        cal.set(
            Integer.parseInt(m.group(1)),
            Integer.parseInt(m.group(2)) - 1,
            Integer.parseInt(m.group(3)),
            Integer.parseInt(m.group(4)),
            Integer.parseInt(m.group(5)),
            sec
        );
        cal.add(java.util.Calendar.SECOND, addSec);
        String date = String.format("%04d-%02d-%02d",
            Integer.valueOf(cal.get(java.util.Calendar.YEAR)),
            Integer.valueOf(cal.get(java.util.Calendar.MONTH) + 1),
            Integer.valueOf(cal.get(java.util.Calendar.DAY_OF_MONTH)));
        String time = String.format("%02d:%02d:%02d",
            Integer.valueOf(cal.get(java.util.Calendar.HOUR_OF_DAY)),
            Integer.valueOf(cal.get(java.util.Calendar.MINUTE)),
            Integer.valueOf(cal.get(java.util.Calendar.SECOND)));
        return date + "&#x20;" + time;
    } catch (Throwable e) {
        crLog("timeBump", "sourcetime parse err=" + e + " raw=" + decoded);
        return raw;
    }
}

/** srcMsgCreateTime 正文增加秒数 */
String crBumpCreateTimeRaw(String raw, int addSec) {
    if (raw == null || addSec <= 0) return raw;
    String decoded = crDecodeXmlText(raw).trim();
    try {
        long ts = Long.parseLong(decoded);
        return String.valueOf(ts + (long) addSec);
    } catch (Throwable e) {
        crLog("timeBump", "srcMsgCreateTime parse err=" + e + " raw=" + decoded);
        return raw;
    }
}

/** 每个 dataitem 的 sourcetime / srcMsgCreateTime 随机 +1~5 秒；返回 [xml, changed] */
Object[] crRandomBumpDataitemTimes(String xml) {
    if (xml == null || xml.isEmpty()) return new Object[] { xml, Boolean.FALSE };

    java.util.regex.Pattern itemPat = java.util.regex.Pattern.compile(
        "<dataitem\\b[^>]*>.*?</dataitem>", java.util.regex.Pattern.DOTALL | java.util.regex.Pattern.CASE_INSENSITIVE
    );
    java.util.regex.Matcher itemM = itemPat.matcher(xml);
    List patches = new ArrayList();
    int itemIdx = 0;

    while (itemM.find()) {
        String block = itemM.group(0);
        int blockStart = itemM.start();
        int addSec = crRandomBumpSeconds();

        java.util.regex.Matcher stM = java.util.regex.Pattern.compile(
            "<sourcetime>(.*?)</sourcetime>", java.util.regex.Pattern.DOTALL | java.util.regex.Pattern.CASE_INSENSITIVE
        ).matcher(block);
        if (stM.find()) {
            String raw = stM.group(1);
            String bumped = crBumpSourceTimeRaw(raw, addSec);
            if (!bumped.equals(raw)) {
                Map p = new HashMap();
                p.put("innerStart", Integer.valueOf(blockStart + stM.start(1)));
                p.put("innerEnd", Integer.valueOf(blockStart + stM.end(1)));
                p.put("newText", bumped);
                patches.add(p);
                crLog("timeBump", "itemIdx=" + itemIdx + " sourcetime +" + addSec + "s");
            }
        }

        java.util.regex.Matcher ctM = java.util.regex.Pattern.compile(
            "<srcMsgCreateTime>(.*?)</srcMsgCreateTime>", java.util.regex.Pattern.DOTALL | java.util.regex.Pattern.CASE_INSENSITIVE
        ).matcher(block);
        if (ctM.find()) {
            String raw = ctM.group(1);
            String bumped = crBumpCreateTimeRaw(raw, addSec);
            if (!bumped.equals(raw)) {
                Map p = new HashMap();
                p.put("innerStart", Integer.valueOf(blockStart + ctM.start(1)));
                p.put("innerEnd", Integer.valueOf(blockStart + ctM.end(1)));
                p.put("newText", bumped);
                patches.add(p);
                crLog("timeBump", "itemIdx=" + itemIdx + " srcMsgCreateTime +" + addSec + "s");
            }
        }
        itemIdx++;
    }

    if (patches.isEmpty()) {
        crLog("timeBump", "no patches itemCount=" + itemIdx);
        return new Object[] { xml, Boolean.FALSE };
    }
    return new Object[] { crApplySpanPatches(xml, patches), Boolean.TRUE };
}

/** 替换所有 <tag>...</tag> 正文 */
String crReplaceAllTagContent(String xml, String tag, String newInner) {
    if (xml == null || tag == null || newInner == null) return xml;
    java.util.regex.Pattern pat = java.util.regex.Pattern.compile(
        "<" + tag + ">(.*?)</" + tag + ">", java.util.regex.Pattern.DOTALL | java.util.regex.Pattern.CASE_INSENSITIVE
    );
    java.util.regex.Matcher m = pat.matcher(xml);
    List patches = new ArrayList();
    while (m.find()) {
        Map p = new HashMap();
        p.put("innerStart", Integer.valueOf(m.start(1)));
        p.put("innerEnd", Integer.valueOf(m.end(1)));
        p.put("newText", newInner);
        patches.add(p);
    }
    if (patches.isEmpty()) return xml;
    return crApplySpanPatches(xml, patches);
}

/** 全部 dataitem 替换 sourcename / sourceheadurl 为当前登录账号；返回 [xml, changed] */
Object[] crReplaceAllSourceIdentity(String xml) {
    if (xml == null) return new Object[] { xml, Boolean.FALSE };
    String nick = gcaLoginNick != null ? gcaLoginNick.trim() : "";
    String avatar = gcaLoginAvatar != null ? gcaLoginAvatar.trim() : "";
    if (nick.isEmpty() && avatar.isEmpty()) {
        crLog("identity", "skip profile empty wxid=" + gcaLoginWxid);
        return new Object[] { xml, Boolean.FALSE };
    }

    String result = xml;
    boolean changed = false;
    if (!nick.isEmpty()) {
        String encoded = crEncodeXmlText(nick);
        java.util.regex.Pattern snPat = java.util.regex.Pattern.compile(
            "<sourcename>(.*?)</sourcename>", java.util.regex.Pattern.DOTALL | java.util.regex.Pattern.CASE_INSENSITIVE
        );
        java.util.regex.Matcher snM = snPat.matcher(result);
        while (snM.find()) {
            String oldVal = crDecodeXmlText(snM.group(1));
            if (!encoded.equals(snM.group(1)) && !nick.equals(oldVal)) {
                crLog("identity", "item sourcename=" + oldVal + " -> " + nick);
            }
        }
        String next = crReplaceAllTagContent(result, "sourcename", encoded);
        if (!next.equals(result)) {
            changed = true;
            result = next;
        }
    }
    if (!avatar.isEmpty()) {
        String encoded = crEncodeXmlText(avatar);
        String next = crReplaceAllTagContent(result, "sourceheadurl", encoded);
        if (!next.equals(result)) {
            changed = true;
            crLog("identity", "sourceheadurl avatarLen=" + avatar.length());
            result = next;
        }
    }
    return new Object[] { result, Boolean.valueOf(changed) };
}

/** 全部 dataitem 替换 hashusername 为 CR_HASH_USERNAME；返回 [xml, changed] */
Object[] crReplaceAllHashUsername(String xml) {
    if (xml == null) return new Object[] { xml, Boolean.FALSE };
    String hash = CR_HASH_USERNAME != null ? CR_HASH_USERNAME.trim() : "";
    if (hash.isEmpty()) {
        crLog("hashusername", "skip CR_HASH_USERNAME empty");
        return new Object[] { xml, Boolean.FALSE };
    }
    String next = crReplaceAllTagContent(xml, "hashusername", hash);
    if (next.equals(xml)) {
        crLog("hashusername", "no tag found");
        return new Object[] { xml, Boolean.FALSE };
    }
    crLog("hashusername", "patched -> " + hash);
    return new Object[] { next, Boolean.TRUE };
}

/** 聊天记录转链后的固定脱敏标题 */
String CR_MASKED_CHAT_RECORD_TITLE = "自动转发记录[已脱敏]";

/**
 * 将「xxx的聊天记录」规范为固定脱敏标题；已是目标文案则不变。
 * nick 参数保留兼容，不再参与拼接。
 */
String crNormalizeChatRecordTitle(String titleDecoded, String nick) {
    if (titleDecoded == null) return "";
    String t = titleDecoded.trim();
    if (t.isEmpty()) return t;
    if (CR_MASKED_CHAT_RECORD_TITLE.equals(t)) return t;
    if (t.endsWith("的聊天记录")) return CR_MASKED_CHAT_RECORD_TITLE;
    return t;
}

java.util.regex.Matcher crFindAppmsgTitleMatcher(String xml) {
    if (xml == null) return null;
    String lower = xml.toLowerCase();
    int riPos = lower.indexOf("<recorditem");
    if (riPos < 0) riPos = xml.length();
    String head = xml.substring(0, riPos);
    java.util.regex.Matcher m = java.util.regex.Pattern.compile(
        "<title\\b[^>]*>(.*?)</title>", java.util.regex.Pattern.DOTALL | java.util.regex.Pattern.CASE_INSENSITIVE
    ).matcher(head);
    return m.find() ? m : null;
}

Object[] crPatchTitleMatcher(String xml, java.util.regex.Matcher m, String nick, String logTag) {
    if (xml == null || m == null) {
        return new Object[] { xml, Boolean.FALSE };
    }
    String raw = crUnwrapCdataBody(m.group(1));
    String decoded = crDecodeXmlText(raw);
    String newDecoded = crNormalizeChatRecordTitle(decoded, nick);
    if (newDecoded.equals(decoded)) {
        crLog(logTag, "no change title=" + decoded);
        return new Object[] { xml, Boolean.FALSE };
    }
    String newRaw = crEncodeXmlText(newDecoded);
    String result = xml.substring(0, m.start(1)) + newRaw + xml.substring(m.end(1));
    crLog(logTag, "title " + decoded + " -> " + newDecoded);
    return new Object[] { result, Boolean.TRUE };
}

/** 替换最外层 appmsg 的 title；返回 [xml, changed] */
Object[] crReplaceOuterAppmsgTitle(String xml) {
    if (xml == null) return new Object[] { xml, Boolean.FALSE };
    java.util.regex.Matcher m = crFindAppmsgTitleMatcher(xml);
    if (m == null) {
        crLog("outerTitle", "appmsg title not found");
        return new Object[] { xml, Boolean.FALSE };
    }
    return crPatchTitleMatcher(xml, m, null, "outerTitle");
}

/** 替换 recordinfo 内 title；返回 [xml, changed] */
Object[] crReplaceRecordinfoTitle(String xml) {
    if (xml == null) return new Object[] { xml, Boolean.FALSE };
    java.util.regex.Matcher m = java.util.regex.Pattern.compile(
        "<title\\b[^>]*>(.*?)</title>", java.util.regex.Pattern.DOTALL | java.util.regex.Pattern.CASE_INSENSITIVE
    ).matcher(xml);
    if (!m.find()) {
        crLog("innerTitle", "recordinfo title not found");
        return new Object[] { xml, Boolean.FALSE };
    }
    return crPatchTitleMatcher(xml, m, null, "innerTitle");
}

/** 定位发言人分隔冒号（半角/全角） */
int crFindSpeakerColon(String line) {
    if (line == null) return -1;
    int half = line.indexOf(':');
    int full = line.indexOf('\uFF1A');
    if (half < 0) return full;
    if (full < 0) return half;
    return half < full ? half : full;
}

/** 去掉标签正文里的 CDATA 包裹 */
String crUnwrapCdataBody(String raw) {
    if (raw == null) return "";
    String s = raw.trim();
    java.util.regex.Matcher m = java.util.regex.Pattern.compile(
        "<!\\[CDATA\\[(.*?)\\]\\]>", java.util.regex.Pattern.DOTALL
    ).matcher(s);
    if (m.find()) return m.group(1);
    return s;
}

/** 将摘要文本每行冒号前的发言人替换为当前昵称 */
String crReplaceDesLineSpeakers(String text, String nick) {
    if (text == null || text.isEmpty() || nick == null || nick.isEmpty()) return text;
    String normalized = text.replace("\r\n", "\n").replace('\r', '\n');
    if (normalized.indexOf('\n') < 0) {
        normalized = normalized.replace("&#x0A;", "\n").replace("&#x0a;", "\n").replace("&#10;", "\n");
    }
    String[] lines = normalized.split("\n", -1);
    StringBuilder sb = new StringBuilder();
    boolean any = false;
    for (int i = 0; i < lines.length; i++) {
        if (i > 0) sb.append('\n');
        String line = lines[i];
        int colon = crFindSpeakerColon(line);
        if (colon > 0) {
            String oldPrefix = line.substring(0, colon).trim();
            line = nick + line.substring(colon);
            if (!nick.equals(oldPrefix)) {
                any = true;
                crLog("outerDes", "linePrefix=" + oldPrefix + " -> " + nick);
            }
        }
        sb.append(line);
    }
    if (!any && lines.length > 0) {
        crLog("outerDes", "noColonMatched lineCount=" + lines.length + " sample=" + (lines[0].length() > 60 ? lines[0].substring(0, 60) : lines[0]));
    }
    return sb.toString();
}

/** 在 appmsg 头部（recorditem 之前）定位 <des> 标签 */
java.util.regex.Matcher crFindAppmsgDesMatcher(String xml) {
    if (xml == null) return null;
    String lower = xml.toLowerCase();
    int riPos = lower.indexOf("<recorditem");
    if (riPos < 0) riPos = xml.length();
    String head = xml.substring(0, riPos);
    java.util.regex.Matcher m = java.util.regex.Pattern.compile(
        "<des\\b[^>]*>(.*?)</des>", java.util.regex.Pattern.DOTALL | java.util.regex.Pattern.CASE_INSENSITIVE
    ).matcher(head);
    if (m.find()) return m;
    m = java.util.regex.Pattern.compile(
        "<desc\\b[^>]*>(.*?)</desc>", java.util.regex.Pattern.DOTALL | java.util.regex.Pattern.CASE_INSENSITIVE
    ).matcher(head);
    return m.find() ? m : null;
}

/** 多行摘要（des/desc）：逐行对冒号后正文整段转链，保留发言人前缀 */
String crConvertMultilineDesLinks(String text) {
    if (text == null || text.isEmpty()) return text;
    if (!containsConvertDomain(text)) return text;

    String normalized = text.replace("\r\n", "\n").replace('\r', '\n');
    String[] lines = normalized.split("\n", -1);
    StringBuilder sb = new StringBuilder();
    boolean any = false;

    for (int i = 0; i < lines.length; i++) {
        if (i > 0) sb.append('\n');
        String line = lines[i];
        int colon = crFindSpeakerColon(line);
        String prefix = "";
        String body = line;
        if (colon > 0) {
            prefix = line.substring(0, colon + 1);
            body = line.substring(colon + 1);
            if (body.startsWith(" ")) {
                prefix += " ";
                body = body.substring(1);
            }
        }
        String newBody = body;
        if (containsConvertDomain(body)) {
            String converted = fwdTryConvertPlainText(body);
            if (converted != null && !converted.equals(body)) {
                newBody = converted;
                any = true;
                crLog("desLink", "lineIdx=" + i + " converted=true bodyLen=" + body.length());
            } else {
                crLog("desLink", "lineIdx=" + i + " converted=false reason=" + _lcTryLastReason);
            }
        }
        sb.append(prefix).append(fwdMaskOfficialAccountTag(newBody));
    }
    String merged = sb.toString();
    String maskedWhole = fwdMaskOfficialAccountTag(merged);
    if (any) return maskedWhole;
    if (!maskedWhole.equals(text)) return maskedWhole;
    return text;
}

/** 替换 <tag> 正文为转链结果（整段或逐行 des）；返回 [xml, changed] */
Object[] crConvertTagLinks(String xml, String tag, int searchEnd) {
    if (xml == null) return new Object[] { xml, Boolean.FALSE };
    if (searchEnd < 0) searchEnd = xml.length();
    String head = xml.substring(0, searchEnd > xml.length() ? xml.length() : searchEnd);

    java.util.regex.Matcher m = java.util.regex.Pattern.compile(
        "<" + tag + "\\b[^>]*>(.*?)</" + tag + ">", java.util.regex.Pattern.DOTALL | java.util.regex.Pattern.CASE_INSENSITIVE
    ).matcher(head);
    if (!m.find()) {
        crLog("tagLink", tag + " not found searchEnd=" + searchEnd);
        return new Object[] { xml, Boolean.FALSE };
    }

    String raw = crUnwrapCdataBody(m.group(1));
    String decoded = crDecodeXmlText(raw);
    if (!containsConvertDomain(decoded)) {
        crLog("tagLink", tag + " hasDomain=false skip");
        return new Object[] { xml, Boolean.FALSE };
    }

    String converted = "des".equalsIgnoreCase(tag) || "desc".equalsIgnoreCase(tag)
        ? crConvertMultilineDesLinks(decoded)
        : fwdTryConvertPlainText(decoded);
    if (converted == null || converted.equals(decoded)) {
        crLog("tagLink", tag + " converted=false keepOriginal reason=" + _lcTryLastReason);
        return new Object[] { xml, Boolean.FALSE };
    }

    String newRaw = crEncodeXmlText(converted);
    String result = xml.substring(0, m.start(1)) + newRaw + xml.substring(m.end(1));
    crLog("tagLink", tag + " converted=true inLen=" + decoded.length() + " outLen=" + converted.length());
    return new Object[] { result, Boolean.TRUE };
}

/** 外层 appmsg <des> 转链；返回 [xml, changed] */
Object[] crConvertOuterAppmsgDesLinks(String xml) {
    if (xml == null) return new Object[] { xml, Boolean.FALSE };
    String lower = xml.toLowerCase();
    int riPos = lower.indexOf("<recorditem");
    if (riPos < 0) riPos = xml.length();
    return crConvertTagLinks(xml, "des", riPos);
}

/** recordinfo 内 <desc>（非 datadesc）转链；返回 [xml, changed] */
Object[] crConvertRecordinfoDescLinks(String xml) {
    if (xml == null) return new Object[] { xml, Boolean.FALSE };
    String lower = xml.toLowerCase();
    int dlPos = lower.indexOf("<datalist");
    if (dlPos < 0) dlPos = xml.length();
    return crConvertTagLinks(xml, "desc", dlPos);
}

/** 替换最外层 appmsg 的 <des>：发言人 + 公众号标签脱敏；返回 [xml, changed] */
Object[] crReplaceOuterAppmsgDes(String xml) {
    if (xml == null) return new Object[] { xml, Boolean.FALSE };
    if (gcaLoginNick == null || gcaLoginNick.trim().isEmpty()) {
        try {
            gcaRefreshLoginProfile();
        } catch (Throwable e) {
            crLog("outerDes", "refreshProfile err=" + e);
        }
    }
    String nick = gcaLoginNick != null ? gcaLoginNick.trim() : "";

    java.util.regex.Matcher m = crFindAppmsgDesMatcher(xml);
    if (m == null) {
        crLog("outerDes", "appmsg des not found xmlLen=" + xml.length());
        return new Object[] { xml, Boolean.FALSE };
    }

    String desRaw = crUnwrapCdataBody(m.group(1));
    String decoded = crDecodeXmlText(desRaw);
    crLog("outerDes", "desRawLen=" + desRaw.length() + " decodedLen=" + decoded.length() + " nick=" + nick);
    String newDecoded = decoded;
    if (!nick.isEmpty()) {
        newDecoded = crReplaceDesLineSpeakers(newDecoded, nick);
    } else {
        crLog("outerDes", "nick empty skip speaker wxid=" + gcaLoginWxid);
    }
    newDecoded = fwdMaskOfficialAccountTag(newDecoded);
    if (newDecoded.equals(decoded)) {
        crLog("outerDes", "no line change decodedSample=" + (decoded.length() > 80 ? decoded.substring(0, 80) : decoded));
        return new Object[] { xml, Boolean.FALSE };
    }

    String newRaw = crEncodeXmlText(newDecoded);
    String result = xml.substring(0, m.start(1)) + newRaw + xml.substring(m.end(1));
    crLog("outerDes", "patched nick=" + nick + " newRawLen=" + newRaw.length());
    return new Object[] { result, Boolean.TRUE };
}

/** 替换 recordinfo 内 <desc>：发言人 + 公众号标签脱敏；返回 [xml, changed] */
Object[] crReplaceRecordinfoDesc(String xml) {
    if (xml == null) return new Object[] { xml, Boolean.FALSE };
    String nick = gcaLoginNick != null ? gcaLoginNick.trim() : "";

    String lower = xml.toLowerCase();
    int dlPos = lower.indexOf("<datalist");
    if (dlPos < 0) dlPos = xml.length();
    String head = xml.substring(0, dlPos);

    java.util.regex.Matcher m = java.util.regex.Pattern.compile(
        "<desc\\b[^>]*>(.*?)</desc>", java.util.regex.Pattern.DOTALL | java.util.regex.Pattern.CASE_INSENSITIVE
    ).matcher(head);
    if (!m.find()) {
        crLog("innerDesc", "recordinfo desc not found");
        return new Object[] { xml, Boolean.FALSE };
    }

    String descRaw = crUnwrapCdataBody(m.group(1));
    String decoded = crDecodeXmlText(descRaw);
    String newDecoded = decoded;
    if (!nick.isEmpty()) {
        newDecoded = crReplaceDesLineSpeakers(newDecoded, nick);
    }
    newDecoded = fwdMaskOfficialAccountTag(newDecoded);
    if (newDecoded.equals(decoded)) {
        crLog("innerDesc", "no line change");
        return new Object[] { xml, Boolean.FALSE };
    }

    String newRaw = crEncodeXmlText(newDecoded);
    String result = xml.substring(0, m.start(1)) + newRaw + xml.substring(m.end(1));
    crLog("innerDesc", "patched nick=" + nick);
    return new Object[] { result, Boolean.TRUE };
}

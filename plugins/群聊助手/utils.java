// ==================== Utility ====================

// 日志开关缓存（减少频繁读取配置）
boolean _gcaLogEnabledCache = true;
boolean _gcaLogCacheInit = false;

boolean _isGcaLogEnabled() {
    if (!_gcaLogCacheInit) {
        _gcaLogEnabledCache = getBoolean(k("gca_log_enabled"), true);
        _gcaLogCacheInit = true;
    }
    return _gcaLogEnabledCache;
}

void gcaLog(String msg) {
    if (!_isGcaLogEnabled()) return;
    if (msg == null) msg = "";
    if (msg.indexOf(" t=") < 0) {
        msg = msg + " t=" + System.currentTimeMillis();
    }
    if (msg.indexOf(" line=") < 0) {
        msg = msg + " line=utils/gcaLog";
    }
    log(msg);
}

/**
 * 统一日志：含模块、动作、时间戳、代码行。
 * line &lt;= 0 时用 module/action 作为行位置标签。
 */
void gcaLog(String module, String action, int line, String detail) {
    if (!_isGcaLogEnabled()) return;
    StringBuilder sb = new StringBuilder();
    sb.append("[群聊助手]");
    if (module != null && !module.isEmpty()) {
        sb.append("[").append(module).append("]");
    }
    if (action != null && !action.isEmpty()) {
        sb.append("[").append(action).append("]");
    }
    sb.append(" t=").append(System.currentTimeMillis());
    if (line > 0) {
        sb.append(" line=").append(line);
    } else {
        sb.append(" line=");
        if (module != null && !module.isEmpty()) sb.append(module);
        sb.append("/");
        if (action != null && !action.isEmpty()) sb.append(action);
        else sb.append("?");
    }
    if (detail != null && !detail.isEmpty()) {
        sb.append(" ").append(detail);
    }
    log(sb.toString());
}

/** 兼容三参调用：line 用 module/action 标签 */
void gcaLog(String module, String action, String detail) {
    gcaLog(module, action, 0, detail);
}

/** 刷新日志开关缓存（配置变更后调用） */
void gcaRefreshLogCache() {
    _gcaLogCacheInit = false;
}

String joinSet(Set set, String delimiter) {
    StringBuilder sb = new StringBuilder();
    for (Object item : set) {
        if (sb.length() > 0) sb.append(delimiter);
        sb.append(item);
    }
    return sb.toString();
}

String cleanName(String name) {
    if (name == null) return null;
    name = name.replace("\n", "").replace("\r", "").replace("\t", " ").trim();
    return name.isEmpty() ? null : name;
}

String safeGroupName(String groupId) {
    try {
        String name = cleanName(getFriendName(groupId));
        if (name != null) return name;
    } catch (Throwable e) {}
    return groupId;
}

String modeLabel(String mode) {
    return "OR".equals(mode) ? "或(任一匹配)" : "且(全部匹配)";
}

String groupListText(Set groups) {
    if (groups.isEmpty()) return "所有群";
    StringBuilder sb = new StringBuilder();
    for (Object gObj : groups) {
        String g = (String) gObj;
        if (sb.length() > 0) sb.append(", ");
        sb.append(safeGroupName(g));
    }
    return sb.toString();
}

boolean containsUrl(String text) {
    return text.contains("http://") || text.contains("https://")
        || text.contains("HTTP://") || text.contains("HTTPS://")
        || text.contains("mp://");
}

/** 是否含可转链内容：jd/tb 短链、美团 dpurl.cn、mp:// 小程序口令链、新版淘宝口令 */
boolean containsConvertDomain(String text) {
    if (text == null || text.isEmpty()) return false;
    String lower = text.toLowerCase();
    if (lower.contains("mp://")) return true;
    if (lower.contains("jd.com") || lower.contains("3.cn")
        || lower.contains("tb3.cn") || lower.contains("dpurl.cn")) return true;
    return containsTaobaoKouling(text);
}

/**
 * 新版淘宝口令，整段可交给折淘客 tkl 转链。
 * 1/bSh666LMsxx)/// CZ123
 * 0/Dqqe66LohBY)/// MF3135
 * 1/1OoJ66LpbDj/:// CZ123
 * 1/tVFO66Lpa6r/:// CZ123
 */
java.util.regex.Pattern _tbKoulingPattern;

boolean containsTaobaoKouling(String text) {
    if (text == null || text.length() < 16) return false;
    if (text.indexOf(")///") < 0 && text.indexOf("/://") < 0) return false;
    if (_tbKoulingPattern == null) {
        _tbKoulingPattern = java.util.regex.Pattern.compile(
            "(?:^|[^A-Za-z0-9])[0-9]/[A-Za-z0-9]{8,16}(?:\\)/{3}|/://)[ \\t]*[A-Za-z]{2}[0-9]{2,8}(?![A-Za-z0-9])"
        );
    }
    return _tbKoulingPattern.matcher(text).find();
}

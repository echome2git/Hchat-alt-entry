// ==================== Auto-Reply Data Helpers ====================

Set getTaskIds() {
    Set ids = getStringSet(k("task_ids"), null);
    return ids != null ? new HashSet(ids) : new HashSet();
}

void saveTaskIds(Set ids) {
    putStringSet(k("task_ids"), ids);
}

int getNextTaskId() {
    return getInt(k("task_next_id"), 1);
}

void saveNextTaskId(int nextId) {
    putInt(k("task_next_id"), nextId);
}

Set getTaskKeywords(String taskId) {
    Set kws = getStringSet(k("task_" + taskId + "_keywords"), null);
    return kws != null ? new HashSet(kws) : new HashSet();
}

void saveTaskKeywords(String taskId, Set keywords) {
    putStringSet(k("task_" + taskId + "_keywords"), keywords);
}

String getTaskReply(String taskId) {
    return getString(k("task_" + taskId + "_reply"), "1");
}

void saveTaskReply(String taskId, String reply) {
    putString(k("task_" + taskId + "_reply"), reply);
}

String getTaskMatchMode(String taskId) {
    return getString(k("task_" + taskId + "_mode"), "AND");
}

void saveTaskMatchMode(String taskId, String mode) {
    putString(k("task_" + taskId + "_mode"), mode);
}

boolean isTaskEnabled(String taskId) {
    return getBoolean(k("task_" + taskId + "_enabled"), false);
}

void saveTaskEnabled(String taskId, boolean enabled) {
    putBoolean(k("task_" + taskId + "_enabled"), enabled);
}

Set getTaskWhitelist(String taskId) {
    Set groups = getStringSet(k("task_" + taskId + "_whitelist"), null);
    Set out = new HashSet();
    if (groups == null) return out;
    for (Object o : groups) {
        if (o == null) continue;
        String s = String.valueOf(o).trim();
        if (!s.isEmpty()) out.add(s);
    }
    return out;
}

void saveTaskWhitelist(String taskId, Set groups) {
    putStringSet(k("task_" + taskId + "_whitelist"), groups);
}

Set getTaskUserWhitelist(String taskId) {
    Set users = getStringSet(k("task_" + taskId + "_user_wl"), null);
    Set out = new HashSet();
    if (users == null) return out;
    for (Object o : users) {
        if (o == null) continue;
        String s = String.valueOf(o).trim();
        if (!s.isEmpty()) out.add(s);
    }
    return out;
}

void saveTaskUserWhitelist(String taskId, Set users) {
    putStringSet(k("task_" + taskId + "_user_wl"), users);
}

String getTaskNotifyPerson(String taskId) {
    return getString(k("task_" + taskId + "_notify_person"), "");
}

void saveTaskNotifyPerson(String taskId, String wxid) {
    putString(k("task_" + taskId + "_notify_person"), wxid);
}

// ==================== Group Management Data Helpers ====================

boolean isWelcomeEnabled(String groupId) {
    return getBoolean(k("gm_" + groupId + "_welcome_enabled"), false);
}

void saveWelcomeEnabled(String groupId, boolean enabled) {
    putBoolean(k("gm_" + groupId + "_welcome_enabled"), enabled);
}

String getWelcomeMsg(String groupId) {
    return getString(k("gm_" + groupId + "_welcome_msg"), "欢迎加入群聊!");
}

void saveWelcomeMsg(String groupId, String msg) {
    putString(k("gm_" + groupId + "_welcome_msg"), msg);
}

boolean isLeaveNotifyEnabled(String groupId) {
    return getBoolean(k("gm_" + groupId + "_leave_notify_enabled"), false);
}

void saveLeaveNotifyEnabled(String groupId, boolean enabled) {
    putBoolean(k("gm_" + groupId + "_leave_notify_enabled"), enabled);
}

String getLeaveMsg(String groupId) {
    return getString(k("gm_" + groupId + "_leave_msg"), "【退群通知】{name} 退出了群聊");
}

void saveLeaveMsg(String groupId, String msg) {
    putString(k("gm_" + groupId + "_leave_msg"), msg);
}

boolean isLinkMonitorEnabled(String groupId) {
    return getBoolean(k("gm_" + groupId + "_link_monitor"), false);
}

void saveLinkMonitorEnabled(String groupId, boolean enabled) {
    putBoolean(k("gm_" + groupId + "_link_monitor"), enabled);
}

Set getLinkMonitorWhitelist(String groupId) {
    Set wl = getStringSet(k("gm_" + groupId + "_link_wl"), null);
    return wl != null ? new HashSet(wl) : new HashSet();
}

void saveLinkMonitorWhitelist(String groupId, Set wl) {
    putStringSet(k("gm_" + groupId + "_link_wl"), wl);
}

// ==================== Quote Emoji / Screenshot Switches ====================
// 语录：需 isQuoteSsGlobalEnabled 总开关；群开关仅控制他人是否触发
// 表情：自己发送（isSend）始终生效；群开关控制他人

boolean isQuoteEmojiEnabled(String groupId) {
    return getBoolean(k("gm_" + groupId + "_quote_emoji_enabled"), false);
}

void saveQuoteEmojiEnabled(String groupId, boolean enabled) {
    putBoolean(k("gm_" + groupId + "_quote_emoji_enabled"), enabled);
}

boolean isQuoteSsEnabled(String groupId) {
    return getBoolean(k("gm_" + groupId + "_quote_ss_enabled"), false);
}

void saveQuoteSsEnabled(String groupId, boolean enabled) {
    putBoolean(k("gm_" + groupId + "_quote_ss_enabled"), enabled);
}

/** 艾特所有人：本群消息以 @所有人 开头时 @全体，并带上后面的文字。默认关闭。 */
boolean isAtAllEnabled(String groupId) {
    return getBoolean(k("gm_" + groupId + "_at_all_enabled"), false);
}

void saveAtAllEnabled(String groupId, boolean enabled) {
    putBoolean(k("gm_" + groupId + "_at_all_enabled"), enabled);
}

// ==================== Mute Mode Data Helpers ====================

boolean isMuteEnabled(String groupId) {
    return getBoolean(k("gm_" + groupId + "_mute_enabled"), false);
}

void saveMuteEnabled(String groupId, boolean enabled) {
    putBoolean(k("gm_" + groupId + "_mute_enabled"), enabled);
}

Set getMuteWhitelist(String groupId) {
    Set wl = getStringSet(k("gm_" + groupId + "_mute_wl"), null);
    return wl != null ? new HashSet(wl) : new HashSet();
}

void saveMuteWhitelist(String groupId, Set wl) {
    putStringSet(k("gm_" + groupId + "_mute_wl"), wl);
}

int getMuteMaxWarns(String groupId) {
    return getInt(k("gm_" + groupId + "_mute_max_warns"), 3);
}

void saveMuteMaxWarns(String groupId, int max) {
    putInt(k("gm_" + groupId + "_mute_max_warns"), max);
}

/** 禁言警告次数持久化（插件重载后不丢失） */
String muteWarnKey(String groupId, String wxid) {
    return k("gm_mute_warn_" + groupId + "_" + wxid);
}

int getMuteWarnCount(String groupId, String wxid) {
    return getInt(muteWarnKey(groupId, wxid), 0);
}

int addMuteWarn(String groupId, String wxid) {
    int count = getMuteWarnCount(groupId, wxid) + 1;
    putInt(muteWarnKey(groupId, wxid), count);
    return count;
}

void resetMuteWarn(String groupId, String wxid) {
    putInt(muteWarnKey(groupId, wxid), 0);
}

// ==================== Group Management Registry ====================

Set getGroupMgmtIds() {
    Set ids = getStringSet(k("gm_group_ids"), null);
    return ids != null ? new HashSet(ids) : new HashSet();
}

void saveGroupMgmtIds(Set ids) {
    putStringSet(k("gm_group_ids"), ids);
}

void addGroupMgmtId(String groupId) {
    Set ids = getGroupMgmtIds();
    ids.add(groupId);
    saveGroupMgmtIds(ids);
}

void removeGroupMgmtId(String groupId) {
    Set ids = getGroupMgmtIds();
    ids.remove(groupId);
    saveGroupMgmtIds(ids);
    putBoolean(k("gm_" + groupId + "_welcome_enabled"), false);
    putString(k("gm_" + groupId + "_welcome_msg"), "");
    putBoolean(k("gm_" + groupId + "_leave_notify_enabled"), false);
    putString(k("gm_" + groupId + "_leave_msg"), "");
    putBoolean(k("gm_" + groupId + "_link_monitor"), false);
    putStringSet(k("gm_" + groupId + "_link_wl"), new HashSet());
    putBoolean(k("gm_" + groupId + "_mute_enabled"), false);
    putStringSet(k("gm_" + groupId + "_mute_wl"), new HashSet());
    putInt(k("gm_" + groupId + "_mute_max_warns"), 3);
    putBoolean(k("gm_" + groupId + "_quote_emoji_enabled"), false);
    putBoolean(k("gm_" + groupId + "_quote_ss_enabled"), false);
    putBoolean(k("gm_" + groupId + "_at_all_enabled"), false);
}

// ==================== Forward Rule Data Helpers ====================

Set getFwdRuleIds() {
    Set ids = getStringSet(k("fwd_rule_ids"), null);
    return ids != null ? new HashSet(ids) : new HashSet();
}

void saveFwdRuleIds(Set ids) {
    putStringSet(k("fwd_rule_ids"), ids);
}

int getNextFwdRuleId() {
    return getInt(k("fwd_next_id"), 1);
}

void saveNextFwdRuleId(int nextId) {
    putInt(k("fwd_next_id"), nextId);
}

boolean isFwdRuleEnabled(String ruleId) {
    return getBoolean(k("fwd_" + ruleId + "_enabled"), false);
}

void saveFwdRuleEnabled(String ruleId, boolean enabled) {
    putBoolean(k("fwd_" + ruleId + "_enabled"), enabled);
}

String getFwdSourceGroup(String ruleId) {
    return getString(k("fwd_" + ruleId + "_source"), "");
}

void saveFwdSourceGroup(String ruleId, String groupId) {
    putString(k("fwd_" + ruleId + "_source"), groupId);
}

Set getFwdUserFilter(String ruleId) {
    Set users = getStringSet(k("fwd_" + ruleId + "_users"), null);
    return fwdExpandUserIds(users);
}

void saveFwdUserFilter(String ruleId, Set users) {
    Set expanded = fwdExpandUserIds(users);
    putStringSet(k("fwd_" + ruleId + "_users"), expanded);
    gcaLog("config", "saveFwdUserFilter", 287, "rid=" + ruleId + " count=" + expanded.size());
}

String getFwdTarget(String ruleId) {
    return getString(k("fwd_" + ruleId + "_target"), "");
}

void saveFwdTarget(String ruleId, String target) {
    putString(k("fwd_" + ruleId + "_target"), target);
}

boolean isFwdConvertLink(String ruleId) {
    return getBoolean(k("fwd_" + ruleId + "_convert_link"), false);
}

void saveFwdConvertLink(String ruleId, boolean enabled) {
    putBoolean(k("fwd_" + ruleId + "_convert_link"), enabled);
}

boolean isFwdDedupEnabled(String ruleId) {
    return getBoolean(k("fwd_" + ruleId + "_dedup"), false);
}

void saveFwdDedupEnabled(String ruleId, boolean enabled) {
    putBoolean(k("fwd_" + ruleId + "_dedup"), enabled);
}

String getFwdMatchKeywords(String ruleId) {
    return getString(k("fwd_" + ruleId + "_match_kw"), "");
}

void saveFwdMatchKeywords(String ruleId, String keywords) {
    putString(k("fwd_" + ruleId + "_match_kw"), keywords);
}

String getFwdBlockKeywords(String ruleId) {
    return getString(k("fwd_" + ruleId + "_block_kw"), "");
}

void saveFwdBlockKeywords(String ruleId, String keywords) {
    putString(k("fwd_" + ruleId + "_block_kw"), keywords);
}

/** all=全部，text=只转发文本，image=只转发图片；缺省 all */
String normalizeFwdTypeMode(String mode) {
    if (mode == null) return "all";
    String m = mode.trim();
    if ("text".equals(m) || "image".equals(m)) return m;
    return "all";
}

String getFwdTypeMode(String ruleId) {
    String mode = getString(k("fwd_" + ruleId + "_type_mode"), "");
    if (mode != null && !mode.trim().isEmpty()) return normalizeFwdTypeMode(mode);
    Set raw = getStringSet(k("fwd_" + ruleId + "_types"), null);
    if (raw != null && !raw.isEmpty()) {
        boolean text = raw.contains("text");
        boolean image = raw.contains("image");
        boolean other = raw.contains("other");
        if (text && !image && !other) return "text";
        if (image && !text && !other) return "image";
    }
    return "all";
}

void saveFwdTypeMode(String ruleId, String mode) {
    putString(k("fwd_" + ruleId + "_type_mode"), normalizeFwdTypeMode(mode));
}

boolean isFwdTypeEnabled(String ruleId, String type) {
    String mode = getFwdTypeMode(ruleId);
    if ("all".equals(mode)) return true;
    return mode.equals(type);
}

String formatFwdTypeLabel(String ruleId) {
    String mode = getFwdTypeMode(ruleId);
    if ("text".equals(mode)) return "只文本";
    if ("image".equals(mode)) return "只图片";
    return "全部";
}

String saveFwdRule(String ruleId, String sourceGroup, Set userFilter, String target, boolean convertLink, boolean dedupEnabled, String matchKeywords, String blockKeywords, String fwdTypeMode) {
    boolean isNew = (ruleId == null || ruleId.isEmpty());
    if (isNew) {
        int nextId = getNextFwdRuleId();
        ruleId = String.valueOf(nextId);
        Set ids = getFwdRuleIds();
        ids.add(ruleId);
        saveFwdRuleIds(ids);
        saveNextFwdRuleId(nextId + 1);
        saveFwdRuleEnabled(ruleId, false);
    }
    saveFwdSourceGroup(ruleId, sourceGroup);
    saveFwdUserFilter(ruleId, userFilter != null ? userFilter : new HashSet());
    saveFwdTarget(ruleId, target);
    saveFwdConvertLink(ruleId, convertLink);
    saveFwdDedupEnabled(ruleId, dedupEnabled);
    saveFwdMatchKeywords(ruleId, matchKeywords != null ? matchKeywords : "");
    saveFwdBlockKeywords(ruleId, blockKeywords != null ? blockKeywords : "");
    String savedMode = normalizeFwdTypeMode(fwdTypeMode);
    saveFwdTypeMode(ruleId, savedMode);
    String action = isNew ? "已添加" : "已更新";
    gcaLog("config", "saveFwdRule", 388, "rid=" + ruleId + " action=" + action
        + " typeMode=" + savedMode + " source=" + sourceGroup + " target=" + target);
    return action + "转发规则#" + ruleId;
}

void deleteFwdRule(String ruleId) {
    Set ids = getFwdRuleIds();
    ids.remove(ruleId);
    saveFwdRuleIds(ids);
    putBoolean(k("fwd_" + ruleId + "_enabled"), false);
    putString(k("fwd_" + ruleId + "_source"), "");
    putStringSet(k("fwd_" + ruleId + "_users"), new HashSet());
    putString(k("fwd_" + ruleId + "_target"), "");
    putBoolean(k("fwd_" + ruleId + "_convert_link"), false);
    putBoolean(k("fwd_" + ruleId + "_dedup"), false);
    putString(k("fwd_" + ruleId + "_match_kw"), "");
    putString(k("fwd_" + ruleId + "_block_kw"), "");
    putString(k("fwd_" + ruleId + "_type_mode"), "");
    putStringSet(k("fwd_" + ruleId + "_types"), new HashSet());
    gcaLog("config", "deleteFwdRule", 407, "rid=" + ruleId);
}

// ==================== 自动拉群（全局） ====================

boolean isAutoJoinEnabled() {
    return getBoolean(k("auto_join_enabled"), false);
}

void saveAutoJoinEnabled(boolean enabled) {
    putBoolean(k("auto_join_enabled"), enabled);
}

Set getAutoJoinIds() {
    Set ids = getStringSet(k("auto_join_ids"), null);
    return ids != null ? new HashSet(ids) : new HashSet();
}

void saveAutoJoinIds(Set ids) {
    putStringSet(k("auto_join_ids"), ids);
}

int getNextAutoJoinId() {
    return getInt(k("auto_join_next_id"), 1);
}

void saveNextAutoJoinId(int nextId) {
    putInt(k("auto_join_next_id"), nextId);
}

String getAutoJoinAlias(String ruleId) {
    String v = getString(k("auto_join_" + ruleId + "_alias"), "");
    return v != null ? v.trim() : "";
}

void saveAutoJoinAlias(String ruleId, String alias) {
    putString(k("auto_join_" + ruleId + "_alias"), alias != null ? alias.trim() : "");
}

String getAutoJoinRoom(String ruleId) {
    String v = getString(k("auto_join_" + ruleId + "_room"), "");
    return v != null ? v.trim() : "";
}

void saveAutoJoinRoom(String ruleId, String roomId) {
    putString(k("auto_join_" + ruleId + "_room"), roomId != null ? roomId.trim() : "");
}

boolean isAutoJoinRuleEnabled(String ruleId) {
    return getBoolean(k("auto_join_" + ruleId + "_enabled"), false);
}

void saveAutoJoinRuleEnabled(String ruleId, boolean enabled) {
    putBoolean(k("auto_join_" + ruleId + "_enabled"), enabled);
}

String normalizeAutoJoinAlias(String alias) {
    if (alias == null) return "";
    return alias.trim();
}

boolean isValidAutoJoinAlias(String alias) {
    if (alias == null) return false;
    String a = alias.trim();
    if (a.isEmpty()) return false;
    if (a.indexOf('/') >= 0) return false;
    if (a.indexOf(' ') >= 0 || a.indexOf('\t') >= 0 || a.indexOf('\n') >= 0 || a.indexOf('\r') >= 0) {
        return false;
    }
    return true;
}

boolean isValidAutoJoinRoom(String roomId) {
    if (roomId == null) return false;
    String r = roomId.trim();
    return !r.isEmpty() && r.endsWith("@chatroom");
}

/** 已启用规则：按 id 排序，返回 alias/room/id 的 Map 列表 */
List listEnabledAutoJoinRules() {
    List out = new ArrayList();
    Set ids = getAutoJoinIds();
    if (ids.isEmpty()) return out;
    List sorted = new ArrayList(ids);
    Collections.sort(sorted);
    for (int i = 0; i < sorted.size(); i++) {
        String id = String.valueOf(sorted.get(i));
        if (!isAutoJoinRuleEnabled(id)) continue;
        String alias = getAutoJoinAlias(id);
        String room = getAutoJoinRoom(id);
        if (!isValidAutoJoinAlias(alias) || !isValidAutoJoinRoom(room)) continue;
        Map item = new HashMap();
        item.put("id", id);
        item.put("alias", alias);
        item.put("room", room);
        out.add(item);
    }
    return out;
}

String findAutoJoinIdByAlias(String alias, String excludeId) {
    if (alias == null) return "";
    String want = alias.trim();
    if (want.isEmpty()) return "";
    Set ids = getAutoJoinIds();
    for (Object o : ids) {
        if (o == null) continue;
        String id = String.valueOf(o);
        if (excludeId != null && excludeId.equals(id)) continue;
        String exist = getAutoJoinAlias(id);
        if (exist.isEmpty()) continue;
        if (exist.equalsIgnoreCase(want)) return id;
    }
    return "";
}

String saveAutoJoinRule(String ruleId, String alias, String roomId) {
    alias = normalizeAutoJoinAlias(alias);
    if (!isValidAutoJoinAlias(alias)) return "别名不能为空，且不能含斜杠或空白";
    if (!isValidAutoJoinRoom(roomId)) return "请输入正确的群聊ID (xxx@chatroom)";
    roomId = roomId.trim();
    String dup = findAutoJoinIdByAlias(alias, ruleId);
    if (dup != null && !dup.isEmpty()) return "别名已存在: " + alias;

    boolean isNew = (ruleId == null || ruleId.isEmpty());
    if (isNew) {
        int nextId = getNextAutoJoinId();
        ruleId = String.valueOf(nextId);
        Set ids = getAutoJoinIds();
        ids.add(ruleId);
        saveAutoJoinIds(ids);
        saveNextAutoJoinId(nextId + 1);
        saveAutoJoinRuleEnabled(ruleId, false);
    }
    saveAutoJoinAlias(ruleId, alias);
    saveAutoJoinRoom(ruleId, roomId);
    return (isNew ? "已添加" : "已更新") + "拉群规则#" + ruleId + " " + alias;
}

void deleteAutoJoinRule(String ruleId) {
    if (ruleId == null || ruleId.isEmpty()) return;
    Set ids = getAutoJoinIds();
    ids.remove(ruleId);
    saveAutoJoinIds(ids);
    putBoolean(k("auto_join_" + ruleId + "_enabled"), false);
    putString(k("auto_join_" + ruleId + "_alias"), "");
    putString(k("auto_join_" + ruleId + "_room"), "");
}

// ==================== 语录截图（全局总开关） ====================
// 关闭后自己与他人均不可用；群聊管理中的「他人语录」开关无效

boolean isQuoteSsGlobalEnabled() {
    return getBoolean(k("quote_ss_global_enabled"), true);
}

void saveQuoteSsGlobalEnabled(boolean enabled) {
    putBoolean(k("quote_ss_global_enabled"), enabled);
}

// ==================== 私聊转链（全局） ====================

boolean isPrivateLinkConvertEnabled() {
    return getBoolean(k("private_link_convert"), false);
}

void savePrivateLinkConvertEnabled(boolean enabled) {
    putBoolean(k("private_link_convert"), enabled);
}

// ==================== 插件日志（全局） ====================

boolean isGcaLogEnabled() {
    return getBoolean(k("gca_log_enabled"), true);
}

void saveGcaLogEnabled(boolean enabled) {
    putBoolean(k("gca_log_enabled"), enabled);
    try {
        gcaRefreshLogCache();
    } catch (Throwable e) {}
}

// ==================== 高级配置（通知群 / 转链 / iqfk） ====================

String getNotifyGroup() {
    String v = getString(k("notify_group"), "");
    if (v == null || v.trim().isEmpty()) return DEF_NOTIFY_GROUP;
    return v.trim();
}

void saveNotifyGroup(String groupId) {
    if (groupId == null) groupId = "";
    putString(k("notify_group"), groupId.trim());
    try { NOTIFY_GROUP = getNotifyGroup(); } catch (Throwable e) {}
}

String getLcAppkey() {
    String v = getString(k("lc_appkey"), "");
    if (v == null || v.trim().isEmpty()) return DEF_LC_APPKEY;
    return v.trim();
}

void saveLcAppkey(String v) {
    putString(k("lc_appkey"), v != null ? v.trim() : "");
    try { LC_APPKEY = getLcAppkey(); } catch (Throwable e) {}
}

String getLcSid() {
    String v = getString(k("lc_sid"), "");
    if (v == null || v.trim().isEmpty()) return DEF_LC_SID;
    return v.trim();
}

void saveLcSid(String v) {
    putString(k("lc_sid"), v != null ? v.trim() : "");
    try { LC_SID = getLcSid(); } catch (Throwable e) {}
}

String getLcPid() {
    String v = getString(k("lc_pid"), "");
    if (v == null || v.trim().isEmpty()) return DEF_LC_PID;
    return v.trim();
}

void saveLcPid(String v) {
    putString(k("lc_pid"), v != null ? v.trim() : "");
    try { LC_PID = getLcPid(); } catch (Throwable e) {}
}

String getLcUnionId() {
    String v = getString(k("lc_union_id"), "");
    if (v == null || v.trim().isEmpty()) return DEF_LC_UNION_ID;
    return v.trim();
}

void saveLcUnionId(String v) {
    putString(k("lc_union_id"), v != null ? v.trim() : "");
    try { LC_UNION_ID = getLcUnionId(); } catch (Throwable e) {}
}

String getIqfkApiKey() {
    String v = getString(k("iqfk_api_key"), "");
    if (v == null || v.trim().isEmpty()) return DEF_IQFK_API_KEY;
    return v.trim();
}

void saveIqfkApiKey(String v) {
    putString(k("iqfk_api_key"), v != null ? v.trim() : "");
    try { API_KEY_IQFK = getIqfkApiKey(); } catch (Throwable e) {}
}

// ==================== Auto-Reply Task Commands ====================

String saveFullTask(String taskId, Set keywords, String reply, String mode, Set whitelist, Set userWhitelist, String notifyPerson) {
    if (keywords == null || keywords.isEmpty()) return "关键词不能为空";
    if (whitelist == null || whitelist.isEmpty()) return "生效群不能为空，请至少填写一个群ID";
    if (reply == null || reply.trim().isEmpty()) reply = "1";
    if (mode == null || mode.isEmpty()) mode = "AND";

    boolean isNew = (taskId == null || taskId.isEmpty());

    if (isNew) {
        int nextId = getNextTaskId();
        taskId = String.valueOf(nextId);
        Set ids = getTaskIds();
        ids.add(taskId);
        saveTaskIds(ids);
        saveNextTaskId(nextId + 1);
        saveTaskEnabled(taskId, false);
    }

    saveTaskKeywords(taskId, keywords);
    saveTaskReply(taskId, reply.trim());
    saveTaskMatchMode(taskId, mode);
    saveTaskWhitelist(taskId, whitelist != null ? whitelist : new HashSet());
    saveTaskUserWhitelist(taskId, userWhitelist != null ? userWhitelist : new HashSet());
    saveTaskNotifyPerson(taskId, notifyPerson != null ? notifyPerson.trim() : "");

    String action = isNew ? "已添加" : "已更新";
    return action + "任务#" + taskId + " [" + modeLabel(mode) + "] " + joinSet(keywords, ",");
}

String cmdAddTask(String arg) {
    String mode = "AND";

    String firstToken = arg;
    String rest = "";
    int sp = arg.indexOf(' ');
    if (sp > 0) {
        firstToken = arg.substring(0, sp);
        rest = arg.substring(sp + 1).trim();
    }

    if ("且".equals(firstToken)) {
        mode = "AND";
        arg = rest;
    } else if ("或".equals(firstToken)) {
        mode = "OR";
        arg = rest;
    }

    if (arg.isEmpty()) return "关键词不能为空";

    String keywordsStr;
    String reply;

    int spaceIdx = arg.indexOf(' ');
    if (spaceIdx > 0) {
        keywordsStr = arg.substring(0, spaceIdx).trim();
        reply = arg.substring(spaceIdx + 1).trim();
        if (reply.isEmpty()) reply = "1";
    } else {
        keywordsStr = arg;
        reply = "1";
    }

    keywordsStr = keywordsStr.replace("\uff0c", ",");
    String[] parts = keywordsStr.split(",");
    Set keywords = new LinkedHashSet();
    for (String p : parts) {
        String kw = p.trim();
        if (!kw.isEmpty()) keywords.add(kw);
    }
    if (keywords.isEmpty()) return "关键词不能为空";

    int nextId = getNextTaskId();
    String id = String.valueOf(nextId);

    Set ids = getTaskIds();
    ids.add(id);
    saveTaskIds(ids);
    saveTaskKeywords(id, keywords);
    saveTaskReply(id, reply);
    saveTaskMatchMode(id, mode);
    saveTaskEnabled(id, false);
    saveNextTaskId(nextId + 1);

    return "已添加任务#" + id + " [" + modeLabel(mode) + "] " + joinSet(keywords, ",") + " -> " + reply;
}

String cmdDeleteTask(String taskId) {
    taskId = taskId.trim();
    Set ids = getTaskIds();
    if (!ids.contains(taskId)) return "任务#" + taskId + " 不存在";

    ids.remove(taskId);
    saveTaskIds(ids);
    putStringSet(k("task_" + taskId + "_keywords"), new HashSet());
    putString(k("task_" + taskId + "_reply"), "");
    putString(k("task_" + taskId + "_mode"), "");
    putStringSet(k("task_" + taskId + "_whitelist"), new HashSet());
    putStringSet(k("task_" + taskId + "_user_wl"), new HashSet());
    putBoolean(k("task_" + taskId + "_enabled"), false);
    putString(k("task_" + taskId + "_notify_person"), "");
    return "已删除任务#" + taskId;
}

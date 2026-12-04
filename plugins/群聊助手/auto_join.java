// ==================== 自动拉群 ====================

String autoJoinBuildWelcome() {
    List rules = listEnabledAutoJoinRules();
    if (rules == null || rules.isEmpty()) {
        return "暂无可加入群聊";
    }
    StringBuilder lines = new StringBuilder();
    int index = 0;
    for (int i = 0; i < rules.size(); i++) {
        Object o = rules.get(i);
        if (!(o instanceof Map)) continue;
        Map item = (Map) o;
        String alias = String.valueOf(item.get("alias"));
        index++;
        lines.append("\n").append(" ").append(alias);
    }
    if (index <= 0) return "暂无可加入群聊";
    return "想进哪个群，直接发送群名即可：\n" + lines.toString();
}

Map autoJoinFindEnabledByAlias(String alias) {
    if (alias == null) return null;
    String want = alias.trim();
    if (want.isEmpty()) return null;
    List rules = listEnabledAutoJoinRules();
    for (int i = 0; i < rules.size(); i++) {
        Object o = rules.get(i);
        if (!(o instanceof Map)) continue;
        Map item = (Map) o;
        String exist = String.valueOf(item.get("alias"));
        if (exist.equalsIgnoreCase(want)) return item;
    }
    return null;
}

boolean autoJoinIsMember(String roomId, String wxid) {
    if (roomId == null || wxid == null || roomId.isEmpty() || wxid.isEmpty()) return false;
    try {
        List members = getGroupMemberList(roomId);
        if (members == null) return false;
        for (int i = 0; i < members.size(); i++) {
            Object m = members.get(i);
            if (m != null && wxid.equals(String.valueOf(m))) return true;
        }
    } catch (Throwable e) {
        gcaLog("auto_join", "isMember", 47, "err=" + e + " room=" + roomId + " wxid=" + wxid);
    }
    return false;
}

int autoJoinMemberCount(String roomId) {
    try {
        return getGroupMemberCount(roomId);
    } catch (Throwable e) {
        gcaLog("auto_join", "memberCount", 56, "err=" + e + " room=" + roomId);
        return 0;
    }
}

void autoJoinSendWelcome(String wxid) {
    if (wxid == null || wxid.trim().isEmpty()) {
        gcaLog("auto_join", "welcome", 63, "skip empty wxid");
        return;
    }
    String talker = wxid.trim();
    String text = autoJoinBuildWelcome();
    try {
        sendText(talker, text);
        gcaLog("auto_join", "welcome", 70, "sent wxid=" + talker + " textLen=" + text.length());
    } catch (Throwable e) {
        gcaLog("auto_join", "welcome", 72, "sendText err=" + e + " wxid=" + talker);
    }
}

void autoJoinAcceptFriend(String wxid, String ticket, int scene) {
    if (wxid == null || wxid.trim().isEmpty()) {
        gcaLog("auto_join", "accept", 79, "skip empty wxid scene=" + scene);
        return;
    }
    String user = wxid.trim();
    String tk = ticket == null ? "" : ticket;
    gcaLog("auto_join", "accept", 84, "verifyUser wxid=" + user + " ticketLen=" + tk.length() + " scene=" + scene);
    try {
        verifyUser(user, tk, scene);
        gcaLog("auto_join", "accept", 87, "verifyUser submitted wxid=" + user + " scene=" + scene);
    } catch (Throwable e) {
        gcaLog("auto_join", "accept", 89, "verifyUser err=" + e + " wxid=" + user + " scene=" + scene);
        return;
    }
    final String fWxid = user;
    try {
        delay(1500L, new Runnable() {
            public void run() {
                try {
                    autoJoinSendWelcome(fWxid);
                } catch (Throwable e) {
                    gcaLog("auto_join", "welcome", 99, "delay err=" + e + " wxid=" + fWxid);
                }
            }
        });
    } catch (Throwable e) {
        gcaLog("auto_join", "welcome", 104, "schedule err=" + e + " wxid=" + user);
    }
}

void autoJoinOnNewFriend(String wxid, String ticket, int scene) {
    try {
        if (!isAutoJoinEnabled()) {
            gcaLog("auto_join", "onNewFriend", 111, "skip disabled wxid=" + wxid + " scene=" + scene);
            return;
        }
        gcaLog("auto_join", "onNewFriend", 114, "hit wxid=" + wxid + " ticketLen="
            + (ticket == null ? 0 : ticket.length()) + " scene=" + scene);
        final String fWxid = wxid;
        final String fTicket = ticket;
        final int fScene = scene;
        delay(100L, new Runnable() {
            public void run() {
                try {
                    autoJoinAcceptFriend(fWxid, fTicket, fScene);
                } catch (Throwable e) {
                    gcaLog("auto_join", "onNewFriend", 125, "delay err=" + e
                        + " wxid=" + fWxid + " scene=" + fScene);
                }
            }
        });
    } catch (Throwable e) {
        gcaLog("auto_join", "onNewFriend", 131, "err=" + e + " wxid=" + wxid + " scene=" + scene);
    }
}

boolean autoJoinPullMember(String roomId, String wxid, String alias) {
    int count = autoJoinMemberCount(roomId);
    boolean useInvite = count >= 40;
    gcaLog("auto_join", "pull", 137, "start wxid=" + wxid + " alias=" + alias
        + " room=" + roomId + " memberCount=" + count + " mode=" + (useInvite ? "invite" : "add"));
    try {
        if (useInvite) {
            inviteChatroomMember(roomId, wxid);
            gcaLog("auto_join", "pull", 142, "invite submitted wxid=" + wxid
                + " alias=" + alias + " room=" + roomId + " memberCount=" + count);
        } else {
            addChatroomMember(roomId, wxid);
            gcaLog("auto_join", "pull", 146, "add submitted wxid=" + wxid
                + " alias=" + alias + " room=" + roomId + " memberCount=" + count);
        }
        return true;
    } catch (Throwable e) {
        gcaLog("auto_join", "pull", 151, "err=" + e + " wxid=" + wxid
            + " alias=" + alias + " room=" + roomId + " mode=" + (useInvite ? "invite" : "add"));
        return false;
    }
}

/**
 * 处理私聊入群口令。命中「加入」相关指令时返回 true，调用方应直接 return。
 */
boolean autoJoinHandlePrivateText(String talker, String content) {
    try {
        if (!isAutoJoinEnabled()) return false;
        if (talker == null || talker.isEmpty()) return false;
        if (talker.endsWith("@chatroom") || talker.endsWith("@im.chatroom")) return false;
        if (content == null) return false;
        String text = content.trim();
        if (text.isEmpty()) return false;
        if (text.endsWith("。") || text.endsWith(".")) {
            text = text.substring(0, text.length() - 1).trim();
        }

        String alias = "";
        boolean joinPrefix = text.startsWith("加入");
        if (joinPrefix) {
            alias = text.substring(2).trim();
        } else if (autoJoinFindEnabledByAlias(text) != null) {
            alias = text;
        } else {
            return false;
        }

        gcaLog("auto_join", "cmd", 181, "talker=" + talker + " alias=" + alias
            + " joinPrefix=" + joinPrefix + " contentLen=" + text.length());

        if (alias.isEmpty()) {
            String hint = autoJoinBuildWelcome();
            sendText(talker, hint);
            gcaLog("auto_join", "cmd", 177, "empty alias, resent welcome talker=" + talker);
            return true;
        }

        Map rule = autoJoinFindEnabledByAlias(alias);
        if (rule == null) {
            String hint = autoJoinBuildWelcome();
            sendText(talker, hint);
            gcaLog("auto_join", "cmd", 185, "unknown alias=" + alias + " talker=" + talker);
            return true;
        }

        String roomId = String.valueOf(rule.get("room"));
        String realAlias = String.valueOf(rule.get("alias"));
        if (autoJoinIsMember(roomId, talker)) {
            sendText(talker, "你已在" + realAlias + "群中");
            gcaLog("auto_join", "cmd", 193, "already member wxid=" + talker
                + " alias=" + realAlias + " room=" + roomId);
            return true;
        }

        int count = autoJoinMemberCount(roomId);
        boolean useInvite = count >= 40;
        boolean ok = autoJoinPullMember(roomId, talker, realAlias);
        if (ok) {
            if (useInvite) {
                sendText(talker, "已发送" + realAlias + "群邀请，请在聊天中确认");
            } else {
                sendText(talker, "已将你拉入" + realAlias + "群");
            }
            gcaLog("auto_join", "cmd", 207, "ok wxid=" + talker + " alias=" + realAlias
                + " room=" + roomId + " mode=" + (useInvite ? "invite" : "add"));
        } else {
            sendText(talker, "加入" + realAlias + "群失败，请稍后重试或联系管理员");
            gcaLog("auto_join", "cmd", 211, "fail wxid=" + talker + " alias=" + realAlias
                + " room=" + roomId);
        }
        return true;
    } catch (Throwable e) {
        gcaLog("auto_join", "cmd", 216, "err=" + e + " talker=" + talker);
        return false;
    }
}

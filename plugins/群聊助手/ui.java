// ==================== UI Helpers ====================

void addLabel(LinearLayout parent, Context ctx, String text) {
    TextView tv = new TextView(ctx);
    tv.setText(text);
    tv.setTextColor(Color.parseColor("#555555"));
    tv.setTextSize(13);
    tv.setPadding(10, 0, 0, 10);
    parent.addView(tv);
}

EditText createInput(Context ctx, String hint, String value, int inputType, LinearLayout.LayoutParams params) {
    EditText et = new EditText(ctx);
    et.setHint(hint);
    if (value != null) et.setText(value);
    et.setInputType(inputType);
    et.setTextSize(14);
    et.setPadding(40, 35, 40, 35);
    et.setTextColor(Color.BLACK);
    et.setHintTextColor(Color.parseColor("#B0B0B0"));
    android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
    bg.setColor(Color.WHITE);
    bg.setCornerRadius(20);
    bg.setStroke(2, Color.parseColor("#E5E5E5"));
    et.setBackgroundDrawable(bg);
    et.setLayoutParams(params);
    return et;
}

LinearLayout createCard(Context ctx) {
    LinearLayout card = new LinearLayout(ctx);
    card.setOrientation(LinearLayout.VERTICAL);
    card.setPadding(40, 40, 40, 40);
    android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
    bg.setColor(Color.WHITE);
    bg.setCornerRadius(25);
    card.setBackgroundDrawable(bg);
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
    lp.setMargins(0, 0, 0, 30);
    card.setLayoutParams(lp);
    return card;
}

Button createButton(Context ctx, String text, String bgColor, String textColor) {
    Button btn = new Button(ctx);
    btn.setText(text);
    btn.setTextColor(Color.parseColor(textColor));
    btn.setTextSize(14);
    android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
    bg.setColor(Color.parseColor(bgColor));
    bg.setCornerRadius(20);
    btn.setBackgroundDrawable(bg);
    return btn;
}

View createDivider(Context ctx) {
    View divider = new View(ctx);
    divider.setBackgroundColor(Color.parseColor("#F0F0F0"));
    divider.setLayoutParams(new LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT, 2));
    return divider;
}

String statusDot(boolean on) {
    return on ? "✅" : "⬜";
}

// ==================== Dialog 1: Main Panel ====================

void showAssistantUI(final Context context, final String currentTalker) {
    new Handler(Looper.getMainLooper()).post(new Runnable() {
        public void run() {
            try {
                ScrollView masterScroll = new ScrollView(context);
                android.graphics.drawable.GradientDrawable rootBg = new android.graphics.drawable.GradientDrawable();
                rootBg.setColor(Color.parseColor("#F2F2F2"));
                rootBg.setCornerRadius(30);
                masterScroll.setBackgroundDrawable(rootBg);

                LinearLayout layout = new LinearLayout(context);
                layout.setOrientation(LinearLayout.VERTICAL);
                layout.setPadding(60, 40, 60, 40);
                masterScroll.addView(layout);

                // ---- Auto-Reply Card ----
                TextView tip1 = new TextView(context);
                tip1.setText("📋 自动回复任务");
                tip1.setTextColor(Color.parseColor("#777777"));
                tip1.setTextSize(13);
                tip1.setPadding(10, 0, 0, 20);
                layout.addView(tip1);

                LinearLayout card1 = createCard(context);
                final LinearLayout taskListContainer = new LinearLayout(context);
                taskListContainer.setOrientation(LinearLayout.VERTICAL);
                card1.addView(taskListContainer);

                // ---- Group Management Card ----
                TextView tip2 = new TextView(context);
                tip2.setText("👥 群聊管理");
                tip2.setTextColor(Color.parseColor("#777777"));
                tip2.setTextSize(13);
                tip2.setPadding(10, 10, 0, 20);

                LinearLayout card2 = createCard(context);
                final LinearLayout groupListContainer = new LinearLayout(context);
                groupListContainer.setOrientation(LinearLayout.VERTICAL);
                card2.addView(groupListContainer);

                // ---- Forward Rules Card ----
                TextView tip3 = new TextView(context);
                tip3.setText("📮 消息转发");
                tip3.setTextColor(Color.parseColor("#777777"));
                tip3.setTextSize(13);
                tip3.setPadding(10, 10, 0, 20);

                LinearLayout card3 = createCard(context);
                final LinearLayout fwdListContainer = new LinearLayout(context);
                fwdListContainer.setOrientation(LinearLayout.VERTICAL);
                card3.addView(fwdListContainer);

                // ---- Auto Join Card ----
                TextView tipAutoJoin = new TextView(context);
                tipAutoJoin.setText("🤝 自动拉群");
                tipAutoJoin.setTextColor(Color.parseColor("#777777"));
                tipAutoJoin.setTextSize(13);
                tipAutoJoin.setPadding(10, 10, 0, 20);

                LinearLayout cardAutoJoin = createCard(context);
                final Switch swAutoJoin = new Switch(context);
                swAutoJoin.setText("加好友自动通过并发送入群说明 ");
                swAutoJoin.setTextColor(Color.parseColor("#555555"));
                swAutoJoin.setTextSize(14);
                swAutoJoin.setPadding(0, 0, 0, 10);
                swAutoJoin.setChecked(isAutoJoinEnabled());
                swAutoJoin.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
                    public void onCheckedChanged(CompoundButton b, boolean checked) {
                        saveAutoJoinEnabled(checked);
                    }
                });
                cardAutoJoin.addView(swAutoJoin);
                final LinearLayout autoJoinListContainer = new LinearLayout(context);
                autoJoinListContainer.setOrientation(LinearLayout.VERTICAL);
                cardAutoJoin.addView(autoJoinListContainer);

                // ---- Refresh logic ----
                final Runnable refreshLists = new Runnable() {
                    public void run() {
                        // Refresh auto-reply list
                        taskListContainer.removeAllViews();
                        Set ids = getTaskIds();
                        if (ids.isEmpty()) {
                            TextView empty = new TextView(context);
                            empty.setText("暂无自动回复任务");
                            empty.setTextColor(Color.parseColor("#CCCCCC"));
                            empty.setTextSize(14);
                            empty.setPadding(0, 20, 0, 20);
                            empty.setGravity(Gravity.CENTER);
                            taskListContainer.addView(empty);
                        } else {
                            List sortedIds = new ArrayList(ids);
                            Collections.sort(sortedIds);
                            for (Object idObj : sortedIds) {
                                final String taskId = (String) idObj;
                                Set kws = getTaskKeywords(taskId);
                                boolean enabled = isTaskEnabled(taskId);
                                Set wl = getTaskWhitelist(taskId);
                                String groupLabel = wl.isEmpty() ? "未配置群" : groupListText(wl);
                                if (groupLabel.length() > 12) groupLabel = groupLabel.substring(0, 11) + "...";
                                Set userWl = getTaskUserWhitelist(taskId);
                                String userLabel = userWl.isEmpty() ? "" : ("[" + userWl.size() + "人]");
                                String kwShort = joinSet(kws, ",");
                                if (kwShort.length() > 15) kwShort = kwShort.substring(0, 14) + "...";

                                LinearLayout row = new LinearLayout(context);
                                row.setOrientation(LinearLayout.HORIZONTAL);
                                row.setGravity(Gravity.CENTER_VERTICAL);
                                row.setPadding(0, 18, 0, 18);

                                final Switch sw = new Switch(context);
                                sw.setChecked(enabled);
                                sw.setTag(taskId);
                                sw.setLayoutParams(new LinearLayout.LayoutParams(
                                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));
                                sw.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
                                    public void onCheckedChanged(CompoundButton b, boolean checked) {
                                        String tid = (String) b.getTag();
                                        saveTaskEnabled(tid, checked);
                                    }
                                });
                                row.addView(sw);

                                TextView info = new TextView(context);
                                info.setText("#" + taskId + "  " + kwShort + "  [" + groupLabel + "]" + userLabel);
                                info.setTextColor(Color.parseColor("#333333"));
                                info.setTextSize(13);
                                info.setPadding(20, 0, 0, 0);
                                info.setLayoutParams(new LinearLayout.LayoutParams(
                                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.0f));
                                info.setSingleLine(true);
                                row.addView(info);

                                TextView arrow = new TextView(context);
                                arrow.setText(">");
                                arrow.setTextColor(Color.parseColor("#CCCCCC"));
                                arrow.setTextSize(16);
                                row.addView(arrow);

                                final Runnable self = this;
                                row.setTag(taskId);
                                row.setOnClickListener(new View.OnClickListener() {
                                    public void onClick(View v) {
                                        String tid = (String) v.getTag();
                                        showTaskEditUI(context, tid, currentTalker, self);
                                    }
                                });
                                taskListContainer.addView(row);
                                taskListContainer.addView(createDivider(context));
                            }
                        }

                        // Refresh group management list
                        groupListContainer.removeAllViews();
                        Set gmIds = getGroupMgmtIds();
                        if (gmIds.isEmpty()) {
                            TextView empty2 = new TextView(context);
                            empty2.setText("暂无群聊管理配置");
                            empty2.setTextColor(Color.parseColor("#CCCCCC"));
                            empty2.setTextSize(14);
                            empty2.setPadding(0, 20, 0, 20);
                            empty2.setGravity(Gravity.CENTER);
                            groupListContainer.addView(empty2);
                        } else {
                            List sortedGm = new ArrayList(gmIds);
                            Collections.sort(sortedGm);
                            for (Object gObj : sortedGm) {
                                final String gid = (String) gObj;
                                String gName = safeGroupName(gid);
                                if (gName.length() > 10) gName = gName.substring(0, 9) + "...";
                                boolean welcome = isWelcomeEnabled(gid);
                                boolean leave = isLeaveNotifyEnabled(gid);
                                boolean link = isLinkMonitorEnabled(gid);
                                boolean mute = isMuteEnabled(gid);
                                boolean atAll = isAtAllEnabled(gid);

                                LinearLayout row = new LinearLayout(context);
                                row.setOrientation(LinearLayout.HORIZONTAL);
                                row.setGravity(Gravity.CENTER_VERTICAL);
                                row.setPadding(0, 18, 0, 18);

                                TextView info = new TextView(context);
                                info.setText(gName + "  入群" + statusDot(welcome)
                                    + " 退群" + statusDot(leave) + " 链接" + statusDot(link)
                                    + " 禁言" + statusDot(mute) + " 艾特" + statusDot(atAll));
                                info.setTextColor(Color.parseColor("#333333"));
                                info.setTextSize(13);
                                info.setPadding(10, 0, 0, 0);
                                info.setLayoutParams(new LinearLayout.LayoutParams(
                                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.0f));
                                info.setSingleLine(true);
                                row.addView(info);

                                TextView arrow = new TextView(context);
                                arrow.setText(">");
                                arrow.setTextColor(Color.parseColor("#CCCCCC"));
                                arrow.setTextSize(16);
                                row.addView(arrow);

                                final Runnable self = this;
                                row.setTag(gid);
                                row.setOnClickListener(new View.OnClickListener() {
                                    public void onClick(View v) {
                                        String clickedGid = (String) v.getTag();
                                        showGroupEditUI(context, clickedGid, currentTalker, self);
                                    }
                                });
                                groupListContainer.addView(row);
                                groupListContainer.addView(createDivider(context));
                            }
                        }

                        // Refresh forward rules list
                        fwdListContainer.removeAllViews();
                        Set fwdIds = getFwdRuleIds();
                        if (fwdIds.isEmpty()) {
                            TextView empty3 = new TextView(context);
                            empty3.setText("暂无转发规则");
                            empty3.setTextColor(Color.parseColor("#CCCCCC"));
                            empty3.setTextSize(14);
                            empty3.setPadding(0, 20, 0, 20);
                            empty3.setGravity(Gravity.CENTER);
                            fwdListContainer.addView(empty3);
                        } else {
                            List sortedFwd = new ArrayList(fwdIds);
                            Collections.sort(sortedFwd);
                            for (Object fObj : sortedFwd) {
                                final String fid = (String) fObj;
                                String srcGroup = getFwdSourceGroup(fid);
                                String srcName = safeGroupName(srcGroup);
                                if (srcName.length() > 8) srcName = srcName.substring(0, 7) + "..";
                                String tgtName = safeGroupName(getFwdTarget(fid));
                                if (tgtName.length() > 8) tgtName = tgtName.substring(0, 7) + "..";
                                Set users = getFwdUserFilter(fid);
                                String userLabel = users.isEmpty() ? "全部" : users.size() + "人";
                                boolean convertLk = isFwdConvertLink(fid);
                                boolean dedupOn = isFwdDedupEnabled(fid);
                                boolean enabled = isFwdRuleEnabled(fid);
                                String typeLabel = formatFwdTypeLabel(fid);

                                LinearLayout row = new LinearLayout(context);
                                row.setOrientation(LinearLayout.HORIZONTAL);
                                row.setGravity(Gravity.CENTER_VERTICAL);
                                row.setPadding(0, 18, 0, 18);

                                final Switch sw = new Switch(context);
                                sw.setChecked(enabled);
                                sw.setTag(fid);
                                sw.setLayoutParams(new LinearLayout.LayoutParams(
                                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));
                                sw.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
                                    public void onCheckedChanged(CompoundButton b, boolean checked) {
                                        String rid = (String) b.getTag();
                                        saveFwdRuleEnabled(rid, checked);
                                    }
                                });
                                row.addView(sw);

                                TextView info = new TextView(context);
                                info.setText(srcName + " → " + tgtName + " [" + userLabel + "] "
                                    + typeLabel
                                    + (convertLk ? " 转链✅" : "")
                                    + (dedupOn ? " 去重✅" : ""));
                                info.setTextColor(Color.parseColor("#333333"));
                                info.setTextSize(13);
                                info.setPadding(20, 0, 0, 0);
                                info.setLayoutParams(new LinearLayout.LayoutParams(
                                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.0f));
                                info.setSingleLine(true);
                                row.addView(info);

                                TextView arrow = new TextView(context);
                                arrow.setText(">");
                                arrow.setTextColor(Color.parseColor("#CCCCCC"));
                                arrow.setTextSize(16);
                                row.addView(arrow);

                                final Runnable self = this;
                                row.setTag(fid);
                                row.setOnClickListener(new View.OnClickListener() {
                                    public void onClick(View v) {
                                        String clickedFid = (String) v.getTag();
                                        showFwdEditUI(context, clickedFid, currentTalker, self);
                                    }
                                });
                                fwdListContainer.addView(row);
                                fwdListContainer.addView(createDivider(context));
                            }
                        }

                        // Refresh auto-join list
                        autoJoinListContainer.removeAllViews();
                        Set ajIds = getAutoJoinIds();
                        if (ajIds.isEmpty()) {
                            TextView emptyAj = new TextView(context);
                            emptyAj.setText("暂无拉群规则");
                            emptyAj.setTextColor(Color.parseColor("#CCCCCC"));
                            emptyAj.setTextSize(14);
                            emptyAj.setPadding(0, 20, 0, 20);
                            emptyAj.setGravity(Gravity.CENTER);
                            autoJoinListContainer.addView(emptyAj);
                        } else {
                            List sortedAj = new ArrayList(ajIds);
                            Collections.sort(sortedAj);
                            for (Object aObj : sortedAj) {
                                final String aid = (String) aObj;
                                String alias = getAutoJoinAlias(aid);
                                String roomId = getAutoJoinRoom(aid);
                                String roomName = safeGroupName(roomId);
                                if (roomName.length() > 10) roomName = roomName.substring(0, 9) + "...";
                                boolean ajOn = isAutoJoinRuleEnabled(aid);

                                LinearLayout row = new LinearLayout(context);
                                row.setOrientation(LinearLayout.HORIZONTAL);
                                row.setGravity(Gravity.CENTER_VERTICAL);
                                row.setPadding(0, 18, 0, 18);

                                final Switch sw = new Switch(context);
                                sw.setChecked(ajOn);
                                sw.setTag(aid);
                                sw.setLayoutParams(new LinearLayout.LayoutParams(
                                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));
                                sw.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
                                    public void onCheckedChanged(CompoundButton b, boolean checked) {
                                        String rid = (String) b.getTag();
                                        saveAutoJoinRuleEnabled(rid, checked);
                                    }
                                });
                                row.addView(sw);

                                TextView info = new TextView(context);
                                info.setText(alias + " → " + roomName);
                                info.setTextColor(Color.parseColor("#333333"));
                                info.setTextSize(13);
                                info.setPadding(20, 0, 0, 0);
                                info.setLayoutParams(new LinearLayout.LayoutParams(
                                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.0f));
                                info.setSingleLine(true);
                                row.addView(info);

                                TextView arrow = new TextView(context);
                                arrow.setText(">");
                                arrow.setTextColor(Color.parseColor("#CCCCCC"));
                                arrow.setTextSize(16);
                                row.addView(arrow);

                                final Runnable self = this;
                                row.setTag(aid);
                                row.setOnClickListener(new View.OnClickListener() {
                                    public void onClick(View v) {
                                        String clickedAid = (String) v.getTag();
                                        showAutoJoinEditUI(context, clickedAid, currentTalker, self);
                                    }
                                });
                                autoJoinListContainer.addView(row);
                                autoJoinListContainer.addView(createDivider(context));
                            }
                        }
                    }
                };
                refreshLists.run();

                // ---- Add task button ----
                Button btnAddTask = createButton(context, "+ 新增自动回复", "#07C160", "#FFFFFF");
                LinearLayout.LayoutParams addLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                addLp.setMargins(0, 20, 0, 0);
                btnAddTask.setLayoutParams(addLp);
                btnAddTask.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) {
                        showTaskEditUI(context, null, currentTalker, refreshLists);
                    }
                });
                card1.addView(btnAddTask);
                layout.addView(card1);

                // ---- Add group button ----
                layout.addView(tip2);
                Button btnAddGroup = createButton(context, "+ 新增群聊管理", "#07C160", "#FFFFFF");
                btnAddGroup.setLayoutParams(addLp);
                btnAddGroup.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) {
                        showGroupEditUI(context, null, currentTalker, refreshLists);
                    }
                });
                card2.addView(btnAddGroup);
                layout.addView(card2);

                // ---- Add forward rule button ----
                layout.addView(tip3);
                Button btnAddFwd = createButton(context, "+ 新增转发规则", "#07C160", "#FFFFFF");
                btnAddFwd.setLayoutParams(addLp);
                btnAddFwd.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) {
                        showFwdEditUI(context, null, currentTalker, refreshLists);
                    }
                });
                card3.addView(btnAddFwd);
                layout.addView(card3);

                // ---- Add auto-join rule button ----
                layout.addView(tipAutoJoin);
                Button btnAddAutoJoin = createButton(context, "+ 新增拉群规则", "#07C160", "#FFFFFF");
                btnAddAutoJoin.setLayoutParams(addLp);
                btnAddAutoJoin.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) {
                        showAutoJoinEditUI(context, null, currentTalker, refreshLists);
                    }
                });
                cardAutoJoin.addView(btnAddAutoJoin);
                layout.addView(cardAutoJoin);

                // ---- Private chat settings ----
                TextView tipPrivate = new TextView(context);
                tipPrivate.setText("💬 私聊");
                tipPrivate.setTextColor(Color.parseColor("#777777"));
                tipPrivate.setTextSize(13);
                tipPrivate.setPadding(10, 10, 0, 20);
                layout.addView(tipPrivate);

                LinearLayout cardPrivate = createCard(context);
                Switch swPrivateConvert = new Switch(context);
                swPrivateConvert.setText("私聊自动转链（不去重，默认关） ");
                swPrivateConvert.setTextColor(Color.parseColor("#555555"));
                swPrivateConvert.setTextSize(14);
                swPrivateConvert.setPadding(0, 10, 0, 10);
                swPrivateConvert.setChecked(isPrivateLinkConvertEnabled());
                swPrivateConvert.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
                    public void onCheckedChanged(CompoundButton b, boolean checked) {
                        savePrivateLinkConvertEnabled(checked);
                    }
                });
                cardPrivate.addView(swPrivateConvert);
                layout.addView(cardPrivate);

                // ---- General settings ----
                TextView tipGeneral = new TextView(context);
                tipGeneral.setText("⚙️ 通用");
                tipGeneral.setTextColor(Color.parseColor("#777777"));
                tipGeneral.setTextSize(13);
                tipGeneral.setPadding(10, 10, 0, 20);
                layout.addView(tipGeneral);

                LinearLayout cardGeneral = createCard(context);
                Switch swQuoteSsGlobal = new Switch(context);
                swQuoteSsGlobal.setText("开启语录截图（总开关，关闭后全员无效） ");
                swQuoteSsGlobal.setTextColor(Color.parseColor("#555555"));
                swQuoteSsGlobal.setTextSize(14);
                swQuoteSsGlobal.setPadding(0, 10, 0, 10);
                swQuoteSsGlobal.setChecked(isQuoteSsGlobalEnabled());
                swQuoteSsGlobal.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
                    public void onCheckedChanged(CompoundButton b, boolean checked) {
                        saveQuoteSsGlobalEnabled(checked);
                    }
                });
                cardGeneral.addView(swQuoteSsGlobal);
                Switch swLog = new Switch(context);
                swLog.setText("输出插件日志（调试用，默认开） ");
                swLog.setTextColor(Color.parseColor("#555555"));
                swLog.setTextSize(14);
                swLog.setPadding(0, 10, 0, 10);
                swLog.setChecked(isGcaLogEnabled());
                swLog.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
                    public void onCheckedChanged(CompoundButton b, boolean checked) {
                        saveGcaLogEnabled(checked);
                        try { gcaRefreshLogCache(); } catch (Throwable e) {}
                    }
                });
                cardGeneral.addView(swLog);

                Button btnAdv = createButton(context, "高级配置（通知群/转链/表情Key）", "#576B95", "#FFFFFF");
                LinearLayout.LayoutParams advLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                advLp.setMargins(0, 20, 0, 0);
                btnAdv.setLayoutParams(advLp);
                btnAdv.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) {
                        showAdvancedConfigUI(context);
                    }
                });
                cardGeneral.addView(btnAdv);
                layout.addView(cardGeneral);

                // ---- Build Dialog ----
                AlertDialog.Builder builder = new AlertDialog.Builder(context);
                TextView titleView = new TextView(context);
                titleView.setText("群聊助手 控制面板");
                titleView.setPadding(60, 50, 60, 10);
                titleView.setTextSize(19);
                titleView.setTextColor(Color.parseColor("#333333"));
                titleView.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
                builder.setCustomTitle(titleView);
                builder.setView(masterScroll);
                builder.setPositiveButton("关闭", null);

                AlertDialog dialog = builder.show();
                dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
                dialog.getButton(AlertDialog.BUTTON_POSITIVE).setTextColor(Color.parseColor("#576B95"));

            } catch (Throwable e) {
                gcaLog("ui", "showAssistantUI", 470, "error: " + e);
            }
        }
    });
}

// ==================== Advanced Config ====================

void showAdvancedConfigUI(final Context context) {
    new Handler(Looper.getMainLooper()).post(new Runnable() {
        public void run() {
            try {
                ScrollView scroll = new ScrollView(context);
                android.graphics.drawable.GradientDrawable rootBg = new android.graphics.drawable.GradientDrawable();
                rootBg.setColor(Color.parseColor("#F2F2F2"));
                rootBg.setCornerRadius(30);
                scroll.setBackgroundDrawable(rootBg);

                LinearLayout layout = new LinearLayout(context);
                layout.setOrientation(LinearLayout.VERTICAL);
                layout.setPadding(60, 40, 60, 40);
                scroll.addView(layout);

                LinearLayout card = createCard(context);
                LinearLayout.LayoutParams inputParams = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                inputParams.setMargins(0, 0, 0, 25);

                addLabel(card, context, "通知群 chatroomId（关键词通知/转链失败通知）");
                final EditText etNotify = createInput(context, "xxx@chatroom", getNotifyGroup(),
                    android.text.InputType.TYPE_CLASS_TEXT, inputParams);
                card.addView(etNotify);

                addLabel(card, context, "转链 appkey");
                final EditText etAppkey = createInput(context, "appkey", getLcAppkey(),
                    android.text.InputType.TYPE_CLASS_TEXT, inputParams);
                card.addView(etAppkey);

                addLabel(card, context, "转链 sid");
                final EditText etSid = createInput(context, "sid", getLcSid(),
                    android.text.InputType.TYPE_CLASS_TEXT, inputParams);
                card.addView(etSid);

                addLabel(card, context, "转链 pid");
                final EditText etPid = createInput(context, "pid", getLcPid(),
                    android.text.InputType.TYPE_CLASS_TEXT, inputParams);
                card.addView(etPid);

                addLabel(card, context, "转链 unionId");
                final EditText etUnion = createInput(context, "unionId", getLcUnionId(),
                    android.text.InputType.TYPE_CLASS_TEXT, inputParams);
                card.addView(etUnion);

                addLabel(card, context, "表情合成 API Key（iqfk）");
                final EditText etIqfk = createInput(context, "api key", getIqfkApiKey(),
                    android.text.InputType.TYPE_CLASS_TEXT, inputParams);
                card.addView(etIqfk);

                TextView tip = new TextView(context);
                tip.setText("留空保存将回退到内置默认值");
                tip.setTextColor(Color.parseColor("#999999"));
                tip.setTextSize(12);
                tip.setPadding(10, 0, 0, 10);
                card.addView(tip);

                layout.addView(card);

                AlertDialog.Builder builder = new AlertDialog.Builder(context);
                TextView titleView = new TextView(context);
                titleView.setText("高级配置");
                titleView.setPadding(60, 50, 60, 10);
                titleView.setTextSize(19);
                titleView.setTextColor(Color.parseColor("#333333"));
                titleView.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
                builder.setCustomTitle(titleView);
                builder.setView(scroll);
                builder.setNegativeButton("取消", null);
                builder.setPositiveButton("保存", new android.content.DialogInterface.OnClickListener() {
                    public void onClick(android.content.DialogInterface d, int which) {
                        try {
                            saveNotifyGroup(etNotify.getText().toString());
                            saveLcAppkey(etAppkey.getText().toString());
                            saveLcSid(etSid.getText().toString());
                            saveLcPid(etPid.getText().toString());
                            saveLcUnionId(etUnion.getText().toString());
                            saveIqfkApiKey(etIqfk.getText().toString());
                            try { gcaRefreshRuntimeConfigCache(); } catch (Throwable e) {}
                            toast("高级配置已保存");
                            gcaLog("ui", "advancedConfig", 550, "saved");
                        } catch (Throwable e) {
                            toast("保存失败");
                            gcaLog("ui", "advancedConfig", 553, "err=" + e);
                        }
                    }
                });
                AlertDialog dialog = builder.show();
                dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
                dialog.getButton(AlertDialog.BUTTON_POSITIVE).setTextColor(Color.parseColor("#576B95"));
                dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setTextColor(Color.parseColor("#999999"));
            } catch (Throwable e) {
                gcaLog("ui", "showAdvancedConfigUI", 562, "error: " + e);
            }
        }
    });
}

// ==================== Dialog 2: Auto-Reply Task Edit ====================

void showTaskEditUI(final Context context, final String editTaskId, final String currentTalker, final Runnable onDismiss) {
    new Handler(Looper.getMainLooper()).post(new Runnable() {
        public void run() {
            try {
                boolean isNew = (editTaskId == null || editTaskId.isEmpty());
                String dialogTitle = isNew ? "新增自动回复" : "编辑任务 #" + editTaskId;

                ScrollView scroll = new ScrollView(context);
                android.graphics.drawable.GradientDrawable rootBg = new android.graphics.drawable.GradientDrawable();
                rootBg.setColor(Color.parseColor("#F2F2F2"));
                rootBg.setCornerRadius(30);
                scroll.setBackgroundDrawable(rootBg);

                LinearLayout layout = new LinearLayout(context);
                layout.setOrientation(LinearLayout.VERTICAL);
                layout.setPadding(60, 40, 60, 40);
                scroll.addView(layout);

                LinearLayout card = createCard(context);
                LinearLayout.LayoutParams inputParams = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                inputParams.setMargins(0, 0, 0, 25);

                // Load existing values
                String existKw = "";
                String existReply = "";
                String existMode = "AND";
                String existWl = "";
                String existUserWl = "";
                String existNotify = "";
                if (!isNew) {
                    existKw = joinSet(getTaskKeywords(editTaskId), ",");
                    existReply = getTaskReply(editTaskId);
                    existMode = getTaskMatchMode(editTaskId);
                    existWl = joinSet(getTaskWhitelist(editTaskId), ",");
                    existUserWl = joinSet(getTaskUserWhitelist(editTaskId), ",");
                    existNotify = getTaskNotifyPerson(editTaskId);
                }

                addLabel(card, context, "关键词（多个用逗号分隔）");
                final EditText inputKw = createInput(context, "关键词1,关键词2",
                    isNew ? "" : existKw, android.text.InputType.TYPE_CLASS_TEXT, inputParams);
                card.addView(inputKw);

                addLabel(card, context, "回复内容");
                final EditText inputReply = createInput(context, "默认: 1",
                    isNew ? "" : existReply, android.text.InputType.TYPE_CLASS_TEXT, inputParams);
                card.addView(inputReply);

                LinearLayout modeRow = new LinearLayout(context);
                modeRow.setOrientation(LinearLayout.HORIZONTAL);
                modeRow.setGravity(Gravity.CENTER_VERTICAL);
                modeRow.setPadding(0, 0, 0, 20);
                final Switch modeSwitch = new Switch(context);
                boolean isOr = "OR".equals(existMode);
                modeSwitch.setText(isOr ? "匹配模式: 或 " : "匹配模式: 且 ");
                modeSwitch.setTextColor(Color.parseColor("#555555"));
                modeSwitch.setTextSize(13);
                modeSwitch.setChecked(isOr);
                modeSwitch.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
                    public void onCheckedChanged(CompoundButton b, boolean checked) {
                        modeSwitch.setText(checked ? "匹配模式: 或 " : "匹配模式: 且 ");
                    }
                });
                modeRow.addView(modeSwitch);
                card.addView(modeRow);

                addLabel(card, context, "生效群（逗号分隔群ID，必填，仅这些群内可触发）");
                String defaultWl = "";
                if (isNew && currentTalker != null && currentTalker.endsWith("@chatroom")) {
                    defaultWl = currentTalker;
                } else if (!isNew) {
                    defaultWl = existWl;
                }
                final EditText inputWl = createInput(context, "xxx@chatroom,yyy@chatroom",
                    defaultWl, android.text.InputType.TYPE_CLASS_TEXT, inputParams);
                card.addView(inputWl);

                addLabel(card, context, "发送人白名单（逗号分隔wxid，留空=群内任意人命中关键词即回复）");
                final EditText inputUserWl = createInput(context, "wxid_aaa,wxid_bbb",
                    isNew ? "" : existUserWl, android.text.InputType.TYPE_CLASS_TEXT, inputParams);
                card.addView(inputUserWl);

                addLabel(card, context, "通知人wxid（留空=不通知）");
                final EditText inputNotify = createInput(context, "wxid_xxx",
                    isNew ? "" : existNotify, android.text.InputType.TYPE_CLASS_TEXT, inputParams);
                card.addView(inputNotify);

                // Save button
                Button btnSave = createButton(context, "保存", "#07C160", "#FFFFFF");
                LinearLayout.LayoutParams btnLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                btnLp.setMargins(0, 10, 0, 15);
                btnSave.setLayoutParams(btnLp);
                card.addView(btnSave);

                // Delete button (existing tasks only)
                final Button btnDelete;
                if (!isNew) {
                    btnDelete = createButton(context, "删除此任务", "#FA5151", "#FFFFFF");
                    btnDelete.setLayoutParams(btnLp);
                    card.addView(btnDelete);
                } else {
                    btnDelete = null;
                }

                layout.addView(card);

                // Build dialog
                AlertDialog.Builder builder = new AlertDialog.Builder(context);
                TextView titleView = new TextView(context);
                titleView.setText(dialogTitle);
                titleView.setPadding(60, 50, 60, 10);
                titleView.setTextSize(17);
                titleView.setTextColor(Color.parseColor("#333333"));
                titleView.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
                builder.setCustomTitle(titleView);
                builder.setView(scroll);
                builder.setNegativeButton("返回", null);

                final AlertDialog dialog = builder.show();
                dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
                dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setTextColor(Color.parseColor("#576B95"));

                dialog.setOnDismissListener(new android.content.DialogInterface.OnDismissListener() {
                    public void onDismiss(android.content.DialogInterface d) {
                        if (onDismiss != null) onDismiss.run();
                    }
                });

                btnSave.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) {
                        String kwStr = inputKw.getText().toString().trim();
                        if (kwStr.isEmpty()) { toast("关键词不能为空"); return; }

                        kwStr = kwStr.replace("\uff0c", ",");
                        String[] parts = kwStr.split(",");
                        Set keywords = new LinkedHashSet();
                        for (String p : parts) {
                            String kw = p.trim();
                            if (!kw.isEmpty()) keywords.add(kw);
                        }
                        if (keywords.isEmpty()) { toast("关键词不能为空"); return; }

                        Set whitelist = new LinkedHashSet();
                        String wlStr = inputWl.getText().toString().trim();
                        if (!wlStr.isEmpty()) {
                            wlStr = wlStr.replace("\uff0c", ",");
                            String[] wlParts = wlStr.split(",");
                            for (String wp : wlParts) {
                                String wg = wp.trim();
                                if (!wg.isEmpty()) whitelist.add(wg);
                            }
                        }
                        if (whitelist.isEmpty()) { toast("生效群不能为空，请至少填写一个群ID"); return; }

                        String reply = inputReply.getText().toString().trim();
                        if (reply.isEmpty()) reply = "1";
                        String mode = modeSwitch.isChecked() ? "OR" : "AND";

                        Set userWhitelist = new LinkedHashSet();
                        String userWlStr = inputUserWl.getText().toString().trim();
                        if (!userWlStr.isEmpty()) {
                            userWlStr = userWlStr.replace("\uff0c", ",");
                            String[] userWlParts = userWlStr.split(",");
                            for (String up : userWlParts) {
                                String wu = up.trim();
                                if (!wu.isEmpty()) userWhitelist.add(wu);
                            }
                        }

                        String notifyPerson = inputNotify.getText().toString().trim();

                        String result = saveFullTask(isNew ? null : editTaskId,
                            keywords, reply, mode, whitelist, userWhitelist, notifyPerson);
                        toast(result);
                        dialog.dismiss();
                    }
                });

                if (btnDelete != null) {
                    btnDelete.setOnClickListener(new View.OnClickListener() {
                        public void onClick(View v) {
                            String result = cmdDeleteTask(editTaskId);
                            toast(result);
                            dialog.dismiss();
                        }
                    });
                }

            } catch (Throwable e) {
                gcaLog("GroupChatAssistant showTaskEditUI error: " + e);
            }
        }
    });
}

// ==================== Dialog 3: Group Management Edit ====================

void showGroupEditUI(final Context context, final String editGroupId, final String currentTalker, final Runnable onDismiss) {
    new Handler(Looper.getMainLooper()).post(new Runnable() {
        public void run() {
            try {
                boolean isNew = (editGroupId == null || editGroupId.isEmpty());
                String dialogTitle = isNew ? "新增群聊管理" : "编辑 " + safeGroupName(editGroupId);

                ScrollView scroll = new ScrollView(context);
                android.graphics.drawable.GradientDrawable rootBg = new android.graphics.drawable.GradientDrawable();
                rootBg.setColor(Color.parseColor("#F2F2F2"));
                rootBg.setCornerRadius(30);
                scroll.setBackgroundDrawable(rootBg);

                LinearLayout layout = new LinearLayout(context);
                layout.setOrientation(LinearLayout.VERTICAL);
                layout.setPadding(60, 40, 60, 40);
                scroll.addView(layout);

                LinearLayout card = createCard(context);
                LinearLayout.LayoutParams inputParams = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                inputParams.setMargins(0, 0, 0, 25);

                // Group ID
                addLabel(card, context, "群聊ID");
                String defaultGid = "";
                if (isNew && currentTalker != null && currentTalker.endsWith("@chatroom")) {
                    defaultGid = currentTalker;
                } else if (!isNew) {
                    defaultGid = editGroupId;
                }
                final EditText inputGid = createInput(context, "xxx@chatroom",
                    defaultGid, android.text.InputType.TYPE_CLASS_TEXT, inputParams);
                if (!isNew) {
                    inputGid.setEnabled(false);
                    inputGid.setTextColor(Color.parseColor("#999999"));
                }
                card.addView(inputGid);

                // Welcome
                final Switch swWelcome = new Switch(context);
                swWelcome.setText("入群欢迎通知 ");
                swWelcome.setTextColor(Color.parseColor("#555555"));
                swWelcome.setTextSize(14);
                swWelcome.setPadding(0, 10, 0, 20);
                if (!isNew) swWelcome.setChecked(isWelcomeEnabled(editGroupId));
                card.addView(swWelcome);

                addLabel(card, context, "欢迎语");
                String existWelcomeMsg = isNew ? "" : getWelcomeMsg(editGroupId);
                final EditText inputWelcome = createInput(context, "欢迎加入群聊!",
                    existWelcomeMsg, android.text.InputType.TYPE_CLASS_TEXT, inputParams);
                card.addView(inputWelcome);

                // Leave notify
                final Switch swLeave = new Switch(context);
                swLeave.setText("退群通知 ");
                swLeave.setTextColor(Color.parseColor("#555555"));
                swLeave.setTextSize(14);
                swLeave.setPadding(0, 0, 0, 20);
                if (!isNew) swLeave.setChecked(isLeaveNotifyEnabled(editGroupId));
                card.addView(swLeave);

                addLabel(card, context, "退群通知内容（{name}代表退群人昵称）");
                String existLeaveMsg = isNew ? "" : getLeaveMsg(editGroupId);
                final EditText inputLeaveMsg = createInput(context, "【退群通知】{name} 退出了群聊",
                    existLeaveMsg, android.text.InputType.TYPE_CLASS_TEXT, inputParams);
                card.addView(inputLeaveMsg);

                // Link monitor + auto convert
                final Switch swLink = new Switch(context);
                swLink.setText("自动转链（含链接监控） ");
                swLink.setTextColor(Color.parseColor("#555555"));
                swLink.setTextSize(14);
                swLink.setPadding(0, 0, 0, 20);
                if (!isNew) swLink.setChecked(isLinkMonitorEnabled(editGroupId));
                card.addView(swLink);

                // Link monitor whitelist
                addLabel(card, context, "监控白名单（逗号分隔wxid，留空=无白名单）");
                String existLinkWl = "";
                if (!isNew) existLinkWl = joinSet(getLinkMonitorWhitelist(editGroupId), ",");
                final EditText inputLinkWl = createInput(context, "wxid_aaa,wxid_bbb",
                    existLinkWl, android.text.InputType.TYPE_CLASS_TEXT, inputParams);
                card.addView(inputLinkWl);

                // Mute mode
                final Switch swMute = new Switch(context);
                swMute.setText("禁言模式 ");
                swMute.setTextColor(Color.parseColor("#555555"));
                swMute.setTextSize(14);
                swMute.setPadding(0, 10, 0, 20);
                if (!isNew) swMute.setChecked(isMuteEnabled(editGroupId));
                card.addView(swMute);

                addLabel(card, context, "禁言白名单（逗号分隔wxid）");
                String existMuteWl = "";
                if (!isNew) existMuteWl = joinSet(getMuteWhitelist(editGroupId), ",");
                final EditText inputMuteWl = createInput(context, "wxid_aaa,wxid_bbb",
                    existMuteWl, android.text.InputType.TYPE_CLASS_TEXT, inputParams);
                card.addView(inputMuteWl);

                addLabel(card, context, "最大警告次数（默认3）");
                String existMaxWarns = "";
                if (!isNew) existMaxWarns = String.valueOf(getMuteMaxWarns(editGroupId));
                final EditText inputMaxWarns = createInput(context, "3",
                    existMaxWarns, android.text.InputType.TYPE_CLASS_NUMBER, inputParams);
                card.addView(inputMaxWarns);

                // 艾特所有人：正文以 @所有人 开头时 @全体，后面的文字原样带上
                final Switch swAtAll = new Switch(context);
                swAtAll.setText("艾特所有人（@所有人 后可带文字） ");
                swAtAll.setTextColor(Color.parseColor("#555555"));
                swAtAll.setTextSize(14);
                swAtAll.setPadding(0, 10, 0, 20);
                if (!isNew) swAtAll.setChecked(isAtAllEnabled(editGroupId));
                card.addView(swAtAll);

                // ---- Quote Screenshot（语录截图）开关：需全局语录开启；仅控制他人是否生效 ----
                final Switch swQuoteSs = new Switch(context);
                swQuoteSs.setText("他人语录截图（需总开关开启） ");
                swQuoteSs.setTextColor(Color.parseColor("#555555"));
                swQuoteSs.setTextSize(14);
                swQuoteSs.setPadding(0, 10, 0, 20);
                if (!isNew) swQuoteSs.setChecked(isQuoteSsEnabled(editGroupId));
                card.addView(swQuoteSs);

                // ---- Quote Emoji（表情合成）开关：仅控制他人是否生效，自己始终生效 ----
                final Switch swQuoteEmoji = new Switch(context);
                swQuoteEmoji.setText("他人表情合成（自己始终生效） ");
                swQuoteEmoji.setTextColor(Color.parseColor("#555555"));
                swQuoteEmoji.setTextSize(14);
                swQuoteEmoji.setPadding(0, 0, 0, 20);
                if (!isNew) swQuoteEmoji.setChecked(isQuoteEmojiEnabled(editGroupId));
                card.addView(swQuoteEmoji);

                // Save button
                Button btnSave = createButton(context, "保存", "#07C160", "#FFFFFF");
                LinearLayout.LayoutParams btnLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                btnLp.setMargins(0, 10, 0, 15);
                btnSave.setLayoutParams(btnLp);
                card.addView(btnSave);

                // Delete button (existing only)
                final Button btnDelete;
                if (!isNew) {
                    btnDelete = createButton(context, "删除此配置", "#FA5151", "#FFFFFF");
                    btnDelete.setLayoutParams(btnLp);
                    card.addView(btnDelete);
                } else {
                    btnDelete = null;
                }

                layout.addView(card);

                // Build dialog
                AlertDialog.Builder builder = new AlertDialog.Builder(context);
                TextView titleView = new TextView(context);
                titleView.setText(dialogTitle);
                titleView.setPadding(60, 50, 60, 10);
                titleView.setTextSize(17);
                titleView.setTextColor(Color.parseColor("#333333"));
                titleView.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
                builder.setCustomTitle(titleView);
                builder.setView(scroll);
                builder.setNegativeButton("返回", null);

                final AlertDialog dialog = builder.show();
                dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
                dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setTextColor(Color.parseColor("#576B95"));

                dialog.setOnDismissListener(new android.content.DialogInterface.OnDismissListener() {
                    public void onDismiss(android.content.DialogInterface d) {
                        if (onDismiss != null) onDismiss.run();
                    }
                });

                btnSave.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) {
                        String gid = inputGid.getText().toString().trim();
                        if (gid.isEmpty() || !gid.endsWith("@chatroom")) {
                            toast("请输入正确的群聊ID (xxx@chatroom)");
                            return;
                        }

                        saveWelcomeEnabled(gid, swWelcome.isChecked());
                        String wMsg = inputWelcome.getText().toString().trim();
                        if (!wMsg.isEmpty()) saveWelcomeMsg(gid, wMsg);
                        saveLeaveNotifyEnabled(gid, swLeave.isChecked());
                        String lMsg = inputLeaveMsg.getText().toString().trim();
                        if (!lMsg.isEmpty()) saveLeaveMsg(gid, lMsg);
                        saveLinkMonitorEnabled(gid, swLink.isChecked());

                        Set linkWl = new LinkedHashSet();
                        String wlStr = inputLinkWl.getText().toString().trim();
                        if (!wlStr.isEmpty()) {
                            wlStr = wlStr.replace("\uff0c", ",");
                            String[] parts = wlStr.split(",");
                            for (String p : parts) {
                                String w = p.trim();
                                if (!w.isEmpty()) linkWl.add(w);
                            }
                        }
                        saveLinkMonitorWhitelist(gid, linkWl);

                        saveMuteEnabled(gid, swMute.isChecked());
                        Set muteWl = new LinkedHashSet();
                        String muteWlStr = inputMuteWl.getText().toString().trim();
                        if (!muteWlStr.isEmpty()) {
                            muteWlStr = muteWlStr.replace("\uff0c", ",");
                            String[] mParts = muteWlStr.split(",");
                            for (String mp : mParts) {
                                String mw = mp.trim();
                                if (!mw.isEmpty()) muteWl.add(mw);
                            }
                        }
                        saveMuteWhitelist(gid, muteWl);
                        String maxWStr = inputMaxWarns.getText().toString().trim();
                        int maxW = 3;
                        if (!maxWStr.isEmpty()) {
                            try { maxW = Integer.parseInt(maxWStr); } catch (Exception e) {}
                            if (maxW < 1) maxW = 1;
                        }
                        saveMuteMaxWarns(gid, maxW);

                        saveAtAllEnabled(gid, swAtAll.isChecked());
                        saveQuoteSsEnabled(gid, swQuoteSs.isChecked());
                        saveQuoteEmojiEnabled(gid, swQuoteEmoji.isChecked());

                        addGroupMgmtId(gid);
                        toast("已保存 " + safeGroupName(gid) + " 的配置");
                        dialog.dismiss();
                    }
                });

                if (btnDelete != null) {
                    btnDelete.setOnClickListener(new View.OnClickListener() {
                        public void onClick(View v) {
                            removeGroupMgmtId(editGroupId);
                            toast("已删除 " + safeGroupName(editGroupId) + " 的配置");
                            dialog.dismiss();
                        }
                    });
                }

            } catch (Throwable e) {
                gcaLog("GroupChatAssistant showGroupEditUI error: " + e);
            }
        }
    });
}

// ==================== Dialog 4: Forward Rule Edit ====================

void showFwdEditUI(final Context context, final String editRuleId, final String currentTalker, final Runnable onDismiss) {
    new Handler(Looper.getMainLooper()).post(new Runnable() {
        public void run() {
            try {
                boolean isNew = (editRuleId == null || editRuleId.isEmpty());
                String dialogTitle = isNew ? "新增转发规则" : "编辑转发规则 #" + editRuleId;

                ScrollView scroll = new ScrollView(context);
                android.graphics.drawable.GradientDrawable rootBg = new android.graphics.drawable.GradientDrawable();
                rootBg.setColor(Color.parseColor("#F2F2F2"));
                rootBg.setCornerRadius(30);
                scroll.setBackgroundDrawable(rootBg);

                LinearLayout layout = new LinearLayout(context);
                layout.setOrientation(LinearLayout.VERTICAL);
                layout.setPadding(60, 40, 60, 40);
                scroll.addView(layout);

                LinearLayout card = createCard(context);
                LinearLayout.LayoutParams inputParams = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                inputParams.setMargins(0, 0, 0, 25);

                // Load existing values
                String existSrc = "";
                String existUsers = "";
                String existTarget = "";
                boolean existConvert = false;
                boolean existDedup = false;
                String existMatchKw = "";
                String existBlockKw = "";
                String existTypeMode = "all";
                if (!isNew) {
                    existSrc = getFwdSourceGroup(editRuleId);
                    existUsers = joinSet(getFwdUserFilter(editRuleId), ",");
                    existTarget = getFwdTarget(editRuleId);
                    existConvert = isFwdConvertLink(editRuleId);
                    existDedup = isFwdDedupEnabled(editRuleId);
                    existMatchKw = getFwdMatchKeywords(editRuleId);
                    existBlockKw = getFwdBlockKeywords(editRuleId);
                    existTypeMode = getFwdTypeMode(editRuleId);
                }

                // Source talker（群/好友/公众号等，与消息 talker 一致即可）
                addLabel(card, context, "来源ID");
                String defaultSrc = "";
                if (isNew && currentTalker != null && !currentTalker.trim().isEmpty()) {
                    defaultSrc = currentTalker.trim();
                } else if (!isNew) {
                    defaultSrc = existSrc;
                }
                final EditText inputSrc = createInput(context, "当前会话 talker，无格式限制",
                    defaultSrc, android.text.InputType.TYPE_CLASS_TEXT, inputParams);
                card.addView(inputSrc);

                // User filter
                addLabel(card, context, "指定用户wxid（群聊有效，逗号分隔，留空=转发所有人）");
                final EditText inputUsers = createInput(context, "wxid_aaa,wxid_bbb",
                    isNew ? "" : existUsers, android.text.InputType.TYPE_CLASS_TEXT, inputParams);
                card.addView(inputUsers);

                // Target
                addLabel(card, context, "转发目标");
                final EditText inputTarget = createInput(context, "目标 talker，无格式限制",
                    isNew ? "" : existTarget, android.text.InputType.TYPE_CLASS_TEXT, inputParams);
                card.addView(inputTarget);

                addLabel(card, context, "转发类型（默认全部）");
                final int fwdTypeIdAll = View.generateViewId();
                final int fwdTypeIdText = View.generateViewId();
                final int fwdTypeIdImage = View.generateViewId();
                final RadioGroup rgFwdType = new RadioGroup(context);
                rgFwdType.setOrientation(RadioGroup.VERTICAL);
                LinearLayout.LayoutParams typeRowLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                typeRowLp.setMargins(0, 0, 0, 12);
                rgFwdType.setLayoutParams(typeRowLp);

                RadioButton rbAll = new RadioButton(context);
                rbAll.setId(fwdTypeIdAll);
                rbAll.setText("全部");
                rbAll.setTextColor(Color.parseColor("#555555"));
                rbAll.setTextSize(14);
                rgFwdType.addView(rbAll);

                RadioButton rbText = new RadioButton(context);
                rbText.setId(fwdTypeIdText);
                rbText.setText("只转发文本");
                rbText.setTextColor(Color.parseColor("#555555"));
                rbText.setTextSize(14);
                rgFwdType.addView(rbText);

                RadioButton rbImage = new RadioButton(context);
                rbImage.setId(fwdTypeIdImage);
                rbImage.setText("只转发图片");
                rbImage.setTextColor(Color.parseColor("#555555"));
                rbImage.setTextSize(14);
                rgFwdType.addView(rbImage);

                if ("text".equals(existTypeMode)) rgFwdType.check(fwdTypeIdText);
                else if ("image".equals(existTypeMode)) rgFwdType.check(fwdTypeIdImage);
                else rgFwdType.check(fwdTypeIdAll);
                card.addView(rgFwdType);

                // Convert link toggle
                final Switch swConvert = new Switch(context);
                swConvert.setText("转发时自动转链 ");
                swConvert.setTextColor(Color.parseColor("#555555"));
                swConvert.setTextSize(14);
                swConvert.setPadding(0, 10, 0, 20);
                if (!isNew) swConvert.setChecked(existConvert);
                card.addView(swConvert);

                final Switch swDedup = new Switch(context);
                swDedup.setText("转发去重（按目标去重，默认关） ");
                swDedup.setTextColor(Color.parseColor("#555555"));
                swDedup.setTextSize(14);
                swDedup.setPadding(0, 10, 0, 20);
                if (!isNew) swDedup.setChecked(existDedup);
                card.addView(swDedup);

                // Match keywords
                addLabel(card, context, "转发关键词（正则，用|分隔，留空=全部转发）");
                final EditText inputMatchKw = createInput(context, "京东|淘宝|拼多多",
                    isNew ? "" : existMatchKw, android.text.InputType.TYPE_CLASS_TEXT, inputParams);
                card.addView(inputMatchKw);

                // Block keywords
                addLabel(card, context, "屏蔽词（正则，用|分隔，匹配则不转发）");
                final EditText inputBlockKw = createInput(context, "关键词1|关键词2|关键词3",
                    isNew ? "" : existBlockKw, android.text.InputType.TYPE_CLASS_TEXT, inputParams);
                card.addView(inputBlockKw);

                // Save button
                Button btnSave = createButton(context, "保存", "#07C160", "#FFFFFF");
                LinearLayout.LayoutParams btnLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                btnLp.setMargins(0, 10, 0, 15);
                btnSave.setLayoutParams(btnLp);
                card.addView(btnSave);

                // Delete button (existing only)
                final Button btnDelete;
                if (!isNew) {
                    btnDelete = createButton(context, "删除此规则", "#FA5151", "#FFFFFF");
                    btnDelete.setLayoutParams(btnLp);
                    card.addView(btnDelete);
                } else {
                    btnDelete = null;
                }

                layout.addView(card);

                // Build dialog
                AlertDialog.Builder builder = new AlertDialog.Builder(context);
                TextView titleView = new TextView(context);
                titleView.setText(dialogTitle);
                titleView.setPadding(60, 50, 60, 10);
                titleView.setTextSize(17);
                titleView.setTextColor(Color.parseColor("#333333"));
                titleView.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
                builder.setCustomTitle(titleView);
                builder.setView(scroll);
                builder.setNegativeButton("返回", null);

                final AlertDialog dialog = builder.show();
                dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
                dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setTextColor(Color.parseColor("#576B95"));

                dialog.setOnDismissListener(new android.content.DialogInterface.OnDismissListener() {
                    public void onDismiss(android.content.DialogInterface d) {
                        if (onDismiss != null) onDismiss.run();
                    }
                });

                btnSave.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) {
                        String src = inputSrc.getText().toString().trim();
                        if (src.isEmpty()) {
                            toast("来源ID不能为空");
                            return;
                        }

                        String target = inputTarget.getText().toString().trim();
                        if (target.isEmpty()) {
                            toast("转发目标不能为空");
                            return;
                        }

                        Set userFilter = new LinkedHashSet();
                        String usersStr = inputUsers.getText().toString().trim();
                        if (!usersStr.isEmpty()) {
                            usersStr = usersStr.replace("\uff0c", ",");
                            String[] parts = usersStr.split(",");
                            for (String p : parts) {
                                String u = p.trim();
                                if (!u.isEmpty()) userFilter.add(u);
                            }
                        }

                        boolean convertLink = swConvert.isChecked();
                        boolean dedupEnabled = swDedup.isChecked();
                        String matchKw = inputMatchKw.getText().toString().trim();
                        String blockKw = inputBlockKw.getText().toString().trim();

                        String fwdTypeMode = "all";
                        int checkedType = rgFwdType.getCheckedRadioButtonId();
                        if (checkedType == fwdTypeIdText) fwdTypeMode = "text";
                        else if (checkedType == fwdTypeIdImage) fwdTypeMode = "image";

                        String result = saveFwdRule(isNew ? null : editRuleId,
                            src, userFilter, target, convertLink, dedupEnabled, matchKw, blockKw, fwdTypeMode);
                        toast(result);
                        dialog.dismiss();
                    }
                });

                if (btnDelete != null) {
                    btnDelete.setOnClickListener(new View.OnClickListener() {
                        public void onClick(View v) {
                            deleteFwdRule(editRuleId);
                            toast("已删除转发规则 #" + editRuleId);
                            dialog.dismiss();
                        }
                    });
                }

            } catch (Throwable e) {
                gcaLog("GroupChatAssistant showFwdEditUI error: " + e);
            }
        }
    });
}

// ==================== Dialog 5: Auto Join Rule Edit ====================

void showAutoJoinEditUI(final Context context, final String editRuleId, final String currentTalker, final Runnable onDismiss) {
    new Handler(Looper.getMainLooper()).post(new Runnable() {
        public void run() {
            try {
                boolean isNew = (editRuleId == null || editRuleId.isEmpty());
                String dialogTitle = isNew ? "新增拉群规则" : "编辑拉群规则 #" + editRuleId;

                ScrollView scroll = new ScrollView(context);
                android.graphics.drawable.GradientDrawable rootBg = new android.graphics.drawable.GradientDrawable();
                rootBg.setColor(Color.parseColor("#F2F2F2"));
                rootBg.setCornerRadius(30);
                scroll.setBackgroundDrawable(rootBg);

                LinearLayout layout = new LinearLayout(context);
                layout.setOrientation(LinearLayout.VERTICAL);
                layout.setPadding(60, 40, 60, 40);
                scroll.addView(layout);

                LinearLayout card = createCard(context);
                LinearLayout.LayoutParams inputParams = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                inputParams.setMargins(0, 0, 0, 25);

                String existAlias = "";
                String existRoom = "";
                if (!isNew) {
                    existAlias = getAutoJoinAlias(editRuleId);
                    existRoom = getAutoJoinRoom(editRuleId);
                }

                addLabel(card, context, "群别名（用户发送「加入+别名」入群，不能含斜杠或空格）");
                final EditText inputAlias = createInput(context, "例如 aaa",
                    isNew ? "" : existAlias, android.text.InputType.TYPE_CLASS_TEXT, inputParams);
                card.addView(inputAlias);

                addLabel(card, context, "群聊ID");
                String defaultRoom = "";
                if (isNew && currentTalker != null && currentTalker.endsWith("@chatroom")) {
                    defaultRoom = currentTalker;
                } else if (!isNew) {
                    defaultRoom = existRoom;
                }
                final EditText inputRoom = createInput(context, "xxx@chatroom",
                    defaultRoom, android.text.InputType.TYPE_CLASS_TEXT, inputParams);
                card.addView(inputRoom);

                Button btnSave = createButton(context, "保存", "#07C160", "#FFFFFF");
                LinearLayout.LayoutParams btnLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                btnLp.setMargins(0, 10, 0, 15);
                btnSave.setLayoutParams(btnLp);
                card.addView(btnSave);

                final Button btnDelete;
                if (!isNew) {
                    btnDelete = createButton(context, "删除此规则", "#FA5151", "#FFFFFF");
                    btnDelete.setLayoutParams(btnLp);
                    card.addView(btnDelete);
                } else {
                    btnDelete = null;
                }

                layout.addView(card);

                AlertDialog.Builder builder = new AlertDialog.Builder(context);
                TextView titleView = new TextView(context);
                titleView.setText(dialogTitle);
                titleView.setPadding(60, 50, 60, 10);
                titleView.setTextSize(17);
                titleView.setTextColor(Color.parseColor("#333333"));
                titleView.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
                builder.setCustomTitle(titleView);
                builder.setView(scroll);
                builder.setNegativeButton("返回", null);

                final AlertDialog dialog = builder.show();
                dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
                dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setTextColor(Color.parseColor("#576B95"));

                dialog.setOnDismissListener(new android.content.DialogInterface.OnDismissListener() {
                    public void onDismiss(android.content.DialogInterface d) {
                        if (onDismiss != null) onDismiss.run();
                    }
                });

                btnSave.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) {
                        String alias = inputAlias.getText().toString().trim();
                        String room = inputRoom.getText().toString().trim();
                        String result = saveAutoJoinRule(isNew ? null : editRuleId, alias, room);
                        if (result.startsWith("已添加") || result.startsWith("已更新")) {
                            toast(result);
                            dialog.dismiss();
                        } else {
                            toast(result);
                        }
                    }
                });

                if (btnDelete != null) {
                    btnDelete.setOnClickListener(new View.OnClickListener() {
                        public void onClick(View v) {
                            deleteAutoJoinRule(editRuleId);
                            toast("已删除拉群规则 #" + editRuleId);
                            dialog.dismiss();
                        }
                    });
                }

            } catch (Throwable e) {
                gcaLog("ui", "showAutoJoinEditUI", 1422, "error: " + e);
            }
        }
    });
}

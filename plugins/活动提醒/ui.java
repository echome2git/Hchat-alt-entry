import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.TextView;

// 设置页：通知目标和活动项目。

String arDisplayName(String talker) {
    if (talker == null || talker.length() == 0) return "";
    try {
        if (talker.endsWith("@chatroom")) {
            String n = getGroupName(talker);
            if (n != null && n.trim().length() > 0) return n.trim();
        } else {
            String n = getFriendName(talker);
            if (n != null && n.trim().length() > 0) return n.trim();
        }
    } catch (Throwable e) {}
    return talker;
}

String arTargetLabel(String talker) {
    String id = talker == null ? "" : talker.trim();
    if (id.length() == 0) return "未设置通知目标";
    String name = arDisplayName(id);
    if (name.length() == 0 || name.equals(id)) return id;
    return name + " (" + id + ")";
}

void arAddLabel(LinearLayout parent, Context ctx, String text) {
    TextView tv = new TextView(ctx);
    tv.setText(text);
    tv.setTextColor(Color.parseColor("#555555"));
    tv.setTextSize(13);
    tv.setPadding(10, 0, 0, 10);
    parent.addView(tv);
}

EditText arCreateInput(Context ctx, String hint, String value, LinearLayout.LayoutParams params, boolean number) {
    EditText et = new EditText(ctx);
    et.setHint(hint);
    if (value != null) et.setText(value);
    if (number) et.setInputType(InputType.TYPE_CLASS_NUMBER);
    else et.setInputType(InputType.TYPE_CLASS_TEXT);
    et.setSingleLine(true);
    et.setTextSize(14);
    et.setPadding(40, 35, 40, 35);
    et.setTextColor(Color.BLACK);
    et.setHintTextColor(Color.parseColor("#B0B0B0"));
    GradientDrawable bg = new GradientDrawable();
    bg.setColor(Color.WHITE);
    bg.setCornerRadius(20);
    bg.setStroke(2, Color.parseColor("#E5E5E5"));
    et.setBackgroundDrawable(bg);
    if (params != null) et.setLayoutParams(new LinearLayout.LayoutParams(params));
    return et;
}

LinearLayout arCreateCard(Context ctx) {
    LinearLayout card = new LinearLayout(ctx);
    card.setOrientation(LinearLayout.VERTICAL);
    card.setPadding(40, 40, 40, 40);
    GradientDrawable bg = new GradientDrawable();
    bg.setColor(Color.WHITE);
    bg.setCornerRadius(25);
    card.setBackgroundDrawable(bg);
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
    lp.setMargins(0, 0, 0, 30);
    card.setLayoutParams(lp);
    return card;
}

Button arCreateButton(Context ctx, String text, String bgColor, String textColor) {
    Button btn = new Button(ctx);
    btn.setText(text);
    btn.setTextColor(Color.parseColor(textColor));
    btn.setTextSize(14);
    btn.setAllCaps(false);
    GradientDrawable bg = new GradientDrawable();
    bg.setColor(Color.parseColor(bgColor));
    bg.setCornerRadius(20);
    btn.setBackgroundDrawable(bg);
    return btn;
}

View arCreateDivider(Context ctx) {
    View divider = new View(ctx);
    divider.setBackgroundColor(Color.parseColor("#F0F0F0"));
    divider.setLayoutParams(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 2));
    return divider;
}

void arApplyCycle(int checked, int idWeek, int idMonth, int idOnce, View weekBox, View monthBox, View dateBox) {
    weekBox.setVisibility(checked == idWeek ? View.VISIBLE : View.GONE);
    monthBox.setVisibility(checked == idMonth ? View.VISIBLE : View.GONE);
    dateBox.setVisibility(checked == idOnce ? View.VISIBLE : View.GONE);
}

void arPickGroup(final EditText field, final TextView nameView, final String title) {
    toast("正在读取群列表");
    new Thread(new Runnable() {
        public void run() {
            final Map idByLabel = new HashMap();
            final List labels = new ArrayList();
            try {
                Object groups = getGroupListInfo();
                if (!(groups instanceof List)) {
                    arLog("ui.java", "arPickGroup", 131, "群列表类型异常 value=" + groups);
                } else {
                    List list = (List) groups;
                    for (int i = 0; i < list.size(); i++) {
                        Object item = list.get(i);
                        if (!(item instanceof Map)) continue;
                        Map m = (Map) item;
                        Object roomObj = m.get("roomId");
                        String roomId = roomObj == null ? "" : String.valueOf(roomObj).trim();
                        if (roomId.length() == 0 || "null".equals(roomId)) continue;
                        String name = "";
                        Object display = m.get("displayName");
                        if (display != null) name = String.valueOf(display).trim();
                        if (name.length() == 0 || "null".equals(name)) {
                            Object remark = m.get("remarkName");
                            if (remark != null) name = String.valueOf(remark).trim();
                        }
                        if (name.length() == 0 || "null".equals(name)) {
                            Object rawName = m.get("name");
                            if (rawName != null) name = String.valueOf(rawName).trim();
                        }
                        if (name.length() == 0 || "null".equals(name)) name = roomId;
                        String label = name + " (" + roomId + ")";
                        idByLabel.put(label, roomId);
                        labels.add(label);
                    }
                    Collections.sort(labels);
                }
            } catch (Throwable e) {
                arLog("ui.java", "arPickGroup", 160, "err=" + e);
            }
            new Handler(Looper.getMainLooper()).post(new Runnable() {
                public void run() {
                    if (labels.isEmpty()) {
                        toast("没有读到群聊，请手动填写会话ID");
                        arLog("ui.java", "arPickGroup", 166, "群列表为空");
                        return;
                    }
                    boolean shown = showModuleChoiceDialog(title, "点选后填入会话ID", labels, new Consumer() {
                        public void accept(Object idx) {
                            int i = -1;
                            try {
                                if (idx instanceof Number) i = ((Number) idx).intValue();
                                else i = Integer.parseInt(String.valueOf(idx));
                            } catch (Throwable e) {
                                arLog("ui.java", "arPickGroup", 176, "索引解析失败 idx=" + idx + " err=" + e);
                            }
                            if (i < 0 || i >= labels.size()) return;
                            String label = String.valueOf(labels.get(i));
                            String roomId = String.valueOf(idByLabel.get(label));
                            field.setText(roomId);
                            if (nameView != null) nameView.setText(arTargetLabel(roomId));
                            arLog("ui.java", "arPickGroup", 183, "选中 " + roomId);
                        }
                    });
                    if (!shown) {
                        toast("群选择窗口没有打开");
                        arLog("ui.java", "arPickGroup", 188, "showModuleChoiceDialog 返回 false");
                    }
                }
            });
        }
    }).start();
}

void arShowMain(final Context context, final String currentTalker) {
    new Handler(Looper.getMainLooper()).post(new Runnable() {
        public void run() {
            try {
                ScrollView scroll = new ScrollView(context);
                GradientDrawable rootBg = new GradientDrawable();
                rootBg.setColor(Color.parseColor("#F2F2F2"));
                rootBg.setCornerRadius(30);
                scroll.setBackgroundDrawable(rootBg);

                LinearLayout layout = new LinearLayout(context);
                layout.setOrientation(LinearLayout.VERTICAL);
                layout.setPadding(60, 40, 60, 40);
                scroll.addView(layout);

                TextView tip = new TextView(context);
                tip.setText("每天到点发送今天和明天的活动。另外按每条活动提前若干分钟单独提醒，提前量可以跨到前一天。");
                tip.setTextColor(Color.parseColor("#777777"));
                tip.setTextSize(13);
                tip.setPadding(10, 0, 0, 20);
                layout.addView(tip);

                LinearLayout card = arCreateCard(context);
                arAddLabel(card, context, "通知目标");
                LinearLayout.LayoutParams inputParams = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                inputParams.setMargins(0, 0, 0, 25);
                LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                rowLp.setMargins(0, 0, 0, 25);
                LinearLayout.LayoutParams weight = new LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.0f);
                final EditText inputTarget = arCreateInput(context, "会话ID，群是 xxx@chatroom", arTarget(), inputParams, false);
                card.addView(inputTarget);
                LinearLayout targetRow = new LinearLayout(context);
                targetRow.setOrientation(LinearLayout.HORIZONTAL);
                targetRow.setLayoutParams(rowLp);
                Button btnPick = arCreateButton(context, "选群", "#576B95", "#FFFFFF");
                LinearLayout.LayoutParams pickLp = new LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.0f);
                pickLp.setMargins(0, 0, 12, 0);
                btnPick.setLayoutParams(pickLp);
                targetRow.addView(btnPick);
                Button btnCur = arCreateButton(context, "当前会话", "#576B95", "#FFFFFF");
                LinearLayout.LayoutParams curLp = new LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.0f);
                curLp.setMargins(12, 0, 0, 0);
                btnCur.setLayoutParams(curLp);
                targetRow.addView(btnCur);
                card.addView(targetRow);
                final TextView targetName = new TextView(context);
                targetName.setText(arTargetLabel(arTarget()));
                targetName.setTextColor(Color.parseColor("#888888"));
                targetName.setTextSize(12);
                targetName.setPadding(10, 0, 0, 16);
                card.addView(targetName);

                arAddLabel(card, context, "每天定时发送");
                LinearLayout digestRow = new LinearLayout(context);
                digestRow.setOrientation(LinearLayout.HORIZONTAL);
                digestRow.setGravity(Gravity.CENTER_VERTICAL);
                digestRow.setLayoutParams(rowLp);
                final EditText inputHour = arCreateInput(context, "时", String.valueOf(arDigestHour()), weight, true);
                digestRow.addView(inputHour);
                TextView hourLabel = new TextView(context);
                hourLabel.setText(" 时 ");
                hourLabel.setTextColor(Color.parseColor("#555555"));
                digestRow.addView(hourLabel);
                final EditText inputMinute = arCreateInput(context, "分", String.valueOf(arDigestMinute()), weight, true);
                digestRow.addView(inputMinute);
                TextView minuteLabel = new TextView(context);
                minuteLabel.setText(" 分");
                minuteLabel.setTextColor(Color.parseColor("#555555"));
                digestRow.addView(minuteLabel);
                card.addView(digestRow);
                arAddLabel(card, context, "到点必发。有活动时只列今天和明天，没有活动也会发。");

                arAddLabel(card, context, "提前提醒（分钟）");
                final EditText inputAdvance = arCreateInput(context, "默认 30", String.valueOf(arAdvanceMin()), inputParams, true);
                card.addView(inputAdvance);
                arAddLabel(card, context, "按活动时间提前这么多分钟单独发一条，可以跨天。0 表示准点发，最多 10080。");

                Button btnSave = arCreateButton(context, "保存通知设置", "#07C160", "#FFFFFF");
                LinearLayout.LayoutParams btnLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                btnLp.setMargins(0, 10, 0, 10);
                btnSave.setLayoutParams(btnLp);
                card.addView(btnSave);
                layout.addView(card);

                TextView itemTitle = new TextView(context);
                itemTitle.setText("活动项目");
                itemTitle.setTextColor(Color.parseColor("#333333"));
                itemTitle.setTextSize(15);
                itemTitle.setTypeface(Typeface.DEFAULT_BOLD);
                itemTitle.setPadding(10, 10, 0, 12);
                layout.addView(itemTitle);

                LinearLayout itemCard = arCreateCard(context);
                final LinearLayout itemList = new LinearLayout(context);
                itemList.setOrientation(LinearLayout.VERTICAL);
                itemCard.addView(itemList);
                layout.addView(itemCard);

                Button btnAdd = arCreateButton(context, "新增活动", "#07C160", "#FFFFFF");
                btnAdd.setLayoutParams(btnLp);
                layout.addView(btnAdd);

                final Runnable refresh = new Runnable() {
                    public void run() {
                        itemList.removeAllViews();
                        List ids = arSortedItemIds();
                        if (ids.isEmpty()) {
                            TextView empty = new TextView(context);
                            empty.setText("暂无活动");
                            empty.setTextColor(Color.parseColor("#CCCCCC"));
                            empty.setTextSize(14);
                            empty.setPadding(0, 20, 0, 20);
                            empty.setGravity(Gravity.CENTER);
                            itemList.addView(empty);
                            return;
                        }
                        for (int i = 0; i < ids.size(); i++) {
                            final String id = String.valueOf(ids.get(i));
                            LinearLayout row = new LinearLayout(context);
                            row.setOrientation(LinearLayout.HORIZONTAL);
                            row.setGravity(Gravity.CENTER_VERTICAL);
                            row.setPadding(0, 18, 0, 18);
                            TextView info = new TextView(context);
                            info.setText(arItemSummary(id));
                            info.setTextColor(Color.parseColor("#333333"));
                            info.setTextSize(14);
                            info.setSingleLine(true);
                            info.setLayoutParams(new LinearLayout.LayoutParams(
                                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.0f));
                            row.addView(info);
                            TextView arrow = new TextView(context);
                            arrow.setText(">");
                            arrow.setTextColor(Color.parseColor("#CCCCCC"));
                            arrow.setTextSize(16);
                            row.addView(arrow);
                            final Runnable self = this;
                            info.setTag(id);
                            arrow.setTag(id);
                            info.setOnClickListener(new View.OnClickListener() {
                                public void onClick(View v) {
                                    arShowEdit(context, String.valueOf(v.getTag()), self);
                                }
                            });
                            arrow.setOnClickListener(new View.OnClickListener() {
                                public void onClick(View v) {
                                    arShowEdit(context, String.valueOf(v.getTag()), self);
                                }
                            });
                            itemList.addView(row);
                            itemList.addView(arCreateDivider(context));
                        }
                    }
                };
                refresh.run();

                AlertDialog.Builder builder = new AlertDialog.Builder(context);
                TextView titleView = new TextView(context);
                titleView.setText("活动提醒");
                titleView.setPadding(60, 50, 60, 10);
                titleView.setTextSize(17);
                titleView.setTextColor(Color.parseColor("#333333"));
                titleView.setTypeface(Typeface.DEFAULT_BOLD);
                builder.setCustomTitle(titleView);
                builder.setView(scroll);
                builder.setNegativeButton("关闭", null);
                final AlertDialog dialog = builder.show();
                dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
                dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setTextColor(Color.parseColor("#576B95"));

                btnPick.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) {
                        arPickGroup(inputTarget, targetName, "选择通知群");
                    }
                });
                btnCur.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) {
                        if (currentTalker == null || currentTalker.trim().length() == 0) {
                            toast("没有当前会话，请手动填写");
                            arLog("ui.java", "useTalker", 380, "当前会话为空");
                            return;
                        }
                        inputTarget.setText(currentTalker.trim());
                        targetName.setText(arTargetLabel(currentTalker.trim()));
                        arLog("ui.java", "useTalker", 385, "talker=" + currentTalker.trim());
                    }
                });
                btnSave.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) {
                        int hour = arParseBound(inputHour.getText().toString(), 0, 23);
                        int minute = arParseBound(inputMinute.getText().toString(), 0, 59);
                        int advance = arParseBound(inputAdvance.getText().toString(), 0, 10080);
                        String result = arSaveNotify(inputTarget.getText().toString(), hour, minute, advance);
                        toast(result);
                        if (!"已保存".equals(result)) return;
                        targetName.setText(arTargetLabel(inputTarget.getText().toString()));
                        arKick();
                    }
                });
                btnAdd.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) {
                        arShowEdit(context, null, refresh);
                    }
                });
            } catch (Throwable e) {
                toast("设置页打开失败");
                arLog("ui.java", "arShowMain", 407, "err=" + e);
            }
        }
    });
}

void arShowEdit(final Context context, final String editId, final Runnable onDismiss) {
    new Handler(Looper.getMainLooper()).post(new Runnable() {
        public void run() {
            try {
                boolean isNew = (editId == null || editId.length() == 0);
                String cycle = isNew ? "day" : arItemCycle(editId);
                ScrollView scroll = new ScrollView(context);
                GradientDrawable rootBg = new GradientDrawable();
                rootBg.setColor(Color.parseColor("#F2F2F2"));
                rootBg.setCornerRadius(30);
                scroll.setBackgroundDrawable(rootBg);
                LinearLayout layout = new LinearLayout(context);
                layout.setOrientation(LinearLayout.VERTICAL);
                layout.setPadding(60, 40, 60, 40);
                scroll.addView(layout);
                LinearLayout card = arCreateCard(context);
                LinearLayout.LayoutParams inputParams = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                inputParams.setMargins(0, 0, 0, 25);
                LinearLayout.LayoutParams weight = new LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.0f);
                LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                rowLp.setMargins(0, 0, 0, 25);

                arAddLabel(card, context, "活动内容");
                final EditText inputContent = arCreateInput(context, "要提醒的内容", isNew ? "" : arItemContent(editId), inputParams, false);
                card.addView(inputContent);
                arAddLabel(card, context, "路径或应用");
                final EditText inputPath = arCreateInput(context, "可空，只写进提醒文字", isNew ? "" : arItemPath(editId), inputParams, false);
                card.addView(inputPath);

                arAddLabel(card, context, "周期");
                final int idDay = View.generateViewId();
                final int idWeek = View.generateViewId();
                final int idMonth = View.generateViewId();
                final int idOnce = View.generateViewId();
                final RadioGroup rg = new RadioGroup(context);
                rg.setOrientation(RadioGroup.VERTICAL);
                RadioButton rbDay = new RadioButton(context);
                rbDay.setId(idDay);
                rbDay.setText("每天");
                rbDay.setTextColor(Color.parseColor("#555555"));
                rg.addView(rbDay);
                RadioButton rbWeek = new RadioButton(context);
                rbWeek.setId(idWeek);
                rbWeek.setText("每周");
                rbWeek.setTextColor(Color.parseColor("#555555"));
                rg.addView(rbWeek);
                RadioButton rbMonth = new RadioButton(context);
                rbMonth.setId(idMonth);
                rbMonth.setText("每月");
                rbMonth.setTextColor(Color.parseColor("#555555"));
                rg.addView(rbMonth);
                RadioButton rbOnce = new RadioButton(context);
                rbOnce.setId(idOnce);
                rbOnce.setText("一次");
                rbOnce.setTextColor(Color.parseColor("#555555"));
                rg.addView(rbOnce);
                if ("week".equals(cycle)) rg.check(idWeek);
                else if ("month".equals(cycle)) rg.check(idMonth);
                else if ("once".equals(cycle)) rg.check(idOnce);
                else rg.check(idDay);
                card.addView(rg);

                final LinearLayout weekBox = new LinearLayout(context);
                weekBox.setOrientation(LinearLayout.VERTICAL);
                weekBox.setPadding(0, 12, 0, 0);
                final Set weekSel = new LinkedHashSet();
                if (!isNew) {
                    String csv = arItemWeekdays(editId);
                    if (csv.length() > 0) {
                        String[] parts = csv.split(",");
                        for (int i = 0; i < parts.length; i++) {
                            String p = parts[i].trim();
                            if (p.length() > 0) weekSel.add(p);
                        }
                    }
                }
                final TextView weekLabel = new TextView(context);
                weekLabel.setText(arWeekText(weekSel));
                weekLabel.setTextColor(Color.parseColor("#333333"));
                weekLabel.setTextSize(14);
                weekLabel.setPadding(10, 8, 0, 8);
                Button btnWeek = arCreateButton(context, "选择周几", "#576B95", "#FFFFFF");
                weekBox.addView(btnWeek);
                weekBox.addView(weekLabel);
                card.addView(weekBox);

                final LinearLayout monthBox = new LinearLayout(context);
                monthBox.setOrientation(LinearLayout.VERTICAL);
                arAddLabel(monthBox, context, "每月几日，可多填");
                final EditText inputDays = arCreateInput(context, "例如 1,15,28", isNew ? "" : arItemMonthDays(editId), inputParams, false);
                monthBox.addView(inputDays);
                arAddLabel(monthBox, context, "当月没有这一天会跳过，不顺延。");
                card.addView(monthBox);

                final LinearLayout dateBox = new LinearLayout(context);
                dateBox.setOrientation(LinearLayout.VERTICAL);
                arAddLabel(dateBox, context, "日期");
                String today = arFmt(System.currentTimeMillis(), "yyyy-MM-dd");
                String dateValue = today;
                if (!isNew) {
                    String saved = arItemDate(editId);
                    if (saved.length() > 0) dateValue = saved;
                }
                final EditText inputDate = arCreateInput(context, "例如 2026-10-08", dateValue, inputParams, false);
                dateBox.addView(inputDate);
                card.addView(dateBox);

                arAddLabel(card, context, "时间");
                LinearLayout hmRow = new LinearLayout(context);
                hmRow.setOrientation(LinearLayout.HORIZONTAL);
                hmRow.setGravity(Gravity.CENTER_VERTICAL);
                hmRow.setLayoutParams(rowLp);
                final EditText inputHour = arCreateInput(context, "时", String.valueOf(isNew ? 9 : arItemHour(editId)), weight, true);
                hmRow.addView(inputHour);
                TextView hourLabel = new TextView(context);
                hourLabel.setText(" 时 ");
                hourLabel.setTextColor(Color.parseColor("#555555"));
                hmRow.addView(hourLabel);
                final EditText inputMinute = arCreateInput(context, "分", String.valueOf(isNew ? 0 : arItemMinute(editId)), weight, true);
                hmRow.addView(inputMinute);
                TextView minuteLabel = new TextView(context);
                minuteLabel.setText(" 分");
                minuteLabel.setTextColor(Color.parseColor("#555555"));
                hmRow.addView(minuteLabel);
                card.addView(hmRow);

                arApplyCycle(rg.getCheckedRadioButtonId(), idWeek, idMonth, idOnce, weekBox, monthBox, dateBox);
                rg.setOnCheckedChangeListener(new RadioGroup.OnCheckedChangeListener() {
                    public void onCheckedChanged(RadioGroup group, int checkedId) {
                        arApplyCycle(checkedId, idWeek, idMonth, idOnce, weekBox, monthBox, dateBox);
                    }
                });

                Button btnSave = arCreateButton(context, "保存", "#07C160", "#FFFFFF");
                LinearLayout.LayoutParams btnLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                btnLp.setMargins(0, 10, 0, 10);
                btnSave.setLayoutParams(btnLp);
                card.addView(btnSave);
                Button btnDelete = null;
                if (!isNew) {
                    btnDelete = arCreateButton(context, "删除", "#FA5151", "#FFFFFF");
                    btnDelete.setLayoutParams(btnLp);
                    card.addView(btnDelete);
                }
                final Button deleteBtn = btnDelete;
                layout.addView(card);

                AlertDialog.Builder builder = new AlertDialog.Builder(context);
                TextView titleView = new TextView(context);
                titleView.setText(isNew ? "新增活动" : "编辑活动");
                titleView.setPadding(60, 50, 60, 10);
                titleView.setTextSize(17);
                titleView.setTextColor(Color.parseColor("#333333"));
                titleView.setTypeface(Typeface.DEFAULT_BOLD);
                builder.setCustomTitle(titleView);
                builder.setView(scroll);
                builder.setNegativeButton("返回", null);
                final AlertDialog dialog = builder.show();
                dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
                dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setTextColor(Color.parseColor("#576B95"));

                btnWeek.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) {
                        List choices = new ArrayList();
                        choices.add("周一");
                        choices.add("周二");
                        choices.add("周三");
                        choices.add("周四");
                        choices.add("周五");
                        choices.add("周六");
                        choices.add("周日");
                        Set initial = new HashSet();
                        for (int i = 1; i <= 7; i++) {
                            if (weekSel.contains(String.valueOf(i))) initial.add(Integer.valueOf(i - 1));
                        }
                        boolean shown = showModuleMultiChoiceDialog("选择周几", "可以多选", choices, initial, new Consumer() {
                            public void accept(Object value) {
                                weekSel.clear();
                                if (value instanceof Set) {
                                    Set chosen = (Set) value;
                                    for (Object o : chosen) {
                                        int i = -1;
                                        try {
                                            if (o instanceof Number) i = ((Number) o).intValue();
                                            else i = Integer.parseInt(String.valueOf(o));
                                        } catch (Throwable e) {
                                            arLog("ui.java", "pickWeek", 603, "索引解析失败 idx=" + o + " err=" + e);
                                        }
                                        if (i >= 0 && i < 7) weekSel.add(String.valueOf(i + 1));
                                    }
                                }
                                weekLabel.setText(arWeekText(weekSel));
                                arLog("ui.java", "pickWeek", 609, "days=" + weekSel);
                            }
                        });
                        if (!shown) {
                            toast("周几选择窗口没有打开");
                            arLog("ui.java", "pickWeek", 614, "showModuleMultiChoiceDialog 返回 false");
                        }
                    }
                });

                btnSave.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) {
                        int checked = rg.getCheckedRadioButtonId();
                        String mode = "day";
                        if (checked == idWeek) mode = "week";
                        else if (checked == idMonth) mode = "month";
                        else if (checked == idOnce) mode = "once";
                        StringBuilder weekCsv = new StringBuilder();
                        for (int i = 1; i <= 7; i++) {
                            if (!weekSel.contains(String.valueOf(i))) continue;
                            if (weekCsv.length() > 0) weekCsv.append(",");
                            weekCsv.append(i);
                        }
                        int hour = arParseBound(inputHour.getText().toString(), 0, 23);
                        int minute = arParseBound(inputMinute.getText().toString(), 0, 59);
                        String result = arSaveItem(isNew ? null : editId, inputContent.getText().toString(),
                            inputPath.getText().toString(), mode, hour, minute, weekCsv.toString(),
                            inputDays.getText().toString(), inputDate.getText().toString());
                        toast(result);
                        if (!"已保存".equals(result)) return;
                        arKick();
                        dialog.dismiss();
                        if (onDismiss != null) onDismiss.run();
                    }
                });
                if (deleteBtn != null) {
                    deleteBtn.setOnClickListener(new View.OnClickListener() {
                        public void onClick(View v) {
                            showModuleConfirmDialog("删除活动", "确定删除这条活动？还没发出去的提醒会一起去掉。", new Consumer() {
                                public void accept(Object confirmed) {
                                    if (!Boolean.TRUE.equals(confirmed)) return;
                                    arDeleteItem(editId);
                                    arKick();
                                    toast("已删除");
                                    dialog.dismiss();
                                    if (onDismiss != null) onDismiss.run();
                                }
                            });
                        }
                    });
                }
            } catch (Throwable e) {
                toast("活动编辑页打开失败");
                arLog("ui.java", "arShowEdit", 662, "err=" + e);
            }
        }
    });
}

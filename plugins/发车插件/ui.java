import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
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
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;

// 设置页：转发规则、抢单规则和收单配置。
String fcMapStr(Map m, String key) {
    if (m == null || key == null) return "";
    Object v = null;
    try {
        v = m.get(key);
    } catch (Throwable e) {
        return "";
    }
    if (v == null) return "";
    String s = String.valueOf(v).trim();
    if (s.length() == 0 || "null".equals(s)) return "";
    return s;
}

String fcShort(String s, int n) {
    if (s == null) return "";
    if (s.length() <= n) return s;
    return s.substring(0, n - 1) + "…";
}

String fcJoin(Set set) {
    if (set == null || set.isEmpty()) return "";
    StringBuilder sb = new StringBuilder();
    for (Object o : set) {
        if (o == null) continue;
        String s = String.valueOf(o).trim();
        if (s.length() == 0) continue;
        if (sb.length() > 0) sb.append(",");
        sb.append(s);
    }
    return sb.toString();
}

Set fcParseIds(String raw) {
    Set out = new LinkedHashSet();
    if (raw == null) return out;
    String s = raw.trim();
    if (s.length() == 0) return out;
    s = s.replace("，", ",").replace("；", ",").replace(";", ",").replace("\n", ",").replace("\r", ",");
    String[] parts = s.split(",");
    for (int i = 0; i < parts.length; i++) {
        String p = parts[i].trim();
        if (p.length() > 0) out.add(p);
    }
    return out;
}

// ==================== 设置界面 ====================

String fcDisplayName(String talker) {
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

void fcAddLabel(LinearLayout parent, Context ctx, String text) {
    TextView tv = new TextView(ctx);
    tv.setText(text);
    tv.setTextColor(Color.parseColor("#555555"));
    tv.setTextSize(13);
    tv.setPadding(10, 0, 0, 10);
    parent.addView(tv);
}

EditText fcCreateInput(Context ctx, String hint, String value, LinearLayout.LayoutParams params) {
    EditText et = new EditText(ctx);
    et.setHint(hint);
    if (value != null) et.setText(value);
    et.setInputType(InputType.TYPE_CLASS_TEXT);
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
    et.setLayoutParams(params);
    return et;
}

LinearLayout fcCreateCard(Context ctx) {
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

Button fcCreateButton(Context ctx, String text, String bgColor, String textColor) {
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

View fcCreateDivider(Context ctx) {
    View divider = new View(ctx);
    divider.setBackgroundColor(Color.parseColor("#F0F0F0"));
    divider.setLayoutParams(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 2));
    return divider;
}

void fcPickGroup(final EditText field, final String title) {
    toast("正在读取群列表");
    new Thread(new Runnable() {
        public void run() {
            final Map idByLabel = new HashMap();
            final List labels = new ArrayList();
            try {
                Object groups = getGroupListInfo();
                if (!(groups instanceof List)) {
                    fcLog("ui.java", "fcPickGroup", 169, "群列表类型异常 value=" + groups);
                } else {
                    List list = (List) groups;
                    for (int i = 0; i < list.size(); i++) {
                        Object item = list.get(i);
                        if (!(item instanceof Map)) continue;
                        Map m = (Map) item;
                        String roomId = fcMapStr(m, "roomId");
                        if (roomId.length() == 0) continue;
                        String name = fcMapStr(m, "displayName");
                        if (name.length() == 0) name = fcMapStr(m, "remarkName");
                        if (name.length() == 0) name = fcMapStr(m, "name");
                        if (name.length() == 0) name = roomId;
                        String label = name + " (" + roomId + ")";
                        idByLabel.put(label, roomId);
                        labels.add(label);
                    }
                    Collections.sort(labels);
                }
            } catch (Throwable e) {
                fcLog("ui.java", "fcPickGroup", 189, "err=" + e);
            }
            new Handler(Looper.getMainLooper()).post(new Runnable() {
                public void run() {
                    if (labels.isEmpty()) {
                        toast("没有读到群聊，请手动填写会话ID");
                        fcLog("ui.java", "fcPickGroup", 195, "群列表为空");
                        return;
                    }
                    boolean shown = showModuleChoiceDialog(title, "点选后填入会话ID", labels, new Consumer() {
                        public void accept(Object idx) {
                            int i = -1;
                            try {
                                if (idx instanceof Number) i = ((Number) idx).intValue();
                                else i = Integer.parseInt(String.valueOf(idx));
                            } catch (Throwable e) {
                                fcLog("ui.java", "fcPickGroup", 205, "索引解析失败 idx=" + idx + " err=" + e);
                            }
                            if (i < 0 || i >= labels.size()) return;
                            String label = String.valueOf(labels.get(i));
                            String roomId = String.valueOf(idByLabel.get(label));
                            field.setText(roomId);
                            fcLog("ui.java", "fcPickGroup", 211, "选中 " + roomId);
                        }
                    });
                    if (!shown) {
                        toast("群选择窗口没有打开");
                        fcLog("ui.java", "fcPickGroup", 216, "showModuleChoiceDialog 返回 false");
                    }
                }
            });
        }
    }).start();
}

void fcPickGrabRx(final String summary, final Consumer callback) {
    final List ids = fcGrabRxSorted();
    if (ids.isEmpty()) {
        toast("还没有提取正则，请先维护");
        fcLog("ui.java", "fcPickGrabRx", 228, "正则库为空");
        return;
    }
    final List labels = new ArrayList();
    for (int i = 0; i < ids.size(); i++) {
        labels.add(fcGrabRxChoiceLabel(String.valueOf(ids.get(i))));
    }
    String tip = summary == null || summary.length() == 0 ? "点选一条提取正则" : summary;
    boolean shown = showModuleChoiceDialog("选择提取正则", tip, labels, new Consumer() {
        public void accept(Object idx) {
            int i = -1;
            try {
                if (idx instanceof Number) i = ((Number) idx).intValue();
                else i = Integer.parseInt(String.valueOf(idx));
            } catch (Throwable e) {
                fcLog("ui.java", "fcPickGrabRx", 243, "索引解析失败 idx=" + idx + " err=" + e);
            }
            if (i < 0 || i >= ids.size()) return;
            String id = String.valueOf(ids.get(i));
            fcLog("ui.java", "fcPickGrabRx", 247, "选中 rx=" + id + " name=" + fcGrabRxName(id));
            if (callback != null) callback.accept(id);
        }
    });
    if (!shown) {
        toast("正则选择窗口没有打开");
        fcLog("ui.java", "fcPickGrabRx", 253, "showModuleChoiceDialog 返回 false");
    }
}

String fcGrabRxTag(TextView view) {
    if (view == null || view.getTag() == null) return "";
    String raw = String.valueOf(view.getTag()).trim();
    if ("null".equals(raw)) return "";
    return raw;
}

void fcGrabFillRxShow(TextView view, String rid, String rxRaw, String fallback) {
    if (view == null) return;
    String raw = fcGrabNormalizeRxRaw(rid, rxRaw);
    view.setTag(raw);
    view.setText(fcGrabRxShowText(rid, raw, fallback));
}

void fcPickGrabRxMulti(final String rid, final String currentRaw, final Consumer callback) {
    final List ids = fcGrabRxSorted();
    if (ids.isEmpty()) {
        toast("还没有提取正则，请先维护");
        fcLog("ui.java", "fcPickGrabRxMulti", 275, "正则库为空");
        return;
    }
    final List labels = new ArrayList();
    List cur = fcGrabSplitRx(currentRaw);
    Set initial = new HashSet();
    for (int i = 0; i < ids.size(); i++) {
        String id = String.valueOf(ids.get(i));
        labels.add(fcGrabRxChoiceLabel(id));
        if (cur.contains(id)) initial.add(Integer.valueOf(i));
    }
    boolean shown = showModuleMultiChoiceDialog("选择提取正则", "可多选。已选的保持顺序，新选的排在后面。全部取消则清空。", labels, initial, new Consumer() {
        public void accept(Object value) {
            Set chosen = value instanceof Set ? (Set) value : new HashSet();
            String raw = fcGrabMergeRxPick(rid, currentRaw, ids, chosen);
            fcLog("ui.java", "fcPickGrabRxMulti", 290, "rx=" + raw);
            if (callback != null) callback.accept(raw);
        }
    });
    if (!shown) {
        toast("正则选择窗口没有打开");
        fcLog("ui.java", "fcPickGrabRxMulti", 296, "showModuleMultiChoiceDialog 返回 false");
    }
}

void fcShowMain(final Context context, final String currentTalker) {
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
                tip.setText("来源里的文本/图片会转到目标。白名单留空表示所有人。图片可单独设置是否只转发包含二维码的图片。打开关键词后，不再转发每一张图片，只转发关键词之后的若干张。抢单规则打开后，用来源和白名单监听文本，按选中的提取正则在原会话回复；排除正则命中则不回复。提取正则在「维护提取正则」里单独保存，规则里选择用哪一条。改正则后，选过它的规则一起生效。成功回复达到抢回次数后停止，拨动开关会从 0 重新计数。漏抢填 4 时，每 4 次成功抢单里随机有 1 次晚 2 到 3 秒再发，其余马上发。测试页只在本地判断，不发送也不计数。配置了交单项目后，用户可以私聊发送交单。");
                tip.setTextColor(Color.parseColor("#777777"));
                tip.setTextSize(13);
                tip.setPadding(10, 0, 0, 20);
                layout.addView(tip);

                LinearLayout card = fcCreateCard(context);
                final LinearLayout list = new LinearLayout(context);
                list.setOrientation(LinearLayout.VERTICAL);
                card.addView(list);
                layout.addView(card);

                Button btnAdd = fcCreateButton(context, "新增转发规则", "#07C160", "#FFFFFF");
                LinearLayout.LayoutParams btnLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                btnLp.setMargins(0, 10, 0, 10);
                btnAdd.setLayoutParams(btnLp);
                layout.addView(btnAdd);

                TextView grabTitle = new TextView(context);
                grabTitle.setText("抢单配置");
                grabTitle.setTextColor(Color.parseColor("#333333"));
                grabTitle.setTextSize(15);
                grabTitle.setTypeface(Typeface.DEFAULT_BOLD);
                grabTitle.setPadding(10, 20, 0, 12);
                layout.addView(grabTitle);

                LinearLayout grabCard = fcCreateCard(context);
                final LinearLayout grabList = new LinearLayout(context);
                grabList.setOrientation(LinearLayout.VERTICAL);
                grabCard.addView(grabList);
                layout.addView(grabCard);

                final Button btnGrabAdd = fcCreateButton(context, "新增抢单规则", "#07C160", "#FFFFFF");
                LinearLayout.LayoutParams grabBtnLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                grabBtnLp.setMargins(0, 10, 0, 10);
                btnGrabAdd.setLayoutParams(grabBtnLp);
                layout.addView(btnGrabAdd);

                final Button btnGrabRx = fcCreateButton(context, "维护提取正则", "#576B95", "#FFFFFF");
                LinearLayout.LayoutParams grabRxLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                grabRxLp.setMargins(0, 0, 0, 10);
                btnGrabRx.setLayoutParams(grabRxLp);
                layout.addView(btnGrabRx);

                final Button btnGrabTest = fcCreateButton(context, "测试抢单", "#576B95", "#FFFFFF");
                LinearLayout.LayoutParams grabTestLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                grabTestLp.setMargins(0, 0, 0, 10);
                btnGrabTest.setLayoutParams(grabTestLp);
                layout.addView(btnGrabTest);

                TextView soTitle = new TextView(context);
                soTitle.setText("收单配置");
                soTitle.setTextColor(Color.parseColor("#333333"));
                soTitle.setTextSize(15);
                soTitle.setTypeface(Typeface.DEFAULT_BOLD);
                soTitle.setPadding(10, 20, 0, 12);
                layout.addView(soTitle);

                LinearLayout soCard = fcCreateCard(context);
                final LinearLayout soList = new LinearLayout(context);
                soList.setOrientation(LinearLayout.VERTICAL);
                soCard.addView(soList);
                layout.addView(soCard);

                Button btnSoAdd = fcCreateButton(context, "新增交单项目", "#07C160", "#FFFFFF");
                LinearLayout.LayoutParams soBtnLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                soBtnLp.setMargins(0, 10, 0, 10);
                btnSoAdd.setLayoutParams(soBtnLp);
                layout.addView(btnSoAdd);

                final Runnable refresh = new Runnable() {
                    public void run() {
                        list.removeAllViews();
                        Set ids = fcRuleIds();
                        if (ids.isEmpty()) {
                            TextView empty = new TextView(context);
                            empty.setText("暂无转发规则");
                            empty.setTextColor(Color.parseColor("#CCCCCC"));
                            empty.setTextSize(14);
                            empty.setPadding(0, 20, 0, 20);
                            empty.setGravity(Gravity.CENTER);
                            list.addView(empty);
                            return;
                        }
                        List sorted = new ArrayList(ids);
                        Collections.sort(sorted);
                        for (int i = 0; i < sorted.size(); i++) {
                            final String rid = String.valueOf(sorted.get(i));
                            String srcName = fcShort(fcDisplayName(fcSource(rid)), 8);
                            String tgtName = fcShort(fcDisplayName(fcTarget(rid)), 8);
                            Set wl = fcWhitelist(rid);
                            String wlLabel = wl.isEmpty() ? "全部" : wl.size() + "人";
                            String mode = fcType(rid);
                            String extra = "";
                            if (fcQrOnly(rid)) extra = " 只含二维码";
                            if (fcKwOn(rid)) extra = extra + " 关键词" + fcKwCount(rid);

                            LinearLayout row = new LinearLayout(context);
                            row.setOrientation(LinearLayout.HORIZONTAL);
                            row.setGravity(Gravity.CENTER_VERTICAL);
                            row.setPadding(0, 18, 0, 18);

                            final Switch sw = new Switch(context);
                            sw.setChecked(fcEnabled(rid));
                            sw.setTag(rid);
                            sw.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
                                public void onCheckedChanged(CompoundButton button, boolean checked) {
                                    String id = String.valueOf(button.getTag());
                                    fcSetEnabled(id, checked);
                                    fcLog("ui.java", "ruleSwitch", 454, "rid=" + id + " enabled=" + checked);
                                }
                            });
                            row.addView(sw);

                            TextView info = new TextView(context);
                            info.setText(srcName + " → " + tgtName + " [" + wlLabel + "] " + fcTypeLabel(mode) + extra);
                            info.setTextColor(Color.parseColor("#333333"));
                            info.setTextSize(13);
                            info.setPadding(20, 0, 0, 0);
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
                            info.setTag(rid);
                            info.setOnClickListener(new View.OnClickListener() {
                                public void onClick(View v) {
                                    fcShowEdit(context, String.valueOf(v.getTag()), currentTalker, self);
                                }
                            });
                            arrow.setTag(rid);
                            arrow.setOnClickListener(new View.OnClickListener() {
                                public void onClick(View v) {
                                    fcShowEdit(context, String.valueOf(v.getTag()), currentTalker, self);
                                }
                            });
                            list.addView(row);
                            list.addView(fcCreateDivider(context));
                        }
                    }
                };
                refresh.run();

                final Runnable refreshGrab = new Runnable() {
                    public void run() {
                        if (fcGrabUiRefreshing) return;
                        fcGrabUiRefreshing = true;
                        try {
                        final Runnable self = this;
                        grabList.removeAllViews();
                        Set grabIds = fcGrabIds();
                        if (grabIds.isEmpty()) {
                            TextView empty = new TextView(context);
                            empty.setText("暂无抢单规则");
                            empty.setTextColor(Color.parseColor("#CCCCCC"));
                            empty.setTextSize(14);
                            empty.setPadding(0, 20, 0, 20);
                            empty.setGravity(Gravity.CENTER);
                            grabList.addView(empty);
                            return;
                        }
                        List grabSorted = new ArrayList(grabIds);
                        Collections.sort(grabSorted);
                        for (int i = 0; i < grabSorted.size(); i++) {
                            final String rid = String.valueOf(grabSorted.get(i));
                            String srcName = fcShort(fcDisplayName(fcGrabSource(rid)), 8);
                            Set wl = fcGrabWhitelist(rid);
                            String wlLabel = wl.isEmpty() ? "全部" : wl.size() + "人";
                            String rx = fcGrabRegexLabel(rid);
                            int used = fcGrabUsed(rid);
                            int times = fcGrabTimes(rid);
                            String extra = used + "/" + times;
                            if (fcGrabEnabled(rid) && used >= times) extra = extra + " 已停";
                            if (fcGrabAmtOn(rid)) extra = extra + " >" + fcShort(fcGrabAmtMinRaw(rid), 8);
                            if (fcGrabReplyFixed(rid)) extra = extra + " 回" + fcShort(fcGrabReplyRaw(rid), 4);
                            if (fcGrabExclude(rid).trim().length() > 0) extra = extra + " 排除";
                            int leakEvery = fcGrabLeakEvery(rid);
                            if (leakEvery > 0) extra = extra + " 晚1/" + leakEvery;

                            LinearLayout row = new LinearLayout(context);
                            row.setOrientation(LinearLayout.HORIZONTAL);
                            row.setGravity(Gravity.CENTER_VERTICAL);
                            row.setPadding(0, 18, 0, 18);

                            final Switch sw = new Switch(context);
                            sw.setChecked(fcGrabEnabled(rid));
                            sw.setTag(rid);
                            sw.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
                                public void onCheckedChanged(CompoundButton button, boolean checked) {
                                    if (fcGrabUiRefreshing) return;
                                    String id = String.valueOf(button.getTag());
                                    fcGrabSetEnabled(id, checked);
                                    self.run();
                                }
                            });
                            row.addView(sw);

                            TextView info = new TextView(context);
                            info.setText(srcName + " " + extra + " [" + wlLabel + "] " + fcShort(rx, 28));
                            info.setTextColor(Color.parseColor("#333333"));
                            info.setTextSize(13);
                            info.setPadding(20, 0, 0, 0);
                            info.setSingleLine(true);
                            info.setLayoutParams(new LinearLayout.LayoutParams(
                                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.0f));
                            row.addView(info);

                            TextView arrow = new TextView(context);
                            arrow.setText(">");
                            arrow.setTextColor(Color.parseColor("#CCCCCC"));
                            arrow.setTextSize(16);
                            row.addView(arrow);

                            info.setTag(rid);
                            info.setOnClickListener(new View.OnClickListener() {
                                public void onClick(View v) {
                                    fcShowGrabEdit(context, String.valueOf(v.getTag()), currentTalker, self);
                                }
                            });
                            arrow.setTag(rid);
                            arrow.setOnClickListener(new View.OnClickListener() {
                                public void onClick(View v) {
                                    fcShowGrabEdit(context, String.valueOf(v.getTag()), currentTalker, self);
                                }
                            });
                            grabList.addView(row);
                            grabList.addView(fcCreateDivider(context));
                        }
                        } finally {
                            fcGrabUiRefreshing = false;
                        }
                    }
                };
                refreshGrab.run();

                final Runnable refreshSo = new Runnable() {
                    public void run() {
                        soList.removeAllViews();
                        List ids = fcSoSortedIds();
                        if (ids.isEmpty()) {
                            TextView empty = new TextView(context);
                            empty.setText("暂无交单项目");
                            empty.setTextColor(Color.parseColor("#CCCCCC"));
                            empty.setTextSize(14);
                            empty.setPadding(0, 20, 0, 20);
                            empty.setGravity(Gravity.CENTER);
                            soList.addView(empty);
                            return;
                        }
                        for (int i = 0; i < ids.size(); i++) {
                            final String pid = String.valueOf(ids.get(i));
                            LinearLayout row = new LinearLayout(context);
                            row.setOrientation(LinearLayout.HORIZONTAL);
                            row.setGravity(Gravity.CENTER_VERTICAL);
                            row.setPadding(0, 18, 0, 18);
                            final Switch sw = new Switch(context);
                            sw.setChecked(fcSoOn(pid));
                            sw.setTag(pid);
                            sw.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
                                public void onCheckedChanged(CompoundButton button, boolean checked) {
                                    fcSoSetOn(String.valueOf(button.getTag()), checked);
                                }
                            });
                            row.addView(sw);
                            TextView info = new TextView(context);
                            info.setText(fcSoProjectLine(pid));
                            info.setTextColor(Color.parseColor("#333333"));
                            info.setTextSize(14);
                            info.setPadding(20, 0, 0, 0);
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
                            info.setTag(pid);
                            info.setOnClickListener(new View.OnClickListener() {
                                public void onClick(View v) {
                                    fcShowSoEdit(context, String.valueOf(v.getTag()), self);
                                }
                            });
                            arrow.setTag(pid);
                            arrow.setOnClickListener(new View.OnClickListener() {
                                public void onClick(View v) {
                                    fcShowSoEdit(context, String.valueOf(v.getTag()), self);
                                }
                            });
                            soList.addView(row);
                            soList.addView(fcCreateDivider(context));
                        }
                    }
                };
                refreshSo.run();

                AlertDialog.Builder builder = new AlertDialog.Builder(context);
                TextView titleView = new TextView(context);
                titleView.setText("发车插件");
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

                btnAdd.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) {
                        fcShowEdit(context, null, currentTalker, refresh);
                    }
                });
                btnGrabAdd.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) {
                        fcShowGrabEdit(context, null, currentTalker, refreshGrab);
                    }
                });
                btnGrabRx.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) {
                        fcShowGrabRxList(context, refreshGrab);
                    }
                });
                btnGrabTest.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) {
                        fcShowGrabTest(context, "(?m)^(\\d+)[\\s\\u3000]*东航", "作废", false, "", false, "1", null);
                    }
                });
                btnSoAdd.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) {
                        fcShowSoEdit(context, null, refreshSo);
                    }
                });
            } catch (Throwable e) {
                toast("设置页打开失败");
                fcLog("ui.java", "fcShowMain", 691, "err=" + e);
            }
        }
    });
}

void fcShowEdit(final Context context, final String editRuleId, final String currentTalker, final Runnable onDismiss) {
    new Handler(Looper.getMainLooper()).post(new Runnable() {
        public void run() {
            try {
                boolean isNew = (editRuleId == null || editRuleId.length() == 0);
                String dialogTitle = isNew ? "新增转发规则" : "编辑转发规则 #" + editRuleId;

                String existSrc = "";
                String existTarget = "";
                String existWl = "";
                String existType = "all";
                boolean existQr = false;
                boolean existKwOn = false;
                String existKw = "";
                String existKwWl = "";
                String existKwN = "1";
                if (!isNew) {
                    existSrc = fcSource(editRuleId);
                    existTarget = fcTarget(editRuleId);
                    existWl = fcJoin(fcWhitelist(editRuleId));
                    existType = fcType(editRuleId);
                    existQr = fcQrOnly(editRuleId);
                    existKwOn = fcKwOn(editRuleId);
                    existKw = fcKeyword(editRuleId);
                    existKwWl = fcJoin(fcKwWhitelist(editRuleId));
                    existKwN = String.valueOf(fcKwCount(editRuleId));
                }
                String defaultSrc = existSrc;
                if (isNew && currentTalker != null && currentTalker.trim().length() > 0) {
                    defaultSrc = currentTalker.trim();
                }

                ScrollView scroll = new ScrollView(context);
                GradientDrawable rootBg = new GradientDrawable();
                rootBg.setColor(Color.parseColor("#F2F2F2"));
                rootBg.setCornerRadius(30);
                scroll.setBackgroundDrawable(rootBg);

                LinearLayout layout = new LinearLayout(context);
                layout.setOrientation(LinearLayout.VERTICAL);
                layout.setPadding(60, 40, 60, 40);
                scroll.addView(layout);

                LinearLayout card = fcCreateCard(context);
                LinearLayout.LayoutParams inputParams = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                inputParams.setMargins(0, 0, 0, 25);
                LinearLayout.LayoutParams etWeight = new LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.0f);
                LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                rowLp.setMargins(0, 0, 0, 25);

                fcAddLabel(card, context, "来源会话ID");
                LinearLayout srcRow = new LinearLayout(context);
                srcRow.setOrientation(LinearLayout.HORIZONTAL);
                srcRow.setLayoutParams(rowLp);
                final EditText inputSrc = fcCreateInput(context, "xxx@chatroom 或 wxid", defaultSrc, etWeight);
                srcRow.addView(inputSrc);
                Button btnSrc = fcCreateButton(context, "选群", "#576B95", "#FFFFFF");
                srcRow.addView(btnSrc);
                card.addView(srcRow);

                fcAddLabel(card, context, "转发白名单（发送者 wxid，逗号分隔，留空=全部）");
                final EditText inputWl = fcCreateInput(context, "wxid_aaa,wxid_bbb", existWl, inputParams);
                card.addView(inputWl);

                fcAddLabel(card, context, "目标会话ID");
                LinearLayout tgtRow = new LinearLayout(context);
                tgtRow.setOrientation(LinearLayout.HORIZONTAL);
                tgtRow.setLayoutParams(rowLp);
                final EditText inputTarget = fcCreateInput(context, "转发到这个会话", existTarget, etWeight);
                tgtRow.addView(inputTarget);
                Button btnTgt = fcCreateButton(context, "选群", "#576B95", "#FFFFFF");
                tgtRow.addView(btnTgt);
                card.addView(tgtRow);

                fcAddLabel(card, context, "转发类型");
                final int idAll = View.generateViewId();
                final int idText = View.generateViewId();
                final int idImage = View.generateViewId();
                final RadioGroup rg = new RadioGroup(context);
                rg.setOrientation(RadioGroup.VERTICAL);
                RadioButton rbAll = new RadioButton(context);
                rbAll.setId(idAll);
                rbAll.setText("全部（文本和图片）");
                rbAll.setTextColor(Color.parseColor("#555555"));
                rbAll.setTextSize(14);
                rg.addView(rbAll);
                RadioButton rbText = new RadioButton(context);
                rbText.setId(idText);
                rbText.setText("只转发文本");
                rbText.setTextColor(Color.parseColor("#555555"));
                rbText.setTextSize(14);
                rg.addView(rbText);
                RadioButton rbImage = new RadioButton(context);
                rbImage.setId(idImage);
                rbImage.setText("只转发图片");
                rbImage.setTextColor(Color.parseColor("#555555"));
                rbImage.setTextSize(14);
                rg.addView(rbImage);
                if ("text".equals(existType)) rg.check(idText);
                else if ("image".equals(existType)) rg.check(idImage);
                else rg.check(idAll);
                card.addView(rg);

                final Switch swQr = new Switch(context);
                swQr.setText("只转发包含二维码的图片 ");
                swQr.setTextColor(Color.parseColor("#555555"));
                swQr.setTextSize(14);
                swQr.setPadding(0, 16, 0, 8);
                swQr.setChecked(existQr);
                card.addView(swQr);
                fcAddLabel(card, context, "打开后，要转发的图片必须包含二维码。关键词之后的图片也一样。");

                final Switch swKw = new Switch(context);
                swKw.setText("关键词后转发图片 ");
                swKw.setTextColor(Color.parseColor("#555555"));
                swKw.setTextSize(14);
                swKw.setPadding(0, 16, 0, 8);
                swKw.setChecked(existKwOn);
                card.addView(swKw);
                fcAddLabel(card, context, "打开后，这条规则不再转发每一张图片。自己或名单里的人发送关键词后，只转发后面其他人发来的若干张。打开二维码开关时，没有二维码的不占用条数。");

                fcAddLabel(card, context, "关键词（整句匹配）");
                final EditText inputKw = fcCreateInput(context, "例如 发车", existKw, inputParams);
                card.addView(inputKw);

                fcAddLabel(card, context, "触发人（wxid，逗号分隔，留空=只有自己）");
                final EditText inputKwWl = fcCreateInput(context, "wxid_aaa,wxid_bbb", existKwWl, inputParams);
                card.addView(inputKwWl);

                fcAddLabel(card, context, "关键词之后转发几条图片（默认 1，最多 20）");
                final EditText inputKwN = fcCreateInput(context, "1", existKwN, inputParams);
                inputKwN.setInputType(InputType.TYPE_CLASS_NUMBER);
                card.addView(inputKwN);

                Button btnSave = fcCreateButton(context, "保存", "#07C160", "#FFFFFF");
                LinearLayout.LayoutParams btnLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                btnLp.setMargins(0, 10, 0, 15);
                btnSave.setLayoutParams(btnLp);
                card.addView(btnSave);

                final Button btnDelete;
                if (!isNew) {
                    btnDelete = fcCreateButton(context, "删除此规则", "#FA5151", "#FFFFFF");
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
                titleView.setTypeface(Typeface.DEFAULT_BOLD);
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

                btnSrc.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) {
                        fcPickGroup(inputSrc, "选择来源群");
                    }
                });
                btnTgt.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) {
                        fcPickGroup(inputTarget, "选择目标群");
                    }
                });

                btnSave.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) {
                        String src = inputSrc.getText().toString().trim();
                        String target = inputTarget.getText().toString().trim();
                        if (src.length() == 0) {
                            toast("来源不能为空");
                            return;
                        }
                        if (target.length() == 0) {
                            toast("目标不能为空");
                            return;
                        }
                        if (src.equals(target)) {
                            toast("来源和目标不能相同");
                            return;
                        }
                        Set wl = fcParseIds(inputWl.getText().toString());
                        String mode = "all";
                        int checked = rg.getCheckedRadioButtonId();
                        if (checked == idText) mode = "text";
                        else if (checked == idImage) mode = "image";
                        boolean qrOnly = swQr.isChecked();
                        boolean kwOn = swKw.isChecked();
                        String keyword = inputKw.getText().toString().trim();
                        if (kwOn && keyword.length() == 0) {
                            toast("请填写关键词");
                            return;
                        }
                        Set kwWl = fcParseIds(inputKwWl.getText().toString());
                        int kwCount = fcParseKwCount(inputKwN.getText().toString());
                        String result = fcSaveRule(isNew ? null : editRuleId, src, target, wl, mode, qrOnly, kwOn, keyword, kwWl, kwCount);
                        toast(result);
                        dialog.dismiss();
                    }
                });

                if (btnDelete != null) {
                    btnDelete.setOnClickListener(new View.OnClickListener() {
                        public void onClick(View v) {
                            showModuleConfirmDialog("删除规则", "确定删除转发规则 #" + editRuleId + "？", new Consumer() {
                                public void accept(Object confirmed) {
                                    if (!Boolean.TRUE.equals(confirmed)) return;
                                    fcDeleteRule(editRuleId);
                                    toast("已删除转发规则 #" + editRuleId);
                                    dialog.dismiss();
                                }
                            });
                        }
                    });
                }
            } catch (Throwable e) {
                toast("规则编辑页打开失败");
                fcLog("ui.java", "fcShowEdit", 933, "err=" + e);
            }
        }
    });
}

void fcShowSoEdit(final Context context, final String editPid, final Runnable onDismiss) {
    new Handler(Looper.getMainLooper()).post(new Runnable() {
        public void run() {
            try {
                boolean isNew = (editPid == null || editPid.length() == 0);
                ScrollView scroll = new ScrollView(context);
                GradientDrawable rootBg = new GradientDrawable();
                rootBg.setColor(Color.parseColor("#F2F2F2"));
                rootBg.setCornerRadius(30);
                scroll.setBackgroundDrawable(rootBg);
                LinearLayout layout = new LinearLayout(context);
                layout.setOrientation(LinearLayout.VERTICAL);
                layout.setPadding(60, 40, 60, 40);
                scroll.addView(layout);
                LinearLayout card = fcCreateCard(context);
                LinearLayout.LayoutParams inputParams = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                inputParams.setMargins(0, 0, 0, 25);
                fcAddLabel(card, context, "日期");
                String today = "";
                try {
                    today = new SimpleDateFormat("yy-MM-dd").format(new Date());
                } catch (Throwable e) {}
                final EditText inputDate = fcCreateInput(context, "例如 26-10-06", isNew ? today : fcSoShortDate(fcSoDate(editPid)), inputParams);
                card.addView(inputDate);
                fcAddLabel(card, context, "项目名");
                final EditText inputName = fcCreateInput(context, "项目名称", isNew ? "" : fcSoNameOf(editPid), inputParams);
                card.addView(inputName);
                final Switch swQty = new Switch(context);
                swQty.setText("交单数量 ");
                swQty.setTextColor(Color.parseColor("#555555"));
                swQty.setTextSize(14);
                swQty.setChecked(isNew || fcSoQtyOn(editPid));
                card.addView(swQty);
                final Switch swAmt = new Switch(context);
                swAmt.setText("交单金额 ");
                swAmt.setTextColor(Color.parseColor("#555555"));
                swAmt.setTextSize(14);
                swAmt.setChecked(!isNew && fcSoAmtOn(editPid));
                card.addView(swAmt);
                fcAddLabel(card, context, "数量和金额可以同时开启。交单金额是每一单本金，例如 123+24.5，小数最多两位。");
                final Switch swOn = new Switch(context);
                swOn.setText("开启收单 ");
                swOn.setTextColor(Color.parseColor("#555555"));
                swOn.setTextSize(14);
                swOn.setChecked(!isNew && fcSoOn(editPid));
                card.addView(swOn);
                fcAddLabel(card, context, "关闭后不能新交单，也不能修改。");
                layout.addView(card);

                Button btnSave = fcCreateButton(context, "保存", "#07C160", "#FFFFFF");
                LinearLayout.LayoutParams btnLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                btnLp.setMargins(0, 10, 0, 10);
                btnSave.setLayoutParams(btnLp);
                layout.addView(btnSave);
                Button btnDelete = null;
                if (!isNew) {
                    btnDelete = fcCreateButton(context, "删除", "#FA5151", "#FFFFFF");
                    LinearLayout.LayoutParams delLp = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                    delLp.setMargins(0, 10, 0, 10);
                    btnDelete.setLayoutParams(delLp);
                    layout.addView(btnDelete);
                }
                final Button deleteBtn = btnDelete;

                AlertDialog.Builder builder = new AlertDialog.Builder(context);
                TextView titleView = new TextView(context);
                titleView.setText(isNew ? "新增交单项目" : "编辑交单项目 #" + editPid);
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

                btnSave.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) {
                        String result = fcSoSaveProject(isNew ? null : editPid,
                            inputDate.getText().toString(), inputName.getText().toString(), swOn.isChecked(),
                            swQty.isChecked(), swAmt.isChecked(), !isNew && fcSoImgOn(editPid));
                        toast(result);
                        if (result.startsWith("请")) return;
                        dialog.dismiss();
                        if (onDismiss != null) onDismiss.run();
                    }
                });
                if (deleteBtn != null) {
                    deleteBtn.setOnClickListener(new View.OnClickListener() {
                        public void onClick(View v) {
                            showModuleConfirmDialog("删除项目", "确定删除交单项目 #" + editPid + "？已交记录会一起删除。", new Consumer() {
                                public void accept(Object confirmed) {
                                    if (!Boolean.TRUE.equals(confirmed)) return;
                                    fcSoDeleteProject(editPid);
                                    toast("已删除交单项目 #" + editPid);
                                    dialog.dismiss();
                                    if (onDismiss != null) onDismiss.run();
                                }
                            });
                        }
                    });
                }
            } catch (Throwable e) {
                toast("交单项目页打开失败");
                fcLog("ui.java", "fcShowSoEdit", 1054, "err=" + e);
            }
        }
    });
}

void fcShowGrabRxList(final Context context, final Runnable onDismiss) {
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
                tip.setText("每条有名称和表达式。抢单规则里选择用哪一条。修改后，已经选中它的规则一起生效。");
                tip.setTextColor(Color.parseColor("#777777"));
                tip.setTextSize(13);
                tip.setPadding(10, 0, 0, 20);
                layout.addView(tip);

                LinearLayout card = fcCreateCard(context);
                final LinearLayout list = new LinearLayout(context);
                list.setOrientation(LinearLayout.VERTICAL);
                card.addView(list);
                layout.addView(card);

                Button btnAdd = fcCreateButton(context, "新增提取正则", "#07C160", "#FFFFFF");
                LinearLayout.LayoutParams btnLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                btnLp.setMargins(0, 10, 0, 10);
                btnAdd.setLayoutParams(btnLp);
                layout.addView(btnAdd);

                final Runnable refresh = new Runnable() {
                    public void run() {
                        final Runnable self = this;
                        list.removeAllViews();
                        List ids = fcGrabRxSorted();
                        if (ids.isEmpty()) {
                            TextView empty = new TextView(context);
                            empty.setText("暂无提取正则");
                            empty.setTextColor(Color.parseColor("#CCCCCC"));
                            empty.setTextSize(14);
                            empty.setPadding(0, 20, 0, 20);
                            empty.setGravity(Gravity.CENTER);
                            list.addView(empty);
                            return;
                        }
                        for (int i = 0; i < ids.size(); i++) {
                            final String id = String.valueOf(ids.get(i));
                            LinearLayout row = new LinearLayout(context);
                            row.setOrientation(LinearLayout.HORIZONTAL);
                            row.setGravity(Gravity.CENTER_VERTICAL);
                            row.setPadding(0, 18, 0, 18);
                            TextView info = new TextView(context);
                            info.setText(fcGrabRxChoiceLabel(id));
                            info.setTextColor(Color.parseColor("#333333"));
                            info.setTextSize(13);
                            info.setSingleLine(true);
                            info.setLayoutParams(new LinearLayout.LayoutParams(
                                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.0f));
                            row.addView(info);
                            TextView arrow = new TextView(context);
                            arrow.setText(">");
                            arrow.setTextColor(Color.parseColor("#CCCCCC"));
                            arrow.setTextSize(16);
                            row.addView(arrow);
                            info.setTag(id);
                            info.setOnClickListener(new View.OnClickListener() {
                                public void onClick(View v) {
                                    fcShowGrabRxEdit(context, String.valueOf(v.getTag()), self);
                                }
                            });
                            arrow.setTag(id);
                            arrow.setOnClickListener(new View.OnClickListener() {
                                public void onClick(View v) {
                                    fcShowGrabRxEdit(context, String.valueOf(v.getTag()), self);
                                }
                            });
                            list.addView(row);
                            list.addView(fcCreateDivider(context));
                        }
                    }
                };
                refresh.run();

                AlertDialog.Builder builder = new AlertDialog.Builder(context);
                TextView titleView = new TextView(context);
                titleView.setText("提取正则");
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
                dialog.setOnDismissListener(new android.content.DialogInterface.OnDismissListener() {
                    public void onDismiss(android.content.DialogInterface d) {
                        if (onDismiss != null) onDismiss.run();
                    }
                });
                btnAdd.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) {
                        fcShowGrabRxEdit(context, null, refresh);
                    }
                });
            } catch (Throwable e) {
                toast("提取正则页打开失败");
                fcLog("ui.java", "fcShowGrabRxList", 1173, "err=" + e);
            }
        }
    });
}

void fcShowGrabRxEdit(final Context context, final String editRxId, final Runnable onDismiss) {
    new Handler(Looper.getMainLooper()).post(new Runnable() {
        public void run() {
            try {
                boolean isNew = (editRxId == null || editRxId.length() == 0);
                String existName = "";
                String existPat = "";
                if (!isNew) {
                    existName = fcGrabRxName(editRxId);
                    existPat = fcGrabRxPat(editRxId);
                }
                ScrollView scroll = new ScrollView(context);
                GradientDrawable rootBg = new GradientDrawable();
                rootBg.setColor(Color.parseColor("#F2F2F2"));
                rootBg.setCornerRadius(30);
                scroll.setBackgroundDrawable(rootBg);

                LinearLayout layout = new LinearLayout(context);
                layout.setOrientation(LinearLayout.VERTICAL);
                layout.setPadding(60, 40, 60, 40);
                scroll.addView(layout);

                LinearLayout card = fcCreateCard(context);
                LinearLayout.LayoutParams inputParams = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                inputParams.setMargins(0, 0, 0, 25);
                LinearLayout.LayoutParams btnLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                btnLp.setMargins(0, 10, 0, 15);

                fcAddLabel(card, context, "名称（最多 20 个字，只在选择列表里区分。选中后规则显示表达式）");
                final EditText inputName = fcCreateInput(context, "例如 东航", existName, inputParams);
                card.addView(inputName);

                fcAddLabel(card, context, "表达式（用来判断是否命中。关闭固定回复时，提取结果就是回复）");
                final EditText inputPat = fcCreateInput(context, "(?m)^(\\d+)[\\s\\u3000]*东航", existPat, inputParams);
                inputPat.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
                inputPat.setSingleLine(false);
                inputPat.setMinLines(3);
                inputPat.setMaxLines(6);
                inputPat.setHorizontallyScrolling(false);
                card.addView(inputPat);
                fcAddLabel(card, context, "25东航、25 东航、25　东航都能命中。正则：(?m)^(\\d+)[\\s\\u3000]*东航。没有「东航」不会匹配。优先使用第一个有内容的捕获组。");

                Button btnSave = fcCreateButton(context, "保存", "#07C160", "#FFFFFF");
                btnSave.setLayoutParams(btnLp);
                card.addView(btnSave);
                final Button btnDelete;
                if (!isNew) {
                    btnDelete = fcCreateButton(context, "删除此正则", "#FA5151", "#FFFFFF");
                    btnDelete.setLayoutParams(btnLp);
                    card.addView(btnDelete);
                } else {
                    btnDelete = null;
                }
                layout.addView(card);

                AlertDialog.Builder builder = new AlertDialog.Builder(context);
                TextView titleView = new TextView(context);
                titleView.setText(isNew ? "新增提取正则" : "编辑提取正则 #" + editRxId);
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
                dialog.setOnDismissListener(new android.content.DialogInterface.OnDismissListener() {
                    public void onDismiss(android.content.DialogInterface d) {
                        if (onDismiss != null) onDismiss.run();
                    }
                });
                btnSave.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) {
                        String result = fcGrabRxSave(isNew ? null : editRxId, inputName.getText().toString(), inputPat.getText().toString());
                        toast(result);
                        if (result == null || !result.startsWith("已")) return;
                        dialog.dismiss();
                    }
                });
                if (btnDelete != null) {
                    btnDelete.setOnClickListener(new View.OnClickListener() {
                        public void onClick(View v) {
                            int used = fcGrabRxUseCount(editRxId);
                            String name = fcGrabRxName(editRxId).trim();
                            if (name.length() == 0) name = "正则#" + editRxId;
                            String msg = "确定删除「" + name + "」？";
                            if (used > 0) msg = msg + "有 " + used + " 条抢单规则正在用它。删除后这些规则仍用现在的内容，但不再跟随修改。";
                            showModuleConfirmDialog("删除正则", msg, new Consumer() {
                                public void accept(Object confirmed) {
                                    if (!Boolean.TRUE.equals(confirmed)) return;
                                    fcGrabRxDelete(editRxId);
                                    toast("已删除提取正则 #" + editRxId);
                                    dialog.dismiss();
                                }
                            });
                        }
                    });
                }
            } catch (Throwable e) {
                toast("提取正则编辑页打开失败");
                fcLog("ui.java", "fcShowGrabRxEdit", 1283, "err=" + e);
            }
        }
    });
}

void fcShowGrabEdit(final Context context, final String editRuleId, final String currentTalker, final Runnable onDismiss) {
    new Handler(Looper.getMainLooper()).post(new Runnable() {
        public void run() {
            try {
                boolean isNew = (editRuleId == null || editRuleId.length() == 0);
                String dialogTitle = isNew ? "新增抢单规则" : "编辑抢单规则 #" + editRuleId;
                String existSrc = "";
                String existWl = "";
                String existRegex = "";
                String existRxRaw = "";
                String existExclude = "作废";
                String existTimes = "1";
                String existLeak = "0";
                boolean existAmt = false;
                String existMin = "";
                boolean existReplyFixed = false;
                String existReply = "1";
                if (!isNew) {
                    existSrc = fcGrabSource(editRuleId);
                    existWl = fcJoin(fcGrabWhitelist(editRuleId));
                    existRxRaw = fcGrabNormalizeRxRaw(editRuleId, fcGrabRuleRxRaw(editRuleId));
                    existRegex = existRxRaw.length() > 0 ? "" : fcGrabStoredRegex(editRuleId);
                    existExclude = fcGrabExclude(editRuleId);
                    existTimes = String.valueOf(fcGrabTimes(editRuleId));
                    existLeak = String.valueOf(fcGrabLeakEvery(editRuleId));
                    existAmt = fcGrabAmtOn(editRuleId);
                    existMin = fcGrabAmtMinRaw(editRuleId);
                    existReplyFixed = fcGrabReplyFixed(editRuleId);
                    existReply = fcGrabReplyRaw(editRuleId);
                }
                String defaultSrc = existSrc;
                if (isNew && currentTalker != null && currentTalker.trim().length() > 0) {
                    defaultSrc = currentTalker.trim();
                }

                ScrollView scroll = new ScrollView(context);
                GradientDrawable rootBg = new GradientDrawable();
                rootBg.setColor(Color.parseColor("#F2F2F2"));
                rootBg.setCornerRadius(30);
                scroll.setBackgroundDrawable(rootBg);

                LinearLayout layout = new LinearLayout(context);
                layout.setOrientation(LinearLayout.VERTICAL);
                layout.setPadding(60, 40, 60, 40);
                scroll.addView(layout);

                LinearLayout card = fcCreateCard(context);
                LinearLayout.LayoutParams inputParams = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                inputParams.setMargins(0, 0, 0, 25);
                LinearLayout.LayoutParams etWeight = new LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.0f);
                LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                rowLp.setMargins(0, 0, 0, 25);

                fcAddLabel(card, context, "来源会话ID");
                LinearLayout srcRow = new LinearLayout(context);
                srcRow.setOrientation(LinearLayout.HORIZONTAL);
                srcRow.setLayoutParams(rowLp);
                final EditText inputSrc = fcCreateInput(context, "xxx@chatroom 或 wxid", defaultSrc, etWeight);
                srcRow.addView(inputSrc);
                Button btnSrc = fcCreateButton(context, "选群", "#576B95", "#FFFFFF");
                srcRow.addView(btnSrc);
                card.addView(srcRow);

                fcAddLabel(card, context, "白名单（发送者 wxid，逗号分隔，留空=全部）");
                final EditText inputWl = fcCreateInput(context, "wxid_aaa,wxid_bbb", existWl, inputParams);
                card.addView(inputWl);

                fcAddLabel(card, context, "提取正则（可多选，按显示顺序匹配，命中一条就停。关闭固定回复时，提取结果就是回复）");
                final TextView rxShow = new TextView(context);
                rxShow.setTextColor(Color.parseColor("#333333"));
                rxShow.setTextSize(14);
                rxShow.setPadding(40, 35, 40, 35);
                rxShow.setTextIsSelectable(true);
                GradientDrawable rxBg = new GradientDrawable();
                rxBg.setColor(Color.WHITE);
                rxBg.setCornerRadius(20);
                rxBg.setStroke(2, Color.parseColor("#E5E5E5"));
                rxShow.setBackgroundDrawable(rxBg);
                rxShow.setLayoutParams(inputParams);
                fcGrabFillRxShow(rxShow, editRuleId, existRxRaw, existRegex);
                card.addView(rxShow);

                LinearLayout rxBtns = new LinearLayout(context);
                rxBtns.setOrientation(LinearLayout.HORIZONTAL);
                rxBtns.setLayoutParams(rowLp);
                LinearLayout.LayoutParams rxBtnLeft = new LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.0f);
                rxBtnLeft.setMargins(0, 0, 12, 0);
                LinearLayout.LayoutParams rxBtnRight = new LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.0f);
                rxBtnRight.setMargins(12, 0, 0, 0);
                final Button btnRxPick = fcCreateButton(context, "选择正则", "#576B95", "#FFFFFF");
                btnRxPick.setLayoutParams(rxBtnLeft);
                final Button btnRxKeep = fcCreateButton(context, "维护正则", "#576B95", "#FFFFFF");
                btnRxKeep.setLayoutParams(rxBtnRight);
                rxBtns.addView(btnRxPick);
                rxBtns.addView(btnRxKeep);
                card.addView(rxBtns);

                final Button btnRxSaveLib = fcCreateButton(context, "把原来的正则存入正则库", "#576B95", "#FFFFFF");
                LinearLayout.LayoutParams rxSaveLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                rxSaveLp.setMargins(0, 0, 0, 25);
                btnRxSaveLib.setLayoutParams(rxSaveLp);
                if (existRxRaw.length() > 0 || existRegex.trim().length() == 0) btnRxSaveLib.setVisibility(View.GONE);
                card.addView(btnRxSaveLib);
                final Button btnRxOrder = fcCreateButton(context, "调整顺序", "#576B95", "#FFFFFF");
                LinearLayout.LayoutParams rxOrderLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                rxOrderLp.setMargins(0, 0, 0, 25);
                btnRxOrder.setLayoutParams(rxOrderLp);
                card.addView(btnRxOrder);
                fcAddLabel(card, context, "已选的再次勾选时保持原顺序，新勾选的排在后面。点「调整顺序」可以上移、下移或移出。修改正则后，选过它的规则一起生效。");

                fcAddLabel(card, context, "排除正则（匹配到就不回复，例如 作废。留空表示不排除）");
                final EditText inputExclude = fcCreateInput(context, "作废", existExclude, inputParams);
                inputExclude.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
                inputExclude.setSingleLine(false);
                inputExclude.setMinLines(2);
                inputExclude.setMaxLines(3);
                inputExclude.setHorizontallyScrolling(false);
                card.addView(inputExclude);
                fcAddLabel(card, context, "正文里出现「作废」时不回复。排除判断在提取之前。");

                final Switch swAmt = new Switch(context);
                swAmt.setText("按金额抢 ");
                swAmt.setTextColor(Color.parseColor("#555555"));
                swAmt.setTextSize(14);
                swAmt.setPadding(0, 8, 0, 8);
                swAmt.setChecked(existAmt);
                card.addView(swAmt);
                fcAddLabel(card, context, "总额大于（元）。打开后才生效。识别金额555.00+190.00 或 金额555+190。没有这种加法时，改把票面价、基建、燃油相加，例如 870.00、50.00、140.00。相加后大于这个数才抢。");
                final EditText inputMin = fcCreateInput(context, "例如 700", existMin, inputParams);
                inputMin.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
                card.addView(inputMin);

                final Switch swReply = new Switch(context);
                swReply.setText("固定回复 ");
                swReply.setTextColor(Color.parseColor("#555555"));
                swReply.setTextSize(14);
                swReply.setPadding(0, 8, 0, 8);
                swReply.setChecked(existReplyFixed);
                card.addView(swReply);
                fcAddLabel(card, context, "关闭时回复提取出的数字。打开后，命中仍按选中的提取正则判断，但发出的内容改成下面填写的文字，例如 1。");
                final EditText inputReply = fcCreateInput(context, "1", existReply, inputParams);
                card.addView(inputReply);

                fcAddLabel(card, context, "抢回次数（成功回复这么多次后停止，1 到 999）");
                final EditText inputTimes = fcCreateInput(context, "1", existTimes, inputParams);
                inputTimes.setInputType(InputType.TYPE_CLASS_NUMBER);
                card.addView(inputTimes);
                fcAddLabel(card, context, "只计成功发出的回复。拨动这条规则的开关后，已抢次数从 0 重新计算。");

                fcAddLabel(card, context, "漏抢（0 关闭。填 4 表示每 4 次里随机晚发 1 次）");
                final EditText inputLeak = fcCreateInput(context, "0", existLeak, inputParams);
                inputLeak.setInputType(InputType.TYPE_CLASS_NUMBER);
                card.addView(inputLeak);
                fcAddLabel(card, context, "晚发的单仍会发出，只是随机晚 2 到 3 秒。其它几次马上发。拨动这条规则的开关后，漏抢从新的一轮开始。");

                Button btnOpenTest = fcCreateButton(context, "测试页面", "#576B95", "#FFFFFF");
                LinearLayout.LayoutParams btnLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                btnLp.setMargins(0, 10, 0, 15);
                btnOpenTest.setLayoutParams(btnLp);
                card.addView(btnOpenTest);

                Button btnSave = fcCreateButton(context, "保存", "#07C160", "#FFFFFF");
                btnSave.setLayoutParams(btnLp);
                card.addView(btnSave);

                final Button btnDelete;
                if (!isNew) {
                    btnDelete = fcCreateButton(context, "删除此规则", "#FA5151", "#FFFFFF");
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
                titleView.setTypeface(Typeface.DEFAULT_BOLD);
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

                btnSrc.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) {
                        fcPickGroup(inputSrc, "选择抢单来源群");
                    }
                });
                btnRxPick.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) {
                        final String current = fcGrabRxTag(rxShow);
                        fcPickGrabRxMulti(editRuleId, current, new Consumer() {
                            public void accept(Object rawObj) {
                                String raw = rawObj == null ? "" : String.valueOf(rawObj).trim();
                                if ("null".equals(raw)) raw = "";
                                String fallback = "";
                                if (raw.length() == 0 && editRuleId != null && editRuleId.length() > 0) {
                                    fallback = fcGrabStoredRegex(editRuleId);
                                }
                                fcGrabFillRxShow(rxShow, editRuleId, raw, fallback);
                                if (raw.length() == 0 && fallback.trim().length() > 0) btnRxSaveLib.setVisibility(View.VISIBLE);
                                else btnRxSaveLib.setVisibility(View.GONE);
                            }
                        });
                    }
                });
                btnRxOrder.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) {
                        final String raw = fcGrabRxTag(rxShow);
                        final List tokens = fcGrabSplitRx(raw);
                        if (tokens.size() < 2) {
                            toast("至少两条才能调整顺序");
                            return;
                        }
                        final List labels = new ArrayList();
                        for (int i = 0; i < tokens.size(); i++) {
                            labels.add(fcGrabRxOrderLabel(editRuleId, String.valueOf(tokens.get(i)), i));
                        }
                        boolean shown = showModuleChoiceDialog("调整顺序", "点一条后可以上移、下移或移出", labels, new Consumer() {
                            public void accept(Object idx) {
                                final int index = fcGrabParseIndex(idx);
                                if (index < 0 || index >= tokens.size()) return;
                                List acts = new ArrayList();
                                acts.add("上移");
                                acts.add("下移");
                                acts.add("移出");
                                showModuleChoiceDialog("调整顺序", String.valueOf(labels.get(index)), acts, new Consumer() {
                                    public void accept(Object act) {
                                        int which = fcGrabParseIndex(act);
                                        String next = raw;
                                        if (which == 0) {
                                            if (index == 0) {
                                                toast("已经是第一条");
                                                return;
                                            }
                                            next = fcGrabMoveRxToken(raw, index, -1);
                                        } else if (which == 1) {
                                            if (index >= tokens.size() - 1) {
                                                toast("已经是最后一条");
                                                return;
                                            }
                                            next = fcGrabMoveRxToken(raw, index, 1);
                                        } else if (which == 2) {
                                            next = fcGrabRemoveRxToken(raw, index);
                                        } else {
                                            return;
                                        }
                                        String fallback = "";
                                        if (next.length() == 0 && editRuleId != null && editRuleId.length() > 0) {
                                            fallback = fcGrabStoredRegex(editRuleId);
                                        }
                                        fcGrabFillRxShow(rxShow, editRuleId, next, fallback);
                                        if (next.length() == 0 && fallback.trim().length() > 0) btnRxSaveLib.setVisibility(View.VISIBLE);
                                        else btnRxSaveLib.setVisibility(View.GONE);
                                        fcLog("ui.java", "fcGrabRxOrder", 1562, "rx=" + next);
                                    }
                                });
                            }
                        });
                        if (!shown) {
                            toast("顺序窗口没有打开");
                            fcLog("ui.java", "fcGrabRxOrder", 1569, "showModuleChoiceDialog 返回 false");
                        }
                    }
                });
                btnRxKeep.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) {
                        fcShowGrabRxList(context, new Runnable() {
                            public void run() {
                                String raw = fcGrabRxTag(rxShow);
                                String fallback = "";
                                if (raw.length() == 0 && editRuleId != null && editRuleId.length() > 0) {
                                    fallback = fcGrabStoredRegex(editRuleId);
                                }
                                fcGrabFillRxShow(rxShow, editRuleId, raw, fallback);
                                if (raw.length() == 0 && fallback.trim().length() > 0) btnRxSaveLib.setVisibility(View.VISIBLE);
                                else btnRxSaveLib.setVisibility(View.GONE);
                            }
                        });
                    }
                });
                btnRxSaveLib.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) {
                        if (editRuleId == null || editRuleId.length() == 0) {
                            toast("没有可以存入的正则");
                            return;
                        }
                        final String pat = fcGrabStoredRegex(editRuleId).trim();
                        if (pat.length() == 0) {
                            toast("没有可以存入的正则");
                            return;
                        }
                        boolean opened = showModuleInputDialog("存入正则库", "给这条正则起个名字。保存规则后才会改用这一条。", "", "例如 东航", new Consumer() {
                            public void accept(Object value) {
                                String name = value == null ? "" : String.valueOf(value).trim();
                                String result = fcGrabRxSave(null, name, pat);
                                toast(result);
                                if (result == null || !result.startsWith("已添加")) return;
                                int mark = result.lastIndexOf('#');
                                String newId = mark >= 0 ? result.substring(mark + 1).trim() : "";
                                if (!fcGrabRxExists(newId)) return;
                                fcGrabFillRxShow(rxShow, editRuleId, newId, "");
                                btnRxSaveLib.setVisibility(View.GONE);
                                fcLog("ui.java", "fcGrabSaveLib", 1611, "rid=" + editRuleId + " rx=" + newId + " name=" + name);
                            }
                        });
                        if (!opened) {
                            toast("名称窗口没有打开");
                            fcLog("ui.java", "fcGrabSaveLib", 1616, "showModuleInputDialog 返回 false");
                        }
                    }
                });
                btnOpenTest.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) {
                        String raw = fcGrabRxTag(rxShow);
                        String fallback = "";
                        if (raw.length() == 0 && editRuleId != null && editRuleId.length() > 0) fallback = fcGrabStoredRegex(editRuleId);
                        List pats = fcGrabPatternsFromRaw(editRuleId, raw, fallback);
                        String one = pats.isEmpty() ? "" : String.valueOf(pats.get(0));
                        fcShowGrabTest(context, one, inputExclude.getText().toString(), swAmt.isChecked(), inputMin.getText().toString(), swReply.isChecked(), inputReply.getText().toString(), pats.size() > 1 ? pats : null);
                    }
                });
                btnSave.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) {
                        String src = inputSrc.getText().toString().trim();
                        if (src.length() == 0) {
                            toast("来源不能为空");
                            return;
                        }
                        int times = fcGrabParseTimes(inputTimes.getText().toString());
                        if (times < 1) {
                            toast("抢回次数请填 1 到 999 的整数");
                            return;
                        }
                        int leakEvery = fcGrabParseLeak(inputLeak.getText().toString());
                        if (leakEvery < 0) {
                            toast("漏抢请填 0 到 99 的整数，0 表示关闭");
                            return;
                        }
                        if (swAmt.isChecked() && fcGrabParseCents(inputMin.getText().toString()) < 0L) {
                            toast("总额请填 0 或正数，最多两位小数");
                            return;
                        }
                        if (swReply.isChecked() && inputReply.getText().toString().trim().length() == 0) {
                            toast("请填写固定回复");
                            return;
                        }
                        Set wl = fcParseIds(inputWl.getText().toString());
                        String raw = fcGrabRxTag(rxShow);
                        String fallback = "";
                        if (raw.length() == 0 && editRuleId != null && editRuleId.length() > 0) fallback = fcGrabStoredRegex(editRuleId);
                        String result = fcGrabSave(isNew ? null : editRuleId, src, wl, fallback, raw, inputExclude.getText().toString(), times, swAmt.isChecked(), inputMin.getText().toString(), swReply.isChecked(), inputReply.getText().toString(), leakEvery);
                        toast(result);
                        if (result == null || !result.startsWith("已")) return;
                        dialog.dismiss();
                    }
                });
                if (btnDelete != null) {
                    btnDelete.setOnClickListener(new View.OnClickListener() {
                        public void onClick(View v) {
                            showModuleConfirmDialog("删除规则", "确定删除抢单规则 #" + editRuleId + "？", new Consumer() {
                                public void accept(Object confirmed) {
                                    if (!Boolean.TRUE.equals(confirmed)) return;
                                    fcGrabDelete(editRuleId);
                                    toast("已删除抢单规则 #" + editRuleId);
                                    dialog.dismiss();
                                }
                            });
                        }
                    });
                }
            } catch (Throwable e) {
                toast("抢单规则页打开失败");
                fcLog("ui.java", "fcShowGrabEdit", 1681, "err=" + e);
            }
        }
    });
}

boolean fcGrabTestMiss(String text) {
    if (text == null || text.length() == 0) return true;
    if (text.startsWith("请")) return true;
    if (text.startsWith("排除")) return true;
    if (text.startsWith("正则")) return true;
    if (text.startsWith("第")) return true;
    if (text.startsWith("没有")) return true;
    if (text.startsWith("总额")) return true;
    if (text.startsWith("测试")) return true;
    return false;
}

void fcShowGrabResult(TextView result, String text) {
    if (result == null) return;
    String show = text == null ? "" : text;
    if (fcGrabTestMiss(show)) {
        result.setText(show.length() == 0 ? "没有提取到序号" : show);
        result.setTextColor(Color.parseColor("#FA5151"));
        result.setTextSize(16);
        return;
    }
    result.setText(show);
    result.setTextColor(Color.parseColor("#07C160"));
    result.setTextSize(28);
}

void fcShowGrabTest(final Context context, final String initRegex, final String initExclude, final boolean initAmt, final String initMin, final boolean initReplyFixed, final String initReply, final List initPatterns) {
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
                tip.setText("贴上消息后点测试。提取正则可以点「选择已维护正则」，也可以临时改这一次，不会写回规则。能抢时显示实际回复。固定回复打开时显示填写的内容，例如 1。不会发送，也不计数。");
                tip.setTextColor(Color.parseColor("#777777"));
                tip.setTextSize(13);
                tip.setPadding(10, 0, 0, 20);
                layout.addView(tip);

                LinearLayout card = fcCreateCard(context);
                LinearLayout.LayoutParams inputParams = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                inputParams.setMargins(0, 0, 0, 25);
                LinearLayout.LayoutParams btnLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                btnLp.setMargins(0, 0, 0, 15);

                fcAddLabel(card, context, "提取正则");
                final boolean[] followRx = new boolean[]{initPatterns != null && initPatterns.size() > 1};
                final List followPats = new ArrayList();
                String regexText = initRegex == null ? "" : initRegex;
                if (followRx[0]) {
                    StringBuilder shownRx = new StringBuilder();
                    for (int i = 0; i < initPatterns.size(); i++) {
                        followPats.add(String.valueOf(initPatterns.get(i)));
                        if (i > 0) shownRx.append("\n\n");
                        shownRx.append(i + 1).append(".\n").append(String.valueOf(initPatterns.get(i)));
                    }
                    regexText = shownRx.toString();
                }
                final EditText inputRegex = fcCreateInput(context, "(?m)^(\\d+)[\\s\\u3000]*东航", regexText, inputParams);
                inputRegex.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
                inputRegex.setSingleLine(false);
                inputRegex.setMinLines(2);
                inputRegex.setMaxLines(4);
                inputRegex.setHorizontallyScrolling(false);
                if (followRx[0]) inputRegex.setMaxLines(10);
                card.addView(inputRegex);
                if (followRx[0]) fcAddLabel(card, context, "当前按上面的顺序测试。改动表达式或另选一条后，改为只测输入框里的内容。");
                inputRegex.addTextChangedListener(new TextWatcher() {
                    public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
                    public void onTextChanged(CharSequence s, int start, int before, int count) {}
                    public void afterTextChanged(android.text.Editable s) {
                        followRx[0] = false;
                    }
                });
                Button btnPickRx = fcCreateButton(context, "选择已维护正则", "#576B95", "#FFFFFF");
                btnPickRx.setLayoutParams(btnLp);
                card.addView(btnPickRx);

                fcAddLabel(card, context, "排除正则");
                String excludeText = initExclude == null ? "" : initExclude;
                final EditText inputExclude = fcCreateInput(context, "作废", excludeText, inputParams);
                inputExclude.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
                inputExclude.setSingleLine(false);
                inputExclude.setMinLines(2);
                inputExclude.setMaxLines(3);
                inputExclude.setHorizontallyScrolling(false);
                card.addView(inputExclude);

                final Switch swAmt = new Switch(context);
                swAmt.setText("按金额抢 ");
                swAmt.setTextColor(Color.parseColor("#555555"));
                swAmt.setTextSize(14);
                swAmt.setPadding(0, 8, 0, 8);
                swAmt.setChecked(initAmt);
                card.addView(swAmt);
                fcAddLabel(card, context, "总额大于（元）。金额相加，或票面价+基建+燃油。");
                final EditText inputMin = fcCreateInput(context, "例如 700", initMin == null ? "" : initMin, inputParams);
                inputMin.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
                card.addView(inputMin);

                final Switch swReply = new Switch(context);
                swReply.setText("固定回复 ");
                swReply.setTextColor(Color.parseColor("#555555"));
                swReply.setTextSize(14);
                swReply.setPadding(0, 8, 0, 8);
                swReply.setChecked(initReplyFixed);
                card.addView(swReply);
                fcAddLabel(card, context, "固定回复内容");
                final EditText inputReply = fcCreateInput(context, "1", initReply == null ? "1" : initReply, inputParams);
                card.addView(inputReply);

                fcAddLabel(card, context, "测试消息");
                final EditText inputText = fcCreateInput(context, "粘贴一条来源消息", "", inputParams);
                inputText.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
                inputText.setSingleLine(false);
                inputText.setMinLines(6);
                inputText.setMaxLines(12);
                inputText.setHorizontallyScrolling(false);
                inputText.setText(fcGrabSampleText());
                card.addView(inputText);

                Button btnNormal = fcCreateButton(context, "填入正常示例", "#576B95", "#FFFFFF");
                btnNormal.setLayoutParams(btnLp);
                card.addView(btnNormal);
                Button btnVoid = fcCreateButton(context, "填入作废示例", "#576B95", "#FFFFFF");
                btnVoid.setLayoutParams(btnLp);
                card.addView(btnVoid);
                Button btnFare = fcCreateButton(context, "填入票价示例", "#576B95", "#FFFFFF");
                btnFare.setLayoutParams(btnLp);
                card.addView(btnFare);
                Button btnRun = fcCreateButton(context, "测试当前表达式", "#07C160", "#FFFFFF");
                btnRun.setLayoutParams(btnLp);
                card.addView(btnRun);

                fcAddLabel(card, context, "将回复");
                final TextView result = new TextView(context);
                result.setText("尚未测试");
                result.setTextColor(Color.parseColor("#333333"));
                result.setTextSize(15);
                result.setPadding(24, 24, 24, 24);
                result.setTextIsSelectable(true);
                GradientDrawable resultBg = new GradientDrawable();
                resultBg.setColor(Color.parseColor("#F7F7F7"));
                resultBg.setCornerRadius(16);
                result.setBackgroundDrawable(resultBg);
                card.addView(result);
                layout.addView(card);

                AlertDialog.Builder builder = new AlertDialog.Builder(context);
                TextView titleView = new TextView(context);
                titleView.setText("测试抢单");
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

                btnPickRx.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) {
                        fcPickGrabRx("点选后填入这次测试，不会写回规则", new Consumer() {
                            public void accept(Object idObj) {
                                String id = idObj == null ? "" : String.valueOf(idObj);
                                inputRegex.setText(fcGrabRxPat(id));
                            }
                        });
                    }
                });
                btnNormal.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) {
                        inputText.setText(fcGrabSampleText());
                    }
                });
                btnVoid.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) {
                        inputText.setText(fcGrabSampleVoidText());
                    }
                });
                btnFare.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) {
                        inputText.setText(fcGrabSampleFareText());
                    }
                });
                btnRun.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) {
                        String show;
                        if (followRx[0]) {
                            show = fcGrabPreviewList(followPats, inputExclude.getText().toString(), inputText.getText().toString(), swAmt.isChecked(), inputMin.getText().toString(), swReply.isChecked(), inputReply.getText().toString());
                        } else {
                            show = fcGrabPreview(inputRegex.getText().toString(), inputExclude.getText().toString(), inputText.getText().toString(), swAmt.isChecked(), inputMin.getText().toString(), swReply.isChecked(), inputReply.getText().toString());
                        }
                        fcShowGrabResult(result, show);
                        fcLog("ui.java", "fcGrabTest", 1894, "result=" + show.replace("\n", " | "));
                    }
                });
            } catch (Throwable e) {
                toast("测试页打开失败");
                fcLog("ui.java", "fcShowGrabTest", 1899, "err=" + e);
            }
        }
    });
}

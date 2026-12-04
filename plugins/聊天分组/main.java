// 会话列表顶部的「全部 / 私聊」，作为列表头跟着列表滚动。

loadJava("ui.java");

import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.HeaderViewListAdapter;
import android.widget.ListView;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

boolean cgLogOn = false;

void cgLoadLogSwitch() {
    try {
        cgLogOn = getBoolean("log", false);
    } catch (Throwable ignored) {
        cgLogOn = false;
    }
}

void cgSetLog(boolean on) {
    cgLogOn = on;
    putBoolean("log", on);
    if (on) log("[聊天分组][ui] t=" + System.currentTimeMillis() + " line=32 log=on");
    toast(on ? "聊天分组日志已开启" : "聊天分组日志已关闭");
}

void cgLog(String message) {
    if (cgLogOn) log(message);
}

cgLoadLogSwitch();
cgLog("[聊天分组] t=" + System.currentTimeMillis() + " line=41 main start");

List cgHookHandles = new ArrayList();
WeakHashMap cgNamePaths = new WeakHashMap();
WeakHashMap cgFieldCache = new WeakHashMap();
WeakHashMap cgRowsFields = new WeakHashMap();
boolean cgNoListLogged = false;
boolean cgFiltering = false;
boolean cgRebuilding = false;
List cgVisible = null;
int cgVisibleRaw = -1;
Object cgListAdapter = null;

// 新版微信首页是 ConversationRecyclerView，没有 addHeaderView：
// 用一个纵向 LinearLayout 把「标签 + 列表」包起来，效果等价于 ListView 的 header。
View cgWrappedHost = null;
ViewGroup cgWrapper = null;
Method cgListGetItem = null;
Method cgListGetCount = null;
List cgSourceRows = null;
List cgFilteredRows = null;
int cgSourceSize = -1;
boolean cgShowPrivate = false;
boolean cgListSwapped = false;
boolean cgApplying = false;
boolean cgRefillPosted = false;
boolean cgFillHooked = false;
boolean cgFallbackHooked = false;
boolean cgListNotifyHooked = false;
boolean cgCountHooked = false;
Object[] cgListPlan = null;
Class cgListPlanClass = null;
boolean cgListPlanMissLogged = false;
boolean cgInstalled = false;
boolean cgActionBarMissLogged = false;
ArrayList cgGroupIds = new ArrayList();
ArrayList cgGroupNames = new ArrayList();
HashSet cgActiveMembers = null;
ArrayList cgIndexRows = new ArrayList();
ArrayList cgIndexNames = new ArrayList();
boolean cgIndexReady = false;
boolean cgHoldingFilter = false;
boolean cgRecyclerHooked = false;
View cgHost = null;
View cgBar = null;
View cgSpacer = null;
Object cgMainUi = null;
Object cgMvvmList = null;
Method cgRefreshAll = null;
Field cgActionBarField = null;
Class cgRecyclerClass = null;

void cgAddHook(Object handle) {
    if (handle != null) cgHookHandles.add(handle);
}

String cgMode() {
    String mode = getString("mode", "all");
    if (mode == null || mode.length() == 0 || "all".equals(mode) || "group".equals(mode)) {
        if ("group".equals(mode)) putString("mode", "all");
        return "all";
    }
    if ("private".equals(mode)) return mode;
    cgLoadCustomGroups();
    for (int i = 0; i < cgGroupIds.size(); i++) {
        if (mode.equals(String.valueOf(cgGroupIds.get(i)))) return mode;
    }
    putString("mode", "all");
    return "all";
}

void cgSyncFilterState() {
    String mode = cgMode();
    cgShowPrivate = !"all".equals(mode);
    if (!cgShowPrivate || "private".equals(mode)) cgActiveMembers = null;
    else cgActiveMembers = cgMembersOf(mode);
}

void cgSelectMode(String mode) {
    if (mode == null) return;
    if (!"all".equals(mode) && !"private".equals(mode) && cgGroupIndex(mode) < 0) return;
    if (mode.equals(cgMode())) return;
    putString("mode", mode);
    cgSyncFilterState();
    cgVisible = null;
    cgVisibleRaw = -1;
    cgLog("[聊天分组][ui] t=" + System.currentTimeMillis() + " line=122 mode=" + mode);
    cgPaintTabs();
    if (!cgShowPrivate) {
        cgRestoreFullList();
        return;
    }
    if (!cgFallbackHooked && !cgApplyPrivateList()) cgHookFallback(cgHost);
    if (cgHost instanceof ListView) {
        ((ListView) cgHost).invalidateViews();
        ((ListView) cgHost).setSelection(0);
    }
}

boolean cgIsGroupTalker(String username) {
    return username.endsWith("@chatroom") || username.endsWith("@im.chatroom");
}

boolean cgIsSystemTalker(String username) {
    if (username.startsWith("gh_")) return true;
    if ("officialaccounts".equals(username) || "service_officialaccounts".equals(username)) return true;
    if ("newsapp".equals(username) || "fmessage".equals(username) || "floatbottle".equals(username)) return true;
    if ("medianote".equals(username) || "qqmail".equals(username) || "weixin".equals(username)) return true;
    return false;
}

boolean cgKeepPrivate(String username) {
    if (username == null || username.length() == 0) return false;
    return !cgIsGroupTalker(username) && !cgIsSystemTalker(username);
}

boolean cgTalkerMatches(String username) {
    if (username == null || username.length() == 0) return false;
    if (!cgShowPrivate) return true;
    if (cgActiveMembers != null) return cgActiveMembers.contains(username);
    return cgKeepPrivate(username);
}

Field cgFindField(Class cls, String name, Class type) {
    Map cached = (Map) cgFieldCache.get(cls);
    if (cached == null) {
        cached = new HashMap();
        cgFieldCache.put(cls, cached);
    }
    String key = type == null ? name : name + ":" + type.getName();
    if (cached.containsKey(key)) {
        Object hit = cached.get(key);
        return hit instanceof Field ? (Field) hit : null;
    }
    Field found = null;
    Class cur = cls;
    while (cur != null && cur != Object.class && found == null) {
        String cn = cur.getName();
        if (cn.startsWith("java.") || cn.startsWith("android.") || cn.startsWith("androidx.")) break;
        Field[] fields = cur.getDeclaredFields();
        for (int i = 0; i < fields.length; i++) {
            Field f = fields[i];
            if (!name.equals(f.getName())) continue;
            if (type != null && type != f.getType()) continue;
            f.setAccessible(true);
            found = f;
            break;
        }
        cur = cur.getSuperclass();
    }
    cached.put(key, found == null ? "" : found);
    return found;
}

Field cgUsernameField(Class cls) {
    Field f = cgFindField(cls, "field_username", String.class);
    if (f == null) f = cgFindField(cls, "username", String.class);
    return f;
}

boolean cgHasUnreadField(Class cls) {
    return cgFindField(cls, "field_unReadCount", null) != null
        || cgFindField(cls, "unReadCount", null) != null;
}

Object[] cgNamePath(Class cls) {
    Object hit = cgNamePaths.get(cls);
    if (hit instanceof Object[]) return (Object[]) hit;
    Field direct = cgUsernameField(cls);
    Field holder = null;
    Field inner = null;
    if (direct == null) {
        Class cur = cls;
        int best = -1;
        while (cur != null && cur != Object.class) {
            String cn = cur.getName();
            if (cn.startsWith("java.") || cn.startsWith("android.") || cn.startsWith("androidx.")) break;
            Field[] fields = cur.getDeclaredFields();
            for (int i = 0; i < fields.length; i++) {
                Class type = fields[i].getType();
                if (type == null || type.isPrimitive() || type == String.class) continue;
                String tn = type.getName();
                if (tn.startsWith("java.") || tn.startsWith("android.")) continue;
                Field username = cgUsernameField(type);
                if (username == null) continue;
                int score = 1;
                if (cgHasUnreadField(type)) score = 3;
                else if (tn.toLowerCase().indexOf("conversation") >= 0) score = 2;
                if (score > best) {
                    best = score;
                    holder = fields[i];
                    inner = username;
                }
            }
            cur = cur.getSuperclass();
        }
        if (holder != null) holder.setAccessible(true);
    }
    Object[] path = new Object[]{direct, holder, inner};
    cgNamePaths.put(cls, path);
    cgLog("[聊天分组][filter] t=" + System.currentTimeMillis() + " line=236 path class=" + cls.getName()
        + " direct=" + (direct == null ? "null" : direct.getName())
        + " holder=" + (holder == null ? "null" : holder.getName() + ":" + holder.getType().getName())
        + " inner=" + (inner == null ? "null" : inner.getName()));
    return path;
}

String cgUsernameOf(Object obj) {
    if (obj == null || obj instanceof String || obj instanceof View) return null;
    Object[] path = cgNamePath(obj.getClass());
    try {
        Field direct = (Field) path[0];
        if (direct != null) {
            Object v = direct.get(obj);
            return v instanceof String ? (String) v : null;
        }
        Field holder = (Field) path[1];
        Field inner = (Field) path[2];
        if (holder == null || inner == null) return null;
        Object wrapped = holder.get(obj);
        if (wrapped == null) return null;
        Object v = inner.get(wrapped);
        return v instanceof String ? (String) v : null;
    } catch (Throwable e) {
        cgLog("[聊天分组][filter] t=" + System.currentTimeMillis() + " line=260 username err=" + e);
        return null;
    }
}

Method cgPick(Object members, int paramCount, Class retType) {
    if (!(members instanceof List)) return null;
    List list = (List) members;
    for (int i = 0; i < list.size(); i++) {
        Object mem = list.get(i);
        if (!(mem instanceof Method)) continue;
        Method m = (Method) mem;
        if (paramCount >= 0 && m.getParameterTypes().length != paramCount) continue;
        if (retType != null && m.getReturnType() != retType) continue;
        cgLog("[聊天分组][hook] t=" + System.currentTimeMillis() + " line=274 "
            + m.getDeclaringClass().getName() + "." + m.getName()
            + " argc=" + m.getParameterTypes().length);
        return m;
    }
    return null;
}

Class cgResolveRecyclerClass() {
    if (cgRecyclerClass != null) return cgRecyclerClass;
    try {
        Object classes = findClassList(new String[]{
            "MicroMsg.ConversationRecyclerView",
            "[flushPendingHeaders] flushing %d headers"
        });
        if (classes instanceof List && !((List) classes).isEmpty()) {
            Object c = ((List) classes).get(0);
            if (c instanceof Class) {
                cgRecyclerClass = (Class) c;
                cgLog("[聊天分组][hook] t=" + System.currentTimeMillis() + " line=293 recycler=" + cgRecyclerClass.getName());
            }
        }
    } catch (Throwable e) {
        cgLog("[聊天分组][hook] t=" + System.currentTimeMillis() + " line=297 recycler class err=" + e);
    }
    return cgRecyclerClass;
}

void cgFilterRows(List rows, String where) {
    if (rows == null || rows.isEmpty() || "all".equals(cgMode())) return;
    String mode = cgMode();
    int n = rows.size();
    int write = 0;
    int removed = 0;
    String sample = null;
    long started = System.currentTimeMillis();
    for (int i = 0; i < n; i++) {
        Object row = rows.get(i);
        boolean keep = true;
        if (row != null && !(row instanceof String)) {
            String username = cgUsernameOf(row);
            if (username != null && username.length() > 0) {
                if (sample == null) sample = username;
                keep = cgTalkerMatches(username);
            }
        }
        if (keep) {
            if (write != i) rows.set(write, row);
            write++;
        } else {
            removed++;
        }
    }
    if (write < n) rows.subList(write, n).clear();
    cgLog("[聊天分组][filter] t=" + System.currentTimeMillis() + " line=328 where=" + where
        + " mode=" + mode + " removed=" + removed + " left=" + write
        + " costMs=" + (System.currentTimeMillis() - started) + " sample=" + sample);
}

boolean cgRowHasTalker(Object row) {
    if (row == null || row instanceof String) return false;
    Object[] path = cgNamePath(row.getClass());
    return path[0] != null || path[1] != null;
}

Field cgResolveRowsField(Object obj) {
    Class cls = obj.getClass();
    Object hit = cgRowsFields.get(cls);
    if (hit instanceof Field) return (Field) hit;
    Field best = null;
    int bestSize = 0;
    Class cur = cls;
    while (cur != null && cur != Object.class) {
        String cn = cur.getName();
        if (cn.startsWith("java.") || cn.startsWith("android.") || cn.startsWith("androidx.")) break;
        Field[] fields = cur.getDeclaredFields();
        for (int i = 0; i < fields.length; i++) {
            Field f = fields[i];
            if (!List.class.isAssignableFrom(f.getType())) continue;
            try {
                f.setAccessible(true);
                Object v = f.get(obj);
                if (!(v instanceof List)) continue;
                List rows = (List) v;
                if (rows.size() <= bestSize) continue;
                int limit = rows.size() > 4 ? 4 : rows.size();
                boolean talker = false;
                for (int j = 0; j < limit && !talker; j++) talker = cgRowHasTalker(rows.get(j));
                if (!talker) continue;
                best = f;
                bestSize = rows.size();
            } catch (Throwable ignored) {}
        }
        cur = cur.getSuperclass();
    }
    if (best != null) {
        cgRowsFields.put(cls, best);
        cgLog("[聊天分组][filter] t=" + System.currentTimeMillis() + " line=371 rowsField="
            + cls.getName() + "." + best.getName() + " size=" + bestSize);
    }
    return best;
}

void cgFilterObject(Object obj, String where) {
    if (obj == null || cgListSwapped || "all".equals(cgMode()) || cgFiltering) return;
    cgFiltering = true;
    try {
        if (obj instanceof List) {
            cgFilterRows((List) obj, where);
            return;
        }
        Field field = cgResolveRowsField(obj);
        if (field == null) {
            if (!cgNoListLogged) {
                cgNoListLogged = true;
                cgLog("[聊天分组][filter] t=" + System.currentTimeMillis() + " line=389 no conversation list where="
                    + where + " obj=" + obj.getClass().getName());
            }
            return;
        }
        Object rows = field.get(obj);
        if (rows instanceof List) cgFilterRows((List) rows, where);
    } catch (Throwable e) {
        cgLog("[聊天分组][filter] t=" + System.currentTimeMillis() + " line=397 filter err where=" + where + " " + e);
    } finally {
        cgFiltering = false;
    }
}

void cgCaptureMvvmList(View host) {
    if (host == null || cgMvvmList != null) return;
    try {
        Object adapter = invokeMethod(host, "getAdapter");
        if (adapter == null) return;
        Class cur = adapter.getClass();
        while (cur != null && cur != Object.class) {
            String cn = cur.getName();
            if (cn.startsWith("android.") || cn.startsWith("androidx.")) break;
            Field[] fields = cur.getDeclaredFields();
            if (fields.length == 1) {
                fields[0].setAccessible(true);
                Object v = fields[0].get(adapter);
                if (v != null && v.getClass().getName().toLowerCase().indexOf("mvvm") >= 0) {
                    cgMvvmList = v;
                    cgLog("[聊天分组][hook] t=" + System.currentTimeMillis() + " line=418 mvvm=" + v.getClass().getName());
                    return;
                }
            }
            for (int i = 0; i < fields.length; i++) {
                fields[i].setAccessible(true);
                Object v = fields[i].get(adapter);
                if (v != null && v.getClass().getName().toLowerCase().indexOf("mvvmlist") >= 0) {
                    cgMvvmList = v;
                    cgLog("[聊天分组][hook] t=" + System.currentTimeMillis() + " line=427 mvvm=" + v.getClass().getName());
                    return;
                }
            }
            cur = cur.getSuperclass();
        }
    } catch (Throwable e) {
        cgLog("[聊天分组][hook] t=" + System.currentTimeMillis() + " line=434 capture mvvm err=" + e);
    }
}

void cgHookRecycler() {
    if (cgRecyclerHooked) return;
    cgResolveRecyclerClass();
    try {
        Object queryMembers = findMemberList(new String[]{
            "getConvList: may getContact error, size mismatch",
            "getConvList "
        });
        Method query = cgPick(queryMembers, 1, null);
        if (query != null) {
            cgAddHook(hookAfter(query, new Consumer() {
                public void accept(Object value) {
                    try {
                        if ("all".equals(cgMode())) return;
                        XC_MethodHook.MethodHookParam param = (XC_MethodHook.MethodHookParam) value;
                        cgFilterObject(param.getResult(), "query");
                    } catch (Throwable e) {
                        cgLog("[聊天分组][filter] t=" + System.currentTimeMillis() + " line=455 query err=" + e);
                    }
                }
            }));
        }
    } catch (Throwable e) {
        cgLog("[聊天分组][hook] t=" + System.currentTimeMillis() + " line=461 query hook err=" + e);
    }
    try {
        Object submitMembers = findMemberList(new String[]{
            "submitUIChange callback:",
            " currentDataListVersion:"
        });
        Method submit = cgPick(submitMembers, 1, Void.TYPE);
        if (submit != null) {
            cgAddHook(hookBefore(submit, new Consumer() {
                public void accept(Object value) {
                    try {
                        XC_MethodHook.MethodHookParam param = (XC_MethodHook.MethodHookParam) value;
                        if (cgMvvmList == null || param.thisObject != cgMvvmList) return;
                        if ("all".equals(cgMode())) return;
                        if (param.args == null || param.args.length < 1) return;
                        cgFilterObject(param.args[0], "submit");
                    } catch (Throwable e) {
                        cgLog("[聊天分组][filter] t=" + System.currentTimeMillis() + " line=479 submit err=" + e);
                    }
                }
            }));
        }
    } catch (Throwable e) {
        cgLog("[聊天分组][hook] t=" + System.currentTimeMillis() + " line=485 submit hook err=" + e);
    }
    try {
        Object refreshMembers = findMemberList(new String[]{"submitRefreshAll"});
        Method refresh = cgPick(refreshMembers, 4, Void.TYPE);
        if (refresh != null && (refresh.getModifiers() & 8) != 0) cgRefreshAll = refresh;
        cgLog("[聊天分组][hook] t=" + System.currentTimeMillis() + " line=491 refresh="
            + (cgRefreshAll == null ? "null" : cgRefreshAll.getDeclaringClass().getName() + "." + cgRefreshAll.getName()));
    } catch (Throwable e) {
        cgLog("[聊天分组][hook] t=" + System.currentTimeMillis() + " line=494 refresh err=" + e);
    }
    cgRecyclerHooked = cgRefreshAll != null;
}

void cgRefreshConversations() {
    cgCaptureMvvmList(cgHost);
    if (cgRefreshAll != null && cgMvvmList != null) {
        try {
            cgRefreshAll.setAccessible(true);
            cgRefreshAll.invoke(null, new Object[]{cgMvvmList, null, Integer.valueOf(1), null});
            cgLog("[聊天分组][filter] t=" + System.currentTimeMillis() + " line=505 refreshAll");
            return;
        } catch (Throwable e) {
            cgLog("[聊天分组][filter] t=" + System.currentTimeMillis() + " line=508 refreshAll err=" + e);
        }
    }
    if (cgHost instanceof ListView) {
        try {
            android.widget.ListAdapter adapter = ((ListView) cgHost).getAdapter();
            if (adapter instanceof HeaderViewListAdapter) {
                adapter = ((HeaderViewListAdapter) adapter).getWrappedAdapter();
            }
            if (adapter instanceof BaseAdapter) {
                ((BaseAdapter) adapter).notifyDataSetChanged();
                ((ListView) cgHost).setSelection(0);
                cgLog("[聊天分组][filter] t=" + System.currentTimeMillis() + " line=520 notify ListView");
                return;
            }
        } catch (Throwable e) {
            cgLog("[聊天分组][filter] t=" + System.currentTimeMillis() + " line=524 notify err=" + e);
        }
    }
    cgLog("[聊天分组][filter] t=" + System.currentTimeMillis() + " line=527 refresh skipped");
}

Method cgFindDeclared(Class owner, String name, int paramCount, Class retType) {
    Class cur = owner;
    while (cur != null && cur != Object.class) {
        if (cur.getName().startsWith("android.") || cur.getName().startsWith("java.")) break;
        Method[] methods = cur.getDeclaredMethods();
        for (int i = 0; i < methods.length; i++) {
            Method m = methods[i];
            if (!name.equals(m.getName())) continue;
            if (m.getParameterTypes().length != paramCount) continue;
            if (retType != null && m.getReturnType() != retType && !retType.isAssignableFrom(m.getReturnType())) continue;
            return m;
        }
        cur = cur.getSuperclass();
    }
    return firstMethod(owner, name, paramCount);
}

boolean cgSame(Object a, Object b) {
    if (a == null || b == null) return a == b;
    IdentityHashMap seen = new IdentityHashMap();
    seen.put(a, Boolean.TRUE);
    return seen.containsKey(b);
}

boolean cgSkipType(Class cls) {
    if (cls == null || cls.isPrimitive() || cls.isArray()) return true;
    String name = cls.getName();
    return name.startsWith("java.") || name.startsWith("android.") || name.startsWith("androidx.")
        || name.startsWith("kotlin.");
}

Field[] cgInstanceFields(Class cls) {
    ArrayList found = new ArrayList();
    Class cur = cls;
    while (cur != null && cur != Object.class) {
        if (cgSkipType(cur) && cur != cls) break;
        Field[] fields = cur.getDeclaredFields();
        for (int i = 0; i < fields.length; i++) {
            Field f = fields[i];
            if ((f.getModifiers() & 8) != 0 || f.getType().isPrimitive()) continue;
            if (cgSkipType(f.getType()) && f.getType() != Object.class && !List.class.isAssignableFrom(f.getType())) continue;
            f.setAccessible(true);
            found.add(f);
        }
        cur = cur.getSuperclass();
    }
    Field[] out = new Field[found.size()];
    for (int i = 0; i < found.size(); i++) out[i] = (Field) found.get(i);
    return out;
}

List cgReadPlannedRows(Object adapter) {
    if (cgListPlan == null) return null;
    try {
        Object holder = cgListPlan[0] instanceof Field ? ((Field) cgListPlan[0]).get(adapter) : adapter;
        if (holder == null) return null;
        Object rows = ((Field) cgListPlan[1]).get(holder);
        if (rows instanceof List) return (List) rows;
    } catch (Throwable e) {
        cgLog("[聊天分组][filter] t=" + System.currentTimeMillis() + " line=589 plan read err=" + e);
    }
    return null;
}

boolean cgWritePlannedRows(Object adapter, List rows) {
    if (cgListPlan == null || adapter == null || rows == null) return false;
    try {
        Object holder = cgListPlan[0] instanceof Field ? ((Field) cgListPlan[0]).get(adapter) : adapter;
        if (holder == null) return false;
        ((Field) cgListPlan[1]).set(holder, rows);
        return true;
    } catch (Throwable e) {
        cgLog("[聊天分组][filter] t=" + System.currentTimeMillis() + " line=602 plan write err=" + e);
        return false;
    }
}

Object cgRowItem(Object row) {
    if (row == null || cgListPlan == null || !(cgListPlan[2] instanceof Field)) return row;
    try {
        return ((Field) cgListPlan[2]).get(row);
    } catch (Throwable e) {
        return null;
    }
}

Object[] cgMatchRows(Object holder, Field holderField, int raw, Object sample) {
    if (holder == null || raw <= 0) return null;
    Field[] fields = cgInstanceFields(holder.getClass());
    for (int i = 0; i < fields.length; i++) {
        if (!List.class.isAssignableFrom(fields[i].getType())) continue;
        Object value;
        try {
            value = fields[i].get(holder);
        } catch (Throwable ignored) {
            continue;
        }
        if (!(value instanceof List)) continue;
        List rows = (List) value;
        if (rows.size() != raw || rows.isEmpty()) continue;
        Object row = rows.get(0);
        if (cgSame(row, sample)) return new Object[]{holderField == null ? "" : holderField, fields[i], ""};
        if (row == null) continue;
        Field[] nested = cgInstanceFields(row.getClass());
        for (int j = 0; j < nested.length; j++) {
            if (List.class.isAssignableFrom(nested[j].getType())) continue;
            try {
                if (cgSame(nested[j].get(row), sample)) {
                    return new Object[]{holderField == null ? "" : holderField, fields[i], nested[j]};
                }
            } catch (Throwable ignored) {}
        }
    }
    return null;
}

void cgCollectNamePlans(Object holder, Field holderField, int raw, String sampleName, List out) {
    if (holder == null || raw <= 0 || sampleName == null) return;
    Field[] fields = cgInstanceFields(holder.getClass());
    for (int i = 0; i < fields.length; i++) {
        if (!List.class.isAssignableFrom(fields[i].getType())) continue;
        Object value;
        try {
            value = fields[i].get(holder);
        } catch (Throwable ignored) {
            continue;
        }
        if (!(value instanceof List)) continue;
        List rows = (List) value;
        if (rows.size() != raw || rows.isEmpty()) continue;
        Object row = rows.get(0);
        if (sampleName.equals(cgUsernameOf(row))) {
            out.add(new Object[]{holderField == null ? "" : holderField, fields[i], ""});
            continue;
        }
        if (row == null) continue;
        Field[] nested = cgInstanceFields(row.getClass());
        for (int j = 0; j < nested.length; j++) {
            if (List.class.isAssignableFrom(nested[j].getType())) continue;
            try {
                if (sampleName.equals(cgUsernameOf(nested[j].get(row)))) {
                    out.add(new Object[]{holderField == null ? "" : holderField, fields[i], nested[j]});
                    break;
                }
            } catch (Throwable ignored) {}
        }
    }
}

boolean cgDiscoverListPlan(Object adapter, int raw, Object sample) {
    Object[] plan = cgMatchRows(adapter, null, raw, sample);
    if (plan == null) {
        Field[] fields = cgInstanceFields(adapter.getClass());
        for (int i = 0; i < fields.length && plan == null; i++) {
            if (List.class.isAssignableFrom(fields[i].getType())) continue;
            Object holder;
            try {
                holder = fields[i].get(adapter);
            } catch (Throwable ignored) {
                continue;
            }
            if (holder == null || holder instanceof List || cgSkipType(holder.getClass())) continue;
            plan = cgMatchRows(holder, fields[i], raw, sample);
        }
    }
    if (plan == null) {
        String sampleName = cgUsernameOf(sample);
        List found = new ArrayList();
        cgCollectNamePlans(adapter, null, raw, sampleName, found);
        Field[] fields = cgInstanceFields(adapter.getClass());
        for (int i = 0; i < fields.length; i++) {
            if (List.class.isAssignableFrom(fields[i].getType())) continue;
            Object holder;
            try {
                holder = fields[i].get(adapter);
            } catch (Throwable ignored) {
                continue;
            }
            if (holder == null || holder instanceof List || cgSkipType(holder.getClass())) continue;
            cgCollectNamePlans(holder, fields[i], raw, sampleName, found);
        }
        if (found.size() == 1) plan = (Object[]) found.get(0);
        else if (found.size() > 1) {
            cgLog("[聊天分组][filter] t=" + System.currentTimeMillis() + " line=713 listPlan ambiguous=" + found.size());
        }
    }
    if (plan == null) return false;
    cgListPlan = plan;
    cgListPlanClass = adapter.getClass();
    Field holderField = plan[0] instanceof Field ? (Field) plan[0] : null;
    Field listField = (Field) plan[1];
    Field itemField = plan[2] instanceof Field ? (Field) plan[2] : null;
    cgLog("[聊天分组][filter] t=" + System.currentTimeMillis() + " line=722 listPlan holder="
        + (holderField == null ? "adapter" : holderField.getName())
        + " list=" + listField.getDeclaringClass().getName() + "." + listField.getName()
        + " item=" + (itemField == null ? "self" : itemField.getName()));
    return true;
}

List cgBuildVisible(Object adapter, int raw, Method getItem) {
    long started = System.currentTimeMillis();
    List rows = null;
    if (cgListPlan != null && cgListPlanClass == adapter.getClass()) {
        rows = cgReadPlannedRows(adapter);
        if (rows == null || rows.size() != raw) {
            cgListPlan = null;
            rows = null;
        }
    }
    if (rows == null && getItem != null && raw > 0) {
        Object sample = null;
        try {
            sample = getItem.invoke(adapter, new Object[]{Integer.valueOf(0)});
        } catch (Throwable e) {
            cgLog("[聊天分组][filter] t=" + System.currentTimeMillis() + " line=744 sample getItem err=" + e);
        }
        if (sample != null && cgDiscoverListPlan(adapter, raw, sample)) rows = cgReadPlannedRows(adapter);
    }
    List visible = new ArrayList();
    boolean planned = rows != null && rows.size() == raw;
    if (planned) {
        for (int i = 0; i < raw; i++) {
            String username = cgUsernameOf(cgRowItem(rows.get(i)));
            if (username != null && cgTalkerMatches(username)) visible.add(Integer.valueOf(i));
        }
    } else if (getItem != null) {
        if (!cgListPlanMissLogged) {
            cgListPlanMissLogged = true;
            cgLog("[聊天分组][filter] t=" + System.currentTimeMillis() + " line=758 backing list miss owner="
                + adapter.getClass().getName() + " raw=" + raw);
        }
        for (int i = 0; i < raw; i++) {
            Object item = null;
            try {
                item = getItem.invoke(adapter, new Object[]{Integer.valueOf(i)});
            } catch (Throwable ignored) {}
            String username = cgUsernameOf(item);
            if (username != null && cgTalkerMatches(username)) visible.add(Integer.valueOf(i));
        }
    }
    cgLog("[聊天分组][filter] t=" + System.currentTimeMillis() + " line=770 list raw=" + raw
        + " hit=" + visible.size() + " plan=" + planned
        + " costMs=" + (System.currentTimeMillis() - started));
    return visible;
}

int cgAdapterCount(Object adapter) {
    if (cgListGetCount == null || adapter == null) return -1;
    try {
        Object value = cgListGetCount.invoke(adapter, new Object[0]);
        if (value instanceof Number) return ((Number) value).intValue();
    } catch (Throwable ignored) {}
    return -1;
}

Field cgConvHolderField = null;
Method cgConvFill = null;
Field cgConvRows = null;

boolean cgHolderLooksLikeConv(Class cls) {
    boolean hasInt = false;
    boolean hasList = false;
    boolean hasSparse = false;
    boolean hasMap = false;
    boolean hasFill = false;
    Class cur = cls;
    while (cur != null && cur != Object.class) {
        String cn = cur.getName();
        if (cn.startsWith("java.") || cn.startsWith("android.")) break;
        Field[] fields = cur.getDeclaredFields();
        for (int i = 0; i < fields.length; i++) {
            Class type = fields[i].getType();
            if (type == Integer.TYPE) hasInt = true;
            else if (List.class.isAssignableFrom(type)) hasList = true;
            else if ("android.util.SparseArray".equals(type.getName())) hasSparse = true;
            else if (Map.class.isAssignableFrom(type)) hasMap = true;
        }
        Method[] methods = cur.getDeclaredMethods();
        for (int i = 0; i < methods.length; i++) {
            Method method = methods[i];
            if (method.getReturnType() != Void.TYPE) continue;
            if ((method.getModifiers() & 8) != 0) continue;
            Class[] params = method.getParameterTypes();
            if (params.length == 1 && List.class.isAssignableFrom(params[0])) hasFill = true;
        }
        cur = cur.getSuperclass();
    }
    return hasInt && hasList && hasSparse && hasMap && hasFill;
}

Method cgFindFillMethod(Class cls) {
    Class cur = cls;
    while (cur != null && cur != Object.class) {
        Method[] methods = cur.getDeclaredMethods();
        for (int i = 0; i < methods.length; i++) {
            Method method = methods[i];
            if (method.getReturnType() != Void.TYPE) continue;
            if ((method.getModifiers() & 8) != 0) continue;
            Class[] params = method.getParameterTypes();
            if (params.length == 1 && List.class.isAssignableFrom(params[0])) {
                method.setAccessible(true);
                return method;
            }
        }
        cur = cur.getSuperclass();
    }
    return null;
}

Field cgFindListField(Class cls) {
    Class cur = cls;
    while (cur != null && cur != Object.class) {
        Field[] fields = cur.getDeclaredFields();
        for (int i = 0; i < fields.length; i++) {
            if (!List.class.isAssignableFrom(fields[i].getType())) continue;
            if ((fields[i].getModifiers() & 8) != 0) continue;
            fields[i].setAccessible(true);
            return fields[i];
        }
        cur = cur.getSuperclass();
    }
    return null;
}

boolean cgFindConvFill(Object adapter) {
    if (cgConvFill != null && cgConvHolderField != null && cgConvRows != null) {
        cgInstallFillHook();
        return true;
    }
    int count = cgAdapterCount(adapter);
    Class cur = adapter.getClass();
    while (cur != null && cur != Object.class) {
        String cn = cur.getName();
        if (cn.startsWith("java.") || cn.startsWith("android.") || cn.startsWith("androidx.")) break;
        Field[] fields = cur.getDeclaredFields();
        for (int i = 0; i < fields.length; i++) {
            Field field = fields[i];
            if ((field.getModifiers() & 8) != 0 || field.getType().isPrimitive()) continue;
            if (!cgHolderLooksLikeConv(field.getType())) continue;
            field.setAccessible(true);
            Object holder = null;
            try {
                holder = field.get(adapter);
            } catch (Throwable ignored) {}
            if (holder == null) continue;
            Field rowsField = cgFindListField(holder.getClass());
            Method fill = cgFindFillMethod(holder.getClass());
            if (rowsField == null || fill == null) continue;
            Object rows = null;
            try {
                rows = rowsField.get(holder);
            } catch (Throwable ignored) {}
            if (!(rows instanceof List)) continue;
            int size = ((List) rows).size();
            if (count > 0 && size != count) continue;
            cgConvHolderField = field;
            cgConvRows = rowsField;
            cgConvFill = fill;
            cgInstallFillHook();
            cgLog("[聊天分组][filter] t=" + System.currentTimeMillis() + " line=889 convFill holder="
                + field.getName() + ":" + holder.getClass().getName()
                + " fill=" + fill.getName() + " rows=" + rowsField.getName() + " size=" + size);
            return true;
        }
        cur = cur.getSuperclass();
    }
    return false;
}

List cgReadConvRows(Object adapter) {
    if (cgConvHolderField == null || cgConvRows == null) return null;
    try {
        Object holder = cgConvHolderField.get(adapter);
        if (holder == null) return null;
        Object rows = cgConvRows.get(holder);
        if (rows instanceof List) return (List) rows;
    } catch (Throwable e) {
        cgLog("[聊天分组][filter] t=" + System.currentTimeMillis() + " line=907 conv rows err=" + e);
    }
    return null;
}

boolean cgApplyPrivateListInner() {
    Object adapter = cgListAdapter;
    if (adapter == null || !cgFindConvFill(adapter)) return false;
    int raw = cgIndexNames.size();
    if (!cgIndexReady) {
        List source = cgReadConvRows(adapter);
        if (source == null) return false;
        raw = source.size();
        cgBuildIndex(source);
    } else if (!cgHoldingFilter) {
        List source = cgReadConvRows(adapter);
        int live = source == null ? 0 : source.size();
        if (live > raw) {
            raw = live;
            cgBuildIndex(source);
        }
    }
    List filtered = cgFilterFromIndex();
    Object holder = cgConvHolderField.get(adapter);
    cgConvFill.invoke(holder, new Object[]{filtered});
    cgClearPositionMap(adapter);
    cgSyncListCount();
    int count = cgAdapterCount(adapter);
    if (count != filtered.size()) {
        cgListSwapped = false;
        cgLog("[聊天分组][filter] t=" + System.currentTimeMillis() + " line=937 fill miss raw=" + raw
            + " hit=" + filtered.size() + " count=" + count);
        return false;
    }
    cgFilteredRows = filtered;
    cgSourceSize = raw;
    cgHoldingFilter = true;
    cgListSwapped = true;
    cgLog("[聊天分组][filter] t=" + System.currentTimeMillis() + " line=945 fill raw=" + raw + " hit=" + filtered.size());
    return true;
}

boolean cgApplyPrivateList() {
    if (cgListAdapter == null) return false;
    if (cgApplying) return cgListSwapped;
    cgApplying = true;
    boolean ok = false;
    try {
        ok = cgApplyPrivateListInner();
    } catch (Throwable e) {
        cgLog("[聊天分组][filter] t=" + System.currentTimeMillis() + " line=957 fill err=" + e);
        ok = false;
    } finally {
        cgApplying = false;
    }
    return ok;
}

void cgRestoreFullList() {
    cgShowPrivate = false;
    cgHoldingFilter = false;
    cgListSwapped = false;
    cgFilteredRows = null;
    cgSourceRows = null;
    cgSourceSize = -1;
    if (cgListAdapter instanceof BaseAdapter) {
        ((BaseAdapter) cgListAdapter).notifyDataSetChanged();
    }
    if (cgHost instanceof ListView) ((ListView) cgHost).invalidateViews();
}

void cgInstallCountHook() {
    if (cgCountHooked || cgListGetCount == null || cgListAdapter == null) return;
    cgCountHooked = true;
    cgAddHook(hookAfter(cgListGetCount, new Consumer() {
        public void accept(Object value) {
            if (!cgListSwapped || cgFilteredRows == null) return;
            try {
                XC_MethodHook.MethodHookParam param = (XC_MethodHook.MethodHookParam) value;
                if (!cgSame(param.thisObject, cgListAdapter)) return;
                param.setResult(Integer.valueOf(cgFilteredRows.size()));
            } catch (Throwable ignored) {}
        }
    }));
    cgLog("[聊天分组][hook] t=" + System.currentTimeMillis() + " line=991 count hook");
}

void cgClearPositionMap(Object adapter) {
    if (adapter == null) return;
    Class cur = adapter.getClass();
    while (cur != null && cur != Object.class) {
        String cn = cur.getName();
        if (cn.startsWith("java.") || cn.startsWith("android.") || cn.startsWith("androidx.")) break;
        Field[] fields = cur.getDeclaredFields();
        for (int i = 0; i < fields.length; i++) {
            Field field = fields[i];
            if ((field.getModifiers() & 8) != 0) continue;
            if (field.getType().getName().indexOf("ConcurrentHashMap") < 0) continue;
            try {
                field.setAccessible(true);
                Object map = field.get(adapter);
                if (!(map instanceof Map)) continue;
                int size = ((Map) map).size();
                if (size == 0) continue;
                ((Map) map).clear();
                cgLog("[聊天分组][filter] t=" + System.currentTimeMillis() + " line=1012 clear pos field="
                    + field.getName() + " size=" + size);
            } catch (Throwable e) {
                cgLog("[聊天分组][filter] t=" + System.currentTimeMillis() + " line=1015 clear pos err=" + e);
            }
        }
        cur = cur.getSuperclass();
    }
}

void cgSyncListCount() {
    if (!(cgHost instanceof ListView)) return;
    ListView list = (ListView) cgHost;
    android.widget.ListAdapter adapter = list.getAdapter();
    if (adapter == null) return;
    int count = adapter.getCount();
    Class cur = list.getClass();
    while (cur != null && cur != Object.class) {
        try {
            Field field = cur.getDeclaredField("mItemCount");
            field.setAccessible(true);
            int old = field.getInt(list);
            if (old == count) return;
            field.setInt(list, count);
            cgLog("[聊天分组][filter] t=" + System.currentTimeMillis() + " line=1036 sync count old="
                + old + " now=" + count);
            return;
        } catch (Throwable ignored) {}
        cur = cur.getSuperclass();
    }
}

String cgReadIndexedName(Object row, Field direct, Field holder, Field inner) {
    try {
        if (direct != null) {
            Object v = direct.get(row);
            return v instanceof String ? (String) v : "";
        }
        if (holder == null || inner == null) return "";
        Object wrapped = holder.get(row);
        if (wrapped == null) return "";
        Object v = inner.get(wrapped);
        return v instanceof String ? (String) v : "";
    } catch (Throwable e) {
        return "";
    }
}

void cgBuildIndex(List source) {
    cgIndexRows.clear();
    cgIndexNames.clear();
    cgIndexReady = false;
    if (source == null) return;
    long started = System.currentTimeMillis();
    int raw = source.size();
    Field direct = null;
    Field holder = null;
    Field inner = null;
    Class rowClass = null;
    for (int i = 0; i < raw; i++) {
        Object row = source.get(i);
        String username = "";
        if (row != null && !(row instanceof String) && !(row instanceof View)) {
            Class cls = row.getClass();
            if (rowClass == null || !rowClass.equals(cls)) {
                rowClass = cls;
                Object[] path = cgNamePath(cls);
                direct = (Field) path[0];
                holder = (Field) path[1];
                inner = (Field) path[2];
            }
            username = cgReadIndexedName(row, direct, holder, inner);
        }
        cgIndexRows.add(row);
        cgIndexNames.add(username);
    }
    cgIndexReady = true;
    cgLog("[聊天分组][filter] t=" + System.currentTimeMillis() + " line=1089 index raw=" + raw
        + " costMs=" + (System.currentTimeMillis() - started));
}

List cgFilterFromIndex() {
    List filtered = new ArrayList();
    HashSet members = cgActiveMembers;
    boolean custom = members != null;
    int raw = cgIndexNames.size();
    long started = System.currentTimeMillis();
    for (int i = 0; i < raw; i++) {
        String username = String.valueOf(cgIndexNames.get(i));
        boolean keep;
        if (custom) keep = username.length() > 0 && members.contains(username);
        else keep = cgKeepPrivate(username);
        if (keep) filtered.add(cgIndexRows.get(i));
    }
    cgLog("[聊天分组][filter] t=" + System.currentTimeMillis() + " line=1106 pick raw=" + raw
        + " hit=" + filtered.size() + " custom=" + custom
        + " costMs=" + (System.currentTimeMillis() - started));
    return filtered;
}

List cgFilterPrivateRows(List source) {
    cgBuildIndex(source);
    return cgFilterFromIndex();
}

void cgInstallFillHook() {
    if (cgFillHooked || cgConvFill == null) return;
    cgFillHooked = true;
    cgAddHook(hookBefore(cgConvFill, new Consumer() {
        public void accept(Object value) {
            if (!cgShowPrivate || cgApplying) return;
            try {
                XC_MethodHook.MethodHookParam param = (XC_MethodHook.MethodHookParam) value;
                if (cgListAdapter == null || cgConvHolderField == null) return;
                Object holder = cgConvHolderField.get(cgListAdapter);
                if (holder == null || !cgSame(param.thisObject, holder)) return;
                if (param.args == null || param.args.length < 1 || !(param.args[0] instanceof List)) return;
                List incoming = (List) param.args[0];
                if (!cgIndexReady || incoming.size() >= cgIndexNames.size()) cgBuildIndex(incoming);
                cgHoldingFilter = true;
                param.args[0] = cgFilterFromIndex();
            } catch (Throwable e) {
                cgLog("[聊天分组][filter] t=" + System.currentTimeMillis() + " line=1134 fill hook err=" + e);
            }
        }
    }));
    cgLog("[聊天分组][hook] t=" + System.currentTimeMillis() + " line=1138 fill hook");
}

void cgOnListNotified() {
    if (cgFillHooked || cgApplying || cgRefillPosted || cgFallbackHooked || !cgShowPrivate || cgListAdapter == null) return;
    if (!(cgHost instanceof View)) return;
    cgRefillPosted = true;
    try {
        ((View) cgHost).post(new Runnable() {
            public void run() {
                cgRefillPosted = false;
                try {
                    if (cgApplying || cgFallbackHooked || !cgShowPrivate || cgListAdapter == null) return;
                    if (cgApplyPrivateList() && cgHost instanceof ListView) {
                        ((ListView) cgHost).invalidateViews();
                    }
                } catch (Throwable e) {
                    cgLog("[聊天分组][filter] t=" + System.currentTimeMillis() + " line=1155 refill err=" + e);
                }
            }
        });
    } catch (Throwable e) {
        cgRefillPosted = false;
        cgLog("[聊天分组][filter] t=" + System.currentTimeMillis() + " line=1161 refill post err=" + e);
    }
}

void cgHookFallback(View host) {
    if (cgFallbackHooked || !(host instanceof ListView)) return;
    android.widget.ListAdapter adapter = ((ListView) host).getAdapter();
    if (adapter instanceof HeaderViewListAdapter) {
        adapter = ((HeaderViewListAdapter) adapter).getWrappedAdapter();
    }
    if (adapter == null) return;
    final Class owner = adapter.getClass();
    final Method getCount = cgListGetCount != null ? cgListGetCount : cgFindDeclared(owner, "getCount", 0, Integer.TYPE);
    final Method getItem = cgListGetItem != null ? cgListGetItem : cgFindDeclared(owner, "getItem", 1, null);
    final Method getView = cgFindDeclared(owner, "getView", 3, View.class);
    if (getCount == null || getView == null) {
        cgLog("[聊天分组][hook] t=" + System.currentTimeMillis() + " line=1177 list methods missing owner=" + owner.getName());
        return;
    }
    cgFallbackHooked = true;
    cgAddHook(hookAfter(getCount, new Consumer() {
        public void accept(Object value) {
            if (cgRebuilding) return;
            try {
                XC_MethodHook.MethodHookParam param = (XC_MethodHook.MethodHookParam) value;
                if (param.thisObject == null || !owner.isInstance(param.thisObject)) return;
                if (!cgShowPrivate) {
                    cgVisible = null;
                    return;
                }
                Object rawObj = param.getResult();
                int raw = rawObj instanceof Number ? ((Number) rawObj).intValue() : 0;
                if (cgVisible != null && cgVisibleRaw == raw) {
                    param.setResult(Integer.valueOf(cgVisible.size()));
                    return;
                }
                cgRebuilding = true;
                List visible;
                try {
                    visible = cgBuildVisible(param.thisObject, raw, getItem);
                } finally {
                    cgRebuilding = false;
                }
                cgVisible = visible;
                cgVisibleRaw = raw;
                param.setResult(Integer.valueOf(visible.size()));
            } catch (Throwable e) {
                cgRebuilding = false;
                cgLog("[聊天分组][filter] t=" + System.currentTimeMillis() + " line=1209 getCount err=" + e);
            }
        }
    }));
    Consumer remap = new Consumer() {
        public void accept(Object value) {
            if (cgRebuilding || !cgShowPrivate || cgVisible == null) return;
            try {
                XC_MethodHook.MethodHookParam param = (XC_MethodHook.MethodHookParam) value;
                if (param.thisObject == null || !owner.isInstance(param.thisObject)) return;
                if (param.args == null || param.args.length < 1 || !(param.args[0] instanceof Number)) return;
                int pos = ((Number) param.args[0]).intValue();
                if (pos >= 0 && pos < cgVisible.size()) param.args[0] = cgVisible.get(pos);
            } catch (Throwable e) {
                cgLog("[聊天分组][filter] t=" + System.currentTimeMillis() + " line=1223 remap err=" + e);
            }
        }
    };
    cgAddHook(hookBefore(getView, remap));
    if (getItem != null) cgAddHook(hookBefore(getItem, remap));
    cgLog("[聊天分组][hook] t=" + System.currentTimeMillis() + " line=1229 fallback owner=" + owner.getName());
}

void cgHookListAdapter(View host) {
    if (!(host instanceof ListView)) return;
    android.widget.ListAdapter adapter = ((ListView) host).getAdapter();
    if (adapter instanceof HeaderViewListAdapter) {
        adapter = ((HeaderViewListAdapter) adapter).getWrappedAdapter();
    }
    if (adapter == null) {
        cgLog("[聊天分组][hook] t=" + System.currentTimeMillis() + " line=1239 list adapter=null");
        return;
    }
    cgListAdapter = adapter;
    Class owner = adapter.getClass();
    cgListGetCount = cgFindDeclared(owner, "getCount", 0, Integer.TYPE);
    cgListGetItem = cgFindDeclared(owner, "getItem", 1, null);
    if (!cgListNotifyHooked) {
        Method notify = cgFindDeclared(owner, "notifyDataSetChanged", 0, Void.TYPE);
        if (notify != null) {
            cgListNotifyHooked = true;
            cgAddHook(hookAfter(notify, new Consumer() {
                public void accept(Object value) {
                    try {
                        cgOnListNotified();
                    } catch (Throwable e) {
                        cgLog("[聊天分组][filter] t=" + System.currentTimeMillis() + " line=1255 notify err=" + e);
                    }
                }
            }));
        }
    }
    cgSyncFilterState();
    if (cgShowPrivate && !cgApplyPrivateList()) cgHookFallback(host);
    if (cgShowPrivate && host instanceof ListView) ((ListView) host).invalidateViews();
    cgLog("[聊天分组][hook] t=" + System.currentTimeMillis() + " line=1264 list owner=" + owner.getName()
        + " swapped=" + cgListSwapped);
}

View cgFindInTree(View root, int depth) {
    if (root == null || depth > 14) return null;
    if (cgRecyclerClass != null && cgRecyclerClass.isInstance(root)) return root;
    String cn = root.getClass().getName();
    if (cn.indexOf("ConversationRecyclerView") >= 0 || cn.indexOf("ConversationListView") >= 0) return root;
    if (!(root instanceof ViewGroup)) return null;
    ViewGroup group = (ViewGroup) root;
    for (int i = 0; i < group.getChildCount(); i++) {
        View found = cgFindInTree(group.getChildAt(i), depth + 1);
        if (found != null) return found;
    }
    return null;
}

View cgFindHost(Object mainUi) {
    Class listClass = findClass("com.tencent.mm.ui.conversation.ConversationListView");
    if (mainUi != null) {
        Class cur = mainUi.getClass();
        while (cur != null && cur != Object.class) {
            Field[] fields = cur.getDeclaredFields();
            for (int i = 0; i < fields.length; i++) {
                try {
                    fields[i].setAccessible(true);
                    Object v = fields[i].get(mainUi);
                    if (!(v instanceof View)) continue;
                    View view = (View) v;
                    if (cgRecyclerClass != null && cgRecyclerClass.isInstance(view)) return view;
                    if (listClass != null && listClass.isInstance(view)) return view;
                    String cn = view.getClass().getName();
                    if (cn.indexOf("ConversationRecyclerView") >= 0 || cn.indexOf("ConversationListView") >= 0) {
                        return view;
                    }
                } catch (Throwable ignored) {}
            }
            cur = cur.getSuperclass();
        }
    }
    Object act = getTopActivity();
    if (act == null) return null;
    try {
        Object content = invokeMethod(act, "findViewById", 1, new Object[]{Integer.valueOf(android.R.id.content)});
        if (content instanceof View) return cgFindInTree((View) content, 0);
    } catch (Throwable e) {
        cgLog("[聊天分组][ui] t=" + System.currentTimeMillis() + " line=1311 content err=" + e);
    }
    return null;
}

boolean cgAddHeader(View host, View header) {
    Object target = host;
    Method add = firstMethod(host, "addHeaderView", 1);
    if (add == null && cgMainUi != null) {
        Class cur = cgMainUi.getClass();
        while (cur != null && add == null && cur != Object.class) {
            Field[] fields = cur.getDeclaredFields();
            for (int i = 0; i < fields.length && add == null; i++) {
                try {
                    fields[i].setAccessible(true);
                    Object wrap = fields[i].get(cgMainUi);
                    if (wrap == null) continue;
                    Method found = firstMethod(wrap, "addHeaderView", 1);
                    if (found != null) {
                        add = found;
                        target = wrap;
                    }
                } catch (Throwable ignored) {}
            }
            cur = cur.getSuperclass();
        }
    }
    if (add == null) {
        // 8.0.80 的首页列表是 RecyclerView：没有 addHeaderView，改用外层包装。
        return cgWrapWithHeader(host, header);
    }
    try {
        add.setAccessible(true);
        add.invoke(target, new Object[]{header});
        cgLog("[聊天分组][ui] t=" + System.currentTimeMillis() + " line=1342 addHeader " + add.getDeclaringClass().getName());
        return true;
    } catch (Throwable e) {
        cgLog("[聊天分组][ui] t=" + System.currentTimeMillis() + " line=1345 addHeader err=" + e);
        return false;
    }
}

boolean cgWrapWithHeader(View host, View header) {
    if (host == null || header == null) return false;
    if (cgWrappedHost == host && cgWrapper != null && cgWrapper.isAttachedToWindow()) return true;
    ViewParent parentRaw = host.getParent();
    if (!(parentRaw instanceof ViewGroup)) {
        cgLog("[分组][ui] wrap parent miss host=" + host.getClass().getName());
        return false;
    }
    ViewGroup parent = (ViewGroup) parentRaw;
    int index = parent.indexOfChild(host);
    ViewGroup.LayoutParams hostParams = host.getLayoutParams();
    parent.removeViewAt(index);
    LinearLayout wrapper = new LinearLayout(host.getContext());
    wrapper.setOrientation(LinearLayout.VERTICAL);
    wrapper.addView(header, new LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    wrapper.addView(host, new LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
    if (hostParams != null) {
        parent.addView(wrapper, index, hostParams);
    } else {
        parent.addView(wrapper, index);
    }
    cgWrappedHost = host;
    cgWrapper = wrapper;
    cgLog("[分组][ui] wrap ok host=" + host.getClass().getName()
        + " parent=" + parent.getClass().getName());
    return true;
}

void cgUnwrapHost() {
    if (cgWrappedHost == null || cgWrapper == null) return;
    try {
        ViewGroup parent = cgWrapper.getParent() instanceof ViewGroup
            ? (ViewGroup) cgWrapper.getParent() : null;
        if (parent != null) {
            int index = parent.indexOfChild(cgWrapper);
            ViewGroup.LayoutParams params = cgWrapper.getLayoutParams();
            cgWrapper.removeView(cgWrappedHost);
            parent.removeViewAt(index);
            if (params != null) parent.addView(cgWrappedHost, index, params);
            else parent.addView(cgWrappedHost, index);
        }
    } catch (Throwable e) {
        cgLog("[分组][ui] unwrap err=" + e);
    } finally {
        cgWrappedHost = null;
        cgWrapper = null;
    }
}

void cgRemoveHeader(View host, View header) {
    if (host == null || header == null) return;
    Method remove = firstMethod(host, "removeHeaderView", 1);
    if (remove == null) return;
    try {
        remove.setAccessible(true);
        remove.invoke(host, new Object[]{header});
    } catch (Throwable e) {
        cgLog("[聊天分组][ui] t=" + System.currentTimeMillis() + " line=1358 removeHeader err=" + e);
    }
}

void cgDetach(View view) {
    if (view == null) return;
    try {
        Object parent = view.getParent();
        if (parent instanceof ViewGroup) ((ViewGroup) parent).removeView(view);
    } catch (Throwable e) {
        cgLog("[聊天分组][ui] t=" + System.currentTimeMillis() + " line=1368 detach err=" + e);
    }
}

void cgUninstall() {
    if (cgBarObserver != null && cgBarObserver.isAlive() && cgPreDraw != null) {
        cgBarObserver.removeOnPreDrawListener(cgPreDraw);
    }
    cgBarObserver = null;
    cgRemoveHeader(cgHost, cgBar);
    cgUnwrapHost();
    cgDetach(cgBar);
    cgSpacer = null;
    cgSpacerHeight = -1;
    cgBar = null;
    cgTabRow = null;
    cgHost = null;
    cgInstalled = false;
    cgLog("[聊天分组][ui] t=" + System.currentTimeMillis() + " line=1385 uninstalled");
}

boolean cgBarOnScreen() {
    try {
        return cgBar != null && cgHost != null && cgBar.isAttachedToWindow() && cgHost.isAttachedToWindow();
    } catch (Throwable e) {
        return false;
    }
}

void cgResetIndex() {
    cgVisible = null;
    cgVisibleRaw = -1;
    cgIndexRows.clear();
    cgIndexNames.clear();
    cgIndexReady = false;
    cgHoldingFilter = false;
    cgListSwapped = false;
    cgFilteredRows = null;
    cgSourceRows = null;
    cgSourceSize = -1;
}

void cgInstall(Object mainUi) {
    if (cgInstalled) return;
    if (mainUi != null) cgMainUi = mainUi;
    View host = cgFindHost(cgMainUi);
    if (host == null) {
        cgLog("[聊天分组][ui] t=" + System.currentTimeMillis() + " line=1414 host=null");
        return;
    }
    ViewGroup parent = host.getParent() instanceof ViewGroup ? (ViewGroup) host.getParent() : null;
    if (parent == null) {
        cgLog("[聊天分组][ui] t=" + System.currentTimeMillis() + " line=1419 parent=null host=" + host.getClass().getName());
        return;
    }
    cgHost = host;
    Context ctx = host.getContext();
    cgSweepOldBars(host);
    cgBar = cgBuildBar(ctx);
    boolean headed = cgAddHeader(host, cgBar);
    if (!headed) {
        cgDetach(cgBar);
        cgBar = null;
        cgTabRow = null;
        cgHost = null;
        cgLog("[聊天分组][ui] t=" + System.currentTimeMillis() + " line=1432 header failed");
        return;
    }
    cgInstalled = true;
    cgTryPlaceBelowBanner();
    if (host instanceof ListView) cgHookListAdapter(host);
    else cgCaptureMvvmList(host);
    cgLog("[聊天分组][ui] t=" + System.currentTimeMillis() + " line=1439 installed host=" + host.getClass().getName()
        + " parent=" + parent.getClass().getName());
}

void cgEnsureInstalled(Object mainUi) {
    if (mainUi != null) cgMainUi = mainUi;
    if (cgBarOnScreen()) return;
    cgLog("[聊天分组][ui] t=" + System.currentTimeMillis() + " line=1446 ensure reinstall");
    cgUninstall();
    cgInstall(cgMainUi);
}

void cgHookTabCreate() {
    try {
        Object members = findMemberList(new String[]{"MicroMsg.MainUI", "onTabCreate, %d"});
        Method method = cgPick(members, 1, Void.TYPE);
        if (method == null) method = cgPick(members, -1, Void.TYPE);
        if (method == null) {
            cgLog("[聊天分组][hook] t=" + System.currentTimeMillis() + " line=1457 onTabCreate miss");
            toast("聊天分组：未找到会话页入口");
            return;
        }
        cgAddHook(hookAfter(method, new Consumer() {
            public void accept(Object value) {
                try {
                    XC_MethodHook.MethodHookParam param = (XC_MethodHook.MethodHookParam) value;
                    cgLog("[聊天分组][hook] t=" + System.currentTimeMillis() + " line=1465 onTabCreate");
                    cgEnsureInstalled(param.thisObject);
                } catch (Throwable e) {
                    cgLog("[聊天分组][hook] t=" + System.currentTimeMillis() + " line=1468 onTabCreate err=" + e);
                }
            }
        }));
        cgLog("[聊天分组][hook] t=" + System.currentTimeMillis() + " line=1472 hooked " + method.getDeclaringClass().getName() + "." + method.getName());
    } catch (Throwable e) {
        cgLog("[聊天分组][hook] t=" + System.currentTimeMillis() + " line=1474 onTabCreate err=" + e);
    }
}

void cgHookResume() {
    try {
        Class launcher = findClass("com.tencent.mm.ui.LauncherUI");
        if (launcher == null) return;
        Method onResume = firstMethod(launcher, "onResume", 0);
        if (onResume == null) return;
        cgAddHook(hookAfter(onResume, new Consumer() {
            public void accept(Object value) {
                try {
                    cgEnsureInstalled(null);
                } catch (Throwable e) {
                    cgLog("[聊天分组][hook] t=" + System.currentTimeMillis() + " line=1489 resume err=" + e);
                }
            }
        }));
        cgLog("[聊天分组][hook] t=" + System.currentTimeMillis() + " line=1493 LauncherUI.onResume");
    } catch (Throwable e) {
        cgLog("[聊天分组][hook] t=" + System.currentTimeMillis() + " line=1495 resume err=" + e);
    }
}

long cgReloadAt = 0;

boolean cgIsReloadCmd(String text) {
    if (text == null) return false;
    String t = text.replace('\u3000', ' ').trim();
    if (t.startsWith("\uFF03")) t = "#" + t.substring(1);
    int nl = t.lastIndexOf('\n');
    if (nl >= 0 && nl < t.length() - 1) t = t.substring(nl + 1).trim();
    return "#分组".equals(t);
}

void cgReloadGroups() {
    long started = System.currentTimeMillis();
    cgLoadCustomGroups();
    cgSyncFilterState();
    cgResetIndex();
    cgUninstall();
    cgInstall(cgMainUi);
    if (!cgBarOnScreen()) cgInstall(null);
    if (cgTabRow != null) cgRebuildTabs();
    if (!cgShowPrivate) {
        cgRestoreFullList();
    } else if (cgHost instanceof ListView) {
        if (!cgListSwapped && !cgApplyPrivateList()) cgHookFallback((View) cgHost);
        ((ListView) cgHost).invalidateViews();
        ((ListView) cgHost).setSelection(0);
    }
    boolean shown = cgBarOnScreen();
    toast(shown ? "分组已重新加载" : "返回聊天页后会重新显示分组");
    cgLog("[聊天分组][ui] t=" + System.currentTimeMillis() + " line=1528 reload shown=" + shown
        + " mode=" + cgMode() + " groups=" + cgGroupIds.size()
        + " costMs=" + (System.currentTimeMillis() - started));
}

void cgPostReload() {
    long now = System.currentTimeMillis();
    if (now - cgReloadAt < 1500) return;
    cgReloadAt = now;
    cgRunUi(new Runnable() {
        public void run() {
            try {
                cgReloadGroups();
            } catch (Throwable e) {
                cgLog("[聊天分组][ui] t=" + System.currentTimeMillis() + " line=1542 reload err=" + e);
                toast("分组重新加载失败");
            }
        }
    });
}

boolean onClickSendBtn(String text) {
    try {
        if (!cgIsReloadCmd(text)) return false;
        cgLog("[聊天分组][ui] t=" + System.currentTimeMillis() + " line=1552 cmd=#分组");
        cgPostReload();
        return true;
    } catch (Throwable e) {
        cgLog("[聊天分组][ui] t=" + System.currentTimeMillis() + " line=1556 cmd err=" + e);
        return false;
    }
}

void onHandleMsg(Object msg) {
    try {
        if (msg == null || !msg.isSend() || !msg.isText()) return;
        if (!cgIsReloadCmd(String.valueOf(msg.getContent()))) return;
        cgLog("[聊天分组][ui] t=" + System.currentTimeMillis() + " line=1565 msg=#分组");
        cgPostReload();
    } catch (Throwable e) {
        cgLog("[聊天分组][ui] t=" + System.currentTimeMillis() + " line=1568 msg err=" + e);
    }
}

void onLoad() {
    cgLog("[聊天分组][onLoad] t=" + System.currentTimeMillis() + " line=1573 wx=" + hostVerName);
    try {
        cgResolveRecyclerClass();
        cgHookRecycler();
        cgHookTabCreate();
        cgHookResume();
        cgInstall(null);
        cgLog("[聊天分组][onLoad] t=" + System.currentTimeMillis() + " line=1580 installed=" + cgInstalled
            + " recycler=" + cgRecyclerHooked);
    } catch (Throwable e) {
        cgLog("[聊天分组][onLoad] t=" + System.currentTimeMillis() + " line=1583 err=" + e);
        toast("聊天分组加载失败");
    }
}

void onUnload() {
    try {
        cgRestoreFullList();
        cgUninstall();
        for (int i = 0; i < cgHookHandles.size(); i++) {
            try { unhook(cgHookHandles.get(i)); } catch (Throwable ignored) {}
        }
        cgHookHandles.clear();
        cgVisible = null;
        cgMvvmList = null;
        cgLog("[聊天分组][onUnload] t=" + System.currentTimeMillis() + " line=1598 unloaded");
    } catch (Throwable e) {
        cgLog("[聊天分组][onUnload] t=" + System.currentTimeMillis() + " line=1600 err=" + e);
    }
}

int cgGroupIndex(String id) {
    if (id == null) return -1;
    cgLoadCustomGroups();
    for (int i = 0; i < cgGroupIds.size(); i++) {
        if (id.equals(String.valueOf(cgGroupIds.get(i)))) return i;
    }
    return -1;
}

void cgLoadCustomGroups() {
    cgGroupIds.clear();
    cgGroupNames.clear();
    String raw = getString("customGroups", "");
    if (raw == null || raw.length() == 0) return;
    int start = 0;
    while (start < raw.length()) {
        int nl = raw.indexOf('\n', start);
        if (nl < 0) nl = raw.length();
        String line = raw.substring(start, nl);
        start = nl + 1;
        int tab = line.indexOf('\t');
        if (tab <= 0 || tab >= line.length() - 1) continue;
        String id = line.substring(0, tab);
        String name = line.substring(tab + 1);
        if ("all".equals(id) || "private".equals(id)) continue;
        cgGroupIds.add(id);
        cgGroupNames.add(name);
    }
}

void cgSaveCustomGroups() {
    StringBuilder sb = new StringBuilder();
    for (int i = 0; i < cgGroupIds.size(); i++) {
        if (i > 0) sb.append('\n');
        sb.append(cgGroupIds.get(i)).append('\t').append(cgGroupNames.get(i));
    }
    putString("customGroups", sb.toString());
}

HashSet cgMembersOf(String id) {
    HashSet set = new HashSet();
    String raw = getString("mem_" + id, "");
    if (raw == null || raw.length() == 0) return set;
    int start = 0;
    while (start < raw.length()) {
        int nl = raw.indexOf('\n', start);
        if (nl < 0) nl = raw.length();
        String wxid = raw.substring(start, nl);
        start = nl + 1;
        if (wxid.length() > 0) set.add(wxid);
    }
    return set;
}

void cgSaveMembers(String id, HashSet selected) {
    StringBuilder sb = new StringBuilder();
    Object[] arr = selected.toArray();
    for (int i = 0; i < arr.length; i++) {
        if (i > 0) sb.append('\n');
        sb.append(String.valueOf(arr[i]));
    }
    putString("mem_" + id, sb.toString());
    if (id.equals(cgMode())) {
        cgActiveMembers = cgMembersOf(id);
        cgShowPrivate = true;
        if (!cgFallbackHooked && !cgApplyPrivateList()) cgHookFallback(cgHost);
        if (cgHost instanceof ListView) {
            ((ListView) cgHost).invalidateViews();
            ((ListView) cgHost).setSelection(0);
        }
    }
    toast("已保存 " + selected.size() + " 个");
    cgLog("[聊天分组][ui] t=" + System.currentTimeMillis() + " line=1676 members id=" + id + " size=" + selected.size());
}

String cgCleanGroupName(String name) {
    if (name == null) return "";
    String text = name.trim();
    text = text.replace('\n', ' ');
    text = text.replace('\t', ' ');
    return text.trim();
}

void cgPromptNewGroup() {
    showModuleInputDialog("增加分组", "填写分组名称。全部和私聊是固定分组，不能用这两个名字。", "", "分组名", new Consumer() {
        public void accept(Object value) {
            String name = cgCleanGroupName(value == null ? "" : String.valueOf(value));
            if (name.length() == 0) {
                toast("分组名不能为空");
                return;
            }
            if ("全部".equals(name) || "私聊".equals(name)) {
                toast("全部和私聊是固定分组");
                return;
            }
            cgLoadCustomGroups();
            for (int i = 0; i < cgGroupNames.size(); i++) {
                if (name.equals(String.valueOf(cgGroupNames.get(i)))) {
                    toast("分组已存在");
                    return;
                }
            }
            String id = "c" + System.currentTimeMillis();
            cgGroupIds.add(id);
            cgGroupNames.add(name);
            cgSaveCustomGroups();
            putString("mem_" + id, "");
            cgRebuildTabs();
            toast("已增加分组");
            cgOpenGroupMenu(id, name);
        }
    });
}

void cgDeleteGroup(String id) {
    cgLoadCustomGroups();
    int found = cgGroupIndex(id);
    if (found < 0) return;
    cgGroupIds.remove(found);
    cgGroupNames.remove(found);
    cgSaveCustomGroups();
    putString("mem_" + id, "");
    if (id.equals(getString("mode", "all"))) {
        putString("mode", "all");
        cgActiveMembers = null;
        cgRestoreFullList();
    }
    cgRebuildTabs();
    toast("已删除分组");
}

void cgRenameGroup(final String id, final String oldName) {
    showModuleInputDialog("修改名称", "全部和私聊不能改名。", oldName, "分组名", new Consumer() {
        public void accept(Object value) {
            String name = cgCleanGroupName(value == null ? "" : String.valueOf(value));
            if (name.length() == 0) {
                toast("分组名不能为空");
                return;
            }
            if ("全部".equals(name) || "私聊".equals(name)) {
                toast("全部和私聊是固定分组");
                return;
            }
            if (name.equals(oldName)) {
                toast("名称没有变化");
                return;
            }
            cgLoadCustomGroups();
            int found = cgGroupIndex(id);
            if (found < 0) return;
            for (int i = 0; i < cgGroupNames.size(); i++) {
                if (i != found && name.equals(String.valueOf(cgGroupNames.get(i)))) {
                    toast("分组已存在");
                    return;
                }
            }
            cgGroupNames.set(found, name);
            cgSaveCustomGroups();
            cgRebuildTabs();
            toast("已修改名称");
            cgLog("[聊天分组][ui] t=" + System.currentTimeMillis() + " line=1764 rename id=" + id
                + " name=" + name);
        }
    });
}

void cgConfirmDeleteGroup(final String id, final String name) {
    showModuleConfirmDialog("删除分组", "删除「" + name + "」？名单会一起去掉。全部和私聊不能删除。", new Consumer() {
        public void accept(Object confirmed) {
            if (Boolean.TRUE.equals(confirmed)) cgDeleteGroup(id);
        }
    });
}

void cgMoveGroup(int from, int to) {
    cgLoadCustomGroups();
    int n = cgGroupIds.size();
    if (from < 0 || to < 0 || from >= n || to >= n || from == to) return;
    Object id = cgGroupIds.get(from);
    Object name = cgGroupNames.get(from);
    ArrayList restIds = new ArrayList();
    ArrayList restNames = new ArrayList();
    for (int i = 0; i < n; i++) {
        if (i == from) continue;
        restIds.add(cgGroupIds.get(i));
        restNames.add(cgGroupNames.get(i));
    }
    cgGroupIds.clear();
    cgGroupNames.clear();
    for (int i = 0; i < restIds.size(); i++) {
        if (i == to) {
            cgGroupIds.add(id);
            cgGroupNames.add(name);
        }
        cgGroupIds.add(restIds.get(i));
        cgGroupNames.add(restNames.get(i));
    }
    if (cgGroupIds.size() < n) {
        cgGroupIds.add(id);
        cgGroupNames.add(name);
    }
    cgSaveCustomGroups();
    cgRebuildTabs();
    cgLog("[聊天分组][ui] t=" + System.currentTimeMillis() + " line=1807 order from=" + from
        + " to=" + to + " name=" + name);
}

void cgApplyGroupMove(int index, int action) {
    cgLoadCustomGroups();
    int n = cgGroupIds.size();
    if (index < 0 || index >= n) return;
    if (action == 0 || action == 2) {
        if (index == 0) {
            toast("已经在自定义分组最前面");
            return;
        }
        cgMoveGroup(index, action == 0 ? index - 1 : 0);
        return;
    }
    if (action == 1 || action == 3) {
        if (index == n - 1) {
            toast("已经在自定义分组最后面");
            return;
        }
        cgMoveGroup(index, action == 1 ? index + 1 : n - 1);
    }
}

void cgOpenMoveMenu(final int index) {
    cgLoadCustomGroups();
    if (index < 0 || index >= cgGroupIds.size()) return;
    final String name = String.valueOf(cgGroupNames.get(index));
    List choices = new ArrayList();
    choices.add("上移");
    choices.add("下移");
    choices.add("移到最前");
    choices.add("移到最后");
    showModuleChoiceDialog(name, "当前是第 " + (index + 1) + " 个自定义分组。全部和私聊仍固定在最前面。", choices, new Consumer() {
        public void accept(Object value) {
            final int action = value instanceof Number ? ((Number) value).intValue() : -1;
            delay(80, new Runnable() {
                public void run() {
                    cgApplyGroupMove(index, action);
                    cgOpenOrderConfig();
                }
            });
        }
    });
}

void cgOpenOrderConfig() {
    cgLoadCustomGroups();
    if (cgGroupIds.size() < 2) {
        toast("至少两个自定义分组才能调整顺序");
        return;
    }
    List choices = new ArrayList();
    for (int i = 0; i < cgGroupNames.size(); i++) {
        choices.add((i + 1) + ". " + String.valueOf(cgGroupNames.get(i)));
    }
    showModuleChoiceDialog("调整顺序", "全部和私聊位置固定。点一个分组后可以上移或下移。", choices, new Consumer() {
        public void accept(Object value) {
            final int index = value instanceof Number ? ((Number) value).intValue() : -1;
            delay(80, new Runnable() {
                public void run() {
                    cgOpenMoveMenu(index);
                }
            });
        }
    });
}

void cgOpenGroupMenu(final String id, final String name) {
    List choices = new ArrayList();
    choices.add("配置名单");
    choices.add("修改名称");
    choices.add("删除分组");
    showModuleChoiceDialog(name, "可以配置名单，或修改分组名称。", choices, new Consumer() {
        public void accept(Object value) {
            int index = value instanceof Number ? ((Number) value).intValue() : -1;
            if (index == 0) {
                delay(80, new Runnable() {
                    public void run() {
                        cgOpenMemberPicker(id, name);
                    }
                });
            } else if (index == 1) {
                delay(80, new Runnable() {
                    public void run() {
                        cgRenameGroup(id, name);
                    }
                });
            } else if (index == 2) {
                delay(80, new Runnable() {
                    public void run() {
                        cgConfirmDeleteGroup(id, name);
                    }
                });
            }
        }
    });
}

void openSettings() {
    cgLoadLogSwitch();
    cgLoadCustomGroups();
    final int customCount = cgGroupIds.size();
    final int orderIndex = customCount + 2;
    final int addIndex = orderIndex + 1;
    final int logIndex = addIndex + 1;
    List choices = new ArrayList();
    choices.add("全部（固定）");
    choices.add("私聊（固定）");
    for (int i = 0; i < customCount; i++) choices.add(String.valueOf(cgGroupNames.get(i)));
    choices.add("调整顺序");
    choices.add("增加分组");
    choices.add(cgLogOn ? "关闭日志" : "开启日志");
    showModuleChoiceDialog("聊天分组", "全部和私聊位置固定，也不能改名。点自定义分组可配置名单或修改名称。", choices, new Consumer() {
        public void accept(Object value) {
            final int index = value instanceof Number ? ((Number) value).intValue() : -1;
            delay(80, new Runnable() {
                public void run() {
                    if (index == 0 || index == 1) {
                        showModuleDialog("固定分组", "全部和私聊不能修改，也不能删除，位置也固定在最前面。");
                        return;
                    }
                    if (index == orderIndex) {
                        cgOpenOrderConfig();
                        return;
                    }
                    if (index == addIndex) {
                        cgPromptNewGroup();
                        return;
                    }
                    if (index == logIndex) {
                        cgSetLog(!cgLogOn);
                        return;
                    }
                    int custom = index - 2;
                    cgLoadCustomGroups();
                    if (custom < 0 || custom >= cgGroupIds.size()) return;
                    cgOpenGroupMenu(String.valueOf(cgGroupIds.get(custom)), String.valueOf(cgGroupNames.get(custom)));
                }
            });
        }
    });
}

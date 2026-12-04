import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.res.Configuration;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.ViewTreeObserver;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

LinearLayout cgTabRow = null;
HorizontalScrollView cgTabScroll = null;
ViewTreeObserver cgBarObserver = null;
ViewTreeObserver.OnPreDrawListener cgPreDraw = null;
int[] cgHostLoc = new int[2];
int[] cgParentLoc = new int[2];
int[] cgBarLoc = new int[2];
int[] cgBannerLoc = new int[2];
View cgCachedBanner = null;
int cgBannerTries = 0;
boolean cgSpacerPlaced = false;
boolean cgSpacerPlaceLogged = false;
int cgSpacerHeight = -1;

int cgDp(Context ctx, int dp) {
    return (int) (dp * ctx.getResources().getDisplayMetrics().density + 0.5f);
}

boolean cgDark(Context ctx) {
    int night = ctx.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
    return night == Configuration.UI_MODE_NIGHT_YES;
}

void cgRunUi(Runnable r) {
    new Handler(Looper.getMainLooper()).post(r);
}

TextView cgMakeTab(Context ctx, String mode, String label) {
    final String tabMode = mode;
    TextView tv = new TextView(ctx);
    tv.setText(label);
    tv.setGravity(Gravity.CENTER);
    tv.setTextSize(15);
    tv.setTag(mode);
    int padH = cgDp(ctx, 8);
    int padV = cgDp(ctx, 6);
    tv.setPadding(padH, padV, padH, padV);
    tv.setSingleLine(true);
    tv.setEllipsize(TextUtils.TruncateAt.END);
    tv.setMaxWidth(cgDp(ctx, 120));
    tv.setMinWidth(cgDp(ctx, 72));
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
    lp.leftMargin = cgDp(ctx, 4);
    lp.rightMargin = cgDp(ctx, 4);
    tv.setLayoutParams(lp);
    tv.setOnClickListener(new View.OnClickListener() {
        public void onClick(View v) {
            cgSelectMode(tabMode);
        }
    });
    return tv;
}

void cgPaintTabs() {
    if (cgTabRow == null) return;
    Context ctx = cgTabRow.getContext();
    boolean dark = cgDark(ctx);
    String mode = cgMode();
    int normal = dark ? Color.parseColor("#E6E6E6") : Color.parseColor("#191919");
    int selected = Color.parseColor("#07C160");
    for (int i = 0; i < cgTabRow.getChildCount(); i++) {
        View child = cgTabRow.getChildAt(i);
        if (!(child instanceof TextView)) continue;
        TextView tv = (TextView) child;
        boolean on = mode.equals(String.valueOf(tv.getTag()));
        tv.setTextColor(on ? selected : normal);
        tv.setTypeface(null, on ? Typeface.BOLD : Typeface.NORMAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(cgDp(ctx, 16));
        bg.setColor(on ? Color.parseColor("#1A07C160") : Color.TRANSPARENT);
        tv.setBackgroundDrawable(bg);
    }
}

void cgFillTabs(Context ctx) {
    if (cgTabRow == null || ctx == null) return;
    cgTabRow.removeAllViews();
    cgLoadCustomGroups();
    boolean stretch = cgGroupIds.isEmpty();
    cgTabRow.addView(cgMakeTab(ctx, "all", "全部"));
    cgTabRow.addView(cgMakeTab(ctx, "private", "私聊"));
    for (int i = 0; i < cgGroupIds.size(); i++) {
        cgTabRow.addView(cgMakeTab(ctx, String.valueOf(cgGroupIds.get(i)), String.valueOf(cgGroupNames.get(i))));
    }
    if (stretch) {
        for (int i = 0; i < cgTabRow.getChildCount(); i++) {
            View child = cgTabRow.getChildAt(i);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            lp.leftMargin = cgDp(ctx, 4);
            lp.rightMargin = cgDp(ctx, 4);
            child.setLayoutParams(lp);
        }
    }
    cgPaintTabs();
    cgRevealSelectedTab();
}

void cgRebuildTabs() {
    if (cgTabRow == null) return;
    cgFillTabs(cgTabRow.getContext());
}

View cgBuildBar(Context ctx) {
    boolean dark = cgDark(ctx);
    FrameLayout bar = new FrameLayout(ctx);
    bar.setTag("hchat_cg_tabs");
    bar.setClickable(true);
    bar.setVisibility(View.VISIBLE);
    final HorizontalScrollView scroll = new HorizontalScrollView(ctx);
    scroll.setHorizontalScrollBarEnabled(false);
    scroll.setHorizontalFadingEdgeEnabled(true);
    scroll.setFadingEdgeLength(cgDp(ctx, 16));
    scroll.setFillViewport(true);
    scroll.setNestedScrollingEnabled(false);
    scroll.setOnTouchListener(new View.OnTouchListener() {
        float cgDownX = 0f;
        float cgDownY = 0f;
        public boolean onTouch(View v, MotionEvent event) {
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                cgDownX = event.getX();
                cgDownY = event.getY();
                cgDisallowTabParents(v, true);
            } else if (action == MotionEvent.ACTION_MOVE) {
                float dx = event.getX() - cgDownX;
                float dy = event.getY() - cgDownY;
                if (dx < 0f) dx = -dx;
                if (dy < 0f) dy = -dy;
                cgDisallowTabParents(v, dx >= dy);
            } else {
                cgDisallowTabParents(v, false);
            }
            return false;
        }
    });
    cgTabScroll = scroll;
    LinearLayout row = new LinearLayout(ctx);
    row.setOrientation(LinearLayout.HORIZONTAL);
    row.setGravity(Gravity.CENTER_VERTICAL);
    row.setBackgroundColor(dark ? Color.parseColor("#111111") : Color.parseColor("#EDEDED"));
    cgTabRow = row;
    cgFillTabs(ctx);
    scroll.addView(row, new FrameLayout.LayoutParams(
        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    bar.addView(scroll, new FrameLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    return bar;
}

void cgDisallowTabParents(View v, boolean disallow) {
    ViewParent parent = v.getParent();
    while (parent != null) {
        parent.requestDisallowInterceptTouchEvent(disallow);
        if (parent instanceof View) parent = ((View) parent).getParent();
        else break;
    }
}

void cgRevealSelectedTab() {
    if (cgTabScroll == null || cgTabRow == null) return;
    final HorizontalScrollView scroll = cgTabScroll;
    scroll.post(new Runnable() {
        public void run() {
            if (cgTabRow == null) return;
            String mode = cgMode();
            int width = scroll.getWidth();
            if (width <= 0) return;
            for (int i = 0; i < cgTabRow.getChildCount(); i++) {
                View child = cgTabRow.getChildAt(i);
                if (!mode.equals(String.valueOf(child.getTag()))) continue;
                int left = child.getLeft();
                int right = child.getRight();
                int x = scroll.getScrollX();
                if (left < x) scroll.scrollTo(left, 0);
                else if (right > x + width) scroll.scrollTo(right - width, 0);
                return;
            }
        }
    });
}

View cgBuildSpacer(Context ctx) {
    FrameLayout header = new FrameLayout(ctx);
    header.setTag("hchat_cg_spacer");
    header.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
    View child = new View(ctx);
    header.addView(child, new FrameLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, cgDp(ctx, 35)));
    return header;
}

void cgSetSpacerHeight(int height) {
    if (cgSpacer == null) return;
    if (height < 0) height = 0;
    if (height == cgSpacerHeight) return;
    View child = ((ViewGroup) cgSpacer).getChildAt(0);
    if (child != null) {
        ViewGroup.LayoutParams lp = child.getLayoutParams();
        if (lp == null) {
            child.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, height));
        } else if (lp.height != height) {
            lp.height = height;
            child.setLayoutParams(lp);
        }
    }
    ViewGroup.LayoutParams hp = cgSpacer.getLayoutParams();
    if (hp != null && hp.height != height) {
        hp.height = height;
        cgSpacer.setLayoutParams(hp);
    }
    cgSpacerHeight = height;
    if (cgHost != null) cgHost.requestLayout();
    cgLog("[聊天分组][ui] t=" + System.currentTimeMillis() + " line=246 spacer=" + height);
}

boolean cgListAtTop() {
    if (!(cgHost instanceof ListView)) return true;
    ListView list = (ListView) cgHost;
    if (list.getFirstVisiblePosition() > 0) return false;
    View first = list.getChildAt(0);
    return first == null || first.getTop() >= list.getPaddingTop();
}

void cgFitSpacer(int barTop, int barHeight) {
    if (cgSpacer == null || barHeight <= 0 || cgHost == null || !cgListAtTop()) return;
    if (!cgSpacer.isAttachedToWindow() || cgSpacer.getWidth() <= 0) return;
    cgSpacer.getLocationInWindow(cgBannerLoc);
    int spacerTop = cgBannerLoc[1];
    int hostTop = cgHostLoc[1];
    int hostBottom = hostTop + cgHost.getHeight();
    if (spacerTop < hostTop || spacerTop > hostBottom) return;
    int want = barTop + barHeight - spacerTop;
    if (want < 0) want = 0;
    cgSetSpacerHeight(want);
}

boolean cgIsDescendant(View parent, View child) {
    View cur = child;
    while (cur != null) {
        if (cur == parent) return true;
        Object p = cur.getParent();
        if (!(p instanceof View)) return false;
        cur = (View) p;
    }
    return false;
}

View cgReadActionBar(View host) {
    if (cgActionBarField != null) {
        try {
            Object v = cgActionBarField.get(host);
            if (v instanceof View && v != host) return (View) v;
        } catch (Throwable ignored) {}
    }
    return null;
}

View cgFindActionBar(View host) {
    View cached = cgReadActionBar(host);
    if (cached != null && cached.isShown() && cached.getHeight() > 0) return cached;
    if (cgActionBarField != null) return cached;
    host.getLocationInWindow(cgHostLoc);
    View best = null;
    Field bestField = null;
    int bestBottom = Integer.MIN_VALUE;
    Class cur = host.getClass();
    while (cur != null && cur != Object.class) {
        String cn = cur.getName();
        if (cn.startsWith("android.") || cn.startsWith("androidx.")) break;
        Field[] fields = cur.getDeclaredFields();
        for (int i = 0; i < fields.length; i++) {
            Field f = fields[i];
            if (!View.class.isAssignableFrom(f.getType())) continue;
            try {
                f.setAccessible(true);
                Object v = f.get(host);
                if (!(v instanceof View) || v == host) continue;
                View bar = (View) v;
                if (!bar.isShown() || bar.getHeight() <= 0) continue;
                if (cgIsDescendant(host, bar)) continue;
                if (bar.getWidth() < host.getWidth() * 8 / 10) continue;
                bar.getLocationInWindow(cgBarLoc);
                int bottom = cgBarLoc[1] + bar.getHeight();
                if (bottom > cgHostLoc[1] + host.getHeight() / 3) continue;
                if (bottom > bestBottom) {
                    bestBottom = bottom;
                    best = bar;
                    bestField = f;
                }
            } catch (Throwable ignored) {}
        }
        cur = cur.getSuperclass();
    }
    if (bestField != null) {
        cgActionBarField = bestField;
        cgLog("[聊天分组][ui] t=" + System.currentTimeMillis() + " line=329 actionBarField="
            + bestField.getDeclaringClass().getName() + "." + bestField.getName()
            + " bar=" + best.getClass().getName());
    }
    return best;
}

boolean cgIsOnlineText(String text) {
    return text != null && text.indexOf("微信已登录") >= 0;
}

View cgFindLoggedInText(View v, int depth) {
    if (v == null || depth > 30 || v == cgBar || v == cgSpacer) return null;
    if (v.getVisibility() != View.VISIBLE) return null;
    if (v instanceof TextView) {
        CharSequence raw = ((TextView) v).getText();
        if (raw != null && cgIsOnlineText(raw.toString())) {
            v.getLocationInWindow(cgBannerLoc);
            if (cgBannerLoc[1] <= cgHostLoc[1] + cgDp(v.getContext(), 180)) return v;
        }
    }
    if (v instanceof ViewGroup) {
        ViewGroup group = (ViewGroup) v;
        int count = group.getChildCount();
        for (int i = 0; i < count; i++) {
            View hit = cgFindLoggedInText(group.getChildAt(i), depth + 1);
            if (hit != null) return hit;
        }
    }
    return null;
}

View cgBannerRoot(View text) {
    View best = text;
    View cur = text;
    int limit = cgDp(text.getContext(), 72);
    while (cur.getParent() instanceof View) {
        View parent = (View) cur.getParent();
        if (parent == cgHost || parent == cgBar || parent == cgSpacer || parent instanceof ListView) break;
        if (!parent.isShown()) break;
        int height = parent.getHeight();
        if (height <= 0 || height > limit) break;
        best = parent;
        if (parent.getClass().getName().indexOf("Banner") >= 0) break;
        cur = parent;
    }
    return best;
}

View cgResolveOnlineBanner() {
    if (cgCachedBanner != null) {
        if (cgCachedBanner.isAttachedToWindow() && cgCachedBanner.isShown()
                && cgCachedBanner.getHeight() > 0 && cgCachedBanner.getAlpha() > 0f) {
            return cgCachedBanner;
        }
        cgCachedBanner = null;
        cgSpacerPlaced = false;
    }
    View root = cgHost.getParent() instanceof View ? (View) cgHost.getParent() : cgHost;
    View text = cgFindLoggedInText(root, 0);
    if (text == null) return null;
    cgCachedBanner = cgBannerRoot(text);
    cgLog("[聊天分组][ui] t=" + System.currentTimeMillis() + " line=391 onlineBanner="
        + cgCachedBanner.getClass().getName() + " h=" + cgCachedBanner.getHeight());
    return cgCachedBanner;
}

View cgHeaderViewOf(Object info) {
    if (info == null) return null;
    try {
        Field viewField = info.getClass().getField("view");
        Object value = viewField.get(info);
        if (value instanceof View) return (View) value;
    } catch (Throwable ignored) {}
    try {
        Field viewField = info.getClass().getDeclaredField("view");
        viewField.setAccessible(true);
        Object value = viewField.get(info);
        if (value instanceof View) return (View) value;
    } catch (Throwable ignored) {}
    return null;
}

void cgPlaceSpacerBelowBanner(View banner) {
    if (cgSpacerPlaced || cgBar == null || !(cgHost instanceof ListView) || banner == null) return;
    try {
        Field field = null;
        Class cur = cgHost.getClass();
        while (cur != null && field == null) {
            try {
                field = cur.getDeclaredField("mHeaderViewInfos");
            } catch (Throwable ignored) {}
            cur = cur.getSuperclass();
        }
        if (field == null) {
            if (!cgSpacerPlaceLogged) {
                cgSpacerPlaceLogged = true;
                cgLog("[聊天分组][ui] t=" + System.currentTimeMillis() + " line=426 headerInfos missing");
            }
            return;
        }
        field.setAccessible(true);
        Object raw = field.get(cgHost);
        if (!(raw instanceof ArrayList)) return;
        ArrayList infos = (ArrayList) raw;
        int bannerIndex = -1;
        int spacerIndex = -1;
        for (int i = 0; i < infos.size(); i++) {
            View header = cgHeaderViewOf(infos.get(i));
            if (header == null) continue;
            if (header == cgBar) spacerIndex = i;
            if (header == banner || cgIsDescendant(header, banner) || cgIsDescendant(banner, header)) bannerIndex = i;
        }
        if (bannerIndex < 0 || spacerIndex < 0) {
            if (!cgSpacerPlaceLogged) {
                cgSpacerPlaceLogged = true;
                cgLog("[聊天分组][ui] t=" + System.currentTimeMillis() + " line=445 spacer stay bannerIndex="
                    + bannerIndex + " spacerIndex=" + spacerIndex);
            }
            return;
        }
        if (spacerIndex == bannerIndex + 1) {
            cgSpacerPlaced = true;
            return;
        }
        Object spacerInfo = infos.get(spacerIndex);
        infos.remove(spacerInfo);
        int insertAt = bannerIndex;
        if (spacerIndex < bannerIndex) insertAt = bannerIndex - 1;
        infos.add(insertAt + 1, spacerInfo);
        cgSpacerPlaced = true;
        ((ListView) cgHost).invalidateViews();
        cgLog("[聊天分组][ui] t=" + System.currentTimeMillis() + " line=461 spacer below banner index=" + (insertAt + 1));
    } catch (Throwable e) {
        if (!cgSpacerPlaceLogged) {
            cgSpacerPlaceLogged = true;
            cgLog("[聊天分组][ui] t=" + System.currentTimeMillis() + " line=465 spacer move err=" + e);
        }
    }
}

int cgPlaceTries = 0;

boolean cgHeaderHasText(View v, int depth) {
    if (v == null || depth > 12 || v.getVisibility() != View.VISIBLE) return false;
    if (v instanceof TextView) {
        CharSequence raw = ((TextView) v).getText();
        if (raw != null && raw.toString().trim().length() > 0) return true;
    }
    if (v instanceof ViewGroup) {
        ViewGroup group = (ViewGroup) v;
        int count = group.getChildCount();
        for (int i = 0; i < count; i++) {
            if (cgHeaderHasText(group.getChildAt(i), depth + 1)) return true;
        }
    }
    return false;
}

ArrayList cgHeaderInfos(View host) {
    if (host == null) return null;
    try {
        Field field = null;
        Class cur = host.getClass();
        while (cur != null && field == null) {
            try {
                field = cur.getDeclaredField("mHeaderViewInfos");
            } catch (Throwable ignored) {}
            cur = cur.getSuperclass();
        }
        if (field == null) return null;
        field.setAccessible(true);
        Object raw = field.get(host);
        if (raw instanceof ArrayList) return (ArrayList) raw;
    } catch (Throwable ignored) {}
    return null;
}

boolean cgTaggedBar(View header) {
    if (header == null) return false;
    Object tag = header.getTag();
    return "hchat_cg_spacer".equals(tag) || "hchat_cg_tabs".equals(tag);
}

void cgSweepOldBars(View host) {
    if (!(host instanceof ListView)) return;
    ArrayList infos = cgHeaderInfos(host);
    if (infos != null) {
        ArrayList drop = new ArrayList();
        for (int i = 0; i < infos.size(); i++) {
            View header = cgHeaderViewOf(infos.get(i));
            if (header != null && header != cgBar && cgTaggedBar(header)) drop.add(header);
        }
        for (int i = 0; i < drop.size(); i++) {
            View header = (View) drop.get(i);
            cgRemoveHeader(host, header);
            cgDetach(header);
        }
        if (drop.size() > 0) {
            cgLog("[聊天分组][ui] t=" + System.currentTimeMillis() + " line=528 swept=" + drop.size());
        }
    }
    ViewGroup parent = host.getParent() instanceof ViewGroup ? (ViewGroup) host.getParent() : null;
    if (parent == null) return;
    for (int i = parent.getChildCount() - 1; i >= 0; i--) {
        View child = parent.getChildAt(i);
        if (child != cgBar && cgTaggedBar(child)) parent.removeView(child);
    }
}

void cgHideBlankHeaderAbove() {
    if (!(cgHost instanceof ListView) || cgBar == null) return;
    ArrayList infos = cgHeaderInfos(cgHost);
    if (infos == null) return;
    int barIndex = -1;
    for (int i = 0; i < infos.size(); i++) {
        if (cgHeaderViewOf(infos.get(i)) == cgBar) barIndex = i;
    }
    if (barIndex <= 0) return;
    ArrayList drop = new ArrayList();
    for (int i = 0; i < barIndex; i++) {
        View above = cgHeaderViewOf(infos.get(i));
        if (above == null || above == cgBar || cgHeaderHasText(above, 0)) continue;
        drop.add(above);
    }
    for (int i = 0; i < drop.size(); i++) {
        View above = (View) drop.get(i);
        cgRemoveHeader(cgHost, above);
        cgDetach(above);
        cgLog("[聊天分组][ui] t=" + System.currentTimeMillis() + " line=558 blankAbove="
            + above.getClass().getName() + " h=" + above.getHeight());
    }
}

void cgTryPlaceBelowBanner() {
    if (cgBar == null || !(cgHost instanceof ListView)) return;
    View banner = null;
    try {
        banner = cgResolveOnlineBanner();
    } catch (Throwable ignored) {}
    if (banner != null) {
        cgPlaceSpacerBelowBanner(banner);
        cgHideBlankHeaderAbove();
        return;
    }
    cgPlaceTries++;
    if (cgPlaceTries > 4) {
        cgHideBlankHeaderAbove();
        return;
    }
    new Handler(Looper.getMainLooper()).postDelayed(new Runnable() {
        public void run() {
            cgTryPlaceBelowBanner();
        }
    }, 400);
}

void cgHideBar() {
    if (cgBar != null && cgBar.getVisibility() != View.INVISIBLE) {
        cgBar.setVisibility(View.INVISIBLE);
    }
}

boolean cgPlaceBar() {
    if (cgBar == null || cgHost == null) return true;
    if (cgMvvmList == null && !(cgHost instanceof android.widget.ListView)) cgCaptureMvvmList(cgHost);
    if (cgBar.getHeight() == 0) return true;
    View actionBar = cgFindActionBar(cgHost);
    if (!cgHost.isShown() || actionBar == null || !actionBar.isShown() || actionBar.getAlpha() == 0f) {
        if (actionBar == null && cgHost.isShown() && !cgActionBarMissLogged) {
            cgActionBarMissLogged = true;
            cgLog("[聊天分组][ui] t=" + System.currentTimeMillis() + " line=600 actionBar=null host="
                + cgHost.getClass().getName());
        }
        cgHideBar();
        return true;
    }
    ViewGroup parent = (ViewGroup) cgBar.getParent();
    if (parent == null) return true;
    cgHost.getLocationInWindow(cgHostLoc);
    parent.getLocationInWindow(cgParentLoc);
    actionBar.getLocationInWindow(cgBarLoc);
    int top = cgBarLoc[1] + actionBar.getHeight();
    if (cgListAtTop()) {
        View banner = cgResolveOnlineBanner();
        if (banner != null) {
            cgPlaceSpacerBelowBanner(banner);
            banner.getLocationInWindow(cgBannerLoc);
            int bannerBottom = cgBannerLoc[1] + banner.getHeight();
            if (bannerBottom > top) top = bannerBottom;
        }
    } else if (cgCachedBanner != null && cgCachedBanner.isShown() && cgCachedBanner.getHeight() > 0) {
        cgCachedBanner.getLocationInWindow(cgBannerLoc);
        int bannerBottom = cgBannerLoc[1] + cgCachedBanner.getHeight();
        if (bannerBottom > top) top = bannerBottom;
    }
    int width = cgHost.getWidth() - cgHost.getPaddingLeft() - cgHost.getPaddingRight();
    if (width <= 0) {
        cgHideBar();
        return true;
    }
    ViewGroup.LayoutParams lp = cgBar.getLayoutParams();
    if (lp != null && lp.width != width) {
        lp.width = width;
        cgBar.setLayoutParams(lp);
    }
    cgBar.setX(cgHostLoc[0] + cgHost.getPaddingLeft() - cgParentLoc[0] + parent.getScrollX());
    cgBar.setY(top - cgParentLoc[1] + parent.getScrollY());
    cgBar.setAlpha(actionBar.getAlpha());
    cgBar.setVisibility(View.VISIBLE);
    cgFitSpacer(top, cgBar.getHeight());
    return true;
}

void cgWatchBar(View bar) {
    cgPreDraw = new ViewTreeObserver.OnPreDrawListener() {
        public boolean onPreDraw() {
            try {
                return cgPlaceBar();
            } catch (Throwable e) {
                cgLog("[聊天分组][ui] t=" + System.currentTimeMillis() + " line=649 place err=" + e);
                return true;
            }
        }
    };
    bar.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
        public void onViewAttachedToWindow(View v) {
            cgBarObserver = v.getViewTreeObserver();
            cgBarObserver.addOnPreDrawListener(cgPreDraw);
        }

        public void onViewDetachedFromWindow(View v) {
            if (cgBarObserver != null && cgBarObserver.isAlive() && cgPreDraw != null) {
                cgBarObserver.removeOnPreDrawListener(cgPreDraw);
            }
            cgBarObserver = null;
        }
    });
}

String cgPickText(Object value) {
    return value == null ? "" : String.valueOf(value);
}

void cgAppendContacts(List targetIds, List targetLabels, List targetSearch, List targetKinds, List source, boolean room) {
    if (source == null) return;
    String kind = room ? "room" : "private";
    for (int i = 0; i < source.size(); i++) {
        Object item = source.get(i);
        if (!(item instanceof Map)) continue;
        Map map = (Map) item;
        String wxid = room ? cgPickText(map.get("roomId")) : cgPickText(map.get("wxid"));
        if (wxid.length() == 0) continue;
        String display = cgPickText(map.get("displayName"));
        String remark = cgPickText(map.get("remarkName"));
        String nickname = cgPickText(map.get("nickname"));
        String name = cgPickText(map.get("name"));
        String shown = display;
        if (shown.length() == 0) shown = remark;
        if (shown.length() == 0) shown = nickname;
        if (shown.length() == 0) shown = name;
        if (shown.length() == 0) shown = wxid;
        targetIds.add(wxid);
        targetLabels.add((room ? "群聊 " : "私聊 ") + shown);
        targetSearch.add((shown + "\n" + remark + "\n" + nickname + "\n" + name).toLowerCase());
        targetKinds.add(kind);
    }
}

void cgApplyPickFilter(ListView list, List ids, List labels, List search, List kinds, HashSet selected, String query, String kind) {
    String q = query == null ? "" : query.trim().toLowerCase();
    String want = kind == null ? "all" : kind;
    ArrayList showIds = new ArrayList();
    ArrayList showLabels = new ArrayList();
    for (int i = 0; i < ids.size(); i++) {
        if (!"all".equals(want) && !want.equals(String.valueOf(kinds.get(i)))) continue;
        if (q.length() > 0 && String.valueOf(search.get(i)).indexOf(q) < 0) continue;
        showIds.add(ids.get(i));
        showLabels.add(labels.get(i));
    }
    list.setAdapter(new ArrayAdapter(list.getContext(), android.R.layout.simple_list_item_multiple_choice, showLabels));
    list.setTag(showIds);
    for (int i = 0; i < showIds.size(); i++) {
        if (selected.contains(String.valueOf(showIds.get(i)))) list.setItemChecked(i, true);
    }
}

TextView cgMakePickChip(Context ctx, String label) {
    TextView tv = new TextView(ctx);
    tv.setText(label);
    tv.setGravity(Gravity.CENTER);
    tv.setTextSize(14);
    int padV = cgDp(ctx, 6);
    tv.setPadding(cgDp(ctx, 4), padV, cgDp(ctx, 4), padV);
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
    tv.setLayoutParams(lp);
    return tv;
}

void cgPaintOnePick(TextView tv, boolean on) {
    Context ctx = tv.getContext();
    boolean dark = cgDark(ctx);
    int normal = dark ? Color.parseColor("#E6E6E6") : Color.parseColor("#191919");
    tv.setTextColor(on ? Color.parseColor("#07C160") : normal);
    tv.setTypeface(null, on ? Typeface.BOLD : Typeface.NORMAL);
    GradientDrawable bg = new GradientDrawable();
    bg.setCornerRadius(cgDp(ctx, 16));
    bg.setColor(on ? Color.parseColor("#1A07C160") : Color.TRANSPARENT);
    tv.setBackgroundDrawable(bg);
}

void cgPaintPickKind(TextView allChip, TextView roomChip, TextView personChip, String kind) {
    cgPaintOnePick(allChip, "all".equals(kind));
    cgPaintOnePick(roomChip, "room".equals(kind));
    cgPaintOnePick(personChip, "private".equals(kind));
}

String cgPickKindOf(ArrayList pickKind) {
    if (pickKind == null || pickKind.isEmpty()) return "all";
    return String.valueOf(pickKind.get(0));
}

void cgRefreshPick(ListView list, EditText input, List ids, List labels, List search, List kinds, HashSet selected, String kind) {
    String query = "";
    if (input.getText() != null) query = input.getText().toString();
    cgApplyPickFilter(list, ids, labels, search, kinds, selected, query, kind);
}

void cgOpenMemberPicker(final String groupId, final String groupName) {
    Object actObj = getTopActivity();
    if (!(actObj instanceof Activity)) {
        toast("请回到微信页面后再配置名单");
        return;
    }
    final Activity act = (Activity) actObj;
    final ArrayList ids = new ArrayList();
    final ArrayList labels = new ArrayList();
    final ArrayList search = new ArrayList();
    final ArrayList kinds = new ArrayList();
    try {
        cgAppendContacts(ids, labels, search, kinds, getFriendListInfo(), false);
        cgAppendContacts(ids, labels, search, kinds, getGroupListInfo(), true);
    } catch (Throwable e) {
        cgLog("[聊天分组][ui] t=" + System.currentTimeMillis() + " line=772 contacts err=" + e);
        toast("读取联系人失败");
        return;
    }
    if (ids.isEmpty()) {
        toast("没有可选择的私聊或群聊");
        return;
    }
    final HashSet selected = cgMembersOf(groupId);
    final ArrayList pickKind = new ArrayList();
    pickKind.add("all");
    LinearLayout root = new LinearLayout(act);
    root.setOrientation(LinearLayout.VERTICAL);
    int pad = cgDp(act, 12);
    root.setPadding(pad, pad, pad, 0);
    LinearLayout filters = new LinearLayout(act);
    filters.setOrientation(LinearLayout.HORIZONTAL);
    filters.setGravity(Gravity.CENTER_VERTICAL);
    final TextView allChip = cgMakePickChip(act, "全部");
    final TextView roomChip = cgMakePickChip(act, "群聊");
    final TextView personChip = cgMakePickChip(act, "私聊");
    filters.addView(allChip);
    filters.addView(roomChip);
    filters.addView(personChip);
    root.addView(filters, new LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    cgPaintPickKind(allChip, roomChip, personChip, "all");
    final EditText input = new EditText(act);
    input.setHint("按名称搜索");
    input.setSingleLine(true);
    root.addView(input, new LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    final ListView list = new ListView(act);
    list.setChoiceMode(ListView.CHOICE_MODE_MULTIPLE);
    root.addView(list, new LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, cgDp(act, 420)));
    cgRefreshPick(list, input, ids, labels, search, kinds, selected, "all");
    allChip.setOnClickListener(new View.OnClickListener() {
        public void onClick(View v) {
            pickKind.set(0, "all");
            cgPaintPickKind(allChip, roomChip, personChip, "all");
            cgRefreshPick(list, input, ids, labels, search, kinds, selected, "all");
        }
    });
    roomChip.setOnClickListener(new View.OnClickListener() {
        public void onClick(View v) {
            pickKind.set(0, "room");
            cgPaintPickKind(allChip, roomChip, personChip, "room");
            cgRefreshPick(list, input, ids, labels, search, kinds, selected, "room");
        }
    });
    personChip.setOnClickListener(new View.OnClickListener() {
        public void onClick(View v) {
            pickKind.set(0, "private");
            cgPaintPickKind(allChip, roomChip, personChip, "private");
            cgRefreshPick(list, input, ids, labels, search, kinds, selected, "private");
        }
    });
    list.setOnItemClickListener(new android.widget.AdapterView.OnItemClickListener() {
        public void onItemClick(android.widget.AdapterView parent, View view, int position, long rowId) {
            Object tag = list.getTag();
            if (!(tag instanceof List)) return;
            List showIds = (List) tag;
            if (position < 0 || position >= showIds.size()) return;
            String wxid = String.valueOf(showIds.get(position));
            if (list.isItemChecked(position)) selected.add(wxid);
            else selected.remove(wxid);
        }
    });
    input.addTextChangedListener(new TextWatcher() {
        public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
        public void onTextChanged(CharSequence s, int start, int before, int count) {}
        public void afterTextChanged(Editable s) {
            cgRefreshPick(list, input, ids, labels, search, kinds, selected, cgPickKindOf(pickKind));
        }
    });
    new AlertDialog.Builder(act)
        .setTitle(groupName)
        .setView(root)
        .setNegativeButton("取消", null)
        .setPositiveButton("确定", new DialogInterface.OnClickListener() {
            public void onClick(DialogInterface dialog, int which) {
                cgSaveMembers(groupId, selected);
            }
        })
        .show();
    cgLog("[聊天分组][ui] t=" + System.currentTimeMillis() + " line=858 picker id=" + groupId
        + " contacts=" + ids.size() + " selected=" + selected.size());
}

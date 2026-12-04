import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

// 设置页：获取登录态，发到文件传输助手。

void tkAddLabel(LinearLayout parent, Context ctx, String text) {
    TextView tv = new TextView(ctx);
    tv.setText(text);
    tv.setTextColor(Color.parseColor("#555555"));
    tv.setTextSize(13);
    tv.setPadding(10, 8, 0, 8);
    parent.addView(tv);
}

Button tkButton(Context ctx, String text, String bg, String fg) {
    Button btn = new Button(ctx);
    btn.setText(text);
    btn.setAllCaps(false);
    btn.setTextSize(14);
    btn.setTextColor(Color.parseColor(fg));
    GradientDrawable d = new GradientDrawable();
    d.setColor(Color.parseColor(bg));
    d.setCornerRadius(20);
    btn.setBackgroundDrawable(d);
    return btn;
}

LinearLayout tkCard(Context ctx) {
    LinearLayout card = new LinearLayout(ctx);
    card.setOrientation(LinearLayout.VERTICAL);
    card.setPadding(36, 28, 36, 28);
    GradientDrawable bg = new GradientDrawable();
    bg.setColor(Color.WHITE);
    bg.setCornerRadius(24);
    card.setBackgroundDrawable(bg);
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
    lp.setMargins(0, 0, 0, 24);
    card.setLayoutParams(lp);
    return card;
}

TextView tkInfo(Context ctx, String text) {
    TextView tv = new TextView(ctx);
    tv.setText(text);
    tv.setTextColor(Color.parseColor("#333333"));
    tv.setTextSize(14);
    tv.setPadding(10, 4, 10, 16);
    return tv;
}

LinearLayout.LayoutParams tkRowLp() {
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
    lp.setMargins(0, 0, 0, 16);
    return lp;
}

void tkAddRow(LinearLayout parent, Button left, Button right) {
    LinearLayout row = new LinearLayout(parent.getContext());
    row.setOrientation(LinearLayout.HORIZONTAL);
    row.setLayoutParams(tkRowLp());
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.0f);
    if (right == null) {
        left.setLayoutParams(lp);
        row.addView(left);
    } else {
        lp.setMargins(0, 0, 12, 0);
        left.setLayoutParams(lp);
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.0f);
        rp.setMargins(12, 0, 0, 0);
        right.setLayoutParams(rp);
        row.addView(left);
        row.addView(right);
    }
    parent.addView(row);
}

void tkShowMain(final Context context) {
    new android.os.Handler(android.os.Looper.getMainLooper()).post(new Runnable() {
        public void run() {
            try {
                ScrollView scroll = new ScrollView(context);
                GradientDrawable rootBg = new GradientDrawable();
                rootBg.setColor(Color.parseColor("#F2F2F2"));
                rootBg.setCornerRadius(30);
                scroll.setBackgroundDrawable(rootBg);
                LinearLayout layout = new LinearLayout(context);
                layout.setOrientation(LinearLayout.VERTICAL);
                layout.setPadding(48, 24, 48, 24);
                scroll.addView(layout);

                TextView tip = new TextView(context);
                tip.setText("点「微信授权登录」获取登录态，再点「发到文件传输助手」。电脑脚本粘贴那条消息即可，不用抓包。");
                tip.setTextColor(Color.parseColor("#777777"));
                tip.setTextSize(13);
                tip.setPadding(10, 0, 10, 16);
                layout.addView(tip);

                LinearLayout cardLogin = tkCard(context);
                tkAddLabel(cardLogin, context, "登录");
                tkLoginLabel = tkInfo(context, tkLoginText());
                cardLogin.addView(tkLoginLabel);
                Button btnLogin = tkButton(context, "微信授权登录", "#07C160", "#FFFFFF");
                Button btnLogout = tkButton(context, "退出登录", "#FA5151", "#FFFFFF");
                tkAddRow(cardLogin, btnLogin, btnLogout);
                Button btnSendToken = tkButton(context, "发到文件传输助手", "#576B95", "#FFFFFF");
                tkAddRow(cardLogin, btnSendToken, null);
                layout.addView(cardLogin);

                AlertDialog.Builder builder = new AlertDialog.Builder(context);
                TextView titleView = new TextView(context);
                titleView.setText("票务监控");
                titleView.setPadding(60, 40, 60, 10);
                titleView.setTextSize(17);
                titleView.setTextColor(Color.parseColor("#333333"));
                titleView.setTypeface(Typeface.DEFAULT_BOLD);
                builder.setCustomTitle(titleView);
                builder.setView(scroll);
                builder.setNegativeButton("关闭", null);
                final AlertDialog dialog = builder.show();
                dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
                dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setTextColor(Color.parseColor("#576B95"));
                dialog.setOnDismissListener(new DialogInterface.OnDismissListener() {
                    public void onDismiss(DialogInterface d) {
                        tkLoginLabel = null;
                    }
                });

                btnLogin.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) {
                        tkLog("ui.java", "loginClick", 141, "点击授权登录");
                        tkStartLogin();
                    }
                });
                btnSendToken.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) {
                        String token = tkToken();
                        if (token.length() == 0) {
                            toast("请先微信授权登录");
                            tkStartLogin();
                            return;
                        }
                        try {
                            sendText("filehelper", token);
                            toast("已发到文件传输助手");
                            tkLog("ui.java", "sendToken", 156, "已发到文件传输助手 len=" + token.length());
                        } catch (Throwable e) {
                            toast("发送失败");
                            tkLog("ui.java", "sendToken", 159, "发送失败 err=" + e);
                        }
                    }
                });
                btnLogout.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) {
                        showModuleConfirmDialog("退出登录", "只清除本插件保存的登录态。", new Consumer() {
                            public void accept(Object ok) {
                                if (!Boolean.TRUE.equals(ok)) return;
                                tkClearSession();
                                tkRefreshLabels();
                                toast("已退出");
                            }
                        });
                    }
                });
            } catch (Throwable e) {
                toast("设置页打开失败");
                tkLog("ui.java", "showMain", 177, "err=" + e);
            }
        }
    });
}

package com.rain.lepao.officiallogin;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.os.Bundle;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.concurrent.atomic.AtomicInteger;

public class MainActivity extends Activity {

    private static final String OFFICIAL_PKG = "com.lptiyu.tanke";
    private static final String OFFICIAL_SPLASH = "com.lptiyu.tanke.activities.splash.SplashActivity";

    private ImageView qrView;
    private TextView statusView;
    private Button generateBtn;
    private volatile Thread pollThread;
    private final AtomicInteger generation = new AtomicInteger(0);
    private volatile boolean destroyed = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        buildUi();
        setStatus("准备就绪。先按第 1 步打开官方步道乐跑并点「微信登录」。", 0xFF52605A);
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private void buildUi() {
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(Color.rgb(246, 243, 236));

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(24), dp(24), dp(24), dp(24));
        scroll.addView(root);

        TextView title = new TextView(this);
        title.setText("乐跑扫码登录助手");
        title.setTextSize(24);
        title.setTextColor(Color.rgb(26, 36, 30));
        title.getPaint().setFakeBoldText(true);
        root.addView(title);

        TextView sub = new TextView(this);
        sub.setText("在官方「步道乐跑」App 内直接登录 —— 本应用只负责生成微信二维码，并把扫码得到的授权结果回发给官方 App。");
        sub.setTextSize(14);
        sub.setTextColor(Color.rgb(86, 96, 90));
        sub.setPadding(0, dp(8), 0, dp(16));
        root.addView(sub);

        TextView steps = new TextView(this);
        steps.setText(
                "使用步骤\n\n"
                        + "1. 点下面「打开官方步道乐跑」，在登录页点「微信登录」，等微信登录页弹出来。\n\n"
                        + "2. 不要按返回键，直接切回本应用，点「生成扫码授权二维码」。\n\n"
                        + "3. 用另一台已经登录微信的手机扫这个二维码，并在手机上点「同意」。\n\n"
                        + "4. 授权码会自动回发给官方 App；稍等几秒，官方步道乐跑会自己完成登录。");
        steps.setTextSize(15);
        steps.setTextColor(Color.rgb(40, 52, 46));
        steps.setLineSpacing(dp(2), 1.0f);
        steps.setPadding(dp(16), dp(14), dp(16), dp(14));
        steps.setBackgroundColor(Color.WHITE);
        root.addView(steps);

        Button open = new Button(this);
        open.setText("打开官方步道乐跑");
        open.setTextSize(16);
        open.setTextColor(Color.rgb(30, 90, 60));
        open.setBackgroundTintList(ColorStateList.valueOf(Color.WHITE));
        open.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openOfficial();
            }
        });
        LinearLayout.LayoutParams olp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        olp.topMargin = dp(14);
        root.addView(open, olp);

        generateBtn = new Button(this);
        generateBtn.setText("生成扫码授权二维码");
        generateBtn.setTextSize(17);
        generateBtn.setTextColor(Color.WHITE);
        generateBtn.setBackgroundTintList(ColorStateList.valueOf(Color.rgb(46, 160, 106)));
        generateBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                generate();
            }
        });
        LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(54));
        glp.topMargin = dp(10);
        root.addView(generateBtn, glp);

        qrView = new ImageView(this);
        qrView.setVisibility(View.GONE);
        qrView.setBackgroundColor(Color.WHITE);
        qrView.setPadding(dp(8), dp(8), dp(8), dp(8));
        qrView.setScaleType(ImageView.ScaleType.FIT_CENTER);
        qrView.setAdjustViewBounds(true);
        LinearLayout.LayoutParams qlp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(340));
        qlp.topMargin = dp(12);
        root.addView(qrView, qlp);

        statusView = new TextView(this);
        statusView.setTextSize(14);
        statusView.setTextColor(Color.rgb(30, 90, 60));
        statusView.setPadding(dp(2), dp(12), dp(2), dp(8));
        root.addView(statusView);

        TextView note = new TextView(this);
        note.setText("提示：全程不需要旧手机登录微信，也不需要电脑。二维码有效期约 3 分钟；过期后重新点一次生成即可（必要时回官方 App 重新点「微信登录」）。只用于本人或已获授权的账号。");
        note.setTextSize(12);
        note.setTextColor(Color.rgb(120, 126, 122));
        note.setPadding(0, dp(4), 0, 0);
        root.addView(note);

        setContentView(scroll);
    }

    private void openOfficial() {
        try {
            Intent launch = getPackageManager().getLaunchIntentForPackage(OFFICIAL_PKG);
            if (launch == null) {
                launch = new Intent();
                launch.setComponent(new ComponentName(OFFICIAL_PKG, OFFICIAL_SPLASH));
            }
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(launch);
        } catch (Throwable t) {
            setStatus("找不到官方步道乐跑 App，请先安装官方版。", 0xFF9B2C2C);
        }
    }

    private void setStatus(String text, int color) {
        if (destroyed) return;
        statusView.setText(text);
        statusView.setTextColor(color);
    }

    private void postStatus(final int token, final String text, final int color) {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                if (token == generation.get() && !destroyed) setStatus(text, color);
            }
        });
    }

    private static String shortMsg(Throwable t) {
        String m = t.getMessage();
        if (m == null || m.length() == 0) m = t.getClass().getSimpleName();
        m = m.replace('\n', ' ').replace('\r', ' ');
        return m.length() > 160 ? m.substring(0, 160) : m;
    }

    private static String oneLine(String s, int max) {
        if (s == null) return "";
        s = s.replace('\n', ' ').replace('\r', ' ');
        return s.length() > max ? s.substring(0, max) : s;
    }

    private void stopPoll() {
        Thread t = pollThread;
        if (t != null) t.interrupt();
        pollThread = null;
    }

    private void generate() {
        final int token = generation.incrementAndGet();
        stopPoll();
        qrView.setVisibility(View.GONE);
        qrView.setImageDrawable(null);
        postStatus(token, "正在向微信申请二维码…", 0xFF52605A);

        Thread t = new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    final WeChatQr.Qr qr = WeChatQr.createQr(MainActivity.this);
                    if (token != generation.get()) return;
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            if (token != generation.get() || destroyed) return;
                            qrView.setImageBitmap(qr.bitmap);
                            qrView.setVisibility(View.VISIBLE);
                            setStatus("二维码已生成。请用另一台已登录微信的手机扫描，并在手机上点「同意」。（不要在旧手机的微信登录页按返回）", 0xFF1E5A3C);
                        }
                    });
                    long deadline = System.currentTimeMillis() + 180000L;
                    while (token == generation.get() && !destroyed && System.currentTimeMillis() < deadline) {
                        WeChatQr.Poll p = WeChatQr.poll(qr.uuid);
                        if (WeChatQr.STATE_WAITING.equals(p.state)) {
                            // keep waiting
                        } else if (WeChatQr.STATE_SCANNED.equals(p.state)) {
                            postStatus(token, "已扫码，请在扫码手机上点「同意」。", 0xFF1E5A3C);
                        } else if (WeChatQr.STATE_CONFIRMED.equals(p.state)) {
                            final String code = p.code;
                            runOnUiThread(new Runnable() {
                                @Override
                                public void run() {
                                    if (token != generation.get() || destroyed) return;
                                    try {
                                        CallbackInjector.send(MainActivity.this, code);
                                        setStatus("授权码已回发。稍等几秒，官方步道乐跑会自动完成登录；如果没成功，请确认第 1 步的微信登录页没有被返回键关闭，再重新生成一次二维码。", 0xFF1E5A3C);
                                    } catch (Throwable t2) {
                                        setStatus("回发授权失败：" + shortMsg(t2), 0xFF9B2C2C);
                                    }
                                }
                            });
                            return;
                        } else if (WeChatQr.STATE_EXPIRED.equals(p.state)) {
                            postStatus(token, "二维码已过期。请重新点「生成扫码授权二维码」；如果官方 App 的微信登录流程已经取消，请回官方 App 重新点一次「微信登录」。", 0xFF9B5A1C);
                            return;
                        } else if (WeChatQr.STATE_CANCELED.equals(p.state)) {
                            postStatus(token, "扫码已取消。请重新生成二维码。", 0xFF9B5A1C);
                            return;
                        } else {
                            postStatus(token, "微信返回错误：" + oneLine(p.raw, 80), 0xFF9B2C2C);
                            return;
                        }
                        Thread.sleep(2000L);
                    }
                    if (token == generation.get() && System.currentTimeMillis() >= deadline) {
                        postStatus(token, "等待超时，二维码可能已过期，请重新生成。", 0xFF9B5A1C);
                    }
                } catch (Throwable t3) {
                    postStatus(token, "生成/轮询失败：" + shortMsg(t3), 0xFF9B2C2C);
                }
            }
        }, "lepao-wx-login");
        pollThread = t;
        t.start();
    }

    @Override
    protected void onDestroy() {
        destroyed = true;
        generation.incrementAndGet();
        stopPoll();
        super.onDestroy();
    }
}

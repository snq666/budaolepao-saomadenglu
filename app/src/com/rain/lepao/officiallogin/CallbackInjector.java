package com.rain.lepao.officiallogin;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Intent;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Locale;

final class CallbackInjector {
    private static final String OFFICIAL_PACKAGE = "com.lptiyu.tanke";
    private static final String OFFICIAL_WX_ENTRY = "com.lptiyu.tanke.wxapi.WXEntryActivity";
    private static final String WX_PACKAGE = "com.tencent.mm";
    private static final int SDK_VERSION = 620756993;
    private static final String MESSAGE_CONTENT = "lepao-wxprobe";
    private static final String AUTH_STATE = "sharesdk_wechat_auth";

    private CallbackInjector() {
    }

    static void send(Activity activity, String code) throws Exception {
        String safeCode = code == null ? "" : code;
        String responseUrl = "wxoauth://oauth?code=" + URLEncoder.encode(safeCode, "UTF-8")
                + "&state=" + URLEncoder.encode(AUTH_STATE, "UTF-8");
        Intent intent = new Intent();
        intent.setComponent(new ComponentName(OFFICIAL_PACKAGE, OFFICIAL_WX_ENTRY));
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        intent.putExtra("wx_token_key", "com.tencent.mm.openapi.token");
        intent.putExtra("_mmessage_appPackage", WX_PACKAGE);
        intent.putExtra("_mmessage_sdkVersion", SDK_VERSION);
        intent.putExtra("_mmessage_content", MESSAGE_CONTENT);
        intent.putExtra("_mmessage_support_content_type", 0L);
        intent.putExtra("_mmessage_checksum", checksumHex().getBytes(StandardCharsets.UTF_8));
        intent.putExtra("_wxapi_command_type", 1);
        intent.putExtra("_wxapi_baseresp_errcode", 0);
        intent.putExtra("_wxapi_baseresp_errstr", "ok");
        intent.putExtra("_wxapi_baseresp_transaction", "wxprobe-" + System.currentTimeMillis());
        intent.putExtra("_wxapi_baseresp_openId", "");
        intent.putExtra("_wxapi_sendauth_resp_token", safeCode);
        intent.putExtra("_wxapi_sendauth_resp_state", AUTH_STATE);
        intent.putExtra("_wxapi_sendauth_resp_url", responseUrl);
        intent.putExtra("_wxapi_sendauth_resp_lang", "zh_CN");
        intent.putExtra("_wxapi_sendauth_resp_country", "CN");
        intent.putExtra("_wxapi_sendauth_resp_auth_result", true);
        activity.startActivity(intent);
    }

    private static String checksumHex() throws Exception {
        String raw = MESSAGE_CONTENT + SDK_VERSION + WX_PACKAGE + "mMcShCsTr";
        String sub = raw.substring(1, 9);
        MessageDigest md = MessageDigest.getInstance("MD5");
        byte[] d = md.digest(sub.getBytes(StandardCharsets.UTF_8));
        StringBuilder sb = new StringBuilder(d.length * 2);
        for (byte x : d) {
            sb.append(String.format(Locale.US, "%02x", x & 0xff));
        }
        return sb.toString();
    }
}

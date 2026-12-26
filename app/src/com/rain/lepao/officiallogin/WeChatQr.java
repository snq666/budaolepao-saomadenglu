package com.rain.lepao.officiallogin;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.util.Base64;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class WeChatQr {
    static final String STATE_WAITING = "waiting";
    static final String STATE_SCANNED = "scanned";
    static final String STATE_CONFIRMED = "confirmed";
    static final String STATE_EXPIRED = "expired";
    static final String STATE_CANCELED = "canceled";
    static final String STATE_ERROR = "error";

    static final class Qr {
        String uuid;
        String appname;
        Bitmap bitmap;
    }

    static final class Poll {
        String state;
        String code;
        String raw;
    }

    private static final String TICKET_PREFS = "lepao_wx_login";
    private static final int CONNECT_TIMEOUT_MS = 15000;
    private static final int READ_TIMEOUT_MS = 35000;

    private WeChatQr() {
    }

    static String getTicket(Context ctx) throws Exception {
        SharedPreferences sp = ctx.getSharedPreferences(TICKET_PREFS, Context.MODE_PRIVATE);
        long now = System.currentTimeMillis();
        String cached = sp.getString("ticket", "");
        long expiresAt = sp.getLong("expiresAt", 0L);
        if (cached != null && cached.length() > 0 && expiresAt > now + 120000L) {
            return cached;
        }
        JSONObject req = new JSONObject();
        req.put("appid", Config.WX_APPID);
        req.put("secret", Config.WX_APPSECRET);
        req.put("grant_type", "client_credential");
        req.put("force_refresh", false);
        JSONObject tok = new JSONObject(httpPostJson(
                "https://api.weixin.qq.com/cgi-bin/stable_token", req.toString()));
        int ec = tok.optInt("errcode", 0);
        if (ec != 0) {
            throw new Exception("获取微信 access_token 失败（" + ec + " " + tok.optString("errmsg") + "）");
        }
        String accessToken = tok.optString("access_token", "");
        if (accessToken.isEmpty()) {
            throw new Exception("微信接口未返回 access_token");
        }
        JSONObject tk = new JSONObject(httpGet(
                "https://api.weixin.qq.com/cgi-bin/ticket/getticket?access_token=" + enc(accessToken) + "&type=2"));
        ec = tk.optInt("errcode", 0);
        if (ec != 0) {
            throw new Exception("获取微信 sdk_ticket 失败（" + ec + " " + tk.optString("errmsg") + "）");
        }
        String ticket = tk.optString("ticket", "");
        if (ticket.isEmpty()) {
            throw new Exception("微信接口未返回 sdk_ticket");
        }
        long expiresIn = tk.optLong("expires_in", 7200L);
        sp.edit().putString("ticket", ticket).putLong("expiresAt", now + expiresIn * 1000L).apply();
        return ticket;
    }

    static Qr createQr(Context ctx) throws Exception {
        String ticket = getTicket(ctx);
        String nonce = randomHex(16);
        long ts = System.currentTimeMillis() / 1000L;
        String signature = sha1Hex("appid=" + Config.WX_APPID + "&noncestr=" + nonce
                + "&sdk_ticket=" + ticket + "&timestamp=" + ts);
        String url = "https://open.weixin.qq.com/connect/sdk/qrconnect?appid=" + enc(Config.WX_APPID)
                + "&noncestr=" + nonce + "&timestamp=" + ts
                + "&scope=snsapi_userinfo&signature=" + signature;
        JSONObject resp = new JSONObject(httpGet(url));
        int ec = resp.optInt("errcode", 0);
        if (ec != 0) {
            throw new Exception("生成二维码失败（" + ec + " " + resp.optString("errmsg") + "）");
        }
        JSONObject q = resp.optJSONObject("qrcode");
        String b64 = q == null ? "" : q.optString("qrcodebase64", "");
        if (b64.isEmpty()) {
            throw new Exception("微信接口未返回二维码图片");
        }
        byte[] img = Base64.decode(b64, Base64.DEFAULT);
        Bitmap bmp = BitmapFactory.decodeByteArray(img, 0, img.length);
        if (bmp == null) {
            throw new Exception("二维码图片解码失败");
        }
        Qr out = new Qr();
        out.uuid = resp.optString("uuid", "");
        out.appname = resp.optString("appname", "");
        out.bitmap = bmp;
        if (out.uuid.isEmpty()) {
            throw new Exception("微信接口未返回 uuid");
        }
        return out;
    }

    static Poll poll(String uuid) throws Exception {
        String text = httpGet("https://long.open.weixin.qq.com/connect/l/qrconnect?f=json&uuid=" + enc(uuid));
        int code = -1;
        String wxCode = "";
        boolean parsed = false;
        try {
            JSONObject o = new JSONObject(text);
            code = o.optInt("wx_errcode", -1);
            wxCode = o.optString("wx_code", "");
            parsed = true;
        } catch (Exception ignored) {
        }
        if (!parsed) {
            Matcher m = Pattern.compile("wx_errcode[\"']?\\s*[:=]\\s*(\\d+)").matcher(text);
            if (m.find()) {
                code = Integer.parseInt(m.group(1));
            }
            Matcher c = Pattern.compile("wx_code[\"']?\\s*[:=]\\s*[\"']([^\"']*)[\"']").matcher(text);
            if (c.find()) {
                wxCode = c.group(1);
            }
        }
        Poll p = new Poll();
        p.raw = text.length() > 200 ? text.substring(0, 200) : text;
        if (code == 408) {
            p.state = STATE_WAITING;
        } else if (code == 404) {
            p.state = STATE_SCANNED;
        } else if (code == 405) {
            if (wxCode.isEmpty()) {
                p.state = STATE_ERROR;
            } else {
                p.state = STATE_CONFIRMED;
                p.code = wxCode;
            }
        } else if (code == 402) {
            p.state = STATE_EXPIRED;
        } else if (code == 403) {
            p.state = STATE_CANCELED;
        } else {
            p.state = STATE_ERROR;
        }
        return p;
    }

    private static String httpGet(String url) throws Exception {
        return request(url, "GET", null);
    }

    private static String httpPostJson(String url, String json) throws Exception {
        return request(url, "POST", json);
    }

    private static String request(String url, String method, String body) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
        try {
            conn.setConnectTimeout(CONNECT_TIMEOUT_MS);
            conn.setReadTimeout(READ_TIMEOUT_MS);
            conn.setRequestMethod(method);
            conn.setRequestProperty("Accept-Encoding", "identity");
            if (body != null) {
                byte[] data = body.getBytes(StandardCharsets.UTF_8);
                conn.setDoOutput(true);
                conn.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                conn.setFixedLengthStreamingMode(data.length);
                OutputStream os = conn.getOutputStream();
                try {
                    os.write(data);
                } finally {
                    os.close();
                }
            }
            int status = conn.getResponseCode();
            InputStream in = status >= 400 ? conn.getErrorStream() : conn.getInputStream();
            String text = readAll(in);
            if (status < 200 || status >= 300) {
                throw new Exception("HTTP " + status + "：" + (text.length() > 120 ? text.substring(0, 120) : text));
            }
            return text;
        } finally {
            conn.disconnect();
        }
    }

    private static String readAll(InputStream in) throws Exception {
        if (in == null) {
            return "";
        }
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        int n;
        try {
            while ((n = in.read(buf)) != -1) {
                bos.write(buf, 0, n);
            }
        } finally {
            in.close();
        }
        return new String(bos.toByteArray(), StandardCharsets.UTF_8);
    }

    private static String enc(String s) throws Exception {
        return URLEncoder.encode(s, "UTF-8");
    }

    private static String randomHex(int bytes) {
        byte[] b = new byte[bytes];
        new SecureRandom().nextBytes(b);
        StringBuilder sb = new StringBuilder(bytes * 2);
        for (byte x : b) {
            sb.append(String.format(Locale.US, "%02x", x & 0xff));
        }
        return sb.toString();
    }

    private static String sha1Hex(String s) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-1");
        byte[] d = md.digest(s.getBytes(StandardCharsets.UTF_8));
        StringBuilder sb = new StringBuilder(d.length * 2);
        for (byte x : d) {
            sb.append(String.format(Locale.US, "%02x", x & 0xff));
        }
        return sb.toString();
    }
}

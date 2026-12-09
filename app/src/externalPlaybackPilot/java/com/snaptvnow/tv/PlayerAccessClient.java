package com.snaptvnow.tv;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.SystemClock;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Locale;

final class PlayerAccessClient {
    static final long MAX_LEASE_MS = 45_000;
    private final String origin;
    private final String token;

    record Result(String state, long validUntil) {}

    PlayerAccessClient(Context context, String origin) {
        this.origin = origin;
        this.token = deviceToken(context);
    }

    synchronized Result check(String pairingCode) {
        long startedAt = SystemClock.elapsedRealtime();
        HttpURLConnection connection = null;
        try {
            connection = (HttpURLConnection) new URL(origin + (pairingCode == null ? "/v1/status" : "/v1/pair")).openConnection();
            connection.setInstanceFollowRedirects(false);
            connection.setRequestMethod("POST");
            connection.setConnectTimeout(5_000);
            connection.setReadTimeout(5_000);
            connection.setRequestProperty("Authorization", "Bearer " + token);
            connection.setRequestProperty("Accept", "application/json");
            if (pairingCode != null) {
                byte[] body = new JSONObject().put("code", pairingCode).toString().getBytes(StandardCharsets.UTF_8);
                connection.setRequestProperty("Content-Type", "application/json");
                connection.setDoOutput(true);
                connection.setFixedLengthStreamingMode(body.length);
                try (OutputStream output = connection.getOutputStream()) {
                    output.write(body);
                }
            }
            int status = connection.getResponseCode();
            try (InputStream input = status == 200 ? connection.getInputStream() : connection.getErrorStream()) {
                if (input == null) return new Result("unavailable", 0);
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] buffer = new byte[1024];
                for (int count; (count = input.read(buffer)) != -1; ) {
                    if (out.size() + count > 4096) return new Result("unavailable", 0);
                    out.write(buffer, 0, count);
                }
                JSONObject reply = new JSONObject(new String(out.toByteArray(), StandardCharsets.UTF_8));
                String state = reply.optString("state");
                if (status == 200 && "active".equals(state)) {
                    long lifetime = Math.min(reply.optLong("validForMs"), MAX_LEASE_MS);
                    if (lifetime > 0 && startedAt + lifetime > SystemClock.elapsedRealtime()) {
                        return new Result(state, startedAt + lifetime);
                    }
                }
                if (status == 401 && "unlinked".equals(state)) return new Result(state, 0);
                if (status == 403 && ("expired".equals(state) || "suspended".equals(state))) return new Result(state, 0);
                return new Result("unavailable", 0);
            }
        } catch (Exception unavailable) {
            return new Result("unavailable", 0);
        } finally {
            if (connection != null) connection.disconnect();
        }
    }

    private static synchronized String deviceToken(Context context) {
        SharedPreferences storage = context.getSharedPreferences("player_access", Context.MODE_PRIVATE);
        String existing = storage.getString("device_token", "");
        if (existing.matches("[a-f0-9]{64}")) return existing;

        byte[] random = new byte[32];
        new SecureRandom().nextBytes(random);
        StringBuilder value = new StringBuilder(64);
        for (byte item : random) value.append(String.format(Locale.ROOT, "%02x", item & 0xff));
        String token = value.toString();
        if (!storage.edit().putString("device_token", token).commit()) {
            throw new IllegalStateException("Cannot store playback device token");
        }
        return token;
    }
}

package com.swu.dompetku;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class AiManager {

    public interface Callback {
        void onResult(String text);
        void onError(String message);
    }

    private static final String API_URL = "https://openrouter.ai/api/v1/chat/completions";
    public static final String DEFAULT_MODEL = "openrouter/free";

    // Opsional: isi hanya jika dosen perlu langsung mencoba tanpa mengisi key.
    // Jangan unggah key asli ke GitHub publik.
    private static final String DEFAULT_KEY = "";

    private static final ExecutorService net = Executors.newSingleThreadExecutor();
    private static final Handler main = new Handler(Looper.getMainLooper());

    private static SharedPreferences sp(Context c) {
        return c.getSharedPreferences("ai_prefs", Context.MODE_PRIVATE);
    }

    public static String getKey(Context c) {
        String k = sp(c).getString("key", "");
        return k.isEmpty() ? DEFAULT_KEY : k;
    }

    public static String getModel(Context c) {
        return sp(c).getString("model", DEFAULT_MODEL);
    }

    public static void save(Context c, String key, String model) {
        String m = model.trim().isEmpty() ? DEFAULT_MODEL : model.trim();
        sp(c).edit().putString("key", key.trim()).putString("model", m).apply();
    }

    private static void ok(Callback cb, String t) { main.post(() -> cb.onResult(t)); }
    private static void err(Callback cb, String m) { main.post(() -> cb.onError(m)); }

    private static String read(InputStream is) throws Exception {
        if (is == null) return "";
        BufferedReader br = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8));
        StringBuilder sb = new StringBuilder();
        String line;
        while ((line = br.readLine()) != null) sb.append(line);
        br.close();
        return sb.toString();
    }

    // Kirim pertanyaan ke OpenRouter. Hasil dikembalikan di main thread lewat callback.
    public static void ask(Context c, String system, String user, Callback cb) {
        final String key = getKey(c);
        final String model = getModel(c);
        if (key.isEmpty()) {
            cb.onError("API key belum diisi. Buka menu (titik tiga) > Pengaturan AI.");
            return;
        }
        net.execute(() -> {
            HttpURLConnection con = null;
            try {
                JSONArray msgs = new JSONArray();
                msgs.put(new JSONObject().put("role", "system").put("content", system));
                msgs.put(new JSONObject().put("role", "user").put("content", user));
                JSONObject body = new JSONObject()
                        .put("model", model)
                        .put("messages", msgs)
                        .put("temperature", 0.3)
                        .put("max_tokens", 700);

                con = (HttpURLConnection) new URL(API_URL).openConnection();
                con.setRequestMethod("POST");
                con.setConnectTimeout(20000);
                con.setReadTimeout(60000);
                con.setDoOutput(true);
                con.setRequestProperty("Authorization", "Bearer " + key);
                con.setRequestProperty("Content-Type", "application/json");
                con.setRequestProperty("X-Title", "DompetKu");
                try (OutputStream os = con.getOutputStream()) {
                    os.write(body.toString().getBytes(StandardCharsets.UTF_8));
                }

                int code = con.getResponseCode();
                String resp = read(code >= 200 && code < 300 ? con.getInputStream() : con.getErrorStream());

                if (code == 401) { err(cb, "API key salah atau tidak berlaku (401). Cek di Pengaturan AI."); return; }
                if (code == 402) { err(cb, "Akun OpenRouter perlu saldo untuk model ini (402). Pakai model gratis."); return; }
                if (code == 429) { err(cb, "Terlalu banyak permintaan (429). Tunggu sebentar lalu coba lagi."); return; }
                if (code < 200 || code >= 300) { err(cb, "Server AI error (" + code + "). Coba lagi nanti."); return; }

                JSONObject msg = new JSONObject(resp).getJSONArray("choices")
                        .getJSONObject(0).getJSONObject("message");
                String text = msg.isNull("content") ? "" : msg.optString("content", "");
                if (text.trim().isEmpty()) { err(cb, "AI tidak memberi jawaban. Coba lagi."); return; }
                ok(cb, text.trim());
            } catch (java.net.UnknownHostException e) {
                err(cb, "Tidak ada koneksi internet.");
            } catch (java.net.SocketTimeoutException e) {
                err(cb, "Koneksi lambat (timeout). Coba lagi.");
            } catch (Exception e) {
                err(cb, "Gagal memproses: " + e.getMessage());
            } finally {
                if (con != null) con.disconnect();
            }
        });
    }
}
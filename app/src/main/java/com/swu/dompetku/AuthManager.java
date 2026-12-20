package com.swu.dompetku;

import android.content.Context;
import android.content.SharedPreferences;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;

public class AuthManager {

    // Status login. Hilang saat aplikasi benar-benar ditutup, jadi harus login lagi.
    public static boolean loggedIn = false;

    private static int failed = 0;
    private static long lockUntil = 0;

    private static SharedPreferences sp(Context c) {
        return c.getSharedPreferences("auth_prefs", Context.MODE_PRIVATE);
    }

    public static boolean isRegistered(Context c) {
        return sp(c).contains("hash");
    }

    public static String getUsername(Context c) {
        return sp(c).getString("user", "Pengguna");
    }

    private static String toHex(byte[] bytes) {
        StringBuilder sb = new StringBuilder();
        for (byte b : bytes) sb.append(String.format("%02x", b));
        return sb.toString();
    }

    private static String newSalt() {
        byte[] s = new byte[16];
        new SecureRandom().nextBytes(s);
        return toHex(s);
    }

    // Password diacak dengan SHA-256 + salt, tidak disimpan apa adanya
    private static String hash(String salt, String pass) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return toHex(md.digest((salt + pass).getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    public static void register(Context c, String user, String pass) {
        String salt = newSalt();
        sp(c).edit()
                .putString("user", user)
                .putString("salt", salt)
                .putString("hash", hash(salt, pass))
                .apply();
    }

    public static boolean verify(Context c, String user, String pass) {
        SharedPreferences p = sp(c);
        boolean userOk = p.getString("user", "").equalsIgnoreCase(user.trim());
        return userOk && verifyPassword(c, pass);
    }

    public static boolean verifyPassword(Context c, String pass) {
        SharedPreferences p = sp(c);
        return p.getString("hash", "").equals(hash(p.getString("salt", ""), pass));
    }

    public static void changePassword(Context c, String newPass) {
        String salt = newSalt();
        sp(c).edit().putString("salt", salt).putString("hash", hash(salt, newPass)).apply();
    }

    public static void reset(Context c) {
        sp(c).edit().clear().apply();
        loggedIn = false;
        failed = 0;
        lockUntil = 0;
    }

    // ----- pembatasan percobaan login -----
    public static long lockRemaining() {
        return Math.max(0, lockUntil - System.currentTimeMillis());
    }

    // Mengembalikan jumlah gagal (3 berarti terkunci 30 detik)
    public static int fail() {
        failed++;
        if (failed >= 3) {
            lockUntil = System.currentTimeMillis() + 30000;
            failed = 0;
            return 3;
        }
        return failed;
    }

    public static void resetFailed() {
        failed = 0;
    }
}
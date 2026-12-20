package com.swu.dompetku;

import android.content.Intent;
import android.os.Bundle;
import android.text.InputType;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.app.AppCompatDelegate;

public class LoginActivity extends AppCompatActivity {

    private EditText etUser, etPass, etPass2;
    private TextView tvTitle, tvSubtitle, tvError, tvForgot;
    private Button btnAction;
    private CheckBox cbShow;
    private boolean registerMode;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_NO);
        super.onCreate(savedInstanceState);

        if (AuthManager.loggedIn) {
            goMain();
            return;
        }
        setContentView(R.layout.activity_login);

        etUser = findViewById(R.id.etUser);
        etPass = findViewById(R.id.etPass);
        etPass2 = findViewById(R.id.etPass2);
        tvTitle = findViewById(R.id.tvTitle);
        tvSubtitle = findViewById(R.id.tvSubtitle);
        tvError = findViewById(R.id.tvError);
        tvForgot = findViewById(R.id.tvForgot);
        btnAction = findViewById(R.id.btnAction);
        cbShow = findViewById(R.id.cbShow);

        registerMode = !AuthManager.isRegistered(this);
        applyMode();

        cbShow.setOnCheckedChangeListener((v, checked) -> {
            int type = InputType.TYPE_CLASS_TEXT | (checked
                    ? InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
                    : InputType.TYPE_TEXT_VARIATION_PASSWORD);
            etPass.setInputType(type);
            etPass2.setInputType(type);
            etPass.setSelection(etPass.getText().length());
            etPass2.setSelection(etPass2.getText().length());
        });

        btnAction.setOnClickListener(v -> submit());
        tvForgot.setOnClickListener(v -> confirmReset());
    }

    // Mengatur tampilan: mode buat akun atau mode masuk
    private void applyMode() {
        tvError.setVisibility(View.GONE);
        etUser.setText("");
        etPass.setText("");
        etPass2.setText("");
        if (registerMode) {
            tvTitle.setText("Buat Akun");
            tvSubtitle.setText("Buat nama pengguna dan password untuk mengamankan DompetKu");
            etPass2.setVisibility(View.VISIBLE);
            btnAction.setText("Daftar");
            tvForgot.setVisibility(View.GONE);
        } else {
            tvTitle.setText("Selamat Datang");
            tvSubtitle.setText("Masuk untuk melihat keuanganmu");
            etPass2.setVisibility(View.GONE);
            btnAction.setText("Masuk");
            tvForgot.setVisibility(View.VISIBLE);
        }
    }

    private void showError(String msg) {
        tvError.setText(msg);
        tvError.setVisibility(View.VISIBLE);
    }

    private void submit() {
        String user = etUser.getText().toString().trim();
        String pass = etPass.getText().toString();

        if (registerMode) {
            String pass2 = etPass2.getText().toString();
            if (user.length() < 3) {
                showError("Nama pengguna minimal 3 karakter");
            } else if (pass.length() < 6) {
                showError("Password minimal 6 karakter");
            } else if (!pass.equals(pass2)) {
                showError("Konfirmasi password tidak sama");
            } else {
                AuthManager.register(this, user, pass);
                AuthManager.loggedIn = true;
                Toast.makeText(this, "Akun berhasil dibuat", Toast.LENGTH_SHORT).show();
                goMain();
            }
            return;
        }

        long left = AuthManager.lockRemaining();
        if (left > 0) {
            showError("Terlalu banyak percobaan. Coba lagi dalam " + (left / 1000 + 1) + " detik");
            return;
        }
        if (AuthManager.verify(this, user, pass)) {
            AuthManager.resetFailed();
            AuthManager.loggedIn = true;
            goMain();
        } else {
            int n = AuthManager.fail();
            if (n >= 3) showError("Password salah 3 kali. Terkunci selama 30 detik.");
            else showError("Nama pengguna atau password salah (" + n + "/3)");
        }
    }

    // Lupa password: akun dan semua data dihapus
    private void confirmReset() {
        new AlertDialog.Builder(this)
                .setTitle("Reset akun?")
                .setMessage("Akun dan SEMUA data transaksi akan dihapus. Lanjutkan?")
                .setPositiveButton("Ya, hapus", (d, w) -> {
                    AppDatabase.io.execute(() ->
                            AppDatabase.get(getApplicationContext()).dao().deleteAll());
                    getSharedPreferences("dompetku_prefs", MODE_PRIVATE).edit().clear().apply();
                    AuthManager.reset(this);
                    registerMode = true;
                    applyMode();
                    Toast.makeText(this, "Akun direset. Silakan buat akun baru.", Toast.LENGTH_LONG).show();
                })
                .setNegativeButton("Batal", null)
                .show();
    }

    private void goMain() {
        startActivity(new Intent(this, MainActivity.class));
        finish();
    }
}
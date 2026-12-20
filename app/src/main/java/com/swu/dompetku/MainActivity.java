package com.swu.dompetku;

import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.os.Bundle;
import android.speech.RecognizerIntent;
import android.text.InputType;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.ProgressBar;
import android.widget.RadioButton;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.floatingactionbutton.FloatingActionButton;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class MainActivity extends AppCompatActivity {

    private static final List<String> CATEGORIES =
            Arrays.asList("Makan", "Transport", "Kuota", "Hiburan", "Gaji", "Lainnya");

    private TransactionDao dao;
    private TransactionAdapter adapter;
    private TextView tvBalance, tvIncome, tvExpense, tvEmpty;
    private TextView tvLimit, tvWarning, tvSummary;
    private ProgressBar pbLimit;
    private SharedPreferences prefs;
    private List<Transaction> current = new ArrayList<>();

    // Hasil pengenalan suara dimasukkan ke kolom input AI
    private EditText aiInput;
    private final ActivityResultLauncher<Intent> speechLauncher = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(), result -> {
                if (result.getResultCode() == RESULT_OK && result.getData() != null) {
                    ArrayList<String> r = result.getData()
                            .getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
                    if (r != null && !r.isEmpty() && aiInput != null) aiInput.setText(r.get(0));
                }
            });

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_NO);
        super.onCreate(savedInstanceState);

        // Wajib login: kalau belum, kembali ke halaman login
        if (!AuthManager.loggedIn) {
            startActivity(new Intent(this, LoginActivity.class));
            finish();
            return;
        }

        setContentView(R.layout.activity_main);

        dao = AppDatabase.get(this).dao();
        prefs = getSharedPreferences("dompetku_prefs", MODE_PRIVATE);

        tvBalance = findViewById(R.id.tvBalance);
        tvIncome = findViewById(R.id.tvIncome);
        tvExpense = findViewById(R.id.tvExpense);
        tvEmpty = findViewById(R.id.tvEmpty);
        tvLimit = findViewById(R.id.tvLimit);
        tvWarning = findViewById(R.id.tvWarning);
        tvSummary = findViewById(R.id.tvSummary);
        pbLimit = findViewById(R.id.pbLimit);

        TextView tvGreeting = findViewById(R.id.tvGreeting);
        tvGreeting.setText("Halo, " + AuthManager.getUsername(this) + " 👋");

        ImageButton btnMenu = findViewById(R.id.btnMenu);
        btnMenu.setOnClickListener(v -> {
            PopupMenu pm = new PopupMenu(this, v);
            pm.getMenu().add(0, 3, 0, "Asisten Keuangan AI");
            pm.getMenu().add(0, 4, 1, "Catat dengan AI (teks/suara)");
            pm.getMenu().add(0, 5, 2, "Pengaturan AI");
            pm.getMenu().add(0, 1, 3, "Ganti password");
            pm.getMenu().add(0, 2, 4, "Keluar");
            pm.setOnMenuItemClickListener(item -> {
                switch (item.getItemId()) {
                    case 1: showChangePasswordDialog(); break;
                    case 2: logout(); break;
                    case 3: showAdvisor(); break;
                    case 4: showAiQuickAdd(); break;
                    case 5: showAiSettings(); break;
                }
                return true;
            });
            pm.show();
        });

        Button btnLimit = findViewById(R.id.btnLimit);
        btnLimit.setOnClickListener(v -> showLimitDialog());

        // Tombol kartu fitur AI di beranda
        findViewById(R.id.cardAdvisor).setOnClickListener(v -> showAdvisor());
        findViewById(R.id.cardQuickAdd).setOnClickListener(v -> showAiQuickAdd());
        findViewById(R.id.cardVoice).setOnClickListener(v -> {
            showAiQuickAdd();
            startSpeech();
        });

        RecyclerView rv = findViewById(R.id.rvTransactions);
        rv.setLayoutManager(new LinearLayoutManager(this));
        adapter = new TransactionAdapter(new TransactionAdapter.Listener() {
            @Override
            public void onClick(Transaction t) {
                showDialog(t); // edit
            }

            @Override
            public void onDelete(Transaction t) {
                AppDatabase.io.execute(() -> dao.delete(t));
            }
        });
        rv.setAdapter(adapter);

        FloatingActionButton fab = findViewById(R.id.fabAdd);
        fab.setOnClickListener(v -> showDialog(null)); // tambah

        // Daftar, saldo, batas, dan ringkasan otomatis diperbarui saat data berubah
        dao.getAll().observe(this, list -> {
            current = list;
            adapter.setData(list);
            tvEmpty.setVisibility(list.isEmpty() ? View.VISIBLE : View.GONE);

            long income = 0, expense = 0;
            for (Transaction t : list) {
                if (t.isIncome) income += t.amount;
                else expense += t.amount;
            }
            tvBalance.setText(TransactionAdapter.rupiah(income - expense));
            tvIncome.setText(TransactionAdapter.rupiah(income));
            tvExpense.setText(TransactionAdapter.rupiah(expense));

            updateSummary();
        });
    }

    // ================= FITUR AI =================

    private void showText(String title, String msg) {
        TextView tv = new TextView(this);
        tv.setText(msg);
        tv.setTextSize(15);
        tv.setTextColor(Color.parseColor("#111827"));
        tv.setPadding(dp(20), dp(12), dp(20), dp(12));
        ScrollView sv = new ScrollView(this);
        sv.addView(tv);
        new AlertDialog.Builder(this).setTitle(title).setView(sv)
                .setPositiveButton("Tutup", null).show();
    }

    private String clean(String s) {
        return s.replace("**", "").replace("##", "").replace("# ", "");
    }

    // Ringkasan data keuangan bulan ini untuk dikirim ke AI
    private String buildSummary() {
        Calendar now = Calendar.getInstance();
        long incomeAll = 0, expenseAll = 0, incomeM = 0, expenseM = 0;
        Map<String, Long> per = new LinkedHashMap<>();
        StringBuilder recent = new StringBuilder();
        int n = 0;
        for (Transaction t : current) {
            if (t.isIncome) incomeAll += t.amount; else expenseAll += t.amount;
            Calendar c = Calendar.getInstance();
            c.setTimeInMillis(t.date);
            boolean sameMonth = c.get(Calendar.YEAR) == now.get(Calendar.YEAR)
                    && c.get(Calendar.MONTH) == now.get(Calendar.MONTH);
            if (!sameMonth) continue;
            if (t.isIncome) incomeM += t.amount;
            else {
                expenseM += t.amount;
                Long old = per.get(t.category);
                per.put(t.category, (old == null ? 0 : old) + t.amount);
            }
            if (n < 15) {
                recent.append("- ").append(t.isIncome ? "Pemasukan" : "Pengeluaran").append(": ")
                        .append(t.title).append(" (").append(t.category).append(") ")
                        .append(TransactionAdapter.rupiah(t.amount)).append("\n");
                n++;
            }
        }
        long limit = prefs.getLong("limit", 0);
        StringBuilder sb = new StringBuilder();
        sb.append("Saldo keseluruhan: ").append(TransactionAdapter.rupiah(incomeAll - expenseAll)).append("\n");
        sb.append("Bulan ini: pemasukan ").append(TransactionAdapter.rupiah(incomeM))
                .append(", pengeluaran ").append(TransactionAdapter.rupiah(expenseM)).append("\n");
        sb.append(limit > 0 ? "Batas pengeluaran bulanan: " + TransactionAdapter.rupiah(limit) + "\n"
                : "Batas pengeluaran bulanan: belum diatur\n");
        sb.append("Pengeluaran per kategori bulan ini:\n");
        if (per.isEmpty()) sb.append("- belum ada\n");
        for (Map.Entry<String, Long> e : per.entrySet())
            sb.append("- ").append(e.getKey()).append(": ").append(TransactionAdapter.rupiah(e.getValue())).append("\n");
        sb.append("Transaksi bulan ini:\n").append(recent.length() == 0 ? "- belum ada\n" : recent.toString());
        return sb.toString();
    }

    // Fitur 1: Asisten Keuangan AI (analisis dan saran)
    private void showAdvisor() {
        if (current.isEmpty()) {
            Toast.makeText(this, "Belum ada transaksi untuk dianalisis", Toast.LENGTH_SHORT).show();
            return;
        }
        String system = "Kamu adalah asisten keuangan pribadi untuk pelajar dan mahasiswa di Indonesia. "
                + "Jawab dalam bahasa Indonesia yang singkat, ramah, dan mudah dipahami. "
                + "Gunakan hanya data yang diberikan. Format jawaban: "
                + "1) Ringkasan kondisi keuangan, 2) Pos pengeluaran terbesar, 3) Tiga saran penghematan yang konkret. "
                + "Maksimal 150 kata.";
        AlertDialog loading = new AlertDialog.Builder(this).setTitle("Asisten Keuangan AI")
                .setMessage("Menganalisis keuanganmu...").setCancelable(false).create();
        loading.show();
        AiManager.ask(this, system, buildSummary(), new AiManager.Callback() {
            @Override
            public void onResult(String text) {
                if (isFinishing()) return;
                loading.dismiss();
                showText("Saran Asisten AI", clean(text));
            }

            @Override
            public void onError(String message) {
                if (isFinishing()) return;
                loading.dismiss();
                showText("Gagal", message);
            }
        });
    }

    // Fitur 2 dan 3: Catat dengan AI (teks atau suara)
    private void showAiQuickAdd() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(8), dp(20), 0);

        aiInput = new EditText(this);
        aiInput.setHint("Contoh: tadi beli nasi goreng 15 ribu");
        aiInput.setMinLines(2);
        box.addView(aiInput);

        Button mic = new Button(this);
        mic.setText("🎤 Ucapkan transaksi");
        mic.setOnClickListener(v -> startSpeech());
        box.addView(mic);

        new AlertDialog.Builder(this)
                .setTitle("Catat dengan AI")
                .setMessage("Ketik atau ucapkan transaksimu. AI akan mengisi formulirnya.")
                .setView(box)
                .setPositiveButton("Proses AI", (d, w) -> processQuickAdd(aiInput.getText().toString().trim()))
                .setNegativeButton("Batal", null)
                .show();
    }

    private void startSpeech() {
        Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "id-ID");
        i.putExtra(RecognizerIntent.EXTRA_PROMPT, "Ucapkan transaksi, misalnya: beli kopi dua puluh ribu");
        try {
            speechLauncher.launch(i);
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, "Pengenalan suara tidak tersedia di perangkat ini", Toast.LENGTH_LONG).show();
        }
    }

    private void processQuickAdd(String text) {
        if (text.isEmpty()) {
            Toast.makeText(this, "Tulis atau ucapkan transaksinya dulu", Toast.LENGTH_SHORT).show();
            return;
        }
        String system = "Ubah kalimat pengguna menjadi satu transaksi keuangan. "
                + "Balas HANYA dengan JSON, tanpa teks lain, dengan format: "
                + "{\"title\":\"keterangan singkat\",\"amount\":angka_rupiah_bulat,\"type\":\"income\" atau \"expense\","
                + "\"category\":salah satu dari Makan, Transport, Kuota, Hiburan, Gaji, Lainnya}. "
                + "Pahami angka seperti '15 ribu' = 15000, '2 juta' = 2000000, '50k' = 50000, 'lima belas ribu' = 15000. "
                + "Gaji, uang saku, atau uang masuk adalah income. Selain itu expense.";
        AlertDialog loading = new AlertDialog.Builder(this).setTitle("Catat dengan AI")
                .setMessage("AI sedang membaca kalimatmu...").setCancelable(false).create();
        loading.show();
        AiManager.ask(this, system, text, new AiManager.Callback() {
            @Override
            public void onResult(String raw) {
                if (isFinishing()) return;
                loading.dismiss();
                handleQuickAddResult(raw);
            }

            @Override
            public void onError(String message) {
                if (isFinishing()) return;
                loading.dismiss();
                showText("Gagal", message);
            }
        });
    }

    private void handleQuickAddResult(String raw) {
        try {
            int a = raw.indexOf('{'), b = raw.lastIndexOf('}');
            if (a < 0 || b <= a) throw new Exception("format");
            JSONObject o = new JSONObject(raw.substring(a, b + 1));
            long amount = o.optLong("amount", 0);
            String title = o.optString("title", "").trim();
            if (amount <= 0 || title.isEmpty()) throw new Exception("data");

            String cat = "Lainnya";
            String got = o.optString("category", "");
            for (String c : CATEGORIES) if (c.equalsIgnoreCase(got)) cat = c;

            Transaction t = new Transaction();
            t.title = title;
            t.amount = amount;
            t.isIncome = "income".equalsIgnoreCase(o.optString("type", "expense"));
            t.category = cat;
            t.date = System.currentTimeMillis();
            Toast.makeText(this, "AI mengisi formulir. Periksa lalu tekan Simpan.", Toast.LENGTH_LONG).show();
            showDialog(t); // form terisi otomatis, pengguna tinggal mengecek dan menyimpan
        } catch (Exception e) {
            showText("AI belum paham", "Jawaban AI tidak bisa dibaca. Coba tulis lebih jelas, misalnya:\n"
                    + "\"beli nasi goreng 15 ribu\".\n\nJawaban AI:\n" + raw);
        }
    }

    private void showAiSettings() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(8), dp(20), 0);

        TextView info = new TextView(this);
        info.setText("Buat API key gratis di openrouter.ai/settings/keys, lalu tempel di bawah ini.");
        info.setTextSize(13);
        box.addView(info);

        EditText etKey = new EditText(this);
        etKey.setHint("API key (sk-or-v1-...)");
        etKey.setSingleLine(true);
        etKey.setText(AiManager.getKey(this));
        box.addView(etKey);

        EditText etModel = new EditText(this);
        etModel.setHint("Model");
        etModel.setSingleLine(true);
        etModel.setText(AiManager.getModel(this));
        box.addView(etModel);

        TextView note = new TextView(this);
        note.setText("Model bawaan: openrouter/free (memilih model gratis otomatis).");
        note.setTextSize(12);
        box.addView(note);

        new AlertDialog.Builder(this)
                .setTitle("Pengaturan AI")
                .setView(box)
                .setPositiveButton("Simpan", (d, w) -> {
                    AiManager.save(this, etKey.getText().toString(), etModel.getText().toString());
                    Toast.makeText(this, "Pengaturan AI disimpan", Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton("Batal", null)
                .show();
    }

    // ================= KELUAR DAN GANTI PASSWORD =================

    private void logout() {
        AuthManager.loggedIn = false;
        Intent i = new Intent(this, LoginActivity.class);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(i);
        finish();
    }

    private EditText passField(String hint) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        return e;
    }

    private void showChangePasswordDialog() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(10), dp(20), 0);
        EditText etOld = passField("Password lama");
        EditText etNew = passField("Password baru (min. 6 karakter)");
        EditText etNew2 = passField("Ulangi password baru");
        box.addView(etOld);
        box.addView(etNew);
        box.addView(etNew2);

        AlertDialog d = new AlertDialog.Builder(this)
                .setTitle("Ganti Password")
                .setView(box)
                .setPositiveButton("Simpan", null)
                .setNegativeButton("Batal", null)
                .create();
        d.show();

        d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String o = etOld.getText().toString();
            String n = etNew.getText().toString();
            String n2 = etNew2.getText().toString();
            if (!AuthManager.verifyPassword(this, o)) {
                Toast.makeText(this, "Password lama salah", Toast.LENGTH_SHORT).show();
            } else if (n.length() < 6) {
                Toast.makeText(this, "Password baru minimal 6 karakter", Toast.LENGTH_SHORT).show();
            } else if (!n.equals(n2)) {
                Toast.makeText(this, "Konfirmasi password tidak sama", Toast.LENGTH_SHORT).show();
            } else {
                AuthManager.changePassword(this, n);
                Toast.makeText(this, "Password berhasil diganti", Toast.LENGTH_SHORT).show();
                d.dismiss();
            }
        });
    }

    // ================= RINGKASAN DAN BATAS BULANAN =================

    private void updateSummary() {
        long limit = prefs.getLong("limit", 0);
        Calendar now = Calendar.getInstance();

        long spent = 0;
        Map<String, Long> perCategory = new LinkedHashMap<>();
        for (Transaction t : current) {
            if (t.isIncome) continue;
            Calendar c = Calendar.getInstance();
            c.setTimeInMillis(t.date);
            boolean sameMonth = c.get(Calendar.YEAR) == now.get(Calendar.YEAR)
                    && c.get(Calendar.MONTH) == now.get(Calendar.MONTH);
            if (sameMonth) {
                spent += t.amount;
                Long old = perCategory.get(t.category);
                perCategory.put(t.category, (old == null ? 0 : old) + t.amount);
            }
        }

        if (perCategory.isEmpty()) {
            tvSummary.setText("Belum ada pengeluaran bulan ini.");
        } else {
            StringBuilder sb = new StringBuilder();
            for (Map.Entry<String, Long> e : perCategory.entrySet()) {
                if (sb.length() > 0) sb.append("\n");
                sb.append(e.getKey()).append(": ").append(TransactionAdapter.rupiah(e.getValue()));
            }
            tvSummary.setText(sb.toString());
        }

        if (limit <= 0) {
            tvLimit.setText("Batas bulanan: belum diatur");
            pbLimit.setProgress(0);
            tvWarning.setVisibility(View.GONE);
            return;
        }

        int percent = (int) Math.min(100, spent * 100 / limit);
        tvLimit.setText("Batas " + TransactionAdapter.rupiah(limit)
                + " | Terpakai " + TransactionAdapter.rupiah(spent) + " (" + percent + "%)");
        pbLimit.setProgress(percent);

        int color;
        if (spent >= limit) {
            color = Color.parseColor("#B91C1C");
            tvWarning.setText("Batas pengeluaran bulan ini sudah terlampaui!");
            tvWarning.setVisibility(View.VISIBLE);
        } else if (percent >= 80) {
            color = Color.parseColor("#D97706");
            tvWarning.setText("Hati-hati, pengeluaran hampir mencapai batas.");
            tvWarning.setVisibility(View.VISIBLE);
        } else {
            color = Color.parseColor("#60A5FA");
            tvWarning.setVisibility(View.GONE);
        }
        tvWarning.setTextColor(color);
        pbLimit.setProgressTintList(ColorStateList.valueOf(color));
    }

    private void showLimitDialog() {
        EditText et = new EditText(this);
        et.setInputType(InputType.TYPE_CLASS_NUMBER);
        et.setHint("Contoh: 1000000");
        long limit = prefs.getLong("limit", 0);
        if (limit > 0) et.setText(String.valueOf(limit));

        new AlertDialog.Builder(this)
                .setTitle("Batas Pengeluaran Bulanan")
                .setView(et)
                .setPositiveButton("Simpan", (d, w) -> {
                    long value;
                    try {
                        value = Long.parseLong(et.getText().toString().trim());
                    } catch (NumberFormatException e) {
                        value = 0;
                    }
                    prefs.edit().putLong("limit", value).apply();
                    updateSummary();
                })
                .setNeutralButton("Hapus batas", (d, w) -> {
                    prefs.edit().putLong("limit", 0).apply();
                    updateSummary();
                })
                .setNegativeButton("Batal", null)
                .show();
    }

    // ================= TAMBAH / EDIT TRANSAKSI =================
    // existing == null -> tambah kosong. existing.id == 0 -> tambah terisi (dari AI).
    // existing.id != 0 -> edit.

    private void showDialog(Transaction existing) {
        View view = getLayoutInflater().inflate(R.layout.dialog_transaction, null);
        RadioButton rbIncome = view.findViewById(R.id.rbIncome);
        RadioButton rbExpense = view.findViewById(R.id.rbExpense);
        EditText etTitle = view.findViewById(R.id.etTitle);
        EditText etAmount = view.findViewById(R.id.etAmount);
        Spinner spCategory = view.findViewById(R.id.spCategory);

        spCategory.setAdapter(new ArrayAdapter<>(
                this, android.R.layout.simple_spinner_dropdown_item, CATEGORIES));

        if (existing != null) {
            etTitle.setText(existing.title);
            etAmount.setText(String.valueOf(existing.amount));
            rbIncome.setChecked(existing.isIncome);
            rbExpense.setChecked(!existing.isIncome);
            spCategory.setSelection(Math.max(0, CATEGORIES.indexOf(existing.category)));
        }

        boolean isEdit = existing != null && existing.id != 0;
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(isEdit ? "Edit Transaksi" : "Tambah Transaksi")
                .setView(view)
                .setPositiveButton("Simpan", null)
                .setNegativeButton("Batal", null)
                .create();
        dialog.show();

        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String title = etTitle.getText().toString().trim();
            long amount;
            try {
                amount = Long.parseLong(etAmount.getText().toString().trim());
            } catch (NumberFormatException e) {
                amount = 0;
            }
            if (title.isEmpty() || amount <= 0) {
                Toast.makeText(this, "Isi keterangan dan jumlah dengan benar", Toast.LENGTH_SHORT).show();
                return;
            }

            Transaction t = (existing != null) ? existing : new Transaction();
            t.title = title;
            t.amount = amount;
            t.isIncome = rbIncome.isChecked();
            t.category = (String) spCategory.getSelectedItem();
            if (t.id == 0) t.date = System.currentTimeMillis();

            AppDatabase.io.execute(() -> {
                if (t.id == 0) dao.insert(t);
                else dao.update(t);
            });
            dialog.dismiss();
        });
    }
}
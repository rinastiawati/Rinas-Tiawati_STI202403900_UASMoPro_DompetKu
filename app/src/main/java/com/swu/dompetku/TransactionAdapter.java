package com.swu.dompetku;

import android.graphics.Color;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class TransactionAdapter extends RecyclerView.Adapter<TransactionAdapter.VH> {

    public interface Listener {
        void onClick(Transaction t);
        void onDelete(Transaction t);
    }

    private List<Transaction> data = new ArrayList<>();
    private final Listener listener;

    public TransactionAdapter(Listener listener) {
        this.listener = listener;
    }

    public void setData(List<Transaction> newData) {
        this.data = newData;
        notifyDataSetChanged();
    }

    private static String iconFor(String category) {
        if (category == null) return "📦";
        switch (category) {
            case "Makan": return "🍔";
            case "Transport": return "🚌";
            case "Kuota": return "📶";
            case "Hiburan": return "🎮";
            case "Gaji": return "💰";
            default: return "📦";
        }
    }

    public static String rupiah(long n) {
        NumberFormat f = NumberFormat.getCurrencyInstance(Locale.forLanguageTag("id-ID"));
        f.setMaximumFractionDigits(0);
        return f.format(n);
    }

    @NonNull
    @Override
    public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View v = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_transaction, parent, false);
        return new VH(v);
    }

    @Override
    public void onBindViewHolder(@NonNull VH h, int position) {
        Transaction t = data.get(position);
        h.tvTitle.setText(t.title);
        h.tvCategory.setText(t.category);
        h.tvIcon.setText(iconFor(t.category));
        h.tvAmount.setText((t.isIncome ? "+ " : "- ") + rupiah(t.amount));
        h.tvAmount.setTextColor(t.isIncome ? Color.parseColor("#15803D") : Color.parseColor("#B91C1C"));
        h.itemView.setOnClickListener(v -> listener.onClick(t));
        h.btnDelete.setOnClickListener(v -> listener.onDelete(t));
    }

    @Override
    public int getItemCount() {
        return data.size();
    }

    static class VH extends RecyclerView.ViewHolder {
        TextView tvTitle, tvCategory, tvAmount, tvIcon;
        ImageButton btnDelete;

        VH(@NonNull View itemView) {
            super(itemView);
            tvTitle = itemView.findViewById(R.id.tvTitle);
            tvCategory = itemView.findViewById(R.id.tvCategory);
            tvAmount = itemView.findViewById(R.id.tvAmount);
            tvIcon = itemView.findViewById(R.id.tvIcon);
            btnDelete = itemView.findViewById(R.id.btnDelete);
        }
    }
}
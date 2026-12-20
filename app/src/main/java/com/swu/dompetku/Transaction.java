package com.swu.dompetku;

import androidx.room.Entity;
import androidx.room.PrimaryKey;

@Entity(tableName = "transactions")
public class Transaction {
    @PrimaryKey(autoGenerate = true)
    public int id;
    public String title;
    public long amount;
    public boolean isIncome;
    public String category;
    public long date;
}
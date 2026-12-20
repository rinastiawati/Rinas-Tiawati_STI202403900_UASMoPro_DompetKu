package com.swu.dompetku;

import androidx.lifecycle.LiveData;
import androidx.room.Dao;
import androidx.room.Delete;
import androidx.room.Insert;
import androidx.room.Query;
import androidx.room.Update;

import java.util.List;

@Dao
public interface TransactionDao {
    @Query("SELECT * FROM transactions ORDER BY date DESC")
    LiveData<List<Transaction>> getAll();

    @Insert
    void insert(Transaction t);

    @Update
    void update(Transaction t);

    @Delete
    void delete(Transaction t);

    @Query("DELETE FROM transactions")
    void deleteAll();
}
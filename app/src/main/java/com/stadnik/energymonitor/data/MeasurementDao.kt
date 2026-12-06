package com.stadnik.energymonitor.data

import android.app.Application
import androidx.room.*
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException
import java.text.DateFormat
import java.util.Date

@Dao
interface MeasurementDao {

    @Query("SELECT * FROM measurements ORDER BY timestamp DESC, id DESC")
    fun observeAll(): Flow<List<Measurement>>

    @Query("SELECT * FROM measurements WHERE id = :id LIMIT 1")
    suspend fun findById(id: Long): Measurement?

    @Insert
    suspend fun insert(item: Measurement)

    @Update
    suspend fun update(item: Measurement)

    @Delete
    suspend fun delete(item: Measurement)
}

// Створюємо локальну базу даних

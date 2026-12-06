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

@Database(
    entities = [Measurement::class],
    version = 1,
    exportSchema = false
)
abstract class EnergyDatabase : RoomDatabase() {

    abstract fun measurements(): MeasurementDao

    companion object {

        @Volatile
        private var instance: EnergyDatabase? = null

        fun get(app: Application): EnergyDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    app,
                    EnergyDatabase::class.java,
                    "energy.db"
                ).build().also {
                    instance = it
                }
            }
    }
}

// Через репозиторій отримуємо та зберігаємо дані

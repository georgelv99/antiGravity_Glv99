package com.geobp.app

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.geobp.app.data.AppPreferences
import com.geobp.app.data.BpDatabaseHelper
import com.geobp.app.data.BpRecord
import com.geobp.app.data.MedStatus
import com.geobp.app.data.ThresholdConfig
import com.geobp.app.data.WeatherInfo
import com.geobp.app.data.XlsxCodec
import com.geobp.app.service.WeatherLocationService
import com.geobp.app.ui.theme.BpPalette
import com.geobp.app.ui.theme.BpThemes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter

data class BpUiState(
    val records: List<BpRecord> = emptyList(),
    val config: ThresholdConfig = ThresholdConfig(),
    val theme: BpPalette = BpThemes.MistBlue,
    val zoomDays: Int = 7,
    val weather: WeatherInfo? = null,
    val isLoadingWeather: Boolean = false,
    val weatherError: String? = null,
    val toastMessage: String? = null
)

class BpViewModel(application: Application) : AndroidViewModel(application) {

    private val db = BpDatabaseHelper(application)
    private val prefs = AppPreferences(application)
    private val weatherService = WeatherLocationService(application)

    private val _uiState = MutableStateFlow(
        BpUiState(
            records = emptyList(),
            config = prefs.getThresholdConfig(),
            theme = BpThemes.byKey(prefs.getThemeKey()),
            weather = prefs.getCachedWeather()
        )
    )
    val uiState: StateFlow<BpUiState> = _uiState.asStateFlow()

    init {
        loadRecords()
        refreshWeather(silentIfFresh = true)
    }

    fun hasLocationPermission(): Boolean = weatherService.hasLocationPermission()

    fun loadRecords() {
        viewModelScope.launch(Dispatchers.IO) {
            val all = db.getAllRecords()
            _uiState.update { it.copy(records = all) }
        }
    }

    fun refreshWeather(silentIfFresh: Boolean = false) {
        val current = _uiState.value.weather
        val now = System.currentTimeMillis()
        if (silentIfFresh && current != null && (now - current.updatedAtMillis) < 15 * 60 * 1000L) {
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingWeather = true, weatherError = null) }
            val result = weatherService.fetchCurrentWeather()
            result.onSuccess { info ->
                prefs.setCachedWeather(info)
                _uiState.update {
                    it.copy(
                        weather = info,
                        isLoadingWeather = false,
                        weatherError = null
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isLoadingWeather = false,
                        weatherError = err.message ?: "無法取得氣溫"
                    )
                }
            }
        }
    }

    fun cycleTheme() {
        val nextKey = BpThemes.nextKey(_uiState.value.theme.key)
        selectTheme(nextKey)
    }

    fun selectTheme(key: String) {
        val nextPalette = BpThemes.byKey(key)
        prefs.setThemeKey(nextPalette.key)
        _uiState.update {
            it.copy(
                theme = nextPalette,
                toastMessage = "主題已切換為：${nextPalette.name}"
            )
        }
    }

    fun setZoomDays(days: Int) {
        _uiState.update { it.copy(zoomDays = days) }
    }

    fun updateThresholds(config: ThresholdConfig) {
        prefs.setThresholdConfig(config)
        _uiState.update {
            it.copy(
                config = config,
                toastMessage = "警戒值設定已更新"
            )
        }
    }

    fun saveRecord(
        editingId: String?,
        date: String,
        time: String,
        sys: Int,
        dia: Int,
        hr: Int,
        medStatus: MedStatus,
        temperature: Double?,
        locationName: String,
        note: String
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            if (editingId != null) {
                val existing = _uiState.value.records.firstOrNull { it.id == editingId }
                val sec = existing?.timestamp?.substringAfterLast(":", "00")?.take(2) ?: "00"
                val updated = BpRecord(
                    id = editingId,
                    timestamp = "$date $time:$sec",
                    date = date,
                    time = time,
                    sys = sys,
                    dia = dia,
                    hr = hr,
                    medStatus = medStatus,
                    temperature = temperature,
                    locationName = locationName.trim(),
                    note = note.trim()
                )
                db.updateRecord(updated)
            } else {
                val sec = String.format("%02d", LocalTime.now().second)
                val newRec = BpRecord(
                    id = System.currentTimeMillis().toString(),
                    timestamp = "$date $time:$sec",
                    date = date,
                    time = time,
                    sys = sys,
                    dia = dia,
                    hr = hr,
                    medStatus = medStatus,
                    temperature = temperature,
                    locationName = locationName.trim(),
                    note = note.trim()
                )
                db.insertRecord(newRec)
            }
            val refreshed = db.getAllRecords()
            _uiState.update {
                it.copy(
                    records = refreshed,
                    toastMessage = if (editingId != null) "已更新紀錄" else "已儲存血壓紀錄"
                )
            }
        }
    }

    fun deleteRecord(id: String) {
        viewModelScope.launch(Dispatchers.IO) {
            db.deleteRecord(id)
            val refreshed = db.getAllRecords()
            _uiState.update {
                it.copy(
                    records = refreshed,
                    toastMessage = "已刪除紀錄"
                )
            }
        }
    }

    fun exportToXlsx(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val records = db.getAllRecords()
                val os = getApplication<Application>().contentResolver.openOutputStream(uri)
                    ?: throw IllegalStateException("無法開啟寫入檔案")
                os.use { XlsxCodec.writeXlsx(records, it) }
                _uiState.update {
                    it.copy(toastMessage = "已匯出 ${records.size} 筆紀錄為 XLSX 檔")
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(toastMessage = "匯出失敗：${e.message}")
                }
            }
        }
    }

    fun importFromFile(uri: Uri, fileNameHint: String?) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val resolver = getApplication<Application>().contentResolver
                val bytes = resolver.openInputStream(uri)?.use { it.readBytes() }
                    ?: throw IllegalStateException("無法讀取選取的檔案")

                val isJson = fileNameHint?.lowercase()?.endsWith(".json") == true ||
                    (bytes.isNotEmpty() && bytes.first().toInt().toChar() == '[')

                val parsed = if (isJson) {
                    XlsxCodec.readLegacyJson(bytes.inputStream())
                } else {
                    XlsxCodec.readXlsx(bytes.inputStream())
                }

                if (parsed.isEmpty()) {
                    _uiState.update {
                        it.copy(toastMessage = "檔案中找不到有效的血壓資料，請確認欄位包含日期、收縮壓、舒張壓")
                    }
                    return@launch
                }

                val res = db.importRecords(parsed)
                val refreshed = db.getAllRecords()
                val msg = buildString {
                    append("匯入完成：新增 ${res.importedCount} 筆")
                    if (res.skippedCount > 0) append("，略過 ${res.skippedCount} 筆重複")
                }
                _uiState.update {
                    it.copy(
                        records = refreshed,
                        toastMessage = msg
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(toastMessage = "匯入失敗：${e.message}")
                }
            }
        }
    }

    fun clearToast() {
        _uiState.update { it.copy(toastMessage = null) }
    }

    fun suggestedExportFilename(): String {
        val today = LocalDate.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd"))
        return "血壓紀錄_$today.xlsx"
    }
}

package com.bravetv.companion.ui

import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.bravetv.companion.BuildConfig
import com.bravetv.companion.data.ControlMode
import com.bravetv.companion.data.CursorSize
import com.bravetv.companion.data.CursorSpeed
import com.bravetv.companion.data.PrefsStore
import com.bravetv.companion.data.QuickBookmark
import com.bravetv.companion.data.RemoteSettings
import com.bravetv.companion.remote.BraveRemoteService
import com.bravetv.companion.updater.BraveReleaseInfo
import com.bravetv.companion.updater.BraveUpdaterRepository
import com.bravetv.companion.updater.DownloadProgress
import com.bravetv.companion.updater.InstalledBraveInfo
import com.bravetv.companion.updater.VersionComparator
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class TvTab(val title: String) {
    HOME("主頁與更新"),
    REMOTE("遙控設定"),
    SETUP("權限精靈"),
    BOOKMARKS("快速書籤")
}

data class BraveTvUiState(
    val selectedTab: TvTab = TvTab.HOME,
    val installedBrave: InstalledBraveInfo = InstalledBraveInfo(false, null, null, null),
    val latestRelease: BraveReleaseInfo? = null,
    val isCheckingUpdate: Boolean = false,
    val isDownloading: Boolean = false,
    val downloadProgress: DownloadProgress? = null,
    val statusMessage: String? = null,
    val errorMessage: String? = null,
    val deviceAbis: List<String> = emptyList(),
    val accessibilityEnabled: Boolean = false,
    val installPermissionGranted: Boolean = false,
    val settings: RemoteSettings = RemoteSettings(),
    val bookmarks: List<QuickBookmark> = emptyList()
) {
    val hasUpdate: Boolean
        get() {
            val latest = latestRelease ?: return false
            return VersionComparator.isUpdateAvailable(latest.tagName, installedBrave.versionName)
        }
}

class BraveTvViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext: Context = application.applicationContext
    private val _uiState = MutableStateFlow(BraveTvUiState())
    val uiState: StateFlow<BraveTvUiState> = _uiState.asStateFlow()

    private var downloadJob: Job? = null

    init {
        PrefsStore.init(appContext)

        viewModelScope.launch {
            PrefsStore.settingsFlow.collect { s ->
                _uiState.update { it.copy(settings = s) }
            }
        }
        viewModelScope.launch {
            PrefsStore.bookmarksFlow.collect { list ->
                _uiState.update { it.copy(bookmarks = list) }
            }
        }
        viewModelScope.launch {
            BraveRemoteService.serviceRunning.collect { running ->
                val enabled = running || isAccessibilitySettingEnabled(appContext)
                _uiState.update { it.copy(accessibilityEnabled = enabled) }
            }
        }

        refreshSystemState()
        checkForUpdates()
    }

    fun selectTab(tab: TvTab) {
        _uiState.update { it.copy(selectedTab = tab) }
    }

    fun refreshSystemState() {
        val installed = BraveUpdaterRepository.getInstalledBraveInfo(appContext)
        val abis = BraveUpdaterRepository.getDeviceAbis()
        val a11y = BraveRemoteService.serviceRunning.value || isAccessibilitySettingEnabled(appContext)
        val canInstall = BraveUpdaterRepository.canRequestPackageInstalls(appContext)

        _uiState.update {
            it.copy(
                installedBrave = installed,
                deviceAbis = abis,
                accessibilityEnabled = a11y,
                installPermissionGranted = canInstall
            )
        }
    }

    fun checkForUpdates() {
        if (_uiState.value.isCheckingUpdate || _uiState.value.isDownloading) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isCheckingUpdate = true,
                    errorMessage = null,
                    statusMessage = "正在檢查 Brave 官方最新版本..."
                )
            }
            try {
                val release = BraveUpdaterRepository.fetchLatestStableRelease()
                val installed = BraveUpdaterRepository.getInstalledBraveInfo(appContext)
                val updateAvail = VersionComparator.isUpdateAvailable(release.tagName, installed.versionName)
                val msg = when {
                    !installed.isInstalled -> "尚未安裝 Brave，可一鍵安裝官方 ${release.tagName}"
                    updateAvail -> "發現新版官方 Brave ${release.tagName}，可一鍵原地更新！"
                    else -> "目前已是最新官方正式版 (${release.tagName})"
                }
                _uiState.update {
                    it.copy(
                        installedBrave = installed,
                        latestRelease = release,
                        isCheckingUpdate = false,
                        statusMessage = msg,
                        errorMessage = null
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isCheckingUpdate = false,
                        statusMessage = null,
                        errorMessage = e.message ?: "檢查更新失敗，請確認網路連線"
                    )
                }
            }
        }
    }

    fun startDownloadAndInstall(onReadyToInstall: (Intent) -> Unit, onNeedInstallPermission: () -> Unit) {
        if (_uiState.value.isDownloading) return

        // Check install unknown apps permission before downloading
        if (!BraveUpdaterRepository.canRequestPackageInstalls(appContext)) {
            _uiState.update {
                it.copy(
                    installPermissionGranted = false,
                    errorMessage = "請先允許「Brave TV」安裝未知來源應用程式，才能一鍵更新官方 Brave。"
                )
            }
            onNeedInstallPermission()
            return
        }

        downloadJob = viewModelScope.launch {
            try {
                _uiState.update {
                    it.copy(
                        isDownloading = true,
                        downloadProgress = DownloadProgress(0, 0, 0),
                        errorMessage = null,
                        statusMessage = "正在準備下載官方 Brave APK..."
                    )
                }
                val release = _uiState.value.latestRelease
                    ?: BraveUpdaterRepository.fetchLatestStableRelease().also { fetched ->
                        _uiState.update { it.copy(latestRelease = fetched) }
                    }

                _uiState.update {
                    it.copy(statusMessage = "下載中：${release.selectedAsset.name} (${release.tagName})")
                }

                val apkFile = BraveUpdaterRepository.downloadApk(
                    context = appContext,
                    release = release,
                    onProgress = { progress ->
                        _uiState.update { it.copy(downloadProgress = progress) }
                    }
                )

                _uiState.update {
                    it.copy(
                        isDownloading = false,
                        downloadProgress = null,
                        statusMessage = "下載完成！正在喚起系統安裝程式，請按遙控器 OK 確認更新。"
                    )
                }

                val installIntent = BraveUpdaterRepository.createInstallApkIntent(appContext, apkFile)
                onReadyToInstall(installIntent)
            } catch (_: CancellationException) {
                _uiState.update {
                    it.copy(
                        isDownloading = false,
                        downloadProgress = null,
                        statusMessage = "已取消下載"
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isDownloading = false,
                        downloadProgress = null,
                        errorMessage = e.message ?: "下載官方 APK 失敗"
                    )
                }
            }
        }
    }

    fun cancelDownload() {
        downloadJob?.cancel()
        downloadJob = null
    }

    fun launchBrave(url: String? = null) {
        val launched = BraveUpdaterRepository.launchBrave(appContext, url)
        if (!launched) {
            _uiState.update {
                it.copy(errorMessage = "尚未安裝 Brave 瀏覽器，請先點選「一鍵安裝 Brave」。")
            }
        }
    }

    fun setCursorSpeed(speed: CursorSpeed) {
        PrefsStore.updateSettings(appContext) { it.copy(cursorSpeed = speed) }
    }

    fun setCursorSize(size: CursorSize) {
        PrefsStore.updateSettings(appContext) { it.copy(cursorSize = size) }
    }

    fun setAutoHideSeconds(seconds: Int) {
        PrefsStore.updateSettings(appContext) { it.copy(autoHideSeconds = seconds) }
    }

    fun toggleEdgeAutoScroll() {
        PrefsStore.updateSettings(appContext) { it.copy(edgeAutoScroll = !it.edgeAutoScroll) }
    }

    fun toggleLongPressToolbar() {
        PrefsStore.updateSettings(appContext) {
            it.copy(longPressOkOpensToolbar = !it.longPressOkOpensToolbar)
        }
    }

    fun setDefaultControlMode(mode: ControlMode) {
        PrefsStore.updateSettings(appContext) { it.copy(defaultControlMode = mode) }
    }

    fun addBookmark(title: String, url: String) {
        if (url.isBlank()) return
        PrefsStore.addBookmark(appContext, title, url)
    }

    fun removeBookmark(id: String) {
        PrefsStore.removeBookmark(appContext, id)
    }

    fun resetBookmarks() {
        PrefsStore.resetBookmarks(appContext)
    }

    fun createAccessibilitySettingsIntent(): Intent {
        return Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun createInstallPermissionIntent(): Intent {
        return Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:${BuildConfig.APPLICATION_ID}")
        ).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun createAppDetailsIntent(): Intent {
        return Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.parse("package:${BuildConfig.APPLICATION_ID}")
        ).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    private fun isAccessibilitySettingEnabled(context: Context): Boolean {
        val enabledServices = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false
        val expected = ComponentName(context, BraveRemoteService::class.java).flattenToString()
        val shortExpected = "${context.packageName}/${BraveRemoteService::class.java.name}"
        return enabledServices.split(":").any {
            it.equals(expected, ignoreCase = true) || it.equals(shortExpected, ignoreCase = true)
        }
    }
}

package com.bravetv.companion.updater

data class ReleaseAsset(
    val name: String,
    val downloadUrl: String,
    val sizeBytes: Long
)

object VersionComparator {
    private val VERSION_REGEX = Regex("""(\d+(?:\.\d+){1,3})""")

    /**
     * Extracts numeric semantic version from strings such as:
     * - "v1.101.68" -> "1.101.68"
     * - "1.101.68, Chromium 159.0.8154.113" -> "1.101.68"
     * - "Release v1.101.68 (Chromium ...)" -> "1.101.68"
     */
    fun extractCoreVersion(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        return VERSION_REGEX.find(raw)?.groupValues?.getOrNull(1)
    }

    /**
     * Compares two version strings numerically.
     * Returns > 0 if latest > current, 0 if equal, < 0 if latest < current.
     */
    fun compareVersions(latestRaw: String?, currentRaw: String?): Int {
        val latest = extractCoreVersion(latestRaw)?.split(".")?.mapNotNull { it.toIntOrNull() } ?: emptyList()
        val current = extractCoreVersion(currentRaw)?.split(".")?.mapNotNull { it.toIntOrNull() } ?: emptyList()
        if (latest.isEmpty() && current.isEmpty()) return 0
        if (latest.isEmpty()) return -1
        if (current.isEmpty()) return 1

        val maxLen = maxOf(latest.size, current.size)
        for (i in 0 until maxLen) {
            val l = latest.getOrElse(i) { 0 }
            val c = current.getOrElse(i) { 0 }
            if (l != c) return l.compareTo(c)
        }
        return 0
    }

    fun isUpdateAvailable(latestTag: String?, installedVersionName: String?): Boolean {
        if (installedVersionName.isNullOrBlank()) return true
        return compareVersions(latestTag, installedVersionName) > 0
    }

    /**
     * Picks the best official Brave Android APK asset based on Android's Build.SUPPORTED_ABIS.
     *
     * Note: Google TV Streamer runs a 32-bit Android TV user-space (armeabi-v7a) despite having
     * a 64-bit capable MediaTek CPU, so matching Build.SUPPORTED_ABIS ensures BraveMonoarm.apk
     * is automatically selected on Google TV Streamer while 64-bit Android TV boxes receive
     * Bravearm64Universal.apk.
     */
    fun selectBestApkAsset(
        supportedAbis: List<String>,
        assets: List<ReleaseAsset>
    ): ReleaseAsset? {
        val apkAssets = assets.filter { it.name.endsWith(".apk", ignoreCase = true) }
        if (apkAssets.isEmpty()) return null

        fun findByName(target: String): ReleaseAsset? =
            apkAssets.firstOrNull { it.name.equals(target, ignoreCase = true) }

        val normalizedAbis = supportedAbis.map { it.lowercase() }

        for (abi in normalizedAbis) {
            when (abi) {
                "arm64-v8a" -> {
                    findByName("Bravearm64Universal.apk")?.let { return it }
                    findByName("BraveMonoarm64.apk")?.let { return it }
                    apkAssets.firstOrNull {
                        it.name.contains("arm64", ignoreCase = true)
                    }?.let { return it }
                }

                "armeabi-v7a", "armeabi" -> {
                    findByName("BraveMonoarm.apk")?.let { return it }
                    apkAssets.firstOrNull {
                        it.name.contains("arm", ignoreCase = true) &&
                            !it.name.contains("arm64", ignoreCase = true)
                    }?.let { return it }
                }

                "x86_64" -> {
                    findByName("BraveMonox64.apk")?.let { return it }
                    apkAssets.firstOrNull {
                        it.name.contains("x64", ignoreCase = true) ||
                            it.name.contains("x86_64", ignoreCase = true)
                    }?.let { return it }
                }

                "x86" -> {
                    findByName("BraveMonox86.apk")?.let { return it }
                    apkAssets.firstOrNull {
                        it.name.contains("x86", ignoreCase = true) &&
                            !it.name.contains("x86_64", ignoreCase = true)
                    }?.let { return it }
                }
            }
        }

        return findByName("BraveMonoarm.apk") ?: apkAssets.first()
    }
}

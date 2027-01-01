package com.bravetv.companion

import com.bravetv.companion.updater.ReleaseAsset
import com.bravetv.companion.updater.VersionComparator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VersionComparatorTest {

    private val officialAssets = listOf(
        ReleaseAsset("Bravearm64Universal.apk", "https://example.com/arm64u.apk", 120_000_000),
        ReleaseAsset("BraveMonoarm.apk", "https://example.com/arm.apk", 110_000_000),
        ReleaseAsset("BraveMonoarm64.apk", "https://example.com/arm64.apk", 118_000_000),
        ReleaseAsset("BraveMonox64.apk", "https://example.com/x64.apk", 125_000_000),
        ReleaseAsset("BraveMonox86.apk", "https://example.com/x86.apk", 115_000_000)
    )

    @Test
    fun extractsCoreVersionFromBraveStrings() {
        assertEquals("1.101.68", VersionComparator.extractCoreVersion("v1.101.68"))
        assertEquals("1.101.68", VersionComparator.extractCoreVersion("1.101.68, Chromium 159.0.8154.113"))
        assertEquals("1.101.68", VersionComparator.extractCoreVersion("Release v1.101.68 (Chromium 159.0.8154.113)"))
    }

    @Test
    fun comparesSemanticVersionsNumerically() {
        assertTrue(VersionComparator.isUpdateAvailable("v1.101.68", "1.99.120, Chromium 158.0.0.0"))
        assertTrue(VersionComparator.isUpdateAvailable("v1.101.69", "1.101.68, Chromium 159.0.8154.113"))
        assertFalse(VersionComparator.isUpdateAvailable("v1.101.68", "1.101.68, Chromium 159.0.8154.113"))
        assertFalse(VersionComparator.isUpdateAvailable("v1.100.10", "1.101.68, Chromium 159.0.8154.113"))
        assertTrue(VersionComparator.isUpdateAvailable("v1.101.68", null))
    }

    @Test
    fun selects32BitArmApkForGoogleTvStreamer() {
        val chosen = VersionComparator.selectBestApkAsset(
            supportedAbis = listOf("armeabi-v7a", "armeabi"),
            assets = officialAssets
        )
        assertEquals("BraveMonoarm.apk", chosen?.name)
    }

    @Test
    fun selectsArm64UniversalFor64BitDevices() {
        val chosen = VersionComparator.selectBestApkAsset(
            supportedAbis = listOf("arm64-v8a", "armeabi-v7a"),
            assets = officialAssets
        )
        assertEquals("Bravearm64Universal.apk", chosen?.name)
    }

    @Test
    fun fallsBackToMonoArm64WhenUniversalMissing() {
        val withoutUniversal = officialAssets.filterNot { it.name == "Bravearm64Universal.apk" }
        val chosen = VersionComparator.selectBestApkAsset(
            supportedAbis = listOf("arm64-v8a"),
            assets = withoutUniversal
        )
        assertEquals("BraveMonoarm64.apk", chosen?.name)
    }
}

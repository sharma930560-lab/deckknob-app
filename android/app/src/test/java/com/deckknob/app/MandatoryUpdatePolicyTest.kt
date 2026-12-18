package com.deckknob.app

import com.deckknob.app.data.model.update.AnnouncementBannerConfig
import com.deckknob.app.data.model.update.RemoteAppConfig
import com.deckknob.app.util.ApkMetadataSnapshot
import com.deckknob.app.util.ApkSecurityVerifier
import com.deckknob.app.util.ReleaseReadinessValidator
import com.deckknob.app.util.ReleaseValidationResult
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MandatoryUpdatePolicyTest {

    private val validSha256 = "a".repeat(64)

    private fun validPolicy() = RemoteAppConfig(
        minSupportedVersionCode = 7,
        latestVersionCode = 7,
        latestVersionName = "1.0.6",
        mandatoryUpdate = true,
        updatePolicyEnabled = true,
        updateUrl = "https://github.com/sharma930560-lab/deckknob-app/releases/download/v1.0.6/app-release.apk",
        releaseNotes = listOf("Security enhancements")
    )

    private fun validApkSnapshot() = ApkMetadataSnapshot(
        packageName = ApkSecurityVerifier.EXPECTED_PACKAGE_NAME,
        versionCode = 7,
        versionName = "1.0.6",
        minSdkVersion = 24,
        certSha256 = ApkSecurityVerifier.PRODUCTION_CERT_SHA256,
        fileSha256 = validSha256,
        fileSizeBytes = 25_000_000L
    )

    @Test
    fun `version below minimum with forceUpdate and enabled triggers mandatory gate`() {
        val policy = validPolicy()
        assertTrue(policy.isMandatoryUpdateRequired(installedVersionCode = 6))
        assertFalse(policy.isVersionCompatible(installedVersionCode = 6))
        assertTrue(policy.hasValidHttpsUpdateUrl())
    }

    @Test
    fun `version equal or above minimum is allowed`() {
        val policy = RemoteAppConfig(
            minSupportedVersionCode = 6,
            latestVersionCode = 7,
            mandatoryUpdate = true,
            updatePolicyEnabled = true
        )
        assertFalse(policy.isMandatoryUpdateRequired(installedVersionCode = 6))
        assertFalse(policy.isMandatoryUpdateRequired(installedVersionCode = 7))
        assertTrue(policy.isVersionCompatible(installedVersionCode = 6))
        assertTrue(policy.isVersionCompatible(installedVersionCode = 7))
    }

    @Test
    fun `forceUpdate false or policy disabled never blocks app`() {
        val forceDisabled = RemoteAppConfig(
            minSupportedVersionCode = 10,
            mandatoryUpdate = false,
            updatePolicyEnabled = true
        )
        assertFalse(forceDisabled.isMandatoryUpdateRequired(installedVersionCode = 6))

        val policyDisabled = RemoteAppConfig(
            minSupportedVersionCode = 10,
            mandatoryUpdate = true,
            updatePolicyEnabled = false
        )
        assertFalse(policyDisabled.isMandatoryUpdateRequired(installedVersionCode = 6))
    }

    @Test
    fun `missing or non-https updateUrl is rejected safely`() {
        assertFalse(RemoteAppConfig(updateUrl = "").hasValidHttpsUpdateUrl())
        assertFalse(RemoteAppConfig(updateUrl = "http://example.com/app.apk").hasValidHttpsUpdateUrl())
        assertFalse(RemoteAppConfig(updateUrl = "javascript:alert(1)").hasValidHttpsUpdateUrl())
        assertTrue(RemoteAppConfig(updateUrl = "https://github.com/org/repo/app.apk").hasValidHttpsUpdateUrl())
    }

    @Test
    fun `normal announcement banner never triggers mandatory update`() {
        val withAnnouncementOnly = RemoteAppConfig(
            minSupportedVersionCode = 4,
            mandatoryUpdate = false,
            announcementBanner = AnnouncementBannerConfig(enabled = true, text = "Preview!")
        )
        assertFalse(withAnnouncementOnly.isMandatoryUpdateRequired(installedVersionCode = 6))
    }

    @Test
    fun `release readiness validator accepts valid policy and matching apk`() {
        val policyResult = ReleaseReadinessValidator.validatePolicyForActivation(
            policy = validPolicy(),
            currentInstalledVersionCode = 6,
            trustedSha256 = validSha256,
            requireTrustedChecksum = true
        )
        assertTrue(policyResult is ReleaseValidationResult.Valid)

        val apkResult = ReleaseReadinessValidator.validateApkAgainstRelease(
            apk = validApkSnapshot(),
            installedVersionCode = 6,
            expectedVersionCode = 7,
            expectedVersionName = "1.0.6",
            expectedSha256 = validSha256,
            expectedSizeBytes = 25_000_000L,
            deviceSdkInt = 36
        )
        assertTrue(apkResult is ReleaseValidationResult.Valid)
    }

    @Test
    fun `release readiness validator rejects invalid url, version inversion, and malformed checksum`() {
        val badPolicy = validPolicy().copy(
            updateUrl = "http://insecure.example.com/app.apk",
            latestVersionCode = 5,
            minSupportedVersionCode = 7,
            latestVersionName = "bad-ver"
        )
        val result = ReleaseReadinessValidator.validatePolicyForActivation(
            policy = badPolicy,
            currentInstalledVersionCode = 6,
            trustedSha256 = "not-a-sha",
            requireTrustedChecksum = true
        )
        assertTrue(result is ReleaseValidationResult.Invalid)
        val reasons = (result as ReleaseValidationResult.Invalid).reasons.joinToString(" | ")
        assertTrue(reasons.contains("HTTPS"))
        assertTrue(reasons.contains("cannot be below"))
        assertTrue(reasons.contains("semantic version"))
        assertTrue(reasons.contains("SHA-256"))
    }

    @Test
    fun `apk validator rejects wrong package, wrong cert, checksum mismatch, downgrade, sdk, and truncation`() {
        val badApk = validApkSnapshot().copy(
            packageName = "com.evil.clone",
            versionCode = 5,
            versionName = "1.0.4",
            minSdkVersion = 35,
            certSha256 = "f".repeat(64),
            fileSha256 = "b".repeat(64),
            fileSizeBytes = 100L
        )
        val result = ReleaseReadinessValidator.validateApkAgainstRelease(
            apk = badApk,
            installedVersionCode = 6,
            expectedVersionCode = 7,
            expectedVersionName = "1.0.6",
            expectedSha256 = validSha256,
            expectedSizeBytes = 25_000_000L,
            deviceSdkInt = 26
        )
        assertTrue(result is ReleaseValidationResult.Invalid)
        val reasons = (result as ReleaseValidationResult.Invalid).reasons.joinToString(" | ")
        assertTrue(reasons.contains("Package mismatch"))
        assertTrue(reasons.contains("Anti-downgrade"))
        assertTrue(reasons.contains("Signing certificate"))
        assertTrue(reasons.contains("SHA-256 checksum mismatch"))
        assertTrue(reasons.contains("minSdkVersion"))
        assertTrue(reasons.contains("size mismatch"))
    }
}

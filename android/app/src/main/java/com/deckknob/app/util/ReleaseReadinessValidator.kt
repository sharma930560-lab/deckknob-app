package com.deckknob.app.util

import com.deckknob.app.data.model.update.RemoteAppConfig

sealed class ReleaseValidationResult {
    data object Valid : ReleaseValidationResult()
    data class Invalid(val reasons: List<String>) : ReleaseValidationResult()
}

data class ApkMetadataSnapshot(
    val packageName: String,
    val versionCode: Int,
    val versionName: String,
    val minSdkVersion: Int,
    val certSha256: String,
    val fileSha256: String,
    val fileSizeBytes: Long
)

/**
 * Strict release-readiness validator used before activating a mandatory update policy
 * or accepting a downloaded release candidate.
 */
object ReleaseReadinessValidator {

    private val SEMVER_REGEX = Regex("""^\d+\.\d+\.\d+([.-][A-Za-z0-9]+)*$""")
    private val SHA256_REGEX = Regex("""^[A-Fa-f0-9]{64}$""")

    fun isValidSha256Format(sha256: String): Boolean =
        SHA256_REGEX.matches(sha256.trim())

    fun isValidVersionName(versionName: String): Boolean =
        SEMVER_REGEX.matches(versionName.trim())

    /**
     * Validates a remote update policy before it can be activated as mandatory.
     */
    fun validatePolicyForActivation(
        policy: RemoteAppConfig,
        currentInstalledVersionCode: Int,
        trustedSha256: String = "",
        requireTrustedChecksum: Boolean = false
    ): ReleaseValidationResult {
        val reasons = mutableListOf<String>()

        if (!policy.hasValidHttpsUpdateUrl()) {
            reasons.add("Update URL must be a valid HTTPS URL.")
        }
        if (policy.minSupportedVersionCode < 1) {
            reasons.add("minimumSupportedVersionCode must be >= 1.")
        }
        if (policy.latestVersionCode < policy.minSupportedVersionCode) {
            reasons.add("latestVersionCode (${policy.latestVersionCode}) cannot be below minimumSupportedVersionCode (${policy.minSupportedVersionCode}).")
        }
        if (policy.latestVersionCode <= currentInstalledVersionCode) {
            reasons.add("latestVersionCode (${policy.latestVersionCode}) must be greater than installed versionCode ($currentInstalledVersionCode).")
        }
        if (!isValidVersionName(policy.latestVersionName)) {
            reasons.add("latestVersionName '${policy.latestVersionName}' is not a valid semantic version.")
        }
        if (requireTrustedChecksum && !isValidSha256Format(trustedSha256)) {
            reasons.add("A valid 64-character trusted SHA-256 checksum is required.")
        } else if (trustedSha256.isNotBlank() && !isValidSha256Format(trustedSha256)) {
            reasons.add("Provided SHA-256 checksum is malformed.")
        }

        return if (reasons.isEmpty()) ReleaseValidationResult.Valid else ReleaseValidationResult.Invalid(reasons)
    }

    /**
     * Validates that a parsed APK matches release metadata, signing cert, checksum, and SDK compatibility.
     */
    fun validateApkAgainstRelease(
        apk: ApkMetadataSnapshot,
        installedVersionCode: Int,
        expectedVersionCode: Int,
        expectedVersionName: String,
        expectedSha256: String,
        expectedSizeBytes: Long = 0L,
        deviceSdkInt: Int = 24,
        trustedCertSha256: String = ApkSecurityVerifier.PRODUCTION_CERT_SHA256
    ): ReleaseValidationResult {
        val reasons = mutableListOf<String>()

        if (apk.packageName != ApkSecurityVerifier.EXPECTED_PACKAGE_NAME) {
            reasons.add("Package mismatch: expected ${ApkSecurityVerifier.EXPECTED_PACKAGE_NAME}, got ${apk.packageName}.")
        }
        if (apk.versionCode <= installedVersionCode) {
            reasons.add("Anti-downgrade rejection: APK versionCode (${apk.versionCode}) <= installed ($installedVersionCode).")
        }
        if (expectedVersionCode > 0 && apk.versionCode != expectedVersionCode) {
            reasons.add("Metadata mismatch: APK versionCode (${apk.versionCode}) != expected ($expectedVersionCode).")
        }
        if (!isValidVersionName(apk.versionName)) {
            reasons.add("APK versionName '${apk.versionName}' is invalid.")
        } else if (expectedVersionName.isNotBlank() && apk.versionName != expectedVersionName) {
            reasons.add("Metadata mismatch: APK versionName (${apk.versionName}) != expected ($expectedVersionName).")
        }
        if (apk.minSdkVersion > deviceSdkInt) {
            reasons.add("Incompatible minSdkVersion (${apk.minSdkVersion}) for device SDK ($deviceSdkInt).")
        }
        if (!apk.certSha256.equals(trustedCertSha256, ignoreCase = true)) {
            reasons.add("Signing certificate does not match trusted DECKKNOB production certificate.")
        }
        if (expectedSha256.isNotBlank()) {
            if (!isValidSha256Format(expectedSha256)) {
                reasons.add("Expected SHA-256 checksum is malformed.")
            } else if (!apk.fileSha256.equals(expectedSha256.trim(), ignoreCase = true)) {
                reasons.add("SHA-256 checksum mismatch.")
            }
        }
        if (apk.fileSizeBytes <= 0L) {
            reasons.add("APK file is empty.")
        } else if (expectedSizeBytes > 0L && apk.fileSizeBytes != expectedSizeBytes) {
            reasons.add("APK size mismatch (truncated or modified): expected $expectedSizeBytes bytes, got ${apk.fileSizeBytes}.")
        }

        return if (reasons.isEmpty()) ReleaseValidationResult.Valid else ReleaseValidationResult.Invalid(reasons)
    }
}

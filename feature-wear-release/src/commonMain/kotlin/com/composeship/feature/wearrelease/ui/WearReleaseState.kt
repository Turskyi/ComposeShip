package com.composeship.feature.wearrelease.ui

data class WearReleaseState(
    val projectRoot: String = "",
    val isProjectValid: Boolean = false,
    val buildInProgress: Boolean = false,
    val releaseNotes: String = "",
    val lastOutputLines: List<String> = emptyList(),

    // credentials / inputs
    val serviceAccountPath: String = "",
    val packageName: String = "",
    val keystorePath: String = "",
    val keystoreAlias: String = "",
    val savedServiceAccountPath: String = "",
    val savedPackageName: String = "",
    val savedKeystorePath: String = "",
    val savedKeystoreAlias: String = "",
    val track: String = "production",
    val needsConfirmation: Boolean = false,
    val statusMessage: String? = null,
    val isStatusError: Boolean = false
) {
    val isCredentialsDirty: Boolean
        get() = serviceAccountPath != savedServiceAccountPath ||
                packageName != savedPackageName ||
                keystorePath != savedKeystorePath ||
                keystoreAlias != savedKeystoreAlias
}

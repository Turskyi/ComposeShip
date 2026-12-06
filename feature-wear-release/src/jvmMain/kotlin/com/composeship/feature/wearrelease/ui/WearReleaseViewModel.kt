package com.composeship.feature.wearrelease.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.composeship.core.domain.service.FileSystemService
import com.composeship.core.domain.service.ProcessOutput
import com.composeship.core.domain.service.ProcessService
import com.composeship.feature.wearrelease.data.service.DesktopCredentialService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path

class WearReleaseViewModel(
    private val processService: ProcessService,
    private val fileSystemService: FileSystemService,
    private val credentialService: DesktopCredentialService
) : ViewModel() {

    private val _state = MutableStateFlow(WearReleaseState())
    val state: StateFlow<WearReleaseState> = _state.asStateFlow()

    fun onProjectRootChanged(path: String) {
        _state.update { it.copy(projectRoot = path) }
        validateProject(path)
    }

    fun onBrowseProjectRoot() {
        viewModelScope.launch {
            val path = fileSystemService.pickDirectory()
            if (path != null) {
                _state.update { it.copy(lastOutputLines = it.lastOutputLines + "Selected project root: $path") }
                onProjectRootChanged(path)
            } else {
                _state.update { it.copy(lastOutputLines = it.lastOutputLines + "Project root selection canceled.") }
            }
        }
    }

    private fun validateProject(path: String) {
        if (path.isEmpty()) return
        val settingsExists =
            fileSystemService.exists("$path/pubspec.yaml") || fileSystemService.exists(
                "$path/android"
            )
        _state.update { it.copy(isProjectValid = settingsExists) }
        // If project looks valid and packageName not provided, try to auto-detect it
        if (settingsExists && _state.value.packageName.isEmpty()) {
            try {
                val detected = detectPackageName(path)
                if (!detected.isNullOrEmpty()) {
                    _state.update {
                        it.copy(
                            packageName = detected,
                            lastOutputLines = it.lastOutputLines + "Auto-detected package: $detected"
                        )
                    }
                }
            } catch (_: Exception) {
                // ignore detection errors
            }
        }
        // If project looks valid and releaseNotes empty, set sensible default multilingual notes
        if (settingsExists && _state.value.releaseNotes.isEmpty()) {
            val defaultNotes = """
<en-CA>
Bug fixes and performance improvements. This release includes minor fixes and stability improvements to enhance reliability.
</en-CA>
<en-GB>
Bug fixes and performance improvements. This release includes minor fixes and stability improvements to enhance reliability.
</en-GB>
<nl-NL>
Foutoplossingen en prestatieverbeteringen. Deze release bevat kleine bugfixes en stabiliteitsverbeteringen om de betrouwbaarheid te vergroten.
</nl-NL>
<pl-PL>
Poprawki błędów i usprawnienia wydajności. Ta wersja zawiera drobne poprawki i poprawia stabilność aplikacji.
</pl-PL>
<uk>
Виправлення помилок та покращення продуктивності. Оновлення містить невеликі виправлення та підвищує стабільність роботи додатка.
</uk>
""".trimIndent()
            _state.update {
                it.copy(
                    releaseNotes = defaultNotes,
                    lastOutputLines = it.lastOutputLines + "Inserted default release notes."
                )
            }
        }
    }

    private fun detectPackageName(projectRoot: String): String? {
        // 1) AndroidManifest.xml
        val manifestPaths = listOf(
            "$projectRoot/android/app/src/main/AndroidManifest.xml",
            "$projectRoot/android/src/main/AndroidManifest.xml",
            "$projectRoot/android/app/src/main/AndroidManifest.xml"
        )

        for (p in manifestPaths) {
            try {
                val content = fileSystemService.readFile(p) ?: continue
                val m =
                    Regex("<manifest[^>]*\\bpackage\\s*=\\s*\"(.*?)\"").find(
                        content
                    )
                if (m != null) return m.groupValues[1]
            } catch (_: Exception) {
            }
        }

        // 2) build.gradle (applicationId) or build.gradle.kts (namespace)
        val gradlePaths = listOf(
            "$projectRoot/android/app/build.gradle",
            "$projectRoot/android/app/build.gradle.kts",
            "$projectRoot/android/build.gradle",
            "$projectRoot/android/build.gradle.kts"
        )

        for (p in gradlePaths) {
            try {
                val content = fileSystemService.readFile(p) ?: continue
                // applicationId 'com.example.app' or "com.example.app"
                Regex("applicationId\\s+['\"](.*?)['\"]").find(content)
                    ?.let { return it.groupValues[1] }
                // namespace = "com.example.app"
                Regex("namespace\\s*=\\s*['\"](.*?)['\"]").find(content)
                    ?.let { return it.groupValues[1] }
            } catch (_: Exception) {
            }
        }

        return null
    }

    fun buildWear(projectRoot: String) {
        viewModelScope.launch {
            _state.update {
                it.copy(
                    buildInProgress = true,
                    lastOutputLines = listOf("Starting fresh flutter build..."),
                    statusMessage = null
                )
            }
            try {
                performBuildWear(projectRoot)
            } finally {
                _state.update { it.copy(buildInProgress = false) }
            }
        }
    }

    private suspend fun performBuildWear(projectRoot: String): Boolean {
        if (!_state.value.isProjectValid) {
            _state.update { it.copy(lastOutputLines = (it.lastOutputLines + "Invalid project root. Select a Flutter project (pubspec.yaml or android/ present).")) }
            return false
        }

        _state.update {
            it.copy(
                lastOutputLines = it.lastOutputLines + "Starting flutter build..."
            )
        }
        var success = false
        try {
            processService.execute(
                listOf(
                    "flutter",
                    "build",
                    "appbundle",
                    "--flavor",
                    "wear",
                    "--release",
                    "-t",
                    "lib/main.dart"
                ), projectRoot
            )
                .collect { output ->
                    when (output) {
                        is ProcessOutput.Stdout -> _state.update {
                            it.copy(
                                lastOutputLines = (it.lastOutputLines + output.line).takeLast(
                                    200
                                )
                            )
                        }

                        is ProcessOutput.Stderr -> _state.update {
                            it.copy(
                                lastOutputLines = (it.lastOutputLines + output.line).takeLast(
                                    200
                                )
                            )
                        }

                        is ProcessOutput.Complete -> {
                            success = output.exitCode == 0
                        }

                        is ProcessOutput.Error -> {
                            _state.update {
                                it.copy(
                                    lastOutputLines = it.lastOutputLines + "ERROR: ${output.throwable.message}"
                                )
                            }
                        }
                    }
                }
        } catch (e: Exception) {
            _state.update {
                it.copy(
                    lastOutputLines = it.lastOutputLines + "ERROR: ${e.message}"
                )
            }
        }
        return success
    }

    fun generateReleaseNotesFromGit(projectRoot: String) {
        viewModelScope.launch {
            _state.update { it.copy(buildInProgress = true) }
            try {
                val lastTagCmd = listOf("git", "describe", "--tags", "--abbrev=0")
                var fromRef = ""
                try {
                    processService.execute(lastTagCmd, projectRoot).collect { o ->
                        if (o is ProcessOutput.Stdout) fromRef = o.line.trim()
                    }
                } catch (_: Exception) {
                    // no tag
                    fromRef = ""
                }

                val logCmd = if (fromRef.isNotEmpty()) listOf(
                    "git",
                    "log",
                    "$fromRef..HEAD",
                    "--pretty=format:- %s (%an)"
                )
                else listOf("git", "log", "--pretty=format:- %s (%an)")

                val sb = StringBuilder()
                processService.execute(logCmd, projectRoot).collect { o ->
                    if (o is ProcessOutput.Stdout) {
                        sb.appendLine(o.line)
                    }
                }

                val notes = sb.toString().trim()
                _state.update { it.copy(releaseNotes = notes) }
            } finally {
                _state.update { it.copy(buildInProgress = false) }
            }
        }
    }

    fun onReleaseNotesChanged(text: String) {
        _state.update { it.copy(releaseNotes = text) }
    }

    init {
        viewModelScope.launch {
            loadSavedCredentials()
        }
    }

    private suspend fun loadSavedCredentials() {
        val svc = credentialService
        val sa = svc.getCredential("wear_service_account") ?: ""
        val pkg = svc.getCredential("wear_package_name") ?: ""
        val ks = svc.getCredential("wear_keystore_path") ?: ""
        val alias = svc.getCredential("wear_keystore_alias") ?: ""

        _state.update {
            it.copy(
                serviceAccountPath = sa,
                packageName = pkg,
                keystorePath = ks,
                keystoreAlias = alias,
                savedServiceAccountPath = sa,
                savedPackageName = pkg,
                savedKeystorePath = ks,
                savedKeystoreAlias = alias
            )
        }
    }

    fun saveCredentials() {
        viewModelScope.launch {
            performSaveCredentials()
        }
    }

    private suspend fun performSaveCredentials() {
        val current = _state.value
        credentialService.saveCredential(
            "wear_service_account",
            current.serviceAccountPath
        )
        credentialService.saveCredential(
            "wear_package_name",
            current.packageName
        )
        credentialService.saveCredential(
            "wear_keystore_path",
            current.keystorePath
        )
        credentialService.saveCredential(
            "wear_keystore_alias",
            current.keystoreAlias
        )
        _state.update {
            it.copy(
                savedServiceAccountPath = it.serviceAccountPath,
                savedPackageName = it.packageName,
                savedKeystorePath = it.keystorePath,
                savedKeystoreAlias = it.keystoreAlias,
                lastOutputLines = it.lastOutputLines + "Credentials saved."
            )
        }
    }

    fun onServiceAccountPathChanged(path: String) {
        _state.update { it.copy(serviceAccountPath = path) }
    }

    fun onPackageNameChanged(pkg: String) {
        _state.update { it.copy(packageName = pkg) }
    }

    fun onKeystorePathChanged(path: String) {
        _state.update { it.copy(keystorePath = path) }
    }

    fun onKeystoreAliasChanged(alias: String) {
        _state.update { it.copy(keystoreAlias = alias) }
    }

    fun onTrackChanged(track: String) {
        _state.update { it.copy(track = track) }
    }

    fun onBrowseServiceAccount() {
        viewModelScope.launch {
            val p = fileSystemService.pickFile("json")
            if (p != null) {
                _state.update {
                    it.copy(
                        serviceAccountPath = p,
                        lastOutputLines = it.lastOutputLines + "Selected service account: $p"
                    )
                }
            } else {
                _state.update { it.copy(lastOutputLines = it.lastOutputLines + "Service account selection canceled.") }
            }
        }
    }

    fun onBrowseKeystore() {
        viewModelScope.launch {
            val p = fileSystemService.pickFile("jks")
            if (p != null) {
                _state.update {
                    it.copy(
                        keystorePath = p,
                        lastOutputLines = it.lastOutputLines + "Selected keystore: $p"
                    )
                }
            } else {
                _state.update { it.copy(lastOutputLines = it.lastOutputLines + "Keystore selection canceled.") }
            }
        }
    }

    private fun chooseAab(projectRoot: String): String? {
        val preferred = listOf(
            "$projectRoot/build/app/outputs/bundle/wearRelease/app-wear-release.aab",
            "$projectRoot/build/app/outputs/bundle/wearRelease/app-wear-release.aab",
            "$projectRoot/build/outputs/apk/wearRelease/app-wear-release.aab",
            "$projectRoot/build/app/outputs/bundle/wearRelease",
            "$projectRoot/build/app/outputs/bundle"
        )

        for (p in preferred) {
            try {
                if (fileSystemService.exists(p)) return p
            } catch (_: Exception) {
            }
        }

        val found = try {
            fileSystemService.listFiles(projectRoot)
                .firstOrNull { it.endsWith(".aab") }
        } catch (_: Exception) {
            null
        }

        return found?.let { if (it.startsWith("/")) it else "$projectRoot/$it" }
    }

    private suspend fun signAabIfNeeded(
        projectRoot: String,
        aabPath: String?
    ): String? {
        if (aabPath == null) return null
        try {
            val verifyCmd =
                listOf("jarsigner", "-verify", "-verbose", "-certs", aabPath)
            var alreadySigned = false
            processService.execute(verifyCmd, projectRoot).collect { o ->
                if (o is ProcessOutput.Stdout && o.line.contains("jar signed.")) {
                    alreadySigned = true
                }
            }

            if (alreadySigned) return aabPath

            val ks = _state.value.keystorePath.ifEmpty { null }
            if (ks == null) {
                _state.update { it.copy(lastOutputLines = it.lastOutputLines + "No keystore provided; cannot sign AAB.") }
                return null
            }

            val kp = "$projectRoot/android/key.properties"
            var storepass = ""
            var keypass = ""
            var alias = _state.value.keystoreAlias
            if (fileSystemService.exists(kp)) {
                val content = fileSystemService.readFile(kp) ?: ""
                storepass =
                    Regex("SIGNING_KEY_RELEASE_PASSWORD=(.*)").find(content)?.groupValues?.get(
                        1
                    ) ?: ""
                keypass =
                    Regex("SIGNING_KEY_RELEASE_KEY_PASSWORD=(.*)").find(content)?.groupValues?.get(
                        1
                    ) ?: ""
                alias = alias.ifEmpty {
                    Regex("SIGNING_KEY_RELEASE_KEY=(.*)").find(content)?.groupValues?.get(
                        1
                    ) ?: alias
                }
            }

            val cmd = mutableListOf("jarsigner", "-keystore", ks)
            if (storepass.isNotEmpty()) cmd.addAll(
                listOf(
                    "-storepass",
                    storepass
                )
            )
            if (keypass.isNotEmpty()) cmd.addAll(listOf("-keypass", keypass))
            cmd.addAll(listOf(aabPath, alias.ifEmpty { "release" }))

            processService.execute(cmd, projectRoot).collect { o ->
                when (o) {
                    is ProcessOutput.Stdout -> _state.update {
                        it.copy(
                            lastOutputLines = (it.lastOutputLines + o.line).takeLast(
                                200
                            )
                        )
                    }

                    is ProcessOutput.Stderr -> _state.update {
                        it.copy(
                            lastOutputLines = (it.lastOutputLines + o.line).takeLast(
                                200
                            )
                        )
                    }

                    else -> {}
                }
            }

            return aabPath
        } catch (e: Exception) {
            _state.update { it.copy(lastOutputLines = it.lastOutputLines + "Signing error: ${e.message}") }
            return null
        }
    }

    fun prepareAndUpload(projectRoot: String) {
        viewModelScope.launch {
            _state.update {
                it.copy(
                    buildInProgress = true,
                    lastOutputLines = it.lastOutputLines + "Preparing upload...",
                    statusMessage = null
                )
            }
            try {
                var aab = chooseAab(projectRoot)
                if (aab == null) {
                    _state.update { it.copy(lastOutputLines = it.lastOutputLines + "No .aab found. Building it automatically...") }
                    val buildSuccess = performBuildWear(projectRoot)
                    if (!buildSuccess) {
                        _state.update { it.copy(lastOutputLines = it.lastOutputLines + "Build failed. Cannot proceed with upload.") }
                        return@launch
                    }
                    aab = chooseAab(projectRoot)
                    if (aab == null) {
                        _state.update { it.copy(lastOutputLines = it.lastOutputLines + "Build succeeded but .aab still not found.") }
                        return@launch
                    }
                }

                if (_state.value.track == "production" && !_state.value.needsConfirmation) {
                    _state.update {
                        it.copy(
                            needsConfirmation = true,
                            lastOutputLines = it.lastOutputLines + "Production selected — press Upload again to confirm."
                        )
                    }
                    return@launch
                }

                val signed: String =
                    signAabIfNeeded(projectRoot, aab) ?: return@launch

                performSaveCredentials()

                performUploadToPlayFastlane(
                    projectRoot,
                    signed,
                    _state.value.serviceAccountPath,
                    _state.value.packageName,
                    _state.value.track
                )
            } finally {
                _state.update { it.copy(buildInProgress = false) }
            }
        }
    }

    fun findAabPath(projectRoot: String): String? {
        val candidates = listOf(
            "$projectRoot/build/app/outputs/bundle/release",
            "$projectRoot/build/app/outputs/bundle/wearRelease",
            "$projectRoot/android/app/build/outputs/bundle/release",
            "$projectRoot/build/outputs"
        )

        for (base in candidates) {
            try {
                if (fileSystemService.exists(base)) {
                    val files = fileSystemService.listFiles(base)
                    val aab = files.firstOrNull { it.endsWith(".aab") }
                    if (aab != null) return if (aab.startsWith("/")) aab else "$base/$aab"
                }
            } catch (_: Exception) {
                /* ignore */
            }
        }
        return null
    }

    private suspend fun performUploadToPlayFastlane(
        projectRoot: String,
        aabPath: String?,
        jsonKeyPath: String,
        packageName: String,
        track: String = "production"
    ) {
        val actualAab = aabPath ?: findAabPath(projectRoot)
        if (actualAab == null) {
            _state.update { it.copy(lastOutputLines = it.lastOutputLines + "No .aab found. Build first or provide path.") }
            return
        }
        val releaseNotesMetadata = createReleaseNotesMetadata(_state.value.releaseNotes)
        _state.update {
            it.copy(
                lastOutputLines = listOf(
                    if (releaseNotesMetadata == null) "Starting fastlane supply without release notes (the field is blank)."
                    else "Starting fastlane supply with release notes..."
                )
            )
        }
        val playTrack = if (track.startsWith("wear:")) track else "wear:$track"
        val cmd = mutableListOf(
            "fastlane",
            "supply",
            "--aab", actualAab,
            "--json_key", jsonKeyPath,
            "--package_name", packageName,
            "--track", playTrack,
            "--skip_upload_metadata", "true",
            "--skip_upload_images", "true",
            "--skip_upload_screenshots", "true"
        )

        // Fastlane uploads Play's "What's new" from locale-specific changelog files.
        // Changelogs are separate from store-listing metadata, so leave the latter disabled.
        if (releaseNotesMetadata != null) {
            cmd.addAll(
                listOf(
                    "--metadata_path", releaseNotesMetadata.toString(),
                    "--skip_upload_changelogs", "false"
                )
            )
        }

        try {
            processService.execute(cmd, projectRoot).collect { output ->
                when (output) {
                is ProcessOutput.Stdout -> _state.update {
                    it.copy(
                        lastOutputLines = (it.lastOutputLines + output.line).takeLast(
                            200
                        )
                    )
                }

                is ProcessOutput.Stderr -> _state.update {
                    it.copy(
                        lastOutputLines = (it.lastOutputLines + output.line).takeLast(
                            200
                        )
                    )
                }

                is ProcessOutput.Complete -> {
                    if (output.exitCode == 0) {
                        _state.update {
                            it.copy(
                                statusMessage = "Upload successful!",
                                isStatusError = false
                            )
                        }
                    } else {
                        _state.update {
                            it.copy(
                                statusMessage = "Upload failed. Check logs for details.",
                                isStatusError = true
                            )
                        }
                    }
                }

                is ProcessOutput.Error -> {
                    _state.update {
                        it.copy(
                            lastOutputLines = it.lastOutputLines + "ERROR: ${output.throwable.message}",
                            statusMessage = "Upload error: ${output.throwable.message}",
                            isStatusError = true
                        )
                    }
                }
                }
            }
        } finally {
            releaseNotesMetadata?.toFile()?.deleteRecursively()
        }
    }

    /** Creates Fastlane's Android changelog layout from the release-notes field. */
    private fun createReleaseNotesMetadata(releaseNotes: String): Path? {
        if (releaseNotes.isBlank()) return null

        val localizedNotes = Regex(
            "<([a-z]{2,3}(?:-[A-Z]{2})?)>\\s*(.*?)\\s*</\\1>",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
        ).findAll(releaseNotes).map { match ->
            match.groupValues[1] to match.groupValues[2]
        }.filter { (_, text) -> text.isNotBlank() }.toList().ifEmpty {
            listOf("en-US" to releaseNotes.trim())
        }

        return try {
            val metadataPath = Files.createTempDirectory("composeship-play-metadata-")
            localizedNotes.forEach { (locale, text) ->
                val changelogDirectory = metadataPath.resolve(locale).resolve("changelogs")
                Files.createDirectories(changelogDirectory)
                Files.writeString(
                    changelogDirectory.resolve("default.txt"),
                    text.trim(),
                    StandardCharsets.UTF_8
                )
            }
            metadataPath
        } catch (e: Exception) {
            _state.update {
                it.copy(lastOutputLines = it.lastOutputLines + "Could not prepare release notes: ${e.message}")
            }
            null
        }
    }
}

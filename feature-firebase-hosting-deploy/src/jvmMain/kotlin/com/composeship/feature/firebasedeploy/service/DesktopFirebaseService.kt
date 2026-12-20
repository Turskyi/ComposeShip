package com.composeship.feature.firebasedeploy.service

import com.composeship.core.domain.service.ProcessOutput
import com.composeship.core.domain.service.ProcessService
import com.composeship.feature.firebasedeploy.domain.FirebaseService
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import java.nio.file.Files
import java.nio.file.Paths

class DesktopFirebaseService(
    private val processService: ProcessService
) : FirebaseService {
    override fun deploy(projectRoot: String): Flow<ProcessOutput> = flow {
        val isFlutterProject = Files.exists(Paths.get(projectRoot, "pubspec.yaml"))

        val buildCommand = if (isFlutterProject) {
            emit(ProcessOutput.Stdout("Building Flutter web distribution..."))
            listOf("flutter", "build", "web", "--release")
        } else {
            emit(ProcessOutput.Stdout("Building WASM distribution..."))
            val webModule = listOf("app/webApp", "composeApp", "webApp").firstOrNull { module ->
                Files.exists(Paths.get(projectRoot, *module.split("/").toTypedArray(), "build.gradle.kts"))
            } ?: "composeApp"

            val gradleProject = if (webModule.startsWith(":")) webModule else ":${webModule.replace('/', ':')}"
            val gradleTask = "$gradleProject:wasmJsBrowserDistribution"
            listOf("./gradlew", gradleTask)
        }
        
        var buildExitCode = -1
        processService.execute(buildCommand, directory = projectRoot).collect { output ->
            if (output is ProcessOutput.Complete) {
                buildExitCode = output.exitCode
            } else {
                emit(output)
            }
        }

        if (buildExitCode == 0) {
            emit(ProcessOutput.Stdout("Deploying to Firebase Hosting..."))
            val deployCommand = listOf("firebase", "deploy", "--only", "hosting")
            emitAll(processService.execute(deployCommand, directory = projectRoot))
        } else if (buildExitCode != -1) {
            emit(ProcessOutput.Complete(buildExitCode))
        }
    }

    override fun deployFromGitHub(repoUrl: String, branch: String): Flow<ProcessOutput> = flow {
        val tempDir = Files.createTempDirectory("composeship-firebase")
        val tempPath = tempDir.toAbsolutePath().toString()

        try {
            emit(ProcessOutput.Stdout("Cloning repository $repoUrl (branch: $branch)..."))
            val cloneCommand = listOf("git", "clone", "-b", branch, "--single-branch", repoUrl, ".")

            var cloneExitCode = -1
            processService.execute(cloneCommand, directory = tempPath).collect { output ->
                if (output is ProcessOutput.Complete) {
                    cloneExitCode = output.exitCode
                } else {
                    emit(output)
                }
            }

            if (cloneExitCode == 0) {
                emitAll(deploy(tempPath))
            } else if (cloneExitCode != -1) {
                emit(ProcessOutput.Complete(cloneExitCode))
            }
        } catch (e: Exception) {
            emit(ProcessOutput.Error(e))
        }
    }
}

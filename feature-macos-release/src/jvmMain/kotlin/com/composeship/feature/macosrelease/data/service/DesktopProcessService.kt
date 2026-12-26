package com.composeship.feature.macosrelease.data.service

import com.composeship.core.domain.service.ProcessOutput
import com.composeship.core.domain.service.ProcessService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader

class DesktopProcessService : ProcessService {

    private val systemAndShellPath: String by lazy {
        val isWindows = System.getProperty("os.name").lowercase().contains("win")
        val userHome = System.getProperty("user.home") ?: ""
        val pathSeparator = File.pathSeparator

        val pathEntries = mutableListOf<String>()

        // 1. Existing System PATH
        val envPath = System.getenv("PATH")
        if (!envPath.isNullOrBlank()) {
            pathEntries.addAll(envPath.split(pathSeparator))
        }

        // 2. Query user login shell PATH on macOS/Linux
        if (!isWindows) {
            try {
                val shell = if (File("/bin/zsh").exists()) "/bin/zsh" else "/bin/bash"
                val proc = ProcessBuilder(shell, "-l", "-c", "echo \$PATH")
                    .redirectError(ProcessBuilder.Redirect.DISCARD)
                    .start()
                val output = proc.inputStream.bufferedReader().readText().trim()
                if (proc.waitFor() == 0 && output.isNotEmpty()) {
                    pathEntries.addAll(output.split(pathSeparator))
                }
            } catch (_: Exception) {
                // Ignore shell resolution failure
            }
        }

        // 3. Fallback well-known binary directories
        val fallbackDirs = if (isWindows) {
            listOf(
                "$userHome\\flutter\\bin",
                "$userHome\\AppData\\Local\\Pub\\Cache\\bin"
            )
        } else {
            listOf(
                "/opt/homebrew/bin",
                "/opt/homebrew/sbin",
                "/usr/local/bin",
                "/usr/local/sbin",
                "$userHome/flutter/bin",
                "$userHome/.flutter/bin",
                "$userHome/fvm/default/bin",
                "$userHome/developer/flutter/bin",
                "$userHome/Development/flutter/bin",
                "$userHome/development/flutter/bin",
                "$userHome/.pub-cache/bin",
                "$userHome/.local/bin",
                "$userHome/bin"
            )
        }

        pathEntries.addAll(fallbackDirs)

        pathEntries
            .filter { it.isNotBlank() && File(it).isDirectory }
            .distinct()
            .joinToString(pathSeparator)
    }

    private fun buildCommandString(command: List<String>): String {
        return command.joinToString(" ") { arg ->
            if (arg.contains(" ") || arg.contains("\"") || arg.contains("'") || arg.contains("$") || arg.isEmpty()) {
                "'" + arg.replace("'", "'\\''") + "'"
            } else {
                arg
            }
        }
    }

    override fun execute(
        command: List<String>,
        directory: String?,
        env: Map<String, String>
    ): Flow<ProcessOutput> = callbackFlow {
        val isWindows = System.getProperty("os.name").lowercase().contains("win")
        val commandString = buildCommandString(command)

        val realCommand = if (isWindows) {
            listOf("cmd.exe", "/c", commandString)
        } else {
            val shell = when {
                File("/bin/zsh").exists() -> "/bin/zsh"
                File("/bin/bash").exists() -> "/bin/bash"
                else -> "/bin/sh"
            }
            listOf(shell, "-l", "-c", commandString)
        }

        val processBuilder = ProcessBuilder(realCommand)
        directory?.let { processBuilder.directory(File(it)) }
        val environment = processBuilder.environment()
        environment["PATH"] = systemAndShellPath
        environment.putAll(env)
        processBuilder.redirectErrorStream(false)

        var process: Process? = null
        try {
            val startedProcess = processBuilder.start()
            process = startedProcess

            val stdoutJob = launch(Dispatchers.IO) {
                BufferedReader(InputStreamReader(startedProcess.inputStream)).use { reader ->
                    var line: String?
                    while (reader.readLine().also { line = it } != null) {
                        trySend(ProcessOutput.Stdout(line!!))
                    }
                }
            }

            val stderrJob = launch(Dispatchers.IO) {
                BufferedReader(InputStreamReader(startedProcess.errorStream)).use { reader ->
                    var line: String?
                    while (reader.readLine().also { line = it } != null) {
                        trySend(ProcessOutput.Stderr(line!!))
                    }
                }
            }

            launch(Dispatchers.IO) {
                val exitCode = startedProcess.waitFor()
                stdoutJob.join()
                stderrJob.join()
                trySend(ProcessOutput.Complete(exitCode))
                close()
            }
        } catch (e: Exception) {
            if (isAppSandboxed()) {
                val execName = command.firstOrNull() ?: "binary"
                trySend(ProcessOutput.Stderr("macOS App Sandbox policy (active in TestFlight / App Store builds) prevents spawning external CLI tools ('$execName')."))
                trySend(ProcessOutput.Stderr("To build and deploy local projects with your local CLI tools, please use a direct non-sandboxed build of ComposeShip."))
            }
            trySend(ProcessOutput.Error(e))
            close(e)
        }

        awaitClose {
            process?.let {
                if (it.isAlive) {
                    it.destroyForcibly()
                }
            }
        }
    }

    private fun isAppSandboxed(): Boolean {
        val containerId = System.getenv("APP_SANDBOX_CONTAINER_ID")
        val userHome = System.getProperty("user.home") ?: ""
        return !containerId.isNullOrEmpty() || userHome.contains("/Containers/")
    }
}

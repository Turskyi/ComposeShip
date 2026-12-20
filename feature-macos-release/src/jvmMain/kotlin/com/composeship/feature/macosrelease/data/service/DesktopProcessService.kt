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
    override fun execute(
        command: List<String>,
        directory: String?,
        env: Map<String, String>
    ): Flow<ProcessOutput> = callbackFlow {
        val isWindows = System.getProperty("os.name").lowercase().contains("win")
        val realCommand = if (command.firstOrNull() == "./gradlew" || command.firstOrNull() == "gradlew") {
            if (isWindows) {
                listOf("cmd.exe", "/c", "gradlew.bat") + command.drop(1)
            } else {
                listOf("/bin/sh", "./gradlew") + command.drop(1)
            }
        } else {
            command
        }
        val processBuilder = ProcessBuilder(realCommand)
        directory?.let { processBuilder.directory(File(it)) }
        processBuilder.environment().putAll(env)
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
}

package com.composeship.feature.firebasedeploy.ui

import com.composeship.core.domain.service.FileSystemService
import com.composeship.core.domain.service.ProcessOutput
import com.composeship.feature.firebasedeploy.domain.FirebaseService
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FirebaseDeployViewModelTest {

    @Test
    fun validatesComposeMultiplatformProjectWithFirebaseJson() {
        val files = mapOf(
            "/project/firebase.json" to "{}",
            "/project/composeApp/build.gradle.kts" to "// build script"
        )
        val viewModel = createViewModel(files)
        viewModel.onProjectRootChanged("/project")

        val state = viewModel.state.value
        assertTrue(state.isProjectValid)
        assertNull(state.projectValidationError)
    }

    @Test
    fun validatesFlutterProjectWithFirebaseJson() {
        val files = mapOf(
            "/flutter_project/firebase.json" to "{}",
            "/flutter_project/pubspec.yaml" to "name: flutter_app"
        )
        val viewModel = createViewModel(files)
        viewModel.onProjectRootChanged("/flutter_project")

        val state = viewModel.state.value
        assertTrue(state.isProjectValid)
        assertNull(state.projectValidationError)
    }

    @Test
    fun invalidatesProjectMissingFirebaseJson() {
        val files = mapOf(
            "/project/pubspec.yaml" to "name: flutter_app"
        )
        val viewModel = createViewModel(files)
        viewModel.onProjectRootChanged("/project")

        val state = viewModel.state.value
        assertFalse(state.isProjectValid)
        assertTrue(state.projectValidationError?.contains("firebase.json") == true)
    }

    @Test
    fun invalidatesProjectMissingWebModuleAndPubspec() {
        val files = mapOf(
            "/project/firebase.json" to "{}"
        )
        val viewModel = createViewModel(files)
        viewModel.onProjectRootChanged("/project")

        val state = viewModel.state.value
        assertFalse(state.isProjectValid)
        assertTrue(state.projectValidationError?.contains("firebase.json") == true)
    }

    private fun createViewModel(files: Map<String, String>): FirebaseDeployViewModel {
        return FirebaseDeployViewModel(
            firebaseService = FakeFirebaseService(),
            fileSystemService = FakeFileSystemService(files)
        )
    }

    private class FakeFileSystemService(
        private val files: Map<String, String>
    ) : FileSystemService {
        override fun exists(path: String): Boolean = files.containsKey(path)
        override fun length(path: String): Long = files[path]?.length?.toLong() ?: 0L
        override fun listFiles(path: String): List<String> = files.keys.filter { it.startsWith(path) }
        override fun getUserHome(): String = "/user/home"
        override fun getTempDir(): String = "/tmp"
        override fun readFile(path: String): String? = files[path]
        override suspend fun pickDirectory(): String? = null
        override suspend fun pickFile(extension: String?): String? = null
    }

    private class FakeFirebaseService : FirebaseService {
        override fun deploy(projectRoot: String): Flow<ProcessOutput> = emptyFlow()
        override fun deployFromGitHub(repoUrl: String, branch: String): Flow<ProcessOutput> = emptyFlow()
    }
}

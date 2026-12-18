package com.jarvisai.assistant

import com.jarvisai.assistant.voice.native.BengaliTtsModelSpec
import com.jarvisai.assistant.voice.native.ModelDownloadManager
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.security.MessageDigest

class ModelDownloadManagerTest {

    private lateinit var server: MockWebServer
    private lateinit var modelDir: File
    private lateinit var manager: ModelDownloadManager

    @Before
    fun setup() {
        server = MockWebServer()
        server.start()
        modelDir = File(System.getProperty("java.io.tmpdir"), "jarvis_model_test_${System.nanoTime()}")
        manager = ModelDownloadManager(OkHttpClient(), modelDir)
    }

    @After
    fun teardown() {
        runCatching { server.shutdown() }
        modelDir.deleteRecursively()
    }

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes)
            .joinToString("") { byte -> "%02x".format(byte) }

    @Test
    fun verifiedDownloadInstallsFile() = runTest {
        val payload = "bn-model-weights".toByteArray()
        server.enqueue(MockResponse().setResponseCode(200).setBody(String(payload)))
        val result = manager.downloadAll(
            baseUrl = server.url("/").toString(),
            paths = listOf("bn/model.onnx"),
            expectedSha256 = mapOf("bn/model.onnx" to sha256(payload))
        )
        val installs = result.getOrThrow()
        assertEquals(1, installs.size)
        assertFalse(installs.first().fromCache)
        assertEquals("bn-model-weights", installs.first().file.readText())
        assertEquals(1, server.requestCount)
    }

    @Test
    fun checksumMismatchDeletesDownloadAndFails() = runTest {
        server.enqueue(MockResponse().setResponseCode(200).setBody("corrupted"))
        val result = manager.downloadAll(
            baseUrl = server.url("/").toString(),
            paths = listOf("bn/model.onnx"),
            expectedSha256 = mapOf("bn/model.onnx" to sha256("different".toByteArray()))
        )
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()?.message.orEmpty().contains("SHA-256 mismatch"))
        assertFalse(File(modelDir, "bn/model.onnx").exists())
        assertFalse(File(modelDir, "bn/model.onnx.part").exists())
    }

    @Test
    fun missingChecksumRefusesDownloadWithoutAnyRequest() = runTest {
        val result = manager.downloadAll(
            baseUrl = server.url("/").toString(),
            paths = listOf("bn/model.onnx"),
            expectedSha256 = emptyMap()
        )
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()?.message.orEmpty().contains("SHA-256"))
        assertEquals(0, server.requestCount)
    }

    @Test
    fun httpErrorFailsWithoutInstalling() = runTest {
        server.enqueue(MockResponse().setResponseCode(404))
        val result = manager.downloadAll(
            baseUrl = server.url("/").toString(),
            paths = listOf("bn/model.onnx"),
            expectedSha256 = mapOf("bn/model.onnx" to sha256(ByteArray(0)))
        )
        assertTrue(result.isFailure)
        assertFalse(File(modelDir, "bn/model.onnx").exists())
    }

    @Test
    fun secondDownloadUsesVerifiedCache() = runTest {
        val payload = "cached-model".toByteArray()
        server.enqueue(MockResponse().setResponseCode(200).setBody(String(payload)))
        val hashes = mapOf("bn/model.onnx" to sha256(payload))
        manager.downloadAll(server.url("/").toString(), listOf("bn/model.onnx"), hashes).getOrThrow()
        val second = manager.downloadAll(server.url("/").toString(), listOf("bn/model.onnx"), hashes).getOrThrow()
        assertTrue(second.first().fromCache)
        assertEquals(1, server.requestCount)
    }

    @Test
    fun corruptedCachedFileIsRedownloaded() = runTest {
        val good = "good-model".toByteArray()
        val hashes = mapOf("bn/model.onnx" to sha256(good))
        val target = File(modelDir, "bn/model.onnx")
        target.parentFile?.mkdirs()
        target.writeText("tampered")
        server.enqueue(MockResponse().setResponseCode(200).setBody(String(good)))
        val result = manager.downloadAll(server.url("/").toString(), listOf("bn/model.onnx"), hashes).getOrThrow()
        assertFalse(result.first().fromCache)
        assertEquals("good-model", target.readText())
    }

    @Test
    fun installedStateAndCleanup() = runTest {
        val payload = "abc".toByteArray()
        val hashes = mapOf("a.bin" to sha256(payload))
        assertFalse(manager.isInstalled(listOf("a.bin"), hashes))
        server.enqueue(MockResponse().setResponseCode(200).setBody(String(payload)))
        manager.downloadAll(server.url("/").toString(), listOf("a.bin"), hashes).getOrThrow()
        assertTrue(manager.isInstalled(listOf("a.bin"), hashes))
        assertTrue(manager.storageBytes() >= 3L)
        assertTrue(manager.deleteAll())
        assertFalse(manager.isInstalled(listOf("a.bin"), hashes))
    }

    @Test
    fun geodeSpecListsRealRequiredFiles() {
        val spec = BengaliTtsModelSpec.GEODE_BENGALI_FEMALE
        assertEquals("Maximilian228/Geode-TTS-Indic", spec.repoId)
        assertEquals(0, spec.speakerId)
        assertEquals("female", spec.speakerLabel)
        assertTrue(spec.requiredPaths().containsAll(listOf("bn/model.onnx", "bn/tokens.txt", "vocos.onnx")))
        assertTrue(spec.optionalPaths().contains("vocos.int8.onnx"))
        assertTrue(spec.acousticLicense.contains("CC-BY-4.0"))
        assertTrue(spec.baseUrl.startsWith("https://huggingface.co/"))
    }
}

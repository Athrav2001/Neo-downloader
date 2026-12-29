package ir.neo.plugin.common_android.task

import okio.Path.Companion.toPath
import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputDirectory
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.TaskAction
import org.gradle.internal.os.OperatingSystem
import org.gradle.process.ExecOperations
import java.io.File
import java.io.FileOutputStream
import java.util.Base64
import javax.inject.Inject

sealed interface KeystoreContent {
    companion object {
        fun fromUri(
            uriString: String,
        ): KeystoreContent {
            val splitIndex = uriString.indexOf(':')
            if (splitIndex == -1) {
                val maybeFile = File(uriString)
                return if (maybeFile.exists()) {
                    FromFile(maybeFile)
                } else {
                    // Backward compatibility: allow raw base64 secret values too.
                    FromBase64(uriString)
                }
            }
            val type = uriString.substring(0, splitIndex)
            val data = uriString.substring(splitIndex + 1)
            return when (type) {
                "file" -> {
                    FromFile(File(data))
                }

                "base64" -> {
                    FromBase64(data)
                }

                else -> error("please provide file or Base64 ( base64:abcdefg or file:/path/to/file )")
            }
        }
    }

    fun getContent(): ByteArray
    data class FromFile(private val file: File) : KeystoreContent {
        override fun getContent(): ByteArray {
            return file.readBytes()
        }
    }

    data class FromBase64(private val base64Content: String) : KeystoreContent {
        override fun getContent(): ByteArray {
            return Base64.getDecoder().decode(base64Content)
        }
    }

}

abstract class SignApkTask : DefaultTask() {
    @get:Inject
    internal abstract val execOps: ExecOperations

    @get:InputDirectory
    abstract val inputDir: DirectoryProperty

    @get:OutputDirectory
    abstract val outputDIr: DirectoryProperty

    @get:Internal
    abstract val keystoreUri: Property<String>

    @get:Internal
    abstract val keystorePassword: Property<String>

    @get:Internal
    abstract val keyAlias: Property<String>

    @get:Internal
    abstract val keyPassword: Property<String>

    @get:Input
    abstract val platformToolsVersion: Property<String>

    init {
        outputs.cacheIf { false }
    }

    private fun getApkSignerFile(): String {
        val androidHome = System.getenv("ANDROID_HOME")?.toPath()
            ?: throw GradleException("ANDROID HOME environment variable is not set.")
        val dir = androidHome / "build-tools" / platformToolsVersion.get()
        val name = if (OperatingSystem.current().isWindows) {
            "apksigner.bat"
        } else {
            "apksigner"
        }
        return (dir / name).toString()
    }

    @TaskAction
    fun sign() {
        val inputDir = inputDir.get().asFile
        if (!inputDir.exists()) {
            throw IllegalArgumentException("Input APK does not exist: ${inputDir.absolutePath}")
        }
        val outputDir = outputDIr.get().asFile
        val keystorePassword: String = keystorePassword.orNull?.takeIf { it.isNotEmpty() }
            ?: throw GradleException("NDM_KEYSTORE_FILE_PASSWORD is not configured.")
        val keyPassword: String = keyPassword.orNull?.takeIf { it.isNotEmpty() }
            ?: throw GradleException("NDM_KEYSTORE_KEY_PASSWORD is not configured.")
        val keyAlias: String = keyAlias.orNull?.takeIf { it.isNotEmpty() }
            ?: throw GradleException("NDM_KEYSTORE_KEY_ALIAS is not configured.")
        val tempKeyStoreFile = getKeyStoreFile()
        try {
            inputDir.listFiles().orEmpty().filter {
                it.name.endsWith(".apk")
            }.forEach {
                signSingleApk(
                    inputApk = it,
                    outputApk = outputDir.resolve(it.name),
                    keystoreFile = tempKeyStoreFile,
                    keystorePassword = keystorePassword,
                    keyAlias = keyAlias,
                    keyPassword = keyPassword
                )
            }
        } finally {
            tempKeyStoreFile.delete()
        }
    }

    private fun getKeyStoreFile(): File {
        val keystoreUriValue = keystoreUri.orNull?.takeIf { it.isNotEmpty() }
            ?: throw GradleException("NDM_KEYSTORE_FILE is not configured.")
        val keystoreContent = KeystoreContent.fromUri(
            keystoreUriValue,
        )
        // Decode base64 keystore to owner-only temp file
        val tempKeystore = File.createTempFile("keystore", ".jks")
        tempKeystore.setReadable(false, false)
        tempKeystore.setWritable(false, false)
        tempKeystore.setExecutable(false, false)
        tempKeystore.setReadable(true, true)
        tempKeystore.setWritable(true, true)
        FileOutputStream(tempKeystore).use { fos ->
            fos.write(keystoreContent.getContent())
        }
        return tempKeystore
    }

    fun signSingleApk(
        inputApk: File,
        outputApk: File,
        keystoreFile: File,
        keystorePassword: String,
        keyAlias: String,
        keyPassword: String,
    ) {
        logger.lifecycle("Signing APK: $inputApk")
        logger.lifecycle("Output APK: $outputApk")

        execOps.exec {
            environment("NDM_APKSIGNER_KS_PASS", keystorePassword)
            environment("NDM_APKSIGNER_KEY_PASS", keyPassword)
            commandLine(
                getApkSignerFile(),
                "sign",
                "--ks", keystoreFile.absolutePath,
                "--ks-pass", "env:NDM_APKSIGNER_KS_PASS",
                "--key-pass", "env:NDM_APKSIGNER_KEY_PASS",
                "--ks-key-alias", keyAlias,
                "--out", outputApk.absolutePath,
                inputApk.absolutePath,
            )
        }

        logger.lifecycle("Signed APK generated at: $outputApk")

    }
}

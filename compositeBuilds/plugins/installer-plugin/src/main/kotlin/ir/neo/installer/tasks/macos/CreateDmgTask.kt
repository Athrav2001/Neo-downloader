package ir.neo.installer.tasks.macos

import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputDirectory
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.TaskAction
import org.gradle.process.ExecOperations
import java.io.File
import javax.inject.Inject

abstract class CreateDmgTask : DefaultTask() {
    @get:Inject
    abstract val execOps: ExecOperations

    @get:InputDirectory
    abstract val inputDir: DirectoryProperty

    @get:OutputDirectory
    abstract val destFolder: DirectoryProperty

    @get:Input
    abstract val appName: Property<String>

    @get:Input
    abstract val iconSize: Property<Int>

    @get:Input
    abstract val windowWidth: Property<Int>

    @get:Input
    abstract val windowHeight: Property<Int>

    @get:Input
    abstract val iconsY: Property<Int>

    @get:Input
    abstract val appOffsetX: Property<Int>

    @get:Input
    abstract val folderOffsetX: Property<Int>

    @get:Input
    abstract val windowX: Property<Int>

    @get:Input
    abstract val windowY: Property<Int>

    @get:Input
    abstract val appFileName: Property<String>

    @get:InputFile
    abstract val backgroundImage: Property<File>

    @get:InputFile
    abstract val volumeIcon: Property<File>

    @get:InputFile
    abstract val licenseFile: Property<File>

    @get:Input
    abstract val outputFileName: Property<String>

    @get:Internal
    abstract val dmgExecutable: Property<File>

    init {
        dmgExecutable.convention(
            project.provider {
                val process = ProcessBuilder("which", "create-dmg")
                    .redirectErrorStream(true)
                    .start()
                val path = process.inputStream.bufferedReader().readText().trim()
                val exitCode = process.waitFor()
                if (exitCode != 0 || path.isBlank()) {
                    throw GradleException("create-dmg not found in PATH. Please install it or check your PATH.")
                }
                File(path)
            }
        )
    }

    private fun resolveUserId(): String {
        val process = ProcessBuilder("id", "-u")
            .redirectErrorStream(true)
            .start()
        val uid = process.inputStream.bufferedReader().readText().trim()
        val exitCode = process.waitFor()
        if (exitCode != 0 || uid.isBlank()) {
            throw GradleException("Failed to determine current user id via 'id -u'.")
        }
        return uid
    }

    @TaskAction
    fun run() {
        val executable = dmgExecutable.get()
        val outputFileNameWithExt = outputFileName.get() + ".dmg"
        val uid = resolveUserId()

        // Use launchctl to run in the user's GUI session.
        // This is required because create-dmg uses AppleScript to manipulate Finder,
        // which only works inside an active user session with GUI access.
        val command = listOf(
            "launchctl", "asuser", uid,
            executable.absolutePath,
            "--volname", appName.get(),
            "--background", backgroundImage.get().absolutePath,
            "--window-size", windowWidth.get().toString(), windowHeight.get().toString(),
            "--icon-size", iconSize.get().toString(),
            "--icon", appFileName.get(), appOffsetX.get().toString(), iconsY.get().toString(),
            "--app-drop-link", folderOffsetX.get().toString(), iconsY.get().toString(),
            "--eula", licenseFile.get().absolutePath,
            "--volicon", volumeIcon.get().absolutePath,
            "--window-pos", windowX.get().toString(), windowY.get().toString(),
            destFolder.file(outputFileNameWithExt).get().asFile.absolutePath,
            inputDir.get().asFile.absolutePath,
        )

        logger.debug("Creating DMG with command: {}", command)

        execOps.exec {
            commandLine(command)
            isIgnoreExitValue = false
        }
    }
}

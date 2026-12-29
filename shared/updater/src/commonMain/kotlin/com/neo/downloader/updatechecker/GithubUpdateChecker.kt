package com.neo.downloader.updatechecker

import com.neo.downloader.github.GithubApi
import com.neo.downloader.ArtifactUtil
import io.github.z4kn4fein.semver.Version
import ir.neo.util.platform.Arch
import ir.neo.util.platform.Platform

class GithubUpdateChecker(
    currentVersion: Version,
    private val githubApi: GithubApi,
) : UpdateChecker(currentVersion) {
    override suspend fun getMyPlatformLatestVersion(): UpdateInfo {
        return getLatestVersionsForThisDevice()
    }

    private suspend fun getLatestVersionsForThisDevice(): UpdateInfo {
        val release = githubApi.getLatestReleases()
        val currentPlatform = Platform.getCurrentPlatform()
        val currentArch = Arch.getCurrentArch()
        val updateSources = mutableListOf<UpdateSource>()
        var foundVersion: Version? = null
        var initializedVersionFromAssetNames = false
        val sha256AssetsByBaseName = release.assets
            .filter { it.name.endsWith(".sha256", ignoreCase = true) }
            .associateBy { it.name.dropLast(".sha256".length) }
        for (asset in release.assets) {
            val isHashFile = asset.name.endsWith(".md5", ignoreCase = true) ||
                asset.name.endsWith(".sha256", ignoreCase = true)
            if (isHashFile) continue
            val v = ArtifactUtil.getArtifactInfo(asset.name) ?: continue
            if (v.platform != currentPlatform) continue
            // universal builds should be installed on any arch
            if (!v.arch.isCompatible(currentArch)) continue
            if (!initializedVersionFromAssetNames) {
                foundVersion = v.version
                initializedVersionFromAssetNames = true
            }
            val sha256Hash = sha256AssetsByBaseName[asset.name]
                ?.let { githubApi.fetchText(it.downloadLink) }
                ?.trim()
                ?.substringBefore(' ')
                ?.takeIf { SHA256_REGEX.matches(it) }
            updateSources.add(
                UpdateSource.DirectDownloadLink(
                    link = asset.downloadLink,
                    name = asset.name,
                    hash = sha256Hash,
                    installableArch = v.arch,
                )
            )
        }
        return UpdateInfo(
            version = foundVersion
                ?: Version.parse(release.version.removePrefix("v")),
            platform = currentPlatform,
            arch = currentArch,
            changeLog = release.body ?: "",
            updateSource = updateSources
        )
    }

    private companion object {
        val SHA256_REGEX = Regex("^[a-fA-F0-9]{64}$")
    }
}

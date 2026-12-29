package com.neo.downloader.android.pages.browser.adblock

import android.content.Context
import java.io.File

object AdBlockStoragePaths {
    @Volatile
    private var initializedBaseDir: File? = null

    fun init(context: Context) {
        initializedBaseDir = context.applicationContext.filesDir.resolve("adblock").apply {
            mkdirs()
        }
    }

    fun baseDir(): File {
        return requireNotNull(initializedBaseDir) {
            "AdBlockStoragePaths.init(context) must be called before accessing AdBlock storage."
        }
    }

    fun sourcesFile(): File = baseDir().resolve("adBlockSources.json")

    fun hostsFile(): File = baseDir().resolve("adBlockHosts.txt")

    fun sourceHostsDir(): File = baseDir().resolve("adBlockSourceHosts")
}


package com.neo.downloader.updateapplier

import com.neo.downloader.updatechecker.UpdateInfo
import com.neo.downloader.updatechecker.UpdateSource

abstract class BaseUpdateApplier : UpdateApplier {
    abstract override fun updateSupported(): Boolean

    abstract fun getUpdatePreparer(): UpdatePreparer
    private val preparingFlag = java.util.concurrent.atomic.AtomicBoolean(false)

    override suspend fun applyUpdate(
        updateInfo: UpdateInfo,
    ) {
        if (!updateSupported()) {
            return
        }
        validateAppStateOnApplyUpdate()
        if (!preparingFlag.compareAndSet(false, true)) {
            return
        }
        try {
            val downloadSource = getBestDownloadSource(updateInfo)
            val updatePreparer = getUpdatePreparer()
            val preparedUpdate = updatePreparer.prepareUpdate(downloadSource)
            if (!preparedUpdate.isValid()) {
                return
            }
            val updateInstaller = getUpdateInstaller(preparedUpdate)
            try {
                updateInstaller.installUpdate()
            } catch (e: Exception) {
                throw RuntimeException(
                    buildString {
                        appendLine("can't start installation")
                        e.localizedMessage?.let(this::append)
                    },
                    e,
                )
            }
        } finally {
            preparingFlag.set(false)
        }
    }

    protected val preparing: Boolean
        get() = preparingFlag.get()

    protected fun extension(name: String): String {
        return name.substringAfterLast('.', "")
    }

    override suspend fun cleanup() {
        getUpdatePreparer().disposeAllUpdates()
    }

    abstract fun getBestDownloadSource(updateInfo: UpdateInfo): UpdateSource
    abstract fun getUpdateInstaller(preparedUpdate: UpdatePreparer.PreparedUpdate): UpdateInstaller
    open fun validateAppStateOnApplyUpdate() {}

}

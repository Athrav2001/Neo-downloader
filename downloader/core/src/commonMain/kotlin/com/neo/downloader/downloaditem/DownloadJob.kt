package com.neo.downloader.downloaditem

import com.neo.downloader.DownloadManager
import com.neo.downloader.destination.DownloadDestination
import com.neo.downloader.utils.ExceptionUtils
import ir.neo.util.suspendGuardedEntry
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.job
import kotlinx.coroutines.launch

abstract class DownloadJob(
    val downloadManager: DownloadManager,
) {
    protected val _isDownloadActive = MutableStateFlow(false)
    val isDownloadActive = _isDownloadActive.asStateFlow()

    abstract val downloadItem: IDownloadItem
    val id get() = downloadItem.id
    val scope = CoroutineScope(SupervisorJob())
    var activeDownloadScope: CoroutineScope? = null
    abstract fun getDestination(): DownloadDestination
    private val booted = suspendGuardedEntry()

    protected val _status = MutableStateFlow<DownloadJobStatus>(DownloadJobStatus.IDLE)
    val status = _status.asStateFlow()

    suspend fun boot() {
        booted.action {
            actualBoot()
        }
    }

    abstract suspend fun actualBoot()
    abstract fun initializeDestination()
    abstract suspend fun reset()
    abstract suspend fun resume()
    abstract suspend fun pause(throwable: Throwable = CancellationException())
    abstract suspend fun saveState()
    protected fun ensureBooted() {
        require(booted.isDone()) {
            "DownloadJob is not booted! Call boot() before using this object."
        }
    }

    private val finishing = java.util.concurrent.atomic.AtomicBoolean(false)

    protected fun startAutoSaver() {
        activeDownloadScope?.launch(Dispatchers.IO) {
            while (true) {
                try {
                    saveState()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    e.printStackTrace()
                }
                delay(1000)
            }
        }
    }

    protected fun onDownloadResuming() {
        finishing.set(false)
        _status.update {
            DownloadJobStatus.Resuming
        }
        downloadManager.onDownloadResuming(downloadItem)
    }

    protected fun onDownloadResumed() {
        _status.update { DownloadJobStatus.Downloading }
        downloadManager.onDownloadResumed(downloadItem)
    }

    protected suspend fun onDownloadCanceled(throwable: Throwable) {
        finishing.set(false)
        _status.update { DownloadJobStatus.Canceled(throwable) }
        if (ExceptionUtils.isNormalCancellation(throwable)) {
            downloadItem.status = DownloadStatus.Paused
        } else {
            downloadItem.status = DownloadStatus.Error
        }
        _isDownloadActive.update { false }
        saveState()
        downloadManager.onDownloadCanceled(downloadItem, throwable)
    }

    protected fun onDownloadFinished() {
        if (!finishing.compareAndSet(false, true)) return
        scope.launch(Dispatchers.IO) {
            try {
                getDestination().onAllPartsCompleted {
                    _status.value = DownloadJobStatus.PreparingFile(it)
                }
            } catch (e: Exception) {
                finishing.set(false)
                pause(e)
                return@launch
            }
            try {
                onDownloadFinishedBeforeComplete()
            } catch (e: Exception) {
                if (ExceptionUtils.isNormalCancellation(e)) {
                    finishing.set(false)
                    pause(e)
                    return@launch
                }
                e.printStackTrace()
            }
            downloadItem.status = DownloadStatus.Completed
            downloadItem.completeTime = System.currentTimeMillis()
            _status.value = DownloadJobStatus.Finished
            _isDownloadActive.update { false }
            onDownloadFinishedBeforeSave()
            saveState()
            downloadManager.onDownloadFinished(downloadItem)
        }
    }

    protected open suspend fun onDownloadFinishedBeforeComplete() {}
    open fun onDownloadFinishedBeforeSave() {}
    abstract fun getDownloadedSize(): Long

    fun downloadRemoved(
        removeOutputFile: Boolean = true,
    ) {
        ensureBooted()
        onDownloadRemovedCleanup()
        getDestination().cleanUpJunkFiles()
        if (removeOutputFile) {
            getDestination().deleteOutputFile()
        }
    }

    protected open fun onDownloadRemovedCleanup() {}

    abstract fun reloadSettings()

    fun newScopeBasedOn(scope: CoroutineScope): CoroutineScope {
        return CoroutineScope(scope.coroutineContext + SupervisorJob(scope.coroutineContext.job))
    }

    fun close() {
        scope.cancel()
    }

    abstract suspend fun changeConfig(
        updater: (IDownloadItem) -> Unit,
        extraConfig: DownloadJobExtraConfig?
    ): IDownloadItem
    abstract suspend fun extraConfigsReceived(config: DownloadJobExtraConfig)
}

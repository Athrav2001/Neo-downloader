package com.neo.downloader.downloaditem.http

import com.neo.downloader.DownloadManager
import com.neo.downloader.connection.HttpDownloaderClient
import com.neo.downloader.connection.response.expectSuccess
import com.neo.downloader.destination.DownloadDestination
import com.neo.downloader.destination.SimpleDownloadDestination
import com.neo.downloader.downloaditem.DownloadJob
import com.neo.downloader.downloaditem.DownloadJobExtraConfig
import com.neo.downloader.downloaditem.DownloadJobStatus
import com.neo.downloader.downloaditem.DownloadStatus
import com.neo.downloader.downloaditem.IDownloadItem
import com.neo.downloader.downloaditem.hls.HlsRemuxBridge
import com.neo.downloader.exception.DownloadValidationException
import com.neo.downloader.exception.PrepareDestinationFailedException
import com.neo.downloader.exception.FileChangedException
import com.neo.downloader.exception.ServerResumeSupportChangeException
import com.neo.downloader.exception.TooManyErrorException
import com.neo.downloader.part.*
import com.neo.downloader.utils.*
import ir.neo.util.tryAtomicMove
import ir.neo.util.tryLocked
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okio.Buffer
import okio.Throttler
import okio.buffer
import okio.sink
import java.io.File
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap


/**
 * alive object that responsible for download a file
 */

class HttpDownloadJob(
    override val downloadItem: HttpDownloadItem,
    downloadManager: DownloadManager,
    val client: HttpDownloaderClient,
) : DownloadJob(
    downloadManager = downloadManager,
) {
    val listDb by downloadManager::dlListDb
    val partListDb by downloadManager::partListDb
    private val parts: MutableList<RangedPart> = mutableListOf()
    private lateinit var destination: SimpleDownloadDestination
    override fun getDestination(): DownloadDestination {
        return destination
    }

    var supportsConcurrent: Boolean? = null
        private set

    val supportsResume: Boolean?
        get() = if (downloadItem.useYtDlpFallback) true else supportsConcurrent

    var serverLastModified: Long? = null
        private set

    override suspend fun actualBoot() {
        initializeDestination()
        loadPartState()
        supportsConcurrent = when (getParts().size) {
            in 2..Int.MAX_VALUE -> true
            else -> null
        }
        applySpeedLimit()
        downloadedSizeBeforeRetry = getDownloadedSize()
    }

    override fun initializeDestination() {
        val outFile = downloadManager.calculateOutputFile(downloadItem)
        destination = SimpleDownloadDestination(
            file = outFile,
            emptyFileCreator = downloadManager.emptyFileCreator,
            appendExtensionToIncompleteDownloads = downloadManager.settings.appendExtensionToIncompleteDownloads,
            downloadId = id
        )
    }

    private fun setParts(list: List<RangedPart>) {
        this.parts.clear()
        list.forEach {
            if (it.isCompleted) {
                it.statusFlow.update { PartDownloadStatus.Completed }
            }
        }
        this.parts.addAll(list)
    }

    val itemSaveLock = Mutex()
    val partLock = Mutex()
    private suspend fun loadPartState() {
        val rangedParts = partLock.withLock {
            partListDb.getParts(id)
        } as? RangedParts
        setParts(rangedParts?.list.orEmpty())
    }


    // if strict mode is false part downloader going to download data without any validation of content length
    // this is only acceptable when resume is not supported and multiple get requests results multiple result
    @Volatile
    private var strictDownload = true

    fun expectValid(size: Long, parts: List<LongRange>) {
        val parts = parts.sortedBy { it.first }
        require(parts.first().first == 0L)
        require(parts.last().last == size - 1)
        for (i in 1..<parts.size) {
            val a = parts[i - 1]
            val b = parts[i]
            require(a.last + 1 == b.first)
        }
    }

    override suspend fun reset() {
        pause()
        clearPartDownloaderList()
        setParts(emptyList())
        downloadItem.contentLength = IDownloadItem.LENGTH_UNKNOWN
        downloadItem.serverETag = null
        downloadItem.status = DownloadStatus.Added
        downloadItem.startTime = null
        downloadItem.completeTime = null
        downloadItem.useYtDlpFallback = false
        pairedAudioPrefetchJob?.cancel()
        pairedAudioPrefetchJob = null
        pairedAudioPrefetchFailed = false
        prefetchedAudioFile = null
        ytDlpAudioBytes = 0L
        YtDlpFallbackBridge.handler?.cancel(ytDlpProcessId)
        YtDlpFallbackBridge.handler?.cancel(ytDlpAudioProcessId)
        runCatching {
            val tempFile = getYtDlpTempFile()
            tempFile.delete()
            File(tempFile.parentFile, "${tempFile.name}.part").delete()
            getPairedAudioTempFile().delete()
            getPairedAudioDoneFile().delete()
        }
        cleanupYtDlpInfoJson()
        strictDownload = true
        downloadedSizeBeforeRetry = 0 // nothing
        saveState()
        downloadManager.onDownloadItemChange(downloadItem)
    }


    override suspend fun resume() {
        if (isDownloadActive.value) {
            return
        }
        _isDownloadActive.update { true }
        resumeWithNewScope(
            newActiveScope = createAndInitializeDownloadScope(),
            isInFirstResume = true
        )
    }

    fun createAndInitializeDownloadScope(): CoroutineScope {
        val newActiveScope = newScopeBasedOn(scope)
            .also {
                activeDownloadScope = it
            }
        return newActiveScope
    }

    private suspend fun resumeWithNewScope(
        newActiveScope: CoroutineScope,
        isInFirstResume: Boolean,
    ) {

//        println(parts.filter { !it.isCompleted })
        return newActiveScope.launch {
            //boot download item from storage!
            boot()
            // if download item is booted and parts is not empty it means that we resumed that file in some point
            // but we should check if all parts are already downloaded to finish the job before hitting the server unnecessarily!
            if (parts.isNotEmpty() && parts.all { it.isCompleted }) {
                onDownloadFinished()
                return@launch
            }
            if (canUseYtDlpFallback()) {
                if (!downloadItem.useYtDlpFallback) {
                    downloadItem.useYtDlpFallback = true
                    saveState()
                }
                runYtDlpFallback()
                return@launch
            }
            onDownloadResuming()
            try {
                fetchDownloadInfoAndValidate()
                createPartsIfNotCreated()
                prepareDestination {
                    _status.value = DownloadJobStatus.PreparingFile(it)
                }
                createPartDownloaderList()
//                println("part downloaders created")
                beginDownloadParts()
                startPairedAudioPrefetchIfNeeded(newActiveScope)
                startAutoSaver()
                downloadItem.status = DownloadStatus.Downloading
                if (downloadItem.startTime == null) {
                    downloadItem.startTime = System.currentTimeMillis()
                }
                saveState()
                onDownloadResumed()
            } catch (e: Exception) {
                e.printStackIfNOtUsual()
                val shouldStop = when {
                    ExceptionUtils.isNormalCancellation(e) -> true
                    e is DownloadValidationException -> e.isCritical()
                    else -> false
                }
                if (shouldStop) {
                    // this function called from activeDownloadScope
                    // so we change the scope here to prevent cancel this suspend function
                    scope.launch {
                        pause(e)
                    }
                } else {
                    downloadFailedRetryOrPause(
                        e = e,
                        isInFirstResume = isInFirstResume,
                    )
                }
            }
        }.join()
    }


    private suspend fun prepareDestination(
        onProgressUpdate: (Int?) -> Unit,
    ) {
        withContext(Dispatchers.IO) {
            destination.outputSize = downloadItem.contentLength
                .takeIf {
                    // reset size if we have a non-strict download (webpage etc.
                    strictDownload
                }
                ?.takeIf {
                    // reset output file if we can't support the file
                    supportsConcurrent != false
                }
                ?: IDownloadItem.LENGTH_UNKNOWN
            // first we try to create the folder
            // maybe the storage wasn't mounted yet, in that case we get an exception here
            // it should be here to prevent resetting the download
            try {
                destination.prepareDestinationFolder()
            } catch (e: Exception) {
                e.throwIfCancelled()
                throw PrepareDestinationFailedException(e)
            }
            if (!destination.isDownloadedPartsIsValid()) {
                //file deleted or something!
                parts.forEach { it.resetCurrent() }
                saveState()
            }
//          thisLogger().info("preparing file")
            try {
                destination.prepareFile(onProgressUpdate)
            } catch (e: Exception) {
                e.throwIfCancelled()
                throw PrepareDestinationFailedException(e)
            }
            val lastModified = serverLastModified.takeIf { downloadManager.settings.useServerLastModifiedTime }
            destination.setLastModified(lastModified)
//            thisLogger().info("file prepared")
        }
    }

    override fun getDownloadedSize(): Long {
        val partsBytes = getParts().sumOf {
            it.howMuchProceed()
        }
        return partsBytes + ytDlpAudioBytes
    }


    fun onPreferredConnectionCountChanged() {
        activeDownloadScope?.launch {
            beginDownloadParts()
        }
    }

    override suspend fun changeConfig(
        updater: (IDownloadItem) -> Unit,
        extraConfig: DownloadJobExtraConfig?
    ): IDownloadItem {
        boot()
        val previousItem = downloadItem.copy()
        val newItem = previousItem.copy().apply(updater)
        val previousDestination = downloadManager.calculateOutputFile(previousItem)
        val newDestination = downloadManager.calculateOutputFile(newItem)
        val shouldUpdateDestination = previousDestination != newDestination
        if (shouldUpdateDestination) {
            if (isDownloadActive.value) {
                pause()
            }
            destination.moveOutput(newDestination)
        }
        // if there is no error update the actual download item
        downloadItem.applyFrom(newItem)
        if (shouldUpdateDestination) {
            // destination should be closed for now!
            initializeDestination()
        }
        if (previousItem.preferredConnectionCount != downloadItem.preferredConnectionCount) {
            onPreferredConnectionCountChanged()
        }
        if (previousItem.link != downloadItem.link) {
            onLinkChanged()
        }
        applySpeedLimit()
        extraConfig?.let {
            extraConfigsReceived(it)
        }
        saveDownloadItem()
        return downloadItem
    }

    private fun applySpeedLimit() {
        jobThrottler.bytesPerSecond(bytesPerSecond = downloadItem.speedLimit)
    }

    fun onLinkChanged() {
        scope.launch {
            if (activeDownloadScope?.isActive == true) {
                pause()
                resume()
            }

        }
    }

    fun getRequestedPartitionCount(): Int {
        return downloadItem.preferredConnectionCount
            ?: downloadManager.settings.defaultThreadCount
    }

    private suspend fun createPartsIfNotCreated() {
        if (parts.isNotEmpty()) {
            return
        }
        if (downloadItem.contentLength == IDownloadItem.LENGTH_UNKNOWN) {
            setParts(
                listOf(RangedPart(0, null, 0))
            )
        } else {
            if (supportsConcurrent == true) {
                //split parts
                setParts(
                    splitToRange(
                        minPartSize = downloadManager.settings.minPartSize,
                        maxPartCount = getRequestedPartitionCount().toLong(),
                        size = downloadItem.contentLength,
                    ).map {
                        RangedPart(it.first, it.last)
                    })
            } else {
                setParts(
                    listOf(RangedPart(0, (downloadItem.contentLength - 1).takeIf { it >= 0 }, 0))
                )
            }

        }

//        thisLogger().info("dl_$id parts created $parts")

        saveState()
    }

    private val partSplitLock = Any()
    private val partLoopLock = Mutex()

    //    private val c = AtomicInteger(0)
    private fun beginDownloadParts() {
        if (partLoopLock.isLocked) {
            return
        }
        activeDownloadScope?.launch {
            if (!partLoopLock.tryLock()) {
                return@launch
            }
//            c.incrementAndGet()
            try {
                val activeCount = getPartDownloaderList()
                    .count { it.active && !it.part.isCompleted }
                val howMuchCreate = getRequestedPartitionCount() - activeCount
                if (howMuchCreate > 0) {
                    val mutableInactivePartDownloaderList = getPartDownloaderList()
                        .filter { !it.active && !it.part.isCompleted }
                        .sortedBy { it.part.from }
                        .toMutableList()
//                    println(mutableInactivePartDownloaderList)

                    fun getPartDownloader(): HttpPartDownloader? {
                        val inactivePart =
                            runCatching { mutableInactivePartDownloaderList.removeAt(0) }.getOrNull()
                        if (inactivePart != null) return inactivePart
                        if (supportsConcurrent == true && downloadManager.settings.dynamicPartCreationMode) {
                            synchronized(partSplitLock) {
                                val candidates = getPartDownloaderList()
                                    .toList()
                                    .filter { it.canBeSplit() }
                                    .sortedByDescending {
                                        it.part.remainingLength
                                    }
                                for (i in candidates) {
                                    val newPart = i.splitPart()
                                    if (newPart != null) {
//                                        println("a part split")
                                        parts.add(newPart)
                                        parts.sortBy { it.from }
                                        return getOrCreatePartDownloader(newPart)
                                    }
                                }
                            }
                        }
                        return null
                    }
                    for (i in 1..howMuchCreate) {
                        val partDownloader = getPartDownloader()
                        if (partDownloader == null) {
//                            println("part downloader is null")
                            break
                        }
                        if (partDownloader.part.isCompleted) {
//                            println("it seems part is downloaded!")
                            continue
                        }
//                        println("got new part downloader ${partDownloader.part}")
                        partDownloader.start()
                    }
                }
                if (howMuchCreate < 0) {
                    partDownloaderList.values
                        .toList()
                        .filter { it.active }
                        .sortedByDescending { it.part.from }
                        .take(-howMuchCreate)
                        .onEach {
                            it.stop()
                        }.onEach {
                            it.join()
                            it.awaitIdle()
                        }
                }
            } catch (e: Exception) {
                throw e
            } finally {
//                println("C:" + c)
                partLoopLock.unlock()
//                c.decrementAndGet()
            }
        }
    }

    private fun onPartHaveToManyError(throwable: Throwable) {
        var paused = false
        if (throwable is DownloadValidationException) {
            if (throwable.isCritical()) {
                //stop the whole job! as we have big problem here
                paused = true
                scope.launch {
                    pause(throwable)
                }
            }
        }
        val activeParts = partDownloaderList.values.filter { it.active }
        val allHaveError = activeParts.isNotEmpty() && activeParts.all { it.injured() }
        if (allHaveError && !paused) {
//            println("all have error!")
            downloadFailedRetryOrPause(
                e = throwable,
                isInFirstResume = false,
            )
        }
    }

    // for this download job only, it has higher priority than download manager settings
    var _maxAllowedRetries: Int? = null
    fun getMaxAllowedRetries(): Int {
        return _maxAllowedRetries ?: downloadManager.settings.maxDownloadRetryCount
    }

    var failedDownloadTries = 0
    val delayForEachRetry = 3_000L
    private var downloadedSizeBeforeRetry = 0L

    private var retryJob: Job? = null

    private val retryLock = Mutex()

    // I have to improve this function to not allow accessing it concurrently
    private fun downloadFailedRetryOrPause(
        e: Throwable,
        isInFirstResume: Boolean,
    ) {
        //moving to the main scope and request to cancel activeDownload scope!
        scope.launch {
            if (isInFirstResume && failedDownloadTries == 0 && !shouldRetryIfInitialFailed()) {
                if (ExceptionUtils.isNetworkError(e) || ExceptionUtils.isResponseError(e)) {
                    pause(e)
                    return@launch
                }
            }
            // can't proceed
            if (e is DownloadValidationException && e.isCritical()) {
                pause(e)
                return@launch
            }
            val shouldFallbackToYtDlp = canUseYtDlpFallback() && (
                (e is com.neo.downloader.exception.UnSuccessfulResponseException && e.code in PERMANENT_HTTP_ERROR_CODES) ||
                    isGoogleVideoUrl(downloadItem.link)
                )
            if (shouldFallbackToYtDlp && !downloadItem.useYtDlpFallback) {
                switchToYtDlpFallback()
                return@launch
            }
            if (e is com.neo.downloader.exception.UnSuccessfulResponseException && e.code in PERMANENT_HTTP_ERROR_CODES) {
                pause(e)
                return@launch
            }
            val downloadedSize = getDownloadedSize()
            if (downloadedSize > downloadedSizeBeforeRetry) {
                // download had progress! so we reset it
                failedDownloadTries = 0
            } else {
                failedDownloadTries++
            }
            downloadedSizeBeforeRetry = downloadedSize

            // we always have one try (the initial resume action), after that others are retries!
            val retriedCount = (failedDownloadTries - 1).coerceAtLeast(0)
            if (retriedCount < getMaxAllowedRetries()) {
                retry(isInFirstResume)
            } else {
                pause(TooManyErrorException(e))
            }
        }
    }

    fun retry(isInFirstResume: Boolean) {
        scope.launch {
            val newScopeResult = retryLock.tryLocked {
                val job = async {
                    saveState()
                    cancelDownloadScope()
                    stopAllParts()
                    _status.update { DownloadJobStatus.Retrying(delayForEachRetry) }
                    delay(delayForEachRetry)
                    createAndInitializeDownloadScope()
                }
                retryJob = job
                job.await()
            }
            newScopeResult.getOrNull()?.let {
                resumeWithNewScope(it, isInFirstResume)
            }
        }
    }

    fun shouldRetryIfInitialFailed(): Boolean {
        return true
    }


    private fun onPartStatusChanged(
        partDownloader: HttpPartDownloader,
        partStatus: PartDownloadStatus,
    ) {
        when (partStatus) {
            is PartDownloadStatus.Canceled -> {
                destination.onPartCancelled(partDownloader.part)
            }

            PartDownloadStatus.Completed -> {
                destination.onPartCompleted(partDownloader.part)
                if (getParts().all { it.isCompleted }) {
                    onDownloadFinished()
                } else {
                    scope.launch {
                        beginDownloadParts()
                    }
                }
            }

            PartDownloadStatus.ReceivingData -> {}
            PartDownloadStatus.Connecting -> {}
            PartDownloadStatus.IDLE -> {}
        }
    }


    @Synchronized
    private fun createPartDownloaderList() {
        synchronized(partDownloaderList) {
            //        thisLogger().info("create part downloaders")
            parts.forEach {
                getOrCreatePartDownloader(it)
            }
//            println("created N parts = " + partDownloaderList.values.size)
        }
    }

    private fun clearPartDownloaderList() {
//        thisLogger().info("create part downloaders")
        parts.forEach {
            destroyPartDownloader(it)
        }
    }

    private val jobThrottler = Throttler()

    private val partDownloaderList = ConcurrentHashMap<Long, HttpPartDownloader>()
    private val listenerJobs: MutableMap<Long, Job> = ConcurrentHashMap<Long, Job>()
    private fun getPartDownloaderList(): List<HttpPartDownloader> {
        synchronized(partDownloaderList) {
            return partDownloaderList.map { it.value }
        }
    }

    private fun getOrCreatePartDownloader(part: RangedPart): HttpPartDownloader {
        synchronized(partDownloaderList) {
            return partDownloaderList.getOrPut(part.from) {
                HttpPartDownloader(
                    credentials = downloadItem,
                    part = part,
                    getDestWriter = {
                        destination.getWriterFor(part)
                    },
                    client = client,
                    speedLimiters = listOf(
                        downloadManager.throttler,
                        jobThrottler,
                    ),
                    strictMode = strictDownload,
                    partSplitLock = partSplitLock
                ).also { partDownloader: HttpPartDownloader ->
                    partDownloader.onTooManyErrors = {
                        onPartHaveToManyError(it)
                    }
                    //we should close that scope after we don't need it anymore!
                    listenerJobs[part.from] = partDownloader.statusFlow.onEach { status ->
                        //TODO probably bug here
                        onPartStatusChanged(partDownloader, status)
                    }.launchIn(scope)
                }
            }
        }
    }

    private fun destroyPartDownloader(part: RangedPart) {
        listenerJobs.remove(part.from)?.cancel()
        partDownloaderList.remove(part.from)
    }

    private fun isDownloadItemIsAWebpage(): Boolean {
        return downloadItem.name.endsWith(".html", true)
    }

    private suspend fun fetchDownloadInfoAndValidate(
    ) {
//        println("fetch download ")

//        thisLogger().info("fetchDownloadInfoAndValidate")
        val response = client.test(downloadItem).expectSuccess()

        supportsConcurrent?.let { previouslyConcurrentWasSupported ->
            if (previouslyConcurrentWasSupported && !response.resumeSupport) {
                // server at some point tell us it supports resuming, and we created more than 1 part!
                // and now it says not resuming isn't supported!
                // we must stop here!
                // user must manually restart download or we should retry
                throw ServerResumeSupportChangeException()
            }
        }

        supportsConcurrent = response.resumeSupport
        serverLastModified = runCatching {
            response.lastModified?.let(TimeUtils::convertLastModifiedHeaderToTimestamp)
        }.getOrNull()
        if (response.isWebPage) {
            if (isDownloadItemIsAWebpage()) {
                // don't strict if it's a webpage let it download without checks
                strictDownload = false

                // this makes the file not resume able
                // we don't want to page downloaded with multi connection
                // so the download will be restarted [@see prepareDestination]
                supportsConcurrent = false
                downloadItem.contentLength = IDownloadItem.LENGTH_UNKNOWN
                downloadItem.serverETag = null
            } else {
                // if download was not a webpage and now this is a webpage
                // it means maybe user have to change its download link
                // we should not restart download here!
                throw FileChangedException.GotAWebPage()
            }
        }
        val totalLength = response.totalLength
        val oldServerETag = downloadItem.serverETag
        val newServerETag = response.etag
        if (downloadItem.contentLength == IDownloadItem.LENGTH_UNKNOWN) {
            //new download / or restart
            downloadItem.contentLength = totalLength ?: -1
            downloadItem.serverETag = newServerETag
        } else {
            // check if we file not changed from remote
            if (totalLength != downloadItem.contentLength) {
                throw FileChangedException.LengthChangedException(downloadItem.contentLength, totalLength ?: -1)
            }
            if (oldServerETag != null && newServerETag != null) {
                // we already know that sizes are the same,
                // but we also have etag header
                // so, we have chance to compare file contents of local and server
                if (oldServerETag != newServerETag) {
                    throw FileChangedException.ETagChangedException(oldServerETag, newServerETag)
                }
            }
        }
//            thisLogger().info("fetchDownloadInfoAndValidate :${response.code},${response.headers} ")
        saveState()
    }

    suspend fun cancelDownloadScope() {
        activeDownloadScope?.coroutineContext?.job?.cancelAndJoin()
        activeDownloadScope = null
    }

    suspend fun cancelRetry() {
        retryJob?.cancel()
        retryJob = null
    }

    suspend fun stopAllParts() {
        withContext(Dispatchers.IO) {
            partDownloaderList.values.onEach {
                it.stop()
            }.onEach {
                it.join()
                it.awaitIdle()
            }
        }
    }

    override suspend fun pause(throwable: Throwable) {
        boot()
        failedDownloadTries = 0
        pairedAudioPrefetchJob?.cancel()
        pairedAudioPrefetchJob = null
        YtDlpFallbackBridge.handler?.cancel(ytDlpProcessId)
        YtDlpFallbackBridge.handler?.cancel(ytDlpAudioProcessId)
        cancelRetry()
        cancelDownloadScope()
        stopAllParts()
        onDownloadCanceled(throwable)
    }

    private var pairedAudioPrefetchJob: Job? = null

    @Volatile
    private var prefetchedAudioFile: File? = null

    @Volatile
    private var pairedAudioPrefetchFailed = false

    @Volatile
    private var ytDlpAudioBytes: Long = 0L

    private fun tempFilePlusPartLength(file: File): Long {
        val mainLen = if (file.exists()) file.length() else 0L
        val partFile = File(file.parentFile, "${file.name}.part")
        val partLen = if (partFile.exists()) partFile.length() else 0L
        return (mainLen + partLen).coerceAtLeast(0L)
    }

    private val ytDlpProcessId: String
        get() = "ndm_ytdlp_job_$id"

    private val ytDlpAudioProcessId: String
        get() = "ndm_ytdlp_audio_$id"

    private fun canUseYtDlpFallback(): Boolean {
        return YtDlpFallbackBridge.handler != null &&
            !downloadItem.downloadPage.isNullOrBlank() &&
            !downloadItem.ytDlpFormatId.isNullOrBlank()
    }

    private fun canUseYtDlpAudioFallback(): Boolean {
        return YtDlpFallbackBridge.handler != null &&
            !downloadItem.downloadPage.isNullOrBlank() &&
            !downloadItem.ytDlpAudioFormatId.isNullOrBlank()
    }

    private fun isGoogleVideoUrl(url: String): Boolean {
        val host = runCatching { java.net.URL(url).host.orEmpty().lowercase(Locale.US) }.getOrDefault("")
        return host == "googlevideo.com" || host.endsWith(".googlevideo.com")
    }

    private fun getYtDlpTempFile(): File {
        val out = destination.outputFile
        val parent = out.parentFile ?: File(".")
        val ext = out.extension.ifBlank { "mp4" }
        return parent.resolve(".ndm_ytdlp_${id}.$ext")
    }

    private fun getPairedAudioTempFile(): File {
        val out = destination.outputFile
        val parent = out.parentFile ?: File(".")
        val audioExt = downloadItem.pairedAudioExt
            ?.trim()
            ?.trimStart('.')
            ?.lowercase(Locale.US)
            ?.takeIf { it.isNotBlank() && it.all(Char::isLetterOrDigit) }
            ?: "m4a"
        return parent.resolve(".ndm_paired_audio_${id}.$audioExt")
    }

    private fun getPairedAudioDoneFile(): File {
        val audioFile = getPairedAudioTempFile()
        val parent = audioFile.parentFile ?: File(".")
        return parent.resolve(".ndm_paired_audio_${id}.done")
    }

    private fun isPairedAudioComplete(audioFile: File): Boolean {
        val partFile = File(audioFile.parentFile, "${audioFile.name}.part")
        return audioFile.exists() &&
            audioFile.length() > 0L &&
            !partFile.exists() &&
            getPairedAudioDoneFile().exists()
    }

    private fun markPairedAudioComplete(audioFile: File) {
        val partFile = File(audioFile.parentFile, "${audioFile.name}.part")
        if (audioFile.exists() && audioFile.length() > 0L && !partFile.exists()) {
            runCatching {
                getPairedAudioDoneFile().apply {
                    parentFile?.mkdirs()
                    writeText(audioFile.length().toString())
                }
            }
        }
    }

    private fun cleanupYtDlpInfoJson() {
        val path = downloadItem.ytDlpInfoJsonPath?.takeIf { it.isNotBlank() } ?: return
        downloadItem.ytDlpInfoJsonPath = null
        runCatching {
            val file = File(path)
            if (file.exists() && file.parentFile?.name == "ytdlp_info") {
                file.delete()
            }
        }
    }

    private fun startPairedAudioPrefetchIfNeeded(
        targetScope: CoroutineScope,
        preferYtDlp: Boolean = false,
    ) {
        val audioUrl = downloadItem.pairedAudioLink?.takeIf { it.isNotBlank() } ?: return
        if (pairedAudioPrefetchJob?.isActive == true || pairedAudioPrefetchFailed) return
        val existing = prefetchedAudioFile
        if (existing != null && existing.exists() && existing.length() > 0L) return
        val targetFile = getPairedAudioTempFile()
        pairedAudioPrefetchJob = targetScope.launch(Dispatchers.IO) {
            val ok = if (preferYtDlp && canUseYtDlpAudioFallback()) {
                val handler = YtDlpFallbackBridge.handler
                val pageUrl = downloadItem.downloadPage
                val audioFormatId = downloadItem.ytDlpAudioFormatId
                if (handler != null && !pageUrl.isNullOrBlank() && !audioFormatId.isNullOrBlank()) {
                    runCatching {
                        targetFile.parentFile?.mkdirs()
                        targetFile.delete()
                        handler.downloadToFile(
                            pageUrl = pageUrl,
                            formatId = audioFormatId,
                            outputFile = targetFile,
                            userAgent = downloadItem.userAgent,
                            processId = ytDlpAudioProcessId,
                            headers = downloadItem.pairedAudioHeaders ?: downloadItem.headers,
                            preferCookies = downloadItem.ytDlpUsedCookies,
                            infoJsonPath = downloadItem.ytDlpInfoJsonPath,
                        ) { _ -> }
                        targetFile.exists() && targetFile.length() > 0L
                    }.getOrElse { err ->
                        if (ExceptionUtils.isNormalCancellation(err)) throw err
                        runCatching { targetFile.delete() }
                        false
                    }
                } else {
                    false
                }
            } else {
                downloadAudioDirectHttp(
                    audioUrl = audioUrl,
                    tempAudioFile = targetFile,
                    onPercent = null,
                )
            }
            if (ok) {
                markPairedAudioComplete(targetFile)
                prefetchedAudioFile = targetFile
            } else {
                runCatching { getPairedAudioDoneFile().delete() }
                pairedAudioPrefetchFailed = true
            }
        }
    }

    private suspend fun downloadAudioDirectHttp(
        audioUrl: String,
        tempAudioFile: File,
        onPercent: ((Int) -> Unit)?,
    ): Boolean {
        return runCatching {
            tempAudioFile.parentFile?.mkdirs()
            val audioCredentials = HttpDownloadCredentials(
                link = audioUrl,
                headers = downloadItem.pairedAudioHeaders ?: downloadItem.headers,
                username = downloadItem.username,
                password = downloadItem.password,
                downloadPage = downloadItem.downloadPage,
                userAgent = downloadItem.userAgent,
            )
            client.connect(
                credentials = audioCredentials,
                start = null,
                end = null,
            ).use { connection ->
                if (!connection.responseInfo.isSuccessFul) {
                    return@runCatching false
                }
                val totalLength = connection.contentLength.takeIf { it > 0L }
                    ?: connection.responseInfo.totalLength?.takeIf { it > 0L }
                    ?: -1L
                var downloaded = 0L
                var lastPercent = -1
                val buffer = Buffer()
                tempAudioFile.sink().buffer().use { out ->
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val read = connection.source.read(buffer, 64L * 1024L)
                        if (read == -1L) break
                        out.write(buffer, read)
                        downloaded += read
                        if (onPercent != null && totalLength > 0L) {
                            val percent = ((downloaded * 100L) / totalLength).toInt().coerceIn(0, 99)
                            if (percent != lastPercent) {
                                lastPercent = percent
                                onPercent(percent)
                            }
                        }
                    }
                    out.flush()
                }
                if (totalLength > 0L && downloaded < totalLength) {
                    tempAudioFile.delete()
                    return@runCatching false
                }
                tempAudioFile.exists() && tempAudioFile.length() > 0L
            }
        }.getOrElse { err ->
            if (ExceptionUtils.isNormalCancellation(err)) throw err
            runCatching { tempAudioFile.delete() }
            false
        }
    }

    private fun switchToYtDlpFallback() {
        scope.launch {
            val newScopeResult = retryLock.tryLocked {
                downloadItem.useYtDlpFallback = true
                pairedAudioPrefetchJob?.cancel()
                pairedAudioPrefetchJob = null
                prefetchedAudioFile = null
                pairedAudioPrefetchFailed = false
                ytDlpAudioBytes = 0L
                YtDlpFallbackBridge.handler?.cancel(ytDlpAudioProcessId)
                runCatching {
                    getPairedAudioTempFile().delete()
                    getPairedAudioDoneFile().delete()
                }
                saveState()
                cancelDownloadScope()
                stopAllParts()
                destination.releaseFileHandle()
                createAndInitializeDownloadScope()
            }
            newScopeResult.getOrNull()?.let { newScope ->
                resumeWithNewScope(newScope, isInFirstResume = false)
            }
        }
    }

    override fun onDownloadRemovedCleanup() {
        pairedAudioPrefetchJob?.cancel()
        pairedAudioPrefetchJob = null
        prefetchedAudioFile = null
        pairedAudioPrefetchFailed = false
        ytDlpAudioBytes = 0L
        YtDlpFallbackBridge.handler?.cancel(ytDlpProcessId)
        YtDlpFallbackBridge.handler?.cancel(ytDlpAudioProcessId)
        runCatching {
            val tempFile = getYtDlpTempFile()
            tempFile.delete()
            File(tempFile.parentFile, "${tempFile.name}.part").delete()
        }
        runCatching {
            val audioTemp = getPairedAudioTempFile()
            audioTemp.delete()
            File(audioTemp.parentFile, "${audioTemp.name}.part").delete()
            getPairedAudioDoneFile().delete()
        }
        cleanupYtDlpInfoJson()
    }

    private suspend fun runYtDlpFallback() {
        val handler = YtDlpFallbackBridge.handler ?: return
        val pageUrl = downloadItem.downloadPage?.takeIf { it.isNotBlank() } ?: return
        val formatId = downloadItem.ytDlpFormatId?.takeIf { it.isNotBlank() } ?: return
        onDownloadResuming()
        try {
            destination.releaseFileHandle()
            val outFile = destination.outputFile
            val parent = outFile.parentFile
            if (parent != null && !parent.exists()) {
                parent.mkdirs()
            }
            val tempFile = getYtDlpTempFile()
            val knownTotal = downloadItem.contentLength.takeIf { it > 0L } ?: IDownloadItem.LENGTH_UNKNOWN
            val displayPart = RangedPart(
                from = 0L,
                to = if (knownTotal > 0L) (knownTotal - 1L).coerceAtLeast(0L) else null,
                current = 0L,
            )
            setParts(listOf(displayPart))
            downloadItem.status = DownloadStatus.Downloading
            if (downloadItem.startTime == null) {
                downloadItem.startTime = System.currentTimeMillis()
            }
            saveState()
            onDownloadResumed()
            startAutoSaver()

            // Strictly sequential: Audio FIRST, then Video SECOND — never two parallel yt-dlp processes.
            val audioFormatId = downloadItem.ytDlpAudioFormatId?.takeIf { it.isNotBlank() }
            val hasPairedAudio = !downloadItem.pairedAudioLink.isNullOrBlank() && audioFormatId != null
            if (hasPairedAudio) {
                val tempAudioFile = getPairedAudioTempFile()
                tempAudioFile.parentFile?.mkdirs()
                val alreadyHaveAudio = isPairedAudioComplete(tempAudioFile)
                if (!alreadyHaveAudio) {
                    runCatching { getPairedAudioDoneFile().delete() }
                    _status.value = DownloadJobStatus.PreparingFile(percent = null, label = "Preparing audio...")
                    ytDlpAudioBytes = tempFilePlusPartLength(tempAudioFile)
                    coroutineScope {
                        val audioBytePoller = launch(Dispatchers.IO) {
                            while (true) {
                                delay(500L)
                                val currentAudioBytes = tempFilePlusPartLength(tempAudioFile)
                                if (currentAudioBytes > ytDlpAudioBytes) {
                                    ytDlpAudioBytes = currentAudioBytes
                                }
                            }
                        }
                        try {
                            handler.downloadToFile(
                                pageUrl = pageUrl,
                                formatId = audioFormatId,
                                outputFile = tempAudioFile,
                                userAgent = downloadItem.userAgent,
                                processId = ytDlpAudioProcessId,
                                headers = downloadItem.pairedAudioHeaders ?: downloadItem.headers,
                                preferCookies = downloadItem.ytDlpUsedCookies,
                                infoJsonPath = downloadItem.ytDlpInfoJsonPath,
                            ) { percent ->
                                val liveBytes = tempFilePlusPartLength(tempAudioFile)
                                if (liveBytes > ytDlpAudioBytes) {
                                    ytDlpAudioBytes = liveBytes
                                }
                                if (liveBytes > 0L || percent > 0f) {
                                    _status.value = DownloadJobStatus.PreparingFile(
                                        percent = percent.toInt().coerceIn(0, 99),
                                        label = "Downloading audio...",
                                    )
                                } else {
                                    _status.value = DownloadJobStatus.PreparingFile(
                                        percent = null,
                                        label = "Preparing audio...",
                                    )
                                }
                            }
                        } finally {
                            audioBytePoller.cancel()
                        }
                    }
                    currentCoroutineContext().ensureActive()
                    val audioPartFile = File(tempAudioFile.parentFile, "${tempAudioFile.name}.part")
                    if (!tempAudioFile.exists() || tempAudioFile.length() <= 0L || audioPartFile.exists()) {
                        runCatching { getPairedAudioDoneFile().delete() }
                        throw IllegalStateException("Audio download incomplete (missing, empty, or .part remaining)")
                    }
                    markPairedAudioComplete(tempAudioFile)
                }
                ytDlpAudioBytes = tempAudioFile.length()
                prefetchedAudioFile = tempAudioFile
                _status.value = DownloadJobStatus.Downloading
            }

            // Video SECOND (single active yt-dlp process).
            coroutineScope {
                val videoBytePoller = launch(Dispatchers.IO) {
                    while (true) {
                        delay(500L)
                        val liveVideoBytes = tempFilePlusPartLength(tempFile)
                        if (liveVideoBytes > displayPart.current) {
                            displayPart.current = liveVideoBytes
                        }
                    }
                }
                try {
                    handler.downloadToFile(
                        pageUrl = pageUrl,
                        formatId = formatId,
                        outputFile = tempFile,
                        userAgent = downloadItem.userAgent,
                        processId = ytDlpProcessId,
                        headers = downloadItem.headers,
                        preferCookies = downloadItem.ytDlpUsedCookies,
                        infoJsonPath = downloadItem.ytDlpInfoJsonPath,
                    ) { percent ->
                        val liveVideoBytes = tempFilePlusPartLength(tempFile)
                        val total = downloadItem.contentLength.takeIf { it > 0L } ?: knownTotal
                        val est = if (total > 0L) {
                            ((total * percent.toDouble()) / 100.0).toLong().coerceIn(0L, total)
                        } else {
                            0L
                        }
                        val next = maxOf(liveVideoBytes, est)
                        if (next > displayPart.current) {
                            displayPart.current = next
                        }
                    }
                } finally {
                    videoBytePoller.cancel()
                }
            }

            currentCoroutineContext().ensureActive()
            val finalSize = tempFile.length()
            if (finalSize <= 0L) {
                throw IllegalStateException("yt-dlp finished with an empty file")
            }
            tempFile.tryAtomicMove(outFile)
            runCatching {
                val incomplete = destination.incompleteFile
                if (incomplete.exists() && incomplete.canonicalFile != outFile.canonicalFile) {
                    incomplete.delete()
                }
            }
            runCatching { File(tempFile.parentFile, "${tempFile.name}.part").delete() }

            displayPart.to = (finalSize - 1L).coerceAtLeast(0L)
            displayPart.current = finalSize
            displayPart.statusFlow.update { PartDownloadStatus.Completed }
            downloadItem.contentLength = finalSize
            if (!hasPairedAudio) {
                cleanupYtDlpInfoJson()
            }
            saveState()
            onDownloadFinished()
        } catch (ce: CancellationException) {
            scope.launch { pause(ce) }
        } catch (e: Exception) {
            if (ExceptionUtils.isNormalCancellation(e)) {
                scope.launch { pause(e) }
            } else {
                e.printStackIfNOtUsual()
                scope.launch { pause(e) }
            }
        }
    }

    override suspend fun onDownloadFinishedBeforeComplete() {
        downloadAndMergePairedAudio()
    }

    private suspend fun downloadAndMergePairedAudio() {
        val audioUrl = downloadItem.pairedAudioLink?.takeIf { it.isNotBlank() } ?: run {
            cleanupYtDlpInfoJson()
            return
        }
        val videoFile = destination.outputFile
        if (!videoFile.exists() || videoFile.length() <= 0L) {
            throw IllegalStateException("Video file missing before audio merge")
        }
        val parent = videoFile.parentFile ?: throw IllegalStateException("Invalid output directory for audio merge")

        val audioExt = downloadItem.pairedAudioExt
            ?.trim()
            ?.trimStart('.')
            ?.lowercase(Locale.US)
            ?.takeIf { it.isNotBlank() && it.all(Char::isLetterOrDigit) }
            ?: "m4a"
        val tempAudioFile = getPairedAudioTempFile()
        var tempMergedFile: File? = null

        try {
            var audioDownloaded = false
            // 1. Reuse audio ONLY if proven complete (.done marker exists & no .part file left).
            val activePrefetch = pairedAudioPrefetchJob
            if (activePrefetch?.isActive == true) {
                _status.value = DownloadJobStatus.PreparingFile(null, label = "Preparing audio...")
                activePrefetch.join()
            }
            if (isPairedAudioComplete(tempAudioFile)) {
                audioDownloaded = true
            } else {
                runCatching { getPairedAudioDoneFile().delete() }
            }

            // 2. If not complete yet and prefetch didn't already fail, try direct HTTP.
            if (!audioDownloaded && !pairedAudioPrefetchFailed) {
                _status.value = DownloadJobStatus.PreparingFile(null, label = "Preparing audio...")
                val directOk = downloadAudioDirectHttp(
                    audioUrl = audioUrl,
                    tempAudioFile = tempAudioFile,
                    onPercent = { percent ->
                        ytDlpAudioBytes = tempFilePlusPartLength(tempAudioFile)
                        if (ytDlpAudioBytes > 0L || percent > 0) {
                            _status.value = DownloadJobStatus.PreparingFile(
                                percent = percent,
                                label = "Downloading audio...",
                            )
                        } else {
                            _status.value = DownloadJobStatus.PreparingFile(
                                percent = null,
                                label = "Preparing audio...",
                            )
                        }
                    },
                )
                if (directOk) {
                    markPairedAudioComplete(tempAudioFile)
                    audioDownloaded = isPairedAudioComplete(tempAudioFile)
                }
            }

            // 3. Fallback to sequential yt-dlp audio (supports --continue to resume partial files).
            if (!audioDownloaded && canUseYtDlpAudioFallback()) {
                val handler = YtDlpFallbackBridge.handler
                val pageUrl = downloadItem.downloadPage
                val audioFormatId = downloadItem.ytDlpAudioFormatId
                if (handler != null && !pageUrl.isNullOrBlank() && !audioFormatId.isNullOrBlank()) {
                    _status.value = DownloadJobStatus.PreparingFile(null, label = "Preparing audio...")
                    runCatching { getPairedAudioDoneFile().delete() }
                    coroutineScope {
                        val audioBytePoller = launch(Dispatchers.IO) {
                            while (true) {
                                delay(500L)
                                val currentAudioBytes = tempFilePlusPartLength(tempAudioFile)
                                if (currentAudioBytes > ytDlpAudioBytes) {
                                    ytDlpAudioBytes = currentAudioBytes
                                }
                            }
                        }
                        try {
                            handler.downloadToFile(
                                pageUrl = pageUrl,
                                formatId = audioFormatId,
                                outputFile = tempAudioFile,
                                userAgent = downloadItem.userAgent,
                                processId = ytDlpAudioProcessId,
                                headers = downloadItem.pairedAudioHeaders ?: downloadItem.headers,
                                preferCookies = downloadItem.ytDlpUsedCookies,
                                infoJsonPath = downloadItem.ytDlpInfoJsonPath,
                            ) { percent ->
                                val liveBytes = tempFilePlusPartLength(tempAudioFile)
                                if (liveBytes > ytDlpAudioBytes) {
                                    ytDlpAudioBytes = liveBytes
                                }
                                if (liveBytes > 0L || percent > 0f) {
                                    _status.value = DownloadJobStatus.PreparingFile(
                                        percent = percent.toInt().coerceIn(0, 99),
                                        label = "Downloading audio...",
                                    )
                                } else {
                                    _status.value = DownloadJobStatus.PreparingFile(
                                        percent = null,
                                        label = "Preparing audio...",
                                    )
                                }
                            }
                        } finally {
                            audioBytePoller.cancel()
                        }
                    }
                    val audioPartFile = File(tempAudioFile.parentFile, "${tempAudioFile.name}.part")
                    if (tempAudioFile.exists() && tempAudioFile.length() > 0L && !audioPartFile.exists()) {
                        markPairedAudioComplete(tempAudioFile)
                    }
                    audioDownloaded = isPairedAudioComplete(tempAudioFile)
                }
            }
            if (!audioDownloaded || !isPairedAudioComplete(tempAudioFile)) {
                throw IllegalStateException("Audio download incomplete or failed — refusing to save silent video as Completed")
            }

            _status.value = DownloadJobStatus.PreparingFile(null, label = "Merging video & audio...")
            val originalExt = videoFile.extension.lowercase(Locale.US).ifBlank { "mp4" }
            val candidateExts = when {
                originalExt == "mp4" -> listOf("mp4", "mkv")
                originalExt == "webm" && (audioExt == "webm" || audioExt == "opus" || audioExt == "ogg") ->
                    listOf("webm", "mkv")
                else -> listOf("mkv")
            }

            var chosenExt: String? = null
            for (ext in candidateExts) {
                currentCoroutineContext().ensureActive()
                val attemptFile = parent.resolve(".ndm_merged_${id}_${System.nanoTime()}.$ext")
                tempMergedFile = attemptFile
                val ok = withContext(Dispatchers.IO) {
                    HlsRemuxBridge.mergeVideoAndAudio(
                        videoPath = videoFile.absolutePath,
                        audioPath = tempAudioFile.absolutePath,
                        outputPath = attemptFile.absolutePath,
                        isMp4Output = ext == "mp4",
                        timeoutMinutes = 10L,
                    )
                }
                if (ok && attemptFile.exists() && attemptFile.length() > 0L) {
                    chosenExt = ext
                    break
                }
                attemptFile.delete()
                tempMergedFile = null
            }

            val mergedFile = tempMergedFile
            if (chosenExt == null || mergedFile == null) {
                throw IllegalStateException("Failed to merge video and audio")
            }
            val sameExt = chosenExt.equals(videoFile.extension, ignoreCase = true)
            val finalTarget = if (sameExt) {
                videoFile
            } else {
                val baseName = videoFile.name.substringBeforeLast('.', videoFile.name)
                resolveUniqueFile(parent, baseName, chosenExt)
            }
            mergedFile.tryAtomicMove(finalTarget)
            tempMergedFile = null
            if (finalTarget != videoFile) {
                videoFile.delete()
                downloadItem.name = finalTarget.name
            }
            downloadItem.contentLength = finalTarget.length()
            downloadItem.pairedAudioLink = null
            downloadItem.pairedAudioHeaders = null
            downloadItem.pairedAudioExt = null
        } finally {
            ytDlpAudioBytes = 0L
            prefetchedAudioFile = null
            pairedAudioPrefetchJob = null
            pairedAudioPrefetchFailed = false
            runCatching {
                tempAudioFile.delete()
                File(tempAudioFile.parentFile, "${tempAudioFile.name}.part").delete()
                getPairedAudioDoneFile().delete()
            }
            runCatching { tempMergedFile?.delete() }
            cleanupYtDlpInfoJson()
        }
    }

    private fun resolveUniqueFile(parent: File, baseName: String, ext: String): File {
        var candidate = parent.resolve("$baseName.$ext")
        if (!candidate.exists()) return candidate
        var index = 1
        while (index < 10_000) {
            candidate = parent.resolve("$baseName ($index).$ext")
            if (!candidate.exists()) return candidate
            index++
        }
        return parent.resolve("$baseName-${System.nanoTime()}.$ext")
    }

    override fun onDownloadFinishedBeforeSave() {
        if (downloadItem.contentLength == IDownloadItem.LENGTH_UNKNOWN) {
            //in case of blind part, update download item length
            if (parts.size == 1) {
                downloadItem.contentLength = parts[0].howMuchProceed()
            }
        }
    }

    private var lastSavedDownloadItem: HttpDownloadItem? = null
    private var lastSavedParts: List<RangedPart>? = null

    private suspend fun saveDownloadItem() {
        itemSaveLock.withLock {
            val copy = downloadItem.copy()
            if (lastSavedDownloadItem != downloadItem) {
                listDb.update(downloadItem)
                lastSavedDownloadItem = copy
            }
        }
    }

    private suspend fun saveParts() {
        partLock.withLock {
            val copy = getParts().map { it.copy() }
            if (lastSavedParts != copy) {
                destination.flush()
                partListDb.setParts(id, RangedParts(copy))
                lastSavedParts = copy
            }
        }
    }

    override suspend fun saveState() {
        saveDownloadItem()
        saveParts()
    }

    fun getParts(): List<RangedPart> {
        //Make a copy because of CMException
        return parts.toList()
    }

    override fun reloadSettings() {
        onPreferredConnectionCountChanged()
    }

    override suspend fun extraConfigsReceived(config: DownloadJobExtraConfig) {
        // we don't have extra configs
    }

    companion object {
        private val PERMANENT_HTTP_ERROR_CODES = setOf(401, 403, 404, 410)
    }
}

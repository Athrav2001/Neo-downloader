package com.neo.downloader.downloaditem.http

import arrow.core.Option
import arrow.core.getOrElse
import com.neo.downloader.downloaditem.IDownloadCredentials
import ir.neo.util.HttpUrlUtils
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
@SerialName("http")
data class HttpDownloadCredentials(
    override val link: String,
    override val headers: Map<String, String>? = null,
    override val username: String? = null,
    override val password: String? = null,
    override val downloadPage: String? = null,
    override val userAgent: String? = null,
    override val pairedAudioLink: String? = null,
    override val pairedAudioHeaders: Map<String, String>? = null,
    override val pairedAudioExt: String? = null,
    override val ytDlpFormatId: String? = null,
    override val ytDlpAudioFormatId: String? = null,
    override val ytDlpUsedCookies: Boolean = false,
    override val ytDlpInfoJsonPath: String? = null,
) : IHttpDownloadCredentials {
    override fun validateCredentials() {
        validate(this)
    }

    override fun copy(
        link: Option<String>,
        downloadPage: Option<String?>
    ): IDownloadCredentials {
        return copy(
            link = link.getOrElse { this.link },
            downloadPage = downloadPage.getOrElse { this.downloadPage }
        )
    }

    companion object {
        fun empty() = HttpDownloadCredentials(
            link = ""
        )

        fun from(credentials: IHttpDownloadCredentials): HttpDownloadCredentials {
            credentials.run {
                return when (this) {
                    is HttpDownloadCredentials -> this
                    else -> HttpDownloadCredentials(
                        link = link,
                        headers = headers,
                        username = username,
                        password = password,
                        downloadPage = downloadPage,
                        userAgent = userAgent,
                        pairedAudioLink = pairedAudioLink,
                        pairedAudioHeaders = pairedAudioHeaders,
                        pairedAudioExt = pairedAudioExt,
                        ytDlpFormatId = ytDlpFormatId,
                        ytDlpAudioFormatId = ytDlpAudioFormatId,
                        ytDlpUsedCookies = ytDlpUsedCookies,
                        ytDlpInfoJsonPath = ytDlpInfoJsonPath,
                    )
                }
            }
        }

        fun validate(credentials: IHttpDownloadCredentials) {
            //make sure url is valid
            require(HttpUrlUtils.isValidUrl(credentials.link)) {
                "url is not valid"
            }
        }
    }
}

interface IHttpDownloadCredentials : IHttpBasedDownloadCredentials {
    val pairedAudioLink: String?
        get() = null
    val pairedAudioHeaders: Map<String, String>?
        get() = null
    val pairedAudioExt: String?
        get() = null
    val ytDlpFormatId: String?
        get() = null
    val ytDlpAudioFormatId: String?
        get() = null
    val ytDlpUsedCookies: Boolean
        get() = false
    val ytDlpInfoJsonPath: String?
        get() = null
}

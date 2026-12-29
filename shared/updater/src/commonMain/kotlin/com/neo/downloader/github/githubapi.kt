package com.neo.downloader.github

import ir.neo.util.await
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request

@Serializable
data class Asset(
    @SerialName("name")
    val name: String,
    @SerialName("browser_download_url")
    val downloadLink: String,
)

@Serializable
data class Release(
    @SerialName("tag_name")
    val version: String,
    @SerialName("body")
    val body: String? = null,
    @SerialName("assets")
    val assets: List<Asset>,
)

class GithubApi(
    private val owner: String,
    private val repo: String,
    private val client: OkHttpClient,
) {
    val json = Json {
        ignoreUnknownKeys = true
    }

    suspend fun getLatestReleases(): Release {
        val response = client.newCall(
            Request.Builder()
                .url("https://api.github.com/repos/${owner}/${repo}/releases/latest")
                .build()
        ).await()
        response.use {
            if (!response.isSuccessful) {
                error(response.message)
            }
            val release = json.decodeFromString<Release>(
                response.body.string()
            )
            return release
        }
    }

    suspend fun fetchText(url: String, maxBytes: Int = 4096): String? {
        if (!url.startsWith("https://", ignoreCase = true)) return null
        val response = runCatching {
            client.newCall(
                Request.Builder()
                    .url(url)
                    .build()
            ).await()
        }.getOrNull() ?: return null
        return response.use {
            if (!it.isSuccessful) return@use null
            val bytes = it.body.byteStream().use { stream ->
                val out = java.io.ByteArrayOutputStream()
                val buf = ByteArray(1024)
                var total = 0
                while (true) {
                    val read = stream.read(buf)
                    if (read == -1) break
                    total += read
                    if (total > maxBytes) return@use null
                    out.write(buf, 0, read)
                }
                out.toByteArray()
            } ?: return@use null
            bytes.toString(Charsets.UTF_8)
        }
    }
}

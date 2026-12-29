package com.neo.downloader.shared.util.extractors.linkextractor

import com.neo.downloader.downloaditem.http.HttpDownloadCredentials

object DownloadCredentialsFromCurl : DownloadCredentialExtractor<String> {
    override fun extract(input: String): List<HttpDownloadCredentials> {
        val curlCommands = input.split("\n").filter { it.trim().startsWith("curl") }
        return curlCommands.map { command ->
            val urlRegex = """curl\s+"([^"]+)"""".toRegex()
            val headerRegex = """-H\s+"([^"]+)"""".toRegex()
            val urlMatch = urlRegex.find(command)
            val headerMatches = headerRegex.findAll(command)
            val url = urlMatch?.groupValues?.get(1) ?: ""
            val headers = headerMatches.mapNotNull { match ->
                val header = match.groupValues[1]
                val parts = header.split(":", limit = 2)
                if (parts.size != 2) return@mapNotNull null
                parts[0].trim() to parts[1].trim()
            }.toMap()
            val usernamePasswordRegex = """(?:-u|--user)\s+([^:]+):(.*)""".toRegex()
            val usernamePasswordMatch = usernamePasswordRegex.find(command)
            val username = usernamePasswordMatch?.groupValues?.get(1)?.trim()
            val password = usernamePasswordMatch?.groupValues?.get(2)?.trim()
            HttpDownloadCredentials(
                link = url,
                headers = headers,
                username = username,
                password = password
            )
        }
    }

    private fun shellSingleQuote(value: String): String {
        return "'${value.replace("'", "'\"'\"'")}'"
    }

    fun generateCurlCommands(credentialsList: List<HttpDownloadCredentials>): List<String> {
        return credentialsList.map { credentials ->
            val curlCommand = StringBuilder("curl ${shellSingleQuote(credentials.link)}")
            credentials.headers?.forEach { (headerName, headerValue) ->
                curlCommand.append(" -H ${shellSingleQuote("$headerName: $headerValue")}")
            }
            val username = credentials.username
            if (username != null) {
                val password = credentials.password
                val userSpec = if (password != null) {
                    "$username:$password"
                } else {
                    username
                }
                curlCommand.append(" -u ${shellSingleQuote(userSpec)}")
            }
            curlCommand.toString()
        }
    }
}

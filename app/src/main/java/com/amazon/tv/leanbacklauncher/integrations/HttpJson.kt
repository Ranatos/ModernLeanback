package com.amazon.tv.leanbacklauncher.integrations

import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

internal class HttpStatus(val status: Int) : IOException("HTTP $status")

internal fun httpJson(
    url: String,
    method: String = "GET",
    authorization: String? = null,
    body: JSONObject? = null,
): JSONObject {
    val connection = URL(url).openConnection() as HttpURLConnection
    try {
        connection.connectTimeout = 5_000
        connection.readTimeout = 7_000
        connection.instanceFollowRedirects = false
        connection.requestMethod = method
        connection.setRequestProperty("Accept", "application/json")
        authorization?.let { connection.setRequestProperty("Authorization", it) }
        if (body != null) {
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json")
            connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
        }
        val status = connection.responseCode
        if (status !in 200..299) throw HttpStatus(status)
        if (status == 204) return JSONObject()
        return connection.inputStream.bufferedReader(Charsets.UTF_8).use {
            val text = it.readText()
            if (text.trimStart().startsWith("[")) JSONObject().put("Items", org.json.JSONArray(text)) else JSONObject(text)
        }
    } finally {
        connection.disconnect()
    }
}

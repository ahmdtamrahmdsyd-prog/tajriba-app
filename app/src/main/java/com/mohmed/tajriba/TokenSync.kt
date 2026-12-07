package com.mohmed.tajriba

import android.content.Context
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

/** بيكتب توكن الجهاز على /testapp/tokens/<token> عشان السيرفر يعرف يبعتله. */
object TokenSync {

    private const val BASE = "https://mohmed-e9bc6-default-rtdb.firebaseio.com/testapp/tokens/"
    private val pool = Executors.newSingleThreadExecutor()

    fun save(context: Context, token: String) {
        pool.execute {
            try {
                val connection = URL(BASE + token + ".json").openConnection() as HttpURLConnection
                connection.requestMethod = "PUT"
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json")
                connection.connectTimeout = 15000
                connection.readTimeout = 15000
                OutputStreamWriter(connection.outputStream, Charsets.UTF_8).use {
                    it.write("{\"at\":${System.currentTimeMillis()}}")
                }
                connection.responseCode
                connection.disconnect()
            } catch (ignored: Exception) {
            }
        }
    }
}

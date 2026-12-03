package com.lazasons.desktoptodo.data

import android.content.Context
import java.net.HttpURLConnection
import java.net.URL

/** 界面打开时保持连接。服务器写入后发来新游标，立刻再拉一次。 */
class SyncWatch(context: Context) {
    private val app = context.applicationContext
    @Volatile private var running = false
    @Volatile private var connection: HttpURLConnection? = null
    private var thread: Thread? = null

    fun start() {
        if (running) return
        running = true
        thread = Thread {
            while (running) {
                val config = SyncConfig.load(app)
                if (config == null) {
                    sleep(5_000)
                    continue
                }
                var current: HttpURLConnection? = null
                try {
                    current = (URL("${config.first}/v1/watch").openConnection() as HttpURLConnection).apply {
                        requestMethod = "GET"
                        connectTimeout = 15_000
                        readTimeout = 0
                        setRequestProperty("authorization", "Bearer ${config.second}")
                        setRequestProperty("accept", "application/x-ndjson")
                    }
                    connection = current
                    if (current.responseCode !in 200..299) throw IllegalStateException()
                    current.inputStream.bufferedReader().use { reader ->
                        while (running) {
                            val line = reader.readLine() ?: break
                            if (line.trim().startsWith("{")) SyncScheduler.pullNow(app)
                        }
                    }
                } catch (_: Exception) {
                    /* 断线后重连 */
                } finally {
                    current?.disconnect()
                    if (connection === current) connection = null
                }
                if (running) sleep(2_000)
            }
        }.also { it.start() }
    }

    fun stop() {
        running = false
        connection?.disconnect()
        thread?.interrupt()
        thread = null
    }

    private fun sleep(ms: Long) {
        try {
            Thread.sleep(ms)
        } catch (_: InterruptedException) {
            /* 停止时打断等待 */
        }
    }
}

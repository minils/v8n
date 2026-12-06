// SPDX-FileCopyrightText: 2026 minils
// SPDX-License-Identifier: Apache-2.0

package de.minils.v8y

import java.io.Closeable
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import kotlin.concurrent.thread

/** A minimal HTTP server on localhost for download tests; [handler] answers each request path. */
class TestHttpServer(private val handler: (path: String) -> Response) : Closeable {

    class Response(val status: Int, val body: ByteArray = ByteArray(0), val headers: Map<String, String> = emptyMap())

    private val socket = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))

    fun url(path: String) = "http://127.0.0.1:${socket.localPort}$path"

    init {
        thread(isDaemon = true, name = "test-http") {
            while (!socket.isClosed) {
                val client = try {
                    socket.accept()
                } catch (_: IOException) {
                    break
                }
                client.use { c ->
                    val reader = c.getInputStream().bufferedReader(Charsets.ISO_8859_1)
                    val requestLine = reader.readLine() ?: return@use
                    while (true) {
                        val line = reader.readLine() ?: break
                        if (line.isEmpty()) break
                    }
                    val response = handler(requestLine.split(" ").getOrElse(1) { "/" })
                    val head = buildString {
                        append("HTTP/1.1 ${response.status} Test\r\n")
                        response.headers.forEach { (k, v) -> append("$k: $v\r\n") }
                        append("Content-Length: ${response.body.size}\r\nConnection: close\r\n\r\n")
                    }
                    c.getOutputStream().apply {
                        write(head.toByteArray(Charsets.ISO_8859_1))
                        write(response.body)
                        flush()
                    }
                }
            }
        }
    }

    override fun close() = socket.close()
}

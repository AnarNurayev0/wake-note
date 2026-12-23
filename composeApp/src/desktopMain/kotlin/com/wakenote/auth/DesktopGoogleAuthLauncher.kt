package com.wakenote.auth

import com.sun.net.httpserver.HttpServer
import com.wakenote.domain.platform.GoogleAuthLauncher
import com.wakenote.domain.platform.GoogleAuthPayload
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.providers.Google
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.awt.Desktop
import java.net.InetSocketAddress
import java.net.URI
import java.net.URLDecoder
import java.nio.charset.StandardCharsets

/**
 * Desktop (Linux & Windows) Google OAuth using PKCE + localhost loopback callback.
 * Ensure `http://127.0.0.1:8765/callback` is whitelisted in Supabase Auth Redirect URLs.
 */
class DesktopGoogleAuthLauncher(
    private val supabaseClientProvider: () -> SupabaseClient?
) : GoogleAuthLauncher {

    override suspend fun signIn(): Result<GoogleAuthPayload> = withContext(Dispatchers.IO) {
        runCatching {
            val client = supabaseClientProvider()
                ?: error("Supabase client is not configured.")

            val port = CALLBACK_PORT
            val redirectUrl = "http://127.0.0.1:$port/callback"
            val codeDeferred = CompletableDeferred<String>()

            val server = HttpServer.create(InetSocketAddress("127.0.0.1", port), 0)
            server.createContext("/callback") { exchange ->
                val query = exchange.requestURI.rawQuery.orEmpty()
                val params = parseQuery(query)
                val code = params["code"]
                val error = params["error_description"] ?: params["error"]

                val html = if (code != null) {
                    codeDeferred.complete(code)
                    "<html><body style='font-family:sans-serif;padding:40px'><h2>WakeNote sign-in complete</h2><p>You can close this tab and return to WakeNote.</p></body></html>"
                } else {
                    codeDeferred.completeExceptionally(
                        IllegalStateException(error ?: "No authorization code returned from Google.")
                    )
                    "<html><body style='font-family:sans-serif;padding:40px'><h2>Sign-in failed</h2><p>Please return to WakeNote and try again.</p></body></html>"
                }

                val bytes = html.toByteArray(StandardCharsets.UTF_8)
                exchange.responseHeaders.add("Content-Type", "text/html; charset=utf-8")
                exchange.sendResponseHeaders(if (code != null) 200 else 400, bytes.size.toLong())
                exchange.responseBody.use { it.write(bytes) }
            }
            server.start()

            try {
                val authUrl = client.auth.getOAuthUrl(
                    provider = Google,
                    redirectUrl = redirectUrl
                )
                openBrowser(authUrl)
                val code = withTimeout(TIMEOUT_MS) { codeDeferred.await() }
                GoogleAuthPayload.OAuthCode(code)
            } finally {
                server.stop(0)
            }
        }
    }

    private fun openBrowser(url: String) {
        if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
            Desktop.getDesktop().browse(URI(url))
            return
        }
        val os = System.getProperty("os.name").orEmpty().lowercase()
        val command = when {
            os.contains("linux") -> listOf("xdg-open", url)
            os.contains("win") -> listOf("rundll32", "url.dll,FileProtocolHandler", url)
            else -> error("Unsupported desktop OS for opening browser: $os")
        }
        ProcessBuilder(command).start()
    }

    private fun parseQuery(query: String): Map<String, String> {
        if (query.isBlank()) return emptyMap()
        return query.split("&").mapNotNull { pair ->
            val idx = pair.indexOf('=')
            if (idx <= 0) return@mapNotNull null
            val key = URLDecoder.decode(pair.substring(0, idx), StandardCharsets.UTF_8)
            val value = URLDecoder.decode(pair.substring(idx + 1), StandardCharsets.UTF_8)
            key to value
        }.toMap()
    }

    companion object {
        private const val CALLBACK_PORT = 8765
        private const val TIMEOUT_MS = 180_000L
    }
}

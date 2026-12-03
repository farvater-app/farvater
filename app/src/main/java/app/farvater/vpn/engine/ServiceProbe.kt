package app.farvater.vpn.engine

import app.farvater.vpn.core.model.NodeProfile
import app.farvater.vpn.core.model.ProxyNode
import app.farvater.vpn.core.xray.LocalProxyAuth
import app.farvater.vpn.core.xray.XrayConfigBuilder
import app.farvater.vpn.data.ServiceCheck
import app.farvater.vpn.data.ServiceKind
import app.farvater.vpn.data.ServiceReason
import app.farvater.vpn.data.ServiceTarget
import app.farvater.vpn.data.ServiceVerdict
import app.farvater.vpn.net.await
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.InterruptedIOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.ServerSocket
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLException

object ServiceProbe {
    private val gate = Semaphore(1)
    private val base = OkHttpClient.Builder().connectTimeout(4, TimeUnit.SECONDS)
        .readTimeout(4, TimeUnit.SECONDS).callTimeout(6, TimeUnit.SECONDS)
        .followRedirects(false).followSslRedirects(false).build()
    private val titles = mapOf(ServiceKind.GEMINI to setOf("Gemini", "Google Gemini"), ServiceKind.CHATGPT to setOf("ChatGPT"),
        ServiceKind.CLAUDE to setOf("Claude", "Claude / Login"), ServiceKind.YOUTUBE to setOf("YouTube"),
        ServiceKind.TELEGRAM to setOf("Telegram Web"), ServiceKind.TIKTOK to setOf("TikTok", "TikTok - Make Your Day"))

    suspend fun check(node: ProxyNode, profile: NodeProfile?, targets: List<ServiceTarget>, onResult: suspend (ServiceTarget, ServiceCheck) -> Unit): Unit = gate.withPermit {
        checkWithEngine(node, profile, targets, onResult, ProbeClient::startProbe, ProbeClient::stopProbe)
    }

    internal suspend fun checkWithEngine(node: ProxyNode, profile: NodeProfile?, targets: List<ServiceTarget>,
        onResult: suspend (ServiceTarget, ServiceCheck) -> Unit, start: (String) -> Any?, stop: (Any?) -> Unit) {
        withContext(Dispatchers.IO) {
            val port = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { it.localPort }
            val account = LocalProxyAuth.Account()
            var probe: Any? = null
            try {
                val config = configuration(node, profile, port, account)
                probe = ProbeLaunch.await({ start(config) }, stop, deferOnTimeout = true)
                coroutineContext.ensureActive()
                if (probe == null) {
                    checkTargets(targets, { result(ServiceVerdict.UNKNOWN, ServiceReason.CORE) }, onResult)
                    return@withContext
                }
                LocalProxyAuth.open(port, account) { ProbeClient.alive(probe) }
                val client = base.newBuilder().proxy(Proxy(Proxy.Type.SOCKS, InetSocketAddress("127.0.0.1", port))).build()
                checkTargets(targets, { request(client, it) }, onResult)
            } catch (_: ProbeDeferredException) {
                checkTargets(targets, { result(ServiceVerdict.UNKNOWN, ServiceReason.BUSY) }, onResult)
            } finally {
                LocalProxyAuth.close(port, account)
                stop(probe)
            }
        }
    }

    internal suspend fun checkTargets(targets: List<ServiceTarget>, fetch: suspend (ServiceTarget) -> ServiceCheck,
        onResult: suspend (ServiceTarget, ServiceCheck) -> Unit) {
        for (target in targets) {
            kotlinx.coroutines.currentCoroutineContext().ensureActive()
            onResult(target, fetch(target))
        }
    }

    internal fun configuration(node: ProxyNode, profile: NodeProfile?, port: Int,
        account: LocalProxyAuth.Account = LocalProxyAuth.defaultAccount): String {
        val original = Json.parseToJsonElement(XrayConfigBuilder.build(node, false, encryptedDns = false,
            profile = profile, socksPort = port, account = account)).jsonObject
        val routing = original.getValue("routing").jsonObject
        val rules = routing.getValue("rules").jsonArray.filter {
            it.jsonObject["outboundTag"]?.jsonPrimitive?.content != "direct"
        }
        return JsonObject(original + mapOf(
            "log" to JsonObject(mapOf("loglevel" to JsonPrimitive("none"))),
            "routing" to JsonObject(routing + ("rules" to JsonArray(rules))),
        )).toString()
    }

    internal suspend fun request(client: OkHttpClient, target: ServiceTarget): ServiceCheck = try {
        val bounded = client.newBuilder().connectTimeout(4, TimeUnit.SECONDS)
            .readTimeout(4, TimeUnit.SECONDS).callTimeout(6, TimeUnit.SECONDS)
            .followRedirects(false).followSslRedirects(false).retryOnConnectionFailure(false).build()
        requestPage(bounded, target)
    } catch (e: CancellationException) {
        throw e
    } catch (_: SSLException) {
        result(ServiceVerdict.UNKNOWN, ServiceReason.TLS)
    } catch (_: InterruptedIOException) {
        result(ServiceVerdict.UNKNOWN, ServiceReason.TIMEOUT)
    } catch (_: Exception) {
        result(ServiceVerdict.UNKNOWN, ServiceReason.NETWORK)
    }

    private suspend fun requestPage(client: OkHttpClient, target: ServiceTarget): ServiceCheck {
        var url = target.url.toHttpUrl()
        repeat(4) {
            var next: HttpUrl? = null
            val checked = client.newCall(Request.Builder().url(url).header("Accept-Language", "en")
                .header("User-Agent", "Farvater/${app.farvater.vpn.BuildConfig.VERSION_NAME}").build()).await { response ->
                if (response.header("cf-mitigated").equals("challenge", true)) {
                    result(ServiceVerdict.UNKNOWN, ServiceReason.CHALLENGE)
                } else if (target.kind != ServiceKind.CUSTOM && response.isRedirect) {
                    val location = response.header("Location")?.let(url::resolve)
                    if (target.kind == ServiceKind.CLAUDE && location != null &&
                        location.isHttps && location.host in setOf("claude.com", "www.anthropic.com") &&
                        location.encodedPath == "/app-unavailable-in-region" && location.port == 443 &&
                        location.username.isEmpty() && location.password.isEmpty()) {
                        result(ServiceVerdict.REJECTED, ServiceReason.REGION)
                    } else if (location != null && allowedRedirect(target, location)) {
                        next = location
                        null
                    } else result(ServiceVerdict.UNKNOWN, ServiceReason.UNEXPECTED)
                } else classify(target, response)
            }
            if (checked != null) return checked
            url = next ?: return result(ServiceVerdict.UNKNOWN, ServiceReason.UNEXPECTED)
        }
        return result(ServiceVerdict.UNKNOWN, ServiceReason.UNEXPECTED)
    }

    private fun allowedRedirect(target: ServiceTarget, url: HttpUrl): Boolean {
        val hosts = when (target.kind) {
            ServiceKind.GEMINI -> setOf("gemini.google.com")
            ServiceKind.CHATGPT -> setOf("chatgpt.com", "www.chatgpt.com")
            ServiceKind.CLAUDE -> setOf("claude.ai")
            ServiceKind.YOUTUBE -> setOf("www.youtube.com")
            ServiceKind.TELEGRAM -> setOf("web.telegram.org")
            ServiceKind.TIKTOK -> setOf("www.tiktok.com")
            ServiceKind.CUSTOM -> emptySet()
        }
        return url.isHttps && url.port == 443 && url.username.isEmpty() && url.password.isEmpty() && url.host in hosts
    }

    internal fun classify(target: ServiceTarget, response: Response): ServiceCheck {
        if (response.header("cf-mitigated").equals("challenge", true)) return result(ServiceVerdict.UNKNOWN, ServiceReason.CHALLENGE)
        if (target.kind == ServiceKind.CUSTOM) {
            return result(if (response.code == target.expectedCode) ServiceVerdict.RESPONDED else ServiceVerdict.REJECTED, ServiceReason.STATUS)
        }
        if (response.code == 429 || response.code >= 500) return result(ServiceVerdict.UNKNOWN, ServiceReason.HTTP_ERROR)
        if (response.code in setOf(401, 403, 451)) return result(ServiceVerdict.REJECTED, ServiceReason.HTTP_ERROR)
        if (response.code != 200) return result(ServiceVerdict.UNKNOWN, ServiceReason.UNEXPECTED)
        val type = response.body?.contentType()
        if (type?.type != "text" || type.subtype != "html") return result(ServiceVerdict.UNKNOWN, ServiceReason.UNEXPECTED)
        val source = response.body?.source() ?: return result(ServiceVerdict.UNKNOWN, ServiceReason.UNEXPECTED)
        val heading = ServicePageTitle.read(source).filterNot { it in "\u200e\u200f\u202a\u202b\u202c\u202d\u202e\u2066\u2067\u2068\u2069" }
        return if (titles[target.kind]?.let { it.any { expected -> heading.trim().equals(expected, true) } } == true) {
            result(ServiceVerdict.RESPONDED, ServiceReason.PAGE)
        } else result(ServiceVerdict.UNKNOWN, ServiceReason.UNEXPECTED)
    }

    private fun result(verdict: ServiceVerdict, reason: ServiceReason) = ServiceCheck(verdict, reason, System.currentTimeMillis())
}

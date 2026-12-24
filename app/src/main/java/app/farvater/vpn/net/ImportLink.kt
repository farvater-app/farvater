package app.farvater.vpn.net

import android.net.Uri
import app.farvater.vpn.core.parser.SubscriptionLimitException

object ImportLink {
    private val schemes = setOf("http", "https", "vless", "vmess", "trojan", "ss", "hysteria2", "hy2")
    private val wrapperSchemes = setOf("zefy", "farvater")

    fun isWrapper(uri: Uri): Boolean = uri.scheme in wrapperSchemes

    fun unwrap(uri: Uri): String? = runCatching {
        if (!isWrapper(uri) || !uri.isHierarchical || uri.encodedAuthority != "import" ||
            uri.encodedPath.orEmpty() !in setOf("", "/") || uri.encodedFragment != null ||
            uri.toString().length > SafeHttp.MAX_URL_LENGTH * 12 + 128) return null
        val query = uri.encodedQuery ?: return null
        if (!query.startsWith("url=") || '&' in query) return null
        sanitize(uri.getQueryParameter("url"))
    }.getOrNull()

    fun endpoint(url: String): String? = SafeHttp.parse(url)?.let {
        val host = if (':' in it.host) "[${it.host}]" else it.host
        if (it.port == okhttp3.HttpUrl.defaultPort(it.scheme)) host else "$host:${it.port}"
    }

    fun preview(text: String): String? {
        endpoint(text)?.let { return it }
        val nodes = try {
            app.farvater.vpn.core.parser.SubscriptionParser.parse(text, app.farvater.vpn.core.model.ProxyNode.MANUAL_SOURCE).nodes
        } catch (_: SubscriptionLimitException) {
            return null
        }
        return nodes.map { node ->
            val host = if (':' in node.address && !node.address.startsWith("[")) "[${node.address}]" else node.address
            "${node.protocol.title} · $host:${node.port}"
        }.distinct().joinToString("\n").ifBlank { null }
    }

    fun subscriptionUrl(text: String): String? {
        if (text.length > SafeHttp.MAX_URL_LENGTH || text.any { it.isISOControl() }) return null
        val scheme = text.substringBefore("://", "").lowercase()
        if (scheme != "http" && scheme != "https") return null
        return scheme + "://" + text.substringAfter("://")
    }

    fun sanitize(raw: String?): String? {
        val text = raw?.trim() ?: return null
        if (text.isEmpty() || text.length > SafeHttp.MAX_URL_LENGTH) return null
        if (text.any { it == '\n' || it == '\r' || it.isISOControl() }) return null
        val scheme = text.substringBefore("://", "").lowercase()
        if (scheme !in schemes) return null
        if (scheme.startsWith("http")) return subscriptionUrl(text)?.takeIf { SafeHttp.parse(it) != null }
        return text
    }
}

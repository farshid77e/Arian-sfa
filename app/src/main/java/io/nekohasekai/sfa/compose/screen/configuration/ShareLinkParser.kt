
package io.nekohasekai.sfa.compose.screen.configuration

import android.net.Uri
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.nio.charset.StandardCharsets
import java.util.Locale

/**
 * Converts supported proxy share links into sing-box JSON.
 *
 * Supported:
 * - VLESS
 * - Trojan
 * - VMess
 * - Shadowsocks
 * - Hysteria2
 * - TUIC
 *
 * Existing sing-box JSON is preserved and receives a TUN inbound
 * when one is not already present.
 */
object ShareLinkParser {

    private val supportedSchemes = setOf(
        "vless",
        "trojan",
        "vmess",
        "ss",
        "shadowsocks",
        "hysteria2",
        "hy2",
        "tuic"
    )

    private fun createTunInbound(): JSONObject {
        return JSONObject()
            .put("type", "tun")
            .put("tag", "tun-in")
            .put(
                "address",
                JSONArray()
                    .put("172.19.0.1/30")
                    .put("fdfe:dcba:9876::1/126")
            )
            .put("mtu", 1500)
            .put("auto_route", true)
    }

    private fun ensureTunInbound(configText: String): String {
        val config = JSONObject(configText)
        val inbounds = config.optJSONArray("inbounds") ?: JSONArray()

        val hasTun = (0 until inbounds.length()).any { index ->
            inbounds.optJSONObject(index)
                ?.optString("type") == "tun"
        }

        if (!hasTun) {
            inbounds.put(createTunInbound())
        }

        config.put("inbounds", inbounds)

        val tunUsesAutoRoute = (0 until inbounds.length()).any { index ->
            val inbound = inbounds.optJSONObject(index)

            inbound?.optString("type") == "tun" &&
                inbound.optBoolean("auto_route", false)
        }

        if (tunUsesAutoRoute) {
            val route = config.optJSONObject("route") ?: JSONObject()

            if (!route.has("auto_detect_interface")) {
                route.put("auto_detect_interface", true)
            }

            config.put("route", route)
        }

        return config.toString(2)
    }

    fun convert(input: String): String {
        val text = input.trim()

        require(text.isNotEmpty()) {
            "Configuration is empty."
        }

        if (text.startsWith("{")) {
            return ensureTunInbound(text)
        }

        require(!text.startsWith("[")) {
            "A sing-box configuration must be a JSON object."
        }

        val links = extractLinks(text)

        require(links.isNotEmpty()) {
            "No supported proxy links were found."
        }

        val proxyOutbounds = JSONArray()
        val proxyTags = JSONArray()
        val usedTags = mutableSetOf<String>()

        links.forEachIndexed { index, link ->
            val scheme = link.substringBefore("://")
                .lowercase(Locale.ROOT)

            val outbound = when (scheme) {
                "vless", "trojan" ->
                    parseVlessOrTrojan(link, index, usedTags)

                "vmess" ->
                    parseVmess(link, index, usedTags)

                "ss", "shadowsocks" ->
                    parseShadowsocks(link, index, usedTags)

                "hysteria2", "hy2" ->
                    parseHysteria2(link, index, usedTags)

                "tuic" ->
                    parseTuic(link, index, usedTags)

                else -> error("Unsupported protocol: $scheme")
            }

            proxyOutbounds.put(outbound)
            proxyTags.put(outbound.getString("tag"))
        }

        val firstTag = proxyTags.getString(0)

        val selector = JSONObject()
            .put("type", "selector")
            .put("tag", "proxy")
            .put("outbounds", proxyTags)
            .put("default", firstTag)

        val direct = JSONObject()
            .put("type", "direct")
            .put("tag", "direct")

        val finalOutbounds = JSONArray()
            .put(selector)
            .put(direct)

        for (index in 0 until proxyOutbounds.length()) {
            finalOutbounds.put(proxyOutbounds.getJSONObject(index))
        }

        val route = JSONObject()
            .put("final", "proxy")
            .put("auto_detect_interface", true)

        return JSONObject()
            .put("log", JSONObject().put("level", "info"))
            .put("inbounds", JSONArray().put(createTunInbound()))
            .put("outbounds", finalOutbounds)
            .put("route", route)
            .toString(2)
    }

    private fun extractLinks(text: String): List<String> {
        val pattern = Regex(
            "(?i)(?:vless|trojan|vmess|ss|shadowsocks|hysteria2|hy2|tuic)://[^\\s]+"
        )

        return pattern.findAll(text)
            .map { match ->
                match.value.trim().trimEnd(
                    ',',
                    ';',
                    ')',
                    ']',
                    '"',
                    '\''
                )
            }
            .distinct()
            .toList()
    }

    private fun uniqueTag(
        base: String,
        usedTags: MutableSet<String>
    ): String {
        val cleanBase = base.trim()
            .ifEmpty { "Proxy" }

        var tag = cleanBase
        var suffix = 2

        while (!usedTags.add(tag)) {
            tag = "$cleanBase ($suffix)"
            suffix++
        }

        return tag
    }

    private fun getTag(
        uri: Uri,
        protocol: String,
        index: Int,
        usedTags: MutableSet<String>
    ): String {
        val name = uri.fragment
            ?.let { Uri.decode(it) }
            ?.takeIf { it.isNotBlank() }
            ?: "${protocol.uppercase(Locale.ROOT)} ${index + 1}"

        return uniqueTag(name, usedTags)
    }

    private fun parseVlessOrTrojan(
        link: String,
        index: Int,
        usedTags: MutableSet<String>
    ): JSONObject {
        val uri = Uri.parse(link)
        val scheme = uri.scheme?.lowercase(Locale.ROOT)
            ?: error("Missing protocol.")

        require(scheme == "vless" || scheme == "trojan") {
            "Unsupported protocol."
        }

        val server = uri.host
            ?: error("Missing or invalid server address.")

        val port = uri.port

        require(port in 1..65535) {
            "Invalid server port."
        }

        val authority = uri.encodedAuthority
            ?: error("Missing server information.")

        val userInfo = authority.substringBeforeLast('@', "")

        val credential = Uri.decode(userInfo)

        require(credential.isNotBlank()) {
            "Missing authentication information."
        }

        val node = JSONObject()
            .put("type", scheme)
            .put(
                "tag",
                getTag(uri, scheme, index, usedTags)
            )
            .put("server", server)
            .put("server_port", port)

        if (scheme == "vless") {
            node.put("uuid", credential)

            uri.getQueryParameter("flow")
                ?.takeIf { it.isNotBlank() }
                ?.let { node.put("flow", it) }
        } else {
            node.put("password", credential)
        }

        addTransport(node, uri)
        addTls(node, uri, scheme == "trojan")

        return node
    }

    private fun parseVmess(
        link: String,
        index: Int,
        usedTags: MutableSet<String>
    ): JSONObject {
        val encoded = link.substringAfter("://")
            .substringBefore("#")
            .trim()

        require(encoded.isNotBlank()) {
            "VMess configuration is empty."
        }

        val decoded = decodeBase64(encoded)
        val data = JSONObject(decoded)

        val server = data.optString("add")
            .takeIf { it.isNotBlank() }
            ?: error("VMess server address is missing.")

        val port = data.optString("port")
            .toIntOrNull()
            ?: error("Invalid VMess port.")

        require(port in 1..65535) {
            "Invalid VMess port."
        }

        val uuid = data.optString("id")
            .takeIf { it.isNotBlank() }
            ?: error("VMess UUID is missing.")

        val security = data.optString("scy")
            .takeIf { it.isNotBlank() }
            ?: "auto"

        val node = JSONObject()
            .put("type", "vmess")
            .put(
                "tag",
                uniqueTag(
                    data.optString("ps")
                        .takeIf { it.isNotBlank() }
                        ?: "VMess ${index + 1}",
                    usedTags
                )
            )
            .put("server", server)
            .put("server_port", port)
            .put("uuid", uuid)
            .put("security", security)
            .put(
                "alter_id",
                data.optString("aid").toIntOrNull() ?: 0
            )

        val network = data.optString("net")
            .lowercase(Locale.ROOT)
            .ifBlank { "tcp" }

        when (network) {
            "tcp" -> Unit

            "ws" -> {
                val transport = JSONObject()
                    .put("type", "ws")

                data.optString("path")
                    .takeIf { it.isNotBlank() }
                    ?.let { transport.put("path", it) }

                data.optString("host")
                    .takeIf { it.isNotBlank() }
                    ?.let {
                        transport.put(
                            "headers",
                            JSONObject().put("Host", it)
                        )
                    }

                node.put("transport", transport)
            }

            "grpc" -> {
                val transport = JSONObject()
                    .put("type", "grpc")

                data.optString("path")
                    .takeIf { it.isNotBlank() }
                    ?.let {
                        transport.put("service_name", it)
                    }

                node.put("transport", transport)
            }

            "http", "h2" -> {
                val transport = JSONObject()
                    .put("type", "http")

                data.optString("host")
                    .takeIf { it.isNotBlank() }
                    ?.let {
                        transport.put("host", JSONArray().put(it))
                    }

                data.optString("path")
                    .takeIf { it.isNotBlank() }
                    ?.let { transport.put("path", it) }

                node.put("transport", transport)
            }

            "httpupgrade" -> {
                val transport = JSONObject()
                    .put("type", "httpupgrade")

                data.optString("host")
                    .takeIf { it.isNotBlank() }
                    ?.let { transport.put("host", it) }

                data.optString("path")
                    .takeIf { it.isNotBlank() }
                    ?.let { transport.put("path", it) }

                node.put("transport", transport)
            }

            else -> error("Unsupported VMess transport: $network")
        }

        val tlsMode = data.optString("tls")
            .lowercase(Locale.ROOT)

        if (tlsMode == "tls") {
            val tls = JSONObject()
                .put("enabled", true)

            data.optString("sni")
                .takeIf { it.isNotBlank() }
                ?.let { tls.put("server_name", it) }

            data.optString("alpn")
                .takeIf { it.isNotBlank() }
                ?.let { addAlpn(tls, it) }

            val allowInsecure =
                data.optBoolean("allowInsecure", false) ||
                    data.optString("allowInsecure")
                        .equals("true", true) ||
                    data.optString("allowInsecure") == "1"

            if (allowInsecure) {
                tls.put("insecure", true)
            }

            data.optString("fp")
                .takeIf { it.isNotBlank() }
                ?.let { fingerprint ->
                    tls.put(
                        "utls",
                        JSONObject()
                            .put("enabled", true)
                            .put("fingerprint", fingerprint)
                    )
                }

            node.put("tls", tls)
        }

        return node
    }

    private fun parseShadowsocks(
        link: String,
        index: Int,
        usedTags: MutableSet<String>
    ): JSONObject {
        val uri = Uri.parse(link)

        val authority = uri.encodedAuthority
            ?: error("Shadowsocks server information is missing.")

        val server = uri.host
        val port = uri.port

        var method: String
        var password: String

        if (server != null && port in 1..65535) {
            val userInfo = authority.substringBeforeLast('@', "")

            require(userInfo.isNotBlank()) {
                "Shadowsocks credentials are missing."
            }

            val decoded = decodeBase64IfNeeded(
                Uri.decode(userInfo)
            )

            val separator = decoded.indexOf(':')

            require(separator > 0) {
                "Invalid Shadowsocks credentials."
            }

            method = decoded.substring(0, separator)
            password = decoded.substring(separator + 1)
        } else {
            val encoded = authority.substringBefore("#")
                .substringBefore("?")

            val decoded = decodeBase64(encoded)

            val separator = decoded.lastIndexOf('@')

            require(separator > 0) {
                "Invalid Shadowsocks link."
            }

            val credentials = decoded.substring(0, separator)
            val address = decoded.substring(separator + 1)

            val credentialSeparator = credentials.indexOf(':')

            require(credentialSeparator > 0) {
                "Invalid Shadowsocks credentials."
            }

            method = credentials.substring(0, credentialSeparator)
            password = credentials.substring(credentialSeparator + 1)

            val addressUri = Uri.parse("ss://$address")

            val parsedServer = addressUri.host
                ?: error("Shadowsocks server address is missing.")

            val parsedPort = addressUri.port

            require(parsedPort in 1..65535) {
                "Invalid Shadowsocks port."
            }

            return createShadowsocksNode(
                parsedServer,
                parsedPort,
                method,
                password,
                uri,
                index,
                usedTags
            )
        }

        return createShadowsocksNode(
            server,
            port,
            method,
            password,
            uri,
            index,
            usedTags
        )
    }

    private fun createShadowsocksNode(
        server: String,
        port: Int,
        method: String,
        password: String,
        uri: Uri,
        index: Int,
        usedTags: MutableSet<String>
    ): JSONObject {
        require(method.isNotBlank()) {
            "Shadowsocks encryption method is missing."
        }

        require(password.isNotBlank()) {
            "Shadowsocks password is missing."
        }

        val node = JSONObject()
            .put("type", "shadowsocks")
            .put(
                "tag",
                getTag(uri, "Shadowsocks", index, usedTags)
            )
            .put("server", server)
            .put("server_port", port)
            .put("method", method)
            .put("password", password)

        val plugin = uri.getQueryParameter("plugin")

        if (!plugin.isNullOrBlank()) {
            val pluginName = plugin.substringBefore(';')
            val pluginOptions = plugin.substringAfter(';', "")

            node.put("plugin", pluginName)

            if (pluginOptions.isNotBlank()) {
                node.put("plugin_opts", pluginOptions)
            }
        }

        return node
    }

    private fun parseHysteria2(
        link: String,
        index: Int,
        usedTags: MutableSet<String>
    ): JSONObject {
        val uri = Uri.parse(link)

        val server = uri.host
            ?: error("Hysteria2 server address is missing.")

        val port = uri.port

        require(port in 1..65535) {
            "Invalid Hysteria2 port."
        }

        val password = uri.userInfo
            ?.let { Uri.decode(it) }
            ?.takeIf { it.isNotBlank() }
            ?: error("Hysteria2 password is missing.")

        val node = JSONObject()
            .put("type", "hysteria2")
            .put(
                "tag",
                getTag(uri, "Hysteria2", index, usedTags)
            )
            .put("server", server)
            .put("server_port", port)
            .put("password", password)

        val upMbps = uri.getQueryParameter("upmbps")
            ?.toIntOrNull()

        val downMbps = uri.getQueryParameter("downmbps")
            ?.toIntOrNull()

        if (upMbps != null && upMbps > 0) {
            node.put("up_mbps", upMbps)
        }

        if (downMbps != null && downMbps > 0) {
            node.put("down_mbps", downMbps)
        }

        val obfsType = uri.getQueryParameter("obfs")
        val obfsPassword = uri.getQueryParameter("obfs-password")

        if (!obfsType.isNullOrBlank()) {
            require(!obfsPassword.isNullOrBlank()) {
                "Hysteria2 obfuscation password is missing."
            }

            node.put(
                "obfs",
                JSONObject()
                    .put("type", obfsType)
                    .put("password", obfsPassword)
            )
        }

        addTls(node, uri, true)

        return node
    }

    private fun parseTuic(
        link: String,
        index: Int,
        usedTags: MutableSet<String>
    ): JSONObject {
        val uri = Uri.parse(link)

        val server = uri.host
            ?: error("TUIC server address is missing.")

        val port = uri.port

        require(port in 1..65535) {
            "Invalid TUIC port."
        }

        val userInfo = uri.userInfo
            ?: error("TUIC credentials are missing.")

        val credentials = Uri.decode(userInfo)
        val separator = credentials.indexOf(':')

        require(separator > 0) {
            "Invalid TUIC credentials."
        }

        val uuid = credentials.substring(0, separator)
        val password = credentials.substring(separator + 1)

        require(uuid.isNotBlank()) {
            "TUIC UUID is missing."
        }

        val node = JSONObject()
            .put("type", "tuic")
            .put(
                "tag",
                getTag(uri, "TUIC", index, usedTags)
            )
            .put("server", server)
            .put("server_port", port)
            .put("uuid", uuid)
            .put("password", password)

        uri.getQueryParameter("congestion_control")
            ?.takeIf { it.isNotBlank() }
            ?.let { node.put("congestion_control", it) }

        uri.getQueryParameter("udp_relay_mode")
            ?.takeIf { it.isNotBlank() }
            ?.let { node.put("udp_relay_mode", it) }

        uri.getQueryParameter("heartbeat")
            ?.takeIf { it.isNotBlank() }
            ?.let { node.put("heartbeat", it) }

        val zeroRtt = uri.getQueryParameter("zero_rtt_handshake")
            ?.let { it == "1" || it.equals("true", true) }
            ?: false

        node.put("zero_rtt_handshake", zeroRtt)

        addTls(node, uri, true)

        return node
    }

    private fun addTransport(
        node: JSONObject,
        uri: Uri
    ) {
        val type = uri.getQueryParameter("type")
            ?.lowercase(Locale.ROOT)
            ?: "tcp"

        when (type) {
            "tcp" -> Unit

            "ws" -> {
                val transport = JSONObject()
                    .put("type", "ws")

                uri.getQueryParameter("path")
                    ?.takeIf { it.isNotBlank() }
                    ?.let { transport.put("path", it) }

                uri.getQueryParameter("host")
                    ?.takeIf { it.isNotBlank() }
                    ?.let {
                        transport.put(
                            "headers",
                            JSONObject().put("Host", it)
                        )
                    }

                uri.getQueryParameter("ed")
                    ?.toIntOrNull()
                    ?.takeIf { it > 0 }
                    ?.let {
                        transport.put("max_early_data", it)
                    }

                uri.getQueryParameter("eh")
                    ?.takeIf { it.isNotBlank() }
                    ?.let {
                        transport.put(
                            "early_data_header_name",
                            it
                        )
                    }

                node.put("transport", transport)
            }

            "grpc" -> {
                val transport = JSONObject()
                    .put("type", "grpc")

                uri.getQueryParameter("serviceName")
                    ?.takeIf { it.isNotBlank() }
                    ?.let {
                        transport.put("service_name", it)
                    }

                node.put("transport", transport)
            }

            "httpupgrade" -> {
                val transport = JSONObject()
                    .put("type", "httpupgrade")

                uri.getQueryParameter("host")
                    ?.takeIf { it.isNotBlank() }
                    ?.let { transport.put("host", it) }

                uri.getQueryParameter("path")
                    ?.takeIf { it.isNotBlank() }
                    ?.let { transport.put("path", it) }

                node.put("transport", transport)
            }

            "http", "h2" -> {
                val transport = JSONObject()
                    .put("type", "http")

                uri.getQueryParameter("host")
                    ?.takeIf { it.isNotBlank() }
                    ?.let {
                        transport.put(
                            "host",
                            JSONArray().put(it)
                        )
                    }

                uri.getQueryParameter("path")
                    ?.takeIf { it.isNotBlank() }
                    ?.let { transport.put("path", it) }

                node.put("transport", transport)
            }

            else -> error("Unsupported transport: $type")
        }
    }

    private fun addTls(
        node: JSONObject,
        uri: Uri,
        defaultEnabled: Boolean
    ) {
        val security = uri.getQueryParameter("security")
            ?.lowercase(Locale.ROOT)

        val tlsEnabled = when (security) {
            "tls", "reality" -> true
            "none" -> false
            "" -> defaultEnabled
            null -> defaultEnabled
            else -> error("Unsupported security mode: $security")
        }

        if (!tlsEnabled) {
            return
        }

        val tls = JSONObject()
            .put("enabled", true)

        uri.getQueryParameter("sni")
            ?.takeIf { it.isNotBlank() }
            ?.let { tls.put("server_name", it) }

        uri.getQueryParameter("alpn")
            ?.takeIf { it.isNotBlank() }
            ?.let { addAlpn(tls, it) }

        val insecureValue =
            uri.getQueryParameter("allowInsecure")
                ?: uri.getQueryParameter("allow_insecure")
                ?: uri.getQueryParameter("insecure")

        val insecure = insecureValue?.let {
            it == "1" || it.equals("true", true)
        } ?: false

        if (insecure) {
            tls.put("insecure", true)
        }

        uri.getQueryParameter("fp")
            ?.takeIf { it.isNotBlank() }
            ?.let { fingerprint ->
                tls.put(
                    "utls",
                    JSONObject()
                        .put("enabled", true)
                        .put("fingerprint", fingerprint)
                )
            }

        if (security == "reality") {
            val publicKey = uri.getQueryParameter("pbk")
                ?: error("REALITY public key (pbk) is missing.")

            val reality = JSONObject()
                .put("enabled", true)
                .put("public_key", publicKey)

            uri.getQueryParameter("sid")
                ?.takeIf { it.isNotBlank() }
                ?.let { reality.put("short_id", it) }

            tls.put("reality", reality)

            if (!tls.has("utls")) {
                tls.put(
                    "utls",
                    JSONObject()
                        .put("enabled", true)
                        .put("fingerprint", "chrome")
                )
            }
        }

        node.put("tls", tls)
    }

    private fun addAlpn(
        tls: JSONObject,
        value: String
    ) {
        val alpn = JSONArray()

        value.split(",")
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .forEach { alpn.put(it) }

        if (alpn.length() > 0) {
            tls.put("alpn", alpn)
        }
    }

    private fun decodeBase64(value: String): String {
        val cleaned = value
            .replace('-', '+')
            .replace('_', '/')
            .replace("\\s".toRegex(), "")

        val padded = cleaned + "=".repeat(
            (4 - cleaned.length % 4) % 4
        )

        val decoded = try {
            Base64.decode(padded, Base64.DEFAULT)
        } catch (_: IllegalArgumentException) {
            throw IllegalArgumentException(
                "Invalid Base64 data."
            )
        }

        return String(decoded, StandardCharsets.UTF_8)
    }

    private fun decodeBase64IfNeeded(value: String): String {
        if (value.contains(':')) {
            return value
        }

        return try {
            decodeBase64(value)
        } catch (_: Exception) {
            value
        }
    }
}


package io.nekohasekai.sfa.compose.screen.configuration

import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject

/**
 * Converts VLESS and Trojan share links into sing-box configurations.
 * Supports TCP, WebSocket, gRPC, HTTPUpgrade and TLS/REALITY.
 * Ensures imported configurations contain a TUN inbound.
 */
object ShareLinkParser {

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
            .put("strict_route", true)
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
        return config.toString(2)
    }

    fun convert(input: String): String {
        val text = input.trim()

        // Import sing-box JSON and ensure that TUN exists.
        if (text.startsWith("{")) {
            return ensureTunInbound(text)
        }

        require(!text.startsWith("[")) {
            "A sing-box configuration must be a JSON object."
        }

        val links = Regex(
            "(?i)(?:vless|trojan)://[^\\s]+"
        ).findAll(text)
            .map {
                it.value.trim().trimEnd(',', ';', ')', ']', '"', '\'')
            }
            .distinct()
            .toList()

        require(links.isNotEmpty()) {
            "No supported VLESS or Trojan links were found."
        }

        val outbounds = JSONArray()
        val tags = JSONArray()
        val usedTags = mutableSetOf<String>()

        links.forEachIndexed { index, link ->
            val uri = Uri.parse(link)
            val scheme = uri.scheme?.lowercase()

            require(scheme == "vless" || scheme == "trojan") {
                "Unsupported protocol."
            }

            val authority = uri.encodedAuthority
                ?: error("Missing server address.")

            val userInfo = authority.substringBeforeLast('@', "")

            val server = uri.host
                ?: error("Invalid server address.")

            val port = uri.port

            require(port in 1..65535) {
                "Invalid server port."
            }

            val credential = Uri.decode(userInfo)

            require(credential.isNotBlank()) {
                "Missing authentication information."
            }

            val tagBase = uri.fragment
                ?.let { Uri.decode(it) }
                ?.takeIf { it.isNotBlank() }
                ?: "${scheme.uppercase()} ${index + 1}"

            var tag = tagBase
            var suffix = 2

            while (!usedTags.add(tag)) {
                tag = "$tagBase ($suffix)"
                suffix++
            }

            val type = uri.getQueryParameter("type")
                ?.lowercase()
                ?: "tcp"

            val security = uri.getQueryParameter("security")
                ?.lowercase()
                ?: if (scheme == "trojan") "tls" else "none"

            val node = JSONObject()
                .put("type", scheme)
                .put("tag", tag)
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
                        ?.let {
                            transport.put("host", it)
                        }

                    uri.getQueryParameter("path")
                        ?.takeIf { it.isNotBlank() }
                        ?.let {
                            transport.put("path", it)
                        }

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
                        ?.let {
                            transport.put("path", it)
                        }

                    node.put("transport", transport)
                }

                else -> error("Unsupported transport: $type")
            }

            if (security == "tls" || security == "reality") {
                val tls = JSONObject()
                    .put("enabled", true)

                uri.getQueryParameter("sni")
                    ?.takeIf { it.isNotBlank() }
                    ?.let {
                        tls.put("server_name", it)
                    }

                uri.getQueryParameter("alpn")
                    ?.takeIf { it.isNotBlank() }
                    ?.let { value ->
                        val alpn = JSONArray()

                        value.split(",")
                            .map { it.trim() }
                            .filter { it.isNotEmpty() }
                            .forEach { alpn.put(it) }

                        if (alpn.length() > 0) {
                            tls.put("alpn", alpn)
                        }
                    }

                val insecure = uri.getQueryParameter("allowInsecure")
                    ?.let {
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
                        ?.let {
                            reality.put("short_id", it)
                        }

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
            } else {
                require(security == "none") {
                    "Unsupported security mode: $security"
                }
            }

            outbounds.put(node)
            tags.put(tag)
        }

        val firstTag = tags.getString(0)

        val selector = JSONObject()
            .put("type", "selector")
            .put("tag", "proxy")
            .put("outbounds", tags)
            .put("default", firstTag)

        val direct = JSONObject()
            .put("type", "direct")
            .put("tag", "direct")

        val finalOutbounds = JSONArray()
            .put(selector)
            .put(direct)

        for (i in 0 until outbounds.length()) {
            finalOutbounds.put(outbounds.getJSONObject(i))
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
}

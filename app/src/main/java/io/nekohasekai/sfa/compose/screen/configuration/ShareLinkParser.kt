
private fun ensureTunInbound(configText: String): String {
    val config = JSONObject(configText)
    val inbounds = config.optJSONArray("inbounds") ?: JSONArray()

    var hasTun = false
    var tunUsesAutoRoute = false

    for (index in 0 until inbounds.length()) {
        val inbound = inbounds.optJSONObject(index) ?: continue

        if (inbound.optString("type") != "tun") {
            continue
        }

        hasTun = true

        // Enable automatic routing only when the option
        // has not been explicitly configured.
        if (!inbound.has("auto_route")) {
            inbound.put("auto_route", true)
        }

        if (inbound.optBoolean("auto_route", false)) {
            tunUsesAutoRoute = true
        }
    }

    if (!hasTun) {
        inbounds.put(createTunInbound())
        tunUsesAutoRoute = true
    }

    config.put("inbounds", inbounds)

    if (tunUsesAutoRoute) {
        val route = config.optJSONObject("route") ?: JSONObject()

        if (!route.has("auto_detect_interface")) {
            route.put("auto_detect_interface", true)
        }

        config.put("route", route)
    }

    return config.toString(2)
}

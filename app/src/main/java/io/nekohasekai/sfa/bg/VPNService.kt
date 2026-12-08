
package io.nekohasekai.sfa.bg

import android.content.Intent
import android.content.pm.PackageManager.NameNotFoundException
import android.net.ProxyInfo
import android.net.VpnService
import android.os.Build
import android.os.IBinder
import android.util.Log
import io.nekohasekai.libbox.Libbox
import io.nekohasekai.libbox.Notification
import io.nekohasekai.libbox.TunOptions
import io.nekohasekai.sfa.database.Settings
import io.nekohasekai.sfa.ktx.toIpPrefix
import io.nekohasekai.sfa.ktx.toList

class VPNService :
    VpnService(),
    PlatformInterfaceWrapper {

    companion object {
        private const val TAG = "VPNService"
    }

    private val service = BoxService(this, this)

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int
    ) = service.onStartCommand()

    override fun onBind(intent: Intent): IBinder {
        val binder = super.onBind(intent)

        if (binder != null) {
            return binder
        }

        return service.onBind()
    }

    override fun onDestroy() {
        service.onDestroy()
    }

    override fun onRevoke() {
        super.onRevoke()

        kotlinx.coroutines.runBlocking {
            kotlinx.coroutines.withContext(
                kotlinx.coroutines.Dispatchers.Main
            ) {
                service.onRevoke()
            }
        }
    }

    override fun autoDetectInterfaceControl(fd: Int) {
        protect(fd)
    }

    var systemProxyAvailable = false
    var systemProxyEnabled = false

    override fun openTun(options: TunOptions): Int {
        if (prepare(this) != null) {
            error("android: missing vpn permission")
        }

        val builder = Builder()
            .setSession("Arian VPN")
            .setMtu(options.mtu)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            builder.setMetered(false)
        }

        if (Settings.allowBypass) {
            builder.allowBypass()
        }

        val inet4Address = options.inet4Address
        val hasInet4Address = inet4Address.hasNext()

        while (inet4Address.hasNext()) {
            val address = inet4Address.next()
            builder.addAddress(
                address.address(),
                address.prefix()
            )
        }

        val inet6Address = options.inet6Address
        val hasInet6Address = inet6Address.hasNext()

        while (inet6Address.hasNext()) {
            val address = inet6Address.next()
            builder.addAddress(
                address.address(),
                address.prefix()
            )
        }

        if (options.autoRoute) {

            if (options.dnsMode.value != Libbox.DNSModeDisabled) {
                val dnsServerAddress = options.dnsServerAddress

                while (dnsServerAddress.hasNext()) {
                    builder.addDnsServer(
                        dnsServerAddress.next()
                    )
                }
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {

                val inet4RouteAddress = options.inet4RouteAddress

                if (inet4RouteAddress.hasNext()) {
                    while (inet4RouteAddress.hasNext()) {
                        builder.addRoute(
                            inet4RouteAddress.next().toIpPrefix()
                        )
                    }
                } else if (hasInet4Address) {
                    builder.addRoute("0.0.0.0", 0)
                }

                val inet6RouteAddress = options.inet6RouteAddress

                if (inet6RouteAddress.hasNext()) {
                    while (inet6RouteAddress.hasNext()) {
                        builder.addRoute(
                            inet6RouteAddress.next().toIpPrefix()
                        )
                    }
                } else if (hasInet6Address) {
                    builder.addRoute("::", 0)
                }

                val inet4RouteExcludeAddress =
                    options.inet4RouteExcludeAddress

                while (inet4RouteExcludeAddress.hasNext()) {
                    builder.excludeRoute(
                        inet4RouteExcludeAddress.next().toIpPrefix()
                    )
                }

                val inet6RouteExcludeAddress =
                    options.inet6RouteExcludeAddress

                while (inet6RouteExcludeAddress.hasNext()) {
                    builder.excludeRoute(
                        inet6RouteExcludeAddress.next().toIpPrefix()
                    )
                }

            } else {

                val inet4RouteAddress = options.inet4RouteRange

                while (inet4RouteAddress.hasNext()) {
                    val address = inet4RouteAddress.next()

                    builder.addRoute(
                        address.address(),
                        address.prefix()
                    )
                }

                val inet6RouteAddress = options.inet6RouteRange

                while (inet6RouteAddress.hasNext()) {
                    val address = inet6RouteAddress.next()

                    builder.addRoute(
                        address.address(),
                        address.prefix()
                    )
                }
            }

            val includePackage = options.includePackage

            while (includePackage.hasNext()) {
                try {
                    val nextPackage = includePackage.next()

                    builder.addAllowedApplication(nextPackage)

                    Log.d(
                        TAG,
                        "addAllowedApplication: $nextPackage"
                    )

                } catch (e: NameNotFoundException) {
                    Log.e(
                        TAG,
                        "addAllowedApplication failed",
                        e
                    )
                }
            }

            val excludePackage = options.excludePackage

            while (excludePackage.hasNext()) {
                try {
                    val nextPackage = excludePackage.next()

                    builder.addDisallowedApplication(nextPackage)

                    Log.d(
                        TAG,
                        "addDisallowedApplication: $nextPackage"
                    )

                } catch (e: NameNotFoundException) {
                    Log.e(
                        TAG,
                        "addDisallowedApplication failed",
                        e
                    )
                }
            }
        }

        if (
            options.isHTTPProxyEnabled &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
        ) {

            systemProxyAvailable = true
            systemProxyEnabled = Settings.systemProxyEnabled

            if (systemProxyEnabled) {
                builder.setHttpProxy(
                    ProxyInfo.buildDirectProxy(
                        options.httpProxyServer,
                        options.httpProxyServerPort,
                        options.httpProxyBypassDomain.toList()
                    )
                )
            }

        } else {
            systemProxyAvailable = false
            systemProxyEnabled = false
        }

        val pfd = try {
            builder.establish()
                ?: error(
                    "android: the application is not prepared or is revoked"
                )
        } catch (e: Exception) {
            Log.e(
                TAG,
                "Failed to establish Android VPN TUN",
                e
            )
            throw e
        }

        service.fileDescriptor = pfd

        Log.i(
            TAG,
            "Android VPN TUN established successfully: " +
                "fd=${pfd.fd}, mtu=${options.mtu}, " +
                "autoRoute=${options.autoRoute}"
        )

        return pfd.fd
    }

    override fun sendNotification(
        notification: Notification
    ) = service.sendNotification(notification)

    override fun cancelNotification(
        identifier: String,
        typeID: Int
    ) = service.cancelNotification(identifier, typeID)
}

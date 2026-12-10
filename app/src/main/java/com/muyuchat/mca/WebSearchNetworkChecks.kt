package com.muyuchat.mca

import android.app.Application
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.provider.Settings
import android.content.Context

/**
 * The Android environment checks behind the "network preflight" the settings screen offers.
 *
 * One function, one Android dependency: it reads the system's own view of the network
 * (`ConnectivityManager` and the private-DNS settings) and turns it into user-facing lines. It holds
 * no owner state and writes nothing, so it moved out as a plain function taking the `Application` the
 * ViewModel already held -- **no port was required**, and no new guard was invented: the original
 * returned the "network service unavailable" line only when `ConnectivityManager` was null, and it
 * still does.
 *
 * The preflight report uses the "Needs review" prefix to identify warnings. "Passed" and "Info"
 * describe successful checks and observations.
 *
 * Order is preserved as well: the checks are appended in the same sequence, and the early returns for
 * "no connectivity service", "no active network" and "capabilities unavailable" short-circuit with
 * exactly the lines they did before.
 */
internal fun androidWebSearchNetworkChecks(app: Application): List<String> {
    val checks = mutableListOf<String>()
    val connectivity = app.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
    if (connectivity == null) {
        return listOf("Needs review: Android's network status service is unavailable.")
    }
    when (connectivity.restrictBackgroundStatus) {
        ConnectivityManager.RESTRICT_BACKGROUND_STATUS_ENABLED -> {
            checks += "Needs review: Data Saver is blocking background network access. Allow MCA to use the network and retry."
        }
        ConnectivityManager.RESTRICT_BACKGROUND_STATUS_WHITELISTED -> {
            checks += "Passed: Data Saver allows MCA to use the network."
        }
    }
    val activeNetwork = connectivity.activeNetwork
    if (activeNetwork == null) {
        checks += "Needs review: No active network. Connect to Wi-Fi or mobile data."
        checks += "Needs review: If your browser can connect, check whether Android or a security app blocks MCA from Wi-Fi or mobile data. Check your VPN, Private DNS, proxy, and battery settings as well."
        return checks
    }
    val capabilities = connectivity.getNetworkCapabilities(activeNetwork)
    if (capabilities == null) {
        checks += "Needs review: Could not read the active network's capabilities. Check network permissions or reconnect."
        return checks
    }
    val transports = buildList {
        if (capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) add("Wi-Fi")
        if (capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) add("Mobile data")
        if (capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) add("Ethernet")
        if (capabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) add("VPN")
    }.ifEmpty { listOf("Unknown network") }
    checks += "Passed: Active network: ${transports.joinToString(" / ")}."
    if (capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) {
        checks += "Passed: Android reports that the active network has internet access."
    } else {
        checks += "Needs review: Android reports that the active network has no internet access. Search requests may fail."
    }
    if (capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)) {
        checks += "Passed: Android verified internet access on the active network."
    } else {
        checks += "Needs review: Android has not verified internet access. Check Wi-Fi sign-in, DNS, network restrictions, or your proxy and VPN settings."
    }
    if (!capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN) ||
        capabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
    ) {
        checks += "Info: This network may use a VPN. If DNS fails, check VPN or proxy rules first."
    }
    val proxyHost = listOfNotNull(
        System.getProperty("http.proxyHost")?.takeIf { it.isNotBlank() },
        System.getProperty("https.proxyHost")?.takeIf { it.isNotBlank() }
    ).distinct()
    if (proxyHost.isNotEmpty()) {
        checks += "Info: Android is using proxy ${proxyHost.joinToString(" / ")}. The search service must be reachable through this proxy."
    }
    runCatching {
        val resolver = app.contentResolver
        val privateDnsMode = Settings.Global.getString(resolver, "private_dns_mode").orEmpty()
        val privateDnsHost = Settings.Global.getString(resolver, "private_dns_specifier").orEmpty()
        if (privateDnsMode.isNotBlank() && privateDnsMode != "off") {
            checks += buildString {
                append("Info: Private DNS mode is ")
                append(privateDnsMode)
                if (privateDnsHost.isNotBlank()) append("（$privateDnsHost）")
                append(". If DNS resolution fails, check this provider.")
            }
        }
    }
    return checks
}

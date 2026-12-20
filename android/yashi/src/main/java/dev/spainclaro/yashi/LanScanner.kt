package dev.spainclaro.yashi

import android.content.Context
import android.net.ConnectivityManager
import java.io.IOException
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/**
 * Best-effort discovery of Yakushi servers on the current Wi-Fi/LAN.
 *
 * The app assumes the usual /24 home network: it probes every host on the
 * local IPv4 subnet on the server's default ports (8080 and the legacy 18084)
 * and checks that the HTTP response looks like the Yakushi frontend. This
 * keeps discovery dependency-free; servers on a custom port can still be
 * connected with the address bar or QR scanner.
 */
data class LanScanResult(
    val servers: List<ServerAddress>,
    val localIp: String?,
    val ports: List<Int>,
    val subnets: List<String> = emptyList(),
)

object LanScanner {
    private val DEFAULT_PORTS = listOf(8080, 18084, 8000, 3000)

    suspend fun scan(
        context: Context,
        preferredPorts: List<Int> = emptyList(),
        knownAddresses: List<ServerAddress> = emptyList(),
    ): LanScanResult = withContext(Dispatchers.IO) {
        val customPorts = preferredPorts
            .filter { it in 1..65535 && it !in DEFAULT_PORTS }
            .distinct()
            .take(4)
        val ports = DEFAULT_PORTS + customPorts
        val localIps = localIpv4s(context)
        val localIp = localIps.firstOrNull()

        // Probe known saved/history servers, loopback (server on this same
        // phone, even when LAN mode is off) and this device's own LAN IPs
        // first. This makes same-device and recently-used servers appear
        // immediately without waiting for the full subnet sweep.
        val quickAddresses = buildList {
            knownAddresses.mapNotNullTo(this) { AddressParser.parse(it.url) }
            ports.forEach { port -> add(ServerAddress("127.0.0.1", port)) }
            localIps.forEach { ip ->
                ports.forEach { port -> add(ServerAddress(ip, port)) }
            }
        }.distinctBy { it.url }
        val knownServers = coroutineScope {
            val semaphore = Semaphore(64)
            quickAddresses
                .map { address ->
                    async {
                        semaphore.withPermit { if (probe(address)) address else null }
                    }
                }
                .awaitAll()
                .filterNotNull()
        }
        val prefixes = LinkedHashSet<String>()
        localIps.forEach { ip ->
            ipv4PrivatePrefix(ip)?.let(prefixes::add)
        }
        knownAddresses.forEach { address ->
            ipv4PrivatePrefix(address.host)?.let(prefixes::add)
        }
        val scanPrefixes = prefixes.take(4)
        if (scanPrefixes.isEmpty()) {
            // No routable private subnet to sweep, but still return quick hits.
            return@withContext LanScanResult(
                servers = knownServers.distinctBy { it.url }.sortedBy { it.display },
                localIp = localIp,
                ports = ports,
                subnets = emptyList(),
            )
        }

        val candidates = scanPrefixes.flatMap { prefix ->
            (1..254).flatMap { host ->
                ports.map { port -> ServerAddress("$prefix.$host", port) }
            }
        }.distinctBy { it.url }
        val semaphore = Semaphore(64)
        val subnetServers = coroutineScope {
            candidates
                .map { address ->
                    async {
                        semaphore.withPermit {
                            if (probe(address)) address else null
                        }
                    }
                }
                .awaitAll()
                .filterNotNull()
        }
        // Never stop at localhost/known hits: another server on the LAN may
        // also be running, so merge quick matches with the subnet sweep.
        val servers = (knownServers + subnetServers)
            .distinctBy { it.url }
            .sortedBy { it.display }
        LanScanResult(servers, localIp, ports, scanPrefixes)
    }

    /** Returns the /24 prefix for a private IPv4 address, excluding loopback. */
    private fun ipv4PrivatePrefix(host: String): String? {
        if (host.count { it == '.' } != 3) return null
        val octets = host.split('.').mapNotNull { it.toIntOrNull() }
        if (octets.size != 4 || octets.any { it !in 0..255 }) return null
        val isPrivate = octets[0] == 10 ||
            (octets[0] == 172 && octets[1] in 16..31) ||
            (octets[0] == 192 && octets[1] == 168)
        return if (isPrivate) host.substringBeforeLast('.') else null
    }

    private fun localIpv4s(context: Context): List<String> {
        val result = LinkedHashSet<String>()
        runCatching {
            val connectivity = context.getSystemService(ConnectivityManager::class.java)
            // Prefer a real Wi-Fi/Ethernet network over a VPN's active network.
            val networks = connectivity?.allNetworks.orEmpty().filter { network ->
                val caps = connectivity?.getNetworkCapabilities(network) ?: return@filter false
                caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI) ||
                    caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_ETHERNET)
            } + listOfNotNull(connectivity?.activeNetwork)
            networks.forEach { network ->
                connectivity?.getLinkProperties(network)
                    ?.linkAddresses
                    ?.map { it.address }
                    ?.filterIsInstance<Inet4Address>()
                    ?.filter { it.isSiteLocalAddress && !it.isLoopbackAddress && !it.isLinkLocalAddress }
                    ?.mapTo(result) { it.hostAddress.orEmpty() }
            }
        }
        runCatching {
            NetworkInterface.getNetworkInterfaces()
                .asSequence()
                .filter { it.isUp && !it.isLoopback }
                .flatMap { it.inetAddresses.asSequence() }
                .filterIsInstance<Inet4Address>()
                .filter { it.isSiteLocalAddress && !it.isLoopbackAddress && !it.isLinkLocalAddress }
                .mapNotNullTo(result) { it.hostAddress }
        }
        return result.toList()
    }

    private enum class ProbeResult { FOUND, NOT_FOUND, UNREACHABLE }

    private fun probe(address: ServerAddress): Boolean =
        when (probePath(address, "/health", health = true)) {
            ProbeResult.FOUND -> true
            ProbeResult.NOT_FOUND -> probePath(address, "/", health = false) == ProbeResult.FOUND
            ProbeResult.UNREACHABLE -> false
        }

    private fun probePath(address: ServerAddress, path: String, health: Boolean): ProbeResult {
        val connection = try {
            URL(address.url + path).openConnection() as HttpURLConnection
        } catch (_: IOException) {
            return ProbeResult.UNREACHABLE
        }
        return try {
            connection.requestMethod = "GET"
            connection.connectTimeout = 400
            connection.readTimeout = 900
            connection.instanceFollowRedirects = true
            connection.setRequestProperty("User-Agent", "Yashi")
            val code = connection.responseCode
            if (code !in 200..399) {
                ProbeResult.NOT_FOUND
            } else {
                val stream = connection.inputStream
                val buffer = ByteArray(4096)
                val read = stream.use { it.read(buffer) }
                val body = if (read > 0) String(buffer, 0, read) else ""
                val found = if (health) {
                    // Any web server can answer /health with 200; only accept
                    // Yakushi/Tanoshi responses (plain "OK" or JSON {"ok":...}).
                    val trimmed = body.trim()
                    trimmed.equals("OK", ignoreCase = true) ||
                        trimmed.contains("\"ok\"", ignoreCase = true) ||
                        body.contains("yakushi", ignoreCase = true) ||
                        body.contains("tanoshi", ignoreCase = true)
                } else {
                    body.contains("yakushi", ignoreCase = true) ||
                        body.contains("tanoshi", ignoreCase = true)
                }
                if (found) ProbeResult.FOUND else ProbeResult.NOT_FOUND
            }
        } catch (_: Exception) {
            ProbeResult.UNREACHABLE
        } finally {
            connection.disconnect()
        }
    }
}

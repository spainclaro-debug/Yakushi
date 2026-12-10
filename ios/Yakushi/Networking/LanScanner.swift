import Darwin
import Foundation

struct LanScanProgress: Sendable {
    let completed: Int
    let total: Int

    var fraction: Double {
        guard total > 0 else { return 0 }
        return min(1, Double(completed) / Double(total))
    }
}

/// Best-effort discovery of Yakushi servers on the current Wi-Fi/LAN, mirroring
/// the Android client's `LanScanner`.
///
/// The app assumes the usual /24 home network: it probes every host on the
/// local IPv4 prefix on the default ports and checks `/health`. Servers on a
/// custom port can still be reached with the address bar or a QR code.
@MainActor
enum LanScanner {
    static let defaultPorts = [8080, 18084]
    private static let probeTimeout: TimeInterval = 0.7
    private static let concurrency = 48

    static func scan(
        known: [ServerAddress],
        extraPorts: [Int] = [],
        progress: ((LanScanProgress) -> Void)? = nil
    ) async -> [ServerAddress] {
        let knownUnique = uniqued(known)
        let ports = Array(Set(extraPorts.filter { (1...65535).contains($0) } + defaultPorts)).sorted()

        // A server we already know is the strongest hint. Try those first and
        // skip the subnet sweep entirely when one answers.
        if !knownUnique.isEmpty {
            let reachable = await probeAll(knownUnique, timeout: 1.5)
            if !reachable.isEmpty {
                return reachable.sorted { $0.display.localizedStandardCompare($1.display) == .orderedAscending }
            }
        }

        let prefixes = localPrefixes(known: knownUnique)
        guard !prefixes.isEmpty else { return [] }

        var candidates: [ServerAddress] = []
        candidates.reserveCapacity(prefixes.count * 254 * ports.count)
        for prefix in prefixes {
            for lastOctet in 1...254 {
                let host = "\(prefix).\(lastOctet)"
                for port in ports where !knownUnique.contains(where: { $0.host == host && $0.port == port }) {
                    candidates.append(ServerAddress(host: host, port: port))
                }
            }
        }

        let total = candidates.count
        progress?(LanScanProgress(completed: 0, total: total))

        var found: [ServerAddress] = []
        var completed = 0

        for chunkStart in stride(from: 0, to: candidates.count, by: concurrency) {
            if Task.isCancelled { break }
            let end = min(chunkStart + concurrency, candidates.count)
            let chunk = Array(candidates[chunkStart..<end])
            let hits = await probeAll(chunk, timeout: probeTimeout)
            found.append(contentsOf: hits)
            completed += chunk.count
            progress?(LanScanProgress(completed: completed, total: total))
        }

        return uniqued(found).sorted { $0.display.localizedStandardCompare($1.display) == .orderedAscending }
    }

    // MARK: - Probing

    private static func probeAll(_ addresses: [ServerAddress], timeout: TimeInterval) async -> [ServerAddress] {
        guard !addresses.isEmpty else { return [] }
        return await withTaskGroup(of: ServerAddress?.self) { group in
            for address in addresses {
                group.addTask {
                    await ServerProbe.probe(address, timeout: timeout) ? address : nil
                }
            }
            var hits: [ServerAddress] = []
            for await hit in group {
                if let hit { hits.append(hit) }
            }
            return hits
        }
    }

    // MARK: - Network interfaces

    /// IPv4 addresses of the active interfaces (Wi-Fi, Ethernet, hotspot).
    /// Loopback and self-assigned link-local addresses are ignored.
    static func localIPv4Addresses() -> [String] {
        var results: [String] = []
        var head: UnsafeMutablePointer<ifaddrs>?
        guard getifaddrs(&head) == 0, let first = head else { return [] }
        defer { freeifaddrs(head) }

        var cursor: UnsafeMutablePointer<ifaddrs>? = first
        while let pointer = cursor {
            let interface = pointer.pointee
            cursor = interface.ifa_next

            let flags = Int32(bitPattern: interface.ifa_flags)
            let isUp = (flags & IFF_UP) == IFF_UP
            let isLoopback = (flags & IFF_LOOPBACK) == IFF_LOOPBACK
            guard isUp, !isLoopback else { continue }
            guard let address = interface.ifa_addr, address.pointee.sa_family == UInt8(AF_INET) else {
                continue
            }

            var buffer = [CChar](repeating: 0, count: Int(NI_MAXHOST))
            let length = socklen_t(address.pointee.sa_len)
            let status = getnameinfo(
                address,
                length,
                &buffer,
                socklen_t(buffer.count),
                nil,
                0,
                NI_NUMERICHOST
            )
            guard status == 0 else { continue }

            let ip = String(cString: buffer)
            guard !ip.hasPrefix("127."), !ip.hasPrefix("169.254.") else { continue }
            results.append(ip)
        }
        return Array(Set(results))
    }

    private static func localPrefixes(known: [ServerAddress]) -> [String] {
        var prefixes: [String] = []
        var seen = Set<String>()

        func add(_ host: String) {
            let parts = host.split(separator: ".")
            guard parts.count == 4 else { return }
            let prefix = parts.prefix(3).joined(separator: ".")
            if seen.insert(prefix).inserted {
                prefixes.append(prefix)
            }
        }

        localIPv4Addresses().forEach(add)
        known.forEach { add($0.host) }

        return Array(prefixes.prefix(4))
    }

    private static func uniqued(_ addresses: [ServerAddress]) -> [ServerAddress] {
        var seen = Set<String>()
        return addresses.filter { seen.insert($0.url).inserted }
    }
}

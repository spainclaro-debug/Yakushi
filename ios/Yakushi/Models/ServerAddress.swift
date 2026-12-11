import Foundation

/// A Yakushi server endpoint. Mirrors the Android client's `ServerAddress`:
/// the scheme defaults to `http`, the port defaults to 8080, and anything the
/// user pastes or scans (a bare IP, `ip:port`, a full URL with a path, an IPv6
/// literal) is normalised to host + port.
struct ServerAddress: Codable, Hashable, Identifiable, Sendable {
    let host: String
    let port: Int
    let scheme: String

    var id: String { url }

    /// Host and port as shown in the UI. IPv6 literals keep their brackets.
    var display: String {
        host.contains(":") ? "[\(host)]:\(port)" : "\(host):\(port)"
    }

    var url: String { "\(scheme)://\(display)" }

    /// The URL handed to the web view. Always has a trailing slash so the
    /// server's login redirect resolves relative to the root.
    var webURL: URL? { URL(string: "\(url)/") }

    init(host: String, port: Int, scheme: String = "http") {
        self.host = host
        self.port = port
        self.scheme = scheme
    }

    static func parse(_ raw: String) -> ServerAddress? {
        var input = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        input = input.trimmingCharacters(in: CharacterSet(charactersIn: "\"'"))
        guard !input.isEmpty, input.count <= 512 else { return nil }

        if !input.contains("://") {
            input = "http://" + input
        }
        guard let components = URLComponents(string: input) else { return nil }
        guard let scheme = components.scheme?.lowercased(),
              scheme == "http" || scheme == "https" else { return nil }
        guard let rawHost = components.host else { return nil }

        let host = rawHost.trimmingCharacters(in: .whitespaces)
        guard !host.isEmpty else { return nil }

        let port = components.port ?? (scheme == "https" ? 443 : 8080)
        guard (1...65535).contains(port) else { return nil }

        return ServerAddress(host: host, port: port, scheme: scheme)
    }

    /// Handles `yakushi://connect?url=http://host:port` and `yakushi://host:port`
    /// links, for example from a QR code opened by another app.
    static func fromDeepLink(_ url: URL) -> ServerAddress? {
        guard url.scheme?.lowercased() == "yakushi" else { return nil }
        if let components = URLComponents(url: url, resolvingAgainstBaseURL: false),
           let value = components.queryItems?.first(where: { $0.name == "url" })?.value,
           let address = parse(value) {
            return address
        }
        if let host = url.host, !host.isEmpty {
            return ServerAddress(host: host, port: url.port ?? 8080)
        }
        return nil
    }
}

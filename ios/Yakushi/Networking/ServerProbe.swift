import Foundation

/// Cheap connectivity check used before opening the web view and while
/// discovering servers. The Yakushi/Tanoshi server answers `/health` without
/// authentication, which is a much better signal than guessing from the SPA.
enum ServerProbe {
    private static let session: URLSession = {
        let configuration = URLSessionConfiguration.ephemeral
        configuration.timeoutIntervalForRequest = 3
        configuration.timeoutIntervalForResource = 5
        configuration.waitsForConnectivity = false
        configuration.requestCachePolicy = .reloadIgnoringLocalCacheData
        configuration.httpMaximumConnectionsPerHost = 4
        configuration.httpShouldSetCookies = false
        return URLSession(configuration: configuration)
    }()

    static func probe(_ address: ServerAddress, timeout: TimeInterval = 2.0) async -> Bool {
        if await checkHealth(address, timeout: timeout) {
            return true
        }
        return await looksLikeYakushi(address, timeout: timeout)
    }

    static func checkHealth(_ address: ServerAddress, timeout: TimeInterval = 2.0) async -> Bool {
        guard let url = URL(string: address.url + "/health") else { return false }
        var request = URLRequest(url: url)
        request.timeoutInterval = timeout
        request.httpMethod = "GET"
        request.setValue("Yakushi-iOS", forHTTPHeaderField: "User-Agent")

        do {
            let (_, response) = try await session.data(for: request)
            guard let http = response as? HTTPURLResponse else { return false }
            return (200..<400).contains(http.statusCode)
        } catch {
            return false
        }
    }

    private static func looksLikeYakushi(_ address: ServerAddress, timeout: TimeInterval) async -> Bool {
        guard let url = address.webURL else { return false }
        var request = URLRequest(url: url)
        request.timeoutInterval = timeout
        request.setValue("Yakushi-iOS", forHTTPHeaderField: "User-Agent")

        do {
            let (data, response) = try await session.data(for: request)
            guard let http = response as? HTTPURLResponse, (200..<400).contains(http.statusCode) else {
                return false
            }
            let body = String(decoding: data.prefix(16 * 1024), as: UTF8.self).lowercased()
            return body.contains("yakushi") || body.contains("tanoshi") || body.contains("<!doctype")
        } catch {
            return false
        }
    }
}

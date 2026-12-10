import Foundation

enum AppInfo {
    static var version: String {
        let short = Bundle.main.infoDictionary?["CFBundleShortVersionString"] as? String ?? "1.0.0"
        let build = Bundle.main.infoDictionary?["CFBundleVersion"] as? String ?? "1"
        return "\(short) (\(build))"
    }

    static let repositoryURL = URL(string: "https://github.com/spainclaro-debug/Yakushi")!
    static let releasesURL = URL(string: "https://github.com/spainclaro-debug/Yakushi/releases")!
}

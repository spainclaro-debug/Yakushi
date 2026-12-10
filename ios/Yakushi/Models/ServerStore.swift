import Combine
import Foundation
import SwiftUI
import WebKit

/// App-wide appearance override; the web UI follows the system setting because
/// WKWebView reports the trait collection to the page.
enum Appearance: String, CaseIterable, Hashable, Identifiable {
    case system
    case light
    case dark

    var id: String { rawValue }

    var label: String {
        switch self {
        case .system: return "System"
        case .light: return "Light"
        case .dark: return "Dark"
        }
    }

    var colorScheme: ColorScheme? {
        switch self {
        case .system: return nil
        case .light: return .light
        case .dark: return .dark
        }
    }
}

/// Persistent list of the servers this device connected to.
///
/// History records every server that was opened (newest first); saved servers
/// are the ones the user pinned. Both live only in `UserDefaults` on this
/// device, matching the Android client's `AddressStore`.
@MainActor
final class ServerStore: ObservableObject {
    @Published private(set) var history: [ServerAddress] = []
    @Published private(set) var saved: [ServerAddress] = []
    @Published var appearance: Appearance {
        didSet { defaults.set(appearance.rawValue, forKey: Keys.appearance) }
    }

    private let defaults: UserDefaults
    private static let maxHistory = 30

    private enum Keys {
        static let history = "yakushi.history"
        static let saved = "yakushi.saved"
        static let appearance = "yakushi.appearance"
    }

    init(defaults: UserDefaults = .standard) {
        self.defaults = defaults
        self.appearance = Appearance(rawValue: defaults.string(forKey: Keys.appearance) ?? "") ?? .system
        self.history = Self.load(Keys.history, from: defaults)
        self.saved = Self.load(Keys.saved, from: defaults)
    }

    // MARK: History

    func addToHistory(_ address: ServerAddress) {
        var updated = history.filter { $0.url != address.url }
        updated.insert(address, at: 0)
        history = Array(updated.prefix(Self.maxHistory))
        persist(history, key: Keys.history)
    }

    func removeFromHistory(_ address: ServerAddress) {
        history.removeAll { $0.url == address.url }
        persist(history, key: Keys.history)
    }

    // MARK: Saved servers

    func isSaved(_ address: ServerAddress) -> Bool {
        saved.contains { $0.url == address.url }
    }

    @discardableResult
    func save(_ address: ServerAddress) -> Bool {
        guard !isSaved(address) else { return false }
        saved.append(address)
        persist(saved, key: Keys.saved)
        return true
    }

    @discardableResult
    func updateSaved(_ original: ServerAddress, to replacement: ServerAddress) -> Bool {
        guard let index = saved.firstIndex(where: { $0.url == original.url }) else { return false }
        guard !saved.contains(where: { $0.url == replacement.url && $0.url != original.url }) else {
            return false
        }
        saved[index] = replacement
        persist(saved, key: Keys.saved)
        return true
    }

    func removeSaved(_ address: ServerAddress) {
        saved.removeAll { $0.url == address.url }
        persist(saved, key: Keys.saved)
    }

    // MARK: Data management

    /// Settings → clear data: forget saved servers and the connection history.
    func clearConnectionData() {
        history = []
        saved = []
        defaults.removeObject(forKey: Keys.history)
        defaults.removeObject(forKey: Keys.saved)
    }

    /// Removes cookies, local storage and caches for every site the web view
    /// visited, which also signs the user out of their server.
    func clearWebsiteData() async {
        let store = WKWebsiteDataStore.default()
        let types = WKWebsiteDataStore.allWebsiteDataTypes()
        await withCheckedContinuation { continuation in
            store.removeData(ofTypes: types, modifiedSince: .distantPast) {
                continuation.resume()
            }
        }
    }

    /// Every server worth probing during discovery: pinned first, then recent.
    var knownServers: [ServerAddress] {
        var seen = Set<String>()
        return (saved + history).filter { seen.insert($0.url).inserted }
    }

    // MARK: Storage

    private static func load(_ key: String, from defaults: UserDefaults) -> [ServerAddress] {
        (defaults.stringArray(forKey: key) ?? []).compactMap(ServerAddress.parse)
    }

    private func persist(_ list: [ServerAddress], key: String) {
        defaults.set(list.map(\.url), forKey: key)
    }
}

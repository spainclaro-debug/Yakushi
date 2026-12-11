import SwiftUI

@main
struct YakushiApp: App {
    @StateObject private var store = ServerStore()

    var body: some Scene {
        WindowGroup {
            HomeView()
                .environmentObject(store)
                .preferredColorScheme(store.appearance.colorScheme)
                .tint(.accentColor)
        }
    }
}

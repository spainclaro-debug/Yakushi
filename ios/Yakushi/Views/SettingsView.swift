import SwiftUI

struct SettingsView: View {
    @EnvironmentObject private var store: ServerStore
    @Environment(\.dismiss) private var dismiss

    @State private var confirmClearServers = false
    @State private var confirmClearWebsiteData = false
    @State private var websiteDataCleared = false

    var body: some View {
        NavigationView {
            Form {
                Section {
                    Picker("Appearance", selection: $store.appearance) {
                        ForEach(Appearance.allCases) { mode in
                            Text(mode.label).tag(mode)
                        }
                    }
                    .pickerStyle(.segmented)
                } header: {
                    Text("Appearance")
                } footer: {
                    Text("Yakushi follows the system setting unless you pick a theme here.")
                }

                Section {
                    Button(role: .destructive) {
                        confirmClearServers = true
                    } label: {
                        Text("Clear saved servers and history")
                    }

                    Button(role: .destructive) {
                        confirmClearWebsiteData = true
                    } label: {
                        Text("Clear website data and sign out")
                    }

                    if websiteDataCleared {
                        Label("Website data cleared", systemImage: "checkmark.circle")
                            .font(.footnote)
                            .foregroundStyle(.secondary)
                    }
                } header: {
                    Text("Data")
                } footer: {
                    Text("Clearing website data removes cookies, local storage and caches for every server, so you will need to log in again. Downloads and backups in the Files app are not touched.")
                }

                Section("About") {
                    detailRow(title: "Version", value: AppInfo.version)

                    Link(destination: AppInfo.repositoryURL) {
                        detailRow(title: "Source code", value: "GitHub")
                    }
                    Link(destination: AppInfo.releasesURL) {
                        detailRow(title: "Releases", value: "GitHub")
                    }
                }

                Section {
                    Text("Yakushi for iOS connects to a Yakushi or Tanoshi server. The server itself runs on Android, in Termux, or on a computer — not inside this app.")
                        .font(.footnote)
                        .foregroundStyle(.secondary)
                }
            }
            .navigationTitle("Settings")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button("Done") { dismiss() }
                }
            }
            .confirmationDialog(
                "Forget every saved server and the connection history?",
                isPresented: $confirmClearServers,
                titleVisibility: .visible
            ) {
                Button("Clear connection data", role: .destructive) {
                    store.clearConnectionData()
                }
                Button("Cancel", role: .cancel) {}
            }
            .confirmationDialog(
                "Sign out of every server and clear its caches?",
                isPresented: $confirmClearWebsiteData,
                titleVisibility: .visible
            ) {
                Button("Clear website data", role: .destructive) {
                    Task {
                        await store.clearWebsiteData()
                        websiteDataCleared = true
                    }
                }
                Button("Cancel", role: .cancel) {}
            }
        }
        .navigationViewStyle(StackNavigationViewStyle())
    }

    private func detailRow(title: String, value: String) -> some View {
        HStack {
            Text(title)
            Spacer()
            Text(value)
                .foregroundStyle(.secondary)
        }
    }
}

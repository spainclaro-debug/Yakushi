import SwiftUI

struct AboutServerSheet: View {
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        NavigationView {
            ScrollView {
                VStack(alignment: .leading, spacing: 18) {
                    HStack(spacing: 14) {
                        BrandMark(size: 56)
                        VStack(alignment: .leading, spacing: 2) {
                            Text("Yakushi")
                                .font(.title2.weight(.bold))
                            Text("for iPhone and iPad")
                                .font(.subheadline)
                                .foregroundStyle(.secondary)
                        }
                    }
                    .padding(.bottom, 2)

                    section(
                        title: "Where does the server run?",
                        body: "Yakushi Server is the app that owns your library, sources and downloads. It runs on an Android phone (the standalone APK), inside Termux, or on a computer. This iOS app is the companion: it connects to that server over Wi-Fi or the internet and opens the full reader."
                    )

                    section(
                        title: "Why isn't the server in this app?",
                        body: "iOS does not allow a long-lived background server, and it cannot load extension plugins that are downloaded at runtime. Keeping the server on Android or Termux preserves the full source catalogue, background chapter updates and downloads."
                    )

                    section(
                        title: "Connecting",
                        body: "Use the address shown on the server's home screen, scan the QR code from its LAN sharing card, or let Find on network sweep your Wi-Fi. If the app cannot see the server, allow Local Network access for Yakushi in Settings → Privacy & Security."
                    )

                    VStack(alignment: .leading, spacing: 10) {
                        Link(destination: AppInfo.repositoryURL) {
                            Label("Yakushi on GitHub", systemImage: "chevron.left.forwardslash.chevron.right")
                        }
                        Link(destination: AppInfo.releasesURL) {
                            Label("Server releases and APKs", systemImage: "arrow.down.circle")
                        }
                    }
                    .font(.callout.weight(.medium))

                    Text("Yakushi for iOS \(AppInfo.version)")
                        .font(.caption2)
                        .foregroundStyle(.tertiary)
                        .padding(.top, 4)
                }
                .padding(20)
            }
            .navigationTitle("About")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button("Done") { dismiss() }
                }
            }
        }
        .navigationViewStyle(StackNavigationViewStyle())
    }

    private func section(title: String, body: String) -> some View {
        VStack(alignment: .leading, spacing: 6) {
            Text(title)
                .font(.headline)
            Text(body)
                .font(.callout)
                .foregroundStyle(.secondary)
                .fixedSize(horizontal: false, vertical: true)
        }
    }
}

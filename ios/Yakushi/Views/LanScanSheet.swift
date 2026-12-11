import SwiftUI
import UIKit

/// Progress and results for the best-effort LAN sweep.
struct LanScanSheet: View {
    let known: [ServerAddress]
    let onSelect: (ServerAddress) -> Void

    @Environment(\.dismiss) private var dismiss
    @State private var results: [ServerAddress] = []
    @State private var progress: LanScanProgress?
    @State private var scanning = false
    @State private var finished = false

    var body: some View {
        NavigationView {
            List {
                if scanning {
                    Section {
                        VStack(alignment: .leading, spacing: 8) {
                            ProgressView(value: progress?.fraction ?? 0)
                            Text(progressText)
                                .font(.footnote)
                                .foregroundStyle(.secondary)
                        }
                        .padding(.vertical, 4)
                    }
                }

                if !results.isEmpty {
                    Section("Servers found") {
                        ForEach(results) { address in
                            Button {
                                onSelect(address)
                            } label: {
                                ServerRow(address: address, showsChevron: false)
                            }
                            .buttonStyle(.plain)
                        }
                    }
                }

                if finished && results.isEmpty {
                    Section {
                        VStack(alignment: .leading, spacing: 8) {
                            Label("No servers found", systemImage: "wifi.slash")
                                .font(.headline)
                            Text("Check that Yakushi Server is running and sharing on this Wi-Fi. If you denied Local Network access, allow it for Yakushi in Settings.")
                                .font(.footnote)
                                .foregroundStyle(.secondary)
                                .fixedSize(horizontal: false, vertical: true)
                            Button("Open Settings") {
                                if let url = URL(string: UIApplication.openSettingsURLString) {
                                    UIApplication.shared.open(url)
                                }
                            }
                            .font(.footnote.weight(.semibold))
                        }
                        .padding(.vertical, 4)
                    }
                }

                Section {
                    Button {
                        Task { await start() }
                    } label: {
                        Label("Scan again", systemImage: "arrow.clockwise")
                    }
                    .disabled(scanning)
                } footer: {
                    Text("Yakushi checks the usual /24 Wi-Fi network on ports 8080 and 18084. A server on a custom port can be added with its address or QR code.")
                }
            }
            .navigationTitle("Local network")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Cancel") { dismiss() }
                }
            }
            .task {
                await start()
            }
        }
        .navigationViewStyle(StackNavigationViewStyle())
    }

    private var progressText: String {
        guard let progress else { return "Looking for servers…" }
        return "Checking \(progress.completed) of \(progress.total) addresses…"
    }

    private func start() async {
        guard !scanning else { return }
        scanning = true
        finished = false
        results = []
        progress = nil

        let found = await LanScanner.scan(known: known) { update in
            progress = update
        }

        results = found
        scanning = false
        finished = true
    }
}

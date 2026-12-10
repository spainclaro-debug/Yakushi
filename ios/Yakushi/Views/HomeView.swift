import SwiftUI
import UIKit

struct HomeView: View {
    @EnvironmentObject private var store: ServerStore

    @State private var addressText = ""
    @State private var activeServer: ServerAddress?
    @State private var showScanner = false
    @State private var showLanScan = false
    @State private var showSettings = false
    @State private var showAboutServer = false
    @State private var editingServer: ServerAddress?
    @State private var pendingServer: ServerAddress?
    @FocusState private var addressFocused: Bool

    private var parsedAddress: ServerAddress? {
        ServerAddress.parse(addressText)
    }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 22) {
                header
                connectCard
                quickActions

                if !store.saved.isEmpty {
                    savedSection
                }
                if !store.history.isEmpty {
                    recentSection
                }
                if store.saved.isEmpty && store.history.isEmpty {
                    emptyState
                }

                footer
            }
            .padding(.horizontal, 20)
            .padding(.top, 10)
            .padding(.bottom, 36)
        }
        .background(BackgroundView())
        .scrollDismissesKeyboard(.interactively)
        .fullScreenCover(item: $activeServer) { server in
            ViewerScreen(
                address: server,
                onClose: { activeServer = nil },
                onConnected: { store.addToHistory(server) }
            )
        }
        .sheet(isPresented: $showScanner, onDismiss: consumePendingServer) {
            ScannerSheet { address in
                pendingServer = address
                showScanner = false
            }
        }
        .sheet(isPresented: $showLanScan, onDismiss: consumePendingServer) {
            LanScanSheet(known: store.knownServers) { address in
                pendingServer = address
                showLanScan = false
            }
        }
        .sheet(isPresented: $showSettings) {
            SettingsView()
                .environmentObject(store)
        }
        .sheet(item: $editingServer) { server in
            EditServerSheet(server: server) { updated in
                store.updateSaved(server, to: updated)
                editingServer = nil
            }
        }
        .sheet(isPresented: $showAboutServer) {
            AboutServerSheet()
        }
        .onOpenURL { url in
            if let address = ServerAddress.fromDeepLink(url) {
                connect(address)
            }
        }
    }

    // MARK: - Sections

    private var header: some View {
        HStack(alignment: .center, spacing: 14) {
            BrandMark(size: 60)

            VStack(alignment: .leading, spacing: 3) {
                Text("Yakushi")
                    .font(.system(size: 34, weight: .bold, design: .rounded))
                Text("Your manga server, on the go")
                    .font(.subheadline)
                    .foregroundStyle(.secondary)
            }

            Spacer(minLength: 8)

            Button {
                showSettings = true
            } label: {
                Image(systemName: "gearshape.fill")
                    .font(.system(size: 16, weight: .semibold))
                    .frame(width: 40, height: 40)
                    .background(.ultraThinMaterial, in: Circle())
                    .overlay(Circle().strokeBorder(Color.primary.opacity(0.06)))
            }
            .buttonStyle(.plain)
            .accessibilityLabel("Settings")
        }
        .padding(.top, 4)
    }

    private var connectCard: some View {
        VStack(alignment: .leading, spacing: 12) {
            Text("Server address")
                .font(.footnote.weight(.semibold))
                .foregroundStyle(.secondary)

            HStack(spacing: 10) {
                Image(systemName: "network")
                    .foregroundStyle(.secondary)

                TextField("192.168.1.20:8080", text: $addressText)
                    .textInputAutocapitalization(.never)
                    .autocorrectionDisabled()
                    .keyboardType(.URL)
                    .submitLabel(.go)
                    .focused($addressFocused)
                    .onSubmit(connectTyped)
                    .font(.system(.body, design: .monospaced))

                if parsedAddress == nil, !addressText.isEmpty {
                    Image(systemName: "exclamationmark.circle.fill")
                        .foregroundStyle(.orange)
                        .accessibilityLabel("Address not valid")
                } else if UIPasteboard.general.hasStrings {
                    Button {
                        if let pasted = UIPasteboard.general.string {
                            addressText = pasted
                        }
                    } label: {
                        Image(systemName: "doc.on.clipboard")
                            .foregroundStyle(.secondary)
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel("Paste address")
                }
            }
            .padding(.horizontal, 14)
            .padding(.vertical, 13)
            .background(
                Color(uiColor: .secondarySystemBackground),
                in: RoundedRectangle(cornerRadius: 14, style: .continuous)
            )
            .overlay(
                RoundedRectangle(cornerRadius: 14, style: .continuous)
                    .strokeBorder(Color.primary.opacity(0.08))
            )

            Button(action: connectTyped) {
                HStack {
                    Spacer()
                    Label("Connect", systemImage: "arrow.right")
                        .font(.headline)
                    Spacer()
                }
                .padding(.vertical, 3)
            }
            .buttonStyle(.borderedProminent)
            .controlSize(.large)
            .disabled(parsedAddress == nil)
        }
        .padding(16)
        .background(.regularMaterial, in: RoundedRectangle(cornerRadius: 22, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 22, style: .continuous)
                .strokeBorder(Color.primary.opacity(0.06))
        )
    }

    private var quickActions: some View {
        HStack(spacing: 12) {
            actionButton(title: "Scan QR", systemImage: "qrcode.viewfinder") {
                addressFocused = false
                showScanner = true
            }
            actionButton(title: "Find on network", systemImage: "dot.radiowaves.left.and.right") {
                addressFocused = false
                showLanScan = true
            }
        }
    }

    private var savedSection: some View {
        VStack(alignment: .leading, spacing: 8) {
            SectionHeader(title: "Saved servers", count: store.saved.count)

            CardGroup {
                ForEach(Array(store.saved.enumerated()), id: \.element.id) { item in
                    row(for: item.element, isSaved: true)
                    if item.offset < store.saved.count - 1 {
                        Divider().padding(.leading, 62)
                    }
                }
            }
        }
    }

    private var recentSection: some View {
        VStack(alignment: .leading, spacing: 8) {
            SectionHeader(title: "Recent", count: store.history.count)

            CardGroup {
                ForEach(Array(store.history.enumerated()), id: \.element.id) { item in
                    row(for: item.element, isSaved: false)
                    if item.offset < store.history.count - 1 {
                        Divider().padding(.leading, 62)
                    }
                }
            }
        }
    }

    private var emptyState: some View {
        VStack(alignment: .leading, spacing: 7) {
            Label("No servers yet", systemImage: "sparkles")
                .font(.headline)
            Text("Start Yakushi Server on your Android device, computer or Termux, then connect with its address, the QR code it shows, or a network scan.")
                .font(.footnote)
                .foregroundStyle(.secondary)
                .fixedSize(horizontal: false, vertical: true)
        }
        .padding(16)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(
            Color.accentColor.opacity(0.08),
            in: RoundedRectangle(cornerRadius: 18, style: .continuous)
        )
    }

    private var footer: some View {
        VStack(alignment: .leading, spacing: 10) {
            Button {
                showAboutServer = true
            } label: {
                Label("Where does the server run?", systemImage: "questionmark.circle")
                    .font(.footnote.weight(.medium))
            }
            .buttonStyle(.plain)
            .foregroundStyle(.secondary)

            Text("Yakushi for iOS \(AppInfo.version)")
                .font(.caption2)
                .foregroundStyle(.tertiary)
        }
        .padding(.top, 4)
    }

    // MARK: - Rows

    private func row(for address: ServerAddress, isSaved: Bool) -> some View {
        HStack(spacing: 2) {
            Button {
                connect(address)
            } label: {
                ServerRow(address: address, isSaved: isSaved)
            }
            .buttonStyle(.plain)
            .frame(maxWidth: .infinity, alignment: .leading)

            Menu {
                if isSaved {
                    Button {
                        editingServer = address
                    } label: {
                        Label("Edit address", systemImage: "pencil")
                    }
                } else {
                    Button {
                        store.save(address)
                    } label: {
                        Label("Save server", systemImage: "bookmark")
                    }
                }

                if isSaved {
                    Button(role: .destructive) {
                        store.removeSaved(address)
                    } label: {
                        Label("Remove saved server", systemImage: "trash")
                    }
                } else {
                    Button(role: .destructive) {
                        store.removeFromHistory(address)
                    } label: {
                        Label("Remove from history", systemImage: "trash")
                    }
                }
            } label: {
                Image(systemName: "ellipsis")
                    .font(.system(size: 16, weight: .semibold))
                    .foregroundStyle(.secondary)
                    .frame(width: 40, height: 40)
                    .contentShape(Rectangle())
            }
            .accessibilityLabel("Server actions")
        }
        .padding(.horizontal, 12)
        .padding(.vertical, 4)
    }

    // MARK: - Actions

    private func actionButton(
        title: String,
        systemImage: String,
        action: @escaping () -> Void
    ) -> some View {
        Button(action: action) {
            Label(title, systemImage: systemImage)
                .font(.subheadline.weight(.medium))
                .frame(maxWidth: .infinity)
                .padding(.vertical, 11)
        }
        .buttonStyle(.bordered)
        .controlSize(.large)
    }

    private func connectTyped() {
        guard let address = parsedAddress else { return }
        addressFocused = false
        connect(address)
    }

    private func connect(_ address: ServerAddress) {
        addressText = address.display
        activeServer = address
    }

    private func consumePendingServer() {
        guard let pending = pendingServer else { return }
        pendingServer = nil
        // Let the sheet finish its dismissal before presenting the viewer.
        DispatchQueue.main.asyncAfter(deadline: .now() + 0.3) {
            connect(pending)
        }
    }
}

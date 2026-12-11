import SwiftUI
import UIKit

/// Full-screen web UI for one server. The chrome is deliberately minimal: the
/// web frontend already has its own navigation, so the app only adds a close
/// button, an overflow menu and a thin loading bar.
struct ViewerScreen: View {
    let address: ServerAddress
    let onClose: () -> Void
    let onConnected: () -> Void

    @StateObject private var store: WebViewStore
    @State private var reportedConnection = false

    init(
        address: ServerAddress,
        onClose: @escaping () -> Void,
        onConnected: @escaping () -> Void = {}
    ) {
        self.address = address
        self.onClose = onClose
        self.onConnected = onConnected
        _store = StateObject(wrappedValue: WebViewStore(address: address))
    }

    var body: some View {
        ZStack(alignment: .top) {
            Color(uiColor: .systemBackground)
                .ignoresSafeArea()

            WebView(store: store)
                .ignoresSafeArea(edges: [.horizontal, .bottom])

            if store.isLoading {
                ProgressView(value: max(0.02, store.progress))
                    .progressViewStyle(.linear)
                    .tint(.accentColor)
                    .frame(maxWidth: .infinity)
                    .frame(height: 2)
            }

            chrome

            if let message = store.errorMessage {
                ErrorOverlay(
                    message: message,
                    onRetry: { store.reload() },
                    onChangeServer: onClose
                )
            }
        }
        .onChange(of: store.hasLoaded) { loaded in
            guard loaded, !reportedConnection else { return }
            reportedConnection = true
            onConnected()
        }
        .sheet(item: $store.exportItem, onDismiss: { store.exportItem = nil }) { item in
            DocumentExporter(url: item.url)
                .ignoresSafeArea()
        }
    }

    private var chrome: some View {
        HStack(spacing: 10) {
            Button {
                onClose()
            } label: {
                chromeIcon("xmark")
            }
            .buttonStyle(.plain)
            .accessibilityLabel("Disconnect")

            Spacer(minLength: 0)

            Menu {
                Button {
                    store.reload()
                } label: {
                    Label("Reload", systemImage: "arrow.clockwise")
                }

                if store.canGoBack {
                    Button {
                        store.goBack()
                    } label: {
                        Label("Back", systemImage: "chevron.left")
                    }
                }
                if store.canGoForward {
                    Button {
                        store.goForward()
                    } label: {
                        Label("Forward", systemImage: "chevron.right")
                    }
                }

                Divider()

                Button {
                    UIPasteboard.general.string = address.url
                } label: {
                    Label("Copy address", systemImage: "doc.on.doc")
                }
                Button {
                    store.openInSafari()
                } label: {
                    Label("Open in Safari", systemImage: "safari")
                }

                Divider()

                Button(role: .destructive) {
                    onClose()
                } label: {
                    Label("Disconnect", systemImage: "xmark.circle")
                }
            } label: {
                chromeIcon("ellipsis")
            }
            .accessibilityLabel("More actions")
        }
        .padding(.horizontal, 14)
        .padding(.top, 6)
    }

    private func chromeIcon(_ name: String) -> some View {
        Image(systemName: name)
            .font(.system(size: 15, weight: .semibold))
            .foregroundStyle(.primary)
            .frame(width: 40, height: 40)
            .background(.ultraThinMaterial, in: Circle())
            .overlay(Circle().strokeBorder(Color.primary.opacity(0.08)))
            .shadow(color: .black.opacity(0.12), radius: 6, y: 2)
    }
}

private struct ErrorOverlay: View {
    let message: String
    let onRetry: () -> Void
    let onChangeServer: () -> Void

    var body: some View {
        VStack(spacing: 16) {
            Image(systemName: "wifi.exclamationmark")
                .font(.system(size: 34, weight: .regular))
                .foregroundStyle(.secondary)

            Text(message)
                .font(.callout)
                .multilineTextAlignment(.center)
                .foregroundStyle(.secondary)
                .fixedSize(horizontal: false, vertical: true)

            HStack(spacing: 10) {
                Button("Try again", action: onRetry)
                    .buttonStyle(.borderedProminent)
                Button("Change server", action: onChangeServer)
                    .buttonStyle(.bordered)
            }
        }
        .padding(24)
        .frame(maxWidth: 360)
        .background(.regularMaterial, in: RoundedRectangle(cornerRadius: 24, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 24, style: .continuous)
                .strokeBorder(Color.primary.opacity(0.06))
        )
        .padding(24)
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .background(Color.black.opacity(0.22).ignoresSafeArea())
    }
}

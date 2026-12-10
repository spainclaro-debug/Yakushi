import SwiftUI
import WebKit

/// Hosts the single WKWebView owned by `WebViewStore`. The web view is created
/// once by the store, so SwiftUI re-renders never reload the page.
struct WebView: UIViewRepresentable {
    let store: WebViewStore

    func makeUIView(context: Context) -> WKWebView {
        store.webView
    }

    func updateUIView(_ uiView: WKWebView, context: Context) {}
}

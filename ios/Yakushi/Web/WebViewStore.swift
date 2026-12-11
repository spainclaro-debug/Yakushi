import Combine
import Foundation
import UIKit
import WebKit

/// A file waiting to be handed to the Files app.
struct ExportItem: Identifiable {
    let id = UUID()
    let url: URL
}

/// Owns the single WKWebView used by the viewer and implements the pieces the
/// Android app implements with `WebViewClient` / `JavascriptInterface`:
/// progress, error handling, downloads, JS dialogs and the backup bridge.
final class WebViewStore: NSObject, ObservableObject {
    let address: ServerAddress

    @Published private(set) var progress: Double = 0
    @Published private(set) var isLoading = true
    @Published private(set) var canGoBack = false
    @Published private(set) var canGoForward = false
    @Published private(set) var pageTitle = ""
    @Published private(set) var hasLoaded = false
    @Published var errorMessage: String?
    @Published var exportItem: ExportItem?

    let webView: WKWebView

    private var observations: [NSKeyValueObservation] = []
    private var downloads: [ObjectIdentifier: URL] = [:]

    init(address: ServerAddress) {
        self.address = address

        let configuration = WKWebViewConfiguration()
        configuration.websiteDataStore = .default()
        configuration.defaultWebpagePreferences.allowsContentJavaScript = true
        configuration.allowsInlineMediaPlayback = true
        configuration.mediaTypesRequiringUserActionForPlayback = []

        let controller = WKUserContentController()
        configuration.userContentController = controller

        self.webView = WKWebView(frame: .zero, configuration: configuration)

        super.init()

        controller.add(WeakScriptMessageHandler(target: self), name: "yakushi")
        controller.addUserScript(
            WKUserScript(
                source: Self.bridgeScript,
                injectionTime: .atDocumentStart,
                forMainFrameOnly: true
            )
        )

        webView.navigationDelegate = self
        webView.uiDelegate = self
        webView.allowsBackForwardNavigationGestures = true
        webView.allowsLinkPreview = true
        webView.scrollView.contentInsetAdjustmentBehavior = .never
        webView.isOpaque = false
        webView.backgroundColor = .clear
        webView.scrollView.backgroundColor = .clear
        webView.scrollView.keyboardDismissMode = .interactive

        let refreshControl = UIRefreshControl()
        refreshControl.addTarget(self, action: #selector(refreshPulled(_:)), for: .valueChanged)
        webView.scrollView.refreshControl = refreshControl

        observations = [
            webView.observe(\.estimatedProgress, options: [.new]) { [weak self] view, _ in
                self?.progress = view.estimatedProgress
            },
            webView.observe(\.isLoading, options: [.new]) { [weak self] view, _ in
                self?.isLoading = view.isLoading
            },
            webView.observe(\.canGoBack, options: [.new]) { [weak self] view, _ in
                self?.canGoBack = view.canGoBack
            },
            webView.observe(\.canGoForward, options: [.new]) { [weak self] view, _ in
                self?.canGoForward = view.canGoForward
            },
            webView.observe(\.title, options: [.new]) { [weak self] view, _ in
                self?.pageTitle = view.title ?? ""
            }
        ]

        load()
    }

    deinit {
        observations.forEach { $0.invalidate() }
    }

    // MARK: - Navigation

    func load() {
        guard let url = address.webURL else {
            errorMessage = "That server address is not valid."
            isLoading = false
            return
        }
        errorMessage = nil
        isLoading = true
        hasLoaded = false
        webView.load(URLRequest(url: url, cachePolicy: .useProtocolCachePolicy, timeoutInterval: 25))
    }

    func reload() {
        if webView.url == nil {
            load()
        } else {
            errorMessage = nil
            webView.reload()
        }
    }

    func goBack() {
        if webView.canGoBack { webView.goBack() }
    }

    func goForward() {
        if webView.canGoForward { webView.goForward() }
    }

    func openInSafari() {
        let target = webView.url ?? address.webURL
        guard let target else { return }
        UIApplication.shared.open(target)
    }

    @objc private func refreshPulled(_ sender: UIRefreshControl) {
        if webView.url == nil {
            load()
        } else {
            errorMessage = nil
            webView.reload()
        }
    }

    // MARK: - Files

    static func downloadDirectory() -> URL {
        let manager = FileManager.default
        let base = manager.urls(for: .documentDirectory, in: .userDomainMask)[0]
            .appendingPathComponent("Downloads", isDirectory: true)
        if !manager.fileExists(atPath: base.path) {
            try? manager.createDirectory(at: base, withIntermediateDirectories: true)
        }
        return base
    }

    static func sanitize(fileName: String) -> String {
        let trimmed = fileName.trimmingCharacters(in: .whitespacesAndNewlines)
        let cleaned = trimmed
            .replacingOccurrences(of: "/", with: "-")
            .replacingOccurrences(of: "\\", with: "-")
            .replacingOccurrences(of: ":", with: "-")
        let candidate = String(cleaned.prefix(120))
        if candidate.isEmpty || candidate == "." || candidate == ".." {
            return "download"
        }
        return candidate
    }

    private func writeExport(name: String, data: Data) {
        let url = Self.downloadDirectory().appendingPathComponent(Self.sanitize(fileName: name))
        do {
            try data.write(to: url, options: .atomic)
            exportItem = ExportItem(url: url)
        } catch {
            errorMessage = "Could not save the file: \(error.localizedDescription)"
        }
    }

    // MARK: - Errors

    private func handleNavigationError(_ error: Error) {
        isLoading = false
        webView.scrollView.refreshControl?.endRefreshing()

        let nsError = error as NSError
        if nsError.domain == NSURLErrorDomain, nsError.code == NSURLErrorCancelled {
            return
        }
        errorMessage = "Could not reach \(address.display).\n\n" +
            "Make sure Yakushi Server is running and that this device is on the same network. " +
            "If it is, allow Local Network access for Yakushi in Settings."
    }
}

// MARK: - WKNavigationDelegate

extension WebViewStore: WKNavigationDelegate {
    func webView(_ webView: WKWebView, didStartProvisionalNavigation navigation: WKNavigation!) {
        isLoading = true
    }

    func webView(_ webView: WKWebView, didFinish navigation: WKNavigation!) {
        isLoading = false
        progress = 1
        hasLoaded = true
        webView.scrollView.refreshControl?.endRefreshing()
    }

    func webView(_ webView: WKWebView, didFail navigation: WKNavigation!, withError error: Error) {
        handleNavigationError(error)
    }

    func webView(
        _ webView: WKWebView,
        didFailProvisionalNavigation navigation: WKNavigation!,
        withError error: Error
    ) {
        handleNavigationError(error)
    }

    func webViewWebContentProcessDidTerminate(_ webView: WKWebView) {
        errorMessage = "The page stopped responding. Yakushi can reload it for you."
        isLoading = false
    }

    func webView(
        _ webView: WKWebView,
        decidePolicyFor navigationAction: WKNavigationAction,
        decisionHandler: @escaping (WKNavigationActionPolicy) -> Void
    ) {
        if navigationAction.shouldPerformDownload {
            decisionHandler(.download)
            return
        }
        decisionHandler(.allow)
    }

    func webView(
        _ webView: WKWebView,
        decidePolicyFor navigationResponse: WKNavigationResponse,
        decisionHandler: @escaping (WKNavigationResponsePolicy) -> Void
    ) {
        if navigationResponse.canShowMIMEType {
            decisionHandler(.allow)
        } else {
            decisionHandler(.download)
        }
    }

    func webView(
        _ webView: WKWebView,
        navigationAction: WKNavigationAction,
        didBecome download: WKDownload
    ) {
        download.delegate = self
    }

    func webView(
        _ webView: WKWebView,
        navigationResponse: WKNavigationResponse,
        didBecome download: WKDownload
    ) {
        download.delegate = self
    }
}

// MARK: - WKDownloadDelegate

extension WebViewStore: WKDownloadDelegate {
    func download(
        _ download: WKDownload,
        decideDestinationUsing response: URLResponse,
        suggestedFilename: String,
        completionHandler: @escaping (URL?) -> Void
    ) {
        let directory = Self.downloadDirectory()
        let name = Self.sanitize(fileName: suggestedFilename.isEmpty ? "download" : suggestedFilename)
        var destination = directory.appendingPathComponent(name)
        var counter = 1
        while FileManager.default.fileExists(atPath: destination.path) {
            let base = (name as NSString).deletingPathExtension
            let ext = (name as NSString).pathExtension
            let candidate = ext.isEmpty ? "\(base)-\(counter)" : "\(base)-\(counter).\(ext)"
            destination = directory.appendingPathComponent(candidate)
            counter += 1
        }
        downloads[ObjectIdentifier(download)] = destination
        completionHandler(destination)
    }

    func downloadDidFinish(_ download: WKDownload) {
        if let url = downloads.removeValue(forKey: ObjectIdentifier(download)) {
            exportItem = ExportItem(url: url)
        }
    }

    func download(_ download: WKDownload, didFailWithError error: Error, resumeData: Data?) {
        downloads.removeValue(forKey: ObjectIdentifier(download))
        errorMessage = "The download failed: \(error.localizedDescription)"
    }
}

// MARK: - WKUIDelegate

extension WebViewStore: WKUIDelegate {
    func webView(
        _ webView: WKWebView,
        createWebViewWith configuration: WKWebViewConfiguration,
        for navigationAction: WKNavigationAction,
        windowFeatures: WKWindowFeatures
    ) -> WKWebView? {
        // The Tanoshi frontend occasionally opens links with target="_blank".
        // Keep http(s) navigation inside this view instead of spawning a child
        // web view that would be invisible.
        if navigationAction.targetFrame == nil,
           let url = navigationAction.request.url,
           let scheme = url.scheme?.lowercased(),
           scheme == "http" || scheme == "https" {
            webView.load(navigationAction.request)
        }
        return nil
    }

    func webView(
        _ webView: WKWebView,
        runJavaScriptAlertPanelWithMessage message: String,
        initiatedByFrame frame: WKFrameInfo,
        completionHandler: @escaping () -> Void
    ) {
        let alert = UIAlertController(title: nil, message: message, preferredStyle: .alert)
        alert.addAction(UIAlertAction(title: "OK", style: .default) { _ in completionHandler() })
        present(alert, fallback: completionHandler)
    }

    func webView(
        _ webView: WKWebView,
        runJavaScriptConfirmPanelWithMessage message: String,
        initiatedByFrame frame: WKFrameInfo,
        completionHandler: @escaping (Bool) -> Void
    ) {
        let alert = UIAlertController(title: nil, message: message, preferredStyle: .alert)
        alert.addAction(UIAlertAction(title: "Cancel", style: .cancel) { _ in completionHandler(false) })
        alert.addAction(UIAlertAction(title: "OK", style: .default) { _ in completionHandler(true) })
        present(alert) { completionHandler(false) }
    }

    func webView(
        _ webView: WKWebView,
        runJavaScriptTextInputPanelWithPrompt prompt: String,
        defaultText: String?,
        initiatedByFrame frame: WKFrameInfo,
        completionHandler: @escaping (String?) -> Void
    ) {
        let alert = UIAlertController(title: nil, message: prompt, preferredStyle: .alert)
        alert.addTextField { field in
            field.text = defaultText
            field.autocapitalizationType = .none
            field.autocorrectionType = .no
        }
        alert.addAction(UIAlertAction(title: "Cancel", style: .cancel) { _ in completionHandler(nil) })
        alert.addAction(UIAlertAction(title: "OK", style: .default) { _ in
            completionHandler(alert.textFields?.first?.text)
        })
        present(alert) { completionHandler(nil) }
    }

    private func present(_ alert: UIAlertController, fallback: (() -> Void)? = nil) {
        guard let presenter = topViewController else {
            fallback?()
            return
        }
        presenter.present(alert, animated: true)
    }

    private var topViewController: UIViewController? {
        guard let window = webView.window else { return nil }
        var controller = window.rootViewController
        while let presented = controller?.presentedViewController {
            controller = presented
        }
        return controller
    }
}

// MARK: - WKScriptMessageHandler

extension WebViewStore: WKScriptMessageHandler {
    func userContentController(
        _ userContentController: WKUserContentController,
        didReceive message: WKScriptMessage
    ) {
        guard let payload = message.body as? [String: Any],
              let operation = payload["op"] as? String else { return }

        switch operation {
        case "saveBackup":
            let name = payload["name"] as? String ?? "tanoshi-backup.json"
            let json = payload["json"] as? String ?? "{}"
            writeExport(name: name, data: Data(json.utf8))
        case "installExtensions":
            // Extension installation happens on the machine running the
            // server; a client cannot add native plugins to it.
            break
        default:
            break
        }
    }
}

// MARK: - Bridge script

extension WebViewStore {
    /// Mirrors the Android `window.TanoshiApp` interface. The backup page uses
    /// it to hand the JSON to the app instead of triggering a browser download,
    /// which WKWebView does not handle well for blob URLs.
    private static let bridgeScript = #"""
    (function () {
      if (window.TanoshiApp) { return; }
      function send(payload) {
        try {
          window.webkit.messageHandlers.yakushi.postMessage(payload);
          return true;
        } catch (error) {
          return false;
        }
      }
      window.TanoshiApp = {
        saveBackup: function (name, json) {
          var sent = send({
            op: "saveBackup",
            name: String(name || "tanoshi-backup.json"),
            json: String(json || "{}")
          });
          return sent ? "OK|this device" : "ERROR|the app bridge is unavailable";
        },
        installExtensions: function (sourcesJson) {
          return send({ op: "installExtensions", json: String(sourcesJson || "[]") });
        }
      };
    })();
    """#
}

/// Breaks the retain cycle between WKUserContentController and the store.
private final class WeakScriptMessageHandler: NSObject, WKScriptMessageHandler {
    weak var target: WKScriptMessageHandler?

    init(target: WKScriptMessageHandler) {
        self.target = target
    }

    func userContentController(
        _ userContentController: WKUserContentController,
        didReceive message: WKScriptMessage
    ) {
        target?.userContentController(userContentController, didReceive: message)
    }
}

import SwiftUI
import UniformTypeIdentifiers
import UIKit

/// Presents the system "Save to Files" picker for a downloaded or exported
/// file. Unlike a share sheet it needs no popover anchor and writes into the
/// user's own Files location.
struct DocumentExporter: UIViewControllerRepresentable {
    let url: URL

    func makeUIViewController(context: Context) -> UIDocumentPickerViewController {
        UIDocumentPickerViewController(forExporting: [url], asCopy: true)
    }

    func updateUIViewController(_ uiViewController: UIDocumentPickerViewController, context: Context) {}
}

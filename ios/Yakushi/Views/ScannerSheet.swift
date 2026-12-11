import AVFoundation
import SwiftUI
import UIKit

/// Full-screen QR scanner. The Android client asks for camera permission on
/// first launch; here the prompt only appears when the user actually taps
/// "Scan QR", which is friendlier and keeps the home screen free of prompts.
struct ScannerSheet: View {
    let onFound: (ServerAddress) -> Void

    @Environment(\.dismiss) private var dismiss
    @State private var status: Status = .requesting
    @State private var message: String?
    @State private var accepted = false

    private enum Status: Equatable {
        case requesting
        case scanning
        case denied
        case unavailable
    }

    var body: some View {
        ZStack {
            Color.black.ignoresSafeArea()

            switch status {
            case .scanning:
                ScannerView(onCode: handle)
                    .ignoresSafeArea()
            case .requesting:
                ProgressView()
                    .tint(.white)
            case .denied:
                permissionMessage
            case .unavailable:
                unavailableMessage
            }

            if status == .scanning {
                viewfinder
                    .allowsHitTesting(false)
            }

            VStack(spacing: 0) {
                topBar
                Spacer()
                instructionCard
            }
        }
        .preferredColorScheme(.dark)
        .task {
            await requestCamera()
        }
    }

    private var topBar: some View {
        HStack {
            Button {
                dismiss()
            } label: {
                Image(systemName: "xmark")
                    .font(.system(size: 16, weight: .semibold))
                    .foregroundStyle(.white)
                    .frame(width: 40, height: 40)
                    .background(.ultraThinMaterial, in: Circle())
            }
            .buttonStyle(.plain)
            .accessibilityLabel("Close scanner")
            Spacer()
        }
        .padding(.horizontal, 16)
        .padding(.top, 8)
    }

    private var viewfinder: some View {
        RoundedRectangle(cornerRadius: 28, style: .continuous)
            .strokeBorder(Color.white.opacity(0.9), lineWidth: 3)
            .background(
                RoundedRectangle(cornerRadius: 28, style: .continuous)
                    .fill(Color.white.opacity(0.03))
            )
            .frame(width: 240, height: 240)
            .shadow(color: .black.opacity(0.35), radius: 12)
            .overlay(alignment: .bottom) {
                Text("Align the QR code inside the frame")
                    .font(.caption)
                    .foregroundStyle(.white.opacity(0.8))
                    .padding(.top, 12)
                    .offset(y: 30)
            }
    }

    private var instructionCard: some View {
        VStack(spacing: 6) {
            Text("Scan the server QR code")
                .font(.headline)
            Text("Yakushi Server shows it in the LAN sharing card.")
                .font(.footnote)
                .foregroundStyle(.white.opacity(0.75))

            if let message {
                Text(message)
                    .font(.footnote.weight(.medium))
                    .foregroundStyle(.orange)
                    .multilineTextAlignment(.center)
                    .padding(.top, 2)
            }
        }
        .foregroundStyle(.white)
        .multilineTextAlignment(.center)
        .padding(.horizontal, 20)
        .padding(.vertical, 14)
        .frame(maxWidth: .infinity)
        .background(.black.opacity(0.45), in: RoundedRectangle(cornerRadius: 18, style: .continuous))
        .padding(.horizontal, 20)
        .padding(.bottom, 24)
    }

    private var permissionMessage: some View {
        VStack(spacing: 14) {
            Image(systemName: "camera.fill")
                .font(.system(size: 36))
                .foregroundStyle(.white.opacity(0.8))
            Text("Camera access is off")
                .font(.headline)
                .foregroundStyle(.white)
            Text("Allow camera access to scan the QR code shown by Yakushi Server.")
                .font(.footnote)
                .foregroundStyle(.white.opacity(0.75))
                .multilineTextAlignment(.center)
            Button("Open Settings") {
                if let url = URL(string: UIApplication.openSettingsURLString) {
                    UIApplication.shared.open(url)
                }
            }
            .buttonStyle(.borderedProminent)
            .tint(.accentColor)
        }
        .padding(32)
    }

    private var unavailableMessage: some View {
        VStack(spacing: 14) {
            Image(systemName: "camera")
                .font(.system(size: 36))
                .foregroundStyle(.white.opacity(0.8))
            Text("No camera available")
                .font(.headline)
                .foregroundStyle(.white)
            Text("Type the server address instead, or use Find on network.")
                .font(.footnote)
                .foregroundStyle(.white.opacity(0.75))
                .multilineTextAlignment(.center)
        }
        .padding(32)
    }

    private func handle(_ code: String) {
        guard !accepted else { return }
        guard let address = ServerAddress.parse(code) else {
            let text = "That code is not a Yakushi server address."
            if message != text {
                message = text
            }
            return
        }
        accepted = true
        onFound(address)
    }

    private func requestCamera() async {
        guard status == .requesting else { return }
        let hasCamera = AVCaptureDevice.default(for: .video) != nil

        switch AVCaptureDevice.authorizationStatus(for: .video) {
        case .authorized:
            status = hasCamera ? .scanning : .unavailable
        case .notDetermined:
            let granted = await requestCameraAccess()
            status = granted ? (hasCamera ? .scanning : .unavailable) : .denied
        case .denied, .restricted:
            status = .denied
        @unknown default:
            status = .denied
        }
    }

    private func requestCameraAccess() async -> Bool {
        await withCheckedContinuation { continuation in
            AVCaptureDevice.requestAccess(for: .video) { granted in
                continuation.resume(returning: granted)
            }
        }
    }
}

// MARK: - Camera preview

struct ScannerView: UIViewControllerRepresentable {
    let onCode: (String) -> Void

    func makeUIViewController(context: Context) -> ScannerViewController {
        let controller = ScannerViewController()
        controller.onCode = onCode
        return controller
    }

    func updateUIViewController(_ uiViewController: ScannerViewController, context: Context) {
        uiViewController.onCode = onCode
    }
}

final class ScannerViewController: UIViewController, AVCaptureMetadataOutputObjectsDelegate {
    var onCode: ((String) -> Void)?

    private let session = AVCaptureSession()
    private let sessionQueue = DispatchQueue(label: "dev.spainclaro.yakushi.scanner")
    private var previewLayer: AVCaptureVideoPreviewLayer?
    private var configured = false
    private var wantsRunning = false
    private var running = false
    private var lastCode: String?
    private var lastCodeDate = Date.distantPast

    override func viewDidLoad() {
        super.viewDidLoad()
        view.backgroundColor = .black
        configure()
    }

    override func viewWillAppear(_ animated: Bool) {
        super.viewWillAppear(animated)
        wantsRunning = true
        startIfNeeded()
    }

    override func viewDidAppear(_ animated: Bool) {
        super.viewDidAppear(animated)
        startIfNeeded()
    }

    override func viewWillDisappear(_ animated: Bool) {
        super.viewWillDisappear(animated)
        wantsRunning = false
        guard running else { return }
        running = false
        sessionQueue.async { [weak self] in
            self?.session.stopRunning()
        }
    }

    override func viewDidLayoutSubviews() {
        super.viewDidLayoutSubviews()
        previewLayer?.frame = view.layer.bounds
    }

    private func configure() {
        guard !configured else { return }
        configured = true

        guard let device = AVCaptureDevice.default(for: .video),
              let input = try? AVCaptureDeviceInput(device: device),
              session.canAddInput(input) else {
            return
        }

        session.beginConfiguration()
        session.sessionPreset = .high
        session.addInput(input)

        let output = AVCaptureMetadataOutput()
        if session.canAddOutput(output) {
            session.addOutput(output)
            output.setMetadataObjectsDelegate(self, queue: .main)
            output.metadataObjectTypes = [.qr, .aztec, .dataMatrix]
        }
        session.commitConfiguration()

        let preview = AVCaptureVideoPreviewLayer(session: session)
        preview.videoGravity = .resizeAspectFill
        preview.frame = view.layer.bounds
        view.layer.addSublayer(preview)
        previewLayer = preview
    }

    private func startIfNeeded() {
        guard wantsRunning, configured, !running else { return }
        running = true
        sessionQueue.async { [weak self] in
            self?.session.startRunning()
        }
    }

    func metadataOutput(
        _ output: AVCaptureMetadataOutput,
        didOutput metadataObjects: [AVMetadataObject],
        from connection: AVCaptureConnection
    ) {
        for object in metadataObjects {
            guard let code = object as? AVMetadataMachineReadableCodeObject,
                  let value = code.stringValue,
                  !value.isEmpty else { continue }

            let now = Date()
            if value == lastCode, now.timeIntervalSince(lastCodeDate) < 1.5 {
                continue
            }
            lastCode = value
            lastCodeDate = now
            onCode?(value)
        }
    }
}

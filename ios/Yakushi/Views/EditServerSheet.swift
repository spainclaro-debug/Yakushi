import SwiftUI

struct EditServerSheet: View {
    let server: ServerAddress
    let onSave: (ServerAddress) -> Void

    @Environment(\.dismiss) private var dismiss
    @State private var text: String
    @State private var errorText: String?

    init(server: ServerAddress, onSave: @escaping (ServerAddress) -> Void) {
        self.server = server
        self.onSave = onSave
        _text = State(initialValue: server.display)
    }

    private var parsed: ServerAddress? {
        ServerAddress.parse(text)
    }

    var body: some View {
        NavigationView {
            Form {
                Section {
                    TextField("host:port", text: $text)
                        .textInputAutocapitalization(.never)
                        .autocorrectionDisabled()
                        .keyboardType(.URL)
                        .submitLabel(.done)
                        .onSubmit(save)
                } header: {
                    Text("Address")
                } footer: {
                    if let errorText {
                        Text(errorText)
                            .foregroundStyle(.red)
                    } else {
                        Text("For example 192.168.1.20:8080 or https://manga.example.com")
                    }
                }
            }
            .navigationTitle("Edit server")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Cancel") { dismiss() }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Save", action: save)
                        .disabled(parsed == nil)
                }
            }
        }
        .navigationViewStyle(StackNavigationViewStyle())
    }

    private func save() {
        guard let address = ServerAddress.parse(text) else {
            errorText = "That address is not valid. Use host:port, for example 192.168.1.20:8080."
            return
        }
        onSave(address)
        dismiss()
    }
}

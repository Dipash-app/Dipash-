import SwiftUI

/// An add-on page's Install button opened Dipash (`InstallLink`): shows what the add-on is and who it talks to, and adds
/// it only when the user says so. Already installed: offers to update it. Same as Android's InstallLinkDialog.
struct InstallLinkSheet: View {
    @EnvironmentObject var app: AppModel
    @Environment(\.dismiss) private var dismiss
    let url: String
    @State private var addon: Addon?
    @State private var error: String?
    @State private var busy = false

    private var installed: Bool { app.addons.contains { $0.url == url } || app.offAddons.contains { $0.url == url } }

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    if let error {
                        Text(error).foregroundStyle(.red)
                    } else if let a = addon {
                        VStack(alignment: .leading, spacing: 6) {
                            Text([a.manifest.name, a.manifest.version.isEmpty ? nil : "v\(a.manifest.version)"].compactMap { $0 }.joined(separator: " · ")).font(.headline)
                            let offers = a.manifest.resources.compactMap { ["stream": "streams", "catalog": "catalogs", "meta": "details", "subtitles": "subtitles"][$0.name] }
                            if !offers.isEmpty { Text("Offers " + offers.joined(separator: ", ")).font(.subheadline) }
                            if let d = a.manifest.description, !d.isEmpty { Text(String(d.prefix(200))).font(.footnote).foregroundStyle(.secondary) }
                        }
                    } else {
                        ProgressView()
                    }
                } footer: {
                    Text("From \(InstallLink.host(url)). Dipash asks it for what it offers each time you open a title; add only add-ons you trust.")
                }
            }
            .navigationTitle(installed ? "Update this add-on?" : "Add this add-on?")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() }.disabled(busy) }
                ToolbarItem(placement: .confirmationAction) {
                    Button(installed ? "Update" : "Add") { Task { await add() } }.disabled(addon == nil || busy)
                }
            }
        }
        .presentationDetents([.medium])
        .task {
            do { addon = try await Addons.fetchManifest(url) } catch { self.error = error.localizedDescription }
        }
    }

    private func add() async {
        busy = true
        let was = installed
        do {
            // Switched off before: back on (it keeps one place in the list), then the fresh manifest.
            if app.offAddons.contains(where: { $0.url == url }) { try await app.setEnabled(url, true) }
            let a = try await app.install(url)
            dismiss()
            try? await Task.sleep(nanoseconds: 500_000_000) // let the sheet go before the note shows
            app.alert = "\(was ? "Updated" : "Added") \(a.manifest.name). It's last in Settings → Add-ons; move it up there if you like."
        } catch {
            self.error = error.localizedDescription
            busy = false
        }
    }
}

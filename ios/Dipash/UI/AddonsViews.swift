import SwiftUI

/// Add-on management, like Android's feature/addons/Addons.kt: install from a pasted address, then each add-on
/// with its logo, version, host (never the full address: it can hold keys), description and what it serves,
/// an on/off switch, reordering and removal with a confirmation.
struct AddonsView: View {
    @EnvironmentObject var app: AppModel
    @State private var input = ""
    @State private var busy = false
    @State private var message: String?
    @State private var failed = false
    @State private var confirmRemove: AddonEntry?
    @State private var toggling: String?

    /// One row: an add-on that is on, or one switched off (its manifest may be unknown if it came from another device).
    struct AddonEntry: Identifiable, Hashable {
        let url: String
        let manifest: AddonManifest?
        let enabled: Bool
        var id: String { url }
        var name: String { manifest?.name ?? (URL(string: url)?.host ?? "Add-on") }
    }

    private var entries: [AddonEntry] {
        app.addons.map { AddonEntry(url: $0.url, manifest: $0.manifest, enabled: true) }
            + app.addonsOff.map { u in AddonEntry(url: u, manifest: app.offAddons.first(where: { $0.url == u })?.manifest, enabled: false) }
    }

    var body: some View {
        Form {
            Section {
                TextField("https://…/manifest.json", text: $input)
                    .textInputAutocapitalization(.never).autocorrectionDisabled().keyboardType(.URL)
                    .onSubmit { Task { await install() } }
                HStack {
                    Button("Paste") { if let s = UIPasteboard.general.string { input = s } }
                    Spacer()
                    Button { Task { await install() } } label: { busy ? AnyView(ProgressView()) : AnyView(Text("Install").bold()) }
                        .disabled(input.trimmingCharacters(in: .whitespaces).isEmpty || busy)
                }
                .buttonStyle(.borderless)
                if let m = message { Text(m).font(.footnote).foregroundStyle(failed ? Color.red : Theme.gold) }
            } header: { Text("Install an add-on") } footer: {
                Text("Paste the manifest URL of any Stremio-compatible add-on (the same ones Stremio and Nuvio use). stremio:// links work too. Install only add-ons you trust, for content you have the right to watch. Dipash doesn't include or recommend any. Add-on links can contain your keys, so they're only stored on this device.")
            }

            Section {
                if entries.isEmpty { Text("No add-ons yet.").foregroundStyle(Theme.secondary) }
                let list = entries
                ForEach(Array(list.enumerated()), id: \.element.id) { i, e in
                    row(e, canUp: e.enabled && i > 0, canDown: e.enabled && i + 1 < app.addons.count)
                }
            } header: { Text(entries.isEmpty ? "Installed" : "Installed · \(entries.count)") } footer: {
                if !entries.isEmpty { Text("Order matters: earlier add-ons are asked first. Switched-off add-ons are kept but not asked for anything.") }
            }
        }
        .scrollContentBackground(.hidden)
        .background(Theme.background)
        .navigationTitle("Add-ons")
        .navigationBarTitleDisplayMode(.inline)
        .alert(confirmRemove.map { "Remove \($0.name)?" } ?? "", isPresented: Binding(get: { confirmRemove != nil }, set: { if !$0 { confirmRemove = nil } })) {
            Button("Remove", role: .destructive) { if let e = confirmRemove { remove(e) }; confirmRemove = nil }
            Button("Cancel", role: .cancel) { confirmRemove = nil }
        } message: { Text("Its streams won't appear any more. You can install it again later.") }
    }

    private func row(_ e: AddonEntry, canUp: Bool, canDown: Bool) -> some View {
        let m = e.manifest
        return VStack(alignment: .leading, spacing: 6) {
            HStack(spacing: 12) {
                Artwork(url: m?.logo, fallback: String(e.name.prefix(1)), contentMode: .fit)
                    .frame(width: 40, height: 40)
                    .clipShape(RoundedRectangle(cornerRadius: 8, style: .continuous))
                VStack(alignment: .leading, spacing: 2) {
                    Text(e.name).font(.body.weight(.semibold)).foregroundStyle(e.enabled ? Theme.text : Theme.secondary).lineLimit(1)
                    Text(subtitle(e)).font(.caption).foregroundStyle(Theme.secondary).lineLimit(1)
                }
                Spacer(minLength: 4)
                if toggling == e.url { ProgressView() }
                Toggle("On", isOn: Binding(get: { e.enabled }, set: { on in Task { await setEnabled(e, on) } }))
                    .labelsHidden()
                    .disabled(toggling != nil)
            }
            if let d = m?.description, !d.isEmpty {
                Text(d).font(.footnote).foregroundStyle(Theme.secondary).lineLimit(2)
            }
            HStack(spacing: 14) {
                Text(resources(m)).font(.caption.weight(.medium)).foregroundStyle(Theme.gold).lineLimit(1)
                Spacer()
                Button { move(e, -1) } label: { Image(systemName: "chevron.up") }
                    .disabled(!canUp).accessibilityLabel("Move up")
                Button { move(e, 1) } label: { Image(systemName: "chevron.down") }
                    .disabled(!canDown).accessibilityLabel("Move down")
                Button(role: .destructive) { confirmRemove = e } label: { Image(systemName: "trash") }
                    .foregroundStyle(.red).accessibilityLabel("Remove")
            }
            .buttonStyle(.borderless)
            .font(.subheadline)
        }
        .padding(.vertical, 4)
    }

    private func subtitle(_ e: AddonEntry) -> String {
        let version = e.manifest.flatMap { $0.version.isEmpty ? nil : "v\($0.version)" }
        let host = URL(string: e.url)?.host
        var parts = [version, host].compactMap { $0 }
        if !e.enabled { parts.append("Off") }
        return parts.joined(separator: " · ")
    }

    private static let resourceLabels = ["stream": "Streams", "catalog": "Catalogs", "meta": "Details", "subtitles": "Subtitles"]

    private func resources(_ m: AddonManifest?) -> String {
        guard let m = m else { return "Turn on to load its details" }
        var seen = Set<String>()
        let labels = m.resources.compactMap { AddonsView.resourceLabels[$0.name] }.filter { seen.insert($0).inserted }
        return labels.isEmpty ? "No supported resources" : labels.joined(separator: " · ")
    }

    private func move(_ e: AddonEntry, _ by: Int) {
        guard let i = app.addons.firstIndex(where: { $0.url == e.url }) else { return }
        let j = i + by
        guard j >= 0, j < app.addons.count else { return }
        // move(fromOffsets:toOffset:) inserts before the target offset, so moving down needs one more.
        app.move(from: IndexSet(integer: i), to: by > 0 ? j + 1 : j)
    }

    private func remove(_ e: AddonEntry) {
        if e.enabled, let a = app.addons.first(where: { $0.url == e.url }) { app.remove(a) } else { app.removeOff(e.url) }
        message = "Removed \(e.name)"
        failed = false
    }

    private func setEnabled(_ e: AddonEntry, _ on: Bool) async {
        guard on != e.enabled else { return }
        toggling = e.url
        defer { toggling = nil }
        do {
            try await app.setEnabled(e.url, on)
        } catch {
            message = "Couldn't turn on \(e.name): \(error.localizedDescription)"
            failed = true
        }
    }

    private func install() async {
        let text = input.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !text.isEmpty, !busy else { return }
        busy = true
        defer { busy = false }
        do {
            let a = try await app.install(text)
            // Installing an add-on that was switched off turns it on.
            if app.addonsOff.contains(a.url) { try? await app.setEnabled(a.url, true) }
            message = "Installed \(a.manifest.name)"
            failed = false
            input = ""
        } catch {
            message = error.localizedDescription
            failed = true
        }
    }
}

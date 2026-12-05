import SwiftUI

struct SettingsView: View {
    @EnvironmentObject var app: AppModel

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    NavigationLink { AddonsView() } label: {
                        row("puzzlepiece.extension.fill", "Add-ons", app.addons.isEmpty ? "None yet: add one to play" : "\(app.addons.count) installed")
                    }
                } header: { Text("Streams") }

                Section {
                    NavigationLink { TorBoxView() } label: { row("bolt.fill", "TorBox", app.torBoxConnected ? "Connected" : "Not connected") }
                    NavigationLink { RealDebridView() } label: { row("arrow.down.circle.fill", "Real-Debrid", app.realDebridConnected ? "Connected" : "Not connected") }
                } header: { Text("Services") } footer: {
                    Text("One-tap Play picks TorBox 1080p first, then TorBox 720p, then Real-Debrid 1080p and 720p. Never REMUX, 4K or files over 10 GB.")
                }

                Section {
                    LabeledContent("Version", value: Bundle.main.object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String ?? "–")
                    Text("Your library, add-ons and keys stay on this iPhone. Keys are kept in the Keychain and never leave the device except to sign in to their own service.")
                        .font(.footnote).foregroundStyle(Theme.secondary)
                } header: { Text("About Dipash") }
            }
            .scrollContentBackground(.hidden)
            .background(Theme.background)
            .navigationTitle("Settings")
        }
    }

    private func row(_ icon: String, _ title: String, _ value: String) -> some View {
        HStack {
            Image(systemName: icon).foregroundStyle(Theme.gold).frame(width: 26)
            Text(title)
            Spacer()
            Text(value).foregroundStyle(Theme.secondary).font(.subheadline)
        }
    }
}

struct AddonsView: View {
    @EnvironmentObject var app: AppModel
    @State private var input = ""
    @State private var busy = false
    @State private var message: String?

    var body: some View {
        Form {
            Section {
                TextField("https://…/manifest.json", text: $input)
                    .textInputAutocapitalization(.never).autocorrectionDisabled().keyboardType(.URL)
                HStack {
                    Button("Paste") { if let s = UIPasteboard.general.string { input = s } }
                    Spacer()
                    Button { Task { await install() } } label: { busy ? AnyView(ProgressView()) : AnyView(Text("Install").bold()) }
                        .disabled(input.trimmingCharacters(in: .whitespaces).isEmpty || busy)
                }
                if let m = message { Text(m).font(.footnote).foregroundStyle(Theme.secondary) }
            } header: { Text("Add an add-on") } footer: {
                Text("Paste the add-on's address (it ends in manifest.json). Your add-on links can contain your keys, so they are only stored on this iPhone.")
            }

            Section {
                if app.addons.isEmpty { Text("No add-ons yet").foregroundStyle(Theme.secondary) }
                ForEach(app.addons) { a in
                    VStack(alignment: .leading, spacing: 3) {
                        Text(a.manifest.name).font(.body.weight(.semibold))
                        Text([a.manifest.version.isEmpty ? nil : "v\(a.manifest.version)", a.manifest.resources.map { $0.name }.joined(separator: ", ")]
                                .compactMap { $0 }.joined(separator: " · "))
                            .font(.caption).foregroundStyle(Theme.secondary)
                    }
                }
                .onDelete { idx in idx.map { app.addons[$0] }.forEach { app.remove($0) } }
                .onMove { app.move(from: $0, to: $1) }
            } header: { Text("Installed") } footer: {
                if !app.addons.isEmpty { Text("Swipe left to remove. Order matters: earlier add-ons win ties.") }
            }
        }
        .scrollContentBackground(.hidden)
        .background(Theme.background)
        .navigationTitle("Add-ons")
        .toolbar { if !app.addons.isEmpty { EditButton() } }
    }

    private func install() async {
        busy = true
        defer { busy = false }
        do {
            let a = try await app.install(input)
            message = "Installed \(a.manifest.name)"
            input = ""
        } catch {
            message = error.localizedDescription
        }
    }
}

/// Shared sign-in screen for a service that takes a pasted key.
struct KeySignInView: View {
    let service: String
    let keyLabel: String
    let help: String
    let link: URL
    let connected: Bool
    let connect: @MainActor (String) async throws -> DebridUser
    let loadUser: @MainActor () async throws -> DebridUser
    let signOut: @MainActor () -> Void

    @State private var key = ""
    @State private var busy = false
    @State private var message: String?
    @State private var user: DebridUser?

    var body: some View {
        Form {
            if connected {
                Section {
                    if let u = user {
                        LabeledContent("Account", value: u.name)
                        LabeledContent("Plan", value: u.plan ?? (u.premium ? "Premium" : "Free"))
                        if let e = u.expires { LabeledContent("Until", value: e) }
                    } else {
                        HStack { ProgressView(); Text("Checking…").foregroundStyle(Theme.secondary) }
                    }
                    Button("Sign out", role: .destructive) { signOut(); user = nil }
                } header: { Text("Connected") }
            } else {
                Section {
                    SecureField(keyLabel, text: $key).textInputAutocapitalization(.never).autocorrectionDisabled()
                    HStack {
                        Button("Paste") { if let s = UIPasteboard.general.string { key = s } }
                        Spacer()
                        Button { Task { await doConnect() } } label: { busy ? AnyView(ProgressView()) : AnyView(Text("Connect").bold()) }
                            .disabled(key.isEmpty || busy)
                    }
                    if let m = message { Text(m).font(.footnote).foregroundStyle(.red) }
                } header: { Text("Sign in") } footer: {
                    VStack(alignment: .leading, spacing: 6) {
                        Text(help)
                        Link("Open \(link.host ?? service)", destination: link)
                    }
                }
            }
        }
        .scrollContentBackground(.hidden)
        .background(Theme.background)
        .navigationTitle(service)
        .task(id: connected) { if connected { user = try? await loadUser() } }
    }

    private func doConnect() async {
        busy = true
        defer { busy = false }
        do {
            user = try await connect(key)
            key = ""
            message = nil
        } catch {
            message = error.localizedDescription
        }
    }
}

struct TorBoxView: View {
    @EnvironmentObject var app: AppModel
    var body: some View {
        KeySignInView(
            service: "TorBox", keyLabel: "API key",
            help: "Find your API key on torbox.app under Settings. It is checked with TorBox, then stored in this iPhone's Keychain.",
            link: URL(string: "https://torbox.app/settings")!,
            connected: app.torBoxConnected,
            connect: { k in let u = try await app.torBox.connect(k); app.refreshAccounts(); return u },
            loadUser: { try await app.torBox.user() },
            signOut: { app.torBox.signOut(); app.refreshAccounts() }
        )
    }
}

struct RealDebridView: View {
    @EnvironmentObject var app: AppModel
    var body: some View {
        KeySignInView(
            service: "Real-Debrid", keyLabel: "API token",
            help: "Your private API token is on real-debrid.com/apitoken (signed in). It is checked with Real-Debrid, then stored in this iPhone's Keychain.",
            link: URL(string: "https://real-debrid.com/apitoken")!,
            connected: app.realDebridConnected,
            connect: { k in let u = try await app.realDebrid.connect(k); app.refreshAccounts(); return u },
            loadUser: { try await app.realDebrid.user() },
            signOut: { app.realDebrid.signOut(); app.refreshAccounts() }
        )
    }
}

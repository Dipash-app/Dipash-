import SwiftUI

/// Real-Debrid, like Android's feature/debrid/RealDebridScreen.kt: sign in with a device code (Real-Debrid's
/// documented flow for open-source apps, so the password never reaches Dipash) or an API token, then the account:
/// plan, expiry, fidelity points and how it was signed in. Tokens are kept in the Keychain.
struct RealDebridView: View {
    @EnvironmentObject var app: AppModel
    @Environment(\.openURL) private var openURL
    @State private var code: RealDebrid.DeviceCode?
    @State private var busy = false
    @State private var error: String?
    @State private var user: DebridUser?
    @State private var token = ""
    @State private var copied = false

    var body: some View {
        Form {
            if app.realDebridConnected { account } else { signIn }
            Section { EmptyView() } footer: {
                Text("Real-Debrid works on links and torrents you give it, through your add-ons. Streams that aren't cached on Real-Debrid yet have to be fetched first, which can take minutes. Follow Real-Debrid's terms and only play content you're allowed to.")
            }
        }
        .scrollContentBackground(.hidden)
        .background(Theme.background)
        .navigationTitle("Real-Debrid")
        .navigationBarTitleDisplayMode(.inline)
        .task(id: app.realDebridConnected) { if app.realDebridConnected { await loadUser() } }
        .task(id: code?.deviceCode) { await poll() }
    }

    // ---------- Signed in ----------

    private var account: some View {
        Section {
            VStack(alignment: .leading, spacing: 4) {
                Text(user?.name ?? "Connected").font(.headline).foregroundStyle(Theme.text)
                if let u = user {
                    Text(u.premium ? "Premium" + (u.expires.map { " · until \($0)" } ?? "") : "Free account: most streams need premium")
                        .font(.footnote).foregroundStyle(u.premium ? Theme.secondary : Color.red)
                    if let p = u.points { Text("\(p) fidelity points").font(.footnote).foregroundStyle(Theme.secondary) }
                } else if error == nil {
                    HStack(spacing: 8) { ProgressView(); Text("Checking…").font(.footnote).foregroundStyle(Theme.secondary) }
                }
                Text(app.realDebrid.signedInWithToken ? "Signed in with an API token" : "Signed in with a device code")
                    .font(.caption).foregroundStyle(Theme.secondary).padding(.top, 4)
                if let e = error {
                    Text(e).font(.footnote).foregroundStyle(.red).padding(.top, 4)
                    Button("Try again") { Task { await loadUser() } }.font(.footnote).padding(.top, 2)
                }
            }
            .padding(.vertical, 4)
            Button("Sign out", role: .destructive) {
                app.realDebrid.signOut()
                user = nil
                error = nil
                app.refreshAccounts()
            }
        } header: { Text("Account") }
    }

    // ---------- Signing in ----------

    @ViewBuilder private var signIn: some View {
        Section {
            Text("Connect your own Real-Debrid account to play torrent streams from your add-ons. Dipash never sees your password.")
                .font(.subheadline).foregroundStyle(Theme.secondary)
            if let c = code {
                VStack(alignment: .leading, spacing: 6) {
                    Text("1. Open \(c.verificationUrl.replacingOccurrences(of: "https://", with: ""))")
                    Text("2. Enter this code:")
                    Text(c.userCode)
                        .font(.system(size: 34, weight: .semibold, design: .monospaced))
                        .tracking(4)
                        .foregroundStyle(Theme.gold)
                        .textSelection(.enabled)
                        .padding(.vertical, 6)
                    HStack(spacing: 10) {
                        Button("Open website") { if let u = URL(string: c.verificationUrl) { openURL(u) } }
                            .buttonStyle(.borderedProminent).tint(Theme.gold).foregroundStyle(Theme.onGold)
                        Button(copied ? "Copied" : "Copy code") { UIPasteboard.general.string = c.userCode; copied = true }
                            .buttonStyle(.bordered)
                    }
                }
                .padding(.vertical, 4)
                HStack(spacing: 10) {
                    ProgressView()
                    Text("Waiting for approval…").font(.footnote).foregroundStyle(Theme.secondary)
                    Spacer()
                    Button("Cancel") { code = nil; copied = false }.buttonStyle(.borderless)
                }
            } else if busy {
                ProgressView()
            } else {
                Button("Sign in with Real-Debrid") { Task { await start() } }
            }
            if let e = error { Text(e).font(.footnote).foregroundStyle(.red) }
        } header: { Text("Sign in") }

        if code == nil {
            Section {
                SecureField("API token", text: $token).textInputAutocapitalization(.never).autocorrectionDisabled()
                HStack {
                    Button("Paste") { if let s = UIPasteboard.general.string { token = s } }
                    Spacer()
                    Button("Save token") { Task { await useToken() } }
                        .disabled(token.trimmingCharacters(in: .whitespaces).isEmpty || busy)
                }
                .buttonStyle(.borderless)
            } header: { Text("Or use an API token") } footer: {
                Text("Find it at real-debrid.com/apitoken. It's checked with Real-Debrid, then stored in this device's Keychain.")
            }
        }
    }

    private func start() async {
        busy = true
        error = nil
        defer { busy = false }
        do {
            code = try await app.realDebrid.startDeviceLogin()
            copied = false
        } catch {
            self.error = error.localizedDescription
        }
    }

    /// Asks every few seconds whether the code was approved, until it expires or is cancelled.
    private func poll() async {
        guard let c = code else { return }
        while !Task.isCancelled, code?.deviceCode == c.deviceCode {
            try? await Task.sleep(nanoseconds: UInt64(c.interval) * 1_000_000_000)
            if Task.isCancelled || code?.deviceCode != c.deviceCode { return }
            do {
                if try await app.realDebrid.checkDeviceLogin(c) {
                    code = nil
                    app.refreshAccounts()
                    return
                }
            } catch {
                if code?.deviceCode == c.deviceCode { code = nil; self.error = error.localizedDescription }
                return
            }
        }
    }

    private func useToken() async {
        busy = true
        error = nil
        defer { busy = false }
        do {
            user = try await app.realDebrid.connect(token)
            token = ""
            app.refreshAccounts()
        } catch {
            self.error = error.localizedDescription
        }
    }

    private func loadUser() async {
        error = nil
        do { user = try await app.realDebrid.user() } catch {
            if !(error is CancellationError) { self.error = error.localizedDescription }
            app.refreshAccounts()
        }
    }
}

/// "Use for torrents": which connected debrid service plays torrents when two or more are connected
/// (Android Settings `preferredDebrid`). One-tap Play and the ⚡ ready-now check follow it.
struct UseForTorrentsSection: View {
    @EnvironmentObject var app: AppModel

    private var connected: [String] { DebridChoice.menuOrder.filter { app.connectedDebrid.contains($0) } }
    private var chosen: String { DebridChoice.active(preferred: app.settings.preferredDebrid, connected: app.connectedDebrid) ?? "" }

    var body: some View {
        if connected.count >= 2 {
            Section {
                Picker("Use for torrents", selection: Binding(get: { chosen }, set: { app.settings.preferredDebrid = $0.lowercased() })) {
                    ForEach(connected, id: \.self) { tag in Text(StreamInfo.debridName(tag) ?? tag).tag(tag) }
                }
            } footer: {
                Text("Torrents that no add-on has labelled with a service go through this one.")
            }
        }
    }
}

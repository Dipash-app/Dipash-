import SwiftUI
import AppKit
import UniformTypeIdentifiers

// Set up and Settings on the Mac. Keys are checked with each service and kept in the Keychain by the same Core
// classes the iPhone uses (AppModel.torBox, .realDebrid, .allDebrid, .premiumize); they are never shown or logged.
// Add-on addresses can hold their own keys, so only add-on names are shown.

/// Set up: bring everything from a backup or from the iPhone, or start by hand.
struct MacSetupView: View {
    @EnvironmentObject var app: AppModel
    @State private var importing = false
    @State private var restoring = false
    @State private var restoreNote: String?
    @State private var receiving = false

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 22) {
                Text("Set up Dipash on this Mac").font(Theme.display(34)).foregroundStyle(Theme.text)
                Text("Bring your add-ons, accounts and watch history over from your iPhone, iPad or Android, or start by hand.")
                    .font(Theme.ui(14)).foregroundStyle(Theme.secondary)
                card(icon: "iphone.and.arrow.forward", title: "Receive your setup from your iPhone or iPad",
                     text: "On your iPhone or iPad, open Dipash → Settings → Sync & backup → Send my setup to another device, and choose this Mac. Add-ons, accounts and your library arrive encrypted over your Wi-Fi.") {
                    Button("Receive setup…") { receiving = true }
                }
                card(icon: "doc.badge.arrow.up", title: "Import a backup file",
                     text: "A backup made by Dipash on iPhone, iPad or Android (Settings → Sync & backup → Back up). Keys are never in backups: connect your debrid service below afterwards.") {
                    HStack(spacing: 12) {
                        Button(restoring ? "Importing…" : "Choose a backup…") { importing = true }.disabled(restoring)
                        if restoring { ProgressView().controlSize(.small) }
                    }
                    if let n = restoreNote { Text(n).font(Theme.ui(13)).foregroundStyle(Theme.secondary) }
                }
                card(icon: "puzzlepiece.extension", title: "Add-ons", text: "Dipash finds streams through add-ons. Add one by its link.") {
                    MacAddonsSection()
                }
                card(icon: "bolt.horizontal.circle", title: "Debrid service", text: "Turns torrents into links that play at once. Connect the one you use.") {
                    MacAccountsSection()
                }
            }
            .padding(32)
            .frame(maxWidth: 820, alignment: .leading)
            .frame(maxWidth: .infinity, alignment: .leading)
        }
        .background(Theme.background)
        .fileImporter(isPresented: $importing, allowedContentTypes: [.json]) { result in
            guard case .success(let url) = result else { return }
            restoring = true
            restoreNote = nil
            Task {
                let note = await app.restore(from: url)
                restoring = false
                restoreNote = note
            }
        }
        .sheet(isPresented: $receiving) { MacReceiveSetupView(connect: app.connect) }
    }

    private func card<Content: View>(icon: String, title: String, text: String, @ViewBuilder content: () -> Content) -> some View {
        HStack(alignment: .top, spacing: 16) {
            Image(systemName: icon).font(.system(size: 22)).foregroundStyle(Theme.gold).frame(width: 30)
            VStack(alignment: .leading, spacing: 10) {
                Text(title).font(Theme.ui(16, .bold)).foregroundStyle(Theme.text)
                Text(text).font(Theme.ui(13)).foregroundStyle(Theme.secondary).fixedSize(horizontal: false, vertical: true)
                content()
            }
            Spacer(minLength: 0)
        }
        .padding(18)
        .background(Theme.surface, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
    }
}

/// Installed add-ons by name, and adding one by its link.
struct MacAddonsSection: View {
    @EnvironmentObject var app: AppModel
    @State private var link = ""
    @State private var busy = false
    @State private var error: String?

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            ForEach(app.addons) { a in
                HStack {
                    Text(a.manifest.name).font(Theme.ui(13, .semibold)).foregroundStyle(Theme.text)
                    if let d = a.manifest.description, !d.isEmpty { Text(d).font(Theme.ui(12)).foregroundStyle(Theme.secondary).lineLimit(1) }
                    Spacer()
                    Button("Remove", role: .destructive) { app.remove(a) }.controlSize(.small)
                }
            }
            HStack(spacing: 10) {
                SecureField("Add-on link (https://… or stremio://…)", text: $link)
                    .textFieldStyle(.roundedBorder)
                    .onSubmit { Task { await add() } }
                Button(busy ? "Adding…" : "Add") { Task { await add() } }
                    .disabled(busy || link.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
            }
            Text("The link is hidden as you type because some add-on links carry your keys.").font(Theme.ui(11)).foregroundStyle(Theme.secondary)
            if let e = error { Text(e).font(Theme.ui(12)).foregroundStyle(.red) }
        }
    }

    private func add() async {
        let l = link.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !l.isEmpty, !busy else { return }
        busy = true
        error = nil
        defer { busy = false }
        do {
            _ = try await app.install(l)
            link = ""
        } catch {
            self.error = error.localizedDescription
        }
    }
}

/// The four debrid services Core supports.
enum MacDebridKind: String, CaseIterable, Identifiable {
    case torBox, realDebrid, allDebrid, premiumize
    var id: String { rawValue }

    var name: String {
        switch self {
        case .torBox: return "TorBox"
        case .realDebrid: return "Real-Debrid"
        case .allDebrid: return "AllDebrid"
        case .premiumize: return "Premiumize"
        }
    }

    var keyLabel: String { self == .realDebrid ? "API token" : "API key" }

    var help: String {
        switch self {
        case .torBox: return "Your API key is on torbox.app under Settings."
        case .realDebrid: return "Your API token is at real-debrid.com/apitoken (signed in)."
        case .allDebrid: return "Create an API key on alldebrid.com under API keys."
        case .premiumize: return "Your API key is on premiumize.me/account (signed in)."
        }
    }

    @MainActor func connected(_ app: AppModel) -> Bool {
        switch self {
        case .torBox: return app.torBoxConnected
        case .realDebrid: return app.realDebridConnected
        case .allDebrid: return app.allDebridConnected
        case .premiumize: return app.premiumizeConnected
        }
    }

    @MainActor func connect(_ app: AppModel, _ key: String) async throws -> DebridUser {
        switch self {
        case .torBox: return try await app.torBox.connect(key)
        case .realDebrid: return try await app.realDebrid.connect(key)
        case .allDebrid: return try await app.allDebrid.connect(key)
        case .premiumize: return try await app.premiumize.connect(key)
        }
    }

    @MainActor func user(_ app: AppModel) async throws -> DebridUser {
        switch self {
        case .torBox: return try await app.torBox.user()
        case .realDebrid: return try await app.realDebrid.user()
        case .allDebrid: return try await app.allDebrid.user()
        case .premiumize: return try await app.premiumize.user()
        }
    }

    @MainActor func signOut(_ app: AppModel) {
        switch self {
        case .torBox: app.torBox.signOut()
        case .realDebrid: app.realDebrid.signOut()
        case .allDebrid: app.allDebrid.signOut()
        case .premiumize: app.premiumize.signOut()
        }
    }
}

struct MacAccountsSection: View {
    @EnvironmentObject var app: AppModel
    @State private var open: MacDebridKind?

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            ForEach(MacDebridKind.allCases) { k in
                HStack {
                    Text(k.name).font(Theme.ui(13, .semibold)).foregroundStyle(Theme.text).frame(width: 110, alignment: .leading)
                    if k.connected(app) {
                        Label("Connected", systemImage: "checkmark.circle.fill").font(Theme.ui(12)).foregroundStyle(.green)
                    } else {
                        Text("Not connected").font(Theme.ui(12)).foregroundStyle(Theme.secondary)
                    }
                    Spacer()
                    Button(k.connected(app) ? "Account…" : "Connect…") { open = k }.controlSize(.small)
                }
            }
        }
        .sheet(item: $open) { MacDebridAccountView(kind: $0).environmentObject(app) }
    }
}

/// One debrid account: connected (account, Disconnect) or signing in (a code in the browser, or the key).
struct MacDebridAccountView: View {
    @EnvironmentObject var app: AppModel
    @Environment(\.dismiss) private var dismiss
    let kind: MacDebridKind

    @State private var key = ""
    @State private var busy = false
    @State private var error: String?
    @State private var user: DebridUser?
    @State private var rdCode: RealDebrid.DeviceCode?
    @State private var adPin: AllDebrid.Pin?

    private var connected: Bool { kind.connected(app) }

    var body: some View {
        VStack(alignment: .leading, spacing: 18) {
            Text(kind.name).font(Theme.display(30)).foregroundStyle(Theme.text)
            if connected { account } else { signIn }
            if let e = error { Text(e).font(Theme.ui(13)).foregroundStyle(.red) }
            Text("\(kind.name) works on links and torrents you give it, through your add-ons. Follow its terms and only play content you're allowed to.")
                .font(Theme.ui(11)).foregroundStyle(Theme.secondary)
            HStack { Spacer(); Button("Done") { dismiss() }.keyboardShortcut(.defaultAction) }
        }
        .padding(28)
        .frame(width: 520)
        .background(Theme.background)
        .task(id: connected) { if connected { await loadUser() } else { user = nil } }
        .task(id: rdCode?.deviceCode) { await pollRealDebrid() }
        .task(id: adPin?.check) { await pollAllDebrid() }
    }

    private var account: some View {
        VStack(alignment: .leading, spacing: 10) {
            Label("Connected", systemImage: "checkmark.circle.fill").foregroundStyle(.green)
            if let u = user {
                Text(u.name).font(Theme.ui(15, .bold)).foregroundStyle(Theme.text)
                Text(u.premium ? "Premium" + (u.expires.map { " · until \($0)" } ?? "") : "Free account: most streams need premium")
                    .font(Theme.ui(13)).foregroundStyle(u.premium ? Theme.secondary : Color.red)
            } else if error == nil {
                HStack(spacing: 8) { ProgressView().controlSize(.small); Text("Checking…").foregroundStyle(Theme.secondary) }
            }
            HStack(spacing: 12) {
                if error != nil { Button("Check again") { Task { await loadUser() } } }
                Button("Disconnect", role: .destructive) {
                    kind.signOut(app)
                    user = nil
                    error = nil
                    app.refreshAccounts()
                }
            }
        }
    }

    @ViewBuilder private var signIn: some View {
        if let c = rdCode {
            codeView(link: c.verificationUrl, code: c.userCode) { rdCode = nil }
        } else if let p = adPin {
            codeView(link: p.userUrl.absoluteString, code: p.pin) { adPin = nil }
        } else {
            VStack(alignment: .leading, spacing: 12) {
                if kind == .realDebrid || kind == .allDebrid {
                    Text("Easiest: sign in with a code in your browser. Dipash never sees your password.").font(Theme.ui(13)).foregroundStyle(Theme.secondary)
                    Button(kind == .realDebrid ? "Sign in with a code" : "Sign in with a PIN") { Task { await startCode() } }.disabled(busy)
                    Text("Or enter your \(kind.keyLabel)").font(Theme.ui(14, .semibold)).foregroundStyle(Theme.text).padding(.top, 6)
                }
                Text("\(kind.help) It's checked with \(kind.name), then kept in this Mac's Keychain.").font(Theme.ui(13)).foregroundStyle(Theme.secondary)
                SecureField(kind.keyLabel, text: $key)
                    .textFieldStyle(.roundedBorder)
                    .onSubmit { Task { await useKey() } }
                Button(busy ? "Checking…" : "Connect") { Task { await useKey() } }
                    .disabled(key.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty || busy)
            }
        }
    }

    private func codeView(link: String, code: String, cancel: @escaping () -> Void) -> some View {
        VStack(alignment: .leading, spacing: 12) {
            Text("Go to \(link.replacingOccurrences(of: "https://", with: "")) and enter this code:").font(Theme.ui(14)).foregroundStyle(Theme.text)
            Text(code).font(.system(size: 40, weight: .bold, design: .monospaced)).foregroundStyle(Theme.gold).textSelection(.enabled)
            HStack(spacing: 12) {
                if let url = URL(string: link), url.scheme == "https" { Button("Open in browser") { NSWorkspace.shared.open(url) } }
                Text("Waiting for approval…").font(Theme.ui(13)).foregroundStyle(Theme.secondary)
                Button("Cancel") { cancel() }
            }
        }
    }

    private func startCode() async {
        busy = true
        error = nil
        defer { busy = false }
        do {
            switch kind {
            case .realDebrid: rdCode = try await app.realDebrid.startDeviceLogin()
            case .allDebrid: adPin = try await app.allDebrid.startPin()
            default: break
            }
        } catch {
            self.error = error.localizedDescription
        }
    }

    /// Real-Debrid: asked at the interval it gives, only while the code shows.
    private func pollRealDebrid() async {
        guard let c = rdCode else { return }
        while !Task.isCancelled, rdCode?.deviceCode == c.deviceCode {
            try? await Task.sleep(nanoseconds: UInt64(max(1, c.interval)) * 1_000_000_000)
            if Task.isCancelled || rdCode?.deviceCode != c.deviceCode { return }
            do {
                if try await app.realDebrid.checkDeviceLogin(c) { rdCode = nil; app.refreshAccounts(); return }
            } catch {
                if rdCode?.deviceCode == c.deviceCode { rdCode = nil; self.error = error.localizedDescription }
                return
            }
        }
    }

    /// AllDebrid: every five seconds while the PIN shows, until it expires.
    private func pollAllDebrid() async {
        guard let p = adPin else { return }
        let until = Date().addingTimeInterval(TimeInterval(max(60, p.expiresIn)))
        while !Task.isCancelled, adPin?.check == p.check, Date() < until {
            try? await Task.sleep(nanoseconds: 5_000_000_000)
            if Task.isCancelled || adPin?.check != p.check { return }
            do {
                if try await app.allDebrid.checkPin(p) { adPin = nil; app.refreshAccounts(); return }
            } catch { self.error = error.localizedDescription; adPin = nil; return }
        }
        if adPin?.check == p.check { adPin = nil; error = "The code expired. Start again." }
    }

    private func useKey() async {
        let k = key.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !k.isEmpty, !busy else { return }
        busy = true
        error = nil
        defer { busy = false }
        do {
            user = try await kind.connect(app, k)
            key = ""
            app.refreshAccounts()
        } catch {
            self.error = error.localizedDescription
        }
    }

    private func loadUser() async {
        error = nil
        do { user = try await kind.user(app) } catch {
            if !(error is CancellationError) { self.error = error.localizedDescription }
            app.refreshAccounts()
        }
    }
}

/// Receiving Send my setup: this Mac shows a code; the phone types it and sends everything (Dipash Connect, local
/// network, encrypted; the shared ConnectService).
struct MacReceiveSetupView: View {
    @ObservedObject var connect: ConnectService
    @Environment(\.dismiss) private var dismiss
    @State private var slow = false

    var body: some View {
        VStack(spacing: 20) {
            Text("Receive your setup").font(Theme.display(28)).foregroundStyle(Theme.text)
            content
            Button(isDone ? "Done" : "Cancel") { dismiss() }.keyboardShortcut(isDone ? .defaultAction : .cancelAction)
        }
        .multilineTextAlignment(.center)
        .padding(32)
        .frame(width: 520)
        .background(Theme.background)
        .onAppear { connect.awaitSetup() }
        .onDisappear { connect.stopAwaitingSetup() }
        .task(id: pairedName) {
            slow = false
            guard pairedName != nil else { return }
            try? await Task.sleep(nanoseconds: 20_000_000_000)
            slow = true
        }
    }

    private var isDone: Bool { if case .done = connect.setup { return true }; return false }
    private var pairedName: String? { if case .paired(let p) = connect.pairing { return p }; return nil }

    @ViewBuilder private var content: some View {
        switch (connect.setup, connect.pairing) {
        case (.receiving(let from), _):
            Text("Receiving from \(from)…").foregroundStyle(Theme.text)
            ProgressView()
        case (.done(_, let summary), _):
            Image(systemName: "checkmark.circle.fill").font(.system(size: 44)).foregroundStyle(Theme.gold)
            Text("All set").font(Theme.ui(18, .bold)).foregroundStyle(Theme.text)
            Text(summary).foregroundStyle(Theme.secondary)
        case (.failed(let reason), _):
            Text(reason).foregroundStyle(.red)
            Text("Close this and open it again to retry.").foregroundStyle(Theme.secondary)
        case (_, .showCode(let code, let peer)):
            Text("Type this code on \(peer)").foregroundStyle(Theme.secondary)
            Text(String(code.prefix(3)) + " " + String(code.suffix(3))).font(.system(size: 56, weight: .bold, design: .rounded)).monospacedDigit()
                .foregroundStyle(Theme.text)
            Text("Only set up from devices you own.").font(Theme.ui(11)).foregroundStyle(Theme.secondary)
        case (_, .paired(let peer)):
            Text("Paired with \(peer). Waiting for it to send…").foregroundStyle(Theme.text)
            ProgressView()
            if slow {
                Text("Nothing has arrived yet. On \(peer), look under this Mac's name in Send my setup for a message, then send again.")
                    .foregroundStyle(Theme.secondary)
            }
        default:
            if case .failed(let r) = connect.pairing { Text(r).foregroundStyle(.red) }
            Text("On your iPhone or iPad, open Dipash → Settings → Sync & backup → Send my setup to another device, and choose \(connect.identity.name). A code appears here; type it there.")
                .foregroundStyle(Theme.text)
            Text(connect.listening ? "Waiting for 10 minutes while this is open." : "Getting ready…")
                .font(Theme.ui(12)).foregroundStyle(Theme.secondary)
        }
    }
}

/// Settings that work on this Mac today.
struct MacSettingsView: View {
    @EnvironmentObject var app: AppModel
    @AppStorage("mac.allow4K") private var allow4K = false

    var body: some View {
        Form {
            Section("Play") {
                Toggle("One-tap Play", isOn: binding(\.oneTap))
                Text(app.settings.oneTap ? "Play picks a good source by itself. Sources always lists them all." : "Play opens the source list to choose by hand.")
                    .font(Theme.ui(12)).foregroundStyle(Theme.secondary)
                Toggle("Allow 4K on this Mac", isOn: $allow4K)
                Text(DesktopQuality.line(allow4K: allow4K)).font(Theme.ui(12)).foregroundStyle(Theme.secondary)
                Toggle("Resume where I stopped", isOn: binding(\.resume))
                Toggle("Bigger buffer for slow connections", isOn: binding(\.largeBuffer))
            }
            Section("Subtitles") {
                Picker("Size", selection: binding(\.subSize)) {
                    ForEach(SubSize.allCases) { Text($0.label).tag($0) }
                }
                Text("Used the next time a video opens.").font(Theme.ui(12)).foregroundStyle(Theme.secondary)
            }
            Section("Network") {
                Picker("Encrypted DNS", selection: binding(\.dns)) {
                    ForEach(DnsChoice.allCases) { Text($0 == .system ? "This Mac's own" : $0.label).tag($0) }
                }
                Text("Dipash's own lookups (add-ons, debrid, artwork). VLC's video connections may still use this Mac's DNS.")
                    .font(Theme.ui(12)).foregroundStyle(Theme.secondary)
            }
            Section("Player keys") {
                Text("Space play/pause · ← → skip \(DesktopKeys.skipSeconds(app.settings)) s · ↑ ↓ volume · F full screen · Esc leave full screen")
                    .font(Theme.ui(12)).foregroundStyle(Theme.secondary)
            }
            Section("Accounts") { MacAccountsSection() }
            Section("Add-ons") { MacAddonsSection() }
        }
        .formStyle(.grouped)
        .navigationTitle("Settings")
        .background(Theme.background)
    }

    private func binding<V>(_ key: WritableKeyPath<AppSettings, V>) -> Binding<V> {
        Binding(get: { app.settings[keyPath: key] }, set: { app.settings[keyPath: key] = $0 })
    }
}

import SwiftUI

// Settings → Accounts on the TV: debrid services and TMDB, typed with the TV keyboard (or the iPhone's keyboard,
// where pasting works), or signed in with a code where the service offers one (Real-Debrid's device code,
// AllDebrid's PIN). Keys are checked with the service and kept in the Keychain by the same Core classes the iPhone
// uses (AppModel.torBox, .realDebrid, .allDebrid, .premiumize, .tmdb); they are never shown or logged.

/// The four debrid services, as the iPhone's sign-in pages call them.
enum TVDebridKind: String, CaseIterable, Identifiable {
    case realDebrid, torBox, allDebrid, premiumize
    var id: String { rawValue }

    var name: String {
        switch self {
        case .realDebrid: return "Real-Debrid"
        case .torBox: return "TorBox"
        case .allDebrid: return "AllDebrid"
        case .premiumize: return "Premiumize"
        }
    }

    var keyLabel: String { self == .realDebrid ? "API token" : "API key" }

    var help: String {
        switch self {
        case .realDebrid: return "Your API token is at real-debrid.com/apitoken (signed in)."
        case .torBox: return "Your API key is on torbox.app under Settings."
        case .allDebrid: return "Create an API key on alldebrid.com under API keys."
        case .premiumize: return "Your API key is on premiumize.me/account (signed in)."
        }
    }

    @MainActor func connected(_ app: AppModel) -> Bool {
        switch self {
        case .realDebrid: return app.realDebridConnected
        case .torBox: return app.torBoxConnected
        case .allDebrid: return app.allDebridConnected
        case .premiumize: return app.premiumizeConnected
        }
    }

    @MainActor func connect(_ app: AppModel, _ key: String) async throws -> DebridUser {
        switch self {
        case .realDebrid: return try await app.realDebrid.connect(key)
        case .torBox: return try await app.torBox.connect(key)
        case .allDebrid: return try await app.allDebrid.connect(key)
        case .premiumize: return try await app.premiumize.connect(key)
        }
    }

    @MainActor func user(_ app: AppModel) async throws -> DebridUser {
        switch self {
        case .realDebrid: return try await app.realDebrid.user()
        case .torBox: return try await app.torBox.user()
        case .allDebrid: return try await app.allDebrid.user()
        case .premiumize: return try await app.premiumize.user()
        }
    }

    @MainActor func signOut(_ app: AppModel) {
        switch self {
        case .realDebrid: app.realDebrid.signOut()
        case .torBox: app.torBox.signOut()
        case .allDebrid: app.allDebrid.signOut()
        case .premiumize: app.premiumize.signOut()
        }
    }
}

/// One debrid account: connected (account, Disconnect) or signing in (code, or key).
struct TVDebridAccountView: View {
    @EnvironmentObject var app: AppModel
    let kind: TVDebridKind

    @State private var key = ""
    @State private var busy = false
    @State private var error: String?
    @State private var user: DebridUser?
    @State private var rdCode: RealDebrid.DeviceCode?
    @State private var adPin: AllDebrid.Pin?

    private var connected: Bool { kind.connected(app) }

    var body: some View {
        ScrollView(.vertical) {
            VStack(alignment: .leading, spacing: 30) {
                Text(kind.name).font(Theme.display(56)).foregroundStyle(Theme.text)
                if connected { account } else { signIn }
                if let e = error { Text(e).foregroundStyle(.red) }
                Text("\(kind.name) works on links and torrents you give it, through your add-ons. Follow its terms and only play content you're allowed to.")
                    .font(.caption).foregroundStyle(Theme.secondary).padding(.top, 20)
            }
            .frame(maxWidth: 1200, alignment: .leading)
            .padding(80)
        }
        .task(id: connected) { if connected { await loadUser() } else { user = nil } }
        .task(id: rdCode?.deviceCode) { await pollRealDebrid() }
        .task(id: adPin?.check) { await pollAllDebrid() }
    }

    // ---------- Connected ----------

    private var account: some View {
        VStack(alignment: .leading, spacing: 16) {
            Label("Connected", systemImage: "checkmark.circle.fill").font(.headline).foregroundStyle(.green)
            if let u = user {
                Text(u.name).font(.title3.bold()).foregroundStyle(Theme.text)
                Text(u.premium ? "Premium" + (u.expires.map { " · until \($0)" } ?? "") : "Free account: most streams need premium")
                    .foregroundStyle(u.premium ? Theme.secondary : Color.red)
                if let p = u.points { Text("\(p) fidelity points").foregroundStyle(Theme.secondary) }
            } else if error == nil {
                HStack(spacing: 16) { ProgressView(); Text("Checking…").foregroundStyle(Theme.secondary) }
            }
            if kind == .realDebrid {
                Text(app.realDebrid.signedInWithToken ? "Signed in with an API token" : "Signed in with a device code")
                    .font(.caption).foregroundStyle(Theme.secondary)
            }
            HStack(spacing: 24) {
                if error != nil { Button("Check again") { Task { await loadUser() } } }
                Button("Disconnect", role: .destructive) {
                    kind.signOut(app)
                    user = nil
                    error = nil
                    app.refreshAccounts()
                }
            }
            .padding(.top, 10)
        }
        .focusSection()
    }

    // ---------- Signing in ----------

    @ViewBuilder private var signIn: some View {
        if let c = rdCode {
            codeView(where: c.verificationUrl.replacingOccurrences(of: "https://", with: ""), code: c.userCode) { rdCode = nil }
        } else if let p = adPin {
            codeView(where: p.userUrl.absoluteString.replacingOccurrences(of: "https://", with: ""), code: p.pin) { adPin = nil }
        } else {
            VStack(alignment: .leading, spacing: 24) {
                if kind == .realDebrid || kind == .allDebrid {
                    Text("Easiest: sign in with a code on your phone or computer. Dipash never sees your password.")
                        .foregroundStyle(Theme.secondary)
                    if busy {
                        ProgressView()
                    } else {
                        Button(kind == .realDebrid ? "Sign in with a code" : "Sign in with a PIN") { Task { await startCode() } }
                    }
                    Text("Or enter your \(kind.keyLabel)").font(Theme.ui(30, .semibold)).foregroundStyle(Theme.text).padding(.top, 20)
                }
                Text("\(kind.help) It's checked with \(kind.name), then kept in this Apple TV's Keychain. Typing it with your iPhone's keyboard lets you paste it.")
                    .font(.callout).foregroundStyle(Theme.secondary)
                SecureField(kind.keyLabel, text: $key)
                    .textInputAutocapitalization(.never)
                    .autocorrectionDisabled()
                    .onSubmit { Task { await useKey() } }
                Button(busy ? "Checking…" : "Connect") { Task { await useKey() } }
                    .disabled(key.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty || busy)
            }
            .focusSection()
        }
    }

    private func codeView(where site: String, code: String, cancel: @escaping () -> Void) -> some View {
        VStack(alignment: .leading, spacing: 20) {
            Text("On your phone or computer, go to").font(.headline).foregroundStyle(Theme.text)
            Text(site).font(.title2.bold()).foregroundStyle(Theme.text)
            Text("and enter this code:").font(.headline).foregroundStyle(Theme.text)
            Text(code).font(.system(size: 96, weight: .bold, design: .monospaced)).tracking(8).foregroundStyle(Theme.gold)
            HStack(spacing: 20) {
                ProgressView()
                Text("Waiting for approval…").foregroundStyle(Theme.secondary)
                Button("Cancel") { cancel() }
            }
        }
        .focusSection()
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

    /// Real-Debrid: asked at the interval it gives, only while this page shows the code, until it expires.
    private func pollRealDebrid() async {
        guard let c = rdCode else { return }
        while !Task.isCancelled, rdCode?.deviceCode == c.deviceCode {
            try? await Task.sleep(nanoseconds: UInt64(c.interval) * 1_000_000_000)
            if Task.isCancelled || rdCode?.deviceCode != c.deviceCode { return }
            do {
                if try await app.realDebrid.checkDeviceLogin(c) {
                    rdCode = nil
                    app.refreshAccounts()
                    return
                }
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

/// The TMDB key: cast photos and person pages, streaming services and languages in Discover.
struct TVTmdbAccountView: View {
    @EnvironmentObject var app: AppModel
    @State private var key = ""
    @State private var busy = false
    @State private var error: String?

    var body: some View {
        ScrollView(.vertical) {
            VStack(alignment: .leading, spacing: 30) {
                Text("TMDB").font(Theme.display(56)).foregroundStyle(Theme.text)
                if app.tmdbConnected {
                    Label("Connected", systemImage: "checkmark.circle.fill").font(.headline).foregroundStyle(.green)
                    Text("Cast and crew show photos and open their own page; Discover lists streaming services in your region and films by language.")
                        .foregroundStyle(Theme.secondary)
                    Button("Remove key", role: .destructive) { app.tmdb.signOut(); app.refreshAccounts() }
                } else {
                    Text("Free from themoviedb.org: Settings → API. It's checked with TMDB, then kept in this Apple TV's Keychain. Typing it with your iPhone's keyboard lets you paste it.")
                        .font(.callout).foregroundStyle(Theme.secondary)
                    SecureField("API key or read access token", text: $key)
                        .textInputAutocapitalization(.never)
                        .autocorrectionDisabled()
                        .onSubmit { Task { await connect() } }
                    Button(busy ? "Checking…" : "Connect") { Task { await connect() } }
                        .disabled(key.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty || busy)
                    if let e = error { Text(e).foregroundStyle(.red) }
                }
            }
            .frame(maxWidth: 1200, alignment: .leading)
            .padding(80)
        }
    }

    private func connect() async {
        let k = key.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !k.isEmpty, !busy else { return }
        busy = true
        defer { busy = false }
        do {
            try await app.tmdb.connect(k)
            key = ""
            error = nil
            app.refreshAccounts()
        } catch {
            self.error = error.localizedDescription
        }
    }
}

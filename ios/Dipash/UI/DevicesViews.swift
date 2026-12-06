import SwiftUI

/// Settings → Sync & backup → Your devices: paired phones, tablets and TVs, sync, remote, pairing.
struct DevicesView: View {
    @EnvironmentObject var app: AppModel
    @ObservedObject var connect: ConnectService
    @State private var busy: String?
    @State private var message: String?
    @State private var pending: ConnectClient.PendingPairing?
    @State private var pendingDevice: NearbyDevice?
    @State private var code = ""
    @State private var showCode = false
    @State private var forgetting: PairedPeer?

    var body: some View {
        SettingsPage(title: "Your devices") {
            Section {
                Toggle("Dipash Connect", isOn: $app.settings.connectOn)
            } footer: {
                Text("While Dipash is open, your paired devices can reach this \(UIDevice.current.model): sync library and history, use it as a remote, or move what's playing here. Only on this Wi-Fi, encrypted, no account. When the app opens it syncs with paired devices it finds (at most every 15 minutes).")
            }
            if let m = message ?? connect.syncNote { Section { Text(m).font(.footnote) } }
            Section {
                if connect.paired.isEmpty { Text("No paired devices yet").foregroundStyle(Theme.secondary) }
                ForEach(connect.paired, id: \.id) { p in
                    let here = connect.isNearby(p.id)
                    VStack(alignment: .leading, spacing: 8) {
                        HStack {
                            VStack(alignment: .leading, spacing: 2) {
                                Text(p.name)
                                Text(here ? "On this Wi-Fi" : "Not seen right now").font(.caption).foregroundStyle(here ? .green : Theme.secondary)
                            }
                            Spacer()
                            if busy == p.id { ProgressView() }
                        }
                        HStack(spacing: 10) {
                            Button("Sync now") { run(p.id) { try await connect.syncWith(p.id) } }.buttonStyle(.bordered).disabled(!here || busy != nil)
                            NavigationLink { RemoteView(connect: connect, peer: p) } label: { Text("Remote") }.buttonStyle(.bordered).disabled(!here)
                            Spacer()
                            Button("Forget", role: .destructive) { forgetting = p }.buttonStyle(.borderless)
                        }
                        .font(.subheadline)
                    }
                    .padding(.vertical, 4)
                }
            } header: { Text("Paired") }
            Section {
                let unpaired = connect.nearby.filter { !$0.paired }
                if unpaired.isEmpty {
                    HStack(spacing: 12) {
                        ProgressView()
                        Text("Looking for Dipash on this Wi-Fi… On the other device, open Your devices (Android: Settings → Dipash Connect).").font(.footnote).foregroundStyle(Theme.secondary)
                    }
                }
                ForEach(unpaired) { d in
                    HStack {
                        Text(d.name)
                        Spacer()
                        if busy == d.id { ProgressView() } else { Button("Pair") { pair(d) }.disabled(busy != nil) }
                    }
                }
                Button { showCode.toggle(); showCode ? connect.openPairing() : connect.closePairing() } label: {
                    Text(showCode ? "Stop showing a code" : "Let another device pair with this one")
                }
                if showCode { pairingCode }
            } header: { Text("Pair a device") } footer: { Text("Only pair devices you own. A 6-digit code confirms it's the right one.") }
        }
        .onAppear { connect.startBrowsing() }
        .onDisappear { connect.stopBrowsing(); pending?.cancel(); if showCode { connect.closePairing() } }
        .alert("Pair with \(pendingDevice?.name ?? "")", isPresented: Binding(get: { pending != nil }, set: { if !$0 { pending?.cancel(); pending = nil } })) {
            TextField("6-digit code", text: $code).keyboardType(.numberPad)
            Button("Pair") { submit() }
            Button("Cancel", role: .cancel) { pending?.cancel(); pending = nil; busy = nil }
        } message: { Text("Type the code shown on \(pendingDevice?.name ?? "the other device").") }
        .confirmationDialog(forgetting.map { "Forget \($0.name)?" } ?? "", isPresented: Binding(get: { forgetting != nil }, set: { if !$0 { forgetting = nil } }), titleVisibility: .visible) {
            Button("Forget", role: .destructive) { if let p = forgetting { connect.forget(p.id) }; forgetting = nil }
        } message: { Text("It will need a new code to pair again.") }
    }

    @ViewBuilder private var pairingCode: some View {
        switch connect.pairing {
        case .showCode(let c, let peer):
            VStack(spacing: 6) {
                Text("Type this code on \(peer)").font(.footnote).foregroundStyle(Theme.secondary)
                Text(String(c.prefix(3)) + " " + String(c.suffix(3))).font(.system(size: 40, weight: .bold, design: .rounded)).monospacedDigit()
            }.frame(maxWidth: .infinity)
        case .paired(let peer): Label("Paired with \(peer)", systemImage: "checkmark.circle.fill").foregroundStyle(.green)
        case .failed(let r): Text(r).foregroundStyle(.red)
        default:
            Text(connect.listening ? "Waiting… On the other device, choose \(connect.identity.name)." : "Getting ready… If this stays, allow Local Network for Dipash in iOS Settings → Privacy.")
                .font(.footnote).foregroundStyle(Theme.secondary)
        }
    }

    private func pair(_ d: NearbyDevice) {
        busy = d.id; message = nil; code = ""
        Task {
            do { pendingDevice = d; pending = try await connect.beginPairing(d) }
            catch { message = error.localizedDescription; busy = nil }
        }
    }

    private func submit() {
        guard let p = pending, let d = pendingDevice else { return }
        pending = nil
        Task {
            message = await connect.confirmPairing(p, code: code) ? "Paired with \(d.name). Syncing…" : "The code didn't match. Tap Pair again for a new code."
            busy = nil
        }
    }

    private func run(_ id: String, _ work: @escaping () async throws -> String) {
        busy = id; message = nil
        Task {
            do { message = try await work() } catch { message = error.localizedDescription }
            busy = nil
        }
    }
}

/// This phone as a remote for a paired device's player.
struct RemoteView: View {
    @EnvironmentObject var app: AppModel
    @ObservedObject var connect: ConnectService
    let peer: PairedPeer
    @State private var session: PlaybackSession?
    @State private var error: String?
    @State private var scrub: Double?

    var body: some View {
        VStack(spacing: 26) {
            Spacer()
            if let s = session {
                Text(s.title).font(Theme.display(24)).foregroundStyle(Theme.text).multilineTextAlignment(.center).lineLimit(3)
                Text(s.source).font(.footnote).foregroundStyle(Theme.secondary)
                VStack(spacing: 6) {
                    Slider(value: Binding(get: { scrub ?? Double(s.positionMs) }, set: { scrub = $0 }), in: 0...max(1, Double(s.durationMs)),
                           onEditingChanged: { editing in
                               if !editing, let v = scrub { send(.seekTo, Int64(v)); scrub = nil }
                           })
                        .tint(Theme.gold)
                    HStack {
                        Text(clock(Int64(scrub ?? Double(s.positionMs))))
                        Spacer()
                        Text(clock(s.durationMs))
                    }.font(.caption.monospacedDigit()).foregroundStyle(Theme.secondary)
                }
                let step = app.settings.seekStep
                HStack(spacing: 44) {
                    Button { send(.seekBy, -Int64(step) * 1000) } label: { Image(systemName: "gobackward.\(step)").font(.system(size: 32)) }
                    Button { send(.toggle) } label: {
                        Image(systemName: s.playing ? "pause.fill" : "play.fill").font(.system(size: 34)).foregroundStyle(.black)
                            .frame(width: 84, height: 84).background(Theme.gold, in: Circle())
                    }
                    Button { send(.seekBy, Int64(step) * 1000) } label: { Image(systemName: "goforward.\(step)").font(.system(size: 32)) }
                }
                .foregroundStyle(Theme.text)
                HStack(spacing: 16) {
                    Button { send(.seekBy, -600_000) } label: { Label("10 min", systemImage: "backward.fill") }
                    Button { send(.seekBy, 600_000) } label: { Label("10 min", systemImage: "forward.fill") }
                }
                .buttonStyle(.bordered)
                .tint(Theme.text)
                Button("Stop", role: .destructive) { send(.stop) }.buttonStyle(.bordered)
            } else if let e = error {
                Text(e).foregroundStyle(Theme.secondary).multilineTextAlignment(.center)
            } else {
                Text("Nothing is playing on \(peer.name)").foregroundStyle(Theme.secondary)
                ProgressView()
            }
            Spacer()
        }
        .padding(28)
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .background(Theme.background)
        .navigationTitle("Remote · \(peer.name)")
        .navigationBarTitleDisplayMode(.inline)
        .task {
            // Polls once a second while this screen is open.
            while !Task.isCancelled {
                do { let s = try await connect.status(peer.id); if scrub == nil { session = s }; error = nil }
                catch { self.error = error.localizedDescription }
                try? await Task.sleep(nanoseconds: 1_000_000_000)
            }
        }
    }

    private func send(_ c: RemoteCommand, _ ms: Int64 = 0) {
        Task {
            do { if let s = try await connect.command(peer.id, c, ms: ms) { session = s } else if c == .stop { session = nil } }
            catch { self.error = error.localizedDescription }
        }
    }

    private func clock(_ ms: Int64) -> String {
        let s = Int(max(0, ms / 1000))
        return s >= 3600 ? String(format: "%d:%02d:%02d", s / 3600, (s % 3600) / 60, s % 60) : String(format: "%d:%02d", s / 60, s % 60)
    }
}

/// Trakt: the user's own API app, then sign-in with a code on trakt.tv/activate.
struct TraktView: View {
    @EnvironmentObject var app: AppModel
    @Environment(\.openURL) private var openURL
    @State private var clientId = ""
    @State private var secret = ""
    @State private var code: TraktDeviceCode?
    @State private var busy = false
    @State private var message: String?
    @State private var hasApp = false

    var body: some View {
        SettingsPage(title: "Trakt") {
            if let user = app.traktUser {
                Section {
                    LabeledContent("Signed in as", value: user)
                    Button { act { try await app.importTrakt() } } label: { busy ? AnyView(ProgressView()) : AnyView(Text("Import from Trakt now")) }.disabled(busy)
                    if let m = message ?? app.traktNote { Text(m).font(.footnote).foregroundStyle(Theme.secondary) }
                    Button("Sign out", role: .destructive) { app.trakt.signOut(); app.refreshAccounts() }
                } footer: {
                    Text("What you watch is sent to Trakt as you watch it (it marks a title watched at 80 %). Watched history and watchlist come in when the app opens, at most every six hours; adding to or removing from your watchlist here updates Trakt.")
                }
            } else if hasApp {
                Section {
                    if let c = code {
                        LabeledContent("Your code", value: c.userCode).font(.title3.monospaced().bold())
                        Button("Open trakt.tv to approve") { openURL(c.verificationUrl) }
                        HStack { ProgressView(); Text("Waiting for approval…").foregroundStyle(Theme.secondary) }
                        Button("Cancel", role: .cancel) { code = nil }
                    } else {
                        Button { Task { await start() } } label: { busy ? AnyView(ProgressView()) : AnyView(Text("Sign in to Trakt").bold()) }.disabled(busy)
                    }
                    if let m = message { Text(m).font(.footnote).foregroundStyle(.red) }
                    Button("Change the app's ID and secret", role: .destructive) { app.trakt.forgetApp(); hasApp = false }
                } footer: { Text("A code appears here; approve it on trakt.tv/activate while signed in to Trakt.") }
            } else {
                Section {
                    TextField("Client ID", text: $clientId).textInputAutocapitalization(.never).autocorrectionDisabled()
                    SecureField("Client Secret", text: $secret).textInputAutocapitalization(.never).autocorrectionDisabled()
                    Button("Save") {
                        do { try app.trakt.saveApp(clientId: clientId, clientSecret: secret); clientId = ""; secret = ""; message = nil; hasApp = true }
                        catch { message = error.localizedDescription }
                    }.disabled(clientId.isEmpty || secret.isEmpty)
                    if let m = message { Text(m).font(.footnote).foregroundStyle(.red) }
                } header: { Text("Your Trakt app") } footer: {
                    VStack(alignment: .leading, spacing: 6) {
                        Text("Dipash ships no Trakt key. On trakt.tv/oauth/applications create a free app (redirect URI: urn:ietf:wg:oauth:2.0:oob), then paste its Client ID and Secret. They're kept in this device's Keychain. Already signed in on Android? Send your setup from it and Trakt works here too.")
                        Link("Open trakt.tv", destination: URL(string: "https://trakt.tv/oauth/applications")!)
                    }
                }
            }
        }
        .onAppear { hasApp = app.trakt.hasApp }
        .task(id: code?.deviceCode) { await poll() }
    }

    private func start() async {
        busy = true
        defer { busy = false }
        do { let c = try await app.trakt.startSignIn(); message = nil; code = c; openURL(c.verificationUrl) }
        catch { message = error.localizedDescription }
    }

    private func poll() async {
        guard let c = code else { return }
        while !Task.isCancelled, code?.deviceCode == c.deviceCode {
            try? await Task.sleep(nanoseconds: UInt64(max(5, c.interval)) * 1_000_000_000)
            if Task.isCancelled || code?.deviceCode != c.deviceCode { return }
            do {
                if try await app.trakt.checkSignIn(c) {
                    code = nil
                    app.refreshAccounts()
                    _ = try? await app.importTrakt()
                    return
                }
            } catch { message = error.localizedDescription; code = nil; return }
        }
    }

    private func act(_ work: @escaping () async throws -> String) {
        busy = true
        Task { do { message = try await work() } catch { message = error.localizedDescription }; busy = false }
    }
}

import SwiftUI

// Apple TV catch-up, batch 5: the iPhone's older settings on the TV, made for the remote. The same settings and
// Keychain names as the iPhone (AppSettings, AppModel.openSubtitles / .mdbList / .trakt, ConnectService), so backups
// and Send my setup stay the same both ways. Keys are typed with the TV keyboard or the iPhone's (which can paste),
// checked with the service, kept in this Apple TV's Keychain, and never shown or logged.

/// Pages of TV Settings opened by value, so they stay open when a look change draws the screens again.
enum TVSettingsPage: Hashable { case theme }

// ---------- Language ----------

/// Preferred and fallback audio, the subtitle language and "Turn on automatically" (the iPhone's Language page). The
/// shared player reads them when a video starts (PlayerModel.applyTracks, the quiet online subtitle), and one-tap Play
/// puts streams in these languages first.
struct TVLanguageView: View {
    @EnvironmentObject var app: AppModel

    var body: some View {
        List {
            Section {
                Picker("Preferred audio", selection: $app.settings.preferredAudio) {
                    ForEach(Languages.all, id: \.code) { Text($0.name).tag($0.code) }
                }
                Picker("Dubbed fallback", selection: $app.settings.fallbackAudio) {
                    Text("None").tag("")
                    ForEach(Languages.all, id: \.code) { Text($0.name).tag($0.code) }
                }
            } header: { Text("Audio") } footer: {
                Text("Streams in these languages come first in One-tap Play, and the player starts with that audio track when the video has it.")
            }
            Section {
                Picker("Subtitle language", selection: $app.settings.subtitleLanguage) {
                    ForEach(Languages.all, id: \.code) { Text($0.name).tag($0.code) }
                }
                Toggle("Turn on automatically", isOn: $app.settings.subtitlesAuto)
            } header: { Text("Subtitles") } footer: {
                Text("When on, subtitles in this language come on by themselves if the video has them, or the best one your subtitle add-ons find. A language you choose in the player for a film or series is remembered for it. Applies from the next video you start.")
            }
        }
        .navigationTitle(Theme.journal ? "" : "Language")
    }
}

// ---------- One-tap order ----------

/// One-tap Play's order of services and qualities, and its rules (the iPhone's One-tap order). The TV can't drag, so
/// selecting a step offers Move up, Move down and Remove.
struct TVOneTapOrderView: View {
    @EnvironmentObject var app: AppModel
    @State private var addService = "TB"
    @State private var addQuality = "1080p"
    @State private var editing: Int?

    private var steps: [StreamPicker.Step] { StreamPicker.order(from: app.settings.oneTapOrder) }
    private func save(_ new: [StreamPicker.Step]) { app.settings.oneTapOrder = StreamPicker.stored(new) }

    var body: some View {
        let list = steps
        List {
            Section {
                ForEach(Array(list.enumerated()), id: \.element) { i, step in
                    Button { editing = i } label: {
                        HStack(spacing: 24) {
                            Text("\(i + 1)").font(.headline.monospacedDigit()).foregroundStyle(Theme.gold).frame(width: 40)
                            Text(step.label)
                        }
                    }
                }
            } header: { Text("Try in this order") } footer: {
                Text("Select a step to move or remove it. Streams that match none of these can still be picked after them, as long as they follow the rules below. Ready-to-play streams always come before ones that need downloading.")
            }
            Section {
                Picker("Service", selection: $addService) {
                    ForEach(StreamPicker.Step.services, id: \.self) { Text(StreamPicker.Step.serviceName($0)).tag($0) }
                }
                Picker("Quality", selection: $addQuality) {
                    ForEach(StreamPicker.Step.qualities, id: \.self) { Text(StreamPicker.Step.qualityName($0)).tag($0) }
                }
                let new = StreamPicker.Step(addService, addQuality)
                Button("Add \(new.label)") { save(list + [new]) }
                    .disabled(!StreamPicker.canAdd(new, to: list, allow4K: app.settings.oneTap4K))
            } header: { Text("Add a step") } footer: {
                if addQuality == "2160p" && !app.settings.oneTap4K { Text("Turn on Allow 4K below to add a 4K step.") }
            }
            Section {
                Toggle("Allow REMUX", isOn: $app.settings.oneTapRemux)
                Toggle("Allow 4K", isOn: $app.settings.oneTap4K)
                Toggle("Allow WEB releases on Real-Debrid", isOn: $app.settings.oneTapWebOnRd)
            } header: { Text("Rules") } footer: {
                Text("Nothing over 10 GB is ever picked; for a smaller limit, set Largest file in Settings → Streaming → Stream filters. REMUX and 4K files are large and slow to start; Real-Debrid often refuses WEB releases. CAM and TS copies are never picked.")
            }
            Section {
                Button("Back to the default order") { app.settings.oneTapOrder = [] }
                    .disabled(app.settings.oneTapOrder.isEmpty)
            }
        }
        .navigationTitle(Theme.journal ? "" : "One-tap order")
        .confirmationDialog(editing.flatMap { list.indices.contains($0) ? list[$0].label : nil } ?? "",
                            isPresented: Binding(get: { editing != nil }, set: { if !$0 { editing = nil } }), titleVisibility: .visible) {
            if let i = editing, list.indices.contains(i) {
                if i > 0 { Button("Move up") { save(StreamPicker.moved(list, at: i, by: -1)); editing = nil } }
                if i < list.count - 1 { Button("Move down") { save(StreamPicker.moved(list, at: i, by: 1)); editing = nil } }
                Button("Remove", role: .destructive) { save(StreamPicker.removing(list, at: i)); editing = nil }
            }
            Button("Cancel", role: .cancel) { editing = nil }
        }
    }
}

// ---------- Network ----------

/// Encrypted DNS (the iPhone's Network page). The TV applies it when it starts and whenever it changes (TVApp,
/// EncryptedDns.apply, the same code as the iPhone).
struct TVNetworkView: View {
    @EnvironmentObject var app: AppModel
    @State private var note: String?
    @State private var using: String?

    var body: some View {
        List {
            Section {
                ForEach(DnsChoice.allCases) { c in
                    Button { app.settings.dns = c } label: {
                        HStack(spacing: 20) {
                            VStack(alignment: .leading, spacing: 4) {
                                Text(c.tvLabel)
                                Text(c.tvLine).font(.caption).foregroundStyle(Theme.secondary)
                            }
                            Spacer()
                            if app.settings.dns == c { Image(systemName: "checkmark").foregroundStyle(Theme.gold) }
                        }
                    }
                }
            } header: { Text("Encrypted DNS") } footer: {
                VStack(alignment: .leading, spacing: 10) {
                    if app.settings.dns != .system { Text("In use now: \(using ?? "this Apple TV's own DNS")").foregroundStyle(Theme.text) }
                    if let n = note { Text(DnsChoice.onTV(n)).foregroundStyle(Theme.gold) }
                    Text("Dipash looks up add-ons, debrid services, TMDB and artwork through this resolver over HTTPS, so your network can't read or change those lookups. It is checked before it's used; if it can't be reached, Dipash tries the other encrypted services (Cloudflare, Google, OpenDNS), and only if none answers uses this Apple TV's own DNS. Nothing waits while this is checked. Names only your home network knows (like a media server called nas.lan) can't be found this way: use the server's IP address or choose This TV's own. The video player (VLC) makes its own connections and may still use the TV's DNS for the video itself.")
                }
            }
        }
        .navigationTitle(Theme.journal ? "" : "Network")
        .task(id: app.settings.dns) {
            // The check can try up to three services; follow it while the page is open.
            for _ in 0..<20 {
                note = EncryptedDns.note
                using = EncryptedDns.inUse?.tvLabel
                try? await Task.sleep(nanoseconds: 2_000_000_000)
                if Task.isCancelled { return }
            }
        }
    }
}

// ---------- Keys: OpenSubtitles, MDBList ----------

/// One key screen in the look of the TV's TMDB key screen.
private struct TVKeyPage<Connected: View>: View {
    let name: String
    let connected: Bool
    let help: String
    let field: String
    @Binding var key: String
    let busy: Bool
    let error: String?
    let connect: () -> Void
    @ViewBuilder let whenConnected: () -> Connected

    var body: some View {
        ScrollView(.vertical) {
            VStack(alignment: .leading, spacing: 30) {
                if Theme.journal { TVJPaneHeading(kicker: "Accounts", title: name) } else {
                    Text(name).font(Theme.display(56)).foregroundStyle(Theme.text)
                }
                if connected {
                    Label("Connected", systemImage: "checkmark.circle.fill").font(.headline).foregroundStyle(.green)
                    whenConnected()
                } else {
                    Text(help).font(.callout).foregroundStyle(Theme.secondary)
                    SecureField(field, text: $key)
                        .textInputAutocapitalization(.never)
                        .autocorrectionDisabled()
                        .onSubmit { connect() }
                    Button(busy ? "Checking…" : "Connect") { connect() }
                        .disabled(key.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty || busy)
                }
                if let e = error { Text(e).foregroundStyle(.red) }
            }
            .frame(maxWidth: 1200, alignment: .leading)
            .padding(80)
        }
    }
}

/// OpenSubtitles with the user's own key: the player's Subtitles → Online and Search by name ask it as well as the
/// subtitle add-ons (SubtitleFinder, shared with the iPhone).
struct TVOpenSubtitlesView: View {
    @EnvironmentObject var app: AppModel
    @State private var key = ""
    @State private var busy = false
    @State private var error: String?

    var body: some View {
        TVKeyPage(name: "OpenSubtitles", connected: app.openSubtitlesConnected,
                  help: "Create a free account at opensubtitles.com, open your profile → API consumers, create one and copy its API key. It's checked with OpenSubtitles, then kept in this Apple TV's Keychain. Typing it with your iPhone's keyboard lets you paste it. Subtitle add-ons are searched too, with no key.",
                  field: "OpenSubtitles API key", key: $key, busy: busy, error: error, connect: { Task { await connect() } }) {
            Text("In the player, Tools → Subtitles → Online and Search by name ask OpenSubtitles too, in your languages first. OpenSubtitles limits free downloads per day. Dipash is not affiliated with OpenSubtitles.")
                .foregroundStyle(Theme.secondary)
            Button("Remove key", role: .destructive) { app.openSubtitles.signOut(); app.refreshAccounts() }
        }
    }

    private func connect() async {
        let k = key.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !k.isEmpty, !busy else { return }
        busy = true
        defer { busy = false }
        do { try await app.openSubtitles.connect(k); key = ""; error = nil; app.refreshAccounts() }
        catch { self.error = error.localizedDescription }
    }
}

/// MDBList with the user's own key: scores from Rotten Tomatoes, Metacritic, Letterboxd, Trakt and MyAnimeList, which
/// the TV shows in Beyond the Frame (Cinema Journal design). Test key asks for one film's scores, as on the iPhone.
struct TVMdbListView: View {
    @EnvironmentObject var app: AppModel
    @State private var key = ""
    @State private var busy = false
    @State private var error: String?
    @State private var good: String?

    var body: some View {
        TVKeyPage(name: "MDBList", connected: app.mdbListConnected,
                  help: "Sign in at mdblist.com (free), open Preferences and copy your API key. It's checked with MDBList, then kept in this Apple TV's Keychain. Typing it with your iPhone's keyboard lets you paste it. The free plan allows a limited number of lookups a day. Dipash is not affiliated with MDBList or the rating sites.",
                  field: "MDBList API key", key: $key, busy: busy, error: error, connect: { Task { await connect() } }) {
            Text("Beyond the Frame (Settings → Appearance → Cinema Journal design) shows scores from Rotten Tomatoes, Metacritic, Letterboxd, Trakt and MyAnimeList where they exist. Scores are kept on this Apple TV for 7 days.")
                .foregroundStyle(Theme.secondary)
            if let g = good { Text(g).foregroundStyle(.green) }
            HStack(spacing: 24) {
                Button(busy ? "Checking…" : "Test key") { Task { await test() } }.disabled(busy)
                Button("Remove key", role: .destructive) { app.mdbList.signOut(); app.refreshAccounts(); good = nil; error = nil }
            }
            .focusSection()
        }
    }

    private func connect() async {
        let k = key.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !k.isEmpty, !busy else { return }
        busy = true
        defer { busy = false }
        do { try await app.mdbList.connect(k); key = ""; error = nil; app.refreshAccounts() }
        catch { self.error = error.localizedDescription }
    }

    private func test() async {
        busy = true
        defer { busy = false }
        do {
            let r = try await app.mdbList.ratings(.movie, "tt0133093")
            good = r.isEmpty ? "The key works" : "The key works: " + r.map { "\($0.source.short) \($0.display)" }.joined(separator: " · ")
            error = nil
        } catch { self.error = error.localizedDescription; good = nil }
    }
}

// ---------- Trakt ----------

/// Trakt with the user's own Trakt app (Dipash ships no Trakt key), signed in with Trakt's device code, which suits a
/// TV: the code shows here and is approved on a phone or computer. The shared AppModel then scrobbles what plays on
/// this TV, imports watched history and watchlist when Dipash opens (at most every six hours), and sends watchlist
/// changes, as on the iPhone. An ID, secret and sign-in sent from a phone with Send my setup work here as they are.
struct TVTraktView: View {
    @EnvironmentObject var app: AppModel
    @State private var clientId = ""
    @State private var secret = ""
    @State private var code: TraktDeviceCode?
    @State private var busy = false
    @State private var message: String?
    @State private var hasApp = false

    var body: some View {
        ScrollView(.vertical) {
            VStack(alignment: .leading, spacing: 30) {
                if Theme.journal { TVJPaneHeading(kicker: "Accounts", title: "Trakt") } else {
                    Text("Trakt").font(Theme.display(56)).foregroundStyle(Theme.text)
                }
                if let user = app.traktUser {
                    Label("Signed in as \(user)", systemImage: "checkmark.circle.fill").font(.headline).foregroundStyle(.green)
                    Text("What you watch is sent to Trakt as you watch it (it marks a title watched at 80 %). Watched history and watchlist come in when the app opens, at most every six hours; adding to or removing from your watchlist here updates Trakt.")
                        .foregroundStyle(Theme.secondary)
                    if let m = message ?? app.traktNote { Text(m).foregroundStyle(Theme.secondary) }
                    HStack(spacing: 24) {
                        Button(busy ? "Importing…" : "Import from Trakt now") { act { try await app.importTrakt() } }.disabled(busy)
                        Button("Sign out", role: .destructive) { app.trakt.signOut(); app.refreshAccounts() }
                    }
                    .focusSection()
                } else if hasApp {
                    if let c = code {
                        VStack(alignment: .leading, spacing: 20) {
                            Text("On your phone or computer, go to").font(.headline).foregroundStyle(Theme.text)
                            Text(c.verificationUrl.absoluteString.replacingOccurrences(of: "https://", with: "")).font(.title2.bold()).foregroundStyle(Theme.text)
                            Text("and enter this code while signed in to Trakt:").font(.headline).foregroundStyle(Theme.text)
                            Text(c.userCode).font(.system(size: 96, weight: .bold, design: .monospaced)).tracking(8).foregroundStyle(Theme.gold)
                            HStack(spacing: 20) {
                                ProgressView()
                                Text("Waiting for approval…").foregroundStyle(Theme.secondary)
                                Button("Cancel") { code = nil }
                            }
                        }
                        .focusSection()
                    } else {
                        Text("A code appears here; approve it on trakt.tv/activate while signed in to Trakt. Dipash never sees your password.")
                            .foregroundStyle(Theme.secondary)
                        HStack(spacing: 24) {
                            Button(busy ? "Asking Trakt…" : "Sign in to Trakt") { Task { await start() } }.disabled(busy)
                            Button("Change the app's ID and secret", role: .destructive) { app.trakt.forgetApp(); hasApp = false }
                        }
                        .focusSection()
                    }
                    if let m = message { Text(m).foregroundStyle(.red) }
                } else {
                    Text("Dipash ships no Trakt key. On trakt.tv/oauth/applications create a free app (redirect URI: urn:ietf:wg:oauth:2.0:oob), then enter its Client ID and Secret here; typing them with your iPhone's keyboard lets you paste them. They're kept in this Apple TV's Keychain. Already signed in on your phone? Set up this TV from it and Trakt works here too.")
                        .font(.callout).foregroundStyle(Theme.secondary)
                    TextField("Client ID", text: $clientId).textInputAutocapitalization(.never).autocorrectionDisabled()
                    SecureField("Client Secret", text: $secret).textInputAutocapitalization(.never).autocorrectionDisabled()
                    Button("Save") {
                        do {
                            try app.trakt.saveApp(clientId: clientId.trimmingCharacters(in: .whitespacesAndNewlines),
                                                  clientSecret: secret.trimmingCharacters(in: .whitespacesAndNewlines))
                            clientId = ""; secret = ""; message = nil; hasApp = true
                        } catch { message = error.localizedDescription }
                    }
                    .disabled(clientId.trimmingCharacters(in: .whitespaces).isEmpty || secret.trimmingCharacters(in: .whitespaces).isEmpty)
                    if let m = message { Text(m).foregroundStyle(.red) }
                }
            }
            .frame(maxWidth: 1200, alignment: .leading)
            .padding(80)
        }
        .onAppear { hasApp = app.trakt.hasApp }
        .task(id: code?.deviceCode) { await poll() }
    }

    private func start() async {
        busy = true
        defer { busy = false }
        do { code = try await app.trakt.startSignIn(); message = nil }
        catch { message = error.localizedDescription }
    }

    /// Asked at Trakt's interval, only while this page shows the code, until it is approved, refused or expires.
    private func poll() async {
        guard let c = code else { return }
        while !Task.isCancelled, code?.deviceCode == c.deviceCode {
            if Date() > c.expiresAt { code = nil; message = "The code expired. Start again."; return }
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

// ---------- Send my setup ----------

/// Send my setup FROM the TV (the iPhone's Send my setup): the same encrypted Dipash Connect request on this Wi-Fi
/// (ConnectService.sendSetup, SetupBundle), so an iPhone, iPad, Android device or another Apple TV set itself up from
/// this one. Not yet paired: the other device shows a code, typed here.
struct TVSendSetupView: View {
    @EnvironmentObject var app: AppModel
    @ObservedObject var connect: ConnectService
    @State private var busy: String?
    @State private var message: String?
    @State private var confirm: NearbyDevice?
    @State private var pending: ConnectClient.PendingPairing?
    @State private var pendingDevice: NearbyDevice?
    @State private var code = ""

    var body: some View {
        ScrollView(.vertical) {
            VStack(alignment: .leading, spacing: 26) {
                if Theme.journal { TVJPaneHeading(kicker: "Your devices", title: "Send my setup") } else {
                    Text("Send my setup").font(Theme.display(56)).foregroundStyle(Theme.text)
                }
                Text("Sends your keys, logins, add-ons, settings, library and history to another device on this Wi-Fi. Only send to devices you own.")
                    .font(.callout).foregroundStyle(Theme.secondary)
                if let m = message { Text(m).font(.headline).foregroundStyle(Theme.text) }
                if connect.nearby.isEmpty {
                    HStack(spacing: 20) {
                        ProgressView()
                        Text("Looking… On the new device, open Dipash → Settings → Sync & backup → Set up from another device (on Apple TV: Settings → Set up from your phone).")
                            .foregroundStyle(Theme.secondary)
                    }
                }
                ForEach(connect.nearby) { d in
                    Button { confirm = d } label: {
                        HStack(spacing: 24) {
                            VStack(alignment: .leading, spacing: 4) {
                                Text(d.name).font(.headline)
                                Text(d.paired ? "Paired" : "You'll type a code it shows").font(.caption).foregroundStyle(Theme.secondary)
                            }
                            Spacer(minLength: 20)
                            if busy == d.id { ProgressView() } else { Text("Send").foregroundStyle(Theme.gold) }
                        }
                        .frame(maxWidth: 1100, alignment: .leading)
                    }
                    .disabled(busy != nil)
                }
            }
            .frame(maxWidth: 1300, alignment: .leading)
            .padding(80)
        }
        .onAppear { connect.startBrowsing() }
        .onDisappear { connect.stopBrowsing(); pending?.cancel() }
        .confirmationDialog(confirm.map { "Send to \($0.name)?" } ?? "", isPresented: Binding(get: { confirm != nil }, set: { if !$0 { confirm = nil } }), titleVisibility: .visible) {
            Button("Send keys, add-ons and library") { if let d = confirm { start(d) }; confirm = nil }
            Button("Cancel", role: .cancel) { confirm = nil }
        } message: { Text("\(confirm?.name ?? "It") gets working copies of your keys and logins.") }
        .alert("Pair with \(pendingDevice?.name ?? "")", isPresented: Binding(get: { pending != nil }, set: { if !$0 { pending?.cancel(); pending = nil } })) {
            TextField("6-digit code", text: $code).keyboardType(.numberPad)
            Button("Pair and send") { submit() }
            Button("Cancel", role: .cancel) { pending?.cancel(); pending = nil; busy = nil }
        } message: { Text("Type the code shown on \(pendingDevice?.name ?? "the other device").") }
    }

    private func start(_ d: NearbyDevice) {
        busy = d.id; message = nil; code = ""
        Task {
            if d.paired { await deliver(d); return }
            do { pendingDevice = d; pending = try await connect.beginPairing(d) }
            catch { message = error.localizedDescription; busy = nil }
        }
    }

    private func submit() {
        guard let p = pending, let d = pendingDevice else { return }
        pending = nil
        Task {
            guard await connect.confirmPairing(p, code: code) else { message = "The code didn't match. Choose \(d.name) again for a new code."; busy = nil; return }
            await deliver(d)
        }
    }

    private func deliver(_ d: NearbyDevice) async {
        do { message = try await connect.sendSetup(to: d) } catch { message = error.localizedDescription }
        busy = nil
    }
}

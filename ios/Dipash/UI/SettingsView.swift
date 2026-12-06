import SwiftUI
import UniformTypeIdentifiers

/// The same sections as Android's Settings. Every switch here changes something real.
struct SettingsView: View {
    @EnvironmentObject var app: AppModel

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    link("paintbrush.fill", "Appearance", "Safe Story Mode, Home carousel") { AppearanceSettings() }
                    link("bolt.horizontal.fill", "Streaming", streamingSummary) { StreamingSettings() }
                    link("globe", "Language", "Audio \(Languages.name(app.settings.preferredAudio)) · Subtitles \(Languages.name(app.settings.subtitleLanguage))") { LanguageSettings() }
                    link("captions.bubble.fill", "Subtitles", "Size, colour and box") { SubtitleSettings() }
                    link("speaker.wave.2.fill", "Sound", "Loudness boost, night mode, remember tracks") { SoundSettings() }
                    link("play.rectangle.fill", "Player", "Seek step, gestures, resume, next episode, buffer") { PlayerSettings() }
                    link("photo.on.rectangle", "Metadata", metadataSummary) { MetadataSettings() }
                    link("network", "Network", "Encrypted DNS · \(app.settings.dns.label)") { NetworkSettings() }
                    link("arrow.triangle.2.circlepath", "Sync & backup", "Your devices, Trakt, set up from another device, backup") { BackupSettings() }
                    link("hand.raised.fill", "Privacy", "Clear history, watchlist and cache") { PrivacySettings() }
                    link("stethoscope", "Diagnostics", "Check add-ons and services") { DiagnosticsView() }
                    link("ipad.and.iphone", "This device", deviceLine) { DeviceView() }
                }
                Section {
                    LabeledContent("Version", value: DeviceView.version)
                } footer: {
                    Text("Your library, add-ons and keys stay on this device. Keys are kept in the Keychain and only ever sent to their own service.")
                }
            }
            .scrollContentBackground(.hidden)
            .background(Theme.background)
            .navigationTitle("Settings")
        }
    }

    private var streamingSummary: String {
        var parts: [String] = []
        if app.torBoxConnected { parts.append("TorBox") }
        if app.realDebridConnected { parts.append("Real-Debrid") }
        if app.allDebridConnected { parts.append("AllDebrid") }
        if app.premiumizeConnected { parts.append("Premiumize") }
        parts.append(app.addons.isEmpty ? "no add-ons" : "\(app.addons.count) add-on\(app.addons.count == 1 ? "" : "s")")
        return parts.joined(separator: " · ")
    }

    private var metadataSummary: String {
        let on = [app.tmdbConnected ? "TMDB" : nil, app.mdbListConnected ? "MDBList" : nil].compactMap { $0 }
        return on.isEmpty ? "Add keys for cast photos, age ratings and more scores" : on.joined(separator: " · ") + " connected"
    }

    private var deviceLine: String { "\(UIDevice.current.model) · iOS \(UIDevice.current.systemVersion)" }

    private func link<D: View>(_ icon: String, _ title: String, _ sub: String, @ViewBuilder _ dest: @escaping () -> D) -> some View {
        NavigationLink { dest() } label: {
            HStack(spacing: 14) {
                Image(systemName: icon).foregroundStyle(Theme.gold).frame(width: 28)
                VStack(alignment: .leading, spacing: 2) {
                    Text(title).foregroundStyle(Theme.text)
                    Text(sub).font(.caption).foregroundStyle(Theme.secondary).lineLimit(1)
                }
            }
            .padding(.vertical, 2)
        }
    }
}

/// Shared look for the settings pages.
struct SettingsPage<Content: View>: View {
    let title: String
    @ViewBuilder let content: () -> Content
    var body: some View {
        Form { content() }
            .scrollContentBackground(.hidden)
            .background(Theme.background)
            .navigationTitle(title)
            .navigationBarTitleDisplayMode(.inline)
    }
}

struct AppearanceSettings: View {
    @EnvironmentObject var app: AppModel
    var body: some View {
        SettingsPage(title: "Appearance") {
            Section {
                Toggle("Safe Story Mode", isOn: $app.settings.safeStory)
            } footer: { Text("Hides the names, descriptions and pictures of episodes past where you are.") }
            Section {
                Toggle("Slide the Home carousel", isOn: $app.settings.carouselAutoSlide)
            } footer: { Text("The films at the top of Home move on every 7 seconds. Off: they only change when you swipe.") }
        }
    }
}

struct StreamingSettings: View {
    @EnvironmentObject var app: AppModel
    var body: some View {
        SettingsPage(title: "Streaming") {
            Section {
                NavigationLink { AddonsView() } label: { LabeledContent("Add-ons", value: app.addons.isEmpty ? "None yet" : "\(app.addons.count) installed") }
            } footer: { Text("Stremio-compatible add-ons give the streams. Add at least one.") }
            Section {
                NavigationLink { TorBoxView() } label: { LabeledContent("TorBox", value: app.torBoxConnected ? "Connected" : "Not connected") }
                NavigationLink { RealDebridView() } label: { LabeledContent("Real-Debrid", value: app.realDebridConnected ? "Connected" : "Not connected") }
                NavigationLink { AllDebridView() } label: { LabeledContent("AllDebrid", value: app.allDebridConnected ? "Connected" : "Not connected") }
                NavigationLink { PremiumizeView() } label: { LabeledContent("Premiumize", value: app.premiumizeConnected ? "Connected" : "Not connected") }
            } header: { Text("Debrid services") } footer: { Text("Torrents go through TorBox first, then Real-Debrid, then AllDebrid, then Premiumize. Streams an add-on already labels with a service use that service.") }
            Section {
                Toggle("One-tap Play", isOn: $app.settings.oneTap)
                Picker("Largest file", selection: $app.settings.maxSizeGb) {
                    ForEach(AppSettings.sizeChoices, id: \.self) { Text("\(Int($0)) GB").tag($0) }
                }
            } header: { Text("Play button") } footer: {
                Text(app.settings.oneTap
                     ? "Play picks a stream for you: TorBox 1080p, then TorBox 720p, then Real-Debrid 1080p (not WEB), then Real-Debrid 720p. Never REMUX, never 4K, never over the size above."
                     : "Play always opens the list of sources so you choose.")
            }
        }
    }
}

struct LanguageSettings: View {
    @EnvironmentObject var app: AppModel
    var body: some View {
        SettingsPage(title: "Language") {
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
            } header: { Text("Subtitles") } footer: { Text("When on, subtitles in this language come on by themselves if the video has them.") }
        }
    }
}

struct SubtitleSettings: View {
    @EnvironmentObject var app: AppModel
    var body: some View {
        SettingsPage(title: "Subtitles") {
            Section {
                ZStack {
                    LinearGradient(colors: [Color(white: 0.25), Color(white: 0.1)], startPoint: .top, endPoint: .bottom)
                    Text("This is how subtitles will look")
                        .font(.custom(app.settings.subFont.family, size: app.settings.subSize.previewPoints).weight(app.settings.subBold ? .bold : .regular))
                        .foregroundStyle(Color(rgb: app.settings.subColor.rgb))
                        .padding(.horizontal, 8).padding(.vertical, 3)
                        .background(Color.black.opacity(Double(app.settings.subBox.opacity) / 255.0))
                        .shadow(color: .black.opacity(app.settings.subEdge == .none ? 0 : 1), radius: app.settings.subEdge == .outline ? 0.6 : 1.5)
                        .shadow(color: .black.opacity(app.settings.subEdge == .outline ? 1 : 0), radius: 0.6)
                        .frame(maxHeight: .infinity, alignment: .bottom).padding(.bottom, 14 + CGFloat(app.settings.subPosition.margin) / 4)
                }
                .frame(height: 130)
                .listRowInsets(EdgeInsets())
            }
            Section {
                Picker("Size", selection: $app.settings.subSize) { ForEach(SubSize.allCases) { Text($0.label).tag($0) } }
                Picker("Colour", selection: $app.settings.subColor) { ForEach(SubColor.allCases) { Text($0.label).tag($0) } }
                Picker("Box behind text", selection: $app.settings.subBox) { ForEach(SubBox.allCases) { Text($0.label).tag($0) } }
                Toggle("Bold", isOn: $app.settings.subBold)
                Picker("Font", selection: $app.settings.subFont) { ForEach(SubFont.allCases) { Text($0.label).tag($0) } }
                Picker("Edge", selection: $app.settings.subEdge) { ForEach(SubEdge.allCases) { Text($0.label).tag($0) } }
                Picker("Position", selection: $app.settings.subPosition) { ForEach(SubPosition.allCases) { Text($0.label).tag($0) } }
            } footer: { Text("Applies from the next video you start. Subtitles built into the picture can't be changed. (Line spacing, which Android has, isn't offered: the iPhone's video player can't change it.)") }
            Section {
                NavigationLink { OpenSubtitlesView() } label: { LabeledContent("OpenSubtitles", value: app.openSubtitlesConnected ? "Connected" : "Not connected") }
            } header: { Text("Finding subtitles") } footer: {
                Text("In the player, ⋯ → Find subtitles online searches your subtitle add-ons, and OpenSubtitles with your own key, in your languages first.")
            }
        }
    }
}

struct SoundSettings: View {
    @EnvironmentObject var app: AppModel
    var body: some View {
        SettingsPage(title: "Sound") {
            Section {
                Picker("Loudness boost", selection: $app.settings.boost) {
                    ForEach(AppSettings.boostChoices, id: \.self) { Text($0 == 0 ? "Off" : "+\($0)%").tag($0) }
                }
                Toggle("Night mode", isOn: $app.settings.nightMode)
            } footer: { Text("Boost makes quiet films louder than the phone's maximum. Night mode makes loud scenes softer and whispers clearer. Both apply from the next video.") }
            Section {
                Toggle("Dialogue Focus", isOn: $app.settings.dialogueFocus)
                Toggle("Surround for headphones", isOn: $app.settings.headphoneSurround)
            } footer: { Text("Dialogue Focus lifts voices over music and effects with the player's equaliser; it can also be switched in the player (⋯). Surround for headphones places 5.1 and 7.1 sound around you instead of only left and right; it applies from the next video and only changes surround tracks.") }
            Section {
                Toggle("Remember tracks", isOn: $app.settings.rememberTracks)
            } footer: { Text("Each film or series keeps the audio language and subtitle choice you picked in the player.") }
        }
    }
}

struct PlayerSettings: View {
    @EnvironmentObject var app: AppModel
    var body: some View {
        SettingsPage(title: "Player") {
            Section {
                Picker("Seek step", selection: $app.settings.seekStep) { ForEach(AppSettings.seekChoices, id: \.self) { Text("\($0) s").tag($0) } }
                Toggle("Double-tap to seek", isOn: $app.settings.doubleTapSeek)
            } footer: { Text("The back and forward buttons, and double-tapping the left or right half of the screen, jump this far.") }
            Section {
                Toggle("Resume where I stopped", isOn: $app.settings.resume)
                Toggle("Next episode countdown", isOn: $app.settings.autoplayNext)
            } footer: { Text("At the end of an episode the next one starts after 8 seconds, unless you cancel.") }
            Section {
                Picker("Buffer", selection: $app.settings.largeBuffer) {
                    Text("Normal").tag(false)
                    Text("Large").tag(true)
                }
            } footer: { Text("Large keeps 10 seconds ready instead of 3: steadier on slow connections, a little slower to start. Applies from the next video.") }
        }
    }
}

/// TMDB key: same pattern as the debrid sign-ins.
struct TmdbView: View {
    @EnvironmentObject var app: AppModel
    @State private var key = ""
    @State private var busy = false
    @State private var message: String?

    var body: some View {
        SettingsPage(title: "TMDB") {
            if app.tmdbConnected {
                Section {
                    Label("Connected", systemImage: "checkmark.circle.fill").foregroundStyle(.green)
                    Button("Remove key", role: .destructive) { app.tmdb.signOut(); app.refreshAccounts() }
                } footer: { Text("Cast and crew show photos, people open their own page, and Discover search finds people.") }
            } else {
                Section {
                    SecureField("API key or read access token", text: $key).textInputAutocapitalization(.never).autocorrectionDisabled()
                    HStack {
                        Button("Paste") { if let s = UIPasteboard.general.string { key = s } }
                        Spacer()
                        Button { Task { await connect() } } label: { busy ? AnyView(ProgressView()) : AnyView(Text("Connect").bold()) }
                            .disabled(key.isEmpty || busy)
                    }
                    if let m = message { Text(m).font(.footnote).foregroundStyle(.red) }
                } header: { Text("Your TMDB key") } footer: {
                    VStack(alignment: .leading, spacing: 6) {
                        Text("Free from themoviedb.org: Settings → API. It's checked with TMDB, then kept in this device's Keychain.")
                        Link("Open themoviedb.org", destination: URL(string: "https://www.themoviedb.org/settings/api")!)
                    }
                }
            }
        }
    }

    private func connect() async {
        busy = true
        defer { busy = false }
        do {
            try await app.tmdb.connect(key)
            key = ""
            message = nil
            app.refreshAccounts()
        } catch {
            message = error.localizedDescription
        }
    }
}

struct BackupSettings: View {
    @EnvironmentObject var app: AppModel
    @State private var file: URL?
    @State private var importing = false
    @State private var result: String?

    var body: some View {
        SettingsPage(title: "Sync & backup") {
            Section {
                NavigationLink { DevicesView(connect: app.connect) } label: {
                    VStack(alignment: .leading, spacing: 2) {
                        Text("Your devices")
                        Text(app.settings.connectOn ? "\(app.connect.paired.count) paired · sync, remote, move what's playing" : "Pair phones and tablets: sync, remote, move what's playing").font(.caption).foregroundStyle(Theme.secondary)
                    }
                }
                NavigationLink { TraktView() } label: {
                    VStack(alignment: .leading, spacing: 2) {
                        Text("Trakt")
                        Text(app.traktUser.map { "Signed in as \($0) · history and watchlist sync" } ?? "Optional: sync watched history and watchlist").font(.caption).foregroundStyle(Theme.secondary)
                    }
                }
            }
            Section {
                NavigationLink { ReceiveSetupView(connect: app.connect) } label: {
                    VStack(alignment: .leading, spacing: 2) {
                        Text("Set up from another device")
                        Text("New iPhone or iPad? Bring all keys, add-ons, settings and library").font(.caption).foregroundStyle(Theme.secondary)
                    }
                }
                NavigationLink { SendSetupView(connect: app.connect) } label: {
                    VStack(alignment: .leading, spacing: 2) {
                        Text("Send my setup to another device")
                        Text("Copy everything from here to a new device on this Wi-Fi").font(.caption).foregroundStyle(Theme.secondary)
                    }
                }
                NavigationLink { SyncFileView() } label: {
                    LabeledContent("Sync file and key vault", value: app.syncFile.config == nil ? "Off" : (app.syncFile.config!.keys ? "On, with keys" : "On"))
                }
            } footer: { Text("Works with Dipash on Android, iPhone and iPad.") }
            Section {
                if let f = file {
                    ShareLink(item: f) { Label("Save or send the backup", systemImage: "square.and.arrow.up") }
                } else {
                    Button { file = app.backupFile() } label: { Label("Make a backup", systemImage: "archivebox") }
                }
                Button { importing = true } label: { Label("Restore from a backup", systemImage: "arrow.down.doc") }
                if let r = result { Text(r).font(.footnote).foregroundStyle(Theme.secondary) }
            } footer: {
                Text("The backup file holds your watchlist, progress, recent videos, add-on addresses and settings. Keys are never in a backup file: to move keys, use Set up from another device or the key vault.")
            }
        }
        .fileImporter(isPresented: $importing, allowedContentTypes: [.json]) { r in
            if case .success(let url) = r { Task { result = await app.restore(from: url) } }
        }
    }
}

struct PrivacySettings: View {
    @EnvironmentObject var app: AppModel
    @State private var confirm: String?
    @State private var done: String?

    var body: some View {
        SettingsPage(title: "Privacy") {
            Section {
                Button("Clear watch history", role: .destructive) { confirm = "history" }
                Button("Clear watchlist", role: .destructive) { confirm = "watchlist" }
                Button("Forget remembered tracks", role: .destructive) { confirm = "tracks" }
                Button("Clear image and page cache") { app.clearCache(); done = "Cache cleared" }
                if let d = done { Text(d).font(.footnote).foregroundStyle(Theme.secondary) }
            } footer: { Text("History is Continue watching, progress and Recently played. Nothing leaves this device.") }
        }
        .confirmationDialog("Are you sure?", isPresented: Binding(get: { confirm != nil }, set: { if !$0 { confirm = nil } }), titleVisibility: .visible) {
            Button("Clear", role: .destructive) {
                switch confirm {
                case "history": app.clearHistory(); done = "Watch history cleared"
                case "watchlist": app.clearWatchlist(); done = "Watchlist cleared"
                case "tracks": app.forgetTracks(); done = "Remembered tracks forgotten"
                default: break
                }
                confirm = nil
            }
        } message: { Text("This can't be undone.") }
    }
}

/// Checks each add-on and service once and shows how long each took.
struct DiagnosticsView: View {
    @EnvironmentObject var app: AppModel
    struct Row: Identifiable { let id = UUID(); let name: String; var result: String?; var ok = false }
    @State private var rows: [Row] = []
    @State private var running = false

    var body: some View {
        SettingsPage(title: "Diagnostics") {
            Section {
                Button { Task { await run() } } label: { running ? AnyView(HStack { ProgressView(); Text("Checking…") }) : AnyView(Text("Run checks").bold()) }
                    .disabled(running)
                ForEach(rows) { r in
                    HStack {
                        Text(r.name)
                        Spacer()
                        if let res = r.result {
                            Text(res).font(.footnote).foregroundStyle(r.ok ? .green : .red).multilineTextAlignment(.trailing)
                        } else { ProgressView() }
                    }
                }
            } footer: { Text("Checks the catalog, each add-on and each connected service. No keys are shown.") }
        }
    }

    private func run() async {
        running = true
        defer { running = false }
        var checks: [(String, () async throws -> Void)] = [
            ("Catalog (Cinemeta)", { _ = try await Cinemeta.catalog(.movie) }),
        ]
        for a in app.addons { checks.append((a.manifest.name, { _ = try await Addons.fetchManifest(a.url) })) }
        if app.torBoxConnected { checks.append(("TorBox", { _ = try await app.torBox.user() })) }
        if app.realDebridConnected { checks.append(("Real-Debrid", { _ = try await app.realDebrid.user() })) }
        if app.allDebridConnected { checks.append(("AllDebrid", { _ = try await app.allDebrid.user() })) }
        if app.premiumizeConnected { checks.append(("Premiumize", { _ = try await app.premiumize.user() })) }
        if app.tmdbConnected { checks.append(("TMDB", { _ = try await app.tmdb.credits(imdb: "tt0111161", type: .movie) })) }
        if app.mdbListConnected { checks.append(("MDBList", { _ = try await app.mdbList.ratings(.movie, "tt0133093") })) }
        rows = checks.map { Row(name: $0.0) }
        for (i, c) in checks.enumerated() {
            let start = Date()
            do {
                try await c.1()
                rows[i].result = "OK · \(Int(Date().timeIntervalSince(start) * 1000)) ms"
                rows[i].ok = true
            } catch {
                rows[i].result = error.localizedDescription
            }
        }
    }
}

struct DeviceView: View {
    @EnvironmentObject var app: AppModel
    static var version: String {
        let v = Bundle.main.object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String ?? "–"
        let b = Bundle.main.object(forInfoDictionaryKey: "CFBundleVersion") as? String ?? "–"
        return "\(v) (\(b))"
    }

    var body: some View {
        SettingsPage(title: "This device") {
            Section {
                LabeledContent("Device", value: UIDevice.current.model)
                LabeledContent("System", value: "\(UIDevice.current.systemName) \(UIDevice.current.systemVersion)")
                LabeledContent("Dipash", value: Self.version)
            }
            Section {
                LabeledContent("Watchlist", value: "\(app.library.watchlist.count)")
                LabeledContent("Watched or started", value: "\(app.library.progress.count)")
                LabeledContent("Recently played", value: "\(app.library.recent.count)")
                LabeledContent("Add-ons", value: "\(app.addons.count)")
                LabeledContent("Cache", value: ByteCountFormatter.string(fromByteCount: Int64(app.cacheBytes), countStyle: .file))
            } header: { Text("Stored on this device") }
        }
    }
}

extension Color {
    init(rgb: Int) {
        self.init(red: Double((rgb >> 16) & 0xFF) / 255, green: Double((rgb >> 8) & 0xFF) / 255, blue: Double(rgb & 0xFF) / 255)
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
    /// Another way to sign in, shown under the key field (AllDebrid's PIN).
    var extra: AnyView? = nil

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
                if let e = extra { e }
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

struct AllDebridView: View {
    @EnvironmentObject var app: AppModel
    var body: some View {
        KeySignInView(
            service: "AllDebrid", keyLabel: "API key",
            help: "Create an API key on alldebrid.com under API keys, or sign in with a PIN below. It is checked with AllDebrid, then stored in this iPhone's Keychain.",
            link: URL(string: "https://alldebrid.com/apikeys/")!,
            connected: app.allDebridConnected,
            connect: { k in let u = try await app.allDebrid.connect(k); app.refreshAccounts(); return u },
            loadUser: { try await app.allDebrid.user() },
            signOut: { app.allDebrid.signOut(); app.refreshAccounts() },
            extra: AnyView(AllDebridPinSection())
        )
    }
}

/// AllDebrid's PIN sign-in: the code is shown here, the user approves it on alldebrid.com, and the key arrives by itself.
struct AllDebridPinSection: View {
    @EnvironmentObject var app: AppModel
    @Environment(\.openURL) private var openURL
    @State private var pin: AllDebrid.Pin?
    @State private var busy = false
    @State private var message: String?

    var body: some View {
        Section {
            if let p = pin {
                LabeledContent("Your code", value: p.pin).font(.title3.monospaced().bold())
                Button("Open alldebrid.com to approve") { openURL(p.userUrl) }
                HStack { ProgressView(); Text("Waiting for approval…").foregroundStyle(Theme.secondary) }
                Button("Cancel", role: .cancel) { pin = nil }
            } else {
                Button { Task { await start() } } label: { busy ? AnyView(ProgressView()) : AnyView(Text("Sign in with a PIN")) }.disabled(busy)
            }
            if let m = message { Text(m).font(.footnote).foregroundStyle(.red) }
        } header: { Text("Or with a PIN") } footer: { Text("No key to copy: approve the code while signed in to AllDebrid in your browser.") }
        .task(id: pin?.check) { await poll() }
    }

    private func start() async {
        busy = true
        defer { busy = false }
        do {
            let p = try await app.allDebrid.startPin()
            message = nil
            pin = p
            openURL(p.userUrl)
        } catch { message = error.localizedDescription }
    }

    private func poll() async {
        guard let p = pin else { return }
        let until = Date().addingTimeInterval(TimeInterval(max(60, p.expiresIn)))
        while !Task.isCancelled, pin?.check == p.check, Date() < until {
            try? await Task.sleep(nanoseconds: 5_000_000_000)
            if Task.isCancelled || pin?.check != p.check { return }
            do {
                if try await app.allDebrid.checkPin(p) { pin = nil; app.refreshAccounts(); return }
            } catch { message = error.localizedDescription; pin = nil; return }
        }
        if pin?.check == p.check { pin = nil; message = "The code expired. Start again." }
    }
}

struct PremiumizeView: View {
    @EnvironmentObject var app: AppModel
    var body: some View {
        KeySignInView(
            service: "Premiumize", keyLabel: "API key",
            help: "Your API key is on premiumize.me/account (signed in). It is checked with Premiumize, then stored in this iPhone's Keychain.",
            link: URL(string: "https://www.premiumize.me/account")!,
            connected: app.premiumizeConnected,
            connect: { k in let u = try await app.premiumize.connect(k); app.refreshAccounts(); return u },
            loadUser: { try await app.premiumize.user() },
            signOut: { app.premiumize.signOut(); app.refreshAccounts() }
        )
    }
}

struct MetadataSettings: View {
    @EnvironmentObject var app: AppModel
    var body: some View {
        SettingsPage(title: "Metadata") {
            Section {
                NavigationLink { TmdbView() } label: { LabeledContent("TMDB", value: app.tmdbConnected ? "Connected" : "Not connected") }
            } footer: { Text("Cast photos, people pages, age ratings and after-credits scene alerts.") }
            Section {
                NavigationLink { MdbListView() } label: { LabeledContent("MDBList", value: app.mdbListConnected ? "Connected" : "Not connected") }
            } footer: { Text("Scores from Rotten Tomatoes, Metacritic, Letterboxd, Trakt and MyAnimeList on title pages.") }
        }
    }
}

struct MdbListView: View {
    @EnvironmentObject var app: AppModel
    @State private var key = ""
    @State private var busy = false
    @State private var message: String?
    @State private var good: String?

    var body: some View {
        SettingsPage(title: "MDBList") {
            if app.mdbListConnected {
                Section {
                    Label("Connected", systemImage: "checkmark.circle.fill").foregroundStyle(.green)
                    Button { Task { await test() } } label: { busy ? AnyView(ProgressView()) : AnyView(Text("Test key")) }.disabled(busy)
                    if let g = good { Text(g).font(.footnote).foregroundStyle(.green) }
                    if let m = message { Text(m).font(.footnote).foregroundStyle(.red) }
                    Button("Remove key", role: .destructive) { app.mdbList.signOut(); app.refreshAccounts(); good = nil; message = nil }
                } footer: { Text("Title pages show scores from Rotten Tomatoes, Metacritic, Letterboxd, Trakt and MyAnimeList where they exist. Scores are kept on this iPhone for 7 days.") }
            } else {
                Section {
                    SecureField("MDBList API key", text: $key).textInputAutocapitalization(.never).autocorrectionDisabled()
                    HStack {
                        Button("Paste") { if let s = UIPasteboard.general.string { key = s } }
                        Spacer()
                        Button { Task { await connect() } } label: { busy ? AnyView(ProgressView()) : AnyView(Text("Connect").bold()) }
                            .disabled(key.isEmpty || busy)
                    }
                    if let m = message { Text(m).font(.footnote).foregroundStyle(.red) }
                } header: { Text("Your MDBList key") } footer: {
                    VStack(alignment: .leading, spacing: 6) {
                        Text("Sign in at mdblist.com (free), open Preferences and copy your API key. It's checked with MDBList, then kept in this device's Keychain. The free plan allows a limited number of lookups a day. Dipash is not affiliated with MDBList or the rating sites.")
                        Link("Open mdblist.com", destination: URL(string: "https://mdblist.com/preferences/")!)
                    }
                }
            }
        }
    }

    private func connect() async {
        busy = true
        defer { busy = false }
        do { try await app.mdbList.connect(key); key = ""; message = nil; app.refreshAccounts() }
        catch { message = error.localizedDescription }
    }

    private func test() async {
        busy = true
        defer { busy = false }
        do {
            let r = try await app.mdbList.ratings(.movie, "tt0133093")
            good = r.isEmpty ? "The key works" : "The key works: " + r.map { "\($0.source.short) \($0.display)" }.joined(separator: " · ")
            message = nil
        } catch { message = error.localizedDescription; good = nil }
    }
}

struct NetworkSettings: View {
    @EnvironmentObject var app: AppModel
    var body: some View {
        SettingsPage(title: "Network") {
            Section {
                Picker("Encrypted DNS", selection: $app.settings.dns) {
                    ForEach(DnsChoice.allCases) { c in
                        VStack(alignment: .leading) { Text(c.label); Text(c.line).font(.caption).foregroundStyle(Theme.secondary) }.tag(c)
                    }
                }
                .pickerStyle(.inline)
                .labelsHidden()
            } header: { Text("Encrypted DNS") } footer: {
                Text("Dipash looks up add-ons, debrid services, TMDB and artwork through this resolver over HTTPS, so your network can't read or change those lookups. If this iPhone already has an encrypted DNS profile, iOS keeps using that. The video player (VLC) makes its own connections and may still use the phone's DNS for the video itself.")
            }
        }
    }
}

struct OpenSubtitlesView: View {
    @EnvironmentObject var app: AppModel
    @State private var key = ""
    @State private var busy = false
    @State private var message: String?

    var body: some View {
        SettingsPage(title: "OpenSubtitles") {
            if app.openSubtitlesConnected {
                Section {
                    Label("Connected", systemImage: "checkmark.circle.fill").foregroundStyle(.green)
                    Button("Remove key", role: .destructive) { app.openSubtitles.signOut(); app.refreshAccounts() }
                } footer: { Text("Kept in this device's Keychain. OpenSubtitles limits free downloads per day. Dipash is not affiliated with OpenSubtitles.") }
            } else {
                Section {
                    SecureField("OpenSubtitles API key", text: $key).textInputAutocapitalization(.never).autocorrectionDisabled()
                    HStack {
                        Button("Paste") { if let s = UIPasteboard.general.string { key = s } }
                        Spacer()
                        Button { Task { await connect() } } label: { busy ? AnyView(ProgressView()) : AnyView(Text("Connect").bold()) }.disabled(key.isEmpty || busy)
                    }
                    if let m = message { Text(m).font(.footnote).foregroundStyle(.red) }
                } header: { Text("Your OpenSubtitles key") } footer: {
                    VStack(alignment: .leading, spacing: 6) {
                        Text("Create a free account at opensubtitles.com, open your profile → API consumers, create one and copy its API key. It's checked with OpenSubtitles, then kept in this device's Keychain. Subtitle add-ons are searched too, with no key.")
                        Link("Open opensubtitles.com", destination: URL(string: "https://www.opensubtitles.com/consumers")!)
                    }
                }
            }
        }
    }

    private func connect() async {
        busy = true
        defer { busy = false }
        do { try await app.openSubtitles.connect(key); key = ""; message = nil; app.refreshAccounts() }
        catch { message = error.localizedDescription }
    }
}

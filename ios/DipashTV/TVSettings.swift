import SwiftUI

/// Settings on the TV. Typing keys and logins with a remote is slow, so the main way in is bringing the whole
/// setup over from a phone or tablet that already has Dipash (Dipash Connect, local network, encrypted); accounts
/// can also be signed in here (TVAccounts).
struct TVSettingsView: View {
    @EnvironmentObject var app: AppModel

    var body: some View {
        List {
            if CrashLog.last != nil {
                Section {
                    NavigationLink { TVLastCrashView() } label: { Label("Last crash", systemImage: "exclamationmark.triangle") }
                } footer: { Text("Dipash closed unexpectedly. This shows where, to fix it.") }
            }
            appearance
            Section {
                NavigationLink { TVReceiveSetupView(connect: app.connect) } label: {
                    Label("Set up from your phone", systemImage: "iphone.and.arrow.forward")
                }
                NavigationLink { TVSendSetupView(connect: app.connect) } label: {
                    Label("Send my setup to another device", systemImage: "arrow.up.forward.app")
                }
            } footer: {
                Text("Brings your add-ons, debrid accounts, settings, library and history from Dipash on iPhone, iPad or Android, over this Wi-Fi, or sends this TV's to another device.")
            }
            Section("Add-ons") {
                ForEach(app.addons) { a in
                    NavigationLink { TVAddonView(addon: a) } label: {
                        VStack(alignment: .leading, spacing: 4) {
                            Text(a.manifest.name)
                            Text(InstallLink.host(a.url)).font(.caption).foregroundStyle(Theme.secondary)
                        }
                    }
                }
                NavigationLink { TVAddAddonView() } label: { Label("Add an add-on", systemImage: "plus") }
            }
            Section {
                ForEach(TVDebridKind.allCases) { k in
                    NavigationLink { TVDebridAccountView(kind: k) } label: { status(k.name, k.connected(app)) }
                }
                if usableDebrid.count >= 2 {
                    Picker("Use for torrents", selection: Binding(get: { chosenDebrid }, set: { app.settings.preferredDebrid = $0.lowercased() })) {
                        ForEach(usableDebrid, id: \.self) { tag in Text(StreamInfo.debridName(tag) ?? tag).tag(tag) }
                    }
                }
                NavigationLink { TVTmdbAccountView() } label: { status("TMDB", app.tmdbConnected) }
                NavigationLink { TVOpenSubtitlesView() } label: { status("OpenSubtitles", app.openSubtitlesConnected) }
                NavigationLink { TVMdbListView() } label: { status("MDBList", app.mdbListConnected) }
                NavigationLink { TVTraktView() } label: {
                    LabeledContent("Trakt", value: app.traktUser != nil ? "Signed in" : "Not signed in")
                }
            } header: { Text("Accounts") } footer: {
                Text("Enter a key with the TV keyboard or your iPhone's keyboard, or sign in with a code. TMDB adds cast photos, person pages and streaming services in Discover; OpenSubtitles adds subtitles in the player; MDBList adds scores in Beyond the Frame; Trakt keeps your history and watchlist in step.")
            }
            Section {
                Toggle("One-tap Play", isOn: binding(\.oneTap))
                if app.settings.oneTap {
                    NavigationLink { TVOneTapOrderView() } label: {
                        LabeledContent("One-tap order", value: app.settings.oneTapOrder.isEmpty ? "Default" : "Your own")
                    }
                }
                Toggle("Resume where you left off", isOn: binding(\.resume))
                Picker("Who's who on screen", selection: Binding(get: { app.settings.whoCards }, set: { app.settings.whoCards = $0 })) {
                    ForEach(WhoCards.allCases) { Text($0.label).tag($0) }
                }
            } header: { Text("Playback") } footer: {
                Text(playbackNote)
            }
            Section {
                NavigationLink { TVStreamFiltersView() } label: {
                    VStack(alignment: .leading, spacing: 4) {
                        Text("Stream filters")
                        Text(app.settings.streamFilter.summary).font(.caption).foregroundStyle(Theme.secondary).lineLimit(2)
                    }
                }
            } header: { Text("Streaming") } footer: {
                Text("Hide sources by their words, put some first, or cap the file size. Kept on this Apple TV only.")
            }
            Section {
                NavigationLink { TVLanguageView() } label: {
                    LabeledContent("Language", value: Languages.name(app.settings.preferredAudio))
                }
            } header: { Text("Language") } footer: {
                Text("Audio and subtitle languages, and subtitles that come on by themselves.")
            }
            Section {
                NavigationLink { TVNetworkView() } label: {
                    LabeledContent("Encrypted DNS", value: app.settings.dns.tvLabel)
                }
            } header: { Text("Network") }
            Section {
                Toggle("Dipash Connect", isOn: binding(\.connectOn))
                if app.settings.connectOn {
                    NavigationLink { TVPairView(connect: app.connect) } label: { Text("Pair a phone") }
                }
            } header: { Text("Devices") } footer: {
                Text("Lets a paired phone on this Wi-Fi act as a remote, move what it's playing here, and keep your library in step. Listens only while Dipash is open.")
            }
            Section {
                LabeledContent("Version", value: (Bundle.main.infoDictionary?["CFBundleShortVersionString"] as? String) ?? "")
            }
        }
        .navigationTitle(Theme.journal ? "" : "Settings")
        .navigationDestination(for: TVSettingsPage.self) { page in
            switch page {
            case .theme: TVLooksView()
            }
        }
    }

    /// Cinema Journal on TV: the switch and its colours. Kept on this Apple TV only (not in backups, setup transfer
    /// or sync), as on the phone. With it on, the list opens with the Journal's heading.
    @ViewBuilder private var appearance: some View {
        Section {
            Toggle("Cinema Journal design", isOn: binding(\.journal))
            if app.settings.journal {
                Picker("Journal colours", selection: Binding(get: { app.settings.journalPalette }, set: { app.settings.journalPalette = $0 })) {
                    ForEach(JournalPalette.allCases) { p in Text(p.label).tag(p) }
                }
            }
            NavigationLink(value: TVSettingsPage.theme) {
                LabeledContent("Theme", value: themeSummary)
            }
            NavigationLink { TVOrganiseRowsView() } label: { Text("Organise Home rows") }
        } header: {
            if Theme.journal {
                TVJPaneHeading(kicker: "Preferences", title: "Settings").padding(.bottom, 20).textCase(nil)
            } else {
                Text("Appearance")
            }
        } footer: {
            Text(app.settings.journal
                 ? "\(app.settings.journalPalette.label): \(app.settings.journalPalette.line.lowercased()). Home, title pages, Search, Library and the side menu are set like a film journal. Kept on this Apple TV only."
                 : "Sets Home, title pages, Search and Library like a film journal: the day's feature, Beyond the Frame, the Rabbit Hole and your passport. Kept on this Apple TV only.")
        }
    }

    /// Under Playback: what Play does (with the one-tap order, as the iPhone's Play button note) and Who's who.
    private var playbackNote: String {
        let s = app.settings
        let play: String
        if s.oneTap {
            let order = StreamPicker.order(from: s.oneTapOrder).map(\.label).joined(separator: ", then ")
            play = "One-tap Play picks a stream for you: \(order). Change the order and the rules in One-tap order."
        } else {
            play = "Play always opens the list of sources so you choose."
        }
        return "\(play) Who's who: \(s.whoCards.line.lowercased()). \(WhoCardsNote.text)"
    }

    /// The look in a few words: the palette on screen and the accent ("Obsidian · Signature").
    private var themeSummary: String {
        let s = app.settings
        let palette = s.look.active(systemDark: true).label
        return s.journalOwnColours(phone: Theme.journalDevice) ? "Journal colours" : "\(palette) · \(s.accent.label)"
    }

    /// Connected debrid services in menu order, and the one that plays torrents (as the iPhone's "Use for torrents").
    private var usableDebrid: [String] { DebridChoice.menuOrder.filter { app.connectedDebrid.contains($0) } }
    private var chosenDebrid: String { DebridChoice.active(preferred: app.settings.preferredDebrid, connected: app.connectedDebrid) ?? "" }

    private func status(_ name: String, _ on: Bool) -> some View {
        LabeledContent(name, value: on ? "Connected" : "Not connected")
    }

    private func binding(_ key: WritableKeyPath<AppSettings, Bool>) -> Binding<Bool> {
        Binding(get: { app.settings[keyPath: key] }, set: { app.settings[keyPath: key] = $0 })
    }
}

/// Stream filters (Android 2.13.14, Settings → Streaming, phone and TV): words to hide, words to put first and a
/// largest file size, the same setting and rules as the iPhone's (AppSettings.streamFilter, Core StreamFilter). Kept on
/// this Apple TV only: a setup sent from a phone leaves it alone, because what plays well differs between devices.
/// The words are typed with the TV keyboard (or the iPhone's, which can paste); the size is a list.
struct TVStreamFiltersView: View {
    @EnvironmentObject var app: AppModel
    @State private var hide = ""
    @State private var prefer = ""
    @State private var loaded = false

    private var f: StreamFilter { app.settings.streamFilter }
    private var changed: Bool { StreamFilter.parseWords(hide) != f.hide || StreamFilter.parseWords(prefer) != f.prefer }

    var body: some View {
        List {
            Section {
                TextField("CAM, HDTS, HDCAM", text: $hide)
                    .textInputAutocapitalization(.never).autocorrectionDisabled()
            } header: { Text("Hide sources with") }
            Section {
                TextField("Hindi, AMZN", text: $prefer)
                    .textInputAutocapitalization(.never).autocorrectionDisabled()
            } header: { Text("Put first") } footer: {
                Text("Separate words with commas. Whole words only, in the release name, never the film's own title: hiding “Hindi” keeps “Hindi Medium”. A word put first also matches the add-on's language flags.")
            }
            Section {
                Button(changed ? "Save words" : "Words saved") {
                    let n = StreamFilter(hide: StreamFilter.parseWords(hide), prefer: StreamFilter.parseWords(prefer), maxGb: f.maxGb)
                    app.settings.streamFilter = n
                    hide = n.hide.joined(separator: ", ")
                    prefer = n.prefer.joined(separator: ", ")
                }
                .disabled(!changed)
            }
            Section {
                Picker("Largest file", selection: Binding(get: { f.maxGb ?? 0 }, set: { v in
                    app.settings.streamFilter = StreamFilter(hide: f.hide, prefer: f.prefer, maxGb: v > 0 ? v : nil)
                })) {
                    ForEach(StreamFilter.sizes, id: \.self) { gb in Text(gb.map { StreamFilter.gb($0) } ?? "Any size").tag(gb ?? 0) }
                }
            } footer: {
                Text("Applies to one-tap Play, prepared links and the source list, which says how many it hides and can show them. Kept on this Apple TV only: a setup sent from your phone leaves it alone. Files with no size shown are kept.")
            }
            if !f.isEmpty {
                Section {
                    Button("Turn filters off", role: .destructive) {
                        app.settings.streamFilter = StreamFilter()
                        hide = ""
                        prefer = ""
                    }
                }
            }
        }
        .navigationTitle("Stream filters")
        .onAppear {
            guard !loaded else { return }
            loaded = true
            hide = f.hide.joined(separator: ", ")
            prefer = f.prefer.joined(separator: ", ")
        }
    }
}

/// The TV shows a code; the phone (Settings → Sync & backup → Send my setup) types it and sends everything.
struct TVReceiveSetupView: View {
    @ObservedObject var connect: ConnectService
    @Environment(\.dismiss) private var dismiss
    /// Paired but nothing arrived for a while: say where to look instead of waiting silently.
    @State private var slow = false

    var body: some View {
        VStack(spacing: 30) {
            Text("Set up from your phone").font(.title2.bold())
            content
            // Something to focus: without it the Menu button leaves the app instead of going back (owner).
            Button(isDone ? "Done" : "Cancel") { dismiss() }
        }
        .multilineTextAlignment(.center)
        .frame(maxWidth: 1100)
        .padding(60)
        .onExitCommand { dismiss() }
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
            Text("Receiving from \(from)…").font(.headline)
            ProgressView()
        case (.done(_, let summary), _):
            Image(systemName: "checkmark.circle.fill").font(.system(size: 80)).foregroundStyle(Theme.gold)
            Text("All set").font(.title2.bold())
            Text(summary).foregroundStyle(Theme.secondary)
        case (.failed(let reason), _):
            Text(reason).foregroundStyle(.red)
            Text("Go back and open this screen again to retry.").foregroundStyle(Theme.secondary)
        case (_, .showCode(let code, let peer)):
            Text("Type this code on \(peer)").foregroundStyle(Theme.secondary)
            Text(String(code.prefix(3)) + " " + String(code.suffix(3))).font(.system(size: 110, weight: .bold, design: .rounded)).monospacedDigit()
            Text("Only set up from devices you own.").font(.caption).foregroundStyle(Theme.secondary)
        case (_, .paired(let peer)):
            Text("Paired with \(peer). Waiting for it to send…")
            ProgressView()
            if slow {
                Text("Nothing has arrived yet. On \(peer), look under this TV's name in Send my setup for a message, then send again.")
                    .foregroundStyle(Theme.secondary)
            }
        default:
            if case .failed(let r) = connect.pairing { Text(r).foregroundStyle(.red) }
            Text("On your phone, open Dipash → Settings → Sync & backup → Send my setup to another device, and choose \(connect.identity.name). A code appears here; type it on the phone.")
                .foregroundStyle(Theme.text)
            ProgressView()
            Text(connect.listening ? "Waiting for 10 minutes while this screen is open." : "Getting ready…")
                .font(.caption).foregroundStyle(Theme.secondary)
        }
    }
}

/// Pairing for the remote and Handoff: the TV shows a code, the phone types it (Settings → Devices).
struct TVPairView: View {
    @ObservedObject var connect: ConnectService
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        VStack(spacing: 30) {
            Text("Pair a phone").font(.title2.bold())
            switch connect.pairing {
            case .showCode(let code, let peer):
                Text("Type this code on \(peer)").foregroundStyle(Theme.secondary)
                Text(String(code.prefix(3)) + " " + String(code.suffix(3))).font(.system(size: 110, weight: .bold, design: .rounded)).monospacedDigit()
            case .paired(let peer):
                Image(systemName: "checkmark.circle.fill").font(.system(size: 80)).foregroundStyle(Theme.gold)
                Text("Paired with \(peer)")
            case .failed(let r):
                Text(r).foregroundStyle(.red)
            default:
                Text("On your phone, open Dipash → Settings → Devices and choose \(connect.identity.name).")
                ProgressView()
            }
            Button("Done") { dismiss() }
        }
        .multilineTextAlignment(.center)
        .frame(maxWidth: 1100)
        .padding(60)
        .onAppear { connect.openPairing() }
        .onDisappear { connect.closePairing() }
        .onExitCommand { dismiss() }
    }
}

/// Add an add-on by its address (typed with the TV keyboard, dictated, or with the iPhone's keyboard).
struct TVAddAddonView: View {
    @EnvironmentObject var app: AppModel
    @Environment(\.dismiss) private var dismiss
    @State private var address = ""
    @State private var busy = false
    @State private var message: String?

    var body: some View {
        VStack(alignment: .leading, spacing: 30) {
            Text("Add an add-on").font(.title2.bold())
            TextField("Add-on address (…/manifest.json)", text: $address)
                .textInputAutocapitalization(.never)
                .autocorrectionDisabled()
                .keyboardType(.URL)
                .submitLabel(.done)
                .onSubmit { add() }
            Button(busy ? "Adding…" : "Add") { add() }.disabled(busy || address.trimmingCharacters(in: .whitespaces).isEmpty)
            if let m = message { Text(m).foregroundStyle(Theme.secondary) }
            Text("Tip: it's quicker to add add-ons on your phone and bring them over with Set up from your phone.")
                .font(.caption).foregroundStyle(Theme.secondary)
        }
        .frame(maxWidth: 1200, alignment: .leading)
        .padding(60)
    }

    private func add() {
        let a = address.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !a.isEmpty, !busy else { return }
        busy = true
        message = nil
        Task {
            do { let added = try await app.install(InstallLink.manifestUrl(a) ?? a); busy = false; message = "Added \(added.manifest.name)."; dismiss() }
            catch { busy = false; message = error.localizedDescription }
        }
    }
}

/// One add-on: what it offers, and Remove.
struct TVAddonView: View {
    @EnvironmentObject var app: AppModel
    @Environment(\.dismiss) private var dismiss
    let addon: Addon

    var body: some View {
        VStack(alignment: .leading, spacing: 24) {
            Text(addon.manifest.name).font(.title2.bold())
            if let d = addon.manifest.description { Text(d).foregroundStyle(Theme.secondary).lineLimit(6) }
            Text(InstallLink.host(addon.url)).font(.caption).foregroundStyle(Theme.secondary)
            Button("Remove", role: .destructive) { app.remove(addon); dismiss() }
        }
        .frame(maxWidth: 1200, alignment: .leading)
        .padding(60)
    }
}

/// Where the app was and the stack when it last crashed (`CrashLog`), large enough to photograph from the sofa.
struct TVLastCrashView: View {
    @Environment(\.dismiss) private var dismiss
    @State private var text = CrashLog.last ?? ""

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 24) {
                Text("Dipash closed unexpectedly").font(.title2.bold())
                Text("Take a photo of this screen and send it, so the cause can be found. Nothing has been sent anywhere.")
                    .foregroundStyle(Theme.secondary)
                Text(Self.summary(text)).font(.system(size: 26, design: .monospaced))
                Button("Clear this report") { CrashLog.clear(); text = ""; dismiss() }
            }
            .padding(80)
            .focusable()
        }
    }

    /// The signal and last step, then only the app's own frames first (those say where), then the rest.
    static func summary(_ s: String) -> String {
        let lines = s.split(separator: "\n").map(String.init)
        let head = lines.prefix { !$0.contains("0x") }
        let frames = lines.filter { $0.contains("0x") }
        let own = frames.filter { $0.contains(" Dipash ") }
        return (head + ["", "In Dipash:"] + own.prefix(14) + ["", "All:"] + frames.prefix(24)).joined(separator: "\n")
    }
}

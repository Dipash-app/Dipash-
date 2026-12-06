import SwiftUI

// The Watch tab's own sources (like Android's feature/sources): sign-in forms for Jellyfin, Emby, Plex and WebDAV,
// the folder browser, and M3U playlists with the TV guide. SMB shares aren't offered on iPhone.

extension Notification.Name {
    /// Asks the tab bar to open Discover (the Watch tab's empty state).
    static let dipashShowDiscover = Notification.Name("dipash.showDiscover")
}

/// Pages pushed inside the Watch tab.
enum WatchRoute: Hashable {
    case source(String)
    case folder(String, SourceNode)
    case playlists
    case playlist(SavedPlaylist)
}

/// Starting playback of something from a source or playlist.
@MainActor
enum SourcePlayback {
    /// Remembers it on the Watch tab, picks where to start (this device's place or the server's, whichever is newer),
    /// then opens the player with the source's login headers.
    static func start(_ p: SourcePlayable, app: AppModel, play: PlayCoordinator) async {
        let own = app.library.recent.first { $0.key == p.key }
        app.touchRecent(RecentVideo(key: p.key, name: p.title, origin: p.origin, url: p.url.absoluteString, bookmark: nil, updatedAt: Date(), poster: p.poster))
        var start: Int64 = 0
        if app.settings.resume {
            let server = await app.sources.resumePoint(p.key)
            let c = ResumeChoice.pick(explicit: nil, ownPositionMs: own?.positionMs, ownFinished: false,
                                      ownUpdatedAt: own.map { Int64($0.updatedAt.timeIntervalSince1970 * 1000) }, server: server)
            start = c.fromServer ? c.positionMs : max(0, c.positionMs - 3_000)
        }
        play.playLocal(key: p.key, name: p.title, url: p.url, origin: p.origin, app: app, headers: p.headers, startMs: start)
    }

    /// From Continue Watching or Recently Played: the saved address with the source's current login.
    static func replay(_ v: RecentVideo, app: AppModel, play: PlayCoordinator) async {
        guard let s = v.url, let u = URL(string: s) else { return }
        let p = SourcePlayable(url: u, title: v.name, key: v.key, origin: v.origin, headers: app.sources.headersFor(s), poster: v.poster)
        await start(p, app: app, play: play)
    }

    /// A playlist entry plays like a link; the channel logo is its cover.
    static func playEntry(_ e: PlaylistEntry, from playlist: SavedPlaylist, app: AppModel, play: PlayCoordinator) {
        guard let u = URL(string: e.url) else { app.alert = "This entry's address isn't valid."; return }
        let key = "link:\(e.url)"
        app.touchRecent(RecentVideo(key: key, name: e.name, origin: playlist.name, url: e.url, bookmark: nil, updatedAt: Date(), poster: e.logo))
        play.playLocal(key: key, name: e.name, url: u, origin: playlist.name, app: app)
    }
}

/// A picture from a source. Pictures that need the server's login (Plex) are fetched with its headers; others load
/// like any artwork.
@MainActor
struct SourceImage: View {
    let url: String?
    let fallback: String
    var headers: [String: String] = [:]
    @State private var image: UIImage?

    var body: some View {
        if headers.isEmpty {
            Artwork(url: url, fallback: fallback, maxPixels: 520)
        } else {
            ArtworkPlaceholder(seed: fallback)
                .overlay {
                    if let img = image {
                        Image(uiImage: img).resizable().aspectRatio(contentMode: .fill)
                    } else {
                        Text(fallback).font(.callout.weight(.medium)).foregroundStyle(Color.white.opacity(0.85))
                            .multilineTextAlignment(.center).lineLimit(3).padding(10)
                    }
                }
                .clipped()
                .task(id: url) { await load() }
        }
    }

    private func load() async {
        guard let s = url, let u = URL(string: s) else { return }
        if let hit = ImageMemory.shared.get(s) { image = hit; return }
        guard let r = try? await HTTP.send(u, headers: headers, timeout: 30), (200...299).contains(r.code),
              let img = ImageLoader.decode(r.data, maxPixels: 520) else { return }
        ImageMemory.shared.put(s, img)
        image = img
    }
}

// ---------------------------------------------------------------- A source's first page

/// The sign-in form while not connected (or while adding another folder), else the top level.
@MainActor
struct SourceHomeView: View {
    @EnvironmentObject var app: AppModel
    let sourceId: String
    @State private var connected: Bool?
    @State private var adding = false

    var body: some View {
        Group {
            if let s = app.sources.source(sourceId), let c = connected {
                if !c || adding {
                    let cancel: (() -> Void)? = adding ? { adding = false } : nil
                    SourceSignInView(source: s, adding: adding, onDone: {
                        adding = false
                        connected = s.status != nil
                    }, onCancel: cancel)
                } else {
                    SourceFolderView(source: s, node: nil, onAddAnother: { adding = true }, onSignedOut: { connected = s.status != nil })
                        .id(app.sources.source(sourceId)?.status ?? "")
                }
            } else {
                Theme.background
            }
        }
        .background(Theme.background)
        .navigationTitle(app.sources.source(sourceId)?.title ?? "")
        .navigationBarTitleDisplayMode(.inline)
        .onAppear { if connected == nil { connected = app.sources.source(sourceId)?.status != nil } }
    }
}

// ---------------------------------------------------------------- Sign-in forms

@MainActor
struct SourceSignInView: View {
    let source: MediaSource
    var adding = false
    let onDone: () -> Void
    var onCancel: (() -> Void)? = nil

    @Environment(\.openURL) private var openURL
    @State private var address = ""
    @State private var user = ""
    @State private var password = ""
    @State private var busy = false
    @State private var error: String?
    @State private var pendingCode: String?
    @State private var waitTask: Task<Void, Never>?

    var body: some View {
        Form {
            Section {
                if let jf = source as? JellyfinSource {
                    mediaServerForm(jf)
                } else if let plex = source as? PlexSource {
                    plexForm(plex)
                } else if let dav = source as? WebDavSource {
                    webDavForm(dav)
                }
                if let e = error { Text(e).font(.footnote).foregroundStyle(.red) }
            } header: {
                Text(source is WebDavSource ? "Add a folder" : "Your server")
            }
            if let cancel = onCancel {
                Section { Button("Cancel") { waitTask?.cancel(); cancel() } }
            }
        }
        .scrollContentBackground(.hidden)
        .background(Theme.background)
        .onDisappear { waitTask?.cancel() }
    }

    private func explain(_ s: String) -> some View {
        Text(s).font(.subheadline).foregroundStyle(Theme.secondary)
    }

    private func field(_ label: String, _ text: Binding<String>, prompt: String? = nil, url: Bool = false) -> some View {
        TextField(label, text: text, prompt: prompt.map { Text($0) })
            .textInputAutocapitalization(.never)
            .autocorrectionDisabled()
            .keyboardType(url ? .URL : .default)
    }

    private var busyRow: some View {
        HStack { Spacer(); ProgressView(); Spacer() }
    }

    /// A code the user types elsewhere, shown large, with a spinner while waiting.
    private func pending(_ code: String, _ hint: String) -> some View {
        VStack(spacing: 8) {
            Text(code).font(.system(size: 30, weight: .semibold, design: .monospaced)).tracking(4).foregroundStyle(Theme.gold)
                .textSelection(.enabled)
            Text(hint).font(.footnote).foregroundStyle(Theme.secondary).multilineTextAlignment(.center)
            HStack(spacing: 10) {
                ProgressView()
                Text("Waiting for approval…").font(.footnote).foregroundStyle(Theme.secondary)
                Button("Cancel") { stopWaiting() }.buttonStyle(.borderless)
            }
        }
        .frame(maxWidth: .infinity)
        .padding(.vertical, 6)
    }

    @ViewBuilder private func mediaServerForm(_ jf: JellyfinSource) -> some View {
        let name = jf.kind.title
        explain("Sign in to your own \(name) server to browse and play your films and shows. Only the session it returns is kept, in this iPhone's Keychain; your password isn't stored. What you watch is reported back to the server, so it knows where you stopped.")
        field("Server address", $address, prompt: "http://192.168.1.10:8096", url: true)
        if let code = pendingCode {
            pending(code, "In \(name) on a signed-in device, open Quick Connect and enter this code.")
        } else {
            field("User name", $user)
            SecureField("Password", text: $password)
            if busy {
                busyRow
            } else {
                Button("Sign in") { signIn(jf) }
                    .disabled(address.trimmingCharacters(in: .whitespaces).isEmpty || user.trimmingCharacters(in: .whitespaces).isEmpty)
                if jf.kind == .jellyfin {
                    Button("Quick Connect") { quickConnect(jf) }
                        .disabled(address.trimmingCharacters(in: .whitespaces).isEmpty)
                }
            }
        }
    }

    @ViewBuilder private func plexForm(_ plex: PlexSource) -> some View {
        explain("Sign in with your Plex account on Plex's own page; Dipash never sees your password. Your servers then appear here, and what you watch is reported back to Plex.")
        if let code = pendingCode {
            pending(code, "Approve Dipash on the Plex page that opened (or at plex.tv/link with this code).")
        } else if busy {
            busyRow
        } else {
            Button("Sign in with Plex") { signInPlex(plex) }
        }
    }

    @ViewBuilder private func webDavForm(_ dav: WebDavSource) -> some View {
        explain("A WebDAV folder on your NAS, Nextcloud or another server. The login is kept in this iPhone's Keychain and only sent to that server.")
        field("Folder address", $address, prompt: "https://nas.local/webdav/Movies/", url: true)
        field("User name (optional)", $user)
        SecureField("Password", text: $password)
        if busy {
            busyRow
        } else {
            Button("Connect") { connect(dav) }
                .disabled(address.trimmingCharacters(in: .whitespaces).isEmpty)
        }
    }

    // ---- actions

    private func attempt(_ work: @escaping @MainActor () async throws -> Void) {
        error = nil
        busy = true
        waitTask?.cancel()
        waitTask = Task {
            do {
                try await work()
            } catch is CancellationError {
            } catch {
                self.error = error.localizedDescription
            }
            pendingCode = nil
            busy = false
        }
    }

    private func finish() {
        password = ""
        pendingCode = nil
        busy = false
        onDone()
    }

    private func stopWaiting() {
        waitTask?.cancel()
        waitTask = nil
        pendingCode = nil
        busy = false
    }

    private func signIn(_ jf: JellyfinSource) {
        let a = address, u = user, p = password
        attempt {
            try await jf.signIn(address: a, user: u, password: p)
            finish()
        }
    }

    private func quickConnect(_ jf: JellyfinSource) {
        let a = address
        attempt {
            let q = try await jf.quickConnectStart(address: a)
            pendingCode = q.code
            for _ in 0..<100 { // about five minutes
                try await Task.sleep(nanoseconds: 3_000_000_000)
                if try await jf.quickConnectPoll(q) { finish(); return }
            }
            throw DipashError.message("The code expired. Try again.")
        }
    }

    private func signInPlex(_ plex: PlexSource) {
        attempt {
            let pin = try await plex.startSignIn()
            pendingCode = pin.code
            openURL(pin.authUrl)
            for _ in 0..<300 { // about ten minutes
                try await Task.sleep(nanoseconds: 2_000_000_000)
                if try await plex.checkSignIn(pin) { finish(); return }
            }
            throw DipashError.message("The sign-in link expired. Try again.")
        }
    }

    private func connect(_ dav: WebDavSource) {
        let a = address, u = user, p = password
        attempt {
            try await dav.connect(address: a, user: u, password: p)
            finish()
        }
    }
}

// ---------------------------------------------------------------- Browsing

/// One level of a source: libraries, a poster grid, seasons, episode rows or files.
@MainActor
struct SourceFolderView: View {
    @EnvironmentObject var app: AppModel
    @EnvironmentObject var play: PlayCoordinator
    let source: MediaSource
    let node: SourceNode?
    var onAddAnother: (() -> Void)? = nil
    var onSignedOut: (() -> Void)? = nil

    @State private var items: [SourceNode] = []
    @State private var loading = true
    @State private var loaded = false
    @State private var error: String?
    @State private var opening: String?
    @State private var reload = 0

    private var posters: [SourceNode] { items.filter { $0.style == .poster } }
    private var rows: [SourceNode] { items.filter { $0.style != .poster } }
    private var columns: [GridItem] { [GridItem(.adaptive(minimum: 104, maximum: 180), spacing: 12, alignment: .top)] }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 12) {
                if node == nil, let s = source.status {
                    Text(s).font(.footnote).foregroundStyle(Theme.secondary)
                }
                if let e = error {
                    VStack(alignment: .leading, spacing: 8) {
                        Text(e).font(.subheadline).foregroundStyle(.red)
                        Button("Try again") { error = nil; loaded = false; reload += 1 }
                            .font(.subheadline.weight(.semibold))
                    }
                }
                if loading && items.isEmpty {
                    ForEach(0..<6, id: \.self) { _ in Shimmer(corner: 14).frame(height: 56) }
                }
                if !posters.isEmpty {
                    LazyVGrid(columns: columns, alignment: .leading, spacing: 16) {
                        ForEach(posters) { n in posterCell(n) }
                    }
                }
                LazyVStack(spacing: 8) {
                    ForEach(rows) { n in row(n) }
                }
                if !loading && items.isEmpty && error == nil {
                    EmptyState(systemImage: "film.stack", title: "Nothing to play here",
                               message: node == nil ? "No libraries or videos found." : "This folder has no videos or sub-folders.")
                }
                if node == nil { footer }
            }
            .padding(.horizontal, 20)
            .padding(.vertical, 12)
        }
        .background(Theme.background)
        .navigationTitle(node?.name ?? source.title)
        .navigationBarTitleDisplayMode(.inline)
        .task(id: reload) {
            guard !loaded else { return }
            await load()
        }
    }

    // ---- cells

    private func posterCell(_ n: SourceNode) -> some View {
        let label = VStack(alignment: .leading, spacing: 3) {
            ZStack {
                SourceImage(url: n.poster, fallback: n.name, headers: n.poster.map { source.headersFor($0) } ?? [:])
                if opening == n.id { Color.black.opacity(0.35); ProgressView().tint(.white) }
            }
            .aspectRatio(2.0 / 3.0, contentMode: .fit)
            .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
            Text(n.name).font(.subheadline.weight(.medium)).foregroundStyle(Theme.text).lineLimit(1).padding(.top, 4)
            if let d = n.detail { Text(d).font(.caption).foregroundStyle(Theme.secondary).lineLimit(1) }
        }
        return Group {
            if n.folder {
                NavigationLink(value: WatchRoute.folder(source.id, n)) { label }
            } else {
                Button { open(n) } label: { label }
            }
        }
        .buttonStyle(PressableStyle())
    }

    @ViewBuilder private func row(_ n: SourceNode) -> some View {
        if n.folder {
            NavigationLink(value: WatchRoute.folder(source.id, n)) { rowLabel(n) }.buttonStyle(.plain)
        } else {
            Button { open(n) } label: { rowLabel(n) }.buttonStyle(.plain)
        }
    }

    private func rowLabel(_ n: SourceNode) -> some View {
        HStack(spacing: 14) {
            if n.style == .episode {
                Text(n.label ?? "").font(.subheadline.weight(.semibold)).foregroundStyle(Theme.gold).frame(width: 60, alignment: .leading)
            } else if n.style == .file {
                Image(systemName: n.folder ? "folder.fill" : "film").font(.system(size: 18))
                    .foregroundStyle(n.folder ? Theme.gold : Theme.secondary).frame(width: 24)
            }
            VStack(alignment: .leading, spacing: 3) {
                Text(n.name).font(n.style == .row ? .headline : .subheadline.weight(.medium)).foregroundStyle(Theme.text).lineLimit(2)
                if n.style == .episode, let o = n.overview {
                    Text(o).font(.caption).foregroundStyle(Theme.secondary).lineLimit(2)
                } else if let d = n.detail {
                    Text(d).font(.caption).foregroundStyle(Theme.secondary)
                }
            }
            Spacer(minLength: 0)
            if opening == n.id {
                ProgressView()
            } else if n.folder {
                Image(systemName: "chevron.right").font(.footnote.weight(.semibold)).foregroundStyle(Theme.secondary)
            } else {
                Image(systemName: "play.fill").foregroundStyle(Theme.gold)
            }
        }
        .padding(.horizontal, 16)
        .padding(.vertical, n.style == .row ? 18 : 13)
        .background(Theme.surface, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
        .contentShape(Rectangle())
    }

    @ViewBuilder private var footer: some View {
        VStack(alignment: .leading, spacing: 4) {
            Divider().padding(.vertical, 8)
            if let dav = source as? WebDavSource {
                Button("Add another folder") { onAddAnother?() }
                let labels = dav.labels
                if labels.count <= 1 {
                    Button("Remove this folder", role: .destructive) { source.signOut(); onSignedOut?() }
                } else {
                    ForEach(Array(labels.enumerated()), id: \.offset) { i, label in
                        Button("Remove \(label)", role: .destructive) {
                            dav.removeLocation(i)
                            if source.status == nil { onSignedOut?() } else { items = []; loaded = false; reload += 1 }
                        }
                        .lineLimit(1)
                    }
                }
            } else {
                Button("Sign out", role: .destructive) { source.signOut(); onSignedOut?() }
            }
        }
        .font(.subheadline.weight(.semibold))
        .buttonStyle(.borderless)
        .padding(.top, 8)
    }

    // ---- loading

    private func load() async {
        loading = true
        error = nil
        do {
            let list: [SourceNode]
            if let n = node { list = try await source.children(n) } else { list = try await source.root() }
            items = list
            loaded = true
            loading = false
            await hideEmptyFolders(list)
        } catch is CancellationError {
            loading = false
        } catch {
            self.error = error.localizedDescription
            loading = false
        }
    }

    /// WebDAV: folders show at once; meanwhile, four at a time, each is checked for videos and the ones without
    /// any (audiobooks, ebooks) quietly leave the list.
    private func hideEmptyFolders(_ list: [SourceNode]) async {
        guard let dav = source as? WebDavSource else { return }
        let folders = list.filter { $0.folder && $0.kind != "location" }
        var i = 0
        while i < folders.count {
            if Task.isCancelled { return }
            let chunk = Array(folders[i..<min(i + 4, folders.count)])
            await withTaskGroup(of: (String, Bool).self) { g in
                for f in chunk { g.addTask { @MainActor in (f.id, await dav.hasVideos(f)) } }
                for await (id, keep) in g where !keep {
                    withAnimation { items.removeAll { $0.id == id } }
                }
            }
            i += 4
        }
    }

    private func open(_ n: SourceNode) {
        guard opening == nil else { return }
        opening = n.id
        Task {
            do {
                let p = try await source.playable(n)
                await SourcePlayback.start(p, app: app, play: play)
            } catch {
                self.error = error.localizedDescription
            }
            opening = nil
        }
    }
}

// ---------------------------------------------------------------- Playlists

@MainActor
struct PlaylistsView: View {
    @EnvironmentObject var app: AppModel
    @State private var lists: [SavedPlaylist] = []
    @State private var name = ""
    @State private var url = ""
    @State private var busy = false
    @State private var error: String?
    @State private var message: String?

    var body: some View {
        Form {
            if !lists.isEmpty {
                Section {
                    ForEach(lists) { p in
                        NavigationLink(value: WatchRoute.playlist(p)) {
                            Text(p.name).font(.headline).foregroundStyle(Theme.text).lineLimit(1)
                        }
                        .swipeActions { Button("Remove", role: .destructive) { remove(p) } }
                        .contextMenu { Button("Remove \(p.name)", role: .destructive) { remove(p) } }
                    }
                }
            }
            Section {
                Text("Paste the address of an M3U or M3U8 playlist you're allowed to use. It's kept in this iPhone's Keychain, since addresses can include a login.")
                    .font(.subheadline).foregroundStyle(Theme.secondary)
                TextField("Name (optional)", text: $name)
                TextField("Playlist address", text: $url)
                    .textInputAutocapitalization(.never).autocorrectionDisabled().keyboardType(.URL)
                if busy {
                    HStack { Spacer(); ProgressView(); Spacer() }
                } else {
                    Button("Add playlist") { add() }.disabled(url.trimmingCharacters(in: .whitespaces).isEmpty)
                }
                if let e = error { Text(e).font(.footnote).foregroundStyle(.red) }
                if let m = message { Text(m).font(.footnote).foregroundStyle(Theme.gold) }
            } header: { Text("Add a playlist") }
        }
        .scrollContentBackground(.hidden)
        .background(Theme.background)
        .navigationTitle("Playlists")
        .navigationBarTitleDisplayMode(.inline)
        .onAppear { lists = app.sources.playlists.playlists }
    }

    private func add() {
        let n = name, u = url
        busy = true; error = nil; message = nil
        Task {
            do {
                let count = try await app.sources.playlists.add(name: n, url: u)
                message = "Added: \(count) entries"
                name = ""; url = ""
            } catch {
                self.error = error.localizedDescription
            }
            lists = app.sources.playlists.playlists
            busy = false
        }
    }

    private func remove(_ p: SavedPlaylist) {
        app.sources.playlists.remove(p.url)
        lists = app.sources.playlists.playlists
    }
}

/// One playlist: search, group headers, channel logos, and now/next from the TV guide when asked.
@MainActor
struct PlaylistView: View {
    @EnvironmentObject var app: AppModel
    @EnvironmentObject var play: PlayCoordinator
    let playlist: SavedPlaylist

    @State private var entries: [PlaylistEntry] = []
    @State private var guideUrl: String?
    @State private var guide: [String: [Programme]] = [:]
    @State private var loading = true
    @State private var loaded = false
    @State private var guideBusy = false
    @State private var error: String?
    @State private var message: String?
    @State private var query = ""

    private static let limit = 2000

    private struct Item: Identifiable { let id: Int; let entry: PlaylistEntry }
    private struct EntryGroup: Identifiable { let id: Int; let name: String?; var items: [Item] }

    private var visible: [PlaylistEntry] {
        let q = query.trimmingCharacters(in: .whitespaces)
        if q.isEmpty { return entries }
        return entries.filter { $0.name.localizedCaseInsensitiveContains(q) || ($0.group?.localizedCaseInsensitiveContains(q) ?? false) }
    }

    /// Consecutive entries of the same group under one header, as Android shows them.
    private func groups(_ list: [PlaylistEntry]) -> [EntryGroup] {
        var out: [EntryGroup] = []
        for (i, e) in list.enumerated() {
            if let last = out.last, last.name == e.group || e.group == nil {
                out[out.count - 1].items.append(Item(id: i, entry: e))
            } else {
                out.append(EntryGroup(id: i, name: e.group, items: [Item(id: i, entry: e)]))
            }
        }
        return out
    }

    var body: some View {
        let all = visible
        let shown = Array(all.prefix(Self.limit))
        let now = Int64(Date().timeIntervalSince1970 * 1000)
        List {
            if guideUrl != nil && guide.isEmpty {
                if guideBusy {
                    HStack(spacing: 10) { ProgressView(); Text("Loading the TV guide…").font(.footnote).foregroundStyle(Theme.secondary) }
                } else {
                    Button("Show what's on now (TV guide)") { loadGuide() }
                }
            }
            if let m = message { Text(m).font(.footnote).foregroundStyle(Theme.secondary) }
            if let e = error { Text(e).foregroundStyle(.red) }
            if loading { HStack { Spacer(); ProgressView(); Spacer() } }
            ForEach(groups(shown)) { g in
                Section {
                    ForEach(g.items) { item in
                        Button { SourcePlayback.playEntry(item.entry, from: playlist, app: app, play: play) } label: {
                            entryRow(item.entry, now: now)
                        }
                    }
                } header: {
                    if let n = g.name { Text(n) }
                }
            }
            if all.count > shown.count {
                Text("Showing the first \(shown.count). Search to narrow it down.").font(.footnote).foregroundStyle(Theme.secondary)
            }
        }
        .scrollContentBackground(.hidden)
        .background(Theme.background)
        .searchable(text: $query, prompt: "Search \(entries.count) entries")
        .navigationTitle(playlist.name)
        .navigationBarTitleDisplayMode(.inline)
        .task {
            guard !loaded else { return }
            await load()
        }
    }

    private func entryRow(_ e: PlaylistEntry, now: Int64) -> some View {
        HStack(spacing: 12) {
            if let logo = e.logo {
                Artwork(url: logo, fallback: "", contentMode: .fit, maxPixels: 160)
                    .frame(width: 40, height: 40)
                    .clipShape(RoundedRectangle(cornerRadius: 6, style: .continuous))
            }
            VStack(alignment: .leading, spacing: 2) {
                Text(e.name).foregroundStyle(Theme.text).lineLimit(1)
                if let line = guideLine(e, now: now) {
                    Text(line).font(.caption).foregroundStyle(Theme.secondary).lineLimit(1)
                }
            }
        }
    }

    private static let clock: DateFormatter = {
        let f = DateFormatter()
        f.dateFormat = "HH:mm"
        return f
    }()

    private func guideLine(_ e: PlaylistEntry, now: Int64) -> String? {
        guard !guide.isEmpty, let id = e.tvgId else { return nil }
        let nn = EPG.nowNext(guide[id], now: now)
        var parts: [String] = []
        if let n = nn.now { parts.append("Now: \(n.title)") }
        if let n = nn.next { parts.append("Next \(Self.clock.string(from: Date(timeIntervalSince1970: Double(n.start) / 1000))): \(n.title)") }
        return parts.isEmpty ? nil : parts.joined(separator: "  ·  ")
    }

    private func load() async {
        loading = true
        do {
            let p = try await app.sources.playlists.fetch(playlist.url)
            entries = p.entries
            guideUrl = p.guideUrl
            loaded = true
        } catch is CancellationError {
        } catch {
            self.error = error.localizedDescription
        }
        loading = false
    }

    /// Only on request: guides can be large downloads.
    private func loadGuide() {
        guard let url = guideUrl else { return }
        let ids = Set(entries.compactMap { $0.tvgId })
        if ids.isEmpty { error = "This playlist's channels have no guide ids"; return }
        guideBusy = true
        error = nil
        Task {
            do {
                let g = try await app.sources.epg.load(url, channels: ids)
                guide = g
                message = g.isEmpty ? "The guide has nothing for these channels right now" : nil
            } catch {
                self.error = error.localizedDescription
            }
            guideBusy = false
        }
    }
}

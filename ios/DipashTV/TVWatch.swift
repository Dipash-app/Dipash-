import SwiftUI

// The Watch tab on the TV: the user's own sources (Jellyfin, Emby, Plex, WebDAV) and M3U playlists, the same
// models and Keychain logins as the iPhone's Watch tab (AppModel.sources). Logins arrive from the phone with
// Set up from your phone, or are typed here.

/// Pages pushed inside the Watch tab.
enum TVWatchRoute: Hashable {
    case source(String)
    case folder(String, SourceNode)
    case playlists
    case playlist(SavedPlaylist)
    case link
}

/// Starting playback from a source or playlist, exactly as the iPhone does (MediaSourcesViews' SourcePlayback):
/// remembered on the Watch tab, resumed from this device's place or the server's (whichever is newer), and played
/// with the source's login headers.
@MainActor
enum TVSourcePlay {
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

    /// A playlist entry plays like a link; the channel logo is its cover.
    static func playEntry(_ e: PlaylistEntry, from playlist: SavedPlaylist, app: AppModel, play: PlayCoordinator) {
        guard let u = URL(string: e.url) else { app.alert = "This entry's address isn't valid."; return }
        let key = "link:\(e.url)"
        app.touchRecent(RecentVideo(key: key, name: e.name, origin: playlist.name, url: e.url, bookmark: nil, updatedAt: Date(), poster: e.logo))
        play.playLocal(key: key, name: e.name, url: u, origin: playlist.name, app: app)
    }

    /// From Continue Watching or Recently Played: sources with their current login; links as they were.
    static func open(_ v: RecentVideo, app: AppModel, play: PlayCoordinator) {
        guard let s = v.url, let u = URL(string: s) else { app.alert = "This video can't be opened on Apple TV."; return }
        if MediaSources.isSourceKey(v.key) {
            let p = SourcePlayable(url: u, title: v.name, key: v.key, origin: v.origin, headers: app.sources.headersFor(s), poster: v.poster)
            Task { await start(p, app: app, play: play) }
        } else {
            app.touchRecent(v)
            play.playLocal(key: v.key, name: v.name, url: u, origin: v.origin, app: app)
        }
    }
}

// ---------------------------------------------------------------- The tab

struct TVWatchView: View {
    @EnvironmentObject var app: AppModel
    @EnvironmentObject var play: PlayCoordinator
    /// Bumped when the tab shows again, so source tiles re-read their sign-in state from the Keychain.
    @State private var refresh = 0

    private struct Tile: Identifiable { let id: String; let icon: String; let title: String; let line: String; let route: TVWatchRoute }

    var body: some View {
        let _ = refresh
        let cont = WatchShelf.inProgress(app.library.recent, openableFiles: false)
        let recent = WatchShelf.recentlyPlayed(app.library.recent, excluding: Set(cont.map(\.key)), openableFiles: false)
        ScrollView(.vertical) {
            VStack(alignment: .leading, spacing: 48) {
                if Theme.journal {
                    TVJPaneHeading(kicker: "The collection", title: "Watch", sub: "Your own servers, folders, playlists and links")
                        .padding(.horizontal, 80)
                }
                TVRow(heading: "Your sources") {
                    ForEach(tiles) { t in
                        NavigationLink(value: t.route) { TVWatchTile(icon: t.icon, title: t.title, line: t.line) }
                            .buttonStyle(.card)
                    }
                }
                if !cont.isEmpty {
                    TVRow(heading: "Continue Watching") {
                        ForEach(cont) { v in cover(v) }
                    }
                }
                if !recent.isEmpty {
                    TVRow(heading: "Recently Played") {
                        ForEach(recent) { v in cover(v) }
                    }
                }
                if cont.isEmpty && recent.isEmpty {
                    VStack(alignment: .leading, spacing: 14) {
                        Text("Nothing played yet").font(.title3.bold())
                        Text("Sign in to your Jellyfin, Emby or Plex server, add a WebDAV folder or an M3U playlist, or bring them all from your phone with Settings → Set up from your phone.")
                            .foregroundStyle(Theme.secondary).frame(maxWidth: 1100, alignment: .leading)
                    }
                    .padding(.horizontal, 80)
                }
            }
            .padding(.vertical, 30)
        }
        .navigationDestination(for: TVWatchRoute.self) { destination($0) }
        .onAppear { refresh += 1 }
    }

    private var tiles: [Tile] {
        let n = app.sources.playlists.playlists.count
        return app.sources.all.map { s in
            Tile(id: s.id, icon: s.id == "webdav" ? "externaldrive.fill" : "house.fill", title: s.title,
                 line: s.status ?? (s.id == "webdav" ? "NAS or cloud folder" : "Your own server"), route: .source(s.id))
        } + [Tile(id: "playlists", icon: "list.bullet", title: "Playlists", line: n == 0 ? "M3U / M3U8" : "\(n) saved", route: .playlists),
             Tile(id: "link", icon: "link", title: "Play a link", line: "MP4, MKV, HLS…", route: .link)]
    }

    private func cover(_ v: RecentVideo) -> some View {
        TVCoverCard(name: v.name, poster: v.poster,
                    headers: v.poster.flatMap { MediaSources.isSourceKey(v.key) ? app.sources.headersFor($0) : nil } ?? [:],
                    line: WatchShelf.detail(origin: v.origin, positionMs: v.positionMs, durationMs: v.durationMs),
                    fraction: v.durationMs > 0 && v.positionMs > 0 ? v.fraction : nil,
                    icon: MediaSources.isSourceKey(v.key) ? "house.fill" : (v.origin == "Link" ? "link" : "tv")) {
            TVSourcePlay.open(v, app: app, play: play)
        }
    }

    @ViewBuilder private func destination(_ route: TVWatchRoute) -> some View {
        switch route {
        case .source(let id): TVSourceHomeView(sourceId: id)
        case .folder(let id, let node):
            if let s = app.sources.source(id) { TVSourceFolderView(source: s, node: node) } else { Color.clear }
        case .playlists: TVPlaylistsView()
        case .playlist(let p): TVPlaylistView(playlist: p)
        case .link: TVLinkView()
        }
    }
}

/// A source tile: icon, name and its state.
struct TVWatchTile: View {
    let icon: String
    let title: String
    let line: String

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            Image(systemName: icon).font(.system(size: 30, weight: .semibold)).foregroundStyle(Theme.onGold)
                .frame(width: 70, height: 70)
                .background(Theme.gold, in: Circle())
            Spacer(minLength: 0)
            Text(title).font(.headline).foregroundStyle(Theme.text).lineLimit(1)
            Text(line).font(.caption).foregroundStyle(Theme.secondary).lineLimit(2).padding(.top, 4)
        }
        .padding(28)
        .frame(width: 360, height: 240, alignment: .leading)
        .background(Theme.surface)
    }
}

/// A poster cover for a video from a source or playlist, with how far along it is.
struct TVCoverCard: View {
    let name: String
    let poster: String?
    var headers: [String: String] = [:]
    var line: String? = nil
    var fraction: Double? = nil
    var icon: String = "film"
    let action: () -> Void
    @FocusState private var focused: Bool

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            Button(action: action) {
                ZStack {
                    if poster != nil {
                        TVSourceImage(url: poster, fallback: name, headers: headers)
                    } else {
                        ArtworkPlaceholder(seed: name)
                        VStack(spacing: 14) {
                            Image(systemName: icon).font(.system(size: 44)).foregroundStyle(Theme.gold)
                            Text(name).font(.callout.weight(.medium)).foregroundStyle(Color.white.opacity(0.85))
                                .multilineTextAlignment(.center).lineLimit(3).padding(.horizontal, 14)
                        }
                    }
                }
                .frame(width: 240, height: 360)
                .clipped()
                .overlay(alignment: .bottom) {
                    if let f = fraction {
                        GeometryReader { g in
                            ZStack(alignment: .leading) {
                                Rectangle().fill(.black.opacity(0.5))
                                Rectangle().fill(Theme.gold).frame(width: g.size.width * min(1, max(0.02, f)))
                            }
                        }
                        .frame(height: 6)
                    }
                }
            }
            .buttonStyle(.card)
            .focused($focused)
            .accessibilityLabel(name)
            Text(name).font(.callout.weight(.semibold)).foregroundStyle(focused ? Theme.text : Theme.secondary).lineLimit(1)
            if let l = line, !l.isEmpty { Text(l).font(.caption).foregroundStyle(Theme.secondary).lineLimit(1) }
        }
        .frame(width: 240, alignment: .leading)
    }
}

/// A picture from a source. Pictures that need the server's login (Plex) are fetched with its headers and kept in
/// the shared image memory; others load like any artwork.
struct TVSourceImage: View {
    let url: String?
    let fallback: String
    var headers: [String: String] = [:]
    @State private var image: UIImage?

    var body: some View {
        if headers.isEmpty {
            Artwork(url: url, fallback: fallback, maxPixels: 600)
        } else {
            ArtworkPlaceholder(seed: fallback)
                .overlay {
                    if let img = image {
                        Image(uiImage: img).resizable().aspectRatio(contentMode: .fill)
                    } else {
                        Text(fallback).font(.callout.weight(.medium)).foregroundStyle(Color.white.opacity(0.85))
                            .multilineTextAlignment(.center).lineLimit(3).padding(12)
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
              let img = ImageLoader.decode(r.data, maxPixels: 600) else { return }
        ImageMemory.shared.put(s, img)
        image = img
    }
}

// ---------------------------------------------------------------- A source's first page

/// The sign-in form while not connected (or while adding another WebDAV folder), else the top level.
struct TVSourceHomeView: View {
    @EnvironmentObject var app: AppModel
    let sourceId: String
    @State private var connected: Bool?
    @State private var adding = false

    var body: some View {
        Group {
            if let s = app.sources.source(sourceId), let c = connected {
                if !c || adding {
                    let cancel: (() -> Void)? = adding ? { adding = false } : nil
                    TVSourceSignInView(source: s, onDone: {
                        adding = false
                        connected = s.status != nil
                    }, onCancel: cancel)
                } else {
                    TVSourceFolderView(source: s, node: nil, onAddAnother: { adding = true }, onSignedOut: { connected = s.status != nil })
                        .id(s.status ?? "")
                }
            } else {
                Color.clear
            }
        }
        .onAppear { if connected == nil { connected = app.sources.source(sourceId)?.status != nil } }
    }
}

// ---------------------------------------------------------------- Sign-in forms

/// Jellyfin and Emby: address, user name and password (or Jellyfin's Quick Connect). Plex: a short code to enter at
/// plex.tv/link on a phone or computer. WebDAV: folder address and an optional login. Only what the iPhone keeps is
/// kept, in this Apple TV's Keychain (by the Core source classes); passwords for Jellyfin and Emby are not stored.
struct TVSourceSignInView: View {
    let source: MediaSource
    let onDone: () -> Void
    var onCancel: (() -> Void)? = nil

    @State private var address = ""
    @State private var user = ""
    @State private var password = ""
    @State private var busy = false
    @State private var error: String?
    @State private var pendingCode: String?
    @State private var pendingHint: String?
    @State private var waitTask: Task<Void, Never>?

    var body: some View {
        ScrollView(.vertical) {
            VStack(alignment: .leading, spacing: 28) {
                Text(source is WebDavSource ? "Add a WebDAV folder" : "Sign in to \(source.title)").font(Theme.display(52)).foregroundStyle(Theme.text)
                if let jf = source as? JellyfinSource {
                    mediaServerForm(jf)
                } else if let plex = source as? PlexSource {
                    plexForm(plex)
                } else if let dav = source as? WebDavSource {
                    webDavForm(dav)
                }
                if let e = error { Text(e).foregroundStyle(.red) }
                if let cancel = onCancel {
                    Button("Cancel") { waitTask?.cancel(); cancel() }
                }
            }
            .frame(maxWidth: 1200, alignment: .leading)
            .padding(80)
        }
        .onDisappear { waitTask?.cancel() }
    }

    private func explain(_ s: String) -> some View {
        Text(s).font(.callout).foregroundStyle(Theme.secondary).frame(maxWidth: 1100, alignment: .leading)
    }

    private func field(_ label: String, _ text: Binding<String>, url: Bool = false) -> some View {
        TextField(label, text: text)
            .textInputAutocapitalization(.never)
            .autocorrectionDisabled()
            .keyboardType(url ? .URL : .default)
    }

    /// A code the user types elsewhere, shown large, while waiting for approval.
    private func pending(_ code: String, _ hint: String) -> some View {
        VStack(alignment: .leading, spacing: 18) {
            Text(hint).font(.headline).foregroundStyle(Theme.text)
            Text(code).font(.system(size: 96, weight: .bold, design: .monospaced)).tracking(8).foregroundStyle(Theme.gold)
            HStack(spacing: 20) {
                ProgressView()
                Text("Waiting for approval…").foregroundStyle(Theme.secondary)
                Button("Cancel") { stopWaiting() }
            }
        }
    }

    @ViewBuilder private func mediaServerForm(_ jf: JellyfinSource) -> some View {
        let name = jf.kind.title
        explain("Sign in to your own \(name) server to browse and play your films and shows. Only the session it returns is kept, in this Apple TV's Keychain; your password isn't stored. What you watch is reported back to the server.")
        field("Server address, e.g. http://192.168.1.10:8096", $address, url: true)
        if let code = pendingCode {
            pending(code, pendingHint ?? "")
        } else {
            field("User name", $user)
            SecureField("Password", text: $password)
            if busy {
                ProgressView()
            } else {
                HStack(spacing: 24) {
                    Button("Sign in") { signIn(jf) }
                        .disabled(address.trimmingCharacters(in: .whitespaces).isEmpty || user.trimmingCharacters(in: .whitespaces).isEmpty)
                    if jf.kind == .jellyfin {
                        Button("Quick Connect") { quickConnect(jf) }
                            .disabled(address.trimmingCharacters(in: .whitespaces).isEmpty)
                    }
                }
            }
        }
    }

    @ViewBuilder private func plexForm(_ plex: PlexSource) -> some View {
        explain("Sign in with your Plex account on your phone or computer; Dipash never sees your password. Your servers then appear here, and what you watch is reported back to Plex.")
        if let code = pendingCode {
            pending(code, pendingHint ?? "")
        } else if busy {
            ProgressView()
        } else {
            Button("Get a sign-in code") { signInPlex(plex) }
        }
    }

    @ViewBuilder private func webDavForm(_ dav: WebDavSource) -> some View {
        explain("A WebDAV folder on your NAS, Nextcloud or another server. The login is kept in this Apple TV's Keychain and only sent to that server.")
        field("Folder address, e.g. https://nas.local/webdav/Movies/", $address, url: true)
        field("User name (optional)", $user)
        SecureField("Password", text: $password)
        if busy {
            ProgressView()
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

    /// Asks until the code is approved on another signed-in device, about five minutes at most, only while shown.
    private func quickConnect(_ jf: JellyfinSource) {
        let a = address
        attempt {
            let q = try await jf.quickConnectStart(address: a)
            pendingHint = "In Jellyfin on a signed-in device, open Quick Connect and enter this code:"
            pendingCode = q.code
            for _ in 0..<100 {
                try await Task.sleep(nanoseconds: 3_000_000_000)
                if try await jf.quickConnectPoll(q) { finish(); return }
            }
            throw DipashError.message("The code expired. Try again.")
        }
    }

    /// Plex's short code for TVs (plex.tv/link); asked about every two seconds while shown, ten minutes at most.
    private func signInPlex(_ plex: PlexSource) {
        attempt {
            let pin = try await plex.startSignIn(strong: false)
            pendingHint = "On your phone or computer, go to plex.tv/link and enter:"
            pendingCode = pin.code
            for _ in 0..<300 {
                try await Task.sleep(nanoseconds: 2_000_000_000)
                if try await plex.checkSignIn(pin) { finish(); return }
            }
            throw DipashError.message("The code expired. Try again.")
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

/// One level of a source: libraries, a poster grid, seasons, episodes or files.
struct TVSourceFolderView: View {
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
    private let columns = Array(repeating: GridItem(.fixed(240), spacing: 48, alignment: .top), count: 6)

    var body: some View {
        ScrollView(.vertical) {
            VStack(alignment: .leading, spacing: 28) {
                VStack(alignment: .leading, spacing: 8) {
                    Text(node?.name ?? source.title).font(Theme.display(52)).foregroundStyle(Theme.text).lineLimit(2)
                    if node == nil, let s = source.status { Text(s).font(.callout).foregroundStyle(Theme.secondary) }
                }
                if let e = error {
                    VStack(alignment: .leading, spacing: 16) {
                        Text(e).foregroundStyle(.red)
                        Button("Try again") { error = nil; loaded = false; reload += 1 }
                    }
                }
                if loading && items.isEmpty { ProgressView().frame(maxWidth: .infinity).padding(40) }
                if !posters.isEmpty {
                    LazyVGrid(columns: columns, alignment: .leading, spacing: 56) {
                        ForEach(posters) { n in posterCell(n) }
                    }
                    .focusSection()
                }
                if !rows.isEmpty {
                    LazyVStack(alignment: .leading, spacing: 18) {
                        ForEach(rows) { n in row(n) }
                    }
                    .focusSection()
                }
                if !loading && items.isEmpty && error == nil {
                    Text(node == nil ? "No libraries or videos found." : "This folder has no videos or sub-folders.")
                        .foregroundStyle(Theme.secondary)
                }
                if node == nil { footer }
            }
            .padding(.horizontal, 80)
            .padding(.vertical, 50)
        }
        .scrollClipDisabled()
        .task(id: reload) {
            guard !loaded else { return }
            await load()
        }
    }

    // ---- cells

    @ViewBuilder private func posterCell(_ n: SourceNode) -> some View {
        let headers = n.poster.map { source.headersFor($0) } ?? [:]
        if n.folder {
            VStack(alignment: .leading, spacing: 10) {
                NavigationLink(value: TVWatchRoute.folder(source.id, n)) {
                    TVSourceImage(url: n.poster, fallback: n.name, headers: headers).frame(width: 240, height: 360)
                }
                .buttonStyle(.card)
                .accessibilityLabel(n.name)
                caption(n)
            }
            .frame(width: 240, alignment: .leading)
        } else {
            VStack(alignment: .leading, spacing: 10) {
                Button { open(n) } label: {
                    ZStack {
                        TVSourceImage(url: n.poster, fallback: n.name, headers: headers)
                        if opening == n.id { Color.black.opacity(0.4); ProgressView() }
                    }
                    .frame(width: 240, height: 360)
                }
                .buttonStyle(.card)
                .accessibilityLabel(n.name)
                caption(n)
            }
            .frame(width: 240, alignment: .leading)
        }
    }

    private func caption(_ n: SourceNode) -> some View {
        VStack(alignment: .leading, spacing: 4) {
            Text(n.name).font(.callout.weight(.semibold)).foregroundStyle(Theme.text).lineLimit(1)
            if let d = n.detail, !d.isEmpty { Text(d).font(.caption).foregroundStyle(Theme.secondary).lineLimit(1) }
        }
    }

    @ViewBuilder private func row(_ n: SourceNode) -> some View {
        if n.folder {
            NavigationLink(value: TVWatchRoute.folder(source.id, n)) { rowLabel(n) }.buttonStyle(.card)
        } else {
            Button { open(n) } label: { rowLabel(n) }.buttonStyle(.card)
        }
    }

    private func rowLabel(_ n: SourceNode) -> some View {
        HStack(spacing: 24) {
            if n.style == .episode {
                Text(n.label ?? "").font(.headline).foregroundStyle(Theme.gold).frame(width: 110, alignment: .leading)
            } else if n.style == .file {
                Image(systemName: n.folder ? "folder.fill" : "film").font(.system(size: 30))
                    .foregroundStyle(n.folder ? Theme.gold : Theme.secondary).frame(width: 44)
            }
            VStack(alignment: .leading, spacing: 6) {
                Text(n.name).font(.headline).foregroundStyle(Theme.text).lineLimit(2)
                if n.style == .episode, let o = n.overview {
                    Text(o).font(.caption).foregroundStyle(Theme.secondary).lineLimit(2)
                } else if let d = n.detail {
                    Text(d).font(.caption).foregroundStyle(Theme.secondary).lineLimit(1)
                }
            }
            Spacer(minLength: 0)
            if opening == n.id {
                ProgressView()
            } else {
                Image(systemName: n.folder ? "chevron.right" : "play.fill").foregroundStyle(n.folder ? Theme.secondary : Theme.gold)
            }
        }
        .padding(.horizontal, 32)
        .padding(.vertical, 24)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(Theme.surface)
    }

    @ViewBuilder private var footer: some View {
        HStack(spacing: 24) {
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
        .padding(.top, 20)
        .focusSection()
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
    /// any quietly leave the list (as on iPhone).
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
                    items.removeAll { $0.id == id }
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
                await TVSourcePlay.start(p, app: app, play: play)
            } catch {
                self.error = error.localizedDescription
            }
            opening = nil
        }
    }
}

// ---------------------------------------------------------------- Playlists

/// Saved M3U playlists, and a form to add one (its address is kept in the Keychain, since it can include a login).
struct TVPlaylistsView: View {
    @EnvironmentObject var app: AppModel
    @State private var lists: [SavedPlaylist] = []
    @State private var name = ""
    @State private var url = ""
    @State private var busy = false
    @State private var error: String?
    @State private var message: String?

    var body: some View {
        ScrollView(.vertical) {
            VStack(alignment: .leading, spacing: 28) {
                Text("Playlists").font(Theme.display(52)).foregroundStyle(Theme.text)
                if !lists.isEmpty {
                    VStack(alignment: .leading, spacing: 18) {
                        ForEach(lists) { p in
                            NavigationLink(value: TVWatchRoute.playlist(p)) {
                                HStack {
                                    Image(systemName: "list.bullet").foregroundStyle(Theme.gold)
                                    Text(p.name).font(.headline).foregroundStyle(Theme.text).lineLimit(1)
                                    Spacer(minLength: 0)
                                    Image(systemName: "chevron.right").foregroundStyle(Theme.secondary)
                                }
                                .padding(.horizontal, 32).padding(.vertical, 24)
                                .frame(maxWidth: .infinity, alignment: .leading)
                                .background(Theme.surface)
                            }
                            .buttonStyle(.card)
                        }
                    }
                    .focusSection()
                }
                Text("Add a playlist").font(Theme.ui(34, .semibold)).foregroundStyle(Theme.text).padding(.top, 20)
                Text("The address of an M3U or M3U8 playlist you're allowed to use. It's kept in this Apple TV's Keychain, since addresses can include a login.")
                    .font(.callout).foregroundStyle(Theme.secondary)
                TextField("Name (optional)", text: $name)
                TextField("Playlist address", text: $url)
                    .textInputAutocapitalization(.never).autocorrectionDisabled().keyboardType(.URL)
                if busy {
                    ProgressView()
                } else {
                    Button("Add playlist") { add() }.disabled(url.trimmingCharacters(in: .whitespaces).isEmpty)
                }
                if let e = error { Text(e).foregroundStyle(.red) }
                if let m = message { Text(m).foregroundStyle(Theme.gold) }
            }
            .frame(maxWidth: 1300, alignment: .leading)
            .padding(80)
        }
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
}

/// One playlist: search, group headers, channel logos, and now/next from the TV guide when asked.
struct TVPlaylistView: View {
    @EnvironmentObject var app: AppModel
    @EnvironmentObject var play: PlayCoordinator
    @Environment(\.dismiss) private var dismiss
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

    var body: some View {
        let all = WatchShelf.search(entries, query)
        let shown = Array(all.prefix(Self.limit))
        let now = Int64(Date().timeIntervalSince1970 * 1000)
        List {
            Section {
                if guideUrl != nil && guide.isEmpty {
                    if guideBusy {
                        HStack(spacing: 16) { ProgressView(); Text("Loading the TV guide…").foregroundStyle(Theme.secondary) }
                    } else {
                        Button("Show what's on now (TV guide)") { loadGuide() }
                    }
                }
                if let m = message { Text(m).foregroundStyle(Theme.secondary) }
                if let e = error { Text(e).foregroundStyle(.red) }
                if loading { ProgressView() }
            }
            ForEach(WatchShelf.groups(shown)) { g in
                Section {
                    ForEach(g.items) { item in
                        Button { TVSourcePlay.playEntry(item.entry, from: playlist, app: app, play: play) } label: {
                            entryRow(item.entry, now: now)
                        }
                    }
                } header: {
                    if let n = g.name { Text(n) }
                }
            }
            Section {
                if all.count > shown.count {
                    Text("Showing the first \(shown.count). Search to narrow it down.").foregroundStyle(Theme.secondary)
                }
                Button("Remove this playlist", role: .destructive) {
                    app.sources.playlists.remove(playlist.url)
                    dismiss()
                }
            }
        }
        .searchable(text: $query, prompt: "Search \(entries.count) entries")
        .navigationTitle(playlist.name)
        .task {
            guard !loaded else { return }
            await load()
        }
    }

    private func entryRow(_ e: PlaylistEntry, now: Int64) -> some View {
        HStack(spacing: 24) {
            if let logo = e.logo {
                Artwork(url: logo, fallback: "", contentMode: .fit, maxPixels: 200)
                    .frame(width: 80, height: 80)
                    .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
            }
            VStack(alignment: .leading, spacing: 4) {
                Text(e.name).lineLimit(1)
                if let line = guideLine(e, now: now) {
                    Text(line).font(.caption).foregroundStyle(.secondary).lineLimit(1)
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

// ---------------------------------------------------------------- Play a link

/// "Play a link": typed with the TV keyboard, dictated, or with the iPhone's keyboard; Play stays off until it's
/// a web address.
struct TVLinkView: View {
    @EnvironmentObject var app: AppModel
    @EnvironmentObject var play: PlayCoordinator
    @State private var text = ""

    private var link: URL? {
        let t = text.trimmingCharacters(in: .whitespacesAndNewlines)
        guard let u = URL(string: t), let scheme = u.scheme?.lowercased(), ["http", "https"].contains(scheme), u.host != nil else { return nil }
        return u
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 28) {
            Text("Play a link").font(Theme.display(52)).foregroundStyle(Theme.text)
            TextField("https://…/video.mp4", text: $text)
                .textInputAutocapitalization(.never).autocorrectionDisabled().keyboardType(.URL)
                .onSubmit { if let u = link { start(u) } }
            if !text.trimmingCharacters(in: .whitespaces).isEmpty && link == nil {
                Text("Enter a link starting with http:// or https://").foregroundStyle(.red)
            }
            Button { if let u = link { start(u) } } label: { Label("Play", systemImage: "play.fill") }
                .disabled(link == nil)
            Text("MP4, MKV, HLS and other video links play here; Dipash remembers where you stopped.")
                .font(.callout).foregroundStyle(Theme.secondary)
        }
        .frame(maxWidth: 1200, alignment: .leading)
        .padding(80)
    }

    private func start(_ u: URL) {
        let t = u.absoluteString
        let name = u.deletingPathExtension().lastPathComponent.removingPercentEncoding.flatMap { $0.isEmpty ? nil : $0 } ?? u.host ?? "Link"
        let v = RecentVideo(key: "link:\(t)", name: name, origin: "Link", url: t, bookmark: nil, updatedAt: Date())
        app.touchRecent(v)
        play.playLocal(key: v.key, name: v.name, url: u, origin: "Link", app: app)
    }
}

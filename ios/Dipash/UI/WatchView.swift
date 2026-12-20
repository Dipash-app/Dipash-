import SwiftUI
import UniformTypeIdentifiers

/// Like Android's Watch tab: open a video or a link, the user's own sources (Jellyfin, Emby, Plex, WebDAV) and
/// M3U playlists, then Continue Watching and Recently Played as covers.
struct WatchView: View {
    var body: some View {
        NavigationStack {
            WatchContent(section: .all)
                .navigationTitle("Watch")
                .watchDestinations()
        }
    }
}

/// What the Watch page shows: everything (classic), or one part of the Cinema Journal Collection (Android `WatchSection`).
enum WatchSection { case all, played, sources }

/// The Watch page's content. `.played` is the Journal's Watching tab (Continue Watching, Recently Played);
/// `.sources` its Sources tab (Open a video, Play a link, your servers and Playlists).
struct WatchContent: View {
    @EnvironmentObject var app: AppModel
    @EnvironmentObject var play: PlayCoordinator
    var section: WatchSection = .all
    @State private var picking = false
    @State private var linkSheet = false
    /// Bumped when the tab shows again, so source tiles re-read their sign-in state.
    @State private var refresh = 0

    private static let videoTypes: [UTType] = {
        var t: [UTType] = [.movie, .video, .mpeg4Movie, .quickTimeMovie, .audiovisualContent]
        for ext in ["mkv", "avi", "webm", "ts", "m2ts", "flv", "wmv", "m4v"] { if let u = UTType(filenameExtension: ext) { t.append(u) } }
        return t
    }()

    private var grid: [GridItem] { [GridItem(.adaptive(minimum: 100, maximum: 170), spacing: 12, alignment: .top)] }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 12) {
                if section != .played { sourcesPart }
                if section != .sources { playedPart }
            }
            .padding(.vertical, 12)
        }
        .background(Theme.background)
        .fileImporter(isPresented: $picking, allowedContentTypes: Self.videoTypes) { result in
            if case .success(let url) = result { openFile(url) }
        }
        .sheet(isPresented: $linkSheet) {
            LinkSheet { u in linkSheet = false; openLink(u) }
                .presentationDetents([.height(250)])
        }
        .onAppear { refresh += 1 }
    }

    /// Open a video, Play a link, your servers and Playlists.
    @ViewBuilder private var sourcesPart: some View {
        HStack(spacing: 12) {
            Button { picking = true } label: { WatchTile(icon: "play.fill", title: "Open a video", subtitle: "From this device") }
                .buttonStyle(PressableStyle())
            Button { linkSheet = true } label: { WatchTile(icon: "plus", title: "Play a link", subtitle: "MP4, MKV, HLS…") }
                .buttonStyle(PressableStyle())
        }
        .padding(.horizontal, 20)

        SectionTitle(text: "Your sources").padding(.top, 14)
        sourceTiles.padding(.horizontal, 20)
    }

    /// Continue Watching, then Recently Played (or the empty note).
    @ViewBuilder private var playedPart: some View {
        let cont = continueItems
        let recent = recentItems(excluding: Set(cont.map(\.id)))
        if !cont.isEmpty {
            SectionTitle(text: "Continue Watching").padding(.top, section == .played ? 8 : 20)
            covers(cont)
        }
        if !recent.isEmpty {
            // Cinema Journal's Watching tab: what sets these apart from Continue Watching.
            SectionTitle(text: "Recently Played", subtitle: section == .played ? "Finished, or stopped in the first 30 seconds" : nil)
                .padding(.top, cont.isEmpty && section == .played ? 8 : 20)
            covers(recent)
        }
        if cont.isEmpty && recent.isEmpty {
            EmptyState(systemImage: "play.fill", title: "Nothing played yet",
                       message: "Open a video from your phone or paste a link. Dipash remembers where you stopped.",
                       actionLabel: "Browse titles") {
                NotificationCenter.default.post(name: .dipashShowDiscover, object: nil)
            }
        }
    }

    // ---------- Tiles

    private struct SourceTile: Identifiable { let id: String; let icon: String; let title: String; let hint: String; let route: WatchRoute }

    private var sourceTiles: some View {
        let _ = refresh
        let tiles: [SourceTile] = app.sources.all.map { s in
            SourceTile(id: s.id, icon: "house.fill", title: s.title,
                       hint: s.status != nil ? "Connected" : (s.id == "webdav" ? "NAS or cloud folder" : "Your own server"),
                       route: .source(s.id))
        } + [SourceTile(id: "playlists", icon: "list.bullet", title: "Playlists", hint: playlistHint, route: .playlists)]
        return LazyVGrid(columns: [GridItem(.flexible(), spacing: 12), GridItem(.flexible(), spacing: 12)], spacing: 12) {
            ForEach(tiles) { t in
                NavigationLink(value: t.route) { WatchTile(icon: t.icon, title: t.title, subtitle: t.hint) }
                    .buttonStyle(PressableStyle())
            }
        }
    }

    private var playlistHint: String {
        let n = app.sources.playlists.playlists.count
        return n == 0 ? "M3U / M3U8" : "\(n) saved"
    }

    // ---------- Covers

    /// Every title in progress (add-on streams too) and the Watch tab's own videos in progress, newest first.
    private var continueItems: [WatchItem] {
        let titles = app.library.continueWatching.map { WatchItem.title($0) }
        let videos = app.library.recent.filter { $0.positionMs > 30_000 && $0.durationMs > 0 }.map { WatchItem.video($0) }
        return (titles + videos).sorted { $0.updatedAt > $1.updatedAt }
    }

    private func recentItems(excluding: Set<String>) -> [WatchItem] {
        app.library.recent.filter { !excluding.contains($0.key) }.map { WatchItem.video($0) }
    }

    private func covers(_ items: [WatchItem]) -> some View {
        LazyVGrid(columns: grid, alignment: .leading, spacing: 16) {
            ForEach(items) { item in
                Button { open(item) } label: { WatchCover(item: item, headers: headers(item)) }
                    .buttonStyle(PressableStyle())
                    .contextMenu {
                        Button { open(item) } label: { Label("Play", systemImage: "play.fill") }
                        Button(role: .destructive) { remove(item) } label: { Label("Remove from Watch", systemImage: "trash") }
                    }
            }
        }
        .padding(.horizontal, 20)
    }

    private func headers(_ item: WatchItem) -> [String: String] {
        guard case .video(let v) = item, let p = v.poster, MediaSources.isSourceKey(v.key) else { return [:] }
        return app.sources.headersFor(p)
    }

    private func remove(_ item: WatchItem) {
        switch item {
        case .title(let p): app.forget(p.key)
        case .video(let v): app.removeRecent(v.key)
        }
    }

    private func open(_ item: WatchItem) {
        switch item {
        case .title(let p):
            let parts = p.key.split(separator: ":")
            var ep: Episode?
            if parts.count == 3, let s = Int(parts[1]), let n = Int(parts[2]) {
                ep = Episode(id: p.key, season: s, number: n, name: p.episodeLine?.components(separatedBy: " · ").dropFirst().joined(separator: " · ") ?? "Episode \(n)")
            }
            play.play(PlayTarget(title: p.title, episode: ep), app: app)
        case .video(let v):
            openRecent(v)
        }
    }

    // ---------- Files and links

    private func openLink(_ u: URL) {
        let t = u.absoluteString
        let name = u.deletingPathExtension().lastPathComponent.removingPercentEncoding.flatMap { $0.isEmpty ? nil : $0 } ?? u.host ?? "Link"
        let v = RecentVideo(key: "link:\(t)", name: name, origin: "Link", url: t, bookmark: nil, updatedAt: Date())
        app.touchRecent(v)
        play.playLocal(key: v.key, name: v.name, url: u, origin: "Link", app: app)
    }

    private func openFile(_ url: URL) {
        let scoped = url.startAccessingSecurityScopedResource()
        let bookmark = try? url.bookmarkData(options: .minimalBookmark, includingResourceValuesForKeys: nil, relativeTo: nil)
        // Read the size while access is still open (it can come back as 0 afterwards).
        let size = (try? url.resourceValues(forKeys: [.fileSizeKey]).fileSize) ?? 0
        if scoped { url.stopAccessingSecurityScopedResource() }
        let key = "file:\(url.lastPathComponent):\(size)"
        let v = RecentVideo(key: key, name: url.deletingPathExtension().lastPathComponent, origin: "File", url: nil, bookmark: bookmark, updatedAt: Date())
        app.touchRecent(v)
        play.playLocal(key: key, name: v.name, url: url, origin: "File", app: app)
    }

    private func openRecent(_ v: RecentVideo) {
        // From the user's own server or WebDAV folder: the current login, and the server's resume point.
        if MediaSources.isSourceKey(v.key) {
            Task { await SourcePlayback.replay(v, app: app, play: play) }
            return
        }
        if let s = v.url, let u = URL(string: s) {
            app.touchRecent(v)
            play.playLocal(key: v.key, name: v.name, url: u, origin: v.origin, app: app)
            return
        }
        var stale = false
        if let b = v.bookmark, let u = try? URL(resolvingBookmarkData: b, bookmarkDataIsStale: &stale) {
            app.touchRecent(v)
            play.playLocal(key: v.key, name: v.name, url: u, origin: v.origin, app: app)
        } else {
            app.alert = "That file isn't available any more. Open it again from Files."
        }
    }
}

/// Where the Watch page's tiles lead: your servers, their folders and the playlists.
struct WatchDestinations: ViewModifier {
    @EnvironmentObject var app: AppModel

    func body(content: Content) -> some View {
        content.navigationDestination(for: WatchRoute.self) { route in destination(route) }
    }

    @ViewBuilder private func destination(_ route: WatchRoute) -> some View {
        switch route {
        case .source(let id):
            SourceHomeView(sourceId: id)
        case .folder(let id, let node):
            if let s = app.sources.source(id) { SourceFolderView(source: s, node: node) } else { Theme.background }
        case .playlists:
            PlaylistsView()
        case .playlist(let p):
            PlaylistView(playlist: p)
        }
    }
}

extension View {
    func watchDestinations() -> some View { modifier(WatchDestinations()) }
}

/// One thing on the Watch tab's cover grids.
enum WatchItem: Identifiable {
    case title(Progress)
    case video(RecentVideo)

    var id: String {
        switch self {
        case .title(let p): return p.key
        case .video(let v): return v.key
        }
    }

    var updatedAt: Date {
        switch self {
        case .title(let p): return p.updatedAt
        case .video(let v): return v.updatedAt
        }
    }
}

/// A cover: poster, S/E tag, progress bar and time left (Android `PlaybackCover`).
struct WatchCover: View {
    let item: WatchItem
    var headers: [String: String] = [:]

    private var name: String {
        switch item {
        case .title(let p): return p.title.name
        case .video(let v): return v.name
        }
    }

    private var poster: String? {
        switch item {
        case .title(let p): return p.title.poster ?? p.title.background
        case .video(let v): return v.poster
        }
    }

    /// "S1 E2" for episodes.
    private var tag: String? {
        guard case .title(let p) = item, let line = p.episodeLine else { return nil }
        return line.components(separatedBy: " · ").first
    }

    private var positionMs: Int64 {
        switch item {
        case .title(let p): return p.positionMs
        case .video(let v): return v.positionMs
        }
    }

    private var durationMs: Int64 {
        switch item {
        case .title(let p): return p.durationMs
        case .video(let v): return v.durationMs
        }
    }

    private var origin: String? {
        if case .video(let v) = item { return v.origin }
        return nil
    }

    private var detail: String {
        if durationMs > 0 && positionMs > 0 {
            let left = "\(max(1, (durationMs - positionMs) / 60_000)) min left"
            if let o = origin { return "\(o) · \(left)" }
            return left
        }
        return origin ?? ""
    }

    private var icon: String {
        guard case .video(let v) = item else { return "film" }
        if v.key.hasPrefix("file:") { return "film" }
        if MediaSources.isSourceKey(v.key) { return "house.fill" }
        return v.origin == "Link" ? "link" : "tv"
    }

    private var fraction: Double {
        durationMs > 0 ? min(1, max(0.02, Double(positionMs) / Double(durationMs))) : 0
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 2) {
            ZStack {
                if poster != nil {
                    SourceImage(url: poster, fallback: name, headers: headers)
                } else {
                    ArtworkPlaceholder(seed: name)
                    VStack(spacing: 8) {
                        Image(systemName: icon).font(.title2).foregroundStyle(Theme.gold)
                        Text(name).font(.caption.weight(.medium)).foregroundStyle(Color.white.opacity(0.85))
                            .multilineTextAlignment(.center).lineLimit(3).padding(.horizontal, 8)
                    }
                }
                if let t = tag {
                    Text(t).font(.caption.weight(.medium)).foregroundStyle(.white)
                        .padding(.horizontal, 7).padding(.vertical, 2)
                        .background(Color.black.opacity(0.55), in: Capsule())
                        .padding(7)
                        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
                }
                if durationMs > 0 && positionMs > 0 {
                    VStack(spacing: 0) {
                        Spacer(minLength: 0)
                        ZStack(alignment: .bottom) {
                            LinearGradient(colors: [.clear, .black.opacity(0.6)], startPoint: .top, endPoint: .bottom).frame(height: 30)
                            GeometryReader { g in
                                ZStack(alignment: .leading) {
                                    Capsule().fill(Color.white.opacity(0.28))
                                    Capsule().fill(Theme.gold).frame(width: g.size.width * fraction)
                                }
                            }
                            .frame(height: 3)
                            .padding(.horizontal, 8).padding(.bottom, 8)
                        }
                    }
                }
            }
            .aspectRatio(2.0 / 3.0, contentMode: .fit)
            .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
            Text(name).font(.subheadline.weight(.medium)).foregroundStyle(Theme.text).lineLimit(1).padding(.top, 6)
            if !detail.isEmpty { Text(detail).font(.caption).foregroundStyle(Theme.secondary).lineLimit(1) }
        }
        .contentShape(Rectangle())
    }
}

/// The Watch tab's action tiles and source tiles (Android `ActionTile`).
struct WatchTile: View {
    let icon: String
    let title: String
    let subtitle: String

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            Image(systemName: icon).font(.system(size: 17, weight: .semibold)).foregroundStyle(Theme.onGold)
                .frame(width: 40, height: 40)
                .background(Theme.gold, in: Circle())
            Text(title).font(.headline).foregroundStyle(Theme.text).lineLimit(1).padding(.top, 14)
            Text(subtitle).font(.caption).foregroundStyle(Theme.secondary).lineLimit(1).padding(.top, 2)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(16)
        .background(Theme.surface, in: RoundedRectangle(cornerRadius: 18, style: .continuous))
        .contentShape(Rectangle())
    }
}

/// "Play a link": the link is checked as it's typed, and Play stays off until it's a web address.
struct LinkSheet: View {
    let onPlay: (URL) -> Void
    @Environment(\.dismiss) private var dismiss
    @State private var text = ""
    @FocusState private var focused: Bool

    private var link: URL? {
        let t = text.trimmingCharacters(in: .whitespacesAndNewlines)
        guard let u = URL(string: t), let scheme = u.scheme?.lowercased(), ["http", "https"].contains(scheme), u.host != nil else { return nil }
        return u
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            Text("Play a link").font(.title3.weight(.semibold)).foregroundStyle(Theme.text)
            TextField("https://…/video.mp4", text: $text)
                .textInputAutocapitalization(.never).autocorrectionDisabled().keyboardType(.URL)
                .focused($focused)
                .padding(12)
                .background(Theme.surfaceHigh, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                .onSubmit { if let u = link { onPlay(u) } }
            if !text.trimmingCharacters(in: .whitespaces).isEmpty && link == nil {
                Text("Enter a link starting with http:// or https://").font(.caption).foregroundStyle(.red)
            }
            HStack(spacing: 20) {
                Spacer()
                Button("Cancel") { dismiss() }
                Button("Play") { if let u = link { onPlay(u) } }
                    .fontWeight(.semibold)
                    .disabled(link == nil)
            }
            .padding(.top, 4)
        }
        .padding(20)
        .frame(maxHeight: .infinity, alignment: .top)
        .background(Theme.background)
        .onAppear { focused = true }
    }
}

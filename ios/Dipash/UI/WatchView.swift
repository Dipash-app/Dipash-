import SwiftUI
import UniformTypeIdentifiers

/// Like Android's Watch tab: play a file from the Files app or a link, and pick up recent ones.
/// (Servers such as Jellyfin, Plex and network shares come in a later version.)
struct WatchView: View {
    @EnvironmentObject var app: AppModel
    @EnvironmentObject var play: PlayCoordinator
    @State private var picking = false
    @State private var linkDialog = false
    @State private var link = ""

    private static let videoTypes: [UTType] = {
        var t: [UTType] = [.movie, .video, .mpeg4Movie, .quickTimeMovie, .audiovisualContent]
        for ext in ["mkv", "avi", "webm", "ts", "m2ts", "flv", "wmv", "m4v"] { if let u = UTType(filenameExtension: ext) { t.append(u) } }
        return t
    }()

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 22) {
                    HStack(spacing: 12) {
                        tile("play.rectangle.fill", "Open a video", "From Files on this device") { picking = true }
                        tile("link", "Play a link", "MP4, MKV, HLS…") { link = ""; linkDialog = true }
                    }
                    .padding(.horizontal, 20)

                    SectionTitle(text: "Recently played")
                    if app.library.recent.isEmpty {
                        VStack(spacing: 8) {
                            Image(systemName: "play.circle").font(.system(size: 36)).foregroundStyle(Theme.secondary)
                            Text("Nothing played yet").font(.headline).foregroundStyle(Theme.text)
                            Text("Videos you open here come back in this list, with where you stopped.").font(.footnote).foregroundStyle(Theme.secondary).multilineTextAlignment(.center)
                        }
                        .frame(maxWidth: .infinity).padding(.vertical, 30).padding(.horizontal, 30)
                    } else {
                        LazyVStack(spacing: 10) {
                            ForEach(app.library.recent) { v in
                                Button { open(v) } label: { RecentRow(video: v) }
                                    .buttonStyle(.plain)
                                    .contextMenu {
                                        Button("Remove", role: .destructive) { app.removeRecent(v.key) }
                                    }
                            }
                        }
                        .padding(.horizontal, 20)
                    }
                }
                .padding(.vertical, 12)
            }
            .background(Theme.background)
            .navigationTitle("Watch")
            .fileImporter(isPresented: $picking, allowedContentTypes: Self.videoTypes) { result in
                if case .success(let url) = result { openFile(url) }
            }
            .alert("Play a link", isPresented: $linkDialog) {
                TextField("https://…", text: $link).textInputAutocapitalization(.never).autocorrectionDisabled().keyboardType(.URL)
                Button("Cancel", role: .cancel) {}
                Button("Play") { openLink(link) }
            } message: { Text("A direct link to a video file or stream.") }
        }
    }

    private func tile(_ icon: String, _ title: String, _ sub: String, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            VStack(alignment: .leading, spacing: 8) {
                Image(systemName: icon).font(.title2).foregroundStyle(Theme.gold)
                Text(title).font(.headline).foregroundStyle(Theme.text)
                Text(sub).font(.caption).foregroundStyle(Theme.secondary)
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(16)
            .background(Theme.surface, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
            .overlay(RoundedRectangle(cornerRadius: 16, style: .continuous).stroke(Theme.surfaceHigh, lineWidth: 1))
        }
        .buttonStyle(.plain)
    }

    private func openLink(_ s: String) {
        let t = s.trimmingCharacters(in: .whitespacesAndNewlines)
        guard let u = URL(string: t), let scheme = u.scheme?.lowercased(), ["http", "https"].contains(scheme) else {
            app.alert = "That isn't a web link (it should start with http:// or https://)."
            return
        }
        let name = u.deletingPathExtension().lastPathComponent.removingPercentEncoding.flatMap { $0.isEmpty ? nil : $0 } ?? u.host ?? "Link"
        let v = RecentVideo(key: "link:\(t)", name: name, origin: "Link", url: t, bookmark: nil, updatedAt: Date())
        app.touchRecent(v)
        play.playLocal(key: v.key, name: v.name, url: u, origin: "Link", app: app)
    }

    private func openFile(_ url: URL) {
        let scoped = url.startAccessingSecurityScopedResource()
        let bookmark = try? url.bookmarkData(options: .minimalBookmark, includingResourceValuesForKeys: nil, relativeTo: nil)
        if scoped { url.stopAccessingSecurityScopedResource() }
        let key = "file:\(url.lastPathComponent):\((try? url.resourceValues(forKeys: [.fileSizeKey]).fileSize) ?? 0)"
        let v = RecentVideo(key: key, name: url.deletingPathExtension().lastPathComponent, origin: "File", url: nil, bookmark: bookmark, updatedAt: Date())
        app.touchRecent(v)
        play.playLocal(key: key, name: v.name, url: url, origin: "File", app: app)
    }

    private func open(_ v: RecentVideo) {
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

struct RecentRow: View {
    let video: RecentVideo
    var body: some View {
        HStack(spacing: 14) {
            ZStack {
                RoundedRectangle(cornerRadius: 10, style: .continuous).fill(Theme.surfaceHigh)
                Image(systemName: video.origin == "File" ? "film" : "link").font(.title3).foregroundStyle(Theme.gold)
            }
            .frame(width: 64, height: 44)
            VStack(alignment: .leading, spacing: 4) {
                Text(video.name).font(.subheadline.weight(.semibold)).foregroundStyle(Theme.text).lineLimit(1)
                Text(video.durationMs > 0 && video.positionMs > 0
                     ? "\(video.origin) · \(max(1, (video.durationMs - video.positionMs) / 60_000)) min left"
                     : video.origin)
                    .font(.caption).foregroundStyle(Theme.secondary)
                if video.fraction > 0 {
                    GeometryReader { g in
                        ZStack(alignment: .leading) {
                            Capsule().fill(Theme.surfaceHigh)
                            Capsule().fill(Theme.gold).frame(width: g.size.width * video.fraction)
                        }
                    }
                    .frame(height: 3)
                }
            }
            Spacer(minLength: 0)
            Image(systemName: "play.fill").foregroundStyle(Theme.secondary)
        }
        .padding(12)
        .background(Theme.surface, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
        .contentShape(Rectangle())
    }
}

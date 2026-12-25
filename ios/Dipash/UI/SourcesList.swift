import SwiftUI

/// Every stream the add-ons offered, for choosing by hand (Android feature/streams/Streams.kt `StreamsContent`):
/// the title's artwork as a header, refresh and per-add-on filter chips, a card per stream with a heading and
/// coloured badges. The list stays open while a torrent is prepared (a spinner on its card) and shows problems
/// on the card itself.
struct SourcesView: View {
    @EnvironmentObject var app: AppModel
    @EnvironmentObject var play: PlayCoordinator
    @Environment(\.dismiss) private var dismiss
    @Environment(\.openURL) private var openURL
    let target: PlayTarget

    /// Add-on name to show only its streams, or nil for all.
    @State private var filter: String?
    /// The stream being prepared, its progress line and percentage.
    @State private var resolvingId: UUID?
    @State private var resolveStatus = ""
    @State private var resolvePercent: Int?
    @State private var resolveTask: Task<Void, Never>?
    /// Problems, shown on the card that had them.
    @State private var rowErrors: [UUID: String] = [:]
    /// A WEB release tagged for Real-Debrid, waiting for "Try anyway".
    @State private var blocked: AddonStream?
    /// An add-on library sync running in the background, by label.
    @State private var syncing: String?
    @State private var notice: String?
    /// Stream filters: "Show them" brings the hidden sources back for this page.
    @State private var showFiltered = false

    /// VLC on iPhone and iPad has no Dolby Vision decoder: DV-only files get the colour warning.
    private let dolbyVisionSupported = false

    private var hasStreamAddons: Bool { !app.streamAddons(type: target.title.type, videoId: target.videoId).isEmpty }
    private var debridName: String? { app.torrentService?.name }
    private var cacheName: String? { app.cacheService?.name }
    private var streamFilter: StreamFilter { app.settings.streamFilter }
    /// The add-ons' answers without what the stream filters hide, and how many they hide.
    private var filtered: (groups: [AddonStreams], hidden: Int) { streamFilter.apply(play.groups, title: target.title.name) }
    private func shownGroups(_ f: (groups: [AddonStreams], hidden: Int)) -> [AddonStreams] {
        (showFiltered ? play.groups : f.groups).filter { filter == nil || $0.addonName == filter }
    }

    var body: some View {
        NavigationStack {
            ScrollView {
                LazyVStack(alignment: .leading, spacing: 0) {
                    header
                    chips
                    if let n = notice ?? play.listNotice {
                        Text(n).font(.footnote).foregroundStyle(Theme.gold).padding(.horizontal, 20).padding(.vertical, 4)
                    }
                    if let s = syncing {
                        HStack(spacing: 8) { ProgressView().controlSize(.small); Text("\(s)…").font(.footnote).foregroundStyle(Theme.secondary) }
                            .padding(.horizontal, 20).padding(.vertical, 4)
                    }
                    let f = filtered
                    if f.hidden > 0 { filteredLine(f) }
                    if !hasStreamAddons { noAddons }
                    if StreamList.needsDebrid(play.groups, debridConnected: app.debridConnected) { debridBanner }
                    ForEach(shownGroups(f)) { g in group(g) }
                }
                .padding(.bottom, 32)
            }
            .background(Theme.background)
            .ignoresSafeArea(edges: .top)
            .toolbar(.hidden, for: .navigationBar)
            .alert("Blocked on Real-Debrid", isPresented: Binding(get: { blocked != nil }, set: { if !$0 { blocked = nil } }), presenting: blocked) { s in
                Button("Try anyway") { blocked = nil; begin(s) }
                Button("Cancel", role: .cancel) { blocked = nil }
            } message: { _ in
                Text("Real-Debrid usually refuses WEB releases, so this one will probably not play. A BluRay file, or the same title on TorBox, will.")
            }
        }
        .onDisappear { resolveTask?.cancel() }
        .task(id: syncKey) { await syncQuietly() }
    }

    // ---------- Header ----------

    private var header: some View {
        ZStack(alignment: .bottomLeading) {
            Artwork(url: target.episode?.thumbnail ?? target.title.background ?? target.title.poster, alt: target.title.poster,
                    fallback: target.title.name, requestWidth: 1280)
                .frame(maxWidth: .infinity).frame(height: 240)
                .clipped()
            LinearGradient(stops: [.init(color: .black.opacity(0.45), location: 0), .init(color: .clear, location: 0.35), .init(color: Theme.background, location: 1)],
                           startPoint: .top, endPoint: .bottom)
            VStack(alignment: .leading, spacing: 2) {
                if let e = target.episode { Text(e.label).font(.subheadline.weight(.semibold)).foregroundStyle(Theme.text) }
                Text(target.episode.map { $0.name.isEmpty ? target.title.name : $0.name } ?? target.title.name)
                    .font(Theme.display(28)).foregroundStyle(Theme.text).lineLimit(2)
                if target.episode != nil { Text(target.title.name).font(.subheadline).foregroundStyle(Theme.secondary) }
            }
            .padding(.horizontal, 20).padding(.bottom, 8)
        }
        .frame(height: 240)
        .overlay(alignment: .topLeading) {
            Button { close() } label: {
                Image(systemName: "chevron.down").font(.headline).foregroundStyle(.white)
                    .frame(width: 38, height: 38).background(Color.black.opacity(0.35), in: Circle())
            }
            .accessibilityLabel("Close")
            .padding(.leading, 12).padding(.top, 14)
        }
    }

    // ---------- Chips, notices ----------

    private var chips: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 8) {
                Button { refresh() } label: {
                    Image(systemName: "arrow.clockwise").font(.subheadline.weight(.semibold))
                        .padding(.horizontal, 12).padding(.vertical, 8)
                        .background(Theme.surfaceHigh, in: Capsule()).foregroundStyle(Theme.text)
                }
                .accessibilityLabel("Refresh")
                Button { filter = nil } label: { Chip(text: "All", selected: filter == nil) }
                ForEach(StreamList.chips(play.groups), id: \.self) { c in
                    Button { filter = filter == c.name ? nil : c.name } label: { Chip(text: StreamList.chipLabel(c.name, c.count), selected: filter == c.name) }
                }
            }
            .buttonStyle(.plain)
            .padding(.horizontal, 16).padding(.vertical, 12)
        }
    }

    /// "3 sources hidden by your filters · Show them", or that the filters hide every source found.
    private func filteredLine(_ f: (groups: [AddonStreams], hidden: Int)) -> some View {
        let all = !f.groups.contains { g in g.streams.contains { !$0.isAction } } && !play.groups.contains { $0.loading }
        return HStack(alignment: .firstTextBaseline, spacing: 8) {
            Text(StreamList.filteredLine(hidden: f.hidden, all: all, showing: showFiltered))
                .font(.footnote).foregroundStyle(all && !showFiltered ? errorColor : Theme.secondary)
                .frame(maxWidth: .infinity, alignment: .leading)
            Button(showFiltered ? "Hide them" : "Show them") { showFiltered.toggle() }
                .font(.footnote.weight(.semibold)).foregroundStyle(Theme.gold)
        }
        .padding(.horizontal, 20).padding(.vertical, 4)
    }

    private var noAddons: some View {
        VStack(spacing: 8) {
            Text("No stream add-ons installed").font(.headline).foregroundStyle(Theme.text)
            Text("Install a Stremio-compatible add-on that provides streams you're allowed to watch. Dipash doesn't ship any.")
                .font(.subheadline).foregroundStyle(Theme.secondary).multilineTextAlignment(.center)
            NavigationLink { AddonsView() } label: { Text("Manage add-ons").bold() }
                .padding(.top, 4)
        }
        .frame(maxWidth: .infinity).padding(24)
    }

    private var debridBanner: some View {
        NavigationLink { DebridConnectList() } label: {
            Text("Torrent streams need a debrid account (Real-Debrid, TorBox, AllDebrid or Premiumize). Tap to connect.")
                .font(.subheadline).foregroundStyle(Theme.text).multilineTextAlignment(.leading)
                .frame(maxWidth: .infinity, alignment: .leading)
                .padding(14)
                .background(Theme.gold.opacity(0.10), in: RoundedRectangle(cornerRadius: 14, style: .continuous))
        }
        .buttonStyle(.plain)
        .padding(.horizontal, 16).padding(.vertical, 6)
    }

    // ---------- Streams ----------

    @ViewBuilder private func group(_ g: AddonStreams) -> some View {
        HStack {
            Text(g.addonName).font(.headline).foregroundStyle(Theme.text)
            Spacer()
            if g.loading { Text("Searching…").font(.caption).foregroundStyle(Theme.secondary) }
            else if let e = g.error { Text(e).font(.caption).foregroundStyle(errorColor).lineLimit(1) }
            else if g.streams.filter({ !$0.isAction }).isEmpty { Text("No streams").font(.caption).foregroundStyle(Theme.secondary) }
        }
        .padding(.horizontal, 20).padding(.top, 14).padding(.bottom, 8)
        let langs = [app.settings.preferredAudio, app.settings.fallbackAudio].filter { !$0.isEmpty }
        // Probably another title (the add-on matched it loosely): last, and marked on the card.
        let match = StreamMatch.expected(title: target.title, episode: target.episode != nil)
        let ordered = StreamList.ordered(g.streams, languages: langs, filter: streamFilter, title: target.title.name).enumerated()
            .sorted { ((StreamMatch.mismatch($0.element, match) == nil ? 0 : 1), $0.offset) < ((StreamMatch.mismatch($1.element, match) == nil ? 0 : 1), $1.offset) }
            .map(\.element)
        ForEach(ordered) { s in
            // A tap gesture rather than a Button, so the Cancel button inside a card being prepared still works.
            card(s)
                .onTapGesture { tap(s) }
                .contextMenu {
                    Button { tap(s) } label: { Label("Play", systemImage: "play.fill") }
                    Button { downloadThis(s) } label: { Label("Download", systemImage: "arrow.down.circle") }
                }
                .accessibilityAddTraits(.isButton)
                .padding(.horizontal, 16).padding(.vertical, 6)
        }
        if g.loading && g.streams.isEmpty {
            ForEach(0..<2, id: \.self) { _ in skeleton.padding(.horizontal, 16).padding(.vertical, 6) }
        }
    }

    private func card(_ s: AddonStream) -> some View {
        let info = s.info
        let busy = resolvingId == s.id
        return VStack(alignment: .leading, spacing: 6) {
            HStack(alignment: .firstTextBaseline) {
                Text(StreamList.heading(s, info: info, debridName: debridName, cacheName: cacheName, cached: play.cached))
                    .font(.headline).foregroundStyle(Theme.text).lineLimit(1)
                Spacer(minLength: 6)
                if busy { ProgressView().controlSize(.small).tint(Theme.gold) }
            }
            if let why = StreamMatch.mismatch(s, StreamMatch.expected(title: target.title, episode: target.episode != nil)) {
                Text("Probably another title · \(why)").font(.caption.weight(.semibold)).foregroundStyle(errorColor)
            }
            if let d = StreamList.details(s) {
                Text(d).font(.subheadline).foregroundStyle(Theme.secondary).lineLimit(4).multilineTextAlignment(.leading)
            }
            let badges = info.badgeList(dolbyVisionSupported: dolbyVisionSupported)
            if !badges.isEmpty {
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 5) { ForEach(badges, id: \.self) { BadgeChip(badge: $0) } }
                }
                .padding(.top, 4)
            }
            if busy {
                VStack(alignment: .leading, spacing: 6) {
                    Text(resolveStatus).font(.footnote).foregroundStyle(Theme.secondary)
                    if let p = resolvePercent {
                        ProgressView(value: Double(p), total: 100).tint(Theme.gold)
                        Text("\(p)%").font(.caption).foregroundStyle(Theme.secondary)
                    }
                    Button("Cancel") { cancelResolve() }.font(.footnote.weight(.semibold)).foregroundStyle(Theme.gold)
                }
                .padding(.top, 4)
            }
            if let e = rowErrors[s.id] {
                // With no debrid account, the banner above offers to connect one.
                Text(e).font(.footnote).foregroundStyle(errorColor).multilineTextAlignment(.leading).padding(.top, 4)
            }
        }
        .padding(16)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(Theme.surface, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
        .contentShape(Rectangle())
    }

    private var skeleton: some View {
        VStack(alignment: .leading, spacing: 10) {
            Shimmer(corner: 6).frame(width: 180, height: 16)
            Shimmer(corner: 6).frame(maxWidth: .infinity).frame(height: 12)
            Shimmer(corner: 6).frame(width: 200, height: 12)
            HStack(spacing: 6) { ForEach(0..<4, id: \.self) { _ in Shimmer(corner: 6).frame(width: 44, height: 18) } }
        }
        .padding(16)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(Theme.surface, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
    }

    private var errorColor: Color { Color(hex: Theme.isDark ? 0xEF7F7A : 0xB3403A) }

    // ---------- Actions ----------

    /// Long-press → Download: this exact source (debrid ones only; the reason is shown on the card otherwise).
    private func downloadThis(_ s: AddonStream) {
        if let why = app.downloads.add(s, target: target) { rowErrors[s.id] = why }
        else { play.listNotice = "Downloading \(StreamPicker.describe(s.info, addonName: s.addonName)). It's in Library → Downloads." }
    }

    private func tap(_ s: AddonStream) {
        if resolvingId == s.id { return }
        // Real-Debrid refuses WEB releases: say so before trying one.
        if s.info.blockedOnRealDebrid { blocked = s; return }
        begin(s)
    }

    private func begin(_ s: AddonStream) {
        rowErrors[s.id] = nil
        switch StreamList.tap(s) {
        case .play:
            cancelResolve()
            guard let u = s.url, let url = URL(string: u) else { rowErrors[s.id] = "This link can't be opened."; return }
            // Through start(): the add-on's link is followed to the file's own address first (faster VLC start).
            _ = url
            play.choose(s, target: target, app: app)
        case .resolve:
            resolve(s)
        case .open(let url):
            openURL(url)
        case .action:
            runAction(s, quiet: false)
        case .unsupported:
            rowErrors[s.id] = "This source can't be played in Dipash."
        }
    }

    private func resolve(_ s: AddonStream) {
        guard let hash = s.infoHash else { return }
        let info = s.info
        var service: DebridService? = info.debrid.flatMap { app.service(for: $0) }
        if service == nil {
            if play.cached?.contains(hash) == true, let c = app.cacheService { service = c } else { service = app.torrentService }
        }
        guard let svc = service else {
            rowErrors[s.id] = "Torrent streams play through a debrid account. Connect Real-Debrid, TorBox, AllDebrid or Premiumize in Settings → Streaming."
            return
        }
        resolveTask?.cancel()
        let id = s.id
        let n = svc.name
        resolvingId = id
        resolveStatus = "Sending to \(n)…"
        resolvePercent = nil
        let episode = target.episode.map { ($0.season, $0.number) }
        resolveTask = Task { @MainActor in
            do {
                let link = try await svc.resolve(infoHash: hash, fileIdx: s.fileIdx, filename: s.filename, episode: episode,
                                            want: episode == nil ? StreamMatch.expected(title: target.title, episode: false) : nil) { p in
                    Task { @MainActor in
                        guard resolvingId == id else { return }
                        switch p {
                        case .adding:
                            resolveStatus = "Sending to \(n)…"; resolvePercent = nil
                        case .downloading(let state, let pct):
                            if state == "downloading" {
                                resolveStatus = "\(n) is fetching this file. It isn't cached yet, so this can take a while."
                                resolvePercent = pct
                            } else {
                                resolveStatus = "\(n): \(state.replacingOccurrences(of: "_", with: " "))"
                                resolvePercent = nil
                            }
                        }
                    }
                }
                guard !Task.isCancelled, resolvingId == id else { return }
                resolvingId = nil
                guard let url = URL(string: link) else { rowErrors[id] = "\(n) returned a link Dipash can't open."; return }
                play.playFromList(s, info: info, target: target, url: url, app: app)
            } catch {
                guard resolvingId == id else { return }
                resolvingId = nil
                if !(error is CancellationError) && !Task.isCancelled { rowErrors[id] = error.localizedDescription }
            }
        }
    }

    private func cancelResolve() {
        resolveTask?.cancel()
        resolveTask = nil
        resolvingId = nil
    }

    private func refresh() {
        cancelResolve()
        rowErrors = [:]
        notice = nil
        play.showSources(target, app: app)
    }

    private func close() {
        cancelResolve()
        play.cancel()
        play.sourcesFor = nil
        dismiss()
    }

    /// Changes when a new add-on answer with an action entry arrives.
    private var syncKey: String {
        play.groups.filter { g in g.streams.contains { $0.isAction } }.map(\.addonName).joined(separator: "|")
    }

    /// Some add-ons (Comet) list "Sync library" as a stream. Like Android it runs out of the way, at most every
    /// half hour per add-on, and the list is asked again afterwards.
    private func syncQuietly() async {
        for g in play.groups {
            guard let a = StreamList.actions(g.streams).first, StreamList.SyncLog.shared.claim(g.addonName) else { continue }
            runAction(a, quiet: true)
            return
        }
    }

    /// Opens an action entry's address in the background; the list stays usable and refreshes when it's done.
    private func runAction(_ s: AddonStream, quiet: Bool) {
        guard syncing == nil, let url = s.url else { return }
        let label = StreamList.actionLabel(s)
        syncing = label
        Task { @MainActor in
            do {
                try await StreamList.triggerAction(url)
                try? await Task.sleep(nanoseconds: 4_000_000_000) // the add-on needs a moment before its list reflects the sync
                syncing = nil
                guard play.sourcesFor?.id == target.id else { return }
                notice = "\(label): done. The list has been refreshed."
                play.showSources(target, app: app)
            } catch {
                syncing = nil
                if !quiet { notice = "\(s.addonName) didn't respond: \(error.localizedDescription)" }
            }
        }
    }
}

/// A calm, tinted chip: the accent marks what matters most, soft hues mark picture formats, warnings are red.
private struct BadgeChip: View {
    let badge: Badge

    private var color: Color {
        let dark = Theme.isDark
        switch badge.kind {
        case .resolution, .cached: return Theme.gold
        case .size: return Theme.text
        case .sizeLarge: return Theme.secondary.opacity(0.6)
        case .dolbyVision: return Color(hex: dark ? 0xC3A9E8 : 0x7653A8)
        case .hdr: return Color(hex: dark ? 0xE2B07A : 0x9A6326)
        case .warning: return Color(hex: dark ? 0xEF7F7A : 0xB3403A)
        case .service: return Color(hex: dark ? 0x8CC49C : 0x4F7A5C)
        case .language: return Color(hex: dark ? 0x8CC7C0 : 0x2F7069)
        default: return Theme.secondary
        }
    }

    var body: some View {
        Text(badge.kind == .resolution ? badge.text : badge.text.uppercased())
            .font(.caption2.weight(.semibold))
            .lineLimit(1)
            .foregroundStyle(color)
            .padding(.horizontal, 7).padding(.vertical, 3)
            .background(color.opacity(Theme.isDark ? 0.13 : 0.11), in: RoundedRectangle(cornerRadius: 6, style: .continuous))
    }
}

/// The debrid services to connect, opened from the source list.
struct DebridConnectList: View {
    @EnvironmentObject var app: AppModel
    var body: some View {
        SettingsPage(title: "Connect a debrid service") {
            Section {
                NavigationLink { RealDebridView() } label: { LabeledContent("Real-Debrid", value: app.realDebridConnected ? "Connected" : "Not connected") }
                NavigationLink { TorBoxView() } label: { LabeledContent("TorBox", value: app.torBoxConnected ? "Connected" : "Not connected") }
                NavigationLink { AllDebridView() } label: { LabeledContent("AllDebrid", value: app.allDebridConnected ? "Connected" : "Not connected") }
                NavigationLink { PremiumizeView() } label: { LabeledContent("Premiumize", value: app.premiumizeConnected ? "Connected" : "Not connected") }
            } footer: { Text("Torrent streams from your add-ons play through your own debrid account.") }
        }
    }
}

import SwiftUI

/// The lines of the playing video, for Find a line and Ask the Movie (iPhone, iPad; Find a line also on Apple TV).
/// VLC can't hand over the text of subtitles inside the video, so this reads a subtitle FILE: one added in the
/// player (Find online, Search subtitles online), or one fetched only for searching ("Get subtitles to search",
/// which never turns subtitles on). Read once, when a file is added or one of those pages opens, and kept while the
/// player is open.
@MainActor
final class PlayerDialogue: ObservableObject {
    enum Status: Equatable {
        /// Not looked at yet.
        case idle
        case reading
        case searching
        case ready
        /// No subtitle file for this video yet.
        case missing
        /// Couldn't find subtitles to search for this video.
        case notFound
    }

    @Published private(set) var status: Status = .idle
    @Published private(set) var index = DialogueIndex([])
    var cues: [Cue] { index.cues }
    /// Ask the Movie's summaries of earlier parts (AskContext.chunkKey), kept while the player is open.
    var summaries: [String: String] = [:]

    /// The subtitle file the player knows about; the newest one wins.
    private var file: URL?
    private var readFile: URL?
    private var task: Task<Void, Never>?

    /// The player was given a subtitle file (added from an online search).
    func use(_ url: URL) {
        let ext = url.pathExtension.lowercased()
        guard ["srt", "vtt", "ass", "ssa", "webvtt"].contains(ext) || ext.isEmpty else { return }
        file = url
        // Read the added file now (one local file, read once): a saved moment keeps the line on screen and Who's who
        // cards follow the lines (Batch G), as well as Find a line and Ask the Movie.
        if status == .ready || status == .missing || status == .notFound { status = .idle }
        prepare()
    }

    /// A page opened: read the known file once, if there is one.
    func prepare() {
        guard status != .reading, status != .searching else { return }
        if status == .ready, readFile == file || file == nil { return }
        guard let f = file else { if status == .idle { status = .missing }; return }
        status = .reading
        task = Task { [weak self] in
            let cues = await Task.detached(priority: .userInitiated) { () -> [Cue] in
                guard let d = try? Data(contentsOf: f) else { return [] }
                return DialogueIndex.parse(data: d)
            }.value
            guard let self, !Task.isCancelled else { return }
            self.take(cues, from: f, otherwise: .missing)
        }
    }

    /// "Get subtitles to search": the same online search as Find subtitles (add-ons, OpenSubtitles with the user's
    /// key, preferred languages first). The best match that reads is kept for searching only; nothing goes on screen.
    func fetch(app: AppModel, item: PlayerItem) {
        guard status != .searching, status != .reading, let q = SubtitleQuery.from(key: item.target.key) else { return }
        status = .searching
        let s = app.settings
        let langs = SubtitleFetch.languages([s.subtitleLanguage, s.preferredAudio, s.fallbackAudio])
        let addons = app.addons, os = app.openSubtitles, release = item.stream?.filename ?? item.line
        task = Task { [weak self] in
            let found = await SubtitleFinder.find(q, addons: addons, os: os, languages: langs, release: release)
            // The best few, in case one doesn't download or isn't a text subtitle.
            for r in found.prefix(3) {
                if Task.isCancelled { return }
                guard let f = try? await SubtitleFetch.download(r, os: os) else { continue }
                let cues = await Task.detached(priority: .userInitiated) { () -> [Cue] in
                    guard let d = try? Data(contentsOf: f) else { return [] }
                    return DialogueIndex.parse(data: d)
                }.value
                if cues.count >= 10 {
                    guard let self, !Task.isCancelled else { return }
                    self.file = f
                    self.take(cues, from: f, otherwise: .notFound)
                    return
                }
            }
            guard let self, !Task.isCancelled else { return }
            self.status = .notFound
        }
    }

    /// Whether "Get subtitles to search" can work for this video (it needs an IMDb id).
    static func canFetch(_ item: PlayerItem) -> Bool { SubtitleQuery.from(key: item.target.key) != nil }

    func cancel() { task?.cancel(); task = nil; if status == .reading || status == .searching { status = .idle } }

    private func take(_ cues: [Cue], from f: URL, otherwise: Status) {
        readFile = f
        if cues.isEmpty { status = index.cues.isEmpty ? otherwise : .ready; return }
        if cues != index.cues { index = DialogueIndex(cues); summaries = [:] }
        status = .ready
    }
}

extension PlayerDialogue {
    /// The line with the query's words in the accent colour and bold.
    static func highlighted(_ text: String, query: String) -> AttributedString {
        var out = AttributedString()
        for seg in DialogueIndex.segments(text, query: query) {
            var a = AttributedString(seg.text)
            if seg.match {
                a.foregroundColor = Theme.gold
                a.inlinePresentationIntent = .stronglyEmphasized
            }
            out += a
        }
        return out
    }

    /// A subtitle moved with Subtitle timing shows at its time plus the shift; seeks and "ahead" follow what's on screen.
    static func shown(_ cue: Cue, delayMs: Int) -> Int64 { max(0, cue.startMs + Int64(delayMs)) }
}

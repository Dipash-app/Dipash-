import SwiftUI

/// Subtitles → Search subtitles online, on Apple TV: the same search as iPhone's Find subtitles (subtitle add-ons,
/// and OpenSubtitles with the user's key, preferred languages first). Choosing one downloads it and adds it to the
/// playing video. Menu closes it.
struct TVSubtitleSearchView: View {
    @ObservedObject var app: AppModel
    let item: PlayerItem
    let add: (URL) -> Void
    @Environment(\.dismiss) private var dismiss
    @State private var results: [SubtitleResult]?
    @State private var busy: String?
    @State private var message: String?

    var body: some View {
        NavigationStack {
            List {
                if let m = message { Text(m).foregroundStyle(.red) }
                if let r = results {
                    if r.isEmpty {
                        Text(app.openSubtitlesConnected || app.addons.contains { $0.manifest.resources.contains { $0.name == "subtitles" } }
                             ? "No subtitles found for this video."
                             : "Add a subtitle add-on in Settings → Add-ons, or your OpenSubtitles key in Settings → Accounts → OpenSubtitles, then search again.")
                            .foregroundStyle(.secondary)
                    }
                    ForEach(r) { s in
                        Button { Task { await pick(s) } } label: {
                            HStack(spacing: 20) {
                                VStack(alignment: .leading, spacing: 4) {
                                    Text(SubLang.name(s.lang)).font(.headline)
                                    Text(s.label).font(.caption).foregroundStyle(.secondary).lineLimit(2)
                                    Text(s.source + (s.downloads > 0 ? " · \(s.downloads) downloads" : "")).font(.caption2).foregroundStyle(.secondary)
                                }
                                Spacer(minLength: 0)
                                if busy == s.id { ProgressView() }
                            }
                        }
                        .disabled(busy != nil)
                    }
                } else {
                    HStack(spacing: 20) { ProgressView(); Text("Searching…").foregroundStyle(.secondary) }
                }
            }
            .frame(maxWidth: 1200)
            .navigationTitle("Search subtitles")
        }
        .task {
            guard results == nil, let q = SubtitleQuery.from(key: item.target.key) else { if results == nil { results = [] }; return }
            let s = app.settings
            results = await SubtitleFinder.find(q, addons: app.addons, os: app.openSubtitles,
                                                languages: SubtitleFetch.languages([s.subtitleLanguage, s.preferredAudio, s.fallbackAudio]),
                                                release: item.stream?.filename ?? item.line)
        }
    }

    private func pick(_ s: SubtitleResult) async {
        busy = s.id
        message = nil
        defer { busy = nil }
        do {
            let file = try await SubtitleFetch.download(s, os: app.openSubtitles)
            add(file)
            dismiss()
        } catch { message = SubtitleFinder.onTV(error.localizedDescription) }
    }
}

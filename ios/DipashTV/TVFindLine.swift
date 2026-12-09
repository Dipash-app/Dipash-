import SwiftUI

/// Tools → Find a line on Apple TV: the same search as iPhone (PlayerDialogue, Core/DialogueIndex.swift). Type with
/// the TV keyboard or the iPhone keyboard; up to 50 lines show in time order, and choosing one goes there.
struct TVFindLinePage: View {
    @ObservedObject var model: PlayerModel
    @ObservedObject var lines: PlayerDialogue
    var focus: FocusState<Bool>.Binding
    @State private var query = ""
    @State private var results: [Cue] = []
    @State private var searched = ""

    var body: some View {
        switch lines.status {
        case .ready: search
        case .idle, .reading: busy("Reading the subtitles…")
        case .searching: busy("Looking for subtitles…")
        case .missing, .notFound: missing
        }
    }

    /// The page's first control takes the remote when it appears (also after the lines arrive).
    private func takeRemote() {
        focus.wrappedValue = false
        DispatchQueue.main.async { focus.wrappedValue = true }
    }

    @ViewBuilder private var search: some View {
        Section {
            TextField("Find a line", text: $query)
                .focused(focus)
                .onAppear { takeRemote() }
                .autocorrectionDisabled()
                .onSubmit { run(query) }
                .task(id: query) {
                    try? await Task.sleep(nanoseconds: 200_000_000)
                    guard !Task.isCancelled else { return }
                    run(query)
                }
        } footer: {
            if DialogueIndex.queryWords(searched).isEmpty {
                Text("Type at least two letters. Case, accents and punctuation don't matter.")
            } else if results.isEmpty {
                Text("No line with those words")
            }
        }
        if !results.isEmpty {
            Section {
                let now = model.vlc.timeMs
                ForEach(Array(results.enumerated()), id: \.offset) { _, c in
                    let at = PlayerDialogue.shown(c, delayMs: model.subDelayMs)
                    Button {
                        model.jump(to: at)
                        model.closePanel()
                    } label: {
                        HStack(alignment: .firstTextBaseline, spacing: 20) {
                            Text(PlayerMath.clock(at)).font(.caption.monospacedDigit()).foregroundStyle(.secondary).frame(minWidth: 110, alignment: .leading)
                            Text(PlayerDialogue.highlighted(c.text, query: searched)).font(.callout).lineLimit(3)
                            Spacer(minLength: 0)
                            if at > now {
                                Text("ahead").font(.caption2.weight(.semibold)).foregroundStyle(.secondary)
                                    .padding(.horizontal, 10).padding(.vertical, 3)
                                    .background(Color.white.opacity(0.15), in: Capsule())
                            }
                        }
                    }
                }
            }
        }
    }

    @ViewBuilder private var missing: some View {
        Section {
            Text(lines.status == .notFound ? "Couldn't find subtitles to search for this video." : "No subtitle file for this video yet")
            if PlayerDialogue.canFetch(model.item) {
                Button { model.fetchLinesToSearch() } label: {
                    Label("Get subtitles to search", systemImage: "arrow.down.circle")
                }
                .focused(focus)
                .onAppear { takeRemote() }
            }
        } footer: {
            Text(PlayerDialogue.canFetch(model.item)
                 ? "Uses the same search as Subtitles → Search subtitles online, in your subtitle language. It's only for searching: nothing appears on screen."
                 : "Subtitles inside the video can't be searched, and this video has no IMDb id to look subtitles up with.")
        }
    }

    private func busy(_ text: String) -> some View {
        HStack(spacing: 20) { ProgressView(); Text(text).foregroundStyle(.secondary) }
    }

    private func run(_ q: String) {
        results = lines.index.search(q)
        searched = q
    }
}

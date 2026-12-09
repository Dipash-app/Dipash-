import SwiftUI
#if canImport(FoundationModels)
import FoundationModels
#endif

#if os(iOS)
/// Player → Tools → Find a line and Ask the Movie (iPhone and iPad). Both read the subtitle file's lines
/// (PlayerDialogue); Ask the Movie also needs Apple Intelligence (iOS 26) and runs only while answering.

/// The same ink as ToolsPanel.
private let ink = Color(red: 0.945, green: 0.933, blue: 0.906)
@MainActor private var deviceWord: String { UIDevice.current.userInterfaceIdiom == .pad ? "iPad" : "iPhone" }

/// What Find a line and Ask the Movie show until the lines are ready: reading, searching, or the way to get some.
struct LinesStatusView: View {
    @ObservedObject var model: PlayerModel
    @ObservedObject var lines: PlayerDialogue

    var body: some View {
        switch lines.status {
        case .idle, .reading: busy("Reading the subtitles…")
        case .searching: busy("Looking for subtitles…")
        case .missing, .notFound:
            Text(lines.status == .notFound ? "Couldn't find subtitles to search for this video." : "No subtitle file for this video yet")
                .font(.subheadline.weight(.semibold)).fixedSize(horizontal: false, vertical: true)
                .padding(.horizontal, 12).padding(.top, 10).padding(.bottom, 4)
            if PlayerDialogue.canFetch(model.item) {
                Button { model.fetchLinesToSearch() } label: {
                    Label("Get subtitles to search", systemImage: "arrow.down.circle")
                        .font(.subheadline.weight(.semibold)).foregroundStyle(Color.black)
                        .frame(maxWidth: .infinity).padding(.vertical, 11)
                        .background(Theme.gold, in: Capsule())
                }
                .buttonStyle(.plain)
                .padding(.horizontal, 12).padding(.vertical, 6)
                note("Uses the same search as Subtitles → Find online, in your subtitle language. It's only for searching: nothing appears on screen.")
            } else {
                note("Subtitles inside the video can't be searched, and this video has no IMDb id to look subtitles up with.")
            }
        case .ready: EmptyView()
        }
    }

    private func busy(_ text: String) -> some View {
        HStack(spacing: 10) { ProgressView().tint(ink); Text(text).font(.subheadline) }.padding(16)
    }
}

@MainActor private func note(_ text: String) -> some View {
    Text(text).font(.footnote).foregroundStyle(ink.opacity(0.6)).fixedSize(horizontal: false, vertical: true)
        .padding(.horizontal, 12).padding(.vertical, 6)
}

@MainActor private func fieldStyle<V: View>(_ v: V) -> some View {
    v.font(.body).foregroundStyle(ink).tint(Theme.gold)
        .padding(.horizontal, 14).padding(.vertical, 11)
        .background(Color.white.opacity(0.1), in: RoundedRectangle(cornerRadius: 14, style: .continuous))
        .padding(.horizontal, 12).padding(.vertical, 6)
}

/// A field; as you type (after 200 ms, from 2 letters), up to 50 matching lines in time order. A tap goes there.
struct FindLinePage: View {
    @ObservedObject var model: PlayerModel
    @ObservedObject var lines: PlayerDialogue
    @State private var query = ""
    @State private var results: [Cue] = []
    @State private var searched = ""
    @FocusState private var focused: Bool

    var body: some View {
        if lines.status != .ready {
            LinesStatusView(model: model, lines: lines)
        } else {
            fieldStyle(TextField("", text: $query, prompt: Text("Find a line").foregroundColor(ink.opacity(0.4)))
                .focused($focused)
                .submitLabel(.search)
                .autocorrectionDisabled()
                .textInputAutocapitalization(.never)
                .onSubmit { search(query) })
                .onAppear { if query.isEmpty { focused = true } }
                .task(id: query) {
                    try? await Task.sleep(nanoseconds: 200_000_000)
                    guard !Task.isCancelled else { return }
                    search(query)
                }
            if DialogueIndex.queryWords(searched).isEmpty {
                note("Type at least two letters. Lines are matched however they're written: case, accents and punctuation don't matter.")
            } else if results.isEmpty {
                note("No line with those words")
            }
            let now = model.vlc.timeMs
            ForEach(Array(results.enumerated()), id: \.offset) { _, c in
                let at = PlayerDialogue.shown(c, delayMs: model.subDelayMs)
                Button {
                    model.jump(to: at)
                    model.closePanel()
                } label: {
                    HStack(alignment: .firstTextBaseline, spacing: 10) {
                        Text(PlayerMath.clock(at)).font(.subheadline.monospacedDigit()).foregroundStyle(ink.opacity(0.65))
                        Text(PlayerDialogue.highlighted(c.text, query: searched)).font(.subheadline).multilineTextAlignment(.leading)
                        Spacer(minLength: 0)
                        if at > now {
                            Text("ahead").font(.caption2.weight(.semibold)).foregroundStyle(ink.opacity(0.75))
                                .padding(.horizontal, 7).padding(.vertical, 2)
                                .background(Color.white.opacity(0.12), in: Capsule())
                        }
                    }
                    .padding(.horizontal, 12).padding(.vertical, 9)
                    .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
            }
        }
    }

    private func search(_ q: String) {
        results = lines.index.search(q)
        searched = q
    }
}

// ---------- Ask the Movie ----------

/// Whether Tools shows Ask the Movie: ready, greyed out with what to do, or not at all (no Apple Intelligence here).
@MainActor
enum AskMovieRow: Equatable {
    case ready
    case blocked(String)
    case hidden

    /// Tools redraws twice a second while open; the system is asked at most every few seconds.
    private static var cached: (row: AskMovieRow, at: Date)?

    static var current: AskMovieRow {
        if let c = cached, Date().timeIntervalSince(c.at) < 5 { return c.row }
        let row = check()
        cached = (row, Date())
        return row
    }

    private static func check() -> AskMovieRow {
        #if canImport(FoundationModels)
        if #available(iOS 26.0, *) {
            switch SystemLanguageModel.default.availability {
            case .available: return .ready
            case .unavailable(.appleIntelligenceNotEnabled): return .blocked("Turn on Apple Intelligence in Settings")
            case .unavailable(.modelNotReady): return .blocked("Apple Intelligence is still getting ready")
            default: return .hidden
            }
        }
        #endif
        return .hidden
    }
}

/// The Ask the Movie page, where the system has it.
struct AskMovieHost: View {
    @ObservedObject var model: PlayerModel

    var body: some View {
        #if canImport(FoundationModels)
        if #available(iOS 26.0, *) {
            AskMoviePage(model: model, lines: model.lines)
        } else {
            note("Ask the Movie needs Apple Intelligence (iOS 26).")
        }
        #else
        note("Ask the Movie needs Apple Intelligence (iOS 26).")
        #endif
    }
}

#if canImport(FoundationModels)
/// Three quick questions or your own; the answer comes from the dialogue up to now only, on this device.
@available(iOS 26.0, *)
struct AskMoviePage: View {
    @ObservedObject var model: PlayerModel
    @ObservedObject var lines: PlayerDialogue
    @StateObject private var ask = AskMovieModel()
    @State private var question = ""

    /// What the button says, and the fuller question the model gets (the same as Android).
    private static let quick: [(String, String)] = [
        ("What's happened so far?", "What has happened so far? Give a short recap, in order."),
        ("Who's who?", "Who's who so far? Name the main people in the dialogue and how they are connected."),
        ("Remind me what just happened", "Remind me what just happened in the last few minutes."),
    ]

    var body: some View {
        if lines.status != .ready {
            LinesStatusView(model: model, lines: lines)
        } else {
            VStack(alignment: .leading, spacing: 8) {
                ForEach(0..<Self.quick.count, id: \.self) { i in
                    let q = Self.quick[i]
                    Button { run(q.0, q.1) } label: {
                        Text(q.0).font(.subheadline.weight(.semibold)).foregroundStyle(ink)
                            .frame(maxWidth: .infinity, alignment: .leading)
                            .padding(.horizontal, 14).padding(.vertical, 10)
                            .background(Color.white.opacity(0.1), in: Capsule())
                    }
                    .buttonStyle(.plain)
                    .disabled(ask.working != nil)
                }
            }
            .padding(.horizontal, 12).padding(.vertical, 6)
            fieldStyle(TextField("", text: $question, prompt: Text("Ask about what you've seen…").foregroundColor(ink.opacity(0.4)))
                .submitLabel(.send)
                .onSubmit { let q = question.trimmingCharacters(in: .whitespacesAndNewlines); if !q.isEmpty { question = ""; run(q, q) } })
                .disabled(ask.working != nil)
            if let a = ask.asked {
                Text(a).font(.subheadline.weight(.bold)).foregroundStyle(Theme.gold).fixedSize(horizontal: false, vertical: true)
                    .padding(.horizontal, 12).padding(.top, 10)
            }
            if let w = ask.working {
                HStack(spacing: 10) {
                    ProgressView().tint(ink)
                    Text(w).font(.subheadline).fixedSize(horizontal: false, vertical: true)
                    Spacer(minLength: 0)
                    Button("Stop") { ask.stop() }.font(.subheadline.weight(.semibold)).foregroundStyle(Theme.gold).buttonStyle(.plain)
                }
                .padding(.horizontal, 12).padding(.vertical, 8)
            }
            if let answer = ask.answer {
                Text(answer).font(.subheadline).textSelection(.enabled).fixedSize(horizontal: false, vertical: true)
                    .padding(.horizontal, 12).padding(.vertical, 6)
            }
            note("Answers come only from the dialogue up to now, worked out on this \(deviceWord). It can't see the picture, so it may miss things.")
                .onDisappear { ask.stop() }
        }
    }

    private func run(_ shown: String, _ prompt: String) {
        // Lines shifted with Subtitle timing show later (or earlier) than the file says; only those already on screen count.
        let now = model.vlc.timeMs - Int64(model.subDelayMs)
        ask.ask(shown, prompt: prompt, lines: lines, nowMs: now, video: model.item.target.key)
    }
}

/// Asks Apple's on-device model (FoundationModels). Runs only while answering a question the user asked: nothing
/// in the background, nothing sent anywhere. Each question is a fresh session, so the context never piles up.
@available(iOS 26.0, *)
@MainActor
final class AskMovieModel: ObservableObject {
    @Published private(set) var asked: String?
    @Published private(set) var answer: String?
    /// What it's doing while it works; nil when idle.
    @Published private(set) var working: String?
    private var task: Task<Void, Never>?

    func ask(_ shown: String, prompt: String, lines: PlayerDialogue, nowMs: Int64, video: String) {
        task?.cancel()
        asked = shown
        answer = nil
        working = "Working it out on this \(deviceWord)…"
        task = Task { [weak self] in
            guard let self else { return }
            do {
                let text = try await self.work(prompt, lines: lines, nowMs: nowMs, video: video)
                guard !Task.isCancelled else { return }
                self.answer = text.isEmpty ? AskContext.unknown : text
            } catch {
                guard !Task.isCancelled, !(error is CancellationError) else { return }
                self.answer = Self.message(error)
            }
            self.working = nil
        }
    }

    func stop() {
        task?.cancel()
        task = nil
        if working != nil { working = nil; answer = "Stopped." }
    }

    private func work(_ prompt: String, lines: PlayerDialogue, nowMs: Int64, video: String) async throws -> String {
        // Spoiler-proof: nothing that starts after this moment is read.
        let seen = AskContext.before(lines.cues, nowMs: nowMs)
        guard !seen.isEmpty else { return "No one has said anything yet at this point." }
        let question = AskContext.question(prompt)
        let room = AskContext.room(question: question)
        let split = AskContext.split(seen, room: room)
        var summaries: [String] = []
        for (i, chunk) in split.chunks.enumerated() {
            try Task.checkCancellation()
            let key = AskContext.chunkKey(video: video, index: i, chunk: chunk)
            if let s = lines.summaries[key] { summaries.append(s); continue }
            working = "Reading the dialogue so far… \(i + 1) of \(split.chunks.count)"
            let s = try await summarise(AskContext.summaryPrompt(AskContext.text(chunk)))
            lines.summaries[key] = s
            summaries.append(s)
        }
        let recent = AskContext.recentText(split.recent, limit: split.chunks.isEmpty ? room : AskContext.recentChars)
        let fitted = try await AskContext.compact(summaries, budget: AskContext.summaryBudget(recent: recent, question: question)) { parts in
            let key = "merge|" + parts.joined(separator: "\u{1}")
            if let m = lines.summaries[key] { return m }
            self.working = "Reading the dialogue so far…"
            let m = try await self.summarise(AskContext.mergePrompt(parts))
            lines.summaries[key] = m
            return m
        }
        try Task.checkCancellation()
        working = "Working it out on this \(deviceWord)…"
        do {
            return try await respond(summaries: fitted, recent: recent, question: question)
        } catch let e as LanguageModelSession.GenerationError {
            // Characters per token is a guess; if it ran over, once more with half as much.
            guard case .exceededContextWindowSize = e else { throw e }
            let shorter = String(recent.suffix(recent.count / 2))
            let fewer = try await AskContext.compact(fitted, budget: AskContext.summaryBudget(recent: recent, question: question) / 2) { parts in
                try await self.summarise(AskContext.mergePrompt(parts))
            }
            return try await respond(summaries: fewer, recent: shorter, question: question)
        }
    }

    private func respond(summaries: [String], recent: String, question: String) async throws -> String {
        let session = LanguageModelSession(instructions: AskContext.instructions)
        let response = try await session.respond(to: AskContext.prompt(summaries: summaries, recent: recent, question: question))
        return response.content.trimmingCharacters(in: .whitespacesAndNewlines)
    }

    /// One part of the dialogue in a few sentences. A part the model's safety rules won't take is left out.
    private func summarise(_ prompt: String) async throws -> String {
        let session = LanguageModelSession(instructions: AskContext.summaryInstructions)
        do {
            return try await session.respond(to: prompt).content.trimmingCharacters(in: .whitespacesAndNewlines)
        } catch let e as LanguageModelSession.GenerationError {
            if case .guardrailViolation = e { return "" }
            throw e
        }
    }

    private static func message(_ error: Error) -> String {
        if let e = error as? LanguageModelSession.GenerationError {
            switch e {
            case .exceededContextWindowSize: return "That was more than the on-device model can read at once. Try a shorter question."
            case .guardrailViolation: return "Apple's on-device model won't answer that one. Try asking another way."
            default: break
            }
        }
        return "Couldn't work out an answer on this \(deviceWord)."
    }
}
#endif
#endif

import SwiftUI

/*
 * The cinema passport on Apple TV (Cinema Journal only; opened from Library): what you've watched, by country,
 * language and decade, the stamps to earn and the stamps collected, at 10-foot sizes. Every total, stamp, collected
 * stamp and line is a reading stop, so the remote moves through the whole page. Same data and lookups as the phone's
 * passport (Core/Passport.swift: films and series from watch history; where they come from needs the TMDB key).
 * Android TV: feature/tv/TvPassport.kt.
 */

/// Opens the passport on TV.
struct TVPassportLink: Hashable {}

struct TVPassportView: View {
    @EnvironmentObject var app: AppModel
    @State private var summary: PassportSummary?
    @State private var collected: [CollectedStamp] = []

    var body: some View {
        ScrollView(.vertical) {
            VStack(alignment: .leading, spacing: 50) {
                TVJPaneHeading(kicker: "Your travels", title: "Cinema passport", sub: "Where your films and series come from")
                if let s = summary { content(s) } else { ProgressView().frame(maxWidth: .infinity) }
            }
            .padding(.horizontal, TVJ.edge).padding(.vertical, 50)
        }
        .scrollClipDisabled()
        .background(Theme.background.ignoresSafeArea())
        .task(id: app.tmdbConnected) { await load() }
    }

    /// The saved lookups show at once; missing titles are looked up (as on the phone) and the page fills in.
    private func load() async {
        let watched = PassportMath.watched(Array(app.library.progress.values))
        let store = PassportStore.shared
        let known = store.cached()
        summary = PassportMath.summarize(watched, facts: known)
        collected = PassportMath.collected(watched, facts: known)
        guard app.tmdbConnected else { return }
        let tmdb = app.tmdb
        let facts = await store.fill(watched) { type, imdb in (try? await tmdb.passportFacts(type, imdb: imdb)) ?? nil }
        if Task.isCancelled { return }
        summary = PassportMath.summarize(watched, facts: facts)
        collected = PassportMath.collected(watched, facts: facts)
    }

    @ViewBuilder private func content(_ s: PassportSummary) -> some View {
        HStack(spacing: 30) {
            total("\(s.films)", "Films")
            total("\(s.series)", "Series")
            total("\(s.countries.count)", "Countries")
            total("\(s.languages.count)", "Languages")
        }
        .focusSection()
        if s.films + s.series == 0 {
            Text("Finish a film or an episode and your passport starts filling in.")
                .font(Theme.ui(26)).foregroundStyle(Theme.secondary).tvjReadingStop()
        } else if !app.tmdbConnected && s.unknown > 0 {
            Text("Countries, languages and decades need your TMDB key (Settings → Accounts). Films and series are counted without it.")
                .font(Theme.ui(24)).foregroundStyle(Theme.secondary).tvjReadingStop()
        }

        section("Milestones", "\(s.stamps.filter(\.earned).count) of \(s.stamps.count) stamps") {
            LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: 24), count: 4), spacing: 24) {
                ForEach(s.stamps) { stamp($0) }
            }
        }

        if !collected.isEmpty {
            section("Collected stamps", "\(collected.count)") {
                LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: 30), count: 4), spacing: 36) {
                    ForEach(collected) { TVInkStamp(stamp: $0) }
                }
            }
        }
        if !s.countries.isEmpty {
            bars("Where the films were made", s.countries.prefix(30).map { (PassportMath.flag($0.0) + "  " + PassportMath.countryName($0.0), $0.1) })
        }
        if !s.languages.isEmpty {
            bars("Original language", s.languages.prefix(20).map { (PassportMath.languageName($0.0), $0.1) })
        }
        if !s.decades.isEmpty {
            bars("When they were made", s.decades.map { (String($0.0) + "s", $0.1) })
        }
    }

    private func section<C: View>(_ kicker: String, _ sub: String, @ViewBuilder _ content: () -> C) -> some View {
        VStack(alignment: .leading, spacing: 20) {
            Rectangle().fill(Theme.divider).frame(height: 1)
            HStack(alignment: .lastTextBaseline, spacing: 20) {
                TVJKicker(kicker)
                Text(sub).font(Theme.ui(22)).foregroundStyle(Theme.secondary)
            }
            content()
        }
        .focusSection()
    }

    private func total(_ value: String, _ label: String) -> some View {
        VStack(alignment: .leading, spacing: 4) {
            Text(value).font(Theme.display(80)).foregroundStyle(Theme.text)
            TVJKicker(label, color: Theme.secondary, size: 18)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .tvjReadingStop()
    }

    private func stamp(_ st: PassportStamp) -> some View {
        VStack(alignment: .leading, spacing: 8) {
            Image(systemName: st.earned ? "seal.fill" : "seal").font(.system(size: 40))
                .foregroundStyle(st.earned ? Theme.gold : Theme.secondary.opacity(0.6))
            Text(st.title).font(Theme.ui(24, .semibold)).foregroundStyle(st.earned ? Theme.text : Theme.secondary).lineLimit(2)
            Text(st.earned ? st.line : "\(min(st.have, st.need)) / \(st.need)").font(Theme.ui(20)).foregroundStyle(Theme.secondary).lineLimit(2)
        }
        .frame(maxWidth: .infinity, minHeight: 170, alignment: .topLeading)
        .padding(.vertical, 14)
        .opacity(st.earned ? 1 : 0.75)
        .tvjReadingStop()
    }

    private func bars(_ heading: String, _ rows: [(String, Int)]) -> some View {
        let top = max(1, rows.map(\.1).max() ?? 1)
        return section(heading, "\(rows.count)") {
            VStack(alignment: .leading, spacing: 4) {
                ForEach(Array(rows.enumerated()), id: \.offset) { _, r in
                    HStack(spacing: 24) {
                        Text(r.0).font(Theme.ui(24)).foregroundStyle(Theme.text).lineLimit(1).frame(width: 420, alignment: .leading)
                        GeometryReader { g in
                            Capsule().fill(Theme.gold.opacity(0.8)).frame(width: max(6, g.size.width * Double(r.1) / Double(top)), height: 10)
                                .frame(maxHeight: .infinity, alignment: .center)
                        }
                        .frame(height: 30)
                        Text("\(r.1)").font(Theme.ui(22).monospacedDigit()).foregroundStyle(Theme.secondary).frame(width: 60, alignment: .trailing)
                    }
                    .padding(.vertical, 6)
                    .tvjReadingStop()
                }
            }
        }
    }
}

/// A collected stamp, printed like a passport's entry stamp: a double ring in brass, set at a slight angle.
private struct TVInkStamp: View {
    let stamp: CollectedStamp

    var body: some View {
        VStack(spacing: 8) {
            ring
                .frame(width: 200, height: 200)
                .rotationEffect(.degrees(Self.angle(stamp.id)))
            Text(stamp.title).font(Theme.ui(22, .medium)).foregroundStyle(Theme.text).multilineTextAlignment(.center).lineLimit(2)
            Text(stamp.film).font(Theme.ui(18)).italic().foregroundStyle(Theme.secondary).multilineTextAlignment(.center).lineLimit(2)
        }
        .frame(maxWidth: .infinity)
        .padding(.vertical, 10)
        .tvjReadingStop()
        .accessibilityElement(children: .combine)
    }

    private var ring: some View {
        ZStack {
            Circle().stroke(Theme.gold, lineWidth: 3).padding(3)
            Circle().stroke(Theme.gold, style: StrokeStyle(lineWidth: 1.2, dash: [6, 4])).padding(14)
            VStack(spacing: 4) {
                Text(Self.label(stamp.kind)).font(Theme.ui(13, .semibold)).tracking(1.6).foregroundStyle(Theme.gold)
                Text(stamp.mark).font(Theme.display(52)).foregroundStyle(Theme.gold).lineLimit(1).minimumScaleFactor(0.5)
                Text(Self.date(stamp.at)).font(Theme.ui(13, .semibold)).tracking(1.2).foregroundStyle(Theme.gold.opacity(0.85))
            }
            .padding(.horizontal, 30)
        }
    }

    static func label(_ k: CollectedStamp.Kind) -> String {
        switch k {
        case .country: return "ADMITTED"
        case .decade: return "ERA"
        case .language: return "LANGUAGE"
        case .director: return "DIRECTOR"
        case .world: return "WORLD CINEMA"
        }
    }

    static func date(_ ms: Double) -> String {
        let f = DateFormatter()
        f.locale = Locale(identifier: "en_US_POSIX")
        f.dateFormat = "d MMM yyyy"
        return f.string(from: Date(timeIntervalSince1970: ms / 1000)).uppercased()
    }

    static func angle(_ id: String) -> Double {
        var h: Int32 = 0
        for u in id.utf16 { h = h &* 31 &+ Int32(u) }
        return Double(h % 7 - 3) * 1.6
    }
}

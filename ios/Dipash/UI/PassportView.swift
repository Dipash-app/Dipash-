import SwiftUI

/// Cinema passport (Android `PassportScreen`): what you've watched, by country, language and decade, with stamps
/// to earn. Films and series are counted from watch history; where they come from needs the TMDB key.
struct PassportView: View {
    @EnvironmentObject var app: AppModel
    /// Shown as a tab (Cinema Journal Collection): no title bar of its own.
    var inline = false
    @State private var summary: PassportSummary?
    /// Stamps collected: firsts from each country, decade and language, five by one director, ten not in English.
    @State private var collected: [CollectedStamp] = []

    var body: some View {
        if inline {
            page
        } else {
            page
                .navigationTitle("Cinema passport")
                .navigationBarTitleDisplayMode(.inline)
                .toolbar(.hidden, for: .tabBar)
        }
    }

    private var page: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 28) {
                if let s = summary { content(s) } else { ProgressView().frame(maxWidth: .infinity).padding(.top, 40) }
            }
            .padding(.vertical, 16)
        }
        .background(Theme.background.ignoresSafeArea())
        .task(id: app.tmdbConnected) { await load() }
    }

    /// The saved lookups show at once; missing titles are looked up (four at a time) and the page fills in.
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
        LazyVGrid(columns: [GridItem(.flexible(), spacing: 10), GridItem(.flexible(), spacing: 10)], spacing: 10) {
            tile("\(s.films)", "Films")
            tile("\(s.series)", "Series")
            tile("\(s.countries.count)", "Countries")
            tile("\(s.languages.count)", "Languages")
        }
        .padding(.horizontal, 20)

        if s.films + s.series == 0 {
            Text("Finish a film or an episode and your passport starts filling in.")
                .font(.subheadline).foregroundStyle(Theme.secondary).padding(.horizontal, 20)
        } else if !app.tmdbConnected && s.unknown > 0 {
            Text("Countries, languages and decades need your TMDB key (Settings → Metadata). Films and series are counted without it.")
                .font(.footnote).foregroundStyle(Theme.secondary).padding(.horizontal, 20)
        }

        VStack(alignment: .leading, spacing: 12) {
            SectionTitle(text: "Stamps", subtitle: "\(s.stamps.filter(\.earned).count) of \(s.stamps.count)")
            LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: 10), count: 3), spacing: 10) {
                ForEach(s.stamps) { stamp($0) }
            }
            .padding(.horizontal, 20)
        }

        if !collected.isEmpty {
            VStack(alignment: .leading, spacing: 12) {
                SectionTitle(text: "Collected stamps", subtitle: "\(collected.count)")
                LazyVGrid(columns: [GridItem(.flexible(), spacing: 14), GridItem(.flexible(), spacing: 14)], spacing: 18) {
                    ForEach(collected) { InkStamp(stamp: $0) }
                }
                .padding(.horizontal, 20)
            }
        }

        if !s.countries.isEmpty {
            bars("Countries", s.countries.prefix(30).map { (PassportMath.flag($0.0) + "  " + PassportMath.countryName($0.0), $0.1) })
        }
        if !s.languages.isEmpty {
            bars("Languages", s.languages.prefix(20).map { (PassportMath.languageName($0.0), $0.1) })
        }
        if !s.decades.isEmpty { decades(s.decades) }
    }

    private func tile(_ value: String, _ label: String) -> some View {
        VStack(alignment: .leading, spacing: 2) {
            Text(value).font(Theme.display(30)).foregroundStyle(Theme.text)
            Text(label).font(.caption).foregroundStyle(Theme.secondary)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(14)
        .background(Theme.surface, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
    }

    private func stamp(_ st: PassportStamp) -> some View {
        VStack(spacing: 6) {
            Image(systemName: st.earned ? "seal.fill" : "seal").font(.system(size: 26))
                .foregroundStyle(st.earned ? Theme.gold : Theme.secondary.opacity(0.6))
            Text(st.title).font(.caption.weight(.semibold)).foregroundStyle(st.earned ? Theme.text : Theme.secondary)
                .multilineTextAlignment(.center).lineLimit(2)
            Text(st.earned ? st.line : "\(min(st.have, st.need)) / \(st.need)").font(.caption2).foregroundStyle(Theme.secondary)
                .multilineTextAlignment(.center).lineLimit(2)
        }
        .frame(maxWidth: .infinity, minHeight: 112)
        .padding(8)
        .background(Theme.surface, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
        .opacity(st.earned ? 1 : 0.75)
        .accessibilityElement(children: .combine)
    }

    private func bars(_ heading: String, _ rows: [(String, Int)]) -> some View {
        let top = max(1, rows.map(\.1).max() ?? 1)
        return VStack(alignment: .leading, spacing: 10) {
            SectionTitle(text: heading)
            VStack(spacing: 8) {
                ForEach(Array(rows.enumerated()), id: \.offset) { _, r in
                    HStack(spacing: 10) {
                        Text(r.0).font(.subheadline).foregroundStyle(Theme.text).lineLimit(1).frame(width: 150, alignment: .leading)
                        GeometryReader { g in
                            Capsule().fill(Theme.gold.opacity(0.8)).frame(width: max(4, g.size.width * Double(r.1) / Double(top)), height: 6)
                                .frame(maxHeight: .infinity, alignment: .center)
                        }
                        .frame(height: 16)
                        Text("\(r.1)").font(.caption.monospacedDigit()).foregroundStyle(Theme.secondary).frame(width: 28, alignment: .trailing)
                    }
                }
            }
            .padding(.horizontal, 20)
        }
    }

    private func decades(_ list: [(Int, Int)]) -> some View {
        let top = max(1, list.map(\.1).max() ?? 1)
        return VStack(alignment: .leading, spacing: 10) {
            SectionTitle(text: "Decades")
            HStack(alignment: .bottom, spacing: 8) {
                ForEach(list, id: \.0) { d in
                    VStack(spacing: 4) {
                        Text("\(d.1)").font(.caption2.monospacedDigit()).foregroundStyle(Theme.secondary)
                        RoundedRectangle(cornerRadius: 4).fill(Theme.gold.opacity(0.85)).frame(height: max(4, 100 * Double(d.1) / Double(top)))
                        Text(String(format: "'%02d", d.0 % 100) + "s").font(.caption2).foregroundStyle(Theme.secondary)
                    }
                    .frame(maxWidth: 44)
                }
            }
            .frame(height: 140, alignment: .bottom)
            .padding(.horizontal, 20)
        }
    }
}

/// A collected stamp, printed like a passport's entry stamp (Android `InkStamp`): a double ring in the accent colour
/// (solid outside, dashed inside), set at a slight angle, what it's for, the mark large in the middle (country or
/// language code, decade, count) and the date; under it, what it was given for and the film that earned it.
private struct InkStamp: View {
    let stamp: CollectedStamp

    var body: some View {
        VStack(spacing: 0) {
            ring
                .frame(width: 132, height: 132)
                .rotationEffect(.degrees(InkStamp.angle(stamp.id)))
            Text(stamp.title).font(.subheadline.weight(.medium)).foregroundStyle(Theme.text)
                .multilineTextAlignment(.center).padding(.top, 6)
            Text(stamp.film).font(.caption).italic().foregroundStyle(Theme.secondary)
                .multilineTextAlignment(.center).lineLimit(2)
        }
        .frame(maxWidth: .infinity)
        .accessibilityElement(children: .combine)
    }

    private var ring: some View {
        ZStack {
            Circle().stroke(Theme.gold, lineWidth: 2).padding(2)
            Circle().stroke(Theme.gold, style: StrokeStyle(lineWidth: 0.8, dash: [4, 3])).padding(9)
            VStack(spacing: 2) {
                Text(InkStamp.label(stamp.kind)).font(Theme.ui(8, .semibold)).tracking(1.4).foregroundStyle(Theme.gold)
                Text(stamp.mark).font(Theme.display(34)).foregroundStyle(Theme.gold).lineLimit(1).minimumScaleFactor(0.5)
                Text(InkStamp.date(stamp.at)).font(Theme.ui(8, .semibold)).tracking(1).foregroundStyle(Theme.gold.opacity(0.85))
            }
            .padding(.horizontal, 20)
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

    /// "20 DEC 2026".
    static func date(_ ms: Double) -> String {
        let f = DateFormatter()
        f.locale = Locale(identifier: "en_US_POSIX")
        f.dateFormat = "d MMM yyyy"
        return f.string(from: Date(timeIntervalSince1970: ms / 1000)).uppercased()
    }

    /// The same small tilt for a stamp every time (as Android: its id's hash, -4.8 to 4.8 degrees).
    static func angle(_ id: String) -> Double {
        var h: Int32 = 0
        for u in id.utf16 { h = h &* 31 &+ Int32(u) }
        return Double(h % 7 - 3) * 1.6
    }
}

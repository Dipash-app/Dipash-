import SwiftUI

/// Opens Your Year in Film for a year (registered with the title destinations).
struct YearLink: Hashable { let year: Int }

/// Works the page out when it opens (never on Home): first from what's on the phone, then once more after genres and
/// people are looked up. Nothing is sent anywhere but the title lookups (Cinemeta; TMDB with the user's key).
@MainActor
final class YearPageModel: ObservableObject {
    @Published var review: YearReview?
    @Published var years: [Int] = []
    @Published var looking = false
    private var job: Task<Void, Never>?

    func show(_ year: Int, app: AppModel) {
        job?.cancel()
        let cal = Calendar.current
        let all = YearCalc.fromFinishes(app.library.finishes)
        let library = app.library.watchlist + app.library.favourites
        let favourites = app.library.favourites.map(\.id)
        let moments = app.momentList
        let oldest = app.library.oldestHistoryMs
        let key = app.tmdbConnected
        let tmdb = app.tmdb
        let store = app.yearFacts
        let momentDir = app.moments
        var pictures: [String: String] = [:]
        for m in moments where YearCalc.yearOf(m.createdAt, cal) == year {
            let f = momentDir.picture(m.id)
            if FileManager.default.fileExists(atPath: f.path) { pictures[m.id] = f.absoluteString }
        }
        let pics = pictures
        var ys = YearCalc.years(all, cal)
        if !ys.contains(year) { ys.append(year); ys.sort(by: >) }
        years = ys
        let calc: @Sendable ([String: YearFacts]) -> YearReview = { facts in
            YearCalc.review(year: year, calendar: cal, all: all, library: library, favouriteIds: favourites, moments: moments,
                            facts: facts, oldest: oldest, tmdb: key, momentPicture: { pics[$0] }, locale: .current)
        }
        let wanted: [(TitleType, String)] = all.filter { YearCalc.yearOf($0.at, cal) == year }.map { ($0.episode ? .series : .movie, $0.imdbId) }
        job = Task {
            let cached = await store.cached()
            let first = await Task.detached(priority: .userInitiated) { calc(cached) }.value
            guard !Task.isCancelled else { return }
            review = first
            looking = true
            let filled = await store.fill(wanted, withPeople: key, details: YearPageModel.details, people: key ? YearPageModel.people(tmdb) : nil)
            guard !Task.isCancelled else { return }
            let second = await Task.detached(priority: .userInitiated) { calc(filled) }.value
            guard !Task.isCancelled else { return }
            review = second
            looking = false
        }
    }

    /// Genres, artwork and running time from Cinemeta (no key needed).
    nonisolated static let details: YearFactsStore.Details = { type, id in
        guard let d = try? await Cinemeta.details(type, id) else { return nil }
        return YearFacts(name: d.title.name, genres: d.title.genres, poster: d.title.poster, backdrop: d.title.background,
                         runtimeMin: YearFacts.minutes(d.runtime))
    }

    /// Directors and the first actors from TMDB, with the user's key.
    nonisolated static func people(_ tmdb: Tmdb) -> YearFactsStore.People {
        { id in
            guard let c = try? await tmdb.credits(imdb: id, type: .movie) else { return nil }
            return (c.directors.map { FactPerson(id: $0.id, name: $0.name, photo: $0.photo) },
                    c.cast.prefix(8).map { FactPerson(id: $0.id, name: $0.name, photo: $0.photo) })
        }
    }
}

/// Your Year in Film: a magazine-style look back at one year of this device's history (Android's YearInFilmPage). Works
/// in the classic look and the Journal (theme colours and the serif face). Nothing moves, so it costs no battery while open.
struct YearInFilmPage: View {
    @EnvironmentObject var app: AppModel
    @StateObject private var model = YearPageModel()
    @State private var year: Int

    init(year: Int) { _year = State(initialValue: year) }

    private let edge: CGFloat = 22

    var body: some View {
        GeometryReader { geo in
            let width = min(geo.size.width, 720) - edge * 2
            ScrollViewReader { proxy in
                ScrollView {
                    VStack(alignment: .leading, spacing: 0) {
                        if let r = model.review {
                            cover(r, height: 560, width: geo.size.width).id("top")
                            VStack(alignment: .leading, spacing: 0) { content(r, width: width, proxy: proxy) }
                                .frame(width: width, alignment: .leading)
                                .frame(maxWidth: .infinity)
                        } else {
                            ProgressView().frame(maxWidth: .infinity).padding(.top, 200).id("top")
                        }
                    }
                    .padding(.bottom, 48)
                }
                .ignoresSafeArea(edges: .top)
            }
        }
        .background(Theme.background.ignoresSafeArea())
        .floatingBackButton()
        .task(id: year) { await model.show(year, app: app) }
    }

    @ViewBuilder private func content(_ r: YearReview, width: CGFloat, proxy: ScrollViewProxy) -> some View {
        numbers(r)
        firstChapters(r, width: width)
        laterChapters(r, width: width, proxy: proxy)
        colophon(r)
    }

    @ViewBuilder private func firstChapters(_ r: YearReview, width: CGFloat) -> some View {
        if r.empty {
            chapter("Still to come", "Nothing finished on this device in \(String(r.year)) yet") {
                Text("When you watch a film or an episode to the end, it starts here. Your year is kept on this device.")
                    .font(.body).foregroundStyle(Theme.secondary)
            }
        }
        if r.small && !r.all.isEmpty {
            chapter("The short list", r.titles == 1 ? "The one you watched" : "Every one of them") { spread(r.all, width: width) }
        }
        if r.showBookends, let f = r.first, let l = r.last {
            chapter("Bookends", "How the year opened and closed") {
                HStack(alignment: .top, spacing: 16) {
                    tile(f, "First", width: (width - 16) / 2)
                    tile(l, "Last", width: (width - 16) / 2)
                }
            }
        }
        if let b = r.busiest {
            chapter("The calendar", "\(YearText.months[b]) was your busiest month") { monthStrip(r.months, busiest: b) }
        }
        if r.showGenres {
            chapter("What you reached for", YearText.genreLine(r)) { genres(Array(r.genres.prefix(5))) }
        }
    }

    @ViewBuilder private func laterChapters(_ r: YearReview, width: CGFloat, proxy: ScrollViewProxy) -> some View {
        if r.showPeople {
            chapter("Familiar faces", "The people you kept coming back to") { people(Array(r.people.filter { $0.count >= 2 }.prefix(4))) }
        }
        if r.showLongHaul, let lh = r.longest {
            chapter("The long haul", "The longest sitting of your year") { wide(lh, YearText.hm(lh.minutes ?? 0), width: width) }
        }
        if r.showFavourites {
            chapter("Kept close", "Favourited this year") { shelf(Array(r.favourites.prefix(6)), width: width) }
        }
        if !r.moments.isEmpty {
            chapter("Moments", YearText.momentsTitle(r.moments.count)) { momentsList(Array(r.moments.prefix(3))) }
        }
        let others = model.years.filter { $0 != r.year }
        if !others.isEmpty {
            chapter("Earlier years", "Your history goes back further") {
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 10) {
                        ForEach(others, id: \.self) { y in
                            JournalButton(text: String(y), filled: false) {
                                year = y
                                withAnimation(nil) { proxy.scrollTo("top", anchor: .top) }
                            }
                        }
                    }
                }
            }
        }
    }

    // ---------- Cover and numbers ----------

    /// A picture from the year, clear across its upper part, fading into the page behind the type only. The scrim is
    /// Android's strong one (its lighter scrim for dark pictures needs the picture's brightness, not read here).
    private func cover(_ r: YearReview, height: CGFloat, width: CGFloat) -> some View {
        ZStack(alignment: .bottomLeading) {
            if let c = r.cover {
                Artwork(url: c, fallback: "", requestWidth: 1280, maxPixels: 1600).frame(width: width, height: height)
            } else {
                Theme.surface.frame(width: width, height: height)
            }
            LinearGradient(stops: [.init(color: .clear, location: 0.5), .init(color: Theme.background.opacity(0.92), location: 0.62),
                                   .init(color: Theme.background.opacity(0.92), location: 0.88), .init(color: Theme.background, location: 1)],
                           startPoint: .top, endPoint: .bottom)
            VStack(alignment: .leading, spacing: 4) {
                JournalKicker("Your Year in Film")
                Text(String(r.year)).font(Theme.display(96)).foregroundStyle(Theme.text).lineLimit(1).minimumScaleFactor(0.5)
                Text(YearText.headline(r)).font(Theme.display(26)).italic().foregroundStyle(Theme.text).fixedSize(horizontal: false, vertical: true)
            }
            .padding(.horizontal, edge).padding(.bottom, 22)
            .frame(maxWidth: 720, alignment: .leading)
        }
        .frame(width: width, height: height)
        .clipped()
        .accessibilityElement(children: .combine)
    }

    @ViewBuilder private func numbers(_ r: YearReview) -> some View {
        let cells = YearText.numbers(r)
        if !cells.isEmpty {
            VStack(spacing: 0) {
                Divider().overlay(Theme.divider)
                HStack(alignment: .top, spacing: 12) {
                    ForEach(Array(cells.enumerated()), id: \.offset) { i, c in
                        if i > 0 { Rectangle().fill(Theme.divider).frame(width: 0.5) }
                        VStack(alignment: .leading, spacing: 2) {
                            Text(c.0).font(Theme.display(40)).foregroundStyle(Theme.text)
                            Text(c.1).font(.caption).foregroundStyle(Theme.secondary).lineLimit(2)
                        }
                        .frame(maxWidth: .infinity, alignment: .leading)
                    }
                }
                .fixedSize(horizontal: false, vertical: true)
                .padding(.vertical, 18)
                Divider().overlay(Theme.divider)
            }
            .padding(.bottom, 8)
        }
    }

    private func chapter<C: View>(_ kicker: String, _ title: String, @ViewBuilder _ content: () -> C) -> some View {
        VStack(alignment: .leading, spacing: 0) {
            JournalKicker(kicker)
            Text(title).font(Theme.display(24)).foregroundStyle(Theme.text).fixedSize(horizontal: false, vertical: true)
                .padding(.top, 4).padding(.bottom, 14)
            content()
        }
        .padding(.top, 32)
    }

    // ---------- Posters ----------

    /// A poster at an exact 2:3, with its name under it; tap for the title page.
    private func poster(_ t: YearTitle, width: CGFloat) -> some View {
        NavigationLink(value: t.asTitle) {
            VStack(alignment: .leading, spacing: 6) {
                Artwork(url: t.poster, fallback: t.name, requestWidth: Int(width * 3), maxPixels: width * 3)
                    .frame(width: width, height: width * 1.5)
                Text(t.name).font(.subheadline).foregroundStyle(Theme.text).lineLimit(1)
            }
            .frame(width: width, alignment: .leading)
        }
        .buttonStyle(PressableStyle())
        .accessibilityLabel("Open \(t.name)")
    }

    /// A short year's titles, large: one big poster beside two smaller, like a magazine spread.
    @ViewBuilder private func spread(_ items: [YearTitle], width: CGFloat) -> some View {
        let gap: CGFloat = 12
        switch items.count {
        case 1: poster(items[0], width: width * 0.62)
        case 2: HStack(alignment: .top, spacing: gap) { ForEach(items) { poster($0, width: (width - gap) / 2) } }
        case 3:
            // Both columns end together: big poster + caption = two small posters + captions + the gap between.
            let caption: CGFloat = 26
            let small = (width - gap - (caption + gap) / 1.5) / 3
            HStack(alignment: .top, spacing: gap) {
                poster(items[0], width: width - gap - small)
                VStack(spacing: gap) { ForEach(items.dropFirst()) { poster($0, width: small) } }
            }
        default: shelf(items, width: width)
        }
    }

    private func shelf(_ items: [YearTitle], width: CGFloat) -> some View {
        let gap: CGFloat = 12
        let w = (width - gap * 2) / 3
        return LazyVGrid(columns: Array(repeating: GridItem(.fixed(w), spacing: gap, alignment: .top), count: 3), alignment: .leading, spacing: 16) {
            ForEach(items) { poster($0, width: w) }
        }
    }

    private func tile(_ t: YearTitle, _ label: String, width: CGFloat) -> some View {
        VStack(alignment: .leading, spacing: 6) {
            JournalKicker(label, color: Theme.secondary)
            poster(t, width: width)
        }
    }

    /// A wide backdrop with the title over its lower edge.
    private func wide(_ t: YearTitle, _ label: String, width: CGFloat) -> some View {
        NavigationLink(value: t.asTitle) {
            ZStack(alignment: .bottomLeading) {
                Artwork(url: t.backdrop ?? t.poster, fallback: t.name, requestWidth: 1280, maxPixels: 1400)
                    .frame(width: width, height: width * 9 / 16)
                LinearGradient(stops: [.init(color: .clear, location: 0.45), .init(color: .black.opacity(0.78), location: 1)], startPoint: .top, endPoint: .bottom)
                VStack(alignment: .leading, spacing: 2) {
                    JournalKicker(label)
                    Text(t.name).font(Theme.display(22)).foregroundStyle(.white).lineLimit(2)
                }
                .padding(14)
            }
            .frame(width: width, height: width * 9 / 16)
            .clipped()
        }
        .buttonStyle(PressableStyle())
        .accessibilityLabel("Open \(t.name)")
    }

    // ---------- Chapters ----------

    /// Twelve quiet columns on one baseline, the busiest in the accent with its count above.
    private func monthStrip(_ months: [Int], busiest: Int) -> some View {
        let top = max(1, months.max() ?? 1)
        return HStack(alignment: .bottom, spacing: 6) {
            ForEach(0..<12, id: \.self) { i in
                VStack(spacing: 4) {
                    if i == busiest { Text("\(months[i])").font(.caption2.weight(.semibold)).foregroundStyle(Theme.gold) }
                    Rectangle().fill(i == busiest ? Theme.gold : Theme.text.opacity(0.18))
                        .frame(height: max(2, 60 * CGFloat(months[i]) / CGFloat(top)))
                    Text(String(YearText.months[i].prefix(1))).font(.caption2).foregroundStyle(i == busiest ? Theme.gold : Theme.secondary)
                }
                .frame(maxWidth: .infinity)
            }
        }
        .frame(height: 96, alignment: .bottom)
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(months.enumerated().map { "\(YearText.months[$0.offset]) \($0.element)" }.joined(separator: ", "))
    }

    private func genres(_ list: [(String, Int)]) -> some View {
        VStack(spacing: 0) {
            ForEach(Array(list.enumerated()), id: \.offset) { i, g in
                HStack(alignment: .lastTextBaseline) {
                    Text("\(i + 1)").font(Theme.kicker).foregroundStyle(Theme.gold).frame(width: 22, alignment: .leading)
                    Text(g.0).font(Theme.display(i == 0 ? 30 : 20)).foregroundStyle(Theme.text)
                    Spacer()
                    Text(YearText.count(g.1, "title")).font(.caption).foregroundStyle(Theme.secondary)
                }
                .padding(.vertical, 6)
                if i < list.count - 1 { Divider().overlay(Theme.divider.opacity(0.5)) }
            }
        }
    }

    private func people(_ list: [YearPerson]) -> some View {
        HStack(alignment: .top, spacing: 10) {
            ForEach(list) { p in
                personCell(p).frame(maxWidth: .infinity)
            }
            ForEach(0..<max(0, 4 - list.count), id: \.self) { _ in Color.clear.frame(maxWidth: .infinity, maxHeight: 1) }
        }
    }

    @ViewBuilder private func personCell(_ p: YearPerson) -> some View {
        let cell = VStack(spacing: 2) {
            ZStack {
                if let ph = p.photo {
                    Artwork(url: ph, fallback: "", requestWidth: 220, maxPixels: 240)
                } else {
                    ArtworkPlaceholder(seed: p.name)
                    Text(p.name.split(separator: " ").compactMap(\.first).prefix(2).map(String.init).joined())
                        .font(Theme.display(24)).foregroundStyle(.white)
                }
            }
            .frame(width: 72, height: 72).clipShape(Circle())
            .overlay(Circle().stroke(Theme.gold.opacity(0.6), lineWidth: 1))
            Text(p.name).font(Theme.display(15)).foregroundStyle(Theme.text).multilineTextAlignment(.center).lineLimit(2).padding(.top, 6)
            Text(p.role).font(.caption2).foregroundStyle(Theme.gold).lineLimit(1)
            Text(p.count == 1 ? "1 title" : "\(p.count) titles").font(.caption2).foregroundStyle(Theme.secondary).lineLimit(1)
        }
        if let id = p.tmdbId {
            NavigationLink(value: Person(id: id, name: p.name, role: p.role, photo: p.photo)) { cell }
                .buttonStyle(PressableStyle()).accessibilityLabel("Open \(p.name)")
        } else {
            cell
        }
    }

    private func momentsList(_ list: [YearMoment]) -> some View {
        VStack(alignment: .leading, spacing: 16) {
            ForEach(list) { m in
                HStack(spacing: 14) {
                    ZStack {
                        if let pic = m.picture {
                            Artwork(url: pic, fallback: m.time, maxPixels: 400)
                        } else {
                            ArtworkPlaceholder(seed: m.title)
                            Text(m.time).font(Theme.display(18)).foregroundStyle(.white)
                        }
                    }
                    .frame(width: 128, height: 72).clipped()
                    VStack(alignment: .leading, spacing: 2) {
                        if !m.words.trimmingCharacters(in: .whitespaces).isEmpty {
                            Text("\u{201C}\(m.words)\u{201D}").font(Theme.display(17)).italic().foregroundStyle(Theme.text).lineLimit(3)
                        }
                        Text("\(m.title) · \(m.time)").font(.caption).foregroundStyle(Theme.secondary)
                    }
                }
            }
        }
    }

    private func colophon(_ r: YearReview) -> some View {
        VStack(alignment: .leading, spacing: 10) {
            Divider().overlay(Theme.divider)
            ForEach(YearText.colophon(r, lookingUp: model.looking), id: \.self) { Text($0).font(.caption).foregroundStyle(Theme.secondary) }
        }
        .padding(.top, 36)
    }
}

/// Your Year in Film from Library (always offered there, all year).
struct YearEntry: View {
    var body: some View {
        HStack(spacing: 14) {
            Image(systemName: "film.stack").font(.system(size: 22)).foregroundStyle(Theme.gold)
                .frame(width: 44, height: 44).background(Theme.gold.opacity(0.14), in: Circle())
            VStack(alignment: .leading, spacing: 2) {
                Text("Your Year in Film").font(.headline).foregroundStyle(Theme.text)
                Text("What you finished, month by month, with the moments you saved").font(.caption).foregroundStyle(Theme.secondary).lineLimit(2)
            }
            Spacer(minLength: 0)
            Image(systemName: "chevron.right").font(.footnote.weight(.semibold)).foregroundStyle(Theme.secondary)
        }
        .padding(14)
        .background(Theme.surface, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
    }
}

/// The Home card for Your Year in Film: December (this year) and January (the year just ended), when that year has a
/// finished title, until "Not now" for that year (kept across restarts). A self-contained row: it decides itself
/// whether to show, so it can become a movable row of Organise Home rows.
struct YearHomeRow: View {
    @EnvironmentObject var app: AppModel
    @AppStorage("year_card_dismissed") private var dismissed = ""
    var horizontal: CGFloat = 20
    var top: CGFloat = 0
    var bottom: CGFloat = 0
    /// The Journal on an iPad's room: kept to the page's column.
    var wideColumn = false

    var body: some View {
        if let y = YearOffer.year(now: Date(), calendar: .current, finishes: app.library.finishes, dismissed: YearOffer.parse(dismissed)) {
            YearHomeCard(year: y) { dismissed = YearOffer.encode(YearOffer.parse(dismissed).union([y])) }
                .padding(.horizontal, horizontal).padding(.top, top).padding(.bottom, bottom)
                .journalColumn(wideColumn)
        }
    }
}

struct YearHomeCard: View {
    let year: Int
    let onDismiss: () -> Void

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            JournalKicker("Your Year in Film")
            Text("\(String(year)), looked back").font(Theme.display(28)).foregroundStyle(Theme.text).padding(.top, 4)
            Text("What you finished, who you kept coming back to, and the moments you saved. Made on this phone.")
                .font(.subheadline).italic().foregroundStyle(Theme.secondary).fixedSize(horizontal: false, vertical: true).padding(.top, 6)
            HStack(spacing: 10) {
                NavigationLink(value: YearLink(year: year)) {
                    Text("Open your \(String(year))".uppercased())
                        .font(Theme.ui(11, .bold, relativeTo: .caption)).tracking(1.6)
                        .foregroundStyle(Theme.onGold)
                        .padding(.horizontal, 16).padding(.vertical, 12)
                        .background(Theme.gold, in: RoundedRectangle(cornerRadius: 2))
                }
                .buttonStyle(PressableStyle())
                JournalButton(text: "Not now", filled: false, action: onDismiss)
            }
            .padding(.top, 14)
        }
        .padding(18)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(LinearGradient(colors: [Theme.gold.opacity(0.22), Theme.surface], startPoint: .topLeading, endPoint: .bottomTrailing))
        .overlay(Rectangle().stroke(Theme.divider, lineWidth: 0.5))
    }
}

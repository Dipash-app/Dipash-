import SwiftUI
import UIKit

// Memories on Apple TV, catch-up batch 4 (Android 2.13.x Memories, as on iPhone): Your Year in Film (the page, its
// Home card on both TV Homes and its Library entry), the Library's shelf-by-shelf empty states and a moment shown as
// its card. The year is worked out by the shared YearPageModel and Core YearReview, exactly as on the iPhone; only the
// screens are the TV's. Android TV: feature/memories/YearInFilm.kt (tv = true), feature/tv/TvHome.kt (YEAR row) and
// feature/tv/TvLibrary.kt.

/// "Not now" on the Year card, kept as on the iPhone ("2025,2026" in this device's settings).
let tvYearDismissedKey = "year_card_dismissed"

enum TVYearCard {
    /// The year Home offers now (December: this year; January: the year just ended), or nil.
    @MainActor static func offered(_ app: AppModel, dismissed: String) -> Int? {
        YearOffer.year(now: Date(), calendar: .current, finishes: app.library.finishes, dismissed: YearOffer.parse(dismissed))
    }

    static func dismiss(_ year: Int, from stored: String) -> String { YearOffer.encode(YearOffer.parse(stored).union([year])) }

    static let line = "What you finished, who you kept coming back to, and the moments you saved. Made on this TV."
}

// ---------- Home ----------

/// The Year card on the classic TV Home (Android TV's YEAR row): "Open your 2026" and "Not now", where the row stands.
struct TVYearRow: View {
    @EnvironmentObject var app: AppModel
    @AppStorage(tvYearDismissedKey) private var dismissed = ""
    let heading: String

    var body: some View {
        if let y = TVYearCard.offered(app, dismissed: dismissed) {
            TVRow(heading: heading) {
                NavigationLink(value: YearLink(year: y)) {
                    TVNoteFace(title: "Open your \(String(y))", line: TVYearCard.line)
                }
                .buttonStyle(.card)
                Button { dismissed = TVYearCard.dismiss(y, from: dismissed) } label: {
                    TVNoteFace(title: "Not now", line: "Hide this card for \(String(y)). It's always in Library.")
                }
                .buttonStyle(.card)
            }
        }
    }
}

/// The Year card in the TV Journal, where its row stands: the iPhone card's words, OPEN YOUR 2026 and NOT NOW.
struct TVJYear: View {
    @EnvironmentObject var app: AppModel
    @AppStorage(tvYearDismissedKey) private var dismissed = ""
    let heading: String
    var focus: FocusState<String?>.Binding

    var body: some View {
        if let y = TVYearCard.offered(app, dismissed: dismissed) {
            VStack(alignment: .leading, spacing: 6) {
                TVJHeading(kicker: heading, title: "\(String(y)), looked back", sub: TVYearCard.line)
                HStack(spacing: 22) {
                    NavigationLink(value: YearLink(year: y)) { Text("OPEN YOUR \(String(y))") }
                        .buttonStyle(TVJButtonStyle(kind: .filled))
                        .focused(focus, equals: "year|open")
                    Button { dismissed = TVYearCard.dismiss(y, from: dismissed) } label: { Text("NOT NOW") }
                        .buttonStyle(TVJButtonStyle(kind: .plain))
                        .focused(focus, equals: "year|dismiss")
                        .accessibilityHint("Hides this card for \(String(y)). It's always in Library.")
                }
                .padding(.horizontal, TVJ.edge)
                .padding(.top, 14)
            }
            .focusSection()
        }
    }
}

// ---------- Library ----------

/// Your Year in Film from Library, all year: in January the year just ended, otherwise this one (the page lists the others).
struct TVYearEntry: View {
    var body: some View {
        let link = NavigationLink(value: YearLink(year: YearOffer.latest(Date(), .current))) {
            HStack(spacing: 24) {
                Image(systemName: "film.stack").font(.system(size: 44)).foregroundStyle(Theme.gold)
                VStack(alignment: .leading, spacing: 4) {
                    Text("Your Year in Film").font(Theme.journal ? Theme.display(36) : Theme.ui(32, .semibold)).foregroundStyle(Theme.text)
                    Text("What you finished, month by month, with the moments you saved").font(Theme.ui(20)).foregroundStyle(Theme.secondary)
                }
                Spacer(minLength: 0)
                Text("→").font(Theme.ui(30)).foregroundStyle(Theme.gold)
            }
            .padding(.horizontal, 22).padding(.vertical, 18)
            .frame(width: 900, alignment: .leading)
        }
        Group {
            if Theme.journal {
                link.buttonStyle(TVJBlockStyle()).padding(.horizontal, TVJ.edge - 22)
            } else {
                link.buttonStyle(.card).padding(.horizontal, TVJ.edge)
            }
        }
        .focusSection()
    }
}

/// Switches the TV's tab (the Library's "Find something" opens Discover).
struct TVOpenTabKey: EnvironmentKey {
    static let defaultValue: (Int) -> Void = { _ in }
}

extension EnvironmentValues {
    var tvOpenTab: (Int) -> Void {
        get { self[TVOpenTabKey.self] }
        set { self[TVOpenTabKey.self] = newValue }
    }
}

/// An empty shelf in Library: its heading, what it's for and how to fill it (Android TV's TvEmpty); "Find something"
/// opens Discover where adding is possible on this TV.
struct TVShelfEmpty: View {
    @Environment(\.tvOpenTab) private var openTab
    let heading: String
    let title: String
    let line: String
    var discover = false

    var body: some View {
        VStack(alignment: .leading, spacing: 18) {
            TVSectionHeading(text: heading)
            VStack(alignment: .leading, spacing: 10) {
                Text(title).font(Theme.journal ? Theme.display(36) : .title3.bold()).foregroundStyle(Theme.text)
                Text(line).font(.callout).foregroundStyle(Theme.secondary).frame(maxWidth: 1100, alignment: .leading)
                if discover {
                    if Theme.journal {
                        Button { openTab(1) } label: { Text("FIND SOMETHING") }.buttonStyle(TVJButtonStyle(kind: .plain)).padding(.top, 12)
                    } else {
                        Button("Find something") { openTab(1) }.padding(.top, 12)
                    }
                }
            }
            .padding(.horizontal, TVJ.edge)
        }
        .focusSection()
    }
}

// ---------- Your Year in Film ----------

enum TVYearFocus: Hashable { case top, stop(String), year(Int) }

/// Your Year in Film on the TV (Android's YearInFilmPage with tv = true): the cover with the type on the left and the
/// picture clear on the right, then the chapters, wider than on the phone. Every chapter the remote can't press still
/// takes focus (a brass line at its left), so the page reads to its end by moving down. Nothing moves while open.
struct TVYearInFilmPage: View {
    @EnvironmentObject var app: AppModel
    @StateObject private var model = YearPageModel()
    @State private var year: Int
    @FocusState private var focus: TVYearFocus?

    init(year: Int) { _year = State(initialValue: year) }

    private let edge = TVJ.edge
    /// The page's width inside its margins (an Apple TV screen is 1920 points wide).
    private let width: CGFloat = 1920 - TVJ.edge * 2
    private let gap: CGFloat = 30

    var body: some View {
        ScrollViewReader { proxy in
            ScrollView(.vertical) {
                VStack(alignment: .leading, spacing: 0) {
                    if let r = model.review {
                        cover(r).id("top")
                        VStack(alignment: .leading, spacing: 0) { content(r, proxy: proxy) }
                            .padding(.horizontal, edge)
                    } else {
                        ProgressView().frame(maxWidth: .infinity).padding(.top, 300).id("top")
                    }
                }
                .padding(.bottom, 100)
            }
            .scrollClipDisabled()
            .ignoresSafeArea(edges: .top)
        }
        .background(Theme.background.ignoresSafeArea())
        .defaultFocus($focus, .top)
        .task(id: year) { model.show(year, app: app) }
    }

    @ViewBuilder private func content(_ r: YearReview, proxy: ScrollViewProxy) -> some View {
        numbers(r)
        if r.empty {
            chapter("Still to come", "Nothing finished on this device in \(String(r.year)) yet") {
                Text("When you watch a film or an episode to the end, it starts here. Your year is kept on this device.")
                    .font(Theme.ui(28)).foregroundStyle(Theme.secondary).frame(maxWidth: 1200, alignment: .leading)
                    .modifier(TVYearStop(focus: $focus, id: .top))
            }
        }
        if r.small && !r.all.isEmpty {
            chapter("The short list", r.titles == 1 ? "The one you watched" : "Every one of them") { shortList(r.all) }
        }
        if r.showBookends, let f = r.first, let l = r.last {
            let w = (width - gap * 3) / 4
            chapter("Bookends", "How the year opened and closed") {
                HStack(alignment: .top, spacing: gap) {
                    tile(f, "First", width: w)
                    tile(l, "Last", width: w)
                }
            }
        }
        if let b = r.busiest {
            chapter("The calendar", "\(YearText.months[b]) was your busiest month") {
                monthStrip(r.months, busiest: b).modifier(TVYearStop(focus: $focus, id: .stop("calendar")))
            }
        }
        if r.showGenres {
            chapter("What you reached for", YearText.genreLine(r)) {
                genres(Array(r.genres.prefix(5))).modifier(TVYearStop(focus: $focus, id: .stop("genres")))
            }
        }
        if r.showPeople {
            chapter("Familiar faces", "The people you kept coming back to") { people(Array(r.people.filter { $0.count >= 2 }.prefix(6))) }
        }
        if r.showLongHaul, let lh = r.longest {
            chapter("The long haul", "The longest sitting of your year") { wide(lh, YearText.hm(lh.minutes ?? 0), width: width * 0.6) }
        }
        if r.showFavourites {
            chapter("Kept close", "Favourited this year") { shelf(Array(r.favourites.prefix(6))) }
        }
        if !r.moments.isEmpty {
            chapter("Moments", YearText.momentsTitle(r.moments.count)) { momentsList(Array(r.moments.prefix(3))) }
        }
        let others = model.years.filter { $0 != r.year }
        if !others.isEmpty {
            chapter("Earlier years", "Your history goes back further") {
                ScrollView(.horizontal) {
                    HStack(spacing: 22) {
                        ForEach(others, id: \.self) { y in
                            Button {
                                year = y
                                focus = .top
                                proxy.scrollTo("top", anchor: .top)
                            } label: { Text(String(y)) }
                                .buttonStyle(TVJButtonStyle(kind: .plain))
                                .focused($focus, equals: .year(y))
                        }
                    }
                    .padding(.vertical, 20)
                }
                .scrollClipDisabled()
            }
        }
        colophon(r)
    }

    // ---------- Cover and numbers ----------

    /// A picture from the year, clear on the right; behind the type on the left the page's colour (Android's strong
    /// scrim: its lighter one for dark pictures needs the picture's brightness, not read here), then a soft edge into
    /// the page.
    private func cover(_ r: YearReview) -> some View {
        ZStack(alignment: .bottomLeading) {
            if let c = r.cover {
                Artwork(url: c, fallback: "", requestWidth: 1920, maxPixels: 1920)
            } else {
                Theme.surface
            }
            LinearGradient(stops: [.init(color: Theme.background.opacity(0.92), location: 0), .init(color: Theme.background.opacity(0.92), location: 0.42),
                                   .init(color: .clear, location: 0.7)], startPoint: .leading, endPoint: .trailing)
            LinearGradient(stops: [.init(color: .clear, location: 0.72), .init(color: Theme.background, location: 1)], startPoint: .top, endPoint: .bottom)
            VStack(alignment: .leading, spacing: 6) {
                TVJKicker("Your Year in Film")
                Text(String(r.year)).font(Theme.display(170)).foregroundStyle(Theme.text).lineLimit(1).minimumScaleFactor(0.5)
                Text(YearText.headline(r)).font(Theme.display(48)).italic().foregroundStyle(Theme.text).fixedSize(horizontal: false, vertical: true)
            }
            .frame(width: 1920 * 0.46 - edge, alignment: .leading)
            .padding(.leading, edge).padding(.bottom, 40)
        }
        .frame(maxWidth: .infinity)
        .frame(height: 720)
        .clipped()
        .accessibilityElement(children: .combine)
    }

    @ViewBuilder private func numbers(_ r: YearReview) -> some View {
        let cells = YearText.numbers(r)
        if !cells.isEmpty {
            VStack(spacing: 0) {
                Rectangle().fill(Theme.divider).frame(height: 1)
                HStack(alignment: .top, spacing: 24) {
                    ForEach(Array(cells.enumerated()), id: \.offset) { i, c in
                        if i > 0 { Rectangle().fill(Theme.divider).frame(width: 1) }
                        VStack(alignment: .leading, spacing: 4) {
                            Text(c.0).font(Theme.display(80)).foregroundStyle(Theme.text)
                            Text(c.1).font(Theme.ui(24)).foregroundStyle(Theme.secondary).lineLimit(2)
                        }
                        .frame(maxWidth: .infinity, alignment: .leading)
                    }
                }
                .fixedSize(horizontal: false, vertical: true)
                .padding(.vertical, 26)
                Rectangle().fill(Theme.divider).frame(height: 1)
            }
            .modifier(TVYearStop(focus: $focus, id: .top))
            .accessibilityElement(children: .combine)
        }
    }

    private func chapter<C: View>(_ kicker: String, _ title: String, @ViewBuilder _ content: () -> C) -> some View {
        VStack(alignment: .leading, spacing: 0) {
            TVJKicker(kicker)
            Text(title).font(Theme.display(46)).foregroundStyle(Theme.text).fixedSize(horizontal: false, vertical: true)
                .padding(.top, 8).padding(.bottom, 24)
            content()
        }
        .padding(.top, 64)
        .focusSection()
    }

    // ---------- Posters ----------

    /// A poster at an exact 2:3 with its name under it; select opens the title page.
    private func poster(_ t: YearTitle, width: CGFloat) -> some View {
        VStack(alignment: .leading, spacing: 12) {
            NavigationLink(value: t.asTitle) {
                Artwork(url: t.poster, fallback: t.name, requestWidth: ImageUrls.poster, maxPixels: 700)
                    .frame(width: width, height: width * 1.5)
            }
            .buttonStyle(.card)
            .accessibilityLabel("Open \(t.name)")
            Text(t.name).font(Theme.ui(22, .semibold)).foregroundStyle(Theme.text).lineLimit(1)
        }
        .frame(width: width, alignment: .leading)
    }

    /// A short year on the TV: wide pictures across the page (at least three columns), so they aren't lost in a corner.
    private func shortList(_ items: [YearTitle]) -> some View {
        let cols = CGFloat(max(3, items.count))
        let w = (width - gap * (cols - 1)) / cols
        return HStack(alignment: .top, spacing: gap) {
            ForEach(items) { wide($0, $0.year ?? "", width: w) }
        }
    }

    private func shelf(_ items: [YearTitle]) -> some View {
        let w = (width - gap * 5) / 6
        return LazyVGrid(columns: Array(repeating: GridItem(.fixed(w), spacing: gap, alignment: .top), count: 6), alignment: .leading, spacing: 40) {
            ForEach(items) { poster($0, width: w) }
        }
    }

    private func tile(_ t: YearTitle, _ label: String, width: CGFloat) -> some View {
        VStack(alignment: .leading, spacing: 10) {
            TVJKicker(label, color: Theme.secondary)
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
                VStack(alignment: .leading, spacing: 4) {
                    if !label.isEmpty { TVJKicker(label, size: 18) }
                    Text(t.name).font(Theme.display(34)).foregroundStyle(.white).lineLimit(2)
                }
                .padding(22)
            }
            .frame(width: width, height: width * 9 / 16)
            .clipped()
        }
        .buttonStyle(.card)
        .accessibilityLabel("Open \(t.name)")
    }

    // ---------- Chapters ----------

    /// Twelve quiet columns on one baseline, the busiest in the accent with its count above.
    private func monthStrip(_ months: [Int], busiest: Int) -> some View {
        let top = max(1, months.max() ?? 1)
        return HStack(alignment: .bottom, spacing: 14) {
            ForEach(0..<12, id: \.self) { i in
                VStack(spacing: 8) {
                    if i == busiest { Text("\(months[i])").font(Theme.ui(22, .semibold)).foregroundStyle(Theme.gold) }
                    Rectangle().fill(i == busiest ? Theme.gold : Theme.text.opacity(0.18))
                        .frame(height: max(3, 120 * CGFloat(months[i]) / CGFloat(top)))
                    Text(String(YearText.months[i].prefix(1))).font(Theme.ui(20)).foregroundStyle(i == busiest ? Theme.gold : Theme.secondary)
                }
                .frame(maxWidth: .infinity)
            }
        }
        .frame(maxWidth: 1300)
        .frame(height: 190, alignment: .bottom)
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(months.enumerated().map { "\(YearText.months[$0.offset]) \($0.element)" }.joined(separator: ", "))
    }

    private func genres(_ list: [(String, Int)]) -> some View {
        VStack(spacing: 0) {
            ForEach(Array(list.enumerated()), id: \.offset) { i, g in
                HStack(alignment: .lastTextBaseline) {
                    Text("\(i + 1)").font(Theme.ui(22, .semibold)).foregroundStyle(Theme.gold).frame(width: 44, alignment: .leading)
                    Text(g.0).font(Theme.display(i == 0 ? 52 : 36)).foregroundStyle(Theme.text)
                    Spacer()
                    Text(YearText.count(g.1, "title")).font(Theme.ui(22)).foregroundStyle(Theme.secondary)
                }
                .padding(.vertical, 10)
                if i < list.count - 1 { Rectangle().fill(Theme.divider.opacity(0.5)).frame(height: 1) }
            }
        }
        .frame(maxWidth: 1200)
    }

    private func people(_ list: [YearPerson]) -> some View {
        HStack(alignment: .top, spacing: gap) {
            ForEach(list) { p in personCell(p) }
        }
    }

    @ViewBuilder private func personCell(_ p: YearPerson) -> some View {
        let w = (width - gap * 5) / 6
        let cell = VStack(spacing: 4) {
            ZStack {
                if let ph = p.photo {
                    Artwork(url: ph, fallback: "", requestWidth: 342, maxPixels: 360)
                } else {
                    ArtworkPlaceholder(seed: p.name)
                    Text(p.name.split(separator: " ").compactMap(\.first).prefix(2).map(String.init).joined())
                        .font(Theme.display(48)).foregroundStyle(.white)
                }
            }
            .frame(width: 170, height: 170).clipShape(Circle())
            .overlay(Circle().stroke(Theme.gold.opacity(0.6), lineWidth: 2))
            Text(p.name).font(Theme.display(28)).foregroundStyle(Theme.text).multilineTextAlignment(.center).lineLimit(2).padding(.top, 12)
            Text(p.role).font(Theme.ui(20)).foregroundStyle(Theme.gold).lineLimit(1)
            Text(p.count == 1 ? "1 title" : "\(p.count) titles").font(Theme.ui(20)).foregroundStyle(Theme.secondary).lineLimit(1)
        }
        .padding(16)
        .frame(width: w)
        if let id = p.tmdbId {
            NavigationLink(value: Person(id: id, name: p.name, role: p.role, photo: p.photo)) { cell }
                .buttonStyle(TVJBlockStyle(corner: 12))
                .accessibilityLabel("Open \(p.name)")
        } else {
            cell.modifier(TVYearStop(focus: $focus, id: .stop("person-" + p.name)))
        }
    }

    private func momentsList(_ list: [YearMoment]) -> some View {
        VStack(alignment: .leading, spacing: 26) {
            ForEach(list) { m in
                HStack(spacing: 28) {
                    ZStack {
                        if let pic = m.picture {
                            Artwork(url: pic, fallback: m.time, maxPixels: 700)
                        } else {
                            ArtworkPlaceholder(seed: m.title)
                            Text(m.time).font(Theme.display(34)).foregroundStyle(.white)
                        }
                    }
                    .frame(width: 360, height: 202).clipped()
                    VStack(alignment: .leading, spacing: 6) {
                        if !m.words.trimmingCharacters(in: .whitespaces).isEmpty {
                            Text("\u{201C}\(m.words)\u{201D}").font(Theme.display(32)).italic().foregroundStyle(Theme.text).lineLimit(3)
                        }
                        Text("\(m.title) · \(m.time)").font(Theme.ui(22)).foregroundStyle(Theme.secondary)
                    }
                    .frame(maxWidth: 1100, alignment: .leading)
                }
                .modifier(TVYearStop(focus: $focus, id: .stop("moment-" + m.id)))
            }
        }
    }

    private func colophon(_ r: YearReview) -> some View {
        VStack(alignment: .leading, spacing: 14) {
            Rectangle().fill(Theme.divider).frame(height: 1)
            ForEach(YearText.colophon(r, lookingUp: model.looking), id: \.self) {
                Text($0).font(Theme.ui(22)).foregroundStyle(Theme.secondary).frame(maxWidth: 1400, alignment: .leading)
            }
        }
        .modifier(TVYearStop(focus: $focus, id: .stop("colophon")))
        .padding(.top, 70)
    }
}

/// A part of the year page the remote stops on while reading (tvOS scrolls only by moving focus): a brass line at
/// its left when focused, no action.
private struct TVYearStop: ViewModifier {
    var focus: FocusState<TVYearFocus?>.Binding
    let id: TVYearFocus

    func body(content: Content) -> some View {
        content
            .padding(.leading, 22)
            .overlay(alignment: .leading) {
                Rectangle().fill(focus.wrappedValue == id ? Theme.gold : Color.clear).frame(width: 3)
            }
            .focusable()
            .focused(focus, equals: id)
    }
}

// ---------- A moment as its card ----------

/// A saved moment drawn as its card (the iPhone's moment card, same design), large on the screen: Tall or Square,
/// and the line and note on or off. tvOS has no share sheet, so nothing is made or sent: the card is only shown here.
struct TVMomentCardScreen: View {
    @EnvironmentObject var app: AppModel
    @Environment(\.dismiss) private var dismiss
    let moment: Moment
    @State private var shape: MomentCards.Shape = .tall
    @State private var words = true
    @State private var picture: UIImage?
    @State private var loaded = false

    private var safeStory: Bool { app.settings.safeStory }
    private var hasWords: Bool { !moment.line.trimmingCharacters(in: .whitespaces).isEmpty || !moment.note.trimmingCharacters(in: .whitespaces).isEmpty }

    /// The title's year when this TV already knows it (library or history), never a new lookup.
    private var knownYear: String? {
        guard let id = moment.imdbId else { return nil }
        let t = (app.library.watchlist + app.library.favourites).first { $0.id == id } ?? app.library.progress.values.first { $0.title.id == id }?.title
        return t?.year.map { String($0.prefix(4)) }
    }

    var body: some View {
        let data = MomentCards.data(moment, safeStory: safeStory, withWords: words, knownYear: knownYear)
        let scale: CGFloat = shape == .tall ? 1.45 : 2.2
        HStack(alignment: .center, spacing: 90) {
            ZStack {
                if loaded {
                    MomentCardView(data: data, shape: shape, picture: picture)
                        .scaleEffect(scale)
                        .frame(width: CGFloat(shape.width) * scale, height: CGFloat(shape.height) * scale)
                        .clipShape(RoundedRectangle(cornerRadius: 6))
                        .shadow(color: .black.opacity(0.35), radius: 24, y: 10)
                } else {
                    ProgressView()
                }
            }
            .frame(width: 800, height: 940)
            VStack(alignment: .leading, spacing: 28) {
                TVJKicker("A moment card")
                Text(moment.displayName).font(Theme.display(52)).foregroundStyle(Theme.text).lineLimit(2)
                Text("Shown on this screen only: Apple TV can't share pictures. To share it, open the moment in Library on your iPhone or iPad.")
                    .font(.callout).foregroundStyle(Theme.secondary).fixedSize(horizontal: false, vertical: true)
                HStack(spacing: 24) {
                    ForEach(MomentCards.Shape.allCases) { s in
                        Button { shape = s } label: { Label(s.rawValue, systemImage: shape == s ? "checkmark" : (s == .tall ? "rectangle.portrait" : "square")) }
                    }
                }
                if hasWords {
                    Button { words.toggle() } label: {
                        Label(words ? "The line and your note: shown" : "The line and your note: left out", systemImage: words ? "text.quote" : "text.badge.xmark")
                    }
                    if safeStory && moment.episode != nil {
                        Text("Safe Story Mode is on: off to start, and the episode's name is left out.").font(.caption).foregroundStyle(Theme.secondary)
                    }
                }
                Button("Done") { dismiss() }
            }
            .frame(maxWidth: 760, alignment: .leading)
            .focusSection()
        }
        .padding(60)
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .background(Theme.background.ignoresSafeArea())
        .onAppear { words = MomentCards.wordsByDefault(moment, safeStory: safeStory) }
        .task(id: moment.id) { await loadPicture() }
    }

    /// The saved frame, else the poster (one try, no retries); nil when neither loads, and the time stands in.
    @MainActor private func loadPicture() async {
        let frame = app.moments.picture(moment.id)
        if FileManager.default.fileExists(atPath: frame.path), case .image(let img) = await ImageLoader.fetch(frame.absoluteString, maxPixels: 1600) {
            picture = img
        } else if let id = moment.imdbId, let url = ImageUrls.sized("https://images.metahub.space/poster/medium/\(id)/img", 780),
                  case .image(let img) = await ImageLoader.fetch(url, maxPixels: 1600) {
            picture = img
        }
        loaded = true
    }
}

import SwiftUI

// Home on Apple TV, catch-up batch 2 (Android 2.13.14 Organise Home rows and 2.13.16 Discovery, as on iPhone):
// Organise Home rows for the remote, One film tonight, ready-made rows and their notes, and the "Your Home" card at
// the end of both TV Homes. The logic (order, tonight, ready rows) is shared: Core HomeLayout, ReadyRows, Tonight,
// TVJournalPlan and HomeModel. Android TV: feature/tv/TvHome.kt (tvRows) and feature/home/OrganiseRows.kt.

/// Opens Organise Home rows (from the end of Home and Settings → Appearance).
struct TVOrganiseLink: Hashable {}
/// Opens the TMDB key screen (a ready-made row's "Needs a TMDB key" card).
struct TVTmdbLink: Hashable {}

/// Organise Home rows on the TV: every row this Home can show, in order, each with Move up, Move down, Rename and
/// Hide or Show; the ready-made rows to add (with the country for "Popular films from …"); Reset to default. Buttons
/// only, so the remote does everything. Hidden rows aren't fetched at all.
struct TVOrganiseRowsView: View {
    @EnvironmentObject var app: AppModel
    @State private var renaming: ArrangedRow?
    @State private var newName = ""

    var body: some View {
        let layout = app.homeLayout
        let available = HomeModel.availableTV(app)
        let rows = layout.arrange(available)
        let over = layout.addonsOverLimit(available)
        ScrollView(.vertical) {
            VStack(alignment: .leading, spacing: 18) {
                if Theme.journal {
                    TVJPaneHeading(kicker: "Your Home", title: "Organise Home rows")
                } else {
                    Text("Organise Home rows").font(Theme.display(56)).foregroundStyle(Theme.text)
                }
                Text("Choose the order of Home's rows, rename them, or hide the ones you don't use. Hidden rows aren't loaded, so Home opens faster and uses less data.")
                    .font(.callout).foregroundStyle(Theme.secondary).frame(maxWidth: 1300, alignment: .leading)
                if over > 0 {
                    Text("Home loads the first \(HomeLayout.maxAddonRows) add-on rows you show; \(over) lower down won't load until you hide some above them.")
                        .font(.callout).foregroundStyle(.red)
                }
                ForEach(Array(rows.enumerated()), id: \.element.id) { i, r in
                    rowLine(r, index: i, last: rows.count - 1, layout: layout, available: available)
                }
                TVReadyRowsSection(layout: layout, available: available)
                    .padding(.top, 40)
                VStack(alignment: .leading, spacing: 12) {
                    Button("Reset to default") { app.setHomeLayout(HomeLayout()) }
                        .disabled(layout.isDefault)
                    Text("Rows from add-ons you install later appear at the end. This order is kept on this Apple TV, in backups, and in Send my setup.")
                        .font(.caption).foregroundStyle(Theme.secondary)
                }
                .padding(.top, 40)
            }
            .padding(.horizontal, 80)
            .padding(.vertical, 60)
        }
        .alert("Rename row", isPresented: Binding(get: { renaming != nil }, set: { if !$0 { renaming = nil } })) {
            TextField("Name", text: $newName)
            Button("Save") {
                if let r = renaming { app.setHomeLayout(app.homeLayout.rename(HomeModel.availableTV(app), r.id, newName)) }
                renaming = nil
            }
            Button("Cancel", role: .cancel) { renaming = nil }
        } message: {
            Text(renaming.map { "Leave it empty for “\($0.info.defaultName)”. \(HomeLayout.maxName) characters at most." } ?? "")
        }
    }

    private func rowLine(_ r: ArrangedRow, index i: Int, last: Int, layout: HomeLayout, available: [RowInfo]) -> some View {
        HStack(spacing: 24) {
            VStack(alignment: .leading, spacing: 4) {
                Text(r.title).font(.headline).foregroundStyle(r.hidden ? Theme.secondary.opacity(0.6) : Theme.text).lineLimit(1)
                let line = [r.info.from.map { "From \($0)" }, r.name != nil ? "Was “\(r.info.defaultName)”" : nil, r.hidden ? "Hidden · not loaded" : nil]
                    .compactMap { $0 }.joined(separator: " · ")
                if !line.isEmpty { Text(line).font(.caption).foregroundStyle(Theme.secondary).lineLimit(1) }
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            Button { app.setHomeLayout(layout.move(available, r.id, by: -1)) } label: { Image(systemName: "chevron.up") }
                .disabled(i == 0)
                .accessibilityLabel("Move \(r.title) up")
            Button { app.setHomeLayout(layout.move(available, r.id, by: 1)) } label: { Image(systemName: "chevron.down") }
                .disabled(i == last)
                .accessibilityLabel("Move \(r.title) down")
            // "Because you watched" rows are named after each film; only the group can be moved or hidden.
            Button { newName = r.title; renaming = r } label: { Image(systemName: "pencil") }
                .disabled(r.id == HomeLayout.because)
                .accessibilityLabel("Rename \(r.title)")
            Button(r.hidden ? "Show" : "Hide") { app.setHomeLayout(layout.hide(available, r.id, !r.hidden)) }
                .frame(width: 200)
        }
        .padding(.vertical, 4)
        .focusSection()
    }
}

/// The ready-made rows, each with its line and where it comes from, to add or remove; the country row's country.
private struct TVReadyRowsSection: View {
    @EnvironmentObject var app: AppModel
    let layout: HomeLayout
    let available: [RowInfo]

    var body: some View {
        let added = Set(layout.readyAdded)
        let country = ReadyRows.countryOf(layout)
        let fromTV = ReadyRows.validCountry(layout.argOf(ReadyRows.region)) == nil
        VStack(alignment: .leading, spacing: 18) {
            if Theme.journal { TVJKicker("Ready-made rows", size: 22) } else { Text("Ready-made rows").font(Theme.ui(34, .semibold)).foregroundStyle(Theme.text) }
            Text("Add a row to Home. Each one loads only once it's there.").font(.callout).foregroundStyle(Theme.secondary)
            ForEach(ReadyRows.all.map { $0.id == ReadyRows.region ? ReadyRows.regionRow(country) : $0 }) { r in
                let on = added.contains(r.id)
                let keyless = r.source.needsKey && !app.tmdbConnected
                HStack(alignment: .center, spacing: 24) {
                    VStack(alignment: .leading, spacing: 4) {
                        Text(r.name).font(.headline).foregroundStyle(Theme.text)
                        Text(r.line).font(.caption).foregroundStyle(Theme.secondary)
                        Text(keyless ? "From \(r.source.label) · needs your TMDB key" : "From \(r.source.label)")
                            .font(.caption2).foregroundStyle(keyless ? Theme.gold : Theme.secondary.opacity(0.8))
                        if r.id == ReadyRows.region {
                            Text("TMDB popularity is worldwide interest in a film, not what people in \(ReadyRows.countryName(country)) are watching.")
                                .font(.caption2).foregroundStyle(Theme.secondary.opacity(0.8))
                            if on {
                                Text("Country: \(ReadyRows.countryName(country))" + TVReadyText.note(country, fromTV: fromTV))
                                    .font(.caption.weight(.medium)).foregroundStyle(Theme.text).padding(.top, 4)
                            }
                        }
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                    if r.id == ReadyRows.region && on {
                        NavigationLink { TVCountryPicker() } label: { Text("Change") }
                    }
                    // Adding a row that can't load yet is the user's clear choice: the button says so.
                    Button(on ? "Remove" : (keyless ? "Add, needs key" : "Add")) {
                        app.setHomeLayout(on ? layout.removeReady(r.id) : layout.addReady(available, r.id))
                    }
                    .frame(minWidth: 260)
                }
                .padding(.vertical, 4)
                .focusSection()
            }
        }
    }
}

enum TVReadyText {
    /// "(this TV's region)" where the phone says "(this phone's region)" (Android 2.13.16 says the same on TV).
    static func note(_ country: String, fromTV: Bool) -> String {
        ReadyRows.regionNote(country, fromDevice: fromTV).replacingOccurrences(of: "phone", with: "TV")
    }
}

/// The country for "Popular films from …": this Apple TV's region first, then every country by name. The remote
/// opens it on the country in use; select picks. Nothing reads the location: it's a choice from a list.
struct TVCountryPicker: View {
    @EnvironmentObject var app: AppModel
    @Environment(\.dismiss) private var dismiss
    @FocusState private var focused: String?
    private let all = ReadyRows.countryList()
    private static let device = "device"

    var body: some View {
        let layout = app.homeLayout
        let current = ReadyRows.countryOf(layout)
        let fromTV = ReadyRows.validCountry(layout.argOf(ReadyRows.region)) == nil
        let tv = ReadyRows.validCountry(ReadyRows.deviceCountry())
        ScrollViewReader { proxy in
            List {
                line(tv.map { "This TV's region (\(ReadyRows.countryName($0)))" } ?? "This TV's region (none set: United States)", on: fromTV, id: Self.device) { pick(nil) }
                ForEach(all) { c in
                    line(c.name, on: !fromTV && c.code == current, id: c.code) { pick(c.code) }
                }
            }
            .onAppear {
                let target = fromTV ? Self.device : current
                proxy.scrollTo(target, anchor: .center)
                DispatchQueue.main.async { focused = target }
            }
        }
        .navigationTitle("Country for this row")
    }

    private func line(_ text: String, on: Bool, id: String, _ action: @escaping () -> Void) -> some View {
        Button(action: action) {
            HStack {
                Text(text).foregroundStyle(on ? Theme.gold : Theme.text)
                Spacer()
                if on { Image(systemName: "checkmark").foregroundStyle(Theme.gold) }
            }
        }
        .focused($focused, equals: id)
        .id(id)
    }

    private func pick(_ code: String?) {
        app.setHomeLayout(app.homeLayout.withArg(ReadyRows.region, code))
        dismiss()
    }
}

// ---------- Classic TV Home ----------

/// One film tonight on the classic TV Home: the film (select opens its page), the true reason it was chosen, Play
/// (only when selected, through the usual one-tap Play) and Another while any are left. When the last Another goes,
/// the remote moves to Play. No plot is shown; nothing moves on its own.
struct TVTonightRow: View {
    @EnvironmentObject var app: AppModel
    @EnvironmentObject var play: PlayCoordinator
    let film: TonightFilm
    let heading: String
    let onAnother: () -> Void
    @FocusState private var focus: TVTonightFocus?

    var body: some View {
        let t = film.title
        VStack(alignment: .leading, spacing: 18) {
            TVSectionHeading(text: heading)
            HStack(alignment: .center, spacing: 50) {
                NavigationLink(value: t) {
                    Artwork(url: t.background ?? t.poster, fallback: t.name, requestWidth: 780, maxPixels: 1000)
                        .frame(width: 640, height: 360)
                        .overlay(LinearGradient(stops: [.init(color: .clear, location: 0.5), .init(color: .black.opacity(0.75), location: 1)], startPoint: .top, endPoint: .bottom))
                        .overlay(alignment: .bottomLeading) {
                            VStack(alignment: .leading, spacing: 4) {
                                Text(t.name).font(.title3.weight(.semibold)).foregroundStyle(.white).lineLimit(2)
                                if let y = t.year { Text(y).font(.caption).foregroundStyle(.white.opacity(0.85)) }
                            }
                            .padding(20)
                        }
                }
                .buttonStyle(.card)
                .focused($focus, equals: .film)
                .accessibilityLabel("\(t.name), details")
                VStack(alignment: .leading, spacing: 26) {
                    Text(film.reason).font(.callout).foregroundStyle(Theme.text).frame(maxWidth: 700, alignment: .leading)
                    HStack(spacing: 24) {
                        TVTonightPlay(film: film, focus: $focus)
                        if film.anotherLeft > 0 {
                            Button { onAnother() } label: { Label("Another (\(film.anotherLeft) left)", systemImage: "shuffle") }
                                .focused($focus, equals: .another)
                                .accessibilityHint(film.anotherLine)
                        }
                    }
                }
                Spacer(minLength: 0)
            }
            .padding(.horizontal, 80)
            .padding(.vertical, 24)
        }
        .focusSection()
        .onChange(of: film.anotherLeft) { _, left in if left == 0 && focus == .another { focus = .play } }
    }
}

enum TVTonightFocus: Hashable { case film, play, another }

/// Play for tonight's film: starts it only when selected (Starting… cancels). A film only TMDB knows opens its page.
private struct TVTonightPlay: View {
    @EnvironmentObject var app: AppModel
    @EnvironmentObject var play: PlayCoordinator
    let film: TonightFilm
    var focus: FocusState<TVTonightFocus?>.Binding

    var body: some View {
        let t = film.title
        if t.tmdbRef != nil {
            NavigationLink(value: t) { Label("Details", systemImage: "info.circle") }
                .focused(focus, equals: .play)
        } else {
            let starting = play.finding?.title.id == t.id && play.finding?.episode == nil
            Button {
                if starting { play.cancel() } else { play.play(PlayTarget(title: t, episode: nil), app: app) }
            } label: {
                Label(starting ? "Starting…" : (app.resumeMs(t.id) > 0 ? "Resume" : "Play"), systemImage: "play.fill")
            }
            .focused(focus, equals: .play)
        }
    }
}

/// A ready-made row's place on the classic TV Home: asks for its titles once it comes near the screen (the Home is
/// lazy), shows its posters, or a card for the other states: Loading… (not focusable), needs a TMDB key (select
/// opens the key screen), couldn't load (select tries again). A row whose titles are all on Home already draws nothing.
struct TVReadyRowPlace: View {
    @EnvironmentObject var app: AppModel
    @ObservedObject var model: HomeModel
    let id: String
    let title: String
    let titles: [Title]?

    var body: some View {
        let spec = app.homeLayout.readyRow(id)
        Group {
            switch model.ready[id] {
            case nil, .loading?:
                TVRow(heading: title) {
                    TVNoteCard(title: "Loading…", line: spec?.line ?? "", action: nil)
                }
            case .needsKey?:
                TVRow(heading: title) {
                    NavigationLink(value: TVTmdbLink()) {
                        TVNoteFace(title: "Needs a TMDB key", line: "This row comes from TMDB and needs your own TMDB key. Select to add one.")
                    }
                    .buttonStyle(.card)
                }
            case .unavailable?:
                TVRow(heading: title) {
                    TVNoteCard(title: "Couldn't load this row", line: "It will try again when you're back online. Select to try now.") {
                        model.retryReady()
                    }
                }
            case .loaded?:
                if let t = titles {
                    TVRow(heading: title, sub: spec.map { $0.id == ReadyRows.region ? $0.line : "\($0.line) From \($0.source.label)." }) {
                        ForEach(model.filled(t)) { TVPosterLink(title: $0) }
                    }
                }
            }
        }
        // Asked whenever this row has nothing yet: on first showing, and again after a retry cleared a failure.
        .onAppear { model.needReady(id, app) }
        .onChange(of: model.ready[id] == nil) { _, empty in if empty { model.needReady(id, app) } }
    }
}

/// A card with words instead of a picture (a ready-made row's state, the Organise card): a button when it does
/// something, plain otherwise.
struct TVNoteCard: View {
    let title: String
    let line: String
    let action: (() -> Void)?

    var body: some View {
        if let action {
            Button(action: action) { TVNoteFace(title: title, line: line) }.buttonStyle(.card)
        } else {
            TVNoteFace(title: title, line: line)
        }
    }
}

struct TVNoteFace: View {
    let title: String
    let line: String

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            Text(title).font(.headline).foregroundStyle(Theme.text)
            Text(line).font(.caption).foregroundStyle(Theme.secondary).lineLimit(4)
        }
        .padding(28)
        .frame(width: 560, height: 248, alignment: .topLeading)
        .background(Theme.text.opacity(0.06))
    }
}

/// "Your Home" at the end of the classic TV Home: Organise Home rows, reachable with the remote.
struct TVOrganiseRow: View {
    var body: some View {
        TVRow(heading: "Your Home") {
            NavigationLink(value: TVOrganiseLink()) {
                TVNoteFace(title: "Organise Home rows", line: "Move, rename or hide these rows. Hidden rows aren't loaded, so Home opens faster.")
            }
            .buttonStyle(.card)
        }
    }
}

// ---------- Cinema Journal TV Home ----------

/// One film tonight in the Journal: the film's picture (select opens its page), the reason, WATCH FILM and ANOTHER.
struct TVJTonight: View {
    @EnvironmentObject var app: AppModel
    @EnvironmentObject var play: PlayCoordinator
    let film: TonightFilm
    let heading: String
    var focus: FocusState<String?>.Binding
    let onAnother: () -> Void

    var body: some View {
        let t = film.title
        VStack(alignment: .leading, spacing: 6) {
            TVJHeading(kicker: "Tonight", title: heading)
            HStack(alignment: .center, spacing: 40) {
                NavigationLink(value: t) {
                    Artwork(url: t.background ?? t.poster, fallback: t.name, requestWidth: 780, maxPixels: 1000)
                        .frame(width: 640, height: 360)
                        .clipShape(RoundedRectangle(cornerRadius: 3))
                }
                .buttonStyle(.card)
                .focused(focus, equals: "tonight|film")
                .accessibilityLabel("\(t.name), details")
                VStack(alignment: .leading, spacing: 14) {
                    Text(t.name).font(Theme.display(44)).foregroundStyle(Theme.text).lineLimit(2)
                    if let m = TVJ.meta(t) { TVJKicker(m, color: Theme.secondary, size: 18) }
                    Text(film.reason).font(Theme.ui(26)).foregroundStyle(Theme.text.opacity(0.86)).frame(maxWidth: 800, alignment: .leading)
                    HStack(spacing: 22) {
                        if t.tmdbRef != nil {
                            NavigationLink(value: t) { Text("OPEN") }
                                .buttonStyle(TVJButtonStyle(kind: .filled))
                                .focused(focus, equals: "tonight|play")
                        } else {
                            let starting = play.finding?.title.id == t.id && play.finding?.episode == nil
                            Button {
                                if starting { play.cancel() } else { play.play(PlayTarget(title: t, episode: nil), app: app) }
                            } label: { Text(starting ? "STARTING…" : (app.resumeMs(t.id) > 0 ? "RESUME FILM" : "WATCH FILM")) }
                                .buttonStyle(TVJButtonStyle(kind: .filled))
                                .focused(focus, equals: "tonight|play")
                        }
                        if film.anotherLeft > 0 {
                            Button { onAnother() } label: { Text("ANOTHER (\(film.anotherLeft) LEFT)") }
                                .buttonStyle(TVJButtonStyle(kind: .plain))
                                .focused(focus, equals: "tonight|another")
                                .accessibilityHint(film.anotherLine)
                        }
                    }
                    .padding(.top, 10)
                }
                Spacer(minLength: 0)
            }
            .padding(.horizontal, TVJ.edge)
            .padding(.vertical, 24)
        }
        .focusSection()
        .onChange(of: film.anotherLeft) { _, left in
            if left == 0 && focus.wrappedValue == "tonight|another" { focus.wrappedValue = "tonight|play" }
        }
    }
}

/// A ready-made row in the Journal that has nothing to show yet: asks for its titles once it comes near the screen;
/// needs a key (select opens the key screen) or couldn't load (select tries again).
struct TVJReadyNote: View {
    @EnvironmentObject var app: AppModel
    @ObservedObject var model: HomeModel
    let id: String
    let kicker: String
    let title: String
    var focus: FocusState<String?>.Binding

    var body: some View {
        let key = "note-" + id
        VStack(alignment: .leading, spacing: 6) {
            TVJHeading(kicker: kicker, title: title, sub: app.homeLayout.readyRow(id)?.line)
            Group {
                switch model.ready[id] {
                case .needsKey?:
                    NavigationLink(value: TVTmdbLink()) { Text("NEEDS YOUR TMDB KEY  →") }
                        .buttonStyle(TVJButtonStyle(kind: .link))
                        .focused(focus, equals: key + "|key")
                case .unavailable?:
                    HStack(spacing: 22) {
                        Text("Couldn't load this row. It will try again when you're back online.").font(Theme.ui(24)).foregroundStyle(Theme.secondary)
                        Button { model.retryReady() } label: { Text("TRY AGAIN") }
                            .buttonStyle(TVJButtonStyle(kind: .plain))
                            .focused(focus, equals: key + "|retry")
                    }
                default:
                    Text("Loading…").font(Theme.ui(24)).foregroundStyle(Theme.secondary)
                }
            }
            .padding(.horizontal, TVJ.edge - 30)
            .padding(.leading, 30)
        }
        .focusSection()
        .onAppear { model.needReady(id, app) }
        .onChange(of: model.ready[id] == nil) { _, empty in if empty { model.needReady(id, app) } }
    }
}

/// "Organise Home rows" at the end of the Journal's edition.
struct TVJOrganise: View {
    var focus: FocusState<String?>.Binding

    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            TVJHeading(kicker: "Your Home", title: "Organise Home rows", sub: "Move, rename or hide these rows. Hidden rows aren't loaded, so Home opens faster.")
            NavigationLink(value: TVOrganiseLink()) { Text("ORGANISE  →") }
                .buttonStyle(TVJButtonStyle(kind: .link))
                .focused(focus, equals: "organise|0")
                .padding(.horizontal, TVJ.edge - 30)
        }
        .focusSection()
    }
}

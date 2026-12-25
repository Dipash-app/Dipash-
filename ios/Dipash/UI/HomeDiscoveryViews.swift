import SwiftUI

// Home and Discovery on iPhone and iPad (Android 2.13.14 Organise Home rows, 2.13.16 Discovery): the Organise screen,
// One film tonight, a ready-made row's place on Home and the country picker. Android: feature/home/OrganiseRows.kt and
// Discovery.kt. The logic (order, merge, tonight, ready rows) is in Core (HomeLayout.swift, ReadyRows.swift, Tonight.swift).

/// Organise Home rows: every row Home can show, in order, each with Move up and down, Rename and Show/Hide, the
/// ready-made rows to add, and Reset to default. Buttons only, no dragging. Hidden rows aren't fetched at all.
struct OrganiseRowsView: View {
    @EnvironmentObject var app: AppModel
    /// Added ready-made rows Home isn't showing for now (their titles are all on Home already).
    var hiddenNow: Set<String> = []
    @State private var renaming: String?
    @State private var newName = ""
    @State private var pickingCountry = false

    var body: some View {
        let layout = app.homeLayout
        let available = HomeModel.available(app)
        let rows = layout.arrange(available)
        let over = layout.addonsOverLimit(available)
        List {
            Section {
                ForEach(Array(rows.enumerated()), id: \.element.id) { i, r in
                    rowLine(r, index: i, last: rows.count - 1, layout: layout, available: available)
                }
            } header: {
                VStack(alignment: .leading, spacing: 6) {
                    Text("Choose the order of Home's rows, rename them, or hide the ones you don't use. Hidden rows aren't loaded, so Home opens faster and uses less data and battery.")
                        .textCase(nil).font(.subheadline).foregroundStyle(Theme.secondary)
                    if over > 0 {
                        Text("Home loads the first \(HomeLayout.maxAddonRows) add-on rows you show; \(over) lower down won't load until you hide some above them.")
                            .textCase(nil).font(.footnote).foregroundStyle(.red)
                    }
                }
                .padding(.bottom, 6)
            }
            ReadyRowsSection(layout: layout, available: available, hiddenNow: hiddenNow, pickingCountry: $pickingCountry)
            Section {
                Button("Reset to default") { app.setHomeLayout(HomeLayout()) }
                    .disabled(layout.isDefault)
            } footer: {
                Text("Rows from add-ons you install later appear at the end. This order is kept on this device, in backups, and in Send my setup.")
            }
        }
        .scrollContentBackground(.hidden)
        .background(Theme.background)
        .navigationTitle("Organise Home rows")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar(.visible, for: .navigationBar)
        .sheet(isPresented: $pickingCountry) {
            CountryPicker(current: ReadyRows.countryOf(layout), fromPhone: ReadyRows.validCountry(layout.argOf(ReadyRows.region)) == nil) { code in
                app.setHomeLayout(app.homeLayout.withArg(ReadyRows.region, code))
                pickingCountry = false
            }
        }
    }

    @ViewBuilder private func rowLine(_ r: ArrangedRow, index i: Int, last: Int, layout: HomeLayout, available: [RowInfo]) -> some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack(spacing: 4) {
                VStack(alignment: .leading, spacing: 2) {
                    Text(r.title).foregroundStyle(r.hidden ? Theme.secondary.opacity(0.6) : Theme.text)
                    let line = [r.info.from.map { "From \($0)" }, r.name != nil ? "Was “\(r.info.defaultName)”" : nil, r.hidden ? "Hidden · not loaded" : nil]
                        .compactMap { $0 }.joined(separator: " · ")
                    if !line.isEmpty { Text(line).font(.caption).foregroundStyle(Theme.secondary) }
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                iconButton("chevron.up", "Move \(r.title) up", enabled: i > 0) { app.setHomeLayout(layout.move(available, r.id, by: -1)) }
                iconButton("chevron.down", "Move \(r.title) down", enabled: i < last) { app.setHomeLayout(layout.move(available, r.id, by: 1)) }
                // "Because you watched" rows are named after each film; only the group can be moved or hidden.
                if r.id != HomeLayout.because {
                    iconButton("pencil", "Rename \(r.title)", enabled: true) {
                        if renaming == r.id { renaming = nil } else { newName = r.title; renaming = r.id }
                    }
                } else {
                    Color.clear.frame(width: 36, height: 36)
                }
                Button(r.hidden ? "Show" : "Hide") { app.setHomeLayout(layout.hide(available, r.id, !r.hidden)) }
                    .buttonStyle(.borderless)
                    .foregroundStyle(r.hidden ? Theme.gold : Theme.secondary)
                    .frame(width: 52)
            }
            if renaming == r.id {
                // Inline, under the row: no dialog to dismiss.
                TextField("Name (empty for “\(r.info.defaultName)”)", text: $newName)
                    .textFieldStyle(.roundedBorder)
                    .onChange(of: newName) { _, v in if v.count > HomeLayout.maxName { newName = String(v.prefix(HomeLayout.maxName)) } }
                    .submitLabel(.done)
                    .onSubmit { save(r, layout, available) }
                HStack {
                    Spacer()
                    Button("Cancel") { renaming = nil }.buttonStyle(.borderless)
                    Button("Save") { save(r, layout, available) }.buttonStyle(.borderless).padding(.leading, 12)
                }
            }
        }
        .padding(.vertical, 2)
    }

    private func save(_ r: ArrangedRow, _ layout: HomeLayout, _ available: [RowInfo]) {
        app.setHomeLayout(layout.rename(available, r.id, newName))
        renaming = nil
    }

    private func iconButton(_ icon: String, _ label: String, enabled: Bool, _ action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Image(systemName: icon).font(.system(size: 15, weight: .semibold))
                .frame(width: 36, height: 36)
                .foregroundStyle(Theme.text.opacity(enabled ? 0.9 : 0.25))
        }
        .buttonStyle(.borderless)
        .disabled(!enabled)
        .accessibilityLabel(label)
    }
}

/// In Organise Home rows: the ready-made rows, each with its one line and where it comes from, to add or remove.
private struct ReadyRowsSection: View {
    @EnvironmentObject var app: AppModel
    let layout: HomeLayout
    let available: [RowInfo]
    let hiddenNow: Set<String>
    @Binding var pickingCountry: Bool

    var body: some View {
        let added = Set(layout.readyAdded)
        let country = ReadyRows.countryOf(layout)
        let fromPhone = ReadyRows.validCountry(layout.argOf(ReadyRows.region)) == nil
        Section {
            ForEach(ReadyRows.all.map { $0.id == ReadyRows.region ? ReadyRows.regionRow(country) : $0 }) { r in
                let on = added.contains(r.id)
                let keyless = r.source.needsKey && !app.tmdbConnected
                HStack(alignment: .center, spacing: 12) {
                    VStack(alignment: .leading, spacing: 3) {
                        Text(r.name).font(.body.weight(.medium)).foregroundStyle(Theme.text)
                        Text(r.line).font(.caption).foregroundStyle(Theme.secondary)
                        Text(keyless ? "From \(r.source.label) · needs your TMDB key" : "From \(r.source.label)")
                            .font(.caption2).foregroundStyle(keyless ? Theme.gold : Theme.secondary.opacity(0.8))
                        if r.id == ReadyRows.region {
                            // Said plainly: TMDB's popularity is worldwide interest in a film, not a measure of viewing there.
                            Text("TMDB popularity is worldwide interest in a film, not what people in \(ReadyRows.countryName(country)) are watching.")
                                .font(.caption2).foregroundStyle(Theme.secondary.opacity(0.8))
                            if on {
                                HStack(spacing: 10) {
                                    Text("Country: \(ReadyRows.countryName(country))" + ReadyRows.regionNote(country, fromDevice: fromPhone))
                                        .font(.caption.weight(.medium)).foregroundStyle(Theme.text)
                                    Button("Change") { pickingCountry = true }.buttonStyle(.borderless).font(.caption.weight(.semibold))
                                }
                                .padding(.top, 4)
                            }
                        }
                        if on && hiddenNow.contains(r.id) {
                            Text("Hidden for now: its titles are already on Home.").font(.caption2).foregroundStyle(Theme.gold)
                        }
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                    // Adding a row that can't load yet is the user's clear choice: the button says so.
                    Button(on ? "Remove" : (keyless ? "Add, needs key" : "Add")) {
                        app.setHomeLayout(on ? layout.removeReady(r.id) : layout.addReady(available, r.id))
                    }
                    .buttonStyle(.borderless)
                    .font(.subheadline.weight(.semibold))
                    .foregroundStyle(on ? Theme.secondary : Theme.gold)
                }
                .padding(.vertical, 4)
            }
        } header: {
            VStack(alignment: .leading, spacing: 4) {
                Text("Ready-made rows")
                Text("Add a row to Home. Each one loads only once it's there.").textCase(nil).font(.subheadline).foregroundStyle(Theme.secondary)
            }
        }
    }
}

/// Picks the country for "Popular films from …": the phone's own region first, then every country by name. Nothing
/// reads the location: this is only a choice from a list.
struct CountryPicker: View {
    let current: String
    let fromPhone: Bool
    let onPick: (String?) -> Void
    @Environment(\.dismiss) private var dismiss
    @State private var query = ""
    private let all = ReadyRows.countryList()

    var body: some View {
        NavigationStack {
            ScrollViewReader { proxy in
                List {
                    if query.isEmpty {
                        let phone = ReadyRows.validCountry(ReadyRows.deviceCountry())
                        line(phone.map { "This phone's region (\(ReadyRows.countryName($0)))" } ?? "This phone's region (none set: United States)", on: fromPhone) { onPick(nil) }
                    }
                    ForEach(all.filter { query.isEmpty || $0.name.localizedCaseInsensitiveContains(query) }) { c in
                        line(c.name, on: !fromPhone && c.code == current) { onPick(c.code) }.id(c.code)
                    }
                }
                .searchable(text: $query, prompt: "Country")
                .onAppear { if !fromPhone { proxy.scrollTo(current, anchor: .center) } }
            }
            .navigationTitle("Country for this row")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Close") { dismiss() } } }
        }
    }

    private func line(_ text: String, on: Bool, _ action: @escaping () -> Void) -> some View {
        Button(action: action) {
            HStack {
                Text(text).foregroundStyle(on ? Theme.gold : Theme.text)
                Spacer()
                if on { Image(systemName: "checkmark").foregroundStyle(Theme.gold) }
            }
        }
    }
}

/// "Organise Home rows" at the end of Home (also in Settings → Appearance).
struct OrganiseLink: View {
    var hiddenNow: Set<String> = []
    var body: some View {
        NavigationLink { OrganiseRowsView(hiddenNow: hiddenNow) } label: {
            Text("Organise Home rows").font(.subheadline.weight(.semibold)).foregroundStyle(Theme.gold)
                .padding(.vertical, 10).padding(.horizontal, 16)
        }
        .buttonStyle(.plain)
        .frame(maxWidth: .infinity)
    }
}

/// One film tonight (classic and Journal looks): one film with the true reason it was chosen. Play starts it only when
/// tapped (the normal one-tap Play), Details (or the picture) opens its page, and Another (while any are left) shows
/// the next. No plot is shown, so Safe Story Mode has nothing to hide; nothing moves on its own.
struct OneFilmTonightCard: View {
    @EnvironmentObject var app: AppModel
    @EnvironmentObject var play: PlayCoordinator
    let film: TonightFilm
    let heading: String
    var journal = false
    var edge: CGFloat = 20
    let onAnother: () -> Void

    var body: some View {
        let t = film.title
        VStack(alignment: .leading, spacing: 0) {
            if journal { JournalKicker(heading) } else { Text(heading).font(.title3.weight(.semibold)).foregroundStyle(Theme.text) }
            TitleLink(title: t) {
                Artwork(url: t.background ?? t.poster, fallback: t.name, requestWidth: ImageUrls.backdrop, maxPixels: 1200)
                    .aspectRatio(16 / 9, contentMode: .fit)
                    .frame(maxWidth: .infinity)
                    .overlay {
                        LinearGradient(stops: [.init(color: .clear, location: 0.45), .init(color: .black.opacity(0.78), location: 1)], startPoint: .top, endPoint: .bottom)
                    }
                    .overlay(alignment: .bottomLeading) {
                        VStack(alignment: .leading, spacing: 2) {
                            Text(t.name).font(journal ? Theme.display(24) : .title2.weight(.semibold)).foregroundStyle(.white).lineLimit(2)
                            if let y = t.year { Text(y).font(.footnote).foregroundStyle(.white.opacity(0.85)) }
                        }
                        .padding(16)
                    }
                    .clipShape(RoundedRectangle(cornerRadius: journal ? 2 : 12, style: .continuous))
            }
            .accessibilityLabel("\(t.name), details")
            .padding(.top, 10)
            Text(film.reason).foregroundStyle(Theme.text).padding(.top, 10).fixedSize(horizontal: false, vertical: true)
            // Wraps onto a second line on a narrow phone or with large text, rather than squeezing a button.
            ViewThatFits(in: .horizontal) {
                HStack(spacing: 10) { playButton; details; anotherButton }
                VStack(alignment: .leading, spacing: 10) {
                    HStack(spacing: 10) { playButton; details }
                    anotherButton
                }
            }
            .padding(.top, 12)
        }
        .padding(.horizontal, edge)
    }

    private var playButton: some View {
        let starting = play.finding?.title.id == film.title.id && play.finding?.episode == nil
        return JournalButton(text: starting ? "Starting…" : "Play", filled: true) {
            if starting { play.cancel() } else { play.play(PlayTarget(title: film.title, episode: nil), app: app) }
        }
        .fixedSize()
    }

    private var details: some View {
        TitleLink(title: film.title) { JournalButtonFace(text: "Details", filled: false) }.fixedSize()
    }

    @ViewBuilder private var anotherButton: some View {
        if film.anotherLeft > 0 {
            JournalButton(text: "Another (\(film.anotherLeft) left)", filled: false) { Haptics.tap(); onAnother() }
                .fixedSize()
                .accessibilityHint(film.anotherLine)
        }
    }
}

/// JournalButton's look for a NavigationLink label.
struct JournalButtonFace: View {
    let text: String
    var filled = true
    var body: some View {
        Text(text.uppercased())
            .font(Theme.ui(11, .bold, relativeTo: .caption)).tracking(1.6)
            .foregroundStyle(filled ? Theme.onGold : Theme.text)
            .padding(.horizontal, 16).padding(.vertical, 12)
            .background(filled ? Theme.gold : Theme.text.opacity(0.06), in: RoundedRectangle(cornerRadius: 2))
    }
}

/// A ready-made row's place on Home, in either look: asks for its titles once it appears (on or near the screen),
/// shows the no-key and offline states, and hands the titles to the look's own row. A row whose titles are all shown
/// elsewhere on Home already draws nothing.
struct ReadyRowPlace<Loaded: View>: View {
    @EnvironmentObject var app: AppModel
    @ObservedObject var model: HomeModel
    let id: String
    let title: String
    let titles: [Title]?
    var journal = false
    @ViewBuilder let loaded: ([Title]) -> Loaded

    var body: some View {
        let edge = journal ? JournalEdge : 20
        Group {
            switch model.ready[id] {
            case nil, .loading?:
                if journal {
                    VStack(alignment: .leading, spacing: 12) {
                        Shimmer(corner: 4).frame(width: 180, height: 22)
                        Shimmer(corner: 4).frame(height: 160)
                    }
                    .padding(.horizontal, edge)
                } else {
                    PosterRowPlaceholder()
                }
            case .needsKey?:
                VStack(alignment: .leading, spacing: 0) {
                    Text(title).font(journal ? Theme.display(24) : .title3.weight(.semibold)).foregroundStyle(Theme.text)
                    Text("This row comes from TMDB and needs your own TMDB key.").font(.subheadline).foregroundStyle(Theme.secondary)
                        .padding(.top, 2).padding(.bottom, 8)
                    NavigationLink { TmdbView() } label: { JournalButtonFace(text: "Add a key in Settings", filled: false) }
                        .buttonStyle(PressableStyle())
                }
                .padding(.horizontal, edge)
                .frame(maxWidth: .infinity, alignment: .leading)
            case .unavailable?:
                VStack(alignment: .leading, spacing: 2) {
                    Text(title).font(journal ? Theme.display(24) : .title3.weight(.semibold)).foregroundStyle(Theme.text)
                    Text("Couldn't load this row. It will try again when you're back online.").font(.subheadline).foregroundStyle(Theme.secondary)
                }
                .padding(.horizontal, edge)
                .frame(maxWidth: .infinity, alignment: .leading)
            case .loaded?:
                if let t = titles { loaded(t) }
            }
        }
        // Asked whenever this row has nothing yet: on first showing, and again after a retry cleared a failure.
        .onAppear { model.needReady(id, app) }
        .onChange(of: model.ready[id] == nil) { _, empty in if empty { model.needReady(id, app) } }
    }
}

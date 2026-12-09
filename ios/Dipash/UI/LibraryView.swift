import SwiftUI

struct LibraryView: View {
    @EnvironmentObject var app: AppModel
    @EnvironmentObject var play: PlayCoordinator
    @State private var kind: Kind = .all
    private let columns = [GridItem(.adaptive(minimum: 108), spacing: 12)]

    enum Kind: String, CaseIterable, Identifiable {
        case all = "All", movies = "Films", series = "Series", museum = "Museum"
        var id: String { rawValue }
        func keeps(_ t: Title) -> Bool { self == .all || self == .museum || (self == .movies) == (t.type == .movie) }
    }

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 24) {
                    Picker("Show", selection: $kind) { ForEach(Kind.allCases) { Text($0.rawValue).tag($0) } }
                        .pickerStyle(.segmented).padding(.horizontal, 20)
                    if kind == .museum {
                        // Batch F: the Cinema Museum, a gallery per year from this device's history.
                        MuseumSection()
                    } else {
                        shelves
                    }
                }
                .padding(.vertical, 12)
            }
            .background(Theme.background)
            .navigationTitle("Library")
            .titleDestinations()
        }
    }

    @ViewBuilder private var shelves: some View {
        NavigationLink { PassportView() } label: { PassportEntry() }.buttonStyle(PressableStyle()).padding(.horizontal, 20)
        DownloadsSection(keeps: kind.keeps)
        let cont = app.library.continueWatching.filter { kind.keeps($0.title) }
        if !cont.isEmpty { ContinueRow(items: cont) }
        let favs = app.library.favourites.filter(kind.keeps)
        if !favs.isEmpty {
            SectionTitle(text: "Favourites", subtitle: nil)
            grid(favs)
        }
        let list = app.library.watchlist.filter(kind.keeps)
        SectionTitle(text: "Watchlist", subtitle: list.isEmpty ? "Tap + on any title to keep it here" : nil)
        grid(list)
        let moments = app.momentList.filter { m in kind == .all || (kind == .series) == (m.episode != nil) }
        if !moments.isEmpty { momentsRow(moments) }
    }

    /// Covers; long-press gives the cover menu (TitleMenu), which includes removing from the list.
    private func grid(_ titles: [Title]) -> some View {
        LazyVGrid(columns: columns, spacing: 18) {
            ForEach(titles) { t in
                NavigationLink(value: t) { PosterCard(title: t, width: 108) }
                    .buttonStyle(.plain)
            }
        }
        .padding(.horizontal, 20)
    }

    /// Saved moments: tap to play from that exact place.
    private func momentsRow(_ list: [Moment]) -> some View {
        VStack(alignment: .leading, spacing: 10) {
            SectionTitle(text: "Moments", subtitle: "Saved with the bookmark button in the player")
            ScrollView(.horizontal, showsIndicators: false) {
                LazyHStack(alignment: .top, spacing: 12) {
                    ForEach(list) { m in MomentCard(moment: m) }
                }
                .padding(.horizontal, 20)
            }
        }
    }
}

/// The Library's way into the Cinema passport.
struct PassportEntry: View {
    var body: some View {
        HStack(spacing: 14) {
            Image(systemName: "globe.europe.africa.fill").font(.system(size: 24)).foregroundStyle(Theme.gold)
                .frame(width: 44, height: 44).background(Theme.gold.opacity(0.14), in: Circle())
            VStack(alignment: .leading, spacing: 2) {
                Text("Your cinema passport").font(.headline).foregroundStyle(Theme.text)
                Text("Countries, languages and decades you've watched").font(.caption).foregroundStyle(Theme.secondary).lineLimit(2)
            }
            Spacer(minLength: 0)
            Image(systemName: "chevron.right").font(.footnote.weight(.semibold)).foregroundStyle(Theme.secondary)
        }
        .padding(14)
        .background(Theme.surface, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
    }
}

struct MomentCard: View {
    @EnvironmentObject var app: AppModel
    @EnvironmentObject var play: PlayCoordinator
    let moment: Moment
    @State private var editing = false
    @State private var note = ""
    @State private var confirmDelete = false

    var body: some View {
        Button { open() } label: {
            VStack(alignment: .leading, spacing: 5) {
                ZStack(alignment: .bottomLeading) {
                    let pic = app.moments.picture(moment.id)
                    if let img = UIImage(contentsOfFile: pic.path) {
                        Image(uiImage: img).resizable().scaledToFill()
                    } else {
                        Artwork(url: moment.backdrop, fallback: moment.displayName)
                    }
                    Text(clock(moment.positionMs)).font(.caption2.monospacedDigit().weight(.bold)).foregroundStyle(.white)
                        .padding(.horizontal, 6).padding(.vertical, 3).background(.black.opacity(0.7), in: Capsule()).padding(6)
                }
                .frame(width: 200, height: 112)
                .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
                Text(moment.displayName).font(.subheadline.weight(.semibold)).foregroundStyle(Theme.text).lineLimit(1)
                Text(moment.note.isEmpty ? (moment.episodeLine ?? moment.origin) : moment.note).font(.caption).foregroundStyle(Theme.secondary).lineLimit(2)
            }
            .frame(width: 200, alignment: .leading)
        }
        .buttonStyle(.plain)
        .contextMenu {
            Button { note = moment.note; editing = true } label: { Label(moment.note.isEmpty ? "Add a note" : "Edit note", systemImage: "square.and.pencil") }
            Button(role: .destructive) { confirmDelete = true } label: { Label("Delete", systemImage: "trash") }
        }
        .confirmationDialog("Delete this moment?", isPresented: $confirmDelete, titleVisibility: .visible) {
            Button("Delete", role: .destructive) { app.deleteMoment(moment.id) }
            Button("Cancel", role: .cancel) {}
        } message: { Text("\(moment.displayName) at \(clock(moment.positionMs))") }
        .alert("Note", isPresented: $editing) {
            TextField("Favourite dialogue…", text: $note)
            Button("Save") { app.setMomentNote(moment.id, note) }
            Button("Cancel", role: .cancel) {}
        } message: { Text("Up to \(Moment.noteMax) characters.") }
    }

    /// Films and episodes from add-ons find a fresh stream and start at the moment; a saved link plays directly.
    private func open() {
        if let imdb = moment.imdbId {
            let ep = moment.episode
            let t = Title(id: imdb, type: ep == nil ? .movie : .series, name: moment.displayName,
                          poster: "https://images.metahub.space/poster/medium/\(imdb)/img",
                          background: "https://images.metahub.space/background/medium/\(imdb)/img")
            let e = ep.map { Episode(id: moment.key, season: $0.0, number: $0.1, name: moment.episodeLine ?? "Episode \($0.1)") }
            play.play(PlayTarget(title: t, episode: e), app: app, startMs: moment.positionMs)
        } else if let u = URL(string: moment.uri), !moment.uri.isEmpty {
            let t = Title(id: moment.key, type: .movie, name: moment.displayName)
            play.playing = PlayerItem(target: PlayTarget(title: t, episode: nil), url: u, line: moment.origin, startMs: moment.positionMs)
        } else {
            app.alert = "This moment came from a file on this device, which can't be opened again from here. Open the file from the Watch tab."
        }
    }

    private func clock(_ ms: Int64) -> String {
        let s = Int(max(0, ms / 1000))
        return s >= 3600 ? String(format: "%d:%02d:%02d", s / 3600, (s % 3600) / 60, s % 60) : String(format: "%d:%02d", s / 60, s % 60)
    }
}

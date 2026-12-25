import SwiftUI

struct LibraryView: View {
    var body: some View {
        NavigationStack {
            LibraryContent()
                .navigationTitle("Library")
                .titleDestinations()
        }
    }
}

/// The Library's shelves (Films / Series / Museum picker, downloads, continue, favourites, watchlist, moments). Also
/// the Cinema Journal Collection's Library tab, where the passport has its own tab (`showPassport: false`).
struct LibraryContent: View {
    @EnvironmentObject var app: AppModel
    @EnvironmentObject var play: PlayCoordinator
    var showPassport = true
    @State private var kind: Kind = .all
    private let columns = [GridItem(.adaptive(minimum: 108), spacing: 12)]

    enum Kind: String, CaseIterable, Identifiable {
        case all = "All", movies = "Films", series = "Series", museum = "Museum"
        var id: String { rawValue }
        func keeps(_ t: Title) -> Bool { self == .all || self == .museum || (self == .movies) == (t.type == .movie) }
    }

    var body: some View {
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
    }

    @ViewBuilder private var shelves: some View {
        if showPassport {
            NavigationLink { PassportView() } label: { PassportEntry() }.buttonStyle(PressableStyle()).padding(.horizontal, 20)
        }
        // Your Year in Film, all year: in January the year just ended, otherwise this one (the page lists the others).
        NavigationLink(value: YearLink(year: YearOffer.latest(Date(), .current))) { YearEntry() }
            .buttonStyle(PressableStyle()).padding(.horizontal, 20)
        DownloadsSection(keeps: kind.keeps)
        let cont = app.library.continueWatching.filter { kind.keeps($0.title) }
        if !cont.isEmpty { ContinueRow(items: cont) }
        let favs = app.library.favourites.filter(kind.keeps)
        SectionTitle(text: "Favourites", subtitle: nil)
        if favs.isEmpty {
            ShelfEmpty(systemImage: "heart.fill", title: "No favourites yet", message: "Tap the heart on a title you love.", discover: true)
        } else {
            grid(favs)
        }
        let list = app.library.watchlist.filter(kind.keeps)
        SectionTitle(text: "Watchlist", subtitle: nil)
        if list.isEmpty {
            ShelfEmpty(systemImage: "plus", title: "Your watchlist is empty", message: "Tap + on any title to keep it here.", discover: true)
        } else {
            grid(list)
        }
        let moments = app.momentList.filter { m in kind == .all || (kind == .series) == (m.episode != nil) }
        if moments.isEmpty {
            SectionTitle(text: "Moments", subtitle: nil)
            ShelfEmpty(systemImage: "bookmark.fill", title: "No moments yet",
                       message: "While watching, tap Moment under the timeline in the player to save a moment: a line you love, a beautiful shot, something to show someone.",
                       discover: false)
        } else {
            momentsRow(moments)
        }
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
            SectionTitle(text: "Moments", subtitle: "Saved with Moment, under the timeline in the player")
            ScrollView(.horizontal, showsIndicators: false) {
                LazyHStack(alignment: .top, spacing: 12) {
                    ForEach(list) { m in MomentCard(moment: m) }
                }
                .padding(.horizontal, 20)
            }
        }
    }
}

/// An empty shelf (Android's empty states): what goes here and how, with Discover where finding titles is the way in.
struct ShelfEmpty: View {
    let systemImage: String
    let title: String
    let message: String
    let discover: Bool

    var body: some View {
        HStack(alignment: .top, spacing: 14) {
            Image(systemName: systemImage).font(.system(size: 18)).foregroundStyle(Theme.gold)
                .frame(width: 44, height: 44).background(Theme.surfaceHigh, in: Circle())
            VStack(alignment: .leading, spacing: 4) {
                Text(title).font(.headline).foregroundStyle(Theme.text)
                Text(message).font(.subheadline).foregroundStyle(Theme.secondary).fixedSize(horizontal: false, vertical: true)
                if discover {
                    Button { NotificationCenter.default.post(name: .dipashShowDiscover, object: nil) } label: {
                        Text("Discover").font(.subheadline.weight(.semibold)).foregroundStyle(Theme.text)
                            .padding(.horizontal, 18).padding(.vertical, 8)
                            .overlay(Capsule().stroke(Theme.divider, lineWidth: 1))
                    }
                    .buttonStyle(.plain)
                    .padding(.top, 6)
                }
            }
            Spacer(minLength: 0)
        }
        .padding(14)
        .background(Theme.surface, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
        .padding(.horizontal, 20)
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
    @State private var showScene = false
    @State private var card = false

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
                .overlay(alignment: .topTrailing) {
                    // The moment's card: preview first, shared only from there.
                    Button { card = true } label: {
                        Image(systemName: "square.and.arrow.up").font(.system(size: 13, weight: .semibold)).foregroundStyle(.white)
                            .frame(width: 30, height: 30).background(.black.opacity(0.6), in: Circle())
                    }
                    .buttonStyle(.plain)
                    .padding(6)
                    .accessibilityLabel("Share as a card")
                }
                .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
                Text(moment.displayName).font(.subheadline.weight(.semibold)).foregroundStyle(Theme.text).lineLimit(1)
                Text(moment.note.isEmpty ? (moment.episodeLine ?? moment.origin) : moment.note).font(.caption).foregroundStyle(Theme.secondary).lineLimit(2)
            }
            .frame(width: 200, alignment: .leading)
        }
        .buttonStyle(.plain)
        .contextMenu {
            if !moment.scene.isEmpty {
                Button { showScene = true } label: { Label("Show the scene", systemImage: "text.quote") }
            }
            Button { card = true } label: { Label("Share as a card", systemImage: "square.and.arrow.up") }
            Button { note = moment.note; editing = true } label: { Label(moment.note.isEmpty ? "Add a note" : "Edit note", systemImage: "square.and.pencil") }
            Button(role: .destructive) { confirmDelete = true } label: { Label("Delete", systemImage: "trash") }
        }
        .sheet(isPresented: $showScene) { SceneSheet(moment: moment) }
        .sheet(isPresented: $card) { MomentCardSheet(moment: moment) }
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

    private func open() { play.play(moment: moment, app: app) }

    private func clock(_ ms: Int64) -> String {
        let s = Int(max(0, ms / 1000))
        return s >= 3600 ? String(format: "%d:%02d:%02d", s / 3600, (s % 3600) / 60, s % 60) : String(format: "%d:%02d", s / 60, s % 60)
    }
}

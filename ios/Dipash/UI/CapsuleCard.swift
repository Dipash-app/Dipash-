import SwiftUI

/// Batch F: viewing a Memory Capsule and a year's "in film" page, shared by iPhone/iPad and Apple TV. Creating and
/// editing are iPhone and iPad only (CapsuleEditor); the TV says "Edit on your iPhone".

/// Opens a capsule page (registered with the title destinations on both apps).
struct CapsuleLink: Hashable { let key: String }

/// Opens "Your <year> in film".
struct MuseumYearLink: Hashable { let year: Int }

extension MemoryCapsule {
    /// The title the capsule is about, for its page and for playing.
    var asTitle: Title {
        let imdb = key.hasPrefix("tt")
        return Title(id: key, type: type, name: title,
                     poster: poster ?? (imdb ? "https://images.metahub.space/poster/medium/\(key)/img" : nil),
                     background: imdb ? "https://images.metahub.space/background/medium/\(key)/img" : nil, year: year)
    }
}

/// A capsule by key: the card, or a line when it's gone (deleted on another screen).
struct CapsulePage: View {
    @EnvironmentObject var app: AppModel
    let key: String

    var body: some View {
        if let c = app.capsule(key) {
            CapsuleView(capsule: c)
        } else {
            Text("This capsule isn't here any more.").foregroundStyle(Theme.secondary)
                .frame(maxWidth: .infinity, maxHeight: .infinity).background(Theme.background.ignoresSafeArea())
        }
    }
}

/// The capsule as a keepsake card: a wash of the title's picture, title and year, when it was watched, the moment's
/// picture, the line in large quotes with its time, the feelings, the rating and the note in a handwritten feel.
/// Sealed: only "Sealed until <date>" shows.
struct CapsuleView: View {
    @EnvironmentObject var app: AppModel
    @EnvironmentObject var play: PlayCoordinator
    @Environment(\.dismiss) private var dismiss
    let capsule: MemoryCapsule
    @State private var tappedSeal = false
    @State private var confirmDelete = false
    @State private var editing = false
    /// The title page, pushed when a line or moment can't play.
    @State private var openTitle: Title?

    #if os(tvOS)
    private let scale: CGFloat = 1.8
    #else
    private let scale: CGFloat = 1
    #endif

    var body: some View {
        let sealed = capsule.isSealed()
        let t = capsule.asTitle
        ScrollView {
            VStack(alignment: .leading, spacing: 18 * scale) {
                header(t)
                if sealed { sealedBody } else { contents(t) }
                actions(sealed: sealed)
            }
            .padding(.horizontal, 22 * scale)
            .padding(.vertical, 24 * scale)
            .frame(maxWidth: 760 * scale, alignment: .leading)
            .frame(maxWidth: .infinity)
        }
        .background {
            ZStack {
                Theme.background
                Artwork(url: t.background ?? t.poster, alt: t.poster, fallback: "", requestWidth: ImageUrls.backdrop, maxPixels: 1280)
                    .blur(radius: 40).opacity(0.45)
                LinearGradient(colors: [Theme.background.opacity(0.2), Theme.background.opacity(0.95)], startPoint: .top, endPoint: .bottom)
            }
            .ignoresSafeArea()
        }
        .navigationDestination(item: $openTitle) { t in
            #if os(iOS)
            DetailsView(title: t)
            #else
            TVDetailsView(title: t)
            #endif
        }
        #if os(iOS)
        .navigationTitle("Memory capsule")
        .navigationBarTitleDisplayMode(.inline)
        .sheet(isPresented: $editing) { CapsuleEditor(title: t, existing: capsule).environmentObject(app) }
        .confirmationDialog("Delete this capsule?", isPresented: $confirmDelete, titleVisibility: .visible) {
            Button("Delete", role: .destructive) { app.deleteCapsule(capsule.key); dismiss() }
            Button("Cancel", role: .cancel) {}
        } message: { Text("Your memory of \(capsule.title) will be gone from this device.") }
        #endif
    }

    private func header(_ t: Title) -> some View {
        HStack(alignment: .bottom, spacing: 16 * scale) {
            Artwork(url: t.poster, alt: t.background, fallback: t.name, requestWidth: ImageUrls.poster, maxPixels: 600)
                .frame(width: 96 * scale, height: 144 * scale)
                .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
                .shadow(color: .black.opacity(0.4), radius: 12, y: 6)
            VStack(alignment: .leading, spacing: 6) {
                Text("Memory capsule").font(.caption.weight(.semibold)).foregroundStyle(Theme.gold).textCase(.uppercase)
                Text(capsule.title).font(.system(size: 28 * scale, weight: .bold, design: .serif)).foregroundStyle(Theme.text).lineLimit(3)
                if let y = capsule.year { Text(y).font(.subheadline).foregroundStyle(Theme.secondary) }
                if let w = CapsuleMath.watchedLine(capsule) { Text(w).font(.subheadline).foregroundStyle(Theme.secondary) }
            }
        }
    }

    private var sealedBody: some View {
        Button { tappedSeal.toggle() } label: {
            VStack(alignment: .leading, spacing: 10) {
                Label(CapsuleMath.sealedLine(capsule), systemImage: "lock.fill").font(.headline).foregroundStyle(Theme.text)
                if tappedSeal { Text(CapsuleMath.opensLine(capsule)).font(.subheadline).foregroundStyle(Theme.secondary) }
                Text(CapsuleMath.sealFootnote).font(.caption).foregroundStyle(Theme.secondary)
            }
            .padding(18)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(Theme.surface.opacity(0.8), in: RoundedRectangle(cornerRadius: 16, style: .continuous))
        }
        .buttonStyle(.plain)
    }

    @ViewBuilder private func contents(_ t: Title) -> some View {
        if let id = capsule.momentId {
            let m = app.momentList.first { $0.id == id }
            Button { playMoment(m, t) } label: {
                ZStack(alignment: .bottomLeading) {
                    if let img = UIImage(contentsOfFile: app.moments.picture(id).path) {
                        Image(uiImage: img).resizable().scaledToFill()
                    } else {
                        Artwork(url: m?.backdrop ?? t.background, alt: t.poster, fallback: t.name, requestWidth: 780, maxPixels: 1000)
                    }
                    if let ms = capsule.momentMs ?? m?.positionMs {
                        Text(CapsuleMath.clock(ms)).font(.caption.monospacedDigit().weight(.bold)).foregroundStyle(.white)
                            .padding(.horizontal, 8).padding(.vertical, 4).background(.black.opacity(0.7), in: Capsule()).padding(10)
                    }
                }
                .frame(maxWidth: .infinity).frame(height: 200 * scale)
                .clipShape(RoundedRectangle(cornerRadius: 16, style: .continuous))
            }
            .buttonStyle(.plain)
            .accessibilityLabel("Favourite moment")
        }
        if let line = capsule.line {
            Button { playLine(t) } label: {
                VStack(alignment: .leading, spacing: 6) {
                    Text("“\(line)”").font(.system(size: 26 * scale, weight: .semibold, design: .serif)).foregroundStyle(Theme.text)
                        .multilineTextAlignment(.leading).fixedSize(horizontal: false, vertical: true)
                    if let ms = capsule.lineMs {
                        Label(CapsuleMath.clock(ms), systemImage: "play.circle").font(.caption.monospacedDigit()).foregroundStyle(Theme.secondary)
                    }
                }
                .frame(maxWidth: .infinity, alignment: .leading)
            }
            .buttonStyle(.plain)
        }
        if !capsule.feelings.isEmpty {
            HStack(spacing: 8) { ForEach(capsule.feelings, id: \.self) { Chip(text: $0, selected: true) } }
        }
        if let r = capsule.rating {
            HStack(spacing: 4) {
                ForEach(1...10, id: \.self) { i in
                    Image(systemName: i <= r ? "star.fill" : "star").font(.system(size: 14 * scale)).foregroundStyle(i <= r ? Theme.gold : Theme.secondary.opacity(0.5))
                }
                Text("\(r)/10").font(.subheadline.weight(.semibold)).foregroundStyle(Theme.text).padding(.leading, 6)
            }
            .accessibilityElement(children: .ignore).accessibilityLabel("Rated \(r) out of 10")
        }
        if let note = capsule.note {
            Text(note).font(.system(size: 19 * scale, design: .serif).italic()).foregroundStyle(Theme.text.opacity(0.9))
                .fixedSize(horizontal: false, vertical: true)
                .padding(16)
                .frame(maxWidth: .infinity, alignment: .leading)
                .background(Theme.surface.opacity(0.6), in: RoundedRectangle(cornerRadius: 14, style: .continuous))
        }
    }

    @ViewBuilder private func actions(sealed: Bool) -> some View {
        #if os(iOS)
        HStack(spacing: 12) {
            if !sealed {
                Button { editing = true } label: { Label("Edit", systemImage: "square.and.pencil").frame(maxWidth: .infinity) }
                    .buttonStyle(.bordered)
            }
            Button(role: .destructive) { confirmDelete = true } label: { Label("Delete", systemImage: "trash").frame(maxWidth: .infinity) }
                .buttonStyle(.bordered)
        }
        .padding(.top, 6)
        #else
        HStack(spacing: 30) {
            NavigationLink(value: capsule.asTitle) { Label("Title page", systemImage: "info.circle") }
            Text("Edit on your iPhone").font(.callout).foregroundStyle(Theme.secondary)
        }
        .padding(.top, 10)
        #endif
    }

    /// The line plays the film from its time when it can (one-tap finds a stream as usual); a series' line has no
    /// episode, so its title page opens instead.
    private func playLine(_ t: Title) {
        if t.type == .movie, t.isImdb, let ms = capsule.lineMs {
            play.play(PlayTarget(title: t, episode: nil), app: app, startMs: ms)
        } else {
            openTitle = t
        }
    }

    /// The moment plays from its place (its own episode for a series); otherwise the title page opens.
    private func playMoment(_ m: Moment?, _ t: Title) {
        if let m, let imdb = m.imdbId {
            let ep = m.episode
            let show = Title(id: imdb, type: ep == nil ? .movie : .series, name: m.displayName, poster: t.poster, background: t.background)
            let e = ep.map { Episode(id: m.key, season: $0.0, number: $0.1, name: m.episodeLine ?? "Episode \($0.1)") }
            play.play(PlayTarget(title: show, episode: e), app: app, startMs: m.positionMs)
        } else {
            openTitle = t
        }
    }
}

/// "Your <year> in film": favourite feelings, the highest-rated capsules, the first and last film. Only lines with
/// data show; people aren't counted (Dipash keeps no cast list per title on the device).
struct YearInFilmView: View {
    @EnvironmentObject var app: AppModel
    let year: Int

    var body: some View {
        let years = MuseumMath.years(Array(app.library.progress.values))
        let y = years.first { $0.year == year }
        let s = y.map { MuseumMath.yearInFilm($0, capsules: app.capsuleList) } ?? YearInFilm()
        ScrollView {
            VStack(alignment: .leading, spacing: 22) {
                Text("Your \(String(year)) in film").font(Theme.display(34)).foregroundStyle(Theme.text)
                if let y { Text(y.stats).font(.subheadline).foregroundStyle(Theme.secondary) }
                if !s.feelings.isEmpty {
                    block("Favourite feelings") { HStack(spacing: 8) { ForEach(s.feelings, id: \.self) { Chip(text: $0, selected: true) } } }
                }
                if !s.topRated.isEmpty {
                    block("Highest rated") {
                        VStack(alignment: .leading, spacing: 8) {
                            ForEach(s.topRated) { c in
                                NavigationLink(value: CapsuleLink(key: c.key)) {
                                    HStack { Text(c.title).foregroundStyle(Theme.text); Spacer(); Text("\(c.rating ?? 0)/10").foregroundStyle(Theme.gold) }
                                }
                                .buttonStyle(.plain)
                            }
                        }
                    }
                }
                if let f = s.firstFilm {
                    block("First film of the year") { filmLine(f) }
                }
                if let l = s.lastFilm {
                    block("Last film of the year") { filmLine(l) }
                }
                if s.isEmpty {
                    Text("Save memories of what you finish and this page fills in.").foregroundStyle(Theme.secondary)
                }
            }
            .padding(24)
            .frame(maxWidth: 900, alignment: .leading)
            .frame(maxWidth: .infinity, alignment: .leading)
        }
        .background(Theme.background.ignoresSafeArea())
        #if os(iOS)
        .navigationTitle(String(year))
        .navigationBarTitleDisplayMode(.inline)
        #endif
    }

    private func block<C: View>(_ heading: String, @ViewBuilder _ content: () -> C) -> some View {
        VStack(alignment: .leading, spacing: 10) {
            Text(heading).font(.headline).foregroundStyle(Theme.secondary)
            content()
        }
    }

    private func filmLine(_ e: MuseumExhibit) -> some View {
        NavigationLink(value: e.title) {
            HStack { Text(e.title.name).foregroundStyle(Theme.text); Spacer()
                Text(CapsuleMath.dateText(CapsuleMath.ms(e.finishedAt))).font(.subheadline).foregroundStyle(Theme.secondary) }
        }
        .buttonStyle(.plain)
    }
}

/// The poster badge: a capsule, or a lock when it's sealed.
struct CapsuleBadge: View {
    let capsule: MemoryCapsule?
    var size: CGFloat = 12
    var body: some View {
        if let c = capsule {
            Image(systemName: c.isSealed() ? "lock.fill" : "sparkles").font(.system(size: size, weight: .bold))
                .foregroundStyle(Theme.onGold).padding(size * 0.5).background(Theme.gold, in: Circle())
                .padding(size * 0.5)
                .accessibilityLabel(c.isSealed() ? "Sealed memory capsule" : "Memory capsule")
        }
    }
}

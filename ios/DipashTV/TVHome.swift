import SwiftUI

/// Home on the TV: a big hero, then rows of posters. Focus moves with the remote; the focused poster lifts.
struct TVHomeView: View {
    @EnvironmentObject var app: AppModel
    @EnvironmentObject var play: PlayCoordinator
    @StateObject private var home = HomeModel()
    @State private var heroIndex = 0

    var body: some View {
        ScrollView(.vertical) {
            LazyVStack(alignment: .leading, spacing: 48) {
                if let hero = home.featured[safe: heroIndex] ?? home.featured.first {
                    TVHero(title: home.filled(hero), count: home.featured.count, index: heroIndex) { heroIndex = ($0 + home.featured.count) % max(1, home.featured.count) }
                } else if home.loading {
                    ProgressView().frame(maxWidth: .infinity, minHeight: 400)
                } else if let e = home.error {
                    VStack(spacing: 20) {
                        Text(e).foregroundStyle(Theme.secondary)
                        Button("Try again") { Task { await home.load(app) } }
                    }
                    .frame(maxWidth: .infinity, minHeight: 400)
                }
                // Batch F: only when something was finished on this day in an earlier year; hidden for the day on request.
                if !app.onThisDayHiddenToday, let otd = MuseumMath.onThisDay(Array(app.library.progress.values)) {
                    TVOnThisDayCard(day: otd) { app.hideOnThisDay() }.padding(.horizontal, 80).focusSection()
                }
                let progress = app.library.continueWatching
                if !progress.isEmpty {
                    TVRow(heading: "Continue Watching") {
                        ForEach(progress) { p in
                            TVWideCard(image: p.title.background ?? p.title.poster, name: p.title.name, line: p.episodeLine, fraction: p.fraction) {
                                play.play(TVFormat.target(p), app: app)
                            }
                        }
                    }
                }
                if !home.upNext.isEmpty {
                    TVRow(heading: "Up Next") {
                        ForEach(home.upNext) { u in
                            TVWideCard(image: u.episode.thumbnail ?? u.show.background, name: u.show.name, line: "\(u.episode.label) · \(u.episode.name)", fraction: nil) {
                                play.play(u.target, app: app)
                            }
                        }
                    }
                }
                posterRow("Popular films", home.movies)
                posterRow("Popular series", home.series)
                ForEach(home.because) { r in posterRow(r.heading, r.items) }
                posterRow("New this year", home.newThisYear)
                posterRow("Top rated", home.topRated)
                ForEach(home.addonRows) { r in posterRow("\(r.row.name) · \(r.row.addonName)", r.items) }
            }
            .padding(.bottom, 60)
        }
        .scrollClipDisabled()
        .tvDestinations()
        .task { await home.load(app) }
        .task(id: app.library.progress.count) { await home.refreshUpNext(app); await home.refreshBecause(app) }
        .task(id: app.addons.map(\.url)) { await home.refreshAddons(app) }
    }

    @ViewBuilder private func posterRow(_ heading: String, _ items: [Title]) -> some View {
        if !items.isEmpty {
            TVRow(heading: heading) {
                ForEach(home.filled(items)) { t in TVPosterLink(title: t) }
            }
        }
    }
}

/// The featured title: artwork across the screen, its logo or name, a line about it and Play.
struct TVHero: View {
    @EnvironmentObject var app: AppModel
    @EnvironmentObject var play: PlayCoordinator
    let title: Title
    let count: Int
    let index: Int
    let move: (Int) -> Void

    var body: some View {
        ZStack(alignment: .bottomLeading) {
            Artwork(url: title.background ?? title.poster, fallback: title.name, requestWidth: ImageUrls.backdrop, maxPixels: 1920)
                .frame(height: 620)
                .clipped()
                .overlay(LinearGradient(colors: [.clear, Theme.background.opacity(0.65), Theme.background], startPoint: .center, endPoint: .bottom))
                .overlay(LinearGradient(colors: [Theme.background.opacity(0.85), .clear], startPoint: .leading, endPoint: .center))
            VStack(alignment: .leading, spacing: 18) {
                TVLogo(title: title, width: 520, height: 160, size: 64)
                Text([title.year, title.rating.map { String(format: "★ %.1f", $0) }, title.genres.prefix(3).joined(separator: ", ")].compactMap { $0 }.filter { !$0.isEmpty }.joined(separator: "  ·  "))
                    .font(.callout).foregroundStyle(Theme.secondary)
                if let o = title.overview {
                    Text(o).font(.callout).foregroundStyle(Theme.text.opacity(0.85)).lineLimit(3).frame(maxWidth: 900, alignment: .leading)
                }
                HStack(spacing: 24) {
                    if title.type == .movie {
                        Button { play.play(PlayTarget(title: title, episode: nil), app: app) } label: {
                            Label(app.resumeMs(title.id) > 0 ? "Resume" : "Play", systemImage: "play.fill")
                        }
                    }
                    NavigationLink(value: title) { Label(title.type == .series ? "Episodes" : "Details", systemImage: title.type == .series ? "list.bullet" : "info.circle") }
                    if count > 1 {
                        Button { move(index + 1) } label: { Label("Next", systemImage: "chevron.right") }
                        Text("\(index + 1) of \(count)").font(.caption).foregroundStyle(Theme.secondary)
                    }
                }
                .padding(.top, 8)
            }
            .padding(.horizontal, 80)
            .padding(.bottom, 30)
        }
        .frame(maxWidth: .infinity)
        .focusSection()
    }
}

/// A heading and a horizontal row of cards; the row is its own focus section so up/down jumps between rows.
struct TVRow<Content: View>: View {
    let heading: String
    @ViewBuilder let content: Content

    var body: some View {
        VStack(alignment: .leading, spacing: 18) {
            Text(heading).font(Theme.ui(34, .semibold)).foregroundStyle(Theme.text).padding(.horizontal, 80)
            ScrollView(.horizontal) {
                LazyHStack(alignment: .top, spacing: 40) { content }
                    .padding(.horizontal, 80)
                    .padding(.vertical, 24)
            }
            .scrollClipDisabled()
        }
        .focusSection()
    }
}

/// A poster that opens the title page. The system card style lifts and lights it when focused.
struct TVPosterLink: View {
    let title: Title
    var width: CGFloat = 240

    var body: some View {
        NavigationLink(value: title) {
            Artwork(url: title.poster, alt: title.background, fallback: title.name, requestWidth: ImageUrls.poster, maxPixels: 600)
                .frame(width: width, height: width * 1.5)
                .overlay(alignment: .bottomLeading) {
                    if title.poster == nil {
                        Text(title.name).font(.headline).padding(12)
                    }
                }
        }
        .buttonStyle(.card)
        .accessibilityLabel(title.name)
    }
}

/// A wide card (Continue Watching, Up Next): artwork, name, line and how far along.
struct TVWideCard: View {
    let image: String?
    let name: String
    let line: String?
    let fraction: Double?
    let action: () -> Void
    @FocusState private var focused: Bool

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            Button(action: action) {
                Artwork(url: image, fallback: name, requestWidth: 780, maxPixels: 900)
                    .frame(width: 440, height: 248)
                    .overlay(alignment: .bottom) {
                        if let f = fraction {
                            GeometryReader { g in
                                ZStack(alignment: .leading) {
                                    Rectangle().fill(.black.opacity(0.5))
                                    Rectangle().fill(Theme.gold).frame(width: g.size.width * f)
                                }
                            }
                            .frame(height: 6)
                        }
                    }
            }
            .buttonStyle(.card)
            .focused($focused)
            Text(name).font(.callout.weight(.semibold)).foregroundStyle(focused ? Theme.text : Theme.secondary).lineLimit(1)
            if let l = line { Text(l).font(.caption).foregroundStyle(Theme.secondary).lineLimit(1) }
        }
        .frame(width: 440, alignment: .leading)
    }
}

extension Array {
    subscript(safe i: Int) -> Element? { indices.contains(i) ? self[i] : nil }
}

/// A title's logo at a fixed size (inside a vertical ScrollView a flexible frame collapsed to a sliver, which cut
/// the logo off on the title page). See-through, with no box behind it; the name in display type until it loads
/// or when there is none.
struct TVLogo: View {
    let title: Title
    var width: CGFloat = 560
    var height: CGFloat = 160
    var size: CGFloat = 64

    var body: some View {
        Group {
            if let logo = title.logo {
                RemoteImage(url: logo, contentMode: .fit, alignment: .leading, maxPixels: 1200, keepPlaceholder: false) { name }
            } else {
                name
            }
        }
        .frame(width: width, height: height, alignment: .bottomLeading)
    }

    private var name: some View {
        Text(title.name).font(Theme.display(size)).foregroundStyle(Theme.text).lineLimit(2).minimumScaleFactor(0.6)
            .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .bottomLeading)
    }
}

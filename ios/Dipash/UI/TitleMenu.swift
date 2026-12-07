import SwiftUI

/// IMDb ids already looked up for TMDB-listed titles ("tmdb:movie:603" → "tt0133093"), while the app runs.
@MainActor
enum TitleKeys {
    private static var known: [String: String] = [:]

    /// The title as far as it is known now: IMDb-keyed if it was looked up before.
    static func known(_ t: Title) -> Title {
        guard !t.isImdb, let id = known[t.id] else { return t }
        var c = t; c.id = id; return c
    }

    /// The title under the key the title page uses: its IMDb id when it has one (looked up once with the user's
    /// TMDB key); if that fails it stays as it is.
    static func resolve(_ t: Title, tmdb: Tmdb) async -> Title {
        let k = known(t)
        if k.isImdb { return k }
        guard let (type, n) = Tmdb.parseTitleId(t.id),
              let imdb = (try? await tmdb.imdbId(type, tmdbId: n)) ?? nil, imdb.hasPrefix("tt") else { return t }
        known[t.id] = imdb
        var c = t; c.id = imdb; return c
    }
}

/// Long-press menu for a cover: Play (films), My List, Favourite, Mark watched (films) and Share. Changes go to the
/// same library and watched history as the title page, and to Trakt when it is connected.
struct TitleMenu: ViewModifier {
    @EnvironmentObject var app: AppModel
    @EnvironmentObject var play: PlayCoordinator
    let title: Title

    func body(content: Content) -> some View {
        content.contextMenu {
            let t = TitleKeys.known(title)
            let listed = app.inWatchlist(t)
            let fav = app.isFavourite(t)
            let watched = app.library.progress[t.id]?.finished == true
            if t.type == .movie {
                Button { act { r in if r.isImdb { play.play(PlayTarget(title: r, episode: nil), app: app) } } } label: {
                    Label("Play", systemImage: "play.fill")
                }
            }
            Button { act { r in if app.inWatchlist(r) == listed { app.toggleWatchlist(r) } } } label: {
                Label(listed ? "Remove from My List" : "Add to My List", systemImage: listed ? "checkmark" : "plus")
            }
            Button { act { r in if app.isFavourite(r) == fav { app.toggleFavourite(r) } } } label: {
                Label(fav ? "Remove from favourites" : "Add to favourites", systemImage: fav ? "heart.slash" : "heart")
            }
            if t.type == .movie {
                Button { act { r in if r.isImdb { app.setWatched(key: r.id, title: r, episodeLine: nil, watched: !watched) } } } label: {
                    Label(watched ? "Mark as not watched" : "Mark as watched", systemImage: watched ? "eye.slash" : "checkmark.circle")
                }
            }
            if let link = shareLink(t) {
                ShareLink(item: link, subject: Text(title.name), message: Text([title.name, title.year.map { "(\($0))" }].compactMap { $0 }.joined(separator: " "))) {
                    Label("Share", systemImage: "square.and.arrow.up")
                }
            }
        }
    }

    /// Runs [change] on the title under its library key (looked up first if needed).
    private func act(_ change: @escaping @MainActor (Title) -> Void) {
        Haptics.tap()
        let t = title, tmdb = app.tmdb
        Task { @MainActor in change(await TitleKeys.resolve(t, tmdb: tmdb)) }
    }

    private func shareLink(_ t: Title) -> URL? {
        if t.isImdb { return URL(string: "https://www.imdb.com/title/\(t.id)/") }
        guard let (type, n) = Tmdb.parseTitleId(t.id) else { return nil }
        return URL(string: "https://www.themoviedb.org/\(type == .movie ? "movie" : "tv")/\(n)")
    }
}

extension View {
    /// Adds the cover long-press menu ([TitleMenu]).
    func titleMenu(_ t: Title) -> some View { modifier(TitleMenu(title: t)) }
}

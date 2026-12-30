import SwiftUI

/*
 * Cinema Journal title page (iPhone and iPad; only while Theme.journal is on). The same page and functions as the classic one,
 * set like a film journal: a brass kicker, the title in the display face, a brass square-cornered Play, the story as
 * an article, "DIRECTED BY", and the episodes with small-capital seasons. Android: feature/details/Details.kt
 * (JournalTitleBlock, JournalIntro, JournalDirector, Episodes and EpisodeRow with journal = true).
 */

/// A "more" link's look (brass words and a small arrow) for use as a NavigationLink label.
struct JournalLinkLabel: View {
    let text: String
    var arrow: String = "→"
    var body: some View {
        HStack(spacing: 6) {
            Text(text)
            Text(arrow)
        }
        .font(Theme.ui(14, .medium, relativeTo: .subheadline)).tracking(0.3)
        .foregroundStyle(GlowInkStyle.brassInk)
        .padding(.vertical, 6)
        .contentShape(Rectangle())
    }
}

/// "THE FEATURE PRESENTATION" / "THE FEATURE SERIES", the title in the display face (instead of the logo) and up to
/// three genres in small capitals.
struct JournalTitleBlock: View {
    let title: Title

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            JournalKicker(JournalText.featureKicker(series: title.type == .series))
            Text(title.name)
                .font(Theme.display(40))
                .foregroundStyle(Theme.text)
                .lineLimit(4)
                .minimumScaleFactor(0.7)
                .fixedSize(horizontal: false, vertical: true)
                .padding(.top, 8)
                .accessibilityAddTraits(.isHeader)
            if !genres.isEmpty {
                Text(genres)
                    .font(Theme.ui(11, .semibold, relativeTo: .caption)).tracking(1.2)
                    .foregroundStyle(GlowInkStyle.quiet)
                    .lineLimit(1)
                    .padding(.top, 10)
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }

    private var genres: String { title.genres.prefix(3).joined(separator: " · ").uppercased() }
}

/// The Journal's Play button face: brass, square corners, the words in small capitals (the spinner while starting).
struct JournalPlayFace: View {
    let text: String
    let starting: Bool

    var body: some View {
        HStack(spacing: 10) {
            if starting {
                ProgressView().tint(Theme.onGold).controlSize(.small)
            } else {
                Image(systemName: "play.fill").font(.system(size: 17, weight: .semibold))
            }
            Text(text.uppercased())
                .font(Theme.ui(13, .bold, relativeTo: .headline)).tracking(1.6)
                .lineLimit(1).minimumScaleFactor(0.75)
        }
        .foregroundStyle(Theme.onGold)
        .frame(maxWidth: .infinity).frame(height: 54)
        .background(Theme.gold, in: RoundedRectangle(cornerRadius: 2))
        .contentShape(RoundedRectangle(cornerRadius: 2))
    }
}

/// The title's own story set like an article's opening: its first sentence as a serif pull quote beside a brass rule,
/// then the rest, which opens in place ("Show complete synopsis"). Nothing is written for the title, only laid out.
struct JournalIntro: View {
    let overview: String

    var body: some View {
        let parts = JournalText.split(overview)
        VStack(alignment: .leading, spacing: 14) {
            Text(parts.quote)
                .font(Theme.display(21))
                .foregroundStyle(Theme.text)
                .lineSpacing(3)
                .fixedSize(horizontal: false, vertical: true)
                .frame(maxWidth: .infinity, alignment: .leading)
                .padding(.leading, 16)
                .overlay(alignment: .leading) { Rectangle().fill(Theme.gold).frame(width: 2) }
            if !parts.rest.isEmpty {
                JournalExpandableText(text: parts.rest, lines: 4, font: Theme.ui(16), color: Theme.text.opacity(0.86))
            }
        }
        .padding(.top, 22)
    }
}

/// "DIRECTED BY" in small capitals over the names in the display face. The names open the director's page when TMDB
/// knows who they are (needs a TMDB key); otherwise they are plain text.
struct JournalDirector: View {
    let directors: [String]
    /// The director as TMDB knows them (from the title's crew), or nil.
    let person: Person?

    var body: some View {
        VStack(alignment: .leading, spacing: 4) {
            JournalKicker("Directed by", quiet: true)
            if let p = person {
                NavigationLink(value: p) { names }
                    .buttonStyle(.plain)
                    .accessibilityHint("Opens \(p.name)'s page")
            } else {
                names
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(.top, 20)
    }

    private var names: some View {
        Text(directors.prefix(3).joined(separator: ", "))
            .font(Theme.display(24))
            .foregroundStyle(Theme.text)
            .lineLimit(2)
            .multilineTextAlignment(.leading)
    }

    /// The crew member TMDB lists as a director under one of the catalog's director names (a real person id only).
    static func person(directors: [String], crew: [Person]?) -> Person? {
        crew?.first { p in p.id >= 0 && (p.role ?? "").contains("Director") && directors.contains(p.name) }
    }
}

/// "THE EPISODES" over the season in the display face, then the seasons as small-capital words with a short brass line
/// under the one shown.
struct JournalSeasonPicker: View {
    let seasons: [Int]
    @Binding var season: Int

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            JournalHeading(kicker: "The episodes", title: season == 0 ? "Specials" : "Season \(season)", edge: 20)
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 22) {
                    ForEach(seasons, id: \.self) { n in word(n) }
                }
                .padding(.horizontal, 20)
            }
        }
    }

    private func word(_ n: Int) -> some View {
        let on = n == season
        return Button { season = n } label: {
            VStack(alignment: .leading, spacing: 6) {
                Text(n == 0 ? "SPECIALS" : "SEASON \(n)")
                    .font(Theme.ui(12, .semibold, relativeTo: .caption)).tracking(1.6)
                    .foregroundStyle(on ? Theme.text : Theme.secondary)
                Rectangle().fill(on ? Theme.gold : Color.clear).frame(width: 28, height: 1.5)
            }
            .padding(.vertical, 6)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityLabel(n == 0 ? "Specials" : "Season \(n)")
        .accessibilityAddTraits(on ? [.isButton, .isSelected] : .isButton)
    }
}

/// One episode in the Journal: the picture, "EPISODE 3 · date · WATCHED" over the name in the display face, the
/// synopsis opening in place ("Full synopsis"), and the files button. Tap the picture or the name to play; holding
/// (the context menu, added by the page) marks it watched. Safe Story Mode withholds the picture, name and synopsis.
struct JournalEpisodeRow: View {
    let episode: Episode
    let watched: Bool
    let progress: Double?
    let hidden: Bool
    let starting: Bool
    let onPlay: () -> Void
    let onFiles: () -> Void

    var body: some View {
        HStack(alignment: .top, spacing: 14) {
            Button(action: onPlay) { thumb }
                .buttonStyle(.plain)
                .accessibilityLabel(starting ? "Starting episode \(episode.number)" : "Play episode \(episode.number)")
            VStack(alignment: .leading, spacing: 3) {
                Button(action: onPlay) { heading }.buttonStyle(.plain)
                if hidden {
                    Text("Hidden until you get here").font(Theme.ui(13)).foregroundStyle(GlowInkStyle.quiet)
                } else if let o = episode.overview, !o.isEmpty {
                    JournalExpandableText(text: o, lines: 2, font: Theme.ui(13), color: Theme.secondary, more: "Full synopsis")
                }
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            Button(action: onFiles) {
                Image(systemName: "list.bullet").font(.system(size: 16, weight: .semibold)).foregroundStyle(Theme.text)
                    .frame(width: 40, height: 40)
                    .background(Theme.surfaceHigh.opacity(0.7), in: Circle())
            }
            .buttonStyle(.plain)
            .padding(.top, 17)
            .accessibilityLabel("Files for episode \(episode.number)")
        }
    }

    private var heading: some View {
        VStack(alignment: .leading, spacing: 3) {
            Text(JournalText.episodeLine(number: episode.number, released: episode.released, watched: watched))
                .font(Theme.ui(10, .semibold, relativeTo: .caption2)).tracking(1.6)
                .foregroundStyle(watched || starting ? Theme.gold : Theme.secondary)
                .lineLimit(2)
            Text(hidden ? "Episode \(episode.number)" : episode.name)
                .font(Theme.display(18))
                .foregroundStyle(watched ? Theme.secondary : Theme.text)
                .lineLimit(2)
                .multilineTextAlignment(.leading)
            if starting {
                Text("Starting…").font(Theme.ui(12)).foregroundStyle(GlowInkStyle.brassInk)
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .contentShape(Rectangle())
    }

    private var thumb: some View {
        ZStack {
            if hidden {
                // Safe Story Mode: the picture is withheld, not blurred, so nothing leaks.
                Theme.surfaceHigh
                Text("E\(episode.number)").font(.headline).foregroundStyle(GlowInkStyle.quiet)
            } else {
                Artwork(url: episode.thumbnail, fallback: "E\(episode.number)", requestWidth: 300, maxPixels: 400)
            }
            if let p = progress, p > 0, !watched {
                GeometryReader { g in
                    Rectangle().fill(Theme.gold).frame(width: g.size.width * p, height: 2).frame(maxHeight: .infinity, alignment: .bottom)
                }
            }
            if watched {
                Color.black.opacity(0.45)
                Image(systemName: "checkmark").font(.system(size: 11, weight: .bold)).foregroundStyle(Theme.onGold)
                    .frame(width: 20, height: 20).background(Theme.gold, in: Circle())
                    .padding(5)
                    .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topTrailing)
            }
            if starting {
                Color.black.opacity(0.35)
                ProgressView().tint(.white)
            }
        }
        .frame(width: 132, height: 74)
        .clipShape(RoundedRectangle(cornerRadius: 4, style: .continuous))
    }
}

/// Under the similar films: "Discover more Drama →", opening that genre's page. Only for a genre the catalogue can
/// list, and only when the page shows similar films or recommendations.
struct JournalDiscoverMore: View {
    let type: TitleType
    let genres: [String]

    var body: some View {
        if let g = genre {
            NavigationLink(value: GenreLink(type: type, genre: g)) { JournalLinkLabel(text: "Discover more \(g)") }
                .buttonStyle(.plain)
                .padding(.horizontal, 20)
                .padding(.top, -24)
        }
    }

    private var genre: String? {
        let listable = Browse.choices(type, addons: [])[0].genres
        return genres.first { listable.contains($0) }
    }
}

import SwiftUI

/// Obsidian Cinema, the same palette as the Android app.
enum Theme {
    static let background = Color(red: 0.043, green: 0.043, blue: 0.059)
    static let surface = Color(red: 0.082, green: 0.086, blue: 0.11)
    static let surfaceHigh = Color(red: 0.12, green: 0.125, blue: 0.16)
    static let gold = Color(red: 0.902, green: 0.761, blue: 0.478)
    static let text = Color(red: 0.945, green: 0.933, blue: 0.906)
    static let secondary = Color(red: 0.62, green: 0.61, blue: 0.6)

    static func display(_ size: CGFloat) -> Font { .system(size: size, weight: .bold, design: .serif) }
}

/// A picture that always stays inside its box (it never widens the page), anchored where asked,
/// and tries `alt` (usually the poster) when the first picture is missing.
struct Artwork: View {
    let url: String?
    var alt: String? = nil
    let fallback: String
    var contentMode: ContentMode = .fill
    var alignment: Alignment = .center

    var body: some View {
        LinearGradient(colors: [Theme.surfaceHigh, Theme.surface], startPoint: .topLeading, endPoint: .bottomTrailing)
            .overlay(alignment: alignment) { picture(url, next: alt) }
            .clipped()
    }

    @ViewBuilder private func picture(_ s: String?, next: String?) -> some View {
        if let s = s, let u = URL(string: s) {
            AsyncImage(url: u, transaction: Transaction(animation: .easeOut(duration: 0.2))) { phase in
                switch phase {
                case .success(let img): img.resizable().aspectRatio(contentMode: contentMode)
                case .failure: second(next)
                default: Color.clear
                }
            }
        } else {
            second(next)
        }
    }

    @ViewBuilder private func second(_ s: String?) -> some View {
        if let s = s, let u = URL(string: s) {
            AsyncImage(url: u) { phase in
                if case .success(let img) = phase { img.resizable().aspectRatio(contentMode: contentMode) }
                else if case .failure = phase { fallbackText }
                else { Color.clear }
            }
        } else {
            fallbackText
        }
    }

    private var fallbackText: some View {
        Text(fallback).font(.callout).foregroundStyle(Theme.secondary).multilineTextAlignment(.center).padding(8)
            .frame(maxWidth: .infinity, maxHeight: .infinity)
    }
}

/// A round photo with a name under it, for cast and crew. Tappable only when there's a page to open.
struct PersonCard: View {
    let person: Person
    var body: some View {
        VStack(spacing: 6) {
            ZStack {
                Circle().fill(Theme.surfaceHigh)
                Text(initials).font(.title3.weight(.semibold)).foregroundStyle(Theme.secondary)
                if let p = person.photo, let u = URL(string: p) {
                    AsyncImage(url: u) { phase in
                        if case .success(let img) = phase { img.resizable().scaledToFill() } else { Color.clear }
                    }
                }
            }
            .frame(width: 78, height: 78)
            .clipShape(Circle())
            .overlay(Circle().stroke(Theme.gold.opacity(0.35), lineWidth: 1))
            Text(person.name).font(.caption.weight(.semibold)).foregroundStyle(Theme.text).lineLimit(2).multilineTextAlignment(.center)
            if let r = person.role, !r.isEmpty {
                Text(r).font(.caption2).foregroundStyle(Theme.secondary).lineLimit(1)
            }
        }
        .frame(width: 92)
        .padding(.vertical, 10)
        .background(Theme.surface, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
        .overlay(RoundedRectangle(cornerRadius: 14, style: .continuous).stroke(Theme.surfaceHigh, lineWidth: 1))
    }

    private var initials: String {
        person.name.split(separator: " ").prefix(2).compactMap { $0.first.map(String.init) }.joined()
    }
}

struct PosterCard: View {
    let title: Title
    var width: CGFloat = 116

    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            Artwork(url: title.poster, alt: title.background, fallback: title.name)
                .frame(width: width, height: width * 1.5)
                .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
            Text(title.name).font(.footnote).foregroundStyle(Theme.text).lineLimit(1)
                .frame(width: width, alignment: .leading)
        }
    }
}

struct SectionTitle: View {
    let text: String
    var subtitle: String? = nil
    var body: some View {
        VStack(alignment: .leading, spacing: 2) {
            Text(text).font(.title3.weight(.semibold)).foregroundStyle(Theme.text)
            if let s = subtitle { Text(s).font(.footnote).foregroundStyle(Theme.secondary) }
        }
        .padding(.horizontal, 20)
    }
}

struct PosterRow: View {
    let title: String
    let titles: [Title]
    var subtitle: String? = nil

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            SectionTitle(text: title, subtitle: subtitle)
            ScrollView(.horizontal, showsIndicators: false) {
                LazyHStack(alignment: .top, spacing: 12) {
                    ForEach(titles) { t in
                        NavigationLink(value: t) { PosterCard(title: t) }.buttonStyle(.plain)
                    }
                }
                .padding(.horizontal, 20)
            }
        }
    }
}

struct Chip: View {
    let text: String
    var selected = false
    var body: some View {
        Text(text).font(.subheadline.weight(.medium))
            .padding(.horizontal, 14).padding(.vertical, 8)
            .background(selected ? Theme.gold : Theme.surfaceHigh, in: Capsule())
            .foregroundStyle(selected ? Color.black : Theme.text)
    }
}

/// A poster for a TMDB film or series (on a person's page).
struct RefPosterCard: View {
    let ref: TmdbRef
    var width: CGFloat = 108
    var body: some View {
        VStack(alignment: .leading, spacing: 4) {
            Artwork(url: ref.poster, fallback: ref.name)
                .frame(width: width, height: width * 1.5)
                .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
            Text(ref.name).font(.footnote).foregroundStyle(Theme.text).lineLimit(1)
            Text([ref.year, ref.role].compactMap { $0 }.joined(separator: " · ")).font(.caption2).foregroundStyle(Theme.secondary).lineLimit(1)
        }
        .frame(width: width, alignment: .leading)
    }
}

/// A labelled row for menus in Settings and Discover.
struct MenuLabel: View {
    let title: String
    let value: String
    var body: some View {
        HStack(spacing: 6) {
            Text(title).foregroundStyle(Theme.secondary)
            Text(value).foregroundStyle(Theme.text).lineLimit(1)
            Image(systemName: "chevron.down").font(.caption2.weight(.bold)).foregroundStyle(Theme.secondary)
        }
        .font(.subheadline.weight(.medium))
        .padding(.horizontal, 14).padding(.vertical, 9)
        .background(Theme.surfaceHigh, in: Capsule())
    }
}

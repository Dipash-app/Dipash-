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

struct Artwork: View {
    let url: String?
    let fallback: String
    var contentMode: ContentMode = .fill

    var body: some View {
        ZStack {
            LinearGradient(colors: [Theme.surfaceHigh, Theme.surface], startPoint: .topLeading, endPoint: .bottomTrailing)
            if let s = url, let u = URL(string: s) {
                AsyncImage(url: u, transaction: Transaction(animation: .easeOut(duration: 0.2))) { phase in
                    switch phase {
                    case .success(let img): img.resizable().aspectRatio(contentMode: contentMode)
                    case .failure: fallbackText
                    default: Color.clear
                    }
                }
            } else {
                fallbackText
            }
        }
        .clipped()
    }

    private var fallbackText: some View {
        Text(fallback).font(.callout).foregroundStyle(Theme.secondary).multilineTextAlignment(.center).padding(8)
    }
}

struct PosterCard: View {
    let title: Title
    var width: CGFloat = 116

    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            Artwork(url: title.poster, fallback: title.name)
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

import SwiftUI

/*
 * The Apple TV title page in the Cinema Journal design: the parts the classic TV page doesn't have. TVDetailsView
 * keeps its loading, buttons, rows and Back handling and swaps these in while Theme.journal is on.
 * Android TV: feature/tv/TvJournalDetails.kt.
 */

/// The title's own story set as an article's opening: its first sentence as the pull quote beside a brass rule, the
/// rest under it, and FULL STORY (only when there is more than shows) opening the whole of it in place.
struct TVJIntro: View {
    let overview: String
    @State private var open = false
    @State private var fullHeight: CGFloat = 0
    @State private var cutHeight: CGFloat = 0

    var body: some View {
        let parts = tvjSplit(overview)
        VStack(alignment: .leading, spacing: 16) {
            Text(parts.quote)
                .font(Theme.display(36)).foregroundStyle(Theme.text).lineSpacing(4)
                .fixedSize(horizontal: false, vertical: true)
                .padding(.leading, 22)
                .overlay(alignment: .leading) { Rectangle().fill(Theme.gold).frame(width: 3) }
            if !parts.rest.isEmpty {
                Text(parts.rest)
                    .font(Theme.ui(26)).foregroundStyle(Theme.text.opacity(0.86))
                    .lineLimit(open ? nil : 3)
                    .fixedSize(horizontal: false, vertical: true)
                    .background(GeometryReader { g in
                        Color.clear.onAppear { cutHeight = g.size.height }.onChange(of: g.size.height) { _, h in if !open { cutHeight = h } }
                    })
                    // The whole text, measured invisibly, tells whether the shown part is cut off.
                    .background(alignment: .topLeading) {
                        Text(parts.rest).font(Theme.ui(26)).fixedSize(horizontal: false, vertical: true).hidden()
                            .background(GeometryReader { g in
                                Color.clear.onAppear { fullHeight = g.size.height }.onChange(of: g.size.height) { _, h in fullHeight = h }
                            })
                    }
                if open || fullHeight > cutHeight + 1 {
                    Button { open.toggle() } label: { Text(open ? "LESS  ↑" : "FULL STORY  ↓") }
                        .buttonStyle(TVJButtonStyle(kind: .link))
                        .padding(.leading, -30)
                }
            }
        }
        .frame(maxWidth: 1100, alignment: .leading)
        .padding(.top, 10)
    }
}

/// Before You Watch, for the sofa: what's worth knowing before pressing play, without a word of plot.
struct TVBeforeYouWatch: View {
    let b: BeforeYouWatch

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            Rectangle().fill(Theme.divider).frame(height: 1)
            TVJKicker("Before you watch").padding(.top, 16)
            Text("Spoiler-free. Facts only.").font(Theme.display(34)).foregroundStyle(Theme.text).padding(.top, 4).padding(.bottom, 6)
            if let m = b.runtimeMinutes {
                line("Running time", (m >= 60 ? "\(m / 60) h \(m % 60) min" : "\(m) min") + (b.endsAround.map { " · over around \($0) if you start now" } ?? ""))
            }
            if let c = b.certification { line("Certificate", c + (b.advice.map { " · \($0)" } ?? "")) }
            if !b.mood.isEmpty { line("Mood", b.mood.joined(separator: "  ·  "), serif: true) }
            if let r = b.ratings { line("Ratings", r) }
            if let c = b.collection { line("Series", c) }
            if let first = b.startWith {
                NavigationLink(value: first) { Text("IT BEGINS WITH \(first.name.uppercased())  →") }
                    .buttonStyle(TVJButtonStyle(kind: .link))
                    .padding(.leading, 150)
            }
            if let x = b.basedOn { line("Based on", x) }
            if let x = b.subject { line("About", x.prefix(1).uppercased() + x.dropFirst()) }
            if let x = b.language { line("Original language", x) }
            if let x = b.style { line("Director", x) }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }

    private func line(_ label: String, _ value: String, serif: Bool = false) -> some View {
        HStack(alignment: .firstTextBaseline, spacing: 0) {
            Text(label.uppercased()).font(Theme.ui(15, .semibold)).tracking(1.4).foregroundStyle(Theme.secondary)
                .frame(width: 180, alignment: .leading)
            Text(value).font(serif ? Theme.display(24).italic() : Theme.ui(22)).foregroundStyle(Theme.text).lineLimit(2)
                .frame(maxWidth: .infinity, alignment: .leading)
        }
        .padding(.top, 12)
    }
}

/// The way into Beyond the Frame: shown only with enough real material.
struct TVFrameEntry: View {
    let title: Title
    let article: FrameArticle
    let watched: Bool

    var body: some View {
        let n = article.stories.count
        let after = watched && (article.ending != nil || !article.interpretations.isEmpty)
        VStack(alignment: .leading, spacing: 0) {
            Rectangle().fill(Theme.divider).frame(height: 1).padding(.bottom, 6)
            NavigationLink(value: TVFrameLink(title: title)) {
                VStack(alignment: .leading, spacing: 6) {
                    TVJKicker("Beyond the Frame")
                    Text("Every film has another story.").font(Theme.display(34)).foregroundStyle(Theme.text)
                    Text((after ? "Now you've seen it: After the Credits" : "\(n) \(n == 1 ? "story" : "stories"), facts and more") + "  →")
                        .font(Theme.ui(22, .medium)).foregroundStyle(Theme.gold)
                }
                .padding(.horizontal, 16).padding(.vertical, 16)
                .frame(maxWidth: .infinity, alignment: .leading)
            }
            .buttonStyle(TVJBlockStyle())
        }
    }
}

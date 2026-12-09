import SwiftUI

/// Batch F on Apple TV: the Cinema Museum shelf in Library (read-only galleries, the On this day card and capsule
/// viewing). Capsules are made and edited on iPhone or iPad and arrive with the setup transfer or a sync.
struct TVMuseumShelf: View {
    @EnvironmentObject var app: AppModel

    var body: some View {
        let progress = Array(app.library.progress.values)
        let years = MuseumMath.years(progress)
        VStack(alignment: .leading, spacing: 40) {
            Text("Museum").font(Theme.ui(40, .bold)).foregroundStyle(Theme.text).padding(.horizontal, 80)
            if let otd = MuseumMath.onThisDay(progress) {
                TVOnThisDayCard(day: otd, onHide: nil).padding(.horizontal, 80).focusSection()
            }
            if years.isEmpty {
                Text("Your museum fills up as you finish films and series.").foregroundStyle(Theme.secondary).padding(.horizontal, 80)
            }
            ForEach(years) { y in gallery(y) }
        }
    }

    private func gallery(_ y: MuseumYear) -> some View {
        VStack(alignment: .leading, spacing: 12) {
            NavigationLink(value: MuseumYearLink(year: y.year)) {
                VStack(alignment: .leading, spacing: 4) {
                    Text(String(y.year)).font(Theme.ui(34, .semibold)).foregroundStyle(Theme.text)
                    Text(y.stats).font(.callout).foregroundStyle(Theme.secondary)
                }
            }
            .buttonStyle(.plain)
            .padding(.horizontal, 80)
            ScrollView(.horizontal) {
                LazyHStack(alignment: .top, spacing: 40) {
                    ForEach(y.exhibits) { e in exhibit(e) }
                }
                .padding(.horizontal, 80)
                .padding(.vertical, 24)
            }
            .scrollClipDisabled()
        }
        .focusSection()
    }

    /// A poster with a capsule badge (a lock when sealed): the capsule if there is one, else the title page.
    @ViewBuilder private func exhibit(_ e: MuseumExhibit) -> some View {
        let cap = app.capsule(e.id)
        let art = Artwork(url: e.title.poster, alt: e.title.background, fallback: e.title.name, requestWidth: ImageUrls.poster, maxPixels: 600)
            .frame(width: 220, height: 330)
            .overlay(alignment: .topTrailing) { CapsuleBadge(capsule: cap, size: 20) }
        if let c = cap {
            NavigationLink(value: CapsuleLink(key: c.key)) { art }.buttonStyle(.card).accessibilityLabel(e.title.name)
        } else {
            NavigationLink(value: e.title) { art }.buttonStyle(.card).accessibilityLabel(e.title.name)
        }
    }
}

/// "A year ago today you watched …": opens its capsule, else the title page. On Home it can be hidden for today.
struct TVOnThisDayCard: View {
    @EnvironmentObject var app: AppModel
    let day: OnThisDay
    let onHide: (() -> Void)?

    var body: some View {
        let first = day.exhibits.first
        let cap = first.flatMap { app.capsule($0.id) }
        HStack(spacing: 30) {
            Group {
                if let c = cap {
                    NavigationLink(value: CapsuleLink(key: c.key)) { label(first) }
                } else if let t = first?.title {
                    NavigationLink(value: t) { label(first) }
                }
            }
            if let hide = onHide { Button("Hide for today", action: hide) }
        }
    }

    private func label(_ first: MuseumExhibit?) -> some View {
        HStack(spacing: 24) {
            Artwork(url: first?.title.poster, alt: first?.title.background, fallback: first?.title.name ?? "", requestWidth: ImageUrls.poster, maxPixels: 300)
                .frame(width: 80, height: 120).clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
            VStack(alignment: .leading, spacing: 6) {
                Text("On this day").font(.caption.weight(.semibold)).foregroundStyle(Theme.gold)
                Text(day.text).font(.headline).lineLimit(2)
            }
        }
        .padding(.vertical, 6)
    }
}

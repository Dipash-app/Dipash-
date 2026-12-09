import SwiftUI

/// Batch F: the Cinema Museum (Library → Museum) on iPhone and iPad. Everything comes from this device's watch
/// history and capsules; posters are the ones the app already shows.
struct MuseumSection: View {
    @EnvironmentObject var app: AppModel
    private var pad: Bool { UIDevice.current.userInterfaceIdiom == .pad }

    var body: some View {
        let progress = Array(app.library.progress.values)
        let years = MuseumMath.years(progress)
        VStack(alignment: .leading, spacing: 28) {
            if let otd = MuseumMath.onThisDay(progress) {
                OnThisDayCard(day: otd, onClose: nil).padding(.horizontal, 20)
            }
            if years.isEmpty {
                EmptyState(systemImage: "building.columns", title: "Museum", message: "Your museum fills up as you finish films and series.")
            }
            ForEach(years) { y in gallery(y) }
        }
    }

    private func gallery(_ y: MuseumYear) -> some View {
        VStack(alignment: .leading, spacing: 12) {
            NavigationLink(value: MuseumYearLink(year: y.year)) {
                HStack(alignment: .firstTextBaseline) {
                    VStack(alignment: .leading, spacing: 2) {
                        Text(String(y.year)).font(Theme.display(28)).foregroundStyle(Theme.text)
                        Text(y.stats).font(.footnote).foregroundStyle(Theme.secondary)
                    }
                    Spacer()
                    Text("Your \(String(y.year)) in film").font(.caption.weight(.semibold)).foregroundStyle(Theme.gold)
                    Image(systemName: "chevron.right").font(.caption.weight(.semibold)).foregroundStyle(Theme.secondary)
                }
                .padding(.horizontal, 20)
            }
            .buttonStyle(.plain)
            if pad {
                LazyVGrid(columns: [GridItem(.adaptive(minimum: 120), spacing: 14)], spacing: 18) {
                    ForEach(y.exhibits) { exhibit($0) }
                }
                .padding(.horizontal, 20)
            } else {
                ScrollView(.horizontal, showsIndicators: false) {
                    LazyHStack(alignment: .top, spacing: 12) { ForEach(y.exhibits) { exhibit($0) } }
                        .padding(.horizontal, 20)
                }
            }
        }
    }

    /// A poster: its capsule when there is one, else the title page.
    @ViewBuilder private func exhibit(_ e: MuseumExhibit) -> some View {
        let cap = app.capsule(e.id)
        let card = VStack(alignment: .leading, spacing: 4) {
            Artwork(url: e.title.poster, alt: e.title.background, fallback: e.title.name, requestWidth: ImageUrls.poster, maxPixels: 520)
                .frame(width: 112, height: 168)
                .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
                .overlay(alignment: .topTrailing) { CapsuleBadge(capsule: cap) }
            Text(e.title.name).font(.caption.weight(.medium)).foregroundStyle(Theme.text).lineLimit(1)
            Text(CapsuleMath.dateText(CapsuleMath.ms(e.finishedAt))).font(.caption2).foregroundStyle(Theme.secondary).lineLimit(1)
        }
        .frame(width: 112, alignment: .leading)
        if let c = cap {
            NavigationLink(value: CapsuleLink(key: c.key)) { card }.buttonStyle(PressableStyle())
        } else {
            NavigationLink(value: e.title) { card }.buttonStyle(PressableStyle())
        }
    }
}

/// "A year ago today you watched …". Tap: its capsule if there is one, else the title page. On Home it can be
/// closed for the day.
struct OnThisDayCard: View {
    @EnvironmentObject var app: AppModel
    let day: OnThisDay
    let onClose: (() -> Void)?

    var body: some View {
        let first = day.exhibits.first
        let cap = first.flatMap { app.capsule($0.id) }
        let content = HStack(spacing: 12) {
            Artwork(url: first?.title.poster, alt: first?.title.background, fallback: first?.title.name ?? "", requestWidth: ImageUrls.poster, maxPixels: 300)
                .frame(width: 44, height: 66).clipShape(RoundedRectangle(cornerRadius: 8, style: .continuous))
            VStack(alignment: .leading, spacing: 2) {
                Text("On this day").font(.caption.weight(.semibold)).foregroundStyle(Theme.gold)
                Text(day.text).font(.subheadline.weight(.medium)).foregroundStyle(Theme.text).lineLimit(3).multilineTextAlignment(.leading)
            }
            Spacer(minLength: 0)
            if onClose != nil { Color.clear.frame(width: 28) }
        }
        .padding(12)
        .background(Theme.surface, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
        Group {
            if let c = cap {
                NavigationLink(value: CapsuleLink(key: c.key)) { content }
            } else if let t = first?.title {
                NavigationLink(value: t) { content }
            } else {
                content
            }
        }
        .buttonStyle(PressableStyle())
        .overlay(alignment: .topTrailing) {
            if let close = onClose {
                Button(action: close) {
                    Image(systemName: "xmark").font(.caption.weight(.bold)).foregroundStyle(Theme.secondary).frame(width: 36, height: 36)
                }
                .buttonStyle(.plain)
                .accessibilityLabel("Hide for today")
            }
        }
    }
}

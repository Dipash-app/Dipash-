import SwiftUI
import UIKit

/// The card, previewed first: Tall or Square, a switch for the words, and Share. Nothing is made or sent until Share is
/// tapped; then the preview is drawn again at 1080 px wide as a plain PNG under a fixed name and offered through the
/// share sheet, with no text.
struct MomentCardSheet: View {
    @EnvironmentObject var app: AppModel
    @Environment(\.dismiss) private var dismiss
    let moment: Moment
    @State private var shape: MomentCards.Shape = .tall
    @State private var words = true
    @State private var picture: UIImage?
    @State private var loaded = false
    @State private var failed = false
    @State private var share: SharedCard?

    private var safeStory: Bool { app.settings.safeStory }
    private var hasWords: Bool { !moment.line.trimmingCharacters(in: .whitespaces).isEmpty || !moment.note.trimmingCharacters(in: .whitespaces).isEmpty }

    /// The title's year when the phone already knows it (library or history), never a new lookup.
    private var knownYear: String? {
        guard let id = moment.imdbId else { return nil }
        let t = (app.library.watchlist + app.library.favourites).first { $0.id == id } ?? app.library.progress.values.first { $0.title.id == id }?.title
        return t?.year.map { String($0.prefix(4)) }
    }

    private var data: MomentCardData { MomentCards.data(moment, safeStory: safeStory, withWords: words, knownYear: knownYear) }

    var body: some View {
        NavigationStack {
            VStack(spacing: 14) {
                GeometryReader { geo in
                    let scale = min(geo.size.width / CGFloat(shape.width), geo.size.height / CGFloat(shape.height), 1.2)
                    ZStack {
                        if loaded {
                            MomentCardView(data: data, shape: shape, picture: picture)
                                .scaleEffect(scale)
                                .frame(width: CGFloat(shape.width) * scale, height: CGFloat(shape.height) * scale)
                                .clipShape(RoundedRectangle(cornerRadius: 4))
                                .shadow(color: .black.opacity(0.25), radius: 12, y: 4)
                        } else {
                            ProgressView()
                        }
                    }
                    .frame(width: geo.size.width, height: geo.size.height)
                }
                Picker("Shape", selection: $shape) { ForEach(MomentCards.Shape.allCases) { Text($0.rawValue).tag($0) } }
                    .pickerStyle(.segmented).frame(maxWidth: 320)
                if hasWords {
                    Toggle(isOn: $words) {
                        VStack(alignment: .leading, spacing: 2) {
                            Text("Include the line and your note").foregroundStyle(Theme.text)
                            if safeStory && moment.episode != nil {
                                Text("Safe Story Mode is on: off to start, and the episode's name is left out.").font(.caption).foregroundStyle(Theme.secondary)
                            }
                        }
                    }
                    .frame(maxWidth: 520)
                }
                if failed { Text("Couldn't make the card. Try again.").font(.subheadline).foregroundStyle(.red) }
            }
            .padding(16)
            .background(Theme.background.ignoresSafeArea())
            .navigationTitle("Share a moment")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) { Button("Share") { make() }.disabled(!loaded) }
            }
        }
        .onAppear {
            words = MomentCards.wordsByDefault(moment, safeStory: safeStory)
            MomentCardFile.cleanUp(all: false)
        }
        .task(id: moment.id) { await loadPicture() }
        .sheet(item: $share) { s in ActivitySheet(items: [s.url]).ignoresSafeArea() }
    }

    /// The saved frame, else the poster (one try, no retries); nil when neither loads, and the time stands in.
    @MainActor private func loadPicture() async {
        let frame = app.moments.picture(moment.id)
        if FileManager.default.fileExists(atPath: frame.path), case .image(let img) = await ImageLoader.fetch(frame.absoluteString, maxPixels: 1600) {
            picture = img
        } else if let id = moment.imdbId, let url = ImageUrls.sized("https://images.metahub.space/poster/medium/\(id)/img", 780),
                  case .image(let img) = await ImageLoader.fetch(url, maxPixels: 1600) {
            picture = img
        }
        loaded = true
    }

    /// Draws the card again from what the preview shows, exactly 1080 px wide, and opens the share sheet.
    @MainActor private func make() {
        failed = false
        let renderer = ImageRenderer(content: MomentCardView(data: data, shape: shape, picture: picture)
            .environment(\.colorScheme, Theme.isDark ? .dark : .light))
        renderer.scale = CGFloat(shape.pixels.0) / CGFloat(shape.width)
        guard let img = renderer.uiImage, let png = img.pngData(), let url = MomentCardFile.save(png) else { failed = true; return }
        share = SharedCard(url: url)
    }
}

private struct SharedCard: Identifiable {
    let url: URL
    var id: String { url.path }
}

/// The card's file: one fixed name in this app's temporary folder, replaced by the next card. Older ones go when the
/// sheet opens (after an hour) and when the next is made.
enum MomentCardFile {
    static var dir: URL { FileManager.default.temporaryDirectory.appendingPathComponent("cards", isDirectory: true) }

    static func cleanUp(all: Bool, now: Date = Date()) {
        let files = (try? FileManager.default.contentsOfDirectory(at: dir, includingPropertiesForKeys: [.contentModificationDateKey])) ?? []
        for f in files {
            let at = (try? f.resourceValues(forKeys: [.contentModificationDateKey]).contentModificationDate) ?? .distantPast
            if all || now.timeIntervalSince(at) > 3600 { try? FileManager.default.removeItem(at: f) }
        }
    }

    static func save(_ png: Data) -> URL? {
        cleanUp(all: true)
        try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        let f = dir.appendingPathComponent(MomentCards.fileName)
        do { try png.write(to: f, options: .atomic); return f } catch { return nil }
    }
}

/// The system share sheet for a file the user chose to share.
struct ActivitySheet: UIViewControllerRepresentable {
    let items: [Any]
    func makeUIViewController(context: Context) -> UIActivityViewController { UIActivityViewController(activityItems: items, applicationActivities: nil) }
    func updateUIViewController(_ vc: UIActivityViewController, context: Context) {}
}

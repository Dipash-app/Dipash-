import SwiftUI

/// The ↓ button on a title page: downloads the stream one-tap would pick (debrid sources only). Shows progress
/// while downloading and a filled arrow once it's on the device.
struct DownloadButton: View {
    @EnvironmentObject var app: AppModel
    @EnvironmentObject var play: PlayCoordinator
    @EnvironmentObject var downloads: DownloadManager
    let target: PlayTarget

    var body: some View {
        let d = downloads.item(target.key)
        let finding = play.downloadingFor == target.key
        Button {
            if d == nil && !finding { Haptics.tap(); play.download(target, app: app) }
            else if let d { app.alert = "\(d.displayName): \(Downloads.status(d)). Manage it in Library → Downloads." }
        } label: {
            ZStack {
                if finding {
                    ProgressView().tint(Theme.text).frame(width: 48, height: 48).background(Theme.text.opacity(0.12), in: Circle())
                } else if let d, d.state == .downloading || d.state == .queued {
                    ZStack {
                        Circle().fill(Theme.text.opacity(0.12))
                        Circle().trim(from: 0, to: max(0.03, d.fraction)).stroke(Theme.gold, style: StrokeStyle(lineWidth: 3, lineCap: .round))
                            .rotationEffect(.degrees(-90)).padding(5)
                        Image(systemName: "arrow.down").font(.system(size: 15, weight: .bold)).foregroundStyle(Theme.gold)
                    }
                    .frame(width: 48, height: 48)
                } else {
                    RoundIcon(systemImage: d?.state == .done ? "arrow.down.circle.fill" : (d?.state == .failed ? "exclamationmark.arrow.circlepath" : "arrow.down.circle"),
                              tint: d == nil ? nil : Theme.gold)
                }
            }
        }
        .buttonStyle(.plain)
        .accessibilityLabel(d == nil ? "Download" : "Download: \(Downloads.status(d!))")
    }
}

/// Library → Downloads: progress, pause / carry on, delete, and the space used. Tap a finished one to play it.
struct DownloadsSection: View {
    @EnvironmentObject var downloads: DownloadManager
    let keeps: (Title) -> Bool

    var body: some View {
        let list = downloads.items.filter { keeps($0.title) }
        if !list.isEmpty {
            VStack(alignment: .leading, spacing: 10) {
                SectionTitle(text: "Downloads", subtitle: "\(Downloads.bytes(downloads.storageUsed)) on this device")
                VStack(spacing: 8) {
                    ForEach(list) { d in DownloadRow(item: d) }
                }
                .padding(.horizontal, 20)
            }
        }
    }
}

struct DownloadRow: View {
    @EnvironmentObject var app: AppModel
    @EnvironmentObject var play: PlayCoordinator
    @EnvironmentObject var downloads: DownloadManager
    let item: DownloadItem
    @State private var confirmDelete = false

    var body: some View {
        HStack(spacing: 12) {
            Button { open() } label: {
                HStack(spacing: 12) {
                    Artwork(url: item.title.poster, fallback: item.title.name, requestWidth: 154, maxPixels: 140)
                        .frame(width: 46, height: 69)
                        .clipShape(RoundedRectangle(cornerRadius: 8, style: .continuous))
                    VStack(alignment: .leading, spacing: 3) {
                        Text(item.title.name).font(.subheadline.weight(.semibold)).foregroundStyle(Theme.text).lineLimit(1)
                        if let e = item.episodeLine { Text(e).font(.caption).foregroundStyle(Theme.secondary).lineLimit(1) }
                        Text(statusLine).font(.caption).foregroundStyle(item.state == .failed ? Theme.gold : Theme.secondary).lineLimit(2)
                        if item.state == .downloading || item.state == .paused {
                            ProgressView(value: item.fraction).tint(Theme.gold).padding(.top, 2)
                        }
                    }
                    Spacer(minLength: 0)
                }
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            control
        }
        .padding(12)
        .background(Theme.surface, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
        .contextMenu {
            if item.state == .done { Button { open() } label: { Label("Play", systemImage: "play.fill") } }
            Button(role: .destructive) { confirmDelete = true } label: { Label("Delete download", systemImage: "trash") }
        }
        .confirmationDialog("Delete this download?", isPresented: $confirmDelete, titleVisibility: .visible) {
            Button("Delete", role: .destructive) { downloads.delete(item.id) }
            Button("Cancel", role: .cancel) {}
        } message: { Text("\(item.displayName) will be removed from this device. Your place in it is kept.") }
    }

    private var statusLine: String {
        if let p = downloads.preparing[item.id] { return p }
        if item.state == .downloading && item.bytesDone == 0 { return item.wifiOnly ? "Starting… (waits for Wi-Fi if you're on mobile data)" : "Starting…" }
        return Downloads.status(item)
    }

    @ViewBuilder private var control: some View {
        switch item.state {
        case .downloading, .queued:
            iconButton("pause.fill", "Pause") { downloads.pause(item.id) }
        case .paused, .failed:
            iconButton("arrow.clockwise", item.state == .paused ? "Carry on" : "Try again") { downloads.resume(item.id) }
        case .done:
            iconButton("trash", "Delete") { confirmDelete = true }
        }
    }

    private func iconButton(_ icon: String, _ label: String, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Image(systemName: icon).font(.system(size: 15, weight: .semibold)).foregroundStyle(Theme.text)
                .frame(width: 40, height: 40).background(Theme.surfaceHigh.opacity(0.8), in: Circle())
        }
        .buttonStyle(.plain)
        .accessibilityLabel(label)
    }

    private func open() {
        switch item.state {
        case .done:
            play.play(PlayTarget(title: item.title, episode: item.episode), app: app)
        case .failed, .paused:
            downloads.resume(item.id)
        default:
            break
        }
    }
}

import SwiftUI

/*
 * The Rabbit Hole on Apple TV (Cinema Journal only; part of the Universe Navigator): from one film, follow real
 * connections as far as you like. The chain is on the left, each link saying why; the doors out of the last step are
 * on the right with their why. OK goes through a door, Back steps back up the chain (and leaves the page from the
 * first step), and OPEN goes to the film's or person's page. Nothing is looked up until a door is chosen.
 * Same lookups as the phone (Core/RabbitHole.swift). Android TV: the TV layout of feature/universe/RabbitHole.kt.
 */

/// Opens the Rabbit Hole from a film on TV.
struct TVRabbitLink: Hashable { let title: Title }

/// The chain, the doors out of its last step, and whether the current lookup is running or failed.
@MainActor
final class TVRabbitModel: ObservableObject {
    @Published private(set) var steps: [RabbitStep] = []
    @Published private(set) var doors: [RabbitDoor] = []
    @Published private(set) var loading = true
    @Published private(set) var error: String?
    /// False without a TMDB key: only Wikidata's subjects and settings can lead anywhere.
    @Published private(set) var tmdb = true
    private var lookup: RabbitLookup?
    private var job: Task<Void, Never>?

    func start(_ title: Title, app: AppModel) {
        guard steps.isEmpty else { return }
        let l = RabbitLookup(tmdb: app.tmdb.isConnected ? app.tmdb : nil, works: app.personWorks)
        lookup = l
        tmdb = l.hasTmdb
        steps = [RabbitStep(node: .film(title), why: nil)]
        expand()
    }

    func go(_ door: RabbitDoor) {
        steps.append(RabbitStep(node: door.node, why: door.why))
        expand()
    }

    /// One step back up the chain; false at the first step (Back then leaves the page).
    func stepBack() -> Bool {
        guard steps.count > 1 else { return false }
        steps.removeLast()
        expand()
        return true
    }

    func retry() { expand() }

    private func expand() {
        job?.cancel()
        loading = true
        error = nil
        doors = []
        guard let lookup, let last = steps.last else { return }
        let visited = Set(steps.map(\.node.key))
        job = Task { [weak self] in
            do {
                let found = try await lookup.doors(of: last.node, visited: visited)
                guard !Task.isCancelled else { return }
                self?.doors = found
                self?.loading = false
            } catch {
                guard !Task.isCancelled else { return }
                self?.loading = false
                self?.error = RabbitDoors.lookupFailed
            }
        }
    }
}

struct TVRabbitHoleView: View {
    let link: TVRabbitLink
    @EnvironmentObject var app: AppModel
    @Environment(\.dismiss) private var dismiss
    @StateObject private var model = TVRabbitModel()
    /// The doors take the remote again once they are looked up (the one chosen has gone with the old list).
    @FocusState private var doorFocus: Int?

    var body: some View {
        HStack(alignment: .top, spacing: 60) {
            chain.frame(width: 720)
            doorsPane.frame(maxWidth: .infinity)
        }
        .padding(.horizontal, TVJ.edge)
        .padding(.top, 40)
        .background(Theme.background.ignoresSafeArea())
        .onAppear { model.start(link.title, app: app) }
        .onExitCommand { if !model.stepBack() { dismiss() } }
        .onChange(of: model.loading) { _, loading in
            if !loading && !model.doors.isEmpty { DispatchQueue.main.async { doorFocus = 0 } }
        }
    }

    // ---------- The chain ----------

    private var chain: some View {
        ScrollViewReader { proxy in
            ScrollView(.vertical) {
                VStack(alignment: .leading, spacing: 0) {
                    TVJKicker("The Universe Navigator")
                    Text("Down the rabbit hole").font(Theme.display(56)).foregroundStyle(Theme.text).padding(.top, 8)
                    Text("From \(link.title.name), follow what really connects one film to the next: the people who made them, what they're about, where they're set.")
                        .font(Theme.display(26)).italic().foregroundStyle(Theme.secondary).padding(.top, 10)
                    Rectangle().fill(Theme.divider).frame(height: 1).padding(.vertical, 24)
                    ForEach(Array(model.steps.enumerated()), id: \.element.node.key) { i, step in
                        TVRabbitStepRow(step: step, index: i, last: i == model.steps.count - 1).id(step.node.key)
                    }
                    Text("Back steps up the chain").font(Theme.ui(18)).foregroundStyle(Theme.secondary.opacity(0.8)).padding(.top, 18)
                }
                .padding(.vertical, 20)
            }
            .scrollClipDisabled()
            .onChange(of: model.steps.count) { _, _ in
                if let k = model.steps.last?.node.key { withAnimation(.easeOut(duration: 0.3)) { proxy.scrollTo(k, anchor: .bottom) } }
            }
        }
        .focusSection()
    }

    // ---------- The doors ----------

    private var doorsPane: some View {
        ScrollView(.vertical) {
            VStack(alignment: .leading, spacing: 8) {
                TVJKicker("Where next")
                Text("Pick a door").font(Theme.display(44)).foregroundStyle(Theme.text).padding(.bottom, 14)
                if model.loading {
                    ProgressView().frame(maxWidth: .infinity, alignment: .leading).padding(.vertical, 30)
                } else if let e = model.error {
                    Text(e).font(Theme.ui(24)).foregroundStyle(Theme.secondary)
                    Button("TRY AGAIN") { model.retry() }.buttonStyle(TVJButtonStyle(kind: .plain))
                } else if model.doors.isEmpty {
                    Text(model.tmdb ? RabbitDoors.endOfLine : RabbitDoors.noTmdb)
                        .font(Theme.ui(24)).foregroundStyle(Theme.secondary)
                        .tvjReadingStop()
                } else {
                    ForEach(Array(model.doors.enumerated()), id: \.offset) { i, d in
                        Button { model.go(d) } label: { TVRabbitDoorFace(door: d) }
                            .buttonStyle(TVJBlockStyle())
                            .focused($doorFocus, equals: i)
                    }
                    if !model.tmdb {
                        Text(RabbitDoors.noTmdb).font(Theme.ui(20)).foregroundStyle(Theme.secondary).padding(.top, 12)
                    }
                }
                Text(RabbitDoors.credit).font(Theme.ui(16)).foregroundStyle(Theme.secondary.opacity(0.75)).padding(.top, 24)
            }
            .padding(.vertical, 20)
        }
        .scrollClipDisabled()
        .focusSection()
    }
}

/// A link in the chain: why you came here, then where you are. The last step offers its real page.
private struct TVRabbitStepRow: View {
    let step: RabbitStep
    let index: Int
    let last: Bool

    private var kicker: String {
        guard let why = step.why else { return "WHERE IT STARTS" }
        return String(format: "%02d", index) + "  ·  " + why
    }

    var body: some View {
        HStack(alignment: .top, spacing: 20) {
            VStack(spacing: 0) {
                Circle().fill(Theme.gold).frame(width: 14, height: 14).padding(.top, 8)
                Rectangle().fill(Theme.gold.opacity(last ? 0 : 0.6)).frame(width: 2).frame(maxHeight: .infinity)
            }
            .frame(width: 14)
            VStack(alignment: .leading, spacing: 10) {
                TVJKicker(kicker, size: 17).lineLimit(3)
                HStack(alignment: .center, spacing: 18) {
                    TVRabbitPicture(node: step.node, size: last ? 150 : 90)
                    VStack(alignment: .leading, spacing: 6) {
                        Text(step.node.label).font(last ? Theme.display(38) : Theme.ui(26, .medium)).foregroundStyle(Theme.text).lineLimit(2)
                        if let l = RabbitDoors.line(step.node) { Text(l).font(Theme.ui(20)).foregroundStyle(Theme.secondary).lineLimit(1) }
                        if last { open }
                    }
                }
            }
            .padding(.bottom, 24)
        }
        .opacity(last ? 1 : 0.75)
    }

    @ViewBuilder private var open: some View {
        switch step.node {
        case .film(let t):
            NavigationLink(value: t) { Text("OPEN THE FILM  →") }.buttonStyle(TVJButtonStyle(kind: .link))
        case .person(let id, let name, let photo, let job):
            NavigationLink(value: Person(id: id, name: name, role: job, photo: photo)) { Text("THEIR PAGE  →") }.buttonStyle(TVJButtonStyle(kind: .link))
        default:
            EmptyView()
        }
    }
}

private struct TVRabbitDoorFace: View {
    let door: RabbitDoor
    var body: some View {
        HStack(spacing: 22) {
            TVRabbitPicture(node: door.node, size: 80)
            VStack(alignment: .leading, spacing: 4) {
                Text(door.node.label).font(Theme.ui(26, .medium)).foregroundStyle(Theme.text).lineLimit(2)
                Text(door.why).font(Theme.display(22)).italic().foregroundStyle(Theme.secondary).lineLimit(2)
            }
            Spacer(minLength: 0)
            Text("→").font(Theme.ui(26)).foregroundStyle(Theme.gold)
        }
        .padding(.horizontal, 18).padding(.vertical, 12)
    }
}

/// A node's picture: a poster for films and collections, a face for people, a brass sign for subjects and keywords.
private struct TVRabbitPicture: View {
    let node: RabbitNode
    let size: CGFloat

    var body: some View {
        switch node {
        case .film(let t):
            poster(t.poster, t.name)
        case .person(_, let name, let photo, _):
            Artwork(url: photo, fallback: ImageUrls.initials(name), alignment: .top, requestWidth: 200, maxPixels: 300)
                .frame(width: size * 0.8, height: size * 0.8)
                .clipShape(Circle())
        case .collection(let c):
            if let first = c.parts.first, first.poster != nil {
                poster(first.poster, c.name)
            } else {
                Text("\(c.parts.count)").font(Theme.display(size * 0.3)).foregroundStyle(Theme.gold)
                    .frame(width: size * 0.68, height: size * 0.68 * 1.5)
                    .background(Theme.surface, in: RoundedRectangle(cornerRadius: 3))
            }
        case .topic(let t):
            sign(t.setting ? "⌖" : "§")
        case .tag:
            sign("#")
        }
    }

    private func poster(_ url: String?, _ name: String) -> some View {
        Artwork(url: url, fallback: name, requestWidth: ImageUrls.poster, maxPixels: 400)
            .frame(width: size * 0.68, height: size * 0.68 * 1.5)
            .clipShape(RoundedRectangle(cornerRadius: 3))
    }

    private func sign(_ s: String) -> some View {
        Text(s).font(Theme.display(size * 0.36)).foregroundStyle(Theme.gold)
            .frame(width: size * 0.8, height: size * 0.8)
            .background(Theme.gold.opacity(0.14), in: Circle())
    }
}

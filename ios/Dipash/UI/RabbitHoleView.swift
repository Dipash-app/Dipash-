import SwiftUI

/*
 * The Rabbit Hole (Cinema Journal phase 2, iPhone and iPad; part of the Universe Navigator): from one film, follow real
 * connections as far as you like. The chain reads top to bottom, each link saying why; the doors at the bottom are
 * where you can go next. Nothing is looked up until a door is tapped. Android: feature/universe/RabbitHole.kt.
 * iPad (`journalWide`): the chain on the left and the doors beside it, so the next step is always in view.
 */

/// Opens the Rabbit Hole from a film (Journal title page under the Universe Navigator, end of Beyond the Frame).
struct RabbitLink: Hashable { let title: Title }

/// The chain, the doors out of its last step, and whether the current lookup is running or failed.
@MainActor
final class RabbitHoleModel: ObservableObject {
    @Published private(set) var steps: [RabbitStep] = []
    @Published private(set) var doors: [RabbitDoor] = []
    @Published private(set) var loading = true
    @Published private(set) var error: String?
    /// False without a TMDB key: only Wikidata's subjects and settings can lead anywhere.
    @Published private(set) var tmdb = true
    private var lookup: RabbitLookup?
    private var job: Task<Void, Never>?

    /// The first step (once per page): the film it starts from, and its own doors.
    func start(_ title: Title, app: AppModel) {
        guard steps.isEmpty else { return }
        let l = RabbitLookup(tmdb: app.tmdb.isConnected ? app.tmdb : nil, works: app.personWorks)
        lookup = l
        tmdb = l.hasTmdb
        steps = [RabbitStep(node: .film(title), why: nil)]
        expand()
    }

    /// Steps through a door: the chain grows by one and the new step's own doors are looked up.
    func go(_ door: RabbitDoor) {
        steps.append(RabbitStep(node: door.node, why: door.why))
        expand()
    }

    /// Back to an earlier step (the chain after it is let go).
    func backTo(_ index: Int) {
        guard steps.indices.contains(index), index != steps.count - 1 else { return }
        steps = Array(steps.prefix(index + 1))
        expand()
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

struct RabbitHoleView: View {
    let link: RabbitLink
    @EnvironmentObject var app: AppModel
    @StateObject private var model = RabbitHoleModel()
    @Environment(\.journalWide) private var wide

    var body: some View {
        ScrollView {
            Group {
                if wide { twoColumns } else { oneColumn }
            }
            .padding(.bottom, 40)
        }
        .background(Theme.background.ignoresSafeArea())
        .floatingBackButton()
        .toolbar(.hidden, for: .tabBar)
        .onAppear { model.start(link.title, app: app) }
    }

    /// The phone page: the head, the chain, then the doors, top to bottom.
    private var oneColumn: some View {
        LazyVStack(alignment: .leading, spacing: 0) {
            RabbitHead(start: link.title.name)
            chain
            RabbitNextHead()
            doorList
            credit
        }
    }

    /// iPad: the head over the chain (left) and the doors (right).
    private var twoColumns: some View {
        VStack(alignment: .leading, spacing: 0) {
            RabbitHead(start: link.title.name).journalColumn(true, 760)
            HStack(alignment: .top, spacing: 36) {
                VStack(alignment: .leading, spacing: 0) { chain }
                    .frame(maxWidth: .infinity, alignment: .leading)
                VStack(alignment: .leading, spacing: 0) {
                    RabbitNextHead()
                    doorList
                    credit
                }
                .frame(maxWidth: .infinity, alignment: .leading)
            }
        }
        .journalPageCap(true)
    }

    @ViewBuilder private var chain: some View {
        ForEach(Array(model.steps.enumerated()), id: \.element.node.key) { i, step in
            RabbitChainStep(step: step, index: i, last: i == model.steps.count - 1) { model.backTo(i) }
        }
    }

    private var credit: some View {
        Text(RabbitDoors.credit)
            .font(Theme.ui(11)).foregroundStyle(Theme.secondary.opacity(0.75))
            .fixedSize(horizontal: false, vertical: true)
            .padding(.horizontal, JournalEdge).padding(.top, 28)
    }

    @ViewBuilder private var doorList: some View {
        if model.loading {
            VStack(alignment: .leading, spacing: 10) {
                ForEach(0..<4, id: \.self) { _ in Shimmer(corner: 3).frame(height: 52) }
            }
            .padding(JournalEdge)
        } else if let e = model.error {
            VStack(alignment: .leading, spacing: 4) {
                RabbitNote(text: e)
                JournalLink(text: "Try again", arrow: "↻") { model.retry() }
            }
            .padding(.horizontal, JournalEdge).padding(.vertical, 8)
        } else if model.doors.isEmpty {
            RabbitNote(text: model.tmdb ? RabbitDoors.endOfLine : RabbitDoors.noTmdb)
                .padding(.horizontal, JournalEdge).padding(.vertical, 8)
        } else {
            ForEach(Array(model.doors.enumerated()), id: \.offset) { _, d in
                RabbitDoorRow(door: d) { model.go(d) }
            }
            if !model.tmdb {
                RabbitNote(text: RabbitDoors.noTmdb).padding(.horizontal, JournalEdge).padding(.top, 12)
            }
        }
    }
}

/// The page's head: kicker, title and what the page does.
private struct RabbitHead: View {
    let start: String
    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            JournalKicker("The Universe Navigator")
            Text("Down the rabbit hole").font(Theme.display(34)).foregroundStyle(Theme.text)
                .fixedSize(horizontal: false, vertical: true).padding(.top, 6)
            Text("From \(start), follow what really connects one film to the next: the people who made them, what they're about, where they're set.")
                .font(Theme.display(18)).italic().foregroundStyle(Theme.secondary)
                .fixedSize(horizontal: false, vertical: true).padding(.top, 8)
            Rectangle().fill(Theme.divider).frame(height: 0.5).padding(.top, 18)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(.horizontal, JournalEdge).padding(.top, 64)
        .accessibilityElement(children: .combine)
        .accessibilityAddTraits(.isHeader)
    }
}

private struct RabbitNextHead: View {
    var body: some View {
        VStack(alignment: .leading, spacing: 4) {
            JournalKicker("Where next")
            Text("Pick a door").font(Theme.display(24)).foregroundStyle(Theme.text)
        }
        .padding(.horizontal, JournalEdge).padding(.top, 28).padding(.bottom, 6)
        .accessibilityElement(children: .combine)
        .accessibilityAddTraits(.isHeader)
    }
}

private struct RabbitNote: View {
    let text: String
    var body: some View {
        Text(text).font(Theme.ui(14)).foregroundStyle(Theme.secondary).fixedSize(horizontal: false, vertical: true)
    }
}

/// A link in the chain: why you came here (a brass line runs down the left), then where you are. Earlier steps take
/// you back there; the last one opens the real film or person page.
private struct RabbitChainStep: View {
    let step: RabbitStep
    let index: Int
    let last: Bool
    let onBack: () -> Void

    var body: some View {
        Group {
            if last {
                content
            } else {
                Button(action: onBack) { content.contentShape(Rectangle()) }
                    .buttonStyle(.plain)
                    .accessibilityHint("Goes back to this step")
            }
        }
        .background(alignment: .topLeading) { RabbitChainLine(last: last) }
    }

    private var kicker: String {
        guard let why = step.why else { return "WHERE IT STARTS" }
        return String(format: "%02d", index) + "  ·  " + why.uppercased()
    }

    private var content: some View {
        VStack(alignment: .leading, spacing: 8) {
            Text(kicker).font(Theme.ui(10, .semibold, relativeTo: .caption2)).tracking(1).foregroundStyle(Theme.gold)
                .lineLimit(3).fixedSize(horizontal: false, vertical: true)
            HStack(alignment: .center, spacing: 14) {
                RabbitPicture(node: step.node, size: last ? 92 : 56)
                VStack(alignment: .leading, spacing: 2) {
                    Text(step.node.label).font(last ? Theme.display(24) : Theme.ui(17, .medium)).foregroundStyle(Theme.text)
                        .fixedSize(horizontal: false, vertical: true)
                    if let l = RabbitDoors.line(step.node) {
                        Text(l).font(Theme.ui(13)).foregroundStyle(Theme.secondary)
                    }
                    if last {
                        RabbitOpen(node: step.node)
                    } else {
                        Text("Back to here ↑").font(Theme.ui(12)).foregroundStyle(Theme.secondary.opacity(0.7))
                    }
                }
                Spacer(minLength: 0)
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(.leading, JournalEdge + 26).padding(.trailing, JournalEdge).padding(.top, 16).padding(.bottom, 4)
    }
}

/// The brass line down the left of the chain, with a dot at each step (the last step's line stops at its dot).
private struct RabbitChainLine: View {
    let last: Bool
    var body: some View {
        ZStack(alignment: .top) {
            if last {
                Rectangle().fill(Theme.gold.opacity(0.6)).frame(width: 1.5, height: 30)
            } else {
                Rectangle().fill(Theme.gold.opacity(0.6)).frame(width: 1.5).frame(maxHeight: .infinity)
            }
            Circle().fill(Theme.gold).frame(width: 10, height: 10).offset(y: 25)
        }
        .frame(width: 10)
        .frame(maxHeight: .infinity, alignment: .top)
        .padding(.leading, JournalEdge + 1)
        .accessibilityHidden(true)
    }
}

/// The last step's way to its real page: the film's title page or the person's page. Other steps have none.
private struct RabbitOpen: View {
    let node: RabbitNode
    var body: some View {
        switch node {
        case .film(let t):
            TitleLink(title: t) { RabbitLinkLabel(text: "Open the film") }
        case .person(let id, let name, let photo, let job):
            NavigationLink(value: Person(id: id, name: name, role: job, photo: photo)) { RabbitLinkLabel(text: "Their page") }
                .buttonStyle(.plain)
        default:
            EmptyView()
        }
    }
}

private struct RabbitDoorRow: View {
    let door: RabbitDoor
    let action: () -> Void
    var body: some View {
        Button(action: action) {
            HStack(spacing: 14) {
                RabbitPicture(node: door.node, size: 48)
                VStack(alignment: .leading, spacing: 2) {
                    Text(door.node.label).font(Theme.ui(15, .medium)).foregroundStyle(Theme.text).lineLimit(2)
                    Text(door.why).font(Theme.display(14)).italic().foregroundStyle(Theme.secondary).lineLimit(2)
                }
                Spacer(minLength: 0)
                Text("→").font(Theme.ui(15)).foregroundStyle(Theme.gold).padding(.leading, 8)
            }
            .padding(.horizontal, JournalEdge).padding(.vertical, 9)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityElement(children: .combine)
    }
}

/// A node's picture: a poster for films and collections, a face for people, a brass sign for subjects, settings and
/// keywords.
private struct RabbitPicture: View {
    let node: RabbitNode
    let size: CGFloat

    var body: some View {
        switch node {
        case .film(let t):
            poster(t.poster, t.name)
        case .person(_, let name, let photo, _):
            FrameAvatar(name: name, photo: photo, size: size * 0.8)
        case .collection(let c):
            collection(c)
        case .topic(let t):
            sign(t.setting ? "⌖" : "§")
        case .tag:
            sign("#")
        }
    }

    private func poster(_ url: String?, _ name: String) -> some View {
        Artwork(url: url, fallback: name, requestWidth: ImageUrls.poster)
            .frame(width: size * 0.68, height: size * 0.68 * 1.5)
            .clipShape(RoundedRectangle(cornerRadius: 2))
            .accessibilityHidden(true)
    }

    @ViewBuilder private func collection(_ c: TitleCollection) -> some View {
        if let first = c.parts.first, first.poster != nil {
            poster(first.poster, c.name)
        } else {
            Text("\(c.parts.count)").font(Theme.display(22)).foregroundStyle(Theme.gold)
                .frame(width: size * 0.68, height: size * 0.68 * 1.5)
                .background(Theme.surface, in: RoundedRectangle(cornerRadius: 2))
                .accessibilityHidden(true)
        }
    }

    private func sign(_ s: String) -> some View {
        Text(s).font(Theme.display(size * 0.36)).foregroundStyle(Theme.gold)
            .frame(width: size * 0.8, height: size * 0.8)
            .background(Theme.gold.opacity(0.14), in: Circle())
            .accessibilityHidden(true)
    }
}

/// The words and arrow of a Journal "more" link, for use inside a NavigationLink (a JournalLink is a Button).
struct RabbitLinkLabel: View {
    let text: String
    var arrow: String = "→"
    var body: some View {
        HStack(spacing: 6) {
            Text(text)
            Text(arrow)
        }
        .font(Theme.ui(14, .medium, relativeTo: .subheadline)).tracking(0.3)
        .foregroundStyle(Theme.gold)
        .padding(.vertical, 6)
        .contentShape(Rectangle())
    }
}

/// "Down the rabbit hole →" under the Universe Navigator row (Journal only).
struct RabbitUniverseLink: View {
    let title: Title
    var body: some View {
        NavigationLink(value: RabbitLink(title: title)) { RabbitLinkLabel(text: "Down the rabbit hole") }
            .buttonStyle(.plain)
            .padding(.horizontal, 20).padding(.top, 6)
    }
}

/// The way into the Rabbit Hole from the end of Beyond the Frame, numbered as the page's next chapter.
struct FrameRabbitTeaser: View {
    let title: Title
    let chapter: Int?
    var body: some View {
        NavigationLink(value: RabbitLink(title: title)) {
            VStack(alignment: .leading, spacing: 0) {
                FrameHead(kicker: "Keep going", title: "Down the rabbit hole", chapter: chapter)
                Text("From \(title.name) to its makers, to their other films, to what those films are about, one real connection at a time.")
                    .font(Theme.display(19)).foregroundStyle(Theme.secondary)
                    .fixedSize(horizontal: false, vertical: true)
                    .padding(.horizontal, JournalEdge).padding(.top, 10)
                RabbitLinkLabel(text: "Start with \(title.name)").padding(.horizontal, JournalEdge).padding(.top, 4)
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .padding(.top, FrameGap)
    }
}

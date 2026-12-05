import SwiftUI

/// App-wide state: add-ons, debrid accounts, library. Everything stays on the phone; keys in the Keychain.
@MainActor
final class AppModel: ObservableObject {
    let secrets: SecretStore
    let torBox: TorBox
    let realDebrid: RealDebrid

    @Published private(set) var addons: [Addon] = []
    @Published private(set) var library: LibraryData
    @Published var torBoxConnected = false
    @Published var realDebridConnected = false
    @Published var alert: String?

    private let dir: URL
    private var libraryFile: URL { dir.appendingPathComponent("library.json") }
    private var addonsFile: URL { dir.appendingPathComponent("addons.json") }

    init() {
        let base = (FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask).first ?? FileManager.default.temporaryDirectory)
            .appendingPathComponent("Dipash", isDirectory: true)
        try? FileManager.default.createDirectory(at: base, withIntermediateDirectories: true)
        let store = KeychainSecretStore()
        let tb = TorBox(secrets: store)
        let rd = RealDebrid(secrets: store)
        dir = base
        secrets = store
        torBox = tb
        realDebrid = rd
        library = LibraryData.load(base.appendingPathComponent("library.json"))
        if let d = try? Data(contentsOf: base.appendingPathComponent("addons.json")) { addons = Addons.decodeList(d) }
        torBoxConnected = tb.isConnected
        realDebridConnected = rd.isConnected
    }

    // ---------- Add-ons ----------

    func install(_ input: String) async throws -> Addon {
        let a = try await Addons.fetchManifest(input)
        if let i = addons.firstIndex(where: { $0.url == a.url }) { addons[i] = a } else { addons.append(a) }
        saveAddons()
        return a
    }

    func remove(_ addon: Addon) {
        addons.removeAll { $0.url == addon.url }
        saveAddons()
    }

    func move(from: IndexSet, to: Int) {
        addons.move(fromOffsets: from, toOffset: to)
        saveAddons()
    }

    private func saveAddons() { try? Addons.encodeList(addons).write(to: addonsFile, options: .atomic) }

    func streamAddons(type: TitleType, videoId: String) -> [Addon] {
        addons.filter { $0.manifest.serves("stream", type: type.rawValue, id: videoId) }
    }

    // ---------- Debrid ----------

    /// The service that turns torrents into links: TorBox first (the user's order), then Real-Debrid.
    var torrentService: DebridService? {
        if torBoxConnected { return torBox }
        if realDebridConnected { return realDebrid }
        return nil
    }

    func service(for tag: String?) -> DebridService? {
        switch tag {
        case "TB": return torBoxConnected ? torBox : nil
        case "RD": return realDebridConnected ? realDebrid : nil
        default: return torrentService
        }
    }

    func refreshAccounts() {
        torBoxConnected = torBox.isConnected
        realDebridConnected = realDebrid.isConnected
    }

    // ---------- Library ----------

    func inWatchlist(_ t: Title) -> Bool { library.inWatchlist(t.id) }

    func toggleWatchlist(_ t: Title) {
        library.toggleWatchlist(t)
        objectWillChange.send()
        library.save(libraryFile)
    }

    func record(key: String, title: Title, episodeLine: String?, position: Int64, duration: Int64) {
        guard duration > 0, position > 0 else { return }
        library.record(key: key, title: title, episodeLine: episodeLine, position: position, duration: duration)
        objectWillChange.send()
        library.save(libraryFile)
    }

    func forget(_ key: String) {
        library.progress[key] = nil
        objectWillChange.send()
        library.save(libraryFile)
    }
}

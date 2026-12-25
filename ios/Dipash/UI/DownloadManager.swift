import SwiftUI
#if os(iOS)
import UserNotifications
#endif

/// Offline downloads (the rules and the saved list are in Core/Downloads.swift).
///
/// A background URLSession does the transfer, so a film keeps downloading with the app closed; iOS wakes the app
/// when it's done. Files go in Application Support/Dipash/Downloads, left out of iCloud backups. Two at a time; the
/// rest wait their turn. Pause keeps what has arrived (resume data). Debrid links expire: a download that stops
/// because its link died gets a fresh one (the torrent is resolved again, or the add-on's address asked again).
/// Nothing is ever downloaded unless the user tapped Download.
@MainActor
final class DownloadManager: NSObject, ObservableObject {
    static let sessionId = "app.dipash.downloads"
    static let maxParallel = 2
    /// Set by the app delegate when iOS wakes the app for finished background transfers; called once they're handled.
    static var backgroundCompletion: (() -> Void)?

    @Published private(set) var items: [DownloadItem] = []
    /// What a download is doing before its transfer starts ("TorBox: downloading 40%").
    @Published private(set) var preparing: [String: String] = [:]

    nonisolated let folder: URL
    private let resumeFolder: URL
    private let store: DownloadStore
    private weak var app: AppModel?
    private var session: URLSession?
    private var tasks: [String: URLSessionDownloadTask] = [:]
    private var prepTasks: [String: Task<Void, Never>] = [:]
    /// Downloads that already got one fresh link after dying, so a link that keeps failing stops instead of looping.
    private var relinked: Set<String> = []
    private var lastPublish: [String: Date] = [:]

    init(dir: URL) {
        folder = dir.appendingPathComponent("Downloads", isDirectory: true)
        resumeFolder = folder.appendingPathComponent(".resume", isDirectory: true)
        try? FileManager.default.createDirectory(at: resumeFolder, withIntermediateDirectories: true)
        var f = folder
        var rv = URLResourceValues()
        rv.isExcludedFromBackup = true
        try? f.setResourceValues(rv)
        store = DownloadStore(file: dir.appendingPathComponent("downloads.json"))
        super.init()
        items = store.items
    }

    /// Called once at launch: opens the background session and reconnects to transfers that went on while the app
    /// was closed; then starts whatever is waiting.
    func attach(_ app: AppModel) {
        self.app = app
        let config = URLSessionConfiguration.background(withIdentifier: Self.sessionId)
        config.sessionSendsLaunchEvents = true
        config.isDiscretionary = false
        let s = URLSession(configuration: config, delegate: self, delegateQueue: nil)
        session = s
        Task {
            let running = await s.allTasks
            for t in running {
                guard let d = t as? URLSessionDownloadTask, let id = Self.parse(t.taskDescription)?.id else { continue }
                if store.item(id) == nil || store.item(id)?.state == .done || store.item(id)?.state == .paused { t.cancel(); continue }
                tasks[id] = d
                store.update(id) { $0.state = .downloading }
            }
            publish()
            startNext()
        }
    }

    // ---------- Asking ----------

    /// Adds a download for this stream. Returns why it can't, or nil when it was added.
    @discardableResult
    func add(_ s: AddonStream, target: PlayTarget) -> String? {
        guard let app else { return "Downloads aren't ready yet." }
        let check = Downloads.check(s, debridConnected: app.torrentService != nil)
        if let m = check.message { return m }
        if let existing = store.item(target.key) {
            if existing.state == .done { return "Already downloaded. It's in Library → Downloads." }
            return "Already in Library → Downloads."
        }
        let info = s.info
        let item = DownloadItem(id: target.key, title: target.title, episode: target.episode,
                                line: StreamPicker.describe(info, addonName: s.addonName), source: Downloads.source(s),
                                wifiOnly: app.settings.downloadWifiOnly)
        store.upsert(item)
        publish()
        startNext()
        DownloadNotice.ask()
        return nil
    }

    func pause(_ id: String) {
        prepTasks[id]?.cancel(); prepTasks[id] = nil; preparing[id] = nil
        if let t = tasks.removeValue(forKey: id) {
            t.cancel(byProducingResumeData: { [weak self] data in
                guard let data else { return }
                Task { @MainActor in self?.saveResume(id, data) }
            })
        }
        store.update(id) { $0.state = .paused; $0.error = nil }
        publish()
        startNext()
    }

    func resume(_ id: String) {
        relinked.remove(id)
        store.update(id) { $0.state = .queued; $0.error = nil }
        publish()
        startNext()
    }

    func delete(_ id: String) {
        prepTasks[id]?.cancel(); prepTasks[id] = nil; preparing[id] = nil
        tasks.removeValue(forKey: id)?.cancel()
        if let name = store.item(id)?.fileName { try? FileManager.default.removeItem(at: folder.appendingPathComponent(name)) }
        try? FileManager.default.removeItem(at: resumeFile(id))
        store.remove(id)
        publish()
        startNext()
    }

    /// The downloaded file for a film or episode, when it's complete and still there.
    func localFile(_ key: String) -> URL? {
        guard let d = store.item(key), d.state == .done, let name = d.fileName else { return nil }
        let u = folder.appendingPathComponent(name)
        return FileManager.default.fileExists(atPath: u.path) ? u : nil
    }

    func item(_ key: String) -> DownloadItem? { items.first { $0.id == key } }

    var storageUsed: Int64 { Downloads.storageUsed(items) }

    // ---------- Running ----------

    private func startNext() {
        while tasks.count + prepTasks.count < Self.maxParallel,
              let next = store.items.filter({ $0.state == .queued && tasks[$0.id] == nil && prepTasks[$0.id] == nil }).min(by: { $0.added < $1.added }) {
            begin(next.id, fresh: false)
        }
    }

    /// Gets a link (resolving the torrent if needed) and starts the transfer; carries on from resume data when there is some.
    private func begin(_ id: String, fresh: Bool) {
        guard let item = store.item(id) else { return }
        store.update(id) { $0.state = .downloading; $0.error = nil }
        publish()
        if !fresh, let data = try? Data(contentsOf: resumeFile(id)), let session {
            try? FileManager.default.removeItem(at: resumeFile(id))
            let t = session.downloadTask(withResumeData: data)
            t.taskDescription = Self.describe(id: id, fileName: item.fileName ?? Downloads.fileName(title: item.title, episode: item.episode, source: item.source, url: nil))
            tasks[id] = t
            t.resume()
            return
        }
        prepTasks[id] = Task { [weak self] in
            guard let self else { return }
            do {
                let url = try await self.link(for: item)
                guard !Task.isCancelled, let session = self.session else { return }
                var req = URLRequest(url: url)
                for (k, v) in item.source.headers { req.setValue(v, forHTTPHeaderField: k) }
                req.allowsCellularAccess = !item.wifiOnly
                let name = Downloads.fileName(title: item.title, episode: item.episode, source: item.source, url: url)
                self.store.update(id) { $0.fileName = name }
                let t = session.downloadTask(with: req)
                t.taskDescription = Self.describe(id: id, fileName: name)
                self.tasks[id] = t
                self.prepTasks[id] = nil
                self.preparing[id] = nil
                t.resume()
                self.publish()
            } catch {
                self.prepTasks[id] = nil
                self.preparing[id] = nil
                if Task.isCancelled || error is CancellationError { return }
                self.store.update(id) { $0.state = .failed; $0.error = "Couldn't get the file: \(error.localizedDescription) Tap to try again." }
                self.publish()
                self.startNext()
            }
        }
    }

    /// The address to download: a torrent goes through the debrid service; an add-on's debrid link is used as it is
    /// (the add-on forwards to a fresh file link each time it's asked).
    private func link(for item: DownloadItem) async throws -> URL {
        let id = item.id
        if let u = item.source.url, let url = URL(string: u) { return url }
        guard let hash = item.source.infoHash, let app else { throw DownloadError.noSource }
        guard let svc = app.service(for: item.source.debrid) ?? app.torrentService else { throw DownloadError.noDebrid }
        preparing[id] = "\(svc.name): getting the file…"
        let link = try await svc.resolve(infoHash: hash, fileIdx: item.source.fileIdx, filename: item.source.filename,
                                         episode: item.episode.map { ($0.season, $0.number) },
                                         want: item.episode == nil ? StreamMatch.expected(title: item.title, episode: false) : nil) { [weak self] p in
            Task { @MainActor in
                switch p {
                case .adding: self?.preparing[id] = "\(svc.name): adding…"
                case .downloading(let state, let pct): self?.preparing[id] = "\(svc.name): \(state) \(pct)%"
                }
            }
        }
        guard let url = URL(string: link) else { throw DownloadError.noSource }
        return url
    }

    // ---------- Reports from the session (main actor) ----------

    fileprivate func progressed(_ id: String, done: Int64, total: Int64) {
        guard store.item(id) != nil else { return }
        // Keep the list lively without writing the file on every packet.
        let now = Date()
        if let last = lastPublish[id], now.timeIntervalSince(last) < 0.5 { return }
        lastPublish[id] = now
        store.update(id) { $0.bytesDone = done; if total > 0 { $0.bytesTotal = total }; $0.state = .downloading }
        publish()
    }

    fileprivate func finished(_ id: String, fileName: String, bytes: Int64) {
        tasks[id] = nil
        store.update(id) { $0.state = .done; $0.fileName = fileName; $0.bytesDone = bytes; $0.bytesTotal = max($0.bytesTotal, bytes); $0.error = nil }
        publish()
        if let d = store.item(id) { DownloadNotice.post(id: id, Downloads.notice(name: d.displayName, finished: true)) }
        startNext()
    }

    /// The server answered with an error page instead of the file.
    fileprivate func refused(_ id: String, status: Int) {
        tasks[id] = nil
        try? FileManager.default.removeItem(at: resumeFile(id))
        if Downloads.needsFreshLink(status: status), !relinked.contains(id) {
            // The link expired: one fresh link, from the start of the file.
            relinked.insert(id)
            begin(id, fresh: true)
            return
        }
        store.update(id) { $0.state = .failed; $0.error = "The server refused the file (\(status)). Tap to try again." }
        publish()
        if let d = store.item(id) { DownloadNotice.post(id: id, Downloads.notice(name: d.displayName, finished: false)) }
        startNext()
    }

    fileprivate func stopped(_ id: String, error: Error, resumeData: Data?) {
        tasks[id] = nil
        let ns = error as NSError
        // Pause and delete cancel on purpose; they've already updated the list.
        if ns.domain == NSURLErrorDomain && ns.code == NSURLErrorCancelled { return }
        if let resumeData { saveResume(id, resumeData) }
        store.update(id) { $0.state = .failed; $0.error = "Stopped: \(error.localizedDescription) Tap to carry on." }
        publish()
        if let d = store.item(id) { DownloadNotice.post(id: id, Downloads.notice(name: d.displayName, finished: false)) }
        startNext()
    }

    fileprivate func backgroundEventsDone() {
        Self.backgroundCompletion?()
        Self.backgroundCompletion = nil
    }

    // ---------- Helpers ----------

    private func publish() { items = store.items }

    private func resumeFile(_ id: String) -> URL {
        resumeFolder.appendingPathComponent(id.replacingOccurrences(of: ":", with: "_") + ".resume")
    }

    private func saveResume(_ id: String, _ data: Data) { try? data.write(to: resumeFile(id), options: .atomic) }

    /// The task remembers which download it is and the file's name, so a finished transfer can be put away even
    /// when iOS relaunched the app just for that.
    nonisolated static func describe(id: String, fileName: String) -> String { "\(id)\n\(fileName)" }

    nonisolated static func parse(_ s: String?) -> (id: String, fileName: String)? {
        guard let parts = s?.split(separator: "\n", maxSplits: 1), parts.count == 2 else { return nil }
        return (String(parts[0]), String(parts[1]))
    }

    enum DownloadError: LocalizedError {
        case noSource, noDebrid
        var errorDescription: String? {
            switch self {
            case .noSource: return "The source has no file to download."
            case .noDebrid: return "Connect a debrid service in Settings to download torrents."
            }
        }
    }
}

extension DownloadManager: URLSessionDownloadDelegate {
    nonisolated func urlSession(_ session: URLSession, downloadTask: URLSessionDownloadTask, didWriteData bytesWritten: Int64,
                                totalBytesWritten: Int64, totalBytesExpectedToWrite: Int64) {
        guard let id = Self.parse(downloadTask.taskDescription)?.id else { return }
        Task { @MainActor in self.progressed(id, done: totalBytesWritten, total: totalBytesExpectedToWrite) }
    }

    /// The file must be moved before this returns (iOS deletes it right after).
    nonisolated func urlSession(_ session: URLSession, downloadTask: URLSessionDownloadTask, didFinishDownloadingTo location: URL) {
        guard let d = Self.parse(downloadTask.taskDescription) else { return }
        let status = (downloadTask.response as? HTTPURLResponse)?.statusCode ?? 200
        guard (200..<300).contains(status) else {
            try? FileManager.default.removeItem(at: location)
            Task { @MainActor in self.refused(d.id, status: status) }
            return
        }
        let dest = folder.appendingPathComponent(d.fileName)
        try? FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)
        try? FileManager.default.removeItem(at: dest)
        do {
            try FileManager.default.moveItem(at: location, to: dest)
            let bytes = (try? dest.resourceValues(forKeys: [.fileSizeKey]).fileSize).map { Int64($0) } ?? 0
            Task { @MainActor in self.finished(d.id, fileName: d.fileName, bytes: bytes) }
        } catch {
            Task { @MainActor in self.stopped(d.id, error: error, resumeData: nil) }
        }
    }

    nonisolated func urlSession(_ session: URLSession, task: URLSessionTask, didCompleteWithError error: Error?) {
        guard let error, let id = Self.parse(task.taskDescription)?.id else { return }
        let data = (error as NSError).userInfo[NSURLSessionDownloadTaskResumeData] as? Data
        Task { @MainActor in self.stopped(id, error: error, resumeData: data) }
    }

    nonisolated func urlSessionDidFinishEvents(forBackgroundURLSession session: URLSession) {
        Task { @MainActor in self.backgroundEventsDone() }
    }
}

#if canImport(UIKit)
/// Lets iOS hand the app the finished background transfers after it was closed.
final class DipashAppDelegate: NSObject, UIApplicationDelegate {
    func application(_ application: UIApplication, handleEventsForBackgroundURLSession identifier: String,
                     completionHandler: @escaping () -> Void) {
        if identifier == DownloadManager.sessionId { DownloadManager.backgroundCompletion = completionHandler }
    }
}
#endif

/// A notice when a download finishes or stops while Dipash isn't on screen (iPhone and iPad; Apple TV has no such
/// notices). iOS asks for permission once, when the user first starts a download; saying no only means no notices.
/// No progress notice: iOS has no ongoing notification like Android's, and the Library shows progress.
@MainActor
enum DownloadNotice {
    static func ask() {
        #if os(iOS)
        UNUserNotificationCenter.current().requestAuthorization(options: [.alert, .sound]) { _, _ in }
        #endif
    }

    static func post(id: String, _ text: (title: String, body: String)) {
        #if os(iOS)
        guard UIApplication.shared.applicationState != .active else { return }
        let c = UNMutableNotificationContent()
        c.title = text.title
        c.body = text.body
        c.sound = .default
        UNUserNotificationCenter.current().add(UNNotificationRequest(identifier: "download-\(id)", content: c, trigger: nil)) { _ in }
        #endif
    }
}

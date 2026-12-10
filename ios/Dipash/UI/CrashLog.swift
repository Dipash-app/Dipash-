import Foundation
import Darwin

/// Records why the app last closed unexpectedly, on this device only (nothing is sent anywhere). On a crash the
/// signal handler writes the last step the app noted (`note`) and the stack, as image + offset lines that can be
/// matched to the build's symbols. The next launch moves it to `last` for Settings → Last crash.
enum CrashLog {
    private static let dir = FileManager.default.urls(for: .cachesDirectory, in: .userDomainMask)[0]
    private static var pending: URL { dir.appendingPathComponent("crash-pending.txt") }
    private static var lastFile: URL { dir.appendingPathComponent("crash-last.txt") }
    nonisolated(unsafe) private static var fd: Int32 = -1
    /// The current step, kept in fixed memory the signal handler can read.
    nonisolated(unsafe) private static let crumb: UnsafeMutablePointer<CChar> = {
        let p = UnsafeMutablePointer<CChar>.allocate(capacity: 512); p.initialize(repeating: 0, count: 512); return p
    }()
    nonisolated(unsafe) private static var installed = false
    /// True on the first launch after a crash (say so once).
    nonisolated(unsafe) private(set) static var crashedLastTime = false

    /// What the last crash recorded, if the app crashed since the report was cleared.
    static var last: String? {
        guard let s = try? String(contentsOf: lastFile, encoding: .utf8), !s.isEmpty else { return nil }
        return s
    }

    static func clear() { try? FileManager.default.removeItem(at: lastFile) }

    /// Call once, first thing at launch.
    static func install() {
        guard !installed else { return }
        installed = true
        let fm = FileManager.default
        if let d = try? Data(contentsOf: pending), !d.isEmpty {
            try? fm.removeItem(at: lastFile)
            try? fm.moveItem(at: pending, to: lastFile)
            crashedLastTime = true
        }
        fd = open(pending.path, O_WRONLY | O_CREAT | O_TRUNC, 0o644)
        guard fd >= 0 else { return }
        for s in [SIGABRT, SIGSEGV, SIGBUS, SIGILL, SIGTRAP, SIGFPE] { signal(s, CrashLog.handler) }
        NSSetUncaughtExceptionHandler { e in
            let text = "Exception: \(e.name.rawValue): \(e.reason ?? "")\n" + e.callStackSymbols.joined(separator: "\n") + "\n"
            CrashLog.write(text)
        }
        note("Opened Dipash " + (Bundle.main.object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String ?? ""))
    }

    /// The step the app is on ("Player: opening the stream"). Cheap; call before anything risky.
    static func note(_ step: String) {
        let stamp = ISO8601DateFormatter().string(from: Date())
        let line = "\(stamp) \(step)".utf8CString.prefix(511)
        line.withUnsafeBufferPointer { b in
            crumb.update(from: b.baseAddress!, count: b.count)
            crumb[b.count] = 0
        }
    }

    private static func write(_ s: String) {
        guard fd >= 0 else { return }
        s.utf8CString.withUnsafeBufferPointer { b in _ = Darwin.write(fd, b.baseAddress, max(0, b.count - 1)) }
    }

    private static let handler: @convention(c) (Int32) -> Void = { sig in
        let f = CrashLog.fd
        if f >= 0 {
            // No allocation here: the crash may have happened inside the allocator.
            var digits: (CChar, CChar, CChar) = (CChar(48 + sig / 10 % 10), CChar(48 + sig % 10), 10)
            _ = Darwin.write(f, "Signal ", 7)
            withUnsafeBytes(of: &digits) { b in _ = Darwin.write(f, b.baseAddress, 3) }
            _ = Darwin.write(f, "Last step: ", 11)
            _ = Darwin.write(f, CrashLog.crumb, strlen(CrashLog.crumb))
            _ = Darwin.write(f, "\n", 1)
            var frames = [UnsafeMutableRawPointer?](repeating: nil, count: 64)
            let n = backtrace(&frames, 64)
            backtrace_symbols_fd(&frames, n, f)
            fsync(f)
        }
        signal(sig, SIG_DFL)
        raise(sig)
    }
}

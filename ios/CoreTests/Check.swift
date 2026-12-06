import Foundation

enum Tally {
    nonisolated(unsafe) static var failures = 0
    nonisolated(unsafe) static var count = 0
}

func check(_ ok: Bool, _ what: String, file: String = #file, line: Int = #line) {
    Tally.count += 1
    if !ok { Tally.failures += 1; print("FAIL \(what) (\((file as NSString).lastPathComponent):\(line))") }
}

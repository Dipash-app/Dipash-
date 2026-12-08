import Foundation

/// Seeking with a TV remote: each press moves by the seek step; keep pressing (or hold) and the steps grow, so a
/// long jump doesn't take thirty presses. A pause of more than `resetMs` starts again at one step.
struct RemoteScrub {
    static let resetMs: Int64 = 700
    private(set) var streak = 0
    private var lastAt: Int64 = -1_000_000
    private var lastForward = true

    /// The jump for a press at `nowMs` (milliseconds on any steady clock), signed.
    mutating func press(forward: Bool, stepMs: Int64, nowMs: Int64) -> Int64 {
        if nowMs - lastAt > RemoteScrub.resetMs || forward != lastForward { streak = 0 }
        streak += 1
        lastAt = nowMs
        lastForward = forward
        let jump = stepMs * RemoteScrub.multiplier(streak)
        return forward ? jump : -jump
    }

    /// 1× for the first three presses, then 3×, then 6× (10 s steps become 30 s, then 1 minute).
    static func multiplier(_ streak: Int) -> Int64 {
        streak <= 3 ? 1 : (streak <= 8 ? 3 : 6)
    }
}

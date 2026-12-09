import Foundation

/// The small lines at the lower centre while a video starts. Each step is a real state, never a timer:
/// add-ons are being asked (looking), a stream is chosen and VLC is opening it (connecting), VLC has opened it
/// and knows its tracks but no picture yet (rolling). Gone once the picture shows. Same wording on Android.
enum StartStep: Equatable {
    case looking, connecting, rolling

    enum Kind { case movie, episode, video }

    /// The step for the player's state now; nil when there is a picture, a failure, or nothing starting.
    static func now(finding: Bool, playerOpen: Bool, opened: Bool, picture: Bool, failed: Bool) -> StartStep? {
        if failed || picture { return nil }
        if playerOpen { return opened ? .rolling : .connecting }
        return finding ? .looking : nil
    }

    func text(_ kind: Kind) -> String {
        switch self {
        case .looking: return "Hunting for sources…"
        case .connecting: return "Got one · warming it up"
        case .rolling:
            switch kind {
            case .movie: return "Here we go · rolling the movie"
            case .episode: return "Here we go · starting the episode"
            case .video: return "Here we go"
            }
        }
    }

    static func kind(type: TitleType?, episode: Bool) -> Kind {
        if episode { return .episode }
        return type == .movie ? .movie : .video
    }
}

/// When the rating's lines come in, one after another (the rating first, then each warning).
enum Stagger {
    static let stepMs = 180
    static func delay(_ index: Int, reduceMotion: Bool) -> Double {
        reduceMotion ? 0 : Double(max(0, index) * stepMs) / 1000
    }
}

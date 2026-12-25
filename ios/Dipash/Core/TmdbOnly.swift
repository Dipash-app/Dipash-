import Foundation

/// Titles only TMDB knows (no IMDb id, "tmdb:movie:603"): basic details for the page, as Android's Tmdb.details does,
/// so a ready-made TMDB row or a person's credit never dead-ends. Streams are still looked up by the add-ons the
/// usual way; most need an IMDb id, so the page says so when none could be found.
extension Tmdb {
    func details(_ type: TitleType, tmdbId: Int) async throws -> TitleDetails {
        let root = try await query("\(type == .movie ? "movie" : "tv")/\(tmdbId)", ["append_to_response": "videos"])
        guard let d = Tmdb.parseOnlyDetails(root, type) else { throw DipashError.message("Title not found") }
        return d
    }

    /// TMDB's answer → the page's details: the title (kept under its "tmdb:" id), running time and the official trailer.
    static func parseOnlyDetails(_ root: JSONObject, _ type: TitleType) -> TitleDetails? {
        guard var t = parseTitle(root, type) else { return nil }
        if let id = root.int("id") { t.id = tmdbTitleId(type, id) }
        let minutes = root.int("runtime") ?? (root["episode_run_time"] as? [Any])?.compactMap { ($0 as? NSNumber)?.intValue }.first
        let trailer = (root.obj("videos") ?? [:]).objs("results").first {
            $0.str("site") == "YouTube" && $0.str("type") == "Trailer" && ($0.bool("official") ?? false)
        }?.str("key")
        return TitleDetails(title: t, runtime: minutes.flatMap { $0 > 0 ? "\($0) min" : nil }, trailerYoutubeId: trailer)
    }
}

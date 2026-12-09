import Foundation

/// The order of people in a title's rows. Anyone without a photo goes to the end (owner). In the crew row, the
/// director (the job "Director" exactly, not "Director of Photography") leads the people with photos. Cast is
/// never reordered by role: a character can be called "First Assistant Director". Otherwise TMDB's order is kept.
enum PeopleOrder {
    static func rank(role: String?, hasPhoto: Bool, crew: Bool) -> Int {
        guard hasPhoto else { return 2 }
        return crew && isDirector(role) ? 0 : 1
    }

    /// Jobs are joined with " · " when one person has several ("Director · Writer").
    static func isDirector(_ role: String?) -> Bool {
        (role ?? "").components(separatedBy: " · ").contains { $0.trimmingCharacters(in: .whitespaces) == "Director" }
    }

    static func sorted<T>(_ list: [T], crew: Bool, role: (T) -> String?, hasPhoto: (T) -> Bool) -> [T] {
        list.enumerated().sorted { a, b in
            (rank(role: role(a.element), hasPhoto: hasPhoto(a.element), crew: crew), a.offset)
                < (rank(role: role(b.element), hasPhoto: hasPhoto(b.element), crew: crew), b.offset)
        }.map(\.element)
    }
}

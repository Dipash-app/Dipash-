import Foundation

/// Owner: a saved Insidious scene replayed in another Insidious film. Sequels are spotted, the saved file is found
/// again by its release name, and a file of another length is noticed.
func runMomentFileTests() {
    func s(_ file: String?, _ desc: String = "") -> AddonStream { AddonStream(addonName: "Comet", name: "Comet 1080p", description: desc, filename: file) }
    let insidious = StreamMatch.Expected(name: "Insidious", year: nil, imdbId: "tt1591095", movie: true)
    check(StreamMatch.mismatch(s("Insidious.Chapter.2.2013.1080p.BluRay.x264.mkv"), insidious) == "Probably a sequel", "Chapter 2 is a sequel")
    check(StreamMatch.mismatch(s("Insidious 3 (2015) 1080p.mkv"), insidious) == "Probably a sequel", "a number after the name")
    check(StreamMatch.mismatch(s("Insidious.II.1080p.mkv"), insidious) == "Probably a sequel", "a roman numeral")
    check(StreamMatch.mismatch(s("Insidious.2010.1080p.BluRay.x264.mkv"), insidious) == nil, "the film itself")
    check(StreamMatch.mismatch(s("Insidious.1080p.WEB.mkv"), insidious) == nil, "resolution isn't a number word")
    check(StreamMatch.mismatch(s("Insidious.Chapter.2.2013.1080p.mkv"), StreamMatch.Expected(name: "Insidious: Chapter 2", year: 2013, imdbId: nil, movie: true)) == nil, "the sequel for the sequel")
    check(StreamMatch.mismatch(s("Insidious.2.mkv"), StreamMatch.Expected(name: "Insidious", year: nil, imdbId: nil, movie: false)) == nil, "series aren't judged so")

    let rel = "Insidious.2010.1080p.BluRay.x264-SPARKS.mkv"
    check(MomentFile.same(s("insidious 2010 1080p bluray x264 sparks mkv"), rel), "same release, other separators")
    check(MomentFile.same(s(nil, "Insidious.2010.1080p.BluRay.x264-SPARKS.mkv\n💾 8 GB"), rel), "release in the description's first line")
    check(!MomentFile.same(s("Insidious.Chapter.2.2013.1080p.mkv"), rel), "another file")
    check(!MomentFile.same(s("abc"), "abc"), "too short to trust")

    check(MomentFile.differenceMinutes(expectedMs: 0, actualMs: 6_000_000) == nil, "older moments: no length")
    check(MomentFile.differenceMinutes(expectedMs: 6_180_000, actualMs: 6_240_000) == nil, "a minute apart: the same film")
    check(MomentFile.differenceMinutes(expectedMs: 6_180_000, actualMs: 6_180_000 - 17 * 60_000) == 17, "17 minutes shorter")

    var m = Moment(key: "tt1591095", title: "Insidious", positionMs: 1000)
    m.release = rel; m.year = "2010"
    let back = Moment.from(m.json())
    check(back?.release == rel && back?.year == "2010", "moment keeps file and year")
    check(Moment.from(["id": "a", "key": "k", "positionMs": 5])?.release == "", "older moments load without them")
}

import Foundation

/// Cinema Journal pages (iPhone): the title page's pull quote, episode lines and the Discover gallery rows.
func runJournalPagesTests() {
    let story = "After her father's death, a lighthouse keeper's daughter returns to the island she left at sixteen. In the walls she finds letters."
    let s = JournalText.split(story)
    check(s.quote == "After her father's death, a lighthouse keeper's daughter returns to the island she left at sixteen.", "pull quote is the first sentence")
    check(s.rest == "In the walls she finds letters.", "the rest follows")
    let dr = JournalText.split("Dr. Who travels. Then, much later on, something else happens to him there. And more.")
    check(dr.quote == "Dr. Who travels. Then, much later on, something else happens to him there.", "a stop under 30 characters doesn't end the quote")
    check(dr.rest == "And more.", "rest after the first long-enough stop")
    let one = JournalText.split("  Just one sentence with no second part at all.  ")
    check(one.quote == "Just one sentence with no second part at all." && one.rest.isEmpty, "one sentence: all quote, trimmed")
    let long = String(repeating: "word ", count: 60) + "end. Second sentence here."
    check(JournalText.split(long).rest.isEmpty, "a first sentence over 240 characters keeps the whole text")
    let quoted = JournalText.split("He said it was over, and it was “the end of everything.” Then it began again.")
    check(quoted.quote.hasSuffix("everything.”") && quoted.rest == "Then it began again.", "closing quote mark stays with the sentence")
    check(JournalText.split("").quote.isEmpty, "empty story")

    check(JournalText.galleryRows(count: 0).isEmpty, "no items, no rows")
    check(JournalText.galleryRows(count: 6) == [[0], [1, 2], [3, 4, 5]], "one, two, three")
    check(JournalText.galleryRows(count: 8) == [[0], [1, 2], [3, 4, 5], [6], [7]], "pattern repeats")
    check(JournalText.galleryRows(count: 3) == [[0], [1, 2]], "short list")
    check(JournalText.galleryRows(count: 5) == [[0], [1, 2], [3, 4]], "only the last row is short")
    check(JournalText.galleryRows(count: 40).flatMap { $0 } == Array(0..<40), "every item once, in order")
    check(JournalText.galleryWidth(row: 0) == 1 && JournalText.galleryWidth(row: 2) == 3 && JournalText.galleryWidth(row: 4) == 2, "row widths")

    check(JournalText.featureKicker(series: false) == "THE FEATURE PRESENTATION" && JournalText.featureKicker(series: true) == "THE FEATURE SERIES", "kickers")
    check(JournalText.episodeLine(number: 3, released: "2019-05-01", watched: true) == "EPISODE 3 · 2019-05-01 · WATCHED", "episode line")
    check(JournalText.episodeLine(number: 1, released: "", watched: false) == "EPISODE 1", "episode line without a date")
    check(JournalText.matches(1) == "1 match" && JournalText.matches(4) == "4 matches", "match counts")
}

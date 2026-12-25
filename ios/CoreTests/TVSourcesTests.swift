import Foundation

/// Apple TV catch-up, batch 3: Sources (the stream filters line in the TV source list, the Smaller file rows shared by
/// the iPhone and TV tools). Sample data is made up.
func runTVSourcesTests() {
    func s(_ name: String, _ desc: String, addon: String = "Torrentio") -> AddonStream {
        AddonStream(addonName: addon, name: name, description: desc, url: "https://x/\(desc.count)")
    }
    func group(_ streams: [AddonStream], loading: Bool = false) -> AddonStreams {
        AddonStreams(addonUrl: "https://t/manifest.json", addonName: "Torrentio", loading: loading, streams: streams)
    }

    // ---------- "Your stream filters hide every source found" ----------
    let cam = s("Torrentio\n1080p", "Film.2024.HDCAM.x264 1.4 GB")
    let good = s("Torrentio\n1080p", "Film.2024.1080p.BluRay 6 GB")
    let action = AddonStream(addonName: "Torrentio", name: "Sync library", description: "Sync your account library", url: "https://c")
    let f = StreamFilter(hide: ["HDCAM"])
    let onlyCam = [group([cam, action])]
    let applied = f.apply(onlyCam, title: "Film")
    check(StreamList.filtersHideAll(shown: applied.groups, all: onlyCam), "filters hide all: only an action left")
    check(!StreamList.filtersHideAll(shown: f.apply([group([cam, good])], title: "Film").groups, all: [group([cam, good])]),
          "filters hide all: a playable source is left")
    let searching = onlyCam + [group([], loading: true)]
    check(!StreamList.filtersHideAll(shown: f.apply(searching, title: "Film").groups, all: searching),
          "filters hide all: not said while an add-on is still searching")
    check(StreamList.filteredLine(hidden: applied.hidden, all: true, showing: false).hasPrefix("Your stream filters hide every source found (1)"),
          "filtered line: every source, with the count")
    check(StreamList.filteredLine(hidden: 3, all: false, showing: true) == "Showing 3 sources your filters hide", "filtered line: shown")

    // ---------- Smaller file rows ----------
    check(LighterFile.toolsLine([]) == nil, "Smaller file: no row with nothing to offer")
    let a = LighterFile.Option(stream: s("Torrentio\n720p", "Film.2024.720p.WEB 1.4 GB"), info: s("Torrentio\n720p", "Film.2024.720p.WEB 1.4 GB").info,
                               gb: 1.4, sameLanguage: true)
    let b = LighterFile.Option(stream: s("Torrentio\n1080p", "Film.2024.1080p.WEB 2.6 GB"), info: s("Torrentio\n1080p", "Film.2024.1080p.WEB 2.6 GB").info,
                               gb: 2.6, sameLanguage: true)
    check(LighterFile.toolsLine([b, a]) == "2 lighter · from 1.4 GB", "Smaller file: count and the lightest size \(LighterFile.toolsLine([b, a]) ?? "nil")")
    check(LighterFile.toolsLine([b]) == "1 lighter · from 2.6 GB", "Smaller file: one")
    let row = LighterFile.rowTitle(a)
    check(row.hasPrefix(a.label) && row.contains("Torrentio"), "Smaller file row: label then the rest \(row)")
    let bare = LighterFile.Option(stream: AddonStream(addonName: "", name: "x", description: "y", url: "https://z"), info: StreamInfo.parse(name: "", description: ""),
                                  gb: 1, sameLanguage: true)
    check(!LighterFile.rowTitle(bare).hasSuffix(" · "), "Smaller file row: no trailing separator \(LighterFile.rowTitle(bare))")
}

import Foundation

/// Every user setting, stored as one small JSON file. Missing keys fall back to the defaults, so older files keep working.
struct AppSettings: Codable, Equatable {
    // Appearance
    var safeStory = false
    var carouselAutoSlide = true
    /// The look: Light, Dark, Black or Auto, with a palette kept for each of dark and light (Android's `Look`).
    var look = Look() { didSet { theme = look.legacy() } }
    /// The nearest of the older four (Obsidian, Midnight, Lumiere, System), kept in step with `look` and still written
    /// to settings.json, so an older build reading the file finds the nearest theme. Change the look, not this.
    private(set) var theme = ThemeMode.obsidian
    /// Android's names (Signature, Rose, … Graphite).
    var accent = AccentChoice.signature
    /// Cinema Journal design (iPhone only; Android phones the same). Kept on this device only: not in backups,
    /// setup transfer or sync (Portable lists its keys one by one and leaves these out).
    var journal = false
    var journalPalette = JournalPalette.ink
    /// Silent trailer on title pages (iPhone and iPad; Android phones the same): Off, Wi-Fi only (default) or Always.
    /// Kept on this device only, like the Journal: Portable lists its keys one by one and leaves this out.
    var silentTrailer = SilentTrailerMode.defaultMode
    /// Organise Home rows (HomeLayout JSON, Android's shape). Travels in backups and Send my setup as "homeRows", never
    /// in the sync file (Portable lists settings keys one by one and leaves this out).
    var homeRows = ""
    // Streaming
    var oneTap = true
    /// The user's hard rule is never over 10 GB; this can only make it stricter.
    var maxSizeGb = 10.0
    /// One-tap order as "TB:1080p" steps; empty means the default order (StreamPicker.defaultOrder).
    var oneTapOrder: [String] = []
    var oneTapRemux = false
    var oneTap4K = false
    var oneTapWebOnRd = false
    /// Stream filters (Android 2.13.14): words to hide, words to put first, the largest file in GB (nil: any size).
    /// Kept on this device only, as on Android: Portable lists settings keys one by one and leaves these out, so
    /// backups, Send my setup and the sync file never carry or overwrite them.
    var streamFilterHide: [String] = []
    var streamFilterPrefer: [String] = []
    var streamFilterMaxGb: Double? = nil
    var streamFilter: StreamFilter {
        get { StreamFilter(hide: streamFilterHide, prefer: streamFilterPrefer, maxGb: streamFilterMaxGb) }
        set { streamFilterHide = newValue.hide; streamFilterPrefer = newValue.prefer; streamFilterMaxGb = newValue.maxGb }
    }
    // Language
    var preferredAudio = "en"
    var fallbackAudio = ""
    var subtitleLanguage = "en"
    var subtitlesAuto = false
    // Subtitles
    var subSize = SubSize.normal
    var subColor = SubColor.white
    var subBox = SubBox.off
    var subBold = false
    var subFont = SubFont.sans
    var subEdge = SubEdge.shadow
    var subPosition = SubPosition.low
    /// Picture colour (Tools → Colour), kept for every video; stays on this device, as on Android.
    var color = ColorAdjust()
    // Sound
    var boost = 0
    var nightMode = false
    var dialogueFocus = false
    var headphoneSurround = false
    var rememberTracks = true
    // Player
    var seekStep = 10
    var doubleTapSeek = true
    var resume = true
    var autoplayNext = true
    var largeBuffer = false
    // Player (batch 3, Android's PlayerPrefs / AudioPrefs). `autoplayNext` above is no longer used:
    // the countdown is `nextCountdown`, off by default like Android.
    var nextCountdown = false
    var swipeSeek = true
    var holdBoost = true
    var brightnessVolume = true
    var pinchZoom = true
    var twoFingerPause = true
    var threeFingerSubtitles = true
    var swipeDown = SwipeDownAction.off
    var controlMode = ControlMode.cinema
    var immersive = false
    var statsOverlay = false
    /// The current time in the player's top bar.
    var showClock = false
    /// What the time right of the timeline shows (time left, total, when it ends).
    var timeLabel = TimeLabel.remaining
    var rememberSpeed = true
    var speedPresets: [Double] = []
    var pictureMode = PictureMode.fit
    var resumeOnHeadphones = true
    var assistant = true
    /// Batch G: "Who's who on screen" (slide, ring or off). Android's `whoCards`.
    var whoCards = WhoCards.slide
    var eqPreset = EqPreset.flat
    var bass = 0
    /// Remembered per film or series / per file: speed, subtitle delay (ms) and Time Machine bookmarks (ms).
    var showSpeed: [String: Double] = [:]
    var subDelayShow: [String: Int] = [:]
    var subDelayFile: [String: Int] = [:]
    var bookmarks: [String: [Int64]] = [:]
    // Network
    var dns = DnsChoice.openDns
    // Downloads: only over Wi-Fi (on by default, so a film never uses mobile data unless you say so).
    var downloadWifiOnly = true
    // Devices (Dipash Connect): listen for paired devices while the app is open.
    var connectOn = false
    // Discover: streaming-service region ("" = the phone's country). Android's `watchRegion`.
    var watchRegion = ""
    // Debrid service for torrents when several are connected: "tb", "rd", "ad", "pm" ("" = TorBox first). Android's `preferredDebrid`.
    var preferredDebrid = ""
    // Remembered per film or series (by IMDb id): audio language code and subtitle language code ("off" for none).
    var showAudio: [String: String] = [:]
    var showSubtitle: [String: String] = [:]

    static let sizeChoices: [Double] = [5, 8, 10]
    static let seekChoices = [5, 10, 15, 30]
    static let boostChoices = [0, 25, 50, 100]

    var effectiveMaxGb: Double { min(10, max(1, maxSizeGb)) }

    /// The stream filters' size nearest to an older one-tap limit, never larger (nil: no limit needed).
    static func migratedMaxGb(_ old: Double) -> Double? {
        guard old < 10 else { return nil }
        return StreamFilter.sizes.compactMap { $0 }.filter { $0 <= old }.max() ?? 2
    }

    init() {}

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        let d = AppSettings()
        func v<T: Decodable>(_ k: CodingKeys, _ def: T) -> T { (try? c.decodeIfPresent(T.self, forKey: k)) ?? def }
        safeStory = v(.safeStory, d.safeStory)
        carouselAutoSlide = v(.carouselAutoSlide, d.carouselAutoSlide)
        let oldTheme = ThemeMode.parse((try? c.decodeIfPresent(String.self, forKey: .theme)) ?? nil)
        // Files from before the look have only "theme": it becomes the look (Android's fromLegacy).
        look = Look.decode((try? c.decodeIfPresent(String.self, forKey: .look)) ?? nil) ?? Look.fromLegacy(oldTheme)
        theme = look.legacy()
        accent = AccentChoice.parse((try? c.decodeIfPresent(String.self, forKey: .accent)) ?? nil)
        journal = v(.journal, d.journal)
        journalPalette = JournalPalette.parse((try? c.decodeIfPresent(String.self, forKey: .journalPalette)) ?? nil)
        silentTrailer = SilentTrailerMode.parse((try? c.decodeIfPresent(String.self, forKey: .silentTrailer)) ?? nil)
        homeRows = v(.homeRows, d.homeRows)
        oneTap = v(.oneTap, d.oneTap)
        maxSizeGb = v(.maxSizeGb, d.maxSizeGb)
        oneTapOrder = v(.oneTapOrder, d.oneTapOrder)
        oneTapRemux = v(.oneTapRemux, d.oneTapRemux)
        oneTap4K = v(.oneTap4K, d.oneTap4K)
        oneTapWebOnRd = v(.oneTapWebOnRd, d.oneTapWebOnRd)
        streamFilterHide = StreamFilter.parseWords(v(.streamFilterHide, d.streamFilterHide).joined(separator: ","))
        streamFilterPrefer = StreamFilter.parseWords(v(.streamFilterPrefer, d.streamFilterPrefer).joined(separator: ","))
        let savedMax: Double? = (try? c.decodeIfPresent(Double.self, forKey: .streamFilterMaxGb)) ?? nil
        streamFilterMaxGb = savedMax.flatMap { $0 > 0 ? $0 : nil }
        // The older one-tap-only "Largest file" (5 or 8 GB) becomes the stream filters' largest file, once: the nearest
        // choice that isn't larger (5 → 4 GB, 8 → 8 GB). One-tap's own rule stays "never over 10 GB".
        if maxSizeGb < 10, !c.contains(.streamFilterMaxGb) {
            streamFilterMaxGb = AppSettings.migratedMaxGb(maxSizeGb)
            maxSizeGb = 10
        }
        downloadWifiOnly = v(.downloadWifiOnly, d.downloadWifiOnly)
        preferredAudio = v(.preferredAudio, d.preferredAudio)
        fallbackAudio = v(.fallbackAudio, d.fallbackAudio)
        subtitleLanguage = v(.subtitleLanguage, d.subtitleLanguage)
        subtitlesAuto = v(.subtitlesAuto, d.subtitlesAuto)
        subSize = v(.subSize, d.subSize)
        subColor = v(.subColor, d.subColor)
        subBox = v(.subBox, d.subBox)
        subBold = v(.subBold, d.subBold)
        subFont = v(.subFont, d.subFont)
        subEdge = v(.subEdge, d.subEdge)
        subPosition = v(.subPosition, d.subPosition)
        color = v(.color, d.color)
        boost = v(.boost, d.boost)
        nightMode = v(.nightMode, d.nightMode)
        dialogueFocus = v(.dialogueFocus, d.dialogueFocus)
        headphoneSurround = v(.headphoneSurround, d.headphoneSurround)
        rememberTracks = v(.rememberTracks, d.rememberTracks)
        seekStep = v(.seekStep, d.seekStep)
        doubleTapSeek = v(.doubleTapSeek, d.doubleTapSeek)
        resume = v(.resume, d.resume)
        autoplayNext = v(.autoplayNext, d.autoplayNext)
        largeBuffer = v(.largeBuffer, d.largeBuffer)
        nextCountdown = v(.nextCountdown, d.nextCountdown)
        swipeSeek = v(.swipeSeek, d.swipeSeek)
        holdBoost = v(.holdBoost, d.holdBoost)
        brightnessVolume = v(.brightnessVolume, d.brightnessVolume)
        pinchZoom = v(.pinchZoom, d.pinchZoom)
        twoFingerPause = v(.twoFingerPause, d.twoFingerPause)
        threeFingerSubtitles = v(.threeFingerSubtitles, d.threeFingerSubtitles)
        swipeDown = v(.swipeDown, d.swipeDown)
        controlMode = v(.controlMode, d.controlMode)
        immersive = v(.immersive, d.immersive)
        statsOverlay = v(.statsOverlay, d.statsOverlay)
        showClock = v(.showClock, d.showClock)
        timeLabel = v(.timeLabel, d.timeLabel)
        rememberSpeed = v(.rememberSpeed, d.rememberSpeed)
        speedPresets = SpeedPresets.clean(v(.speedPresets, d.speedPresets))
        pictureMode = v(.pictureMode, d.pictureMode)
        resumeOnHeadphones = v(.resumeOnHeadphones, d.resumeOnHeadphones)
        assistant = v(.assistant, d.assistant)
        whoCards = v(.whoCards, d.whoCards)
        eqPreset = v(.eqPreset, d.eqPreset)
        bass = v(.bass, d.bass)
        showSpeed = v(.showSpeed, d.showSpeed)
        subDelayShow = v(.subDelayShow, d.subDelayShow)
        subDelayFile = v(.subDelayFile, d.subDelayFile)
        bookmarks = v(.bookmarks, d.bookmarks)
        dns = v(.dns, d.dns)
        connectOn = v(.connectOn, d.connectOn)
        watchRegion = v(.watchRegion, d.watchRegion)
        preferredDebrid = v(.preferredDebrid, d.preferredDebrid)
        showAudio = v(.showAudio, d.showAudio)
        showSubtitle = v(.showSubtitle, d.showSubtitle)
    }

    static func load(_ file: URL) -> AppSettings {
        guard let data = try? Data(contentsOf: file), let s = try? JSONDecoder().decode(AppSettings.self, from: data) else { return AppSettings() }
        return s
    }

    func save(_ file: URL) {
        if let d = try? JSONEncoder().encode(self) { try? d.write(to: file, options: .atomic) }
    }

    /// Options for VLC's player: subtitle look, night mode and buffer. Applied when the player is created.
    var vlcOptions: [String] {
        var o = [
            "--freetype-rel-fontsize=\(subSize.vlcValue)",
            "--freetype-color=\(subColor.rgb)",
            "--freetype-background-opacity=\(subBox.opacity)",
            "--freetype-background-color=0",
            subBold ? "--freetype-bold" : "--no-freetype-bold",
            "--freetype-font=\(subFont.family)",
            "--freetype-outline-thickness=\(subEdge.outline)",
            "--freetype-shadow-opacity=\(subEdge.shadow)",
            "--sub-margin=\(subPosition.margin)",
        ]
        // VLC chains audio filters with ":"; the compressor evens out loud and quiet, the headphone filter
        // places 5.1/7.1 channels around you in headphones.
        let filters = [nightMode ? "compressor" : nil, headphoneSurround ? "headphone" : nil].compactMap { $0 }
        if !filters.isEmpty { o.append("--audio-filter=\(filters.joined(separator: ":"))") }
        return o
    }

    var networkCachingMs: Int { largeBuffer ? 8_000 : 1_000 }
}

/// Which encrypted DNS (DNS over HTTPS) the app asks for names. The same choices as Dipash for Android.
enum DnsChoice: String, Codable, CaseIterable, Identifiable {
    case openDns = "OpenDns", cloudflare = "Cloudflare", google = "Google", system = "System"
    var id: String { rawValue }
    var label: String {
        switch self { case .openDns: return "OpenDNS"; case .cloudflare: return "Cloudflare"; case .google: return "Google"; case .system: return "Phone's own" }
    }
    var line: String {
        switch self {
        case .openDns: return "Cisco's OpenDNS, encrypted"
        case .cloudflare: return "Cloudflare 1.1.1.1, encrypted"
        case .google: return "Google Public DNS, encrypted"
        case .system: return "Whatever your Wi-Fi or carrier uses"
        }
    }
    /// The DNS-over-HTTPS address, or nil for the phone's own.
    var url: String? {
        switch self {
        case .openDns: return "https://doh.opendns.com/dns-query"
        case .cloudflare: return "https://cloudflare-dns.com/dns-query"
        case .google: return "https://dns.google/dns-query"
        case .system: return nil
        }
    }
    /// Fixed addresses of the resolver itself, so finding it needs no plain DNS.
    var servers: [String] {
        switch self {
        case .openDns: return ["146.112.41.2", "2620:119:fc::2"]
        case .cloudflare: return ["1.1.1.1", "1.0.0.1", "2606:4700:4700::1111"]
        case .google: return ["8.8.8.8", "8.8.4.4", "2001:4860:4860::8888"]
        case .system: return []
        }
    }
}

enum SubFont: String, Codable, CaseIterable, Identifiable {
    case sans, rounded, serif, narrow
    var id: String { rawValue }
    var label: String { self == .narrow ? "Narrow" : rawValue.capitalized }
    /// iOS font families VLC draws with.
    var family: String {
        switch self { case .sans: return "Helvetica Neue"; case .rounded: return "Arial Rounded MT Bold"; case .serif: return "Georgia"; case .narrow: return "Avenir Next Condensed" }
    }
    /// Android's name for the same choice.
    var android: String { switch self { case .sans: return "Sans"; case .rounded: return "Rounded"; case .serif: return "Serif"; case .narrow: return "Condensed" } }
}

/// The edge around subtitle letters. (The box behind them is its own setting.)
enum SubEdge: String, Codable, CaseIterable, Identifiable {
    case shadow, outline, none
    var id: String { rawValue }
    var label: String { rawValue.capitalized }
    var outline: Int { switch self { case .shadow: return 2; case .outline: return 6; case .none: return 0 } }
    var shadow: Int { switch self { case .shadow: return 200; case .outline: return 0; case .none: return 0 } }
    var android: String { label }
}

/// How high subtitles sit above the bottom of the picture.
enum SubPosition: String, Codable, CaseIterable, Identifiable {
    case low, raised, high
    var id: String { rawValue }
    var label: String { switch self { case .low: return "Bottom"; case .raised: return "A little higher"; case .high: return "Higher" } }
    var margin: Int { switch self { case .low: return 0; case .raised: return 60; case .high: return 140 } }
}

enum SubSize: String, Codable, CaseIterable, Identifiable {
    case small, normal, large, huge
    var id: String { rawValue }
    var label: String { rawValue.capitalized }
    /// VLC divides the picture height by this: smaller is bigger text.
    var vlcValue: Int { switch self { case .small: return 20; case .normal: return 16; case .large: return 12; case .huge: return 9 } }
    var previewPoints: Double { switch self { case .small: return 15; case .normal: return 18; case .large: return 23; case .huge: return 29 } }
}

enum SubColor: String, Codable, CaseIterable, Identifiable {
    case white, yellow, cream, cyan, green
    var id: String { rawValue }
    var label: String { rawValue.capitalized }
    /// The same colours as Android (green is iPhone-only and is never sent to Android).
    var rgb: Int {
        switch self {
        case .white: return 0xFFFFFF
        case .yellow: return 0xFFE14D
        case .cream: return 0xF3E6C8
        case .cyan: return 0x8FE3F0
        case .green: return 0x9CFF8A
        }
    }
}

enum SubBox: String, Codable, CaseIterable, Identifiable {
    case off, light, dark
    var id: String { rawValue }
    var label: String { switch self { case .off: return "Off"; case .light: return "Light"; case .dark: return "Dark" } }
    var opacity: Int { switch self { case .off: return 0; case .light: return 110; case .dark: return 200 } }
}

/// Language codes, names and how VLC tends to name tracks ("English", "eng", "Hindi - [hin]").
struct Language: Hashable { let code: String; let name: String; let alt: [String] }

enum Languages {
    static let all: [Language] = [
        Language(code: "en", name: "English", alt: ["eng"]), Language(code: "hi", name: "Hindi", alt: ["hin"]), Language(code: "ta", name: "Tamil", alt: ["tam"]), Language(code: "te", name: "Telugu", alt: ["tel"]),
        Language(code: "ml", name: "Malayalam", alt: ["mal"]), Language(code: "kn", name: "Kannada", alt: ["kan"]), Language(code: "bn", name: "Bengali", alt: ["ben", "bangla"]), Language(code: "mr", name: "Marathi", alt: ["mar"]),
        Language(code: "pa", name: "Punjabi", alt: ["pan"]), Language(code: "ur", name: "Urdu", alt: ["urd"]), Language(code: "es", name: "Spanish", alt: ["spa", "español", "castellano"]),
        Language(code: "fr", name: "French", alt: ["fre", "fra", "français"]), Language(code: "de", name: "German", alt: ["ger", "deu", "deutsch"]), Language(code: "it", name: "Italian", alt: ["ita"]),
        Language(code: "pt", name: "Portuguese", alt: ["por"]), Language(code: "ru", name: "Russian", alt: ["rus"]), Language(code: "ja", name: "Japanese", alt: ["jpn"]), Language(code: "ko", name: "Korean", alt: ["kor"]),
        Language(code: "zh", name: "Chinese", alt: ["chi", "zho", "mandarin", "cantonese"]), Language(code: "ar", name: "Arabic", alt: ["ara"]),
    ]

    static func name(_ code: String) -> String { all.first { $0.code == code }?.name ?? code }

    /// Whether a track called `trackName` is in language `code`.
    static func matches(_ trackName: String, _ code: String) -> Bool {
        guard let l = all.first(where: { $0.code == code }) else { return false }
        let words = trackName.lowercased().components(separatedBy: CharacterSet.alphanumerics.inverted).filter { !$0.isEmpty }
        let keys = [l.name.lowercased()] + l.alt
        return words.contains { keys.contains($0) } || words.contains(code)
    }

    /// The language of a track, if its name says.
    static func of(_ trackName: String) -> String? { all.first { matches(trackName, $0.code) }?.code }

    /// The track to start with: the remembered language, then the preferred one, then the dubbed fallback.
    static func pick(_ tracks: [(id: Int32, name: String)], wanted: [String]) -> Int32? {
        for code in wanted where !code.isEmpty {
            if let t = tracks.first(where: { matches($0.name, code) }) { return t.id }
        }
        return nil
    }
}

extension DnsChoice {
    /// The resolvers tried in turn when the chosen one doesn't answer: the chosen one, then the other encrypted
    /// ones (Cloudflare, Google, OpenDNS); empty for the phone's own. Only after all of them fail does the app use
    /// the phone's own DNS.
    var tryOrder: [DnsChoice] {
        self == .system ? [] : [self] + [DnsChoice.cloudflare, .google, .openDns].filter { $0 != self }
    }
}

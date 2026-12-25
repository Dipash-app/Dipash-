import SwiftUI

/// The player's side panel on Apple TV: Audio, Subtitles and Cinema Tools, the same pages as the iPhone's
/// ToolsPanel (PlayerModel's `panel` stack, so `model.back()` and `model.closePanel()` work as on iPhone).
/// No sliders on tvOS: a value row changes with left and right on the remote, and a click puts it back to normal.
/// Menu goes back a page, then closes the panel (TVPlayerScreen's onExitCommand calls `model.back()`).
struct TVCinemaPanel: View {
    @ObservedObject var model: PlayerModel
    @ObservedObject var vlc: VLCController
    let page: ToolPage
    @FocusState private var top: Bool

    var body: some View {
        // Batch G: a see-through strip on the right, 30 % of the screen (at least 520), so the film stays in view.
        GeometryReader { geo in
            HStack(spacing: 0) {
                Spacer(minLength: 0)
                VStack(alignment: .leading, spacing: 0) {
                    header
                    List { content }
                        .id(page)
                        .defaultFocus($top, true)
                }
                .frame(width: max(520, geo.size.width * 0.30))
                .frame(maxHeight: .infinity)
                .background {
                    let shape = UnevenRoundedRectangle(topLeadingRadius: 36, bottomLeadingRadius: 36, style: .continuous)
                    ZStack {
                        shape.fill(.ultraThinMaterial)
                        shape.fill(Color.black.opacity(0.45))
                    }
                }
            }
        }
        .ignoresSafeArea()
        .onAppear { focusTop() }
        .onChange(of: page) { _, _ in focusTop() }
        // Smaller file: the "Getting the file…" row goes when the link comes (or doesn't); the next row takes the remote.
        .onChange(of: model.switching) { _, _ in if page == .smaller { focusTop() } }
    }

    /// The first row of each page takes the remote (after the page's rows exist).
    private func focusTop() {
        top = false
        DispatchQueue.main.async { top = true }
    }

    private var header: some View {
        VStack(alignment: .leading, spacing: 6) {
            HStack(alignment: .firstTextBaseline) {
                Text(title).font(.title3.bold())
                Spacer()
                Text(model.panel.count > 1 ? "Menu: back" : "Menu: close").font(.caption2).foregroundStyle(.secondary)
            }
            if let h = headline { Text(h).font(.title2.monospacedDigit()).foregroundStyle(Theme.gold) }
        }
        .padding(.horizontal, 40).padding(.top, 60).padding(.bottom, 10)
    }

    private var title: String {
        if case .person(let id) = page { return model.person(id)?.name ?? "Person" }
        return page.title
    }

    /// The value the page is about, large under its title.
    private var headline: String? {
        switch page {
        case .speed: return PlayerSpeed.label(model.speed)
        case .subtitleTiming: return model.subDelayMs == 0 ? "In sync" : PlayerMath.delayLabel(model.subDelayMs)
        case .ab: return model.ab.a == nil ? nil : abSummary
        case .sleep: return model.sleep.choice == nil ? nil : sleepSummary
        case .colour: return model.settings.color.summary
        default: return nil
        }
    }

    // ---------- Pages ----------

    @ViewBuilder private var content: some View {
        switch page {
        case .tools: toolsPage
        case .speed: speedPage
        case .picture: picturePage
        case .colour: colourPage
        case .sound: soundPage
        case .audio: audioPage
        case .subtitles: subtitlesPage
        case .subtitleTiming: timingPage
        case .chapters: chaptersPage
        case .sleep: sleepPage
        case .ab: abPage
        case .timeMachine: timeMachinePage
        case .findLine: TVFindLinePage(model: model, lines: model.lines, focus: $top)
        case .onlineSubtitles: onlinePage
        case .people: peoplePage
        case .person(let id): personPage(id)
        case .info: infoPage
        case .smaller: smallerPage
        default: note("This page is on iPhone only.")
        }
    }

    @ViewBuilder private var toolsPage: some View {
        Section("Picture and sound") {
            nav("Speed", PlayerSpeed.label(model.speed), icon: "speedometer", .speed, first: true)
            nav("Picture", model.picture.label, icon: "aspectratio", .picture)
            nav("Sound", soundSummary, icon: "slider.vertical.3", .sound)
            nav("Colour", model.settings.color.summary, icon: "circle.lefthalf.filled", .colour)
            nav("Subtitles", model.settings.subSize.label + " · " + (model.subDelayMs == 0 ? "in sync" : PlayerMath.delayLabel(model.subDelayMs)),
                icon: "captions.bubble", .subtitles)
            // Only when there is something to offer (no empty row), as on iPhone and Android.
            if let line = LighterFile.toolsLine(model.lighter) {
                nav("Smaller file", line, icon: "arrow.down.right.and.arrow.up.left", .smaller)
            }
            if model.canSwitch {
                action("Choose another source", "Carries on from here", icon: "list.bullet.rectangle") { model.chooseAnotherSource() }
            }
        }
        Section("Find your place") {
            if model.hasCast { nav("Who's in this", nil, icon: "person.2", .people) }
            nav("Time Machine", model.bookmarks.isEmpty ? nil : "\(model.bookmarks.count) bookmark\(model.bookmarks.count == 1 ? "" : "s")",
                icon: "clock.arrow.circlepath", .timeMachine)
            if !model.markers.chapters.isEmpty {
                nav("Chapters", model.chapterTitle(at: vlc.timeMs) ?? "\(model.markers.chapters.count)", icon: "list.bullet", .chapters)
            }
            action("Repeat last line", nil, icon: "gobackward") { model.closePanel(); model.repeatLine() }
            nav("Find a line", nil, icon: "text.magnifyingglass", .findLine)
            nav("A-B repeat", abSummary, icon: "repeat", .ab)
        }
        Section("Viewing") {
            nav("Sleep timer", sleepSummary, icon: "moon.zzz", .sleep)
            if model.hasCast {
                stepper("Who's who", model.settings.whoCards.label) { d in
                    model.setWhoCards(RemoteStep.pick(model.settings.whoCards, d, in: WhoCards.allCases))
                } reset: { model.setWhoCards(.slide) }
            }
            if let e = model.nextEpisode {
                action("Next episode", e.label, icon: "forward.end") { model.closePanel(); model.startNext() }
            }
        }
        Section("Expert") {
            nav("Playback info", nil, icon: "chart.bar.xaxis", .info)
        }
    }

    private var soundSummary: String {
        let parts = [model.eqPreset != .flat ? model.eqPreset.label : nil, model.dialogue ? "Dialogue" : nil,
                     model.settings.boost > 0 ? "Boost" : nil, model.bass > 0 ? "Bass" : nil].compactMap { $0 }
        if parts.isEmpty { return "Standard" }
        return parts.prefix(2).joined(separator: " · ") + (parts.count > 2 ? " +\(parts.count - 2)" : "")
    }

    private var abSummary: String {
        guard let a = model.ab.a else { return "Off" }
        guard let b = model.ab.b else { return "A \(PlayerMath.clock(a))" }
        return "\(PlayerMath.clock(a)) – \(PlayerMath.clock(b))"
    }

    private var sleepSummary: String {
        switch model.sleep.choice {
        case nil: return "Off"
        case .endOfVideo: return "End of video"
        case .atCredits: return "At the credits" + (model.sleepRemaining.map { " · \(SleepTimer.clock($0)) left" } ?? "")
        case .minutes: return model.sleepRemaining.map { "\(SleepTimer.clock($0)) left" } ?? "On"
        }
    }

    // Speed: fine steps with left/right, the presets, and your own speeds.
    @ViewBuilder private var speedPage: some View {
        Section {
            stepper("Speed", PlayerSpeed.label(model.speed), first: true) { model.setSpeed(RemoteStep.speed(model.speed, $0)) } reset: { model.setSpeed(1) }
        } footer: { Text("Left and right: 0.05 at a time. Click: normal speed.") }
        let mine = model.settings.speedPresets
        let all = Array(Set(PlayerSpeed.presets + mine)).sorted()
        Section("Speeds") {
            ForEach(all, id: \.self) { s in
                choice(PlayerSpeed.label(s), mine.contains(where: { PlayerSpeed.same($0, s) }) ? "One of your speeds" : nil, selected: PlayerSpeed.same(s, model.speed)) { model.setSpeed(s) }
            }
        }
        Section {
            if SpeedPresets.has(mine, model.speed) {
                action("Remove \(PlayerSpeed.label(model.speed)) from your speeds", nil) { model.removeSpeedPreset() }
            } else if SpeedPresets.add(mine, model.speed) != nil {
                action("Save \(PlayerSpeed.label(model.speed)) as one of your speeds", "Up to \(SpeedPresets.maxCount)") { model.saveSpeedPreset() }
            }
        } footer: {
            Text(model.settings.rememberSpeed ? "Kept for \(model.heading). The pitch stays natural." : "This video only (Settings → Player → Remember speed).")
        }
    }

    @ViewBuilder private var picturePage: some View {
        let modes = RemoteStep.pictureModes(current: model.picture)
        ForEach(modes) { m in
            choice(m.label, m.line, selected: m == model.picture, first: m == modes.first) { model.setPicture(m) }
        }
    }

    @ViewBuilder private var colourPage: some View {
        let c = model.settings.color
        Section {
            toggle("Colour", "Brightness, contrast and saturation", c.on, first: true) { on in var n = c; n.on = on; model.setColor(n) }
            if c.on {
                stepper("Brightness", RemoteStep.signed(c.brightness)) { d in var n = c; n.brightness = RemoteStep.int(c.brightness, by: 5 * d, in: -50...50); model.setColor(n) }
                    reset: { var n = c; n.brightness = 0; model.setColor(n) }
                stepper("Contrast", RemoteStep.signed(c.contrast)) { d in var n = c; n.contrast = RemoteStep.int(c.contrast, by: 5 * d, in: -50...50); model.setColor(n) }
                    reset: { var n = c; n.contrast = 0; model.setColor(n) }
                stepper("Saturation", RemoteStep.signed(c.saturation)) { d in var n = c; n.saturation = RemoteStep.int(c.saturation, by: 5 * d, in: -50...50); model.setColor(n) }
                    reset: { var n = c; n.saturation = 0; model.setColor(n) }
                if !c.neutral {
                    action("Reset", nil, icon: "arrow.counterclockwise") { var n = c; n.brightness = 0; n.contrast = 0; n.saturation = 0; model.setColor(n) }
                }
            }
        } footer: {
            Text("Kept for every video. Uses more power while it changes the picture, so it's off by default and does nothing when left at 0. HDR and Dolby Vision may look flatter with it on.")
        }
    }

    @ViewBuilder private var soundPage: some View {
        Section {
            toggle("Dialogue Focus", "Voices lifted over music and effects", model.dialogue, first: true) { model.setDialogue($0) }
        }
        Section {
            ForEach(EqPreset.allCases) { p in choice(p.label, p.line, selected: p == model.eqPreset) { model.setEq(p) } }
            stepper("Bass", RemoteStep.bassLabel(model.bass)) { model.setBass(RemoteStep.int(model.bass, by: 5 * $0, in: 0...100)) } reset: { model.setBass(0) }
        } header: { Text("Equaliser") }
        Section("Loudness boost") {
            stepper("Boost", RemoteStep.boostLabel(model.settings.boost)) {
                model.setBoost(RemoteStep.pick(model.settings.boost, $0, in: AppSettings.boostChoices))
            } reset: { model.setBoost(0) }
        }
        Section {
            stepper("Sound", RemoteStep.audioDelayLabel(model.audioDelayMs)) { model.changeAudioDelay(100 * $0) } reset: { model.changeAudioDelay(nil) }
            action("Half a second earlier", nil) { model.changeAudioDelay(-500) }
            action("Half a second later", nil) { model.changeAudioDelay(500) }
        } header: { Text("Audio timing") } footer: { Text("Left and right: 0.1 s at a time. Click: back in sync.") }
        Section {
            toggle("Night mode", "Loud scenes softer, whispers clearer", model.settings.nightMode) { model.setNightMode($0) }
            if model.soundPending {
                action("Apply now", "Reopens the video at this moment (about a second)", icon: "arrow.clockwise") { model.applySoundNow() }
            }
        } header: { Text("Night mode") } footer: {
            Text("Night mode is set when the video opens, so a change here applies when it reopens (or from the next video).")
        }
    }

    @ViewBuilder private var audioPage: some View {
        let tracks = vlc.audioTracks.filter { $0.id >= 0 }
        Section("Track") {
            if tracks.isEmpty { note("No other audio in this file") }
            ForEach(tracks) { t in
                choice(t.name, nil, selected: t.id == vlc.currentAudio, first: t.id == tracks.first?.id) { model.pickAudio(t.id); model.closePanel() }
            }
        }
        Section {
            nav("Sound and timing", soundSummary + (model.audioDelayMs == 0 ? "" : " · " + PlayerMath.delayLabel(model.audioDelayMs)),
                icon: "slider.vertical.3", .sound, first: tracks.isEmpty)
        } footer: { if model.settings.rememberTracks { Text("Your choice is kept for \(model.heading).") } }
    }

    @ViewBuilder private var subtitlesPage: some View {
        let tracks = vlc.subtitleTracks.filter { $0.id >= 0 }
        let shown = tracks.filter { model.showAllSubLanguages || $0.id == vlc.currentSubtitle || SubtitleLanguages.preferred($0.name, model.subtitleLanguages) }
        Section {
            action("Repeat last line", nil, icon: "gobackward", first: true) { model.closePanel(); model.repeatLine() }
        }
        Section("Track") {
            choice("Off", nil, selected: vlc.currentSubtitle < 0) { model.pickSubtitle(-1); model.closePanel() }
            ForEach(shown) { t in
                choice(t.name, nil, selected: t.id == vlc.currentSubtitle) { model.pickSubtitle(t.id); model.closePanel() }
            }
            if shown.count < tracks.count {
                action("Other languages", "\(tracks.count - shown.count) more", icon: "captions.bubble") { model.showAllSubLanguages = true }
            }
        }
        onlineSection
        if SubtitleQuery.from(key: model.item.target.key) != nil {
            Section("Add") {
                // A fresh search shown full screen (TVSubtitleSearchView, shown by TVPlayerScreen).
                action("Search again", "A new search of your subtitle add-ons, in a full-screen list", icon: "magnifyingglass") {
                    model.closePanel(); model.findSubs = true
                }
            }
        }
        Section {
            stepper("Size", model.settings.subSize.label) { model.setSubSize(RemoteStep.pick(model.settings.subSize, $0, in: SubSize.allCases)) } reset: { model.setSubSize(.normal) }
            stepper("Timing", model.subDelayMs == 0 ? "In sync" : PlayerMath.delayLabel(model.subDelayMs)) { model.changeDelay(100 * $0) } reset: { model.changeDelay(nil) }
            nav("More timing", "Sync by ear, this video only", icon: "timer", .subtitleTiming)
        } header: { Text("Size and timing") } footer: {
            Text("Size changes at once. Timing: left shows subtitles earlier, right later, 0.1 s at a time; click puts them back in sync.")
        }
    }

    @ViewBuilder private var timingPage: some View {
        let ms = model.subDelayMs
        Section {
            stepper("Timing", ms == 0 ? "In sync" : PlayerMath.delayLabel(ms), first: true) { model.changeDelay(100 * $0) } reset: { model.changeDelay(nil) }
            action("1 s earlier", nil) { model.changeDelay(-1000) }
            action("1 s later", nil) { model.changeDelay(1000) }
        } footer: { Text(ms > 0 ? "Subtitles appear later" : ms < 0 ? "Subtitles appear earlier" : "In sync with the file") }
        Section {
            action("Dialogue starts", model.syncByEar.speechMs.map { "Marked at \(PlayerMath.clock($0))" } ?? "Click when you hear the line", icon: "waveform") { model.syncSpeech() }
            action("Subtitle appears", model.syncByEar.subtitleMs.map { "Marked at \(PlayerMath.clock($0))" } ?? "Click when its text shows", icon: "captions.bubble") { model.syncSubtitle() }
        } header: { Text("Sync by ear") } footer: { Text("Let it play. Click each one the moment it happens, for the same line, in either order.") }
        Section("Applies to") {
            choice(model.item.target.episode != nil ? "The whole series" : "This title", "Every video of \(model.heading)", selected: !model.delayForFile) { model.setDelayScope(file: false) }
            choice("This video only", "For one file that's out of step", selected: model.delayForFile) { model.setDelayScope(file: true) }
        }
        Section { action("Reset to the file's timing", nil, icon: "arrow.counterclockwise") { model.changeDelay(nil) } }
    }

    @ViewBuilder private var chaptersPage: some View {
        let now = vlc.timeMs
        let current = model.markers.chapters.last { $0.startMs <= now }
        ForEach(Array(model.markers.chapters.enumerated()), id: \.offset) { i, c in
            choice(c.title.isEmpty ? "Chapter \(i + 1)" : c.title, PlayerMath.clock(c.startMs), selected: c == current, first: i == 0) {
                model.jump(to: c.startMs)
                model.closePanel()
            }
        }
    }

    @ViewBuilder private var sleepPage: some View {
        choice("Off", nil, selected: model.sleep.choice == nil, first: true) { model.setSleep(nil) }
        let creditsAhead = model.creditsStart.map { $0 > vlc.timeMs + 60_000 } ?? false
        ForEach(SleepTimer.choices.filter { $0 != .atCredits || creditsAhead || model.sleep.choice == $0 }, id: \.self) { c in
            choice(c.label, sleepLine(c), selected: model.sleep.choice == c) { model.setSleep(c) }
        }
        note("The sound fades over the last 30 seconds, then the video pauses and your place is saved.")
    }

    private func sleepLine(_ c: SleepTimer.Choice) -> String? {
        switch c {
        case .endOfVideo: return "Stops when this video ends"
        case .atCredits: return model.creditsStart.map { "At \(PlayerMath.clock($0))" + (model.markers.segments.contains { $0.kind == .credits } ? "" : ", estimated") }
        case .minutes: return nil
        }
    }

    @ViewBuilder private var abPage: some View {
        action("Set A here", PlayerMath.clock(vlc.timeMs), first: true) { model.setA() }
        // B starts the repeat and closes the panel (PlayerModel.setB), as on iPhone.
        action("Set B here", PlayerMath.clock(vlc.timeMs)) { model.setB() }
        if model.ab.a != nil { action("Clear", nil, icon: "xmark") { model.clearAb() } }
        note("Plays the part between A and B over and over: for a scene, a song or a line you want to catch.")
    }

    @ViewBuilder private var timeMachinePage: some View {
        let steps = WatchTrail.steps.compactMap { s in model.trail.ago(s.ms).map { (s.label, $0) } }
        Section("Back in what you watched") {
            if steps.isEmpty { note("After half a minute of watching, you can go back to where you were, however much you've jumped since.") }
            ForEach(Array(steps.enumerated()), id: \.offset) { i, s in
                action(s.0, PlayerMath.clock(s.1), icon: "clock.arrow.circlepath", first: i == 0) { model.jump(to: s.1); model.closePanel() }
            }
        }
        Section("Bookmarks") {
            action("Save this moment", PlayerMath.clock(vlc.timeMs), icon: "bookmark", first: steps.isEmpty) { model.saveMoment() }
            ForEach(model.bookmarks, id: \.self) { b in
                action(PlayerMath.clock(b), model.chapterTitle(at: b), icon: "bookmark.fill") { model.jump(to: b); model.closePanel() }
            }
            if !model.bookmarks.isEmpty { action("Clear bookmarks", nil) { model.clearBookmarks() } }
        }
        if let last = model.lastSessionMs {
            Section("Last time") {
                action("Where you stopped", PlayerMath.clock(last), icon: "clock.arrow.circlepath") { model.jump(to: last); model.closePanel() }
            }
        }
        if !model.history.positions.isEmpty {
            Section("Before your jumps") {
                ForEach(model.history.positions, id: \.self) { j in
                    action(PlayerMath.clock(j), model.chapterTitle(at: j), icon: "arrow.uturn.backward") { model.jump(to: j); model.closePanel() }
                }
            }
        }
    }

    /// Subtitles from the user's subtitle add-ons (and OpenSubtitles with their key), right in the panel: a few per
    /// preferred language, the rest behind "More". Nothing is downloaded until one is picked (Android onlineSection).
    @ViewBuilder private var onlineSection: some View {
        Section("Online") {
            if let found = model.online {
                if found.results.isEmpty {
                    note(SubtitleFinder.onTV(found.problem ?? SubtitleFinder.noSources))
                    if found.problem != SubtitleFinder.noSources && found.problem != SubtitleFinder.noImdb {
                        action("Ask again", nil, icon: "arrow.clockwise") { model.searchOnline() }
                    }
                } else {
                    let langs = model.onlineLanguages
                    let panel = SubtitleFinder.forPanel(found.results, languages: langs)
                    if panel.shown.isEmpty { note("None in your languages (\(langs.map { SubLang.name($0) }.joined(separator: ", "))).") }
                    ForEach(panel.shown) { r in onlineChoice(r) }
                    if panel.more > 0 { nav("More", "\(panel.more) more", icon: "captions.bubble", .onlineSubtitles) }
                }
            } else {
                busy("Asking your subtitle add-ons…")
            }
        }
    }

    @ViewBuilder private var onlinePage: some View {
        if let found = model.online {
            if found.results.isEmpty { note(SubtitleFinder.onTV(found.problem ?? SubtitleFinder.noSources)) }
            else {
                note("Made for the same release as this file comes first: those are usually in sync.")
                ForEach(Array(found.results.enumerated()), id: \.element.id) { i, r in onlineChoice(r, first: i == 0) }
            }
        } else {
            busy("Asking your subtitle add-ons…")
        }
    }

    private func onlineChoice(_ r: SubtitleResult, first: Bool = false) -> some View {
        let lang = SubLang.name(r.lang)
        let same = SubtitleFinder.releaseMatch(r.label, model.item.stream?.filename ?? model.item.line) >= 3
        let detail = model.onlineLoading == r.id ? "Loading…" : (r.label != lang ? r.label : nil)
        return choice("\(lang) · \(r.source)" + (same ? " · same release" : ""), detail, selected: model.onlineAdded == r.id, first: first) {
            if model.onlineLoading == nil { model.loadOnline(r) }
        }
    }

    /// Smaller file (Android 2.13.14): up to 3 lighter files of the same title, ready now; the film keeps playing while
    /// the chosen one's link is fetched, and stays if the new file doesn't start (PlayerModel.switchToLighter).
    @ViewBuilder private var smallerPage: some View {
        if let s = model.switching {
            // Takes the remote so the panel keeps it while the link is fetched.
            busy(s).focusable().modifier(TVFirstRow(on: true, focus: $top))
        } else if let p = model.switchProblem {
            note(p)
        } else if model.lighter.isEmpty {
            note("No lighter file of this \(model.titleKind) is ready right now.")
        } else {
            Section {
                ForEach(Array(model.lighter.enumerated()), id: \.offset) { i, opt in
                    action(LighterFile.rowTitle(opt), opt.languageNote, icon: "arrow.down.right.and.arrow.up.left", first: i == 0) {
                        model.switchToLighter(opt)
                    }
                }
            } header: {
                Text("Playing now: \(model.currentFileLabel). A lighter file of the same \(model.titleKind) starts where you are; this one keeps playing until it's ready, and stays if the new one doesn't start.")
                    .font(.caption).textCase(nil).foregroundStyle(.secondary).fixedSize(horizontal: false, vertical: true)
            }
        }
        if model.canSwitch && model.switching == nil {
            action("Choose another source", nil, icon: "list.bullet.rectangle", first: model.lighter.isEmpty || model.switchProblem != nil) {
                model.chooseAnotherSource()
            }
        }
    }

    /// Who's in this: the cast (with a TMDB key, character names and a page for each person).
    @ViewBuilder private var peoplePage: some View {
        if let list = model.cast {
            if list.isEmpty { note("No cast details for this title.") }
            else {
                Section(model.castIsEpisode ? "In this episode" : "Cast") {
                    ForEach(Array(list.enumerated()), id: \.offset) { i, p in
                        let opens = p.id > 0 && model.tmdbConnected
                        if opens {
                            Button { model.push(.person(p.id)) } label: { personRow(p, chevron: true) }
                                .modifier(TVFirstRow(on: i == 0, focus: $top))
                        } else {
                            // Not a button (nothing to open), but it takes the remote so a long cast scrolls.
                            personRow(p, chevron: false)
                                .focusable()
                                .modifier(TVFirstRow(on: i == 0, focus: $top))
                        }
                    }
                }
            }
        } else {
            busy("Loading the cast…")
        }
        if !model.tmdbConnected { note("Add your TMDB key in Settings for character names and filmographies.") }
    }

    private func personRow(_ p: Person, chevron: Bool) -> some View {
        HStack(spacing: 20) {
            Artwork(url: p.photo, fallback: p.name, requestWidth: 160, maxPixels: 200).frame(width: 64, height: 64).clipShape(Circle())
            VStack(alignment: .leading, spacing: 4) {
                Text(p.name).lineLimit(1)
                if let r = p.role, !r.isEmpty { Text(r).font(.caption).foregroundStyle(.secondary).lineLimit(1) }
            }
            Spacer(minLength: 0)
            if chevron { Image(systemName: "chevron.right").font(.caption).foregroundStyle(.secondary) }
        }
    }

    @ViewBuilder private func personPage(_ id: Int) -> some View {
        if let d = model.people[id] {
            Section {
                HStack(alignment: .top, spacing: 24) {
                    Artwork(url: d.person.photo, fallback: d.person.name, requestWidth: 300, maxPixels: 400)
                        .frame(width: 120, height: 170).clipShape(RoundedRectangle(cornerRadius: 14))
                    VStack(alignment: .leading, spacing: 6) {
                        if let p = model.person(id), let r = p.role, !r.isEmpty { Text("Plays \(r)").font(.callout) }
                        if let b = d.born { Text("Born \(b)").font(.callout) }
                        if let pl = d.place { Text(pl).font(.caption).foregroundStyle(.secondary) }
                        if let k = d.knownFor { Text(k).font(.caption).foregroundStyle(Theme.gold) }
                    }
                    Spacer(minLength: 0)
                }
                .focusable()
                .modifier(TVFirstRow(on: true, focus: $top))
                if let bio = d.biography, !bio.isEmpty {
                    Text(String(bio.prefix(420)) + (bio.count > 420 ? "…" : "")).font(.caption).foregroundStyle(.secondary)
                        .fixedSize(horizontal: false, vertical: true)
                        .focusable()
                }
            }
            if !d.credits.isEmpty {
                Section("Known for") {
                    ForEach(d.credits.prefix(10)) { t in stat(t.name, t.year ?? "") }
                }
            }
        } else {
            busy("Loading…")
        }
    }

    /// Playback info: how the start went, the picture, the sound and where the stream comes from (live).
    @ViewBuilder private var infoPage: some View {
        Section {
            toggle("Stats on screen", "A small live box in the corner", model.statsOverlay, first: true) { model.setStatsOverlay($0) }
        }
        ForEach(Array(model.infoRows().enumerated()), id: \.offset) { _, s in
            Section(s.section) {
                ForEach(Array(s.rows.enumerated()), id: \.offset) { _, r in stat(r.0, r.1) }
            }
        }
    }

    // ---------- Rows ----------

    /// A label and its value; takes the remote (without doing anything) so a long page scrolls.
    private func stat(_ label: String, _ value: String) -> some View {
        HStack(alignment: .firstTextBaseline, spacing: 20) {
            Text(label).foregroundStyle(.secondary)
            Spacer(minLength: 12)
            Text(value).multilineTextAlignment(.trailing).lineLimit(3)
        }
        .font(.callout)
        .focusable()
    }

    private func busy(_ text: String) -> some View {
        HStack(spacing: 20) { ProgressView(); Text(text).foregroundStyle(.secondary) }
    }

    private func note(_ text: String) -> some View {
        Text(text).font(.caption).foregroundStyle(.secondary).fixedSize(horizontal: false, vertical: true)
    }

    private func rowLabel(_ title: String, _ value: String?, icon: String?) -> some View {
        HStack(spacing: 20) {
            if let icon { Image(systemName: icon).foregroundStyle(Theme.gold).frame(width: 40) }
            VStack(alignment: .leading, spacing: 4) {
                Text(title).lineLimit(2)
                if let value, !value.isEmpty { Text(value).font(.caption).foregroundStyle(.secondary).lineLimit(2) }
            }
            Spacer(minLength: 0)
        }
    }

    /// Opens another page.
    private func nav(_ title: String, _ value: String?, icon: String? = nil, _ to: ToolPage, first: Bool = false) -> some View {
        Button { model.push(to) } label: {
            HStack {
                rowLabel(title, value, icon: icon)
                Image(systemName: "chevron.right").font(.caption).foregroundStyle(.secondary)
            }
        }
        .modifier(TVFirstRow(on: first, focus: $top))
    }

    private func action(_ title: String, _ value: String?, icon: String? = nil, first: Bool = false, _ run: @escaping () -> Void) -> some View {
        Button(action: run) { rowLabel(title, value, icon: icon) }
            .modifier(TVFirstRow(on: first, focus: $top))
    }

    private func choice(_ title: String, _ line: String?, selected: Bool, first: Bool = false, _ run: @escaping () -> Void) -> some View {
        Button(action: run) {
            HStack {
                rowLabel(title, line, icon: nil)
                if selected { Image(systemName: "checkmark").foregroundStyle(Theme.gold) }
            }
        }
        .modifier(TVFirstRow(on: first, focus: $top))
        .accessibilityAddTraits(selected ? .isSelected : [])
    }

    private func toggle(_ title: String, _ line: String?, _ on: Bool, first: Bool = false, _ set: @escaping (Bool) -> Void) -> some View {
        Toggle(isOn: Binding(get: { on }, set: set)) { rowLabel(title, line, icon: nil) }
            .modifier(TVFirstRow(on: first, focus: $top))
    }

    /// A value that steps with left (−1) and right (+1) on the remote; a click resets it.
    private func stepper(_ title: String, _ value: String, first: Bool = false, step: @escaping (Int) -> Void, reset: @escaping () -> Void) -> some View {
        Button(action: reset) {
            HStack(spacing: 16) {
                Text(title)
                Spacer(minLength: 0)
                Image(systemName: "chevron.left").font(.caption).foregroundStyle(.secondary)
                Text(value).monospacedDigit().foregroundStyle(Theme.gold).frame(minWidth: 150)
                Image(systemName: "chevron.right").font(.caption).foregroundStyle(.secondary)
            }
        }
        .onMoveCommand { d in
            switch d {
            case .left: step(-1)
            case .right: step(1)
            default: break
            }
        }
        .modifier(TVFirstRow(on: first, focus: $top))
        .accessibilityValue(value)
    }
}

/// Marks a page's first row, which takes the remote when the page opens.
private struct TVFirstRow: ViewModifier {
    let on: Bool
    var focus: FocusState<Bool>.Binding
    func body(content: Content) -> some View {
        if on { content.focused(focus) } else { content }
    }
}

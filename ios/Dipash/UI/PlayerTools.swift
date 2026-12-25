import SwiftUI

/// The player's own menus (Android's CinemaPanel): a see-through glass strip on the right over the video, which
/// stays visible, undimmed and playing beside it (Batch G). Landscape phones: min(380 pt, 34 % of the width);
/// iPad: min(420 pt, 34 %); a phone held upright: a sheet from the bottom, at most 45 % of the height. Pages stack
/// (Tools → Sound) with a back arrow; tapping the film, or swiping the strip right (the sheet down) by its title or
/// its edge, closes it.
struct ToolsPanel: View {
    @ObservedObject var model: PlayerModel
    @State private var drag: CGFloat = 0

    static let ink = Color(red: 0.945, green: 0.933, blue: 0.906)
    private var vlc: VLCController { model.vlc }
    private static let corner: CGFloat = 26

    var body: some View {
        GeometryReader { geo in
            if let page = model.panel.last {
                let pad = UIDevice.current.userInterfaceIdiom == .pad
                let sheet = !pad && geo.size.height > geo.size.width
                ZStack(alignment: sheet ? Alignment.bottom : Alignment.trailing) {
                    // The film stays as it is; a tap on it closes the panel.
                    Color.clear.contentShape(Rectangle()).ignoresSafeArea()
                        .onTapGesture { model.closePanel() }
                    if sheet {
                        VStack(spacing: 0) {
                            VStack(spacing: 0) {
                                Capsule().fill(Self.ink.opacity(0.35)).frame(width: 40, height: 5).padding(.top, 8)
                                header(page)
                            }
                            .contentShape(Rectangle())
                            .gesture(closeSwipe(down: true))
                            pages(page)
                        }
                        .frame(maxWidth: .infinity)
                        .frame(height: geo.size.height * 0.45, alignment: .top)
                        .background(glass(UnevenRoundedRectangle(topLeadingRadius: Self.corner, topTrailingRadius: Self.corner, style: .continuous)))
                        .offset(y: max(0, drag))
                        .transition(.move(edge: .bottom))
                    } else {
                        VStack(spacing: 0) {
                            header(page).contentShape(Rectangle()).gesture(closeSwipe(down: false))
                            pages(page)
                        }
                        .frame(width: min(pad ? 420 : 380, geo.size.width * 0.34))
                        .frame(maxHeight: .infinity)
                        // The strip's left edge also takes the swipe (the pages' sliders keep theirs).
                        .overlay(alignment: .leading) {
                            Color.clear.frame(width: 18).contentShape(Rectangle()).gesture(closeSwipe(down: false))
                        }
                        .background(glass(UnevenRoundedRectangle(topLeadingRadius: Self.corner, bottomLeadingRadius: Self.corner, style: .continuous)))
                        .offset(x: max(0, drag))
                        .transition(.move(edge: .trailing))
                    }
                }
                .foregroundStyle(Self.ink)
                .environment(\.colorScheme, .dark)
            }
        }
        .onChange(of: model.panel.isEmpty) { _, _ in drag = 0 }
    }

    private func pages(_ page: ToolPage) -> some View {
        ScrollView(showsIndicators: false) {
            VStack(alignment: .leading, spacing: 2) { content(page) }
                .padding(.horizontal, 8).padding(.bottom, 16)
        }
    }

    /// Dark glass: the thin material with 55 % black over it, full height, round on the inner side.
    private func glass<S: Shape>(_ shape: S) -> some View {
        ZStack {
            shape.fill(.ultraThinMaterial)
            shape.fill(Color.black.opacity(0.55))
            shape.stroke(Color.white.opacity(0.1), lineWidth: 1)
        }
        .ignoresSafeArea()
    }

    /// Follows the finger right (or down); far or fast enough closes the panel, otherwise it springs back.
    private func closeSwipe(down: Bool) -> some Gesture {
        DragGesture(minimumDistance: 12)
            .onChanged { v in
                let along = down ? v.translation.height : v.translation.width
                let across = down ? v.translation.width : v.translation.height
                if abs(along) > abs(across) { drag = max(0, along) }
            }
            .onEnded { v in
                let along = down ? v.predictedEndTranslation.height : v.predictedEndTranslation.width
                if along > 120 { model.closePanel() }
                withAnimation(.easeOut(duration: 0.2)) { drag = 0 }
            }
    }

    private func header(_ page: ToolPage) -> some View {
        HStack(spacing: 4) {
            Button { model.back() } label: {
                Image(systemName: model.panel.count > 1 ? "chevron.left" : "xmark").font(.system(size: 17, weight: .semibold))
                    .frame(width: 44, height: 44)
            }
            .accessibilityLabel(model.panel.count > 1 ? "Back" : "Close")
            Text(title(page)).font(Theme.display(21)).lineLimit(1)
            Spacer(minLength: 0)
        }
        .padding(.leading, 8).padding(.trailing, 16).padding(.top, 12).padding(.bottom, 6)
    }

    private func title(_ page: ToolPage) -> String {
        if case .person(let id) = page { return model.person(id)?.name ?? "Person" }
        return page.title
    }

    // ---------- Pages ----------

    @ViewBuilder private func content(_ page: ToolPage) -> some View {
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
        case .frames: framesPage
        case .timeMachine: timeMachinePage
        case .people: peoplePage
        case .person(let id): personPage(id)
        case .info: infoPage
        case .controls: controlsPage
        case .findLine: FindLinePage(model: model, lines: model.lines)
        case .askMovie: AskMovieHost(model: model)
        case .smaller: smallerPage
        case .onlineSubtitles: onlinePage
        }
    }

    @ViewBuilder private var toolsPage: some View {
        section("Picture and sound")
        row("Speed", PlayerSpeed.label(model.speed), icon: "speedometer") { model.push(.speed) }
        row("Picture", model.picture.label, icon: "aspectratio") { model.push(.picture) }
        row("Colour", model.settings.color.summary, icon: "circle.lefthalf.filled") { model.push(.colour) }
        row("Sound", soundSummary, icon: "slider.vertical.3") { model.push(.sound) }
        if let least = model.lighter.map(\.gb).min() {
            row("Smaller file", "\(model.lighter.count) lighter · from " + String(format: "%.1f GB", least), icon: "arrow.down.right.and.arrow.up.left") { model.push(.smaller) }
        }
        if model.canSwitch {
            row("Choose another source", "Carries on from here", icon: "list.bullet.rectangle", chevron: false) { model.chooseAnotherSource() }
        }
        section("Find your place")
        if model.hasCast { row("Who's in this", nil, icon: "person.2") { model.push(.people) } }
        row("Time Machine", model.bookmarks.isEmpty ? nil : "\(model.bookmarks.count) bookmark\(model.bookmarks.count == 1 ? "" : "s")", icon: "clock.arrow.circlepath") { model.push(.timeMachine) }
        if !model.markers.chapters.isEmpty {
            row("Chapters", model.chapterTitle(at: vlc.timeMs) ?? "\(model.markers.chapters.count)", icon: "list.bullet") { model.push(.chapters) }
        }
        row("Find a line", nil, icon: "text.magnifyingglass") { model.push(.findLine) }
        switch AskMovieRow.current {
        case .ready: row("Ask the Movie", nil, icon: "sparkles") { model.push(.askMovie) }
        case .blocked(let why): row("Ask the Movie", why, icon: "sparkles", chevron: false) {}.disabled(true).opacity(0.5)
        case .hidden: EmptyView()
        }
        row("A-B repeat", abSummary, icon: "repeat") { model.push(.ab) }
        row("Frame Explorer", nil, icon: "film") { model.push(.frames) }
        section("Viewing")
        row("Sleep timer", sleepSummary, icon: "moon.zzz") { model.push(.sleep) }
        if let e = model.nextEpisode {
            row("Next episode", e.label, icon: "forward.end", chevron: false) { model.closePanel(); model.startNext() }
        }
        if model.item.target.title.isImdb {
            row("Continue on another device", nil, icon: "rectangle.portrait.and.arrow.right", chevron: false) { model.closePanel(); model.moveTo = true }
        }
        #if canImport(GoogleCast)
        row("Cast to a TV", nil, icon: "tv", chevron: false) { model.closePanel(); model.castPicker = true }
        #endif
        toggle("Immersive Cinema Mode", "No title bar, controls hide sooner, no info notes", model.immersive) { on in model.updateSettings { $0.immersive = on } }
        toggle("Clock", "The current time at the top. Tap the time by the timeline for when the video ends", model.settings.showClock) { on in model.updateSettings { $0.showClock = on } }
        row("Controls", model.mode.label, icon: "square.grid.2x2") { model.push(.controls) }
        if model.hasCast {
            section("Who's who on screen")
            let whoAll = WhoCards.allCases
            chips(whoAll.map(\.label), selected: whoAll.firstIndex(of: model.settings.whoCards)) { model.setWhoCards(whoAll[$0]) }
            note(model.settings.whoCards.line + ". " + WhoCardsNote.text)
        }
        section("Expert")
        row("Playback info", nil, icon: "chart.bar.xaxis") { model.push(.info) }
        note("Gestures and the seek step are in Settings → Player.")
    }

    /// Smaller file (Android 2.13.14): up to 3 lighter files of the same title, ready now.
    @ViewBuilder private var smallerPage: some View {
        if let s = model.switching {
            HStack(spacing: 10) { ProgressView().tint(Self.ink); Text(s).font(.subheadline) }.padding(12)
        } else if let p = model.switchProblem {
            note(p)
        } else if model.lighter.isEmpty {
            note("No lighter file of this \(model.titleKind) is ready right now.")
        } else {
            note("Playing now: \(model.currentFileLabel). A lighter file of the same \(model.titleKind) starts where you are; this one keeps playing until it's ready, and stays if the new one doesn't start.")
            ForEach(Array(model.lighter.enumerated()), id: \.offset) { _, opt in
                row([opt.label, opt.detail].filter { !$0.isEmpty }.joined(separator: " · "), opt.languageNote, icon: "arrow.down.right.and.arrow.up.left", chevron: false) {
                    model.switchToLighter(opt)
                }
            }
        }
        if model.canSwitch && model.switching == nil {
            row("Choose another source", nil, icon: "list.bullet.rectangle", chevron: false) { model.chooseAnotherSource() }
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

    // Speed: your speeds, presets, a fine slider and ±0.05.
    @ViewBuilder private var speedPage: some View {
        big(PlayerSpeed.label(model.speed))
        let mine = model.settings.speedPresets
        if !mine.isEmpty {
            section("Your speeds")
            let all = [1.0] + mine
            chips(all.map { PlayerSpeed.label($0) }, selected: all.firstIndex { PlayerSpeed.same($0, model.speed) }) { model.setSpeed(all[$0]) }
            if SpeedPresets.has(mine, model.speed) {
                row("Remove \(PlayerSpeed.label(model.speed)) from your speeds", nil, chevron: false) { model.removeSpeedPreset() }
            }
            section("All speeds")
        }
        if SpeedPresets.add(mine, model.speed) != nil {
            row("Save \(PlayerSpeed.label(model.speed)) as one of your speeds", "Up to \(SpeedPresets.maxCount); hold the Speed button to step through them", chevron: false) { model.saveSpeedPreset() }
        }
        chips(PlayerSpeed.presets.map { PlayerSpeed.label($0).replacingOccurrences(of: "×", with: "") },
              selected: PlayerSpeed.presets.firstIndex { PlayerSpeed.same($0, model.speed) }) { model.setSpeed(PlayerSpeed.presets[$0]) }
        slider("Fine", value: model.speed, range: PlayerSpeed.min...PlayerSpeed.max, step: PlayerSpeed.step, label: PlayerSpeed.label) { model.setSpeed($0) }
        chips(["− 0.05", "Normal", "+ 0.05"], selected: nil) { i in
            model.setSpeed(i == 0 ? model.speed - PlayerSpeed.step : i == 2 ? model.speed + PlayerSpeed.step : 1)
        }
        note(model.settings.rememberSpeed ? "Kept for \(model.heading). The pitch stays natural." : "This video only (Settings → Player → Remember speed).")
    }

    @ViewBuilder private var picturePage: some View {
        ForEach(PictureMode.allCases.filter { $0 != .custom || model.picture == .custom }) { m in
            choice(m.label, m.line, selected: m == model.picture) { model.setPicture(m) }
        }
        note("Pinch the video to zoom and move it with two fingers. Tap Fit under the timeline to step through Fit, Fill, Zoom and Stretch; hold it for this page.")
    }

    @ViewBuilder private var colourPage: some View {
        let c = model.settings.color
        toggle("Colour", "Brightness, contrast and saturation", c.on) { on in var n = c; n.on = on; model.setColor(n) }
        if c.on {
            slider("Brightness", value: Double(c.brightness), range: -50...50, step: 5, label: signed) { v in var n = c; n.brightness = Int(v.rounded()); model.setColor(n) }
            slider("Contrast", value: Double(c.contrast), range: -50...50, step: 5, label: signed) { v in var n = c; n.contrast = Int(v.rounded()); model.setColor(n) }
            slider("Saturation", value: Double(c.saturation), range: -50...50, step: 5, label: signed) { v in var n = c; n.saturation = Int(v.rounded()); model.setColor(n) }
            if !c.neutral { row("Reset", nil, icon: "arrow.counterclockwise", chevron: false) { var n = c; n.brightness = 0; n.contrast = 0; n.saturation = 0; model.setColor(n) } }
        }
        note("Kept for every video. Uses more battery while it changes the picture, so it's off by default and does nothing when left at 0. HDR and Dolby Vision may look flatter with it on.")
    }

    private func signed(_ v: Double) -> String { let i = Int(v.rounded()); return i > 0 ? "+\(i)" : "\(i)" }

    @ViewBuilder private var soundPage: some View {
        toggle("Dialogue Focus", "Voices lifted over music and effects", model.dialogue) { model.setDialogue($0) }
        section("Equaliser")
        chips(EqPreset.allCases.map(\.label), selected: EqPreset.allCases.firstIndex(of: model.eqPreset)) { model.setEq(EqPreset.allCases[$0]) }
        note(model.eqPreset.line)
        slider("Bass", value: Double(model.bass), range: 0...100, step: 5, label: { $0 == 0 ? "Off" : "+\(Int(($0 * 0.08).rounded())) dB" }) { model.setBass(Int($0.rounded())) }
        section("Loudness boost")
        chips(AppSettings.boostChoices.map { $0 == 0 ? "Off" : "+\($0)%" }, selected: AppSettings.boostChoices.firstIndex(of: model.settings.boost)) {
            model.setBoost(AppSettings.boostChoices[$0])
        }
        section("Night mode")
        toggle("Night mode", "Loud scenes softer, whispers clearer", model.settings.nightMode) { model.setNightMode($0) }
        if model.soundPending {
            row("Apply now", "Reopens the video at this moment (about a second)", icon: "arrow.clockwise", chevron: false) { model.applySoundNow() }
        }
        note("Night mode is set when the video opens, so a change here applies when it reopens (or from the next video). Surround for headphones is in Settings → Sound.")
    }

    @ViewBuilder private var audioPage: some View {
        section("Track")
        let tracks = vlc.audioTracks.filter { $0.id >= 0 }
        if tracks.isEmpty { note("No audio tracks to choose from yet.") }
        ForEach(tracks) { t in
            choice(t.name, nil, selected: t.id == vlc.currentAudio) { model.pickAudio(t.id) }
        }
        section("Timing")
        stat("Sound", model.audioDelayMs == 0 ? "In sync" : PlayerMath.delayLabel(model.audioDelayMs) + (model.audioDelayMs > 0 ? " later" : " earlier"))
        chips(["−0.5 s", "−0.1", "+0.1", "+0.5 s"], selected: nil) { model.changeAudioDelay([-500, -100, 100, 500][$0]) }
        if model.audioDelayMs != 0 { row("Reset", nil, chevron: false) { model.changeAudioDelay(nil) } }
        section("Sound")
        row("Sound", soundSummary, icon: "slider.vertical.3") { model.push(.sound) }
        if model.settings.rememberTracks { note("Your choice is kept for \(model.heading).") }
    }

    @ViewBuilder private var subtitlesPage: some View {
        section("Track")
        let tracks = vlc.subtitleTracks.filter { $0.id >= 0 }
        choice("Off", nil, selected: vlc.currentSubtitle < 0) { model.pickSubtitle(-1) }
        // Only the preferred languages, plus tracks that name none and the one in use; the rest behind "Other languages".
        let shown = tracks.filter { model.showAllSubLanguages || $0.id == vlc.currentSubtitle || SubtitleLanguages.preferred($0.name, model.subtitleLanguages) }
        ForEach(shown) { t in
            choice(t.name, nil, selected: t.id == vlc.currentSubtitle) { model.pickSubtitle(t.id) }
        }
        if shown.count < tracks.count {
            row("Other languages", "\(tracks.count - shown.count) more", icon: "captions.bubble", chevron: false) { model.showAllSubLanguages = true }
        }
        onlineSection
        section("Add")
        row("Load a file", nil, icon: "doc", chevron: false) { model.closePanel(); model.pickSubtitleFile = true }
        section("Adjust")
        row("Timing", model.subDelayMs == 0 ? "In sync" : PlayerMath.delayLabel(model.subDelayMs), icon: "timer") { model.push(.subtitleTiming) }
        section("Look")
        let st = model.settings
        chips(SubSize.allCases.map(\.label), selected: SubSize.allCases.firstIndex(of: st.subSize)) { model.setSubSize(SubSize.allCases[$0]) }
        chips(SubColor.allCases.map(\.label), selected: SubColor.allCases.firstIndex(of: st.subColor)) { i in model.setLook { $0.subColor = SubColor.allCases[i] } }
        chips(SubBox.allCases.map { "Box " + $0.label.lowercased() }, selected: SubBox.allCases.firstIndex(of: st.subBox)) { i in model.setLook { $0.subBox = SubBox.allCases[i] } }
        chips(SubEdge.allCases.map(\.label), selected: SubEdge.allCases.firstIndex(of: st.subEdge)) { i in model.setLook { $0.subEdge = SubEdge.allCases[i] } }
        chips(SubPosition.allCases.map { $0 == .low ? "Bottom" : $0 == .raised ? "Higher" : "Highest" }, selected: SubPosition.allCases.firstIndex(of: st.subPosition)) { i in
            model.setLook { $0.subPosition = SubPosition.allCases[i] }
        }
        toggle("Bold", nil, st.subBold) { on in model.setLook { $0.subBold = on } }
        if model.lookPending {
            row("Apply now", "Reopens the video at this moment (about a second)", icon: "arrow.clockwise", chevron: false) { model.applyLook() }
        }
        note("Size changes at once. Colour, box, edge, position and bold need the video to reopen; otherwise they apply from the next video. Three fingers tap subtitles on and off.")
        row("Repeat last line", nil, icon: "gobackward", chevron: false) { model.closePanel(); model.repeatLine() }
        note("Tip: hold the Subtitles button to repeat the last line.")
    }

    /// Subtitles from the user's subtitle add-ons (and OpenSubtitles with their key), right in the panel: a few per
    /// preferred language, the rest behind "More". Nothing is downloaded until one is picked (Android onlineSection).
    @ViewBuilder private var onlineSection: some View {
        section("Online")
        if let found = model.online {
            if found.results.isEmpty {
                note(found.problem ?? SubtitleFinder.noSources)
                if found.problem != SubtitleFinder.noSources && found.problem != SubtitleFinder.noImdb {
                    row("Ask again", nil, icon: "arrow.clockwise", chevron: false) { model.searchOnline() }
                }
            } else {
                let langs = model.onlineLanguages
                let panel = SubtitleFinder.forPanel(found.results, languages: langs)
                if panel.shown.isEmpty { note("None in your languages (\(langs.map { SubLang.name($0) }.joined(separator: ", "))).") }
                ForEach(panel.shown) { r in onlineChoice(r) }
                if panel.more > 0 { row("More", "\(panel.more) more", icon: "captions.bubble") { model.push(.onlineSubtitles) } }
            }
        } else {
            HStack(spacing: 10) { ProgressView().tint(Self.ink); Text("Asking your subtitle add-ons…").font(.subheadline) }.padding(12)
        }
    }

    @ViewBuilder private var onlinePage: some View {
        if let found = model.online {
            if found.results.isEmpty { note(found.problem ?? SubtitleFinder.noSources) }
            else {
                note("Made for the same release as this file comes first: those are usually in sync.")
                ForEach(found.results) { r in onlineChoice(r) }
            }
        } else {
            HStack(spacing: 10) { ProgressView().tint(Self.ink); Text("Asking your subtitle add-ons…").font(.subheadline) }.padding(12)
        }
    }

    private func onlineChoice(_ r: SubtitleResult) -> some View {
        let lang = SubLang.name(r.lang)
        let same = SubtitleFinder.releaseMatch(r.label, model.item.stream?.filename ?? model.item.line) >= 3
        let detail = model.onlineLoading == r.id ? "Loading…" : (r.label != lang ? r.label : nil)
        return choice("\(lang) · \(r.source)" + (same ? " · same release" : ""), detail, selected: model.onlineAdded == r.id) {
            if model.onlineLoading == nil { model.loadOnline(r) }
        }
    }

    @ViewBuilder private var timingPage: some View {
        let ms = model.subDelayMs
        big(PlayerMath.delayLabel(ms))
        note(ms > 0 ? "Subtitles appear later" : ms < 0 ? "Subtitles appear earlier" : "In sync with the file")
        chips(["−1 s", "−0.1", "+0.1", "+1 s"], selected: nil) { model.changeDelay([-1000, -100, 100, 1000][$0]) }
        section("Sync by ear")
        note("Let it play. Tap each one the moment it happens, for the same line, in either order.")
        row("Dialogue starts", model.syncByEar.speechMs.map { "Marked at \(PlayerMath.clock($0))" } ?? "Tap when you hear the line", icon: "waveform", chevron: false) { model.syncSpeech() }
        row("Subtitle appears", model.syncByEar.subtitleMs.map { "Marked at \(PlayerMath.clock($0))" } ?? "Tap when its text shows", icon: "captions.bubble", chevron: false) { model.syncSubtitle() }
        section("Applies to")
        choice(model.item.target.episode != nil ? "The whole series" : "This title", "Every video of \(model.heading)", selected: !model.delayForFile) { model.setDelayScope(file: false) }
        choice("This video only", "For one file that's out of step", selected: model.delayForFile) { model.setDelayScope(file: true) }
        row("Reset to the file's timing", nil, icon: "arrow.counterclockwise", chevron: false) { model.changeDelay(nil) }
    }

    @ViewBuilder private var chaptersPage: some View {
        let now = vlc.timeMs
        let current = model.markers.chapters.last { $0.startMs <= now }
        ForEach(Array(model.markers.chapters.enumerated()), id: \.offset) { i, c in
            choice(c.title.isEmpty ? "Chapter \(i + 1)" : c.title, PlayerMath.clock(c.startMs), selected: c == current) {
                model.jump(to: c.startMs)
                model.closePanel()
            }
        }
    }

    @ViewBuilder private var sleepPage: some View {
        if model.sleep.choice != nil { big(sleepSummary) }
        choice("Off", nil, selected: model.sleep.choice == nil) { model.setSleep(nil) }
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
        if model.ab.a != nil { big(abSummary) }
        row("Set A here", PlayerMath.clock(vlc.timeMs), chevron: false) { model.setA() }
        row("Set B here", PlayerMath.clock(vlc.timeMs), chevron: false) { model.setB() }
        if model.ab.a != nil { row("Clear", nil, chevron: false) { model.clearAb() } }
        note("Plays the part between A and B over and over: for a scene, a song or a line you want to catch. Tap A-B under the timeline to set A, then B; hold it for this page.")
    }

    @ViewBuilder private var framesPage: some View {
        let fps = vlc.streamFacts.fps
        big(PlayerMath.preciseClock(vlc.timeMs))
        note("Frame \(FrameStep.frameNumber(vlc.timeMs, fps: fps)) · " + (fps > 0 ? PlayerDiagnostics.fps(fps) : "24 fps assumed (this file doesn't say)") + " · playback pauses while you step")
        chips(["−10", "−1", "+1", "+10"], selected: nil) { model.stepFrames([-10, -1, 1, 10][$0]) }
        row("Share frame", "At the video's own size", icon: "square.and.arrow.up", chevron: false) { model.captureFrame() }
        note("+1 steps exactly one frame. The other steps seek, which can land a frame or two away in some files.")
    }

    @ViewBuilder private var timeMachinePage: some View {
        section("Back in what you watched")
        let steps = WatchTrail.steps.compactMap { s in model.trail.ago(s.ms).map { (s.label, $0) } }
        if steps.isEmpty { note("After half a minute of watching, you can go back to where you were, however much you've jumped since.") }
        ForEach(Array(steps.enumerated()), id: \.offset) { _, s in
            row(s.0, PlayerMath.clock(s.1), icon: "clock.arrow.circlepath", chevron: false) { model.jump(to: s.1); model.closePanel() }
        }
        section("Bookmarks")
        row("Save this moment", PlayerMath.clock(vlc.timeMs), icon: "bookmark", chevron: false) { model.saveMoment() }
        ForEach(model.bookmarks, id: \.self) { b in
            row(PlayerMath.clock(b), model.chapterTitle(at: b), icon: "bookmark.fill", chevron: false) { model.jump(to: b); model.closePanel() }
        }
        if !model.bookmarks.isEmpty { row("Clear bookmarks", nil, chevron: false) { model.clearBookmarks() } }
        if let last = model.lastSessionMs {
            section("Last time")
            row("Where you stopped", PlayerMath.clock(last), icon: "clock.arrow.circlepath", chevron: false) { model.jump(to: last); model.closePanel() }
        }
        if !model.history.positions.isEmpty {
            section("Before your jumps")
            ForEach(model.history.positions, id: \.self) { j in
                row(PlayerMath.clock(j), model.chapterTitle(at: j), icon: "arrow.uturn.backward", chevron: false) { model.jump(to: j); model.closePanel() }
            }
        }
    }

    @ViewBuilder private var peoplePage: some View {
        if let list = model.cast {
            if list.isEmpty { note("No cast details for this title.") }
            else {
                section(model.castIsEpisode ? "In this episode" : "Cast")
                ForEach(Array(list.enumerated()), id: \.offset) { _, p in
                    Button { if p.id > 0 && model.tmdbConnected { model.push(.person(p.id)) } } label: {
                        HStack(spacing: 12) {
                            Artwork(url: p.photo, fallback: p.name).frame(width: 40, height: 40).clipShape(Circle())
                            VStack(alignment: .leading, spacing: 2) {
                                Text(p.name).font(.subheadline.weight(.semibold))
                                if let r = p.role, !r.isEmpty { Text(r).font(.caption).foregroundStyle(Self.ink.opacity(0.65)) }
                            }
                            Spacer(minLength: 0)
                            if p.id > 0 && model.tmdbConnected { Image(systemName: "chevron.right").font(.caption.weight(.semibold)).foregroundStyle(Self.ink.opacity(0.5)) }
                        }
                        .padding(.horizontal, 12).padding(.vertical, 8)
                        .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                }
            }
        } else {
            HStack(spacing: 10) { ProgressView().tint(Self.ink); Text("Loading the cast…").font(.subheadline) }.padding(16)
        }
        if !model.tmdbConnected { note("Add your TMDB key in Settings → Metadata for character names and filmographies.") }
    }

    @ViewBuilder private func personPage(_ id: Int) -> some View {
        if let p = model.person(id), let r = p.role, !r.isEmpty { note("Plays \(r)") }
        if let d = model.people[id] {
            HStack(alignment: .top, spacing: 14) {
                Artwork(url: d.person.photo, fallback: d.person.name).frame(width: 84, height: 120).clipShape(RoundedRectangle(cornerRadius: 12))
                VStack(alignment: .leading, spacing: 4) {
                    if let b = d.born { Text("Born \(b)").font(.subheadline) }
                    if let pl = d.place { Text(pl).font(.caption).foregroundStyle(Self.ink.opacity(0.7)) }
                    if let k = d.knownFor { Text(k).font(.caption).foregroundStyle(Theme.gold) }
                }
            }
            .padding(.horizontal, 12).padding(.vertical, 8)
            if let bio = d.biography, !bio.isEmpty { note(String(bio.prefix(420)) + (bio.count > 420 ? "…" : "")) }
            if !d.credits.isEmpty {
                section("Known for")
                ForEach(d.credits.prefix(10)) { t in stat(t.name, t.year ?? "") }
            }
        } else {
            HStack(spacing: 10) { ProgressView().tint(Self.ink); Text("Loading…").font(.subheadline) }.padding(16)
        }
    }

    @ViewBuilder private var infoPage: some View {
        ForEach(Array(model.infoRows().enumerated()), id: \.offset) { _, s in
            section(s.section)
            ForEach(Array(s.rows.enumerated()), id: \.offset) { _, r in stat(r.0, r.1) }
        }
        toggle("Stats on screen", "A small live box in the corner", model.statsOverlay) { model.setStatsOverlay($0) }
    }

    @ViewBuilder private var controlsPage: some View {
        ForEach(ControlMode.allCases) { m in
            choice(m.label, m.detail, selected: m == model.mode) { model.updateSettings { $0.controlMode = m } }
        }
        if model.nextEpisode != nil {
            toggle("Next episode countdown", "Counts down 10 s at the credits, then plays the next episode", model.settings.nextCountdown) { on in
                model.updateSettings { $0.nextCountdown = on }
            }
        }
        note("Also in Settings → Player.")
    }

    // ---------- Building blocks ----------

    private func section(_ text: String) -> some View {
        Text(text.uppercased()).font(.caption2.weight(.bold)).tracking(1.2).foregroundStyle(Theme.gold.opacity(0.85))
            .padding(.horizontal, 12).padding(.top, 16).padding(.bottom, 4)
    }

    private func note(_ text: String) -> some View {
        Text(text).font(.footnote).foregroundStyle(Self.ink.opacity(0.6)).fixedSize(horizontal: false, vertical: true)
            .padding(.horizontal, 12).padding(.vertical, 6)
    }

    private func big(_ text: String) -> some View {
        Text(text).font(Theme.display(34)).monospacedDigit().padding(.horizontal, 12).padding(.vertical, 6)
    }

    private func stat(_ label: String, _ value: String) -> some View {
        HStack(alignment: .firstTextBaseline) {
            Text(label).font(.subheadline).foregroundStyle(Self.ink.opacity(0.65))
            Spacer(minLength: 12)
            Text(value).font(.subheadline.weight(.medium)).multilineTextAlignment(.trailing)
        }
        .padding(.horizontal, 12).padding(.vertical, 6)
    }

    private func row(_ title: String, _ value: String?, icon: String? = nil, chevron: Bool = true, _ action: @escaping () -> Void) -> some View {
        Button(action: action) {
            HStack(spacing: 12) {
                if let icon { Image(systemName: icon).font(.system(size: 17)).foregroundStyle(Theme.gold).frame(width: 24) }
                VStack(alignment: .leading, spacing: 2) {
                    Text(title).font(.subheadline.weight(.semibold)).multilineTextAlignment(.leading)
                    if let value, !value.isEmpty { Text(value).font(.caption).foregroundStyle(Self.ink.opacity(0.65)).multilineTextAlignment(.leading) }
                }
                Spacer(minLength: 0)
                if chevron { Image(systemName: "chevron.right").font(.caption.weight(.semibold)).foregroundStyle(Self.ink.opacity(0.5)) }
            }
            .padding(.horizontal, 12).padding(.vertical, 10)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }

    private func choice(_ title: String, _ line: String?, selected: Bool, _ action: @escaping () -> Void) -> some View {
        Button(action: action) {
            HStack(spacing: 12) {
                Image(systemName: selected ? "largecircle.fill.circle" : "circle").font(.system(size: 18))
                    .foregroundStyle(selected ? Theme.gold : Self.ink.opacity(0.4)).frame(width: 24)
                VStack(alignment: .leading, spacing: 2) {
                    Text(title).font(.subheadline.weight(selected ? .bold : .medium)).multilineTextAlignment(.leading)
                    if let line { Text(line).font(.caption).foregroundStyle(Self.ink.opacity(0.65)).multilineTextAlignment(.leading) }
                }
                Spacer(minLength: 0)
            }
            .padding(.horizontal, 12).padding(.vertical, 9)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityAddTraits(selected ? .isSelected : [])
    }

    private func toggle(_ title: String, _ line: String?, _ on: Bool, _ set: @escaping (Bool) -> Void) -> some View {
        Toggle(isOn: Binding(get: { on }, set: set)) {
            VStack(alignment: .leading, spacing: 2) {
                Text(title).font(.subheadline.weight(.semibold))
                if let line { Text(line).font(.caption).foregroundStyle(Self.ink.opacity(0.65)) }
            }
        }
        .tint(Theme.gold)
        .padding(.horizontal, 12).padding(.vertical, 8)
    }

    private func chips(_ labels: [String], selected: Int?, _ pick: @escaping (Int) -> Void) -> some View {
        HStack(spacing: 8) {
            ForEach(Array(labels.enumerated()), id: \.offset) { i, l in
                Button { pick(i) } label: {
                    Text(l).font(.subheadline.weight(.semibold)).lineLimit(1).minimumScaleFactor(0.7)
                        .foregroundStyle(i == selected ? Color.black : Self.ink)
                        .frame(maxWidth: .infinity).padding(.vertical, 9)
                        .background(i == selected ? Theme.gold : Color.white.opacity(0.1), in: Capsule())
                }
                .buttonStyle(.plain)
            }
        }
        .padding(.horizontal, 12).padding(.vertical, 6)
    }

    private func slider(_ title: String, value: Double, range: ClosedRange<Double>, step: Double, label: @escaping (Double) -> String, _ set: @escaping (Double) -> Void) -> some View {
        VStack(alignment: .leading, spacing: 4) {
            HStack {
                Text(title).font(.subheadline.weight(.semibold))
                Spacer()
                Text(label(value)).font(.subheadline.monospacedDigit()).foregroundStyle(Theme.gold)
            }
            Slider(value: Binding(get: { value }, set: set), in: range, step: step).tint(Theme.gold)
        }
        .padding(.horizontal, 12).padding(.vertical, 8)
    }
}

/// Share (or save, where the app may) a captured frame.
struct FrameShareSheet: UIViewControllerRepresentable {
    let url: URL
    func makeUIViewController(context: Context) -> UIActivityViewController {
        let vc = UIActivityViewController(activityItems: [url], applicationActivities: nil)
        // Saving to Photos needs the photo-library permission text in the app; without it, iOS would stop the app.
        if Bundle.main.object(forInfoDictionaryKey: "NSPhotoLibraryAddUsageDescription") == nil { vc.excludedActivityTypes = [.saveToCameraRoll] }
        return vc
    }
    func updateUIViewController(_ vc: UIActivityViewController, context: Context) {}
}

import SwiftUI

/// Android's player layout (dipash_controls.xml): title bar at the top; back, play and forward in glass circles in the
/// middle; the timeline with the time left, and a row of actions under it whose number depends on the control level.
struct PlayerControlsView: View {
    @ObservedObject var model: PlayerModel
    let dismiss: () -> Void

    private static let ink = Color(red: 0.945, green: 0.933, blue: 0.906)
    private var vlc: VLCController { model.vlc }

    var body: some View {
        ZStack {
            LinearGradient(colors: [.black.opacity(model.immersive ? 0.45 : 0.7), .clear, .clear, .black.opacity(model.immersive ? 0.5 : 0.75)],
                           startPoint: .top, endPoint: .bottom)
                .ignoresSafeArea().allowsHitTesting(false)
            VStack(spacing: 0) {
                if !model.immersive { topBar }
                Spacer(minLength: 0)
                centre
                Spacer(minLength: 0)
                bottom
            }
            .foregroundStyle(.white)
        }
    }

    // ---------- Top ----------

    private var topBar: some View {
        HStack(alignment: .center, spacing: 10) {
            Button { dismiss() } label: { Image(systemName: "chevron.down").font(.title2.weight(.semibold)).frame(width: 44, height: 44) }
                .accessibilityLabel("Close player")
            // Title, episode, and the file with what VLC actually decodes (Android's stream line, in gold).
            VStack(alignment: .leading, spacing: 2) {
                Text(model.heading).font(Theme.display(20)).lineLimit(1)
                if let s = model.subline {
                    Text(s).font(.footnote).foregroundStyle(Self.ink.opacity(0.8)).lineLimit(1)
                }
                if let line = model.streamLine {
                    Text(line).font(.caption).foregroundStyle(Theme.gold).lineLimit(1)
                }
            }
            Spacer(minLength: 8)
            if model.settings.showClock {
                TimelineView(.periodic(from: .now, by: 15)) { ctx in
                    Text(TimeLabel.clock(ctx.date, use24h: TimeLabel.deviceUses24h)).font(.callout.monospacedDigit()).foregroundStyle(Self.ink.opacity(0.9))
                }
                .accessibilityLabel("Current time")
            }
            if model.hasCast {
                roundButton("person.2", "Who's in this") { model.open(.people) }
            }
            AirPlayButton().frame(width: 44, height: 44).accessibilityLabel("AirPlay")
        }
        .padding(.horizontal, 12).padding(.top, 6)
    }

    private func roundButton(_ icon: String, _ label: String, _ action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Image(systemName: icon).font(.system(size: 18, weight: .semibold)).frame(width: 44, height: 44)
                .background(.white.opacity(0.12), in: Circle())
        }
        .accessibilityLabel(label)
    }

    // ---------- Middle ----------

    private var centre: some View {
        HStack(spacing: 36) {
            holdSeek(back: true)
            glass(vlc.playing ? "pause.fill" : "play.fill", size: 76, icon: 32, label: vlc.playing ? "Pause" : "Play") { model.togglePlay() }
            holdSeek(back: false)
        }
    }

    private func glass(_ icon: String, size: CGFloat, icon iconSize: CGFloat, label: String, _ action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Image(systemName: icon).font(.system(size: iconSize, weight: .semibold))
                .frame(width: size, height: size)
                .background(.white.opacity(0.2), in: Circle())
        }
        .accessibilityLabel(label)
    }

    /// Back / forward: a tap steps once; holding keeps seeking, faster the longer it's held, and seeks once on
    /// release (Android HoldSeek).
    private func holdSeek(back: Bool) -> some View {
        let label = back ? "Back \(model.step) seconds" : "Forward \(model.step) seconds"
        return Image(systemName: seekIcon(back: back)).font(.system(size: 24, weight: .semibold))
            .frame(width: 56, height: 56)
            .background(.white.opacity(0.2), in: Circle())
            .contentShape(Circle())
            .gesture(DragGesture(minimumDistance: 0)
                .onChanged { _ in model.holdSeekDown(forward: !back) }
                .onEnded { _ in model.holdSeekUp() })
            .accessibilityElement(children: .ignore)
            .accessibilityLabel(label)
            .accessibilityHint("Hold to keep seeking")
            .accessibilityAddTraits(.isButton)
            .accessibilityAction { model.seekBy(back ? -model.stepMs : model.stepMs) }
    }

    private func seekIcon(back: Bool) -> String {
        let n = [5, 10, 15, 30].contains(Int(model.step)) ? Int(model.step) : 10
        return back ? "gobackward.\(n)" : "goforward.\(n)"
    }

    // ---------- Bottom ----------

    private var bottom: some View {
        VStack(spacing: 6) {
            HStack(spacing: 12) {
                Text(PlayerMath.clock(model.scrubbing ? Int64(model.scrubValue) : vlc.timeMs)).font(.caption.monospacedDigit())
                Slider(
                    value: Binding(get: { model.scrubbing ? model.scrubValue : Double(vlc.timeMs) }, set: { model.scrubValue = $0 }),
                    in: 0...max(1, Double(vlc.lengthMs)),
                    onEditingChanged: { editing in if editing { model.beginScrub() } else { model.endScrub() } }
                )
                .tint(Theme.gold)
                .overlay { chapterTicks }
                .overlay(alignment: .top) { if model.scrubbing { scrubCard } }
                Button { model.nextTimeLabel() } label: {
                    Text(model.settings.timeLabel.text(position: model.scrubbing ? Int64(model.scrubValue) : vlc.timeMs, length: vlc.lengthMs, speed: Double(vlc.rate)))
                        .font(.caption.monospacedDigit())
                }
                .accessibilityLabel(model.settings.timeLabel.accessibility)
            }
            .padding(.horizontal, 20)
            actions
        }
        .padding(.bottom, 8)
    }

    /// Chapter marks on the timeline (Android's chapter ticks), where the thumb would be at each chapter's start.
    @ViewBuilder private var chapterTicks: some View {
        let ticks = ChapterTicks.fractions(model.markers.chapters, durationMs: vlc.lengthMs)
        if !ticks.isEmpty {
            GeometryReader { g in
                let inset: CGFloat = 14
                ForEach(Array(ticks.enumerated()), id: \.offset) { _, f in
                    Capsule().fill(Color.white.opacity(0.75)).frame(width: 2, height: 9)
                        .position(x: inset + (g.size.width - inset * 2) * f, y: g.size.height / 2)
                }
            }
            .allowsHitTesting(false)
            .accessibilityHidden(true)
        }
    }

    /// While dragging the timeline: the server's picture for that moment (Jellyfin, Plex, when it made them), the
    /// time and the chapter there.
    private var scrubCard: some View {
        let t = Int64(model.scrubValue)
        let frac = vlc.lengthMs > 0 ? model.scrubValue / Double(vlc.lengthMs) : 0
        let picture = model.previewImage
        let half: CGFloat = picture == nil ? 60 : 96
        return GeometryReader { g in
            VStack(spacing: 4) {
                if let p = picture {
                    Image(uiImage: p).resizable().aspectRatio(contentMode: .fit)
                        .frame(width: 168, height: 94)
                        .background(Color.black)
                        .clipShape(RoundedRectangle(cornerRadius: 8, style: .continuous))
                }
                Text(PlayerMath.clock(t)).font(.subheadline.weight(.bold).monospacedDigit())
                if let c = model.chapterTitle(at: t) { Text(c).font(.caption).lineLimit(1).frame(maxWidth: 168) }
            }
            .padding(.horizontal, picture == nil ? 12 : 8).padding(.vertical, picture == nil ? 7 : 8)
            .background(Color(red: 0.07, green: 0.075, blue: 0.094).opacity(0.92), in: RoundedRectangle(cornerRadius: 13, style: .continuous))
            .fixedSize()
            .position(x: min(max(half, g.size.width * frac), max(half, g.size.width - half)), y: picture == nil ? -30 : -84)
        }
        .allowsHitTesting(false)
    }

    private var actions: some View {
        let m = model.mode
        return HStack(spacing: 0) {
            if m.showsSpeed {
                action("speedometer", PlayerSpeed.label(model.speed), long: { model.cycleSpeed() }) { model.open(.speed) }
            }
            // Hold Subtitles to repeat the last line (Android).
            action("captions.bubble", "Subtitles", long: { model.repeatLine() }) { model.open(.subtitles) }
            action("waveform", "Audio") { model.open(.audio) }
            if m.showsSpeed {
                action("aspectratio", model.picture.short, long: { model.open(.picture) }) { model.cyclePicture() }
                if vlc.pipReady {
                    // VLC's own picture in picture (VLCKit 4): any file VLC plays, MKV included.
                    action(vlc.pipActive ? "pip.exit" : "pip.enter", "PiP") { model.togglePiP() }
                } else if model.appleCanPlay {
                    // Until VLC's PiP is ready (first frame on screen), the Apple player's PiP for links it can open.
                    action("pip.enter", "PiP") { model.openApple() }
                }
            }
            action("lock", "Lock") { model.lock() }
            // Save this moment: one tap, playback carries on (Android `cin_moment`). The only button for it on this
            // screen; Tools → Time Machine → Save this moment does the same.
            action("bookmark", "Moment", accessibility: "Save this moment") { model.saveMoment() }
            if m.showsPower {
                if !model.markers.chapters.isEmpty { action("list.bullet", "Chapters") { model.open(.chapters) } }
                action(model.sleep.choice == nil ? "moon.zzz" : "moon.zzz.fill", sleepLabel) { model.open(.sleep) }
                action("repeat", abLabel, long: { model.open(.ab) }) { model.pressAb() }
            }
            if m.showsInfo { action("chart.bar.xaxis", "Info") { model.open(.info) } }
            action("slider.horizontal.3", "Tools") { model.open(.tools) }
        }
        .padding(.horizontal, 8)
    }

    private var sleepLabel: String {
        switch model.sleep.choice {
        case nil: return "Sleep"
        case .endOfVideo: return "End"
        case .atCredits: return "Credits"
        case .minutes: return model.sleepRemaining.map(SleepTimer.clock) ?? "Sleep"
        }
    }

    private var abLabel: String { model.ab.active ? "A-B on" : model.ab.a != nil ? "Set B" : "A-B" }

    /// One action: icon over a short label, the whole width shared equally. A long press does the second thing.
    /// With every action shown (12, Expert level) each still gets 54 pt on a 667 pt-wide iPhone SE held sideways.
    private func action(_ icon: String, _ label: String, accessibility: String? = nil, long: (() -> Void)? = nil, _ tap: @escaping () -> Void) -> some View {
        VStack(spacing: 3) {
            Image(systemName: icon).font(.system(size: 19, weight: .medium)).frame(height: 22)
            Text(label).font(.system(size: 11, weight: .medium)).foregroundStyle(Self.ink.opacity(0.9)).lineLimit(1).minimumScaleFactor(0.8)
        }
        .frame(maxWidth: .infinity, minHeight: 52)
        .contentShape(Rectangle())
        .onTapGesture { tap(); model.scheduleHide() }
        .onLongPressGesture(minimumDuration: 0.5) { if let long { long() } else { tap() } }
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(accessibility ?? label)
        .accessibilityAddTraits(.isButton)
        .accessibilityAction { tap() }
    }
}

/// The small things over the picture: notes, the centre indicator, the age plate, pills and the unlock button.
struct PlayerOverlays: View {
    @ObservedObject var model: PlayerModel
    private static let dark = Color(red: 0.063, green: 0.067, blue: 0.086)

    var body: some View {
        ZStack {
            if model.vlc.buffering && !model.vlc.failed && !model.scrubbing && model.indicator == nil {
                ProgressView().tint(.white).scaleEffect(1.5).allowsHitTesting(false)
            }
            if let text = model.indicator {
                Text(text).font(.system(size: 17, weight: .bold).monospacedDigit()).multilineTextAlignment(.center).foregroundStyle(.white)
                    .padding(.horizontal, 22).padding(.vertical, 12)
                    .background(Self.dark.opacity(0.8), in: RoundedRectangle(cornerRadius: 22, style: .continuous))
                    .allowsHitTesting(false)
            }
            if let n = model.note {
                Text(n).font(.subheadline.weight(.semibold)).foregroundStyle(.white)
                    .padding(.horizontal, 16).padding(.vertical, 10)
                    .background(.black.opacity(0.65), in: Capsule())
                    .frame(maxHeight: .infinity, alignment: .top).padding(.top, 70)
                    .allowsHitTesting(false).transition(.opacity)
            }
            if model.ageVisible, let r = model.ageRating { agePlate(r) }
            // Below the spinner, clear of the controls at the bottom: what the start is doing (StartStep).
            StartLabel(text: model.vlc.failed ? nil : model.startText)
                .offset(y: 64)
            if model.statsOverlay && !model.locked {
                Text(model.stats).font(.system(size: 10.5, design: .monospaced)).foregroundStyle(Color(white: 0.91))
                    .padding(.horizontal, 10).padding(.vertical, 8)
                    .background(.black.opacity(0.7), in: RoundedRectangle(cornerRadius: 10))
                    .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
                    .padding(.top, 14).padding(.leading, 14)
                    .allowsHitTesting(false)
            }
            if let a = model.ab.a, !model.locked { abPill(a) }
            if let c = model.creditsPill {
                Button { model.dismissCreditsPill() } label: {
                    Text(c).font(.subheadline.weight(.bold)).foregroundStyle(Self.dark)
                        .padding(.horizontal, 18).padding(.vertical, 10)
                        .background(Theme.gold, in: Capsule())
                }
                .accessibilityLabel("After-credits scene")
                .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .top)
                .padding(.top, 84)
                .transition(.opacity)
            }
            if model.lighterPill && !model.locked && model.panel.isEmpty {
                // After several stalls: offered quietly for 20 s, once per file; it never switches by itself.
                Button { model.openSmallerFromPill() } label: {
                    Text("Keeps stopping to load · Smaller file?  ›").font(.subheadline.weight(.bold)).foregroundStyle(.white)
                        .padding(.horizontal, 18).padding(.vertical, 10)
                        .background(Self.dark.opacity(0.8), in: Capsule())
                        .overlay(Capsule().stroke(Color.white.opacity(0.25), lineWidth: 1))
                }
                .accessibilityLabel("Try a smaller file")
                .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topTrailing)
                .padding(.top, 18).padding(.trailing, 24)
                .transition(.opacity)
            }
            if !model.locked { cornerPill }
            if model.locked && model.unlockVisible {
                Button { model.unlock() } label: {
                    Image(systemName: "lock.open.fill").font(.system(size: 22, weight: .semibold)).foregroundStyle(.white)
                        .frame(width: 56, height: 56).background(Self.dark.opacity(0.8), in: Circle())
                }
                .accessibilityLabel("Unlock screen")
                .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .leading)
                .padding(.leading, 32)
                .transition(.opacity)
            }
        }
    }

    /// The rating as the video starts: a white rule, the rating and its board, then the board's warnings one per
    /// line ("Violence · Strong"); a level only where the board's own words give one (ContentAdvice).
    private func agePlate(_ r: ContentRating) -> some View {
        let cream = Color(red: 0.945, green: 0.933, blue: 0.906)
        return HStack(alignment: .top, spacing: 12) {
            Rectangle().fill(.white).frame(width: 3)
            VStack(alignment: .leading, spacing: 4) {
                HStack(alignment: .firstTextBaseline, spacing: 6) {
                    Text(r.code).font(.system(size: 20, weight: .bold)).foregroundStyle(.white)
                    if let b = r.board { Text("· \(b)").font(.system(size: 13)).foregroundStyle(cream.opacity(0.6)) }
                }
                .staggerIn(0)
                // One after another, quickly: the rating, then each warning (Stagger).
                ForEach(Array(r.advice.enumerated()), id: \.offset) { i, item in
                    (Text(item.category).font(.system(size: 14, weight: .semibold)).foregroundColor(.white)
                     + Text(item.level.map { " · \($0)" } ?? "").font(.system(size: 14)).foregroundColor(cream.opacity(0.6)))
                        .staggerIn(i + 1)
                }
                if let src = r.adviceSource, !r.advice.isEmpty {
                    Text("Warnings from \(src)").font(.system(size: 11)).foregroundStyle(cream.opacity(0.5))
                        .staggerIn(r.advice.count + 1)
                }
            }
            .shadow(color: .black.opacity(0.6), radius: 6)
        }
        .fixedSize(horizontal: false, vertical: true)
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
        .padding(.top, 28).padding(.leading, 36)
        .allowsHitTesting(false)
        .transition(.opacity)
        .accessibilityElement(children: .combine)
        .accessibilityLabel("Rated \(r.code)" + (r.reasonLine.map { ": \($0)" } ?? ""))
    }

    private func abPill(_ a: Int64) -> some View {
        let text = model.ab.b.map { "A-B  \(PlayerMath.clock(a)) – \(PlayerMath.clock($0))   ✕" } ?? "A  \(PlayerMath.clock(a))  · set B"
        return Button { model.clearAb(); model.flash("A-B repeat off") } label: {
            Text(text).font(.footnote.weight(.bold)).foregroundStyle(Self.dark)
                .padding(.horizontal, 16).padding(.vertical, 8)
                .background(Theme.gold.opacity(0.9), in: Capsule())
        }
        .accessibilityLabel("A-B repeat. Tap to stop")
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .top)
        .padding(.top, 18)
    }

    /// Bottom right: the countdown with Stay, "Next episode", or the skip button for the part playing now.
    @ViewBuilder private var cornerPill: some View {
        Group {
            if let left = model.countdown {
                HStack(spacing: 10) {
                    Button { model.stay() } label: {
                        Text("Stay").font(.system(size: 15, weight: .bold)).foregroundStyle(.white)
                            .padding(.horizontal, 20).padding(.vertical, 13)
                            .background(Self.dark.opacity(0.8), in: Capsule())
                            .overlay(Capsule().stroke(Color.white.opacity(0.25), lineWidth: 1))
                    }
                    goldPill("Next episode in \(left)  ›") { model.startNext() }
                }
            } else if let c = model.corner {
                switch c {
                case .next: goldPill("Next episode  ›") { model.startNext() }
                case .skip(let seg): goldPill("\(seg.kind.skipLabel)  ›") { model.skip(seg) }
                }
            }
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .bottomTrailing)
        .padding(.trailing, 32).padding(.bottom, model.showControls ? 110 : 40)
    }

    private func goldPill(_ text: String, _ action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Text(text).font(.system(size: 15, weight: .bold)).foregroundStyle(Self.dark)
                .padding(.horizontal, 22).padding(.vertical, 13)
                .background(Theme.gold, in: Capsule())
        }
        .transition(.opacity)
    }
}

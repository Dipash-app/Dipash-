import SwiftUI

/// Settings → Sound, as on Android: Dialogue Focus, night mode, equaliser, bass, loudness boost, surround, tracks.
struct SoundSettingsView: View {
    @EnvironmentObject var app: AppModel
    var body: some View {
        SettingsPage(title: "Sound") {
            Section {
                Toggle("Dialogue Focus", isOn: $app.settings.dialogueFocus)
                Toggle("Night mode", isOn: $app.settings.nightMode)
            } footer: { Text("Dialogue Focus lifts voices over music and effects; it can also be switched in the player (Tools → Sound). Night mode makes loud scenes softer and whispers clearer; it applies from the next video.") }
            Section {
                Picker("Equaliser", selection: $app.settings.eqPreset) {
                    ForEach(EqPreset.allCases) { Text($0.label).tag($0) }
                }
                VStack(alignment: .leading, spacing: 4) {
                    HStack {
                        Text("Bass")
                        Spacer()
                        Text(app.settings.bass == 0 ? "Off" : "+\(Int((Double(app.settings.bass) * 0.08).rounded())) dB").foregroundStyle(Theme.secondary).monospacedDigit()
                    }
                    Slider(value: Binding(get: { Double(app.settings.bass) }, set: { app.settings.bass = Int($0.rounded()) }), in: 0...100, step: 5).tint(Theme.gold)
                }
            } footer: { Text("\(app.settings.eqPreset.label): \(lowerFirst(app.settings.eqPreset.line)). The player's own equaliser, so it works the same with any headphones or speaker.") }
            Section {
                Picker("Loudness boost", selection: $app.settings.boost) {
                    ForEach(AppSettings.boostChoices, id: \.self) { Text($0 == 0 ? "Off" : "+\($0)%").tag($0) }
                }
                Toggle("Surround for headphones", isOn: $app.settings.headphoneSurround)
            } footer: { Text("Boost makes quiet films louder than the phone's maximum. Surround for headphones places 5.1 and 7.1 sound around you instead of only left and right; it applies from the next video and only changes surround tracks.") }
            Section {
                Toggle("Remember tracks", isOn: $app.settings.rememberTracks)
            } footer: { Text("Each film or series keeps the audio language and subtitle choice you picked in the player.") }
        }
    }
}

/// Settings → Player, as on Android: seek step, buttons, gestures, headphones, countdown, buffer, assistant, speed.
struct PlayerSettingsView: View {
    @EnvironmentObject var app: AppModel
    @State private var learned: [String] = []

    var body: some View {
        SettingsPage(title: "Player") {
            Section {
                Picker("Seek step", selection: $app.settings.seekStep) { ForEach(AppSettings.seekChoices, id: \.self) { Text("\($0) s").tag($0) } }
            } footer: { Text("Double-tap and the back and forward buttons jump this far.") }
            Section {
                Picker("Player buttons", selection: $app.settings.controlMode) { ForEach(ControlMode.allCases) { Text($0.label).tag($0) } }
                Toggle(isOn: $app.settings.immersive) { label("Immersive Cinema Mode", "No title bar, controls hide sooner, no info notes on screen") }
                Toggle(isOn: $app.settings.showClock) { label("Clock in the player", "The current time at the top. Tap the time by the timeline for when the video ends") }
                Toggle(isOn: $app.settings.resumeOnHeadphones) { label("Resume when headphones reconnect", "Unplugging pauses; the same video carries on if they come back within 10 minutes") }
                Toggle(isOn: $app.settings.nextCountdown) { label("Next episode countdown", "At the credits, counts down 10 seconds and then plays the next episode. Off: you choose") }
                Toggle("Resume where I stopped", isOn: $app.settings.resume)
            } footer: { Text(app.settings.controlMode.detail + ".") }
            Section {
                Picker("Who's who on screen", selection: $app.settings.whoCards) { ForEach(WhoCards.allCases) { Text($0.label).tag($0) } }
            } footer: { Text(app.settings.whoCards.line + ". " + WhoCardsNote.text + " Not in the first 20 seconds or the last tenth of a film, at most one card every 40 seconds, each character once.") }
            Section {
                Toggle(isOn: $app.settings.doubleTapSeek) { label("Double-tap to seek", "On the left or right half; keep tapping to go further") }
                Toggle(isOn: $app.settings.swipeSeek) { label("Swipe sideways to seek", "A full swipe moves 90 seconds") }
                Toggle(isOn: $app.settings.holdBoost) { label("Hold for 2× speed", "Plays faster while your finger is down") }
                Toggle(isOn: $app.settings.brightnessVolume) { label("Brightness and volume swipes", "Swipe up or down on the left or right half") }
                Toggle(isOn: $app.settings.pinchZoom) { label("Pinch to zoom", "Pinch and move with two fingers to frame the picture") }
                Toggle("Two-finger tap to pause", isOn: $app.settings.twoFingerPause)
                Toggle(isOn: $app.settings.threeFingerSubtitles) { label("Three-finger tap for subtitles", "Turns subtitles on or off") }
                Picker("Swipe down in the middle", selection: $app.settings.swipeDown) { ForEach(SwipeDownAction.allCases) { Text($0.short).tag($0) } }
            } header: { Text("Gestures") } footer: { Text(gestureFooter) }
            Section {
                Picker("Buffer", selection: $app.settings.largeBuffer) {
                    Text("Normal").tag(false)
                    Text("Large").tag(true)
                }
            } footer: { Text("Normal starts fast with 1.5 seconds ready. Large keeps 8 seconds ready: steadier on slow connections, slower to start. Applies from the next video.") }
            Section {
                Toggle(isOn: $app.settings.assistant) { label("Invisible Assistant", "Learns your audio language, speed and intro skipping, on this device only. It always says on screen when it acts") }
                if app.settings.assistant {
                    if learned.isEmpty {
                        Text("Nothing learned yet. It starts after the same audio language or speed in three titles in a row, or skipping a show's intro twice in a row.")
                            .font(.footnote).foregroundStyle(Theme.secondary)
                    } else {
                        VStack(alignment: .leading, spacing: 4) {
                            Text("What it does now:").font(.footnote.weight(.semibold))
                            ForEach(learned, id: \.self) { Text("• \($0)").font(.footnote).foregroundStyle(Theme.secondary) }
                        }
                        Button("Forget what it learned", role: .destructive) {
                            PlayerModel.assistant.forget()
                            refreshLearned()
                        }
                    }
                }
            }
            Section {
                Toggle(isOn: $app.settings.rememberSpeed) { label("Remember speed", "Each series or film keeps its speed; off starts every episode at 1×") }
            }
        }
        .onAppear { refreshLearned() }
    }

    private var gestureFooter: String {
        let d = app.settings.swipeDown
        let thirds = d == .off ? "." : ". Brightness and volume keep the left and right thirds."
        return "\(d.label): \(lowerFirst(d.line))\(thirds) The volume swipe sets the player's own loudness (up to 200 %), on top of the phone's volume."
    }

    private func refreshLearned() { learned = PlayerModel.assistant.summary(languageName: Languages.name) }

    private func label(_ title: String, _ line: String) -> some View {
        VStack(alignment: .leading, spacing: 2) {
            Text(title)
            Text(line).font(.caption).foregroundStyle(Theme.secondary)
        }
    }
}

private func lowerFirst(_ s: String) -> String { s.prefix(1).lowercased() + String(s.dropFirst()) }

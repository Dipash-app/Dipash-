#if canImport(GoogleCast)
import SwiftUI
import GoogleCast

/// Player → Tools → Cast to a TV: the Chromecasts on this Wi-Fi (looked for only while this is open). Choosing one
/// sends the video there at the current place and closes the player; the mini bar above the tabs takes over.
struct CastPickerView: View {
    @EnvironmentObject var app: AppModel
    @ObservedObject var cast = CastManager.shared
    let media: CastMedia
    let verdict: CastRules.Verdict
    let started: () -> Void
    @Environment(\.dismiss) private var dismiss
    @State private var connecting: String?

    var body: some View {
        NavigationStack {
            Form {
                if case .no(let why) = verdict {
                    Section { Text(why) } footer: {
                        Text("The Chromecast fetches the video itself, from its address alone, so it can't send logins or reach files on this phone.")
                    }
                } else {
                    if let n = cast.note { Section { Text(n).foregroundStyle(.red) } }
                    Section {
                        if cast.devices.isEmpty {
                            HStack(spacing: 12) {
                                ProgressView()
                                Text("Looking for Chromecasts on this Wi-Fi…").font(.footnote).foregroundStyle(Theme.secondary)
                            }
                        }
                        ForEach(cast.devices, id: \.deviceID) { d in
                            Button {
                                connecting = d.deviceID
                                cast.cast(media, to: d, app: app)
                            } label: {
                                HStack {
                                    Image(systemName: "tv")
                                    VStack(alignment: .leading) {
                                        Text(d.friendlyName ?? "Chromecast")
                                        if let m = d.modelName { Text(m).font(.caption).foregroundStyle(Theme.secondary) }
                                    }
                                    Spacer()
                                    if connecting == d.deviceID { ProgressView() }
                                }
                            }
                            .disabled(connecting != nil)
                        }
                    } footer: {
                        Text("Plays on the TV from where you are now. Subtitles aren't sent. Progress is saved every 15 s, so Continue Watching stays right.")
                    }
                }
            }
            .navigationTitle("Cast to a TV")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } } }
        }
        .presentationDetents([.medium, .large])
        .onAppear { if verdict == .yes { cast.startDiscovery() } }
        .onDisappear { cast.stopDiscovery() }
        // Playing on the Chromecast: close this and the player.
        .onChange(of: cast.loads) { _, _ in dismiss(); started() }
        .onChange(of: cast.note) { _, n in if n != nil { connecting = nil } }
    }
}

/// Above the tabs while casting: what's playing and where, play/pause, stop; tap for the full controls.
struct CastMiniBar: View {
    @ObservedObject var cast = CastManager.shared
    @State private var full = false

    var body: some View {
        if let s = cast.status {
            HStack(spacing: 14) {
                Image(systemName: "tv").foregroundStyle(Theme.gold)
                VStack(alignment: .leading, spacing: 2) {
                    Text(s.title).font(.subheadline.weight(.semibold)).lineLimit(1)
                    Text(s.error ?? "On \(s.device)").font(.caption).foregroundStyle(s.error == nil ? Theme.secondary : .red).lineLimit(1)
                }
                Spacer(minLength: 8)
                if s.buffering { ProgressView() }
                Button { cast.togglePlay() } label: { Image(systemName: s.playing ? "pause.fill" : "play.fill").font(.title3) }
                Button { cast.stop() } label: { Image(systemName: "stop.fill").font(.title3) }
            }
            .buttonStyle(.plain)
            .foregroundStyle(Theme.text)
            .padding(.horizontal, 16).padding(.vertical, 10)
            .background(Theme.surfaceHigh, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
            .padding(.horizontal, 12)
            .contentShape(Rectangle())
            .onTapGesture { full = true }
            .sheet(isPresented: $full) { CastControlsView() }
        }
    }
}

/// Full controls for the Chromecast: timeline, ±skip, play/pause, stop.
struct CastControlsView: View {
    @EnvironmentObject var app: AppModel
    @ObservedObject var cast = CastManager.shared
    @Environment(\.dismiss) private var dismiss
    @State private var scrub: Double?

    var body: some View {
        VStack(spacing: 22) {
            if let s = cast.status {
                Image(systemName: "tv").font(.system(size: 40)).foregroundStyle(Theme.gold).padding(.top, 30)
                Text(s.title).font(.title3.bold()).multilineTextAlignment(.center)
                Text(s.error ?? "Playing on \(s.device)").foregroundStyle(s.error == nil ? Theme.secondary : .red)
                // The position is read once a second only while this is on screen.
                TimelineView(.periodic(from: .now, by: 1)) { _ in
                    let pos = Double(cast.positionMs)
                    let len = Double(max(1, s.durationMs))
                    VStack(spacing: 6) {
                        Slider(value: Binding(get: { scrub ?? min(pos, len) }, set: { scrub = $0 }), in: 0...len) { editing in
                            if !editing, let v = scrub { cast.seek(to: Int64(v)); scrub = nil }
                        }
                        .disabled(s.durationMs <= 0)
                        HStack {
                            Text(PlayerMath.clock(Int64(scrub ?? pos)))
                            Spacer()
                            Text(s.durationMs > 0 ? PlayerMath.clock(s.durationMs) : "")
                        }
                        .font(.caption.monospacedDigit()).foregroundStyle(Theme.secondary)
                    }
                }
                .padding(.horizontal, 24)
                let step = Int64(app.settings.seekStep) * 1000
                HStack(spacing: 44) {
                    Button { cast.seekBy(-step) } label: { Image(systemName: "gobackward").font(.title) }
                    Button { cast.togglePlay() } label: { Image(systemName: s.playing ? "pause.circle.fill" : "play.circle.fill").font(.system(size: 60)) }
                    Button { cast.seekBy(step) } label: { Image(systemName: "goforward").font(.title) }
                }
                .foregroundStyle(Theme.text)
                Button(role: .destructive) { cast.stop(); dismiss() } label: { Label("Stop casting", systemImage: "stop.fill") }
                    .buttonStyle(.bordered)
                Spacer()
            } else {
                Text("Not casting").foregroundStyle(Theme.secondary).padding(.top, 40)
                Spacer()
            }
        }
        .presentationDetents([.medium, .large])
    }
}
#endif

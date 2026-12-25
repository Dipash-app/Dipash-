import SwiftUI

/// Settings → Appearance → Theme on the TV: the iPhone's looks (Android `AppearanceLooks`) made for the remote. The
/// mode (Light, Dark, Black, Auto), the dark and light palettes as tiles in rows that move sideways, the accents, and
/// the theme dice. The same settings and rules as the iPhone (AppSettings.look and .accent, Core Looks and Palette,
/// AppModel.chooseLook / rollThemeDice), so backups and Send my setup carry them both ways. Every choice changes the
/// look at once: every screen is drawn again in it, this page included, and the remote's focus comes back to the
/// tile last pressed (AppModel.appearanceAnchor).
struct TVLooksView: View {
    @EnvironmentObject var app: AppModel
    @FocusState private var focus: String?

    /// The TV draws Dipash dark by the system, so Auto shows the dark palette (Look.tvModeLine says so).
    private let systemDark = true
    /// False while the Journal shows its own colours (Ink, Paper, Noir): no mode, palette or accent shows as chosen.
    private var inUse: Bool { !app.settings.journalOwnColours(phone: Theme.journalDevice) }

    var body: some View {
        let look = app.settings.look
        let shown = look.palette(systemDark: systemDark)
        let lightNow = look.isLight(systemDark: systemDark)
        ScrollView(.vertical) {
            VStack(alignment: .leading, spacing: 26) {
                if Theme.journal {
                    TVJPaneHeading(kicker: "Appearance", title: "Theme")
                } else {
                    Text("Theme").font(Theme.display(56)).foregroundStyle(Theme.text)
                }
                if app.settings.journal {
                    Text(app.settings.journalPalette == .yours
                         ? "The Cinema Journal uses the theme and accent below."
                         : "The Cinema Journal shows its own colours (\(app.settings.journalPalette.label)). Pick a theme, accent or mode below, or roll the dice, and the Journal takes it (“Your theme”).")
                        .font(.callout).foregroundStyle(Theme.secondary).frame(maxWidth: 1400, alignment: .leading)
                }

                heading("Theme")
                HStack(spacing: 30) {
                    ForEach(LookMode.allCases) { m in
                        TVModeTile(mode: m, look: look, selected: inUse && m == look.mode) {
                            var next = look
                            next.mode = m
                            choose("mode-\(m.rawValue)") { app.chooseLook(next) }
                        }
                        .focused($focus, equals: "mode-\(m.rawValue)")
                    }
                }
                .focusSection()
                Text(look.tvModeLine()).font(.callout).foregroundStyle(Theme.secondary)

                ForEach(lightNow ? [true, false] : [false, true], id: \.self) { light in
                    heading(light ? "Light palettes" : "Dark palettes")
                    paletteRow(light: light, look: look, lightNow: lightNow)
                }

                heading("Accent")
                accents(shown)
                if let n = Look.accentNote(look: look, accent: app.settings.accent, systemDark: systemDark) {
                    Text(n).font(.callout).foregroundStyle(Theme.secondary).frame(maxWidth: 1400, alignment: .leading)
                }

                TVThemeDice(focus: $focus) { id in app.appearanceAnchor = (id, Date()) }
                    .padding(.top, 20)
                Text("The same palettes and accents as Dipash for iPhone and Android; a backup or Send my setup carries them both ways.")
                    .font(.caption).foregroundStyle(Theme.secondary)
            }
            .padding(.horizontal, 80)
            .padding(.vertical, 60)
        }
        .task {
            // Back on the tile last pressed after the look redrew the screens.
            guard let a = app.appearanceAnchor, Date().timeIntervalSince(a.at) < 3 else { return }
            try? await Task.sleep(nanoseconds: 120_000_000)
            focus = a.id
        }
    }

    private func heading(_ s: String) -> some View {
        Text(Theme.journal ? s.uppercased() : s)
            .font(Theme.journal ? Theme.ui(24, .semibold) : .headline)
            .tracking(Theme.journal ? 3 : 0)
            .foregroundStyle(Theme.journal ? Theme.gold : Theme.text)
            .padding(.top, 14)
    }

    private func choose(_ id: String, _ change: () -> Void) {
        app.appearanceAnchor = (id, Date())
        change()
    }

    /// One side's palettes in a row that moves sideways with the remote.
    private func paletteRow(light: Bool, look: Look, lightNow: Bool) -> some View {
        let list = light ? AppPalette.lightPalettes : AppPalette.darkPalettes
        let kept = light ? look.light : look.dark
        return ScrollView(.horizontal) {
            HStack(spacing: 30) {
                ForEach(list) { p in
                    let id = "\(light ? "light" : "dark")-\(p.rawValue)"
                    TVPaletteTile(palette: p, light: light, selected: inUse && kept == p, onScreen: inUse && kept == p && light == lightNow,
                                  black: !light && look.mode == .black) {
                        choose(id) { app.chooseLook(look.choose(p, light: light), accent: p.ownAccent) }
                    }
                    .focused($focus, equals: id)
                }
            }
            .padding(.vertical, 24)
            .padding(.horizontal, 6)
        }
        .scrollClipDisabled()
        .focusSection()
    }

    private func accents(_ shown: PaletteValues) -> some View {
        ScrollView(.horizontal) {
            HStack(spacing: 22) {
                ForEach(AccentChoice.allCases) { a in
                    let id = "accent-\(a.rawValue)"
                    TVAccentDot(accent: a, on: shown, selected: inUse && a == app.settings.accent, enabled: a.offeredOn(shown)) {
                        choose(id) { app.chooseAccent(a) }
                    }
                    .focused($focus, equals: id)
                }
            }
            .padding(.vertical, 20)
            .padding(.horizontal, 6)
        }
        .scrollClipDisabled()
        .focusSection()
    }
}

/// A mode as a small picture: the page of the palette it shows, a card and its accent.
private struct TVModeTile: View {
    let mode: LookMode
    let look: Look
    let selected: Bool
    let action: () -> Void

    var body: some View {
        let dark = look.dark.darkVariant ?? .obsidian
        let light = look.light.lightVariant ?? .lumiere
        let p: PaletteValues = mode == .light ? light : (mode == .black ? dark.black : dark)
        Button(action: action) {
            VStack(spacing: 12) {
                ZStack {
                    if mode == .auto {
                        HStack(spacing: 0) { Color(hex: light.background); Color(hex: dark.background) }
                    } else {
                        Color(hex: p.background)
                    }
                    VStack {
                        HStack {
                            RoundedRectangle(cornerRadius: 8).fill(Color(hex: mode == .auto ? light.elevated : p.elevated)).frame(width: 60, height: 76)
                            Spacer(minLength: 0)
                        }
                        Spacer(minLength: 0)
                        HStack {
                            Spacer(minLength: 0)
                            Capsule().fill(Color(hex: mode == .auto ? dark.accent : p.accent)).frame(width: 64, height: 18)
                        }
                    }
                    .padding(18)
                }
                .frame(width: 250, height: 150)
                .clipShape(RoundedRectangle(cornerRadius: 18, style: .continuous))
                .overlay(RoundedRectangle(cornerRadius: 18, style: .continuous).stroke(selected ? Theme.gold : Theme.divider, lineWidth: selected ? 5 : 1))
                Text(mode.label).font(.callout.weight(.semibold)).foregroundStyle(selected ? Theme.text : Theme.secondary)
            }
            .padding(16)
        }
        .buttonStyle(.card)
        .accessibilityLabel("\(mode.label): \(mode.line)")
        .accessibilityAddTraits(selected ? .isSelected : [])
    }
}

/// A palette as a tile: its page, a card with a line of its text, and its accent; ringed when it is the one kept for
/// its side, with a tick when it is the one on screen.
private struct TVPaletteTile: View {
    let palette: AppPalette
    let light: Bool
    let selected: Bool
    let onScreen: Bool
    let black: Bool
    let action: () -> Void

    var body: some View {
        let base = palette.variant(light: light) ?? (light ? PaletteValues.lumiere : PaletteValues.obsidian)
        let p = black ? base.black : base
        Button(action: action) {
            VStack(spacing: 10) {
                ZStack(alignment: .topLeading) {
                    Color(hex: p.background)
                    VStack(alignment: .leading, spacing: 0) {
                        RoundedRectangle(cornerRadius: 2).fill(Color(hex: p.text)).frame(width: 90, height: 8)
                        Spacer(minLength: 0)
                        RoundedRectangle(cornerRadius: 2).fill(Color(hex: p.textSecondary)).frame(width: 58, height: 8)
                    }
                    .padding(10)
                    .frame(width: 120, height: 64, alignment: .topLeading)
                    .background(Color(hex: p.elevated), in: RoundedRectangle(cornerRadius: 8))
                    .padding(16)
                    Capsule().fill(Color(hex: p.accent)).frame(width: 52, height: 16)
                        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .bottomTrailing)
                        .padding(16)
                    if onScreen {
                        Image(systemName: "checkmark").font(.system(size: 26, weight: .bold)).foregroundStyle(Color(hex: p.text))
                            .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topTrailing)
                            .padding(14)
                    }
                }
                .frame(width: 220, height: 140)
                .clipShape(RoundedRectangle(cornerRadius: 18, style: .continuous))
                .overlay(RoundedRectangle(cornerRadius: 18, style: .continuous).stroke(selected ? Theme.gold : Theme.divider, lineWidth: selected ? 5 : 1))
                Text(palette.label).font(.caption.weight(.medium)).foregroundStyle(selected ? Theme.text : Theme.secondary)
                    .lineLimit(1).frame(width: 220)
            }
            .padding(14)
        }
        .buttonStyle(.card)
        .accessibilityLabel("\(palette.label), \(light ? "light" : "dark")")
        .accessibilityAddTraits(selected ? .isSelected : [])
    }
}

/// An accent as a dot in its tone on the palette shown; dimmed, and not pressable, when that palette doesn't offer it.
private struct TVAccentDot: View {
    let accent: AccentChoice
    let on: PaletteValues
    let selected: Bool
    let enabled: Bool
    let action: () -> Void

    var body: some View {
        let colour = accent.on(on)
        Button(action: action) {
            VStack(spacing: 8) {
                Circle().fill(Color(hex: colour))
                    .frame(width: 72, height: 72)
                    .overlay {
                        if accent == .signature {
                            Image(systemName: "sparkle").font(.system(size: 26, weight: .bold)).foregroundStyle(Color(hex: on.onAccent(for: colour)))
                        }
                    }
                    .overlay(Circle().stroke(Theme.text, lineWidth: selected ? 5 : 0).padding(-8))
                Text(accent.label).font(.caption2).foregroundStyle(selected ? Theme.text : Theme.secondary).lineLimit(1)
            }
            .padding(16)
            .opacity(enabled ? 1 : 0.3)
        }
        .buttonStyle(.card)
        .disabled(!enabled)
        .accessibilityLabel(accent.label)
        .accessibilityAddTraits(selected ? .isSelected : [])
    }
}

/// The theme dice (Android `ThemeDiceRow`, the iPhone's ThemeDiceRow). Select: a random readable look, at once, named
/// in a message with Undo for six seconds. Press and hold: back to the look before the roll (as the iPhone's long press).
private struct TVThemeDice: View {
    @EnvironmentObject var app: AppModel
    var focus: FocusState<String?>.Binding
    let mark: (String) -> Void

    var body: some View {
        VStack(alignment: .leading, spacing: 18) {
            HStack(spacing: 30) {
                Button { mark("dice"); app.rollThemeDice(systemDark: true) } label: {
                    HStack(spacing: 22) {
                        Image(systemName: "die.face.5").font(.system(size: 44)).foregroundStyle(Theme.gold)
                        VStack(alignment: .leading, spacing: 4) {
                            Text("Theme dice").font(.headline)
                            Text(app.themeDice.previous == nil
                                 ? "A random readable look: palette and accent."
                                 : "A random readable look: palette and accent. Press and hold to go back.")
                                .font(.caption).foregroundStyle(Theme.secondary)
                        }
                    }
                    .padding(.vertical, 8)
                }
                .focused(focus, equals: "dice")
                .contextMenu {
                    if app.themeDice.previous != nil {
                        Button("Back to your previous look") { back() }
                    }
                }
                if let note = app.diceNote, note.undoable {
                    Button("Undo") { back() }.focused(focus, equals: "dice-undo")
                }
            }
            .focusSection()
            if let note = app.diceNote {
                Text(note.text).font(.headline).foregroundStyle(Theme.text)
            }
        }
        // The message goes six seconds after it was shown (a new one starts the count again).
        .task(id: app.diceNote) {
            guard let note = app.diceNote else { return }
            let left = max(0, 6 - Date().timeIntervalSince(note.shown))
            try? await Task.sleep(nanoseconds: UInt64(left * 1_000_000_000))
            if !Task.isCancelled, app.diceNote == note { app.diceNote = nil }
        }
    }

    private func back() {
        guard app.themeDice.previous != nil else { return }
        mark("dice")
        app.themeDiceBack()
    }
}

import SwiftUI

/// Settings → Appearance's looks (Android `AppearanceLooks`): the mode (Light, Dark, Black, Auto), the dark and light
/// palettes as swatches (the side on screen first), the accents, and the theme dice. Every choice changes the look at
/// once. The palettes, accents and rules live in Core (Looks.swift, Palette.swift).
struct AppearanceLooks: View {
    @EnvironmentObject var app: AppModel
    @Environment(\.colorScheme) private var scheme
    /// False while the Journal shows its own colours (Ink, Paper, Noir): then no mode, palette or accent is marked as
    /// chosen, because none of them is on screen.
    var inUse: Bool = true

    private var systemDark: Bool { scheme == .dark }

    var body: some View {
        let look = app.settings.look
        let shown = look.palette(systemDark: systemDark)
        let lightNow = look.isLight(systemDark: systemDark)
        Section {
            HStack(spacing: 8) {
                ForEach(LookMode.allCases) { m in
                    ModeTile(mode: m, look: look, selected: inUse && m == look.mode) {
                        Haptics.tap()
                        var next = look
                        next.mode = m
                        app.appearanceAnchor = ("theme", Date())
                        app.chooseLook(next)
                    }
                }
            }
            .padding(.vertical, 4)
            .id("theme")
        } header: { Text("Theme") } footer: {
            Text(look.mode.line + (look.mode == .auto ? ": \(look.light.label) by day, \(look.dark.label) at night." : "."))
        }
        ForEach(lightNow ? [true, false] : [false, true], id: \.self) { light in
            Section {
                PaletteRow(light: light, look: look, inUse: inUse, lightNow: lightNow) { p in
                    Haptics.tap()
                    app.appearanceAnchor = (light ? "palettes-light" : "palettes-dark", Date())
                    app.chooseLook(look.choose(p, light: light), accent: p.ownAccent)
                }
                .id(light ? "palettes-light" : "palettes-dark")
            } header: { Text(light ? "Light palettes" : "Dark palettes") }
        }
        Section {
            LazyVGrid(columns: [GridItem(.adaptive(minimum: 40), spacing: 6)], spacing: 8) {
                ForEach(AccentChoice.allCases) { a in
                    AccentSwatch(accent: a, on: shown, selected: inUse && a == app.settings.accent, enabled: a.offeredOn(shown)) {
                        Haptics.tap()
                        app.appearanceAnchor = ("accent", Date())
                        app.chooseAccent(a)
                    }
                }
            }
            .padding(.vertical, 4)
            .id("accent")
        } header: { Text("Accent") } footer: {
            if let n = accentNote(look: look, shown: shown) { Text(n) }
        }
        Section {
            ThemeDiceRow().id("dice")
        } footer: {
            Text("The same palettes and accents as Dipash for Android; a backup or sync carries them both ways.")
        }
    }

    private func accentNote(look: Look, shown: PaletteValues) -> String? {
        if shown.ownAccentOnly {
            return "\(look.active(systemDark: systemDark).label) keeps its own accent; your accent returns with the other palettes."
        }
        if !shown.dark {
            return "On light palettes the accents take a deeper tone, so text stays readable. The greyed ones are for dark palettes"
                + (app.settings.accent.offeredOn(shown) ? "." : "; until then the palette's own accent is used.")
        }
        return nil
    }
}

/// One side's palettes in a row that scrolls sideways; the palette kept for that side starts in view.
private struct PaletteRow: View {
    let light: Bool
    let look: Look
    let inUse: Bool
    let lightNow: Bool
    let pick: (AppPalette) -> Void

    var body: some View {
        let list = light ? AppPalette.lightPalettes : AppPalette.darkPalettes
        let kept = light ? look.light : look.dark
        ScrollViewReader { proxy in
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 8) {
                    ForEach(list) { p in
                        PaletteSwatch(palette: p, light: light, selected: inUse && kept == p, onScreen: inUse && kept == p && light == lightNow,
                                      black: !light && look.mode == .black) { pick(p) }
                            .id(p)
                    }
                }
                .padding(.vertical, 4)
            }
            .onAppear { proxy.scrollTo(kept, anchor: .center) }
        }
    }
}

/// A small preview of a mode: the page of the palette it shows, a card and its accent.
private struct ModeTile: View {
    let mode: LookMode
    let look: Look
    let selected: Bool
    let action: () -> Void

    var body: some View {
        let dark = look.dark.darkVariant ?? .obsidian
        let light = look.light.lightVariant ?? .lumiere
        let p: PaletteValues = mode == .light ? light : (mode == .black ? dark.black : dark)
        Button(action: action) {
            VStack(spacing: 6) {
                ZStack {
                    if mode == .auto {
                        HStack(spacing: 0) {
                            Color(hex: light.background)
                            Color(hex: dark.background)
                        }
                    } else {
                        Color(hex: p.background)
                    }
                    VStack {
                        HStack {
                            RoundedRectangle(cornerRadius: 4).fill(Color(hex: mode == .auto ? light.elevated : p.elevated)).frame(width: 20, height: 26)
                            Spacer(minLength: 0)
                        }
                        Spacer(minLength: 0)
                        HStack {
                            Spacer(minLength: 0)
                            Capsule().fill(Color(hex: mode == .auto ? dark.accent : p.accent)).frame(width: 22, height: 7)
                        }
                    }
                    .padding(8)
                }
                .frame(height: 56)
                .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
                .overlay(RoundedRectangle(cornerRadius: 12, style: .continuous).stroke(selected ? Theme.gold : Theme.divider, lineWidth: selected ? 2 : 1))
                Text(mode.label).font(.caption.weight(.semibold)).foregroundStyle(selected ? Theme.text : Theme.secondary)
            }
            .frame(maxWidth: .infinity)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityLabel("\(mode.label): \(mode.line)")
        .accessibilityAddTraits(selected ? .isSelected : [])
    }
}

/// A palette's swatch: its page, a card with a line of its text, and its accent; ringed when it is the one kept for its
/// side, with a tick when it is the one on screen.
private struct PaletteSwatch: View {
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
            VStack(spacing: 5) {
                ZStack(alignment: .topLeading) {
                    Color(hex: p.background)
                    VStack(alignment: .leading, spacing: 0) {
                        RoundedRectangle(cornerRadius: 1).fill(Color(hex: p.text)).frame(width: 34, height: 3)
                        Spacer(minLength: 0)
                        RoundedRectangle(cornerRadius: 1).fill(Color(hex: p.textSecondary)).frame(width: 22, height: 3)
                    }
                    .padding(4)
                    .frame(width: 44, height: 24, alignment: .topLeading)
                    .background(Color(hex: p.elevated), in: RoundedRectangle(cornerRadius: 4))
                    .padding(7)
                    Capsule().fill(Color(hex: p.accent)).frame(width: 20, height: 7)
                        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .bottomTrailing)
                        .padding(7)
                    if onScreen {
                        Image(systemName: "checkmark").font(.system(size: 11, weight: .bold)).foregroundStyle(Color(hex: p.text))
                            .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topTrailing)
                            .padding(6)
                    }
                }
                .frame(width: 84, height: 58)
                .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
                .overlay(RoundedRectangle(cornerRadius: 12, style: .continuous)
                    .stroke(selected ? Theme.gold : Theme.divider, lineWidth: selected ? 2.5 : 1))
                Text(palette.label).font(.caption2.weight(.medium)).foregroundStyle(selected ? Theme.text : Theme.secondary)
                    .lineLimit(1).frame(width: 84)
            }
        }
        .buttonStyle(.plain)
        .accessibilityLabel("\(palette.label), \(light ? "light" : "dark")")
        .accessibilityAddTraits(selected ? .isSelected : [])
    }
}

/// An accent as a dot in its tone on the palette shown; greyed when that palette doesn't offer it.
private struct AccentSwatch: View {
    let accent: AccentChoice
    let on: PaletteValues
    let selected: Bool
    let enabled: Bool
    let action: () -> Void

    var body: some View {
        let colour = accent.on(on)
        Button(action: action) {
            Circle().fill(Color(hex: colour))
                .frame(width: 28, height: 28)
                .overlay {
                    // Signature: the palette's own accent, marked so it reads as "the palette's", not one more colour.
                    if accent == .signature {
                        Image(systemName: "sparkle").font(.system(size: 11, weight: .bold)).foregroundStyle(Color(hex: on.onAccent(for: colour)))
                    }
                }
                .overlay(Circle().stroke(Theme.text, lineWidth: selected ? 2 : 0).padding(-4))
                .padding(5)
                .opacity(enabled ? 1 : 0.3)
        }
        .buttonStyle(.plain)
        .disabled(!enabled)
        .accessibilityLabel(accent.label)
        .accessibilityAddTraits(selected ? .isSelected : [])
    }
}

/// The theme dice (Android `ThemeDiceRow`). One tap: a random readable look, at once, named in a message with Undo for
/// six seconds. Long press: back to the look before the roll. The message lives in AppModel, because the look change
/// redraws every screen.
struct ThemeDiceRow: View {
    @EnvironmentObject var app: AppModel
    @Environment(\.colorScheme) private var scheme

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack(spacing: 14) {
                Image(systemName: "die.face.5").font(.system(size: 26)).foregroundStyle(Theme.gold)
                VStack(alignment: .leading, spacing: 2) {
                    Text("Theme dice").foregroundStyle(Theme.text)
                    Text("A random readable look: palette and accent. Long-press to go back.").font(.caption).foregroundStyle(Theme.secondary)
                }
                Spacer(minLength: 0)
            }
            .contentShape(Rectangle())
            .onTapGesture { roll() }
            .onLongPressGesture { back() }
            .accessibilityElement(children: .combine)
            .accessibilityAddTraits(.isButton)
            .accessibilityHint("Rolls a random theme")
            .accessibilityAction { roll() }
            .accessibilityAction(named: "Back to the previous theme") { back() }
            if let note = app.diceNote {
                HStack {
                    Text(note.text).font(.subheadline).foregroundStyle(Theme.text)
                    Spacer(minLength: 8)
                    if note.undoable { Button("Undo") { back() }.buttonStyle(.borderless) }
                }
                .padding(.leading, 12).padding(.trailing, 6).padding(.vertical, 8)
                .background(Theme.surfaceHigh, in: RoundedRectangle(cornerRadius: 10, style: .continuous))
            }
        }
        .padding(.vertical, 4)
        // The message goes six seconds after it was shown (a new one starts the count again).
        .task(id: app.diceNote) {
            guard let note = app.diceNote else { return }
            let left = max(0, 6 - Date().timeIntervalSince(note.shown))
            try? await Task.sleep(nanoseconds: UInt64(left * 1_000_000_000))
            if !Task.isCancelled, app.diceNote == note { app.diceNote = nil }
        }
    }

    private func roll() {
        Haptics.tap()
        app.appearanceAnchor = ("dice", Date())
        app.rollThemeDice(systemDark: scheme == .dark)
    }

    private func back() {
        guard app.themeDice.previous != nil else { return }
        Haptics.tap()
        app.appearanceAnchor = ("dice", Date())
        app.themeDiceBack()
    }
}

/// A Journal palette as a tile: its page, a card and its accent ("Your theme" shows the look and accent).
struct JournalPaletteTile: View {
    @EnvironmentObject var app: AppModel
    @Environment(\.colorScheme) private var scheme
    let palette: JournalPalette
    let selected: Bool
    let action: () -> Void

    var body: some View {
        let p = palette.values ?? app.settings.look.palette(systemDark: scheme == .dark)
        let accent = palette.values == nil ? app.settings.accent.on(p) : p.accent
        Button(action: action) {
            VStack(spacing: 6) {
                ZStack {
                    Color(hex: p.background)
                    VStack {
                        HStack {
                            RoundedRectangle(cornerRadius: 4).fill(Color(hex: p.elevated)).frame(width: 20, height: 26)
                            Spacer(minLength: 0)
                        }
                        Spacer(minLength: 0)
                        HStack {
                            Spacer(minLength: 0)
                            Capsule().fill(Color(hex: accent)).frame(width: 22, height: 7)
                        }
                    }
                    .padding(8)
                }
                .frame(height: 56)
                .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
                .overlay(RoundedRectangle(cornerRadius: 12, style: .continuous).stroke(selected ? Theme.gold : Theme.divider, lineWidth: selected ? 2 : 1))
                Text(palette.label).font(.caption.weight(.semibold)).foregroundStyle(selected ? Theme.text : Theme.secondary).lineLimit(1)
            }
            .frame(maxWidth: .infinity)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityLabel("\(palette.label): \(palette.line)")
        .accessibilityAddTraits(selected ? .isSelected : [])
    }
}

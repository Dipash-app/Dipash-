import SwiftUI

/// Theme and accent, at the top of Settings (Android Settings → Appearance). Changing them redraws the app at once.
struct ThemeSection: View {
    @EnvironmentObject var app: AppModel

    var body: some View {
        Section {
            Picker("Theme", selection: $app.settings.theme) {
                ForEach(ThemeMode.allCases) { m in Text(m.label).tag(m) }
            }
            VStack(alignment: .leading, spacing: 10) {
                Text("Accent").foregroundStyle(Theme.text)
                HStack(spacing: 12) {
                    ForEach(AccentChoice.allCases) { a in
                        Button {
                            Haptics.tap()
                            app.settings.accent = a
                        } label: {
                            Circle().fill(Color(hex: a.on(Theme.palette)))
                                .frame(width: 30, height: 30)
                                .overlay(Circle().stroke(Theme.text, lineWidth: app.settings.accent == a ? 2 : 0).padding(-4))
                                .padding(4)
                        }
                        .buttonStyle(.plain)
                        .accessibilityLabel(a.label)
                        .accessibilityAddTraits(app.settings.accent == a ? .isSelected : [])
                    }
                }
            }
            .padding(.vertical, 4)
        } header: { Text("Look") } footer: {
            Text("\(app.settings.theme.line) · \(app.settings.accent.label) accent. The same themes as Dipash for Android.")
        }
    }
}

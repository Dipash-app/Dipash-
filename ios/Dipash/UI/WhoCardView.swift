import SwiftUI

/// Batch G: Who's who on screen (iPhone, iPad and Apple TV). When a subtitle line names one of the first 15 billed
/// characters (PlayerModel.whoTick), a small card slides in at the right edge, in the upper third: round photo, the
/// character's name and "played by …". Or, with the Ring setting, just the photo with a soft ring that pulses twice
/// (tap it for the card on iPhone and iPad). Reduce Motion: it fades instead. Hidden while the controls or a panel
/// are open, while locked and in picture in picture. On Apple TV it never takes the remote.
struct WhoCardOverlay: View {
    @ObservedObject var model: PlayerModel
    var tv = false
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    var body: some View {
        ZStack(alignment: .topTrailing) {
            Color.clear.allowsHitTesting(false)
            if let c = model.whoCard, visible {
                Group {
                    if c.ring { ring(c) } else { card(c) }
                }
                .id(c.id)
                .transition(reduceMotion ? AnyTransition.opacity : AnyTransition.move(edge: .trailing).combined(with: .opacity))
            }
        }
        .padding(.top, tv ? 200 : 84)
        .padding(.trailing, tv ? 80 : 16)
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topTrailing)
        .animation(.easeOut(duration: 0.3), value: model.whoCard?.id)
    }

    private var visible: Bool {
        !model.showControls && model.panel.isEmpty && !model.vlc.pipActive && !model.locked && model.apple == nil
    }

    // ---------- Card ----------

    @ViewBuilder private func card(_ c: WhoCardShow) -> some View {
        let view = HStack(spacing: tv ? 22 : 12) {
            photo(c.person, size: tv ? 96 : 56)
            VStack(alignment: .leading, spacing: tv ? 6 : 2) {
                Text(character(c.person)).font(tv ? Font.headline : Font.subheadline.weight(.bold)).foregroundStyle(Color.white).lineLimit(2)
                Text("played by \(c.person.name)").font(tv ? Font.callout : Font.caption).foregroundStyle(Color.white.opacity(0.7)).lineLimit(2)
            }
        }
        .padding(.leading, tv ? 16 : 8).padding(.trailing, tv ? 30 : 16).padding(.vertical, tv ? 16 : 8)
        .frame(maxWidth: tv ? 620 : 300, alignment: .leading)
        .background(Color.black.opacity(0.62), in: Capsule())
        .overlay(Capsule().stroke(Color.white.opacity(0.12), lineWidth: 1))
        .accessibilityElement(children: .combine)
        if tv {
            view.allowsHitTesting(false)
        } else {
            view.contentShape(Capsule()).onTapGesture { model.openWho() }
                .accessibilityAddTraits(.isButton)
                .accessibilityHint("Opens Who's in this")
        }
    }

    // ---------- Ring ----------

    @ViewBuilder private func ring(_ c: WhoCardShow) -> some View {
        let r = WhoRing(person: c.person, size: tv ? 72 : 44, still: reduceMotion)
        if tv {
            r.allowsHitTesting(false)
        } else {
            r.contentShape(Circle()).onTapGesture { model.expandWho() }
                .accessibilityLabel("\(character(c.person)), played by \(c.person.name)")
                .accessibilityAddTraits(.isButton)
        }
    }

    private func character(_ p: Person) -> String {
        let r = (p.role ?? "").replacingOccurrences(of: "\\s*\\([^)]*\\)", with: "", options: .regularExpression)
            .trimmingCharacters(in: .whitespaces)
        return r.isEmpty ? p.name : r
    }

    fileprivate static func photoView(_ p: Person, size: CGFloat) -> some View {
        ZStack {
            Circle().fill(Color.white.opacity(0.15))
            Image(systemName: "person.fill").font(.system(size: size * 0.45)).foregroundStyle(Color.white.opacity(0.6))
            if p.photo != nil {
                RemoteImage(url: p.photo, requestWidth: 185, maxPixels: 300) { Color.clear }
            }
        }
        .frame(width: size, height: size)
        .clipShape(Circle())
    }

    private func photo(_ p: Person, size: CGFloat) -> some View { Self.photoView(p, size: size) }
}

/// The round photo with a soft glowing ring that pulses twice.
private struct WhoRing: View {
    let person: Person
    let size: CGFloat
    let still: Bool
    @State private var pulse = false

    var body: some View {
        WhoCardOverlay.photoView(person, size: size)
            .overlay(Circle().stroke(Theme.gold, lineWidth: 2))
            .background(
                Circle().fill(Theme.gold.opacity(0.35))
                    .scaleEffect(pulse ? 1.45 : 1)
                    .opacity(pulse ? 0 : 0.9)
                    .blur(radius: 4)
            )
            .shadow(color: Theme.gold.opacity(0.5), radius: 8)
            .onAppear {
                guard !still else { return }
                withAnimation(.easeOut(duration: 0.9).repeatCount(2, autoreverses: false)) { pulse = true }
            }
    }
}

import SwiftUI

/// The small line at the lower centre while a video starts ("Hunting for sources…", StartStep). It changes only
/// when the state does, cross-fading; nothing runs while it waits.
struct StartLabel: View {
    let text: String?
    var large = false

    var body: some View {
        ZStack {
            if let text {
                Text(text)
                    .font(.system(size: large ? 26 : 14, weight: .semibold))
                    .foregroundStyle(.white)
                    .padding(.horizontal, large ? 26 : 14).padding(.vertical, large ? 12 : 7)
                    .background(.black.opacity(0.6), in: Capsule())
                    .id(text)
                    .transition(.opacity.combined(with: .offset(y: 4)))
            }
        }
        .animation(.easeOut(duration: 0.2), value: text)
        .allowsHitTesting(false)
        .accessibilityHidden(text == nil)
    }
}

/// One line of the rating as the video starts: fades and slides in after the lines above it (Stagger).
struct StaggerIn: ViewModifier {
    let index: Int
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @State private var shown = false

    func body(content: Content) -> some View {
        content
            .opacity(shown ? 1 : 0)
            .offset(y: shown || reduceMotion ? 0 : 6)
            .onAppear {
                withAnimation(.easeOut(duration: reduceMotion ? 0.15 : 0.22).delay(Stagger.delay(index, reduceMotion: reduceMotion))) {
                    shown = true
                }
            }
    }
}

extension View {
    func staggerIn(_ index: Int) -> some View { modifier(StaggerIn(index: index)) }
}

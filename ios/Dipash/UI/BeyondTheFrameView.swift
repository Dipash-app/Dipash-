import SwiftUI

// INTERFACE STUB: replaced by the Beyond the Frame port. Keep these names and signatures.

/// Opens Beyond the Frame for a title (navigation value; destination in TitleDestinations).
struct FrameLink: Hashable { let title: Title }

/// The Beyond the Frame page (Journal, iPhone).
struct BeyondTheFrameView: View {
    let link: FrameLink
    var body: some View { EmptyView() }
}

/// The "BEYOND THE FRAME" block on a Journal title page; shows only with enough real material.
struct FrameTeaser: View {
    let title: Title
    var body: some View { EmptyView() }
}

/// Phase 1 "Before You Watch" card on a Journal title page (spoiler-free; hidden when empty).
struct BeforeYouWatchCard: View {
    let title: Title
    var body: some View { EmptyView() }
}

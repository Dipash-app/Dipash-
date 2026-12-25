import SwiftUI
import UIKit

// Shared by the iPhone (MomentCardSheet, shared as a PNG) and the Apple TV (shown on the screen only).

/// A shareable moment card (Android 2.13.15, Memories 2), drawn in the current theme's colours. `picture` is the scene's
/// frame, else the poster; with neither the time itself becomes the picture, so a card is never an empty frame. No
/// link, file or release name, add-on or account is ever on it (see MomentCards.data).
struct MomentCardView: View {
    let data: MomentCardData
    let shape: MomentCards.Shape
    let picture: UIImage?

    private var tall: Bool { shape == .tall }

    var body: some View {
        let h = CGFloat(shape.height)
        // Android's weights: the picture 1.5 : 1 (tall) or 0.55 : 1 (square); the time 0.9 : 1 or 0.55 : 1.
        let top = picture != nil ? (tall ? 1.5 : 0.55) : (tall ? 0.9 : 0.55)
        let topH = h * top / (top + 1)
        VStack(spacing: 0) {
            if let picture {
                Image(uiImage: picture).resizable().scaledToFill()
                    .frame(width: CGFloat(shape.width), height: topH).clipped()
                    .overlay(LinearGradient(stops: [.init(color: .clear, location: 0.6), .init(color: Theme.background, location: 1)],
                                            startPoint: .top, endPoint: .bottom))
            } else {
                VStack(alignment: .leading, spacing: 10) {
                    Spacer(minLength: 0)
                    Rectangle().fill(Theme.gold).frame(width: 36, height: 2)
                    Text(data.time).font(Theme.display(tall ? 84 : 64)).foregroundStyle(Theme.text).lineLimit(1).minimumScaleFactor(0.5)
                }
                .padding(.horizontal, 28)
                .frame(width: CGFloat(shape.width), height: topH, alignment: .leading)
            }
            VStack(alignment: .leading, spacing: 0) {
                MomentCardKicker(text: "A moment from", color: Theme.gold)
                Text(data.title).font(Theme.display(tall ? 30 : 24)).foregroundStyle(Theme.text).lineLimit(2).padding(.top, 4)
                let detail = MomentCards.detail(data, hasPicture: picture != nil)
                if !detail.isEmpty { Text(detail).font(Theme.ui(12)).foregroundStyle(Theme.secondary).padding(.top, 2) }
                if let words = data.line {
                    Text("\u{201C}\(words)\u{201D}").font(Theme.display(tall ? 24 : 19)).italic().foregroundStyle(Theme.text)
                        .lineLimit(tall ? 5 : 3).padding(.top, tall ? 18 : 10)
                }
                // The square card keeps to one: the line, or the note when there's no line.
                if let note = data.note, tall || data.line == nil {
                    Text(note).font(Theme.ui(14)).foregroundStyle(Theme.secondary).lineLimit(2).padding(.top, 10)
                }
                Spacer(minLength: 0)
                HStack(spacing: 8) {
                    Rectangle().fill(Theme.gold).frame(width: 6, height: 6)
                    MomentCardKicker(text: "Dipash", color: Theme.secondary)
                }
            }
            .padding(.horizontal, 28).padding(.top, 14).padding(.bottom, 22)
            .frame(width: CGFloat(shape.width), alignment: .leading)
            .frame(maxHeight: .infinity, alignment: .top)
        }
        .frame(width: CGFloat(shape.width), height: h)
        .background(Theme.background)
    }
}

/// The card's small capitals (the same face as the iPhone's JournalKicker, kept here so the Apple TV draws the same card).
private struct MomentCardKicker: View {
    let text: String
    let color: Color
    var body: some View {
        Text(text.uppercased()).font(Theme.ui(11, .semibold, relativeTo: .caption)).tracking(1.6).foregroundStyle(color)
    }
}

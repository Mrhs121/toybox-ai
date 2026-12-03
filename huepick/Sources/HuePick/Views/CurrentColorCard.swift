import HuePickCore
import SwiftUI

struct CurrentColorCard: View {
    @ObservedObject var store: ColorStore

    private var cardTextColor: Color {
        store.current.bestTextColor == .white ? .white : .black
    }

    private var cardSecondaryColor: Color {
        store.current.secondaryTextColor
    }

    private var valueFontSize: CGFloat {
        switch store.format {
        case .hex: 30
        case .rgb: 23
        case .hsl, .hsb: 22
        }
    }

    var body: some View {
        ZStack {
            RoundedRectangle(cornerRadius: 18, style: .continuous)
                .fill(store.current.swiftUIColor)

            LinearGradient(
                colors: [.clear, .black.opacity(0.14)],
                startPoint: .center,
                endPoint: .bottom
            )
            .clipShape(RoundedRectangle(cornerRadius: 18, style: .continuous))

            VStack(spacing: 0) {
                HStack(alignment: .top) {
                    Text("当前颜色")
                        .font(.system(size: 9.5, weight: .semibold))
                        .tracking(1.1)
                        .foregroundStyle(cardTextColor.opacity(0.9))
                        .padding(.horizontal, 8)
                        .padding(.vertical, 4)
                        .background(cardTextColor.opacity(0.13), in: Capsule())

                    Spacer(minLength: 8)

                    Button {
                        store.toggleFavorite()
                    } label: {
                        Image(systemName: store.isCurrentFavorite ? "heart.fill" : "heart")
                            .font(.system(size: 12.5, weight: .semibold))
                            .foregroundStyle(cardTextColor)
                            .frame(width: 28, height: 28)
                            .background(cardTextColor.opacity(0.13), in: Circle())
                    }
                    .buttonStyle(HoverScaleButtonStyle())
                    .help(store.isCurrentFavorite ? "取消收藏" : "收藏当前颜色")
                }

                Spacer(minLength: 12)

                HStack(alignment: .bottom, spacing: 10) {
                    VStack(alignment: .leading, spacing: 5) {
                        Button {
                            store.copyCurrent()
                        } label: {
                            Text(store.format.formatted(store.current))
                                .font(.system(size: valueFontSize, weight: .bold, design: .rounded))
                                .monospacedDigit()
                                .lineLimit(1)
                                .minimumScaleFactor(0.58)
                                .foregroundStyle(cardTextColor)
                                .contentTransition(.numericText())
                                .frame(maxWidth: .infinity, alignment: .leading)
                        }
                        .buttonStyle(.plain)
                        .help("点击复制 \(store.format.title)")

                        Text("RGB \(store.current.rgb255Description)")
                            .font(.system(size: 10, weight: .medium, design: .monospaced))
                            .foregroundStyle(cardSecondaryColor)
                    }

                    Button {
                        store.copyCurrent()
                    } label: {
                        Image(systemName: "doc.on.doc")
                            .font(.system(size: 11.5, weight: .semibold))
                            .foregroundStyle(cardTextColor)
                            .frame(width: 30, height: 30)
                            .background(.ultraThinMaterial, in: Circle())
                            .overlay(Circle().strokeBorder(cardTextColor.opacity(0.18)))
                    }
                    .buttonStyle(HoverScaleButtonStyle())
                    .help("复制 \(store.format.title)")
                }
            }
            .padding(12)
        }
        .frame(height: 158)
        .clipShape(RoundedRectangle(cornerRadius: 18, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 18, style: .continuous)
                .strokeBorder(Color.white.opacity(0.14), lineWidth: 1)
        )
        .shadow(color: store.current.swiftUIColor.opacity(0.22), radius: 14, y: 7)
        .animation(.easeInOut(duration: 0.22), value: store.current)
    }
}

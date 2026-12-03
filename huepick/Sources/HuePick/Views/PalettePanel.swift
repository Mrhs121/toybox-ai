import HuePickCore
import SwiftUI

struct PalettePanel: View {
    @ObservedObject var store: ColorStore
    @Binding var scheme: HarmonyScheme

    private var harmonyColors: [HueColor] {
        scheme.colors(for: store.current)
    }

    private var shadeColors: [HueColor] {
        store.current.shadeScale(steps: 9)
    }

    var body: some View {
        VStack(spacing: 8) {
            HStack(spacing: 8) {
                SectionLabel("配色方案")

                Spacer(minLength: 4)

                Menu {
                    ForEach(HarmonyScheme.allCases) { option in
                        Button {
                            scheme = option
                        } label: {
                            if scheme == option {
                                Label(option.title, systemImage: "checkmark")
                            } else {
                                Text(option.title)
                            }
                        }
                    }
                } label: {
                    HStack(spacing: 4) {
                        Text(scheme.title)
                        Image(systemName: "chevron.down")
                            .font(.system(size: 7, weight: .bold))
                    }
                    .font(.system(size: 10, weight: .semibold))
                    .foregroundStyle(Brand.indigo)
                    .padding(.horizontal, 8)
                    .padding(.vertical, 4)
                    .background(Brand.indigo.opacity(0.09), in: Capsule())
                }
                .menuStyle(.borderlessButton)
                .menuIndicator(.hidden)
                .fixedSize()
                .help("选择配色规则")
            }

            HStack(spacing: 5) {
                ForEach(Array(harmonyColors.enumerated()), id: \.offset) { _, color in
                    HarmonySwatch(color: color) {
                        store.copy(color)
                    }
                }
            }
            .frame(height: 62)

            HStack(spacing: 8) {
                SectionLabel("明度梯度", trailing: "9 级")
                Spacer()
                Text("点击任意色块复制")
                    .font(.system(size: 8.5))
                    .foregroundStyle(.tertiary)
            }
            .padding(.top, 1)

            HStack(spacing: 3) {
                ForEach(Array(shadeColors.enumerated()), id: \.offset) { _, color in
                    Button {
                        store.copy(color)
                    } label: {
                        RoundedRectangle(cornerRadius: 4, style: .continuous)
                            .fill(color.swiftUIColor)
                            .frame(maxWidth: .infinity)
                            .frame(height: 24)
                            .overlay(
                                RoundedRectangle(cornerRadius: 4, style: .continuous)
                                    .strokeBorder(Color.primary.opacity(0.07), lineWidth: 0.7)
                            )
                    }
                    .buttonStyle(HoverScaleButtonStyle())
                    .help(color.hex)
                }
            }

            HStack(spacing: 8) {
                SectionLabel("对比度", trailing: "WCAG")
                Spacer()
            }
            .padding(.top, 1)

            HStack(spacing: 6) {
                ContrastCard(
                    surface: .white,
                    label: "白底",
                    color: store.current,
                    rating: store.current.contrastWithWhite
                )
                ContrastCard(
                    surface: .black,
                    label: "黑底",
                    color: store.current,
                    rating: store.current.contrastWithBlack
                )
            }
        }
    }
}

private struct HarmonySwatch: View {
    let color: HueColor
    let action: () -> Void

    @State private var isHovering = false

    private var textColor: Color {
        color.bestTextColor == .white ? .white : .black
    }

    var body: some View {
        Button(action: action) {
            ZStack(alignment: .bottomLeading) {
                RoundedRectangle(cornerRadius: 10, style: .continuous)
                    .fill(color.swiftUIColor)

                LinearGradient(
                    colors: [.clear, .black.opacity(0.18)],
                    startPoint: .center,
                    endPoint: .bottom
                )
                .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))

                Text(color.hex)
                    .font(.system(size: 8.5, weight: .semibold, design: .monospaced))
                    .foregroundStyle(textColor.opacity(0.94))
                    .lineLimit(1)
                    .minimumScaleFactor(0.7)
                    .padding(.horizontal, 5)
                    .padding(.bottom, 5)

                if isHovering {
                    VStack {
                        HStack {
                            Spacer()
                            Image(systemName: "doc.on.doc")
                                .font(.system(size: 8, weight: .bold))
                                .foregroundStyle(textColor)
                                .padding(4)
                                .background(textColor.opacity(0.14), in: Circle())
                                .padding(4)
                        }
                        Spacer()
                    }
                }
            }
            .frame(maxWidth: .infinity)
            .frame(height: 58)
            .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
            .overlay(
                RoundedRectangle(cornerRadius: 10, style: .continuous)
                    .strokeBorder(Color.white.opacity(0.1), lineWidth: 0.7)
            )
            .shadow(color: color.swiftUIColor.opacity(0.18), radius: 5, y: 2)
            .scaleEffect(isHovering ? 1.025 : 1)
        }
        .buttonStyle(.plain)
        .onHover { hovering in
            withAnimation(.easeOut(duration: 0.14)) {
                isHovering = hovering
            }
        }
        .help("复制 \(color.hex)")
    }
}

private struct ContrastCard: View {
    let surface: HueColor
    let label: String
    let color: HueColor
    let rating: ContrastRating

    var body: some View {
        HStack(spacing: 7) {
            ZStack {
                RoundedRectangle(cornerRadius: 7, style: .continuous)
                    .fill(surface.swiftUIColor)
                Text("Aa")
                    .font(.system(size: 13, weight: .bold, design: .rounded))
                    .foregroundStyle(color.swiftUIColor)
            }
            .frame(width: 34, height: 34)
            .overlay(
                RoundedRectangle(cornerRadius: 7, style: .continuous)
                    .strokeBorder(Color.primary.opacity(0.12), lineWidth: 0.8)
            )

            VStack(alignment: .leading, spacing: 2) {
                HStack(spacing: 4) {
                    Text(label)
                        .font(.system(size: 9, weight: .medium))
                        .foregroundStyle(.secondary)
                    Text(rating.displayValue)
                        .font(.system(size: 10.5, weight: .bold, design: .rounded))
                        .monospacedDigit()
                        .foregroundStyle(.primary)
                }

                HStack(spacing: 3) {
                    ratingBadge("AA", passes: rating.passesAA)
                    ratingBadge("AAA", passes: rating.passesAAA)
                }
            }

            Spacer(minLength: 0)
        }
        .padding(6)
        .frame(maxWidth: .infinity)
        .background(Color.primary.opacity(0.045), in: RoundedRectangle(cornerRadius: 9, style: .continuous))
    }

    private func ratingBadge(_ text: String, passes: Bool) -> some View {
        Text(text)
            .font(.system(size: 7, weight: .bold))
            .foregroundStyle(passes ? Brand.mint : Color.secondary.opacity(0.55))
            .padding(.horizontal, 3.5)
            .padding(.vertical, 1.5)
            .background(
                (passes ? Brand.mint : Color.primary).opacity(passes ? 0.13 : 0.05),
                in: RoundedRectangle(cornerRadius: 3, style: .continuous)
            )
    }
}

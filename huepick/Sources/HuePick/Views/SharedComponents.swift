import SwiftUI

enum Brand {
    static let indigo = Color(red: 0.30, green: 0.33, blue: 0.94)
    static let deep = Color(red: 0.13, green: 0.14, blue: 0.31)
    static let mint = Color(red: 0.31, green: 0.85, blue: 0.69)

    static let buttonGradient = LinearGradient(
        colors: [deep, indigo],
        startPoint: .topLeading,
        endPoint: .bottomTrailing
    )

    static let iconGradient = LinearGradient(
        colors: [indigo, Color(red: 0.55, green: 0.34, blue: 0.94)],
        startPoint: .topLeading,
        endPoint: .bottomTrailing
    )
}

enum PanelTab: String, CaseIterable, Identifiable {
    case palette
    case recent
    case favorites

    var id: String { rawValue }

    var title: String {
        switch self {
        case .palette: "配色"
        case .recent: "最近"
        case .favorites: "收藏"
        }
    }

    var symbol: String {
        switch self {
        case .palette: "circle.grid.cross"
        case .recent: "clock.arrow.circlepath"
        case .favorites: "heart"
        }
    }
}

struct HoverScaleButtonStyle: ButtonStyle {
    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .scaleEffect(configuration.isPressed ? 0.96 : 1)
            .opacity(configuration.isPressed ? 0.84 : 1)
            .animation(.easeOut(duration: 0.12), value: configuration.isPressed)
    }
}

struct SectionLabel: View {
    let text: String
    var trailing: String?

    init(_ text: String, trailing: String? = nil) {
        self.text = text
        self.trailing = trailing
    }

    var body: some View {
        HStack(spacing: 6) {
            Text(text)
                .font(.system(size: 11, weight: .semibold))
                .foregroundStyle(.secondary)

            if let trailing {
                Text(trailing)
                    .font(.system(size: 9, weight: .medium, design: .monospaced))
                    .foregroundStyle(.tertiary)
            }
        }
    }
}

struct EmptyLibraryView: View {
    let tab: PanelTab

    var body: some View {
        VStack(spacing: 7) {
            Image(systemName: tab == .favorites ? "heart" : "clock.arrow.circlepath")
                .font(.system(size: 22, weight: .light))
                .foregroundStyle(.tertiary)

            Text(tab == .favorites ? "还没有收藏颜色" : "还没有取过颜色")
                .font(.system(size: 11, weight: .medium))
                .foregroundStyle(.secondary)

            Text(tab == .favorites ? "点亮色卡右上角的爱心即可收藏" : "按 ⌥⌘C 或点击上方按钮开始取色")
                .font(.system(size: 9.5))
                .foregroundStyle(.tertiary)
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
    }
}

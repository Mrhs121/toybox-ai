import HuePickCore
import SwiftUI

struct ColorLibraryPanel: View {
    @ObservedObject var store: ColorStore
    let tab: PanelTab

    private var items: [ColorItem] {
        tab == .favorites ? store.favorites : store.history
    }

    var body: some View {
        VStack(spacing: 6) {
            HStack(spacing: 6) {
                SectionLabel(
                    tab == .favorites ? "我的收藏" : "最近取色",
                    trailing: "\(items.count)"
                )

                Spacer()

                if tab == .recent, !items.isEmpty {
                    Button {
                        store.clearHistory()
                    } label: {
                        HStack(spacing: 3) {
                            Image(systemName: "trash")
                                .font(.system(size: 8, weight: .semibold))
                            Text("清空")
                                .font(.system(size: 9, weight: .medium))
                        }
                        .foregroundStyle(.secondary)
                    }
                    .buttonStyle(.plain)
                    .help("清空最近取色")
                }
            }
            .frame(height: 18)

            if items.isEmpty {
                EmptyLibraryView(tab: tab)
            } else {
                ScrollView(.vertical) {
                    LazyVStack(spacing: 2) {
                        ForEach(items) { item in
                            ColorLibraryRow(
                                item: item,
                                isFavorite: store.isFavorite(item.color),
                                onUse: {
                                    store.use(item)
                                    store.copy(item.color)
                                },
                                onToggleFavorite: {
                                    store.toggleFavorite(item.color)
                                },
                                onRemove: {
                                    if tab == .favorites {
                                        store.removeFavorite(item)
                                    } else {
                                        store.removeHistory(item)
                                    }
                                    store.showToast("已从列表移除", symbol: "minus.circle")
                                }
                            )
                        }
                    }
                    .padding(.bottom, 2)
                }
                .scrollIndicators(.hidden)
            }
        }
    }
}

private struct ColorLibraryRow: View {
    let item: ColorItem
    let isFavorite: Bool
    let onUse: () -> Void
    let onToggleFavorite: () -> Void
    let onRemove: () -> Void

    @State private var isHovering = false

    var body: some View {
        HStack(spacing: 8) {
            Button(action: onUse) {
                HStack(spacing: 8) {
                    Circle()
                        .fill(item.color.swiftUIColor)
                        .frame(width: 27, height: 27)
                        .overlay(
                            Circle()
                                .strokeBorder(Color.primary.opacity(0.12), lineWidth: 0.8)
                        )
                        .shadow(color: item.color.swiftUIColor.opacity(0.25), radius: 3, y: 1)

                    VStack(alignment: .leading, spacing: 1.5) {
                        Text(item.color.hex)
                            .font(.system(size: 10.5, weight: .semibold, design: .monospaced))
                            .foregroundStyle(.primary)
                        Text("RGB \(item.color.rgb255Description)")
                            .font(.system(size: 8.5, weight: .regular, design: .monospaced))
                            .foregroundStyle(.tertiary)
                    }

                    Spacer(minLength: 0)
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .help("使用并复制 \(item.color.hex)")

            Text(Self.timeString(for: item.createdAt))
                .font(.system(size: 8.5, weight: .regular, design: .monospaced))
                .foregroundStyle(.tertiary)
                .frame(width: 40, alignment: .trailing)

            Button(action: onToggleFavorite) {
                Image(systemName: isFavorite ? "heart.fill" : "heart")
                    .font(.system(size: 10.5, weight: .medium))
                    .foregroundStyle(isFavorite ? Brand.indigo : Color.secondary.opacity(0.7))
                    .frame(width: 22, height: 22)
                    .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .help(isFavorite ? "取消收藏" : "收藏")
        }
        .padding(.horizontal, 6)
        .padding(.vertical, 4)
        .background(
            isHovering ? Color.primary.opacity(0.05) : Color.clear,
            in: RoundedRectangle(cornerRadius: 8, style: .continuous)
        )
        .contentShape(Rectangle())
        .onHover { hovering in
            withAnimation(.easeOut(duration: 0.12)) {
                isHovering = hovering
            }
        }
        .contextMenu {
            Button("使用并复制") {
                onUse()
            }
            Button(isFavorite ? "取消收藏" : "收藏") {
                onToggleFavorite()
            }
            Divider()
            Button("从列表移除", role: .destructive) {
                onRemove()
            }
        }
    }

    private static let timeFormatter: DateFormatter = {
        let formatter = DateFormatter()
        formatter.locale = Locale(identifier: "zh_CN")
        formatter.dateFormat = "HH:mm"
        return formatter
    }()

    private static let dateFormatter: DateFormatter = {
        let formatter = DateFormatter()
        formatter.locale = Locale(identifier: "zh_CN")
        formatter.dateFormat = "M/d"
        return formatter
    }()

    private static func timeString(for date: Date) -> String {
        if Calendar.current.isDateInToday(date) {
            return timeFormatter.string(from: date)
        }
        if Calendar.current.isDateInYesterday(date) {
            return "昨天"
        }
        return dateFormatter.string(from: date)
    }
}

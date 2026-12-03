import HuePickCore
import SwiftUI

struct ContentView: View {
    @ObservedObject var store: ColorStore
    let onCapture: () -> Void
    let onColorPanel: () -> Void
    let onAbout: () -> Void
    let onQuit: () -> Void

    @AppStorage(AppPreferences.autoCopyKey) private var autoCopy = false
    @State private var tab: PanelTab = .palette
    @State private var scheme: HarmonyScheme = .analogous

    var body: some View {
        ZStack {
            VisualEffectView(material: .popover)
                .ignoresSafeArea()

            VStack(spacing: 0) {
                header
                Spacer().frame(height: 12)
                captureRow
                Spacer().frame(height: 12)
                CurrentColorCard(store: store)
                Spacer().frame(height: 10)
                formatSelector
                Spacer().frame(height: 12)
                tabBar
                Spacer().frame(height: 10)
                panel
                    .frame(height: 232)
                Spacer(minLength: 8)
                footer
            }
            .padding(.horizontal, 16)
            .padding(.top, 14)
            .padding(.bottom, 12)
        }
        .frame(width: 384, height: 648)
        .overlay(alignment: .bottom) {
            toast
        }
        .animation(.spring(response: 0.32, dampingFraction: 0.82), value: store.toast)
    }

    // MARK: - Header

    private var header: some View {
        HStack(spacing: 10) {
            ZStack {
                RoundedRectangle(cornerRadius: 9, style: .continuous)
                    .fill(Brand.iconGradient)
                Image(systemName: "eyedropper.halffull")
                    .font(.system(size: 14, weight: .semibold))
                    .foregroundStyle(.white)
            }
            .frame(width: 30, height: 30)
            .shadow(color: Brand.indigo.opacity(0.28), radius: 7, y: 3)

            VStack(alignment: .leading, spacing: 1) {
                Text("HuePick")
                    .font(.system(size: 15.5, weight: .semibold, design: .rounded))
                    .foregroundStyle(.primary)
                Text("把屏幕上的颜色收进口袋")
                    .font(.system(size: 9.5, weight: .regular))
                    .foregroundStyle(.secondary)
            }

            Spacer()

            Menu {
                Button {
                    onCapture()
                } label: {
                    Label("屏幕取色", systemImage: "eyedropper.halffull")
                }

                Button {
                    onColorPanel()
                } label: {
                    Label("系统调色板", systemImage: "slider.horizontal.3")
                }

                Divider()

                Toggle("取色后自动复制", isOn: $autoCopy)

                Button {
                    store.clearHistory()
                } label: {
                    Label("清空最近取色", systemImage: "trash")
                }

                Divider()

                Button {
                    onAbout()
                } label: {
                    Label("关于 HuePick", systemImage: "info.circle")
                }

                Button {
                    onQuit()
                } label: {
                    Label("退出 HuePick", systemImage: "power")
                }
            } label: {
                Image(systemName: "ellipsis")
                    .font(.system(size: 12, weight: .semibold))
                    .foregroundStyle(.secondary)
                    .frame(width: 28, height: 28)
                    .background(Color.primary.opacity(0.055), in: Circle())
                    .contentShape(Circle())
            }
            .menuStyle(.borderlessButton)
            .menuIndicator(.hidden)
            .fixedSize()
            .help("更多操作")
        }
        .frame(height: 32)
    }

    // MARK: - Capture

    private var captureRow: some View {
        HStack(spacing: 8) {
            Button(action: onCapture) {
                HStack(spacing: 8) {
                    Image(systemName: "eyedropper.halffull")
                        .font(.system(size: 13, weight: .semibold))

                    Text("屏幕取色")
                        .font(.system(size: 12.5, weight: .semibold))

                    Spacer(minLength: 4)

                    Text("⌥⌘C")
                        .font(.system(size: 9, weight: .medium, design: .monospaced))
                        .foregroundStyle(.white.opacity(0.78))
                        .padding(.horizontal, 6)
                        .padding(.vertical, 3)
                        .background(.white.opacity(0.13), in: Capsule())
                }
                .foregroundStyle(.white)
                .padding(.horizontal, 13)
                .frame(maxWidth: .infinity)
                .frame(height: 44)
                .background(Brand.buttonGradient, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                .overlay(
                    RoundedRectangle(cornerRadius: 12, style: .continuous)
                        .strokeBorder(Color.white.opacity(0.12), lineWidth: 0.8)
                )
                .shadow(color: Brand.indigo.opacity(0.24), radius: 9, y: 4)
                .contentShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
            }
            .buttonStyle(HoverScaleButtonStyle())
            .help("打开系统放大镜取色 (⌥⌘C)")

            Button(action: onColorPanel) {
                Image(systemName: "slider.horizontal.3")
                    .font(.system(size: 13.5, weight: .semibold))
                    .foregroundStyle(.secondary)
                    .frame(width: 44, height: 44)
                    .background(
                        RoundedRectangle(cornerRadius: 12, style: .continuous)
                            .fill(Color.primary.opacity(0.055))
                    )
                    .overlay(
                        RoundedRectangle(cornerRadius: 12, style: .continuous)
                            .strokeBorder(Color.primary.opacity(0.07), lineWidth: 0.8)
                    )
                    .contentShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
            }
            .buttonStyle(HoverScaleButtonStyle())
            .help("用系统调色板微调颜色")
        }
        .frame(height: 44)
    }

    // MARK: - Format

    private var formatSelector: some View {
        HStack(spacing: 3) {
            ForEach(ColorFormat.allCases) { format in
                Button {
                    withAnimation(.easeInOut(duration: 0.16)) {
                        store.format = format
                    }
                } label: {
                    Text(format.title)
                        .font(.system(size: 9.5, weight: .semibold))
                        .foregroundStyle(store.format == format ? Color.primary : Color.secondary)
                        .frame(maxWidth: .infinity)
                        .frame(height: 26)
                        .background {
                            RoundedRectangle(cornerRadius: 7, style: .continuous)
                                .fill(
                                    store.format == format
                                        ? Color(nsColor: .controlBackgroundColor)
                                        : Color.clear
                                )
                                .shadow(
                                    color: .black.opacity(store.format == format ? 0.1 : 0),
                                    radius: 2,
                                    y: 1
                                )
                        }
                        .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .help("以 \(format.title) 格式显示与复制")
            }
        }
        .padding(3)
        .frame(height: 32)
        .background(Color.primary.opacity(0.055), in: RoundedRectangle(cornerRadius: 9, style: .continuous))
    }

    // MARK: - Tabs

    private var tabBar: some View {
        HStack(spacing: 0) {
            ForEach(PanelTab.allCases) { item in
                Button {
                    withAnimation(.easeInOut(duration: 0.18)) {
                        tab = item
                    }
                } label: {
                    VStack(spacing: 4) {
                        HStack(spacing: 4) {
                            Image(systemName: item.symbol)
                                .font(.system(size: 8.5, weight: .medium))
                            Text(item.title)
                                .font(.system(size: 10.5, weight: tab == item ? .semibold : .medium))

                            if let count = badgeCount(for: item), count > 0 {
                                Text("\(count)")
                                    .font(.system(size: 7.5, weight: .semibold, design: .monospaced))
                                    .foregroundStyle(tab == item ? Brand.indigo : Color.secondary)
                                    .padding(.horizontal, 4)
                                    .padding(.vertical, 1)
                                    .background(
                                        (tab == item ? Brand.indigo : Color.primary).opacity(0.09),
                                        in: Capsule()
                                    )
                            }
                        }
                        .foregroundStyle(tab == item ? Color.primary : Color.secondary)

                        Capsule()
                            .fill(tab == item ? Brand.indigo : Color.clear)
                            .frame(width: 22, height: 2)
                    }
                    .frame(maxWidth: .infinity)
                    .frame(height: 32)
                    .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
            }
        }
        .overlay(alignment: .bottom) {
            Rectangle()
                .fill(Color.primary.opacity(0.07))
                .frame(height: 1)
        }
    }

    private func badgeCount(for tab: PanelTab) -> Int? {
        switch tab {
        case .palette: nil
        case .recent: store.history.count
        case .favorites: store.favorites.count
        }
    }

    @ViewBuilder
    private var panel: some View {
        switch tab {
        case .palette:
            PalettePanel(store: store, scheme: $scheme)
        case .recent, .favorites:
            ColorLibraryPanel(store: store, tab: tab)
        }
    }

    // MARK: - Footer

    private var footer: some View {
        HStack(spacing: 5) {
            Image(systemName: "eyedropper")
                .font(.system(size: 8, weight: .semibold))
            Text("⌥⌘C")
                .font(.system(size: 9, weight: .semibold, design: .monospaced))
            Text("随时取色")
                .font(.system(size: 9))
            Spacer()
            Text("sRGB")
                .font(.system(size: 8.5, weight: .medium, design: .monospaced))
                .help("颜色以 sRGB 色彩空间保存")
        }
        .foregroundStyle(.tertiary)
        .frame(height: 18)
    }

    // MARK: - Toast

    @ViewBuilder
    private var toast: some View {
        if let toast = store.toast {
            HStack(spacing: 6) {
                Image(systemName: toast.symbol)
                    .font(.system(size: 10, weight: .semibold))
                    .foregroundStyle(Brand.mint)
                Text(toast.text)
                    .font(.system(size: 10, weight: .medium))
                    .foregroundStyle(.primary)
                    .lineLimit(1)
                    .minimumScaleFactor(0.8)
            }
            .padding(.horizontal, 11)
            .padding(.vertical, 7)
            .background(.thickMaterial, in: Capsule())
            .overlay(Capsule().strokeBorder(Color.primary.opacity(0.08), lineWidth: 0.8))
            .shadow(color: .black.opacity(0.16), radius: 10, y: 4)
            .padding(.bottom, 42)
            .transition(.move(edge: .bottom).combined(with: .opacity))
            .zIndex(10)
            .allowsHitTesting(false)
        }
    }
}

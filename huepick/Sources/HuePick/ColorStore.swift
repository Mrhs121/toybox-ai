import AppKit
import Combine
import HuePickCore
import SwiftUI

struct ToastMessage: Identifiable, Equatable {
    let id = UUID()
    let text: String
    let symbol: String
}

@MainActor
final class ColorStore: ObservableObject {
    @Published private(set) var current: HueColor
    @Published private(set) var history: [ColorItem]
    @Published private(set) var favorites: [ColorItem]
    @Published var format: ColorFormat {
        didSet { save() }
    }
    @Published var toast: ToastMessage?

    private let storageURL: URL?
    private var toastTask: Task<Void, Never>?

    private static let defaultColor = HueColor(red: 0.357, green: 0.424, blue: 1)
    private static let historyLimit = 48

    init(storageURL: URL? = nil) {
        let resolvedURL = storageURL ?? Self.defaultStorageURL()
        self.storageURL = resolvedURL

        let snapshot = Self.loadSnapshot(from: resolvedURL)
        self.current = snapshot?.current ?? Self.defaultColor
        self.history = snapshot?.history ?? []
        self.favorites = snapshot?.favorites ?? []
        self.format = snapshot?.format ?? .hex
    }

    var dataDirectoryURL: URL? {
        storageURL?.deletingLastPathComponent()
    }

    var isCurrentFavorite: Bool {
        isFavorite(current)
    }

    func record(_ color: HueColor) {
        current = color
        history.removeAll { $0.color == color }
        history.insert(ColorItem(color: color), at: 0)
        if history.count > Self.historyLimit {
            history.removeLast(history.count - Self.historyLimit)
        }
        save()
    }

    func recordCurrent() {
        guard history.first?.color != current else { return }
        history.insert(ColorItem(color: current), at: 0)
        if history.count > Self.historyLimit {
            history.removeLast(history.count - Self.historyLimit)
        }
        save()
    }

    /// Updates the preview without touching recent colors (used by the live color panel).
    func apply(_ color: HueColor) {
        current = color
        save()
    }

    func use(_ item: ColorItem) {
        current = item.color
        save()
    }

    func isFavorite(_ color: HueColor) -> Bool {
        favorites.contains { $0.color == color }
    }

    func toggleFavorite(_ color: HueColor? = nil) {
        let target = color ?? current

        if let index = favorites.firstIndex(where: { $0.color == target }) {
            favorites.remove(at: index)
            showToast("已取消收藏", symbol: "heart.slash")
        } else {
            favorites.insert(ColorItem(color: target), at: 0)
            showToast("已收藏 \(target.hex)", symbol: "heart.fill")
        }
        save()
    }

    func removeFavorite(_ item: ColorItem) {
        favorites.removeAll { $0.id == item.id }
        save()
    }

    func removeHistory(_ item: ColorItem) {
        history.removeAll { $0.id == item.id }
        save()
    }

    func clearHistory() {
        guard !history.isEmpty else { return }
        history.removeAll()
        save()
        showToast("已清空最近取色", symbol: "trash")
    }

    func copy(_ color: HueColor, using format: ColorFormat? = nil) {
        let chosenFormat = format ?? self.format
        let value = chosenFormat.formatted(color)
        let pasteboard = NSPasteboard.general
        pasteboard.clearContents()
        pasteboard.setString(value, forType: .string)
        showToast("已复制 \(value)", symbol: "doc.on.doc.fill")
    }

    func copyCurrent() {
        copy(current)
    }

    func showToast(_ text: String, symbol: String = "checkmark.circle.fill") {
        toastTask?.cancel()
        let message = ToastMessage(text: text, symbol: symbol)
        toast = message

        toastTask = Task { [weak self] in
            try? await Task.sleep(nanoseconds: 1_700_000_000)
            guard !Task.isCancelled else { return }
            await MainActor.run {
                guard self?.toast?.id == message.id else { return }
                self?.toast = nil
            }
        }
    }

    private func save() {
        guard let storageURL else { return }
        let snapshot = Snapshot(
            current: current,
            history: history,
            favorites: favorites,
            format: format
        )

        do {
            try FileManager.default.createDirectory(
                at: storageURL.deletingLastPathComponent(),
                withIntermediateDirectories: true
            )
            let encoder = JSONEncoder()
            encoder.outputFormatting = [.prettyPrinted, .sortedKeys]
            try encoder.encode(snapshot).write(to: storageURL, options: .atomic)
        } catch {
            NSLog("[HuePick] Failed to persist library: %@", error.localizedDescription)
        }
    }

    private static func defaultStorageURL() -> URL? {
        if let override = ProcessInfo.processInfo.environment["HUEPICK_DATA_DIR"], !override.isEmpty {
            return URL(fileURLWithPath: override, isDirectory: true)
                .appendingPathComponent("library.json")
        }

        return FileManager.default
            .urls(for: .applicationSupportDirectory, in: .userDomainMask)
            .first?
            .appendingPathComponent("HuePick", isDirectory: true)
            .appendingPathComponent("library.json")
    }

    private static func loadSnapshot(from url: URL?) -> Snapshot? {
        guard let url, let data = try? Data(contentsOf: url) else { return nil }
        return try? JSONDecoder().decode(Snapshot.self, from: data)
    }

    private struct Snapshot: Codable {
        var current: HueColor
        var history: [ColorItem]
        var favorites: [ColorItem]
        var format: ColorFormat
    }
}

extension HueColor {
    var swiftUIColor: Color {
        Color(nsColor: nsColor)
    }

    /// Secondary copy color that stays readable on top of this swatch.
    var secondaryTextColor: Color {
        bestTextColor == .white
            ? Color.white.opacity(0.72)
            : Color.black.opacity(0.55)
    }
}

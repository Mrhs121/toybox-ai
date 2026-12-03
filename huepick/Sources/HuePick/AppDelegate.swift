import AppKit
import Combine
import HuePickCore
import SwiftUI

@MainActor
final class AppDelegate: NSObject, NSApplicationDelegate, NSPopoverDelegate {
    private let store = ColorStore()
    private var statusItem: NSStatusItem?
    private var popover: NSPopover?
    private var hotKey: GlobalHotKey?
    private var sampler: NSColorSampler?
    private var currentCancellable: AnyCancellable?
    private var colorPanelWorkItem: DispatchWorkItem?

    func applicationDidFinishLaunching(_ notification: Notification) {
        AppPreferences.registerDefaults()
        NSApp.setActivationPolicy(.accessory)

        configureMainMenu()
        configureStatusItem()
        configurePopover()
        observeCurrentColor()

        hotKey = GlobalHotKey { [weak self] in
            self?.beginCapture()
        }

        if CommandLine.arguments.contains("--show-popover") {
            DispatchQueue.main.asyncAfter(deadline: .now() + 0.45) { [weak self] in
                self?.showPopover()
            }
        }
    }

    private func configureMainMenu() {
        let mainMenu = NSMenu()

        let appMenuItem = NSMenuItem()
        mainMenu.addItem(appMenuItem)

        let appMenu = NSMenu()
        let aboutItem = NSMenuItem(title: "关于 HuePick", action: #selector(showAbout), keyEquivalent: "")
        aboutItem.target = self
        appMenu.addItem(aboutItem)
        appMenu.addItem(.separator())

        let quitItem = NSMenuItem(title: "退出 HuePick", action: #selector(quit), keyEquivalent: "q")
        quitItem.target = self
        appMenu.addItem(quitItem)

        appMenuItem.submenu = appMenu
        NSApp.mainMenu = mainMenu
    }

    // MARK: - Status item

    private func configureStatusItem() {
        let item = NSStatusBar.system.statusItem(withLength: NSStatusItem.variableLength)
        item.autosaveName = "HuePickStatusItem"

        if let button = item.button {
            button.image = statusImage(for: store.current)
            button.imagePosition = .imageOnly
            button.toolTip = "HuePick — 屏幕取色 (⌥⌘C)"
            button.target = self
            button.action = #selector(statusItemClicked(_:))
            button.sendAction(on: [.leftMouseUp, .rightMouseUp])
        }

        statusItem = item
    }

    private func observeCurrentColor() {
        currentCancellable = store.$current.sink { [weak self] color in
            self?.statusItem?.button?.image = self?.statusImage(for: color)
        }
    }

    private func statusImage(for color: HueColor) -> NSImage {
        let image = NSImage(size: NSSize(width: 20, height: 18), flipped: false) { rect in
            let fillRect = NSRect(x: 4.2, y: 2.2, width: 13.6, height: 13.6)
            let fillPath = NSBezierPath(ovalIn: fillRect)
            color.nsColor.setFill()
            fillPath.fill()

            let innerStroke = NSBezierPath(ovalIn: fillRect.insetBy(dx: 0.9, dy: 0.9))
            NSColor.white.withAlphaComponent(0.92).setStroke()
            innerStroke.lineWidth = 1.1
            innerStroke.stroke()

            let outerStroke = NSBezierPath(ovalIn: fillRect.insetBy(dx: -0.5, dy: -0.5))
            NSColor.labelColor.withAlphaComponent(0.38).setStroke()
            outerStroke.lineWidth = 0.8
            outerStroke.stroke()
            return true
        }
        image.isTemplate = false
        return image
    }

    @objc private func statusItemClicked(_ sender: Any?) {
        if NSApp.currentEvent?.type == .rightMouseUp {
            closePopover()
            showStatusMenu()
        } else {
            togglePopover()
        }
    }

    private func showStatusMenu() {
        guard let button = statusItem?.button else { return }

        let menu = NSMenu()
        menu.autoenablesItems = false

        menu.addItem(menuItem("屏幕取色", action: #selector(captureFromMenu), key: "c", modifiers: [.command, .option]))
        menu.addItem(menuItem("系统调色板", action: #selector(colorPanelFromMenu)))
        menu.addItem(.separator())

        let autoCopy = menuItem("取色后自动复制", action: #selector(toggleAutoCopy))
        autoCopy.state = AppPreferences.autoCopyOnCapture ? .on : .off
        menu.addItem(autoCopy)
        menu.addItem(menuItem("清空最近取色", action: #selector(clearHistoryFromMenu)))
        menu.addItem(menuItem("打开数据目录", action: #selector(openDataFolder)))
        menu.addItem(.separator())
        menu.addItem(menuItem("关于 HuePick", action: #selector(showAbout)))
        menu.addItem(menuItem("退出 HuePick", action: #selector(quit), key: "q"))

        menu.popUp(
            positioning: nil,
            at: NSPoint(x: 0, y: button.bounds.height + 4),
            in: button
        )
    }

    private func menuItem(
        _ title: String,
        action: Selector,
        key: String = "",
        modifiers: NSEvent.ModifierFlags = []
    ) -> NSMenuItem {
        let item = NSMenuItem(title: title, action: action, keyEquivalent: key)
        item.target = self
        item.keyEquivalentModifierMask = modifiers
        return item
    }

    // MARK: - Popover

    private func configurePopover() {
        let controller = NSHostingController(rootView: makeContentView())
        controller.view.frame = NSRect(x: 0, y: 0, width: 384, height: 648)

        let popover = NSPopover()
        popover.contentViewController = controller
        popover.contentSize = NSSize(width: 384, height: 648)
        popover.behavior = .transient
        popover.animates = true
        popover.delegate = self
        self.popover = popover
    }

    private func makeContentView() -> ContentView {
        ContentView(
            store: store,
            onCapture: { [weak self] in self?.beginCapture() },
            onColorPanel: { [weak self] in self?.openColorPanel() },
            onAbout: { [weak self] in self?.showAbout() },
            onQuit: { NSApp.terminate(nil) }
        )
    }

    private func togglePopover() {
        if popover?.isShown == true {
            closePopover()
        } else {
            showPopover()
        }
    }

    private func showPopover() {
        guard let popover, let button = statusItem?.button else { return }
        NSApp.activate(ignoringOtherApps: true)
        popover.show(relativeTo: button.bounds, of: button, preferredEdge: .minY)
        popover.contentViewController?.view.window?.makeKey()
    }

    private func closePopover() {
        popover?.performClose(nil)
    }

    // MARK: - Capture

    private func beginCapture() {
        guard sampler == nil else { return }
        closePopover()

        let sampler = NSColorSampler()
        self.sampler = sampler

        DispatchQueue.main.asyncAfter(deadline: .now() + 0.14) { [weak self] in
            guard self != nil else { return }
            sampler.show { [weak self] pickedColor in
                let color = pickedColor.map { HueColor($0) }
                Task { @MainActor [weak self] in
                    guard let self else { return }
                    self.sampler = nil
                    guard let color else { return }
                    self.completeCapture(color)
                }
            }
        }
    }

    private func completeCapture(_ color: HueColor) {
        store.record(color)

        if AppPreferences.autoCopyOnCapture {
            store.copy(color)
        }

        DispatchQueue.main.asyncAfter(deadline: .now() + 0.2) { [weak self] in
            self?.showPopover()
        }
    }

    // MARK: - Color panel

    private func openColorPanel() {
        closePopover()

        let panel = NSColorPanel.shared
        panel.mode = .RGB
        panel.showsAlpha = false
        panel.isContinuous = true
        panel.color = store.current.nsColor
        panel.setTarget(self)
        panel.setAction(#selector(colorPanelDidChange(_:)))
        panel.orderFrontRegardless()
        NSApp.activate(ignoringOtherApps: true)
    }

    @objc private func colorPanelDidChange(_ sender: NSColorPanel) {
        let color = HueColor(sender.color)
        store.apply(color)

        colorPanelWorkItem?.cancel()
        let workItem = DispatchWorkItem { [weak self] in
            self?.store.recordCurrent()
        }
        colorPanelWorkItem = workItem
        DispatchQueue.main.asyncAfter(deadline: .now() + 0.8, execute: workItem)
    }

    // MARK: - Menu actions

    @objc private func captureFromMenu() {
        beginCapture()
    }

    @objc private func colorPanelFromMenu() {
        openColorPanel()
    }

    @objc private func toggleAutoCopy() {
        AppPreferences.autoCopyOnCapture.toggle()
    }

    @objc private func clearHistoryFromMenu() {
        store.clearHistory()
    }

    @objc private func openDataFolder() {
        guard let folder = store.dataDirectoryURL else { return }
        try? FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)
        NSWorkspace.shared.open(folder)
    }

    @objc private func showAbout() {
        let credits = NSAttributedString(
            string: "屏幕取色 · 配色灵感 · 随手收藏\n\n全局快捷键 ⌥⌘C",
            attributes: [
                .font: NSFont.systemFont(ofSize: 11),
                .foregroundColor: NSColor.secondaryLabelColor
            ]
        )

        NSApp.activate(ignoringOtherApps: true)
        NSApp.orderFrontStandardAboutPanel(options: [
            .applicationName: "HuePick",
            .applicationVersion: "1.0",
            .version: "1.0",
            .credits: credits
        ])
    }

    @objc private func quit() {
        NSApp.terminate(nil)
    }
}

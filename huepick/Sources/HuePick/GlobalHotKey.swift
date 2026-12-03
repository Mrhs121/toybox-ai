import Carbon.HIToolbox
import Foundation

/// Registers a system-wide hot key without asking for Accessibility permission.
final class GlobalHotKey {
    private var hotKeyRef: EventHotKeyRef?
    private var handlerRef: EventHandlerRef?
    private let action: @MainActor () -> Void

    private static let signature: OSType = 0x4855_504B // 'HUPK'
    private static let identifier: UInt32 = 1

    init(keyCode: UInt32 = UInt32(kVK_ANSI_C),
         modifiers: UInt32 = UInt32(cmdKey | optionKey),
         action: @escaping @MainActor () -> Void) {
        self.action = action

        var eventType = EventTypeSpec(
            eventClass: OSType(kEventClassKeyboard),
            eventKind: UInt32(kEventHotKeyPressed)
        )

        let userData = Unmanaged.passUnretained(self).toOpaque()
        let installStatus = InstallEventHandler(
            GetApplicationEventTarget(),
            huePickHotKeyHandler,
            1,
            &eventType,
            userData,
            &handlerRef
        )

        guard installStatus == noErr else {
            NSLog("[HuePick] Could not install hot key handler (%d)", installStatus)
            return
        }

        var reference: EventHotKeyRef?
        let hotKeyID = EventHotKeyID(signature: Self.signature, id: Self.identifier)
        let registerStatus = RegisterEventHotKey(
            keyCode,
            modifiers,
            hotKeyID,
            GetApplicationEventTarget(),
            0,
            &reference
        )

        if registerStatus == noErr {
            hotKeyRef = reference
        } else {
            NSLog("[HuePick] Could not register global hot key (%d)", registerStatus)
            if let handlerRef {
                RemoveEventHandler(handlerRef)
                self.handlerRef = nil
            }
        }
    }

    deinit {
        if let hotKeyRef {
            UnregisterEventHotKey(hotKeyRef)
        }
        if let handlerRef {
            RemoveEventHandler(handlerRef)
        }
    }

    fileprivate func invoke() {
        Task { @MainActor [action] in
            action()
        }
    }
}

private func huePickHotKeyHandler(
    _ nextHandler: EventHandlerCallRef?,
    _ event: EventRef?,
    _ userData: UnsafeMutableRawPointer?
) -> OSStatus {
    guard let userData else { return OSStatus(eventNotHandledErr) }
    let hotKey = Unmanaged<GlobalHotKey>.fromOpaque(userData).takeUnretainedValue()
    hotKey.invoke()
    return noErr
}

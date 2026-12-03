import Foundation

enum AppPreferences {
    static let autoCopyKey = "autoCopyOnCapture"

    static func registerDefaults() {
        UserDefaults.standard.register(defaults: [
            autoCopyKey: false
        ])
    }

    static var autoCopyOnCapture: Bool {
        get { UserDefaults.standard.bool(forKey: autoCopyKey) }
        set { UserDefaults.standard.set(newValue, forKey: autoCopyKey) }
    }
}

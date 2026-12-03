import AppKit
import Foundation

/// A device-independent sRGB color used throughout HuePick.
public struct HueColor: Codable, Hashable, Sendable {
    public var red: Double
    public var green: Double
    public var blue: Double
    public var alpha: Double

    public init(red: Double, green: Double, blue: Double, alpha: Double = 1) {
        self.red = Self.clamp(red)
        self.green = Self.clamp(green)
        self.blue = Self.clamp(blue)
        self.alpha = Self.clamp(alpha)
    }

    public init(_ nsColor: NSColor) {
        let converted = nsColor.usingColorSpace(.sRGB) ?? .black
        self.init(
            red: converted.redComponent,
            green: converted.greenComponent,
            blue: converted.blueComponent,
            alpha: converted.alphaComponent
        )
    }

    /// Accepts `#RGB`, `#RGBA`, `#RRGGBB`, `#RRGGBBAA`, with or without the leading `#`.
    public init?(hex: String) {
        var value = hex.trimmingCharacters(in: .whitespacesAndNewlines)
        if value.hasPrefix("#") {
            value.removeFirst()
        }
        value = value.uppercased()

        guard value.allSatisfy(\.isHexDigit) else { return nil }

        let expanded: String
        switch value.count {
        case 3, 4:
            expanded = value.map { "\($0)\($0)" }.joined()
        case 6, 8:
            expanded = value
        default:
            return nil
        }

        guard let number = UInt64(expanded, radix: 16) else { return nil }
        let hasAlpha = expanded.count == 8

        let red = Double((number >> (hasAlpha ? 24 : 16)) & 0xFF) / 255
        let green = Double((number >> (hasAlpha ? 16 : 8)) & 0xFF) / 255
        let blue = Double((number >> (hasAlpha ? 8 : 0)) & 0xFF) / 255
        let alpha = hasAlpha ? Double(number & 0xFF) / 255 : 1

        self.init(red: red, green: green, blue: blue, alpha: alpha)
    }

    private static func clamp(_ value: Double) -> Double {
        guard value.isFinite else { return 0 }
        return min(max(value, 0), 1)
    }

    public static let black = HueColor(red: 0, green: 0, blue: 0)
    public static let white = HueColor(red: 1, green: 1, blue: 1)

    public var nsColor: NSColor {
        NSColor(
            srgbRed: CGFloat(red),
            green: CGFloat(green),
            blue: CGFloat(blue),
            alpha: CGFloat(alpha)
        )
    }

    public var red255: Int { Int((red * 255).rounded()) }
    public var green255: Int { Int((green * 255).rounded()) }
    public var blue255: Int { Int((blue * 255).rounded()) }

    /// `#RRGGBB`, or `#RRGGBBAA` when the color has transparency.
    public var hex: String {
        let rgb = String(format: "#%02X%02X%02X", red255, green255, blue255)
        guard alpha < 0.999 else { return rgb }
        return rgb + String(format: "%02X", Int((alpha * 255).rounded()))
    }

    public var hexRGB: String {
        String(format: "#%02X%02X%02X", red255, green255, blue255)
    }

    public var rgb255Description: String {
        "\(red255) · \(green255) · \(blue255)"
    }

    public var rgbString: String {
        if alpha < 0.999 {
            return String(
                format: "rgba(%d, %d, %d, %.2f)",
                red255, green255, blue255, alpha
            )
        }
        return "rgb(\(red255), \(green255), \(blue255))"
    }

    public var hsb: HSBComponents {
        let maximum = max(red, green, blue)
        let minimum = min(red, green, blue)
        let delta = maximum - minimum

        var hue: Double = 0
        if delta > 0.000_001 {
            if maximum == red {
                hue = 60 * (((green - blue) / delta).truncatingRemainder(dividingBy: 6))
            } else if maximum == green {
                hue = 60 * (((blue - red) / delta) + 2)
            } else {
                hue = 60 * (((red - green) / delta) + 4)
            }
        }

        return HSBComponents(
            hue: Self.normalizeHue(hue),
            saturation: maximum == 0 ? 0 : delta / maximum,
            brightness: maximum
        )
    }

    public var hsl: HSLComponents {
        let maximum = max(red, green, blue)
        let minimum = min(red, green, blue)
        let delta = maximum - minimum
        let lightness = (maximum + minimum) / 2

        var hue: Double = 0
        if delta > 0.000_001 {
            if maximum == red {
                hue = 60 * (((green - blue) / delta).truncatingRemainder(dividingBy: 6))
            } else if maximum == green {
                hue = 60 * (((blue - red) / delta) + 2)
            } else {
                hue = 60 * (((red - green) / delta) + 4)
            }
        }

        let saturation: Double
        if delta == 0 {
            saturation = 0
        } else {
            saturation = delta / (1 - abs(2 * lightness - 1))
        }

        return HSLComponents(
            hue: Self.normalizeHue(hue),
            saturation: min(max(saturation, 0), 1),
            lightness: lightness
        )
    }

    public var hsbString: String {
        let value = hsb
        let hue = Int(value.hue.rounded()) % 360
        return "hsb(\(hue), \(Int((value.saturation * 100).rounded()))%, \(Int((value.brightness * 100).rounded()))%)"
    }

    public var hslString: String {
        let value = hsl
        let hue = Int(value.hue.rounded()) % 360
        return "hsl(\(hue), \(Int((value.saturation * 100).rounded()))%, \(Int((value.lightness * 100).rounded()))%)"
    }

    public var relativeLuminance: Double {
        func linearize(_ component: Double) -> Double {
            component <= 0.040_45
                ? component / 12.92
                : pow((component + 0.055) / 1.055, 2.4)
        }

        return 0.2126 * linearize(red)
            + 0.7152 * linearize(green)
            + 0.0722 * linearize(blue)
    }

    public func contrastRatio(with other: HueColor) -> Double {
        let first = relativeLuminance
        let second = other.relativeLuminance
        return (max(first, second) + 0.05) / (min(first, second) + 0.05)
    }

    /// Black or white — whichever reads better on top of this color.
    public var bestTextColor: HueColor {
        contrastRatio(with: .white) >= contrastRatio(with: .black) ? .white : .black
    }

    /// Rotates the hue while keeping saturation and brightness.
    public func rotated(by degrees: Double) -> HueColor {
        var hsb = hsb
        hsb.hue = Self.normalizeHue(hsb.hue + degrees)
        return HueColor(hsb: hsb, alpha: alpha)
    }

    /// Linear sRGB mix. `amount` is the share of `other` in the result.
    public func mixed(with other: HueColor, amount: Double) -> HueColor {
        let t = Self.clamp(amount)
        return HueColor(
            red: red + (other.red - red) * t,
            green: green + (other.green - green) * t,
            blue: blue + (other.blue - blue) * t,
            alpha: alpha + (other.alpha - alpha) * t
        )
    }

    /// Nine swatches from a deep shade through the base color to a pale tint.
    public func shadeScale(steps: Int = 9) -> [HueColor] {
        guard steps > 1 else { return [self] }

        return (0..<steps).map { index in
            let progress = Double(index) / Double(steps - 1)
            if progress < 0.5 {
                return mixed(with: .black, amount: (0.5 - progress) / 0.5 * 0.58)
            }
            if progress > 0.5 {
                return mixed(with: .white, amount: (progress - 0.5) / 0.5 * 0.86)
            }
            return self
        }
    }

    private static func normalizeHue(_ hue: Double) -> Double {
        let remainder = hue.truncatingRemainder(dividingBy: 360)
        return remainder < 0 ? remainder + 360 : remainder
    }
}

public struct HSBComponents: Equatable, Sendable {
    /// 0..<360
    public var hue: Double
    /// 0...1
    public var saturation: Double
    /// 0...1
    public var brightness: Double

    public init(hue: Double, saturation: Double, brightness: Double) {
        self.hue = hue
        self.saturation = saturation
        self.brightness = brightness
    }
}

public struct HSLComponents: Equatable, Sendable {
    /// 0..<360
    public var hue: Double
    /// 0...1
    public var saturation: Double
    /// 0...1
    public var lightness: Double

    public init(hue: Double, saturation: Double, lightness: Double) {
        self.hue = hue
        self.saturation = saturation
        self.lightness = lightness
    }
}

public extension HueColor {
    init(hsb: HSBComponents, alpha: Double = 1) {
        let hue = hsb.hue.truncatingRemainder(dividingBy: 360)
        let normalizedHue = hue < 0 ? hue + 360 : hue
        let saturation = min(max(hsb.saturation, 0), 1)
        let brightness = min(max(hsb.brightness, 0), 1)

        let chroma = brightness * saturation
        let segment = normalizedHue / 60
        let x = chroma * (1 - abs(segment.truncatingRemainder(dividingBy: 2) - 1))
        let offset = brightness - chroma

        let rgb: (Double, Double, Double)
        switch segment {
        case 0..<1: rgb = (chroma, x, 0)
        case 1..<2: rgb = (x, chroma, 0)
        case 2..<3: rgb = (0, chroma, x)
        case 3..<4: rgb = (0, x, chroma)
        case 4..<5: rgb = (x, 0, chroma)
        default: rgb = (chroma, 0, x)
        }

        self.init(
            red: rgb.0 + offset,
            green: rgb.1 + offset,
            blue: rgb.2 + offset,
            alpha: alpha
        )
    }

    init(hsl: HSLComponents, alpha: Double = 1) {
        let hue = hsl.hue.truncatingRemainder(dividingBy: 360)
        let normalizedHue = hue < 0 ? hue + 360 : hue
        let saturation = min(max(hsl.saturation, 0), 1)
        let lightness = min(max(hsl.lightness, 0), 1)

        let chroma = (1 - abs(2 * lightness - 1)) * saturation
        let segment = normalizedHue / 60
        let x = chroma * (1 - abs(segment.truncatingRemainder(dividingBy: 2) - 1))
        let offset = lightness - chroma / 2

        let rgb: (Double, Double, Double)
        switch segment {
        case 0..<1: rgb = (chroma, x, 0)
        case 1..<2: rgb = (x, chroma, 0)
        case 2..<3: rgb = (0, chroma, x)
        case 3..<4: rgb = (0, x, chroma)
        case 4..<5: rgb = (x, 0, chroma)
        default: rgb = (chroma, 0, x)
        }

        self.init(
            red: rgb.0 + offset,
            green: rgb.1 + offset,
            blue: rgb.2 + offset,
            alpha: alpha
        )
    }
}

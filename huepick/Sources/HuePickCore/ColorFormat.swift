import Foundation

public enum ColorFormat: String, CaseIterable, Codable, Identifiable, Sendable {
    case hex
    case rgb
    case hsl
    case hsb

    public var id: String { rawValue }

    public var title: String {
        switch self {
        case .hex: "HEX"
        case .rgb: "RGB"
        case .hsl: "HSL"
        case .hsb: "HSB"
        }
    }

    public func formatted(_ color: HueColor) -> String {
        switch self {
        case .hex: color.hex
        case .rgb: color.rgbString
        case .hsl: color.hslString
        case .hsb: color.hsbString
        }
    }
}

public enum HarmonyScheme: String, CaseIterable, Codable, Identifiable, Sendable {
    case analogous
    case complementary
    case triadic
    case splitComplementary
    case tetradic

    public var id: String { rawValue }

    public var title: String {
        switch self {
        case .analogous: "类似色"
        case .complementary: "互补色"
        case .triadic: "三角色"
        case .splitComplementary: "分裂互补"
        case .tetradic: "四角色"
        }
    }

    public var detail: String {
        switch self {
        case .analogous: "相邻 20°"
        case .complementary: "相差 180°"
        case .triadic: "三等分 120°"
        case .splitComplementary: "150° / 210°"
        case .tetradic: "四等分 90°"
        }
    }

    /// Hue offsets in display order. The 0° entry is always the source color.
    public var hueOffsets: [Double] {
        switch self {
        case .analogous: [-40, -20, 0, 20, 40]
        case .complementary: [0, 180]
        case .triadic: [0, 120, 240]
        case .splitComplementary: [0, 150, 210]
        case .tetradic: [0, 90, 180, 270]
        }
    }

    public func colors(for base: HueColor) -> [HueColor] {
        hueOffsets.map { $0 == 0 ? base : base.rotated(by: $0) }
    }
}

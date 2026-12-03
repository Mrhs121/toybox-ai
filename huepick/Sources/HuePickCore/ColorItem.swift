import Foundation

public struct ColorItem: Identifiable, Codable, Hashable, Sendable {
    public let id: UUID
    public var color: HueColor
    public var createdAt: Date

    public init(id: UUID = UUID(), color: HueColor, createdAt: Date = Date()) {
        self.id = id
        self.color = color
        self.createdAt = createdAt
    }
}

public struct ContrastRating: Equatable, Sendable {
    public let ratio: Double
    public let passesAA: Bool
    public let passesAAA: Bool

    public init(ratio: Double) {
        self.ratio = ratio
        self.passesAA = ratio >= 4.5
        self.passesAAA = ratio >= 7
    }

    public var displayValue: String {
        if ratio >= 10 {
            return String(format: "%.0f:1", ratio)
        }
        return String(format: "%.1f:1", ratio)
    }
}

public extension HueColor {
    var contrastWithWhite: ContrastRating {
        ContrastRating(ratio: contrastRatio(with: .white))
    }

    var contrastWithBlack: ContrastRating {
        ContrastRating(ratio: contrastRatio(with: .black))
    }
}

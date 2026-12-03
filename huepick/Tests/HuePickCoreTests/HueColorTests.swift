import XCTest
@testable import HuePickCore

final class HueColorTests: XCTestCase {
    func testHexParsingAndFormatting() throws {
        XCTAssertEqual(try XCTUnwrap(HueColor(hex: "#5B6CFF")).hex, "#5B6CFF")
        XCTAssertEqual(try XCTUnwrap(HueColor(hex: "5b6cff")).hex, "#5B6CFF")
        XCTAssertEqual(try XCTUnwrap(HueColor(hex: "#f0a")).hex, "#FF00AA")
        XCTAssertEqual(try XCTUnwrap(HueColor(hex: "#5B6CFF80")).hex, "#5B6CFF80")
        XCTAssertNil(HueColor(hex: "#12345"))
        XCTAssertNil(HueColor(hex: "not-a-color"))
        XCTAssertNil(HueColor(hex: "#GGGGGG"))
    }

    func testRGBToHSBRoundTrip() {
        let colors = [
            HueColor(red: 0.36, green: 0.42, blue: 1),
            HueColor(red: 0, green: 0, blue: 0),
            HueColor(red: 1, green: 1, blue: 1),
            HueColor(red: 0.91, green: 0.26, blue: 0.21),
            HueColor(red: 0.18, green: 0.74, blue: 0.48)
        ]

        for color in colors {
            let roundTrip = HueColor(hsb: color.hsb)
            XCTAssertEqual(roundTrip.red, color.red, accuracy: 0.000_001)
            XCTAssertEqual(roundTrip.green, color.green, accuracy: 0.000_001)
            XCTAssertEqual(roundTrip.blue, color.blue, accuracy: 0.000_001)
        }
    }

    func testRGBToHSLRoundTrip() {
        let colors = [
            HueColor(red: 0.20, green: 0.80, blue: 0.60),
            HueColor(red: 0.05, green: 0.05, blue: 0.06),
            HueColor(red: 0.96, green: 0.86, blue: 0.45)
        ]

        for color in colors {
            let roundTrip = HueColor(hsl: color.hsl)
            XCTAssertEqual(roundTrip.red, color.red, accuracy: 0.000_001)
            XCTAssertEqual(roundTrip.green, color.green, accuracy: 0.000_001)
            XCTAssertEqual(roundTrip.blue, color.blue, accuracy: 0.000_001)
        }
    }

    func testContrastRatioExtremes() {
        XCTAssertEqual(HueColor.black.contrastRatio(with: .white), 21, accuracy: 0.01)
        XCTAssertEqual(HueColor.white.contrastRatio(with: .white), 1, accuracy: 0.001)
        XCTAssertFalse(HueColor(red: 0.65, green: 0.65, blue: 0.65).contrastWithWhite.passesAA)
    }

    func testHarmonyColorsContainBase() {
        let base = HueColor(hex: "#5B6CFF")!
        for scheme in HarmonyScheme.allCases {
            let colors = scheme.colors(for: base)
            XCTAssertTrue(colors.contains(base))
            XCTAssertEqual(colors.count, scheme.hueOffsets.count)
        }
    }

    func testShadeScaleIncludesBaseInTheMiddle() {
        let base = HueColor(hex: "#E0A21B")!
        let scale = base.shadeScale()
        XCTAssertEqual(scale.count, 9)
        XCTAssertEqual(scale[4], base)
        XCTAssertLessThan(scale.first!.relativeLuminance, base.relativeLuminance)
        XCTAssertGreaterThan(scale.last!.relativeLuminance, base.relativeLuminance)
    }

    func testFormats() {
        let color = HueColor(red: 91 / 255, green: 108 / 255, blue: 1)
        XCTAssertEqual(ColorFormat.hex.formatted(color), "#5B6CFF")
        XCTAssertEqual(ColorFormat.rgb.formatted(color), "rgb(91, 108, 255)")
        XCTAssertEqual(ColorFormat.hsl.formatted(color), "hsl(234, 100%, 68%)")
        XCTAssertEqual(ColorFormat.hsb.formatted(color), "hsb(234, 64%, 100%)")

        let red = HueColor(red: 1, green: 0, blue: 0.001)
        XCTAssertTrue(ColorFormat.hsl.formatted(red).hasPrefix("hsl(0,"))
    }
}

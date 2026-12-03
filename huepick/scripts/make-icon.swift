import AppKit
import Foundation

let outputPath = CommandLine.arguments.dropFirst().first ?? "icon-1024.png"
let size = NSSize(width: 1024, height: 1024)
let image = NSImage(size: size)

image.lockFocus()

guard let context = NSGraphicsContext.current?.cgContext else {
    fputs("Unable to create drawing context\n", stderr)
    exit(1)
}
context.setAllowsAntialiasing(true)

NSColor.clear.setFill()
NSRect(origin: .zero, size: size).fill()

// Rounded app tile.
let tileRect = NSRect(x: 64, y: 64, width: 896, height: 896)
let tilePath = NSBezierPath(roundedRect: tileRect, xRadius: 202, yRadius: 202)
let background = NSGradient(colors: [
    NSColor(srgbRed: 0.12, green: 0.11, blue: 0.28, alpha: 1),
    NSColor(srgbRed: 0.20, green: 0.16, blue: 0.45, alpha: 1),
    NSColor(srgbRed: 0.27, green: 0.25, blue: 0.78, alpha: 1)
])!
background.draw(in: tilePath, angle: -58)

// Soft highlight in the upper-left.
NSGraphicsContext.saveGraphicsState()
tilePath.addClip()
let glow = NSGradient(colors: [
    NSColor.white.withAlphaComponent(0.17),
    NSColor.white.withAlphaComponent(0)
])!
glow.draw(
    in: NSRect(x: 60, y: 500, width: 760, height: 560),
    relativeCenterPosition: NSPoint(x: -0.3, y: 0.35)
)
NSGraphicsContext.restoreGraphicsState()

// Rainbow ring.
let center = NSPoint(x: 512, y: 512)
NSGraphicsContext.saveGraphicsState()
let ringShadow = NSShadow()
ringShadow.shadowColor = NSColor.black.withAlphaComponent(0.38)
ringShadow.shadowBlurRadius = 28
ringShadow.shadowOffset = NSSize(width: 0, height: -12)
ringShadow.set()
for index in 0..<12 {
    let hue = CGFloat(index) / 12
    let start = CGFloat(index) * 30 + 2.4
    let arc = NSBezierPath()
    arc.appendArc(
        withCenter: center,
        radius: 337,
        startAngle: start,
        endAngle: start + 25.2,
        clockwise: false
    )
    arc.lineWidth = 64
    arc.lineCapStyle = .round
    NSColor(
        calibratedHue: hue,
        saturation: 0.78,
        brightness: 1.0,
        alpha: 0.98
    ).setStroke()
    arc.stroke()
}
NSGraphicsContext.restoreGraphicsState()

// Center lens.
let lensRect = NSRect(x: 512 - 238, y: 512 - 238, width: 476, height: 476)
let lensPath = NSBezierPath(ovalIn: lensRect)
NSGraphicsContext.saveGraphicsState()
let lensShadow = NSShadow()
lensShadow.shadowColor = NSColor.black.withAlphaComponent(0.42)
lensShadow.shadowBlurRadius = 30
lensShadow.shadowOffset = NSSize(width: 0, height: -12)
lensShadow.set()
NSColor(srgbRed: 0.97, green: 0.975, blue: 0.995, alpha: 1).setFill()
lensPath.fill()
NSGraphicsContext.restoreGraphicsState()

let lensHighlight = NSGradient(colors: [
    NSColor.white.withAlphaComponent(0),
    NSColor(srgbRed: 0.86, green: 0.88, blue: 0.96, alpha: 0.55)
])!
lensHighlight.draw(in: lensPath, angle: -60)

// Eyedropper glyph.
let configuration = NSImage.SymbolConfiguration(pointSize: 292, weight: .semibold)
    .applying(NSImage.SymbolConfiguration(paletteColors: [
        NSColor(srgbRed: 0.15, green: 0.14, blue: 0.36, alpha: 1)
    ]))

if let symbol = NSImage(systemSymbolName: "eyedropper.halffull", accessibilityDescription: nil)?
    .withSymbolConfiguration(configuration) {
    let glyphSize = symbol.size
    let maxSide: CGFloat = 292
    let scale = min(maxSide / glyphSize.width, maxSide / glyphSize.height)
    let drawSize = NSSize(width: glyphSize.width * scale, height: glyphSize.height * scale)
    let drawRect = NSRect(
        x: center.x - drawSize.width / 2,
        y: center.y - drawSize.height / 2,
        width: drawSize.width,
        height: drawSize.height
    )
    symbol.draw(in: drawRect)
} else {
    fputs("Unable to load eyedropper symbol\n", stderr)
    exit(1)
}

// Fine inner rim on the tile.
NSColor.white.withAlphaComponent(0.10).setStroke()
tilePath.lineWidth = 3
tilePath.stroke()

image.unlockFocus()

guard let tiff = image.tiffRepresentation,
      let bitmap = NSBitmapImageRep(data: tiff),
      let png = bitmap.representation(using: .png, properties: [:]) else {
    fputs("Unable to encode PNG\n", stderr)
    exit(1)
}

let url = URL(fileURLWithPath: outputPath)
try png.write(to: url)
print("Wrote \(outputPath) (\(bitmap.pixelsWide)x\(bitmap.pixelsHigh))")

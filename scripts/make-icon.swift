// Usage: swift make-icon.swift <Stremio.icns> <output.iconset> [--rounded]
// --rounded draws the icon on the standard macOS icon shape with transparent
// margins, for use as a custom Finder/Dock icon (which macOS doesn't mask).
// Makes a full-bleed icon from Stremio's app icon (so macOS 26+ applies its own
// rounded mask instead of placing the icon on a light plate) and adds a round
// "plus" badge at the bottom-right.
import AppKit

let args = CommandLine.arguments
let rounded = args.count == 4 && args[3] == "--rounded"
guard args.count == 3 || rounded, let base = NSImage(contentsOfFile: args[1]) else {
    FileHandle.standardError.write("usage: make-icon.swift <icns> <iconset> [--rounded]\n".data(using: .utf8)!)
    exit(1)
}
let outDir = args[2]
try? FileManager.default.createDirectory(atPath: outDir, withIntermediateDirectories: true)

func bitmap(_ size: Int, _ draw: (CGFloat) -> Void) -> NSBitmapImageRep {
    let rep = NSBitmapImageRep(bitmapDataPlanes: nil, pixelsWide: size, pixelsHigh: size,
                               bitsPerSample: 8, samplesPerPixel: 4, hasAlpha: true, isPlanar: false,
                               colorSpaceName: .deviceRGB, bytesPerRow: 0, bitsPerPixel: 0)!
    NSGraphicsContext.saveGraphicsState()
    NSGraphicsContext.current = NSGraphicsContext(bitmapImageRep: rep)
    NSGraphicsContext.current?.imageInterpolation = .high
    draw(CGFloat(size))
    NSGraphicsContext.restoreGraphicsState()
    return rep
}

// 1. Render the source icon large and find the opaque rounded square inside its padding.
let N = 1024
let source = bitmap(N) { s in base.draw(in: NSRect(x: 0, y: 0, width: s, height: s)) }
var minX = N, minY = N, maxX = 0, maxY = 0          // top-left origin (bitmap rows)
for y in 0..<N {
    for x in 0..<N where (source.colorAt(x: x, y: y)?.alphaComponent ?? 0) > 0.8 {
        minX = min(minX, x); maxX = max(maxX, x); minY = min(minY, y); maxY = max(maxY, y)
    }
}
// Trim a little so no soft edge of the original rounded square shows.
let inset = Int(Double(maxX - minX) * 0.015)
minX += inset; minY += inset; maxX -= inset; maxY -= inset
let midX = (minX + maxX) / 2
let topColor = source.colorAt(x: midX, y: minY + (maxY - minY) / 25)!
let bottomColor = source.colorAt(x: midX, y: maxY - (maxY - minY) / 25)!
let sourceImage = NSImage(size: NSSize(width: N, height: N))
sourceImage.addRepresentation(source)
// NSImage coordinates have a bottom-left origin.
let crop = NSRect(x: minX, y: N - maxY - 1, width: maxX - minX + 1, height: maxY - minY + 1)

func render(_ size: Int) -> Data {
    let rep = bitmap(size) { s in
        let full = NSRect(x: 0, y: 0, width: s, height: s)
        // Full-bleed background in the original's colors, then the cropped artwork on top.
        NSGradient(starting: bottomColor, ending: topColor)!.draw(in: full, angle: 90)
        sourceImage.draw(in: full, from: crop, operation: .sourceOver, fraction: 1)

        // Badge: a round "plus" coin at the bottom-right, kept inside the system's rounded mask.
        let d = s * 0.34
        let coin = NSRect(x: s * 0.585, y: s * 0.085, width: d, height: d)
        let circle = NSBezierPath(ovalIn: coin)
        let shadow = NSShadow()
        shadow.shadowColor = NSColor.black.withAlphaComponent(0.5)
        shadow.shadowBlurRadius = s * 0.03
        shadow.shadowOffset = NSSize(width: 0, height: -s * 0.012)
        NSGraphicsContext.saveGraphicsState()
        shadow.set()
        NSColor.white.setFill()
        circle.fill()
        NSGraphicsContext.restoreGraphicsState()
        // Warm gradient (contrasts with Stremio's purple), then a soft gloss on top.
        let warm = NSGradient(colors: [NSColor(red: 1.0, green: 0.30, blue: 0.45, alpha: 1),
                                       NSColor(red: 1.0, green: 0.55, blue: 0.20, alpha: 1),
                                       NSColor(red: 1.0, green: 0.80, blue: 0.25, alpha: 1)])!
        warm.draw(in: circle, angle: 60)
        NSGraphicsContext.saveGraphicsState()
        circle.addClip()
        let gloss = NSBezierPath(ovalIn: NSRect(x: coin.minX - d * 0.15, y: coin.midY + d * 0.02, width: d * 1.3, height: d * 0.75))
        NSGradient(starting: NSColor.white.withAlphaComponent(0.38), ending: NSColor.white.withAlphaComponent(0))!.draw(in: gloss, angle: -90)
        NSGraphicsContext.restoreGraphicsState()
        NSColor.white.withAlphaComponent(0.9).setStroke()
        circle.lineWidth = max(1, s * 0.012)
        circle.stroke()

        // The plus: thick arms with rounded ends, white with a faint shadow.
        let c = NSPoint(x: coin.midX, y: coin.midY)
        let arm = d * 0.30, thick = d * 0.17
        let plus = NSBezierPath()
        plus.append(NSBezierPath(roundedRect: NSRect(x: c.x - arm, y: c.y - thick / 2, width: arm * 2, height: thick), xRadius: thick / 2, yRadius: thick / 2))
        plus.append(NSBezierPath(roundedRect: NSRect(x: c.x - thick / 2, y: c.y - arm, width: thick, height: arm * 2), xRadius: thick / 2, yRadius: thick / 2))
        NSGraphicsContext.saveGraphicsState()
        let ps = NSShadow()
        ps.shadowColor = NSColor(red: 0.55, green: 0.10, blue: 0.15, alpha: 0.45)
        ps.shadowBlurRadius = s * 0.008
        ps.shadowOffset = NSSize(width: 0, height: -s * 0.005)
        ps.set()
        NSColor.white.setFill()
        plus.fill()
        NSGraphicsContext.restoreGraphicsState()

        // A small four-point sparkle at the top-right of the plus.
        let sp = NSPoint(x: c.x + arm * 0.82, y: c.y + arm * 0.82), r = d * 0.1, w = r * 0.28
        let star = NSBezierPath()
        star.move(to: NSPoint(x: sp.x, y: sp.y + r))
        star.curve(to: NSPoint(x: sp.x + r, y: sp.y), controlPoint1: NSPoint(x: sp.x + w, y: sp.y + w), controlPoint2: NSPoint(x: sp.x + w, y: sp.y + w))
        star.curve(to: NSPoint(x: sp.x, y: sp.y - r), controlPoint1: NSPoint(x: sp.x + w, y: sp.y - w), controlPoint2: NSPoint(x: sp.x + w, y: sp.y - w))
        star.curve(to: NSPoint(x: sp.x - r, y: sp.y), controlPoint1: NSPoint(x: sp.x - w, y: sp.y - w), controlPoint2: NSPoint(x: sp.x - w, y: sp.y - w))
        star.curve(to: NSPoint(x: sp.x, y: sp.y + r), controlPoint1: NSPoint(x: sp.x - w, y: sp.y + w), controlPoint2: NSPoint(x: sp.x - w, y: sp.y + w))
        NSColor.white.setFill()
        star.fill()
    }
    guard rounded else { return rep.representation(using: .png, properties: [:])! }
    // Standard macOS icon grid: an 824/1024 rounded square, centred.
    let shaped = bitmap(size) { s in
        let inset = NSRect(x: s * 0.0977, y: s * 0.0977, width: s * 0.8047, height: s * 0.8047)
        NSBezierPath(roundedRect: inset, xRadius: inset.width * 0.225, yRadius: inset.width * 0.225).addClip()
        let image = NSImage(size: NSSize(width: s, height: s))
        image.addRepresentation(rep)
        image.draw(in: inset)
    }
    return shaped.representation(using: .png, properties: [:])!
}

for (name, px) in [("16x16", 16), ("16x16@2x", 32), ("32x32", 32), ("32x32@2x", 64),
                   ("128x128", 128), ("128x128@2x", 256), ("256x256", 256),
                   ("256x256@2x", 512), ("512x512", 512), ("512x512@2x", 1024)] {
    try! render(px).write(to: URL(fileURLWithPath: "\(outDir)/icon_\(name).png"))
}

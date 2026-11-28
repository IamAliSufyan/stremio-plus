// Usage: swift make-icon.swift <Stremio.icns> <output.iconset> [--rounded]
// --rounded draws the icon on the standard macOS icon shape with transparent
// margins, for use as a custom Finder/Dock icon (which macOS doesn't mask).
// Makes a full-bleed icon from Stremio's app icon (so macOS 26+ applies its own
// rounded mask instead of placing the icon on a light plate) and adds a yellow
// IMDb badge at the bottom-right.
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

        // Badge: IMDb yellow, rounded, bottom-right, kept inside the system's rounded mask.
        let badge = NSRect(x: s * 0.496, y: s * 0.12, width: s * 0.384, height: s * 0.192)
        let path = NSBezierPath(roundedRect: badge, xRadius: s * 0.036, yRadius: s * 0.036)
        let shadow = NSShadow()
        shadow.shadowColor = NSColor.black.withAlphaComponent(0.45)
        shadow.shadowBlurRadius = s * 0.016
        shadow.shadowOffset = NSSize(width: 0, height: -s * 0.0064)
        shadow.set()
        NSColor(red: 0xF5 / 255.0, green: 0xC5 / 255.0, blue: 0x18 / 255.0, alpha: 1).setFill()
        path.fill()
        NSShadow().set()
        NSColor.black.withAlphaComponent(0.85).setStroke()
        path.lineWidth = max(1, s * 0.0096)
        path.stroke()

        let font = NSFont.systemFont(ofSize: s * 0.116, weight: .black)
        let text = NSAttributedString(string: "IMDb", attributes: [.font: font, .foregroundColor: NSColor.black])
        let t = text.size()
        text.draw(at: NSPoint(x: badge.midX - t.width / 2, y: badge.midY - t.height / 2))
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

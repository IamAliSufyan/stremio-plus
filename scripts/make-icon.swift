// Usage: swift make-icon.swift <Stremio.icns> <output.iconset>
// Draws a yellow IMDb badge on the bottom-right of Stremio's app icon.
import AppKit

let args = CommandLine.arguments
guard args.count == 3, let base = NSImage(contentsOfFile: args[1]) else {
    FileHandle.standardError.write("usage: make-icon.swift <icns> <iconset>\n".data(using: .utf8)!)
    exit(1)
}
let outDir = args[2]
try? FileManager.default.createDirectory(atPath: outDir, withIntermediateDirectories: true)

func render(_ size: Int) -> Data {
    let s = CGFloat(size)
    let rep = NSBitmapImageRep(bitmapDataPlanes: nil, pixelsWide: size, pixelsHigh: size,
                               bitsPerSample: 8, samplesPerPixel: 4, hasAlpha: true, isPlanar: false,
                               colorSpaceName: .deviceRGB, bytesPerRow: 0, bitsPerPixel: 0)!
    NSGraphicsContext.saveGraphicsState()
    NSGraphicsContext.current = NSGraphicsContext(bitmapImageRep: rep)
    NSGraphicsContext.current?.imageInterpolation = .high

    base.draw(in: NSRect(x: 0, y: 0, width: s, height: s))

    // Badge: IMDb yellow, rounded, bottom-right, with a dark outline for contrast.
    let badge = NSRect(x: s * 0.44, y: s * 0.10, width: s * 0.50, height: s * 0.25)
    let path = NSBezierPath(roundedRect: badge, xRadius: s * 0.045, yRadius: s * 0.045)
    let shadow = NSShadow()
    shadow.shadowColor = NSColor.black.withAlphaComponent(0.45)
    shadow.shadowBlurRadius = s * 0.02
    shadow.shadowOffset = NSSize(width: 0, height: -s * 0.008)
    shadow.set()
    NSColor(red: 0xF5 / 255.0, green: 0xC5 / 255.0, blue: 0x18 / 255.0, alpha: 1).setFill()
    path.fill()
    NSShadow().set()
    NSColor.black.withAlphaComponent(0.85).setStroke()
    path.lineWidth = max(1, s * 0.012)
    path.stroke()

    let font = NSFont.systemFont(ofSize: s * 0.15, weight: .black)
    let text = NSAttributedString(string: "IMDb", attributes: [.font: font, .foregroundColor: NSColor.black])
    let t = text.size()
    text.draw(at: NSPoint(x: badge.midX - t.width / 2, y: badge.midY - t.height / 2))

    NSGraphicsContext.restoreGraphicsState()
    return rep.representation(using: .png, properties: [:])!
}

for (name, px) in [("16x16", 16), ("16x16@2x", 32), ("32x32", 32), ("32x32@2x", 64),
                   ("128x128", 128), ("128x128@2x", 256), ("256x256", 256),
                   ("256x256@2x", 512), ("512x512", 512), ("512x512@2x", 1024)] {
    try! render(px).write(to: URL(fileURLWithPath: "\(outDir)/icon_\(name).png"))
}

// Draws the iOS app icon (the same design as the Android TV icon: our own mark, not
// Stremio's logo). Full bleed: iOS rounds the corners itself. Run from the repo root:
//   swift platforms/ios/scripts/make-icon.swift
import AppKit


let purpleDark = NSColor(srgbRed: 0.13, green: 0.09, blue: 0.30, alpha: 1)
let purple = NSColor(srgbRed: 0.48, green: 0.36, blue: 0.96, alpha: 1)
let yellow = NSColor(srgbRed: 0.96, green: 0.77, blue: 0.09, alpha: 1)
let ink = NSColor(srgbRed: 0.08, green: 0.06, blue: 0.16, alpha: 1)

func png(_ w: Int, _ h: Int, _ path: String, _ draw: (CGFloat, CGFloat) -> Void) {
    let rep = NSBitmapImageRep(bitmapDataPlanes: nil, pixelsWide: w, pixelsHigh: h, bitsPerSample: 8,
                               samplesPerPixel: 4, hasAlpha: true, isPlanar: false,
                               colorSpaceName: .deviceRGB, bytesPerRow: 0, bitsPerPixel: 0)!
    NSGraphicsContext.saveGraphicsState()
    NSGraphicsContext.current = NSGraphicsContext(bitmapImageRep: rep)
    NSGraphicsContext.current?.imageInterpolation = .high
    draw(CGFloat(w), CGFloat(h))
    NSGraphicsContext.restoreGraphicsState()
    try? FileManager.default.createDirectory(atPath: (path as NSString).deletingLastPathComponent, withIntermediateDirectories: true)
    try! rep.representation(using: .png, properties: [:])!.write(to: URL(fileURLWithPath: path))
}

// The mark: a rounded play triangle with a "+" badge, inside a square of side s at (x, y).
func mark(x: CGFloat, y: CGFloat, s: CGFloat) {
    let cx = x + s * 0.47, cy = y + s * 0.5, r = s * 0.25
    let tri = NSBezierPath()
    tri.move(to: NSPoint(x: cx - r * 0.75, y: cy + r))
    tri.line(to: NSPoint(x: cx + r * 1.05, y: cy))
    tri.line(to: NSPoint(x: cx - r * 0.75, y: cy - r))
    tri.close()
    tri.lineJoinStyle = .round
    tri.lineWidth = s * 0.07
    NSColor.white.setFill(); NSColor.white.setStroke()
    tri.fill(); tri.stroke()

    let br = s * 0.17, bx = x + s * 0.74, by = y + s * 0.26
    let ring = NSBezierPath(ovalIn: NSRect(x: bx - br - s * 0.03, y: by - br - s * 0.03, width: (br + s * 0.03) * 2, height: (br + s * 0.03) * 2))
    purpleDark.setFill(); ring.fill()
    yellow.setFill(); NSBezierPath(ovalIn: NSRect(x: bx - br, y: by - br, width: br * 2, height: br * 2)).fill()
    let arm = br * 0.55, t = br * 0.26
    ink.setFill()
    NSBezierPath(roundedRect: NSRect(x: bx - arm, y: by - t / 2, width: arm * 2, height: t), xRadius: t / 2, yRadius: t / 2).fill()
    NSBezierPath(roundedRect: NSRect(x: bx - t / 2, y: by - arm, width: t, height: arm * 2), xRadius: t / 2, yRadius: t / 2).fill()
}

let dir = "platforms/ios/StremioPlus/Assets.xcassets/AppIcon.appiconset"
png(1024, 1024, "\(dir)/icon-1024.png") { w, h in
    NSGradient(starting: purple, ending: purpleDark)!.draw(in: NSRect(x: 0, y: 0, width: w, height: h), angle: -50)
    mark(x: w * 0.06, y: w * 0.06, s: w * 0.88)
}
try! """
{ "images" : [ { "filename" : "icon-1024.png", "idiom" : "universal", "platform" : "ios", "size" : "1024x1024" } ],
  "info" : { "author" : "xcode", "version" : 1 } }
""".write(toFile: "\(dir)/Contents.json", atomically: true, encoding: .utf8)
print("icon written to \(dir)")

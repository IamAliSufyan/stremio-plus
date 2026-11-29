// Draws the Android TV app's launcher icons and its home-screen banner (our own design,
// not Stremio's logo): a purple tile with a play mark and the yellow "+" badge the mod
// uses everywhere. Run from the repo root:
//   swift platforms/android-tv/scripts/make-icons.swift
import AppKit

let res = "platforms/android-tv/app/src/main/res"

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

func background(_ rect: NSRect, radius: CGFloat) {
    let path = NSBezierPath(roundedRect: rect, xRadius: radius, yRadius: radius)
    NSGradient(starting: purple, ending: purpleDark)!.draw(in: path, angle: -50)
}

// Launcher icons (the TV shows them in Settings → Apps and on some launchers).
for (dir, size) in [("mdpi", 48), ("hdpi", 72), ("xhdpi", 96), ("xxhdpi", 144), ("xxxhdpi", 192)] {
    png(size, size, "\(res)/mipmap-\(dir)/ic_launcher.png") { w, _ in
        let inset = w * 0.04
        background(NSRect(x: inset, y: inset, width: w - inset * 2, height: w - inset * 2), radius: w * 0.22)
        mark(x: 0, y: 0, s: w)
    }
}

// Home-screen banner: 320x180, the mark on the left and the name on the right.
png(320, 180, "\(res)/drawable-xhdpi/banner.png") { w, h in
    background(NSRect(x: 0, y: 0, width: w, height: h), radius: 0)
    mark(x: 14, y: (h - 112) / 2, s: 112)
    let style = NSMutableParagraphStyle(); style.alignment = .left
    let name = NSAttributedString(string: "Stremio\nPlus", attributes: [
        .font: NSFont.systemFont(ofSize: 38, weight: .bold), .foregroundColor: NSColor.white,
        .paragraphStyle: style, .kern: 0.2])
    let size = name.boundingRect(with: NSSize(width: 190, height: 160), options: [.usesLineFragmentOrigin])
    name.draw(with: NSRect(x: 132, y: (h - size.height) / 2, width: 190, height: size.height), options: [.usesLineFragmentOrigin])
}
print("icons written to \(res)")

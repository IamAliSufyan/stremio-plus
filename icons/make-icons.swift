// The one place the app icon is designed: draws every platform's icons and banners, so a
// change here updates them all. The design: Stremio's diamond with a play mark (as on
// Stremio's own icon) and a warm round "+" badge with a sparkle.
//
//   swift icons/make-icons.swift                          Android TV launcher icons and banner,
//                                                          and the iPhone app icon (files in git)
//   swift icons/make-icons.swift mac <out.iconset> [--rounded]
//                                                          Mac iconset, made by platforms/mac/build.sh
//
// Run from the repo root. A new platform gets its own section at the end.
import AppKit


func rgb(_ hex: Int) -> NSColor {
    NSColor(srgbRed: CGFloat((hex >> 16) & 255) / 255, green: CGFloat((hex >> 8) & 255) / 255, blue: CGFloat(hex & 255) / 255, alpha: 1)
}
// Colours measured from Stremio's own app icon.
let backTop = rgb(0x2B1B8E), backBottom = rgb(0x150C52)       // tile behind the diamond
let diamondTop = rgb(0x977FF9), diamondBottom = rgb(0x0A47A0)  // the diamond
let play = rgb(0xEDEDED)                                       // the play mark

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

func background(_ rect: NSRect) {
    NSGradient(starting: backBottom, ending: backTop)!.draw(in: rect, angle: 90)
}

/// Stremio's diamond (a rounded square turned 45°) with its play mark, centred at c;
/// r is the distance from the centre to a corner.
func diamond(_ c: NSPoint, _ r: CGFloat) {
    let side = r * sqrt(2) * 1.08                   // a bit larger: the rounding pulls the corners in
    let shape = NSBezierPath(roundedRect: NSRect(x: -side / 2, y: -side / 2, width: side, height: side),
                             xRadius: side * 0.16, yRadius: side * 0.16)
    var turn = AffineTransform(translationByX: c.x, byY: c.y)
    turn.rotate(byDegrees: 45)
    shape.transform(using: turn)
    NSGraphicsContext.saveGraphicsState()
    let glow = NSShadow()
    glow.shadowColor = NSColor.black.withAlphaComponent(0.35)
    glow.shadowBlurRadius = r * 0.08
    glow.shadowOffset = NSSize(width: 0, height: -r * 0.03)
    glow.set()
    diamondBottom.setFill(); shape.fill()
    NSGraphicsContext.restoreGraphicsState()
    NSGradient(starting: diamondBottom, ending: diamondTop)!.draw(in: shape, angle: 90)

    // Play mark: a softly rounded triangle, slightly right of centre like Stremio's.
    let h = r * 0.27, tri = NSBezierPath()
    tri.move(to: NSPoint(x: c.x - h * 0.72, y: c.y + h))
    tri.line(to: NSPoint(x: c.x + h * 1.02, y: c.y))
    tri.line(to: NSPoint(x: c.x - h * 0.72, y: c.y - h))
    tri.close()
    tri.lineJoinStyle = .round
    tri.lineWidth = h * 0.22
    play.setFill(); play.setStroke()
    tri.fill(); tri.stroke()
}

/// The Mac app's badge: a warm round coin with a white "+" and a small sparkle, d wide, centred at c.
func badge(_ c: NSPoint, _ d: CGFloat) {
    let coin = NSRect(x: c.x - d / 2, y: c.y - d / 2, width: d, height: d)
    let circle = NSBezierPath(ovalIn: coin)
    let shadow = NSShadow()
    shadow.shadowColor = NSColor.black.withAlphaComponent(0.5)
    shadow.shadowBlurRadius = d * 0.09
    shadow.shadowOffset = NSSize(width: 0, height: -d * 0.035)
    NSGraphicsContext.saveGraphicsState()
    shadow.set()
    NSColor.white.setFill()
    circle.fill()
    NSGraphicsContext.restoreGraphicsState()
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
    circle.lineWidth = max(1, d * 0.035)
    circle.stroke()

    let arm = d * 0.30, thick = d * 0.17
    let plus = NSBezierPath()
    plus.append(NSBezierPath(roundedRect: NSRect(x: c.x - arm, y: c.y - thick / 2, width: arm * 2, height: thick), xRadius: thick / 2, yRadius: thick / 2))
    plus.append(NSBezierPath(roundedRect: NSRect(x: c.x - thick / 2, y: c.y - arm, width: thick, height: arm * 2), xRadius: thick / 2, yRadius: thick / 2))
    NSGraphicsContext.saveGraphicsState()
    let ps = NSShadow()
    ps.shadowColor = NSColor(red: 0.55, green: 0.10, blue: 0.15, alpha: 0.45)
    ps.shadowBlurRadius = d * 0.025
    ps.shadowOffset = NSSize(width: 0, height: -d * 0.015)
    ps.set()
    NSColor.white.setFill()
    plus.fill()
    NSGraphicsContext.restoreGraphicsState()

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

/// The mark in a square of side s at (x, y), sized for the visible part of the icon.
/// Everything stays inside a circle of radius 0.46 s, so a round mask never cuts it.
func mark(x: CGFloat, y: CGFloat, s: CGFloat) {
    let c = NSPoint(x: x + s / 2, y: y + s / 2)
    diamond(c, s * 0.40)
    let d = s * 0.30, off = s * 0.205                       // badge at the bottom-right, over the diamond's edge
    badge(NSPoint(x: c.x + off, y: c.y - off), d)
}

// MARK: - Android TV

func androidTVIcons() {
    let res = "platforms/android-tv/app/src/main/res"
    // Adaptive icon: 108 dp layers, of which the launcher shows the middle 72 dp (round, square
    // or squircle). The background fills everything; the foreground draws the mark in the 72 dp.
    let densities = [("mdpi", 1.0), ("hdpi", 1.5), ("xhdpi", 2.0), ("xxhdpi", 3.0), ("xxxhdpi", 4.0)]
    for (dir, scale) in densities {
        let layer = Int(108 * scale)
        png(layer, layer, "\(res)/mipmap-\(dir)/ic_launcher_background.png") { w, h in background(NSRect(x: 0, y: 0, width: w, height: h)) }
        png(layer, layer, "\(res)/mipmap-\(dir)/ic_launcher_foreground.png") { w, _ in
            let visible = w * 72 / 108
            mark(x: (w - visible) / 2, y: (w - visible) / 2, s: visible)
        }
        // Plain icons for anything that doesn't use the adaptive one: full-bleed square and a circle.
        let size = Int(48 * scale)
        png(size, size, "\(res)/mipmap-\(dir)/ic_launcher.png") { w, h in
            background(NSRect(x: 0, y: 0, width: w, height: h))
            mark(x: 0, y: 0, s: w)
        }
        png(size, size, "\(res)/mipmap-\(dir)/ic_launcher_round.png") { w, h in
            NSBezierPath(ovalIn: NSRect(x: 0, y: 0, width: w, height: h)).addClip()
            background(NSRect(x: 0, y: 0, width: w, height: h))
            mark(x: 0, y: 0, s: w)
        }
    }
    let adaptive = """
    <?xml version="1.0" encoding="utf-8"?>
    <adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">
        <background android:drawable="@mipmap/ic_launcher_background" />
        <foreground android:drawable="@mipmap/ic_launcher_foreground" />
    </adaptive-icon>

    """
    try? FileManager.default.createDirectory(atPath: "\(res)/mipmap-anydpi-v26", withIntermediateDirectories: true)
    for name in ["ic_launcher", "ic_launcher_round"] {
        try! adaptive.write(toFile: "\(res)/mipmap-anydpi-v26/\(name).xml", atomically: true, encoding: .utf8)
    }

    // Home-screen banner: 320x180, the mark on the left and the name on the right.
    png(320, 180, "\(res)/drawable-xhdpi/banner.png") { w, h in
        background(NSRect(x: 0, y: 0, width: w, height: h))
        mark(x: 10, y: (h - 130) / 2, s: 130)
        let style = NSMutableParagraphStyle(); style.alignment = .left
        let name = NSAttributedString(string: "Stremio\nPlus", attributes: [
            .font: NSFont.systemFont(ofSize: 38, weight: .bold), .foregroundColor: NSColor.white,
            .paragraphStyle: style, .kern: 0.2])
        let size = name.boundingRect(with: NSSize(width: 180, height: 160), options: [.usesLineFragmentOrigin])
        name.draw(with: NSRect(x: 146, y: (h - size.height) / 2, width: 180, height: size.height), options: [.usesLineFragmentOrigin])
    }
}

// MARK: - iPhone

func iPhoneIcon() {
    // iPhone app icon: one full-bleed 1024 px square (iOS rounds the corners itself).
    png(1024, 1024, "platforms/ios/StremioPlus/Assets.xcassets/AppIcon.appiconset/icon-1024.png") { w, h in
        background(NSRect(x: 0, y: 0, width: w, height: h))
        mark(x: 0, y: 0, s: w)
    }
}

// MARK: - Mac

/// Mac iconset. Full bleed, since macOS 26 applies its own rounded mask; with --rounded, on
/// the standard macOS icon shape with transparent margins (for the Finder icon set on Stremio
/// itself, which macOS doesn't mask).
func macIcons(_ outDir: String, rounded: Bool) {
    for (name, px) in [("16x16", 16), ("16x16@2x", 32), ("32x32", 32), ("32x32@2x", 64),
                       ("128x128", 128), ("128x128@2x", 256), ("256x256", 256),
                       ("256x256@2x", 512), ("512x512", 512), ("512x512@2x", 1024)] {
        png(px, px, "\(outDir)/icon_\(name).png") { w, h in
            var area = NSRect(x: 0, y: 0, width: w, height: h)
            if rounded {   // macOS icon grid: an 824/1024 rounded square, centred
                area = area.insetBy(dx: w * 0.0977, dy: h * 0.0977)
                NSBezierPath(roundedRect: area, xRadius: area.width * 0.225, yRadius: area.width * 0.225).addClip()
            }
            background(area)
            mark(x: area.minX, y: area.minY, s: area.width)
        }
    }
}

// MARK: - Run

let args = CommandLine.arguments
if args.count >= 3 && args[1] == "mac" {
    macIcons(args[2], rounded: args.dropFirst(3).contains("--rounded"))
} else if args.count == 1 {
    androidTVIcons()
    iPhoneIcon()
    print("icons written for Android TV and iPhone")
} else {
    FileHandle.standardError.write("usage: swift icons/make-icons.swift [mac <out.iconset> [--rounded]]\n".data(using: .utf8)!)
    exit(1)
}

import CoreGraphics
import UIKit

/// Draws the looks of the floating window with CoreGraphics (y axis pointing down). Main thread only.
final class HudContext: HudCanvas {
    private let ctx: CGContext
    private static var widths: [String: CGFloat] = [:]
    private static var tints: [String: UInt32] = [:]

    /// Still pictures wait for their cards.
    private let direct: Bool

    init(_ ctx: CGContext, direct: Bool = false) {
        self.ctx = ctx
        self.direct = direct
    }

    private func color(_ c: UInt32) -> CGColor {
        CGColor(srgbRed: CGFloat((c >> 16) & 0xFF) / 255, green: CGFloat((c >> 8) & 0xFF) / 255, blue: CGFloat(c & 0xFF) / 255, alpha: CGFloat(c >> 24) / 255)
    }

    private func cgPath(_ p: HudPath) -> CGPath {
        switch p {
        case let .round(r, q):
            let k = min(q, r.width / 2, r.height / 2)
            return k > 0 ? UIBezierPath(roundedRect: r, cornerRadius: k).cgPath : CGPath(rect: r, transform: nil)
        case let .poly(points, closed):
            let path = CGMutablePath()
            path.addLines(between: points)
            if closed { path.closeSubpath() }
            return path
        case let .curve(a, b, c, d):
            let path = CGMutablePath()
            path.move(to: a)
            path.addCurve(to: d, control1: b, control2: c)
            return path
        case let .svg(d, at, k):
            var t = CGAffineTransform(translationX: at.x, y: at.y).scaledBy(x: k, y: k)
            let path = MainActor.assumeIsolated { SVGPath.path(d).cgPath }
            return path.copy(using: &t) ?? path
        case let .ring(r, width, radius):
            // The inner edge runs the other way round, so it is a hole.
            let path = UIBezierPath(rect: r)
            path.append(UIBezierPath(roundedRect: r.insetBy(dx: width, dy: width), cornerRadius: radius).reversing())
            return path.cgPath
        }
    }

    func save() { ctx.saveGState() }
    func restore() { ctx.restoreGState() }

    func rotate(_ degrees: CGFloat, around p: CGPoint) {
        ctx.translateBy(x: p.x, y: p.y)
        ctx.rotate(by: degrees * .pi / 180)
        ctx.translateBy(x: -p.x, y: -p.y)
    }

    func slant(_ a: CGFloat, _ b: CGFloat, _ c: CGFloat, _ d: CGFloat, around p: CGPoint) {
        ctx.translateBy(x: p.x, y: p.y)
        ctx.concatenate(CGAffineTransform(a: a, b: b, c: c, d: d, tx: 0, ty: 0))
        ctx.translateBy(x: -p.x, y: -p.y)
    }

    func shade(_ path: HudPath, from a: CGPoint, to b: CGPoint, _ colors: [UInt32], _ mix: HudMix) {
        guard let g = CGGradient(colorsSpace: CGColorSpace(name: CGColorSpace.sRGB), colors: colors.map(color) as CFArray, locations: nil) else { return }
        ctx.saveGState()
        ctx.addPath(cgPath(path))
        ctx.clip()
        ctx.setBlendMode(mix == .overlay ? .overlay : mix == .screen ? .screen : .normal)
        ctx.drawLinearGradient(g, start: a, end: b, options: [.drawsBeforeStartLocation, .drawsAfterEndLocation])
        ctx.restoreGState()
    }

    func light(_ o: CGPoint, _ far: CGFloat, _ c: UInt32, _ mix: HudMix) {
        let on = Double(c >> 24) / 255, colors = [1, 0.72, 0.22, 0].map { color(HudColor.alpha(c | 0xFF000000, on * $0)) }
        guard let g = CGGradient(colorsSpace: CGColorSpace(name: CGColorSpace.sRGB), colors: colors as CFArray, locations: [0, 0.35, 0.7, 1]) else { return }
        ctx.saveGState()
        ctx.setBlendMode(mix == .overlay ? .overlay : mix == .screen ? .screen : .normal)
        ctx.drawRadialGradient(g, startCenter: o, startRadius: 0, endCenter: o, endRadius: far, options: [])
        ctx.restoreGState()
    }

    func clip(_ path: HudPath) {
        ctx.addPath(cgPath(path))
        ctx.clip()
    }

    func fill(_ path: HudPath, _ c: UInt32) {
        ctx.setFillColor(color(c))
        ctx.addPath(cgPath(path))
        ctx.fillPath()
    }

    func stroke(_ path: HudPath, _ c: UInt32, _ width: CGFloat, dash: [CGFloat], round: Bool) {
        ctx.saveGState()
        ctx.setStrokeColor(color(c))
        ctx.setLineWidth(width)
        ctx.setLineCap(round ? .round : .butt)
        ctx.setLineJoin(round ? .round : .miter)
        if !dash.isEmpty { ctx.setLineDash(phase: 0, lengths: dash) }
        ctx.addPath(cgPath(path))
        ctx.strokePath()
        ctx.restoreGState()
    }

    private func picture(_ image: HudImage) -> UIImage? {
        MainActor.assumeIsolated {
            switch image {
            case .portrait(let key): return BrawlerPortraitCache.shared.cachedImage(for: key)
            case .figure(let key): return BrawlerPortraitCache.shared.cachedFigure(for: key)
            case .role(let role): return OfficialAssetLoader.shared.roleIcon(for: role)
            case .part(let url, let grey): return BrawlerPortraitCache.shared.cachedPart(url, grey: grey)
            case .foil(let sheet, let small, let n): return CardStore.shared.foil(sheet, small: small, frame: n, direct: direct)
            case .card(let figure, let layer): return CardStore.shared.layer(figure, layer, direct: direct)
            case .rim(let kind, let lamp): return CardStore.shared.rim(kind, lamp)
            }
        }
    }

    func has(_ image: HudImage) -> Bool { picture(image) != nil }

    func draw(_ image: HudImage, in r: CGRect, alpha: CGFloat, mix: HudMix) {
        guard let img = picture(image) else { return }
        if case .foil = image { ctx.interpolationQuality = .low } else { ctx.interpolationQuality = .high }
        UIGraphicsPushContext(ctx)
        img.draw(in: r, blendMode: mix == .overlay ? .overlay : mix == .screen ? .screen : .normal, alpha: alpha)
        UIGraphicsPopContext()
    }

    private func attributes(_ size: CGFloat, _ heavy: Bool) -> [NSAttributedString.Key: Any] {
        [.font: heavy ? OverlayFont.digits(size, .black) : OverlayFont.digits(size, .bold), .kern: size * (size >= 20 ? -0.045 : -0.015)]
    }

    func width(_ s: String, _ size: CGFloat, heavy: Bool) -> CGFloat {
        let key = "\(heavy)\(size)|\(s)"
        if let w = Self.widths[key] { return w }
        let w = (s as NSString).size(withAttributes: attributes(size, heavy)).width
        if Self.widths.count > 3000 { Self.widths.removeAll() }
        Self.widths[key] = w
        return w
    }

    func text(_ s: String, _ x: CGFloat, _ baseline: CGFloat, _ size: CGFloat, heavy: Bool, _ c: UInt32) {
        var a = attributes(size, heavy)
        a[.foregroundColor] = UIColor(cgColor: color(c))
        let ascender = (a[.font] as? UIFont)?.ascender ?? size
        UIGraphicsPushContext(ctx)
        (s as NSString).draw(at: CGPoint(x: x, y: baseline - ascender), withAttributes: a)
        UIGraphicsPopContext()
    }

    /// Most frequent colour along the top and the sides of the icon; dark and grey ones count less.
    func tint(_ key: String) -> UInt32 {
        if let c = Self.tints[key] { return c }
        guard let img = picture(.portrait(key))?.cgImage else { return 0xFF2C2C32 }
        let n = 100
        var px = [UInt8](repeating: 0, count: n * n * 4)
        let drawn = px.withUnsafeMutableBytes { raw -> Bool in
            guard let c = CGContext(data: raw.baseAddress, width: n, height: n, bitsPerComponent: 8, bytesPerRow: n * 4, space: CGColorSpaceCreateDeviceRGB(), bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue) else { return false }
            c.draw(img, in: CGRect(x: 0, y: 0, width: n, height: n))
            return true
        }
        guard drawn else { return 0xFF2C2C32 }
        var groups: [(c: [Int], weight: Double)] = []
        let steps = (0..<20).map { $0 * 5 + 2 }
        for (x, y) in steps.map({ ($0, 4) }) + steps.map({ (4, $0) }) + steps.map({ (95, $0) }) {
            let i = (y * n + x) * 4
            guard px[i + 3] > 200 else { continue }
            let c = [Int(px[i]), Int(px[i + 1]), Int(px[i + 2])]
            let hi = c.max()!, spread = hi - c.min()!
            let weight = hi < 50 || spread < 26 ? 0.3 : Double(spread) < Double(hi) * 0.35 ? 0.55 : 1
            if let g = groups.firstIndex(where: { abs($0.c[0] - c[0]) + abs($0.c[1] - c[1]) + abs($0.c[2] - c[2]) < 60 }) { groups[g].weight += weight } else { groups.append((c, weight)) }
        }
        var c = groups.max { $0.weight < $1.weight }?.c ?? [44, 44, 50]
        if c.max()! < 44 { c = [44, 44, 50] }
        let out = 0xFF000000 | UInt32(c[0]) << 16 | UInt32(c[1]) << 8 | UInt32(c[2])
        Self.tints[key] = out
        return out
    }
}

/// The soft change from one picture to the next.
final class HudFade {
    static let time: CFTimeInterval = 0.26
    private var before: CGImage?
    private var changed: CFTimeInterval = 0

    /// The picture that is on the screen now fades into the next one.
    func change(from image: CGImage?) {
        before = image
        changed = CACurrentMediaTime()
    }

    func stop() { before = nil }

    func overlay(_ ctx: CGContext, _ size: CGSize) {
        guard let img = before else { return }
        let t = 1 - pow(1 - min(1, max(0, (CACurrentMediaTime() - changed) / Self.time)), 3)
        guard t < 1, img.width == Int(size.width), img.height == Int(size.height) else { before = nil; return }
        UIGraphicsPushContext(ctx)
        UIImage(cgImage: img).draw(in: CGRect(origin: .zero, size: size), blendMode: .normal, alpha: 1 - t)
        UIGraphicsPopContext()
    }
}

/// A look as a still picture, for the previews in the app.
@MainActor
enum HudPicture {
    private static let memory = NSCache<NSString, UIImage>()

    static func image(_ look: OverlayLook, scene: String, english: Bool, compact: Bool = false) -> UIImage {
        let cache = BrawlerPortraitCache.shared
        let keys = HudScenes.keys
        cache.prefetch(keys: keys)
        if look.figures || look.style == .broadcast || look.style == .cards && look.trading { cache.prefetchFigures(keys: keys) }
        let parts = look.build ? (HudScenes.all(english: english).first { $0.0 == scene }?.1.partURLs ?? []) : []
        cache.prefetchParts(parts)
        // Drawn again only when a picture of a brawler has arrived since.
        let loaded = keys.filter { cache.cachedImage(for: $0) != nil }.count + keys.filter { cache.cachedFigure(for: $0) != nil }.count + parts.filter { cache.cachedPart($0.url, grey: false) != nil }.count
        let name = "\(look)|\(scene)|\(english ? SlesLang.current : "de")|\(compact)|\(loaded)" as NSString
        if let known = memory.object(forKey: name) { return known }
        let image = draw(look, scene, english, compact)
        memory.setObject(image, forKey: name)
        return image
    }

    private static func draw(_ look: OverlayLook, _ scene: String, _ english: Bool, _ compact: Bool) -> UIImage {
        if look.style == .classic {
            let message = HudScenes.all(english: english).first { $0.0 == scene }?.2
            return FloatingPiPController.classicImage(HudScenes.payload(message == nil ? scene : "pick", english: english), compact: compact, build: look.build, fresh: message)
        }
        let entry = HudScenes.all(english: english).first { $0.0 == scene }!
        let format = UIGraphicsImageRendererFormat()
        format.scale = 3
        format.opaque = true
        return UIGraphicsImageRenderer(size: HudStyles.size(look, entry.1, fresh: entry.2), format: format).image { r in
            HudStyles(HudContext(r.cgContext, direct: true), look, entry.1, fresh: entry.2).draw()
        }
    }

    /// The thin strip while the match plays.
    static func strip(english: Bool) -> UIImage {
        let entry = HudScenes.all(english: english).first { $0.0 == "done" }!
        let format = UIGraphicsImageRendererFormat()
        format.scale = 3
        format.opaque = true
        return UIGraphicsImageRenderer(size: HudStyles.slimSize, format: format).image { HudStyles.drawSlim(HudContext($0.cgContext), entry.1) }
    }
}

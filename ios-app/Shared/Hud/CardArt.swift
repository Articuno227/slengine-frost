import Foundation
#if canImport(CoreGraphics)
import CoreGraphics
#endif

/// The pictures of the trading cards: a figure behind black glass, its class behind it: engraved, as splinters of foil,
/// as a gemstone or as gold (`CardLevel`).
/// Everything that does not change with the angle is worked out once per card. The same steps as in CardArt.kt.
enum CardArt {
    enum Kind: String, Hashable {
        case big, big_duo, small, small_duo
        var two: Bool { self == .big_duo || self == .small_duo }
        var size: CGSize {
            switch self { case .big: return CGSize(width: 122, height: 184); case .big_duo: return CGSize(width: 176, height: 184); case .small: return CGSize(width: 57, height: 88); case .small_duo: return CGSize(width: 68, height: 63) }
        }
        var horizon: CGFloat { switch self { case .big, .big_duo: return 107; case .small: return 61; case .small_duo: return 41 } }
        /// Without the number the picture is higher.
        func horizon(bare: Bool) -> CGFloat {
            guard bare else { return horizon }
            switch self { case .big: return 124; case .big_duo: return 117; case .small: return 77; case .small_duo: return 52 }
        }
        var large: Bool { self == .big || self == .big_duo }
        var radius: CGFloat { large ? 9 : 6 }
        /// Everything fine is finer on a small card.
        var e: CGFloat { large ? 1 : 0.55 }
        /// Where the symbols of the classes stand: centre and size.
        var symbols: [(x: CGFloat, y: CGFloat, size: CGFloat)] {
            switch self { case .big: return [(60, 55, 150)]; case .big_duo: return [(34, 52, 128), (142, 52, 128)]; case .small: return [(28.5, 31, 74)]; case .small_duo: return [(14, 21, 52), (54, 21, 52)] }
        }
    }
    enum Layer: Hashable { case body, left, right, under }
    struct Figure: Hashable {
        let kind: Kind; let keys: [String]; let tints: [UInt32]
        var level = CardLevel.solid, bare = false
        var horizon: CGFloat { kind.horizon(bare: bare) }
        var zoom: CGFloat { level == .top ? 0.86 : level == .strong ? 0.88 : 1 }
        /// The light along a figure in front of gold is gold.
        func light(_ i: Int) -> UInt32 { level == .top ? 0xFFD79A3C : tints[i] }
    }
    /// The class behind the figure under several lights; `splinters`: foil over the whole card, behind the gold.
    struct Sheet: Hashable {
        let role: BrawlerRole?; let level: CardLevel; let tint: UInt32
        static func splinters(_ tint: UInt32) -> Sheet { Sheet(role: nil, level: .top, tint: tint) }
        var file: String {
            guard let role else { return "folie_voll" }
            return ["rauch_", "folie_", "stein_", "gold_"][level.rawValue] + (role == .assassin ? "assassin" : role.rawValue.lowercased())
        }
        /// Two pictures for the engraving, one for each side of its light.
        var frames: Int { role == nil ? 5 : [2, 7, 5, 5][level.rawValue] }
        /// Colour for every brightness; nil: the sheet has its own colours.
        func colors(_ frame: Int) -> [UInt32]? { role == nil || level == .solid ? CardArt.ramp(tint) : level == .strong ? CardArt.gem(tint, swing: frame % 2 == 0 ? 13 : -13) : nil }
        /// The same for all colours, so that it is kept once only.
        var key: String { file + (role == nil || level == .solid || level == .strong ? " \(tint)" : "") }
    }
    /// RGBA, multiplied with its opacity.
    struct Pixels { let w: Int, h: Int; var px: [UInt8] }

    static let edge: CGFloat = 8
    /// One picture in a sheet; the symbol stands in its middle and is 150 wide there.
    static let sheet: CGFloat = 136

    // MARK: Place of the head

    private struct Heads: Decodable { let k: [String: [CGFloat]]; let g: [String: [CGFloat]] }
    /// The tests have no app bundle.
    static var testData: Data?
    private static let heads: Heads? = (Bundle.main.url(forResource: "koepfe", withExtension: "json").flatMap { try? Data(contentsOf: $0) } ?? testData).flatMap { try? JSONDecoder().decode(Heads.self, from: $0) }

    /// The head as large as its field allows, the chin just above the horizon `hz`; `zoom` makes it smaller.
    static func place(_ kind: Kind, _ key: String, _ n: Int, ratio: CGFloat, hz: CGFloat, zoom: CGFloat) -> CGRect {
        let id = BrawlerCatalog.info(for: key)?.brawlifyId.map { "\($0)" } ?? ""
        let b = (kind.two ? heads?.g[id] : nil) ?? heads?.k[id] ?? [0.12, 0, 0.88, 0.5]
        let f: (mid: CGFloat, top: CGFloat, low: CGFloat, wide: CGFloat)
        switch kind {
        case .big: f = (61, 6.5, hz - 7, 97)
        case .small: f = (28.5, 4, hz - 3, 49)
        case .big_duo: f = n == 0 ? (45, 14, hz - 7, 76) : (128, 9, hz - 13, 80)
        case .small_duo: f = (n == 0 ? 18.5 : 49.5, 4, hz - 1, 33)
        }
        let full = min((f.low - f.top) / (b[3] - b[1]), f.wide / ((b[2] - b[0]) * ratio)), h = full * zoom, w = h * ratio
        let free = f.low - f.top - (b[3] - b[1]) * full
        return CGRect(x: f.mid - (b[0] + b[2]) / 2 * w, y: f.low - free * 0.38 - b[3] * h, width: w, height: h)
    }

    // MARK: Pixels

    /// `draw` lays the figure of a brawler into a picture of the size, `k` pixels per unit. Any thread.
    static func layers(_ f: Figure, k: CGFloat, ratio: (String) -> CGFloat, draw: (String, CGRect, Int, Int) -> [UInt8]?) -> [Layer: Pixels]? {
        let w = Int(((f.kind.size.width + 2 * edge) * k).rounded()), h = Int(((f.horizon + edge) * k).rounded())
        var all: [[Float]]?
        for (i, key) in f.keys.enumerated() {
            let at = place(f.kind, key, i, ratio: ratio(key), hz: f.horizon, zoom: f.zoom)
            guard let px = draw(key, CGRect(x: (at.minX + edge) * k, y: (at.minY + edge) * k, width: at.width * k, height: at.height * k), w, h) else { return nil }
            let x0 = Float((f.kind.size.width * 0.45 + edge) * k), x1 = Float((f.kind.size.width * 0.51 + edge) * k)
            let one = carve(px, w, h, Float(k), Float(f.kind.e), f.light(i), i == 0 ? nil : (x0, x1))
            guard var under = all else { all = one; continue }
            // The second one stands in front and covers the light of the first.
            for p in 0..<(w * h) {
                let gone = 1 - one[0][p * 4 + 3]
                for l in 0..<3 { for c in 0..<4 { let q = p * 4 + c; under[l][q] = l == 0 ? under[l][q] * gone + one[l][q] : under[l][q] * gone * (1 - one[l][p * 4 + 3]) + one[l][q] } }
            }
            all = under
        }
        guard let all else { return nil }
        func bytes(_ v: [Float]) -> [UInt8] { v.map { UInt8(max(0, min(255, $0 * 255))) } }
        let deep = Int((f.kind.size.height - f.horizon) * 0.62 * k)
        var under = [Float](repeating: 0, count: w * deep * 4)
        for y in 0..<min(deep, h) {
            let t = Float(y) / Float(deep), on = t < 0.3 ? 0.30 - t / 0.3 * 0.21 : 0.09 * (1 - (t - 0.3) / 0.7)
            for i in 0..<(w * 4) { under[y * w * 4 + i] = all[0][(h - 1 - y) * w * 4 + i] * on }
        }
        return [.body: Pixels(w: w, h: h, px: bytes(all[0])), .left: Pixels(w: w, h: h, px: bytes(all[1])), .right: Pixels(w: w, h: h, px: bytes(all[2])), .under: Pixels(w: w, h: deep, px: bytes(under))]
    }

    /// Cleans the edge of a cut-out figure, lets its body sink into the dark and finds the light along its edges: body, left, right.
    private static func carve(_ px: [UInt8], _ w: Int, _ h: Int, _ k: Float, _ e: Float, _ tint: UInt32, _ fade: (Float, Float)?) -> [[Float]] {
        let n = w * h
        var a = [Float](repeating: 0, count: n)
        for i in 0..<n { let v = Float(px[i * 4 + 3]) / 255; a[i] = v < 0.463 ? v * max(0, (v - 0.275) / 0.188) : v }
        let near = blur(a, w, h, max(1, Int((1.1 * k * e).rounded())))
        // Loose threads around the figure: hardly anything beside them.
        for i in 0..<n { a[i] *= min(1, max(0, (near[i] - 0.24) / 0.12)) }
        let wide = blur(a, w, h, max(1, Int((2.6 * k * e).rounded())))
        var out = [[Float]](repeating: [Float](repeating: 0, count: n * 4), count: 3)
        let top = Float(edge) * k, hz = Float(h), own = lch(tint), pale = own.c < 0.09, c = pale ? 0.05 : min(0.19, max(0.11, own.c))
        let glow = rgb(pale ? 0.80 : 0.70, c, own.h), rim = rgb(0.90, min(c * 0.75, 0.12), own.h), bright = rgb(0.975, 0.012, own.h)
        func gone(_ m: [Float], _ x: Int, _ y: Int, _ d: Float, _ o: Float) -> Float {
            let u = x - Int((d * o * e * k).rounded()), v = y - Int((0.5 * o * e * k).rounded())
            return u < 0 || v < 0 || u >= w || v >= h ? 1 : 1 - m[v * w + u]
        }
        for y in 0..<h {
            let t = min(1, max(0, (Float(y) - top) / (hz - top))), deep = min(1, max(0, (t - 0.66) / 0.34))
            let dark = deep < 0.6 ? deep / 0.6 * 0.22 : 0.22 + (deep - 0.6) / 0.4 * 0.40, on = 1 - 0.75 * min(1, max(0, (t - 0.5) * 2))
            for x in 0..<w {
                let i = y * w + x
                guard a[i] > 0 else { continue }
                let side = fade.map { min(1, max(0, (Float(x) - $0.0) / ($0.1 - $0.0))) } ?? 1
                guard side > 0 else { continue }
                let m = (1 - 0.62 * (1 - wide[i])) * (1 - dark), full = a[i] * side
                // The source is multiplied with its own opacity.
                let back = Float(px[i * 4 + 3]) / 255
                for q in 0..<3 { out[0][i * 4 + q] = min(1, Float(px[i * 4 + q]) / 255 / back) * m * full }
                out[0][i * 4 + 3] = full
                for s in 0..<2 {
                    let d: Float = s == 0 ? 0.9 : -0.9
                    let g = gone(wide, x, y, d, 5.5), r = gone(near, x, y, d, 1.9)
                    let soft = 0.62 * g * g, edge = 0.75 * r * r, sharp = 0.95 * gone(a, x, y, d, 0.62)
                    let rest2 = 1 - sharp, rest1 = rest2 * (1 - edge), o = sharp + rest2 * edge + rest1 * soft
                    guard o > 0.004 else { continue }
                    let f = full * on
                    for q in 0..<3 { out[s + 1][i * 4 + q] = (bright[q] * sharp + rim[q] * rest2 * edge + glow[q] * rest1 * soft) * f }
                    out[s + 1][i * 4 + 3] = o * f
                }
            }
        }
        return out
    }

    /// Twice the mean of the neighbours, which is soft enough.
    private static func blur(_ m: [Float], _ w: Int, _ h: Int, _ r: Int) -> [Float] {
        var a = m
        for _ in 0..<2 { a = lines(lines(a, w, h, r, 1, w), h, w, r, w, 1) }
        return a
    }

    private static func lines(_ m: [Float], _ len: Int, _ count: Int, _ r: Int, _ step: Int, _ next: Int) -> [Float] {
        var out = [Float](repeating: 0, count: m.count)
        let f = 1 / Float(2 * r + 1)
        for j in 0..<count {
            let o = j * next
            var sum: Float = 0
            for i in 0..<min(r, len) { sum += m[o + i * step] }
            for i in 0..<len {
                if i + r < len { sum += m[o + (i + r) * step] }
                if i - r - 1 >= 0 { sum -= m[o + (i - r - 1) * step] }
                out[o + i * step] = sum * f
            }
        }
        return out
    }

    // MARK: Colours (OKLCH), so that all brawlers look equally bright

    private static func linear(_ v: Float) -> Float { v <= 0.04045 ? v / 12.92 : powf((v + 0.055) / 1.055, 2.4) }

    static func lch(_ c: UInt32) -> (l: Float, c: Float, h: Float) {
        let r = linear(Float((c >> 16) & 0xFF) / 255), g = linear(Float((c >> 8) & 0xFF) / 255), b = linear(Float(c & 0xFF) / 255)
        let l = cbrtf(0.41222147 * r + 0.53633254 * g + 0.05144599 * b), m = cbrtf(0.2119035 * r + 0.6806995 * g + 0.10739696 * b), s = cbrtf(0.08830246 * r + 0.28171884 * g + 0.6299787 * b)
        let x = 1.9779985 * l - 2.4285922 * m + 0.4505937 * s, y = 0.02590404 * l + 0.7827718 * m - 0.80867577 * s
        return (0.21045426 * l + 0.7936178 * m - 0.00407205 * s, hypotf(x, y), atan2f(y, x) * 180 / .pi)
    }

    /// Less colourful until the screen can show it.
    static func rgb(_ l: Float, _ chroma: Float, _ hue: Float) -> [Float] {
        var c = chroma
        let a = hue * .pi / 180
        for n in 0..<30 {
            let x = c * cosf(a), y = c * sinf(a)
            let p = powf(max(0, l + 0.39633778 * x + 0.21580376 * y), 3), q = powf(max(0, l - 0.10556135 * x - 0.06385417 * y), 3), s = powf(max(0, l - 0.08948418 * x - 1.2914855 * y), 3)
            let r: Float = 4.0767417 * p - 3.3077116 * q + 0.23096994 * s
            let g: Float = -1.268438 * p + 2.6097574 * q - 0.3413194 * s
            let b: Float = -0.00419609 * p - 0.7034186 * q + 1.7076147 * s
            let v = [r, g, b]
            if n == 29 || v.allSatisfy({ $0 > -0.002 && $0 < 1.002 }) { return v.map { let u = min(1, max(0, $0)); return u <= 0.0031308 ? 12.92 * u : 1.055 * powf(u, 1 / 2.4) - 0.055 } }
            c *= 0.92
        }
        return [0, 0, 0]
    }

    static func color(_ l: Float, _ c: Float, _ h: Float) -> UInt32 { rgb(l, c, h).reduce(UInt32(0xFF)) { $0 << 8 | UInt32($1 * 255) } }

    /// The colour of the glass edge.
    static func rim(_ tint: UInt32) -> UInt32 { let v = lch(tint); return v.c < 0.09 ? 0x90CFCFD6 : color(0.72, v.c, v.h) }

    /// Colour for every brightness of the foil, a little brighter than in the sheet; the hue turns with it. A pale brawler gets silver.
    static func ramp(_ tint: UInt32) -> [UInt32] {
        let v = lch(tint), c: Float = v.c < 0.09 ? 0.014 : min(0.19, max(0.11, v.c))
        return (0..<256).map { let l = min(0.97, cbrtf(linear(Float($0) / 255)) * 1.28); return color(l, c * min(1, l / 0.4) * min(1, max(0, (1 - l) / 0.15)), v.h + (l - 0.5) * 55) }
    }

    /// Colour for every brightness of a gemstone; `swing` turns the hue from light to light, that is its fire.
    static func gem(_ tint: UInt32, swing: Float) -> [UInt32] {
        let v = lch(tint), pale = v.c < 0.09, c: Float = pale ? 0.020 : min(0.20, max(0.12, v.c)), h: Float = pale ? 82 : v.h
        let at: [Float] = [0, 0.10, 0.28, 0.54, 0.78, 0.93, 1]
        let steps: [[Float]] = [[0, 0, 0], rgb(0.17, c * 0.7, h - 6), rgb(0.46, c * 1.15, h - swing * 0.6), rgb(0.72, c * 1.05, h + swing), rgb(0.91, c * 0.42, h + swing), [1, 1, 1], [1, 1, 1]]
        return (0..<256).map { n in
            let q = Float(n) / 255
            var k = 1
            while k < at.count - 1, q > at[k] { k += 1 }
            let f = min(1, max(0, (q - at[k - 1]) / (at[k] - at[k - 1])))
            return (0..<3).reduce(UInt32(0xFF)) { $0 << 8 | UInt32((steps[k - 1][$1] + (steps[k][$1] - steps[k - 1][$1]) * f) * 255) }
        }
    }
}

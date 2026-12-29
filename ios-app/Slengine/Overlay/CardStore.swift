import CoreGraphics
import UIKit

/// Holds the finished pictures of the trading cards. They are made next to the main thread, except for the previews.
@MainActor
final class CardStore {
    static let shared = CardStore()
    /// The floating window draws again when a card is ready.
    var ready: (() -> Void)?

    private final class Box<T> { let value: T; init(_ v: T) { value = v } }
    private let foils = NSCache<NSString, Box<[UIImage]>>(), figures = NSCache<NSString, Box<[CardArt.Layer: UIImage]>>()
    private var rims: [String: UIImage] = [:]
    private var busy = Set<String>()

    private init() {
        foils.totalCostLimit = 8 << 20
        figures.totalCostLimit = 12 << 20
    }

    func rim(_ kind: CardArt.Kind, _ lamp: String) -> UIImage? {
        let name = "kante_\(kind.rawValue)_\(lamp)"
        if let known = rims[name] { return known }
        guard let url = Bundle.main.url(forResource: name, withExtension: "webp"), let img = UIImage(contentsOfFile: url.path) else { return nil }
        rims[name] = img.preparingForDisplay() ?? img
        return rims[name]
    }

    private func get<T>(_ cache: NSCache<NSString, Box<T>>, _ name: String, direct: Bool, cost: @escaping (T) -> Int, make: @escaping @Sendable () -> T?) -> T? {
        if let known = cache.object(forKey: name as NSString) { return known.value }
        if direct {
            guard let made = make() else { return nil }
            cache.setObject(Box(made), forKey: name as NSString, cost: cost(made))
            return made
        }
        guard busy.insert(name).inserted else { return nil }
        DispatchQueue.global(qos: .utility).async {
            let made = make()
            DispatchQueue.main.async {
                self.busy.remove(name)
                guard let made else { return }
                cache.setObject(Box(made), forKey: name as NSString, cost: cost(made))
                self.ready?()
            }
        }
        return nil
    }

    func foil(_ sheet: CardArt.Sheet, small: Bool, frame: Int, direct: Bool) -> UIImage? {
        get(foils, "\(sheet.key) \(small)", direct: direct, cost: { $0.reduce(0) { $0 + Int($1.size.width * $1.size.height) * 4 } }) {
            guard let url = Bundle.main.url(forResource: sheet.file, withExtension: "webp"), let all = UIImage(contentsOfFile: url.path)?.cgImage else { return nil }
            let n = sheet.frames, w = all.width / n / (small ? 2 : 1), h = all.height / (small ? 2 : 1)
            guard var px = Self.pixels(w * n, h, { $0.interpolationQuality = .high; $0.draw(all, in: CGRect(x: 0, y: 0, width: w * n, height: h)) }) else { return nil }
            var last = -1, colors: [UInt32]?
            for f in 0..<n {
                if last < 0 || sheet.level == .strong { colors = sheet.colors(f); last = f }
                guard let colors else { break }
                for y in 0..<h { for x in (f * w)..<((f + 1) * w) {
                    let i = (y * w * n + x) * 4, c = colors[Int(px[i + 1])]
                    px[i] = UInt8((c >> 16) & 0xFF); px[i + 1] = UInt8((c >> 8) & 0xFF); px[i + 2] = UInt8(c & 0xFF); px[i + 3] = 255
                } }
            }
            guard let done = Self.image(px, w * n, h) else { return nil }
            return (0..<n).compactMap { done.cropping(to: CGRect(x: $0 * w, y: 0, width: w, height: h)).map { UIImage(cgImage: $0) } }
        }.flatMap { frame < $0.count ? $0[frame] : nil }
    }

    func layer(_ f: CardArt.Figure, _ layer: CardArt.Layer, direct: Bool) -> UIImage? {
        var sources: [String: CGImage] = [:]
        for k in f.keys {
            guard let img = BrawlerPortraitCache.shared.cachedFigure(for: k)?.cgImage else { return nil }
            sources[k] = img
        }
        // The window is never larger than about 3 pixels per unit.
        let k: CGFloat = f.kind.large ? 3 : 4, from = sources
        return get(figures, "\(f)", direct: direct, cost: { $0.values.reduce(0) { $0 + Int($1.size.width * $1.size.height) * 4 } }) {
            CardArt.layers(f, k: k, ratio: { from[$0].map { CGFloat($0.width) / CGFloat($0.height) } ?? 1 }) { key, at, w, h in
                guard let img = from[key] else { return nil }
                // The first row of the memory is the upper one; CoreGraphics counts from below.
                return Self.pixels(w, h) { $0.interpolationQuality = .high; $0.draw(img, in: CGRect(x: at.minX, y: CGFloat(h) - at.maxY, width: at.width, height: at.height)) }
            }?.compactMapValues { Self.image($0.px, $0.w, $0.h).map { UIImage(cgImage: $0) } }
        }?[layer]
    }

    nonisolated private static func pixels(_ w: Int, _ h: Int, _ draw: (CGContext) -> Void) -> [UInt8]? {
        var px = [UInt8](repeating: 0, count: w * h * 4)
        let done = px.withUnsafeMutableBytes { raw -> Bool in
            guard let c = CGContext(data: raw.baseAddress, width: w, height: h, bitsPerComponent: 8, bytesPerRow: w * 4, space: CGColorSpaceCreateDeviceRGB(), bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue) else { return false }
            draw(c)
            return true
        }
        return done ? px : nil
    }

    nonisolated private static func image(_ px: [UInt8], _ w: Int, _ h: Int) -> CGImage? {
        guard let data = CGDataProvider(data: Data(px) as CFData) else { return nil }
        return CGImage(width: w, height: h, bitsPerComponent: 8, bitsPerPixel: 32, bytesPerRow: w * 4, space: CGColorSpaceCreateDeviceRGB(), bitmapInfo: CGBitmapInfo(rawValue: CGImageAlphaInfo.premultipliedLast.rawValue), provider: data, decode: nil, shouldInterpolate: true, intent: .defaultIntent)
    }
}

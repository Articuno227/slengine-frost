import Foundation

/// The finished pictures of the trading cards for the SVG tests, worked out by the same code as in the app from raw pixels:
/// <folder>/roh/<name>.rgba with "width height" in <name>.txt (figures, sheets of foil, ground edges).
enum CardPictures {
    static var folder: String?
    private static var made = Set<String>()

    private static func raw(_ name: String) -> CardArt.Pixels? {
        guard let folder, let px = FileManager.default.contents(atPath: "\(folder)/roh/\(name).rgba"), let t = try? String(contentsOfFile: "\(folder)/roh/\(name).txt", encoding: .utf8) else { return nil }
        let s = t.split(whereSeparator: { " \n".contains($0) }).compactMap { Int($0) }
        return CardArt.Pixels(w: s[0], h: s[1], px: [UInt8](px))
    }

    static func file(_ i: HudImage) -> String? {
        guard let folder else { return nil }
        let name = "karten/" + "\(i)".filter { $0.isLetter || $0.isNumber } + ".png"
        if made.contains(name) { return name }
        guard let p = picture(i) else { return nil }
        try? FileManager.default.createDirectory(atPath: folder + "/karten", withIntermediateDirectories: true)
        try? png(p).write(to: URL(fileURLWithPath: folder + "/" + name))
        made.insert(name)
        return name
    }

    private static func picture(_ i: HudImage) -> CardArt.Pixels? {
        switch i {
        case let .foil(sheet, _, n):
            guard let s = raw(sheet.file) else { return nil }
            let w = s.w / sheet.frames, colors = sheet.colors(n)
            var out = CardArt.Pixels(w: w, h: s.h, px: [])
            for y in 0..<s.h { for x in 0..<w {
                let i = (y * s.w + n * w + x) * 4
                guard let colors else { out.px += s.px[i..<(i + 4)]; continue }
                let c = colors[Int(s.px[i + 1])]
                out.px += [UInt8((c >> 16) & 0xFF), UInt8((c >> 8) & 0xFF), UInt8(c & 0xFF), 255]
            } }
            return out
        case let .rim(kind, lamp): return raw("kante_\(kind.rawValue)_\(lamp)")
        case let .card(f, layer):
            return CardArt.layers(f, k: 3, ratio: { raw("f_" + $0).map { CGFloat($0.w) / CGFloat($0.h) } ?? 1 }) { key, at, w, h in
                guard let s = raw("f_" + key) else { return nil }
                var out = [UInt8](repeating: 0, count: w * h * 4)
                for y in 0..<h { for x in 0..<w {
                    let u = Int((CGFloat(x) + 0.5 - at.minX) / at.width * CGFloat(s.w)), v = Int((CGFloat(y) + 0.5 - at.minY) / at.height * CGFloat(s.h))
                    if u >= 0, v >= 0, u < s.w, v < s.h { for q in 0..<4 { out[(y * w + x) * 4 + q] = s.px[(v * s.w + u) * 4 + q] } }
                } }
                return out
            }?[layer]
        default: return nil
        }
    }

    /// PNG without compression. The pixels are divided by their opacity again.
    private static func png(_ p: CardArt.Pixels) -> Data {
        var rows = [UInt8]()
        for y in 0..<p.h {
            rows.append(0)
            for x in 0..<p.w { let i = (y * p.w + x) * 4, a = Int(p.px[i + 3]); rows += (0..<3).map { a == 0 ? 0 : UInt8(min(255, Int(p.px[i + $0]) * 255 / a)) } + [UInt8(a)] }
        }
        func be(_ v: UInt32) -> [UInt8] { [UInt8(v >> 24), UInt8((v >> 16) & 0xFF), UInt8((v >> 8) & 0xFF), UInt8(v & 0xFF)] }
        let table: [UInt32] = (0..<256).map { var c = UInt32($0); for _ in 0..<8 { c = c & 1 == 1 ? 0xEDB88320 ^ (c >> 1) : c >> 1 }; return c }
        func chunk(_ type: String, _ d: [UInt8]) -> [UInt8] {
            let body = [UInt8](type.utf8) + d
            var c: UInt32 = 0xFFFFFFFF
            for b in body { c = table[Int((c ^ UInt32(b)) & 0xFF)] ^ (c >> 8) }
            return be(UInt32(d.count)) + body + be(c ^ 0xFFFFFFFF)
        }
        var z: [UInt8] = [0x78, 1], at = 0, a: UInt32 = 1, b: UInt32 = 0
        for v in rows { a = (a + UInt32(v)) % 65521; b = (b + a) % 65521 }
        while at < rows.count { let n = min(65535, rows.count - at); z += [at + n == rows.count ? 1 : 0, UInt8(n & 0xFF), UInt8(n >> 8), UInt8(~n & 0xFF), UInt8((~n >> 8) & 0xFF)] + rows[at..<at + n]; at += n }
        z += be(b << 16 | a)
        return Data([0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A] + chunk("IHDR", be(UInt32(p.w)) + be(UInt32(p.h)) + [8, 6, 0, 0, 0]) + chunk("IDAT", z) + chunk("IEND", []))
    }
}

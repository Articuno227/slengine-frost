import Foundation

/// The same cases as the Android test NamePlaceTest. A "name" is a row of made-up letters, always the same for the same number.
private func rows(_ names: [Int], scale: Double = 1, portrait: Int? = nil) -> [NamePlace.Shape?] {
    let w = Int(390 * scale), h = Int(72 * scale)
    return names.enumerated().map { row, name in
        var px = [UInt8](repeating: 255, count: w * h * 4)
        for i in 0..<(w * h) { px[i * 4] = 20; px[i * 4 + 1] = 80; px[i * 4 + 2] = 250 }
        func white(_ x: Double, _ y: Double, _ bw: Double, _ bh: Double) {
            for yy in Int(y * scale)..<min(h, Int((y + bh) * scale)) {
                for xx in Int(x * scale)..<min(w, Int((x + bw) * scale)) { let i = (yy * w + xx) * 4; px[i] = 255; px[i + 1] = 255; px[i + 2] = 255 }
            }
        }
        var seed = UInt32(name * 7919 + 17)
        func dice() -> Int { seed = seed &* 1_103_515_245 &+ 12345; return Int(seed >> 16) & 0xff }
        var x = 120.0 - Double(row) * 12
        for _ in 0..<(6 + name % 5) {
            let bits = dice()
            white(x, 26, 5, 24)
            for k in 0..<3 where bits >> k & 1 == 1 { white(x, 26 + Double(k) * 10, 15, 5) }
            if bits >> 3 & 1 == 1 { white(x + 11, 26, 5, 24) }
            x += 20
        }
        if portrait == row { white(0, 0, 60, 72) }
        return NamePlace.shape(pixels: px, width: w, height: h, strip: .init(x: 0, y: 0, width: 1, height: 1))
    }
}

func runNamePlaceTests() {
    test("a swap of places is seen in the second picture") {
        var p = NamePlace()
        p.learn(rows([1, 2, 3]), slot: 0)
        expect(p.moved(rows([1, 2, 3])), nil)
        expect(p.moved(rows([2, 1, 3])), nil)
        expect(p.moved(rows([2, 1, 3])), 1)
        expect(p.moved(rows([2, 1, 3])), nil)
        expect(p.moved(rows([2, 3, 1])), nil)
        expect(p.moved(rows([2, 3, 1])), 2)
    }
    test("other players swapping, a covered name and a portrait change nothing") {
        var p = NamePlace()
        p.learn(rows([1, 2, 3]), slot: 0)
        for _ in 0..<3 { expect(p.moved(rows([1, 3, 2])), nil) }
        for _ in 0..<3 { expect(p.moved(rows([4, 2, 3])), nil) }
        for _ in 0..<3 { expect(p.moved(rows([1, 2, 3], portrait: 0)), nil) }
    }
    test("a smaller picture and a portrait next to the name") {
        var p = NamePlace()
        p.learn(rows([1, 2, 3]), slot: 2)
        _ = p.moved(rows([3, 2, 1], scale: 0.6, portrait: 0))
        expect(p.moved(rows([3, 2, 1], scale: 0.6, portrait: 0)), 0)
    }
    test("nothing learned, nothing moves") {
        var p = NamePlace()
        expect(p.moved(rows([1, 2, 3])), nil)
        p.learn(rows([1, 2, 3]), slot: 1)
        p.reset()
        for _ in 0..<2 { expect(p.moved(rows([2, 1, 3])), nil) }
    }
}

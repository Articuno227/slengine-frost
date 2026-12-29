import Foundation

/// The same cases as the Android test PrepBoardTest: a drawn "Final preparation", every brawler a pattern of its own.
/// `skins` = pattern per row from the top, `buttons` = rows with a swap button.
private func look(_ skins: [Int], _ buttons: Set<Int>, wide: Bool = true, dim: Bool = false) -> PrepBoard.Look? {
    let w = wide ? 727 : 480, h = 335, x0 = wide ? 121 : 40, y0 = 82, bh = 189, bw = 232
    var px = [UInt8](repeating: 255, count: w * h * 4)
    func put(_ x: Int, _ y: Int, _ c: Int) { let i = (y * w + x) * 4; px[i] = UInt8(c >> 16 & 255); px[i + 1] = UInt8(c >> 8 & 255); px[i + 2] = UInt8(c & 255) }
    for y in 0..<h { for x in 0..<w { put(x, y, 0x141650) } }
    for y in 0..<bh { for x in 0..<bw { put(x0 + x, y0 + y, x < 2 || y % 63 < 2 ? 0x1EA4FB : 0x1C62F0) } }
    for (r, s) in skins.enumerated() {
        var seed = UInt32(s * 7919 + 17)
        func dice() -> Int { seed = seed &* 1_103_515_245 &+ 12345; return Int(seed >> 16) & 255 }
        for cy in 0..<4 { for cx in 0..<5 {
            let c = dice() << 16 | dice() << 8 | dice()
            for y in 0..<12 { for x in 0..<12 { put(x0 + 18 + cx * 12 + x, y0 + r * 63 + 8 + cy * 12 + y, c) } }
        } }
    }
    for r in buttons { for y in -10...10 { for x in -10...10 where x * x + y * y <= 100 { put(x0 + 6 + x, y0 + r * 63 + 50 + y, dim ? 0x2244AA : 0x3C8CDC) } } }
    return px.withUnsafeBufferPointer { b in
        let p = PrepBoard.Picture(pixels: b, width: w, height: h)
        return PrepBoard.find(p).map { PrepBoard.look($0, p) }
    }
}

private extension PrepBoard {
    mutating func twice(_ l: Look?) -> Bool { guard let l else { return false }; _ = see(l); return see(l) }
}

func runPrepBoardTests() {
    test("the order is turned round") {
        for own in 0...2 { for wide in [true, false] {
            var b = PrepBoard()
            expect(b.twice(look([1, 2, 3], Set(0...2).subtracting([own]), wide: wide, dim: own == 1)), true)
            expect(b.slot, 2 - own)
        } }
    }
    test("a swap moves the own pick") {
        var b = PrepBoard()
        _ = b.twice(look([1, 2, 3], [0, 1]))
        expect(b.slot, 0)
        expect(b.twice(look([3, 2, 1], [0, 1])), true)
        expect(b.slot, 2)
        expect(b.twice(look([3, 1, 9], [0, 1])), true, "the other player has another skin for the brawler")
        expect(b.slot, 1)
    }
    test("mates swapping and new skins change nothing") {
        var b = PrepBoard()
        _ = b.twice(look([1, 2, 3], [0, 1]))
        for s in [[2, 1, 3], [2, 1, 7], [2, 8, 7]] { expect(b.twice(look(s, [0, 1])), false) }
        expect(b.slot, 0)
    }
    test("rather nothing than a guess") {
        var b = PrepBoard()
        _ = b.twice(look([1, 2, 3], [0, 1]))
        expect(b.twice(look([1, 8, 9], [0, 1])), true)
        expect(b.seen, true)
        expect(b.slot, nil)
    }
    test("without two buttons nothing is known, once known it stays") {
        var b = PrepBoard()
        expect(b.twice(look([1, 2, 3], [])), false)
        expect(b.twice(look([1, 2, 3], [1])), false)
        expect(b.seen, false)
        _ = b.twice(look([1, 2, 3], [0, 2]))
        expect(b.twice(look([1, 2, 3], [])), false)
        expect(b.slot, 1)
    }
    test("another screen") {
        for c: [UInt8] in [[28, 98, 240, 255], [0, 0, 0, 255]] {
            let px = [[UInt8]](repeating: c, count: 727 * 335).flatMap { $0 }
            expect(px.withUnsafeBufferPointer { PrepBoard.find(.init(pixels: $0, width: 727, height: 335)) == nil }, true)
        }
    }
}

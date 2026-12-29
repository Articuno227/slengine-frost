import Foundation

/// "Final preparation": which pick is the player's own after the draft. No brawler has to be recognized for it, so skins
/// do not matter:
/// - The game lists the own team the other way round there, the third pick on top.
/// - Next to every teammate is a button to swap brawlers, never next to the player.
/// - A swap changes two rows at once, a new skin only one.
/// Same code as PrepBoard.kt.
struct PrepBoard {
    /// The blue half of the board, in pixels.
    struct Board { let x: Int, y: Int, height: Int, width: Int }

    /// What one picture shows: the row without a button (nil = not clear) and how every row looks.
    struct Look { let ownRow: Int?, rows: [[Float]] }

    /// RGBA, row by row.
    struct Picture {
        let pixels: UnsafeBufferPointer<UInt8>, width: Int, height: Int
        @inline(__always) func at(_ x: Int, _ y: Int) -> (r: Int, g: Int, b: Int) {
            let i = (y * width + x) * 4
            return (Int(pixels[i]), Int(pixels[i + 1]), Int(pixels[i + 2]))
        }
    }

    /// The board was seen, so what was known from the draft no longer counts.
    private(set) var seen = false
    /// The own pick 0-2, nil = not known.
    private(set) var slot: Int?

    /// The pick each row shows, -1 = not known after a swap that could not be followed.
    private var order = [2, 1, 0]
    private var ownRow: Int?
    private var candidate: Look?
    private var steady: [[Float]]?

    mutating func reset() { self = PrepBoard() }

    /// For every picture with the board; true when `seen` or `slot` changed. Counts only when two pictures in a row agree.
    mutating func see(_ look: Look) -> Bool {
        let before = candidate
        candidate = look
        guard let before, before.ownRow == look.ownRow, !look.rows.indices.contains(where: { Self.likeness(before.rows[$0], look.rows[$0]) < Self.same }) else { return false }
        if let steady { follow(steady, look.rows) }
        steady = look.rows
        if let row = look.ownRow { ownRow = row }
        let now = ownRow.map { order[$0] }.flatMap { $0 >= 0 ? $0 : nil }
        let changed = seen ? now != slot : now != nil
        if now != nil || seen { seen = true; slot = now }
        return changed
    }

    private mutating func follow(_ old: [[Float]], _ new: [[Float]]) {
        let changed = new.indices.filter { Self.likeness(old[$0], new[$0]) < Self.same }
        guard changed.count >= 2 else { return }
        if changed.count == 2 {
            let a = changed[0], b = changed[1]
            // The other player may own another skin: one of the two seen again in the other row is enough.
            if max(Self.likeness(old[a], new[b]), Self.likeness(old[b], new[a])) >= Self.again { order.swapAt(a, b); return }
        }
        for i in changed { order[i] = -1 }
    }

    private static let same: Float = 0.87
    private static let again: Float = 0.90
    private static let cols = 8
    private static let rows = 6

    @inline(__always) private static func blue(_ c: (r: Int, g: Int, b: Int)) -> Bool {
        c.b > 185 && c.r < 75 && c.g > 55 && c.g < 200 && c.b > c.g + 35
    }

    /// The three blue rows left of the middle, nil = another screen.
    static func find(_ p: Picture) -> Board? {
        let width = p.width, height = p.height
        guard width > 60, height > 60, p.pixels.count >= width * height * 4 else { return nil }
        let y0 = Int(Double(height) * 0.15), y1 = Int(Double(height) * 0.92), half = Int(Double(width) * 0.56)
        var first = [Int](repeating: -1, count: height), last = [Int](repeating: 0, count: height)
        for y in y0..<y1 {
            var n = 0, f = -1, l = -1
            for x in 0..<half where blue(p.at(x, y)) { n += 1; if f < 0 { f = x }; l = x }
            if n >= 12, Double(f) >= Double(width) * 0.04, Double(l - f) >= Double(width) * 0.24 { first[y] = f; last[y] = l }
        }
        var top = 0, bottom = -1, start = -1, end = -1, gap = 0
        for y in y0...y1 {
            if y < y1, first[y] >= 0 { if start < 0 { start = y }; end = y; gap = 0 } else if start >= 0 {
                gap += 1
                if gap > 2 || y == y1 { if end - start > bottom - top { top = start; bottom = end }; start = -1; gap = 0 }
            }
        }
        let h = bottom - top + 1
        guard Double(h) >= Double(height) * 0.35 else { return nil }
        var count = [Int](repeating: 0, count: width + 1)
        for y in top...bottom where first[y] >= 0 { count[first[y]] += 1 }
        var x = 0
        for i in 1..<width where count[i] + count[i + 1] > count[x] + count[x + 1] { x = i }
        guard Double(count[x] + count[x + 1]) >= Double(h) * 0.3 else { return nil }
        let right = (top...(top + h * 12 / 100)).filter { first[$0] >= 0 }.map { last[$0] }.sorted()
        guard !right.isEmpty else { return nil }
        let w = right[right.count / 2] - x
        return Double(w) > Double(h) * 1.12 && Double(w) < Double(h) * 1.36 ? Board(x: x, y: top, height: h, width: w) : nil
    }

    static func look(_ b: Board, _ p: Picture) -> Look {
        let bh = Double(b.height), row = bh / 3
        // The round button stands over the left edge, in the lower part of its row.
        let xa = max(0, Int((Double(b.x) - 0.022 * bh).rounded())), xb = max(xa + 1, Int((Double(b.x) - 0.004 * bh).rounded()))
        func light(_ from: Double, _ to: Double) -> Double {
            let ya = Int(from.rounded()), yb = max(ya + 1, Int(to.rounded()))
            var s = 0
            for y in ya..<yb { for x in xa..<xb { let c = p.at(x, y); s += c.g + c.b } }
            return Double(s) / Double((yb - ya) * (xb - xa))
        }
        let button = (0..<3).map { i -> Double in let t = Double(b.y) + Double(i) * row; return light(t + row * 0.71, t + row * 0.87) - light(t + row * 0.25, t + row * 0.5) }
        let low = button.sorted()
        let own = low[0] < 40 && low[1] > 45 && low[1] - low[0] > 40 ? button.firstIndex(of: low[0]) : nil
        return Look(ownRow: own, rows: (0..<3).map { portrait(b, $0, row, p) })
    }

    /// The left part of a row in a few colors, without the edge and the button.
    private static func portrait(_ b: Board, _ i: Int, _ row: Double, _ p: Picture) -> [Float] {
        let x0 = Double(b.x) + 0.09 * Double(b.height), w = 0.33 * Double(b.height)
        let y0 = Double(b.y) + Double(i) * row + row * 0.12, h = row * 0.76
        var v = [Float](repeating: 0, count: cols * rows * 3)
        for r in 0..<rows {
            for c in 0..<cols {
                let xa = Int(x0 + w * Double(c) / Double(cols)), xb = max(xa + 1, Int(x0 + w * Double(c + 1) / Double(cols)))
                let ya = Int(y0 + h * Double(r) / Double(rows)), yb = max(ya + 1, Int(y0 + h * Double(r + 1) / Double(rows)))
                var n = 0, red = 0, green = 0, blue = 0
                for y in ya..<yb { for x in xa..<xb { let q = p.at(x, y); n += 1; red += q.r; green += q.g; blue += q.b } }
                // Measured from the blue behind it, so an empty place counts nothing.
                let at = (r * cols + c) * 3
                v[at] = Float(red) / Float(n) - 28; v[at + 1] = Float(green) / Float(n) - 98; v[at + 2] = Float(blue) / Float(n) - 240
            }
        }
        return v
    }

    static func likeness(_ a: [Float], _ b: [Float]) -> Float {
        var s: Float = 0, p: Float = 0, q: Float = 0
        for i in a.indices { s += a[i] * b[i]; p += a[i] * a[i]; q += b[i] * b[i] }
        let n = p.squareRoot() * q.squareRoot()
        return n < 1 ? 1 : s / n * min(1, (min(p, q) / max(p, q)).squareRoot() * 1.25)
    }
}

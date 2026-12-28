import Foundation

/// Follows the own name when two players of the team swap places. Reading text is slow and warms the phone, so the name
/// is read once; from then on only its shape is compared: when the shape stands in another row, the places were swapped.
/// Same code as NamePlace.kt.
struct NamePlace {
    struct Shape {
        let width: Float
        let cells: [Float]
    }

    /// Part of the picture, 0...1 from the top left.
    struct Strip {
        let x: Double, y: Double, width: Double, height: Double
    }

    private static let same: Float = 0.74
    private static let ahead: Float = 0.18
    private static let cols = 48
    private static let rows = 8

    private var own: Shape?
    private var slot = -1
    private var next = -1

    mutating func reset() { own = nil; slot = -1; next = -1 }

    /// The name was just read in row `slot` of this picture.
    mutating func learn(_ rows: [Shape?], slot: Int) {
        own = rows.indices.contains(slot) ? rows[slot] : nil
        self.slot = slot
        next = -1
    }

    /// The new row after a swap, nil = still the same. Counts only when two pictures in a row agree.
    mutating func moved(_ rows: [Shape?]) -> Int? {
        guard let own, rows.count == 3, rows.indices.contains(slot) else { return nil }
        let like = rows.map { Self.likeness(own, $0) }
        guard let best = like.indices.max(by: { like[$0] < like[$1] }) else { return nil }
        if best == slot || like[best] < Self.same || like[best] - like[slot] < Self.ahead { next = -1; return nil }
        if next != best { next = best; return nil }
        slot = best
        next = -1
        return best
    }

    /// `pixels` = RGBA, row by row. The strip is one of blueNameNormalizedRects.
    static func shape(pixels: [UInt8], width: Int, height: Int, strip: Strip) -> Shape? {
        guard pixels.count >= width * height * 4 else { return nil }
        let x0 = max(0, Int(strip.x * Double(width))), x1 = min(width, Int((strip.x + strip.width) * Double(width)))
        let y0 = max(0, Int((strip.y + strip.height * 0.19) * Double(height))), y1 = min(height, Int((strip.y + strip.height * 0.89) * Double(height)))
        let w = x1 - x0, h = y1 - y0
        if w < 40 || h < 8 { return nil }
        var m = [Float](repeating: 0, count: w * h)
        for y in 0..<h {
            for x in 0..<w {
                let i = ((y0 + y) * width + x0 + x) * 4
                m[y * w + x] = min(1, max(0, (Float(min(pixels[i], pixels[i + 1], pixels[i + 2])) - 120) / 80))
            }
        }
        // The widest piece without a wide gap is the name; parts of a portrait or of "VS" stand apart.
        var from = -1, to = -1, start = -1, end = -1, gap = 0
        for x in 0..<w {
            let ink = (0..<h).contains { m[$0 * w + x] > 0.5 }
            if ink {
                if start < 0 { start = x }
                end = x
                gap = 0
            } else if start >= 0 {
                gap += 1
                if Double(gap) > Double(h) * 0.6 {
                    if end - start > to - from { from = start; to = end }
                    start = -1
                }
            }
        }
        if start >= 0 && end - start > to - from { from = start; to = end }
        if from < 0 || Double(to - from) < Double(h) * 0.5 { return nil }
        let line = (0..<h).map { y in (from...to).reduce(Float(0)) { $0 + m[y * w + $1] } }
        let most = (line.max() ?? 0) * 0.15
        guard let top = line.firstIndex(where: { $0 > most }), let bottom = line.lastIndex(where: { $0 > most }) else { return nil }
        let nw = to - from + 1, nh = bottom - top + 1
        if nh < 4 { return nil }
        var cells = [Float](repeating: 0, count: cols * rows)
        for r in 0..<rows {
            for c in 0..<cols {
                let ax = Float(from) + Float(c * nw) / Float(cols), bx = Float(from) + Float((c + 1) * nw) / Float(cols)
                let ay = Float(top) + Float(r * nh) / Float(rows), by = Float(top) + Float((r + 1) * nh) / Float(rows)
                var s: Float = 0, n: Float = 0
                for y in Int(ay)...max(Int(ay), min(bottom, Int(by))) {
                    let fy = min(by, Float(y + 1)) - max(ay, Float(y))
                    if fy <= 0 { continue }
                    for x in Int(ax)...max(Int(ax), min(to, Int(bx))) {
                        let fx = min(bx, Float(x + 1)) - max(ax, Float(x))
                        if fx <= 0 { continue }
                        s += m[y * w + x] * fx * fy
                        n += fx * fy
                    }
                }
                cells[r * cols + c] = n > 0 ? s / n : 0
            }
        }
        let mean = cells.reduce(0, +) / Float(cells.count)
        var q: Float = 0
        for i in cells.indices { cells[i] -= mean; q += cells[i] * cells[i] }
        q = q.squareRoot()
        if q < 0.01 { return nil }
        for i in cells.indices { cells[i] /= q }
        return Shape(width: Float(nw) / Float(strip.width * Double(width)), cells: cells)
    }

    static func likeness(_ a: Shape, _ b: Shape?) -> Float {
        guard let b else { return 0 }
        let q = min(a.width, b.width) / max(a.width, b.width)
        var s: Float = 0
        for i in a.cells.indices { s += a.cells[i] * b.cells[i] }
        return s * (q < 0.9 ? q : 1)
    }
}

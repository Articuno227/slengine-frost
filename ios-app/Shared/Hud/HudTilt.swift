import Foundation

/// How far the phone is tilted against the way it is usually held, for the trading cards: -1...1 to the side and forwards.
/// Held still, the cards come back to the middle and nothing has to be drawn.
struct HudTilt {
    static let interval = 0.05
    private(set) var x = 0.0, y = 0.0
    private var turn = -1
    private var now = (0.0, 0.0), usual = (0.0, 0.0)

    /// Gravity in the axes of the phone (x right, y up, z out of the screen; upright = (0, -1, 0)), every `interval`.
    /// True when the picture changes enough to be drawn again.
    mutating func update(_ gx: Double, _ gy: Double, _ gz: Double) -> Bool {
        var t = turn
        if abs(gx) > abs(gy) + 0.25 { t = gx < 0 ? 1 : 3 } else if abs(gy) > abs(gx) + 0.25 { t = gy < 0 ? 0 : 2 } else if t < 0 { t = 0 }
        // The same in the axes of the picture, whichever way the phone is held.
        let (sx, sy) = [(gx, gy), (-gy, gx), (-gx, -gy), (gy, -gx)][t]
        let raw = (asin(min(1, max(-1, sx))), atan2(-sy, -gz))
        if t != turn {
            turn = t
            now = raw
            usual = raw
        }
        now = (now.0 + (raw.0 - now.0) * 0.4, now.1 + (raw.1 - now.1) * 0.4)
        usual = (usual.0 + (now.0 - usual.0) * 0.02, usual.1 + (now.1 - usual.1) * 0.02)
        func part(_ a: Double, _ b: Double) -> Double { let d = (a - b) / 0.3; return abs(d) < 0.05 ? 0 : min(1, max(-1, d)) }
        let to = (part(now.0, usual.0), part(now.1, usual.1))
        guard abs(to.0 - x) + abs(to.1 - y) > 0.03 || to == (0, 0) && (x, y) != (0, 0) else { return false }
        (x, y) = to
        return true
    }
}

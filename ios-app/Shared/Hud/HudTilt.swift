import Foundation

/// How far the phone is tilted against the way it is usually held, for the trading cards: -1...1 to the side and forwards.
/// Held still, the cards come back to the middle and nothing has to be drawn.
struct HudTilt {
    static let interval = 1.0 / 60
    /// Radians for the full lean, and how far ahead of the hand the picture is drawn (it takes that long to the screen).
    private static let range = 0.2, ahead = 0.035
    private(set) var x = 0.0, y = 0.0
    private var turn = -1
    private var now = (0.0, 0.0), speed = (0.0, 0.0), usual = (0.0, 0.0)

    /// Gravity in the axes of the phone (x right, y up, z out of the screen; upright = (0, -1, 0)), `dt` seconds after the
    /// last one. True when the picture changes enough to be drawn again.
    mutating func update(_ gx: Double, _ gy: Double, _ gz: Double, dt: Double = interval) -> Bool {
        let dt = min(0.1, max(0.002, dt))
        var t = turn
        if abs(gx) > abs(gy) + 0.25 { t = gx < 0 ? 1 : 3 } else if abs(gy) > abs(gx) + 0.25 { t = gy < 0 ? 0 : 2 } else if t < 0 { t = 0 }
        // The same in the axes of the picture, whichever way the phone is held.
        let (sx, sy) = [(gx, gy), (-gy, gx), (-gx, -gy), (gy, -gx)][t]
        let raw = (asin(min(1, max(-1, sx))), atan2(-sy, -gz))
        if t != turn {
            turn = t
            now = raw
            usual = raw
            speed = (0, 0)
        }
        func part(_ time: Double) -> Double { 1 - exp(-dt / time) }
        // Calm while the hand only trembles, at once when it turns.
        let away = hypot(raw.0 - now.0, raw.1 - now.1)
        let a = part(0.018 + 0.06 / (1 + away * 150)), last = now
        now = (now.0 + (raw.0 - now.0) * a, now.1 + (raw.1 - now.1) * a)
        let s = part(0.04)
        speed = (speed.0 + ((now.0 - last.0) / dt - speed.0) * s, speed.1 + ((now.1 - last.1) / dt - speed.1) * s)
        let u = part(2.5)
        usual = (usual.0 + (now.0 - usual.0) * u, usual.1 + (now.1 - usual.1) * u)
        // No jump at the middle, no hard stop at the end.
        func lean(_ v: Double) -> Double {
            let d = min(1, max(0, abs(v) / Self.range - 0.04) / 0.96)
            return (v < 0 ? -1 : 1) * d * (1.5 - 0.5 * d * d)
        }
        let to = (lean(now.0 + speed.0 * Self.ahead - usual.0), lean(now.1 + speed.1 * Self.ahead - usual.1))
        let step = hypot(speed.0, speed.1) > 0.05 ? 0.004 : 0.012
        guard abs(to.0 - x) + abs(to.1 - y) > step || to == (0, 0) && (x, y) != (0, 0) else { return false }
        (x, y) = to
        return true
    }
}

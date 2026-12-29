import Foundation
#if canImport(CoreGraphics)
import CoreGraphics
#endif

/// Everything in the floating window that moves, with the same rules as on Android: cards glide to their new place,
/// charts come up part by part, a bright frame opens around the own pick, numbers run to their new value.
/// The first picture and "reduce motion" show everything as it is.
final class HudMotion {
    static let rollTime = 0.42, glideTime = 0.22, riseTime = 0.52, riseStep = 0.07, landingTime = 0.42

    private struct Move { var from: [Double]; var to: [Double]; var since: Double; var time: Double; var frame: Int }
    struct Card { let move: HudMove; let rank: Int; let at: [Double] }

    private let clock: () -> Double
    private var moves: [String: Move] = [:]
    private var rises: [String: (since: Double, frame: Int)] = [:]
    private var frame = 0
    private var now = 0.0
    private var recording = false
    /// Take everything as it is: nothing was on the screen before.
    private var settle = true
    /// Until when the window has to be drawn again and again.
    private(set) var until = 0.0
    /// The cards of the last picture, by brawler.
    var cards: [String: Card] = [:]
    /// The trading cards follow the phone: -1...1 to the side and forwards.
    var tilt = (x: 0.0, y: 0.0)
    /// They also float by themselves, however the phone is held.
    var floating = false
    var off = false { didSet { if off != oldValue { forget() } } }

    /// The pick of the player. A new one is framed once, wherever it is drawn first within a moment.
    var ownPick: String? {
        didSet { if ownPick != oldValue { ownSince = ownPick == nil ? nil : clock(); landing = nil } }
    }
    private var ownSince: Double?
    private var landing: Double?
    private var place: (r: CGRect, radius: CGFloat, skew: CGFloat)?

    init(clock: @escaping () -> Double) { self.clock = clock }

    func forget() {
        moves = [:]
        rises = [:]
        cards = [:]
        settle = true
    }

    func wake(_ seconds: Double) { until = max(until, clock() + seconds) }

    /// Around the drawing of one picture. What is no longer drawn is forgotten and comes up anew later.
    func begin() {
        guard !off else { return }
        now = clock()
        frame += 1
        place = nil
        recording = true
    }

    func end() {
        guard recording else { return }
        recording = false
        settle = false
        moves = moves.filter { $0.value.frame == frame }
        rises = rises.filter { $0.value.frame == frame }
    }

    private static func ease(_ t: Double) -> Double { 1 - pow(1 - min(1, max(0, t)), 3) }

    private func at(_ m: Move) -> [Double] {
        let e = Self.ease((now - m.since) / m.time)
        return e >= 1 ? m.to : zip(m.from, m.to).map { $0 + ($1 - $0) * e }
    }

    private func move(_ id: String, _ to: [Double], from enter: [Double], _ time: Double) -> [Double] {
        guard recording else { return to }
        var m = moves[id] ?? Move(from: enter, to: to, since: settle || enter == to ? now - time : now, time: time, frame: frame)
        if m.to != to { m.from = at(m); m.to = to; m.since = now }
        m.frame = frame
        moves[id] = m
        if now - m.since < time { until = max(until, m.since + time) }
        return at(m)
    }

    /// A number on its way to its new value.
    func roll(_ name: String, _ v: Double) -> Double { move("roll " + name, [v], from: [v], Self.rollTime)[0] }

    /// Position, size and so on of the thing called `id`; when it is new it comes from `enter`.
    func glide(_ id: String, _ to: [Double], from enter: [Double]? = nil) -> [Double] { move("glide " + id, to, from: enter ?? to, Self.glideTime) }

    func onTheWay(_ id: String) -> Bool { moves["glide " + id].map { now - $0.since < $0.time } ?? false }

    /// 0...1 for the `n`-th part of a chart that has just come up, each a little after the one before.
    func rise(_ id: String, _ n: Int = 0) -> Double {
        guard recording else { return 1 }
        let since = rises[id]?.since ?? (settle ? now - 60 : now)
        rises[id] = (since, frame)
        let end = since + Double(n) * Self.riseStep + Self.riseTime
        if now < end { until = max(until, end) }
        return now >= end ? 1 : Self.ease((now - since - Double(n) * Self.riseStep) / Self.riseTime)
    }

    /// A new card swings once from side to side: -1...1, 0 when it is at rest.
    func swing(_ id: String) -> Double {
        guard recording else { return 0 }
        let since = rises["swing " + id]?.since ?? (settle ? now - 60 : now)
        rises["swing " + id] = (since, frame)
        let t = (now - since) / 1.1
        guard t < 1 else { return 0 }
        until = max(until, since + 1.1)
        return sin(t * 2 * .pi) * (1 - t)
    }

    /// How the card at place `n` floats: lean to the side and forwards (as `tilt`), turn in degrees, height. Each in its own time.
    func sway(_ n: Int) -> (x: Double, y: Double, turn: Double, lift: Double) {
        guard floating, recording else { return (0, 0, 0, 0) }
        let t = now, p = Double(n) * 1.9
        return (0.42 * sin(t * 1.35 + p), 0.36 * cos(t * 1.05 + p * 1.3), 0.7 * sin(t * 0.85 + p * 0.7), sin(t * 1.6 + p))
    }

    /// A portrait was drawn here.
    func seen(_ key: String, _ r: CGRect, radius: CGFloat, skew: CGFloat = 0) {
        guard recording, place == nil, let own = ownPick, BrawlerCatalog.canonicalKey(key) == BrawlerCatalog.canonicalKey(own) else { return }
        place = (r, radius, skew)
        if let since = ownSince {
            if !settle, now - since < 2 { landing = now }
            ownSince = nil
        }
    }

    /// The frame around the own pick, over everything else.
    func drawLanding(_ c: HudCanvas) {
        guard recording, let p = place, let since = landing else { return }
        let t = (now - since) / Self.landingTime
        guard t < 1 else { landing = nil; return }
        until = max(until, since + Self.landingTime)
        let out = 5 * CGFloat(Self.ease(t)), r = p.r.insetBy(dx: -out, dy: -out)
        let path: HudPath = p.skew == 0 ? .round(r, p.radius + out) : .poly([
            CGPoint(x: r.minX + p.skew, y: r.minY), CGPoint(x: r.maxX + p.skew, y: r.minY), CGPoint(x: r.maxX, y: r.maxY), CGPoint(x: r.minX, y: r.maxY)
        ], closed: true)
        c.stroke(path, HudColor.alpha(HudColor.white, 1 - t), 2.5 * CGFloat(1 - t) + 0.5, dash: [], round: false)
    }
}

import Foundation

/// What to do with a finished draft: who of the own team goes on whom, and whom the player avoids. Only from the duels
/// of the engine, and only when it makes a difference; lanes and gears are not in the data. Same rule as on Android.
struct DraftPlan: Equatable {
    /// `blue` goes on `red`; `points` of the duel, positive = good for `blue`. `own`: the brawler of the player.
    struct Pair: Equatable {
        let blue: String
        let red: String
        let points: Double
        let own: Bool
        var good: Bool { points >= DraftPlan.even }
        var bad: Bool { points <= -DraftPlan.even }
    }

    let pairs: [Pair]
    let avoid: String?

    /// From one point on a duel is clearly bad.
    static let clear = 1.0
    /// Below that a duel counts as even.
    static let even = 0.3
    /// So many points must lie between the best and the worst way to share them out, else any way is right.
    static let spread = 2.5
    private static let ways = [[0, 1, 2], [0, 2, 1], [1, 0, 2], [1, 2, 0], [2, 0, 1], [2, 1, 0]]

    /// `duels` from the view of Blue, `own` = the brawler of the player if it is known: it comes first.
    static func of(_ duels: [LiveDuel], own: String?) -> DraftPlan? {
        func key(_ k: String) -> String { BrawlerCatalog.canonicalKey(k) }
        var blue: [String] = [], red: [String] = [], points: [String: Double] = [:]
        for d in duels {
            let b = key(d.own), r = key(d.enemy)
            if !blue.contains(b) { blue.append(b) }
            if !red.contains(r) { red.append(r) }
            points[b + " " + r] = d.points
        }
        guard blue.count == 3, red.count == 3, points.count == 9 else { return nil }
        func at(_ b: String, _ r: String) -> Double { points[b + " " + r] ?? 0 }
        let sums = ways.map { way in way.indices.reduce(0) { $0 + at(blue[$1], red[way[$1]]) } }
        guard let best = sums.max(), let worst = sums.min(), best - worst >= spread, let n = sums.firstIndex(of: best) else { return nil }
        let me = own.map(key)
        let pairs = ways[n].enumerated().map { i, j in Pair(blue: blue[i], red: red[j], points: at(blue[i], red[j]), own: blue[i] == me) }
        var avoid: String?
        if let mine = pairs.first(where: { $0.own }), let w = red.filter({ $0 != mine.red }).min(by: { at(mine.blue, $0) < at(mine.blue, $1) }), at(mine.blue, w) <= -clear { avoid = w }
        return DraftPlan(pairs: pairs.filter(\.own) + pairs.filter { !$0.own }, avoid: avoid)
    }
}

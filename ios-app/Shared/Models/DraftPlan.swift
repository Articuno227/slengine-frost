import Foundation

/// What to do with a finished draft: whom to target, whom to avoid and which teammate needs help. Only from the duels
/// of the engine, and only when one of them is clear; lanes and gears are not in the data. Same rule as on Android.
struct DraftPlan: Equatable {
    enum Kind: Equatable { case target, avoid, protect }

    /// `key` is the brawler the word is about, `other` who it is against; nil when that is the player.
    struct Row: Equatable {
        let kind: Kind
        let key: String
        let other: String?
        let points: Double
    }

    let rows: [Row]

    func row(_ kind: Kind) -> Row? { rows.first { $0.kind == kind } }

    /// From one point on a duel is clear: that is the middle of real drafts, about 6 of 10 players get a target.
    static let clear = 1.0

    /// `duels` from the view of Blue, `own` = the brawler of the player if it is known.
    static func of(_ duels: [LiveDuel], own: String?) -> DraftPlan? {
        func key(_ k: String) -> String { BrawlerCatalog.canonicalKey(k) }
        let me = own.map(key).flatMap { o in duels.contains { key($0.own) == o } ? o : nil }
        let mine = me == nil ? duels : duels.filter { key($0.own) == me }
        let best = mine.max { $0.points < $1.points }.flatMap { $0.points >= clear ? $0 : nil }
        let worst = me == nil ? nil : mine.min { $0.points < $1.points }.flatMap { $0.points <= -clear ? $0 : nil }
        let help = duels.filter { key($0.own) != me }.min { $0.points < $1.points }.flatMap { $0.points <= -clear ? $0 : nil }
        let rows = [
            best.map { Row(kind: .target, key: $0.enemy, other: me == nil ? $0.own : nil, points: $0.points) },
            worst.map { Row(kind: .avoid, key: $0.enemy, other: nil, points: $0.points) },
            help.map { Row(kind: .protect, key: $0.own, other: $0.enemy, points: $0.points) }
        ].compactMap { $0 }
        return rows.isEmpty ? nil : DraftPlan(rows: rows)
    }
}

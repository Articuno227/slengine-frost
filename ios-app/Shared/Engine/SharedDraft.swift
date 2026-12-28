import Foundation

/// What is sent of a finished draft when the player has switched on "Help improve Slengine". Never a name, a player
/// tag or a picture. The names are those of the website (`lvDraftEnde`): a = team with the first pick.
enum SharedDraft {
    static func body(id: String, draft d: DraftSnapshot, startMs: Int64, rank: Int?, version: String, won: Bool? = nil, score: String? = nil) -> [String: Any]? {
        guard let order = d.order else { return nil }
        let blueFirst = order.first == .blue
        var b: [String: Any] = [
            "id": id, "t0": startMs, "mo": d.modeKey, "ma": d.mapKey, "wir": blueFirst ? "a" : "b",
            "picks": order.picks, "seiten": ["a", "b", "b", "a", "a", "b"], "bans": d.bans,
            "bansA": blueFirst ? d.blueBans : d.redBans, "bansB": blueFirst ? d.redBans : d.blueBans,
            "fpq": "zug", "bw": "gggggg", "gen": order.exact ? 2 : 1, "profil": "ios", "build": version
        ]
        if let rank, (1...22).contains(rank) { b["rang"] = rank }
        if let won {
            b["sieg"] = won
            b["geprueft"] = true
            if let score { b["stand"] = score }
        }
        return b
    }

    /// Who won the finished set, only if map and all six brawlers of the draft are those of the battle log.
    static func won(_ answer: [String: Any]) -> Bool? {
        guard answer["fertig"] as? Bool == true, answer["geprueft"] as? Bool == true else { return nil }
        return answer["sieg"] as? Bool
    }
}

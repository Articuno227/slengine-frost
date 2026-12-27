import Foundation

/// What an account owns of the equipment, keys as in `BrawlerCatalog`.
struct OwnedGear: Equatable {
    var powers: [String: Int] = [:]
    /// Own Buffies (0–3) of the brawlers that can have them.
    var buffies: [String: Int] = [:]
    /// Letters of the server for what is missing, see `BuildAdvice`. Empty = the server does not say.
    var missing: [String: String] = [:]
}

/// "Must have": only brawlers on which the player owns all of this are suggested.
struct BuildNeeds: Codable, Equatable {
    var gadget = false
    var starPower = false
    var hypercharge = false
    var buffies = 0

    var any: Bool { gadget || starPower || hypercharge || buffies > 0 }
}

/// Gadget, Star Power or Hypercharge of the build for one brawler.
struct BuildPart: Equatable {
    enum Kind: String { case gadget = "Gadget", starPower = "Star Power", hypercharge = "Hypercharge" }

    let kind: Kind
    /// false = the player does not own it.
    let owned: Bool
    /// With the rainbow edge when the player owns its Buffie.
    let url: String
    /// The plain icon, in case the one with the rainbow edge is not loaded.
    let plain: String

    func missingText(english: Bool) -> String {
        guard english else { return "\(kind.rawValue) fehlt dir" }
        switch kind {
        case .gadget: return L("Gadget missing")
        case .starPower: return L("Star Power missing")
        case .hypercharge: return L("Hypercharge missing")
        }
    }
}

/// Which Gadget and Star Power Slesta plays on a map (`builds.json`, the same list as on the website and on Android) and
/// what of it the player owns. Advice, not a statistic: it never changes a number.
///
/// Letters of the server (`fe`, only for power 11): G/S/H = Buffie missing, h = Hypercharge missing, g<id>/s<id> = this
/// Gadget or Star Power missing (without an id: at least one of them), r = fewer than two Gears.
enum BuildAdvice {
    private struct Tip { let picks: [String]; let ids: [Int] }
    /// The tests have no app bundle.
    static var testData: Data?

    private static let file: (maps: [String], tips: [String: Tip]) = {
        guard let data = testData ?? Bundle.main.url(forResource: "builds", withExtension: "json").flatMap({ try? Data(contentsOf: $0) }),
              let o = (try? JSONSerialization.jsonObject(with: data)) as? [String: Any], let b = o["b"] as? [String: [Any]] else { return ([], [:]) }
        let tips = b.compactMapValues { v -> Tip? in
            guard v.count == 3, let g = v[0] as? String, let s = v[1] as? String, let ids = v[2] as? [Int] else { return nil }
            return Tip(picks: [g, s], ids: ids)
        }
        return (o["maps"] as? [String] ?? [], tips)
    }()
    static var brawlers: [String] { Array(file.tips.keys) }

    /// "s23000101g" → ["s23000101", "g"]
    static func tokens(_ s: String) -> [String] {
        var out: [String] = []
        for c in s {
            if c.isNumber { if let last = out.last, last.hasPrefix("g") || last.hasPrefix("s") { out[out.count - 1].append(c) } } else if "gsGSHhr".contains(c) { out.append(String(c)) }
        }
        return out
    }

    /// Gadget, Star Power and Hypercharge; empty = no advice for this brawler. Without an account everything counts as owned.
    static func of(_ brawler: String, map: String?, gear: OwnedGear?) -> [BuildPart] {
        let key = BrawlerCatalog.canonicalKey(brawler)
        let known = gear.map { !$0.missing.isEmpty && ($0.powers[key] ?? 0) >= 11 } ?? false
        let gaps = known ? tokens(gear?.missing[key] ?? "") : []
        let buffies = known && gear?.buffies[key] != nil
        let own = "https://slesdrafts.com/img/fehlt/\(key.lowercased())-"
        var out: [BuildPart] = []
        if let tip = file.tips[key] {
            let at = map.flatMap { file.maps.firstIndex(of: $0) }
            for (i, kind) in [BuildPart.Kind.gadget, .starPower].enumerated() {
                // One letter = the same on every map; else one per map, and the last one for all the others.
                let row = Array(tip.picks[i])
                guard let c = row.count > 1 ? at.flatMap({ $0 < row.count ? row[$0] : nil }) ?? row.last : row.first,
                      let n = c.wholeNumberValue, i * 2 + n < tip.ids.count else { continue }
                let id = tip.ids[i * 2 + n], letter = i == 0 ? "g" : "s"
                let owned = !gaps.contains("\(letter)\(id)") && !gaps.contains(letter)
                let buffie = owned && buffies && !gaps.contains(letter.uppercased())
                let plain = "https://cdn.brawlify.com/\(i == 0 ? "gadgets" : "star-powers")/regular/\(id).png"
                out.append(BuildPart(kind: kind, owned: owned, url: buffie ? "\(own)\(id)b.webp" : plain, plain: plain))
            }
        }
        let owned = !gaps.contains("h")
        if !out.isEmpty || !owned {
            let buffie = owned && buffies && !gaps.contains("H")
            out.append(BuildPart(kind: .hypercharge, owned: owned, url: own + (buffie ? "Hb" : "h") + ".webp", plain: own + "h.webp"))
        }
        return out
    }

    /// What the player lacks for this build, the most important first; nil = nothing.
    static func note(_ parts: [BuildPart], english: Bool) -> String? {
        [BuildPart.Kind.starPower, .gadget, .hypercharge].compactMap { k in parts.first { $0.kind == k && !$0.owned } }.first?.missingText(english: english)
    }

    /// Does the player own everything that is asked for on this brawler?
    static func fits(_ brawler: String, _ gear: OwnedGear, _ needs: BuildNeeds, boosted: Set<String>) -> Bool {
        let key = BrawlerCatalog.canonicalKey(brawler)
        // Boosted for the season: comes with everything.
        if boosted.contains(key) { return true }
        // Brawlers without Buffies in the game are not in this list and always count.
        if (gear.buffies[key] ?? 3) < needs.buffies { return false }
        let power = gear.powers[key] ?? 0
        // Below power 11 the server only says the power; earlier than this there is no such thing.
        if needs.gadget && power < 7 || needs.starPower && power < 9 || needs.hypercharge && power < 11 { return false }
        if power < 11 { return true }
        let gaps = tokens(gear.missing[key] ?? "")
        func none(_ c: String) -> Bool { let own = gaps.filter { $0.hasPrefix(c) }; return own.count > 1 || own.first == c }
        return !(needs.gadget && none("g") || needs.starPower && none("s") || needs.hypercharge && gaps.contains("h"))
    }
}

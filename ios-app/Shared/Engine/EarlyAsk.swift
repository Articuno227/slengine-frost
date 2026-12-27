import Foundation

/// When it is worth asking ahead: at once for a pick that is made; for a selected brawler only when it stays, and not for
/// everyone who is tried out. Same rule as on Android.
struct EarlyAsk {
    static let maxTried = 4
    private var board = ""
    private var last = ""
    private var asked = Set<String>()
    private var tried = 0

    mutating func worth(now: String, coming: String, sure: Bool) -> Bool {
        if now != board { board = now; asked = []; tried = 0; last = "" }
        let stays = coming == last
        last = coming
        if coming == now || asked.contains(coming) { return false }
        if !sure {
            if !stays || tried >= Self.maxTried { return false }
            tried += 1
        }
        asked.insert(coming)
        return true
    }
}

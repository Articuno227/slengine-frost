import Foundation

/// Which pick came before which: only what was really seen counts. A pick is earlier than another one when its
/// checkmark stood there in at least two pictures while the other place was still open and visible.
/// Same logic as Android `PickProof.kt`.
struct PickProof {
    private static let looks = 2
    private var before = Array(repeating: Array(repeating: 0, count: 6), count: 6)
    private var locked = Array(repeating: false, count: 6)
    private var openAgain = Array(repeating: 0, count: 6)
    private var void = false

    /// The place is open again: what was seen of it belongs to another pick.
    mutating func forget(_ i: Int) {
        for j in 0..<6 { before[i][j] = 0; before[j][i] = 0 }
        locked[i] = false
        openAgain[i] = 0
    }

    /// A made pick shows another brawler (read wrongly, or two players swapped places), or the player set something by hand.
    mutating func giveUp() { void = true }

    mutating func see(_ readings: [SlotReading]) {
        guard readings.count == 6 else { return }
        // All checkmarks gone at once: a flash or the end of the draft, not six open places.
        if !readings.contains(where: \.isLocked) && locked.filter({ $0 }).count >= 2 { return }
        // Open and visible: the plain field of the team or a brawler that can be read. Anything else may be under a window.
        let open = readings.map { !$0.isLocked && ($0.isEmpty || $0.matchedKey != nil && $0.matchScore >= 0.6) }
        for i in 0..<6 {
            if readings[i].isLocked {
                locked[i] = true
                openAgain[i] = 0
            } else if open[i] && locked[i] {
                openAgain[i] += 1
                if openAgain[i] >= 3 { forget(i) }
            }
        }
        for i in 0..<6 where readings[i].isLocked {
            for j in 0..<6 where open[j] && !locked[j] { before[i][j] += 1 }
        }
    }

    /// nil unless every step of the 1-2-2-1 order was seen. `keys`: the brawlers on the six places.
    func order(_ keys: [String?]) -> PickOrder? {
        let names = keys.compactMap { $0 }
        guard !void, keys.count == 6, names.count == 6 else { return nil }
        func sure(_ i: Int, _ j: Int) -> Bool { before[i][j] >= Self.looks && before[j][i] == 0 }
        let rank = (0..<6).map { i in (0..<6).filter { sure(i, $0) }.count }
        let p = (0..<6).sorted { (rank[$1], $0) < (rank[$0], $1) }
        let steps = [[p[0]], [p[1], p[2]], [p[3], p[4]], [p[5]]]
        for s in 0..<3 {
            for i in steps[s] {
                for j in steps[(s + 1)...].joined() where !sure(i, j) { return nil }
            }
        }
        let first = p[0] / 3
        guard p.map({ $0 / 3 }) == [first, 1 - first, 1 - first, first, first, 1 - first] else { return nil }
        return PickOrder(picks: p.map { names[$0] }, first: first == 0 ? .blue : .red, exact: sure(p[1], p[2]) && sure(p[3], p[4]))
    }
}

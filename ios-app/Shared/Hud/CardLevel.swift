import Foundation

/// How good a suggestion is right now, as the material of its trading card: smoked glass, foil, gemstone, gold. The limits are in points of win chance, the number that also stands on the card.
enum CardLevel: Int, CaseIterable {
    case weak, solid, strong, top

    static func of(points: Double) -> CardLevel {
        let tenths = Int((points * 10).rounded())
        return tenths >= 100 ? .top : tenths >= 50 ? .strong : tenths >= 20 ? .solid : .weak
    }

    /// "+4,2", "−1.4"; nil for anything that is no number.
    static func of(gain: String) -> CardLevel? {
        Double(gain.replacingOccurrences(of: ",", with: ".").replacingOccurrences(of: "−", with: "-").replacingOccurrences(of: "+", with: "")).map(of(points:))
    }
}

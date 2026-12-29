import Foundation

/// How good a suggestion is right now, as the metal of its trading card. The limits are in points of win chance, the number that also stands on the card.
enum CardLevel: Int, CaseIterable {
    case weak, solid, strong, top

    var metal: UInt32 { [0xFF7C7C86, 0xFFD08C58, 0xFFE3E8F0, 0xFFF7C843][rawValue] }
    /// How much darker the foil is.
    var shade: Double { [0.62, 0.28, 0, 0][rawValue] }

    static func of(points: Double) -> CardLevel {
        let tenths = Int((points * 10).rounded())
        return tenths >= 100 ? .top : tenths >= 50 ? .strong : tenths >= 20 ? .solid : .weak
    }

    /// "+4,2", "−1.4"; nil for anything that is no number.
    static func of(gain: String) -> CardLevel? {
        Double(gain.replacingOccurrences(of: ",", with: ".").replacingOccurrences(of: "−", with: "-").replacingOccurrences(of: "+", with: "")).map(of(points:))
    }
}

import Foundation
#if canImport(CoreGraphics)
import CoreGraphics
#endif

/// What the looks of the floating window need to draw. The app draws with CoreGraphics, the tests write SVG.
enum HudPath {
    case round(CGRect, CGFloat)
    case poly([CGPoint], closed: Bool)
    case curve(CGPoint, CGPoint, CGPoint, CGPoint)
    /// SVG path data, drawn at a point in a scale.
    case svg(String, CGPoint, CGFloat)
    /// The outer edge of a rectangle: width and inner radius.
    case ring(CGRect, CGFloat, CGFloat)
}

enum HudMix { case normal, overlay, screen }

enum HudImage: Hashable {
    case portrait(String)
    case figure(String)
    /// Gadget, Star Power or Hypercharge by the address of its icon.
    case part(String, grey: Bool)
    /// Symbol of the class.
    case role(BrawlerRole)
    /// Trading cards: the class under one of the lights, layers of the figure, ground edge under a lamp.
    case foil(CardArt.Sheet, small: Bool, Int)
    case card(CardArt.Figure, CardArt.Layer)
    case rim(CardArt.Kind, String)
}

protocol HudCanvas: AnyObject {
    func save()
    func restore()
    func rotate(_ degrees: CGFloat, around p: CGPoint)
    /// Slants and scales around `p`: x' = a x + c y, y' = b x + d y.
    func slant(_ a: CGFloat, _ b: CGFloat, _ c: CGFloat, _ d: CGFloat, around p: CGPoint)
    func clip(_ path: HudPath)
    /// Colours at equal distances from `a` to `b`, mixed with what is below.
    func shade(_ path: HudPath, from a: CGPoint, to b: CGPoint, _ colors: [UInt32], _ mix: HudMix)
    /// Soft light around `o`, gone at the distance `far`.
    func light(_ o: CGPoint, _ far: CGFloat, _ color: UInt32, _ mix: HudMix)
    func fill(_ path: HudPath, _ color: UInt32)
    func stroke(_ path: HudPath, _ color: UInt32, _ width: CGFloat, dash: [CGFloat], round: Bool)
    func has(_ image: HudImage) -> Bool
    func draw(_ image: HudImage, in r: CGRect, alpha: CGFloat, mix: HudMix)
    /// The strongest colour of the flat icon.
    func tint(_ key: String) -> UInt32
    func width(_ s: String, _ size: CGFloat, heavy: Bool) -> CGFloat
    /// Left end of the text on its baseline.
    func text(_ s: String, _ x: CGFloat, _ baseline: CGFloat, _ size: CGFloat, heavy: Bool, _ color: UInt32)
}

extension HudCanvas {
    func draw(_ image: HudImage, in r: CGRect, alpha: CGFloat) { draw(image, in: r, alpha: alpha, mix: .normal) }
}

/// Full-body figures with their size in the game (same table as the website).
enum FigureCatalog {
    struct Figure { let url: URL; let width: CGFloat; let height: CGFloat }
    private struct File: Decodable { let m: [String: [Double]]; let u: [String: String] }

    private static let file: File? = {
        guard let url = Bundle.main.url(forResource: "figuren", withExtension: "json"), let data = try? Data(contentsOf: url) else { return nil }
        return try? JSONDecoder().decode(File.self, from: data)
    }()
    /// The tests have no app bundle.
    static var testData: Data?
    private static let testFile: File? = testData.flatMap { try? JSONDecoder().decode(File.self, from: $0) }

    static func of(_ rawKey: String) -> Figure? {
        guard let id = BrawlerCatalog.info(for: rawKey)?.brawlifyId, let table = file ?? testFile else { return nil }
        let size = table.m["\(id)"] ?? [700, 560]
        let own = table.u["\(id)"].map { "https://slesdrafts.com/assets/" + $0 }
        guard size.count == 2, let url = URL(string: own ?? "https://cdn.brawlify.com/brawlers/model/\(id).png") else { return nil }
        return Figure(url: url, width: CGFloat(size[1]), height: CGFloat(size[0]))
    }
}

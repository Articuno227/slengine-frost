import Foundation
#if canImport(CoreGraphics)
import CoreGraphics
#endif

extension CGRect {
    init(_ l: CGFloat, _ t: CGFloat, _ r: CGFloat, _ b: CGFloat) { self.init(x: l, y: t, width: r - l, height: b - t) }
    static func square(_ cx: CGFloat, _ cy: CGFloat, _ s: CGFloat) -> CGRect { CGRect(x: cx - s / 2, y: cy - s / 2, width: s, height: s) }
}

enum HudGlyph {
    static let scan = "M4 9V6A2 2 0 0 1 6 4H9M15 4H18A2 2 0 0 1 20 6V9M20 15V18A2 2 0 0 1 18 20H15M9 20H6A2 2 0 0 1 4 18V15M8 12H16"
}

extension PickGrade {
    /// Icon in a 12 x 12 field, `true` = drawn as a line.
    var hudIcon: (String, Bool) {
        switch self {
        case .brill: return ("M6 1.8L10 6L6 10.2L2 6Z", false)
        case .best: return ("M6 1.5L7.3 4.4L10.5 4.7L8.1 6.8L8.9 10.1L6 8.3L3.1 10.1L3.9 6.8L1.5 4.7L4.7 4.4Z", false)
        case .gut: return ("M6 2.2L9.8 6.4L7.4 6.4L7.4 9.8L4.6 9.8L4.6 6.4L2.2 6.4Z", false)
        case .komf: return ("M6 9.8C3.2 8 2 6.7 2 5C2 3.1 4.3 2.2 6 3.8C7.7 2.2 10 3.1 10 5C10 6.7 8.8 8 6 9.8Z", false)
        case .ok: return ("M3 6L9 6", true)
        case .ung: return ("M6 9.8L9.8 5.6L7.4 5.6L7.4 2.2L4.6 2.2L4.6 5.6L2.2 5.6Z", false)
        case .fehl: return ("M3.2 3.2L8.8 8.8M8.8 3.2L3.2 8.8", true)
        case .patz: return ("M6 2.4L6 6.6M6 9.3L6 9.4", true)
        }
    }
}

/// Everything the looks are made of. All sizes in points of the window's own layout.
final class HudPen {
    enum Align { case left, center, right }

    let c: HudCanvas
    let look: OverlayLook
    /// Numbers and bars on the way to their new value, by name.
    let motion: HudMotion?

    init(_ c: HudCanvas, _ look: OverlayLook, motion: HudMotion? = nil) {
        self.c = c
        self.look = look
        self.motion = motion
    }

    func roll(_ name: String, _ v: Double) -> Double { motion?.roll(name, v) ?? v }
    func rise(_ id: String, _ n: Int = 0) -> CGFloat { CGFloat(motion?.rise(id, n) ?? 1) }

    func box(_ r: CGRect, _ radius: CGFloat, _ color: UInt32, border: UInt32 = 0) {
        c.fill(.round(r, radius), color)
        if border != 0 { c.stroke(.round(r.insetBy(dx: 0.5, dy: 0.5), radius), border, 1, dash: [], round: false) }
    }

    func rect(_ r: CGRect, _ color: UInt32) { c.fill(.round(r, 0), color) }
    func rule(_ x: CGFloat, _ y0: CGFloat, _ y1: CGFloat) { rect(CGRect(x: x - 0.5, y: y0, width: 1, height: y1 - y0), HudColor.line) }
    func ruler(_ y: CGFloat, _ x0: CGFloat, _ x1: CGFloat) { rect(CGRect(x: x0, y: y - 0.5, width: x1 - x0, height: 1), HudColor.line) }

    /// Text centred on `cy`; shrinks to `low` of its size before it is cut. Returns its width.
    @discardableResult
    func text(_ s: String, _ x: CGFloat, _ cy: CGFloat, _ size: CGFloat, _ color: UInt32, _ align: Align = .left, room: CGFloat = 999, low: CGFloat = 0.72, heavy: Bool = true) -> CGFloat {
        var t = s
        var at = size
        var w = c.width(t, at, heavy: heavy)
        if w > room {
            at = max(size * low, at * room / w)
            w = c.width(t, at, heavy: heavy)
            // Smaller letters stand further apart: once more before anything is cut.
            if w > room { at = max(size * low, at * room / w); w = c.width(t, at, heavy: heavy) }
            if w > room + 0.5 {
                while t.count > 1, c.width(t + "…", at, heavy: heavy) > room { t.removeLast() }
                t = t.trimmingCharacters(in: .whitespaces) + "…"
                w = c.width(t, at, heavy: heavy)
            }
        }
        let left = align == .left ? x : align == .center ? x - w / 2 : x - w
        c.text(t, left, cy + at * 0.36, at, heavy: heavy, color)
        return w
    }

    /// Lines broken at spaces, centred on `cy`.
    func lines(_ s: String, _ x: CGFloat, _ cy: CGFloat, _ size: CGFloat, room: CGFloat, _ color: UInt32, limit: Int = 3, align: Align = .left) {
        var out = [""]
        for word in s.components(separatedBy: " ") {
            let next = (out[out.count - 1] + " " + word).trimmingCharacters(in: .whitespaces)
            if c.width(next, size, heavy: true) <= room || out[out.count - 1].isEmpty || out.count == limit { out[out.count - 1] = next } else { out.append(word) }
        }
        for (i, l) in out.enumerated() { text(l, x, cy + (CGFloat(i) - CGFloat(out.count - 1) / 2) * size * 1.22, size, color, align, room: room) }
    }

    @discardableResult
    func percent(_ name: String, _ v: Int, _ x: CGFloat, _ cy: CGFloat, _ size: CGFloat, _ color: UInt32, _ align: Align = .left) -> CGFloat {
        text("\(Int(roll(name, Double(v)).rounded()))%", x, cy, size, color, align)
    }

    func glyph(_ d: String, _ cx: CGFloat, _ cy: CGFloat, _ size: CGFloat, _ color: UInt32) {
        c.stroke(.svg(d, CGPoint(x: cx - size / 2, y: cy - size / 2), size / 24), color, 2.1 * size / 24, dash: [], round: true)
    }

    func grade(_ g: PickGrade, _ cx: CGFloat, _ cy: CGFloat, _ size: CGFloat, _ color: UInt32? = nil) {
        let (d, line) = g.hudIcon
        let p = HudPath.svg(d, CGPoint(x: cx - size / 2, y: cy - size / 2), size / 12)
        if line { c.stroke(p, color ?? HudColor.of(g), 2 * size / 12, dash: [], round: true) } else { c.fill(p, color ?? HudColor.of(g)) }
    }

    // Brawlers

    /// The flat icon filling `r`, inside whatever is clipped already.
    func picture(_ key: String, _ r: CGRect, alpha: CGFloat = 1, focus: CGFloat = 0.3, bare: Bool = false) {
        let k = BrawlerCatalog.canonicalKey(key)
        let framed = look.colors && !bare
        rect(r, framed ? c.tint(k) : HudColor.el)
        guard c.has(.portrait(k)) else {
            text(String(k.prefix(2)), r.midX, r.midY, min(r.width, r.height) * 0.34, HudColor.muted, .center)
            return
        }
        // Filling: the longer side counts, the cut lies a little above the middle.
        let s = max(r.width, r.height)
        let whole = CGRect(x: r.midX - s / 2, y: r.minY - (s - r.height) * focus, width: s, height: s)
        if framed {
            let inner = whole.insetBy(dx: s * 0.14, dy: s * 0.14)
            c.save()
            c.clip(.round(inner, s * 0.13))
            c.draw(.portrait(k), in: inner, alpha: alpha)
            c.restore()
        } else {
            c.draw(.portrait(k), in: whole, alpha: alpha)
        }
    }

    func icon(_ key: String, _ r: CGRect, radius: CGFloat? = nil, ring: UInt32 = 0, alpha: CGFloat = 1) {
        let q = radius ?? r.width * 0.24
        c.save()
        c.clip(.round(r, q))
        picture(key, r, alpha: alpha)
        c.restore()
        if alpha == 1 { motion?.seen(key, r, radius: q) }
        if ring != 0 { c.stroke(.round(r, q), ring, 1.6, dash: [], round: false) }
    }

    func round(_ key: String, _ cx: CGFloat, _ cy: CGFloat, _ d: CGFloat, _ ring: UInt32) {
        let r = CGRect.square(cx, cy, d)
        c.save()
        c.clip(.round(r, d / 2))
        picture(key, r, bare: true)
        c.restore()
        motion?.seen(key, r, radius: d / 2)
        c.stroke(.round(r, d / 2), ring, 1.6, dash: [], round: false)
    }

    /// Full figure standing on the lower edge of `r`, all in the same scale. False until its picture is loaded.
    func figure(_ key: String, _ r: CGRect, zoom: CGFloat = 1, ground: Bool = false) -> Bool {
        let k = BrawlerCatalog.canonicalKey(key)
        guard look.figures, c.has(.figure(k)), let f = FigureCatalog.of(k) else { return false }
        if look.mix {
            let s = min(r.width * 0.92, r.height * 0.8)
            let t = CGRect(x: r.midX - s / 2, y: r.maxY - s, width: s, height: s)
            box(t, s * 0.2, c.tint(k))
            let top = t.maxY - s * 1.22
            let z = min(s * 1.95 / f.height, s * 1.6 / f.width)
            c.save()
            c.clip(.round(CGRect(t.minX, top - s, t.maxX, t.maxY), s * 0.2))
            c.draw(.figure(k), in: CGRect(x: r.midX - f.width * z / 2, y: top, width: f.width * z, height: f.height * z), alpha: 1)
            c.restore()
            return true
        }
        if look.colors || ground { box(CGRect(r.minX + 1, r.minY + r.height * 0.14, r.maxX - 1, r.maxY), 11, look.colors ? c.tint(k) : HudColor.el) }
        let s = min(r.height / max(610, f.height), r.width * 1.15 / f.width) * zoom
        let top = r.maxY - min(r.height, f.height * s)
        c.save()
        c.clip(.round(CGRect(r.minX - 200, r.minY - 200, r.maxX + 200, r.maxY), 0))
        c.draw(.figure(k), in: CGRect(x: r.midX - f.width * s / 2, y: top, width: f.width * s, height: f.height * s), alpha: 1)
        c.restore()
        return true
    }

    /// One or two icons next to each other, overlapping a little, centred on `cx`.
    func pair(_ keys: [String], _ cx: CGFloat, _ cy: CGFloat, _ s: CGFloat, back: UInt32 = HudColor.bg) {
        let step = s - 4
        let x0 = cx - (s + CGFloat(keys.count - 1) * step) / 2
        for (i, k) in keys.enumerated() {
            let r = CGRect(x: x0 + CGFloat(i) * step, y: cy - s / 2, width: s, height: s)
            if i > 0 { box(r.insetBy(dx: -2, dy: -2), s * 0.3, back) }
            icon(k, r)
        }
    }

    /// The bans so far: three places per team, blue first. In one row, or one row per team.
    func banned(_ m: HudModel, _ x: CGFloat, _ y: CGFloat, _ s: CGFloat, _ gap: CGFloat, rows: Bool) {
        for (t, team) in [(m.blueBans, HudColor.blue), (m.redBans, HudColor.red)].enumerated() {
            for i in 0..<3 {
                let step = CGFloat(i) * (s + gap)
                let r = CGRect(x: x + step + (rows || t == 0 ? 0 : 3 * (s + gap) + gap * 2), y: rows ? y + CGFloat(t) * (s + gap) : y, width: s, height: s)
                if i < team.0.count { icon(team.0[i], r, radius: s * 0.26, ring: team.1) } else {
                    box(r, s * 0.26, HudColor.el)
                    c.stroke(.round(r, s * 0.26), HudColor.alpha(team.1, 0.43), 1.2, dash: [], round: false)
                }
            }
        }
    }

    func tag(_ m: HudModel, _ x: CGFloat, _ y: CGFloat, room: CGFloat = 90) {
        guard !m.tag.isEmpty else { return }
        let w = min(room, c.width(m.tag, 10, heavy: true) + 9)
        box(CGRect(x: x, y: y, width: w, height: 14), 5, m.tagColor)
        text(m.tag, x + w / 2, y + 7, 10, HudColor.ink, .center, room: w - 4, low: 0.6)
    }

    // The build and the plan

    static let partGap: CGFloat = 2
    static func worthColor(_ e: SetEnd) -> UInt32 { (e.elo ?? 0) > 0 ? HudColor.green : (e.elo ?? 0) < 0 ? HudColor.red : HudColor.white }

    /// What stands at "2:0": the Elo as soon as it is known, else the chance. What the set brought counts up once.
    func worth(_ m: HudModel, _ e: SetEnd) -> String {
        guard let elo = e.elo else { return "\(e.percent)%" }
        let now = m.over ? motion?.glide("brought", [Double(elo)], from: [0])[0] ?? Double(elo) : Double(elo)
        return SetEnd.shown(Int(now.rounded()))
    }

    /// "2:1", and at the end the Elo afterwards.
    func label(_ m: HudModel, _ e: SetEnd) -> String { e.label + (m.over ? m.after.map { " · \($0)" } ?? "" : "") }

    /// One end of the set: the result, below it what it brings.
    func end(_ m: HudModel, _ e: SetEnd, _ x: CGFloat, _ cy: CGFloat, _ size: CGFloat, room: CGFloat) {
        let big = m.over ? size * 1.4 : size
        text(label(m, e), x, cy - big * 0.6, size * 0.85, HudColor.muted, .center, room: room, heavy: false)
        text(worth(m, e), x, cy + size * 0.6, big, Self.worthColor(e), .center, room: room, low: 0.5)
    }

    /// All of them side by side; below them if they are not exact.
    func ends(_ m: HudModel, _ r: CGRect, _ size: CGFloat) {
        let step = r.width / CGFloat(max(1, m.ends.count))
        // The widest number sets the size for all of them.
        let widest = m.ends.map { c.width($0.eloText ?? "\($0.percent)%", size, heavy: true) }.max() ?? 1
        let size = size * min(1, (step - 5) / max(1, widest))
        let y = r.midY - (m.eloNote == nil ? 0 : size * 0.55)
        for (i, e) in m.ends.enumerated() { end(m, e, r.minX + (CGFloat(i) + 0.5) * step, y, size, room: step - 3) }
        if let n = m.eloNote { text(n, r.midX, y + size * 1.75, max(10.5, size * 0.75), HudColor.muted, .center, room: r.width - 6, heavy: false) }
    }

    /// "Elo" over "inaccurate" as a column of its own.
    func noteColumn(_ m: HudModel, _ x: CGFloat, _ cy: CGFloat, _ size: CGFloat, room: CGFloat) {
        text("Elo", x, cy - size * 0.6, size * 0.85, HudColor.muted, .center, heavy: false)
        text(m.inexactWord, x, cy + size * 0.6, size * 0.85, HudColor.muted, .center, room: room, low: 0.6, heavy: false)
    }

    /// "Last set 2:1 +104 Elo", while nothing runs.
    func below(_ last: LastSet, _ m: HudModel, _ x: CGFloat, _ cy: CGFloat, _ size: CGFloat, _ align: Align = .left, room: CGFloat) {
        let word = m.tx("Letzter Satz", "Last set") + " " + last.score, value = last.eloText + " Elo" + (last.exact ? "" : " · " + m.inexactWord)
        let all = c.width(word, size, heavy: false) + size * 0.5 + c.width(value, size * 1.1, heavy: true), k = min(1, room / all)
        let left = align == .center ? x - all * k / 2 : x
        let w = text(word, left, cy, size * k, HudColor.muted, heavy: false)
        text(value, left + w + size * 0.5 * k, cy, size * 1.1 * k, last.elo > 0 ? HudColor.green : last.elo < 0 ? HudColor.red : HudColor.white)
    }

    func width(of kit: [BuildPart], _ s: CGFloat) -> CGFloat { kit.isEmpty ? 0 : CGFloat(kit.count) * (s + Self.partGap) - Self.partGap }

    /// Icons side by side from `x`, centred on `cy`; grey = not owned.
    func parts(_ kit: [BuildPart], _ x: CGFloat, _ cy: CGFloat, _ s: CGFloat, alpha: CGFloat = 1) {
        for (i, p) in kit.enumerated() {
            let r = CGRect(x: x + CGFloat(i) * (s + Self.partGap), y: cy - s / 2, width: s, height: s)
            let first = HudImage.part(p.url, grey: !p.owned)
            c.draw(c.has(first) ? first : .part(p.plain, grey: !p.owned), in: r, alpha: alpha * (p.owned ? 1 : 0.47))
        }
    }

    /// The name with the build beside it, without a name the build in its place. `x` is the left end or the middle.
    /// With `must` off the brawler's picture is right above it: a name for which there is no room then gives way to the build.
    func called(_ name: String, _ kit: [BuildPart], _ x: CGFloat, _ cy: CGFloat, _ size: CGFloat, _ s: CGFloat, _ color: UInt32, _ align: Align = .left, room: CGFloat, low: CGFloat = 0.72, must: Bool = true) {
        let full = width(of: kit, s), gap: CGFloat = 4
        if name.isEmpty { parts(kit, align == .center ? x - full / 2 : x, cy, s); return }
        let named = c.width(name, size, heavy: true)
        if kit.isEmpty { text(name, x, cy, size, color, align, room: room, low: low); return }
        if !must, named * low > room - full - gap { called("", kit, x, cy, size, s, color, align, room: room); return }
        let nw = min(named, room - full - gap)
        let left = align == .center ? x - (nw + gap + full) / 2 : x
        let drawn = text(name, left, cy, size, color, room: nw, low: low)
        parts(kit, left + drawn + gap, cy, s)
    }

    static func color(_ p: DraftPlan.Pair) -> UInt32 { p.good ? HudColor.green : p.bad ? HudColor.red : HudColor.white }
    /// Room for the arrow between two brawlers, in widths of a brawler.
    private static let arrow: CGFloat = 0.72
    static func duelWidth(_ s: CGFloat) -> CGFloat { s * (2 + arrow) }

    /// Ours, an arrow, theirs: who goes on whom. The arrow grows out of ours and brings theirs along.
    /// `down`: one below the other. `n` = its place in the row. Takes `duelWidth(s)` × `s`.
    func duel(_ p: DraftPlan.Pair, _ x: CGFloat, _ y: CGFloat, _ s: CGFloat, _ n: Int, down: Bool = false) {
        let gap = s * Self.arrow, t = rise("duel \(p.blue) \(p.red)", n), head = s * 0.15
        icon(p.blue, CGRect(x: x, y: y, width: s, height: s), ring: p.own ? HudColor.white : HudColor.blue)
        let from = s + gap * 0.2, tip = from + gap * 0.62 * t
        func pt(_ along: CGFloat, _ across: CGFloat) -> CGPoint { down ? CGPoint(x: x + s / 2 + across, y: y + along) : CGPoint(x: x + along, y: y + s / 2 + across) }
        let color = Self.color(p), width = max(1.6, s * 0.085)
        c.stroke(.poly([pt(from, 0), pt(tip, 0)], closed: false), color, width, dash: [], round: true)
        c.stroke(.poly([pt(tip - head, -head), pt(tip, 0), pt(tip - head, head)], closed: false), color, width, dash: [], round: true)
        guard t > 0 else { return }
        let at = s + gap - gap * 0.5 * (1 - t)
        icon(p.red, CGRect(x: down ? x : x + at, y: down ? y + at : y, width: s, height: s), ring: HudColor.alpha(HudColor.red, Double(t)), alpha: t)
    }

    /// Whom the player keeps away from: struck through.
    func avoided(_ key: String, _ r: CGRect) {
        let w = max(1.8, r.width * 0.09), q = r.width * 0.1
        icon(key, r, alpha: 0.6)
        c.stroke(.poly([CGPoint(x: r.minX + q, y: r.maxY - q), CGPoint(x: r.maxX - q, y: r.minY + q)], closed: false), HudColor.red, w, dash: [], round: true)
        c.stroke(.round(r, r.width * 0.24), HudColor.red, w, dash: [], round: false)
    }

    /// All three duels in one line and whom to avoid, as large as the line allows, at most `most`.
    func duelRow(_ m: HudModel, _ plan: DraftPlan, _ r: CGRect, most: CGFloat, word size: CGFloat = 11) {
        let n = CGFloat(plan.pairs.count)
        func fit(_ word: CGFloat, avoid: Bool) -> CGFloat { min(most, r.height, (r.width - 12 * (avoid ? n : n - 1) - word) / (n * (2 + Self.arrow) + (avoid ? 1 : 0))) }
        var foe = plan.avoid, w = foe == nil ? 0 : c.width(m.avoidWord, size, heavy: false) + 6
        if foe != nil, fit(w, avoid: true) < most * 0.9 { w = 0 }
        if foe != nil, fit(w, avoid: true) < min(16, most) { foe = nil; w = 0 }
        let s = fit(w, avoid: foe != nil)
        let gap = min(34, (r.width - n * Self.duelWidth(s) - (foe == nil ? 0 : s + w)) / max(1, foe == nil ? n - 1 : n))
        var x = r.minX
        let y = r.midY - s / 2
        for (i, p) in plan.pairs.enumerated() {
            if i > 0 { rule(x - gap / 2, y + 2, y + s - 2) }
            duel(p, x, y, s, i)
            x += Self.duelWidth(s) + gap
        }
        guard let foe else { return }
        rule(x - gap / 2, y + 2, y + s - 2)
        if w > 0 { text(m.avoidWord, x, r.midY, size, HudColor.muted, heavy: false) }
        avoided(foe, CGRect(x: x + w, y: y, width: s, height: s))
    }

    /// One duel per row with names and points.
    func duelList(_ m: HudModel, _ plan: DraftPlan, _ r: CGRect, most: CGFloat, _ size: CGFloat, names: Bool = true) {
        let h = min(most, r.height / CGFloat(plan.pairs.count)), s = h - 5
        for (i, p) in plan.pairs.enumerated() {
            let y = r.minY + CGFloat(i) * h, cy = y + h / 2, x = r.minX + Self.duelWidth(s) + size * 0.7
            if i > 0 { ruler(y, r.minX, r.maxX) }
            duel(p, r.minX, y + 2.5, s, i)
            let v = text(SlengineAnalytics.formatPoints(p.points / 100, english: m.english), r.maxX, cy, size, Self.color(p), .right)
            if names { text(BrawlerCatalog.displayName(for: p.blue) + " › " + BrawlerCatalog.displayName(for: p.red), x, cy, size * 0.95, p.own ? HudColor.white : HudColor.muted, room: r.maxX - v - 8 - x) }
        }
    }

    private static let dim: CGFloat = 0.62

    /// Where the builds stand: the own one gets more room than the others.
    func shares(_ team: [HudModel.TeamBuild], _ from: CGFloat, _ to: CGFloat) -> [(at: CGFloat, size: CGFloat)] {
        let one = (to - from) / team.reduce(0) { $0 + ($1.own ? 1.6 : 1) }
        var at = from
        return team.map { let n = one * ($0.own ? 1.6 : 1); defer { at += n }; return (at, n) }
    }

    /// One row per teammate: brawler, name and build; the own one stands out if it is known.
    func teamRow(_ m: HudModel, _ b: HudModel.TeamBuild, _ r: CGRect, _ s: CGFloat, _ size: CGFloat, names: Bool) {
        let cy = r.midY, a = b.dim ? Self.dim : 1
        icon(b.key, CGRect(x: r.minX, y: cy - s / 2, width: s, height: s), alpha: a)
        let left = r.maxX - width(of: b.kit, s)
        parts(b.kit, left, cy, s, alpha: a)
        var x = r.minX + s + size * 0.5
        let you = m.tx("DU", "YOU"), small = size * 0.74
        let tag = b.own ? c.width(you, small, heavy: true) + small : 0
        if names { x += text(BrawlerCatalog.displayName(for: b.key), x, cy, size, b.dim ? HudColor.muted : HudColor.white, room: left - x - 6 - (b.own ? tag + 6 : 0), low: 0.7) + size * 0.4 }
        if b.own {
            box(CGRect(x: x, y: cy - small * 0.75, width: tag, height: small * 1.5), small * 0.75, HudColor.white)
            text(you, x + tag / 2, cy, small, HudColor.ink, .center)
        }
    }

    /// All builds side by side, only pictures; `most` = largest icon.
    func trio(_ m: HudModel, _ r: CGRect, most: CGFloat = 26) {
        guard !m.team.isEmpty else { return }
        let w = r.width / CGFloat(m.team.count), s = min(most, r.height, (w - 12 - Self.partGap) / 3.1)
        for (i, b) in m.team.enumerated() {
            let x = r.minX + CGFloat(i) * w, a = b.dim ? Self.dim : 1
            if i > 0 { rule(x - 2, r.midY - s / 2, r.midY + s / 2) }
            icon(b.key, .square(x + 3 + s * 0.55, r.midY, s * 1.1), alpha: a)
            parts(b.kit, x + 6 + s * 1.1, r.midY, s, alpha: a)
        }
    }

    /// The same one below the other, for narrow windows.
    func stack(_ m: HudModel, _ r: CGRect) {
        let h = r.height / CGFloat(max(1, m.team.count)), s = min(h - 3, (r.width - Self.partGap) / 3.3)
        for (i, b) in m.team.enumerated() {
            let cy = r.minY + (CGFloat(i) + 0.5) * h, a = b.dim ? Self.dim : 1
            icon(b.key, .square(r.minX + s / 2, cy, s), alpha: a)
            parts(b.kit, r.minX + s * 1.3, cy, s, alpha: a)
        }
    }

    // Shared contents

    /// Name and reason of the suggestion, or the rating of the brawler that is looked at.
    func names(_ m: HudModel, _ r: CGRect, _ size: CGFloat) {
        let top = m.top
        let second = top.chance == nil && m.mode == .pick ? top.color : HudColor.muted
        if !look.names {
            let why = m.mode == .ban ? m.tx("Bester Ban", "Best ban") : top.reason
            let kit = m.top.keys.flatMap(m.kit)
            if !kit.isEmpty, top.names.count == 1 {
                parts(kit, r.minX, r.midY - size * 0.72, 22)
                text(why, r.minX, r.midY + size * 0.95, size * 0.88, second, room: r.width, heavy: false)
            } else if !kit.isEmpty {
                for (i, k) in top.keys.enumerated() { icon(k, CGRect(x: r.minX, y: r.midY + (i == 0 ? -24 : 2), width: 22, height: 22)); parts(m.kit(k), r.minX + 28, r.midY + (i == 0 ? -13 : 13), 22) }
            } else if !why.isEmpty { lines(why, r.minX, r.midY, size, room: r.width, second == HudColor.muted ? HudColor.white : second, limit: 2) }
        } else if top.names.count > 1 {
            called(top.names[0], m.kit(top.keys[0]), r.minX, r.midY - size * 0.72, size, 17, HudColor.white, room: r.width, low: 0.66)
            called(top.names[1], m.kit(top.keys[1]), r.minX, r.midY + size * 0.76, size, 17, HudColor.white, room: r.width, low: 0.66)
        } else if !top.reason.isEmpty {
            called(top.name, m.kit(top.key), r.minX, r.midY - size * 0.66, size * 1.15, 19, HudColor.white, room: r.width)
            text(top.reason, r.minX, r.midY + size * 0.74, size * 0.88, second, room: r.width, heavy: false)
        } else {
            called(top.name, m.kit(top.key), r.minX, r.midY, size * 1.2, 20, HudColor.white, room: r.width)
        }
    }

    /// Rating of the pick just made.
    func message(_ m: HudModel, _ h: HudFresh, _ r: CGRect, icon withIcon: Bool) {
        var x = r.minX + 10
        if withIcon {
            let s = min(r.height - 10, 56)
            icon(h.key, CGRect(x: x - 4, y: r.midY - s / 2, width: s, height: s), ring: h.team == .blue ? HudColor.blue : HudColor.red)
            x += s + 6
        }
        let name = BrawlerCatalog.displayName(for: h.key)
        let color = HudColor.of(h.grade)
        let rating = h.grade.label(english: m.english) + " " + SlengineAnalytics.formatPoints(h.delta, english: m.english)
        let room = r.maxX - 10 - x
        let label = m.tx("Besser: ", "Better: ").trimmingCharacters(in: .whitespaces)
        if r.width >= 200 {
            // The number large on the right, name and rating next to it.
            let big = r.height > 60
            let dw = text(SlengineAnalytics.formatPoints(h.delta, english: m.english), r.maxX - 12, r.midY, big ? 34 : 25, color, .right)
            let room = room - dw - 14
            let off: CGFloat = big ? 13 : 11
            let y = h.betterKey == nil ? r.midY : r.midY - off
            let nw = look.names ? text(name, x, y, big ? 18 : 15, HudColor.white, room: room * 0.55) : -8
            grade(h.grade, x + nw + 14, y, 12)
            text(h.grade.label(english: m.english), x + nw + 23, y, big ? 14 : 12.5, color, room: room - nw - 23)
            if let b = h.betterKey {
                let y = r.midY + off, d: CGFloat = big ? 23 : 19
                let w = text(label, x, y, big ? 12.5 : 11.5, HudColor.muted, room: room * 0.5, heavy: false)
                round(b, x + w + d / 2 + 6, y, d, HudColor.green)
                if look.names { text(BrawlerCatalog.displayName(for: b), x + w + d + 11, y, big ? 14 : 12, HudColor.white, room: room - w - d - 11, low: 0.6) }
            }
        } else {
            let y = r.midY - (h.betterKey == nil ? 9 : 22) - (look.names ? 0 : 10)
            if look.names { text(name, x, y, 15, HudColor.white, room: room) }
            grade(h.grade, x + 6, y + 20, 12)
            text(rating, x + 16, y + 20, 13, color, room: room - 16)
            if let b = h.betterKey {
                let w = text(label, x, y + 43, 11.5, HudColor.muted, room: room * 0.5, heavy: false)
                if look.names { text(BrawlerCatalog.displayName(for: b), x + w + 5, y + 43, 12, HudColor.white, room: room - w - 5, low: 0.6) } else { round(b, x + w + 15, y + 43, 20, HudColor.green) }
            }
        }
    }

    func waiting(_ m: HudModel, _ r: CGRect) {
        let two = !m.sub.isEmpty || m.last != nil
        text(m.title, r.minX, two ? r.midY - 9 : r.midY, 14, m.calculating ? HudColor.green : HudColor.white, room: r.width)
        if let l = m.last { below(l, m, r.minX, r.midY + 10, 12, room: r.width) } else if two { text(m.sub, r.minX, r.midY + 9, 11, HudColor.muted, room: r.width, heavy: false) }
    }

    static let outcomeColors: [UInt32] = [HudColor.blue, 0xFF9CC3FF, 0xFFFFB0BC, HudColor.red]
}

import Foundation
#if canImport(CoreGraphics)
import CoreGraphics
#endif

/// The looks of the floating window besides "Classic". On the iPhone the window is a full rectangle that the system
/// places and scales, so each look fills it completely; without the parts that need a finger.
final class HudStyles {
    let p: HudPen
    let look: OverlayLook
    let raw: HudModel
    let fresh: HudFresh?
    /// Progress of the entrance of the message, 0...1.
    let enter: CGFloat

    init(_ canvas: HudCanvas, _ look: OverlayLook, _ m: HudModel, fresh: HudFresh? = nil, enter: CGFloat = 1, motion: HudMotion? = nil) {
        p = HudPen(canvas, look, motion: motion)
        self.look = look
        raw = m.dressed(build: look.build)
        self.fresh = look.pickMessage && m.mode != .done ? fresh : nil
        self.enter = enter
    }

    static let slimSize = CGSize(width: 250, height: 38)

    /// The strip during the match: only the result, so that the game stays free.
    static func drawSlim(_ canvas: HudCanvas, _ m: HudModel) {
        let p = HudPen(canvas, OverlayLook())
        p.rect(CGRect(origin: .zero, size: slimSize), HudColor.bg)
        let w = p.text("\(m.blue)%", 12, 19, 23, HudColor.blue)
        let left = 12 + w + 10
        if !m.eloKnown {
            p.text(m.title, left, 19, 15, HudColor.white, room: slimSize.width - 12 - left)
            return
        }
        if m.over, let e = m.ends.first {
            let v = p.text(p.worth(m, e), slimSize.width - 12, 19, 19, HudPen.worthColor(e), .right)
            p.text(m.title, left, m.eloNote == nil ? 19 : 12, 13, HudColor.white, room: slimSize.width - 20 - v - left)
            if let n = m.eloNote { p.text(n, left, 28, 10.5, HudColor.muted, room: slimSize.width - 20 - v - left, heavy: false) }
            return
        }
        // The same size for all of them, evenly over the free place; the first says if they are not exact.
        let note: CGFloat = m.eloNote == nil ? 0 : 1
        let step = (slimSize.width - 6 - left) / (CGFloat(m.ends.count) + note)
        if note > 0 { p.noteColumn(m, left + step / 2, 19, 12, room: step - 4) }
        for (i, e) in m.ends.enumerated() { p.end(m, e, left + (CGFloat(i) + 0.5 + note) * step, 19, 13, room: step - 3) }
    }

    /// Size of the window in points of the layout.
    static func size(_ look: OverlayLook, _ m: HudModel, fresh: HudFresh? = nil) -> CGSize {
        switch look.style {
        case .classic: return .zero
        case .dock: return CGSize(width: 480, height: look.figures ? 98 : 74)
        case .island: return CGSize(width: 340, height: 100)
        case .rail: return CGSize(width: 140, height: 262)
        case .cards: return CGSize(width: 260, height: 200)
        case .broadcast: return m.mode == .done ? CGSize(width: 480, height: 200) : CGSize(width: 480, height: 128)
        }
    }

    /// The cards lie on the table: new ones glide there instead of the whole window fading over.
    static func deals(_ look: OverlayLook, _ m: HudModel) -> Bool {
        look.style == .cards && (look.card == 0 && (m.mode == .ban || m.mode == .pick) || look.card == 1 && m.mode == .ban)
    }

    func draw() {
        p.motion?.begin()
        picture()
        p.motion?.drawLanding(p.c)
        p.motion?.end()
    }

    private func picture() {
        let s = Self.size(look, raw, fresh: fresh)
        p.rect(CGRect(origin: .zero, size: s), HudColor.bg)
        switch look.style {
        case .classic: break
        case .dock, .island: block(s)
        case .rail: rail(s)
        case .cards: cards(s)
        case .broadcast: broadcast(s)
        }
    }

    private struct Col { let w: CGFloat; let draw: (CGRect) -> Void }

    // MARK: Dock and Island: the brawler on the left, the numbers next to it

    private func block(_ s: CGSize) {
        let m = raw.shown
        let dock = look.style == .dock
        let two = m.moves.first?.partner != nil && fresh == nil
        let built = !dock && fresh == nil && m.mode == .pick && m.top.keys.contains { !m.kit($0).isEmpty }
        let b: CGFloat = m.mode == .done ? 112 : two ? (dock ? 138 : 128) : dock ? 82 : built ? 102 : 92
        let bar = CGRect(b, 0, s.width - 6, s.height)
        let cy = s.height / 2
        let label = !dock && (look.names || built)

        if let h = fresh {
            p.icon(h.key, .square(b / 2, cy, min(62, s.height - 14)), ring: h.team == .blue ? HudColor.blue : HudColor.red)
            p.message(m, h, bar, icon: false)
            return
        }
        switch m.mode {
        case .wait:
            p.glyph(HudGlyph.scan, b / 2, cy, 32, m.calculating ? HudColor.green : HudColor.muted)
            p.waiting(m, CGRect(b - 4, 0, s.width - 14, s.height))
        case .done where !dock && m.plan != nil:
            island(m, m.plan!, bar)
        case .done:
            p.percent("blue", m.blue, b / 2 + 2, cy - 7, 40, HudColor.blue, .center)
            p.text(m.tx("Satz", "Set"), b / 2 + 2, cy + 22, 12, HudColor.muted, .center, heavy: false)
            if m.eloKnown { setElo(m, bar, dock); return }
            if m.plan != nil || !m.team.isEmpty { ending(m, bar, dock); return }
            let w: CGFloat = dock ? 56 : 0
            if dock {
                let start = columns(outcomes(m, w), bar, room: w * 4)
                verdict(m, CGRect(bar.minX + 4, 0, start - 8, s.height))
            } else {
                verdict(m, CGRect(bar.minX + 4, 4, bar.maxX - 6, 48))
                let q = (bar.width - 8) / CGFloat(m.ends.count)
                for (i, e) in m.ends.enumerated() {
                    let cx = bar.minX + 4 + q * (CGFloat(i) + 0.5)
                    p.text(e.label, cx, 63, 12, HudPen.outcomeColors[e.index], .center)
                    p.text("\(e.percent)%", cx, 80, 13, HudColor.white, .center, room: q - 4)
                }
            }
        case .ban, .pick:
            let keys = m.top.keys
            let size: CGFloat = dock ? 60 : label || two ? 58 : 66
            let step = size + 4
            let iy = label ? 41 : cy
            for (i, k) in keys.enumerated() {
                let cx = b / 2 + 2 + (CGFloat(i) - CGFloat(keys.count - 1) / 2) * step
                let field = CGRect(cx - size / 2 - 5, 4, cx + size / 2 + 5, label ? 76 : s.height - 4)
                if !p.figure(k, field) { p.icon(k, .square(cx, iy, size)) }
                if label { p.called(look.names ? m.top.names[i] : "", m.kit(k), cx, 87, 12, look.names ? 15 : 18, HudColor.white, .center, room: keys.count == 1 ? b - 4 : size + 2, must: keys.count == 1) }
            }
            p.tag(m, 5, 4, room: b - 8)
            m.mode == .ban ? bans(m, bar, dock) : pick(m, bar, dock)
        }
    }

    /// What the set brings, as columns; the first says if the numbers are not exact.
    private func eloCols(_ m: HudModel) -> [Col] {
        (m.eloNote == nil ? [] : [Col(w: 52) { [p] r in p.noteColumn(m, r.midX, r.midY, 13, room: r.width - 5) }])
            + m.ends.map { e in Col(w: m.over ? 130 : 47) { [p] r in p.end(m, e, r.midX, r.midY, m.over ? 19 : 15, room: r.width - 4) } }
    }

    /// Who goes on whom, one below the other, and whom to avoid.
    private func duelCols(_ m: HudModel) -> [Col] {
        guard let plan = m.plan else { return [] }
        let s: CGFloat = look.figures ? 27 : 24, step = s + 13
        var cols = [Col(w: step * 3 + 3) { [p] r in
            for (i, d) in plan.pairs.enumerated() { p.duel(d, r.minX + 8 + CGFloat(i) * step, r.midY - HudPen.duelWidth(s) / 2, s, i, down: true) }
        }]
        if let foe = plan.avoid { cols.append(Col(w: 50) { [p] r in
            p.avoided(foe, .square(r.midX, r.midY - 8, 26))
            p.text(m.avoidWord, r.midX, r.midY + 16, 10.5, HudColor.muted, .center, room: r.width - 5, low: 0.6, heavy: false)
        }) }
        return cols
    }

    /// The first game is over: now it counts what the set brings.
    private func setElo(_ m: HudModel, _ bar: CGRect, _ dock: Bool) {
        if dock {
            let start = columns(eloCols(m) + duelCols(m), bar, room: bar.width)
            if start - bar.minX > 76 { verdict(m, CGRect(bar.minX + 4, 0, start - 6, bar.maxY)) }
            return
        }
        p.text(m.title, bar.minX + 4, 17, 16, HudColor.white, room: bar.width - 8, low: 0.6)
        p.ruler(34, bar.minX + 4, bar.maxX - 2)
        p.ends(m, CGRect(bar.minX, 36, bar.maxX, 98), 18)
    }

    /// The island with the duels in the place of the brawler; beside them the builds, later what the set brings.
    private func island(_ m: HudModel, _ plan: DraftPlan, _ bar: CGRect) {
        let s: CGFloat = 28, step: CGFloat = 36
        for (i, d) in plan.pairs.enumerated() { p.duel(d, 6 + CGFloat(i) * step, 50 - HudPen.duelWidth(s) / 2, s, i, down: true) }
        let x = bar.minX + 8
        p.rule(x - 5, 10, 90)
        let w = p.percent("blue", m.blue, x + 2, 17, 21, HudColor.blue)
        var right = bar.maxX - 2
        if let foe = plan.avoid {
            p.avoided(foe, CGRect(x: right - 23, y: 6, width: 23, height: 23))
            right -= 28
            right -= p.text(m.avoidWord, right, 17.5, 10.5, HudColor.muted, .right, room: 46, low: 0.7, heavy: false) + 6
        }
        p.text(m.title, x + w + 9, 17, 14, HudColor.white, room: right - x - w - 9, low: 0.6)
        p.ruler(34, x + 2, bar.maxX - 2)
        let rest = CGRect(x, 36, bar.maxX, 98)
        if m.eloKnown { p.ends(m, rest, 18) } else if !m.team.isEmpty { p.trio(m, rest) } else {
            for (i, e) in m.ends.enumerated() {
                let cx = rest.minX + rest.width / CGFloat(m.ends.count) * (CGFloat(i) + 0.5)
                p.text(e.label, cx, 57, 12, HudPen.outcomeColors[e.index], .center)
                p.text("\(e.percent)%", cx, 76, 13, HudColor.white, .center, room: 48)
            }
        }
    }

    /// The finished draft: the builds and who goes on whom. How the set can end stands back for it.
    private func ending(_ m: HudModel, _ bar: CGRect, _ dock: Bool) {
        let s: CGFloat = 25, kit = p.width(of: m.ownKit, s)
        if dock {
            var cols: [Col] = []
            if kit > 0 { cols.append(Col(w: kit + 18) { [p, look] r in
                p.parts(m.ownKit, r.minX + 9, r.midY - 9, s)
                p.text(look.names ? BrawlerCatalog.displayName(for: m.own ?? "") : m.tx("Dein Build", "Your build"), r.midX, r.midY + 17, 11, HudColor.muted, .center, room: r.width - 6, heavy: false)
            }) }
            if m.anyBuild { cols.append(Col(w: 88) { [p] r in p.stack(m, CGRect(r.minX + 8, 2, r.maxX - 6, r.maxY - 2)) }) }
            let start = columns(cols + duelCols(m), bar, room: bar.width)
            if start - bar.minX < 60 { return }
            verdict(m, CGRect(bar.minX + 4, 0, start - 6, bar.maxY))
            return
        }
        if m.anyBuild {
            // Three rows are larger than three columns.
            let s0 = bar.maxY
            p.stack(m, CGRect(x: bar.minX, y: 2, width: 102, height: s0 - 4))
            p.rule(bar.minX + 108, 10, s0 - 10)
            for (i, e) in m.ends.enumerated() { p.text("\(e.label)  \(e.percent)%", bar.maxX - 4, 15 + CGFloat(i) * 23, 13, HudPen.outcomeColors[e.index], .right) }
            return
        }
        if kit > 0 { p.parts(m.ownKit, bar.maxX - kit - 2, 17, s) }
        p.text(m.title, bar.minX + 4, 17, 16, HudColor.white, room: bar.width - 8 - (kit > 0 ? kit + 10 : 0), low: 0.6)
        for (i, e) in m.ends.enumerated() {
            let cx = bar.minX + 4 + (bar.width - 8) / CGFloat(m.ends.count) * (CGFloat(i) + 0.5)
            p.text(e.label, cx, 57, 12, HudPen.outcomeColors[e.index], .center)
            p.text("\(e.percent)%", cx, 76, 13, HudColor.white, .center, room: 48)
        }
    }

    private func verdict(_ m: HudModel, _ r: CGRect) {
        p.text(m.title, r.minX, r.midY, 17, HudColor.white, room: r.width, low: 0.6)
    }

    private func bans(_ m: HudModel, _ bar: CGRect, _ dock: Bool) {
        let cy = bar.midY
        let s: CGFloat = 22
        p.banned(m, bar.minX + 6, cy - s - 1.5, s, 3, rows: true)
        let x = bar.minX + 6 + 3 * (s + 3) + 8
        if dock {
            let start = columns(others(m), bar, room: bar.maxX - x - 88)
            let named = look.names
            p.text(named ? m.top.name : m.tx("Bester Ban", "Best ban"), x, cy - 9, 15, named ? HudColor.white : HudColor.red, room: start - x - 6)
            p.text(m.top.reason, x, cy + 10, 11.5, HudColor.muted, room: start - x - 6, heavy: false)
        } else {
            let room = bar.maxX - x - 4
            p.text(m.tx("Bester Ban", "Best ban"), x, 20, 14, HudColor.red, room: room)
            p.text(m.top.reason, x, 37, 11.5, HudColor.muted, room: room, heavy: false)
            for (i, a) in m.moves.dropFirst().enumerated() { p.icon(a.key, .square(x + 18 + CGFloat(i) * 42, 71, 36)) }
        }
    }

    private func pick(_ m: HudModel, _ bar: CGRect, _ dock: Bool) {
        let top = m.top
        let cy = bar.midY
        let built = !dock && !m.kits.isEmpty
        let gw: CGFloat = dock ? 78 : built ? 76 : 82
        let mid = bar.minX + gw / 2
        if dock { p.text(top.gain, mid, cy, 34, top.color, .center, room: gw - 8) } else {
            p.text(top.gain, mid, top.chance == nil ? cy : cy - 9, 34, top.color, .center, room: gw - 6)
            if let v = top.chance {
                p.text(m.tx("Sieg", "Win") + " \(Int(p.roll("chance", Double(v)).rounded()))%", mid, cy + 18, 12, HudColor.white, .center, room: gw - 6, heavy: false)
            }
        }
        var cols = others(m)
        if dock, let v = top.chance {
            cols.insert(Col(w: 58) { [p] r in
                p.percent("chance", v, r.midX, r.midY - 9, 17, HudColor.white, .center)
                p.text(m.tx("statt", "from") + " \(m.blue)", r.midX, r.midY + 11, 11, HudColor.muted, .center, room: r.width - 4, heavy: false)
            }, at: 0)
        }
        let start = columns(cols, bar, room: bar.width - gw - (dock ? 92 : 0))
        if dock { p.names(m, CGRect(bar.minX + gw + 2, 0, start - 6, bar.maxY), 14) }
    }

    /// Reply, counter and the next best, the most important first.
    private func others(_ m: HudModel) -> [Col] {
        var cols: [Col] = []
        let foe = m.enemy ? HudColor.blue : HudColor.red
        let gap: CGFloat = 15
        func small(_ key: String, _ label: String, _ color: UInt32) -> Col {
            Col(w: 51) { [p] r in
                p.round(key, r.midX, r.midY - 10, 28, foe)
                p.text(label, r.midX, r.midY + gap + 2, 11, color, .center, room: r.width - 4, heavy: false)
            }
        }
        if let r = m.top.reply { cols.append(small(r, m.tx("danach", "next"), HudColor.muted)) }
        if let k = m.counter { cols.append(small(k, m.tx("Konter", "Counter"), HudColor.red)) }
        let ban = m.mode == .ban
        for a in m.moves.dropFirst() {
            cols.append(Col(w: ban && !look.names ? 46 : 54) { [p, look] r in
                if ban, !look.names { p.icon(a.key, .square(r.midX, r.midY, 36)); return }
                p.pair(a.keys, r.midX, r.midY - 10, 28)
                p.text(ban ? a.name : a.gain, r.midX, r.midY + gap + 2, ban ? 11 : 13, ban ? HudColor.white : a.color, .center, room: r.width - 4)
            })
        }
        return cols
    }

    private func outcomes(_ m: HudModel, _ w: CGFloat) -> [Col] {
        m.ends.map { e in
            Col(w: w) { [p] r in
                p.text(e.label, r.midX, r.midY - 10, 13, HudPen.outcomeColors[e.index], .center)
                p.text("\(e.percent)%", r.midX, r.midY + 10, 14, HudColor.white, .center, room: r.width - 4)
            }
        }
    }

    /// As many columns as fit, right-aligned. Returns where they begin.
    @discardableResult
    private func columns(_ cols: [Col], _ r: CGRect, room: CGFloat) -> CGFloat {
        var shown = cols[...]
        while !shown.isEmpty, shown.reduce(0, { $0 + $1.w }) > room { shown.removeLast() }
        let start = r.maxX - shown.reduce(0) { $0 + $1.w }
        var x = start
        for col in shown {
            p.rule(x, r.minY + 13, r.maxY - 13)
            col.draw(CGRect(x, r.minY, x + col.w, r.maxY))
            x += col.w
        }
        return start
    }

    // MARK: Side rail

    private func rail(_ s: CGSize) {
        let m = raw.shown
        let cx = s.width / 2
        let room = s.width - 16
        if let h = fresh {
            p.icon(h.key, .square(cx, 62, 84), ring: h.team == .blue ? HudColor.blue : HudColor.red)
            var y: CGFloat = 126
            if look.names { p.text(BrawlerCatalog.displayName(for: h.key), cx, y, 19, HudColor.white, .center, room: room); y += 24 }
            let label = h.grade.label(english: m.english)
            let w = p.c.width(label, 15, heavy: true)
            p.grade(h.grade, cx - w / 2 - 2, y, 13)
            p.text(label, cx + 8, y, 15, HudColor.of(h.grade), .center, room: room - 20)
            p.text(SlengineAnalytics.formatPoints(h.delta, english: m.english), cx, y + 28, 30, HudColor.of(h.grade), .center, room: room)
            if let b = h.betterKey {
                p.ruler(206, 8, s.width - 8)
                p.round(b, 28, 234, 32, HudColor.green)
                p.text(m.tx("Besser", "Better"), 52, look.names ? 225 : 234, 11.5, HudColor.muted, room: 80, heavy: false)
                if look.names { p.text(BrawlerCatalog.displayName(for: b), 52, 242, 14, HudColor.white, room: 80) }
            }
            return
        }
        switch m.mode {
        case .wait:
            p.glyph(HudGlyph.scan, cx, 90, 40, m.calculating ? HudColor.green : HudColor.muted)
            p.lines(m.title, cx, 148, 15, room: room, m.calculating ? HudColor.green : HudColor.white, align: .center)
            if let l = m.last {
                p.text(m.tx("Letzter Satz", "Last set") + " " + l.score, cx, 196, 12.5, HudColor.muted, .center, room: room, heavy: false)
                p.text(l.eloText + " Elo", cx, 218, 17, l.elo > 0 ? HudColor.green : l.elo < 0 ? HudColor.red : HudColor.white, .center, room: room)
                if !l.exact { p.text(m.inexactWord, cx, 237, 12, HudColor.muted, .center, room: room, heavy: false) }
            } else if !m.sub.isEmpty { p.lines(m.sub, cx, 202, 11.5, room: room, HudColor.muted, align: .center) }
        case .done:
            p.percent("blue", m.blue, cx, 42, 48, HudColor.blue, .center)
            p.text(m.title, cx, 78, 17, HudColor.white, .center, room: room)
            if m.over, let e = m.ends.first {
                p.ruler(100, 10, s.width - 10)
                p.text(p.label(m, e), cx, 128, 16, HudColor.muted, .center, room: room, heavy: false)
                p.text(p.worth(m, e), cx, 166, 40, HudPen.worthColor(e), .center, room: room, low: 0.5)
                p.text(m.eloNote ?? "Elo", cx, 202, 13, HudColor.muted, .center, room: room, heavy: false)
                return
            }
            if m.plan != nil || !m.team.isEmpty {
                let elo = m.eloKnown, kit = elo ? 0 : p.width(of: m.ownKit, 28), any = !elo && m.anyBuild, foe = m.plan?.avoid
                if elo { p.ends(m, CGRect(4, 90, s.width - 4, 144), 15) } else if any { p.stack(m, CGRect(x: cx - 36, y: 94, width: 76, height: 72)) }
                if kit > 0 {
                    // Beside the own build whom to avoid.
                    p.parts(m.ownKit, foe == nil ? cx - kit / 2 : 14, 118, 28)
                    if let foe {
                        p.avoided(foe, .square(s.width - 30, 112, 26))
                        p.text(m.avoidWord, s.width - 30, 134, 10, HudColor.muted, .center, room: 48, low: 0.6, heavy: false)
                    }
                }
                let top: CGFloat = any ? 170 : elo || kit > 0 ? 147 : 114
                if let plan = m.plan {
                    p.ruler(top, 8, s.width - 8)
                    p.duelList(m, plan, CGRect(10, top, s.width - 9, s.height - 2), most: 34, 14, names: false)
                } else {
                    for (i, e) in m.ends.enumerated() {
                        let y = top + 12 + CGFloat(i) * (any ? 20 : 25)
                        p.text(e.label, 14, y, 14, HudPen.outcomeColors[e.index])
                        p.text(p.worth(m, e), s.width - 14, y, 14, HudPen.worthColor(e), .right)
                    }
                }
                return
            }
            if let n = m.eloNote { p.text(n, cx, 98, 12.5, HudColor.muted, .center, room: room, heavy: false) }
            for (i, e) in m.ends.enumerated() {
                let y = 132 + CGFloat(i) * 34
                p.ruler(y - 17, 10, s.width - 10)
                p.text(e.label, 14, y, 16, HudPen.outcomeColors[e.index])
                p.text(p.worth(m, e), s.width - 14, y, 16, HudPen.worthColor(e), .right)
            }
        case .ban, .pick:
            let top = m.top
            let keys = top.keys
            let ban = m.mode == .ban
            let size: CGFloat = keys.count > 1 ? 60 : 76
            for (i, k) in keys.enumerated() {
                let x = cx + (CGFloat(i) - CGFloat(keys.count - 1) / 2) * (size + 4)
                if !p.figure(k, CGRect(x - size / 2 - 3, 25, x + size / 2 + 3, 103), ground: true) { p.icon(k, .square(x, keys.count > 1 ? 58 : 60, size)) }
            }
            p.tag(m, 6, 6, room: s.width - 60)
            if let v = top.chance { p.percent("chance", v, s.width - 7, 13, 14, HudColor.white, .right) } else if ban { p.text(m.sub, s.width - 7, 13, 14, HudColor.white, .right) }
            let kits = keys.map(m.kit)
            if look.names, keys.count == 1 {
                p.called(top.name, kits[0], cx, 116, 17, 19, HudColor.white, .center, room: room, low: 0.6)
                p.text(top.reason, cx, 135, 12, top.chance == nil && !ban ? top.color : HudColor.muted, .center, room: room, heavy: false)
            } else if keys.count > 1, !kits[0].isEmpty || !kits[1].isEmpty {
                for (i, k) in kits.enumerated() {
                    let x = cx + (CGFloat(i) - 0.5) * 64
                    if look.names { p.text(top.names[i], x, 113, 12, HudColor.white, .center, room: 60, low: 0.6) }
                    p.parts(k, x - p.width(of: k, 20) / 2, look.names ? 133 : 122, 20)
                }
            } else if !look.names, let kit = kits.first, !kit.isEmpty {
                p.parts(kit, cx - p.width(of: kit, 22) / 2, 116, 22)
                p.text(top.reason, cx, 136, 12, HudColor.muted, .center, room: room, heavy: false)
            } else if look.names {
                p.text(top.names.joined(separator: " + "), cx, 116, 17, HudColor.white, .center, room: room, low: 0.6)
                p.text(top.reason, cx, 135, 12, top.chance == nil && !ban ? top.color : HudColor.muted, .center, room: room, heavy: false)
            } else {
                p.lines(ban ? m.tx("Bester Ban", "Best ban") : top.reason, cx, 125, 14, room: room, HudColor.white, limit: 2, align: .center)
            }
            if ban {
                p.banned(m, cx - 33, 150, 20, 3, rows: true)
                p.ruler(202, 8, s.width - 8)
                let list = m.moves.dropFirst()
                for (i, a) in list.enumerated() {
                    let x = cx + (CGFloat(i) - CGFloat(list.count - 1) / 2) * 62
                    p.icon(a.key, .square(x, look.names ? 223 : 232, look.names ? 32 : 44))
                    if look.names { p.text(a.name, x, 249, 11.5, HudColor.white, .center, room: 58) }
                }
                return
            }
            p.text(top.gain, cx, 168, 44, top.color, .center, room: room)
            p.ruler(196, 8, s.width - 8)
            let foe = m.enemy ? HudColor.blue : HudColor.red
            var cells: [(CGFloat) -> Void] = []
            func cell(_ key: String, _ label: String, _ color: UInt32) {
                cells.append { [p] x in p.round(key, x, 220, 32, foe); p.text(label, x, 248, 11, color, .center, room: 42, heavy: false) }
            }
            if let r = top.reply { cell(r, m.tx("danach", "next"), HudColor.muted) }
            if let k = m.counter { cell(k, m.tx("Konter", "Counter"), HudColor.red) }
            for a in m.moves.dropFirst() { cells.append { [p] x in p.pair(a.keys, x, 220, a.partner == nil ? 32 : 25); p.text(a.gain, x, 248, 13, a.color, .center, room: 42) } }
            let n = min(3, cells.count)
            for i in 0..<n { cells[i](8 + room * (CGFloat(i) + 0.5) / CGFloat(n)) }
        }
    }

}

import Foundation
#if canImport(CoreGraphics)
import CoreGraphics
#endif

/// Cards: the better a suggestion, the bigger its card. Which of the three views is shown is chosen in the app.
extension HudStyles {
    func cards(_ s: CGSize) {
        let m = raw
        if m.mode == .wait {
            p.glyph(HudGlyph.scan, 130, 74, 38, m.calculating ? HudColor.green : HudColor.muted)
            p.text(m.title, 130, 118, 16, m.calculating ? HudColor.green : HudColor.white, .center, room: 236)
            if !m.sub.isEmpty { p.lines(m.sub, 130, 146, 12, room: 236, HudColor.muted, limit: 2, align: .center) }
            return
        }
        switch (look.card, m.mode) {
        case (2, _): duels(m)
        case (0, .done): result(m)
        case (_, .done): course(m, CGRect(14, 40, 246, 176))
        case (1, .pick): tree(m)
        default: hand(m)
        }
        if let h = fresh {
            // Slides in from below, over the feet of the cards.
            let r = CGRect(5, 144, 255, 195).offsetBy(dx: 0, dy: (1 - enter) * 60)
            p.box(r.insetBy(dx: -5, dy: -5), 16, HudColor.bg)
            p.box(r, 12, HudColor.el, border: HudColor.line)
            p.message(m, h, r, icon: true)
        }
    }

    private func hand(_ m: HudModel) {
        let ban = m.mode == .ban
        // The more a suggestion loses, the smaller its card.
        func value(_ v: HudMove) -> Double { Double(v.gain.dropFirst().replacingOccurrences(of: ",", with: ".")) ?? 0 }
        let xs: [CGFloat] = [8, 88, 196], most: [CGFloat] = [1, 0.9, 0.56], least: [CGFloat] = [1, 0.72, 0.5]
        var now: [(key: String, card: HudMotion.Card)] = []
        for i in m.moves.indices.prefix(3) {
            let v = m.moves[i]
            let q = i == 0 ? 1 : ban ? [1, 0.84, 0.54][i] : min(most[i], max(least[i], most[i] - CGFloat(value(v)) * 0.035))
            let w = 108 * q, h = 180 * q
            let x = i == 1 ? max(xs[1], 190 - w) : xs[i]
            let size: CGFloat = ban ? (i == 0 ? 18 : 13) : [25, 20, 14][i]
            let mid = i == 0 ? (v.reply == nil || ban ? w / 2 : 31) : i == 1 ? (ban ? w / 2 + 9 : w - 8 - min(p.c.width(v.gain, size, heavy: true), w - 10) / 2) : w / 2
            let room = i == 0 ? (v.reply == nil || ban ? w - (ban ? 8 : 10) : 56) : ban ? w - (i == 1 ? 26 : 8) : w - 10
            // Alone or with a partner: the same brawler keeps its card.
            let single = BrawlerCatalog.canonicalKey(v.key)
            let key = now.contains { $0.key == single } ? v.keys.joined(separator: "+") + "\(i)" : single
            now.append((key, .init(move: v, rank: i, at: [x, 192 - h, w, h, i == 1 ? 4 : 0, i == 0 ? 1 : 0, i == 0 ? 36 : h * 0.2, size, mid, room].map(Double.init))))
        }
        if let motion = p.motion {
            let gone = motion.cards.filter { old in !now.contains { $0.key == old.key } }
            motion.cards = [:]
            for (key, old) in gone.sorted(by: { $0.key < $1.key }) {
                var out = old.at
                out[1] = max(out[1], 210)
                let at = motion.glide("card " + key, out)
                guard motion.onTheWay("card " + key) else { continue }
                motion.cards[key] = .init(move: old.move, rank: old.rank, at: out)
                card(at, old.move, old.rank, m)
            }
        }
        for (key, new) in now.reversed() {
            var enter = new.at
            enter[1] += 8
            let at = p.motion?.glide("card " + key, new.at, from: enter) ?? new.at
            if let motion = p.motion, !motion.off { motion.cards[key] = new }
            card(at, new.move, new.rank, m)
        }
        if ban { p.banned(m, 193, 9, 18, 2.5, rows: true); return }
        p.tag(m, 12, 16)
        if let hover = m.hover, let g = m.hoverGrade {
            p.grade(g, 246, 24, 14)
            p.text(hover.gain, 236, 24, 17, hover.color, .right)
            if look.names { p.text(hover.name, 252, 44, 11.5, HudColor.white, .right, room: 60) }
        } else if let v = m.top.chance {
            p.percent("chance", v, 252, 24, 26, m.enemy ? HudColor.red : HudColor.green, .right)
            p.text(m.tx("statt", "from") + " \(m.blue)", 252, 45, 11.5, HudColor.muted, .right, room: 60, heavy: false)
        }
    }

    /// `g`: x, y, width, height, tilt, 1 = first card (light foot, with name), height of the foot, size, middle and room of the number.
    private func card(_ g: [Double], _ v: HudMove, _ rank: Int, _ m: HudModel) {
        let g = g.map { CGFloat($0) }
        let r = CGRect(x: g[0], y: g[1], width: g[2], height: g[3])
        let ban = m.mode == .ban
        let first = rank == 0, lead = g[5], foot = g[6]
        let light = ban ? m.tagColor : HudColor.white
        let ground = lead <= 0 ? HudColor.el : lead >= 1 ? light : HudColor.mix(HudColor.el, light, Double(lead))
        let c = p.c
        c.save()
        if g[4] != 0 { c.rotate(g[4], around: CGPoint(x: r.midX, y: r.maxY)) }
        p.box(r.insetBy(dx: -2, dy: -2), 13, HudColor.bg)
        c.save()
        c.clip(.round(r, 12))
        p.rect(r, ground)
        let ph = (r.height - foot) / CGFloat(v.keys.count)
        for (j, k) in v.keys.enumerated() {
            let last = j == v.keys.count - 1
            let f = CGRect(r.minX, r.minY + CGFloat(j) * ph, r.maxX, r.minY + CGFloat(j + 1) * ph - (last ? 0 : 1.5))
            let key = BrawlerCatalog.canonicalKey(k)
            c.save()
            c.clip(.round(f, 0))
            if look.figures, c.has(.figure(key)), let size = FigureCatalog.of(key) {
                p.rect(f, look.mix || look.colors ? c.tint(key) : HudColor.el)
                // As large as the card allows, the feet may be cut in a card for two.
                let z = v.keys.count > 1 ? f.width * 1.1 / size.width : min((f.height - 8) / size.height, f.width * 1.25 / size.width)
                let top = v.keys.count > 1 ? f.minY + 5 : f.maxY - size.height * z
                c.draw(.figure(key), in: CGRect(x: f.midX - size.width * z / 2, y: top, width: size.width * z, height: size.height * z), alpha: 1)
            } else {
                p.picture(k, f, focus: 0.32)
            }
            c.restore()
            let kit = first ? m.kit(k) : []
            if first, look.names || !kit.isEmpty {
                let name = look.names ? v.names[j] : "", s: CGFloat = 15
                let kw = kit.isEmpty ? 0 : p.width(of: kit, s) + (name.isEmpty ? 0 : 4)
                let nw = min((name.isEmpty ? 0 : c.width(name, 12, heavy: true)) + kw, r.width - 14) + 12
                c.save()
                c.clip(.round(f, 0))
                // Comes up from below while the card becomes the first one.
                let below = 20 * (1 - lead)
                p.box(CGRect(f.minX - 8, f.maxY - 18 + below, f.minX + nw, f.maxY + 8 + below), 7, HudColor.bg)
                p.called(name, kit, f.minX + 5, f.maxY - 8.5 + below, 12, s, HudColor.white, room: r.width - 14)
                c.restore()
            }
        }
        c.restore()
        let fy = r.maxY - foot / 2
        let ink = lead <= 0 ? HudColor.white : lead >= 1 ? HudColor.ink : HudColor.mix(HudColor.white, HudColor.ink, Double(lead))
        let word = !ban ? v.gain : first ? m.tag : look.names ? v.name : "\(rank + 1)"
        p.text(word, r.minX + g[8], fy, g[7], ink, .center, room: g[9], low: ban && !first ? 0.6 : 0.72)
        if !ban, first, let reply = v.reply {
            p.glyph("M4 12H19M13 6L19 12L13 18", r.minX + 67, fy, 13, ink)
            p.round(reply, r.maxX - 19, fy, 28, m.enemy ? HudColor.blue : HudColor.red)
        }
        c.restore()
    }

    /// Suggestion, reply of the other team, chance; thicker = better.
    private func tree(_ m: HudModel) {
        let n = min(3, m.moves.count)
        let ys: [CGFloat] = n == 3 ? [40, 104, 158] : n == 2 ? [60, 135] : [96]
        let y0 = ys[n == 3 ? 1 : 0] + (n == 2 ? 37 : 0)
        let own = m.enemy ? HudColor.red : HudColor.blue, foe = m.enemy ? HudColor.blue : HudColor.red
        let duo = m.top.partner != nil
        let sizes: [CGFloat] = duo ? [48, 38, 32] : [58, 46, 38]
        func line(_ a: CGPoint, _ b: CGPoint, _ color: UInt32, _ w: CGFloat) { p.c.stroke(.poly([a, b], closed: false), color, w, dash: [], round: false) }
        for i in (0..<n).reversed() {
            let v = m.moves[i], y = ys[i], g = sizes[i], d: CGFloat = [7, 4.5, 2][i]
            let end = 60 + g + CGFloat(v.keys.count - 1) * (g - 6)
            p.c.stroke(.curve(CGPoint(x: 44, y: y0), CGPoint(x: 62, y: y0), CGPoint(x: 46, y: y), CGPoint(x: 72, y: y)), own, d, dash: [], round: false)
            line(CGPoint(x: end - 2, y: y), CGPoint(x: 160, y: y), v.reply == nil ? HudColor.white : foe, d)
            line(CGPoint(x: 160, y: y), CGPoint(x: [188, 197, 205][i], y: y), HudColor.white, d)
            for (j, k) in v.keys.enumerated() { p.icon(k, CGRect(x: 60 + CGFloat(j) * (g - 6), y: y - g / 2, width: g, height: g), radius: 9, ring: own) }
            if let r = v.reply { p.round(r, 160, y, [36, 30, 26][i], foe) }
            let chance = v.chance ?? m.blue
            p.text("\(i == 0 ? Int(p.roll("chance", Double(chance)).rounded()) : chance)%", 254, y, [25, 21, 18][i], i == 0 ? (m.enemy ? HudColor.red : HudColor.green) : HudColor.white, .right)
        }
        let now = CGRect(6, y0 - 19, 48, y0 + 19)
        p.box(now, 10, HudColor.el, border: HudColor.line)
        p.percent("blue", m.blue, now.midX, y0, 15, HudColor.white, .center)
        p.text(m.title, 10, 188, 12, m.tagColor, room: 150)
    }

    /// Every pick against every pick: the arrow points at the one who loses. Open places show the suggestion, pale.
    private func duels(_ m: HudModel) {
        let xs: [CGFloat] = [96, 160, 224], ys: [CGFloat] = [76, 122, 168]
        p.percent("chance", m.moves.first?.chance ?? m.blue, 8, 28, 24, m.enemy ? HudColor.red : m.mode == .done ? HudColor.blue : HudColor.green)
        for y: CGFloat in [53.5, 99.5, 145.5] { p.ruler(y, 8, 254) }
        for x: CGFloat in [64, 128, 192] { p.rule(x, 53, 192) }
        let planned = m.mode == .pick ? m.top.keys : []
        func slot(_ list: [String], _ active: Bool, _ i: Int, _ cx: CGFloat, _ cy: CGFloat, _ color: UInt32) {
            let r = CGRect.square(cx, cy, 40)
            if i < list.count { p.icon(list[i], r, radius: 9, ring: color); return }
            let next = i - list.count
            if active, next < planned.count { p.icon(planned[next], r, radius: 9, alpha: 0.5) } else { p.box(r, 9, HudColor.el) }
            p.c.stroke(.round(r, 9), active && next < planned.count ? color : HudColor.line, 1.6, dash: [4, 3], round: false)
        }
        for i in 0..<3 {
            slot(m.bluePicks, !m.enemy, i, 36, ys[i], HudColor.blue)
            slot(m.redPicks, m.enemy, i, xs[i], 28, HudColor.red)
        }
        let most = max(3, m.duels.map { abs($0.points) }.max() ?? 3)
        func same(_ a: String, _ b: String) -> Bool { BrawlerCatalog.canonicalKey(a) == BrawlerCatalog.canonicalKey(b) }
        for (i, own) in m.bluePicks.prefix(3).enumerated() {
            for (j, foe) in m.redPicks.prefix(3).enumerated() {
                guard let v = m.duels.first(where: { same($0.own, own) && same($0.enemy, foe) })?.points else { continue }
                let q = CGFloat((abs(v) / most).squareRoot())
                let x = xs[j], y = ys[i], a = 12 + 7 * q, w = 15 + 11 * q
                let even = abs(v) < 0.05
                func pt(_ dx: CGFloat, _ dy: CGFloat) -> CGPoint { CGPoint(x: x + dx, y: y + dy) }
                if even { p.box(CGRect(x - w, y - a, x + w, y + a), 4, HudColor.el) } else if v > 0 {
                    p.c.fill(.poly([pt(-w, a), pt(-w, -a + 8), pt(0, -a - 1), pt(w, -a + 8), pt(w, a)], closed: true), HudColor.blue)
                } else {
                    p.c.fill(.poly([pt(w, -a), pt(-w + 8, -a), pt(-w - 1, 0), pt(-w + 8, a), pt(w, a)], closed: true), HudColor.red)
                }
                p.text(String(SlengineAnalytics.formatPoints(abs(v) / 100, english: m.english).dropFirst()), x + (v < 0 ? 3 : 0), y + (v > 0 ? 2.5 : 0), 11 + 3 * q, even ? HudColor.white : HudColor.ink, .center)
            }
        }
    }

    private func result(_ m: HudModel) {
        let v = p.roll("blue", Double(m.blue))
        if m.plan != nil || !m.team.isEmpty {
            p.text("\(Int(v.rounded()))%", 14, 24, 30, HudColor.blue)
            p.text("\(100 - Int(v.rounded()))%", 247, 24, 30, HudColor.red, .right)
            p.text(m.title, 130, m.eloNote == nil ? 24 : 17, 14, HudColor.white, .center, room: 90, low: 0.6)
            if let e = m.eloNote { p.text(e, 130, 34, 11, HudColor.muted, .center, room: 90, heavy: false) }
            if !m.team.isEmpty {
                strip(m, 66)
                p.ruler(87, 14, 246)
                for (b, at) in zip(m.team, p.shares(m.team, 89, m.plan == nil ? 195 : 169)) { p.teamRow(m, b, CGRect(x: 14, y: at.at, width: 232, height: at.size), at.size - 2, at.size > 30 ? 15 : 14, names: look.names) }
                if let plan = m.plan { p.ruler(170, 14, 246); p.planShort(m, plan, CGRect(x: 14, y: 172, width: 232, height: 26), 21, 12) }
                return
            }
            if let own = m.own, !m.ownKit.isEmpty, !m.eloKnown {
                let kit = p.width(of: m.ownKit, 27)
                p.icon(own, CGRect(x: 14, y: 50, width: 30, height: 30))
                if look.names { p.text(BrawlerCatalog.displayName(for: own), 51, 65, 14, HudColor.white, room: 246 - kit - 8 - 51) }
                p.parts(m.ownKit, 246 - kit, 65, 27)
            } else {
                strip(m, 66)
            }
            p.ruler(87, 14, 246)
            if let plan = m.plan {
                let built = !m.ownKit.isEmpty && !m.eloKnown, n = CGFloat(plan.rows.count)
                let h = min(built ? 36 : 48, 106 / n)
                if built, n < 3 { strip(m, 143 + 18 * n) }
                for (i, row) in plan.rows.enumerated() { p.planLine(m, row, CGRect(x: 14, y: 89 + CGFloat(i) * h, width: 232, height: h), wordW: 58, h - 6, 14) }
            } else {
                for (i, e) in m.ends.enumerated() {
                    let y = 103 + CGFloat(i) * 24
                    p.text(e.label, 14, y, 13, HudPen.outcomeColors[e.index])
                    p.text("\(e.percent)%", 246, y, 13, HudColor.white, .right)
                }
            }
            return
        }
        p.text("\(Int(v.rounded()))%", 14, 36, 42, HudColor.blue)
        p.text("\(100 - Int(v.rounded()))%", 247, 36, 42, HudColor.red, .right)
        p.text(m.title, 14, 73, 17, HudColor.white, room: 140)
        if let e = m.eloNote { p.text(e, 247, 73, 12, HudColor.muted, .right, room: 88, heavy: false) }
        let most = max(1, m.ends.map(\.percent).max() ?? 1), long: CGFloat = m.ends.contains { $0.elo != nil } ? 118 : 156
        for (i, e) in m.ends.enumerated() {
            let y = 100 + CGFloat(i) * 24
            let w = max(4, long * CGFloat(e.percent) / CGFloat(most) * p.rise("outcomes", i))
            p.text(e.label, 14, y, 13, HudColor.white)
            p.box(CGRect(x: 42, y: y - 8, width: w, height: 16), 3, HudPen.outcomeColors[e.index])
            p.text("\(e.percent)%", 50 + w, y, 13, HudColor.white)
            if let v = e.eloText { p.text(v, 246, y, 14, HudPen.worthColor(e), .right, room: 44) }
        }
    }

    /// How the set can end, side by side.
    private func strip(_ m: HudModel, _ y: CGFloat) {
        for (i, e) in m.ends.enumerated() {
            let x = 14 + 232 / CGFloat(m.ends.count) * (CGFloat(i) + 0.5)
            p.text(e.label, x, y - 8, 12, HudPen.outcomeColors[e.index], .center)
            p.text(HudPen.worth(e), x, y + 8, e.elo == nil ? 12 : 14, HudPen.worthColor(e), .center)
        }
    }

    private func course(_ m: HudModel, _ r: CGRect) {
        p.text(m.tx("Chance auf dieser Map", "Chance on this map"), 14, 20, 13, HudColor.white, room: 232)
        guard !m.course.isEmpty else { return }
        let bottom = r.maxY - 6
        steps(m, CGRect(r.minX, r.minY + 22, r.maxX, bottom - 26))
        for (i, h) in m.course.enumerated() { p.icon(h.key, .square(r.minX + (CGFloat(i) + 0.5) * r.width / CGFloat(m.course.count), bottom + 4, 26)) }
    }

    /// Chance of Blue after every pick as steps in the colour of the team that picked.
    func steps(_ m: HudModel, _ r: CGRect) {
        let values = m.course.map { Int(($0.chance * 100).rounded()) }
        let low = min(50, values.min() ?? 50), span = max(12, max(50, values.max() ?? 50) - low)
        let dx = r.width / CGFloat(max(1, values.count))
        func y(_ v: Int) -> CGFloat { r.maxY - r.height * CGFloat(v - low) / CGFloat(span) }
        p.c.stroke(.poly([CGPoint(x: r.minX, y: y(50)), CGPoint(x: r.maxX, y: y(50))], closed: false), HudColor.line, 1, dash: [3, 3], round: false)
        // In the finished draft the course draws itself from the first pick to the last.
        let up = m.mode == .done ? p.rise("course") : 1
        p.c.save()
        if up < 1 { p.c.clip(.round(CGRect(r.minX - 4, r.minY - 30, r.minX - 4 + (r.width + 8) * up, r.maxY + 30), 0)) }
        defer { p.c.restore() }
        var last = 50
        for (i, v) in values.enumerated() {
            let x = r.minX + CGFloat(i) * dx
            let color = m.course[i].team == TeamColor.blue.rawValue ? HudColor.blue : HudColor.red
            p.c.stroke(.poly([CGPoint(x: x, y: y(last)), CGPoint(x: x, y: y(v)), CGPoint(x: x + dx, y: y(v))], closed: false), color, 3, dash: [], round: true)
            p.text("\(v)", x + dx / 2, y(v) + (v < last ? 11 : -11), 12, HudColor.white, .center)
            last = v
        }
    }
}

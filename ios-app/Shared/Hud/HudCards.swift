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
            if let l = m.last { p.below(l, m, 130, 144, 13, .center, room: 236) } else if !m.sub.isEmpty { p.lines(m.sub, 130, 146, 12, room: 236, HudColor.muted, limit: 2, align: .center) }
            return
        }
        switch (look.card, m.mode) {
        case (_, .done) where m.over: result(m)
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
        // Two brawlers stand side by side, so that both can be seen as a whole. The others then wait in a column.
        let duo = !ban && m.moves.first?.partner != nil, own = duo
        // The more a suggestion loses, the smaller its card.
        func value(_ v: HudMove) -> Double { Double(v.gain.dropFirst().replacingOccurrences(of: ",", with: ".")) ?? 0 }
        let xs: [CGFloat] = [8, 121, 201], most: [CGFloat] = [1, 0.7, 0.48], least: [CGFloat] = [1, 0.58, 0.42]
        var now: [(key: String, card: HudMotion.Card)] = []
        for i in m.moves.indices.prefix(3) {
            let v = m.moves[i]
            let q = i == 0 ? 1 : ban ? most[i] : min(most[i], max(least[i], most[i] - CGFloat(value(v)) * 0.035))
            let w = 108 * q, h = 180 * q
            let x = xs[i]
            let size: CGFloat = ban ? (i == 0 ? 18 : 13) : [25, 19, 14][i]
            let mid = i == 0 ? (v.reply == nil || ban ? w / 2 : 31) : w / 2
            let room = i == 0 ? (v.reply == nil || ban ? w - (ban ? 8 : 10) : 56) : w - 8
            // Alone or with a partner: the same brawler keeps its card.
            let single = BrawlerCatalog.canonicalKey(v.key)
            let key = now.contains { $0.key == single } ? v.keys.joined(separator: "+") + "\(i)" : single
            if look.trading {
                // Fanned out, the best one in front.
                let q = v.partner != nil
                let at: [Double] = i == 0 ? [8, 8, duo ? 176 : 122, 184, 0]
                    : duo ? (i == 1 ? (q ? [181, 129, 66, 61, 3.5] : [181, 128, 40, 62, 3.5]) : q ? [180, 68, 64, 59, 7] : [180, 67, 38, 60, 7])
                    : i == 1 ? (q ? [116, 119, 76, 70.4, 4] : [116, 73, 74, 114.2, 4]) : q ? [181, 130, 62, 57.4, 9] : [180, 94, 62, 95.7, 9]
                now.append((key, .init(move: v, rank: i, at: at + [i == 0 ? 1 : 0, 0, 0, 0, 0])))
                continue
            }
            if own {
                let r = i == 0 ? CGRect(8, 8, duo ? 176 : 122, 192) : duo ? CGRect(184, i == 1 ? 60 : 129, 252, i == 1 ? 123 : 192) : CGRect(i == 1 ? 134 : 195, 104, i == 1 ? 191 : 252, 192)
                let full = i == 0 ? (v.reply == nil || ban ? r.width / 2 : r.width / 2 - 28) : r.width / 2
                now.append((key, .init(move: v, rank: i, at: [r.minX, r.minY, r.width, r.height, 0, i == 0 ? 1 : 0, i == 0 ? 38 : duo ? 20 : 26, i == 0 ? 27 : 14, full, i == 0 ? (v.reply == nil || ban ? r.width - 12 : r.width - 62) : r.width - 6].map(Double.init))))
                continue
            }
            now.append((key, .init(move: v, rank: i, at: [x, 192 - h, w, h, 0, i == 0 ? 1 : 0, i == 0 ? 36 : h * 0.2, size, mid, room].map(Double.init))))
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
        p.tag(m, look.trading ? 14 : 12, look.trading ? 14 : 16)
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
        if look.trading {
            p.c.save()
            if g[4] != 0 { p.c.rotate(g[4], around: CGPoint(x: r.midX, y: r.maxY)) }
            trade(r, v, rank, m)
            p.c.restore()
            return
        }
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
        let pw = r.width / CGFloat(v.keys.count), duo = v.keys.count > 1
        for (j, k) in v.keys.enumerated() {
            let last = j == v.keys.count - 1
            let f = CGRect(r.minX + CGFloat(j) * pw, r.minY, r.minX + CGFloat(j + 1) * pw - (last ? 0 : 1.5), r.maxY - foot)
            let key = BrawlerCatalog.canonicalKey(k)
            c.save()
            c.clip(.round(f, 0))
            let kit = first ? m.kit(k) : []
            let shelf: CGFloat = first && duo && (!kit.isEmpty || !v.reason.isEmpty) ? 30 : 0, line: CGFloat = first && duo && look.names ? 19 : 0
            let art = CGRect(f.minX, f.minY, f.maxX, f.maxY - shelf - line)
            if !stands(key, art, look.mix || look.colors ? c.tint(key) : HudColor.el) { p.picture(k, art, focus: 0.32) }
            c.restore()
            if first, duo {
                // Under each of them its name and its build, in the other team's turn the reason for both.
                p.rect(CGRect(f.minX, art.maxY, f.maxX, f.maxY), HudColor.bg)
                if line > 0 { p.text(v.names[j], f.midX, art.maxY + line / 2 + 1, 13, HudColor.white, .center, room: f.width - 8, low: 0.6) }
                if !kit.isEmpty { p.parts(kit, f.midX - p.width(of: kit, 25) / 2, f.maxY - shelf / 2, 25) }
                else if shelf > 0, last { p.text(v.reason, r.midX, f.maxY - shelf / 2, 12, HudColor.muted, .center, room: r.width - 12, low: 0.75, heavy: false) }
            } else if first, look.names || !kit.isEmpty {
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
        if duo, first { plus(r.minX + pw - 0.75, r.minY + 46) }
        let fy = r.maxY - foot / 2
        let ink = lead <= 0 ? HudColor.white : lead >= 1 ? HudColor.ink : HudColor.mix(HudColor.white, HudColor.ink, Double(lead))
        let word = !ban ? v.gain : first ? m.tag : look.names ? v.name : "\(rank + 1)"
        p.text(word, r.minX + g[8], fy, g[7], ink, .center, room: g[9], low: ban && !first ? 0.6 : 0.72)
        if !ban, first, let reply = v.reply {
            p.glyph("M4 12H19M13 6L19 12L13 18", r.maxX - 41, fy, 13, ink)
            p.round(reply, r.maxX - 19, fy, 28, m.enemy ? HudColor.blue : HudColor.red)
        }
        c.restore()
    }

    private func canStand(_ key: String, _ width: CGFloat) -> Bool { look.figures && width >= 40 && p.c.has(.figure(key)) && FigureCatalog.of(key) != nil }

    /// The full figure on the lower edge of `f`, never cut at the head. False without its picture and where it would be too small.
    private func stands(_ key: String, _ f: CGRect, _ ground: UInt32?) -> Bool {
        guard canStand(key, f.width), let size = FigureCatalog.of(key) else { return false }
        if let ground { p.rect(f, ground) }
        let z = min((f.height - 8) / size.height, f.width * 1.25 / size.width)
        p.c.draw(.figure(key), in: CGRect(x: f.midX - size.width * z / 2, y: f.maxY - size.height * z, width: size.width * z, height: size.height * z), alpha: 1)
        return true
    }

    private func plus(_ x: CGFloat, _ y: CGFloat) {
        p.box(.square(x, y, 20), 10, HudColor.bg)
        p.text("+", x, y - 0.5, 16, HudColor.white, .center)
    }

    private static let glass: UInt32 = 0xFF060608

    /// A trading card: black glass, behind it the class of the brawler, before it the figure. How good the pick is shows
    /// in the material (`CardLevel`): engraved smoked glass, splinters of foil, a gemstone, gold in splinters.
    /// It turns with the phone; the light on class, figure and edge wanders with it.
    private func trade(_ r: CGRect, _ v: HudMove, _ rank: Int, _ m: HudModel) {
        let c = p.c, big = rank == 0, two = v.keys.count > 1, ban = m.mode == .ban
        let kind: CardArt.Kind = big ? (two ? .big_duo : .big) : two ? .small_duo : .small
        let w = kind.size.width, h = kind.size.height, keys = v.keys.map(BrawlerCatalog.canonicalKey)
        let level = ban ? CardLevel.solid : CardLevel.of(gain: v.gain) ?? .solid, bare = !ban && !look.score, hz = kind.horizon(bare: bare)
        let swing = p.motion?.swing("card " + keys.joined()) ?? 0
        let sway = p.motion?.sway(rank) ?? (x: 0, y: 0, turn: 0, lift: 0)
        let x = CGFloat(min(1, max(-1, (p.motion?.tilt.x ?? 0) + swing + sway.x))), y = CGFloat(min(1, max(-1, (p.motion?.tilt.y ?? 0) + swing * 0.35 + sway.y)))
        c.save()
        if sway.turn != 0 {
            c.rotate(CGFloat(sway.turn), around: CGPoint(x: r.midX, y: r.midY))
            c.slant(1, 0, 0, 1 + CGFloat(sway.lift) * 0.006, around: CGPoint(x: r.midX, y: r.maxY))
        }
        // From here on in the measures of the card.
        c.slant(r.width / w, 0, 0, r.height / h, around: r.origin)
        func box(_ x0: CGFloat, _ y0: CGFloat, _ x1: CGFloat, _ y1: CGFloat) -> CGRect { CGRect(x: r.minX + x0, y: r.minY + y0, width: x1 - x0, height: y1 - y0) }
        let whole = box(0, 0, w, h)
        if x != 0 || y != 0 { c.slant(1 - abs(x) * 0.06, x * 0.06, -y * 0.045, 1 - abs(y) * 0.035, around: CGPoint(x: whole.midX, y: whole.midY)) }
        // The thickness of the glass: its back lies a little deeper.
        let thick: CGFloat = big ? 6 : 3.2, bx = -x * thick * 0.5, by = 0.9 * kind.e - y * thick * 0.42
        p.box(whole.insetBy(dx: -2, dy: -2), kind.radius + 2, HudColor.bg)
        for k in [1, 0.67, 0.33] as [CGFloat] { p.box(whole.offsetBy(dx: bx * k, dy: by * k), kind.radius, 0xFF0D0D10) }
        let tints = keys.map(c.tint)
        c.stroke(.round(whole.offsetBy(dx: bx, dy: by).insetBy(dx: 0.22, dy: 0.22), kind.radius), CardArt.rim(tints[tints.count - 1]), 0.5, dash: [], round: false)
        c.save()
        c.clip(.round(whole, kind.radius))
        p.rect(whole, Self.glass)
        if level == .weak {
            c.shade(.round(whole, 0), from: whole.origin, to: CGPoint(x: r.minX + w * 0.35, y: whole.maxY), [0xFF34363C, 0xFF25272C, 0xFF191A1E], .normal)
            p.rect(box(0, hz, w, h), 0x570C0C0F)
        }
        let turn = min(1, max(0, (x * 0.62 + y * 0.38 + 1) / 2))
        // Two neighbouring pictures of the light, one over the other.
        func lit(_ sheet: CardArt.Sheet, _ at: CGRect, _ strong: CGFloat, _ mix: HudMix) {
            if level == .weak {
                let lamp = min(1, max(0, 0.5 - x * 0.35 - y * 0.35))
                c.draw(.foil(sheet, small: !big, 0), in: at, alpha: 0.16 + 0.5 * lamp)
                c.draw(.foil(sheet, small: !big, 1), in: at, alpha: 0.16 + 0.5 * (1 - lamp))
                return
            }
            let s = turn * (CGFloat(sheet.frames) - 1.001), n = Int(s)
            c.draw(.foil(sheet, small: !big, n), in: at, alpha: strong, mix: mix)
            c.draw(.foil(sheet, small: !big, n + 1), in: at, alpha: strong * (s - CGFloat(n)), mix: mix)
        }
        func halves(_ draw: (Int) -> Void) {
            for i in keys.indices {
                c.save()
                if two { c.clip(.round(i == 0 ? box(0, 0, w / 2, h) : box(w / 2, 0, w, h), 0)) }
                draw(i)
                c.restore()
            }
        }
        let grow = hz / kind.horizon
        func classes(_ strong: CGFloat, _ mix: HudMix) {
            halves { i in
                guard let role = BrawlerCatalog.info(for: keys[i])?.role else { return }
                let at = kind.symbols[i], size = CardArt.sheet / 150 * at.size * (1 + (grow - 1) * 0.5)
                lit(CardArt.Sheet(role: role, level: level, tint: tints[i]), .square(r.minX + at.x - x * 4.5 * kind.e, r.minY + at.y * grow - y * 3.4 * kind.e, size), strong, mix)
            }
        }
        // Over the whole card, so large that nothing shows beside it when the card turns.
        func splinters(_ strong: CGFloat, _ mix: HudMix) {
            let share = w / CGFloat(keys.count)
            halves { i in lit(.splinters(tints[i]), .square(r.minX + share * (CGFloat(i) + 0.5) - x * 4.5 * kind.e, r.minY + hz / 2 - y * 3.4 * kind.e, max(share, hz) + 10), strong, mix) }
        }
        func middle(_ from: CGFloat, _ to: CGFloat, _ dark: Double) {
            let d = box(w * 0.34, from, w * 0.66, to)
            c.shade(.round(d, 0), from: d.origin, to: CGPoint(x: d.maxX, y: d.minY), [HudColor.alpha(Self.glass, 0), HudColor.alpha(Self.glass, dark), HudColor.alpha(Self.glass, 0)], .normal)
        }
        c.save()
        c.clip(.round(box(0, 0, w, hz), 0))
        if level == .top { splinters(1, .normal) }
        classes(1, .normal)
        // Between the two classes it is dark.
        if two, level != .weak { middle(0, hz, level == .top ? 0.78 : 0.9) }
        c.restore()
        // What stands above the horizon lies once more on the glass in front of it.
        if level != .weak {
            let more = min(1, hypot(x, y)), low = box(0, hz, w, h)
            c.save()
            c.clip(.round(low, 0))
            c.slant(1, 0, 0, -1, around: CGPoint(x: r.minX, y: r.minY + hz))
            switch level {
            case .top: splinters(0.24 + 0.10 * more, .screen)
            case .strong: classes(0.42 + 0.08 * more, .screen)
            default: classes(0.10 + 0.12 * more, .screen)
            }
            c.restore()
            if two, level == .top { middle(hz, h, 0.9) }
            if level == .strong { c.shade(.round(low, 0), from: low.origin, to: CGPoint(x: low.minX, y: low.maxY), [0x20060608, 0xA0060608, 0xD8060608], .normal) }
        }
        // The figure, and how it lies on the glass below.
        let figure = CardArt.Figure(kind: kind, keys: keys, tints: tints, level: level, bare: bare)
        if c.has(.card(figure, .body)) {
            let e = CardArt.edge, at = box(-e, -e, w + e, hz).offsetBy(dx: x * 3.5 * kind.e, dy: y * 0.9 * kind.e)
            if level != .weak { c.draw(.card(figure, .under), in: CGRect(x: at.minX, y: r.minY + hz, width: at.width, height: (h - hz) * 0.62), alpha: 1) }
            c.save()
            c.clip(.round(box(0, 0, w, hz), 0))
            c.draw(.card(figure, .body), in: at, alpha: 1)
            let lamp: CGFloat = level == .weak ? 0.4 : 1
            c.draw(.card(figure, .left), in: at, alpha: lamp * min(1, max(0.1, 0.62 - x * 0.55)), mix: .screen)
            c.draw(.card(figure, .right), in: at, alpha: lamp * min(1, max(0.1, 0.62 + x * 0.55)), mix: .screen)
            c.restore()
        } else {
            // Without the figure its portrait, as large as the field allows.
            let share = w / CGFloat(keys.count), d = min(hz * 0.62, share * 0.8)
            for (i, k) in v.keys.enumerated() { p.icon(k, .square(r.minX + share * (CGFloat(i) + 0.5), r.minY + hz * 0.54, d), radius: d * 0.16) }
        }
        // Horizon with its spot of light.
        let line = box(0, hz - 0.2, w, hz + 0.25), spot = r.minX + w * min(0.94, max(0.06, 0.5 + x * 0.38))
        c.shade(.round(line, 0), from: CGPoint(x: spot - w * 0.5, y: 0), to: CGPoint(x: spot + w * 0.5, y: 0), [0x08FFFFFF, 0x1AFFFFFF, 0x90FFFFFF, 0x1AFFFFFF, 0x08FFFFFF], .normal)
        let g = min(1, max(0, 0.5 + (x * 0.6 + y * 0.4) * 0.75))
        if level == .top {
            // The wide edge of thick glass: what lies behind it is bent and larger.
            let b: CGFloat = big ? 4.8 : 2.7
            c.save()
            c.clip(.ring(whole, b, kind.radius - b * 0.7))
            p.rect(whole, 0x80050508)
            c.slant(1.085, 0, 0, 1.085, around: CGPoint(x: whole.midX, y: whole.midY))
            splinters(0.8, .screen)
            c.restore()
            c.draw(.rim(kind, "c"), in: whole, alpha: 1 - g * 0.7, mix: .screen)
            c.draw(.rim(kind, "d"), in: whole, alpha: 0.3 + g * 0.7, mix: .screen)
        }
        if big { face(v, rank, m, whole, two, bare) } else {
            if !two, let role = BrawlerCatalog.info(for: keys[0])?.role { symbol(role, r.minX + 15, r.minY + 10, 9.5) }
            // The left foot of these cards lies under the one before.
            if !bare { p.text(!ban ? v.gain : look.names ? v.name : "\(rank + 1)", whole.midX + (two ? 0 : 3.5), whole.maxY - (two ? 11.5 : 14.5), two ? 17 : 19, HudColor.white, .center, room: w - (two ? 10 : 16), low: 0.45) }
        }
        // The ground edge between two lamps.
        let shine: CGFloat = level == .weak ? 0.5 : 1
        c.draw(.rim(kind, "a"), in: whole, alpha: shine * (1 - g * 0.75))
        c.draw(.rim(kind, "b"), in: whole, alpha: shine * (0.28 + g * 0.72))
        c.restore()
        c.restore()
    }

    private func symbol(_ role: BrawlerRole, _ cx: CGFloat, _ cy: CGFloat, _ size: CGFloat) {
        let s = RoleShapes.of(role)
        p.c.fill(.svg(s.path, CGPoint(x: cx - size / 2, y: cy - size / 2), size / 24), s.color)
    }

    /// What is written on the glass of the first card.
    private func face(_ v: HudMove, _ rank: Int, _ m: HudModel, _ r: CGRect, _ two: Bool, _ bare: Bool) {
        let ban = m.mode == .ban, x = r.minX, y = r.minY, soft: UInt32 = 0xDBFFFFFF, pale: UInt32 = 0x85FFFFFF
        // Without the number: name, builds and reason move together under the lower horizon.
        let y0 = y + (!bare ? 115.4 : two ? 126.5 : 135.5), y1 = y + (!bare ? 138 : 144), y2 = y + (!bare ? 161.2 : two ? 161 : 154.5)
        for (i, k) in v.keys.enumerated() {
            let left = i == 0, kit = ban ? [] : m.kit(k)
            if let role = BrawlerCatalog.info(for: k)?.role { symbol(role, left ? x + 16.2 : r.maxX - 16.2, y0, 12.6) }
            if look.names { p.text(v.names[i], left ? x + 25.4 : r.maxX - 25.4, y0 + 0.2, 11.5, HudColor.white, left ? .left : .right, room: two ? (left ? 58 : 78) : r.width - (bare && !kit.isEmpty ? 53 : 36), low: 0.6, heavy: false) }
            for (j, part) in kit.enumerated() {
                let s: CGFloat = two ? 15.5 : 16.5
                let cx = !two ? r.maxX - 17.6 : left ? x + 17.6 + CGFloat(j) * 17 : r.maxX - 17.6 - CGFloat(kit.count - 1 - j) * 17
                p.parts([part], cx - s / 2, two ? y1 : (bare ? y0 + 0.5 : y + 131.5) + CGFloat(j) * 17.5, s)
            }
        }
        let word = ban ? m.tag : v.gain, on = ban ? m.tagColor : HudColor.white
        if !bare {
            if two { p.text(word, r.midX, y + 136.5, 35, on, .center, room: ban ? 92 : 78, low: 0.6) } else { p.text(word, x + 9, y + 137, ban ? 24 : 34, on, room: ban ? r.width - 18 : 80, low: 0.5) }
        }
        if !v.reason.isEmpty { p.text(v.reason, two ? r.midX : x + 10, y2, 8.6, soft, two ? .center : .left, room: r.width - (bare && !two ? 38 : 20), low: 0.75, heavy: false) }
        if !ban, let reply = v.reply {
            p.glyph("M4 12H19M13 6L19 12L13 18", x + 14.5, y + 173, 9, pale)
            p.round(reply, x + 28, y + 173, 12.5, m.enemy ? HudColor.blue : HudColor.red)
        }
        p.text("\(rank + 1)/\(m.moves.count)", r.maxX - 10, y + 173, 8, pale, .right, room: 30, heavy: false)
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
                // Who goes on whom stands out, the other duels step back.
                let mine = m.plan?.pairs.contains { same($0.blue, own) && same($0.red, foe) } ?? true
                func tone(_ c: UInt32) -> UInt32 { mine ? c : HudColor.alpha(c, 0.32) }
                func pt(_ dx: CGFloat, _ dy: CGFloat) -> CGPoint { CGPoint(x: x + dx, y: y + dy) }
                if even { p.box(CGRect(x - w, y - a, x + w, y + a), 4, HudColor.el) } else if v > 0 {
                    p.c.fill(.poly([pt(-w, a), pt(-w, -a + 8), pt(0, -a - 1), pt(w, -a + 8), pt(w, a)], closed: true), tone(HudColor.blue))
                } else {
                    p.c.fill(.poly([pt(w, -a), pt(-w + 8, -a), pt(-w - 1, 0), pt(-w + 8, a), pt(w, a)], closed: true), tone(HudColor.red))
                }
                p.text(String(SlengineAnalytics.formatPoints(abs(v) / 100, english: m.english).dropFirst()), x + (v < 0 ? 3 : 0), y + (v > 0 ? 2.5 : 0), 11 + 3 * q, even || !mine ? HudColor.white : HudColor.ink, .center)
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
                if let plan = m.plan { p.ruler(170, 14, 246); p.duelRow(m, plan, CGRect(x: 14, y: 172, width: 232, height: 26), most: 23) }
                return
            }
            strip(m, 66)
            p.ruler(87, 14, 246)
            if let plan = m.plan { p.duelList(m, plan, CGRect(14, 89, 246, 196), most: 36, 13, names: look.names)
            } else {
                for (i, e) in m.ends.enumerated() {
                    let y = 103 + CGFloat(i) * 24
                    p.text(e.label, 14, y, 13, HudPen.outcomeColors[e.index])
                    p.text("\(e.percent)%", 246, y, 13, HudColor.white, .right)
                }
            }
            return
        }
        if m.over, let e = m.ends.first {
            p.text("\(Int(v.rounded()))%", 14, 30, 34, HudColor.blue)
            p.text(m.title, 246, 30, 17, HudColor.white, .right, room: 140)
            p.ruler(58, 14, 246)
            p.text(p.label(m, e), 130, 86, 16, HudColor.muted, .center, room: 230, heavy: false)
            p.text(p.worth(m, e), 130, 126, 48, HudPen.worthColor(e), .center, room: 230)
            p.text(m.eloNote ?? "Elo", 130, 168, 14, HudColor.muted, .center, room: 230, heavy: false)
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
            p.text(p.worth(m, e), x, y + 8, e.elo == nil ? 12 : 14, HudPen.worthColor(e), .center)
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

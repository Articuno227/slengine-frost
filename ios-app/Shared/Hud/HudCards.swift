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
        let duo = !ban && m.moves.first?.partner != nil, own = duo || look.trading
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
        p.tag(m, look.trading ? 20 : 12, look.trading ? 38 : 16)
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
        if look.trading { trade(r, v, rank, m); return }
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

    /// Pale colours like light on foil, not a full rainbow.
    private static let pearl: [UInt32] = [0xFFFF9EB5, 0xFFFFD49A, 0xFFE9F7A8, 0xFF9DF2D0, 0xFF93D3FF, 0xFFB6A6FF, 0xFFF3A3EA]
    private static let steel: [UInt32] = [0xFFF7F8FB, 0xFF8B919D, 0xFFDDE1E8, 0xFF666C78, 0xFFFFFFFF, 0xFF9CA2AE, 0xFFCDD2DB]
    /// A colour on the way through the pearl colours, `q` = 1 for one step.
    private func pearl(_ q: Double) -> UInt32 {
        let n = Double(Self.pearl.count), at = q - (q / n).rounded(.down) * n, i = min(Self.pearl.count - 1, Int(at))
        return HudColor.mix(Self.pearl[i], Self.pearl[(i + 1) % Self.pearl.count], at - Double(i))
    }

    /// The colour of the brawler, fuller, so that it stays a colour in the dark.
    private func rich(_ c: UInt32) -> UInt32 {
        let v = [16, 8, 0].map { Double((c >> UInt32($0)) & 0xFF) }, mid = v.reduce(0, +) / 3
        return v.reduce(UInt32(0xFF)) { $0 << 8 | UInt32(min(255, max(0, mid + ($1 - mid) * 1.7))) }
    }

    /// The ground of a card: calm and dark in the colour of the brawler, a soft light behind the figure.
    /// The fine grain of the foil and its pale colours show only where the light falls, and that wanders with the angle.
    private func foil(_ f: CGRect, _ tint: UInt32, _ x: CGFloat, _ y: CGFloat, big: Bool) {
        let c = p.c, own = rich(tint), q = Double(x) * 2.2 + Double(y) * 1.6
        c.shade(.round(f, 0), from: CGPoint(x: f.midX, y: f.minY), to: CGPoint(x: f.midX, y: f.maxY), [HudColor.mix(own, HudColor.bg, 0.62), HudColor.mix(own, HudColor.bg, 0.5), HudColor.mix(own, HudColor.bg, 0.88)], .normal)
        let back = CGPoint(x: f.midX - x * 5, y: f.minY + f.height * 0.42 - y * 4), wide = max(f.width, f.height)
        c.light(back, wide * 0.62, HudColor.alpha(own, 0.8), .normal)
        c.light(back, wide * 0.36, HudColor.alpha(HudColor.white, 0.2), .screen)
        let lamp = CGPoint(x: f.midX + f.width * (x * 0.95 + 0.28), y: f.minY + f.height * (0.24 + y * 0.4)), far = wide * 0.62
        c.light(lamp, far, HudColor.alpha(pearl(q), big ? 0.42 : 0.3), .screen)
        c.light(CGPoint(x: f.midX - f.width * (x * 0.8 + 0.34), y: f.minY + f.height * (0.62 - y * 0.3)), far, HudColor.alpha(pearl(q + 2.6), big ? 0.32 : 0.2), .screen)
        guard big else { return }
        let step: CGFloat = 4.4
        var row = 0, gy = f.minY + step / 2
        while gy < f.maxY {
            var gx = f.minX + (row % 2 == 0 ? step / 2 : step)
            while gx < f.maxX {
                let d = hypot(gx - lamp.x, gy - lamp.y) / far, on = Double(max(0, 1 - d))
                if on > 0.12 {
                    let k: CGFloat = 0.95
                    c.fill(.poly([CGPoint(x: gx, y: gy - k), CGPoint(x: gx + k, y: gy), CGPoint(x: gx, y: gy + k), CGPoint(x: gx - k, y: gy)], closed: true), HudColor.alpha(pearl(q + Double(d) * 4), on * 0.5))
                }
                gx += step
            }
            gy += step * 0.87
            row += 1
        }
    }

    /// The reflection of a lamp on the varnish: soft, without an edge.
    private func gleam(_ r: CGRect, _ x: CGFloat, _ y: CGFloat, _ strong: Double) {
        p.c.light(CGPoint(x: r.minX + r.width * (0.78 + x * 0.9), y: r.minY + r.height * (0.12 + y * 0.5)), max(r.width, r.height) * 0.6, HudColor.alpha(HudColor.white, strong), .screen)
    }

    /// A trading card: frame in the colour of the brawler, name, picture, reason, build, number, reply.
    /// It leans with the phone, the figure moves in front of its ground and the foil changes its colours.
    private func trade(_ r: CGRect, _ v: HudMove, _ rank: Int, _ m: HudModel) {
        let c = p.c, big = rank == 0, n = CGFloat(v.keys.count), pw = r.width / n
        let keys = v.keys.map(BrawlerCatalog.canonicalKey), edge: CGFloat = big ? 5 : 3.5
        let swing = big ? p.motion?.swing(keys.joined()) ?? 0 : 0
        let tx = CGFloat(min(1, max(-1, (p.motion?.tilt.x ?? 0) + swing))), ty = CGFloat(p.motion?.tilt.y ?? 0)
        c.save()
        if tx != 0 || ty != 0 { c.slant(1 - abs(tx) * 0.05, tx * 0.045, -ty * 0.05, 1 - abs(ty) * 0.04, around: CGPoint(x: r.midX, y: r.midY)) }
        p.box(r.insetBy(dx: -2, dy: -2), 13, HudColor.bg)
        c.clip(.round(r, 11))
        let i = r.insetBy(dx: edge, dy: edge), inner = HudPath.round(i, big ? 7 : 6)
        // The frame: polished metal, alone with a breath of the brawler's colour. Its reflections run along with the angle.
        let slide = (tx + ty * 0.6) * 70 - 50, own = n == 1 ? c.tint(keys[0]) : Self.steel[1]
        c.shade(.round(r, 0), from: CGPoint(x: r.minX + slide, y: r.minY + slide), to: CGPoint(x: r.minX + slide + 170, y: r.minY + slide + 230), (0...13).map { HudColor.mix(HudColor.mix(Self.steel[$0 % 7], own, big ? 0.2 : 0.4), HudColor.bg, big ? 0 : 0.25) }, .normal)
        let ban = m.mode == .ban, kits = big ? v.keys.map(m.kit) : [], reply = big && !ban ? v.reply : nil
        // From above like a card one collects: symbol and name, the picture in its window, a line, the "attack" with its worth, the foot.
        let head: CGFloat = big ? 21 : 3, why: CGFloat = big && !v.reason.isEmpty ? 15 : 0, foot: CGFloat = big ? 20 : 0, row: CGFloat = big ? 32 : n > 1 ? 18 : 23
        let art = CGRect(i.minX + 3, i.minY + head, i.maxX - 3, i.maxY - foot - row - why - (big ? 1 : 0)), w = art.width / n

        c.save()
        c.clip(inner)
        for (j, k) in v.keys.enumerated() {
            let half = CGRect(r.minX + CGFloat(j) * pw, i.minY, r.minX + CGFloat(j + 1) * pw, i.maxY), x0 = art.minX + CGFloat(j) * w
            let f = CGRect(x0, art.minY, x0 + w - (j + 1 < v.keys.count ? 2 : 0), art.maxY), own = c.tint(keys[j])
            c.save()
            c.clip(.round(half, 0))
            foil(half, own, tx, ty, big: big)
            c.restore()
            c.save()
            c.clip(.round(f, 4))
            if canStand(keys[j], w) {
                c.shade(.round(f, 0), from: CGPoint(x: f.midX, y: f.minY), to: CGPoint(x: f.midX, y: f.maxY), [HudColor.mix(rich(own), HudColor.bg, 0.15), HudColor.mix(rich(own), HudColor.bg, 0.62)], .normal)
                c.light(CGPoint(x: f.midX - tx * 8, y: f.midY - ty * 6), f.height * 0.75, HudColor.alpha(HudColor.white, 0.34), .screen)
                // On the ground of the window, a shadow under the feet.
                c.light(CGPoint(x: f.midX + tx * 4, y: f.maxY + 6), f.width * 0.42, HudColor.alpha(HudColor.bg, 0.6), .normal)
                _ = stands(keys[j], CGRect(f.minX, f.minY - 5, f.maxX, f.maxY - 3).offsetBy(dx: tx * 4, dy: ty * 2), nil)
            } else {
                p.picture(k, f.insetBy(dx: -3, dy: -3).offsetBy(dx: tx * 2.5, dy: ty * 2.5), focus: 0.32, bare: true)
            }
            gleam(f, tx, ty, big ? 0.24 : 0.16)
            c.restore()
            // The window lies deeper than the card: dark edge above, light one around it.
            c.stroke(.round(f.insetBy(dx: 0.8, dy: 0.8), 3.5), HudColor.alpha(HudColor.bg, 0.55), 1.6, dash: [], round: false)
            c.stroke(.round(f.insetBy(dx: -0.4, dy: -0.4), 4.4), HudColor.alpha(HudColor.mix(rich(own), HudColor.white, 0.6), 0.9), 1, dash: [], round: false)
        }
        let low = art.maxY + 2
        c.shade(.round(CGRect(i.minX, low, i.maxX, i.maxY), 0), from: CGPoint(x: 0, y: low), to: CGPoint(x: 0, y: low + 12), [HudColor.alpha(HudColor.bg, 0), HudColor.alpha(HudColor.bg, 0.72)], .normal)
        c.restore()

        c.stroke(.round(r.insetBy(dx: 0.5, dy: 0.5), 10.5), HudColor.alpha(HudColor.white, 0.65), 1, dash: [], round: false)
        c.stroke(inner, HudColor.alpha(HudColor.bg, 0.7), 1.4, dash: [], round: false)

        // What has to be read stands above the foil.
        func symbol(_ k: String, _ x: CGFloat, _ y: CGFloat, _ s: CGFloat) -> CGFloat {
            guard let role = BrawlerCatalog.info(for: k)?.role, c.has(.role(role)) else { return 0 }
            c.draw(.role(role), in: .square(x + s / 2, y, s), alpha: 1)
            return s + 3
        }
        guard big else {
            if n == 1 { _ = symbol(keys[0], r.minX + 1, r.minY + 9, 16) }
            p.text(ban ? (look.names ? v.name : "\(rank + 1)") : v.gain, i.midX, i.maxY - row / 2, n > 1 ? 13 : 16, HudColor.white, .center, room: i.width - 4, low: 0.55)
            c.restore()
            return
        }
        for (j, name) in v.names.enumerated() {
            let x = art.minX + CGFloat(j) * w, y = i.minY + head / 2 + 0.5, wide = symbol(keys[j], x, y, 17)
            if look.names { p.text(name, x + wide, y, 14, HudColor.white, room: w - wide - 3, low: 0.5) }
        }
        if why > 0 { p.text(v.reason, i.midX, art.maxY + why / 2 + 1.5, 10.5, HudColor.white, .center, room: i.width - 8, low: 0.8, heavy: false) }
        // The build is what the attack costs, the gain what it does.
        let y = i.maxY - foot - row / 2, built = kits.contains { !$0.isEmpty }, s: CGFloat = n > 1 ? 21 : 20
        if built { for (j, kit) in kits.enumerated() { p.parts(kit, j == 0 ? i.minX + 4 : i.maxX - 4 - p.width(of: kit, s), y, s) } }
        let kw = built ? kits.map { p.width(of: $0, s) }.max()! + 6 : 0
        if n > 1 || !built { p.text(ban ? m.tag : v.gain, i.midX, y, ban ? 18 : 27, ban ? m.tagColor : HudColor.white, .center, room: i.width - 8 - kw * 2, low: 0.6) }
        else { p.text(v.gain, i.maxX - 5, y, 25, HudColor.white, .right, room: i.width - 11 - kw, low: 0.6) }
        p.ruler(i.maxY - foot, i.minX + 4, i.maxX - 4)
        let fy = i.maxY - foot / 2 + 0.5
        if let reply {
            let from = i.minX + 5 + p.text(m.tx("danach", "next"), i.minX + 5, fy, 10.5, HudColor.muted, room: 50, heavy: false)
            p.round(reply, from + 13, fy, 17, m.enemy ? HudColor.blue : HudColor.red)
        }
        p.text("\(rank + 1)/\(m.moves.count)", i.maxX - 5, fy, 10, HudColor.muted, .right, heavy: false)
        if n > 1, big { plus(r.midX, art.midY) }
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

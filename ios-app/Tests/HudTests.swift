import Foundation

/// Every look in every state of a draft. Checks that nothing leaves the window; with SLES_HUD=<folder> it also writes the pictures as SVG.
func runHudTests() {
    let env = ProcessInfo.processInfo.environment
    FigureCatalog.testData = FileManager.default.contents(atPath: (env["SLES_RESOURCES"] ?? "Resources") + "/figuren.json")
    CardArt.testData = FileManager.default.contents(atPath: (env["SLES_RESOURCES"] ?? "Resources") + "/Karten/koepfe.json")
    let folder = env["SLES_HUD"]
    var pictures: [String: String] = [:], tints: [String: UInt32] = [:]
    if let folder {
        for kind in ["p", "f", "b", "g", "r"] {
            for f in (try? FileManager.default.contentsOfDirectory(atPath: folder + "/" + kind)) ?? [] { pictures[kind + ":" + f.replacingOccurrences(of: ".png", with: "") + (kind == "b" || kind == "g" ? (f.hasSuffix(".png") ? ".png" : "") : "")] = kind + "/" + f }
        }
        let colors = (try? String(contentsOfFile: folder + "/tints.txt", encoding: .utf8)) ?? ""
        for l in colors.split(separator: "\n") { let a = l.split(separator: " "); tints[String(a[0])] = UInt32(a[1], radix: 16) }
    }
    test("tilt") {
        for (up, side) in [((0.0, -1.0), (1.0, 0.0)), ((-1.0, 0.0), (0.0, -1.0)), ((1.0, 0.0), (0.0, 1.0))] {
            var t = HudTilt()
            for _ in 0..<10 { _ = t.update(up.0 * 0.9, up.1 * 0.9, -0.43) }
            expect(t.x == 0 && t.y == 0, true, "held still \(up)")
            // The right edge goes down: the same sign however the phone is held.
            for _ in 0..<12 { _ = t.update(up.0 * 0.87 + side.0 * 0.25, up.1 * 0.87 + side.1 * 0.25, -0.42) }
            expect(t.x > 0.5 && abs(t.y) < 0.3, true, "to the side \(up) \(t)")
            for _ in 0..<900 { _ = t.update(up.0 * 0.87 + side.0 * 0.25, up.1 * 0.87 + side.1 * 0.25, -0.42) }
            expect(t.x == 0 && t.y == 0, true, "comes back \(up) \(t)")
            expect(t.update(up.0 * 0.87 + side.0 * 0.25, up.1 * 0.87 + side.1 * 0.25, -0.42), false, "nothing to draw")
        }
        // A quick turn of the hand (9 degrees in 0.15 s) is on the screen when the hand arrives, without jumps on the way.
        var t = HudTilt(), before = 0.0, step = 0.0
        for _ in 0..<20 { _ = t.update(0, -1, 0) }
        for i in 1...9 { let a = 0.157 * Double(i) / 9; _ = t.update(sin(a), -cos(a), 0); step = max(step, t.x - before); before = t.x }
        expect(t.x > 0.85, true, "at once \(t.x)")
        expect(step < 0.25, true, "in small steps \(step)")
        // The cards float slowly by themselves, each in its own time; not when they may not.
        var clock = 100.0
        let motion = HudMotion(clock: { clock })
        motion.begin()
        expect(motion.sway(0).x == 0 && motion.sway(1).turn == 0, true, "at rest")
        motion.floating = true
        var last = motion.sway(0), wide = 0.0, jump = 0.0
        for _ in 0..<600 {
            clock += 1.0 / 30
            motion.begin()
            let s = motion.sway(0)
            wide = max(wide, abs(s.x))
            jump = max(jump, abs(s.x - last.x), abs(s.y - last.y))
            last = s
        }
        expect(wide > 0.35 && wide < 0.5 && jump < 0.03, true, "floats \(wide) \(jump)")
        expect(motion.sway(0).x == motion.sway(1).x, false, "each by itself")
        // A trembling hand (0.1 degrees) moves nothing.
        var still = HudTilt(), drawn = 0
        for i in 0..<600 { let a = 0.0017 * sin(Double(i) * 0.9); if still.update(sin(a), -cos(a), 0) { drawn += 1 } }
        expect(drawn, 0, "trembling")
    }
    if let folder {
        for (scene, m, fresh) in HudScenes.all(english: false) where scene == "pick" || scene == "duo" {
            for (i, at) in [(-0.9, -0.3), (-0.4, 0.2), (0.0, 0.0), (0.45, -0.2), (0.9, 0.4)].enumerated() {
                for figures in [false, true] {
                    var look = OverlayLook()
                    look.style = .cards
                    look.trading = true
                    look.figures = figures
                    CardPictures.folder = folder
                    defer { CardPictures.folder = nil }
                    let motion = HudMotion(clock: { 1 }), canvas = SVGCanvas(pictures: pictures, tints: tints)
                    motion.tilt = at
                    HudStyles(canvas, look, m, fresh: fresh, motion: motion).draw()
                    try? canvas.document(HudStyles.size(look, m, fresh: fresh)).write(toFile: "\(folder)/holo-\(scene)-\(figures ? 1 : 0)-\(i).svg", atomically: true, encoding: .utf8)
                }
            }
        }
    }
    if let folder {
        for (scene, m, fresh) in HudScenes.all(english: false) where scene == "pick" || scene == "duo" {
            for i in 0..<4 {
                var look = OverlayLook()
                look.style = .cards
                look.trading = true
                look.figures = true
                CardPictures.folder = folder
                defer { CardPictures.folder = nil }
                let motion = HudMotion(clock: { 100 + Double(i) * 1.2 }), canvas = SVGCanvas(pictures: pictures, tints: tints)
                motion.floating = true
                HudStyles(canvas, look, m, fresh: fresh, motion: motion).draw()
                try? canvas.document(HudStyles.size(look, m, fresh: fresh)).write(toFile: "\(folder)/schweb-\(scene)-\(i).svg", atomically: true, encoding: .utf8)
            }
        }
    }
    test("levels of the trading cards") {
        expect(["−3,0", "0.0", "+1,9", "+2.0", "+4,9", "+5,0", "+9.9", "+10,0"].map { CardLevel.of(gain: $0)?.rawValue ?? -1 }, [0, 0, 0, 1, 1, 2, 2, 3])
        expect(CardLevel.of(gain: "Ban") == nil, true)
    }
    for (scene, base, fresh) in HudScenes.all(english: false) where scene == "pick" || scene == "duo" {
        for (i, gains) in [["+1,2", "+0,4", "−1,4"], ["+4,2", "+2,6", "+1,1"], ["+7,8", "+5,3", "+2,4"], ["+12,6", "+7,1", "+4,2"]].enumerated() {
            for score in [true, false] {
                var m = base, look = OverlayLook()
                for j in m.moves.indices { m.moves[j].gain = gains[j] }
                look.style = .cards
                look.trading = true
                look.score = score
                let size = HudStyles.size(look, m, fresh: fresh), canvas = SVGCanvas(pictures: pictures, tints: tints)
                if let folder { CardPictures.folder = folder }
                defer { CardPictures.folder = nil }
                HudStyles(canvas, look, m, fresh: fresh).draw()
                test("level \(scene) \(i) \(score)") {
                    expect(canvas.document(size).contains("+") || !score, true)
                    for t in canvas.texts where t.minX < -0.5 || t.maxX > size.width + 0.5 { expect("\(t)", "inside \(size)") }
                }
                if let folder { try? canvas.document(size).write(toFile: "\(folder)/stufe-\(scene)-\(i + 1)-\(score ? 1 : 0).svg", atomically: true, encoding: .utf8) }
            }
        }
    }
    test("figures") {
        expect(FigureCatalog.of("COLT") != nil, true)
        expect(FigureCatalog.of("NOBODY") == nil, true)
    }
    for en in [false, true] {
        for (scene, m, fresh) in HudScenes.all(english: en) + endings(en) + setScenes(en) {
            for style in OverlayStyle.allCases where style != .classic {
                for variant in 0..<4 {
                    var look = OverlayLook()
                    look.style = style
                    look.figures = variant == 1 || variant == 2
                    look.mix = variant == 2
                    look.colors = variant == 2 || variant == 3
                    look.names = variant != 3
                    for card in style == .cards ? [0, 1, 2, 3] : [0] {
                        look.card = card % 3
                        look.trading = card == 3
                        let size = HudStyles.size(look, m, fresh: fresh)
                        let canvas = SVGCanvas(pictures: pictures, tints: tints)
                        HudStyles(canvas, look, m, fresh: fresh).draw()
                        let name = "\(style.rawValue)\(style == .cards ? "\(card)" : "")-\(scene)-\(variant)-\(en ? "en" : "de")"
                        test("window \(name)") {
                            for t in canvas.texts where t.minX < -0.5 || t.maxX > size.width + 0.5 { expect("\(t)", "inside \(size)") }
                        }
                        if let folder { try? canvas.document(size).write(toFile: "\(folder)/\(name).svg", atomically: true, encoding: .utf8) }
                    }
                }
            }
        }
    }
    for en in [false, true] {
        for (scene, m, _) in setScenes(en) + endings(en).filter({ $0.0 == "done-calm" }) {
            let canvas = SVGCanvas()
            HudStyles.drawSlim(canvas, m)
            test("strip \(scene)") {
                for (a, b) in zip(canvas.texts, canvas.texts.dropFirst()) { expect(a.intersects(b), false, "\(a) \(b)") }
                for t in canvas.texts { expect(t.minX > 0 && t.maxX < HudStyles.slimSize.width, true, "\(t)") }
            }
            if let folder { try? canvas.document(HudStyles.slimSize).write(toFile: "\(folder)/slim-\(scene)-\(en ? "en" : "de").svg", atomically: true, encoding: .utf8) }
        }
    }
    test("model") {
        let bans = HudScenes.payload("ban", english: false), pick = HudScenes.payload("pick", english: false)
        expect(HudModel.from(bans, english: false, elo: nil).mode, .ban)
        let m = HudModel.from(pick, english: false, elo: nil)
        expect(m.mode, .pick)
        expect(m.top.gain, "+4,2")
        expect(m.moves.count, 3)
        expect(m.moves[2].color, HudColor.red, "from 3 points behind it is red")
        expect(HudModel.from(HudScenes.payload("wait", english: false), english: false, elo: nil).mode, .wait)
        let done = HudModel.from(HudScenes.payload("done", english: false), english: false, elo: SetElo(stakes: [48, 31, -22, -41]))
        expect(done.mode, .done)
        expect(done.ends.map { "\($0.label) \($0.eloText ?? "")" }, ["2:0 +48", "2:1 +31", "1:2 −22", "0:2 −41"])
        expect(done.ends.reduce(0) { $0 + $1.percent } >= 98, true)
        expect(done.eloNote == nil, true)
        var old = SlengineSettings()
        old.overlay.style = .cards
        let data = try! JSONEncoder().encode(old)
        expect(try! JSONDecoder().decode(SlengineSettings.self, from: data).overlay.style, .cards)
        expect(try! JSONDecoder().decode(SlengineSettings.self, from: Data("{\"language\":\"en\"}".utf8)).overlay, OverlayLook())
    }
}

/// Only what can still happen: after a win no 0:2, at 1:1 only the third game, at the end the result itself.
func runSetEloTests() {
    test("the ends follow the score of the set") {
        let lines: [(String?, [String])] = [(nil, ["2:0", "2:1", "1:2", "0:2"]), ("0:0", ["2:0", "2:1", "1:2", "0:2"]), ("1:0", ["2:0", "2:1", "1:2"]), ("0:1", ["2:1", "1:2", "0:2"]), ("1:1", ["2:1", "1:2"]), ("1:2", ["1:2"])]
        func elo(_ s: String?) -> SetElo { SetElo(stakes: [48, 31, -22, -41], score: s, inexact: s == "0:1") }
        for (score, want) in lines {
            let ends = SetEnd.of(0.55, elo(score))
            expect(ends.map(\.label), want)
            expect(ends.allSatisfy { $0.elo == [48, 31, -22, -41][$0.index] }, true)
            expect(abs(ends.reduce(0) { $0 + $1.percent } - 100) <= 1, true)
        }
        let before = SetEnd.bluePercent(0.55, nil)
        expect(SetEnd.bluePercent(0.55, elo("1:0")) > before, true)
        expect(SetEnd.bluePercent(0.55, elo("0:1")) < before, true)
        expect(SetEnd.bluePercent(0.55, elo("2:0")), before)
        expect(SetEnd.of(0.55, nil).contains { $0.elo != nil }, false)
        let p = HudScenes.payload("done", english: true)
        expect(HudModel.from(p, english: false, elo: elo("0:1")).eloNote, "Elo ungenau")
        expect(HudModel.from(p, english: false, elo: elo("1:0")).eloNote == nil, true)
        let stakes = [107, 98, -97, -106]
        func got(_ s: String?, _ a: Int?, _ b: Int?) -> String { SetElo.result(s, before: a, after: b, stakes: stakes).map { "\($0.elo) \($0.exact)" } ?? "-" }
        expect(got("2:1", 9000, 9104), "104 true")
        expect(got("1:2", 9000, 8905), "-95 true")
        expect(got("2:1", 9000, 9000), "98 false", "the profile is late")
        expect(got("2:1", 9000, 8900), "98 false", "it shows another set")
        expect(got("0:2", 9000, 7000), "-106 false")
        expect(got("1:1", 9000, 9104), "-")
    }
}

/// The finished draft with every score, exact and below Masters.
func setScenes(_ en: Bool) -> [(String, HudModel, HudFresh?)] {
    let now = Date()
    let over: [(String, HudModel, HudFresh?)] = [("2:1", 104), ("1:2", nil)].map { (s: (String, Int?)) in
        let last = LastSet(score: s.0, elo: s.1 ?? -97, exact: s.1 != nil, after: s.1.map { 9208 + $0 }, at: now)
        return ("set-over-\(s.1 == nil ? "rough" : "exact")", HudModel.from(HudScenes.payload("done", english: en), english: en, elo: SetElo(stakes: [107, 98, -97, -106], score: s.0, inexact: s.1 == nil, real: s.1), last: last), nil)
    }
    let wait = HudModel.from(HudScenes.payload("wait", english: en), english: en, elo: nil, last: LastSet(score: "2:1", elo: 104, exact: true, after: 9312, at: now))
    return over + [("set-wait", wait, nil)] + [(nil, false), ("1:0", false), ("0:1", true), ("1:1", false)].enumerated().flatMap { i, s -> [(String, HudModel, HudFresh?)] in
        let m = HudModel.from(HudScenes.payload("done", english: en), english: en, elo: SetElo(stakes: [107, 98, -97, -106], score: s.0, inexact: s.1))
        var plain = m
        plain.plan = nil
        plain.ownKit = []
        plain.team = []
        return [("elo-\(i)", m, nil), ("elo-\(i)-plain", plain, nil)]
    }
}

/// More ends of a draft: own place unknown, nothing clear, only a target; and a pick for which something is missing.
func endings(_ en: Bool) -> [(String, HudModel, HudFresh?)] {
    let done = HudModel.from(HudScenes.payload("done", english: en), english: en, elo: SetElo(stakes: [48, 31, -22, -41]))
    var unknown = done, calm = done, one = done
    unknown.own = nil
    unknown.ownKit = []
    unknown.team = done.team.map { .init(key: $0.key, kit: $0.kit, own: false, dim: false) }
    unknown.plan = DraftPlan.of(done.duels, own: nil)
    calm.plan = nil
    var first = unknown
    first.ends = SetEnd.of(0.55, nil)
    calm.ends = SetEnd.of(0.55, nil)
    one.plan = done.plan.map { DraftPlan(pairs: $0.pairs, avoid: nil) }
    let gear = OwnedGear(powers: ["GUS": 11], buffies: ["GUS": 1], missing: ["GUS": "s"])
    return [("done-unknown", unknown, nil), ("done-unknown-first", first, nil), ("done-calm", calm, nil), ("done-one", one, nil), ("pick-missing", HudModel.from(HudScenes.payload("pick", english: en), english: en, elo: nil, gear: gear), nil)]
}

/// The parts of the window that move.
func runMotionTests() {
    test("moving parts end exactly where the still picture has them") {
        for style in OverlayStyle.allCases where style != .classic {
            for card in style == .cards ? [0, 1, 2, 3] : [0] {
                var look = OverlayLook()
                look.style = style
                look.card = card % 3
                look.trading = card == 3
                var time = 100.0
                let motion = HudMotion(clock: { time })
                func shot(_ m: HudModel, _ f: HudFresh?, _ motion: HudMotion?) -> String {
                    let canvas = SVGCanvas()
                    HudStyles(canvas, look, m, fresh: f, motion: motion).draw()
                    return canvas.document(HudStyles.size(look, m, fresh: f))
                }
                var isFirst = true
                for (scene, m, fresh) in HudScenes.all(english: false) + endings(false) {
                    let still = shot(m, fresh, nil), name = "\(style.rawValue)\(card) \(scene)"
                    if isFirst { expect(shot(m, fresh, motion) == still, true, "first picture stands: " + name); isFirst = false }
                    for _ in 0..<70 { _ = shot(m, fresh, motion); time += 1.0 / 60 }
                    expect(shot(m, fresh, motion) == still, true, name)
                    expect(motion.until <= time, true, "comes to rest: " + name)
                }
            }
        }
    }
    test("cards glide, charts rise, the own pick is framed once") {
        var time = 50.0
        let motion = HudMotion(clock: { time })
        func frame<T>(_ f: () -> T) -> T { motion.begin(); defer { motion.end() }; return f() }
        let start = frame { (motion.glide("a", [0]), motion.rise("old")) }
        expect(start.0, [0])
        expect(start.1, 1, "the first picture stands")
        time += 1
        expect(frame { motion.glide("a", [100]) }, [0])
        time += 0.11
        let half = frame { motion.glide("a", [100])[0] }
        expect(half > 50 && half < 100, true)
        expect(motion.until > time, true)
        time += 0.2
        expect(frame { motion.glide("a", [100]) }, [100])
        expect(frame { motion.rise("new", 1) }, 0)
        time += 0.3
        let up = frame { (motion.rise("new", 0), motion.rise("new", 1)) }
        expect(up.0 > up.1 && up.1 > 0, true, "one after the other")
        func rings() -> Int {
            let canvas = SVGCanvas()
            frame { motion.seen("SHELLY", CGRect(x: 0, y: 0, width: 40, height: 40), radius: 9); motion.drawLanding(canvas) }
            return canvas.document(CGSize(width: 50, height: 50)).components(separatedBy: "stroke=").count - 1
        }
        let none = rings()
        motion.ownPick = "SHELLY"
        expect(rings() > none, true)
        time += 0.5
        expect(rings(), none)
        time += 5
        expect(rings(), none)
        motion.off = true
        expect(frame { motion.glide("a", [7]) }, [7])
    }
    // Pictures on the way, to look at: SLES_HUD=<folder>
    guard let folder = ProcessInfo.processInfo.environment["SLES_HUD"] else { return }
    var files: [String: String] = [:], tints: [String: UInt32] = [:]
    for kind in ["p", "f"] { for f in (try? FileManager.default.contentsOfDirectory(atPath: folder + "/" + kind)) ?? [] { files[kind + ":" + f.replacingOccurrences(of: ".png", with: "")] = kind + "/" + f } }
    for l in ((try? String(contentsOfFile: folder + "/tints.txt", encoding: .utf8)) ?? "").split(separator: "\n") { let a = l.split(separator: " "); tints[String(a[0])] = UInt32(a[1], radix: 16) }
    let scenes = HudScenes.all(english: true) + endings(true)
    func scene(_ mode: HudModel.Mode) -> HudModel { scenes.first { $0.1.mode == mode && $0.2 == nil }!.1 }
    var next = scene(.pick)
    next.moves = [next.moves[1], next.moves[2], next.moves[0]]
    for (name, style, from, to) in [("cards", OverlayStyle.cards, scene(.pick), next), ("result", .cards, scene(.pick), scene(.done)), ("band", .broadcast, scene(.pick), scene(.done))] {
        var look = OverlayLook()
        look.style = style
        var time = 10.0
        let motion = HudMotion(clock: { time })
        for n in -1..<7 {
            let m = n < 0 ? from : to
            if n == 0 { motion.ownPick = m.bluePicks.first }
            let canvas = SVGCanvas(pictures: files, tints: tints)
            HudStyles(canvas, look, m, motion: motion).draw()
            try? canvas.document(HudStyles.size(look, m)).write(toFile: "\(folder)/motion-\(name)-\(n + 1).svg", atomically: true, encoding: .utf8)
            time += name == "cards" ? 0.045 : 0.1
        }
    }
}

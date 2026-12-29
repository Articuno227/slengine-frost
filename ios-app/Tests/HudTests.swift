import Foundation

/// Every look in every state of a draft. Checks that nothing leaves the window; with SLES_HUD=<folder> it also writes the pictures as SVG.
func runHudTests() {
    let env = ProcessInfo.processInfo.environment
    FigureCatalog.testData = FileManager.default.contents(atPath: (env["SLES_RESOURCES"] ?? "Resources") + "/figuren.json")
    let folder = env["SLES_HUD"]
    var pictures: [String: String] = [:], tints: [String: UInt32] = [:]
    if let folder {
        for kind in ["p", "f", "b", "g"] {
            for f in (try? FileManager.default.contentsOfDirectory(atPath: folder + "/" + kind)) ?? [] { pictures[kind + ":" + f.replacingOccurrences(of: ".png", with: "") + (kind == "b" || kind == "g" ? (f.hasSuffix(".png") ? ".png" : "") : "")] = kind + "/" + f }
        }
        let colors = (try? String(contentsOfFile: folder + "/tints.txt", encoding: .utf8)) ?? ""
        for l in colors.split(separator: "\n") { let a = l.split(separator: " "); tints[String(a[0])] = UInt32(a[1], radix: 16) }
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
                    for card in style == .cards ? [0, 1, 2] : [0] {
                        look.card = card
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
            expect(ends.allSatisfy { $0.elo == (score == "0:1" ? nil : [48, 31, -22, -41][$0.index]) }, true, "no numbers below Masters")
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
    }
}

/// The finished draft with every score, exact and below Masters.
func setScenes(_ en: Bool) -> [(String, HudModel, HudFresh?)] {
    [(nil, false), ("1:0", false), ("0:1", true), ("1:1", false)].enumerated().flatMap { i, s -> [(String, HudModel, HudFresh?)] in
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
    one.plan = done.plan.map { DraftPlan(rows: [$0.rows[0]]) }
    let gear = OwnedGear(powers: ["GUS": 11], buffies: ["GUS": 1], missing: ["GUS": "s"])
    return [("done-unknown", unknown, nil), ("done-unknown-first", first, nil), ("done-calm", calm, nil), ("done-one", one, nil), ("pick-missing", HudModel.from(HudScenes.payload("pick", english: en), english: en, elo: nil, gear: gear), nil)]
}

/// The parts of the window that move.
func runMotionTests() {
    test("moving parts end exactly where the still picture has them") {
        for style in OverlayStyle.allCases where style != .classic {
            for card in style == .cards ? [0, 1, 2] : [0] {
                var look = OverlayLook()
                look.style = style
                look.card = card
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

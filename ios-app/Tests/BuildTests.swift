import Foundation

/// Build, "Must have" and the plan for the final preparation: the same cases as the Android tests BuildAdviceTest and DraftPlanTest.
func runBuildTests() {
    BuildAdvice.testData = FileManager.default.contents(atPath: (ProcessInfo.processInfo.environment["SLES_RESOURCES"] ?? "Resources") + "/builds.json")
    func ids(_ p: [BuildPart]) -> [String] { p.map { String($0.plain.split(separator: "/").last!.split(separator: ".")[0]) } }
    func gear(_ missing: [String: String] = ["LOU": "G"], power: Int = 11, buffies: [String: Int] = [:]) -> OwnedGear {
        OwnedGear(powers: ["VINCE": power, "8BIT": power, "LOU": power], buffies: buffies, missing: missing)
    }
    test("build per map") {
        expect(ids(BuildAdvice.of("Vince", map: "GEMFORT", gear: nil)), ["23001452", "23001451", "vince-h"])
        expect(ids(BuildAdvice.of("8BIT", map: "OUTINTHEOPEN", gear: nil)), ["23000168", "8bit-h"], "no advice for the Gadget there")
        expect(ids(BuildAdvice.of("8BIT", map: "SHOOTINGSTAR", gear: nil)), ["23000318", "23000168", "8bit-h"])
        expect(ids(BuildAdvice.of("8BIT", map: "NEWMAP", gear: nil)), ids(BuildAdvice.of("8BIT", map: "OUTINTHEOPEN", gear: nil)))
        expect(BuildAdvice.of("NOBODY", map: "GEMFORT", gear: nil).isEmpty, true)
        expect(BuildAdvice.brawlers.count > 90, true)
        for k in BuildAdvice.brawlers { expect(BrawlerCatalog.canonicalKey(k), k) }
    }
    test("what is missing") {
        let g = gear(["8BIT": "GSh", "VINCE": "s23001451g23001453"], buffies: ["8BIT": 0, "LOU": 3])
        let bit = BuildAdvice.of("8BIT", map: "SHOOTINGSTAR", gear: g)
        expect(bit.map(\.owned), [true, true, false])
        expect(bit[0].url, bit[0].plain, "without the Buffie the plain icon")
        expect(BuildAdvice.note(bit, english: false), "Hypercharge fehlt dir")
        let vince = BuildAdvice.of("VINCE", map: "GEMFORT", gear: g)
        expect(vince.map(\.owned), [true, false, true], "the other Gadget is missing, not this one")
        expect(BuildAdvice.note(vince, english: false), "Star Power fehlt dir")
        let lou = BuildAdvice.of("LOU", map: "GEMFORT", gear: g)
        expect(!lou.isEmpty && lou.allSatisfy { $0.owned && $0.url.hasPrefix("https://slesdrafts.com/img/fehlt/lou-") && $0.url.hasSuffix("b.webp") }, true)
        expect(BuildAdvice.note(lou, english: false), nil)
        expect(BuildAdvice.of("8BIT", map: "SHOOTINGSTAR", gear: gear(["8BIT": "h"], power: 9)).allSatisfy(\.owned), true, "below power 11 the server says nothing")
    }
    test("must have") {
        let g = BuildNeeds(gadget: true), s = BuildNeeds(starPower: true), h = BuildNeeds(hypercharge: true)
        func fits(_ fe: String, _ n: BuildNeeds, power: Int = 11) -> Bool { BuildAdvice.fits("VINCE", gear(["VINCE": fe], power: power), n, boosted: []) }
        expect(fits("g23001452", g), true, "one of two is enough")
        expect(fits("g23001452g23001453", g), false)
        expect(fits("g", g), false)
        expect(fits("g", s), true)
        expect(fits("s", s), false)
        expect(fits("h", h), false)
        expect(fits("GSHr", BuildNeeds(gadget: true, starPower: true, hypercharge: true)), true, "only the Buffie is missing")
        expect(fits("", h, power: 9), false)
        expect(fits("", s, power: 9), true)
        expect(fits("", s, power: 8), false)
        let b = gear(buffies: ["VINCE": 1])
        expect(BuildAdvice.fits("VINCE", b, BuildNeeds(buffies: 1), boosted: []), true)
        expect(BuildAdvice.fits("VINCE", b, BuildNeeds(buffies: 2), boosted: []), false)
        expect(BuildAdvice.fits("VINCE", b, BuildNeeds(buffies: 2), boosted: ["VINCE"]), true)
        expect(BuildAdvice.fits("LOU", b, BuildNeeds(buffies: 3), boosted: []), true, "no Buffies in the game")
        let own = OwnedGear(powers: ["VINCE": 11, "LOU": 9, "BO": 7], missing: ["VINCE": "h"])
        expect(PickPool.ready(own, onlyPower11: false, needs: s, boosted: ["GUS"]), ["VINCE", "LOU", "GUS"])
        expect(PickPool.ready(own, onlyPower11: true, needs: BuildNeeds(), boosted: ["GUS"]), ["VINCE", "GUS"])
        expect(PickPool.ready(OwnedGear(), onlyPower11: false, needs: s, boosted: ["GUS"]), [], "no account")
    }
    test("plan") {
        func d(_ a: String, _ b: String, _ v: Double) -> LiveDuel { LiveDuel(own: a, enemy: b, points: v) }
        func cells(_ p: [Double]) -> [LiveDuel] { p.enumerated().map { d(["STU", "TICK", "COLT"][$0 / 3], ["RICO", "SURGE", "EDGAR"][$0 % 3], $1) } }
        func text(_ p: DraftPlan?) -> String { (p?.pairs ?? []).map { "\($0.blue)>\($0.red)" }.joined(separator: " ") }
        let all = cells([2, -1.4, 0.3, 0.2, 0.1, -3, 4, 0, -5])
        // Not everybody the best duel, but the best for the team; the own one first.
        let plan = DraftPlan.of(all, own: "Stu")
        expect(text(plan), "STU>EDGAR TICK>SURGE COLT>RICO")
        expect(plan?.pairs.map(\.own), [true, false, false])
        expect(plan?.avoid, "SURGE")
        expect(text(DraftPlan.of(all, own: "COLT")), "COLT>RICO STU>EDGAR TICK>SURGE")
        expect(DraftPlan.of(all, own: "COLT")?.avoid, "EDGAR")
        expect(text(DraftPlan.of(all, own: nil)), "STU>EDGAR TICK>SURGE COLT>RICO")
        expect(DraftPlan.of(all, own: nil)?.avoid, nil)
        expect(DraftPlan.of(Array(all.dropLast()), own: "STU"), nil)
        expect(DraftPlan.of(cells([4, 4.1, 4.2, 0.1, 0.2, 0, -3, -3, -3.1]), own: "STU"), nil, "it makes no difference")
        expect(DraftPlan.of([], own: "GUS"), nil)
    }
    test("model with build") {
        let missing = OwnedGear(powers: ["GUS": 11], missing: ["GUS": "s"])
        let m = HudModel.from(HudScenes.payload("pick", english: false), english: false, elo: nil, gear: missing)
        expect(m.kit("GUS").count, 2)
        expect(m.dressed(build: true).top.reason, "Star Power fehlt dir")
        expect(m.dressed(build: false).top.reason, "Gut gegen Berry")
        expect(m.dressed(build: false).kits.isEmpty, true)
        expect(HudModel.from(HudScenes.payload("enemy", english: false), english: false, elo: nil).kits.isEmpty, true, "not on the other team's turn")
        let done = HudModel.from(HudScenes.payload("done", english: false), english: false, elo: SetElo(stakes: [48, 31, -22, -41]))
        expect(done.own, "GUS")
        expect(done.ownKit.count, 2, "the Hypercharge is no choice")
        expect(done.team.allSatisfy { $0.kit.count == 2 }, true)
        expect(done.team.map(\.key), ["MANDY", "MAX", "GUS"])
        expect(done.team.map(\.own), [false, false, true])
        expect(done.team.map(\.dim), [true, true, false])
        expect(done.dressed(build: false).team.isEmpty, true)
        var p = HudScenes.payload("done", english: false)
        p.myBlueSlot = nil
        let open = HudModel.from(p, english: false, elo: nil)
        expect(open.anyBuild && open.team.count == 3 && !open.team.contains { $0.own || $0.dim }, true, "nobody stands out if the own pick is not known")
        expect(done.plan?.pairs.count, 3)
        expect(done.plan?.pairs.first?.blue, "GUS")
        // The set is over: only its result, no hints for a match that is played.
        let over = HudModel.from(HudScenes.payload("done", english: false), english: false, elo: SetElo(stakes: [48, 31, -22, -41], score: "2:1", real: 33), last: LastSet(score: "2:1", elo: 33, exact: true, after: 9241, at: Date()))
        expect(over.title, "Satz gewonnen")
        expect(over.ends.map(\.eloText), ["+33"])
        expect(over.after, 9241)
        expect(over.plan == nil && over.team.isEmpty, true)
        let last = LastSet(score: "1:2", elo: -97, exact: false, after: nil, at: Date())
        expect(last.eloText, "−97")
        expect(HudModel.from(HudScenes.payload("wait", english: false), english: false, elo: nil, last: last).last, last)
        expect(HudModel.from(HudScenes.payload("wait", english: false), english: false, elo: nil, last: LastSet(score: "1:2", elo: -97, exact: false, after: nil, at: Date(timeIntervalSinceNow: -50_000))).last, nil)
    }
}

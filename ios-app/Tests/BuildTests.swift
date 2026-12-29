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
        let all = [d("GUS", "BERRY", 4.1), d("GUS", "PEARL", -1.8), d("GUS", "NAJIA", 1.2), d("MAX", "PEARL", -3.1), d("MAX", "BERRY", 5)]
        expect(DraftPlan.of(all, own: "Gus")?.rows, [
            .init(kind: .target, key: "BERRY", other: nil, points: 4.1), .init(kind: .avoid, key: "PEARL", other: nil, points: -1.8),
            .init(kind: .protect, key: "MAX", other: "PEARL", points: -3.1)
        ])
        expect(DraftPlan.of(all, own: nil)?.rows, [.init(kind: .target, key: "BERRY", other: "MAX", points: 5), .init(kind: .protect, key: "MAX", other: "PEARL", points: -3.1)])
        expect(DraftPlan.of([d("GUS", "BERRY", 0.9), d("MAX", "BERRY", -0.9)], own: "GUS"), nil, "nothing is clear")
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
        expect(done.plan?.rows.map(\.kind), [.target, .avoid, .protect])
    }
}

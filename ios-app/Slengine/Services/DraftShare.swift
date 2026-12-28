import Foundation

/// Finished drafts for a better Slengine, only while the player has switched it on (`SlengineSettings.shareDrafts`)
/// and only those whose pick order was seen completely. The random numbers stay on the phone, so that the player can
/// delete the drafts again. Same as Android `DraftShare.kt`.
@MainActor
final class DraftShare: ObservableObject {
    private struct Shared { let id: String; let draft: DraftSnapshot; let startMs: Int64; let rank: Int? }

    private static let idsKey = "slengine.shared.drafts.v1"
    /// The server deletes at most 500 at once.
    private static let maxIDs = 500
    /// Long enough that a last pick taken back again is not sent.
    private static let wait: UInt64 = 20_000_000_000
    private static let endpoint = "https://slesdrafts.com/.netlify/functions/bs-draft"

    @Published private(set) var ids = UserDefaults.standard.stringArray(forKey: DraftShare.idsKey) ?? []
    var allowed: () -> Bool = { false }
    private var current: Shared?
    private var waiting: Task<Void, Never>?

    /// Called with every payload of a finished draft; a pick that is taken back replaces it.
    func finished(_ draft: DraftSnapshot, rank: Int?) {
        guard let order = draft.order, allowed() else { return }
        if let old = current, old.draft.order == order, old.draft.mapKey == draft.mapKey { return }
        // Corrected within the waiting time: the same draft, not a second one.
        let same = waiting != nil && current?.draft.mapKey == draft.mapKey ? current?.id : nil
        if same != nil { waiting?.cancel() }
        let s = Shared(id: same ?? UUID().uuidString.lowercased(), draft: draft, startMs: Int64(Date().timeIntervalSince1970 * 1000), rank: rank)
        current = s
        waiting = Task { [weak self] in
            try? await Task.sleep(nanoseconds: Self.wait)
            guard !Task.isCancelled, let self else { return }
            self.waiting = nil
            await self.send(s)
        }
    }

    /// The set of `draft` is over and all six brawlers were found in the battle log.
    func result(_ draft: DraftSnapshot, won: Bool, score: String?) {
        guard let s = current, s.draft.mapKey == draft.mapKey, s.draft.bluePicks == draft.bluePicks, s.draft.redPicks == draft.redPicks else { return }
        waiting?.cancel()
        waiting = nil
        Task { await send(s, won: won, score: score) }
    }

    /// The next draft may have the same brawlers on the same map.
    func newDraft() {
        guard let s = current else { return }
        current = nil
        guard let w = waiting else { return }
        w.cancel()
        waiting = nil
        Task { await send(s) }
    }

    private func send(_ s: Shared, won: Bool? = nil, score: String? = nil) async {
        let version = Bundle.main.object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String ?? ""
        guard allowed(), let body = SharedDraft.body(id: s.id, draft: s.draft, startMs: s.startMs, rank: s.rank, version: version, won: won, score: score) else { return }
        if !ids.contains(s.id) {
            ids = Array((ids + [s.id]).suffix(Self.maxIDs))
            UserDefaults.standard.set(ids, forKey: Self.idsKey)
        }
        _ = await Self.post(Self.endpoint, body)
    }

    /// Deletes everything this phone has shared.
    func deleteAll() async -> Bool {
        waiting?.cancel()
        waiting = nil
        current = nil
        let all = ids
        guard !all.isEmpty else { return true }
        guard await Self.post(Self.endpoint + "?weg=1", ["ids": all]) else { return false }
        ids.removeAll { all.contains($0) }
        UserDefaults.standard.set(ids, forKey: Self.idsKey)
        return true
    }

    private static func post(_ address: String, _ body: [String: Any]) async -> Bool {
        guard let url = URL(string: address), let data = try? JSONSerialization.data(withJSONObject: body) else { return false }
        var req = URLRequest(url: url, timeoutInterval: 15)
        req.httpMethod = "POST"
        req.setValue("application/json", forHTTPHeaderField: "Content-Type")
        req.httpBody = data
        SlesdraftsApp.tag(&req)
        guard let (answer, response) = try? await URLSession.shared.data(for: req), (response as? HTTPURLResponse)?.statusCode == 200 else { return false }
        return ((try? JSONSerialization.jsonObject(with: answer)) as? [String: Any])?["ok"] as? Bool == true
    }
}

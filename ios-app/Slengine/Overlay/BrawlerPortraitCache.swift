import Foundation
import CoreImage
import UIKit

/// Fast memory + disk cache for Brawlify brawler portraits AND Brawl Stars map thumbnails.
/// Used both by the CoreGraphics Floating PiP HUD (`FloatingPiPController`)
/// and SwiftUI views (`BrawlerPortraitView`, `DraftBoardView`, `MapPickerSheet`).
@MainActor
final class BrawlerPortraitCache: ObservableObject {
    static let shared = BrawlerPortraitCache()

    @Published private(set) var revision: Int = 0

    private let memoryCache = NSCache<NSString, UIImage>()
    private var inFlightKeys = Set<String>()
    /// Negative cache of keys confirmed absent on disk so 8 FPS PiP renders never repeatedly stat missing files on MainActor!
    private var missingDiskKeys = Set<String>()
    private let portraitDir: URL?
    private let mapDir: URL?
    private let figureDir: URL?

    private init() {
        memoryCache.countLimit = 320
        if let caches = FileManager.default.urls(for: .cachesDirectory, in: .userDomainMask).first {
            let pDir = caches.appendingPathComponent("brawler-portraits", isDirectory: true)
            let mDir = caches.appendingPathComponent("map-thumbs", isDirectory: true)
            try? FileManager.default.createDirectory(at: pDir, withIntermediateDirectories: true)
            try? FileManager.default.createDirectory(at: mDir, withIntermediateDirectories: true)
            self.portraitDir = pDir
            self.mapDir = mDir
            let fDir = caches.appendingPathComponent("brawler-figures", isDirectory: true)
            try? FileManager.default.createDirectory(at: fDir, withIntermediateDirectories: true)
            self.figureDir = fDir
        } else {
            self.portraitDir = nil
            self.mapDir = nil
            self.figureDir = nil
        }
    }

    // MARK: - Brawler Portraits

    func cachedImage(for rawKey: String) -> UIImage? {
        let key = BrawlerCatalog.canonicalKey(rawKey)
        let cacheId = "b:\(key)"
        if let img = memoryCache.object(forKey: cacheId as NSString) {
            return img
        }
        guard !missingDiskKeys.contains(cacheId) else { return nil }
        if let fileURL = portraitDir?.appendingPathComponent("\(key).png"),
           let data = try? Data(contentsOf: fileURL),
           let img = UIImage(data: data) {
            memoryCache.setObject(img, forKey: cacheId as NSString)
            return img
        }
        missingDiskKeys.insert(cacheId)
        return nil
    }

    func prefetch(keys: [String], onLoaded: (() -> Void)? = nil) {
        let uniqueKeys = Set(keys.map { BrawlerCatalog.canonicalKey($0) })
        for key in uniqueKeys {
            let cacheId = "b:\(key)"
            guard cachedImage(for: key) == nil, !inFlightKeys.contains(cacheId),
                  let url = BrawlerCatalog.portraitURL(for: key) else { continue }
            download(url: url, cacheId: cacheId, diskURL: portraitDir?.appendingPathComponent("\(key).png"), onLoaded: onLoaded)
        }
    }

    // MARK: - Full-body figures

    func cachedFigure(for rawKey: String) -> UIImage? {
        let key = BrawlerCatalog.canonicalKey(rawKey)
        let cacheId = "f:\(key)"
        if let img = memoryCache.object(forKey: cacheId as NSString) { return img }
        guard !missingDiskKeys.contains(cacheId) else { return nil }
        if let fileURL = figureDir?.appendingPathComponent("\(key).png"), let data = try? Data(contentsOf: fileURL), let img = UIImage(data: data) {
            memoryCache.setObject(img, forKey: cacheId as NSString)
            return img
        }
        missingDiskKeys.insert(cacheId)
        return nil
    }

    func prefetchFigures(keys: [String], onLoaded: (() -> Void)? = nil) {
        for key in Set(keys.map({ BrawlerCatalog.canonicalKey($0) })) {
            let cacheId = "f:\(key)"
            guard !inFlightKeys.contains(cacheId), cachedFigure(for: key) == nil, let figure = FigureCatalog.of(key) else { continue }
            download(url: figure.url, cacheId: cacheId, diskURL: figureDir?.appendingPathComponent("\(key).png"), onLoaded: onLoaded)
        }
    }

    // MARK: - Gadget, Star Power and Hypercharge icons

    private func partFile(_ url: String) -> URL? { figureDir?.appendingPathComponent("part-" + (url as NSString).lastPathComponent) }

    /// `grey` = the player does not own it.
    func cachedPart(_ url: String, grey: Bool) -> UIImage? {
        let cacheId = "t:\(url)"
        if grey, let img = memoryCache.object(forKey: "g\(cacheId)" as NSString) { return img }
        var found = memoryCache.object(forKey: cacheId as NSString)
        if found == nil, !missingDiskKeys.contains(cacheId) {
            if let file = partFile(url), let data = try? Data(contentsOf: file), let img = UIImage(data: data) {
                memoryCache.setObject(img, forKey: cacheId as NSString)
                found = img
            } else { missingDiskKeys.insert(cacheId) }
        }
        guard grey, let img = found else { return found }
        let plain = Self.withoutColor(img) ?? img
        memoryCache.setObject(plain, forKey: "g\(cacheId)" as NSString)
        return plain
    }

    private static func withoutColor(_ img: UIImage) -> UIImage? {
        guard let input = CIImage(image: img), let filter = CIFilter(name: "CIColorControls") else { return nil }
        filter.setValue(input, forKey: kCIInputImageKey)
        filter.setValue(0, forKey: kCIInputSaturationKey)
        guard let out = filter.outputImage, let cg = CIContext().createCGImage(out, from: input.extent) else { return nil }
        return UIImage(cgImage: cg)
    }

    /// The icon with the rainbow edge comes from our server; if it is not there the plain one is loaded.
    func prefetchParts(_ parts: [(url: String, plain: String)], onLoaded: (() -> Void)? = nil) {
        for address in Set(parts.flatMap { [$0.url, $0.plain] }) {
            let cacheId = "t:\(address)"
            guard !inFlightKeys.contains(cacheId), cachedPart(address, grey: false) == nil, let url = URL(string: address) else { continue }
            download(url: url, cacheId: cacheId, diskURL: partFile(address), onLoaded: onLoaded)
        }
    }

    // MARK: - Map Thumbnails

    func cachedMapImage(for rawMapKey: String) -> UIImage? {
        let key = BrawlerCatalog.normalizeKey(rawMapKey)
        guard !key.isEmpty else { return nil }
        let cacheId = "m:\(key)"
        if let img = memoryCache.object(forKey: cacheId as NSString) {
            return img
        }
        guard !missingDiskKeys.contains(cacheId) else { return nil }
        if let fileURL = mapDir?.appendingPathComponent("\(key).png"),
           let data = try? Data(contentsOf: fileURL),
           let img = UIImage(data: data) {
            memoryCache.setObject(img, forKey: cacheId as NSString)
            return img
        }
        missingDiskKeys.insert(cacheId)
        return nil
    }

    func prefetchMap(key rawMapKey: String, onLoaded: (() -> Void)? = nil) {
        let key = BrawlerCatalog.normalizeKey(rawMapKey)
        guard !key.isEmpty else { return }
        let cacheId = "m:\(key)"
        guard cachedMapImage(for: key) == nil, !inFlightKeys.contains(cacheId),
              let url = MapCatalog.imageURL(forKey: key) else { return }
        download(url: url, cacheId: cacheId, diskURL: mapDir?.appendingPathComponent("\(key).png"), onLoaded: onLoaded)
    }

    /// Pre-warms all 29 ranked map thumbnails quietly into disk/RAM cache on launch
    /// so Map Picker and PiP HUD never show placeholder boxes.
    func prefetchAllMaps() {
        for map in MapCatalog.shared.maps {
            prefetchMap(key: map.key)
        }
    }

    /// Quietly warms all brawler portraits into the disk cache in small staggered batches
    /// on launch so live PiP & Draft Board icons appear instantaneously without flicker.
    func prefetchAllBrawlers() {
        let allKeys = BrawlerCatalog.sortedAlphabetically.map(\.key)
        Task.detached(priority: .utility) {
            for (index, key) in allKeys.enumerated() {
                await MainActor.run {
                    BrawlerPortraitCache.shared.prefetch(keys: [key])
                }
                if index % 8 == 7 {
                    try? await Task.sleep(nanoseconds: 180_000_000)
                }
            }
        }
    }

    // MARK: - Shared Downloader

    private func download(url: URL, cacheId: String, diskURL: URL?, onLoaded: (() -> Void)?) {
        inFlightKeys.insert(cacheId)
        Task { [weak self] in
            defer {
                Task { @MainActor in
                    self?.inFlightKeys.remove(cacheId)
                }
            }
            do {
                var req = URLRequest(url: url)
                req.timeoutInterval = 10
                SlesdraftsApp.tag(&req)
                let (data, response) = try await URLSession.shared.data(for: req)
                guard let http = response as? HTTPURLResponse,
                      (200..<300).contains(http.statusCode),
                      let img = UIImage(data: data) else { return }

                // Write PNG cache to disk OFF the main thread so PiP animations never hitch on flash I/O!
                if let diskURL {
                    try? data.write(to: diskURL, options: .atomic)
                }

                await MainActor.run {
                    self?.missingDiskKeys.remove(cacheId)
                    self?.memoryCache.setObject(img, forKey: cacheId as NSString)
                    self?.revision &+= 1
                    onLoaded?()
                }
            } catch {
                // Keep clean fallback
            }
        }
    }
}

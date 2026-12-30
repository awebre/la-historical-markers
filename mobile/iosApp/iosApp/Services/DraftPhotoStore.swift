import Foundation
import ImageIO
import UIKit

/// Stores local photo copies for unsent offline marker drafts inside Application Support
/// (excluded from iCloud backups) so drafts survive app restarts and bad cell service.
final class DraftPhotoStore {
    static let shared = DraftPhotoStore()

    private let fileManager = FileManager.default
    private let directoryURL: URL
    private let thumbnailCache = NSCache<NSString, UIImage>()

    private init() {
        thumbnailCache.countLimit = 64
        let base = fileManager.urls(for: .applicationSupportDirectory, in: .userDomainMask).first
            ?? fileManager.temporaryDirectory
        var dir = base.appendingPathComponent("draft-photos", isDirectory: true)
        if !fileManager.fileExists(atPath: dir.path) {
            try? fileManager.createDirectory(at: dir, withIntermediateDirectories: true)
        }
        var resourceValues = URLResourceValues()
        resourceValues.isExcludedFromBackup = true
        try? dir.setResourceValues(resourceValues)
        self.directoryURL = dir
    }

    private func fileURL(for fileName: String) -> URL {
        let safeName = URL(fileURLWithPath: fileName).lastPathComponent
        return directoryURL.appendingPathComponent(safeName, isDirectory: false)
    }

    @discardableResult
    func savePhotoData(_ data: Data, preferredId: String) -> String? {
        let cleanId = preferredId
            .trimmingCharacters(in: .whitespacesAndNewlines)
            .replacingOccurrences(of: "/", with: "_")
        let name = cleanId.isEmpty ? "\(UUID().uuidString.lowercased()).img" : "\(cleanId).img"
        let url = fileURL(for: name)
        do {
            try data.write(to: url, options: [.atomic])
            thumbnailCache.removeObject(forKey: name as NSString)
            return name
        } catch {
            return nil
        }
    }

    func loadData(fileName: String) -> Data? {
        let url = fileURL(for: fileName)
        return try? Data(contentsOf: url)
    }

    func loadImage(fileName: String) -> UIImage? {
        guard let data = loadData(fileName: fileName) else { return nil }
        return UIImage(data: data)
    }

    /// Loads a downsampled, cached thumbnail suitable for list cards so SwiftUI redraws
    /// never re-decode full-resolution camera photos on the main thread.
    func loadThumbnail(fileName: String, maxPixelSize: CGFloat = 144) -> UIImage? {
        let key = "\(fileName)#\(Int(maxPixelSize))" as NSString
        if let cached = thumbnailCache.object(forKey: key) {
            return cached
        }
        let url = fileURL(for: fileName)
        guard let source = CGImageSourceCreateWithURL(url as CFURL, nil) else {
            return nil
        }
        let options: [CFString: Any] = [
            kCGImageSourceCreateThumbnailFromImageAlways: true,
            kCGImageSourceCreateThumbnailWithTransform: true,
            kCGImageSourceShouldCacheImmediately: true,
            kCGImageSourceThumbnailMaxPixelSize: maxPixelSize,
        ]
        guard let cgImage = CGImageSourceCreateThumbnailAtIndex(source, 0, options as CFDictionary) else {
            return nil
        }
        let image = UIImage(cgImage: cgImage)
        thumbnailCache.setObject(image, forKey: key)
        return image
    }

    func deletePhoto(fileName: String) {
        let url = fileURL(for: fileName)
        try? fileManager.removeItem(at: url)
        thumbnailCache.removeAllObjects()
    }

    func deletePhotos(fileNames: [String]) {
        for fileName in fileNames where !fileName.isEmpty {
            let url = fileURL(for: fileName)
            try? fileManager.removeItem(at: url)
        }
        if !fileNames.isEmpty {
            thumbnailCache.removeAllObjects()
        }
    }
}

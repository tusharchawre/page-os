import CryptoKit
import Foundation
@preconcurrency import ReadiumShared
@preconcurrency import ReadiumStreamer
import UIKit

enum ImportResult: Sendable {
    case added(Book)
    case duplicate(Book)
    case invalid(String)
}

/// Port of Android's ReadiumBookImporter: copy + SHA-256, dedupe, parse title/author/language/cover,
/// cover → JPEG ≤1200 px. An invalid file leaves nothing behind.
enum BookImporter {
    static func importBook(_ source: URL, db: AppDatabase = .shared) async -> ImportResult {
        let name = source.lastPathComponent
        let scoped = source.startAccessingSecurityScopedResource()
        defer { if scoped { source.stopAccessingSecurityScopedResource() } }
        let temp = FileManager.default.temporaryDirectory.appendingPathComponent("import-\(UUID().uuidString).epub")
        defer { try? FileManager.default.removeItem(at: temp) }
        do {
            try FileManager.default.copyItem(at: source, to: temp)
            let hash = try sha256(temp)
            if let existing = try await db.book(hash: hash) { return .duplicate(existing) }
            guard let parsed = await parse(temp) else { return .invalid(name) }
            let id = UUID().uuidString.lowercased()
            let bookFile = Storage.books.appendingPathComponent("\(id).epub")
            let coverFile = Storage.covers.appendingPathComponent("\(id).jpg")
            try FileManager.default.moveItem(at: temp, to: bookFile)
            var coverPath: String?
            if let cover = parsed.cover, let jpeg = scaled(cover).jpegData(compressionQuality: 0.9) {
                try jpeg.write(to: coverFile)
                coverPath = coverFile.path
            }
            let book = Book(id: id, title: parsed.title ?? fallbackTitle(name), author: parsed.author, filePath: bookFile.path,
                            coverPath: coverPath, fileHash: hash, addedAt: nowMs(), language: parsed.language)
            do { try await db.save(book) } catch {
                try? FileManager.default.removeItem(at: bookFile)
                try? FileManager.default.removeItem(at: coverFile)
                throw error
            }
            return .added(book)
        } catch {
            return .invalid(name)
        }
    }

    private struct Parsed { var title, author, language: String?; var cover: UIImage? }

    private static func parse(_ file: URL) async -> Parsed? {
        guard let fileURL = FileURL(url: file) else { return nil }
        let http = DefaultHTTPClient()
        let retriever = AssetRetriever(httpClient: http)
        let opener = PublicationOpener(parser: DefaultPublicationParser(httpClient: http, assetRetriever: retriever, pdfFactory: DefaultPDFDocumentFactory()))
        guard case let .success(asset) = await retriever.retrieve(url: fileURL),
              case let .success(pub) = await opener.open(asset: asset, allowUserInteraction: false) else { return nil }
        defer { pub.close() }
        guard !pub.readingOrder.isEmpty else { return nil }
        let m = pub.metadata
        let authors = m.authors.map(\.name).filter { !$0.trimmingCharacters(in: .whitespaces).isEmpty }.joined(separator: ", ")
        let cover = (try? await pub.cover().get()) ?? nil
        return Parsed(title: m.title.flatMap { $0.trimmingCharacters(in: .whitespaces).isEmpty ? nil : $0 },
                      author: authors.isEmpty ? nil : authors, language: m.languages.first, cover: cover)
    }

    private static func sha256(_ url: URL) throws -> String {
        let h = try FileHandle(forReadingFrom: url)
        defer { try? h.close() }
        var hasher = SHA256()
        while let chunk = try h.read(upToCount: 1 << 16), !chunk.isEmpty { hasher.update(data: chunk) }
        return hasher.finalize().map { String(format: "%02x", $0) }.joined()
    }

    private static func scaled(_ image: UIImage) -> UIImage {
        let (w, h) = scaledSize(Int(image.size.width * image.scale), Int(image.size.height * image.scale), maxSide: 1200)
        let format = UIGraphicsImageRendererFormat()
        format.scale = 1
        return UIGraphicsImageRenderer(size: CGSize(width: w, height: h), format: format).image { _ in
            image.draw(in: CGRect(x: 0, y: 0, width: w, height: h))
        }
    }
}

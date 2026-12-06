import Foundation
import Observation
import os

/// What sync is doing right now, for the Library ("Getting Dune from your phone…"); nil: nothing.
@MainActor @Observable
final class SyncStatus {
    static let shared = SyncStatus()
    var message: String?
}

/// Syncs the library with Focus Protocol (FP) on this Mac, which carries it to the phone
/// (docs/MAC_PORT.md §9): FP's server answers on the loopback. Every 20 s while PageOS runs, and
/// soon after a change here. Nothing happens while FP isn't running.
actor SyncClient {
    static let shared = SyncClient()

    /// FP's loopback server; PAGEOS_FP_URL points a test run at another one.
    private static let base = ProcessInfo.processInfo.environment["PAGEOS_FP_URL"] ?? "http://127.0.0.1:47300"
    private let api = URL(string: "\(base)/api/reading")!
    private let status = URL(string: "\(base)/api/status")!
    private let store = SyncStore(db: .shared)
    private let log = Logger(subsystem: "app.pageos", category: "sync")
    private let defaults = UserDefaults.standard
    private var loop: Task<Void, Never>?
    private var running = false
    private let session: URLSession = {
        let c = URLSessionConfiguration.ephemeral
        c.timeoutIntervalForRequest = 10
        c.timeoutIntervalForResource = 300
        return URLSession(configuration: c)
    }()

    /// This Mac's changes are sent from here on (its clock, ms).
    private var pushedAt: Int64 {
        get { Int64(defaults.integer(forKey: "sync.pushedAt")) }
        set { defaults.set(Int(newValue), forKey: "sync.pushedAt") }
    }

    /// FP's change number already taken in.
    private var pulled: Int {
        get { defaults.integer(forKey: "sync.pulled") }
        set { defaults.set(newValue, forKey: "sync.pulled") }
    }

    func start() {
        guard loop == nil else { return }
        loop = Task {
            while !Task.isCancelled {
                await syncOnce()
                try? await Task.sleep(for: .seconds(20))
            }
        }
    }

    /// After a local change (a closed session, a highlight): sync in a few seconds.
    nonisolated func soon() {
        Task {
            try? await Task.sleep(for: .seconds(3))
            await syncOnce()
        }
    }

    func syncOnce() async {
        guard !running else { return }
        running = true
        defer { running = false }
        guard await fpIsRunning() else { return }
        do {
            try await push()
            let onMac = try await serverHashes()
            try await sendFiles(missingOn: onMac)
            try await pull()
        } catch {
            log.error("sync: \(error.localizedDescription, privacy: .public)")
        }
    }

    private func fpIsRunning() async -> Bool {
        guard let (data, _) = try? await session.data(from: status),
              let body = try? JSONSerialization.jsonObject(with: data) as? [String: Any] else { return false }
        return body["app"] as? String == "focus-protocol"
    }

    private func push() async throws {
        let now = nowMs()
        let changes = try await store.changes(since: pushedAt)
        if !changes.isEmpty {
            var req = URLRequest(url: api.appendingPathComponent("push"))
            req.httpMethod = "POST"
            req.setValue("application/json", forHTTPHeaderField: "content-type")
            req.httpBody = try JSONEncoder().encode(changes)
            _ = try await call(req)
        }
        pushedAt = now
    }

    private func serverHashes() async throws -> Set<String> {
        let body = try await call(URLRequest(url: api.appendingPathComponent("files")))
        return Set(body["hashes"] as? [String] ?? [])
    }

    /// This Mac's books FP doesn't have a file for, so the phone can fetch them.
    private func sendFiles(missingOn onMac: Set<String>) async throws {
        let books = try await store.db.writer.read { try Book.fetchAll($0) }
        for b in books where !onMac.contains(b.fileHash) {
            var req = URLRequest(url: fileURL(b.fileHash))
            req.httpMethod = "PUT"
            req.setValue("application/epub+zip", forHTTPHeaderField: "content-type")
            _ = try? await session.upload(for: req, fromFile: URL(fileURLWithPath: b.filePath))
        }
    }

    private func pull() async throws {
        var comps = URLComponents(url: api.appendingPathComponent("pull"), resolvingAgainstBaseURL: false)!
        comps.queryItems = [URLQueryItem(name: "since", value: String(pulled))]
        let (data, response) = try await session.data(from: comps.url!)
        guard (response as? HTTPURLResponse)?.statusCode == 200 else { throw SyncError.http((response as? HTTPURLResponse)?.statusCode ?? 0) }
        struct Pulled: Decodable { let next: Int; let payload: SyncPayload; let hashes: [String] }
        let body = try JSONDecoder().decode(Pulled.self, from: data)
        if body.payload.isEmpty { pulled = body.next; return }

        // Files for new books, from FP (the phone sent them).
        let have = Set(try await store.hashes())
        let onMac = Set(body.hashes)
        let arriving = (body.payload.books ?? []).filter { $0.deleted != 1 && !have.contains($0.fileHash) && onMac.contains($0.fileHash) }
        await show(arriving.first.map { "Getting \($0.title ?? "a book") from your phone…" + (arriving.count > 1 ? " (\(arriving.count) books)" : "") })
        for b in arriving {
            let dest = SyncStore.incoming.appendingPathComponent("\(b.fileHash).epub")
            if FileManager.default.fileExists(atPath: dest.path) { continue }
            if let (tmp, resp) = try? await session.download(from: fileURL(b.fileHash)),
               (resp as? HTTPURLResponse)?.statusCode == 200 {
                try? FileManager.default.moveItem(at: tmp, to: dest)
            }
        }
        let result: (applied: Int, missing: Set<String>)
        do { result = try await store.apply(body.payload) } catch { await show(nil); throw error }
        await show(nil)
        if result.applied > 0 { log.info("sync: \(result.applied) changes from the phone") }
        // A book whose file hasn't reached FP yet: the same rows again next time.
        if result.missing.isEmpty { pulled = body.next }
    }

    private func show(_ message: String?) async {
        await MainActor.run { SyncStatus.shared.message = message }
    }

    private func fileURL(_ hash: String) -> URL {
        var comps = URLComponents(url: api.appendingPathComponent("file"), resolvingAgainstBaseURL: false)!
        comps.queryItems = [URLQueryItem(name: "hash", value: hash)]
        return comps.url!
    }

    @discardableResult
    private func call(_ req: URLRequest) async throws -> [String: Any] {
        let (data, response) = try await session.data(for: req)
        let body = (try? JSONSerialization.jsonObject(with: data) as? [String: Any]) ?? [:]
        guard (response as? HTTPURLResponse)?.statusCode == 200, body["ok"] as? Bool == true else {
            throw SyncError.server(body["error"] as? String ?? "HTTP \((response as? HTTPURLResponse)?.statusCode ?? 0)")
        }
        return body
    }

    enum SyncError: LocalizedError {
        case http(Int), server(String)
        var errorDescription: String? {
            switch self {
            case let .http(code): "HTTP \(code)"
            case let .server(message): message
            }
        }
    }
}

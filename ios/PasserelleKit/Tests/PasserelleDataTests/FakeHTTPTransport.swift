import Foundation
#if canImport(FoundationNetworking)
import FoundationNetworking
#endif
@testable import PasserelleData

final class FakeHTTPTransport: HTTPTransport, @unchecked Sendable {
    typealias Handler = @Sendable (URLRequest) throws -> (Data, HTTPURLResponse)

    private let lock = NSLock()
    private var _recordedRequests: [URLRequest] = []
    private var handlers: [Handler] = []
    private var fallbackHandler: Handler?

    var recordedRequests: [URLRequest] {
        lock.lock()
        defer { lock.unlock() }
        return _recordedRequests
    }

    func enqueue(
        statusCode: Int,
        json: String,
        headers: [String: String] = ["Content-Type": "application/json"]
    ) {
        let data = Data(json.utf8)
        enqueue(statusCode: statusCode, data: data, headers: headers)
    }

    func enqueue(
        statusCode: Int,
        data: Data = Data(),
        headers: [String: String] = [:]
    ) {
        enqueueHandler { request in
            let url = request.url ?? URL(string: "https://example.invalid")!
            let response = HTTPURLResponse(
                url: url,
                statusCode: statusCode,
                httpVersion: "HTTP/1.1",
                headerFields: headers
            )!
            return (data, response)
        }
    }

    func enqueueError(_ error: Error) {
        enqueueHandler { _ in
            throw error
        }
    }

    func enqueueHandler(_ handler: @escaping Handler) {
        lock.lock()
        defer { lock.unlock() }
        handlers.append(handler)
    }

    func setFallbackHandler(_ handler: @escaping Handler) {
        lock.lock()
        defer { lock.unlock() }
        fallbackHandler = handler
    }

    func send(_ request: URLRequest) async throws -> (Data, HTTPURLResponse) {
        let handler: Handler? = lock.withLock {
            _recordedRequests.append(request)
            if !handlers.isEmpty {
                return handlers.removeFirst()
            }
            return fallbackHandler
        }
        guard let handler else {
            let url = request.url ?? URL(string: "https://example.invalid")!
            let response = HTTPURLResponse(
                url: url,
                statusCode: 500,
                httpVersion: "HTTP/1.1",
                headerFields: nil
            )!
            return (Data("{\"code\":\"INTERNAL_ERROR\",\"message\":\"No stubbed response\"}".utf8), response)
        }
        return try handler(request)
    }
}

func makeTestJWT(exp: Int64) -> String {
    let header = Data("{\"alg\":\"HS256\",\"typ\":\"JWT\"}".utf8).base64EncodedString()
        .replacingOccurrences(of: "+", with: "-")
        .replacingOccurrences(of: "/", with: "_")
        .replacingOccurrences(of: "=", with: "")
    let payload = Data("{\"sub\":\"u-1\",\"exp\":\(exp)}".utf8).base64EncodedString()
        .replacingOccurrences(of: "+", with: "-")
        .replacingOccurrences(of: "/", with: "_")
        .replacingOccurrences(of: "=", with: "")
    return "\(header).\(payload).signature"
}

private extension NSLock {
    func withLock<T>(_ body: () -> T) -> T {
        lock()
        defer { unlock() }
        return body()
    }
}

import Foundation

private extension NSLock {
    func withLock<T>(_ body: () -> T) -> T {
        lock()
        defer { unlock() }
        return body()
    }
}

/// Thread-safe one-off UI event broadcaster backed by `AsyncStream` with zero replay.
public final class EventBroadcaster<Event: Sendable>: @unchecked Sendable {
    private let lock = NSLock()
    private var continuations: [UUID: AsyncStream<Event>.Continuation] = [:]

    public init() {}

    /// Creates a new zero-replay stream that receives only events emitted after subscription.
    public func stream(
        bufferingPolicy: AsyncStream<Event>.Continuation.BufferingPolicy = .bufferingNewest(16)
    ) -> AsyncStream<Event> {
        let id = UUID()
        return AsyncStream(bufferingPolicy: bufferingPolicy) { continuation in
            lock.withLock {
                continuations[id] = continuation
            }
            continuation.onTermination = { [weak self] _ in
                self?.removeContinuation(id: id)
            }
        }
    }

    /// Broadcasts a one-off event to all currently active stream subscribers.
    public func emit(_ event: Event) {
        let active: [AsyncStream<Event>.Continuation] = lock.withLock {
            Array(continuations.values)
        }
        for continuation in active {
            continuation.yield(event)
        }
    }

    /// Completes all active streams, typically called when the owning ViewModel deinitializes.
    public func finish() {
        let active: [AsyncStream<Event>.Continuation] = lock.withLock {
            let values = Array(continuations.values)
            continuations.removeAll()
            return values
        }
        for continuation in active {
            continuation.finish()
        }
    }

    private func removeContinuation(id: UUID) {
        lock.withLock {
            _ = continuations.removeValue(forKey: id)
        }
    }
}

/// Thread-safe bag for tracking and cancelling unstructured `Task` handles cleanly from `deinit`.
internal final class ObservationTaskBag: @unchecked Sendable {
    private let lock = NSLock()
    private var tasks: [UUID: Task<Void, Never>] = [:]

    init() {}

    func store(_ task: Task<Void, Never>) {
        let id = UUID()
        lock.withLock {
            tasks[id] = task
        }
    }

    func cancelAll() {
        let current: [Task<Void, Never>] = lock.withLock {
            let values = Array(tasks.values)
            tasks.removeAll()
            return values
        }
        for task in current {
            task.cancel()
        }
    }
}

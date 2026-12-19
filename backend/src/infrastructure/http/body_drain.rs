//! Middleware that drains unread request bodies after early responses on streaming upload routes.
//!
//! When an upload handler or auth extractor rejects a request before reaching EOF (e.g. `401`,
//! `403`, `404`, `409`, `413`, `429`), dropping the request body causes Hyper to reset the TCP
//! connection while a reverse proxy (such as Nginx with `proxy_request_buffering off`) is still
//! streaming the upload. Nginx then discards the backend's JSON error and returns `502 Bad Gateway`.

use axum::body::{Body, BodyDataStream};
use axum::extract::Request;
use axum::http::StatusCode;
use axum::middleware::Next;
use axum::response::Response;
use futures::{Stream, StreamExt};
use std::pin::Pin;
use std::sync::{Arc, Mutex};
use std::task::{Context, Poll};
use std::time::Duration;

/// Maximum unread bytes drained for authenticated or non-rate-limited early errors.
pub const DEFAULT_MAX_DRAIN_BYTES: u64 = 64 * 1024 * 1024;
/// Maximum time spent draining unread bytes for authenticated or non-rate-limited early errors.
pub const DEFAULT_MAX_DRAIN_DURATION: Duration = Duration::from_secs(5);
/// Stricter cap for unauthenticated (`401`) or rate-limited (`429`) requests.
pub const UNAUTH_MAX_DRAIN_BYTES: u64 = 8 * 1024 * 1024;
/// Stricter timeout for unauthenticated (`401`) or rate-limited (`429`) requests.
pub const UNAUTH_MAX_DRAIN_DURATION: Duration = Duration::from_secs(2);

type StreamStash = Arc<Mutex<Option<BodyDataStream>>>;

/// Wraps a `BodyDataStream` and returns it to a shared stash if dropped before EOF.
struct RecoverableBodyStream {
    inner: Option<BodyDataStream>,
    stash: StreamStash,
    eof: bool,
}

impl Stream for RecoverableBodyStream {
    type Item = Result<axum::body::Bytes, axum::Error>;

    fn poll_next(mut self: Pin<&mut Self>, cx: &mut Context<'_>) -> Poll<Option<Self::Item>> {
        let Some(stream) = self.inner.as_mut() else {
            return Poll::Ready(None);
        };
        let poll = Pin::new(stream).poll_next(cx);
        if matches!(poll, Poll::Ready(None)) {
            self.eof = true;
        }
        poll
    }
}

impl Drop for RecoverableBodyStream {
    fn drop(&mut self) {
        if !self.eof
            && let Some(stream) = self.inner.take()
            && let Ok(mut guard) = self.stash.lock()
        {
            *guard = Some(stream);
        }
    }
}

/// Drains any unread request body left behind when a downstream extractor or handler returns early.
pub async fn drain_unread_body(req: Request, next: Next) -> Response {
    let (parts, body) = req.into_parts();
    let stash: StreamStash = Arc::new(Mutex::new(None));
    let wrapped = RecoverableBodyStream {
        inner: Some(body.into_data_stream()),
        stash: Arc::clone(&stash),
        eof: false,
    };
    let req = Request::from_parts(parts, Body::from_stream(wrapped));

    let response = next.run(req).await;

    let leftover = stash.lock().ok().and_then(|mut guard| guard.take());
    if let Some(stream) = leftover {
        let (max_bytes, max_duration) = if matches!(
            response.status(),
            StatusCode::UNAUTHORIZED | StatusCode::TOO_MANY_REQUESTS
        ) {
            (UNAUTH_MAX_DRAIN_BYTES, UNAUTH_MAX_DRAIN_DURATION)
        } else {
            (DEFAULT_MAX_DRAIN_BYTES, DEFAULT_MAX_DRAIN_DURATION)
        };
        let drained = drain_stream_bounded(stream, max_bytes, max_duration).await;
        tracing::debug!(
            status = %response.status(),
            drained_bytes = drained,
            "Drained unread upload body after early response"
        );
    }

    response
}

async fn drain_stream_bounded(
    mut stream: BodyDataStream,
    max_bytes: u64,
    max_duration: Duration,
) -> u64 {
    let mut drained = 0u64;
    let _ = tokio::time::timeout(max_duration, async {
        while let Some(Ok(chunk)) = stream.next().await {
            drained = drained.saturating_add(chunk.len() as u64);
            if drained >= max_bytes {
                break;
            }
        }
    })
    .await;
    drained
}

#[cfg(test)]
mod tests {
    use super::*;

    #[tokio::test]
    async fn drain_stream_bounded_stops_at_max_bytes() {
        let chunk = vec![0u8; 64 * 1024];
        let chunks: Vec<Result<Vec<u8>, std::io::Error>> =
            (0..20).map(|_| Ok(chunk.clone())).collect();
        let stream = Body::from_stream(futures::stream::iter(chunks)).into_data_stream();

        let cap = 256 * 1024;
        let drained = drain_stream_bounded(stream, cap, Duration::from_secs(2)).await;
        assert_eq!(drained, cap);
    }

    #[tokio::test]
    async fn drain_stream_bounded_times_out_on_stalled_stream() {
        let stalled = futures::stream::pending::<Result<Vec<u8>, std::io::Error>>();
        let stream = Body::from_stream(stalled).into_data_stream();

        let start = tokio::time::Instant::now();
        let drained = drain_stream_bounded(stream, 1024 * 1024, Duration::from_millis(50)).await;
        assert_eq!(drained, 0);
        assert!(start.elapsed() < Duration::from_secs(1));
    }
}

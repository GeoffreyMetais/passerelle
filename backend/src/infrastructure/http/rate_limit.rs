use std::collections::HashMap;
use std::net::{IpAddr, Ipv4Addr};
use std::sync::Mutex;
use std::time::{Duration, Instant};

/// Maximum number of tracked IP buckets kept in memory. Stale buckets are evicted
/// past this threshold so an attacker spoofing many IPs cannot grow the map unboundedly.
const MAX_TRACKED_IPS: usize = 10_000;

/// In-memory rate limiter (sliding window) per IP (or global fallback when there is no socket IP).
pub struct RateLimiter {
    max_requests: usize,
    window: Duration,
    buckets: Mutex<HashMap<IpAddr, Vec<Instant>>>,
}

impl RateLimiter {
    pub fn new(max_requests: usize, window: Duration) -> Self {
        Self {
            max_requests,
            window,
            buckets: Mutex::new(HashMap::new()),
        }
    }

    pub fn check_and_record(&self, key: Option<IpAddr>) -> bool {
        let addr = key.unwrap_or(IpAddr::V4(Ipv4Addr::UNSPECIFIED));
        let now = Instant::now();
        let mut buckets = self.buckets.lock().unwrap_or_else(|e| e.into_inner());
        if buckets.len() > MAX_TRACKED_IPS {
            buckets.retain(|_, ts| ts.iter().any(|t| now.duration_since(*t) < self.window));
        }
        let timestamps = buckets.entry(addr).or_default();
        timestamps.retain(|t| now.duration_since(*t) < self.window);

        if timestamps.len() >= self.max_requests {
            return false;
        }
        timestamps.push(now);
        true
    }
}

#[cfg(test)]
mod tests;

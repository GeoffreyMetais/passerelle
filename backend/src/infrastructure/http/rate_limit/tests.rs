use super::*;

#[test]
fn rate_limiter_blocks_after_max_requests_within_window() {
    let limiter = RateLimiter::new(3, Duration::from_secs(60));
    let ip = Some(IpAddr::V4(Ipv4Addr::new(10, 0, 0, 1)));
    assert!(limiter.check_and_record(ip));
    assert!(limiter.check_and_record(ip));
    assert!(limiter.check_and_record(ip));
    assert!(!limiter.check_and_record(ip));

    // Another IP is independent
    let ip2 = Some(IpAddr::V4(Ipv4Addr::new(10, 0, 0, 2)));
    assert!(limiter.check_and_record(ip2));
}

#[test]
fn stale_ip_buckets_are_evicted_keeping_memory_bounded() {
    let limiter = RateLimiter::new(1, Duration::from_millis(1));
    for i in 0u32..(super::MAX_TRACKED_IPS as u32 + 50) {
        let ip = IpAddr::V4(Ipv4Addr::new(10, (i >> 16) as u8, (i >> 8) as u8, i as u8));
        limiter.check_and_record(Some(ip));
    }
    let tracked = limiter
        .buckets
        .lock()
        .unwrap_or_else(|e| e.into_inner())
        .len();
    assert!(
        tracked <= super::MAX_TRACKED_IPS,
        "tracked IP buckets must stay bounded, got {tracked}"
    );
}

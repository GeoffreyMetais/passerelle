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

fn ip_from_index(i: usize) -> IpAddr {
    let v = i as u32;
    IpAddr::V4(Ipv4Addr::new(10, (v >> 16) as u8, (v >> 8) as u8, v as u8))
}

#[test]
fn eviction_triggers_only_above_max_tracked_ips_and_preserves_fresh_buckets() {
    let window = Duration::from_secs(10);
    let limiter = RateLimiter::new(5, window);
    let now = Instant::now();
    let stale_at = now - window - Duration::from_secs(1);
    let fresh_at = now - Duration::from_secs(1);

    {
        let mut buckets = limiter.buckets.lock().unwrap();
        for i in 0..super::MAX_TRACKED_IPS {
            buckets.insert(ip_from_index(i), vec![stale_at]);
        }
    }

    // At exactly MAX_TRACKED_IPS, eviction must NOT run yet.
    let fresh_1 = ip_from_index(super::MAX_TRACKED_IPS);
    assert!(limiter.check_and_record(Some(fresh_1)));
    assert_eq!(
        limiter.buckets.lock().unwrap().len(),
        super::MAX_TRACKED_IPS + 1
    );

    // Add one more active IP so buckets.len() == MAX_TRACKED_IPS + 2 before the next call.
    let fresh_2 = ip_from_index(super::MAX_TRACKED_IPS + 1);
    limiter
        .buckets
        .lock()
        .unwrap()
        .insert(fresh_2, vec![fresh_at]);

    // Above MAX_TRACKED_IPS, eviction must drop stale entries and preserve fresh ones.
    let fresh_3 = ip_from_index(super::MAX_TRACKED_IPS + 2);
    assert!(limiter.check_and_record(Some(fresh_3)));

    let buckets = limiter.buckets.lock().unwrap();
    assert_eq!(buckets.len(), 3);
    assert!(buckets.contains_key(&fresh_1));
    assert!(buckets.contains_key(&fresh_2));
    assert!(buckets.contains_key(&fresh_3));
}

#[test]
fn eviction_drops_buckets_at_exact_zero_window_boundary() {
    let limiter = RateLimiter::new(5, Duration::ZERO);
    let boundary_at = Instant::now() + Duration::from_secs(60);

    {
        let mut buckets = limiter.buckets.lock().unwrap();
        for i in 0..=super::MAX_TRACKED_IPS {
            buckets.insert(ip_from_index(i), vec![boundary_at]);
        }
    }

    let new_ip = ip_from_index(super::MAX_TRACKED_IPS + 1);
    assert!(limiter.check_and_record(Some(new_ip)));

    let buckets = limiter.buckets.lock().unwrap();
    assert_eq!(buckets.len(), 1);
    assert!(buckets.contains_key(&new_ip));
}

#[test]
fn per_ip_retention_drops_timestamp_at_exact_zero_window_boundary() {
    let limiter = RateLimiter::new(1, Duration::ZERO);
    let ip = IpAddr::V4(Ipv4Addr::new(10, 0, 0, 1));
    let boundary_at = Instant::now() + Duration::from_secs(60);

    limiter
        .buckets
        .lock()
        .unwrap()
        .insert(ip, vec![boundary_at]);

    assert!(limiter.check_and_record(Some(ip)));
}

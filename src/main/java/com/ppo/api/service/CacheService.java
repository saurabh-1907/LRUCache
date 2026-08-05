package com.ppo.api.service;

import com.ppo.api.store.CacheEntryEntity;
import com.ppo.api.store.CacheEntryRepository;
import com.ppo.cache.Cache;
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Fronts the in-memory {@link Cache} with a PostgreSQL write-through / read-through store.
 *
 * <ul>
 *   <li><b>Write-through:</b> {@link #put} persists to the durable store first, then updates the
 *       in-memory cache, so a value is never acknowledged before it is durable.
 *   <li><b>Read-through:</b> {@link #get} returns cache hits directly; on a miss it loads from the
 *       store, repopulates the cache honoring any remaining TTL, and serves the value.
 * </ul>
 */
@Service
public class CacheService {

  private final Cache<String, String> cache;
  private final CacheEntryRepository store;
  private final int capacity;

  private final AtomicLong hits = new AtomicLong();
  private final AtomicLong misses = new AtomicLong();
  private final AtomicLong puts = new AtomicLong();
  private final AtomicLong storeReads = new AtomicLong();
  private final AtomicLong storeWrites = new AtomicLong();

  public CacheService(
      Cache<String, String> cache,
      CacheEntryRepository store,
      @Value("${cache.capacity:100000}") int capacity) {
    this.cache = cache;
    this.store = store;
    this.capacity = capacity;
  }

  /** Returns the live value for {@code key}, reading through to the store on a cache miss. */
  @Transactional
  public Optional<String> get(String key) {
    Optional<String> cached = cache.get(key);
    if (cached.isPresent()) {
      hits.incrementAndGet();
      return cached;
    }
    misses.incrementAndGet();

    storeReads.incrementAndGet();
    Optional<CacheEntryEntity> row = store.findById(key);
    if (row.isEmpty()) {
      return Optional.empty();
    }

    CacheEntryEntity entry = row.get();
    Instant now = Instant.now();
    if (entry.getExpiresAt() != null && !entry.getExpiresAt().isAfter(now)) {
      // Expired at rest: drop it and report a miss.
      store.deleteById(key);
      return Optional.empty();
    }

    if (entry.getExpiresAt() == null) {
      cache.put(key, entry.getValue());
    } else {
      cache.put(key, entry.getValue(), Duration.between(now, entry.getExpiresAt()));
    }
    return Optional.of(entry.getValue());
  }

  /** Stores {@code value} under {@code key}, write-through to the store then the cache. */
  @Transactional
  public void put(String key, String value, Duration ttl) {
    Objects.requireNonNull(key, "key");
    Objects.requireNonNull(value, "value");
    if (ttl != null && (ttl.isZero() || ttl.isNegative())) {
      throw new IllegalArgumentException("ttl must be positive, was " + ttl);
    }

    Instant expiresAt = ttl == null ? null : Instant.now().plus(ttl);
    store.save(new CacheEntryEntity(key, value, expiresAt, Instant.now()));
    storeWrites.incrementAndGet();

    if (ttl == null) {
      cache.put(key, value);
    } else {
      cache.put(key, value, ttl);
    }
    puts.incrementAndGet();
  }

  /** Removes {@code key} from both the cache and the store; true if it existed in either. */
  @Transactional
  public boolean remove(String key) {
    Objects.requireNonNull(key, "key");
    boolean inStore = store.existsById(key);
    if (inStore) {
      store.deleteById(key);
    }
    boolean inCache = cache.remove(key);
    return inStore || inCache;
  }

  /** Returns a point-in-time snapshot of cache activity. */
  public CacheStats stats() {
    long h = hits.get();
    long m = misses.get();
    double ratio = (h + m) == 0 ? 0.0 : (double) h / (h + m);
    return new CacheStats(
        cache.size(), capacity, h, m, ratio, puts.get(), storeReads.get(), storeWrites.get());
  }
}

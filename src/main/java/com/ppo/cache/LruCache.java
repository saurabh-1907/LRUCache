package com.ppo.cache;

import java.time.Duration;
import java.util.Objects;
import java.util.Optional;

/**
 * A thread-safe, bounded {@link Cache} with least-recently-used eviction and optional per-entry
 * time-to-live.
 *
 * <p>Keys are sharded across a fixed number of independent {@link Segment}s (lock-striping), so
 * operations on unrelated keys proceed in parallel rather than contending on a single global lock.
 * Every operation is amortised O(1): a {@link java.util.HashMap} lookup plus a constant number of
 * doubly-linked-list splices. The total number of live entries never exceeds {@code capacity}
 * because the capacity is partitioned across segments and each segment enforces its own share.
 *
 * <p>Eviction is exact LRU <em>within</em> a segment. Constructing the cache with {@code
 * concurrencyLevel == 1} yields a single segment and therefore exact global LRU ordering, which is
 * how the eviction tests pin behaviour deterministically.
 *
 * <p><strong>Thread-safety: thread-safe.</strong>
 *
 * @param <K> key type
 * @param <V> value type
 */
public final class LruCache<K, V> implements Cache<K, V> {

  private static final int DEFAULT_CONCURRENCY_LEVEL = 16;

  private final Segment<K, V>[] segments;
  private final int mask;
  private final Ticker ticker;

  /**
   * Creates a cache holding at most {@code capacity} entries with a default concurrency level.
   *
   * @param capacity maximum number of live entries; must be positive
   * @throws IllegalArgumentException if {@code capacity <= 0}
   */
  public LruCache(int capacity) {
    this(capacity, DEFAULT_CONCURRENCY_LEVEL);
  }

  /**
   * Creates a cache holding at most {@code capacity} entries, sharded for the given concurrency.
   *
   * @param capacity maximum number of live entries; must be positive
   * @param concurrencyLevel hint for the number of threads expected to write concurrently; must be
   *     positive. The actual shard count is the largest power of two that is no greater than this
   *     hint and no greater than {@code capacity}.
   * @throws IllegalArgumentException if {@code capacity <= 0} or {@code concurrencyLevel <= 0}
   */
  public LruCache(int capacity, int concurrencyLevel) {
    this(capacity, concurrencyLevel, Ticker.system());
  }

  LruCache(int capacity, int concurrencyLevel, Ticker ticker) {
    if (capacity <= 0) {
      throw new IllegalArgumentException("capacity must be > 0, was " + capacity);
    }
    if (concurrencyLevel <= 0) {
      throw new IllegalArgumentException("concurrencyLevel must be > 0, was " + concurrencyLevel);
    }
    this.ticker = Objects.requireNonNull(ticker, "ticker");

    int shards = Math.min(ceilingPowerOfTwo(concurrencyLevel), Integer.highestOneBit(capacity));
    this.mask = shards - 1;
    this.segments = newSegmentArray(shards);

    int base = capacity / shards;
    int remainder = capacity % shards;
    for (int i = 0; i < shards; i++) {
      int shardCapacity = base + (i < remainder ? 1 : 0);
      segments[i] = new Segment<>(shardCapacity, ticker);
    }
  }

  @Override
  public Optional<V> get(K key) {
    Objects.requireNonNull(key, "key");
    return segmentFor(key).get(key);
  }

  @Override
  public void put(K key, V value) {
    Objects.requireNonNull(key, "key");
    Objects.requireNonNull(value, "value");
    segmentFor(key).put(key, value, Node.NEVER);
  }

  @Override
  public void put(K key, V value, Duration ttl) {
    Objects.requireNonNull(key, "key");
    Objects.requireNonNull(value, "value");
    Objects.requireNonNull(ttl, "ttl");
    if (ttl.isZero() || ttl.isNegative()) {
      throw new IllegalArgumentException("ttl must be positive, was " + ttl);
    }
    segmentFor(key).put(key, value, expiryFrom(ttl));
  }

  @Override
  public boolean remove(K key) {
    Objects.requireNonNull(key, "key");
    return segmentFor(key).remove(key);
  }

  @Override
  public int size() {
    int total = 0;
    for (Segment<K, V> segment : segments) {
      total += segment.size();
    }
    return total;
  }

  @Override
  public void clear() {
    for (Segment<K, V> segment : segments) {
      segment.clear();
    }
  }

  /**
   * Translates a positive TTL into an absolute expiry reading, saturating instead of overflowing.
   */
  private long expiryFrom(Duration ttl) {
    long now = ticker.nanos();
    long ttlNanos;
    try {
      ttlNanos = ttl.toNanos();
    } catch (ArithmeticException overflow) {
      return Node.NEVER;
    }
    long expireAt = now + ttlNanos;
    return expireAt < now ? Node.NEVER : expireAt;
  }

  private Segment<K, V> segmentFor(K key) {
    return segments[spread(key.hashCode()) & mask];
  }

  /** Mixes the hash so that keys differing only in their high bits land on distinct shards. */
  private static int spread(int hash) {
    return (hash ^ (hash >>> 16)) & 0x7fffffff;
  }

  private static int ceilingPowerOfTwo(int n) {
    return Integer.highestOneBit(n) == n ? n : Integer.highestOneBit(n) << 1;
  }

  @SuppressWarnings("unchecked")
  private Segment<K, V>[] newSegmentArray(int shards) {
    return (Segment<K, V>[]) new Segment[shards];
  }
}

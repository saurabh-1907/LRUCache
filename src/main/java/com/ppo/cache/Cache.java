package com.ppo.cache;

import java.time.Duration;
import java.util.Optional;

/**
 * A bounded key-value cache with least-recently-used (LRU) eviction and optional per-entry
 * time-to-live (TTL).
 *
 * <p>The cache never holds more than its configured capacity. When an insertion would exceed
 * capacity the least-recently-used entry is evicted. Entries with an elapsed TTL are treated as
 * absent and removed lazily on the next access.
 *
 * <p>Implementations document their own thread-safety.
 *
 * @param <K> key type
 * @param <V> value type
 */
public interface Cache<K, V> {

  /**
   * Returns the value mapped to {@code key}, recording the access as the most recent use.
   *
   * <p>An entry whose TTL has elapsed is treated as absent and removed lazily on access.
   *
   * @param key non-null lookup key
   * @return the value, or {@link Optional#empty()} if absent or expired
   * @throws NullPointerException if {@code key} is null
   */
  Optional<V> get(K key);

  /**
   * Stores {@code value} under {@code key} with no expiry, recording it as the most recent use.
   *
   * <p>Replaces any existing mapping. May evict the least-recently-used entry to respect capacity.
   *
   * @param key non-null key
   * @param value non-null value
   * @throws NullPointerException if {@code key} or {@code value} is null
   */
  void put(K key, V value);

  /**
   * Stores {@code value} under {@code key}, expiring after {@code ttl}; otherwise behaves as {@link
   * #put(Object, Object)}.
   *
   * @param key non-null key
   * @param value non-null value
   * @param ttl strictly positive time-to-live
   * @throws NullPointerException if any argument is null
   * @throws IllegalArgumentException if {@code ttl} is zero or negative
   */
  void put(K key, V value, Duration ttl);

  /**
   * Removes the mapping for {@code key} if present.
   *
   * @param key non-null key
   * @return {@code true} if a mapping was removed
   * @throws NullPointerException if {@code key} is null
   */
  boolean remove(K key);

  /**
   * Returns the number of entries currently held. Expired-but-not-yet-purged entries may be counted
   * until they are next accessed.
   *
   * @return current entry count
   */
  int size();

  /** Removes all entries. */
  void clear();
}

package com.ppo.cache;

/**
 * An intrusive doubly-linked-list node holding a single cache entry.
 *
 * <p>Not thread-safe: every field is read and written only while the owning {@link Segment}'s lock
 * is held. The list runs from most-recently-used (head side) to least-recently-used (tail side).
 *
 * @param <K> key type
 * @param <V> value type
 */
final class Node<K, V> {

  /** Sentinel meaning "this entry never expires". */
  static final long NEVER = Long.MAX_VALUE;

  final K key;
  V value;
  long expireAtNanos;
  Node<K, V> prev;
  Node<K, V> next;

  Node(K key, V value, long expireAtNanos) {
    this.key = key;
    this.value = value;
    this.expireAtNanos = expireAtNanos;
  }
}

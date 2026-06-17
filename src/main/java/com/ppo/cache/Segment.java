package com.ppo.cache;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.locks.ReentrantLock;

/**
 * One least-recently-used partition of {@link LruCache}.
 *
 * <p>A {@link HashMap} gives O(1) key lookup; an intrusive doubly-linked list of {@link Node}s
 * orders entries from most-recently-used (just after {@link #head}) to least-recently-used (just
 * before {@link #tail}). Splicing a node to the head and evicting from the tail are both O(1), so
 * every operation runs in amortised constant time.
 *
 * <p><strong>Thread-safety: thread-safe.</strong> State is guarded by a single {@link
 * ReentrantLock}. {@link LruCache} shards keys across many segments so that unrelated keys contend
 * on different locks (lock-striping). A thread holds at most one segment lock at any time, so there
 * is no lock-ordering hazard, and no blocking I/O is ever performed while the lock is held.
 *
 * @param <K> key type
 * @param <V> value type
 */
final class Segment<K, V> {

  private final ReentrantLock lock = new ReentrantLock();
  private final Map<K, Node<K, V>> table = new HashMap<>();
  private final Node<K, V> head = new Node<>(null, null, Node.NEVER);
  private final Node<K, V> tail = new Node<>(null, null, Node.NEVER);
  private final int capacity;
  private final Ticker ticker;

  Segment(int capacity, Ticker ticker) {
    this.capacity = capacity;
    this.ticker = ticker;
    head.next = tail;
    tail.prev = head;
  }

  /** Returns the live value for {@code key}, refreshing its recency, purging it if expired. */
  Optional<V> get(K key) {
    lock.lock();
    try {
      Node<K, V> node = table.get(key);
      if (node == null) {
        return Optional.empty();
      }
      if (isExpired(node)) {
        table.remove(key);
        unlink(node);
        return Optional.empty();
      }
      moveToHead(node);
      return Optional.of(node.value);
    } finally {
      lock.unlock();
    }
  }

  /**
   * Inserts or replaces the mapping for {@code key} as most-recently-used, evicting the
   * least-recently-used entry if the segment would exceed its capacity.
   *
   * @param expireAtNanos absolute expiry reading, or {@link Node#NEVER} for no expiry
   */
  void put(K key, V value, long expireAtNanos) {
    lock.lock();
    try {
      Node<K, V> existing = table.get(key);
      if (existing != null) {
        existing.value = value;
        existing.expireAtNanos = expireAtNanos;
        moveToHead(existing);
        return;
      }
      Node<K, V> node = new Node<>(key, value, expireAtNanos);
      table.put(key, node);
      linkHead(node);
      if (table.size() > capacity) {
        evictLeastRecentlyUsed();
      }
    } finally {
      lock.unlock();
    }
  }

  /** Removes {@code key}, returning whether a mapping existed. */
  boolean remove(K key) {
    lock.lock();
    try {
      Node<K, V> node = table.remove(key);
      if (node == null) {
        return false;
      }
      unlink(node);
      return true;
    } finally {
      lock.unlock();
    }
  }

  /** Returns the number of entries held, including expired-but-not-yet-purged ones. */
  int size() {
    lock.lock();
    try {
      return table.size();
    } finally {
      lock.unlock();
    }
  }

  /** Removes all entries. */
  void clear() {
    lock.lock();
    try {
      table.clear();
      head.next = tail;
      tail.prev = head;
    } finally {
      lock.unlock();
    }
  }

  private boolean isExpired(Node<K, V> node) {
    return node.expireAtNanos != Node.NEVER && ticker.nanos() >= node.expireAtNanos;
  }

  private void evictLeastRecentlyUsed() {
    Node<K, V> lru = tail.prev;
    if (lru == head) {
      return;
    }
    table.remove(lru.key);
    unlink(lru);
  }

  private void moveToHead(Node<K, V> node) {
    unlink(node);
    linkHead(node);
  }

  private void linkHead(Node<K, V> node) {
    node.prev = head;
    node.next = head.next;
    head.next.prev = node;
    head.next = node;
  }

  private void unlink(Node<K, V> node) {
    node.prev.next = node.next;
    node.next.prev = node.prev;
    node.prev = null;
    node.next = null;
  }
}

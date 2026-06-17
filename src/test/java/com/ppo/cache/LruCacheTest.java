package com.ppo.cache;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class LruCacheTest {

  /** A single-segment cache, giving exact global LRU ordering for deterministic assertions. */
  private static Cache<String, Integer> strictLru(int capacity) {
    return new LruCache<>(capacity, 1);
  }

  @ParameterizedTest
  @ValueSource(ints = {0, -1, -100})
  void constructor_rejectsNonPositiveCapacity(int capacity) {
    assertThrows(IllegalArgumentException.class, () -> new LruCache<String, Integer>(capacity));
  }

  @ParameterizedTest
  @ValueSource(ints = {0, -1})
  void constructor_rejectsNonPositiveConcurrencyLevel(int level) {
    assertThrows(IllegalArgumentException.class, () -> new LruCache<String, Integer>(8, level));
  }

  @Test
  void get_returnsEmpty_whenKeyAbsent() {
    assertTrue(strictLru(2).get("missing").isEmpty());
  }

  @Test
  void put_thenGet_returnsValue() {
    Cache<String, Integer> cache = strictLru(2);
    cache.put("a", 1);
    assertEquals(1, cache.get("a").orElseThrow());
  }

  @Test
  void put_overwritesExistingValue() {
    Cache<String, Integer> cache = strictLru(2);
    cache.put("a", 1);
    cache.put("a", 2);
    assertEquals(2, cache.get("a").orElseThrow());
    assertEquals(1, cache.size());
  }

  @Test
  void remove_returnsTrue_whenPresent_andFalse_whenAbsent() {
    Cache<String, Integer> cache = strictLru(2);
    cache.put("a", 1);
    assertTrue(cache.remove("a"));
    assertFalse(cache.remove("a"));
    assertTrue(cache.get("a").isEmpty());
  }

  @Test
  void size_tracksEntryCount() {
    Cache<String, Integer> cache = strictLru(4);
    assertEquals(0, cache.size());
    cache.put("a", 1);
    cache.put("b", 2);
    assertEquals(2, cache.size());
  }

  @Test
  void clear_removesAllEntries() {
    Cache<String, Integer> cache = strictLru(4);
    cache.put("a", 1);
    cache.put("b", 2);
    cache.clear();
    assertEquals(0, cache.size());
    assertTrue(cache.get("a").isEmpty());
  }

  @Test
  void evictsLeastRecentlyUsed_whenOverCapacity() {
    Cache<String, Integer> cache = strictLru(2);
    cache.put("a", 1);
    cache.put("b", 2);
    cache.put("c", 3); // evicts "a", the least-recently-used
    assertTrue(cache.get("a").isEmpty());
    assertEquals(2, cache.get("b").orElseThrow());
    assertEquals(3, cache.get("c").orElseThrow());
  }

  @Test
  void get_promotesRecency_protectingEntryFromEviction() {
    Cache<String, Integer> cache = strictLru(2);
    cache.put("a", 1);
    cache.put("b", 2);
    cache.get("a"); // "a" becomes most-recently-used; "b" is now the eviction target
    cache.put("c", 3);
    assertEquals(1, cache.get("a").orElseThrow());
    assertTrue(cache.get("b").isEmpty());
    assertEquals(3, cache.get("c").orElseThrow());
  }

  @ParameterizedTest
  @ValueSource(ints = {1, 2, 3, 7, 16, 100})
  void size_neverExceedsCapacity_underManyInsertions(int capacity) {
    Cache<Integer, Integer> cache = new LruCache<>(capacity); // default (multi-)sharding
    for (int i = 0; i < capacity * 10 + 5; i++) {
      cache.put(i, i);
      assertTrue(
          cache.size() <= capacity, "size " + cache.size() + " exceeded capacity " + capacity);
    }
  }

  @Test
  void get_rejectsNullKey() {
    assertThrows(NullPointerException.class, () -> strictLru(2).get(null));
  }

  @Test
  void put_rejectsNullKeyOrValue() {
    Cache<String, Integer> cache = strictLru(2);
    assertThrows(NullPointerException.class, () -> cache.put(null, 1));
    assertThrows(NullPointerException.class, () -> cache.put("a", null));
  }

  @Test
  void remove_rejectsNullKey() {
    assertThrows(NullPointerException.class, () -> strictLru(2).remove(null));
  }
}

package com.ppo.cache;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import org.junit.jupiter.api.Test;

class TtlCacheTest {

  private FakeTicker ticker;
  private LruCache<String, Integer> cache;

  private void newCache() {
    ticker = new FakeTicker();
    cache = new LruCache<>(8, 1, ticker);
  }

  @Test
  void entryWithTtl_isVisibleBeforeExpiry() {
    newCache();
    cache.put("a", 1, Duration.ofMillis(100));
    ticker.advance(Duration.ofMillis(99));
    assertEquals(1, cache.get("a").orElseThrow());
  }

  @Test
  void entryWithTtl_disappearsAtExpiry() {
    newCache();
    cache.put("a", 1, Duration.ofMillis(100));
    ticker.advance(Duration.ofMillis(100));
    assertTrue(cache.get("a").isEmpty());
  }

  @Test
  void entryWithoutTtl_neverExpires() {
    newCache();
    cache.put("a", 1);
    ticker.advance(Duration.ofDays(3650));
    assertEquals(1, cache.get("a").orElseThrow());
  }

  @Test
  void reputting_replacesPreviousExpiry() {
    newCache();
    cache.put("a", 1, Duration.ofMillis(100));
    cache.put("a", 2, Duration.ofMillis(1000)); // re-armed with a longer TTL
    ticker.advance(Duration.ofMillis(500));
    assertEquals(2, cache.get("a").orElseThrow());
  }

  @Test
  void expiredEntry_isPurgedLazilyOnAccess() {
    newCache();
    cache.put("a", 1, Duration.ofMillis(100));
    ticker.advance(Duration.ofMillis(100));

    assertEquals(1, cache.size(), "expired entry still counted until it is accessed");
    assertTrue(cache.get("a").isEmpty()); // access triggers lazy purge
    assertEquals(0, cache.size());
  }

  @Test
  void put_rejectsNonPositiveTtl() {
    newCache();
    assertThrows(IllegalArgumentException.class, () -> cache.put("a", 1, Duration.ZERO));
    assertThrows(IllegalArgumentException.class, () -> cache.put("a", 1, Duration.ofMillis(-1)));
  }

  @Test
  void put_rejectsNullTtl() {
    newCache();
    assertThrows(NullPointerException.class, () -> cache.put("a", 1, null));
  }
}

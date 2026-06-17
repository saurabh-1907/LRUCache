package com.ppo.cache;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import org.junit.jupiter.api.Test;

class SegmentTest {

  private Segment<String, Integer> newSegment(int capacity) {
    return new Segment<>(capacity, Ticker.system());
  }

  @Test
  void get_returnsEmpty_whenKeyAbsent() {
    assertTrue(newSegment(2).get("missing").isEmpty());
  }

  @Test
  void put_thenGet_returnsValue() {
    Segment<String, Integer> segment = newSegment(2);
    segment.put("a", 1, Node.NEVER);
    assertEquals(1, segment.get("a").orElseThrow());
  }

  @Test
  void put_overwritesExistingValue_withoutGrowingSize() {
    Segment<String, Integer> segment = newSegment(2);
    segment.put("a", 1, Node.NEVER);
    segment.put("a", 2, Node.NEVER);
    assertEquals(2, segment.get("a").orElseThrow());
    assertEquals(1, segment.size());
  }

  @Test
  void put_evictsLeastRecentlyUsed_whenOverCapacity() {
    Segment<String, Integer> segment = newSegment(2);
    segment.put("a", 1, Node.NEVER);
    segment.put("b", 2, Node.NEVER);
    segment.put("c", 3, Node.NEVER);
    assertTrue(segment.get("a").isEmpty());
    assertEquals(2, segment.get("b").orElseThrow());
    assertEquals(3, segment.get("c").orElseThrow());
    assertEquals(2, segment.size());
  }

  @Test
  void get_promotesEntryToMostRecentlyUsed() {
    Segment<String, Integer> segment = newSegment(2);
    segment.put("a", 1, Node.NEVER);
    segment.put("b", 2, Node.NEVER);
    segment.get("a"); // "a" is now most-recently-used, "b" is the eviction target
    segment.put("c", 3, Node.NEVER);
    assertEquals(1, segment.get("a").orElseThrow());
    assertTrue(segment.get("b").isEmpty());
    assertEquals(3, segment.get("c").orElseThrow());
  }

  @Test
  void put_existingKey_promotesEntryToMostRecentlyUsed() {
    Segment<String, Integer> segment = newSegment(2);
    segment.put("a", 1, Node.NEVER);
    segment.put("b", 2, Node.NEVER);
    segment.put("a", 11, Node.NEVER); // refreshes "a", making "b" the eviction target
    segment.put("c", 3, Node.NEVER);
    assertEquals(11, segment.get("a").orElseThrow());
    assertTrue(segment.get("b").isEmpty());
  }

  @Test
  void remove_unlinksEntry_andReturnsTrue() {
    Segment<String, Integer> segment = newSegment(2);
    segment.put("a", 1, Node.NEVER);
    assertTrue(segment.remove("a"));
    assertTrue(segment.get("a").isEmpty());
    assertEquals(0, segment.size());
  }

  @Test
  void remove_returnsFalse_whenAbsent() {
    assertFalse(newSegment(2).remove("missing"));
  }

  @Test
  void clear_emptiesSegment() {
    Segment<String, Integer> segment = newSegment(2);
    segment.put("a", 1, Node.NEVER);
    segment.put("b", 2, Node.NEVER);
    segment.clear();
    assertEquals(0, segment.size());
    assertTrue(segment.get("a").isEmpty());
  }

  @Test
  void get_purgesExpiredEntryLazily() {
    FakeTicker ticker = new FakeTicker();
    Segment<String, Integer> segment = new Segment<>(2, ticker);
    long expireAt = ticker.nanos() + Duration.ofMillis(100).toNanos();
    segment.put("a", 1, expireAt);

    ticker.advance(Duration.ofMillis(100)); // reach the expiry instant

    assertTrue(segment.get("a").isEmpty());
    assertEquals(0, segment.size(), "expired entry should be purged on access");
  }

  @Test
  void neverExpiry_survivesClockAdvance() {
    FakeTicker ticker = new FakeTicker();
    Segment<String, Integer> segment = new Segment<>(2, ticker);
    segment.put("a", 1, Node.NEVER);

    ticker.advance(Duration.ofDays(365));

    assertEquals(1, segment.get("a").orElseThrow());
  }
}

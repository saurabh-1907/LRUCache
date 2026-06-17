package com.ppo.cache;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

/**
 * Verifies the cache under 16-thread contention. Threads are released from a {@link CyclicBarrier}
 * so they collide deterministically (no sleeps), and any exception thrown by a worker — including a
 * data-race symptom such as a corrupted map — is re-surfaced through {@link Future#get()} and fails
 * the test. Assertions then check the invariants that must hold under every interleaving.
 */
class LruCacheConcurrencyTest {

  private static final int THREADS = 16;

  @Test
  @Timeout(60)
  void concurrentMutations_neverExceedCapacity_andRaiseNoErrors() throws Exception {
    int capacity = 1_000;
    int keyspace = 5_000;
    int opsPerThread = 100_000;
    LruCache<Integer, Integer> cache = new LruCache<>(capacity);

    runConcurrently(
        threadId -> {
          Random rnd = new Random(threadId);
          for (int i = 0; i < opsPerThread; i++) {
            int key = rnd.nextInt(keyspace);
            int dice = rnd.nextInt(10);
            if (dice < 6) {
              cache.put(key, key);
            } else if (dice < 9) {
              cache.get(key);
            } else {
              cache.remove(key);
            }
          }
        });

    assertTrue(cache.size() <= capacity, "size " + cache.size() + " exceeded capacity " + capacity);
  }

  @Test
  @Timeout(60)
  void concurrentWritesToSameKey_leaveAConsistentValue() throws Exception {
    LruCache<String, Integer> cache = new LruCache<>(16);

    runConcurrently(
        threadId -> {
          for (int i = 0; i < 200_000; i++) {
            cache.put("hot", threadId);
          }
        });

    Optional<Integer> value = cache.get("hot");
    assertTrue(value.isPresent(), "the contended key must survive");
    assertTrue(value.get() >= 0 && value.get() < THREADS, "value must originate from some writer");
  }

  @Test
  @Timeout(60)
  void concurrentReadWrite_withoutEvictionPressure_preservesEveryEntry() throws Exception {
    int keyspace = 2_000;
    LruCache<Integer, Integer> cache = new LruCache<>(keyspace * 4); // no eviction can occur

    runConcurrently(
        threadId -> {
          Random rnd = new Random(threadId);
          for (int key = 0; key < keyspace; key++) {
            cache.put(key, key); // every thread writes every key
            cache.get(rnd.nextInt(keyspace));
          }
        });

    for (int key = 0; key < keyspace; key++) {
      assertEquals(Optional.of(key), cache.get(key), "key " + key + " was lost");
    }
  }

  /** Runs {@code work} on {@value #THREADS} threads released together, surfacing any failure. */
  private static void runConcurrently(ThrowingIntTask work) throws Exception {
    ExecutorService pool = Executors.newFixedThreadPool(THREADS);
    CyclicBarrier startLine = new CyclicBarrier(THREADS);
    List<Future<?>> futures = new ArrayList<>();
    try {
      for (int t = 0; t < THREADS; t++) {
        int threadId = t;
        futures.add(
            pool.submit(
                () -> {
                  startLine.await();
                  work.run(threadId);
                  return null;
                }));
      }
      for (Future<?> future : futures) {
        future.get(); // rethrows any exception or AssertionError raised by a worker
      }
    } finally {
      pool.shutdownNow();
    }
  }

  @FunctionalInterface
  private interface ThrowingIntTask {
    void run(int threadId) throws Exception;
  }
}

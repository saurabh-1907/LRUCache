package com.ppo.bench;

import com.ppo.cache.Cache;
import com.ppo.cache.LruCache;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.LongAdder;

/**
 * A simple multi-threaded throughput harness for {@link LruCache}.
 *
 * <p>It runs a warmup phase (to let the JIT compile the hot paths) followed by a timed phase in
 * which every worker hammers the cache with a read-heavy mix of {@code get}/{@code put} over a key
 * space larger than the capacity, so eviction is continuously exercised. Throughput is the total
 * number of operations divided by the wall-clock duration of the timed phase.
 *
 * <p>This is a hand-rolled harness, not JMH: it does not isolate GC pauses or per-thread variance,
 * and the per-operation cost includes a cheap {@link Random} call. Treat the printed figure as an
 * order-of-magnitude indicator that varies with hardware and JVM, not a rigorous micro-benchmark.
 *
 * <p>Usage: {@code LruBenchmark [threads] [capacity] [keyspace] [readPercent]}.
 */
public final class LruBenchmark {

  private static final int OP_BATCH = 64;

  private LruBenchmark() {}

  /**
   * Runs the benchmark and prints the measured throughput.
   *
   * @param args optional overrides: threads, capacity, keyspace, readPercent
   * @throws InterruptedException if a worker thread is interrupted while joining
   */
  public static void main(String[] args) throws InterruptedException {
    int threads = intArg(args, 0, 16);
    int capacity = intArg(args, 1, 100_000);
    int keyspace = intArg(args, 2, 1_000_000);
    int readPercent = intArg(args, 3, 80);
    long warmupMillis = 2_000;
    long measureMillis = 5_000;

    Cache<Integer, Integer> cache = new LruCache<>(capacity, threads);

    System.out.println("LRU cache throughput benchmark");
    System.out.printf("  threads      : %d%n", threads);
    System.out.printf("  capacity     : %,d%n", capacity);
    System.out.printf("  keyspace     : %,d%n", keyspace);
    System.out.printf("  read/write   : %d/%d%n", readPercent, 100 - readPercent);
    System.out.printf("  warmup       : %d ms%n", warmupMillis);
    System.out.printf("  measure      : %d ms%n", measureMillis);

    runPhase(cache, threads, keyspace, readPercent, warmupMillis); // warmup (discarded)
    Result result = runPhase(cache, threads, keyspace, readPercent, measureMillis);

    System.out.println();
    System.out.printf("  total ops    : %,d%n", result.operations());
    System.out.printf(Locale.ROOT, "  elapsed      : %.2f s%n", result.seconds());
    System.out.printf("  throughput   : %,d ops/sec%n", Math.round(result.throughput()));
  }

  private static Result runPhase(
      Cache<Integer, Integer> cache,
      int threads,
      int keyspace,
      int readPercent,
      long durationMillis)
      throws InterruptedException {
    AtomicBoolean running = new AtomicBoolean(true);
    CountDownLatch ready = new CountDownLatch(threads);
    CountDownLatch startGate = new CountDownLatch(1);
    LongAdder totalOps = new LongAdder();
    List<Thread> workers = new ArrayList<>(threads);

    for (int t = 0; t < threads; t++) {
      int seed = t;
      Thread worker =
          new Thread(
              () -> {
                Random rnd = new Random(seed * 0x9E3779B9L + 1);
                ready.countDown();
                try {
                  startGate.await();
                } catch (InterruptedException e) {
                  Thread.currentThread().interrupt();
                  return;
                }
                long ops = 0;
                while (running.get()) {
                  for (int i = 0; i < OP_BATCH; i++) {
                    int key = rnd.nextInt(keyspace);
                    if (rnd.nextInt(100) < readPercent) {
                      cache.get(key);
                    } else {
                      cache.put(key, key);
                    }
                  }
                  ops += OP_BATCH;
                }
                totalOps.add(ops);
              },
              "bench-worker-" + t);
      worker.start();
      workers.add(worker);
    }

    ready.await();
    long startNanos = System.nanoTime();
    startGate.countDown();
    Thread.sleep(durationMillis);
    running.set(false);
    for (Thread worker : workers) {
      worker.join();
    }
    long elapsedNanos = System.nanoTime() - startNanos;
    return new Result(totalOps.sum(), elapsedNanos);
  }

  private static int intArg(String[] args, int index, int fallback) {
    return index < args.length ? Integer.parseInt(args[index]) : fallback;
  }

  private record Result(long operations, long elapsedNanos) {
    double seconds() {
      return elapsedNanos / 1_000_000_000.0;
    }

    double throughput() {
      return operations / seconds();
    }
  }
}

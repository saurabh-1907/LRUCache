package com.ppo.cache;

/**
 * A monotonic nanosecond time source.
 *
 * <p>Abstracted so that TTL behaviour can be exercised deterministically in tests without real
 * sleeps: production code uses {@link #system()} while tests inject a controllable fake.
 *
 * <p>Implementations must be thread-safe.
 */
public interface Ticker {

  /**
   * Returns the current reading of a monotonic clock in nanoseconds. Only the difference between
   * two readings is meaningful; the absolute value carries no meaning.
   *
   * @return a monotonic nanosecond reading
   */
  long nanos();

  /**
   * Returns a ticker backed by {@link System#nanoTime()}.
   *
   * @return the system ticker
   */
  static Ticker system() {
    return System::nanoTime;
  }
}

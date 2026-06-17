package com.ppo.cache;

import java.time.Duration;

/**
 * A {@link Ticker} whose reading advances only when a test asks it to, allowing TTL behaviour to be
 * verified deterministically without real sleeps.
 */
final class FakeTicker implements Ticker {

  private volatile long nanos;

  /** Advances the clock by {@code duration} and returns the new reading. */
  long advance(Duration duration) {
    nanos += duration.toNanos();
    return nanos;
  }

  @Override
  public long nanos() {
    return nanos;
  }
}

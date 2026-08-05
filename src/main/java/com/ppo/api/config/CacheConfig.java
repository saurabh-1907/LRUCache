package com.ppo.api.config;

import com.ppo.cache.Cache;
import com.ppo.cache.LruCache;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Wires the thread-safe {@link LruCache} as a singleton bean sized from configuration. */
@Configuration
public class CacheConfig {

  /**
   * @param capacity maximum number of live entries the cache may hold
   * @param concurrencyLevel lock-striping hint (expected concurrent writers)
   */
  @Bean
  public Cache<String, String> lruCache(
      @Value("${cache.capacity:100000}") int capacity,
      @Value("${cache.concurrency-level:16}") int concurrencyLevel) {
    return new LruCache<>(capacity, concurrencyLevel);
  }
}

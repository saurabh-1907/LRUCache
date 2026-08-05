package com.ppo.api;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Entry point for the LRU cache REST microservice.
 *
 * <p>Exposes the in-memory {@link com.ppo.cache.LruCache} over HTTP with a PostgreSQL write-through
 * store, so that cached values survive restarts and cache misses are served from the durable store.
 */
@SpringBootApplication
public class CacheServiceApplication {

  public static void main(String[] args) {
    SpringApplication.run(CacheServiceApplication.class, args);
  }
}

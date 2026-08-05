package com.ppo.api.web;

import com.ppo.api.service.CacheService;
import com.ppo.api.service.CacheStats;
import java.time.Duration;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** REST API exposing the write-through cache: get / put / delete / stats. */
@RestController
@RequestMapping("/api")
public class CacheController {

  private final CacheService service;

  public CacheController(CacheService service) {
    this.service = service;
  }

  /** Returns the value for {@code key}, or 404 if absent/expired. */
  @GetMapping("/cache/{key}")
  public ResponseEntity<Map<String, String>> get(@PathVariable("key") String key) {
    return service
        .get(key)
        .map(value -> ResponseEntity.ok(Map.of("key", key, "value", value)))
        .orElseGet(() -> ResponseEntity.notFound().build());
  }

  /** Stores a value under {@code key}, write-through to PostgreSQL. */
  @PutMapping("/cache/{key}")
  public ResponseEntity<Void> put(@PathVariable("key") String key, @RequestBody PutRequest body) {
    if (body == null || body.value() == null) {
      return ResponseEntity.badRequest().build();
    }
    Duration ttl = body.ttlSeconds() == null ? null : Duration.ofSeconds(body.ttlSeconds());
    service.put(key, body.value(), ttl);
    return ResponseEntity.noContent().build();
  }

  /** Removes {@code key} from the cache and the store. */
  @DeleteMapping("/cache/{key}")
  public ResponseEntity<Void> delete(@PathVariable("key") String key) {
    return service.remove(key)
        ? ResponseEntity.noContent().build()
        : ResponseEntity.notFound().build();
  }

  /** Returns hit/miss/throughput statistics for the cache. */
  @GetMapping("/stats")
  public CacheStats stats() {
    return service.stats();
  }
}

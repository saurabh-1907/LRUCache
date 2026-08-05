package com.ppo.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ppo.api.store.CacheEntryEntity;
import com.ppo.api.store.CacheEntryRepository;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.MockMvc;

/**
 * End-to-end tests of the REST microservice over an in-memory H2 store.
 *
 * <p>A fresh application context per test method ({@link DirtiesContext}) resets both the singleton
 * in-memory cache and its counters, so hit/miss assertions stay exact.
 */
@SpringBootTest
@AutoConfigureMockMvc
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class CacheApiIntegrationTest {

  @Autowired private MockMvc mvc;
  @Autowired private CacheEntryRepository store;

  @Test
  void putIsWrittenThroughToStoreAndServedFromCache() throws Exception {
    mvc.perform(
            put("/api/cache/user:1")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"value\":\"alice\"}"))
        .andExpect(status().isNoContent());

    // Write-through: the durable store holds the row immediately.
    assertThat(store.findById("user:1"))
        .isPresent()
        .get()
        .extracting(CacheEntryEntity::getValue)
        .isEqualTo("alice");

    mvc.perform(get("/api/cache/user:1"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.value").value("alice"));
  }

  @Test
  void getUnknownKeyReturns404() throws Exception {
    mvc.perform(get("/api/cache/missing")).andExpect(status().isNotFound());
  }

  @Test
  void readThroughLoadsFromStoreOnCacheMiss() throws Exception {
    // Seed only the durable store; the in-memory cache starts empty.
    store.save(new CacheEntryEntity("seed:1", "fromdb", null, Instant.now()));

    mvc.perform(get("/api/cache/seed:1"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.value").value("fromdb"));
  }

  @Test
  void statsExposeHitsMissesAndPuts() throws Exception {
    mvc.perform(
        put("/api/cache/k").contentType(MediaType.APPLICATION_JSON).content("{\"value\":\"v\"}"));
    mvc.perform(get("/api/cache/k")); // cache hit
    mvc.perform(get("/api/cache/absent")); // cache + store miss

    mvc.perform(get("/api/stats"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.hits").value(1))
        .andExpect(jsonPath("$.misses").value(1))
        .andExpect(jsonPath("$.puts").value(1))
        .andExpect(jsonPath("$.storeWrites").value(1));
  }

  @Test
  void deleteRemovesFromCacheAndStore() throws Exception {
    mvc.perform(
        put("/api/cache/d").contentType(MediaType.APPLICATION_JSON).content("{\"value\":\"x\"}"));

    mvc.perform(delete("/api/cache/d")).andExpect(status().isNoContent());

    assertThat(store.findById("d")).isEmpty();
    mvc.perform(get("/api/cache/d")).andExpect(status().isNotFound());
  }

  @Test
  void putWithTtlPersistsExpiryInStore() throws Exception {
    mvc.perform(
            put("/api/cache/tok")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"value\":\"t\",\"ttlSeconds\":300}"))
        .andExpect(status().isNoContent());

    assertThat(store.findById("tok"))
        .isPresent()
        .get()
        .satisfies(e -> assertThat(e.getExpiresAt()).isNotNull());
  }
}

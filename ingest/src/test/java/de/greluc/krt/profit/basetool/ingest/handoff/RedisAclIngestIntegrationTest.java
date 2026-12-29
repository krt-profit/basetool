/*
 * Profit Basetool - squadron-management web app.
 * Copyright (C) 2026 Lucas Greuloch
 *
 * SPDX-License-Identifier: GPL-3.0-only
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, version 3.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */

package de.greluc.krt.profit.basetool.ingest.handoff;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.greluc.krt.profit.basetool.ingest.support.TestProperties;
import de.greluc.krt.profit.basetool.testsupport.containers.TestImages;
import de.greluc.krt.profit.basetool.testsupport.redis.RedisAclTemplate;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.connection.RedisConnection;
import org.springframework.data.redis.connection.RedisStandaloneConfiguration;
import org.springframework.data.redis.connection.ReturnType;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.RedisOperations;
import org.springframework.data.redis.core.SessionCallback;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.images.builder.Transferable;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;
import tools.jackson.databind.json.JsonMapper;

/**
 * Runs the gateway's real handoff staging under its own ACL user, against the committed ACL
 * template with {@code default} switched off (REQ-SEC-068, ADR-0207).
 *
 * <p>The gateway writes {@code ingest:handoff:<sub>:<id>} with a TTL and keeps an index list under
 * {@code ingest:handoff-index:}, evicting past the cap. That is all it may do: a session key,
 * {@code SCAN} (which would list every session id) and every channel are refused.
 */
@Testcontainers
class RedisAclIngestIntegrationTest {

  @Container
  static final GenericContainer<?> REDIS =
      new GenericContainer<>(DockerImageName.parse(TestImages.REDIS))
          .withExposedPorts(6379)
          .withCopyToContainer(
              Transferable.of(RedisAclTemplate.renderShared(values())), "/etc/redis/users.acl")
          .withCommand("redis-server", "--aclfile", "/etc/redis/users.acl");

  private LettuceConnectionFactory ingest;
  private LettuceConnectionFactory admin;

  @BeforeEach
  void setUp() {
    ingest = connect(RedisAclTemplate.INGEST_USER, "REDIS_INGEST_PASSWORD");
    admin = connect(RedisAclTemplate.ADMIN_USER, "REDIS_PASSWORD");
  }

  @AfterEach
  void tearDown() {
    ingest.destroy();
    admin.destroy();
  }

  @Test
  void stagingAndTheCapEvictionRunUnderTheIngestUser() {
    HandoffStagingService service =
        new HandoffStagingService(
            template(ingest), JsonMapper.builder().build(), TestProperties.ingest());

    String first =
        service
            .stageDraft("versekit", "sub-acl", HandoffKind.REFINERY, "{\"goodsMatched\":1}", 1)
            .handoffId();
    String second =
        service
            .stageDraft("versekit", "sub-acl", HandoffKind.REFINERY, "{\"goodsMatched\":2}", 1)
            .handoffId();

    StringRedisTemplate observer = template(admin);
    assertThat(observer.hasKey("ingest:handoff:sub-acl:" + second)).isTrue();
    assertThat(observer.hasKey("ingest:handoff:sub-acl:" + first))
        .as("the cap evicted the first handoff: LPOP + DEL ran under the ingest user")
        .isFalse();
    assertThat(observer.getExpire("ingest:handoff-index:drafts:versekit:sub-acl")).isPositive();
  }

  @Test
  void theMassChangeDigestRunsUnderTheIngestUser() {
    var config = TestProperties.ingest();
    var service = new HandoffStagingService(template(ingest), JsonMapper.builder().build(), config);
    Instant stagedAt = Instant.now().minus(Duration.ofMinutes(25));
    HandoffStagingService.Staged staged =
        service.stageMassChange(
            "versekit",
            "sub-acl",
            "{\"resource\":\"stock\",\"stagedAt\":\"" + stagedAt + "\"}",
            4096);

    service.rememberMassChange(
        "versekit",
        "sub-acl",
        new HandoffStagingService.HeldMassChange("d1", staged.handoffId(), "held"),
        config.massChangeDeadline(stagedAt));

    assertThat(service.liveMassChange("versekit", "sub-acl", "d1"))
        .as("SET and GET of the digest ran under the ingest user")
        .isNotNull();
    var observer = template(admin);
    long before = observer.getExpire(staged.key());
    long digestTtl = observer.getExpire("ingest:handoff-digest:mass:versekit:sub-acl");
    long after = observer.getExpire(staged.key());
    assertThat(after).isPositive();
    assertThat(digestTtl).isBetween(after, before);
  }

  @Test
  void theExchangeRegistryIsReadOnlyForTheIngestUser() {
    template(admin).opsForValue().set("exchange:registry", "{}");
    StringRedisTemplate template = template(ingest);

    assertThat(template.opsForValue().get("exchange:registry")).isEqualTo("{}");
    assertThatThrownBy(() -> template.opsForValue().set("exchange:registry", "{\"enabled\":true}"))
        .as("the gateway must never rewrite its own registry")
        .isInstanceOf(DataAccessException.class);
    assertThatThrownBy(() -> template.delete("exchange:registry"))
        .isInstanceOf(DataAccessException.class);
  }

  @Test
  void theGatewayCountsExchangeQuotasInItsOwnKeysOnly() {
    StringRedisTemplate template = template(ingest);

    assertThat(template.opsForValue().increment("ingest:xch:quota:versekit:m-1:2026-09-27"))
        .isEqualTo(1L);
    assertThatThrownBy(() -> template.opsForValue().increment("exchange:registry"))
        .as("the registry mirror stays read-only")
        .isInstanceOf(DataAccessException.class);
  }

  @Test
  void theBudgetAndTheIdempotencyLockRunUnderTheIngestUser() {
    StringRedisTemplate template = template(ingest);
    String budget = "ingest:xch:budget:m:versekit:m-1";

    assertThat(template.opsForZSet().add(budget, "ingest:xch:idem:k|512", 1_000.0)).isTrue();
    assertThat(template.opsForZSet().add(budget, "ingest:xch:idem:j|256", 2_000.0)).isTrue();
    assertThat(template.opsForZSet().rangeByScore(budget, 0, 1_500.0))
        .containsExactly("ingest:xch:idem:k|512");
    assertThat(template.opsForZSet().remove(budget, "ingest:xch:idem:k|512")).isEqualTo(1L);
    assertThat(template.opsForZSet().score(budget, "ingest:xch:idem:j|256")).isEqualTo(2_000.0);
    assertThat(template.opsForZSet().range(budget, 0, -1)).containsExactly("ingest:xch:idem:j|256");
    assertThat(
            template
                .opsForValue()
                .setIfAbsent("ingest:xch:idem-lock:versekit:m-1:h", "1", Duration.ofMinutes(2)))
        .isTrue();
    assertThatThrownBy(() -> template.opsForZSet().add("exchange:registry", "x", 1.0))
        .as("the registry mirror stays read-only")
        .isInstanceOf(DataAccessException.class);
  }

  @Test
  void commandsNoCodePathSendsAreRefusedOnItsOwnKeys() {
    StringRedisTemplate template = template(ingest);
    String budget = "ingest:xch:budget:m:versekit:m-2";
    assertThat(template.opsForZSet().add(budget, "ingest:xch:idem:k|512", 1_000.0)).isTrue();

    assertThatThrownBy(() -> template.opsForZSet().removeRangeByScore(budget, 0, 1_500.0))
        .as("the budget prunes with ZRANGEBYSCORE and ZREM inside its transaction")
        .isInstanceOf(DataAccessException.class);
    assertThatThrownBy(() -> template.unlink(budget))
        .as("keys are deleted with DEL")
        .isInstanceOf(DataAccessException.class);
    assertThat(template.delete(budget)).isTrue();
  }

  @Test
  void everythingBeyondItsOwnKeysIsRefused() {
    StringRedisTemplate template = template(ingest);

    assertThatThrownBy(() -> template.opsForValue().get("basetool:session:sessions:x"))
        .isInstanceOf(DataAccessException.class);
    assertThatThrownBy(() -> template.convertAndSend("basetool:livesync:changed", "{}"))
        .isInstanceOf(DataAccessException.class);
    try (RedisConnection connection = ingest.getConnection()) {
      assertThatThrownBy(() ->
              connection
                  .keyCommands()
                  .scan(org.springframework.data.redis.core.ScanOptions.NONE)
                  .hasNext())
          .as("SCAN is not key-checked and would list every session id")
          .isInstanceOf(DataAccessException.class);
      assertThat(connection.serverCommands().info("server")).isNotEmpty();
    }
  }

  @Test
  void anOptimisticTransactionRunsUnderTheIngestUserOnItsOwnKeysOnly() {
    StringRedisTemplate template = template(ingest);
    String counter = "ingest:xch:quota:versekit:m-3:2026-11-16";
    String budget = "ingest:xch:budget:m:versekit:m-3";
    template.opsForValue().set(counter, "4");
    template.opsForZSet().add(budget, "ingest:xch:idem:k|512", 1_000.0);

    List<Object> replies =
        template.execute(
            new SessionCallback<>() {
              @Override
              public <K, V> List<Object> execute(RedisOperations<K, V> operations) {
                template.watch(List.of(counter, budget));
                assertThat(template.opsForZSet().zCard(budget)).isEqualTo(1L);
                template.multi();
                template.opsForValue().increment(counter, 3);
                template.opsForValue().decrement(counter, 2);
                return template.exec();
              }
            });
    template.execute(
        new SessionCallback<>() {
          @Override
          public <K, V> Object execute(RedisOperations<K, V> operations) {
            template.watch(counter);
            template.unwatch();
            template.multi();
            template.opsForValue().increment(counter, 10);
            template.discard();
            return null;
          }
        });

    assertThat(replies).as("WATCH, ZCARD, MULTI, INCRBY, DECRBY and EXEC").containsExactly(7L, 5L);
    assertThat(template.opsForValue().get(counter))
        .as("UNWATCH and DISCARD dropped the queued increment")
        .isEqualTo("5");
    assertThatThrownBy(() -> template.watch("basetool:session:sessions:x"))
        .as("WATCH is key-checked like every other command")
        .isInstanceOf(DataAccessException.class);
  }

  @Test
  void theIngestUserRunsNoScript() {
    byte[] script = "return redis.call('GET', KEYS[1])".getBytes(StandardCharsets.UTF_8);
    byte[] ownKey = "ingest:xch:idem-lock:acl".getBytes(StandardCharsets.UTF_8);
    String sha =
        template(admin)
            .execute((RedisCallback<String>) c -> c.scriptingCommands().scriptLoad(script));

    try (RedisConnection connection = ingest.getConnection()) {
      assertThatThrownBy(
              () -> connection.scriptingCommands().eval(script, ReturnType.VALUE, 1, ownKey))
          .as("EVAL is refused even on the user's own keys (ADR-0389)")
          .isInstanceOf(DataAccessException.class);
      assertThatThrownBy(
              () -> connection.scriptingCommands().evalSha(sha, ReturnType.VALUE, 1, ownKey))
          .as("EVALSHA of a script the admin loaded is refused")
          .isInstanceOf(DataAccessException.class);
    }
  }

  /**
   * Connects as an ACL user.
   *
   * @param user the ACL user.
   * @param passwordVariable the template variable holding its password.
   * @return a started connection factory.
   */
  private static LettuceConnectionFactory connect(String user, String passwordVariable) {
    RedisStandaloneConfiguration configuration =
        new RedisStandaloneConfiguration(REDIS.getHost(), REDIS.getMappedPort(6379));
    configuration.setUsername(user);
    configuration.setPassword(RedisAclTemplate.E2E_PASSWORDS.get(passwordVariable));
    LettuceConnectionFactory factory = new LettuceConnectionFactory(configuration);
    factory.afterPropertiesSet();
    factory.start();
    return factory;
  }

  /**
   * Builds a string template over a factory.
   *
   * @param factory the connection factory.
   * @return the template.
   */
  private static StringRedisTemplate template(LettuceConnectionFactory factory) {
    StringRedisTemplate template = new StringRedisTemplate(factory);
    template.afterPropertiesSet();
    return template;
  }

  /**
   * The template's variables for this suite.
   *
   * @return the E2E throwaway passwords plus {@code REDIS_DEFAULT_USER=off}.
   */
  private static Map<String, String> values() {
    Map<String, String> values = new HashMap<>(RedisAclTemplate.E2E_PASSWORDS);
    values.put("REDIS_DEFAULT_USER", "off");
    return values;
  }
}

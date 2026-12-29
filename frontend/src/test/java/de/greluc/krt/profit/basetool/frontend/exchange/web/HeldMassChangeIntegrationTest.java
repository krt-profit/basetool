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

package de.greluc.krt.profit.basetool.frontend.exchange.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.frontend.exchange.client.ExchangeBackendClient;
import de.greluc.krt.profit.basetool.frontend.exchange.model.ConnectedAppMassChangeResultDto;
import de.greluc.krt.profit.basetool.frontend.exchange.web.ConnectedAppsConfirmRelayController.HandoffRef;
import de.greluc.krt.profit.basetool.frontend.exchange.web.ConnectedAppsConfirmRelayController.StagedMassChange;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendServiceException;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.IngestHandoffService;
import de.greluc.krt.profit.basetool.frontend.kernel.model.HandoffKind;
import de.greluc.krt.profit.basetool.testsupport.containers.TestImages;
import de.greluc.krt.profit.basetool.testsupport.redis.RedisAclTemplate;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.connection.RedisStandaloneConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceConnection;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.Cursor;
import org.springframework.data.redis.core.ScanOptions;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;
import org.testcontainers.utility.MountableFile;
import tools.jackson.databind.json.JsonMapper;

/**
 * What the frontend keeps of a change set a member has yet to confirm, against the session Redis
 * with its real access rules: no longer than the staging lifetime counted from the gateway's
 * staging, and none of its text in the session (REQ-XCH-021).
 */
@Testcontainers
class HeldMassChangeIntegrationTest {

  private static final String NOTE = "meet me at the old station";

  @Container
  static final GenericContainer<?> SESSION_STORE =
      new GenericContainer<>(DockerImageName.parse(TestImages.REDIS))
          .withExposedPorts(6379)
          .withCopyFileToContainer(
              MountableFile.forHostPath(
                  RedisAclTemplate.repositoryPath("docker/test-redis/session-users.acl")),
              "/etc/redis/users.acl")
          .withCommand("redis-server", "--aclfile", "/etc/redis/users.acl");

  private final IngestHandoffService handoffs = mock(IngestHandoffService.class);
  private final ExchangeBackendClient backend = mock(ExchangeBackendClient.class);
  private final MockHttpSession session = new MockHttpSession();
  private final OidcUser member = member();
  private LettuceConnectionFactory factory;
  private StringRedisTemplate redis;
  private ConnectedAppsConfirmRelayController controller;

  @BeforeEach
  void connect() {
    var configuration =
        new RedisStandaloneConfiguration(
            SESSION_STORE.getHost(), SESSION_STORE.getMappedPort(6379));
    configuration.setUsername(RedisAclTemplate.FRONTEND_USER);
    configuration.setPassword(
        RedisAclTemplate.E2E_PASSWORDS.get("REDIS_SESSION_FRONTEND_PASSWORD"));
    factory = new LettuceConnectionFactory(configuration);
    factory.afterPropertiesSet();
    redis = new StringRedisTemplate(factory);
    controller =
        new ConnectedAppsConfirmRelayController(
            handoffs,
            backend,
            new HeldMassChangeStore(redis, JsonMapper.builder().build(), "basetool:session"));
    when(handoffs.consume(any(), any(), any(), any())).thenReturn(Optional.empty());
    when(backend.confirmMassChange(any()))
        .thenReturn(
            new ConnectedAppMassChangeResultDto(
                "VerseKit", "loadout-notes", false, 1, 0, 0, 1, null));
  }

  @AfterEach
  void disconnect() {
    factory.destroy();
  }

  @Test
  void neitherTheSessionNorRedisHoldsTheTextOnceTheStagingLifetimeIsOver() {
    assertThat(keys()).isEmpty();
    Instant deadline = Instant.now().plusSeconds(3);
    String handoff = staged(deadline.minus(HeldMassChangeStore.STAGING_LIFETIME));

    assertThat(load(handoff, session)).isEqualTo(HttpStatus.OK);
    assertThat(redisTexts()).hasSize(1).allSatisfy(text -> assertThat(text).contains(NOTE));
    assertExpiresAt(deadline);
    assertThat(sessionTexts()).noneSatisfy(text -> assertThat(text).contains(NOTE));

    await().atMost(Duration.ofSeconds(20)).until(() -> redisTexts().isEmpty());
    assertThat(load(handoff, session)).isEqualTo(HttpStatus.NOT_FOUND);
    assertThat(apply(handoff, session, member)).isEqualTo(HttpStatus.NOT_FOUND);
    assertThat(sessionTexts()).noneSatisfy(text -> assertThat(text).contains(NOTE));
    verify(backend, never()).confirmMassChange(any());
  }

  @Test
  void aConfirmedAndADiscardedChangeSetIsGoneAtOnce() {
    String confirmed = staged(Instant.now());
    String discarded = staged(Instant.now());
    load(confirmed, session);
    load(discarded, session);

    assertThat(redisTexts()).hasSize(2);
    assertThat(apply(confirmed, session, member)).isEqualTo(HttpStatus.OK);
    assertThat(redisTexts()).hasSize(1);
    controller.discard(new HandoffRef(discarded), member, session);

    assertThat(redisTexts()).isEmpty();
    assertThat(Collections.list(session.getAttributeNames())).isEmpty();
    assertThat(apply(discarded, session, member)).isEqualTo(HttpStatus.NOT_FOUND);
  }

  @Test
  void twoTabsKeepTheirOwnChangeSetsAndAReloadShowsTheKeptOneAgain() {
    String one = staged(Instant.now());
    String other = staged(Instant.now());

    assertThat(load(one, session)).isEqualTo(HttpStatus.OK);
    assertThat(load(other, session)).isEqualTo(HttpStatus.OK);
    assertThat(load(one, session)).isEqualTo(HttpStatus.OK);
    assertThat(apply(one, session, member)).isEqualTo(HttpStatus.OK);
    assertThat(apply(one, session, member)).isEqualTo(HttpStatus.NOT_FOUND);
    assertThat(apply(other, session, member)).isEqualTo(HttpStatus.OK);
    verify(backend, times(2)).confirmMassChange(any());
  }

  @Test
  void anotherSessionAndAnotherMemberGetNothing() {
    String handoff = staged(Instant.now());
    load(handoff, session);

    assertThat(load(handoff, new MockHttpSession())).isEqualTo(HttpStatus.NOT_FOUND);
    assertThat(apply(handoff, new MockHttpSession(), member)).isEqualTo(HttpStatus.NOT_FOUND);
    controller.discard(new HandoffRef(handoff), member, new MockHttpSession());
    assertThat(redisTexts()).hasSize(1);
    assertThat(apply(handoff, session, member())).isEqualTo(HttpStatus.NOT_FOUND);
    verify(backend, never()).confirmMassChange(any());
  }

  @Test
  void aRefusedConfirmationIsKeptForTheRemainingTimeAndNoLonger() {
    Instant stagedAt = Instant.now().minus(Duration.ofMinutes(20));
    String handoff = staged(stagedAt);
    load(handoff, session);
    when(backend.confirmMassChange(any()))
        .thenThrow(
            new BackendServiceException(
                "held", null, 409, "PESSIMISTIC_LOCK", null, List.of(), "held"));

    assertThat(apply(handoff, session, member)).isEqualTo(HttpStatus.CONFLICT);

    assertExpiresAt(stagedAt.plus(Duration.ofMinutes(30)));
    assertThat(load(handoff, session)).isEqualTo(HttpStatus.OK);
  }

  private @NotNull String staged(@NotNull Instant stagedAt) {
    String handoff = "handoff-" + UUID.randomUUID();
    StagedMassChange change =
        new StagedMassChange(
            "versekit",
            "key-1",
            "loadout-notes",
            JsonMapper.builder()
                .build()
                .readTree("{\"ops\":[{\"op\":\"set\",\"text\":\"" + NOTE + "\"}]}"),
            stagedAt,
            "key-of-the-request");
    when(handoffs.consume(
            eq(member.getSubject()),
            eq(handoff),
            eq(HandoffKind.MASS_CHANGE),
            eq(StagedMassChange.class)))
        .thenReturn(Optional.of(change))
        .thenReturn(Optional.empty());
    return handoff;
  }

  private @NotNull HttpStatusCode load(@NotNull String handoff, @NotNull MockHttpSession on) {
    return controller.load(new HandoffRef(handoff), member, on).getStatusCode();
  }

  private @NotNull HttpStatusCode apply(
      @NotNull String handoff, @NotNull MockHttpSession on, @NotNull OidcUser as) {
    return controller.apply(new HandoffRef(handoff), as, on).getStatusCode();
  }

  private @NotNull List<String> keys() {
    try (Cursor<String> found =
        redis.scan(ScanOptions.scanOptions().match("*" + member.getSubject() + "*").build())) {
      return found.stream().distinct().toList();
    }
  }

  private @NotNull List<String> redisTexts() {
    return keys().stream()
        .map(key -> redis.opsForValue().get(key))
        .filter(Objects::nonNull)
        .toList();
  }

  private void assertExpiresAt(@NotNull Instant deadline) {
    List<String> held = keys();
    assertThat(held).hasSize(1);
    byte[] key = held.getFirst().getBytes(StandardCharsets.UTF_8);
    try (var connection = (LettuceConnection) factory.getConnection()) {
      var expiry = connection.getNativeConnection().pexpiretime(key);
      assertThat(expiry.toCompletableFuture())
          .succeedsWithin(factory.getClientConfiguration().getCommandTimeout())
          .isEqualTo(deadline.toEpochMilli());
    }
  }

  private @NotNull List<String> sessionTexts() {
    return Collections.list(session.getAttributeNames()).stream()
        .map(name -> name + "=" + session.getAttribute(name))
        .toList();
  }

  private static @NotNull OidcUser member() {
    OidcUser user = mock(OidcUser.class);
    when(user.getSubject()).thenReturn(UUID.randomUUID().toString());
    return user;
  }
}

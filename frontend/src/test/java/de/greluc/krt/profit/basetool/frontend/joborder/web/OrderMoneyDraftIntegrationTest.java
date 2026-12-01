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

package de.greluc.krt.profit.basetool.frontend.joborder.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.frontend.joborder.client.JobOrderMoneyBackendClient;
import de.greluc.krt.profit.basetool.frontend.joborder.model.OrderMoneyDraft;
import de.greluc.krt.profit.basetool.testsupport.containers.TestImages;
import de.greluc.krt.profit.basetool.testsupport.redis.RedisAclTemplate;
import java.time.Duration;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.connection.RedisStandaloneConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.security.web.authentication.logout.SecurityContextLogoutHandler;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;
import org.testcontainers.utility.MountableFile;
import tools.jackson.databind.json.JsonMapper;

/** Exercises the authenticated draft slot, its Redis TTL and conditional removal. */
@Testcontainers
class OrderMoneyDraftIntegrationTest {

  @Container
  static final GenericContainer<?> SESSION_STORE =
      new GenericContainer<>(DockerImageName.parse(TestImages.REDIS))
          .withExposedPorts(6379)
          .withCopyFileToContainer(
              MountableFile.forHostPath(
                  RedisAclTemplate.repositoryPath("docker/test-redis/session-users.acl")),
              "/etc/redis/users.acl")
          .withCommand("redis-server", "--aclfile", "/etc/redis/users.acl");

  private final UUID order = UUID.randomUUID();
  private final MockHttpSession session = new MockHttpSession();
  private final OidcUser member = member();
  private final JsonMapper json = JsonMapper.builder().build();
  private LettuceConnectionFactory factory;
  private StringRedisTemplate redis;
  private OrderMoneyDraftStore store;
  private OrderMoneyDraftController controller;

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
    store = new OrderMoneyDraftStore(redis, json, "basetool:session");
    controller = new OrderMoneyDraftController(store, mock(JobOrderMoneyBackendClient.class));
  }

  @AfterEach
  void disconnect() {
    factory.destroy();
  }

  @Test
  void resumeIsScopedAndStaleCleanupCannotRemoveANewerAttempt() {
    OrderMoneyDraft draft = draft();
    assertThat(controller.stage(order, draft, session, member).getStatusCode())
        .isEqualTo(HttpStatus.CREATED);
    assertThat(controller.stage(order, draft(), session, member).getStatusCode())
        .isEqualTo(HttpStatus.CONFLICT);
    var result = controller.read(order, session, member);
    assertThat(result.getHeaders().getCacheControl()).contains("no-store");
    assertThat(result.getBody()).isEqualTo(draft);
    assertThat(controller.read(order, session, member()).getBody()).isNull();
    assertThat(controller.read(UUID.randomUUID(), session, member).getBody()).isNull();
    assertThat(controller.forget(order, draft.reference(), session, member).getStatusCode())
        .isEqualTo(HttpStatus.NO_CONTENT);

    OrderMoneyDraft successor = draft();
    controller.stage(order, successor, session, member);
    assertThat(controller.forget(order, draft.reference(), session, member).getStatusCode())
        .isEqualTo(HttpStatus.NOT_FOUND);
    assertThat(controller.read(order, session, member).getBody()).isEqualTo(successor);
  }

  @Test
  void readsAndConflictsDoNotExtendTheOneHourExpiry() {
    controller.stage(order, draft(), session, member);
    String key = store.key(session.getId(), member.getSubject(), order);
    assertThat(redis.getExpire(key)).isBetween(3590L, 3600L);
    redis.expire(key, Duration.ofMinutes(1));
    controller.read(order, session, member);
    controller.stage(order, draft(), session, member);
    assertThat(redis.getExpire(key)).isBetween(1L, 60L);
    redis.expire(key, Duration.ZERO);
    assertThat(controller.read(order, session, member).getStatusCode())
        .isEqualTo(HttpStatus.NO_CONTENT);
    assertThat(controller.stage(order, draft(), session, member).getStatusCode())
        .isEqualTo(HttpStatus.CREATED);
  }

  @Test
  void logoutMakesTheDraftUnavailableEvenToTheSameAccount() {
    controller.stage(order, draft(), session, member);
    var request = new MockHttpServletRequest();
    request.setSession(session);
    new SecurityContextLogoutHandler().logout(request, new MockHttpServletResponse(), null);
    assertThat(session.isInvalid()).isTrue();
    assertThat(controller.read(order, new MockHttpSession(), member).getStatusCode())
        .isEqualTo(HttpStatus.NO_CONTENT);
  }

  private OrderMoneyDraft draft() {
    return new OrderMoneyDraft(
        UUID.randomUUID(),
        UUID.randomUUID(),
        OrderMoneyDraft.Command.MOVEMENT,
        json.createObjectNode()
            .put("amount", "123")
            .put("destinationHolderId", UUID.randomUUID().toString()),
        null);
  }

  private static OidcUser member() {
    OidcUser user = mock(OidcUser.class);
    when(user.getSubject()).thenReturn(UUID.randomUUID().toString());
    return user;
  }
}

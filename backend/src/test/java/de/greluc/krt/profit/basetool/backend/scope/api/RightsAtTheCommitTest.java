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

package de.greluc.krt.profit.basetool.backend.scope.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.identity.api.KeycloakService;
import de.greluc.krt.profit.basetool.backend.identity.api.KeycloakSyncProperties;
import de.greluc.krt.profit.basetool.backend.identity.api.Role;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.identity.api.UserReconciliationService;
import de.greluc.krt.profit.basetool.backend.identity.api.UserRepository;
import de.greluc.krt.profit.basetool.backend.identity.api.events.AccountErasedEvent;
import de.greluc.krt.profit.basetool.backend.identity.api.events.MemberDepartedEvent;
import de.greluc.krt.profit.basetool.backend.identity.api.events.UserRolesChangedEvent;
import de.greluc.krt.profit.basetool.backend.identity.internal.KeycloakAdminOtpMarker;
import de.greluc.krt.profit.basetool.backend.kernel.Roles;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnitCascadeService;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnitMembershipRepository;
import de.greluc.krt.profit.basetool.backend.platform.api.AuthoritiesCacheProperties;
import de.greluc.krt.profit.basetool.backend.platform.api.ClientDirectory;
import de.greluc.krt.profit.basetool.backend.service.RecordingTransactionManager;
import de.greluc.krt.profit.basetool.backend.support.BoundProperties;
import de.greluc.krt.profit.basetool.backend.support.SecondFactorClaims;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AutoClose;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.transaction.autoconfigure.TransactionAutoConfiguration;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * A committed change of a member's rights holds from the commit on, whatever else reacts to it
 * (REQ-SEC-088), through the production transaction proxies and listeners.
 */
class RightsAtTheCommitTest {

  private static final Duration LIMIT = Duration.ofSeconds(30);

  private static final UUID MEMBER = UUID.fromString("00000000-0000-0000-0000-00000000b001");

  private static final String ADMIN = Roles.authority(Roles.ADMIN);

  @AutoClose
  private final AnnotationConfigApplicationContext context =
      new AnnotationConfigApplicationContext(Rights.class);

  private final CustomJwtGrantedAuthoritiesConverter converter =
      context.getBean(CustomJwtGrantedAuthoritiesConverter.class);
  private final Members members = context.getBean(Members.class);
  private final StoredMember stored = context.getBean(StoredMember.class);
  private final KeycloakService keycloak = context.getBean(KeycloakService.class);

  private static List<Object> changes() {
    return List.of(
        new UserRolesChangedEvent(MEMBER),
        new AccountErasedEvent(MEMBER),
        new MemberDepartedEvent(MEMBER, MemberDepartedEvent.REASON_DISABLED));
  }

  @ParameterizedTest
  @MethodSource("changes")
  @DisplayName("whoever asks because of an announcement gets the new rights")
  void theNewRightsHoldAtAnAnnouncement(Object change) {
    assertThat(rights()).contains(ADMIN);
    CompletableFuture<Set<String>> seen = new CompletableFuture<>();

    members.withdrawAdmin(change, () -> seen.complete(rightsOfAnotherRequest()));

    assertThat(seen).isCompleted();
    assertThat(seen.join()).doesNotContain(ADMIN);
  }

  @Test
  @DisplayName("a call to Keycloak under way holds no old rights")
  void theNewRightsHoldDuringACallToKeycloak() {
    assertThat(rights()).contains(ADMIN);
    CompletableFuture<Set<String>> seen = new CompletableFuture<>();
    when(keycloak.revokeRealmRole(any(), anyString()))
        .thenAnswer(_ -> seen.complete(rightsOfAnotherRequest()));

    members.withdrawAdmin(new UserRolesChangedEvent(MEMBER), () -> {});

    assertThat(seen).isCompleted();
    assertThat(seen.join()).doesNotContain(ADMIN);
  }

  @ParameterizedTest
  @MethodSource("changes")
  @DisplayName("a rolled-back change drops nothing")
  void aRolledBackChangeKeepsTheRights(Object change) {
    assertThat(rights()).contains(ADMIN);

    assertThatIllegalStateException()
        .isThrownBy(() -> members.failToWithdrawAdmin(change))
        .withMessage(Members.FAILURE);

    assertThat(rights()).as("served from the cache").contains(ADMIN);
  }

  @ParameterizedTest
  @MethodSource("changes")
  @DisplayName("a change announced outside a transaction holds at once")
  void aChangeOutsideATransactionHoldsAtOnce(Object change) {
    assertThat(rights()).contains(ADMIN);
    stored.roles = Set.of();

    context.publishEvent(change);

    assertThat(rights()).doesNotContain(ADMIN);
  }

  private Set<String> rightsOfAnotherRequest() {
    return CompletableFuture.supplyAsync(this::rights)
        .orTimeout(LIMIT.toSeconds(), TimeUnit.SECONDS)
        .join();
  }

  private Set<String> rights() {
    Jwt token =
        Jwt.withTokenValue("token")
            .header("alg", "none")
            .subject(MEMBER.toString())
            .claim("sid", "session-1")
            .claim("azp", "basetool-frontend")
            .claims(SecondFactorClaims::attest)
            .build();
    return converter.convert(token).stream()
        .map(GrantedAuthority::getAuthority)
        .collect(Collectors.toSet());
  }

  /** The one member as stored, an admin at first. */
  static class StoredMember {

    private volatile Set<Role> roles = Set.of(admin());

    private User read() {
      User user = new User();
      user.setId(MEMBER);
      user.setRoles(roles);
      return user;
    }

    private static Role admin() {
      Role role = new Role();
      role.setCode(Roles.ADMIN);
      role.setName(Roles.ADMIN);
      role.setPermissions(Set.of());
      return role;
    }
  }

  /** Writes the roles of the one member. */
  @RequiredArgsConstructor
  static class Members {

    private static final String FAILURE = "the write failed";

    private final StoredMember stored;

    private final ApplicationEventPublisher events;

    /**
     * Withdraws Admin.
     *
     * @param change the event that tells of it
     * @param announcement runs at the commit
     */
    @Transactional
    public void withdrawAdmin(@NotNull Object change, @NotNull Runnable announcement) {
      TransactionSynchronizationManager.registerSynchronization(
          new TransactionSynchronization() {
            @Override
            public void afterCommit() {
              announcement.run();
            }
          });
      stored.roles = Set.of();
      events.publishEvent(change);
    }

    /**
     * Withdraws Admin and rolls back, so only a cached answer still names the role.
     *
     * @param change the event that tells of it
     */
    @Transactional
    public void failToWithdrawAdmin(@NotNull Object change) {
      withdrawAdmin(change, () -> {});
      throw new IllegalStateException(FAILURE);
    }
  }

  /** The rights cache behind the listener that calls Keycloak. */
  @Configuration
  @Import({KeycloakAdminOtpMarker.class, CustomJwtGrantedAuthoritiesConverter.class})
  @ImportAutoConfiguration(TransactionAutoConfiguration.class)
  static class Rights {

    @Bean
    StoredMember storedMember() {
      return new StoredMember();
    }

    @Bean
    Members members(StoredMember stored, ApplicationEventPublisher events) {
      return new Members(stored, events);
    }

    @Bean
    UserReconciliationService userReconciliationService(StoredMember stored) {
      UserReconciliationService service = mock();
      when(service.syncUser(any(Jwt.class))).thenAnswer(_ -> stored.read());
      return service;
    }

    @Bean
    PlatformTransactionManager transactionManager() {
      return new RecordingTransactionManager();
    }

    @Bean
    MeterRegistry meterRegistry() {
      return new SimpleMeterRegistry();
    }

    @Bean
    KeycloakService keycloakService() {
      return mock();
    }

    @Bean
    KeycloakSyncProperties keycloakSyncProperties() {
      return BoundProperties.bind(
          KeycloakSyncProperties.class,
          Map.of(
              "enabled",
              true,
              "admin-url",
              "http://keycloak.example.com",
              "realm",
              "basetool",
              "client-id",
              "backend-service",
              "client-secret",
              "unused"));
    }

    @Bean
    UserRepository userRepository() {
      return mock();
    }

    @Bean
    ClientDirectory clientDirectory() {
      return mock();
    }

    @Bean
    OrgUnitMembershipRepository orgUnitMembershipRepository() {
      return mock();
    }

    @Bean
    OrgUnitCascadeService orgUnitCascadeService() {
      return mock();
    }

    @Bean
    AuthoritiesCacheProperties authoritiesCacheProperties() {
      return BoundProperties.defaults(AuthoritiesCacheProperties.class);
    }
  }
}

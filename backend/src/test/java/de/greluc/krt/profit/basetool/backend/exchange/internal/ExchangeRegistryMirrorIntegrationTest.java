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

package de.greluc.krt.profit.basetool.backend.exchange.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.reset;

import de.greluc.krt.profit.basetool.backend.audit.api.AuditDomain;
import de.greluc.krt.profit.basetool.backend.audit.api.AuditEventRepository;
import de.greluc.krt.profit.basetool.backend.audit.api.ConnectedAppsAuditEventType;
import de.greluc.krt.profit.basetool.backend.audit.api.TradeRouteAuditEventType;
import de.greluc.krt.profit.basetool.backend.exchange.RouteToolSwitchRow;
import de.greluc.krt.profit.basetool.backend.kernel.ExternalServiceException;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.TradeRouteSettingsService;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.TradeRouteSettingsUpdateRequest;
import de.greluc.krt.profit.basetool.testsupport.containers.TestImages;
import de.greluc.krt.profit.basetool.testsupport.redis.RedisAclTemplate;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.connection.RedisStandaloneConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.images.builder.Transferable;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

@SpringBootTest(
    properties = {
      "app.exchange.mirror.enabled=true",
      "app.exchange.mirror.reconcile-interval=PT1H"
    })
@Testcontainers
class ExchangeRegistryMirrorIntegrationTest {

  private static final String KEY = "exchange:registry";

  @Container
  static final GenericContainer<?> REDIS =
      new GenericContainer<>(DockerImageName.parse(TestImages.REDIS))
          .withExposedPorts(6379)
          .withCopyToContainer(
              Transferable.of(RedisAclTemplate.renderShared(values())), "/etc/redis/users.acl")
          .withCommand("redis-server", "--aclfile", "/etc/redis/users.acl");

  @Autowired private ExchangeRegistryService registryService;
  @Autowired private ExchangeRegistryMirrorSync mirrorSync;
  @Autowired private TradeRouteSettingsService routeToolSettings;
  @Autowired private ExchangeRegistryReconcileTask reconcileTask;
  @Autowired private ExchangeClientRepository clientRepository;
  @Autowired private ExchangeSettingsRepository settingsRepository;
  @Autowired private AuditEventRepository auditEventRepository;
  @Autowired private PlatformTransactionManager transactionManager;
  @Autowired private MeterRegistry meterRegistry;
  @MockitoSpyBean private ExchangeRegistryMirror mirror;
  @Autowired private JdbcTemplate jdbc;
  private RouteToolSwitchRow routeTool;

  /**
   * Points the backend at the container, as its own ACL user.
   *
   * @param registry the property registry
   */
  @DynamicPropertySource
  static void redisProperties(@NotNull DynamicPropertyRegistry registry) {
    registry.add("spring.data.redis.host", REDIS::getHost);
    registry.add("spring.data.redis.port", () -> REDIS.getMappedPort(6379));
    registry.add("spring.data.redis.username", () -> RedisAclTemplate.BACKEND_USER);
    registry.add(
        "spring.data.redis.password",
        () -> RedisAclTemplate.E2E_PASSWORDS.get("REDIS_BACKEND_PASSWORD"));
  }

  @BeforeEach
  void rememberTheRouteTool() {
    routeTool = new RouteToolSwitchRow(jdbc);
  }

  @AfterEach
  void cleanUp() {
    reset(mirror);
    clientRepository.deleteAll();
    ExchangeSettings settings =
        settingsRepository.findById(ExchangeSettings.SINGLETON_ID).orElseThrow();
    settings.setEnabled(false);
    settings.setBankEnabled(false);
    settings.setJobOrdersEnabled(false);
    settings.setJobOrderWritesEnabled(false);
    settingsRepository.saveAndFlush(settings);
    routeTool.restore();
    auditEventRepository.deleteAll(
        auditEventRepository.findAll().stream()
            .filter(event ->
                event.getDomain() == AuditDomain.CONNECTED_APPS
                    || event.getEventType()
                        == TradeRouteAuditEventType.TRADE_ROUTE_SETTINGS_CHANGED)
            .toList());
    mirrorSync.resync(ExchangeMirrorPhase.RECONCILE);
  }

  @Test
  void aNewClientReachesTheMirrorAfterTheCommit() {
    ExchangeClient client = register("versekit");

    assertThat(mirrored().clients().get("versekit"))
        .extracting(ExchangeRegistrySnapshot.Client::status)
        .isEqualTo(ExchangeClientStatus.ACTIVE);
    assertThat(client.getCapabilities()).contains(ExchangeCapability.CONNECT);
    assertThat(
            auditEventRepository.findAll().stream()
                .filter(event -> event.getDomain() == AuditDomain.CONNECTED_APPS)
                .count())
        .isEqualTo(1);
  }

  @Test
  void aSuspensionReachesTheMirrorBeforeTheCommit() {
    ExchangeClient client = register("versekit");

    inOuterTransaction(
        () -> {
          registryService.suspendClient(client.getId(), client.getVersion());
          assertThat(mirrored().clients().get("versekit").status())
              .as("written before the outer transaction commits")
              .isEqualTo(ExchangeClientStatus.SUSPENDED);
        },
        false);

    assertThat(mirrored().clients().get("versekit").status())
        .isEqualTo(ExchangeClientStatus.SUSPENDED);
  }

  @Test
  void anActivationReachesTheMirrorOnlyAfterTheCommit() {
    ExchangeClient client = register("versekit");
    ExchangeClient suspended = registryService.suspendClient(client.getId(), client.getVersion());

    inOuterTransaction(
        () -> {
          registryService.activateClient(suspended.getId(), suspended.getVersion());
          assertThat(mirrored().clients().get("versekit").status())
              .as("not before the commit")
              .isEqualTo(ExchangeClientStatus.SUSPENDED);
        },
        false);

    assertThat(mirrored().clients().get("versekit").status())
        .isEqualTo(ExchangeClientStatus.ACTIVE);
  }

  @Test
  void aRolledBackSuspensionIsTakenBackOutOfTheMirror() {
    ExchangeClient client = register("versekit");

    inOuterTransaction(
        () -> registryService.suspendClient(client.getId(), client.getVersion()), true);

    assertThat(mirrored().clients().get("versekit").status())
        .isEqualTo(ExchangeClientStatus.ACTIVE);
    assertThat(clientRepository.findById(client.getId()).orElseThrow().getStatus())
        .isEqualTo(ExchangeClientStatus.ACTIVE);
  }

  @Test
  void aFailedMirrorWriteFailsTheRestrictionAndChangesNothing() {
    ExchangeClient client = register("versekit");
    doThrow(new RedisConnectionFailureException("down")).when(mirror).write(any(), anyLong());
    double failuresBefore = count("pre_commit", "failed");

    assertThatThrownBy(() -> registryService.suspendClient(client.getId(), client.getVersion()))
        .isInstanceOf(ExternalServiceException.class);

    assertThat(clientRepository.findById(client.getId()).orElseThrow().getStatus())
        .isEqualTo(ExchangeClientStatus.ACTIVE);
    assertThat(count("pre_commit", "failed")).isEqualTo(failuresBefore + 1);
  }

  @Test
  void aFailedWriteAfterAPermissiveCommitKeepsTheChangeAndTheReconcileHealsIt() {
    doThrow(new RedisConnectionFailureException("down")).when(mirror).write(any(), anyLong());

    ExchangeClient client = register("versekit");

    assertThat(clientRepository.findById(client.getId())).isPresent();
    assertThat(mirror.read().map(s -> s.clients().containsKey("versekit")).orElse(false)).isFalse();
    reset(mirror);
    reconcileTask.reconcile();
    assertThat(mirrored().clients()).containsKey("versekit");
  }

  @Test
  void theReconcileRewritesADivergedMirror() {
    register("versekit");
    StringRedisTemplate admin = adminTemplate();
    admin
        .opsForValue()
        .set(
            KEY,
            "{\"schemaVersion\":1,\"revision\":1,\"writtenAt\":\"2026-01-01T00:00:00Z\",\"enabled\":true,\"clients\":{}}");

    assertThat(mirrorSync.resync(ExchangeMirrorPhase.RECONCILE)).isTrue();

    ExchangeRegistrySnapshot healed = mirrored();
    assertThat(healed.isOn(ExchangeSwitch.GLOBAL)).isFalse();
    assertThat(healed.clients()).containsKey("versekit");
    assertThat(mirrorSync.resync(ExchangeMirrorPhase.RECONCILE))
        .as("an agreeing mirror is not rewritten")
        .isFalse();
  }

  @Test
  void theClientGaugesFollowCommittedChangesAndTheReconcile() {
    ExchangeClient first = register("versekit");
    register("other-kit");

    assertThat(clients("ACTIVE")).isEqualTo(2.0d);
    assertThat(clients("SUSPENDED")).isZero();

    registryService.suspendClient(first.getId(), first.getVersion());
    assertThat(clients("ACTIVE")).isEqualTo(1.0d);
    assertThat(clients("SUSPENDED")).isEqualTo(1.0d);

    clientRepository.deleteAll();
    reconcileTask.reconcile();
    assertThat(clients("ACTIVE")).isZero();
    assertThat(clients("SUSPENDED")).isZero();
  }

  @Test
  void removingACapabilityAndSwitchingOffAreMirroredBeforeTheCommit() {
    ExchangeClient client = register("versekit");
    ExchangeSettings settings =
        registryService.updateSwitch(
            ExchangeSwitch.GLOBAL, true, registryService.getSettings().getVersion());

    inOuterTransaction(
        () -> {
          registryService.updateClient(
              client.getId(),
              new ExchangeClientUpdateRequest(
                  "VerseKit",
                  Set.of(ExchangeCapability.CONNECT),
                  null,
                  null,
                  null,
                  null,
                  null,
                  null,
                  null,
                  client.getVersion()));
          registryService.updateSwitch(ExchangeSwitch.GLOBAL, false, settings.getVersion());
          ExchangeRegistrySnapshot during = mirrored();
          assertThat(during.isOn(ExchangeSwitch.GLOBAL)).isFalse();
          assertThat(during.clients().get("versekit").capabilities())
              .containsExactly("exchange.connect");
        },
        false);

    assertThat(mirrored().isOn(ExchangeSwitch.GLOBAL)).isFalse();
  }

  @Test
  void theBankSwitchAndTheGlobalSwitchNeverStaleEachOthersVersion() {
    ExchangeSettings start = registryService.getSettings();
    long globalVersion = start.getVersion();

    ExchangeSettings bankOn =
        registryService.updateSwitch(ExchangeSwitch.BANK, true, start.getBankVersion());

    assertThat(bankOn.isBankEnabled()).isTrue();
    assertThat(bankOn.getBankVersion()).isEqualTo(start.getBankVersion() + 1);
    assertThat(registryService.getSettings().getVersion())
        .as("the global switch's version is untouched")
        .isEqualTo(globalVersion);

    ExchangeSettings globalOn =
        registryService.updateSwitch(ExchangeSwitch.GLOBAL, true, globalVersion);
    assertThat(globalOn.isEnabled()).isTrue();
    assertThat(registryService.getSettings().getBankVersion())
        .as("the bank switch's version is untouched")
        .isEqualTo(bankOn.getBankVersion());
    assertThat(registryService.getSettings().isBankEnabled()).isTrue();

    assertThatThrownBy(
            () -> registryService.updateSwitch(ExchangeSwitch.BANK, false, start.getBankVersion()))
        .isInstanceOf(ObjectOptimisticLockingFailureException.class);
  }

  @Test
  void theBankSwitchKeepsItsOwnTimeAndLeavesTheGlobalSwitchsTimeAlone() {
    ExchangeSettings start = registryService.getSettings();

    registryService.updateSwitch(
        ExchangeSwitch.BANK, !start.isBankEnabled(), start.getBankVersion());

    ExchangeSettings after = registryService.getSettings();
    assertThat(after.getUpdatedAt()).as("the global switch's time").isEqualTo(start.getUpdatedAt());
    assertThat(after.getBankUpdatedAt()).isNotNull().isNotEqualTo(start.getBankUpdatedAt());
  }

  @Test
  void switchingTheBankOffReachesTheMirrorBeforeTheCommitAndIsAudited() {
    ExchangeSettings on =
        registryService.updateSwitch(
            ExchangeSwitch.BANK, true, registryService.getSettings().getBankVersion());
    assertThat(mirrored().isOn(ExchangeSwitch.BANK)).isTrue();

    inOuterTransaction(
        () -> {
          registryService.updateSwitch(ExchangeSwitch.BANK, false, on.getBankVersion());
          assertThat(mirrored().isOn(ExchangeSwitch.BANK))
              .as("written before the outer transaction commits")
              .isFalse();
        },
        false);

    assertThat(mirrored().isOn(ExchangeSwitch.BANK)).isFalse();
    assertThat(
            auditEventRepository.findAll().stream()
                .filter(event ->
                    event.getEventType()
                        == ConnectedAppsAuditEventType.BANK_EXCHANGE_SWITCH_CHANGED)
                .count())
        .isEqualTo(2);
  }

  @Test
  void switchingTheBankOnReachesTheMirrorOnlyAfterTheCommit() {
    long bankVersion = registryService.getSettings().getBankVersion();

    inOuterTransaction(
        () -> {
          registryService.updateSwitch(ExchangeSwitch.BANK, true, bankVersion);
          assertThat(mirrored().isOn(ExchangeSwitch.BANK)).as("not before the commit").isFalse();
        },
        false);

    assertThat(mirrored().isOn(ExchangeSwitch.BANK)).isTrue();
  }

  @Test
  void eachJobOrderSwitchKeepsItsOwnVersionAndTimeAndLeavesEveryOtherSwitchsAlone() {
    ExchangeSettings start = registryService.getSettings();
    assertThat(start.isJobOrdersEnabled()).as("the family starts off").isFalse();
    assertThat(start.isJobOrderWritesEnabled()).as("the writes start off").isFalse();

    ExchangeSettings familyOn =
        registryService.updateSwitch(ExchangeSwitch.JOB_ORDERS, true, start.getJobOrdersVersion());

    assertThat(familyOn.isJobOrdersEnabled()).isTrue();
    assertThat(familyOn.getJobOrdersVersion()).isEqualTo(start.getJobOrdersVersion() + 1);
    assertThat(familyOn.getJobOrdersUpdatedAt())
        .isNotNull()
        .isNotEqualTo(start.getJobOrdersUpdatedAt());
    ExchangeSettings afterFamily = registryService.getSettings();
    assertThat(afterFamily.getVersion()).isEqualTo(start.getVersion());
    assertThat(afterFamily.getUpdatedAt()).isEqualTo(start.getUpdatedAt());
    assertThat(afterFamily.getBankVersion()).isEqualTo(start.getBankVersion());
    assertThat(afterFamily.getBankUpdatedAt()).isEqualTo(start.getBankUpdatedAt());
    assertThat(afterFamily.getJobOrderWritesVersion()).isEqualTo(start.getJobOrderWritesVersion());
    assertThat(afterFamily.getJobOrderWritesUpdatedAt())
        .isEqualTo(start.getJobOrderWritesUpdatedAt());

    ExchangeSettings writesOn =
        registryService.updateSwitch(
            ExchangeSwitch.JOB_ORDER_WRITES, true, start.getJobOrderWritesVersion());

    assertThat(writesOn.isJobOrderWritesEnabled()).isTrue();
    assertThat(writesOn.getJobOrderWritesVersion()).isEqualTo(start.getJobOrderWritesVersion() + 1);
    ExchangeSettings afterWrites = registryService.getSettings();
    assertThat(afterWrites.getJobOrdersVersion()).isEqualTo(familyOn.getJobOrdersVersion());
    assertThat(afterWrites.getJobOrdersUpdatedAt()).isEqualTo(familyOn.getJobOrdersUpdatedAt());
    assertThat(afterWrites.getVersion()).isEqualTo(start.getVersion());
    assertThat(afterWrites.getBankVersion()).isEqualTo(start.getBankVersion());

    registryService.updateSwitch(ExchangeSwitch.BANK, true, start.getBankVersion());
    registryService.updateSwitch(ExchangeSwitch.GLOBAL, true, start.getVersion());
    ExchangeSettings afterOthers = registryService.getSettings();
    assertThat(afterOthers.getJobOrdersVersion()).isEqualTo(familyOn.getJobOrdersVersion());
    assertThat(afterOthers.getJobOrderWritesVersion())
        .isEqualTo(writesOn.getJobOrderWritesVersion());

    assertThatThrownBy(() ->
            registryService.updateSwitch(
                ExchangeSwitch.JOB_ORDERS, false, start.getJobOrdersVersion()))
        .isInstanceOf(ObjectOptimisticLockingFailureException.class);
    assertThatThrownBy(() ->
            registryService.updateSwitch(
                ExchangeSwitch.JOB_ORDER_WRITES, false, start.getJobOrderWritesVersion()))
        .isInstanceOf(ObjectOptimisticLockingFailureException.class);
  }

  @Test
  void switchingAJobOrderSwitchOffReachesTheMirrorBeforeTheCommitAndOnOnlyAfterIt() {
    ExchangeSettings familyOn =
        registryService.updateSwitch(
            ExchangeSwitch.JOB_ORDERS, true, registryService.getSettings().getJobOrdersVersion());
    assertThat(mirrored().isOn(ExchangeSwitch.JOB_ORDERS)).isTrue();
    long writesVersion = registryService.getSettings().getJobOrderWritesVersion();

    inOuterTransaction(
        () -> {
          registryService.updateSwitch(ExchangeSwitch.JOB_ORDER_WRITES, true, writesVersion);
          assertThat(mirrored().isOn(ExchangeSwitch.JOB_ORDER_WRITES))
              .as("not before the commit")
              .isFalse();
        },
        false);
    assertThat(mirrored().isOn(ExchangeSwitch.JOB_ORDER_WRITES)).isTrue();

    inOuterTransaction(
        () -> {
          registryService.updateSwitch(
              ExchangeSwitch.JOB_ORDERS, false, familyOn.getJobOrdersVersion());
          registryService.updateSwitch(ExchangeSwitch.JOB_ORDER_WRITES, false, writesVersion + 1);
          ExchangeRegistrySnapshot during = mirrored();
          assertThat(during.isOn(ExchangeSwitch.JOB_ORDERS))
              .as("written before the outer transaction commits")
              .isFalse();
          assertThat(during.isOn(ExchangeSwitch.JOB_ORDER_WRITES)).isFalse();
        },
        false);

    assertThat(mirrored().isOn(ExchangeSwitch.JOB_ORDERS)).isFalse();
    assertThat(mirrored().isOn(ExchangeSwitch.JOB_ORDER_WRITES)).isFalse();
    assertThat(
            auditEventRepository.findAll().stream()
                .filter(event ->
                    event.getEventType()
                        == ConnectedAppsAuditEventType.JOB_ORDER_EXCHANGE_SWITCH_CHANGED)
                .count())
        .isEqualTo(4);
  }

  @Test
  void theRouteToolsSwitchReachesTheMirrorAfterItsCommit() {
    switchRouteTool(true);
    assertThat(mirrored().tradeRoutesEnabled()).isTrue();

    inOuterTransaction(
        () -> {
          switchRouteTool(false);
          assertThat(mirrored().tradeRoutesEnabled()).as("not before the commit").isTrue();
        },
        false);

    assertThat(mirrored().tradeRoutesEnabled()).isFalse();
  }

  @Test
  void anUnwritableMirrorDoesNotUndoTheRouteToolsFlipAndTheReconcileHealsIt() {
    switchRouteTool(true);
    doThrow(new RedisConnectionFailureException("down")).when(mirror).write(any(), anyLong());

    switchRouteTool(false);

    assertThat(routeToolSettings.read().enabled()).isFalse();
    reset(mirror);
    assertThat(mirrored().tradeRoutesEnabled()).isTrue();
    reconcileTask.reconcile();
    assertThat(mirrored().tradeRoutesEnabled()).isFalse();
  }

  private void switchRouteTool(boolean enabled) {
    routeToolSettings.update(
        new TradeRouteSettingsUpdateRequest(enabled, routeToolSettings.read().version()));
  }

  /**
   * Registers a client with the connect and blueprint-read capabilities.
   *
   * @param clientId the client id
   * @return the saved client
   */
  private @NotNull ExchangeClient register(@NotNull String clientId) {
    return registryService.createClient(
        new ExchangeClientCreateRequest(
            clientId,
            "VerseKit",
            Set.of(ExchangeCapability.CONNECT, ExchangeCapability.BLUEPRINTS_READ),
            null,
            null,
            null,
            null,
            null,
            null,
            null));
  }

  /**
   * Runs work inside one outer transaction that the registry calls join.
   *
   * @param work the work
   * @param rollback whether to roll the transaction back instead of committing
   */
  private void inOuterTransaction(@NotNull Runnable work, boolean rollback) {
    new TransactionTemplate(transactionManager)
        .executeWithoutResult(status -> {
          work.run();
          if (rollback) {
            status.setRollbackOnly();
          }
        });
  }

  /**
   * Reads the mirror through the real Redis mirror.
   *
   * @return the mirrored snapshot
   */
  private @NotNull ExchangeRegistrySnapshot mirrored() {
    Optional<ExchangeRegistrySnapshot> snapshot = mirror.read();
    assertThat(snapshot).isPresent();
    return snapshot.orElseThrow();
  }

  /**
   * Reads one mirror-write counter.
   *
   * @param phase the phase label
   * @param outcome the outcome label
   * @return the count, {@code 0} when never incremented
   */
  private double count(@NotNull String phase, @NotNull String outcome) {
    var counter =
        meterRegistry
            .find("basetool.exchange.mirror.writes")
            .tag("phase", phase)
            .tag("outcome", outcome)
            .counter();
    return counter == null ? 0 : counter.count();
  }

  /**
   * Reads one registry client gauge.
   *
   * @param status the status label
   * @return the gauge's value
   */
  private double clients(@NotNull String status) {
    return meterRegistry.get("basetool.exchange.clients").tag("status", status).gauge().value();
  }

  /**
   * Opens a template as the Redis admin user, to tamper with the mirror.
   *
   * @return the template
   */
  private static @NotNull StringRedisTemplate adminTemplate() {
    RedisStandaloneConfiguration configuration =
        new RedisStandaloneConfiguration(REDIS.getHost(), REDIS.getMappedPort(6379));
    configuration.setUsername(RedisAclTemplate.ADMIN_USER);
    configuration.setPassword(RedisAclTemplate.E2E_PASSWORDS.get("REDIS_PASSWORD"));
    LettuceConnectionFactory factory = new LettuceConnectionFactory(configuration);
    factory.afterPropertiesSet();
    factory.start();
    StringRedisTemplate template = new StringRedisTemplate(factory);
    template.afterPropertiesSet();
    return template;
  }

  /**
   * The ACL template's variables for this suite.
   *
   * @return the E2E throwaway passwords plus {@code REDIS_DEFAULT_USER=off}
   */
  private static @NotNull Map<String, String> values() {
    Map<String, String> values = new HashMap<>(RedisAclTemplate.E2E_PASSWORDS);
    values.put("REDIS_DEFAULT_USER", "off");
    return values;
  }
}

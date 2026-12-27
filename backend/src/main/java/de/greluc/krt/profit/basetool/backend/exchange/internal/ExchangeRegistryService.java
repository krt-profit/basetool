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

import de.greluc.krt.profit.basetool.backend.audit.api.AuditDetails;
import de.greluc.krt.profit.basetool.backend.audit.api.AuditRecorder;
import de.greluc.krt.profit.basetool.backend.audit.api.ConnectedAppsAuditEventType;
import de.greluc.krt.profit.basetool.backend.exchange.api.ExchangeMetricNames;
import de.greluc.krt.profit.basetool.backend.exchange.api.events.ExchangeNotices;
import de.greluc.krt.profit.basetool.backend.kernel.BadRequestException;
import de.greluc.krt.profit.basetool.backend.kernel.DuplicateEntityException;
import de.greluc.krt.profit.basetool.backend.kernel.Entities;
import de.greluc.krt.profit.basetool.backend.kernel.OptimisticLock;
import de.greluc.krt.profit.basetool.backend.kernel.StringNormalization;
import de.greluc.krt.profit.basetool.backend.platform.api.AuthHelperService;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.annotation.PostConstruct;
import java.time.Clock;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Manages the exchange client registry and every {@link ExchangeSwitch} for {@code ADMIN}
 * (REQ-XCH-003, REQ-BXCH-006, REQ-OXCH-009): each change takes the settings row lock, is mirrored
 * by {@link ExchangeRegistryMirrorSync}, audited in „Verbundene Anwendungen" and counted on {@code
 * basetool_exchange_registry_changes_total}.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ExchangeRegistryService {

  private static final List<RequiredRead> REQUIRED_READS =
      List.of(
          new RequiredRead(
              ExchangeCapability.PATCH_WRITE,
              ExchangeCapability.PATCH_READ,
              "error.exchange.client.patchWriteNeedsRead"),
          new RequiredRead(
              ExchangeCapability.TRADE_ROUTES_WRITE,
              ExchangeCapability.TRADE_ROUTES_READ,
              "error.exchange.client.tradeRoutesWriteNeedsRead"),
          new RequiredRead(
              ExchangeCapability.STOP_RATINGS_WRITE,
              ExchangeCapability.STOP_RATINGS_READ,
              "error.exchange.client.stopRatingsWriteNeedsRead"));

  /** Separates the components of a dotted version. */
  private static final Pattern DOT = Pattern.compile("[.]");

  private final ExchangeClientRepository clientRepository;
  private final ExchangeRegistryMirrorSync mirrorSync;
  private final AuditRecorder auditRecorder;
  private final MeterRegistry meterRegistry;
  private final KnownExchangeClients knownExchangeClients;

  /** Counts each client's live installations for the admin page. */
  private final ExchangeInstallationRepository installationRepository;

  /** The Basetool's own client ids, which the registry refuses. */
  private final FirstPartyClientIds firstPartyClientIds;

  /** Publishes the notices to the holders of a changed client's installations (REQ-XCH-040). */
  private final ApplicationEventPublisher eventPublisher;

  private final AuthHelperService authHelperService;

  /** Stamps an area switch's change time. */
  private final Clock clock = Clock.systemUTC();

  /**
   * Registers {@code basetool_exchange_registry_changes_total} for every action at zero, so the
   * first change of each kind shows up as an increase.
   */
  @PostConstruct
  void registerChangeCounters() {
    for (ExchangeRegistryAction action : ExchangeRegistryAction.values()) {
      meterRegistry.counter(
          ExchangeMetricNames.EXCHANGE_REGISTRY_CHANGES,
          ExchangeMetricNames.TAG_ACTION,
          action.getTag());
    }
  }

  /**
   * Lists every registry client with its capabilities.
   *
   * @return all clients, ordered by client id
   */
  @NotNull
  @Transactional(readOnly = true)
  public List<ExchangeClient> listClients() {
    return clientRepository.findAllWithCapabilities();
  }

  /**
   * Returns how widely each client is in use: its connected members and last activity, counted over
   * live installations only. A client nobody uses has no row.
   *
   * @return one row per client in use
   */
  @NotNull
  @Transactional(readOnly = true)
  public List<ExchangeClientUsageDto> usage() {
    return installationRepository.countLiveByClient().stream()
        .map(u -> new ExchangeClientUsageDto(u.getId(), u.getConnectedMembers(), u.getLastSeenAt()))
        .toList();
  }

  /**
   * Loads one registry client with its capabilities.
   *
   * @param id the registry id
   * @return the client
   * @throws de.greluc.krt.profit.basetool.backend.kernel.NotFoundException when absent
   */
  @NotNull
  @Transactional(readOnly = true)
  public ExchangeClient getClient(@NotNull UUID id) {
    return Entities.require(
        clientRepository.findWithCapabilitiesById(id), "Exchange client not found");
  }

  /**
   * Reads the settings row with every switch.
   *
   * @return the settings row
   */
  @NotNull
  @Transactional(readOnly = true)
  public ExchangeSettings getSettings() {
    return mirrorSync.currentSettings();
  }

  /**
   * Registers a client as {@code ACTIVE}; the mirror learns of it after the commit.
   *
   * @param request the new client
   * @return the saved client
   * @throws DuplicateEntityException when the client id is already registered
   * @throws BadRequestException when {@code exchange.connect} is missing, a write capability comes
   *     without its read, the client id is one of the Basetool's own, or the display name breaks
   *     {@link ExchangeDisplayNames}
   */
  @NotNull
  @Transactional
  public ExchangeClient createClient(@NotNull ExchangeClientCreateRequest request) {
    mirrorSync.lockSettings();
    requireGrantable(request.capabilities());
    if (firstPartyClientIds.contains(request.clientId())) {
      throw new BadRequestException("error.exchange.client.reserved");
    }
    String displayName = requireDisplayName(request.displayName());
    if (clientRepository.existsByClientId(request.clientId())) {
      throw new DuplicateEntityException("error.exchange.client.taken");
    }
    final ExchangeRegistrySnapshot before = mirrorSync.load();
    ExchangeClient client = new ExchangeClient();
    client.setClientId(request.clientId());
    client.setDisplayName(displayName);
    client.setStatus(ExchangeClientStatus.ACTIVE);
    client.setCapabilities(EnumSet.copyOf(request.capabilities()));
    client.setMinClientVersion(StringNormalization.trimToNull(request.minClientVersion()));
    client.setContactUrl(StringNormalization.trimToNull(request.contactUrl()));
    client.setRequestsPerMinute(request.requestsPerMinute());
    client.setWritesPerDay(request.writesPerDay());
    client.setCatalogMemberRequestsPerMinute(request.catalogMemberRequestsPerMinute());
    client.setCatalogClientRequestsPerMinute(request.catalogClientRequestsPerMinute());
    client.setCatalogTransfersPerDay(request.catalogTransfersPerDay());
    ExchangeClient saved = clientRepository.saveAndFlush(client);
    mirrorSync.mirrorChange(before, mirrorSync.load());
    auditRecorder.record(
        ConnectedAppsAuditEventType.EXCHANGE_CLIENT_CREATED,
        saved.getId(),
        saved.getClientId(),
        null,
        AuditDetails.of("capabilities", scopes(saved.getCapabilities())));
    countAfterCommit(ExchangeRegistryAction.CREATED);
    return saved;
  }

  /**
   * Replaces a client's editable fields; removing a capability is mirrored before the commit.
   *
   * @param id the registry id
   * @param request the new values and the version last seen
   * @return the saved client
   * @throws BadRequestException when {@code exchange.connect} is missing, a write capability comes
   *     without its read, or the display name breaks {@link ExchangeDisplayNames}
   */
  @NotNull
  @Transactional
  public ExchangeClient updateClient(
      @NotNull UUID id, @NotNull ExchangeClientUpdateRequest request) {
    mirrorSync.lockSettings();
    requireGrantable(request.capabilities());
    String displayName = requireDisplayName(request.displayName());
    ExchangeClient client = getClient(id);
    OptimisticLock.check(client.getVersion(), request.version(), ExchangeClient.class, id);
    final ExchangeRegistrySnapshot before = mirrorSync.load();
    final String oldMinClientVersion = client.getMinClientVersion();
    Set<ExchangeCapability> oldCapabilities = EnumSet.noneOf(ExchangeCapability.class);
    oldCapabilities.addAll(client.getCapabilities());
    Set<ExchangeCapability> newCapabilities = EnumSet.copyOf(request.capabilities());
    List<String> changed = new ArrayList<>();
    if (!displayName.equals(client.getDisplayName())) {
      client.setDisplayName(displayName);
      changed.add("displayName");
    }
    if (!oldCapabilities.equals(newCapabilities)) {
      client.replaceCapabilities(newCapabilities);
      changed.add("capabilities");
    }
    changed.addAll(applyLimits(client, request));
    if (changed.isEmpty()) {
      return client;
    }
    final ExchangeClient saved = clientRepository.saveAndFlush(client);
    mirrorSync.mirrorChange(before, mirrorSync.load());
    Set<ExchangeCapability> added = EnumSet.copyOf(newCapabilities);
    added.removeAll(oldCapabilities);
    Set<ExchangeCapability> removed = EnumSet.copyOf(oldCapabilities);
    removed.removeAll(newCapabilities);
    announceUpdate(saved, oldMinClientVersion, removed);
    auditRecorder.record(
        ConnectedAppsAuditEventType.EXCHANGE_CLIENT_UPDATED,
        saved.getId(),
        saved.getClientId(),
        null,
        AuditDetails.of("changed", String.join(",", changed))
            .with("added", scopes(added))
            .with("removed", scopes(removed)));
    countAfterCommit(ExchangeRegistryAction.UPDATED);
    return saved;
  }

  /**
   * Suspends a client; the suspension reaches the mirror before the commit, and the change fails
   * when it cannot.
   *
   * @param id the registry id
   * @param version the version last seen
   * @return the saved client, unchanged when it was already suspended
   */
  @NotNull
  @Transactional
  public ExchangeClient suspendClient(@NotNull UUID id, @NotNull Long version) {
    return changeStatus(id, version, ExchangeClientStatus.SUSPENDED);
  }

  /**
   * Activates a suspended client; the mirror learns of it after the commit.
   *
   * @param id the registry id
   * @param version the version last seen
   * @return the saved client, unchanged when it was already active
   */
  @NotNull
  @Transactional
  public ExchangeClient activateClient(@NotNull UUID id, @NotNull Long version) {
    return changeStatus(id, version, ExchangeClientStatus.ACTIVE);
  }

  /**
   * Turns one switch on or off under the settings row lock (REQ-XCH-003, REQ-BXCH-006,
   * REQ-OXCH-009): checks its version, writes it, mirrors the change, audits it, announces it and
   * counts it after the commit; switching off reaches the mirror before the commit. Every switch
   * but the global one has its own version counter and change time, so flipping one never makes
   * another's version stale nor moves its change time.
   *
   * @param target the switch
   * @param enabled the new state
   * @param version the switch's version last seen
   * @return the saved settings, unchanged when the switch already had that state
   * @throws org.springframework.orm.ObjectOptimisticLockingFailureException when {@code version} is
   *     stale
   */
  @NotNull
  @Transactional
  public ExchangeSettings updateSwitch(
      @NotNull ExchangeSwitch target, boolean enabled, @NotNull Long version) {
    ExchangeSettings settings = mirrorSync.lockSettings();
    ExchangeSwitch.State current = target.stateOf(settings);
    OptimisticLock.check(
        current.version(), version, ExchangeSettings.class, ExchangeSettings.SINGLETON_ID);
    if (current.enabled() == enabled) {
      return settings;
    }
    ExchangeRegistrySnapshot before = mirrorSync.load();
    final ExchangeSettings saved =
        mirrorSync.saveSwitch(target, settings, enabled, clock.instant());
    mirrorSync.mirrorChange(before, mirrorSync.load());
    auditRecorder.record(target.getAuditType(), null, null, null, target.auditDetails(enabled));
    UUID actor = authHelperService.currentUserId().orElse(null);
    eventPublisher.publishEvent(target.notice(enabled, actor));
    countAfterCommit(target.action(enabled));
    return saved;
  }

  /**
   * Tells the holders of a client's installations that it needs an update or lost capabilities
   * (REQ-XCH-040).
   *
   * @param client the saved client
   * @param oldMinClientVersion the version floor before the change, or {@code null}
   * @param removed the capabilities the change removed
   */
  private void announceUpdate(
      @NotNull ExchangeClient client,
      @Nullable String oldMinClientVersion,
      @NotNull Set<ExchangeCapability> removed) {
    UUID actor = authHelperService.currentUserId().orElse(null);
    String floor = client.getMinClientVersion();
    if (floor != null && isRaised(oldMinClientVersion, floor)) {
      eventPublisher.publishEvent(
          ExchangeNotices.updateRequired(client.getId(), client.getDisplayName(), floor, actor));
    }
    if (!removed.isEmpty()) {
      eventPublisher.publishEvent(
          ExchangeNotices.capabilityRemoved(
              client.getId(), client.getDisplayName(), scopes(removed), actor));
    }
  }

  /**
   * Whether a version floor went up: any floor over none, a numerically greater dotted version, and
   * a different floor that cannot be compared.
   *
   * @param before the floor before the change, or {@code null}
   * @param after the floor after the change
   * @return {@code true} when members must update
   */
  static boolean isRaised(@Nullable String before, @NotNull String after) {
    if (before == null) {
      return true;
    }
    List<String> a = DOT.splitAsStream(before).toList();
    List<String> b = DOT.splitAsStream(after).toList();
    for (int i = 0; i < Math.max(a.size(), b.size()); i++) {
      try {
        long x = i < a.size() ? Long.parseLong(a.get(i).strip()) : 0;
        long y = i < b.size() ? Long.parseLong(b.get(i).strip()) : 0;
        if (x != y) {
          return y > x;
        }
      } catch (NumberFormatException _) {
        return !before.equals(after);
      }
    }
    return false;
  }

  /**
   * Sets a client's status under the lock and mirrors, audits and counts the change.
   *
   * @param id the registry id
   * @param version the version last seen
   * @param status the target status
   * @return the saved client
   */
  @NotNull
  private ExchangeClient changeStatus(
      @NotNull UUID id, @NotNull Long version, @NotNull ExchangeClientStatus status) {
    mirrorSync.lockSettings();
    ExchangeClient client = getClient(id);
    OptimisticLock.check(client.getVersion(), version, ExchangeClient.class, id);
    if (client.getStatus() == status) {
      return client;
    }
    ExchangeRegistrySnapshot before = mirrorSync.load();
    client.setStatus(status);
    ExchangeClient saved = clientRepository.saveAndFlush(client);
    mirrorSync.mirrorChange(before, mirrorSync.load());
    boolean suspended = status == ExchangeClientStatus.SUSPENDED;
    auditRecorder.record(
        suspended
            ? ConnectedAppsAuditEventType.EXCHANGE_CLIENT_SUSPENDED
            : ConnectedAppsAuditEventType.EXCHANGE_CLIENT_ACTIVATED,
        saved.getId(),
        saved.getClientId(),
        null,
        null);
    UUID actor = authHelperService.currentUserId().orElse(null);
    eventPublisher.publishEvent(
        suspended
            ? ExchangeNotices.clientSuspended(saved.getId(), saved.getDisplayName(), actor)
            : ExchangeNotices.clientActivated(saved.getId(), saved.getDisplayName(), actor));
    countAfterCommit(
        suspended ? ExchangeRegistryAction.SUSPENDED : ExchangeRegistryAction.ACTIVATED);
    return saved;
  }

  /**
   * Copies the version floor, the contact and the limit overrides onto the client.
   *
   * @param client the client to change
   * @param request the new values
   * @return the names of the fields that changed
   */
  @NotNull
  private static List<String> applyLimits(
      @NotNull ExchangeClient client, @NotNull ExchangeClientUpdateRequest request) {
    List<String> changed = new ArrayList<>();
    String minClientVersion = StringNormalization.trimToNull(request.minClientVersion());
    if (!Objects.equals(minClientVersion, client.getMinClientVersion())) {
      client.setMinClientVersion(minClientVersion);
      changed.add("minClientVersion");
    }
    String contactUrl = StringNormalization.trimToNull(request.contactUrl());
    if (!Objects.equals(contactUrl, client.getContactUrl())) {
      client.setContactUrl(contactUrl);
      changed.add("contactUrl");
    }
    if (!Objects.equals(request.requestsPerMinute(), client.getRequestsPerMinute())) {
      client.setRequestsPerMinute(request.requestsPerMinute());
      changed.add("requestsPerMinute");
    }
    if (!Objects.equals(request.writesPerDay(), client.getWritesPerDay())) {
      client.setWritesPerDay(request.writesPerDay());
      changed.add("writesPerDay");
    }
    changed.addAll(applyCatalogLimits(client, request));
    return changed;
  }

  /**
   * Copies the catalogue limit overrides onto the client (REQ-CATX-014).
   *
   * @param client the client to change
   * @param request the new values
   * @return the names of the fields that changed
   */
  @NotNull
  private static List<String> applyCatalogLimits(
      @NotNull ExchangeClient client, @NotNull ExchangeClientUpdateRequest request) {
    List<String> changed = new ArrayList<>();
    if (!Objects.equals(
        request.catalogMemberRequestsPerMinute(), client.getCatalogMemberRequestsPerMinute())) {
      client.setCatalogMemberRequestsPerMinute(request.catalogMemberRequestsPerMinute());
      changed.add("catalogMemberRequestsPerMinute");
    }
    if (!Objects.equals(
        request.catalogClientRequestsPerMinute(), client.getCatalogClientRequestsPerMinute())) {
      client.setCatalogClientRequestsPerMinute(request.catalogClientRequestsPerMinute());
      changed.add("catalogClientRequestsPerMinute");
    }
    if (!Objects.equals(request.catalogTransfersPerDay(), client.getCatalogTransfersPerDay())) {
      client.setCatalogTransfersPerDay(request.catalogTransfersPerDay());
      changed.add("catalogTransfersPerDay");
    }
    return changed;
  }

  /**
   * Refuses a capability set without the base capability, or with a write capability without its
   * read (REQ-PATCH-052, REQ-TXCH-002).
   *
   * @param capabilities the requested capabilities
   * @throws BadRequestException when {@code exchange.connect} is missing, or one of the {@link
   *     #REQUIRED_READS} is broken
   */
  private static void requireGrantable(@NotNull Set<ExchangeCapability> capabilities) {
    if (!capabilities.contains(ExchangeCapability.CONNECT)) {
      throw new BadRequestException("error.exchange.client.connectRequired");
    }
    for (RequiredRead pair : REQUIRED_READS) {
      if (capabilities.contains(pair.write()) && !capabilities.contains(pair.read())) {
        throw new BadRequestException(pair.messageKey());
      }
    }
  }

  /**
   * A write capability granted only with its read.
   *
   * @param write the write capability
   * @param read the read capability it needs
   * @param messageKey the refusal's message key
   */
  private record RequiredRead(
      @NotNull ExchangeCapability write,
      @NotNull ExchangeCapability read,
      @NotNull String messageKey) {}

  /**
   * Strips a display name and refuses one that breaks {@link ExchangeDisplayNames}.
   *
   * @param displayName the requested name
   * @return the stripped name
   * @throws BadRequestException naming the broken rule
   */
  private static @NotNull String requireDisplayName(@NotNull String displayName) {
    String stripped = displayName.strip();
    ExchangeDisplayNames.violation(stripped)
        .ifPresent(key -> {
          throw new BadRequestException(key);
        });
    return stripped;
  }

  /**
   * Joins capabilities as their scopes in declaration order.
   *
   * @param capabilities the capabilities
   * @return the comma-separated scopes, empty for none
   */
  @NotNull
  private static String scopes(@NotNull Set<ExchangeCapability> capabilities) {
    return capabilities.stream()
        .sorted()
        .map(ExchangeCapability::getScope)
        .collect(Collectors.joining(","));
  }

  /**
   * Counts a registry change once its transaction commits.
   *
   * @param action the kind of change
   */
  private void countAfterCommit(@NotNull ExchangeRegistryAction action) {
    TransactionSynchronizationManager.registerSynchronization(
        new TransactionSynchronization() {
          @Override
          public void afterCommit() {
            knownExchangeClients.invalidate();
            meterRegistry
                .counter(
                    ExchangeMetricNames.EXCHANGE_REGISTRY_CHANGES,
                    ExchangeMetricNames.TAG_ACTION,
                    action.getTag())
                .increment();
            log.info("Exchange registry changed: {}", action.getTag());
          }
        });
  }
}

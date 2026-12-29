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
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeNameDto;
import de.greluc.krt.profit.basetool.backend.exchange.api.ExchangeMetricNames;
import de.greluc.krt.profit.basetool.backend.exchange.api.ExchangeProblemException;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeBlueprintChangeSet;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeChangeResultDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeLoadoutChangeSet;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeLoadoutNotesChange;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeLoanerChangeSet;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeOpSet;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeOrgStockChangeSet;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeRefineryOrderChangeSet;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeShipChangeSet;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeStockChangeSet;
import de.greluc.krt.profit.basetool.backend.kernel.BadRequestException;
import de.greluc.krt.profit.basetool.backend.kernel.Entities;
import de.greluc.krt.profit.basetool.backend.kernel.NotFoundException;
import de.greluc.krt.profit.basetool.backend.platform.api.MetricNames;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.validation.Validator;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

/**
 * Previews and applies a change set the ingest gateway staged because the mass-change guard held it
 * back, once the member has seen it in the browser (REQ-XCH-021). Before either it checks again
 * what the gateway and the backend checked when the batch arrived: the global switch, the client's
 * status and capability, the store capability of a refinery set that books stock (REQ-XCH-053),
 * that the batch is within its staging lifetime, and that since its staging the client was neither
 * suspended nor disconnected and the installation was not disconnected. The set then runs as the
 * client's relayed request runs, under the member's reduced exchange authorities.
 */
@Service
@RequiredArgsConstructor
public class ExchangeMassChangeService {

  /** How long after its staging a batch can still be previewed or confirmed: the staging TTL. */
  static final Duration STAGING_REACH = Duration.ofMinutes(30);

  /** How far a staging time may lie ahead of the backend's clock. */
  static final Duration CLOCK_SKEW = Duration.ofMinutes(1);

  private final ExchangeSettingsRepository settingsRepository;
  private final ExchangeClientRepository clientRepository;
  private final ExchangeClientRevocationRepository revocationRepository;
  private final ExchangeInstallationRepository installationRepository;
  private final ExchangeBlueprintWriteService blueprintWriteService;
  private final ExchangeStockWriteService stockWriteService;
  private final ExchangeShipWriteService shipWriteService;
  private final ExchangeOrgStockWriteService orgStockWriteService;
  private final ExchangeRefineryOrderWriteService refineryOrderWriteService;
  private final ExchangeLoanerWriteService loanerWriteService;
  private final ExchangeLoadoutWriteService loadoutWriteService;
  private final ExchangeLoadoutNoteService loadoutNoteService;
  private final AuditRecorder auditRecorder;
  private final ExchangeActingMemberScope actingMemberScope;
  private final MeterRegistry meterRegistry;
  private final ObjectMapper objectMapper;
  private final Validator validator;
  private final PlatformTransactionManager transactionManager;
  private final Clock clock = Clock.systemUTC();

  /**
   * Shows what a staged change set would do, writing nothing.
   *
   * @param member the member
   * @param request the staged change set
   * @return what it would apply
   * @throws NotFoundException when the client is not registered
   * @throws AccessDeniedException when the exchange is off, the client is suspended or lacks the
   *     write capability, the batch is past its staging lifetime, or since its staging the client
   *     was suspended or the client or installation was disconnected
   * @throws BadRequestException when the change set does not read as one of the resource, or its
   *     staging time lies in the future
   */
  public @NotNull ConnectedAppMassChangeResultDto preview(
      @NotNull UUID member, @NotNull ConnectedAppMassChangeRequestDto request) {
    ExchangeClient client = admit(member, request);
    ExchangeCaller caller =
        new ExchangeCaller(member, request.clientId(), request.installationKey());
    ExchangeChangeResultDto result = run(caller, client, request, true);
    return toDto(
        client, request, result, removed(request, result), hiddenLoaners(member, request, result));
  }

  /**
   * Applies a staged change set the member confirmed in one transaction, recorded as the client's
   * own write and audited with it, except for loadout notes, of which no audit row tells
   * (REQ-LXCH-007). An org-stock set confirmed again under its key gets the first result and is
   * neither booked, audited nor counted as confirmed again (REQ-XCH-045).
   *
   * @param member the member
   * @param request the staged change set
   * @return what it applied
   * @throws NotFoundException when the client is not registered
   * @throws AccessDeniedException when the exchange is off, the client is suspended or lacks the
   *     write capability, the batch is past its staging lifetime, or since its staging the client
   *     was suspended or the client or installation was disconnected
   * @throws BadRequestException when the change set does not read as one of the resource, or its
   *     staging time lies in the future
   */
  public @NotNull ConnectedAppMassChangeResultDto confirm(
      @NotNull UUID member, @NotNull ConnectedAppMassChangeRequestDto request) {
    ExchangeClient client = admit(member, request);
    ExchangeCaller caller =
        new ExchangeCaller(member, request.clientId(), request.installationKey());
    TransactionTemplate transaction = new TransactionTemplate(transactionManager);
    ExchangeKeyedWrites.Outcome<ExchangeChangeResultDto> outcome =
        ChangeSource.asClient(
            request.clientId(),
            request.installationKey(),
            () ->
                transaction.execute(
                    _ -> once(caller, request, () -> applyAudited(caller, client, request))));
    if (outcome == null) {
      throw new IllegalStateException("The confirmed change set returned no result");
    }
    if (!outcome.replayed()) {
      counter(client.getClientId(), resourceOf(request)).increment();
    }
    ExchangeChangeResultDto result = outcome.result();
    return toDto(
        client, request, result, removed(request, result), hiddenLoaners(member, request, result));
  }

  /**
   * Runs the write of a confirmed change set, for org stock once per the key it was sent under.
   *
   * @param caller the client, installation and member
   * @param request the staged change set
   * @param write applies the change set
   * @return the write's result, or the first one for a repeat, and which of the two it is
   */
  private @NotNull ExchangeKeyedWrites.Outcome<ExchangeChangeResultDto> once(
      @NotNull ExchangeCaller caller,
      @NotNull ConnectedAppMassChangeRequestDto request,
      @NotNull Supplier<@NotNull ExchangeChangeResultDto> write) {
    if (resourceOf(request) != ExchangeResource.ORG_STOCK) {
      return new ExchangeKeyedWrites.Outcome<>(write.get(), false);
    }
    ExchangeOrgStockChangeSet read = read(request, ExchangeOrgStockChangeSet.class);
    return orgStockWriteService.once(
        caller, new ExchangeOrgStockChangeSet(read.ops(), false), request.idempotencyKey(), write);
  }

  /**
   * Applies a confirmed change set and audits it in the same transaction, loadout notes excepted.
   *
   * @param caller the client, installation and member
   * @param client the client, with its capabilities
   * @param request the staged change set
   * @return what it applied
   */
  private @NotNull ExchangeChangeResultDto applyAudited(
      @NotNull ExchangeCaller caller,
      @NotNull ExchangeClient client,
      @NotNull ConnectedAppMassChangeRequestDto request) {
    ExchangeChangeResultDto applied = run(caller, client, request, false);
    if (resourceOf(request) != ExchangeResource.LOADOUT_NOTE) {
      auditRecorder.record(
          ConnectedAppsAuditEventType.EXCHANGE_MASS_CHANGE_CONFIRMED,
          client.getId(),
          client.getClientId(),
          caller.member(),
          AuditDetails.of("resource", request.resource()).with("applied", applied.applied()));
    }
    return applied;
  }

  /**
   * Checks again what the gateway checked when the batch arrived.
   *
   * @param member the member
   * @param request the staged change set
   * @return the client
   */
  private @NotNull ExchangeClient admit(
      @NotNull UUID member, @NotNull ConnectedAppMassChangeRequestDto request) {
    boolean enabled =
        settingsRepository
            .findById(ExchangeSettings.SINGLETON_ID)
            .map(ExchangeSettings::isEnabled)
            .orElse(false);
    if (!enabled) {
      throw new AccessDeniedException("The exchange is switched off");
    }
    ExchangeClient client =
        Entities.require(
            clientRepository.findWithCapabilitiesByClientId(request.clientId()),
            () -> "Client not found");
    ExchangeCapability needed = resourceOf(request).writeCapability();
    if (client.getStatus() != ExchangeClientStatus.ACTIVE
        || !client.getCapabilities().contains(needed)) {
      throw new AccessDeniedException("The client may not write this");
    }
    Instant stagedAt = request.stagedAt();
    Instant now = clock.instant();
    if (stagedAt.isBefore(now.minus(STAGING_REACH))) {
      throw new AccessDeniedException("The staged change set has expired");
    }
    if (stagedAt.isAfter(now.plus(CLOCK_SKEW))) {
      throw new BadRequestException("The staged change set's staging time lies in the future");
    }
    if (auditRecorder.recordedSince(
        ConnectedAppsAuditEventType.EXCHANGE_CLIENT_SUSPENDED, client.getId(), stagedAt)) {
      throw new AccessDeniedException("The client was suspended after the batch was staged");
    }
    boolean clientRevoked =
        revocationRepository.findAllByUserId(member).stream()
            .anyMatch(
                r -> r.clientId().equals(request.clientId()) && !r.revokedAt().isBefore(stagedAt));
    boolean installationRevoked =
        installationRepository
            .findByKey(request.clientId(), member, request.installationKey())
            .map(installation -> installation.getRevokedAt() != null)
            .orElse(true);
    if (clientRevoked || installationRevoked) {
      throw new AccessDeniedException("The client or installation was disconnected");
    }
    return client;
  }

  /**
   * Reads the change set as its resource's and runs it as the client's relayed request runs.
   *
   * @param caller the client, installation and member
   * @param client the client, with its capabilities
   * @param request the staged change set
   * @param dryRun whether to preview only
   * @return the result
   * @throws de.greluc.krt.profit.basetool.backend.exchange.api.ExchangeProblemException {@code 403
   *     SCOPE_MISSING} for a refinery set that books stock while the client lacks {@code
   *     exchange.refinery.store}
   */
  private @NotNull ExchangeChangeResultDto run(
      @NotNull ExchangeCaller caller,
      @NotNull ExchangeClient client,
      @NotNull ConnectedAppMassChangeRequestDto request,
      boolean dryRun) {
    return actingMemberScope.call(
        caller, client.getCapabilities(), () -> runAs(caller, client, request, dryRun));
  }

  /**
   * Reads the change set as its resource's and runs it in the current security context.
   *
   * @param caller the client, installation and member
   * @param client the client, with its capabilities
   * @param request the staged change set
   * @param dryRun whether to preview only
   * @return the result
   */
  private @NotNull ExchangeChangeResultDto runAs(
      @NotNull ExchangeCaller caller,
      @NotNull ExchangeClient client,
      @NotNull ConnectedAppMassChangeRequestDto request,
      boolean dryRun) {
    return switch (resourceOf(request)) {
      case BLUEPRINT -> {
        ExchangeBlueprintChangeSet read = read(request, ExchangeBlueprintChangeSet.class);
        ExchangeBlueprintChangeSet changeSet = new ExchangeBlueprintChangeSet(read.ops(), dryRun);
        yield dryRun
            ? blueprintWriteService.apply(caller, changeSet)
            : blueprintWriteService.applyConfirmed(caller, changeSet);
      }
      case STOCK -> {
        ExchangeStockChangeSet read = read(request, ExchangeStockChangeSet.class);
        ExchangeStockChangeSet changeSet = new ExchangeStockChangeSet(read.ops(), dryRun);
        yield dryRun
            ? stockWriteService.apply(caller, changeSet)
            : stockWriteService.applyConfirmed(caller, changeSet);
      }
      case SHIP -> {
        ExchangeShipChangeSet read = read(request, ExchangeShipChangeSet.class);
        ExchangeShipChangeSet changeSet = new ExchangeShipChangeSet(read.ops(), dryRun);
        yield dryRun
            ? shipWriteService.apply(caller, changeSet)
            : shipWriteService.applyConfirmed(caller, changeSet);
      }
      case ORG_STOCK -> {
        ExchangeOrgStockChangeSet read = read(request, ExchangeOrgStockChangeSet.class);
        ExchangeOrgStockChangeSet changeSet = new ExchangeOrgStockChangeSet(read.ops(), dryRun);
        yield dryRun
            ? orgStockWriteService.apply(caller, changeSet, null)
            : orgStockWriteService.applyConfirmed(caller, changeSet);
      }
      case REFINERY_ORDER -> {
        ExchangeRefineryOrderChangeSet read = read(request, ExchangeRefineryOrderChangeSet.class);
        if (read.storesStock()
            && !client.getCapabilities().contains(ExchangeCapability.REFINERY_STORE)) {
          throw ExchangeProblemException.scopeMissing();
        }
        ExchangeRefineryOrderChangeSet changeSet =
            new ExchangeRefineryOrderChangeSet(read.ops(), dryRun);
        yield dryRun
            ? refineryOrderWriteService.apply(caller, changeSet)
            : refineryOrderWriteService.applyConfirmed(caller, changeSet);
      }
      case LOANER -> {
        ExchangeLoanerChangeSet read = read(request, ExchangeLoanerChangeSet.class);
        ExchangeLoanerChangeSet changeSet = new ExchangeLoanerChangeSet(read.ops(), dryRun);
        yield dryRun
            ? loanerWriteService.apply(caller, changeSet)
            : loanerWriteService.applyConfirmed(caller, changeSet);
      }
      case LOADOUT -> {
        ExchangeLoadoutChangeSet read = read(request, ExchangeLoadoutChangeSet.class);
        ExchangeLoadoutChangeSet changeSet = new ExchangeLoadoutChangeSet(read.ops(), dryRun);
        yield dryRun
            ? loadoutWriteService.apply(caller, changeSet)
            : loadoutWriteService.applyConfirmed(caller, changeSet);
      }
      case LOADOUT_NOTE -> {
        ExchangeLoadoutNotesChange read = read(request, ExchangeLoadoutNotesChange.class);
        ExchangeLoadoutNotesChange changes =
            new ExchangeLoadoutNotesChange(read.loadoutId(), read.ops(), dryRun);
        yield dryRun
            ? loadoutNoteService.apply(caller, changes)
            : loadoutNoteService.applyConfirmed(caller, changes);
      }
    };
  }

  /**
   * Reads and validates a staged change set.
   *
   * @param request the staged change set
   * @param type the resource's change-set type
   * @param <T> that type
   * @return the change set
   * @throws BadRequestException when it does not read or validate
   */
  private <T> @NotNull T read(
      @NotNull ConnectedAppMassChangeRequestDto request, @NotNull Class<T> type) {
    T changeSet;
    try {
      changeSet = objectMapper.readValue(request.changeSet(), type);
    } catch (JacksonException e) {
      throw new BadRequestException("The staged change set does not read", e);
    }
    if (changeSet == null || !validator.validate(changeSet).isEmpty()) {
      throw new BadRequestException("The staged change set is not valid");
    }
    return changeSet;
  }

  /**
   * Counts the entries a staged change set takes away, for the member's preview and confirmation.
   *
   * @param request the staged change set
   * @param result what it does, or did
   * @return how many of its applied ops remove an entry
   */
  private int removed(
      @NotNull ConnectedAppMassChangeRequestDto request, @NotNull ExchangeChangeResultDto result) {
    return read(request, changeSetType(resourceOf(request))).removed(result);
  }

  private static @NotNull Class<? extends ExchangeOpSet<?>> changeSetType(
      @NotNull ExchangeResource resource) {
    return switch (resource) {
      case BLUEPRINT -> ExchangeBlueprintChangeSet.class;
      case STOCK -> ExchangeStockChangeSet.class;
      case SHIP -> ExchangeShipChangeSet.class;
      case ORG_STOCK -> ExchangeOrgStockChangeSet.class;
      case REFINERY_ORDER -> ExchangeRefineryOrderChangeSet.class;
      case LOANER -> ExchangeLoanerChangeSet.class;
      case LOADOUT -> ExchangeLoadoutChangeSet.class;
      case LOADOUT_NOTE -> ExchangeLoadoutNotesChange.class;
    };
  }

  /**
   * Maps the staged change set's resource name to its resource before anything depends on it.
   *
   * @param request the staged change set
   * @return the resource
   * @throws BadRequestException when the name is none of the resources
   */
  private static @NotNull ExchangeResource resourceOf(
      @NotNull ConnectedAppMassChangeRequestDto request) {
    return ExchangeResource.fromMassChangeName(request.resource())
        .orElseThrow(() -> new BadRequestException("The staged change set names no resource"));
  }

  /**
   * Names the loaner types a staged loaner change set hides, for the member's preview and
   * confirmation (REQ-XCH-060).
   *
   * @param member the member the change set was staged for
   * @param request the staged change set
   * @param result what it does, or did
   * @return the hidden loaner types in name order, or {@code null} for another resource
   */
  private @Nullable List<ShipTypeNameDto> hiddenLoaners(
      @NotNull UUID member,
      @NotNull ConnectedAppMassChangeRequestDto request,
      @NotNull ExchangeChangeResultDto result) {
    if (resourceOf(request) != ExchangeResource.LOANER) {
      return null;
    }
    return loanerWriteService.hiddenTypes(
        member, read(request, ExchangeLoanerChangeSet.class), result);
  }

  /**
   * Maps a result for the page.
   *
   * @param client the client
   * @param request the staged change set
   * @param result the result
   * @param removed how many entries the change set takes away
   * @param hiddenLoaners the loaner types a loaner change set hides, or {@code null}
   * @return the page's result
   */
  private static @NotNull ConnectedAppMassChangeResultDto toDto(
      @NotNull ExchangeClient client,
      @NotNull ConnectedAppMassChangeRequestDto request,
      @NotNull ExchangeChangeResultDto result,
      int removed,
      @Nullable List<ShipTypeNameDto> hiddenLoaners) {
    return new ConnectedAppMassChangeResultDto(
        client.getDisplayName(),
        request.resource(),
        result.dryRun(),
        result.applied(),
        result.unchanged(),
        result.notApplied(),
        removed,
        hiddenLoaners);
  }

  /**
   * Returns the confirmation counter of a client and resource.
   *
   * @param clientId the client, a registered one
   * @param resource the resource
   * @return the counter
   */
  private @NotNull Counter counter(@NotNull String clientId, @NotNull ExchangeResource resource) {
    String tag = resource.metricTag();
    return meterRegistry.counter(
        ExchangeMetricNames.EXCHANGE_MASS_CHANGES_CONFIRMED,
        MetricNames.TAG_CLIENT_ID,
        clientId,
        ExchangeMetricNames.TAG_RESOURCE,
        tag);
  }
}

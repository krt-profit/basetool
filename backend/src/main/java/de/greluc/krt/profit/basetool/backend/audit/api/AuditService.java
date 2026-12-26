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

package de.greluc.krt.profit.basetool.backend.audit.api;

import de.greluc.krt.profit.basetool.backend.platform.api.AuthHelperService;
import de.greluc.krt.profit.basetool.backend.platform.api.ClientAttribution;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Appends rows to the immutable activity audit trail (REQ-AUDIT-001, ADR-0037), one per audited
 * mutation, in the same transaction as the business write.
 *
 * <p>Each row snapshots the actor (via {@link AuthHelperService}) so it survives user deletion,
 * derives its {@link AuditDomain} from the event type, and records the originating client through
 * {@link ClientAttribution} (REQ-AUDIT-005). Other modules reach it only as the {@link
 * AuditRecorder}.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class AuditService implements AuditRecorder {

  private final AuditEventRepository auditEventRepository;
  private final AuthHelperService authHelperService;
  private final ActorHandleResolver actorHandleResolver;
  private final AuditEventMapper auditEventMapper;
  private final ClientAttribution clientAttribution;
  private final MeterRegistry meterRegistry;

  /**
   * Appends one audit event for the current caller within the surrounding transaction; the domain
   * comes from {@code eventType.domain()}.
   *
   * @param eventType what happened; its domain pins the row's area
   * @param subjectId the primary affected aggregate's id, or {@code null} for aggregate-less events
   * @param subjectLabel the affected aggregate's label snapshot, or {@code null}
   * @param targetUserId the affected user for user-centric events, or {@code null}
   * @param details compact {@code key=value} payload without user free text, typically an {@link
   *     AuditDetails}; or {@code null}
   */
  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public void record(
      @NotNull AuditEventType eventType,
      @Nullable UUID subjectId,
      @Nullable String subjectLabel,
      @Nullable UUID targetUserId,
      @Nullable CharSequence details) {
    append(
        authHelperService.currentUserId(),
        eventType,
        subjectId,
        subjectLabel,
        targetUserId,
        details);
  }

  /**
   * Appends one audit event for a named member, for work that a member started and that runs
   * outside their request; otherwise like {@link #record}.
   *
   * @param actorUserId the member who acted
   * @param eventType what happened; its domain pins the row's area
   * @param subjectId the primary affected aggregate's id, or {@code null} for aggregate-less events
   * @param subjectLabel the affected aggregate's label snapshot, or {@code null}
   * @param details compact {@code key=value} payload without user free text, or {@code null}
   * @throws org.springframework.transaction.IllegalTransactionStateException when no transaction is
   *     active
   */
  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public void recordFor(
      @NotNull UUID actorUserId,
      @NotNull AuditEventType eventType,
      @Nullable UUID subjectId,
      @Nullable String subjectLabel,
      @Nullable CharSequence details) {
    append(Optional.of(actorUserId), eventType, subjectId, subjectLabel, null, details);
  }

  private void append(
      @NotNull Optional<UUID> actorId,
      @NotNull AuditEventType eventType,
      @Nullable UUID subjectId,
      @Nullable String subjectLabel,
      @Nullable UUID targetUserId,
      @Nullable CharSequence details) {
    String actorHandle = actorId.flatMap(actorHandleResolver::handleOf).orElse("system");
    AuditEvent event =
        AuditEvent.builder()
            .occurredAt(Instant.now())
            .domain(eventType.domain())
            .eventType(eventType)
            .actorUserId(actorId.orElse(null))
            .actorHandle(truncate(actorHandle))
            .subjectId(subjectId)
            .subjectLabel(truncate(subjectLabel))
            .targetUserId(targetUserId)
            .details(details == null ? null : details.toString())
            .clientId(
                clientAttribution.labelOf(authHelperService.currentAuthentication().orElse(null)))
            .build();
    auditEventRepository.save(event);
    meterRegistry
        .counter(
            AuditMetricNames.AUDIT_EVENTS, AuditMetricNames.TAG_DOMAIN, eventType.domain().name())
        .increment();
  }

  /**
   * Whether an event of one type was recorded about one subject at or after a time.
   *
   * @param eventType the event type; its domain narrows the lookup
   * @param subjectId the subject's id
   * @param since the inclusive lower bound
   * @return {@code true} when such an event exists
   */
  @Override
  @Transactional(readOnly = true)
  public boolean recordedSince(
      @NotNull AuditEventType eventType, @NotNull UUID subjectId, @NotNull Instant since) {
    return auditEventRepository.existsByDomainAndEventTypeAndSubjectIdAndOccurredAtGreaterThanEqual(
        eventType.domain(), eventType, subjectId, since);
  }

  /**
   * Returns one filtered page of a single area's audit log for the admin viewer (REQ-AUDIT-001).
   *
   * @param domain the area to read
   * @param from period start (inclusive), or {@code null}
   * @param to period end (inclusive), or {@code null}
   * @param actorUserId filter on the acting user, or {@code null}
   * @param eventType filter on the event type, or {@code null}
   * @param clientId filter on the originating client (REQ-AUDIT-005), or {@code null}
   * @param pageable page, size and whitelisted sort
   * @return one page of audit events for that area
   */
  @Transactional(readOnly = true)
  public Page<AuditEventDto> getEvents(
      @NotNull AuditDomain domain,
      @Nullable Instant from,
      @Nullable Instant to,
      @Nullable UUID actorUserId,
      @Nullable AuditEventType eventType,
      @Nullable String clientId,
      @NotNull Pageable pageable) {
    return auditEventRepository
        .findFiltered(
            domain,
            from,
            to,
            actorUserId,
            eventType,
            clientAttribution.filterValue(clientId),
            pageable)
        .map(auditEventMapper::toDto);
  }

  /**
   * Deletes one area's audit rows older than a cutoff (REQ-AUDIT-004) and records the purge as a
   * {@code *_AUDIT_PURGED} event carrying the count and cutoff; a failed marker rolls the delete
   * back.
   *
   * @param domain the area to purge
   * @param before the exclusive cutoff; rows older than this are removed
   * @return the number of audit rows deleted, excluding the purge marker
   */
  @Transactional
  public int purgeBefore(@NotNull AuditDomain domain, @NotNull Instant before) {
    int deleted = auditEventRepository.deleteByDomainAndOccurredAtBefore(domain, before);
    record(
        purgeEventType(domain),
        null,
        null,
        null,
        AuditDetails.of("deleted", deleted).with("before", before));
    log.info("Purged {} audit events for domain {} older than {}", deleted, domain, before);
    return deleted;
  }

  /**
   * The {@code *_AUDIT_PURGED} marker event type for an area's retention purge.
   *
   * @param domain the purged area
   * @return its purge marker event type
   */
  private static @NotNull AuditEventType purgeEventType(@NotNull AuditDomain domain) {
    return switch (domain) {
      case INVENTORY -> InventoryAuditEventType.INVENTORY_AUDIT_PURGED;
      case JOB_ORDER -> JobOrderAuditEventType.JOB_ORDER_AUDIT_PURGED;
      case REFINERY -> RefineryAuditEventType.REFINERY_AUDIT_PURGED;
      case PERSONAL_INVENTORY -> PersonalInventoryAuditEventType.PERSONAL_INVENTORY_AUDIT_PURGED;
      case MISSION -> MissionAuditEventType.MISSION_AUDIT_PURGED;
      case OPERATION -> OperationAuditEventType.OPERATION_AUDIT_PURGED;
      case ROLE -> RoleAuditEventType.ROLE_AUDIT_PURGED;
      case MARKET -> MarketAuditEventType.MARKET_AUDIT_PURGED;
      case HANGAR -> HangarAuditEventType.HANGAR_AUDIT_PURGED;
      case BLUEPRINT -> BlueprintAuditEventType.BLUEPRINT_AUDIT_PURGED;
      case CONNECTED_APPS -> ConnectedAppsAuditEventType.CONNECTED_APPS_AUDIT_PURGED;
      case SUPPLY -> SupplyAuditEventType.SUPPLY_AUDIT_PURGED;
      case PURCHASING -> PurchasingAuditEventType.PURCHASING_AUDIT_PURGED;
      case CATALOGUE -> CatalogueAuditEventType.CATALOGUE_AUDIT_PURGED;
      case PATCH_CHANGE -> PatchChangeAuditEventType.PATCH_CHANGE_AUDIT_PURGED;
      case REPUTATION -> ReputationAuditEventType.REPUTATION_AUDIT_PURGED;
      case TRADE_ROUTE -> TradeRouteAuditEventType.TRADE_ROUTE_AUDIT_PURGED;
      case LOADOUT -> LoadoutAuditEventType.LOADOUT_AUDIT_PURGED;
    };
  }

  /**
   * Clamps a subject label to the {@code subject_label} column width (255), guarding against an
   * over-long composed label (e.g. a very long material + location pair) blowing the insert.
   *
   * @param label the raw label, or {@code null}
   * @return the label clamped to 255 chars, or {@code null}
   */
  @Contract("null -> null")
  private static @Nullable String truncate(@Nullable String label) {
    if (label == null) {
      return null;
    }
    return label.length() <= 255 ? label : label.substring(0, 255);
  }
}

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

package de.greluc.krt.profit.basetool.backend.joborder.api.events;

import de.greluc.krt.profit.basetool.backend.notification.api.NotificationContextRole;
import de.greluc.krt.profit.basetool.backend.notification.api.NotificationEventType;
import de.greluc.krt.profit.basetool.backend.notification.api.NotificationType;
import de.greluc.krt.profit.basetool.backend.notification.api.events.ActorRef;
import de.greluc.krt.profit.basetool.backend.notification.api.events.NoticeEvent;
import de.greluc.krt.profit.basetool.backend.notification.api.events.NotificationRevision;
import de.greluc.krt.profit.basetool.backend.notification.api.events.OrgUnitRef;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The notification events of the job-order module beyond creation (REQ-ORDERS-041…044), built from
 * scalars so they can be delivered after the commit.
 */
public final class JobOrderNotices {

  /** The entity tag of an order that is gone, so its notice has no page to link. */
  public static final String ENTITY_TYPE_DELETED = "JOB_ORDER_DELETED";

  private static final String UNKNOWN = ActorRef.UNKNOWN_NAME;

  /** Notice types whose action may become obsolete when the order's state changes. */
  public static final Set<NotificationType> ACTION_PROMPTS =
      Set.of(
          NotificationType.JOB_ORDER_CREATED,
          NotificationType.JOB_ORDER_UPDATED_BY_REQUESTER,
          NotificationType.JOB_ORDER_UPDATED_BY_RESPONSIBLE,
          NotificationType.JOB_ORDER_REASSIGNED,
          NotificationType.JOB_ORDER_REOPENED,
          NotificationType.JOB_ORDER_CLARIFICATION_REQUIRED);

  /** Bounded reasons for automatic support or promise endings. */
  public enum AutomaticEndingReason {
    /** The order's requirements or lifecycle ended its material promises. */
    ORDER_CHANGED,
    /** The supporting unit no longer qualifies for the order. */
    INELIGIBLE_UNIT
  }

  /** Bounded money facts that make their account an assignee automatically (REQ-ORDERS-080). */
  public enum AssignmentCause {
    /** The Bank posted a Kartellbank deposit the account paid into the order. */
    BANK_DEPOSIT,
    /** The account recorded a unit's money commitment on the order. */
    MONEY_COMMITMENT
  }

  /** The coded parameter of an automatic assignment; its code picks the template variant. */
  static final String CAUSE_CODE = "causeCode";

  /**
   * The coded parameter of a write through a connected application; its code picks the template
   * variant that names the application (REQ-NOTIF-028, REQ-ORDERS-078).
   */
  static final String VIA_CODE = "viaCode";

  /** The code of {@link #VIA_CODE} for a write through a connected application. */
  static final String VIA_CLIENT = "CLIENT";

  /** The parameter that carries the application's display name, captured at publish. */
  static final String APP = "app";

  private JobOrderNotices() {}

  /**
   * Adds the coded application parameter of a client's write; a web write adds nothing, so its
   * notice keeps the type's own wording.
   *
   * @param params the notice's render parameters, extended in place
   * @param app the application's display name, or {@code null} for a write in the web
   */
  static void addApplication(@NotNull Map<String, String> params, @Nullable String app) {
    if (app != null) {
      params.put(VIA_CODE, VIA_CLIENT);
      params.put(APP, app);
    }
  }

  private static String text(@Nullable String value) {
    return value == null || value.isBlank() ? UNKNOWN : value.trim();
  }

  private static Map<String, String> params(@Nullable Integer displayId, @Nullable String handle) {
    Map<String, String> params = new LinkedHashMap<>();
    params.put("displayId", displayId == null ? UNKNOWN : displayId.toString());
    params.put("handle", text(handle));
    return params;
  }

  /**
   * Tells affected unit writers that responsibility has transferred.
   *
   * @param jobOrderId the order
   * @param displayId its display number
   * @param handle its contact handle
   * @param from the former responsible unit's shorthand
   * @param to the new responsible unit's shorthand
   * @param units the order's current and former unit contexts
   * @param revision the resulting order revisions
   * @param actor the actor moving the order, if known
   * @return the transfer notice and cleanup of obsolete prompts
   */
  public static @NotNull NoticeEvent reassigned(
      @NotNull UUID jobOrderId,
      @Nullable Integer displayId,
      @Nullable String handle,
      @Nullable String from,
      @Nullable String to,
      @NotNull Map<NotificationContextRole, OrgUnitRef> units,
      @NotNull NotificationRevision revision,
      @Nullable UUID actor) {
    Map<String, String> params = params(displayId, handle);
    params.put("from", text(from));
    params.put("to", text(to));
    return NoticeEvent.builder()
        .eventType(NotificationEventType.JOB_ORDER_REASSIGNED)
        .actorSub(actor)
        .entityType(JobOrderCreatedEvent.ENTITY_TYPE)
        .entityId(jobOrderId)
        .contextOrgUnits(units)
        .observedRevision(revision)
        .renderParams(params)
        .resolvesNotificationTypes(ACTION_PROMPTS)
        .build();
  }

  /**
   * Reports the terminal outcome to affected unit writers and active assigned accounts.
   *
   * @param jobOrderId the affected order
   * @param displayId its display number
   * @param handle its contact handle
   * @param units its affected requesting and responsible units
   * @param unitShorthand the unit named in the notice
   * @param statusCode the coded terminal outcome
   * @param assignees active accounts assigned to the order
   * @param actor the actor who ended the order, if known
   * @param app the connected application the actor ended it through, or {@code null} for the web
   * @return the terminal outcome notice
   */
  public static @NotNull NoticeEvent finished(
      @NotNull UUID jobOrderId,
      @Nullable Integer displayId,
      @Nullable String handle,
      @NotNull Map<NotificationContextRole, OrgUnitRef> units,
      @Nullable String unitShorthand,
      @NotNull String statusCode,
      @NotNull Set<UUID> assignees,
      @Nullable UUID actor,
      @Nullable String app) {
    Map<String, String> params = params(displayId, handle);
    params.put("unit", text(unitShorthand));
    params.put("statusCode", statusCode);
    addApplication(params, app);
    return NoticeEvent.builder()
        .eventType(NotificationEventType.JOB_ORDER_FINISHED)
        .actorSub(actor)
        .entityType(
            "DELETED".equals(statusCode) ? ENTITY_TYPE_DELETED : JobOrderCreatedEvent.ENTITY_TYPE)
        .entityId(jobOrderId)
        .contextOrgUnits(units)
        .contextRecipientUserIds(assignees)
        .renderParams(params)
        .build();
  }

  /**
   * Tells affected unit writers about a meaningful edit by the responsible side; the notice
   * replaces the recipient's unread one of the same type about the order (REQ-NOTIF-017).
   *
   * @param orderId the affected order
   * @param displayId its display number
   * @param handle its contact handle
   * @param units its responsible and requesting unit contexts
   * @param revision the order revisions observed by the editor
   * @param actor the actor editing the order, if known
   * @param app the connected application the actor edited through, or {@code null} for the web
   * @return the responsible-side update notice
   */
  public static @NotNull NoticeEvent needChanged(
      @NotNull UUID orderId,
      @Nullable Integer displayId,
      @Nullable String handle,
      @NotNull Map<NotificationContextRole, OrgUnitRef> units,
      @NotNull NotificationRevision revision,
      @Nullable UUID actor,
      @Nullable String app) {
    Map<String, String> params = params(displayId, handle);
    addApplication(params, app);
    return NoticeEvent.builder()
        .eventType(NotificationEventType.JOB_ORDER_UPDATED_BY_RESPONSIBLE)
        .actorSub(actor)
        .entityType(JobOrderCreatedEvent.ENTITY_TYPE)
        .entityId(orderId)
        .contextOrgUnits(units)
        .observedRevision(revision)
        .renderParams(params)
        .replacesUnreadNotificationTypes(Set.of(NotificationType.JOB_ORDER_UPDATED_BY_RESPONSIBLE))
        .build();
  }

  /**
   * Tells affected writers and assignees that work on an order has reopened.
   *
   * @param orderId the reopened order
   * @param displayId its display number
   * @param handle its contact handle
   * @param units its responsible and requesting unit contexts
   * @param assignees active accounts assigned to the order
   * @param revision the resulting order revisions
   * @param actor the actor reopening the order, if known
   * @return the reopening notice
   */
  public static @NotNull NoticeEvent reopened(
      @NotNull UUID orderId,
      @Nullable Integer displayId,
      @Nullable String handle,
      @NotNull Map<NotificationContextRole, OrgUnitRef> units,
      @NotNull Set<UUID> assignees,
      @NotNull NotificationRevision revision,
      @Nullable UUID actor) {
    return NoticeEvent.builder()
        .eventType(NotificationEventType.JOB_ORDER_REOPENED)
        .actorSub(actor)
        .entityType(JobOrderCreatedEvent.ENTITY_TYPE)
        .entityId(orderId)
        .contextOrgUnits(units)
        .contextRecipientUserIds(assignees)
        .observedRevision(revision)
        .renderParams(params(displayId, handle))
        .resolvesNotificationTypes(ACTION_PROMPTS)
        .build();
  }

  /**
   * Prompts affected writers and assignees when the order's responsibility needs clarification.
   *
   * @param orderId the affected order
   * @param displayId its display number
   * @param handle its contact handle
   * @param units its responsible and requesting unit contexts
   * @param assignees accounts assigned to the order
   * @param revision the order revisions observed when eligibility changed
   * @param actor the actor of the hierarchy change, if known
   * @return the notice with obsolete processing prompts to clear
   */
  public static @NotNull NoticeEvent clarificationRequired(
      @NotNull UUID orderId,
      @Nullable Integer displayId,
      @Nullable String handle,
      @NotNull Map<NotificationContextRole, OrgUnitRef> units,
      @NotNull Set<UUID> assignees,
      @NotNull NotificationRevision revision,
      @Nullable UUID actor) {
    return NoticeEvent.builder()
        .eventType(NotificationEventType.JOB_ORDER_CLARIFICATION_REQUIRED)
        .actorSub(actor)
        .entityType(JobOrderCreatedEvent.ENTITY_TYPE)
        .entityId(orderId)
        .contextOrgUnits(units)
        .contextRecipientUserIds(assignees)
        .observedRevision(revision)
        .renderParams(params(displayId, handle))
        .resolvesNotificationTypes(ACTION_PROMPTS)
        .build();
  }

  /**
   * Retires the prompt when the order's responsibility qualifies again.
   *
   * @param orderId the affected order
   * @param actor the actor of the hierarchy change, if known
   * @return the cleanup event
   */
  public static @NotNull NoticeEvent clarificationResolved(
      @NotNull UUID orderId, @Nullable UUID actor) {
    return NoticeEvent.builder()
        .eventType(NotificationEventType.JOB_ORDER_CLARIFICATION_RESOLVED)
        .actorSub(actor)
        .entityType(JobOrderCreatedEvent.ENTITY_TYPE)
        .entityId(orderId)
        .resolvesNotificationTypes(Set.of(NotificationType.JOB_ORDER_CLARIFICATION_REQUIRED))
        .build();
  }

  /**
   * A member was assigned to an order, by the actor or automatically through a money fact; a
   * removal notice for them goes.
   *
   * @param jobOrderId the order
   * @param displayId its display id
   * @param handle its contact handle
   * @param assigneeId the assigned member, the single recipient
   * @param actor who assigned them, or whose decision made the money fact effective
   * @param cause the money fact of an automatic assignment, or {@code null} for an assignment by
   *     the actor
   * @return the event, whose coded cause picks the automatic wording
   */
  @NotNull
  public static NoticeEvent assigneeAdded(
      @NotNull UUID jobOrderId,
      @Nullable Integer displayId,
      @Nullable String handle,
      @NotNull UUID assigneeId,
      @NotNull ActorRef actor,
      @Nullable AssignmentCause cause) {
    Map<String, String> params = params(displayId, handle);
    params.put("actor", text(actor.name()));
    if (cause != null) {
      params.put(CAUSE_CODE, cause.name());
    }
    return NoticeEvent.builder()
        .eventType(NotificationEventType.JOB_ORDER_ASSIGNEE_ADDED)
        .actorSub(actor.id())
        .entityType(JobOrderCreatedEvent.ENTITY_TYPE)
        .entityId(jobOrderId)
        .contextRecipientUserId(assigneeId)
        .renderParams(params)
        .resolvesNotificationTypesForRecipients(Set.of(NotificationType.JOB_ORDER_ASSIGNED))
        .supersedeRecipients(Set.of(assigneeId))
        .build();
  }

  /**
   * A member was removed from an order's assignees; their assignment notice goes.
   *
   * @param jobOrderId the order
   * @param assigneeId the removed member
   * @param actor who removed them
   * @return the event
   */
  @NotNull
  public static NoticeEvent assigneeRemoved(
      @NotNull UUID jobOrderId, @NotNull UUID assigneeId, @NotNull ActorRef actor) {
    return NoticeEvent.builder()
        .eventType(NotificationEventType.JOB_ORDER_ASSIGNEE_REMOVED)
        .actorSub(actor.id())
        .entityType(JobOrderCreatedEvent.ENTITY_TYPE)
        .entityId(jobOrderId)
        .resolvesNotificationTypesForRecipients(Set.of(NotificationType.JOB_ORDER_ASSIGNED))
        .supersedeRecipients(Set.of(assigneeId))
        .build();
  }

  /**
   * Groups automatic support or promise endings for current affected and responsible writers.
   *
   * @param jobOrderId the order
   * @param displayId its display number
   * @param handle its contact handle
   * @param recipients current affected and responsible unit writers, already deduplicated
   * @param materials the combined affected material names, empty when only support ends
   * @param reason the automatic ending reason
   * @param actor the change actor
   * @return the grouped cause under the automatic ending preference
   */
  @NotNull
  public static NoticeEvent promisesEnded(
      @NotNull UUID jobOrderId,
      @Nullable Integer displayId,
      @Nullable String handle,
      @NotNull Set<UUID> recipients,
      @NotNull String materials,
      @NotNull AutomaticEndingReason reason,
      @NotNull ActorRef actor) {
    Map<String, String> params = params(displayId, handle);
    params.put("material", materials);
    params.put("reasonCode", reason.name());
    return NoticeEvent.builder()
        .eventType(NotificationEventType.JOB_ORDER_CLAIM_WITHDRAWN)
        .actorSub(actor.id())
        .entityType(JobOrderCreatedEvent.ENTITY_TYPE)
        .entityId(jobOrderId)
        .contextRecipientUserIds(recipients)
        .renderParams(params)
        .build();
  }

  /**
   * Tells affected current writers that a Staffel began or ended support.
   *
   * @param orderId the affected order
   * @param displayId its display number
   * @param handle its contact handle
   * @param recipients affected Staffel and responsible coordination writers
   * @param active whether the Staffel began support
   * @param actor the actor of the participation change
   * @return the participation notice
   */
  public static @NotNull NoticeEvent participationChanged(
      @NotNull UUID orderId,
      @Nullable Integer displayId,
      @Nullable String handle,
      @NotNull Set<UUID> recipients,
      boolean active,
      @NotNull ActorRef actor) {
    Map<String, String> params = params(displayId, handle);
    params.put("supportCode", active ? "ENROLLED" : "WITHDRAWN");
    return NoticeEvent.builder()
        .eventType(NotificationEventType.JOB_ORDER_PARTICIPATION_CHANGED)
        .actorSub(actor.id())
        .entityType(JobOrderCreatedEvent.ENTITY_TYPE)
        .entityId(orderId)
        .contextRecipientUserIds(recipients)
        .renderParams(params)
        .build();
  }

  /**
   * Tells the affected current writers about changes to a unit's aUEC commitment.
   *
   * @param orderId the affected order
   * @param displayId its display number
   * @param recipients the affected unit and responsible writers
   * @param actor the actor of the change
   * @return the grouped commitment notice
   */
  public static @NotNull NoticeEvent moneyCommitmentChanged(
      @NotNull UUID orderId,
      @Nullable Integer displayId,
      @NotNull Set<UUID> recipients,
      @NotNull ActorRef actor) {
    return NoticeEvent.builder()
        .eventType(NotificationEventType.JOB_ORDER_MONEY_COMMITMENT_CHANGED)
        .actorSub(actor.id())
        .entityType(JobOrderCreatedEvent.ENTITY_TYPE)
        .entityId(orderId)
        .contextRecipientUserIds(recipients)
        .renderParams(params(displayId, null))
        .build();
  }

  /**
   * Groups changed material promises and provision facts for the affected current unit writers.
   *
   * @param jobOrderId the order
   * @param displayId its display number
   * @param handle its contact handle
   * @param recipients the affected Staffel and responsible writers
   * @param materials the combined material names
   * @param actor the actor of the actual change
   * @return the original event under its own material-change preference
   */
  public static @NotNull NoticeEvent materialContributionsChanged(
      @NotNull UUID jobOrderId,
      @Nullable Integer displayId,
      @Nullable String handle,
      @NotNull Set<UUID> recipients,
      @NotNull String materials,
      @NotNull ActorRef actor) {
    Map<String, String> params = params(displayId, handle);
    params.put("material", materials);
    return NoticeEvent.builder()
        .eventType(NotificationEventType.JOB_ORDER_MATERIAL_CONTRIBUTIONS_CHANGED)
        .actorSub(actor.id())
        .entityType(JobOrderCreatedEvent.ENTITY_TYPE)
        .entityId(jobOrderId)
        .contextRecipientUserIds(recipients)
        .renderParams(params)
        .build();
  }
}

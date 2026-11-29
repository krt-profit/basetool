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

package de.greluc.krt.profit.basetool.backend.admin.api.events;

import de.greluc.krt.profit.basetool.backend.notification.api.NotificationEventType;
import de.greluc.krt.profit.basetool.backend.notification.api.events.ActorRef;
import de.greluc.krt.profit.basetool.backend.notification.api.events.NoticeEvent;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/**
 * The notices that tell a member somebody else or the catalogue changed their hangar or blueprints
 * in bulk or on their behalf (REQ-HANGAR-007, -008, -030), built from scalars so they can be
 * delivered after the commit.
 */
public final class HangarNotices {

  /** Loose entity-type tag of the hangar notices; the entity id is the member. */
  public static final String HANGAR_ENTITY_TYPE = "HANGAR";

  /** Loose entity-type tag of the blueprint notices; the entity id is the member. */
  public static final String BLUEPRINT_ENTITY_TYPE = "PERSONAL_BLUEPRINTS";

  /** What separates the ship type names a notice lists in one parameter. */
  private static final String NAME_SEPARATOR = ", ";

  private HangarNotices() {}

  private static NoticeEvent.NoticeEventBuilder builder(
      NotificationEventType type, String entityType, UUID memberId, ActorRef actor) {
    return NoticeEvent.builder()
        .eventType(type)
        .actorSub(actor.id())
        .entityType(entityType)
        .entityId(memberId)
        .contextRecipientUserId(memberId);
  }

  /**
   * The fitted marks of a member's ships were reset in bulk.
   *
   * @param memberId the ships' owner, the single recipient
   * @param count how many of their ships were reset
   * @param actor who reset them
   * @return the event
   */
  @NotNull
  public static NoticeEvent fittedReset(
      @NotNull UUID memberId, long count, @NotNull ActorRef actor) {
    Map<String, String> params = new LinkedHashMap<>();
    params.put("count", Long.toString(count));
    return builder(
            NotificationEventType.HANGAR_FITTED_RESET_FOR_OWNER,
            HANGAR_ENTITY_TYPE,
            memberId,
            actor)
        .renderParams(params)
        .build();
  }

  /**
   * An admin added, changed, deleted or changed the org unit of a ship in a member's hangar.
   *
   * @param memberId the hangar's owner, the single recipient
   * @param changeCode {@code ADDED}, {@code UPDATED}, {@code DELETED} or {@code ORG_UNIT_CHANGED}
   * @param shipType the ship's type name
   * @param actor the admin
   * @return the event
   */
  @NotNull
  public static NoticeEvent hangarChanged(
      @NotNull UUID memberId,
      @NotNull String changeCode,
      @NotNull String shipType,
      @NotNull ActorRef actor) {
    Map<String, String> params = new LinkedHashMap<>();
    params.put("actor", actor.name());
    params.put("changeCode", changeCode);
    params.put("shipType", shipType);
    return builder(
            NotificationEventType.HANGAR_CHANGED_BY_ADMIN, HANGAR_ENTITY_TYPE, memberId, actor)
        .renderParams(params)
        .build();
  }

  /**
   * An admin changed the org unit of several ships of a member in one action.
   *
   * @param memberId the ships' owner, the single recipient
   * @param count how many of their ships moved
   * @param actor the admin
   * @return the event
   */
  @NotNull
  public static NoticeEvent shipsOrgUnitChanged(
      @NotNull UUID memberId, long count, @NotNull ActorRef actor) {
    Map<String, String> params = new LinkedHashMap<>();
    params.put("actor", actor.name());
    params.put("count", Long.toString(count));
    return builder(
            NotificationEventType.HANGAR_SHIPS_ORG_UNIT_CHANGED_BY_ADMIN,
            HANGAR_ENTITY_TYPE,
            memberId,
            actor)
        .renderParams(params)
        .build();
  }

  /**
   * An admin changed the origin of several ships of a member in one action; the notice never names
   * the origin, which is purchase data (REQ-HANGAR-018).
   *
   * @param memberId the ships' owner, the single recipient
   * @param count how many of their ships changed
   * @param actor the admin
   * @return the event
   */
  @NotNull
  public static NoticeEvent shipsOriginChanged(
      @NotNull UUID memberId, long count, @NotNull ActorRef actor) {
    Map<String, String> params = new LinkedHashMap<>();
    params.put("actor", actor.name());
    params.put("count", Long.toString(count));
    return builder(
            NotificationEventType.HANGAR_SHIPS_ORIGIN_CHANGED_BY_ADMIN,
            HANGAR_ENTITY_TYPE,
            memberId,
            actor)
        .renderParams(params)
        .build();
  }

  /**
   * A catalogue trigger made ship types the member holds concept ships, whose ships it set to
   * {@code PLEDGE} and whose fitted marks it cleared, or flight ready (REQ-HANGAR-030). The {@code
   * markCode} says which of the two lists the notice names: {@code CONCEPT_SHIP}, {@code
   * FLIGHT_READY} or {@code BOTH}.
   *
   * @param memberId the hangar's owner, the single recipient
   * @param conceptShips the names of the member's types now concept ships, in display order
   * @param flightReady the names of the member's types now flight ready, in display order
   * @param actor who started the trigger
   * @return the event
   * @throws IllegalArgumentException when both lists are empty
   */
  @NotNull
  public static NoticeEvent hangarChangedByCatalogue(
      @NotNull UUID memberId,
      @NotNull Collection<String> conceptShips,
      @NotNull Collection<String> flightReady,
      @NotNull ActorRef actor) {
    Map<String, String> params = new LinkedHashMap<>();
    params.put("markCode", markCode(conceptShips, flightReady));
    params.put("conceptShips", String.join(NAME_SEPARATOR, conceptShips));
    params.put("flightReady", String.join(NAME_SEPARATOR, flightReady));
    return builder(
            NotificationEventType.HANGAR_CHANGED_BY_CATALOGUE, HANGAR_ENTITY_TYPE, memberId, actor)
        .renderParams(params)
        .build();
  }

  /**
   * Names which lists a catalogue notice carries.
   *
   * @param conceptShips the types now concept ships
   * @param flightReady the types now flight ready
   * @return {@code CONCEPT_SHIP}, {@code FLIGHT_READY} or {@code BOTH}
   * @throws IllegalArgumentException when both lists are empty
   */
  @NotNull
  private static String markCode(
      @NotNull Collection<String> conceptShips, @NotNull Collection<String> flightReady) {
    if (conceptShips.isEmpty() && flightReady.isEmpty()) {
      throw new IllegalArgumentException("A catalogue notice names at least one ship type");
    }
    if (flightReady.isEmpty()) {
      return "CONCEPT_SHIP";
    }
    return conceptShips.isEmpty() ? "FLIGHT_READY" : "BOTH";
  }

  /**
   * An admin added, changed, deleted or imported blueprints of a member.
   *
   * @param memberId the blueprints' owner, the single recipient
   * @param changeCode {@code ADDED}, {@code UPDATED}, {@code DELETED} or {@code IMPORTED}
   * @param subject the blueprint's name, or a count such as {@code 5×}
   * @param actor the admin
   * @return the event
   */
  @NotNull
  public static NoticeEvent blueprintsChanged(
      @NotNull UUID memberId,
      @NotNull String changeCode,
      @NotNull String subject,
      @NotNull ActorRef actor) {
    Map<String, String> params = new LinkedHashMap<>();
    params.put("actor", actor.name());
    params.put("changeCode", changeCode);
    params.put("subject", subject);
    return builder(
            NotificationEventType.BLUEPRINT_CHANGED_BY_ADMIN,
            BLUEPRINT_ENTITY_TYPE,
            memberId,
            actor)
        .renderParams(params)
        .build();
  }

  /**
   * An admin cleared the removable blueprints of every member; this member lost some.
   *
   * @param memberId the blueprints' owner, the single recipient
   * @param count how many blueprints they lost
   * @param actor the admin
   * @return the event
   */
  @NotNull
  public static NoticeEvent blueprintsPurged(
      @NotNull UUID memberId, long count, @NotNull ActorRef actor) {
    Map<String, String> params = new LinkedHashMap<>();
    params.put("actor", actor.name());
    params.put("count", Long.toString(count));
    return builder(
            NotificationEventType.BLUEPRINT_PURGED_BY_ADMIN, BLUEPRINT_ENTITY_TYPE, memberId, actor)
        .renderParams(params)
        .build();
  }
}

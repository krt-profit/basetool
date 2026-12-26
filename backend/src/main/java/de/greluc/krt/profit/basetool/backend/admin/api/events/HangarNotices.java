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
import org.jetbrains.annotations.Nullable;

/**
 * The notices that tell a member somebody else or the catalogue changed their hangar or blueprints
 * in bulk or on their behalf (REQ-HANGAR-007, -008, -030, -043), built from scalars so they can be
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
   * An admin added, changed, deleted or changed the org unit of a ship or a loaner in a member's
   * hangar. The leading coded {@code kindCode} picks the loaner wording for a loaner
   * (REQ-HANGAR-008, REQ-HANGAR-042).
   *
   * @param memberId the hangar's owner, the single recipient
   * @param changeCode {@code ADDED}, {@code UPDATED}, {@code DELETED}, {@code ORG_UNIT_CHANGED}, or
   *     for a loaner {@code HIDDEN} or {@code SHOWN} (REQ-HANGAR-044)
   * @param shipType the ship's type name
   * @param kindCode {@code SHIP} or {@code LOANER}, the name of the row's {@code ShipKind}
   * @param actor the admin
   * @return the event
   */
  @NotNull
  public static NoticeEvent hangarChanged(
      @NotNull UUID memberId,
      @NotNull String changeCode,
      @NotNull String shipType,
      @NotNull String kindCode,
      @NotNull ActorRef actor) {
    Map<String, String> params = new LinkedHashMap<>();
    params.put("kindCode", kindCode);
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
   * An admin hid or showed several loaners of a member in one action (REQ-HANGAR-008,
   * REQ-HANGAR-044).
   *
   * @param memberId the loaners' holder, the single recipient
   * @param changeCode {@code HIDDEN} or {@code SHOWN}
   * @param count how many of their loaners changed
   * @param actor the admin
   * @return the event
   */
  @NotNull
  public static NoticeEvent loanersVisibilityChanged(
      @NotNull UUID memberId, @NotNull String changeCode, long count, @NotNull ActorRef actor) {
    Map<String, String> params = new LinkedHashMap<>();
    params.put("actor", actor.name());
    params.put("changeCode", changeCode);
    params.put("count", Long.toString(count));
    return builder(
            NotificationEventType.HANGAR_LOANERS_VISIBILITY_CHANGED_BY_ADMIN,
            HANGAR_ENTITY_TYPE,
            memberId,
            actor)
        .renderParams(params)
        .build();
  }

  /**
   * A catalogue trigger made ship types the member holds concept ships, whose ships it set to
   * {@code PLEDGE} and whose fitted marks it cleared, or flight ready, or gave or took loaners
   * (REQ-HANGAR-030, REQ-HANGAR-036). The {@code markCode} says which lists the notice names: the
   * types' part {@code CONCEPT_SHIP}, {@code FLIGHT_READY} or {@code BOTH} and the loaners' part
   * {@code LOANERS_ADDED}, {@code LOANERS_REMOVED} or {@code LOANERS}, joined by {@code _} when the
   * notice carries both parts.
   *
   * @param memberId the hangar's owner, the single recipient
   * @param conceptShips the names of the member's types now concept ships, in display order
   * @param flightReady the names of the member's types now flight ready, in display order
   * @param loanersAdded the names of the loaner types the member newly holds, in display order
   * @param loanersRemoved the names of the loaner types the member no longer holds, in display
   *     order
   * @param actor who started the trigger
   * @return the event
   * @throws IllegalArgumentException when every list is empty
   */
  @NotNull
  public static NoticeEvent hangarChangedByCatalogue(
      @NotNull UUID memberId,
      @NotNull Collection<String> conceptShips,
      @NotNull Collection<String> flightReady,
      @NotNull Collection<String> loanersAdded,
      @NotNull Collection<String> loanersRemoved,
      @NotNull ActorRef actor) {
    Map<String, String> params = new LinkedHashMap<>();
    params.put("markCode", markCode(conceptShips, flightReady, loanersAdded, loanersRemoved));
    params.put("conceptShips", String.join(NAME_SEPARATOR, conceptShips));
    params.put("flightReady", String.join(NAME_SEPARATOR, flightReady));
    params.put("loanersAdded", String.join(NAME_SEPARATOR, loanersAdded));
    params.put("loanersRemoved", String.join(NAME_SEPARATOR, loanersRemoved));
    return builder(
            NotificationEventType.HANGAR_CHANGED_BY_CATALOGUE, HANGAR_ENTITY_TYPE, memberId, actor)
        .renderParams(params)
        .build();
  }

  /**
   * A reconcile outside the member's own import gave the member loaners of types they own ships of
   * that an import locked and that carry no pledge id, probably loaners an earlier import created
   * as ships (REQ-HANGAR-043).
   *
   * @param memberId the hangar's owner, the single recipient
   * @param loanerTypes the names of those loaner types, in display order
   * @param actor who started the reconcile
   * @return the event
   */
  @NotNull
  public static NoticeEvent possibleFormerLoaners(
      @NotNull UUID memberId, @NotNull Collection<String> loanerTypes, @NotNull ActorRef actor) {
    Map<String, String> params = new LinkedHashMap<>();
    params.put("loanerTypes", String.join(NAME_SEPARATOR, loanerTypes));
    return builder(
            NotificationEventType.HANGAR_POSSIBLE_FORMER_LOANERS,
            HANGAR_ENTITY_TYPE,
            memberId,
            actor)
        .renderParams(params)
        .build();
  }

  /**
   * Ships left a member's hangar without their doing and took loadouts along (REQ-LOADOUT-055). The
   * {@code markCode} picks the singular.
   *
   * @param memberId the hangar's owner, the single recipient
   * @param shipTypes the names of the ships' types, in display order
   * @param loadouts how many loadouts went with them
   * @return the event
   */
  @NotNull
  public static NoticeEvent loadoutsLost(
      @NotNull UUID memberId, @NotNull Collection<String> shipTypes, long loadouts) {
    Map<String, String> params = new LinkedHashMap<>();
    params.put("markCode", loadouts == 1 ? "ONE" : "SEVERAL");
    params.put("ships", String.join(NAME_SEPARATOR, shipTypes));
    params.put("loadouts", Long.toString(loadouts));
    return NoticeEvent.builder()
        .eventType(NotificationEventType.HANGAR_LOADOUTS_LOST)
        .entityType(HANGAR_ENTITY_TYPE)
        .entityId(memberId)
        .contextRecipientUserId(memberId)
        .renderParams(params)
        .build();
  }

  /**
   * Names which lists a catalogue notice carries.
   *
   * @param conceptShips the types now concept ships
   * @param flightReady the types now flight ready
   * @param loanersAdded the loaner types newly held
   * @param loanersRemoved the loaner types no longer held
   * @return the types' part, the loaners' part, or both joined by {@code _}
   * @throws IllegalArgumentException when every list is empty
   */
  @NotNull
  private static String markCode(
      @NotNull Collection<String> conceptShips,
      @NotNull Collection<String> flightReady,
      @NotNull Collection<String> loanersAdded,
      @NotNull Collection<String> loanersRemoved) {
    String types = part(conceptShips, flightReady, "CONCEPT_SHIP", "FLIGHT_READY", "BOTH");
    String loaners =
        part(loanersAdded, loanersRemoved, "LOANERS_ADDED", "LOANERS_REMOVED", "LOANERS");
    if (types == null) {
      if (loaners == null) {
        throw new IllegalArgumentException("A catalogue notice names at least one ship type");
      }
      return loaners;
    }
    return loaners == null ? types : types + "_" + loaners;
  }

  /**
   * Names which of two lists a part of a catalogue notice carries.
   *
   * @param first the first list
   * @param second the second list
   * @param onlyFirst the part's name when only the first list has names
   * @param onlySecond the part's name when only the second list has names
   * @param both the part's name when both have names
   * @return the part's name, or {@code null} when both lists are empty
   */
  private static @Nullable String part(
      @NotNull Collection<String> first,
      @NotNull Collection<String> second,
      @NotNull String onlyFirst,
      @NotNull String onlySecond,
      @NotNull String both) {
    if (first.isEmpty()) {
      return second.isEmpty() ? null : onlySecond;
    }
    return second.isEmpty() ? onlyFirst : both;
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

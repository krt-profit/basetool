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

package de.greluc.krt.profit.basetool.backend.loadout.api.events;

import de.greluc.krt.profit.basetool.backend.notification.api.NotificationEventType;
import de.greluc.krt.profit.basetool.backend.notification.api.events.NoticeEvent;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/**
 * The notices about loadouts (REQ-LOADOUT-047), built from scalars so they can be delivered after
 * the commit. None names a loadout.
 */
public final class LoadoutNotices {

  /** Loose entity-type tag of a member's loadouts; the entity id is the member. */
  public static final String LOADOUTS_ENTITY_TYPE = "LOADOUTS";

  /** Loose entity-type tag of a reported loadout; the entity id is the loadout. */
  public static final String REPORTED_ENTITY_TYPE = "LOADOUT_REPORT";

  /** Loose entity-type tag of a disputed value; the entity id is the ship type. */
  public static final String VALUE_ENTITY_TYPE = "LOADOUT_VALUE";

  private static final String SHIP_TYPE = "shipType";

  private LoadoutNotices() {}

  /**
   * A patch change cleared the active marks of a member's ships.
   *
   * @param memberId the ships' owner, the single recipient
   * @param patchLabel the label of the patch change
   * @param ships how many of their ships lost their mark
   * @return the event
   */
  @NotNull
  public static NoticeEvent activeClearedByPatch(
      @NotNull UUID memberId, @NotNull String patchLabel, long ships) {
    Map<String, String> params = new LinkedHashMap<>();
    params.put("patch", patchLabel);
    params.put("count", Long.toString(ships));
    return NoticeEvent.builder()
        .eventType(NotificationEventType.LOADOUT_ACTIVE_CLEARED_BY_PATCH)
        .entityType(LOADOUTS_ENTITY_TYPE)
        .entityId(memberId)
        .contextRecipientUserId(memberId)
        .renderParams(params)
        .build();
  }

  /**
   * A P4K import made loadouts of a member stale that were not stale before.
   *
   * @param memberId the ships' owner, the single recipient
   * @param ships how many of their ships have such a loadout
   * @param loadouts how many loadouts it made stale
   * @return the event
   */
  @NotNull
  public static NoticeEvent staleAfterImport(@NotNull UUID memberId, long ships, long loadouts) {
    Map<String, String> params = new LinkedHashMap<>();
    params.put("ships", Long.toString(ships));
    params.put("loadouts", Long.toString(loadouts));
    return NoticeEvent.builder()
        .eventType(NotificationEventType.LOADOUT_STALE_AFTER_IMPORT)
        .entityType(LOADOUTS_ENTITY_TYPE)
        .entityId(memberId)
        .contextRecipientUserId(memberId)
        .renderParams(params)
        .build();
  }

  /**
   * An administrator banned a member from sharing by code (REQ-LOADOUT-042).
   *
   * @param memberId the banned member, the single recipient
   * @return the event
   */
  @NotNull
  public static NoticeEvent sharingBanSet(@NotNull UUID memberId) {
    return sharingBan(NotificationEventType.SHARING_BAN_SET, memberId);
  }

  /**
   * An administrator lifted a member's sharing ban (REQ-LOADOUT-042).
   *
   * @param memberId the member, the single recipient
   * @return the event
   */
  @NotNull
  public static NoticeEvent sharingBanLifted(@NotNull UUID memberId) {
    return sharingBan(NotificationEventType.SHARING_BAN_LIFTED, memberId);
  }

  /**
   * A shared loadout got its first open report (REQ-LOADOUT-041). The rule tells the
   * administrators.
   *
   * @param loadoutId the reported loadout
   * @param shipType the name of its ship's type
   * @return the event
   */
  @NotNull
  public static NoticeEvent shareReported(@NotNull UUID loadoutId, @NotNull String shipType) {
    return NoticeEvent.builder()
        .eventType(NotificationEventType.LOADOUT_SHARE_REPORTED)
        .entityType(REPORTED_ENTITY_TYPE)
        .entityId(loadoutId)
        .renderParams(Map.of(SHIP_TYPE, shipType))
        .build();
  }

  /**
   * An administrator ended the share of a member's loadout (REQ-LOADOUT-041).
   *
   * @param memberId the loadout's owner, the single recipient
   * @param shipType the name of the ship's type
   * @return the event
   */
  @NotNull
  public static NoticeEvent shareEndedByAdmin(@NotNull UUID memberId, @NotNull String shipType) {
    return byAdmin(NotificationEventType.LOADOUT_SHARE_ENDED_BY_ADMIN, memberId, shipType);
  }

  /**
   * An administrator deleted a loadout of a member (REQ-LOADOUT-036).
   *
   * @param memberId the loadout's owner, the single recipient
   * @param shipType the name of the ship's type
   * @return the event
   */
  @NotNull
  public static NoticeEvent deletedByAdmin(@NotNull UUID memberId, @NotNull String shipType) {
    return byAdmin(NotificationEventType.LOADOUT_DELETED_BY_ADMIN, memberId, shipType);
  }

  /**
   * Three members reported the same value of the calculator (REQ-LCALC-011). The rule tells the
   * administrators.
   *
   * @param shipTypeId the ship type
   * @param shipType its name
   * @return the event
   */
  @NotNull
  public static NoticeEvent valueDisputed(@NotNull UUID shipTypeId, @NotNull String shipType) {
    return NoticeEvent.builder()
        .eventType(NotificationEventType.LOADOUT_VALUE_DISPUTED)
        .entityType(VALUE_ENTITY_TYPE)
        .entityId(shipTypeId)
        .renderParams(Map.of(SHIP_TYPE, shipType))
        .build();
  }

  @NotNull
  private static NoticeEvent byAdmin(
      @NotNull NotificationEventType eventType, @NotNull UUID memberId, @NotNull String shipType) {
    return NoticeEvent.builder()
        .eventType(eventType)
        .entityType(LOADOUTS_ENTITY_TYPE)
        .entityId(memberId)
        .contextRecipientUserId(memberId)
        .renderParams(Map.of(SHIP_TYPE, shipType))
        .build();
  }

  @NotNull
  private static NoticeEvent sharingBan(
      @NotNull NotificationEventType eventType, @NotNull UUID memberId) {
    return NoticeEvent.builder()
        .eventType(eventType)
        .entityType(LOADOUTS_ENTITY_TYPE)
        .entityId(memberId)
        .contextRecipientUserId(memberId)
        .renderParams(Map.of())
        .build();
  }
}

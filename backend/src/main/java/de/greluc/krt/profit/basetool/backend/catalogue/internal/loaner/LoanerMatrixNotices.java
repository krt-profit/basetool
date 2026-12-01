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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.loaner;

import de.greluc.krt.profit.basetool.backend.notification.api.NotificationEventType;
import de.greluc.krt.profit.basetool.backend.notification.api.NotificationType;
import de.greluc.krt.profit.basetool.backend.notification.api.events.ActorRef;
import de.greluc.krt.profit.basetool.backend.notification.api.events.NoticeEvent;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The notices of a waiting loaner matrix revision (REQ-HANGAR-033), built from scalars so they can
 * be delivered after the commit. Every one carries the fixed {@link #ENTITY_ID}, so a newer waiting
 * notice and an applied revision supersede the one before, whichever revision it named.
 */
final class LoanerMatrixNotices {

  /** Loose entity-type tag of the loaner matrix notices. */
  static final String ENTITY_TYPE = "LOANER_MATRIX";

  /** The fixed entity id of every loaner matrix notice. */
  static final UUID ENTITY_ID = new UUID(0L, 1L);

  private LoanerMatrixNotices() {}

  /**
   * A revision started waiting for text confirmations or for an administrator past the half-rows
   * threshold.
   *
   * @param stamp the revision's "Last Updated" line, or {@code null} when it has none
   * @param reason why it waits, the coded {@code reasonCode}
   * @param openTexts how many of its texts are open
   * @param actorSub who started the trigger, or {@code null} for the system
   * @return the event
   */
  @NotNull
  static NoticeEvent waiting(
      @Nullable String stamp,
      @NotNull LoanerWaitingReason reason,
      int openTexts,
      @Nullable UUID actorSub) {
    Map<String, String> params = new LinkedHashMap<>();
    params.put("reasonCode", reason.name());
    params.put("revision", Objects.requireNonNullElse(stamp, ActorRef.UNKNOWN_NAME));
    params.put("open", Integer.toString(openTexts));
    return NoticeEvent.builder()
        .eventType(NotificationEventType.LOANER_MATRIX_REVISION_WAITING)
        .actorSub(actorSub)
        .entityType(ENTITY_TYPE)
        .entityId(ENTITY_ID)
        .renderParams(params)
        .resolvesNotificationTypes(Set.of(NotificationType.LOANER_MATRIX_REVISION_WAITING))
        .build();
  }

  /**
   * A revision was applied; the waiting notice goes.
   *
   * @param actorSub who applied it, or {@code null} for the system
   * @return the event, which creates no notification
   */
  @NotNull
  static NoticeEvent applied(@Nullable UUID actorSub) {
    return NoticeEvent.builder()
        .eventType(NotificationEventType.LOANER_MATRIX_REVISION_APPLIED)
        .actorSub(actorSub)
        .entityType(ENTITY_TYPE)
        .entityId(ENTITY_ID)
        .resolvesNotificationTypes(Set.of(NotificationType.LOANER_MATRIX_REVISION_WAITING))
        .build();
  }
}

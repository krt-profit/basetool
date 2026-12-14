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

package de.greluc.krt.profit.basetool.backend.orgunit.api;

import de.greluc.krt.profit.basetool.backend.orgunit.api.events.OrgUnitMembershipChangedEvent;
import jakarta.persistence.PostPersist;
import jakarta.persistence.PostRemove;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

/**
 * Publishes an {@link OrgUnitMembershipChangedEvent} for every membership row inserted or deleted,
 * whatever wrote it (REQ-ORG-033). Hibernate takes the listener from the Spring context and calls
 * it inside the flush of the writing transaction; an update of a row's flags or rank keeps the
 * member in the unit and announces nothing.
 */
@Component
@RequiredArgsConstructor
public class OrgUnitMembershipListener {

  private final ApplicationEventPublisher eventPublisher;

  /**
   * Announces a membership granted or ended.
   *
   * @param membership the row just inserted or deleted
   */
  @PostPersist
  @PostRemove
  void joinedOrLeft(@NotNull OrgUnitMembership membership) {
    OrgUnitMembershipId id = membership.getId();
    eventPublisher.publishEvent(
        new OrgUnitMembershipChangedEvent(id.getUserId(), id.getOrgUnitId()));
  }
}

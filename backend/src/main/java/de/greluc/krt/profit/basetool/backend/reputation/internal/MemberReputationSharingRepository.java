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

package de.greluc.krt.profit.basetool.backend.reputation.internal;

import java.util.Set;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

/** Spring Data repository of {@link MemberReputationSharing}, keyed by the member's id. */
public interface MemberReputationSharingRepository
    extends JpaRepository<MemberReputationSharing, UUID> {

  /**
   * Returns the ids of every member who shows their standings to every org unit (REQ-REP-008).
   *
   * @return the member ids; never {@code null}, possibly empty
   */
  @Query("SELECT s.id FROM MemberReputationSharing s WHERE s.shareGlobally = true")
  Set<UUID> findIdsSharingGlobally();

  /**
   * Counts the members who show their standings to every org unit, for the business gauge.
   *
   * @return the number of members sharing
   */
  long countByShareGloballyTrue();
}

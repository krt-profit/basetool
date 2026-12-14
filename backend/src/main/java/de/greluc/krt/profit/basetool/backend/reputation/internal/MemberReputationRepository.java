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

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

/** Spring Data repository for the standings members record (REQ-REP-002). */
@Repository
public interface MemberReputationRepository extends JpaRepository<MemberReputation, UUID> {

  /**
   * Lists a member's standings.
   *
   * @param userId the member's {@code app_user.id}
   * @return every standing the member recorded, in no particular order
   */
  List<MemberReputation> findByUserId(UUID userId);

  /**
   * Finds a member's standing in one scope of one faction.
   *
   * @param userId the member's {@code app_user.id}
   * @param factionReputationId the faction's {@code faction_reputation.id}
   * @param scopeId the scope's {@code reputation_scope.id}
   * @return the standing, or empty when the member recorded none there
   */
  Optional<MemberReputation> findByUserIdAndFactionReputationIdAndScopeId(
      UUID userId, UUID factionReputationId, UUID scopeId);
}

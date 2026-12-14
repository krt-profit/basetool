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

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

/** Spring Data repository for the standings members record (REQ-REP-002). */
@Repository
public interface MemberReputationRepository extends JpaRepository<MemberReputation, UUID> {

  /** The select of a standing as its four ids, a {@link MemberReputationHolding}. */
  String HOLDING_SELECT =
      "select new de.greluc.krt.profit.basetool.backend.reputation.internal"
          + ".MemberReputationHolding(m.userId, m.factionReputationId, m.scopeId, m.standingId)";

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

  /**
   * Lists the standings of the given members as bare ids, without loading the entities.
   *
   * @param userIds the members' {@code app_user.id}s
   * @return every standing the members recorded, in no particular order
   */
  @Query(HOLDING_SELECT + " from MemberReputation m where m.userId in :userIds")
  List<MemberReputationHolding> findHoldingsByUserIdIn(@Param("userIds") Collection<UUID> userIds);

  /**
   * Lists every member's standings as bare ids, without loading the entities.
   *
   * @return every recorded standing, in no particular order
   */
  @Query(HOLDING_SELECT + " from MemberReputation m")
  List<MemberReputationHolding> findAllHoldings();
}

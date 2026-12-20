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

package de.greluc.krt.profit.basetool.backend.catalogue.internal;

import de.greluc.krt.profit.basetool.backend.kernel.UuidArrayLiteral;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

/**
 * Spring Data repository for the P4K faction reputations (REQ-P4K-089, REQ-P4K-110). The UEX
 * faction link is mapped read only on {@link FactionReputation}, so only {@link
 * #autoLinkUexFactions} and {@link #manualLinkUexFaction} write it.
 */
@Repository
public interface FactionReputationRepository extends JpaRepository<FactionReputation, UUID> {

  /**
   * Writes an APPLY's UEX faction links of many faction reputations in one statement, leaving every
   * faction reputation an admin linked.
   *
   * @param ids the faction reputations, a {@code uuid[]} literal ({@link UuidArrayLiteral})
   * @param uexFactionIds the linked UEX faction of each in the same order, a {@code NULL} unlinking
   * @return the rows written; a manual link is not among them
   */
  @Modifying(flushAutomatically = true)
  @Query(
      value =
          """
          UPDATE faction_reputation f SET uex_faction_id = v.uex_faction_id
          FROM unnest(CAST(:ids AS UUID[]), CAST(:uexFactionIds AS UUID[]))
               AS v(id, uex_faction_id)
          WHERE f.id = v.id AND f.uex_faction_link_manual = FALSE
          """,
      nativeQuery = true)
  int autoLinkUexFactions(@Param("ids") String ids, @Param("uexFactionIds") String uexFactionIds);

  /**
   * Writes an admin's UEX faction link of a faction reputation when it still holds the link the
   * admin saw.
   *
   * @param id the faction reputation
   * @param uexFactionId the new link, or {@code null}
   * @param manual whether the link is the admin's ({@code false} hands it back to the import)
   * @param expectedUexFactionId the link the admin saw, or {@code null}
   * @param expectedManual the manual flag the admin saw
   * @return {@code 1} when the faction reputation held that link and was written, else {@code 0}
   */
  @Modifying(flushAutomatically = true)
  @Query(
      value =
          """
          UPDATE faction_reputation
          SET uex_faction_id = CAST(:uexFactionId AS UUID), uex_faction_link_manual = :manual
          WHERE id = :id AND uex_faction_link_manual = :expectedManual
            AND uex_faction_id IS NOT DISTINCT FROM CAST(:expectedUexFactionId AS UUID)
          """,
      nativeQuery = true)
  int manualLinkUexFaction(
      @Param("id") UUID id,
      @Param("uexFactionId") @Nullable UUID uexFactionId,
      @Param("manual") boolean manual,
      @Param("expectedUexFactionId") @Nullable UUID expectedUexFactionId,
      @Param("expectedManual") boolean expectedManual);

  /**
   * Pages the faction reputations for the admin list, filtered by a fragment of the English name or
   * the class name and by the link state, each filter skipped when {@code null} or {@code false}.
   *
   * @param pattern a lower-case {@code LIKE} pattern with escaped wildcards, or {@code null}
   * @param unlinkedOnly whether only faction reputations without a UEX faction are listed
   * @param pageable the page and its sort
   * @return the page of faction reputations
   */
  @Query(
      value =
          """
          SELECT f FROM FactionReputation f
          WHERE (cast(:pattern as string) IS NULL
                 OR LOWER(f.name) LIKE cast(:pattern as string) ESCAPE '\\'
                 OR LOWER(f.className) LIKE cast(:pattern as string) ESCAPE '\\')
            AND (:unlinkedOnly = false OR f.uexFactionId IS NULL)
          """,
      countQuery =
          """
          SELECT COUNT(f) FROM FactionReputation f
          WHERE (cast(:pattern as string) IS NULL
                 OR LOWER(f.name) LIKE cast(:pattern as string) ESCAPE '\\'
                 OR LOWER(f.className) LIKE cast(:pattern as string) ESCAPE '\\')
            AND (:unlinkedOnly = false OR f.uexFactionId IS NULL)
          """)
  Page<FactionReputation> search(
      @Param("pattern") @Nullable String pattern,
      @Param("unlinkedOnly") boolean unlinkedOnly,
      Pageable pageable);
}

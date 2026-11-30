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

import de.greluc.krt.profit.basetool.backend.catalogue.api.ConceptShipJpql;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Persists the administrators' loaner pair overrides (REQ-HANGAR-038). */
interface LoanerPairOverrideRepository extends JpaRepository<LoanerPairOverride, UUID> {

  /**
   * Reads the override of one pair.
   *
   * @param shipTypeId the granting type
   * @param loanerTypeId the loaner type
   * @return the override, empty while the pair was never set
   */
  Optional<LoanerPairOverride> findByShipTypeIdAndLoanerTypeId(UUID shipTypeId, UUID loanerTypeId);

  /**
   * Reads the overrides that overrule the article.
   *
   * @param settings the settings asked for
   * @return the overrides with one of them
   */
  List<LoanerPairOverride> findBySettingIn(Collection<LoanerPairSetting> settings);

  /**
   * Reads the overrides that name a ship type on either side.
   *
   * @param shipTypeId the ship type
   * @return the overrides naming it, ordered by id
   */
  @Query(
      "SELECT o FROM LoanerPairOverride o WHERE o.shipTypeId = :id OR o.loanerTypeId = :id"
          + " ORDER BY o.id")
  List<LoanerPairOverride> findNaming(@Param("id") UUID shipTypeId);

  /**
   * Tells which of the given ship types an override names on either side.
   *
   * @param shipTypeIds the ship types asked about
   * @return the named ones among them
   */
  @Query(
      value =
          "SELECT ship_type_id FROM loaner_pair_override WHERE ship_type_id IN (:ids)"
              + " UNION SELECT loaner_type_id FROM loaner_pair_override"
              + " WHERE loaner_type_id IN (:ids)",
      nativeQuery = true)
  Set<UUID> findNamedShipTypes(@Param("ids") Collection<UUID> shipTypeIds);

  /**
   * Lists the concept ships, every one of which the tab „Paare" lists as a granting type.
   *
   * @return the ids of every concept ship type
   */
  @Query("SELECT s.id FROM ShipType s WHERE s.id IN" + ConceptShipJpql.CONCEPT_SHIP_TYPE_IDS)
  List<UUID> findConceptShipIds();

  /**
   * Reads the overrides that overrule the article, the effective pairs' administrators' share.
   *
   * @return the overrides set to grant or not to grant
   */
  default @NotNull LoanerPairOverrideSet active() {
    return LoanerPairOverrideSet.of(
        findBySettingIn(List.of(LoanerPairSetting.GRANT, LoanerPairSetting.DO_NOT_GRANT)));
  }
}

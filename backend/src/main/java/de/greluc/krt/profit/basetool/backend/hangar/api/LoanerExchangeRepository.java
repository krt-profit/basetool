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

package de.greluc.krt.profit.basetool.backend.hangar.api;

import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnit;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/**
 * A member's loaners as the exchange's loaner feed reads them (REQ-XCH-058): each with its type,
 * location, org unit, granting types and hide mark, in one query per page, hidden loaners included.
 */
public interface LoanerExchangeRepository extends Repository<Ship, UUID> {

  /** The hide mark of the loaner aliased {@code s} as a selected value, closing the row. */
  String HIDDEN_SELECTED =
      " CASE WHEN" + ShipRepository.HIDDEN_LOANER + "THEN TRUE ELSE FALSE END) ";

  /** The loaners of the member {@code :member}, with their type, place and unit joined. */
  String LOANERS_OF_MEMBER =
      """
      FROM Ship s JOIN s.shipType t LEFT JOIN s.location l
      LEFT JOIN l.city c LEFT JOIN l.spaceStation st LEFT JOIN s.owningOrgUnit o
      WHERE s.owner.id = :member
      AND s.origin = de.greluc.krt.profit.basetool.backend.hangar.api.ShipOrigin.LOANER
      """;

  /** A member's loaners with their type, location, org unit and hide mark. */
  String EXCHANGE_LOANERS =
      """
      SELECT new
      de.greluc.krt.profit.basetool.backend.hangar.api.LoanerExchangeRepository$ExchangeLoanerRow(
      s.id, s.version, t.id, t.name, l.id, l.name, c.idCity, st.idSpaceStation, s.fitted, o,
      s.owningOrgUnitVersion, s.loanerGrantingTypes,
      """
          + HIDDEN_SELECTED
          + LOANERS_OF_MEMBER;

  /**
   * Returns one snapshot page of a member's loaners, ordered by id.
   *
   * @param member the member whose loaners are listed
   * @param after the last loaner delivered, or the zero id for the first page
   * @param page the page size
   * @return the loaners
   */
  @Query(EXCHANGE_LOANERS + " AND s.id > :after ORDER BY s.id")
  List<ExchangeLoanerRow> findExchangeLoaners(
      @Param("member") UUID member, @Param("after") UUID after, Pageable page);

  /**
   * Returns the member's loaners with the given ids, as they are now.
   *
   * @param member the member whose loaners are read
   * @param ids the loaner ids
   * @return the loaners the member still holds
   */
  @Query(EXCHANGE_LOANERS + " AND s.id IN :ids")
  List<ExchangeLoanerRow> findExchangeLoanersByIds(
      @Param("member") UUID member, @Param("ids") Collection<UUID> ids);

  /**
   * One of a member's loaners as the exchange reads it.
   *
   * @param id the loaner row's id
   * @param version the row's optimistic-lock version, or {@code null} before its first write
   * @param shipTypeId the loaner type's id
   * @param shipTypeName the loaner type's name
   * @param locationId the location's id, or {@code null} when the loaner has none
   * @param locationName the location's name, or {@code null} when the loaner has none
   * @param uexCityId the UEX id of the location's city, or {@code null}
   * @param uexSpaceStationId the UEX id of the location's space station, or {@code null}
   * @param fitted whether the loaner is fitted
   * @param orgUnit the org unit the loaner belongs to, or {@code null} when it has none
   * @param orgUnitVersion the optimistic counter of the loaner's org unit (ADR-0258)
   * @param grantingTypeIds the types of the member's own ships that grant it, as the reconciler
   *     last computed them
   * @param hidden whether a hide mark of the member names the loaner's type (REQ-HANGAR-044)
   */
  record ExchangeLoanerRow(
      @NotNull UUID id,
      @Nullable Long version,
      @NotNull UUID shipTypeId,
      @NotNull String shipTypeName,
      @Nullable UUID locationId,
      @Nullable String locationName,
      @Nullable Integer uexCityId,
      @Nullable Integer uexSpaceStationId,
      boolean fitted,
      @Nullable OrgUnit orgUnit,
      long orgUnitVersion,
      @Nullable List<UUID> grantingTypeIds,
      boolean hidden) {}
}

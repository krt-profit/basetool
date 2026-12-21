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

import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

/**
 * Reads the contracts, contract scenarios and the GUIDs they link for the catalogue exchange's
 * snapshot; a contract's lists load in batches ({@code @BatchSize}).
 */
interface CatalogueContractFactsRepository extends Repository<GameContract, UUID> {

  /**
   * Reads every contract and sub contract.
   *
   * @return the contracts
   */
  @NotNull
  @Query("SELECT c FROM GameContract c")
  List<GameContract> findAllContracts();

  /**
   * Reads every contract scenario with its tiers.
   *
   * @return the scenarios
   */
  @NotNull
  @Query("SELECT DISTINCT s FROM GameContractScenario s LEFT JOIN FETCH s.tiers")
  List<GameContractScenario> findAllScenariosWithTiers();

  /**
   * Reads the GUID and id of every faction reputation.
   *
   * @return the pairs
   */
  @NotNull
  @Query(
      "SELECT new de.greluc.krt.profit.basetool.backend.catalogue.internal.CatalogueGuidId("
          + "f.p4kUuid, f.id) FROM FactionReputation f")
  List<CatalogueGuidId> findAllFactionGuids();

  /**
   * Reads the GUID and id of every blueprint pool.
   *
   * @return the pairs
   */
  @NotNull
  @Query(
      "SELECT new de.greluc.krt.profit.basetool.backend.catalogue.internal.CatalogueGuidId("
          + "p.p4kUuid, p.id) FROM BlueprintPool p")
  List<CatalogueGuidId> findAllPoolGuids();
}

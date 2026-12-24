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

package de.greluc.krt.profit.basetool.frontend.catalogue.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import de.greluc.krt.profit.basetool.frontend.kernel.model.BackendEnumAsString;
import de.greluc.krt.profit.basetool.frontend.kernel.model.DtoMirror;
import java.util.List;

/**
 * Frontend mirror of the backend {@code P4kImportResultDto}, shared by a P4K import preview and
 * apply and rendered as the Build line and a per-kind count table; unknown fields are ignored.
 *
 * @param dryRun {@code true} for a preview (nothing written), {@code false} for an applied import
 * @param createItemsAndShips whether the run created unmatched playable items and ships
 * @param build the Build the catalogue was exported from, or {@code null} when the result has none
 * @param manufacturers per-kind tallies for manufacturers
 * @param items per-kind tallies for items
 * @param ships per-kind tallies for ships
 * @param commodities per-kind tallies for commodities
 * @param blueprints per-kind tallies for blueprints
 * @param starmapObjects per-kind tallies for starmap objects, whose {@code unmatched} and {@code
 *     review} count the UEX location rows left unlinked, or {@code null} in a result stored before
 *     the starmap was imported
 * @param shops per-kind tallies for shops, whose {@code unmatched} and {@code review} count the
 *     shops left without a UEX terminal, or {@code null} in a result stored before shops were
 *     imported
 * @param resourceGroups per-kind tallies for the commodity categories, or {@code null} in a result
 *     stored before they were imported
 * @param blueprintCategories per-kind tallies for the blueprint categories, or {@code null} in a
 *     result stored before they were imported
 * @param shipPledges per-kind tallies for the entries of the pledge dataset (REQ-P4K-087), or
 *     {@code null} in a result stored before the dataset was read
 * @param reputationStandings per-kind tallies for the reputation standings (REQ-P4K-089), or {@code
 *     null} in a result stored before reputation was imported
 * @param reputationScopes per-kind tallies for the reputation scopes, or {@code null} in a result
 *     stored before reputation was imported
 * @param reputationContexts per-kind tallies for the reputation contexts, or {@code null} in a
 *     result stored before reputation was imported
 * @param factionReputations per-kind tallies for the faction reputations, or {@code null} in a
 *     result stored before reputation was imported
 * @param reputationPerkLists per-kind tallies for the perk lists (REQ-P4K-090), or {@code null} in
 *     a result stored before perk lists were imported
 * @param gameFactions per-kind tallies for the factions (REQ-P4K-090), or {@code null} in a result
 *     stored before factions were imported
 * @param blueprintPools per-kind tallies for the blueprint pools (REQ-P4K-106), or {@code null} in
 *     a result stored before blueprint pools were imported
 * @param contracts per-kind tallies for the contracts (REQ-P4K-109), or {@code null} in a result
 *     stored before contracts were imported
 * @param contractScenarios per-kind tallies for the contract scenarios (REQ-P4K-109), or {@code
 *     null} in a result stored before contract scenarios were imported
 * @param resourceTypes per-kind tallies for the resource types (REQ-P4K-113), or {@code null} in a
 *     result stored before resource types were imported
 * @param cargoLoadingRules per-kind tallies for the cargo loading records (REQ-P4K-120), or {@code
 *     null} in a result stored without them
 * @param ingredientsResolved number of blueprint ingredient links repaired
 * @param runId id of the recorded import run, or {@code null} for a preview
 * @param sweeps what the sweep did per kind, or {@code null} in a result stored before the sweep
 *     existed
 * @param massGuardPercent the share of a kind's known rows above which the sweep holds the kind
 *     back, or {@code null} when the result names none
 * @param standingHolds what the mass guard holds back since an earlier run and the run leaves
 *     standing, or {@code null} in a result stored without them
 * @param basedOnRunId the newest applied run when the run was computed, or {@code null}
 * @param massGuardIgnored why the ticked mass-guard box did not count, or not everywhere, or {@code
 *     null}
 */
@JsonIgnoreProperties(ignoreUnknown = true)
@DtoMirror
public record P4kImportResultDto(
    boolean dryRun,
    boolean createItemsAndShips,
    Build build,
    Counts manufacturers,
    Counts items,
    Counts ships,
    Counts commodities,
    Counts blueprints,
    Counts starmapObjects,
    Counts shops,
    Counts resourceGroups,
    Counts blueprintCategories,
    Counts shipPledges,
    Counts reputationStandings,
    Counts reputationScopes,
    Counts reputationContexts,
    Counts factionReputations,
    Counts reputationPerkLists,
    Counts gameFactions,
    Counts blueprintPools,
    Counts contracts,
    Counts contractScenarios,
    Counts resourceTypes,
    Counts cargoLoadingRules,
    long ingredientsResolved,
    String runId,
    List<Sweep> sweeps,
    Integer massGuardPercent,
    List<Hold> standingHolds,
    String basedOnRunId,
    @BackendEnumAsString String massGuardIgnored) {

  /**
   * What the mass guard still holds back since an earlier run (REQ-P4K-012).
   *
   * @param kind the kind
   * @param dataset the name of the table, or {@code null} for the kind itself
   * @param known the rows there were before the held run
   */
  @JsonIgnoreProperties(ignoreUnknown = true)
  public record Hold(@BackendEnumAsString String kind, String dataset, long known) {}

  /**
   * What the sweep did, or in a preview would do, with one kind (REQ-P4K-011, REQ-P4K-012) or with
   * one table of item values (REQ-P4K-119).
   *
   * @param kind the kind
   * @param dataset the completeness key of the table, or {@code null} for the kind itself
   * @param outcome {@code SWEPT} or why the sweep was skipped, or {@code null}
   * @param known the kind's P4K-known rows, the base of the mass guard
   * @param toStamp the rows the sweep stamps, or would have stamped
   * @param vanished the rows the sweep stamped; in a preview the rows it would stamp
   * @param reappeared stamped rows the run matched again
   * @param stored the rows stored when the run started, when {@code known} counts only those there
   *     were before a run whose removal the mass guard still held back; else {@code null}
   */
  @JsonIgnoreProperties(ignoreUnknown = true)
  public record Sweep(
      @BackendEnumAsString String kind,
      String dataset,
      @BackendEnumAsString String outcome,
      long known,
      long toStamp,
      long vanished,
      long reappeared,
      Long stored) {}

  /**
   * The Build of the imported catalogue and the patch version derived from it.
   *
   * @param channel the Channel, always {@code LIVE}
   * @param branch the build branch, e.g. {@code sc-alpha-4.10.2}
   * @param version the build version, for display only
   * @param changeNumber the Perforce change number as decimal text
   * @param patchVersion the patch version, or {@code null} when it is unknown
   * @param patchVersionOrigin {@code PUBLIC_PATCH}, {@code BRANCH_LOWER_BOUND}, or {@code null}
   *     when the version is unknown
   */
  @JsonIgnoreProperties(ignoreUnknown = true)
  public record Build(
      String channel,
      String branch,
      String version,
      String changeNumber,
      String patchVersion,
      @BackendEnumAsString String patchVersionOrigin) {}

  /**
   * Per-kind tallies of one catalogue kind.
   *
   * @param completeness {@code COMPLETE} or {@code PARTIAL} as the catalogue states it, or {@code
   *     null}
   * @param matched records resolved to an existing row
   * @param enriched matched rows whose fields were updated from the catalogue
   * @param identityMismatches matched rows whose Wiki UUID differs from the P4K GUID
   * @param created rows created from the catalogue (preview: the would-be count with the box
   *     ticked)
   * @param unmatched records with no row that were not created
   * @param review review cases the run found
   * @param unknownValues closed-set values the import did not know and read as {@code null}
   */
  @JsonIgnoreProperties(ignoreUnknown = true)
  public record Counts(
      @BackendEnumAsString String completeness,
      long matched,
      long enriched,
      long identityMismatches,
      long created,
      long unmatched,
      long review,
      long unknownValues) {}
}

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

import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;

/**
 * The outcome of a P4K preview or APPLY, stored on its job. A preview counts as if "create new
 * items and ships" were ticked, so its {@code created} is the would-be count (REQ-P4K-009).
 *
 * @param dryRun {@code true} for a preview, which writes nothing
 * @param createItemsAndShips whether unmatched playable items and ships are (or would be) created
 * @param build the catalogue's Build
 * @param manufacturers the manufacturer counts
 * @param items the item counts
 * @param ships the ship counts
 * @param commodities the commodity counts
 * @param blueprints the blueprint counts
 * @param starmapObjects the starmap object counts; {@code unmatched} and {@code review} count the
 *     UEX location rows left unlinked (REQ-P4K-035); {@code null} in a result stored before the
 *     starmap was imported
 * @param shops the shop counts; {@code unmatched} and {@code review} count the shops left without a
 *     UEX terminal (REQ-P4K-043); {@code null} in a result stored before shops were imported
 * @param resourceGroups the resource-group counts
 * @param blueprintCategories the blueprint-category counts; {@code null} in a result stored before
 *     the categories were imported
 * @param shipPledges the pledge-dataset counts (REQ-P4K-087); {@code null} in a result stored
 *     before the dataset was read
 * @param reputationStandings the reputation-standing counts (REQ-P4K-089); {@code null} in a result
 *     stored before reputation was imported
 * @param reputationScopes the reputation-scope counts; {@code null} in a result stored before
 *     reputation was imported
 * @param reputationContexts the reputation-context counts; {@code null} in a result stored before
 *     reputation was imported
 * @param factionReputations the faction-reputation counts; {@code null} in a result stored before
 *     reputation was imported
 * @param reputationPerkLists the perk-list counts (REQ-P4K-090); {@code null} in a result stored
 *     before perk lists were imported
 * @param gameFactions the faction counts (REQ-P4K-090); {@code null} in a result stored before
 *     factions were imported
 * @param blueprintPools the blueprint-pool counts (REQ-P4K-106); {@code null} in a result stored
 *     before blueprint pools were imported
 * @param contracts the contract counts (REQ-P4K-109); {@code null} in a result stored before
 *     contracts were imported
 * @param contractScenarios the contract-scenario counts (REQ-P4K-109); {@code null} in a result
 *     stored before contract scenarios were imported
 * @param resourceTypes the resource-type counts (REQ-P4K-113); {@code null} in a result stored
 *     before resource types were imported
 * @param cargoLoadingRules the cargo-loading-record counts (REQ-P4K-120); {@code null} in a result
 *     stored without them
 * @param ingredientsResolved blueprint ingredient lines whose material or item the run resolved:
 *     the lines of the recipes the P4K delivers, and the newly linked lines of a recipe the Wiki
 *     wrote
 * @param runId the {@code p4k_import_run} of an APPLY, {@code null} for a preview
 * @param sweeps the sweep result per kind (REQ-P4K-011, REQ-P4K-012), in the order of the kinds,
 *     then the one per table of item values (REQ-P4K-119); {@code null} in a result stored before
 *     the sweep existed
 * @param massGuardPercent the share of a kind's live P4K-known rows above which the sweep holds the
 *     kind back unless the admin overrides it ({@link P4kMassGuard#PERCENT}, REQ-P4K-012); {@code
 *     null} in a result that names none
 * @param standingHolds what the mass guard holds back since an earlier run and this one leaves
 *     standing, so the admin's box would end it (REQ-P4K-012); {@code null} in a result stored
 *     without them
 * @param basedOnRunId the newest applied run when this one was computed, {@code null} before the
 *     first run and in a result stored without it; a preview whose run is no longer the newest is
 *     outdated (REQ-P4K-012)
 * @param massGuardIgnored why the ticked mass-guard box did not count, or not everywhere, {@code
 *     null} when it counted or was not ticked
 */
public record P4kImportResultDto(
    boolean dryRun,
    boolean createItemsAndShips,
    @Nullable Build build,
    Counts manufacturers,
    Counts items,
    Counts ships,
    Counts commodities,
    Counts blueprints,
    @Nullable Counts starmapObjects,
    @Nullable Counts shops,
    Counts resourceGroups,
    @Nullable Counts blueprintCategories,
    @Nullable Counts shipPledges,
    @Nullable Counts reputationStandings,
    @Nullable Counts reputationScopes,
    @Nullable Counts reputationContexts,
    @Nullable Counts factionReputations,
    @Nullable Counts reputationPerkLists,
    @Nullable Counts gameFactions,
    @Nullable Counts blueprintPools,
    @Nullable Counts contracts,
    @Nullable Counts contractScenarios,
    @Nullable Counts resourceTypes,
    @Nullable Counts cargoLoadingRules,
    int ingredientsResolved,
    @Nullable UUID runId,
    @Nullable List<Sweep> sweeps,
    @Nullable Integer massGuardPercent,
    @Nullable List<Hold> standingHolds,
    @Nullable UUID basedOnRunId,
    @Nullable P4kMassGuardIgnored massGuardIgnored) {

  /**
   * What the mass guard still holds back since an earlier run (REQ-P4K-012).
   *
   * @param kind the kind
   * @param dataset the name of the table in the report, {@code null} for the kind itself
   * @param known the rows there were before the held run, the base of the mass guard
   */
  public record Hold(P4kKind kind, @Nullable String dataset, int known) {}

  /**
   * What the sweep did, or in a preview would do, with one kind (REQ-P4K-011, REQ-P4K-012) or with
   * one table of item values, whose rows it removes instead of stamping them (REQ-P4K-119).
   *
   * @param kind the kind
   * @param dataset the completeness key of the table, {@code null} for the kind itself
   * @param outcome whether it swept or why it skipped
   * @param known the kind's live P4K-known rows, those no sweep stamped yet, or the table's rows,
   *     the base of the mass guard
   * @param toStamp the rows the sweep stamps, or would have stamped
   * @param vanished the rows the sweep stamped; in a preview the rows it would stamp
   * @param reappeared stamped rows the run matched again
   * @param stored the rows stored when the run started, while {@code known} counts only those there
   *     were before a run whose removal the mass guard still held back; else {@code null}
   */
  public record Sweep(
      P4kKind kind,
      @Nullable String dataset,
      @Nullable P4kSweepOutcome outcome,
      int known,
      int toStamp,
      int vanished,
      int reappeared,
      @Nullable Integer stored) {}

  /**
   * The Build of the catalogue and the patch version derived from it (REQ-P4K-005).
   *
   * @param channel the Channel, always {@code LIVE}
   * @param branch the build branch
   * @param version the build version, for display only
   * @param changeNumber the change number as the catalogue writes it
   * @param patchVersion the patch version, or {@code null} when it is unknown
   * @param patchVersionOrigin {@code PUBLIC_PATCH} or {@code BRANCH_LOWER_BOUND}, {@code null}
   *     exactly when the version is unknown
   */
  public record Build(
      String channel,
      String branch,
      String version,
      String changeNumber,
      @Nullable String patchVersion,
      @Nullable P4kPatchVersionOrigin patchVersionOrigin) {}

  /**
   * The tally of one kind. A record held for review because of a GUID conflict or an earlier
   * seeding is neither matched nor unmatched.
   *
   * @param completeness whether the catalogue listed the kind completely
   * @param matched records matched to a row and stamped
   * @param enriched matched rows on which at least one field was written
   * @param identityMismatches matched rows whose SC Wiki UUID differs from the P4K GUID
   * @param created rows created, or in a preview creatable
   * @param unmatched records neither matched nor created, each an {@code UNMATCHED} report row
   * @param review review cases the run found
   * @param unknownValues closed-set values the import does not know, read as {@code null}
   */
  public record Counts(
      @Nullable P4kCompleteness completeness,
      int matched,
      int enriched,
      int identityMismatches,
      int created,
      int unmatched,
      int review,
      int unknownValues) {}
}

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

import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kFactionReputationDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kLocalisedText;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kReputationCatalogue;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kReputationContextDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kReputationScopeDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kReputationStandingDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kStandingRule;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Component;

/**
 * Imports the catalogue's reputation records (REQ-P4K-089, REQ-P4K-090): the standings, then the
 * scopes with their ladders, the contexts with their scopes, the perk lists, the faction
 * reputations with their context, allies, enemies, thresholds, earned scopes and perk lists, the
 * factions, and last the faction reputations' UEX faction links (REQ-P4K-110). Each kind is matched
 * by the P4K GUID or added, the P4K's columns are mirrored onto it, and a link to a record the
 * catalogue does not list is left out.
 */
@Component
@RequiredArgsConstructor
public class P4kReputationReconciler {

  /** The report column of the Record's own name. */
  private static final String RECORD_NAME = "record_name";

  private final ReputationStandingRepository standingRepository;
  private final ReputationScopeRepository scopeRepository;
  private final ReputationContextRepository contextRepository;
  private final FactionReputationRepository factionRepository;
  private final P4kPerkListReconciler perkListReconciler;
  private final P4kGameFactionReconciler gameFactionReconciler;
  private final P4kFactionLinker factionLinker;

  /**
   * Reconciles every reputation record, each kind after the kinds it links to.
   *
   * @param catalogue the catalogue's reputation records
   * @param earnedScopesStated whether the catalogue states every faction's earned scopes; while it
   *     does not, the stored ones stay
   * @param context the run
   */
  public void reconcile(
      @NotNull P4kReputationCatalogue catalogue,
      boolean earnedScopesStated,
      @NotNull P4kImportContext context) {
    P4kGuidRows<ReputationStanding> standings =
        new P4kGuidRows<>(P4kKind.REPUTATION_STANDING, standingRepository);
    standings.reconcile(
        catalogue.standings(),
        ReputationStanding::new,
        P4kReputationReconciler::writeStanding,
        _ -> {},
        context);
    P4kGuidRows<ReputationScope> scopes =
        new P4kGuidRows<>(P4kKind.REPUTATION_SCOPE, scopeRepository);
    scopes.reconcile(
        catalogue.scopes(),
        ReputationScope::new,
        P4kReputationReconciler::writeScope,
        pending -> linkLadder(pending, standings),
        context);
    P4kGuidRows<ReputationContext> contexts =
        new P4kGuidRows<>(P4kKind.REPUTATION_CONTEXT, contextRepository);
    contexts.reconcile(
        catalogue.contexts(),
        ReputationContext::new,
        P4kReputationReconciler::writeContext,
        pending -> linkContextScopes(pending, scopes),
        context);
    P4kGuidRows<ReputationPerkList> perkLists =
        perkListReconciler.reconcile(catalogue.perkLists(), standings, scopes, context);
    P4kGuidRows<FactionReputation> factions =
        new P4kGuidRows<>(P4kKind.FACTION_REPUTATION, factionRepository);
    List<P4kFactionLinker.Reputation> reputations = new ArrayList<>();
    factions.reconcile(
        catalogue.factionReputations(),
        FactionReputation::new,
        P4kReputationReconciler::writeFaction,
        pending -> {
          linkFaction(
              pending,
              new Targets(standings, scopes, contexts, perkLists, factions),
              earnedScopesStated);
          reputations.add(new P4kFactionLinker.Reputation(pending.record(), pending.row()));
        },
        context);
    gameFactionReconciler.reconcile(catalogue.gameFactions(), factions, context);
    factionLinker.link(reputations, catalogue.gameFactions(), context);
  }

  /**
   * Writes a standing's own columns.
   *
   * @param record the record
   * @param row the row
   * @param writer writes and logs each column
   */
  private static void writeStanding(
      @NotNull P4kReputationStandingDto record,
      @NotNull ReputationStanding row,
      @NotNull P4kRowWriter writer) {
    writer.mirror(
        P4kReportColumns.CLASS_NAME, row.getClassName(), record.className(), row::setClassName);
    writer.mirror(RECORD_NAME, row.getRecordName(), record.recordName(), row::setRecordName);
    writer.leadGameNames(
        record.name(), row.getName(), row::setName, row.getNameDe(), row::setNameDe);
    writer.leadGameText(
        "perk_description",
        row.getPerkDescription(),
        P4kLocalisedText.enOf(record.perkDescription()),
        row::setPerkDescription);
    writer.leadGameText(
        "perk_description_de",
        row.getPerkDescriptionDe(),
        P4kFields.germanName(record.perkDescription()),
        row::setPerkDescriptionDe);
    writer.mirror(
        "min_reputation", row.getMinReputation(), record.minReputation(), row::setMinReputation);
    writer.mirror("gated", row.getGated(), record.gated(), row::setGated);
    writer.mirror(
        "drift_reputation",
        row.getDriftReputation(),
        record.driftReputation(),
        row::setDriftReputation);
    writer.mirror(
        "drift_time_hours",
        row.getDriftTimeHours(),
        record.driftTimeHours(),
        row::setDriftTimeHours);
  }

  /**
   * Writes a scope's own columns.
   *
   * @param record the record
   * @param row the row
   * @param writer writes and logs each column
   */
  private static void writeScope(
      @NotNull P4kReputationScopeDto record,
      @NotNull ReputationScope row,
      @NotNull P4kRowWriter writer) {
    writer.mirror(
        P4kReportColumns.CLASS_NAME, row.getClassName(), record.className(), row::setClassName);
    writer.mirror("scope_name", row.getScopeName(), record.scopeName(), row::setScopeName);
    writer.leadGameNames(
        record.name(), row.getName(), row::setName, row.getNameDe(), row::setNameDe);
    writer.mirror(
        "initial_reputation",
        row.getInitialReputation(),
        record.initialReputation(),
        row::setInitialReputation);
    writer.mirror(
        "reputation_ceiling",
        row.getReputationCeiling(),
        record.reputationCeiling(),
        row::setReputationCeiling);
  }

  /**
   * Writes a context's own columns.
   *
   * @param record the record
   * @param row the row
   * @param writer writes and logs each column
   */
  private static void writeContext(
      @NotNull P4kReputationContextDto record,
      @NotNull ReputationContext row,
      @NotNull P4kRowWriter writer) {
    writer.mirror(
        P4kReportColumns.CLASS_NAME, row.getClassName(), record.className(), row::setClassName);
    writer.mirror(
        "sort_order_scope",
        row.getSortOrderScope(),
        record.sortOrderScope(),
        row::setSortOrderScope);
  }

  /**
   * Writes a faction reputation's own columns.
   *
   * @param record the record
   * @param row the row
   * @param writer writes and logs each column
   */
  private static void writeFaction(
      @NotNull P4kFactionReputationDto record,
      @NotNull FactionReputation row,
      @NotNull P4kRowWriter writer) {
    writer.mirror(
        P4kReportColumns.CLASS_NAME, row.getClassName(), record.className(), row::setClassName);
    writer.mirror(RECORD_NAME, row.getRecordName(), record.recordName(), row::setRecordName);
    writer.leadGameNames(
        record.name(), row.getName(), row::setName, row.getNameDe(), row::setNameDe);
    writer.mirror("lawful", row.getLawful(), record.lawful(), row::setLawful);
    writer.mirror("npc", row.getNpc(), record.npc(), row::setNpc);
  }

  /**
   * Sets a scope's ladder.
   *
   * @param pending the scope of the run
   * @param standings the standings of the run
   */
  private static void linkLadder(
      @NotNull P4kGuidRows.Pending<P4kReputationScopeDto, ReputationScope> pending,
      @NotNull P4kGuidRows<ReputationStanding> standings) {
    ReputationScope row = pending.row();
    List<String> incoming = pending.record().standingGuids();
    pending.links(
        "standing_ids",
        standings.guidsOf(row.getStandingIds()),
        incoming == null ? null : standings.known(incoming),
        guids -> row.setStandingIds(standings.idsOf(guids)));
  }

  /**
   * Sets a context's primary scope and its scope list.
   *
   * @param pending the context of the run
   * @param scopes the scopes of the run
   */
  private static void linkContextScopes(
      @NotNull P4kGuidRows.Pending<P4kReputationContextDto, ReputationContext> pending,
      @NotNull P4kGuidRows<ReputationScope> scopes) {
    ReputationContext row = pending.row();
    pending.link(
        "primary_scope_id",
        scopes.guidOf(row.getPrimaryScopeId()),
        scopes.known(pending.record().primaryScopeGuid()),
        guid -> row.setPrimaryScopeId(scopes.idOf(guid)));
    List<String> incoming = pending.record().scopeGuids();
    pending.links(
        "scope_ids",
        scopes.guidsOf(row.getScopeIds()),
        incoming == null ? null : scopes.known(incoming),
        guids -> row.setScopeIds(scopes.idsOf(guids)));
  }

  /**
   * Sets a faction reputation's context, thresholds, allies, enemies, earned scopes and perk lists.
   *
   * @param pending the faction reputation of the run
   * @param targets the rows of the run it links to
   * @param earnedScopesStated whether the catalogue states the earned scopes
   */
  private static void linkFaction(
      @NotNull P4kGuidRows.Pending<P4kFactionReputationDto, FactionReputation> pending,
      @NotNull Targets targets,
      boolean earnedScopesStated) {
    FactionReputation row = pending.row();
    P4kFactionReputationDto record = pending.record();
    pending.link(
        "context_id",
        targets.contexts().guidOf(row.getContextId()),
        targets.contexts().known(record.contextGuid()),
        guid -> row.setContextId(targets.contexts().idOf(guid)));
    pending.link(
        "hostility",
        targets.stored(row.getHostility()),
        targets.incoming(record.hostility()),
        rule -> row.setHostility(targets.toRow(rule)));
    pending.link(
        "allied",
        targets.stored(row.getAllied()),
        targets.incoming(record.allied()),
        rule -> row.setAllied(targets.toRow(rule)));
    P4kGuidRows<FactionReputation> factions = targets.factions();
    List<String> allies = record.allyGuids();
    pending.links(
        "ally_ids",
        factions.guidsOf(row.getAllyIds()),
        allies == null ? null : factions.known(allies),
        guids -> row.setAllyIds(factions.idsOf(guids)));
    List<String> enemies = record.enemyGuids();
    pending.links(
        "enemy_ids",
        factions.guidsOf(row.getEnemyIds()),
        enemies == null ? null : factions.known(enemies),
        guids -> row.setEnemyIds(factions.idsOf(guids)));
    P4kGuidRows<ReputationScope> scopes = targets.scopes();
    pending.links(
        "earned_scope_ids",
        scopes.guidsOf(row.getEarnedScopeIds()),
        earnedScopesStated ? scopes.known(record.earnedScopeGuids()) : null,
        guids -> row.setEarnedScopeIds(scopes.idsOf(guids)));
    P4kGuidRows<ReputationPerkList> perkLists = targets.perkLists();
    List<String> lists = record.perkListGuids();
    pending.links(
        "perk_list_ids",
        perkLists.guidsOf(row.getPerkListIds()),
        lists == null ? null : perkLists.known(lists),
        guids -> row.setPerkListIds(perkLists.idsOf(guids)));
  }

  /**
   * The rows of the run a faction reputation links to.
   *
   * @param standings the standings
   * @param scopes the scopes
   * @param contexts the contexts
   * @param perkLists the perk lists
   * @param factions the faction reputations
   */
  private record Targets(
      @NotNull P4kGuidRows<ReputationStanding> standings,
      @NotNull P4kGuidRows<ReputationScope> scopes,
      @NotNull P4kGuidRows<ReputationContext> contexts,
      @NotNull P4kGuidRows<ReputationPerkList> perkLists,
      @NotNull P4kGuidRows<FactionReputation> factions) {

    /**
     * Reads a stored threshold by the GUIDs it names.
     *
     * @param rule the stored rule, or {@code null}
     * @return the rule by GUID, or {@code null} for none
     */
    @Nullable
    RuleByGuid stored(@Nullable FactionStandingRule rule) {
      return rule == null
          ? null
          : RuleByGuid.of(
              rule.sourceType(),
              scopes.guidOf(rule.scopeId()),
              standings.guidOf(rule.standingId()));
    }

    /**
     * Reads the catalogue's threshold by the GUIDs of the known rows it names.
     *
     * @param rule the record's rule
     * @return the rule by GUID, or {@code null} for none
     */
    @Nullable
    RuleByGuid incoming(@NotNull P4kStandingRule rule) {
      return RuleByGuid.of(
          rule.sourceType(), scopes.known(rule.scopeGuid()), standings.known(rule.standingGuid()));
    }

    /**
     * Turns a threshold by GUID into the stored form.
     *
     * @param rule the rule by GUID, or {@code null}
     * @return the stored rule, or {@code null} for none
     */
    @Nullable
    FactionStandingRule toRow(@Nullable RuleByGuid rule) {
      return rule == null
          ? null
          : new FactionStandingRule(
              rule.sourceType(), scopes.idOf(rule.scope()), standings.idOf(rule.standing()));
    }
  }

  /**
   * A faction threshold by the GUIDs of the scope and the standing it names, the form a stored and
   * an incoming threshold are compared and logged in.
   *
   * @param sourceType the game's source of the reputation the rule reads, or {@code null}
   * @param scope the scope GUID, or {@code null}
   * @param standing the standing GUID, or {@code null}
   */
  private record RuleByGuid(
      @Nullable String sourceType, @Nullable UUID scope, @Nullable UUID standing) {

    /**
     * Builds a rule, or none when it names nothing.
     *
     * @param sourceType the source type, or {@code null}
     * @param scope the scope GUID, or {@code null}
     * @param standing the standing GUID, or {@code null}
     * @return the rule, or {@code null} when all three are {@code null}
     */
    @Nullable
    static RuleByGuid of(
        @Nullable String sourceType, @Nullable UUID scope, @Nullable UUID standing) {
      return sourceType == null && scope == null && standing == null
          ? null
          : new RuleByGuid(sourceType, scope, standing);
    }
  }
}

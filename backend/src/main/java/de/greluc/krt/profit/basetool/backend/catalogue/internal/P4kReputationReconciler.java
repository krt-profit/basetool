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

import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kKeyedRow;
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
 * catalogue does not list is left out. An APPLY attests the origin of each mirrored value and link
 * (REQ-P4K-114).
 */
@Component
@RequiredArgsConstructor
public class P4kReputationReconciler {

  /** The report and origin column of the Record's own name. */
  private static final String RECORD_NAME = "record_name";

  /** The report and origin column of a standing's minimum reputation. */
  private static final String MIN_REPUTATION = "min_reputation";

  /** The report and origin column of whether a standing is gated. */
  private static final String GATED = "gated";

  /** The report and origin column of a standing's drift. */
  private static final String DRIFT_REPUTATION = "drift_reputation";

  /** The report and origin column of a standing's drift interval. */
  private static final String DRIFT_TIME_HOURS = "drift_time_hours";

  /** The report and origin column of a scope's own name. */
  private static final String SCOPE_NAME = "scope_name";

  /** The report and origin column of a scope's starting reputation. */
  private static final String INITIAL_REPUTATION = "initial_reputation";

  /** The report and origin column of a scope's highest reputation. */
  private static final String REPUTATION_CEILING = "reputation_ceiling";

  /** The report and origin column of a scope's ladder. */
  private static final String STANDING_IDS = "standing_ids";

  /** The report and origin column of a context's sort order. */
  private static final String SORT_ORDER_SCOPE = "sort_order_scope";

  /** The report and origin column of a context's primary scope. */
  private static final String PRIMARY_SCOPE_ID = "primary_scope_id";

  /** The report and origin column of a context's scopes. */
  private static final String SCOPE_IDS = "scope_ids";

  /** The report and origin column of whether a faction reputation is lawful. */
  private static final String LAWFUL = "lawful";

  /** The report and origin column of whether a faction reputation is an NPC faction. */
  private static final String NPC = "npc";

  /** The report and origin column of a faction reputation's context. */
  private static final String CONTEXT_ID = "context_id";

  /** The report and origin column of a faction reputation's hostility threshold. */
  private static final String HOSTILITY = "hostility";

  /** The report and origin column of a faction reputation's allied threshold. */
  private static final String ALLIED = "allied";

  /** The report and origin column of a faction reputation's allies. */
  private static final String ALLY_IDS = "ally_ids";

  /** The report and origin column of a faction reputation's enemies. */
  private static final String ENEMY_IDS = "enemy_ids";

  /** The report and origin column of a faction reputation's earned scopes. */
  private static final String EARNED_SCOPE_IDS = "earned_scope_ids";

  /** The report and origin column of a faction reputation's perk lists. */
  private static final String PERK_LIST_IDS = "perk_list_ids";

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
        P4kReputationReconciler::attestStanding,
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
    writer.mirror(
        RECORD_NAME, row.getRecordName(), record.recordName().value(), row::setRecordName);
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
        MIN_REPUTATION,
        row.getMinReputation(),
        record.minReputation().value(),
        row::setMinReputation);
    writer.mirror(GATED, row.getGated(), record.gated().value(), row::setGated);
    writer.mirror(
        DRIFT_REPUTATION,
        row.getDriftReputation(),
        record.driftReputation().value(),
        row::setDriftReputation);
    writer.mirror(
        DRIFT_TIME_HOURS,
        row.getDriftTimeHours(),
        record.driftTimeHours().value(),
        row::setDriftTimeHours);
  }

  /**
   * Attests, in an APPLY, the origins of a standing's columns.
   *
   * @param pending the standing of the run
   */
  private static void attestStanding(
      @NotNull P4kGuidRows.Pending<P4kReputationStandingDto, ReputationStanding> pending) {
    if (!pending.context().isApply()) {
      return;
    }
    ReputationStanding row = pending.row();
    P4kReputationStandingDto record = pending.record();
    row.setP4kValueOrigins(
        row.getP4kValueOrigins()
            .confirm(
                P4kReportColumns.CLASS_NAME,
                row.getClassName(),
                record.className(),
                record.identityOrigin())
            .confirm(
                RECORD_NAME,
                row.getRecordName(),
                record.recordName().value(),
                record.recordName().origin())
            .confirm(
                MIN_REPUTATION,
                row.getMinReputation(),
                record.minReputation().value(),
                record.minReputation().origin())
            .confirm(GATED, row.getGated(), record.gated().value(), record.gated().origin())
            .confirm(
                DRIFT_REPUTATION,
                row.getDriftReputation(),
                record.driftReputation().value(),
                record.driftReputation().origin())
            .confirm(
                DRIFT_TIME_HOURS,
                row.getDriftTimeHours(),
                record.driftTimeHours().value(),
                record.driftTimeHours().origin()));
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
    writer.mirror(SCOPE_NAME, row.getScopeName(), record.scopeName().value(), row::setScopeName);
    writer.leadGameNames(
        record.name(), row.getName(), row::setName, row.getNameDe(), row::setNameDe);
    writer.mirror(
        INITIAL_REPUTATION,
        row.getInitialReputation(),
        record.initialReputation().value(),
        row::setInitialReputation);
    writer.mirror(
        REPUTATION_CEILING,
        row.getReputationCeiling(),
        record.reputationCeiling().value(),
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
        SORT_ORDER_SCOPE,
        row.getSortOrderScope(),
        record.sortOrderScope().value(),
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
    writer.mirror(
        RECORD_NAME, row.getRecordName(), record.recordName().value(), row::setRecordName);
    writer.leadGameNames(
        record.name(), row.getName(), row::setName, row.getNameDe(), row::setNameDe);
    writer.mirror(LAWFUL, row.getLawful(), record.lawful().value(), row::setLawful);
    writer.mirror(NPC, row.getNpc(), record.npc().value(), row::setNpc);
  }

  /**
   * Sets a scope's ladder and, in an APPLY, attests the origins of its columns.
   *
   * @param pending the scope of the run
   * @param standings the standings of the run
   */
  private static void linkLadder(
      @NotNull P4kGuidRows.Pending<P4kReputationScopeDto, ReputationScope> pending,
      @NotNull P4kGuidRows<ReputationStanding> standings) {
    ReputationScope row = pending.row();
    P4kReputationScopeDto record = pending.record();
    List<UUID> ladder = known(standings, record.standingGuids());
    pending.links(
        STANDING_IDS,
        standings.guidsOf(row.getStandingIds()),
        ladder,
        guids -> row.setStandingIds(standings.idsOf(guids)));
    if (!pending.context().isApply()) {
      return;
    }
    row.setP4kValueOrigins(
        row.getP4kValueOrigins()
            .confirm(
                P4kReportColumns.CLASS_NAME,
                row.getClassName(),
                record.className(),
                record.identityOrigin())
            .confirm(
                SCOPE_NAME,
                row.getScopeName(),
                record.scopeName().value(),
                record.scopeName().origin())
            .confirm(
                INITIAL_REPUTATION,
                row.getInitialReputation(),
                record.initialReputation().value(),
                record.initialReputation().origin())
            .confirm(
                REPUTATION_CEILING,
                row.getReputationCeiling(),
                record.reputationCeiling().value(),
                record.reputationCeiling().origin())
            .confirm(
                STANDING_IDS,
                row.getStandingIds(),
                idsOf(standings, ladder),
                record.standingsOrigin()));
  }

  /**
   * Sets a context's primary scope and its scope list and, in an APPLY, attests the origins of its
   * columns.
   *
   * @param pending the context of the run
   * @param scopes the scopes of the run
   */
  private static void linkContextScopes(
      @NotNull P4kGuidRows.Pending<P4kReputationContextDto, ReputationContext> pending,
      @NotNull P4kGuidRows<ReputationScope> scopes) {
    ReputationContext row = pending.row();
    P4kReputationContextDto record = pending.record();
    UUID primary = scopes.known(record.primaryScopeGuid().value());
    pending.link(
        PRIMARY_SCOPE_ID,
        scopes.guidOf(row.getPrimaryScopeId()),
        primary,
        guid -> row.setPrimaryScopeId(scopes.idOf(guid)));
    List<UUID> listed = known(scopes, record.scopeGuids());
    pending.links(
        SCOPE_IDS,
        scopes.guidsOf(row.getScopeIds()),
        listed,
        guids -> row.setScopeIds(scopes.idsOf(guids)));
    if (!pending.context().isApply()) {
      return;
    }
    row.setP4kValueOrigins(
        row.getP4kValueOrigins()
            .confirm(
                P4kReportColumns.CLASS_NAME,
                row.getClassName(),
                record.className(),
                record.identityOrigin())
            .confirm(
                SORT_ORDER_SCOPE,
                row.getSortOrderScope(),
                record.sortOrderScope().value(),
                record.sortOrderScope().origin())
            .confirm(
                PRIMARY_SCOPE_ID,
                row.getPrimaryScopeId(),
                scopes.idOf(primary),
                record.primaryScopeGuid().origin())
            .confirm(SCOPE_IDS, row.getScopeIds(), idsOf(scopes, listed), record.scopesOrigin()));
  }

  /**
   * Sets a faction reputation's context, thresholds, allies, enemies, earned scopes and perk lists
   * and, in an APPLY, attests the origins of its columns.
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
    Stated stated = Stated.of(pending.record(), targets, earnedScopesStated);
    P4kGuidRows<ReputationContext> contexts = targets.contexts();
    pending.link(
        CONTEXT_ID,
        contexts.guidOf(row.getContextId()),
        stated.context(),
        guid -> row.setContextId(contexts.idOf(guid)));
    pending.link(
        HOSTILITY,
        targets.stored(row.getHostility()),
        stated.hostility(),
        rule -> row.setHostility(targets.toRow(rule)));
    pending.link(
        ALLIED,
        targets.stored(row.getAllied()),
        stated.allied(),
        rule -> row.setAllied(targets.toRow(rule)));
    P4kGuidRows<FactionReputation> factions = targets.factions();
    pending.links(
        ALLY_IDS,
        factions.guidsOf(row.getAllyIds()),
        stated.allies(),
        guids -> row.setAllyIds(factions.idsOf(guids)));
    pending.links(
        ENEMY_IDS,
        factions.guidsOf(row.getEnemyIds()),
        stated.enemies(),
        guids -> row.setEnemyIds(factions.idsOf(guids)));
    P4kGuidRows<ReputationScope> scopes = targets.scopes();
    pending.links(
        EARNED_SCOPE_IDS,
        scopes.guidsOf(row.getEarnedScopeIds()),
        stated.earnedScopes(),
        guids -> row.setEarnedScopeIds(scopes.idsOf(guids)));
    P4kGuidRows<ReputationPerkList> perkLists = targets.perkLists();
    pending.links(
        PERK_LIST_IDS,
        perkLists.guidsOf(row.getPerkListIds()),
        stated.perkLists(),
        guids -> row.setPerkListIds(perkLists.idsOf(guids)));
    if (pending.context().isApply()) {
      attestFaction(row, pending.record(), targets, stated);
    }
  }

  /**
   * Attests the origins of a faction reputation's columns; call it in an APPLY only, after the
   * links are set.
   *
   * @param row the row
   * @param record the record
   * @param targets the rows of the run it links to
   * @param stated the links the record states, by GUID
   */
  private static void attestFaction(
      @NotNull FactionReputation row,
      @NotNull P4kFactionReputationDto record,
      @NotNull Targets targets,
      @NotNull Stated stated) {
    row.setP4kValueOrigins(
        row.getP4kValueOrigins()
            .confirm(
                P4kReportColumns.CLASS_NAME,
                row.getClassName(),
                record.className(),
                record.identityOrigin())
            .confirm(
                RECORD_NAME,
                row.getRecordName(),
                record.recordName().value(),
                record.recordName().origin())
            .confirm(LAWFUL, row.getLawful(), record.lawful().value(), record.lawful().origin())
            .confirm(NPC, row.getNpc(), record.npc().value(), record.npc().origin())
            .confirm(
                CONTEXT_ID,
                row.getContextId(),
                targets.contexts().idOf(stated.context()),
                record.contextGuid().origin())
            .confirm(
                HOSTILITY,
                row.getHostility(),
                targets.toRow(stated.hostility()),
                record.hostilityOrigin())
            .confirm(ALLIED, row.getAllied(), targets.toRow(stated.allied()), record.alliedOrigin())
            .confirm(
                ALLY_IDS,
                row.getAllyIds(),
                idsOf(targets.factions(), stated.allies()),
                record.alliesOrigin())
            .confirm(
                ENEMY_IDS,
                row.getEnemyIds(),
                idsOf(targets.factions(), stated.enemies()),
                record.enemiesOrigin())
            .confirm(
                EARNED_SCOPE_IDS,
                row.getEarnedScopeIds(),
                idsOf(targets.scopes(), stated.earnedScopes()),
                record.earnedScopesOrigin())
            .confirm(
                PERK_LIST_IDS,
                row.getPerkListIds(),
                idsOf(targets.perkLists(), stated.perkLists()),
                record.perkListsOrigin()));
  }

  /**
   * Keeps the GUIDs of a catalogue list that name rows of the run.
   *
   * @param rows the rows of the run
   * @param guids the catalogue's GUID texts, or {@code null} when it states no list
   * @param <E> the row type
   * @return the known GUIDs in order, or {@code null} for no list
   */
  @Nullable
  private static <E extends P4kKeyedRow> List<UUID> known(
      @NotNull P4kGuidRows<E> rows, @Nullable List<String> guids) {
    return guids == null ? null : rows.known(guids);
  }

  /**
   * Returns the row ids of a stated list of links; call it in an APPLY only.
   *
   * @param rows the rows of the run the links name
   * @param guids the known GUIDs, or {@code null} when the catalogue states no list
   * @param <E> the row type
   * @return the row ids in order, or {@code null} for no list
   */
  @Nullable
  private static <E extends P4kKeyedRow> List<UUID> idsOf(
      @NotNull P4kGuidRows<E> rows, @Nullable List<UUID> guids) {
    return guids == null ? null : rows.idsOf(guids);
  }

  /**
   * The links a faction reputation's record states, by the GUIDs of the known rows they name.
   *
   * @param context the context GUID, or {@code null}
   * @param hostility the hostility rule, or {@code null} for none
   * @param allied the allied rule, or {@code null} for none
   * @param allies the ally GUIDs, or {@code null} when the catalogue states no list
   * @param enemies the enemy GUIDs, read like {@code allies}
   * @param earnedScopes the earned scope GUIDs, or {@code null} while the catalogue does not state
   *     them
   * @param perkLists the perk-list GUIDs, read like {@code allies}
   */
  private record Stated(
      @Nullable UUID context,
      @Nullable RuleByGuid hostility,
      @Nullable RuleByGuid allied,
      @Nullable List<UUID> allies,
      @Nullable List<UUID> enemies,
      @Nullable List<UUID> earnedScopes,
      @Nullable List<UUID> perkLists) {

    /**
     * Reads the links of a record.
     *
     * @param record the record
     * @param targets the rows of the run it links to
     * @param earnedScopesStated whether the catalogue states the earned scopes
     * @return the stated links
     */
    @NotNull
    static Stated of(
        @NotNull P4kFactionReputationDto record,
        @NotNull Targets targets,
        boolean earnedScopesStated) {
      return new Stated(
          targets.contexts().known(record.contextGuid().value()),
          targets.incoming(record.hostility()),
          targets.incoming(record.allied()),
          known(targets.factions(), record.allyGuids()),
          known(targets.factions(), record.enemyGuids()),
          earnedScopesStated ? targets.scopes().known(record.earnedScopeGuids()) : null,
          known(targets.perkLists(), record.perkListGuids()));
    }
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

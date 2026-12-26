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

import de.greluc.krt.profit.basetool.backend.catalogue.internal.P4kMirroredFacts.Fact;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kFactionReputationDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kGap;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kLocalisedText;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kReputationCatalogue;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kReputationContextDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kReputationScopeDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kReputationStandingDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kSourced;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kStandingRule;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Function;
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

  /** The report column of a standing's perk description. */
  private static final String PERK_DESCRIPTION = "perk_description";

  /** The mirrored columns of a standing. */
  private static final P4kMirroredFacts<P4kReputationStandingDto, ReputationStanding>
      STANDING_FACTS =
          new P4kMirroredFacts<>(
              List.of(
                  Fact.className(
                      ReputationStanding::getClassName, ReputationStanding::setClassName),
                  new Fact<>(
                      RECORD_NAME,
                      ReputationStanding::getRecordName,
                      ReputationStanding::setRecordName,
                      P4kReputationStandingDto::recordName),
                  new Fact<>(
                      MIN_REPUTATION,
                      ReputationStanding::getMinReputation,
                      ReputationStanding::setMinReputation,
                      P4kReputationStandingDto::minReputation),
                  new Fact<>(
                      GATED,
                      ReputationStanding::getGated,
                      ReputationStanding::setGated,
                      P4kReputationStandingDto::gated),
                  new Fact<>(
                      DRIFT_REPUTATION,
                      ReputationStanding::getDriftReputation,
                      ReputationStanding::setDriftReputation,
                      P4kReputationStandingDto::driftReputation),
                  new Fact<>(
                      DRIFT_TIME_HOURS,
                      ReputationStanding::getDriftTimeHours,
                      ReputationStanding::setDriftTimeHours,
                      P4kReputationStandingDto::driftTimeHours)));

  /** The mirrored columns of a scope that name no other row. */
  private static final P4kMirroredFacts<P4kReputationScopeDto, ReputationScope> SCOPE_FACTS =
      new P4kMirroredFacts<>(
          List.of(
              Fact.className(ReputationScope::getClassName, ReputationScope::setClassName),
              new Fact<>(
                  SCOPE_NAME,
                  ReputationScope::getScopeName,
                  ReputationScope::setScopeName,
                  P4kReputationScopeDto::scopeName),
              new Fact<>(
                  INITIAL_REPUTATION,
                  ReputationScope::getInitialReputation,
                  ReputationScope::setInitialReputation,
                  P4kReputationScopeDto::initialReputation),
              new Fact<>(
                  REPUTATION_CEILING,
                  ReputationScope::getReputationCeiling,
                  ReputationScope::setReputationCeiling,
                  P4kReputationScopeDto::reputationCeiling)));

  /** The mirrored columns of a context that name no other row. */
  private static final P4kMirroredFacts<P4kReputationContextDto, ReputationContext> CONTEXT_FACTS =
      new P4kMirroredFacts<>(
          List.of(
              Fact.className(ReputationContext::getClassName, ReputationContext::setClassName),
              new Fact<>(
                  SORT_ORDER_SCOPE,
                  ReputationContext::getSortOrderScope,
                  ReputationContext::setSortOrderScope,
                  P4kReputationContextDto::sortOrderScope)));

  /** The mirrored columns of a faction reputation that name no other row. */
  private static final P4kMirroredFacts<P4kFactionReputationDto, FactionReputation> FACTION_FACTS =
      new P4kMirroredFacts<>(
          List.of(
              Fact.className(FactionReputation::getClassName, FactionReputation::setClassName),
              new Fact<>(
                  RECORD_NAME,
                  FactionReputation::getRecordName,
                  FactionReputation::setRecordName,
                  P4kFactionReputationDto::recordName),
              new Fact<>(
                  LAWFUL,
                  FactionReputation::getLawful,
                  FactionReputation::setLawful,
                  P4kFactionReputationDto::lawful),
              new Fact<>(
                  NPC,
                  FactionReputation::getNpc,
                  FactionReputation::setNpc,
                  P4kFactionReputationDto::npc)));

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
        pending -> pending.attest(STANDING_FACTS),
        context);
    P4kGuidRows<ReputationScope> scopes = reconcileScopes(catalogue.scopes(), standings, context);
    P4kGuidRows<ReputationContext> contexts =
        reconcileContexts(catalogue.contexts(), scopes, context);
    P4kGuidRows<ReputationPerkList> perkLists =
        perkListReconciler.reconcile(catalogue.perkLists(), standings, scopes, context);
    P4kGuidRows<FactionReputation> factions =
        new P4kGuidRows<>(P4kKind.FACTION_REPUTATION, factionRepository);
    P4kMirroredFacts<P4kFactionReputationDto, FactionReputation> links =
        new Targets(standings, scopes, contexts, perkLists, factions).links(earnedScopesStated);
    List<P4kFactionLinker.Reputation> reputations = new ArrayList<>();
    factions.reconcile(
        catalogue.factionReputations(),
        FactionReputation::new,
        P4kReputationReconciler::writeFaction,
        pending -> {
          pending.attest(FACTION_FACTS);
          pending.mirror(links);
          reputations.add(new P4kFactionLinker.Reputation(pending.record(), pending.row()));
        },
        context);
    gameFactionReconciler.reconcile(catalogue.gameFactions(), factions, context);
    factionLinker.link(reputations, catalogue.gameFactions(), context);
  }

  /**
   * Reconciles the scopes with their ladders.
   *
   * @param records the catalogue's scopes
   * @param standings the standings of the run
   * @param context the run
   * @return the scopes of the run
   */
  @NotNull
  private P4kGuidRows<ReputationScope> reconcileScopes(
      @NotNull List<P4kReputationScopeDto> records,
      @NotNull P4kGuidRows<ReputationStanding> standings,
      @NotNull P4kImportContext context) {
    P4kGuidRows<ReputationScope> scopes =
        new P4kGuidRows<>(P4kKind.REPUTATION_SCOPE, scopeRepository);
    P4kMirroredFacts<P4kReputationScopeDto, ReputationScope> links =
        new P4kMirroredFacts<>(
            List.of(
                standings.links(
                    STANDING_IDS,
                    ReputationScope::getStandingIds,
                    ReputationScope::setStandingIds,
                    P4kReputationScopeDto::standingGuids)));
    scopes.reconcile(
        records,
        ReputationScope::new,
        P4kReputationReconciler::writeScope,
        pending -> {
          pending.attest(SCOPE_FACTS);
          pending.mirror(links);
        },
        context);
    return scopes;
  }

  /**
   * Reconciles the contexts with their scopes.
   *
   * @param records the catalogue's contexts
   * @param scopes the scopes of the run
   * @param context the run
   * @return the contexts of the run
   */
  @NotNull
  private P4kGuidRows<ReputationContext> reconcileContexts(
      @NotNull List<P4kReputationContextDto> records,
      @NotNull P4kGuidRows<ReputationScope> scopes,
      @NotNull P4kImportContext context) {
    P4kGuidRows<ReputationContext> contexts =
        new P4kGuidRows<>(P4kKind.REPUTATION_CONTEXT, contextRepository);
    P4kMirroredFacts<P4kReputationContextDto, ReputationContext> links =
        new P4kMirroredFacts<>(
            List.of(
                scopes.link(
                    PRIMARY_SCOPE_ID,
                    ReputationContext::getPrimaryScopeId,
                    ReputationContext::setPrimaryScopeId,
                    P4kReputationContextDto::primaryScopeGuid),
                scopes.links(
                    SCOPE_IDS,
                    ReputationContext::getScopeIds,
                    ReputationContext::setScopeIds,
                    P4kReputationContextDto::scopeGuids)));
    contexts.reconcile(
        records,
        ReputationContext::new,
        CONTEXT_FACTS::mirror,
        pending -> {
          pending.attest(CONTEXT_FACTS);
          pending.mirror(links);
        },
        context);
    return contexts;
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
    STANDING_FACTS.mirror(record, row, writer);
    writer.leadGameNames(
        record.name(), row.getName(), row::setName, row.getNameDe(), row::setNameDe);
    writer.leadGameText(
        PERK_DESCRIPTION,
        row.getPerkDescription(),
        P4kLocalisedText.enOf(record.perkDescription()),
        row::setPerkDescription);
    writer.leadGameText(
        "perk_description_de",
        row.getPerkDescriptionDe(),
        P4kFields.germanName(record.perkDescription()),
        row::setPerkDescriptionDe);
    writer.reportUnreadable(PERK_DESCRIPTION, record.perkDescription());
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
    SCOPE_FACTS.mirror(record, row, writer);
    writer.leadGameNames(
        record.name(), row.getName(), row::setName, row.getNameDe(), row::setNameDe);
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
    FACTION_FACTS.mirror(record, row, writer);
    writer.leadGameNames(
        record.name(), row.getName(), row::setName, row.getNameDe(), row::setNameDe);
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
     * Describes the columns of a faction reputation that name rows of the run.
     *
     * @param earnedScopesStated whether the catalogue states the earned scopes
     * @return the columns
     */
    @NotNull
    P4kMirroredFacts<P4kFactionReputationDto, FactionReputation> links(boolean earnedScopesStated) {
      return new P4kMirroredFacts<>(
          List.of(
              contexts.link(
                  CONTEXT_ID,
                  FactionReputation::getContextId,
                  FactionReputation::setContextId,
                  P4kFactionReputationDto::contextGuid),
              rule(
                  HOSTILITY,
                  FactionReputation::getHostility,
                  FactionReputation::setHostility,
                  P4kFactionReputationDto::hostility),
              rule(
                  ALLIED,
                  FactionReputation::getAllied,
                  FactionReputation::setAllied,
                  P4kFactionReputationDto::allied),
              factions.links(
                  ALLY_IDS,
                  FactionReputation::getAllyIds,
                  FactionReputation::setAllyIds,
                  P4kFactionReputationDto::allyGuids),
              factions.links(
                  ENEMY_IDS,
                  FactionReputation::getEnemyIds,
                  FactionReputation::setEnemyIds,
                  P4kFactionReputationDto::enemyGuids),
              scopes.links(
                  EARNED_SCOPE_IDS,
                  FactionReputation::getEarnedScopeIds,
                  FactionReputation::setEarnedScopeIds,
                  record ->
                      earnedScopesStated
                          ? record.earnedScopeGuids()
                          : P4kSourced.missing(P4kGap.UNKNOWN)),
              perkLists.links(
                  PERK_LIST_IDS,
                  FactionReputation::getPerkListIds,
                  FactionReputation::setPerkListIds,
                  P4kFactionReputationDto::perkListGuids)));
    }

    /**
     * Describes a threshold column.
     *
     * @param column the column
     * @param stored reads the stored threshold
     * @param setter writes the threshold
     * @param stated reads the record's threshold
     * @return the column, compared by the GUIDs the threshold names
     */
    @NotNull
    private P4kMirroredFacts.Fact<P4kFactionReputationDto, FactionReputation, RuleByGuid> rule(
        @NotNull String column,
        @NotNull Function<FactionReputation, @Nullable FactionStandingRule> stored,
        @NotNull BiConsumer<FactionReputation, @Nullable FactionStandingRule> setter,
        @NotNull Function<P4kFactionReputationDto, P4kSourced<P4kStandingRule>> stated) {
      return Fact.link(
          column,
          stored,
          setter,
          this::stored,
          this::toRow,
          record -> stated.apply(record).resolve(this::incoming).map(this::storable),
          String::valueOf);
    }

    @Nullable
    private RuleByGuid storable(@NotNull RuleByGuid rule) {
      FactionStandingRule row = toRow(rule);
      return row == null || P4kColumnLimits.isStorable(row) ? rule : null;
    }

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

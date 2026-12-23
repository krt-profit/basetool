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

import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueAttested;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueFactionFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueFactionReader;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kKeyedRow;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigins;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Reads the facts of every faction reputation with its context's scopes and their ladders, its perk
 * lists and the game factions it rates, for the exchange catalogue snapshots (REQ-CATX-023); each
 * value carries its attested origin (REQ-P4K-114). Display names, descriptions and perk texts are
 * game texts and stay behind; a scope, standing, perk list or game faction a review hid is left
 * out.
 */
@Service
@RequiredArgsConstructor
class CatalogueFactionReaderService implements CatalogueFactionReader {

  /** Orders game factions by their GUID's text. */
  private static final Comparator<CatalogueFactionFacts.GameFaction> BY_GUID_TEXT =
      Comparator.comparing(faction -> faction.guid().toString());

  private final CatalogueFactionFactsRepository factions;

  @NotNull
  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public List<CatalogueFactionFacts> allFactions() {
    List<FactionReputation> rows = factions.findAllFactions();
    List<ReputationPerkList> perkLists = factions.findAllPerkLists();
    List<GameFaction> gameFactions = factions.findAllGameFactions();
    Set<UUID> rewardItemIds =
        perkLists.stream()
            .flatMap(list -> list.getPerks().stream())
            .map(ReputationPerk::rewardItemId)
            .filter(Objects::nonNull)
            .collect(Collectors.toUnmodifiableSet());
    Lookup lookup =
        new Lookup(
            index(rows),
            index(factions.findAllContexts()),
            index(factions.findAllScopes()),
            index(factions.findAllStandings()),
            index(perkLists),
            index(gameFactions),
            rewardItemIds.isEmpty()
                ? Map.of()
                : factions.findItemGuids(rewardItemIds).stream()
                    .collect(Collectors.toMap(CatalogueGuidId::id, CatalogueGuidId::guid)));
    Map<UUID, List<GameFaction>> rated =
        gameFactions.stream()
            .filter(faction -> faction.getFactionReputationId() != null)
            .filter(faction -> faction.getP4kHiddenAt() == null)
            .collect(Collectors.groupingBy(GameFaction::getFactionReputationId));
    return rows.stream()
        .map(row -> facts(row, rated.getOrDefault(row.getId(), List.of()), lookup))
        .toList();
  }

  /**
   * Indexes rows by their Basetool id.
   *
   * @param rows the rows
   * @param <T> the row type
   * @return the rows by id
   */
  @NotNull
  private static <T extends P4kKeyedRow> Map<UUID, T> index(@NotNull List<T> rows) {
    return rows.stream().collect(Collectors.toMap(P4kKeyedRow::getId, Function.identity()));
  }

  /**
   * Builds one faction's facts.
   *
   * @param row the faction reputation
   * @param rated the game factions it rates
   * @param lookup the rows it refers to
   * @return the facts
   */
  @NotNull
  private static CatalogueFactionFacts facts(
      @NotNull FactionReputation row, @NotNull List<GameFaction> rated, @NotNull Lookup lookup) {
    P4kValueOrigins origins = row.getP4kValueOrigins();
    CatalogueAttested<UUID> contextId =
        CatalogueAttested.of(origins, "context_id", row.getContextId());
    ReputationContext context =
        contextId.value() == null ? null : lookup.contexts().get(contextId.value());
    return new CatalogueFactionFacts(
        row.getId(),
        row.getP4kUuid(),
        CatalogueAttested.of(origins, P4kReportColumns.CLASS_NAME, row.getClassName()),
        CatalogueAttested.of(origins, "record_name", row.getRecordName()),
        CatalogueAttested.of(origins, "lawful", row.getLawful()),
        CatalogueAttested.of(origins, "npc", row.getNpc()),
        new CatalogueAttested<>(context == null ? null : context.getP4kUuid(), contextId.origin()),
        CatalogueAttested.of(origins, "hostility", row.getHostility())
            .map(rule -> rule(rule, lookup)),
        CatalogueAttested.of(origins, "allied", row.getAllied()).map(rule -> rule(rule, lookup)),
        CatalogueAttested.of(origins, "ally_ids", row.getAllyIds()).map(ids -> links(ids, lookup)),
        CatalogueAttested.of(origins, "enemy_ids", row.getEnemyIds())
            .map(ids -> links(ids, lookup)),
        CatalogueAttested.of(origins, "earned_scope_ids", row.getEarnedScopeIds())
            .map(ids -> guidsOf(ids, lookup.scopes())),
        scopes(context, contextId.origin(), lookup),
        CatalogueAttested.of(origins, "perk_list_ids", row.getPerkListIds())
            .map(ids -> perkLists(ids, lookup)),
        rated.stream().map(faction -> gameFaction(faction, lookup)).sorted(BY_GUID_TEXT).toList(),
        row.getP4kDeletedAt(),
        row.getP4kHiddenAt());
  }

  /**
   * Maps a stored threshold to its GUIDs.
   *
   * @param rule the stored rule
   * @param lookup the rows it refers to
   * @return the rule's facts
   */
  @NotNull
  private static CatalogueFactionFacts.StandingRule rule(
      @NotNull FactionStandingRule rule, @NotNull Lookup lookup) {
    return new CatalogueFactionFacts.StandingRule(
        rule.sourceType(),
        guidOf(lookup.scopes(), rule.scopeId()),
        guidOf(lookup.standings(), rule.standingId()));
  }

  /**
   * Maps faction reputation ids to links; an id without a row is left out.
   *
   * @param ids the ids
   * @param lookup the rows they refer to
   * @return the links, in the ids' order
   */
  @NotNull
  private static List<CatalogueFactionFacts.FactionLink> links(
      @NotNull List<UUID> ids, @NotNull Lookup lookup) {
    return ids.stream()
        .map(lookup.factions()::get)
        .filter(Objects::nonNull)
        .map(
            faction -> new CatalogueFactionFacts.FactionLink(faction.getId(), faction.getP4kUuid()))
        .toList();
  }

  /**
   * Reads the scopes of a context, each with its ladder; a scope or standing a review hid is left
   * out. The list is attested as strictly as the faction's context link and the context's scope
   * list together.
   *
   * @param context the context, or {@code null} for none
   * @param contextOrigin the origin of the faction's context link
   * @param lookup the rows it refers to
   * @return the scopes, in the context's order
   */
  @NotNull
  private static CatalogueAttested<List<CatalogueFactionFacts.Scope>> scopes(
      @Nullable ReputationContext context,
      @NotNull P4kValueOrigin contextOrigin,
      @NotNull Lookup lookup) {
    if (context == null) {
      return new CatalogueAttested<>(List.of(), contextOrigin);
    }
    P4kValueOrigins origins = context.getP4kValueOrigins();
    CatalogueAttested<List<UUID>> scopeIds =
        CatalogueAttested.of(origins, "scope_ids", context.getScopeIds());
    CatalogueAttested<UUID> primary =
        CatalogueAttested.of(origins, "primary_scope_id", context.getPrimaryScopeId());
    List<CatalogueFactionFacts.Scope> scopes =
        context.getScopeIds().stream()
            .map(lookup.scopes()::get)
            .filter(scope -> scope != null && scope.getP4kHiddenAt() == null)
            .map(scope -> scope(scope, primary, lookup))
            .toList();
    return new CatalogueAttested<>(scopes, contextOrigin.and(scopeIds.origin()));
  }

  /**
   * Reads one scope with its ladder.
   *
   * @param scope the scope
   * @param primary the context's attested primary scope id
   * @param lookup the rows it refers to
   * @return the scope's facts
   */
  @NotNull
  private static CatalogueFactionFacts.Scope scope(
      @NotNull ReputationScope scope,
      @NotNull CatalogueAttested<UUID> primary,
      @NotNull Lookup lookup) {
    P4kValueOrigins origins = scope.getP4kValueOrigins();
    return new CatalogueFactionFacts.Scope(
        scope.getP4kUuid(),
        CatalogueAttested.of(origins, P4kReportColumns.CLASS_NAME, scope.getClassName()),
        CatalogueAttested.of(origins, "scope_name", scope.getScopeName()),
        CatalogueAttested.of(origins, "initial_reputation", scope.getInitialReputation()),
        CatalogueAttested.of(origins, "reputation_ceiling", scope.getReputationCeiling()),
        new CatalogueAttested<>(scope.getId().equals(primary.value()), primary.origin()),
        CatalogueAttested.of(origins, "standing_ids", scope.getStandingIds())
            .map(ids -> ladder(ids, lookup)),
        scope.getP4kDeletedAt());
  }

  /**
   * Reads a ladder, lowest standing first, without the standings a review hid.
   *
   * @param ids the standings' ids, in the game files' order
   * @param lookup the rows they refer to
   * @return the standings' facts
   */
  @NotNull
  private static List<CatalogueFactionFacts.Standing> ladder(
      @NotNull List<UUID> ids, @NotNull Lookup lookup) {
    return ids.stream()
        .map(lookup.standings()::get)
        .filter(standing -> standing != null && standing.getP4kHiddenAt() == null)
        .sorted(ReputationStanding.LOWEST_FIRST)
        .map(CatalogueFactionReaderService::standing)
        .toList();
  }

  /**
   * Reads one standing.
   *
   * @param standing the standing
   * @return its facts
   */
  @NotNull
  private static CatalogueFactionFacts.Standing standing(@NotNull ReputationStanding standing) {
    P4kValueOrigins origins = standing.getP4kValueOrigins();
    return new CatalogueFactionFacts.Standing(
        standing.getP4kUuid(),
        CatalogueAttested.of(origins, P4kReportColumns.CLASS_NAME, standing.getClassName()),
        CatalogueAttested.of(origins, "record_name", standing.getRecordName()),
        CatalogueAttested.of(origins, "min_reputation", standing.getMinReputation()),
        CatalogueAttested.of(origins, "gated", standing.getGated()),
        CatalogueAttested.of(origins, "drift_reputation", standing.getDriftReputation()),
        CatalogueAttested.of(origins, "drift_time_hours", standing.getDriftTimeHours()),
        standing.getP4kDeletedAt());
  }

  /**
   * Reads perk lists, without those a review hid.
   *
   * @param ids the perk lists' ids, in the faction's order
   * @param lookup the rows they refer to
   * @return the perk lists' facts
   */
  @NotNull
  private static List<CatalogueFactionFacts.PerkList> perkLists(
      @NotNull List<UUID> ids, @NotNull Lookup lookup) {
    return ids.stream()
        .map(lookup.perkLists()::get)
        .filter(list -> list != null && list.getP4kHiddenAt() == null)
        .map(list ->
            new CatalogueFactionFacts.PerkList(
                list.getP4kUuid(),
                CatalogueAttested.of(
                    list.getP4kValueOrigins(), P4kReportColumns.CLASS_NAME, list.getClassName()),
                list.getPerks().stream().map(perk -> perk(perk, lookup)).toList(),
                list.getP4kDeletedAt()))
        .toList();
  }

  /**
   * Reads one perk without its texts.
   *
   * @param perk the stored perk
   * @param lookup the rows it refers to
   * @return its facts
   */
  @NotNull
  private static CatalogueFactionFacts.Perk perk(
      @NotNull ReputationPerk perk, @NotNull Lookup lookup) {
    UUID item = perk.rewardItemId();
    return new CatalogueFactionFacts.Perk(
        guidOf(lookup.scopes(), perk.scopeId()),
        guidOf(lookup.standings(), perk.standingId()),
        perk.perkType(),
        perk.perkName(),
        item,
        item == null ? null : lookup.itemGuids().get(item),
        originOf(perk.p4kValueOrigin()));
  }

  /**
   * Reads a game faction.
   *
   * @param faction the game faction
   * @param lookup the rows it refers to
   * @return its facts
   */
  @NotNull
  private static CatalogueFactionFacts.GameFaction gameFaction(
      @NotNull GameFaction faction, @NotNull Lookup lookup) {
    P4kValueOrigins origins = faction.getP4kValueOrigins();
    return new CatalogueFactionFacts.GameFaction(
        faction.getP4kUuid(),
        CatalogueAttested.of(origins, P4kReportColumns.CLASS_NAME, faction.getClassName()),
        CatalogueAttested.of(origins, "faction_type", faction.getFactionType())
            .map(GameFactionType::wireValue),
        CatalogueAttested.of(origins, "default_reaction", faction.getDefaultReaction())
            .map(GameFactionReaction::wireValue),
        CatalogueAttested.of(origins, "able_to_arrest", faction.getAbleToArrest()),
        CatalogueAttested.of(
            origins, "polices_lawful_trespass", faction.getPolicesLawfulTrespass()),
        CatalogueAttested.of(origins, "polices_criminality", faction.getPolicesCriminality()),
        CatalogueAttested.of(origins, "no_legal_rights", faction.getNoLegalRights()),
        CatalogueAttested.of(origins, "ally_ids", faction.getAllyIds())
            .map(ids -> guidsOf(ids, lookup.gameFactions())),
        CatalogueAttested.of(origins, "enemy_ids", faction.getEnemyIds())
            .map(ids -> guidsOf(ids, lookup.gameFactions())),
        faction.getFriendlyFire().stream()
            .map(override ->
                new CatalogueFactionFacts.FriendlyFire(
                    override.reaction() == null ? null : override.reaction().wireValue(),
                    override.allowFriendlyFire(),
                    originOf(override.p4kValueOrigin())))
            .toList(),
        CatalogueAttested.of(origins, "faction_reputation_id", faction.getFactionReputationId())
            .origin(),
        faction.getP4kDeletedAt());
  }

  /**
   * Maps row ids to their P4K GUIDs; an id without a row is left out.
   *
   * @param ids the ids
   * @param rows the rows by id
   * @param <T> the row type
   * @return the GUIDs, in the ids' order
   */
  @NotNull
  private static <T extends P4kKeyedRow> List<UUID> guidsOf(
      @NotNull List<UUID> ids, @NotNull Map<UUID, T> rows) {
    return ids.stream().map(id -> guidOf(rows, id)).filter(Objects::nonNull).toList();
  }

  /**
   * Returns the P4K GUID of a row by its id.
   *
   * @param rows the rows by id
   * @param id the id, or {@code null}
   * @param <T> the row type
   * @return the GUID, or {@code null} for no id or no such row
   */
  @Nullable
  private static <T extends P4kKeyedRow> UUID guidOf(
      @NotNull Map<UUID, T> rows, @Nullable UUID id) {
    T row = id == null ? null : rows.get(id);
    return row == null ? null : row.getP4kUuid();
  }

  /**
   * Reads a list entry's stored origin, fail-closed.
   *
   * @param origin the stored origin, or {@code null}
   * @return the origin, {@link P4kValueOrigin#ENCRYPTED} when none is stored
   */
  @NotNull
  private static P4kValueOrigin originOf(@Nullable P4kValueOrigin origin) {
    return origin == null ? P4kValueOrigin.ENCRYPTED : origin;
  }

  /**
   * The rows a faction refers to, each by its Basetool id.
   *
   * @param factions the faction reputations
   * @param contexts the reputation contexts
   * @param scopes the reputation scopes
   * @param standings the reputation standings
   * @param perkLists the perk lists
   * @param gameFactions the game factions
   * @param itemGuids the P4K GUIDs of the items perks reward, by item id
   */
  private record Lookup(
      @NotNull Map<UUID, FactionReputation> factions,
      @NotNull Map<UUID, ReputationContext> contexts,
      @NotNull Map<UUID, ReputationScope> scopes,
      @NotNull Map<UUID, ReputationStanding> standings,
      @NotNull Map<UUID, ReputationPerkList> perkLists,
      @NotNull Map<UUID, GameFaction> gameFactions,
      @NotNull Map<UUID, UUID> itemGuids) {}
}

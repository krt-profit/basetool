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

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueAttested;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueFactionFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigins;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * The bulk read of every faction reputation with its context's scopes, its perk lists and the game
 * factions it rates, each value with its attested origin (REQ-CATX-023, REQ-P4K-114).
 */
@ExtendWith(MockitoExtension.class)
class CatalogueFactionReaderServiceTest {

  private static final P4kValueOrigin OPEN = P4kValueOrigin.UNENCRYPTED;
  private static final P4kValueOrigin CLOSED = P4kValueOrigin.ENCRYPTED;
  private static final Instant HIDDEN = Instant.parse("2026-12-02T00:00:00Z");
  private static final Instant DELETED = Instant.parse("2026-12-01T00:00:00Z");
  private static final UUID REWARD_ITEM = UUID.randomUUID();
  private static final UUID REWARD_ITEM_GUID = UUID.randomUUID();

  @Mock private CatalogueFactionFactsRepository factions;

  @InjectMocks private CatalogueFactionReaderService service;

  private FactionReputation covalex;
  private FactionReputation ally;
  private ReputationContext context;
  private ReputationScope hauling;
  private ReputationScope bounty;
  private ReputationStanding neutral;
  private ReputationStanding rookie;
  private ReputationPerkList perks;
  private GameFaction rated;
  private GameFaction gameAlly;

  @BeforeEach
  void setUp() {
    neutral = standing("Standing_Neutral", 0L, null, null);
    neutral.setP4kValueOrigins(
        attest(
            attest(P4kValueOrigins.NONE, P4kReportColumns.CLASS_NAME, "Standing_Neutral"),
            "min_reputation",
            0L));
    rookie = standing("Standing_Rookie", 1500L, null, DELETED);
    ReputationStanding hiddenStanding = standing("Standing_Secret", 9000L, HIDDEN, null);
    hauling = scope("ReputationScope_Hauling", null, neutral, hiddenStanding, rookie);
    hauling.setP4kValueOrigins(
        attest(P4kValueOrigins.NONE, "standing_ids", hauling.getStandingIds()));
    bounty = scope("ReputationScope_Bounty", null);
    ReputationScope hiddenScope = scope("ReputationScope_Secret", HIDDEN);
    context = new ReputationContext();
    context.setId(UUID.randomUUID());
    context.setP4kUuid(UUID.randomUUID());
    context.setScopeIds(List.of(bounty.getId(), hiddenScope.getId(), hauling.getId()));
    context.setPrimaryScopeId(hauling.getId());
    context.setP4kValueOrigins(
        attest(
            attest(P4kValueOrigins.NONE, "scope_ids", context.getScopeIds()),
            "primary_scope_id",
            hauling.getId()));
    perks = perkList("PerkList_Covalex", null);
    perks.setPerks(
        List.of(
            perk(hauling.getId(), rookie.getId(), REWARD_ITEM, OPEN),
            perk(UUID.randomUUID(), null, null, null)));
    ReputationPerkList hiddenPerks = perkList("PerkList_Secret", HIDDEN);
    ally = faction("FactionReputation_Hurston", null);
    covalex = faction("FactionReputation_Covalex", context.getId());
    covalex.setRecordName("Covalex");
    covalex.setName("Covalex Shipping");
    covalex.setLawful(true);
    covalex.setNpc(true);
    covalex.setHostility(new FactionStandingRule("Personal", hauling.getId(), rookie.getId()));
    covalex.setAllyIds(List.of(ally.getId(), UUID.randomUUID()));
    covalex.setEarnedScopeIds(List.of(hauling.getId()));
    covalex.setPerkListIds(List.of(hiddenPerks.getId(), perks.getId()));
    covalex.setP4kHiddenAt(HIDDEN);
    P4kValueOrigins origins = P4kValueOrigins.NONE;
    origins = attest(origins, P4kReportColumns.CLASS_NAME, "FactionReputation_Covalex");
    origins = attest(origins, "lawful", true);
    origins = attest(origins, "context_id", context.getId());
    origins = attest(origins, "hostility", covalex.getHostility());
    origins = attest(origins, "ally_ids", covalex.getAllyIds());
    origins = attest(origins, "perk_list_ids", covalex.getPerkListIds());
    covalex.setP4kValueOrigins(origins);
    gameAlly = gameFaction("Hurston", null, null);
    rated = gameFaction("Covalex", covalex.getId(), null);
    rated.setFactionType(GameFactionType.LAWFUL);
    rated.setDefaultReaction(GameFactionReaction.NEUTRAL);
    rated.setAbleToArrest(false);
    rated.setAllyIds(List.of(gameAlly.getId(), UUID.randomUUID()));
    rated.setFriendlyFire(
        List.of(
            new GameFactionFriendlyFire(GameFactionReaction.FRIENDLY, false, OPEN),
            new GameFactionFriendlyFire(GameFactionReaction.HOSTILE, true, null)));
    rated.setP4kValueOrigins(
        attest(
            attest(P4kValueOrigins.NONE, "faction_type", GameFactionType.LAWFUL),
            "faction_reputation_id",
            covalex.getId()));
    GameFaction hiddenRated = gameFaction("Secret", covalex.getId(), HIDDEN);
    when(factions.findAllFactions()).thenReturn(List.of(covalex, ally));
    when(factions.findAllContexts()).thenReturn(List.of(context));
    when(factions.findAllScopes()).thenReturn(List.of(hauling, bounty, hiddenScope));
    when(factions.findAllStandings()).thenReturn(List.of(neutral, rookie, hiddenStanding));
    when(factions.findAllPerkLists()).thenReturn(List.of(perks, hiddenPerks));
    when(factions.findAllGameFactions()).thenReturn(List.of(gameAlly, rated, hiddenRated));
    when(factions.findItemGuids(Set.of(REWARD_ITEM)))
        .thenReturn(List.of(new CatalogueGuidId(REWARD_ITEM_GUID, REWARD_ITEM)));
  }

  @Test
  void aFactionCarriesItsFactsWithTheirOriginsAndItsLinksAsGuids() {
    CatalogueFactionFacts facts = service.allFactions().getFirst();

    assertThat(facts.id()).isEqualTo(covalex.getId());
    assertThat(facts.p4kUuid()).isEqualTo(covalex.getP4kUuid());
    assertThat(facts.className()).isEqualTo(attested("FactionReputation_Covalex", OPEN));
    assertThat(facts.recordName()).isEqualTo(attested("Covalex", CLOSED));
    assertThat(facts.lawful()).isEqualTo(attested(true, OPEN));
    assertThat(facts.npc()).isEqualTo(attested(true, CLOSED));
    assertThat(facts.contextGuid()).isEqualTo(attested(context.getP4kUuid(), OPEN));
    assertThat(facts.hostility())
        .isEqualTo(
            attested(
                new CatalogueFactionFacts.StandingRule(
                    "Personal", hauling.getP4kUuid(), rookie.getP4kUuid()),
                OPEN));
    assertThat(facts.allied()).isEqualTo(attested(null, CLOSED));
    assertThat(facts.allies())
        .isEqualTo(
            attested(
                List.of(new CatalogueFactionFacts.FactionLink(ally.getId(), ally.getP4kUuid())),
                OPEN));
    assertThat(facts.enemies()).isEqualTo(attested(List.of(), CLOSED));
    assertThat(facts.earnedScopeGuids()).isEqualTo(attested(List.of(hauling.getP4kUuid()), CLOSED));
    assertThat(facts.p4kHiddenAt()).isEqualTo(HIDDEN);
  }

  @Test
  void theScopesFollowTheContextsOrderWithoutHiddenScopesOrStandings() {
    CatalogueAttested<List<CatalogueFactionFacts.Scope>> scopes =
        service.allFactions().getFirst().scopes();

    assertThat(scopes.origin()).isEqualTo(OPEN);
    assertThat(scopes.value())
        .containsExactly(
            new CatalogueFactionFacts.Scope(
                bounty.getP4kUuid(),
                attested("ReputationScope_Bounty", CLOSED),
                attested(null, CLOSED),
                attested(null, CLOSED),
                attested(null, CLOSED),
                attested(false, OPEN),
                attested(List.of(), CLOSED),
                null),
            new CatalogueFactionFacts.Scope(
                hauling.getP4kUuid(),
                attested("ReputationScope_Hauling", CLOSED),
                attested(null, CLOSED),
                attested(null, CLOSED),
                attested(null, CLOSED),
                attested(true, OPEN),
                attested(
                    List.of(
                        new CatalogueFactionFacts.Standing(
                            neutral.getP4kUuid(),
                            attested("Standing_Neutral", OPEN),
                            attested(null, CLOSED),
                            attested(0L, OPEN),
                            attested(null, CLOSED),
                            attested(null, CLOSED),
                            attested(null, CLOSED),
                            null),
                        new CatalogueFactionFacts.Standing(
                            rookie.getP4kUuid(),
                            attested("Standing_Rookie", CLOSED),
                            attested(null, CLOSED),
                            attested(1500L, CLOSED),
                            attested(null, CLOSED),
                            attested(null, CLOSED),
                            attested(null, CLOSED),
                            DELETED)),
                    OPEN),
                null));
  }

  @Test
  void aLadderTheGameListsHighestFirstIsReadLowestFirst() {
    hauling.setStandingIds(List.of(rookie.getId(), neutral.getId()));

    CatalogueFactionFacts.Scope scope = service.allFactions().getFirst().scopes().value().getLast();

    assertThat(scope.standings().value())
        .extracting(CatalogueFactionFacts.Standing::guid)
        .containsExactly(neutral.getP4kUuid(), rookie.getP4kUuid());
  }

  @Test
  void thePerkListsFollowTheFactionsOrderWithoutHiddenListsAndEachPerkKeepsItsOrigin() {
    CatalogueAttested<List<CatalogueFactionFacts.PerkList>> lists =
        service.allFactions().getFirst().perkLists();

    assertThat(lists.origin()).isEqualTo(OPEN);
    assertThat(lists.value())
        .containsExactly(
            new CatalogueFactionFacts.PerkList(
                perks.getP4kUuid(),
                attested("PerkList_Covalex", CLOSED),
                List.of(
                    new CatalogueFactionFacts.Perk(
                        hauling.getP4kUuid(),
                        rookie.getP4kUuid(),
                        "SPerkParamsItem",
                        "Perk_Covalex",
                        REWARD_ITEM,
                        REWARD_ITEM_GUID,
                        OPEN),
                    new CatalogueFactionFacts.Perk(
                        null, null, "SPerkParamsItem", "Perk_Covalex", null, null, CLOSED)),
                null));
  }

  @Test
  void theGameFactionsAFactionRatesComeWithoutTheHiddenOnesAndWithTheirLinksAsGuids() {
    List<CatalogueFactionFacts.GameFaction> games = service.allFactions().getFirst().gameFactions();

    assertThat(games)
        .containsExactly(
            new CatalogueFactionFacts.GameFaction(
                rated.getP4kUuid(),
                attested("Covalex", CLOSED),
                attested("Lawful", OPEN),
                attested("Neutral", CLOSED),
                attested(false, CLOSED),
                attested(null, CLOSED),
                attested(null, CLOSED),
                attested(null, CLOSED),
                attested(List.of(gameAlly.getP4kUuid()), CLOSED),
                attested(List.of(), CLOSED),
                List.of(
                    new CatalogueFactionFacts.FriendlyFire("Friendly", false, OPEN),
                    new CatalogueFactionFacts.FriendlyFire("Hostile", true, CLOSED)),
                OPEN,
                null));
  }

  @Test
  void aFactionWithoutAContextHasNoScopesAndRatesNoGameFaction() {
    CatalogueFactionFacts facts = service.allFactions().get(1);

    assertThat(facts.id()).isEqualTo(ally.getId());
    assertThat(facts.contextGuid().value()).isNull();
    assertThat(facts.scopes()).isEqualTo(attested(List.of(), CLOSED));
    assertThat(facts.hostility().value()).isNull();
    assertThat(facts.perkLists()).isEqualTo(attested(List.of(), CLOSED));
    assertThat(facts.gameFactions()).isEmpty();
  }

  private static P4kValueOrigins attest(P4kValueOrigins origins, String column, Object value) {
    return origins.confirm(column, value, value, OPEN);
  }

  private static <T> CatalogueAttested<T> attested(@Nullable T value, P4kValueOrigin origin) {
    return new CatalogueAttested<>(value, origin);
  }

  private static FactionReputation faction(String className, @Nullable UUID contextId) {
    FactionReputation row = new FactionReputation();
    row.setId(UUID.randomUUID());
    row.setP4kUuid(UUID.randomUUID());
    row.setClassName(className);
    row.setContextId(contextId);
    return row;
  }

  private static ReputationScope scope(
      String className, @Nullable Instant hiddenAt, ReputationStanding... ladder) {
    ReputationScope row = new ReputationScope();
    row.setId(UUID.randomUUID());
    row.setP4kUuid(UUID.randomUUID());
    row.setClassName(className);
    row.setStandingIds(Arrays.stream(ladder).map(ReputationStanding::getId).toList());
    row.setP4kHiddenAt(hiddenAt);
    return row;
  }

  private static ReputationStanding standing(
      String className,
      Long minReputation,
      @Nullable Instant hiddenAt,
      @Nullable Instant deletedAt) {
    ReputationStanding row = new ReputationStanding();
    row.setId(UUID.randomUUID());
    row.setP4kUuid(UUID.randomUUID());
    row.setClassName(className);
    row.setMinReputation(minReputation);
    row.setP4kHiddenAt(hiddenAt);
    row.setP4kDeletedAt(deletedAt);
    return row;
  }

  private static ReputationPerkList perkList(String className, @Nullable Instant hiddenAt) {
    ReputationPerkList row = new ReputationPerkList();
    row.setId(UUID.randomUUID());
    row.setP4kUuid(UUID.randomUUID());
    row.setClassName(className);
    row.setP4kHiddenAt(hiddenAt);
    return row;
  }

  private static ReputationPerk perk(
      UUID scopeId,
      @Nullable UUID standingId,
      @Nullable UUID rewardItemId,
      @Nullable P4kValueOrigin origin) {
    return new ReputationPerk(
        scopeId,
        standingId,
        "SPerkParamsItem",
        "Perk_Covalex",
        "Covalex Jacket",
        "Covalex-Jacke",
        "A jacket.",
        "Eine Jacke.",
        rewardItemId,
        origin);
  }

  private static GameFaction gameFaction(
      String className, @Nullable UUID factionReputationId, @Nullable Instant hiddenAt) {
    GameFaction row = new GameFaction();
    row.setId(UUID.randomUUID());
    row.setP4kUuid(UUID.randomUUID());
    row.setClassName(className);
    row.setFactionReputationId(factionReputationId);
    row.setP4kHiddenAt(hiddenAt);
    return row;
  }
}

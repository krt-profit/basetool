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

package de.greluc.krt.profit.basetool.backend.exchange.internal.catalog;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueAttested;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueCorrection;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueCorrectionReader;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueDisplayNameReader;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueFactionFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueFactionReader;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogCorrectionDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogCorrectionPublicDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogFactionDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogFactionLinkDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogFactionPerkDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogFactionPerkListDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogFactionPerkListPublicDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogFactionPerkPublicDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogFactionPublicDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogFactionScopeDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogFactionScopePublicDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogFactionStandingDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogFactionStandingPublicDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogFactionStandingRuleDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogGameFactionDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogGameFactionFriendlyFireDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogGameFactionPublicDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogRetiredDto;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.BooleanNode;
import tools.jackson.databind.node.LongNode;
import tools.jackson.databind.node.StringNode;

/**
 * The factions domain's rows in both variants (REQ-CATX-002, REQ-CATX-015, REQ-CATX-023, ADR-0468).
 */
@ExtendWith(MockitoExtension.class)
class ExchangeCatalogFactionRowsTest {

  private static final P4kValueOrigin OPEN = P4kValueOrigin.UNENCRYPTED;
  private static final P4kValueOrigin CLOSED = P4kValueOrigin.ENCRYPTED;
  private static final Instant P4K_DELETED = Instant.parse("2026-12-01T00:00:00Z");
  private static final Instant P4K_HIDDEN = Instant.parse("2026-12-02T00:00:00Z");
  private static final Instant CORRECTED = Instant.parse("2026-12-10T08:00:00Z");
  private static final UUID CONTEXT_GUID = UUID.randomUUID();
  private static final UUID ALLY = UUID.randomUUID();
  private static final UUID ALLY_GUID = UUID.randomUUID();
  private static final UUID SCOPE_GUID = UUID.randomUUID();
  private static final UUID OTHER_SCOPE_GUID = UUID.randomUUID();
  private static final UUID NEUTRAL_GUID = UUID.randomUUID();
  private static final UUID ROOKIE_GUID = UUID.randomUUID();
  private static final UUID HOSTILE_GUID = UUID.randomUUID();
  private static final UUID PERK_LIST_GUID = UUID.randomUUID();
  private static final UUID REWARD = UUID.randomUUID();
  private static final UUID REWARD_GUID = UUID.randomUUID();
  private static final UUID GAME_FACTION_GUID = UUID.randomUUID();
  private static final UUID GAME_ALLY_GUID = UUID.randomUUID();

  @Mock private CatalogueFactionReader reader;
  @Mock private CatalogueDisplayNameReader names;
  @Mock private CatalogueCorrectionReader corrections;

  @Test
  void theDomainIsFactionsAndItHasNoRedirects() {
    ExchangeCatalogFactionRows rows = rows();

    assertThat(rows.domain()).isEqualTo(ExchangeCatalogDomain.FACTIONS);
    assertThat(rows.domain().getSlug()).isEqualTo("factions");
    assertThat(rows.redirectKind()).isEmpty();
  }

  @Test
  void aMemberRowCarriesEveryValueWithItsEnglishDisplayNames() {
    CatalogueFactionFacts faction = faction(CLOSED, null, null);
    when(reader.allFactions()).thenReturn(List.of(faction));
    when(names.reputationNames()).thenReturn(names(faction));

    ExchangeCatalogFactionDto member = memberRows().getFirst();

    assertThat(member.bt()).isEqualTo(faction.id());
    assertThat(member.guid()).isEqualTo(faction.p4kUuid());
    assertThat(member.retired()).isNull();
    assertThat(member.visibleInBasetool()).isTrue();
    assertThat(member.sources()).containsExactly("P4K");
    assertThat(member.className()).isEqualTo("FactionReputation_Covalex");
    assertThat(member.recordName()).isEqualTo("Covalex");
    assertThat(member.name()).isEqualTo("Covalex Shipping");
    assertThat(member.lawful()).isTrue();
    assertThat(member.npc()).isTrue();
    assertThat(member.contextGuid()).isEqualTo(CONTEXT_GUID);
    assertThat(member.hostility())
        .isEqualTo(new ExchangeCatalogFactionStandingRuleDto("Personal", SCOPE_GUID, HOSTILE_GUID));
    assertThat(member.allied()).isNull();
    assertThat(member.allies()).containsExactly(new ExchangeCatalogFactionLinkDto(ALLY, ALLY_GUID));
    assertThat(member.enemies()).isEmpty();
    assertThat(member.earnedScopeGuids()).containsExactly(SCOPE_GUID);
    assertThat(member.scopes())
        .containsExactly(
            new ExchangeCatalogFactionScopeDto(
                SCOPE_GUID,
                "ReputationScope_Hauling",
                "Hauling",
                "hauling",
                0L,
                120_000L,
                true,
                List.of(
                    new ExchangeCatalogFactionStandingDto(
                        NEUTRAL_GUID,
                        "Standing_Neutral",
                        "Neutral",
                        "Neutral",
                        0L,
                        false,
                        0L,
                        null),
                    new ExchangeCatalogFactionStandingDto(
                        ROOKIE_GUID, "Standing_Rookie", "Rookie", null, 1500L, true, -50L, 24.0))),
            new ExchangeCatalogFactionScopeDto(
                OTHER_SCOPE_GUID,
                "ReputationScope_Bounty",
                null,
                null,
                null,
                null,
                false,
                List.of()));
    assertThat(member.perkLists())
        .containsExactly(
            new ExchangeCatalogFactionPerkListDto(
                PERK_LIST_GUID,
                "PerkList_Covalex",
                List.of(
                    new ExchangeCatalogFactionPerkDto(
                        SCOPE_GUID,
                        ROOKIE_GUID,
                        "Item",
                        "Perk_Jacket",
                        "Covalex Jacket",
                        REWARD,
                        REWARD_GUID),
                    new ExchangeCatalogFactionPerkDto(
                        SCOPE_GUID, NEUTRAL_GUID, "Item", "Perk_Hidden", null, null, null))));
    assertThat(member.gameFactions())
        .containsExactly(
            new ExchangeCatalogGameFactionDto(
                GAME_FACTION_GUID,
                "Covalex",
                "Covalex",
                "Lawful",
                "Neutral",
                false,
                true,
                false,
                false,
                List.of(GAME_ALLY_GUID),
                List.of(),
                List.of(
                    new ExchangeCatalogGameFactionFriendlyFireDto("Friendly", false),
                    new ExchangeCatalogGameFactionFriendlyFireDto("Hostile", true))));
    assertThat(member.corrections()).isEmpty();
  }

  @Test
  void aHiddenFactionIsRetiredAndADeletedOneIsKept() {
    CatalogueFactionFacts hidden = faction(CLOSED, P4K_DELETED, P4K_HIDDEN);
    CatalogueFactionFacts deleted = faction(CLOSED, P4K_DELETED, null);
    when(reader.allFactions()).thenReturn(List.of(hidden, deleted));
    when(names.reputationNames()).thenReturn(names(hidden));

    List<ExchangeCatalogFactionDto> members = memberRows();

    assertThat(members)
        .filteredOn(row -> row.bt().equals(hidden.id()))
        .extracting(ExchangeCatalogFactionDto::retired)
        .containsExactly(new ExchangeCatalogRetiredDto("P4K_HIDDEN", P4K_HIDDEN));
    assertThat(members)
        .filteredOn(row -> row.bt().equals(deleted.id()))
        .extracting(ExchangeCatalogFactionDto::retired)
        .containsExactly(new ExchangeCatalogRetiredDto("P4K_DELETED", P4K_DELETED));
  }

  @Test
  void aPublicRowCarriesOnlyTheUnencryptedValuesAndNoDisplayName() {
    CatalogueFactionFacts faction = faction(OPEN, null, null);
    when(reader.allFactions()).thenReturn(List.of(faction));

    ExchangeCatalogFactionPublicDto row = publicRows().getFirst();

    assertThat(row.bt()).isEqualTo(faction.id());
    assertThat(row.guid()).isEqualTo(faction.p4kUuid());
    assertThat(row.retired()).isNull();
    assertThat(row.className()).isEqualTo("FactionReputation_Covalex");
    assertThat(row.recordName()).isEqualTo("Covalex");
    assertThat(row.lawful()).isTrue();
    assertThat(row.npc()).isNull();
    assertThat(row.contextGuid()).isEqualTo(CONTEXT_GUID);
    assertThat(row.allies()).containsExactly(new ExchangeCatalogFactionLinkDto(ALLY, ALLY_GUID));
    assertThat(row.scopes())
        .containsExactly(
            new ExchangeCatalogFactionScopePublicDto(
                SCOPE_GUID,
                "ReputationScope_Hauling",
                "hauling",
                0L,
                120_000L,
                true,
                List.of(
                    new ExchangeCatalogFactionStandingPublicDto(
                        NEUTRAL_GUID, "Standing_Neutral", "Neutral", 0L, false, 0L, null),
                    new ExchangeCatalogFactionStandingPublicDto(
                        ROOKIE_GUID, "Standing_Rookie", "Rookie", 1500L, true, -50L, 24.0))),
            new ExchangeCatalogFactionScopePublicDto(
                OTHER_SCOPE_GUID, "ReputationScope_Bounty", null, null, null, false, List.of()));
    assertThat(row.perkLists())
        .containsExactly(
            new ExchangeCatalogFactionPerkListPublicDto(
                PERK_LIST_GUID,
                "PerkList_Covalex",
                List.of(
                    new ExchangeCatalogFactionPerkPublicDto(
                        SCOPE_GUID, ROOKIE_GUID, "Item", "Perk_Jacket", REWARD, REWARD_GUID))));
    assertThat(row.gameFactions())
        .containsExactly(
            new ExchangeCatalogGameFactionPublicDto(
                GAME_FACTION_GUID,
                "Covalex",
                "Lawful",
                "Neutral",
                false,
                true,
                false,
                false,
                List.of(GAME_ALLY_GUID),
                List.of(),
                List.of(new ExchangeCatalogGameFactionFriendlyFireDto("Friendly", false))));
    verifyNoInteractions(names);
  }

  @Test
  void theScopesPerkListsAndGameFactionsStayOutOfThePublicRowUnlessTheirLinksAreAttested() {
    CatalogueFactionFacts open = faction(OPEN, null, null);
    CatalogueFactionFacts faction =
        new CatalogueFactionFacts(
            open.id(),
            open.p4kUuid(),
            open.className(),
            open.recordName(),
            open.lawful(),
            open.npc(),
            open.contextGuid(),
            open.hostility(),
            open.allied(),
            open.allies(),
            open.enemies(),
            open.earnedScopeGuids(),
            attested(open.scopes().value(), CLOSED),
            attested(open.perkLists().value(), CLOSED),
            List.of(gameFaction(OPEN, CLOSED)),
            null,
            null);
    when(reader.allFactions()).thenReturn(List.of(faction));

    ExchangeCatalogFactionPublicDto row = publicRows().getFirst();

    assertThat(row.scopes()).isEmpty();
    assertThat(row.perkLists()).isEmpty();
    assertThat(row.gameFactions()).isEmpty();
  }

  @Test
  void aFactionWithoutAnUnencryptedValueAndAHiddenFactionHoldNoPublicRow() {
    CatalogueFactionFacts encrypted = faction(CLOSED, null, null);
    CatalogueFactionFacts hidden = faction(OPEN, null, P4K_HIDDEN);
    CatalogueFactionFacts deleted = faction(OPEN, P4K_DELETED, null);
    when(reader.allFactions()).thenReturn(List.of(encrypted, hidden, deleted));

    assertThat(publicRows())
        .singleElement()
        .satisfies(row -> {
          assertThat(row.bt()).isEqualTo(deleted.id());
          assertThat(row.retired())
              .isEqualTo(new ExchangeCatalogRetiredDto("P4K_DELETED", P4K_DELETED));
        });
  }

  @Test
  void theCorrectionsOfEveryRecordAreMarkedWhereTheMemberRowCarriesThem() {
    CatalogueFactionFacts faction = faction(CLOSED, null, null);
    when(reader.allFactions()).thenReturn(List.of(faction));
    when(names.reputationNames()).thenReturn(names(faction));
    stubCorrections(faction);

    ExchangeCatalogFactionDto member = memberRows().getFirst();

    assertThat(member.corrections())
        .extracting(ExchangeCatalogCorrectionDto::pointer)
        .containsExactly(
            "/lawful",
            "/hostility/standingGuid",
            "/allies",
            "/scopes/1/reputationCeiling",
            "/scopes/0/standings/1/minReputation",
            "/gameFactions/0/ableToArrest");
  }

  @Test
  void thePublicRowMarksOnlyTheCorrectionsOfTheValuesItDelivers() {
    CatalogueFactionFacts faction = faction(OPEN, null, null);
    when(reader.allFactions()).thenReturn(List.of(faction));
    stubCorrections(faction);

    ExchangeCatalogFactionPublicDto row = publicRows().getFirst();

    assertThat(row.corrections())
        .extracting(ExchangeCatalogCorrectionPublicDto::pointer)
        .containsExactly(
            "/lawful",
            "/hostility/standingGuid",
            "/allies",
            "/scopes/0/standings/1/minReputation",
            "/gameFactions/0/ableToArrest");
  }

  private void stubCorrections(CatalogueFactionFacts faction) {
    when(corrections.appliedCorrections(CatalogueCorrectionReader.Kind.FACTION_REPUTATION))
        .thenReturn(
            Map.of(
                faction.p4kUuid(),
                List.of(
                    correction("lawful", null, BooleanNode.FALSE),
                    correction("hostility.standingGuid", null, StringNode.valueOf("x")),
                    correction("allyGuids", 0, StringNode.valueOf(ALLY_GUID.toString())),
                    correction("name", null, StringNode.valueOf("Text")))));
    when(corrections.appliedCorrections(CatalogueCorrectionReader.Kind.REPUTATION_SCOPE))
        .thenReturn(
            Map.of(
                OTHER_SCOPE_GUID,
                List.of(correction("reputationCeiling", null, LongNode.valueOf(5000)))));
    when(corrections.appliedCorrections(CatalogueCorrectionReader.Kind.REPUTATION_STANDING))
        .thenReturn(
            Map.of(
                ROOKIE_GUID,
                List.of(
                    correction("minReputation", null, LongNode.valueOf(1000)),
                    correction("perkDescription", null, StringNode.valueOf("Text")))));
    when(corrections.appliedCorrections(CatalogueCorrectionReader.Kind.GAME_FACTION))
        .thenReturn(
            Map.of(
                GAME_FACTION_GUID,
                List.of(
                    correction("ableToArrest", null, BooleanNode.TRUE),
                    correction("name", null, StringNode.valueOf("Text")))));
  }

  private ExchangeCatalogFactionRows rows() {
    return new ExchangeCatalogFactionRows(reader, names, corrections);
  }

  private List<ExchangeCatalogFactionDto> memberRows() {
    return rows().rows(ExchangeCatalogVariant.MEMBER).stream()
        .map(ExchangeCatalogFactionDto.class::cast)
        .toList();
  }

  private List<ExchangeCatalogFactionPublicDto> publicRows() {
    return rows().rows(ExchangeCatalogVariant.PUBLIC).stream()
        .map(ExchangeCatalogFactionPublicDto.class::cast)
        .toList();
  }

  /** The names of the faction, its first scope, its neutral rung, one perk and the game faction. */
  private static CatalogueDisplayNameReader.ReputationNames names(CatalogueFactionFacts faction) {
    List<String> perkNames = new ArrayList<>();
    perkNames.add("Covalex Jacket");
    perkNames.add(null);
    return new CatalogueDisplayNameReader.ReputationNames(
        Map.of(faction.p4kUuid(), "Covalex Shipping"),
        Map.of(SCOPE_GUID, "Hauling"),
        Map.of(NEUTRAL_GUID, "Neutral"),
        Map.of(PERK_LIST_GUID, perkNames),
        Map.of(GAME_FACTION_GUID, "Covalex"));
  }

  /**
   * Builds a faction with one ally whose context holds a primary scope with a two-rung ladder and a
   * second scope without a ladder, a perk list and a rated game faction. Every value carries {@code
   * origin} but {@code npc}, most values of the second scope, the second perk and the second
   * friendly-fire override, which are encrypted.
   */
  private static CatalogueFactionFacts faction(
      P4kValueOrigin origin, @Nullable Instant p4kDeletedAt, @Nullable Instant p4kHiddenAt) {
    return new CatalogueFactionFacts(
        UUID.randomUUID(),
        UUID.randomUUID(),
        attested("FactionReputation_Covalex", origin),
        attested("Covalex", origin),
        attested(true, origin),
        attested(true, CLOSED),
        attested(CONTEXT_GUID, origin),
        attested(
            new CatalogueFactionFacts.StandingRule("Personal", SCOPE_GUID, HOSTILE_GUID), origin),
        attested(null, origin),
        attested(List.of(new CatalogueFactionFacts.FactionLink(ALLY, ALLY_GUID)), origin),
        attested(List.of(), origin),
        attested(List.of(SCOPE_GUID), origin),
        attested(
            List.of(
                new CatalogueFactionFacts.Scope(
                    SCOPE_GUID,
                    attested("ReputationScope_Hauling", origin),
                    attested("hauling", origin),
                    attested(0L, origin),
                    attested(120_000L, origin),
                    attested(true, origin),
                    attested(
                        List.of(
                            standing(NEUTRAL_GUID, "Neutral", 0L, false, 0L, null, origin),
                            standing(ROOKIE_GUID, "Rookie", 1500L, true, -50L, 24.0, origin)),
                        origin),
                    null),
                new CatalogueFactionFacts.Scope(
                    OTHER_SCOPE_GUID,
                    attested("ReputationScope_Bounty", origin),
                    attested(null, CLOSED),
                    attested(null, CLOSED),
                    attested(null, CLOSED),
                    attested(false, origin),
                    attested(List.of(), CLOSED),
                    null)),
            origin),
        attested(
            List.of(
                new CatalogueFactionFacts.PerkList(
                    PERK_LIST_GUID,
                    attested("PerkList_Covalex", origin),
                    List.of(
                        new CatalogueFactionFacts.Perk(
                            SCOPE_GUID,
                            ROOKIE_GUID,
                            "Item",
                            "Perk_Jacket",
                            REWARD,
                            REWARD_GUID,
                            origin),
                        new CatalogueFactionFacts.Perk(
                            SCOPE_GUID, NEUTRAL_GUID, "Item", "Perk_Hidden", null, null, CLOSED)),
                    null)),
            origin),
        List.of(gameFaction(origin, origin)),
        p4kDeletedAt,
        p4kHiddenAt);
  }

  private static CatalogueFactionFacts.Standing standing(
      UUID guid,
      String recordName,
      long minReputation,
      boolean gated,
      long driftReputation,
      @Nullable Double driftTimeHours,
      P4kValueOrigin origin) {
    return new CatalogueFactionFacts.Standing(
        guid,
        attested("Standing_" + recordName, origin),
        attested(recordName, origin),
        attested(minReputation, origin),
        attested(gated, origin),
        attested(driftReputation, origin),
        attested(driftTimeHours, origin),
        null);
  }

  private static CatalogueFactionFacts.GameFaction gameFaction(
      P4kValueOrigin origin, P4kValueOrigin linkOrigin) {
    return new CatalogueFactionFacts.GameFaction(
        GAME_FACTION_GUID,
        attested("Covalex", origin),
        attested("Lawful", origin),
        attested("Neutral", origin),
        attested(false, origin),
        attested(true, origin),
        attested(false, origin),
        attested(false, origin),
        attested(List.of(GAME_ALLY_GUID), origin),
        attested(List.of(), origin),
        List.of(
            new CatalogueFactionFacts.FriendlyFire("Friendly", false, origin),
            new CatalogueFactionFacts.FriendlyFire("Hostile", true, CLOSED)),
        linkOrigin,
        null);
  }

  private static <T> CatalogueAttested<T> attested(@Nullable T value, P4kValueOrigin origin) {
    return new CatalogueAttested<>(value, origin);
  }

  private static CatalogueCorrection correction(
      String path, @Nullable Integer index, JsonNode raw) {
    return new CatalogueCorrection(
        path,
        index,
        raw,
        CORRECTED,
        CatalogueCorrection.State.ACTIVE,
        CatalogueCorrection.Source.CURATOR,
        "Korrigiert.",
        "Corrected.",
        null,
        null);
  }
}

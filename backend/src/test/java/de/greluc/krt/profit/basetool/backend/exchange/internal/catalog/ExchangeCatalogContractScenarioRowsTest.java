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

import static de.greluc.krt.profit.basetool.backend.exchange.internal.catalog.CatalogRowsOf.rowsOf;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueAttested;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueContractReader;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueContractScenarioFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueCorrection;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueCorrectionReader;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogContractScenarioDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogContractScenarioPublicDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogContractScenarioTierDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogCorrectionDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogCorrectionPublicDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogPoolLinkDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogRetiredDto;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.LongNode;
import tools.jackson.databind.node.StringNode;

/**
 * The contract scenarios domain's rows in both variants (REQ-CATX-002, REQ-CATX-015, REQ-CATX-022).
 */
@ExtendWith(MockitoExtension.class)
class ExchangeCatalogContractScenarioRowsTest {

  private static final Instant P4K_DELETED = Instant.parse("2026-12-01T00:00:00Z");
  private static final Instant P4K_HIDDEN = Instant.parse("2026-12-02T00:00:00Z");
  private static final Instant CORRECTED = Instant.parse("2026-12-10T08:00:00Z");
  private static final UUID GAME_FACTION_GUID = UUID.randomUUID();
  private static final UUID FACTION = UUID.randomUUID();
  private static final UUID FACTION_GUID = UUID.randomUUID();
  private static final UUID POOL = UUID.randomUUID();
  private static final UUID POOL_GUID = UUID.randomUUID();
  private static final UUID OTHER_POOL_GUID = UUID.randomUUID();

  @Mock private CatalogueContractReader reader;
  @Mock private CatalogueCorrectionReader corrections;

  @Test
  void theDomainIsContractScenariosAndItHasNoRedirects() {
    ExchangeCatalogContractScenarioRows rows =
        new ExchangeCatalogContractScenarioRows(reader, corrections);

    assertThat(rows.domain()).isEqualTo(ExchangeCatalogDomain.CONTRACT_SCENARIOS);
    assertThat(rows.domain().getSlug()).isEqualTo("contract-scenarios");
    assertThat(rows.redirectKind()).isEmpty();
  }

  @Test
  void aMemberRowCarriesEveryTierInOrderWhateverItsOrigin() {
    CatalogueContractScenarioFacts scenario =
        scenario(P4kValueOrigin.ENCRYPTED, P4kValueOrigin.ENCRYPTED, null, null);
    when(reader.allScenarios()).thenReturn(List.of(scenario));

    ExchangeCatalogContractScenarioDto member = memberRows().getFirst();

    assertThat(member.bt()).isEqualTo(scenario.id());
    assertThat(member.guid()).isEqualTo(scenario.p4kUuid());
    assertThat(member.retired()).isNull();
    assertThat(member.visibleInBasetool()).isTrue();
    assertThat(member.sources()).containsExactly("P4K");
    assertThat(member.className()).isEqualTo("ContractScenario_Hauling");
    assertThat(member.recordPath()).isEqualTo("scenarios/hauling.xml");
    assertThat(member.tiers()).containsExactly(firstTier(), secondTier());
    assertThat(member.corrections()).isEmpty();
  }

  @Test
  void aHiddenScenarioIsRetiredAndNotPublicWhileADeletedOneStaysPublic() {
    CatalogueContractScenarioFacts hidden =
        scenario(P4kValueOrigin.UNENCRYPTED, P4kValueOrigin.UNENCRYPTED, P4K_DELETED, P4K_HIDDEN);
    CatalogueContractScenarioFacts deleted =
        scenario(P4kValueOrigin.UNENCRYPTED, P4kValueOrigin.UNENCRYPTED, P4K_DELETED, null);
    when(reader.allScenarios()).thenReturn(List.of(hidden, deleted));

    assertThat(memberRows())
        .filteredOn(row -> row.bt().equals(hidden.id()))
        .extracting(ExchangeCatalogContractScenarioDto::retired)
        .containsExactly(new ExchangeCatalogRetiredDto("P4K_HIDDEN", P4K_HIDDEN));
    assertThat(publicRows())
        .extracting(ExchangeCatalogContractScenarioPublicDto::bt)
        .containsExactly(deleted.id());
  }

  @Test
  void aPublicRowCarriesOnlyAttestedValuesAndTiers() {
    CatalogueContractScenarioFacts open =
        scenario(P4kValueOrigin.UNENCRYPTED, P4kValueOrigin.ENCRYPTED, null, null);
    CatalogueContractScenarioFacts closed =
        scenario(P4kValueOrigin.ENCRYPTED, P4kValueOrigin.ENCRYPTED, null, null);
    CatalogueContractScenarioFacts tierOnly =
        scenario(P4kValueOrigin.ENCRYPTED, P4kValueOrigin.UNENCRYPTED, null, null);
    when(reader.allScenarios()).thenReturn(List.of(open, closed, tierOnly));

    List<ExchangeCatalogContractScenarioPublicDto> rows = publicRows();

    assertThat(rows)
        .extracting(ExchangeCatalogContractScenarioPublicDto::bt)
        .containsExactlyInAnyOrder(open.id(), tierOnly.id());
    ExchangeCatalogContractScenarioPublicDto first = publicRow(rows, open.id());
    assertThat(first.className()).isEqualTo("ContractScenario_Hauling");
    assertThat(first.tiers()).containsExactly(firstTier());
    ExchangeCatalogContractScenarioPublicDto second = publicRow(rows, tierOnly.id());
    assertThat(second.className()).isNull();
    assertThat(second.recordPath()).isNull();
    assertThat(second.tiers()).containsExactly(secondTier());
  }

  @Test
  void theCorrectionsOfTheScenarioAreMarkedAtTheTiersEachVariantDelivers() {
    CatalogueContractScenarioFacts scenario =
        scenario(P4kValueOrigin.ENCRYPTED, P4kValueOrigin.UNENCRYPTED, null, null);
    when(reader.allScenarios()).thenReturn(List.of(scenario));
    when(corrections.appliedCorrections(CatalogueCorrectionReader.Kind.CONTRACT_SCENARIO))
        .thenReturn(
            Map.of(
                scenario.p4kUuid(),
                List.of(
                    correction("className", null, StringNode.valueOf("Other")),
                    correction(
                        "factionTiers[0].progressions[0].tiers[1].minPoints",
                        null,
                        LongNode.valueOf(400)),
                    correction(
                        "factionTiers[0].progressions[0].tiers[1].blueprintPoolGuids",
                        0,
                        StringNode.valueOf(OTHER_POOL_GUID.toString())),
                    correction(
                        "factionTiers[0].progressions[0].completionType",
                        null,
                        StringNode.valueOf("Count")),
                    correction("factionTiers[0].pointsAsPercent", null, LongNode.valueOf(1)))));

    ExchangeCatalogContractScenarioDto member = memberRows().getFirst();
    ExchangeCatalogContractScenarioPublicDto publicRow = publicRows().getFirst();

    assertThat(member.corrections())
        .extracting(ExchangeCatalogCorrectionDto::pointer)
        .containsExactly(
            "/className",
            "/tiers/1/minPoints",
            "/tiers/1/blueprintPools",
            "/tiers/0/completionType",
            "/tiers/0/pointsAsPercent");
    assertThat(publicRow.corrections())
        .extracting(ExchangeCatalogCorrectionPublicDto::pointer)
        .containsExactly(
            "/tiers/0/minPoints",
            "/tiers/0/blueprintPools",
            "/tiers/0/completionType",
            "/tiers/0/pointsAsPercent");
  }

  private List<ExchangeCatalogContractScenarioDto> memberRows() {
    return rowsOf(
        new ExchangeCatalogContractScenarioRows(reader, corrections),
        ExchangeCatalogVariant.MEMBER,
        ExchangeCatalogContractScenarioDto.class);
  }

  private List<ExchangeCatalogContractScenarioPublicDto> publicRows() {
    return rowsOf(
        new ExchangeCatalogContractScenarioRows(reader, corrections),
        ExchangeCatalogVariant.PUBLIC,
        ExchangeCatalogContractScenarioPublicDto.class);
  }

  private static ExchangeCatalogContractScenarioPublicDto publicRow(
      List<ExchangeCatalogContractScenarioPublicDto> rows, UUID id) {
    return rows.stream().filter(row -> row.bt().equals(id)).findFirst().orElseThrow();
  }

  private static ExchangeCatalogContractScenarioTierDto firstTier() {
    return new ExchangeCatalogContractScenarioTierDto(
        0,
        GAME_FACTION_GUID,
        FACTION,
        FACTION_GUID,
        false,
        0,
        "Points",
        1.0,
        0,
        0L,
        1L,
        "None",
        List.of(new ExchangeCatalogPoolLinkDto(POOL, POOL_GUID)));
  }

  private static ExchangeCatalogContractScenarioTierDto secondTier() {
    return new ExchangeCatalogContractScenarioTierDto(
        0,
        GAME_FACTION_GUID,
        FACTION,
        FACTION_GUID,
        false,
        0,
        "Points",
        1.0,
        1,
        500L,
        1L,
        "Badge_Silver",
        List.of(new ExchangeCatalogPoolLinkDto(null, OTHER_POOL_GUID)));
  }

  /**
   * Builds a scenario of one faction with one progression of two tiers: the record name and path
   * and the first tier carry {@code origin}, the second tier carries {@code secondTier}.
   */
  private static CatalogueContractScenarioFacts scenario(
      P4kValueOrigin origin,
      P4kValueOrigin secondTier,
      @Nullable Instant p4kDeletedAt,
      @Nullable Instant p4kHiddenAt) {
    return new CatalogueContractScenarioFacts(
        UUID.randomUUID(),
        UUID.randomUUID(),
        new CatalogueAttested<>("ContractScenario_Hauling", origin),
        new CatalogueAttested<>("scenarios/hauling.xml", origin),
        List.of(
            tier(
                0,
                0L,
                "None",
                new CatalogueContractScenarioFacts.PoolLink(POOL_GUID, POOL),
                origin),
            tier(
                1,
                500L,
                "Badge_Silver",
                new CatalogueContractScenarioFacts.PoolLink(OTHER_POOL_GUID, null),
                secondTier)),
        p4kDeletedAt,
        p4kHiddenAt);
  }

  private static CatalogueContractScenarioFacts.Tier tier(
      int index,
      long minPoints,
      String badge,
      CatalogueContractScenarioFacts.PoolLink pool,
      P4kValueOrigin origin) {
    return new CatalogueContractScenarioFacts.Tier(
        0,
        GAME_FACTION_GUID,
        FACTION_GUID,
        FACTION,
        false,
        0,
        "Points",
        1.0,
        index,
        minPoints,
        1L,
        badge,
        List.of(pool),
        origin);
  }

  private static CatalogueCorrection correction(
      String path, @Nullable Integer index, JsonNode raw) {
    return new CatalogueCorrection(
        path,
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

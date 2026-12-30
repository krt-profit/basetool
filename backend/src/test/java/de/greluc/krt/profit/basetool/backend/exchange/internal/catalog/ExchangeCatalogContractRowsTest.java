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
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueAttested;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueContractFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueContractReader;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueCorrection;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueCorrectionReader;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueDisplayNameReader;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogContractBlueprintRewardDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogContractCountDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogContractDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogContractFixedRewardDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogContractFlagDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogContractLocationPrerequisiteDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogContractLocationQueryDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogContractPlaceDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogContractPlacePublicDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogContractPublicDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogContractReputationGainDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogContractStandingRequirementDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogCorrectionDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogCorrectionPublicDto;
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
import tools.jackson.databind.node.BooleanNode;
import tools.jackson.databind.node.DoubleNode;
import tools.jackson.databind.node.StringNode;

/**
 * The contracts domain's rows in both variants (REQ-CATX-002, REQ-CATX-015, REQ-CATX-021,
 * ADR-0468).
 */
@ExtendWith(MockitoExtension.class)
class ExchangeCatalogContractRowsTest {

  private static final Instant P4K_DELETED = Instant.parse("2026-12-01T00:00:00Z");
  private static final Instant P4K_HIDDEN = Instant.parse("2026-12-02T00:00:00Z");
  private static final Instant CORRECTED = Instant.parse("2026-12-10T08:00:00Z");
  private static final UUID CONTRACT_GUID = UUID.randomUUID();
  private static final UUID FACTION = UUID.randomUUID();
  private static final UUID FACTION_GUID = UUID.randomUUID();
  private static final UUID GIVER_GUID = UUID.randomUUID();
  private static final UUID SCOPE_GUID = UUID.randomUUID();
  private static final UUID STANDING_GUID = UUID.randomUUID();
  private static final UUID LOCALITY_GUID = UUID.randomUUID();
  private static final UUID PLANET_GUID = UUID.randomUUID();
  private static final UUID OUTPOST_GUID = UUID.randomUUID();
  private static final UUID POOL = UUID.randomUUID();
  private static final UUID POOL_GUID = UUID.randomUUID();
  private static final UUID OTHER_POOL_GUID = UUID.randomUUID();
  private static final String QUERY_GUID = UUID.randomUUID().toString();

  @Mock private CatalogueContractReader reader;
  @Mock private CatalogueDisplayNameReader names;
  @Mock private CatalogueCorrectionReader corrections;

  @Test
  void theDomainIsContractsAndItHasNoRedirects() {
    ExchangeCatalogContractRows rows = new ExchangeCatalogContractRows(reader, names, corrections);

    assertThat(rows.domain()).isEqualTo(ExchangeCatalogDomain.CONTRACTS);
    assertThat(rows.domain().getSlug()).isEqualTo("contracts");
    assertThat(rows.redirectKind()).isEmpty();
  }

  @Test
  void aMemberRowCarriesEveryValueAndEntryWhateverItsOriginWithItsEnglishDisplayNames() {
    CatalogueContractFacts contract =
        contract(P4kValueOrigin.ENCRYPTED, P4kValueOrigin.ENCRYPTED, null, null);
    when(reader.allContracts()).thenReturn(List.of(contract));
    when(names.contractTexts())
        .thenReturn(
            Map.of(
                contract.p4kUuid(),
                new CatalogueDisplayNameReader.ContractTexts(
                    "Deliver Cargo",
                    "Covalex Shipping",
                    "Delivery",
                    List.of("Hurston"),
                    List.of("Outpost HDMS"))));

    ExchangeCatalogContractDto member = memberRows().getFirst();

    assertThat(member.bt()).isEqualTo(contract.id());
    assertThat(member.guid()).isEqualTo(contract.p4kUuid());
    assertThat(member.retired()).isNull();
    assertThat(member.visibleInBasetool()).isTrue();
    assertThat(member.sources()).containsExactly("P4K");
    assertThat(member.contractGuid()).isEqualTo(CONTRACT_GUID);
    assertThat(member.subContractGuid()).isEqualTo(contract.p4kUuid());
    assertThat(member.debugName()).isEqualTo("Hauling_Sub2");
    assertThat(member.title()).isEqualTo("Deliver Cargo");
    assertThat(member.contractor()).isEqualTo("Covalex Shipping");
    assertThat(member.missionType()).isEqualTo("Delivery");
    assertThat(member.handler()).isEqualTo("MissionBroker_Hauling");
    assertThat(member.factionBt()).isEqualTo(FACTION);
    assertThat(member.factionGuid()).isEqualTo(FACTION_GUID);
    assertThat(member.giverFactionBt()).isNull();
    assertThat(member.giverFactionGuid()).isEqualTo(GIVER_GUID);
    assertThat(member.giverFactionSource()).isEqualTo("generator");
    assertThat(member.minStandingGuid()).isEqualTo(STANDING_GUID);
    assertThat(member.release().notForRelease()).isFalse();
    assertThat(member.cooldowns().personalCooldownTime()).isEqualTo(600.0);
    assertThat(member.cooldowns().layer()).isEqualTo("generator");
    assertThat(member.timeToComplete()).isEqualTo(3600.0);
    assertThat(member.buyInAmount()).isZero();
    assertThat(member.rules().canBeShared())
        .isEqualTo(new ExchangeCatalogContractFlagDto(true, "contract"));
    assertThat(member.rules().maxPlayersPerInstance())
        .isEqualTo(new ExchangeCatalogContractCountDto(-1, "generator"));
    assertThat(member.offer().localityGuids()).containsExactly(LOCALITY_GUID);
    assertThat(member.offer().brokerFallback()).isFalse();
    assertThat(member.offer().places())
        .containsExactly(new ExchangeCatalogContractPlaceDto(PLANET_GUID, "Planet", "Hurston"));
    assertThat(member.pickupPlaces())
        .containsExactly(
            new ExchangeCatalogContractPlaceDto(OUTPOST_GUID, "Outpost", "Outpost HDMS"));
    assertThat(member.blueprintRewards())
        .containsExactly(
            new ExchangeCatalogContractBlueprintRewardDto(POOL, POOL_GUID, "result", 0.25),
            new ExchangeCatalogContractBlueprintRewardDto(null, OTHER_POOL_GUID, "result", 0.5));
    assertThat(member.reputationGains())
        .containsExactly(
            new ExchangeCatalogContractReputationGainDto(FACTION, FACTION_GUID, SCOPE_GUID, 150L));
    assertThat(member.standingRequirements())
        .containsExactly(
            new ExchangeCatalogContractStandingRequirementDto(
                "contract", false, true, FACTION, FACTION_GUID, SCOPE_GUID, STANDING_GUID, null));
    assertThat(member.fixedRewards())
        .containsExactly(new ExchangeCatalogContractFixedRewardDto("UEC", 45_000L, 0L, true));
    assertThat(member.locationQueries())
        .containsExactly(
            new ExchangeCatalogContractLocationQueryDto(
                "Destination", "Location", "contract", QUERY_GUID));
    assertThat(member.locationPrerequisites())
        .containsExactly(
            new ExchangeCatalogContractLocationPrerequisiteDto(
                "Destination", "Location", "contract", "LocalSystem"));
    assertThat(member.corrections()).isEmpty();
  }

  @Test
  void aHiddenContractIsRetiredAndNotPublicWhileADeletedOneStaysPublic() {
    CatalogueContractFacts hidden =
        contract(P4kValueOrigin.UNENCRYPTED, P4kValueOrigin.UNENCRYPTED, P4K_DELETED, P4K_HIDDEN);
    CatalogueContractFacts deleted =
        contract(P4kValueOrigin.UNENCRYPTED, P4kValueOrigin.UNENCRYPTED, P4K_DELETED, null);
    when(reader.allContracts()).thenReturn(List.of(hidden, deleted));

    List<ExchangeCatalogContractDto> members = memberRows();

    assertThat(members)
        .filteredOn(row -> row.bt().equals(hidden.id()))
        .extracting(ExchangeCatalogContractDto::retired)
        .containsExactly(new ExchangeCatalogRetiredDto("P4K_HIDDEN", P4K_HIDDEN));
    assertThat(members)
        .filteredOn(row -> row.bt().equals(deleted.id()))
        .extracting(
            ExchangeCatalogContractDto::retired, ExchangeCatalogContractDto::visibleInBasetool)
        .containsExactly(tuple(new ExchangeCatalogRetiredDto("P4K_DELETED", P4K_DELETED), false));
    assertThat(publicRows())
        .extracting(ExchangeCatalogContractPublicDto::bt, ExchangeCatalogContractPublicDto::retired)
        .containsExactly(
            tuple(deleted.id(), new ExchangeCatalogRetiredDto("P4K_DELETED", P4K_DELETED)));
  }

  @Test
  void aPublicRowCarriesOnlyAttestedValuesAndEntriesAndNeverALocalityOrADisplayName() {
    CatalogueContractFacts open =
        contract(P4kValueOrigin.UNENCRYPTED, P4kValueOrigin.ENCRYPTED, null, null);
    CatalogueContractFacts closed =
        contract(P4kValueOrigin.ENCRYPTED, P4kValueOrigin.ENCRYPTED, null, null);
    CatalogueContractFacts entriesOnly =
        contract(P4kValueOrigin.ENCRYPTED, P4kValueOrigin.UNENCRYPTED, null, null);
    when(reader.allContracts()).thenReturn(List.of(open, closed, entriesOnly));

    List<ExchangeCatalogContractPublicDto> rows = publicRows();

    assertThat(rows)
        .extracting(ExchangeCatalogContractPublicDto::bt)
        .containsExactlyInAnyOrder(open.id(), entriesOnly.id());
    ExchangeCatalogContractPublicDto first = publicRow(rows, open.id());
    assertThat(first.contractGuid()).isEqualTo(CONTRACT_GUID);
    assertThat(first.factionBt()).isEqualTo(FACTION);
    assertThat(first.rules().illegal())
        .isEqualTo(new ExchangeCatalogContractFlagDto(false, "generator"));
    assertThat(first.offer().places())
        .containsExactly(new ExchangeCatalogContractPlacePublicDto(PLANET_GUID, "Planet"));
    assertThat(first.pickupPlaces()).isEmpty();
    assertThat(first.locationQueries())
        .containsExactly(
            new ExchangeCatalogContractLocationQueryDto(
                "Destination", "Location", "contract", QUERY_GUID));
    assertThat(first.locationPrerequisites()).isEmpty();
    assertThat(first.blueprintRewards())
        .containsExactly(
            new ExchangeCatalogContractBlueprintRewardDto(POOL, POOL_GUID, "result", 0.25));
    assertThat(first.reputationGains())
        .containsExactly(
            new ExchangeCatalogContractReputationGainDto(FACTION, FACTION_GUID, SCOPE_GUID, 150L));
    ExchangeCatalogContractPublicDto second = publicRow(rows, entriesOnly.id());
    assertThat(second.contractGuid()).isNull();
    assertThat(second.factionBt()).isNull();
    assertThat(second.factionGuid()).isNull();
    assertThat(second.rules().canBeShared())
        .isEqualTo(new ExchangeCatalogContractFlagDto(null, null));
    assertThat(second.reputationGains()).isEmpty();
    assertThat(second.cooldowns().personalCooldownTime()).isNull();
    assertThat(second.offer().places()).isEmpty();
    assertThat(second.pickupPlaces())
        .containsExactly(new ExchangeCatalogContractPlacePublicDto(OUTPOST_GUID, "Outpost"));
    assertThat(second.locationQueries()).isEmpty();
    assertThat(second.locationPrerequisites())
        .containsExactly(
            new ExchangeCatalogContractLocationPrerequisiteDto(
                "Destination", "Location", "contract", "LocalSystem"));
    assertThat(second.blueprintRewards())
        .containsExactly(
            new ExchangeCatalogContractBlueprintRewardDto(null, OTHER_POOL_GUID, "result", 0.5));
    verifyNoInteractions(names);
  }

  @Test
  void theCorrectionsOfTheContractAreMarkedWhereEachVariantDeliversThem() {
    CatalogueContractFacts contract =
        contract(P4kValueOrigin.ENCRYPTED, P4kValueOrigin.UNENCRYPTED, null, null);
    when(reader.allContracts()).thenReturn(List.of(contract));
    when(corrections.appliedCorrections(CatalogueCorrectionReader.Kind.CONTRACT))
        .thenReturn(
            Map.of(
                contract.p4kUuid(),
                List.of(
                    correction("rules.canBeShared.value", null, BooleanNode.FALSE),
                    correction("cooldowns.layer", null, StringNode.valueOf("contract")),
                    correction("blueprintRewards[1].chance", null, DoubleNode.valueOf(0.4)),
                    correction("offer.localityGuids", 0, StringNode.valueOf("x")),
                    correction("locationQueries[0].queryGuid", null, StringNode.valueOf("x")),
                    correction(
                        "locationPrerequisites[0].locationLevelType",
                        null,
                        StringNode.valueOf("Planet")),
                    correction("title", null, StringNode.valueOf("Text")))));

    ExchangeCatalogContractDto member = memberRows().getFirst();
    ExchangeCatalogContractPublicDto publicRow = publicRows().getFirst();

    assertThat(member.corrections())
        .extracting(ExchangeCatalogCorrectionDto::pointer)
        .containsExactly(
            "/rules/canBeShared/value",
            "/cooldowns/layer",
            "/blueprintRewards/1/chance",
            "/offer/localityGuids",
            "/locationQueries/0/queryGuid",
            "/locationPrerequisites/0/locationLevelType");
    assertThat(publicRow.corrections())
        .extracting(ExchangeCatalogCorrectionPublicDto::pointer)
        .containsExactly(
            "/blueprintRewards/0/chance", "/locationPrerequisites/0/locationLevelType");
  }

  private List<ExchangeCatalogContractDto> memberRows() {
    return rowsOf(
        new ExchangeCatalogContractRows(reader, names, corrections),
        ExchangeCatalogVariant.MEMBER,
        ExchangeCatalogContractDto.class);
  }

  private List<ExchangeCatalogContractPublicDto> publicRows() {
    return rowsOf(
        new ExchangeCatalogContractRows(reader, names, corrections),
        ExchangeCatalogVariant.PUBLIC,
        ExchangeCatalogContractPublicDto.class);
  }

  private static ExchangeCatalogContractPublicDto publicRow(
      List<ExchangeCatalogContractPublicDto> rows, UUID id) {
    return rows.stream().filter(row -> row.bt().equals(id)).findFirst().orElseThrow();
  }

  /**
   * Builds a sub contract whose single values carry {@code origin}. Its first offering place, its
   * first blueprint reward, its location query and every other list entry carry {@code origin}; its
   * pickup place, its second blueprint reward and its location prerequisite carry {@code
   * otherEntries}.
   */
  private static CatalogueContractFacts contract(
      P4kValueOrigin origin,
      P4kValueOrigin otherEntries,
      @Nullable Instant p4kDeletedAt,
      @Nullable Instant p4kHiddenAt) {
    UUID guid = UUID.randomUUID();
    return new CatalogueContractFacts(
        UUID.randomUUID(),
        guid,
        attested(CONTRACT_GUID, origin),
        attested(guid, origin),
        attested("Hauling_Sub2", origin),
        attested("MissionBroker_Hauling", origin),
        attested(UUID.randomUUID(), origin),
        attested("libs/foundry/records/contracts/hauling.xml", origin),
        attested(UUID.randomUUID(), origin),
        attested(null, origin),
        attested(UUID.randomUUID(), origin),
        new CatalogueContractFacts.FactionLink(attested(FACTION_GUID, origin), FACTION),
        new CatalogueContractFacts.FactionLink(attested(GIVER_GUID, origin), null),
        attested("generator", origin),
        attested(STANDING_GUID, origin),
        attested(null, origin),
        new CatalogueContractFacts.Release(
            attested(false, origin),
            attested(false, origin),
            attested(false, origin),
            attested(false, origin)),
        new CatalogueContractFacts.Cooldowns(
            attested(true, origin),
            attested(600.0, origin),
            attested(60.0, origin),
            attested(300.0, origin),
            attested(0.0, origin),
            attested("generator", origin)),
        attested(3600.0, origin),
        attested(0L, origin),
        new CatalogueContractFacts.Rules(
            rule(true, "contract", origin),
            rule(false, "generator", origin),
            rule(false, "generator", origin),
            new CatalogueContractFacts.Rule<>(attested(-1, origin), attested("generator", origin)),
            rule(false, "generator", origin),
            rule(true, "generator", origin),
            rule(true, "generator", origin),
            rule(false, "generator", origin)),
        List.of(LOCALITY_GUID),
        attested(false, origin),
        List.of(new CatalogueContractFacts.Place(PLANET_GUID, "Planet", origin)),
        List.of(new CatalogueContractFacts.Place(OUTPOST_GUID, "Outpost", otherEntries)),
        List.of(
            new CatalogueContractFacts.BlueprintReward(POOL_GUID, POOL, "result", 0.25, origin),
            new CatalogueContractFacts.BlueprintReward(
                OTHER_POOL_GUID, null, "result", 0.5, otherEntries)),
        List.of(
            new CatalogueContractFacts.ReputationGain(
                FACTION_GUID, FACTION, SCOPE_GUID, 150L, origin)),
        List.of(
            new CatalogueContractFacts.StandingRequirement(
                "contract",
                false,
                true,
                FACTION_GUID,
                FACTION,
                SCOPE_GUID,
                STANDING_GUID,
                null,
                origin)),
        List.of(new CatalogueContractFacts.FixedReward("UEC", 45_000L, 0L, true, origin)),
        List.of(
            new CatalogueContractFacts.LocationQuery(
                "Destination", "Location", "contract", QUERY_GUID, origin)),
        List.of(
            new CatalogueContractFacts.LocationPrerequisite(
                "Destination", "Location", "contract", "LocalSystem", otherEntries)),
        p4kDeletedAt,
        p4kHiddenAt);
  }

  private static <T> CatalogueAttested<T> attested(@Nullable T value, P4kValueOrigin origin) {
    return new CatalogueAttested<>(value, origin);
  }

  private static CatalogueContractFacts.Rule<Boolean> rule(
      boolean value, String layer, P4kValueOrigin origin) {
    return new CatalogueContractFacts.Rule<>(attested(value, origin), attested(layer, origin));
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

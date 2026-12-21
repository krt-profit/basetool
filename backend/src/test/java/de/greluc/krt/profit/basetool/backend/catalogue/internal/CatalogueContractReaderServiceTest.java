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
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueContractFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueContractScenarioFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigins;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kContractDto;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/** The bulk read of every contract and contract scenario for the catalogue exchange. */
@ExtendWith(MockitoExtension.class)
class CatalogueContractReaderServiceTest {

  private static final Instant HIDDEN = Instant.parse("2026-12-02T00:00:00Z");
  private static final UUID FACTION = UUID.randomUUID();
  private static final UUID FACTION_GUID = UUID.randomUUID();
  private static final UUID UNKNOWN_FACTION_GUID = UUID.randomUUID();
  private static final UUID POOL = UUID.randomUUID();
  private static final UUID POOL_GUID = UUID.randomUUID();
  private static final UUID UNKNOWN_POOL_GUID = UUID.randomUUID();
  private static final UUID SCOPE_GUID = UUID.randomUUID();
  private static final UUID PLANET_GUID = UUID.randomUUID();

  @Mock private CatalogueContractFactsRepository contracts;

  @InjectMocks private CatalogueContractReaderService service;

  @Test
  void eachColumnCarriesItsOwnAttestedOriginAndAnUnattestedOneIsEncrypted() {
    GameContract row = contract();
    row.setP4kValueOrigins(
        P4kValueOrigins.NONE
            .confirm(
                "contract_guid",
                row.getContractGuid(),
                row.getContractGuid(),
                P4kValueOrigin.UNENCRYPTED)
            .confirm("debug_name", "Hauling_T1", "Hauling_T1", P4kValueOrigin.UNENCRYPTED)
            .confirm("can_be_shared", true, true, P4kValueOrigin.UNENCRYPTED)
            .confirm("can_be_shared_layer", "generator", "generator", P4kValueOrigin.ENCRYPTED)
            .confirm(
                "faction_reputation_guid", FACTION_GUID, FACTION_GUID, P4kValueOrigin.UNENCRYPTED));
    stubLinks();
    when(contracts.findAllContracts()).thenReturn(List.of(row));

    CatalogueContractFacts facts = service.allContracts().getFirst();

    assertThat(facts.id()).isEqualTo(row.getId());
    assertThat(facts.p4kUuid()).isEqualTo(row.getP4kUuid());
    assertThat(facts.contractGuid())
        .isEqualTo(new CatalogueAttested<>(row.getContractGuid(), P4kValueOrigin.UNENCRYPTED));
    assertThat(facts.debugName())
        .isEqualTo(new CatalogueAttested<>("Hauling_T1", P4kValueOrigin.UNENCRYPTED));
    assertThat(facts.handler())
        .isEqualTo(new CatalogueAttested<>("MissionBroker_Hauling", P4kValueOrigin.ENCRYPTED));
    assertThat(facts.rules().canBeShared())
        .isEqualTo(
            new CatalogueContractFacts.Rule<>(
                new CatalogueAttested<>(true, P4kValueOrigin.UNENCRYPTED),
                new CatalogueAttested<>("generator", P4kValueOrigin.ENCRYPTED)));
    assertThat(facts.faction())
        .isEqualTo(
            new CatalogueContractFacts.FactionLink(
                new CatalogueAttested<>(FACTION_GUID, P4kValueOrigin.UNENCRYPTED), FACTION));
    assertThat(facts.giverFaction())
        .isEqualTo(
            new CatalogueContractFacts.FactionLink(
                new CatalogueAttested<>(UNKNOWN_FACTION_GUID, P4kValueOrigin.ENCRYPTED), null));
    assertThat(facts.p4kHiddenAt()).isEqualTo(HIDDEN);
  }

  @Test
  void listEntriesKeepTheirOrderAndOriginLinkTheBasetoolRowsAndLeaveThePlaceNamesBehind() {
    GameContract row = contract();
    stubLinks();
    when(contracts.findAllContracts()).thenReturn(List.of(row));

    CatalogueContractFacts facts = service.allContracts().getFirst();

    assertThat(facts.offerPlaces())
        .containsExactly(
            new CatalogueContractFacts.Place(PLANET_GUID, "Planet", P4kValueOrigin.UNENCRYPTED));
    assertThat(facts.pickupPlaces())
        .containsExactly(
            new CatalogueContractFacts.Place(PLANET_GUID, "Planet", P4kValueOrigin.ENCRYPTED));
    assertThat(facts.blueprintRewards())
        .containsExactly(
            new CatalogueContractFacts.BlueprintReward(
                POOL_GUID, POOL, "result", 0.25, P4kValueOrigin.UNENCRYPTED),
            new CatalogueContractFacts.BlueprintReward(
                UNKNOWN_POOL_GUID, null, "result", 0.5, P4kValueOrigin.ENCRYPTED));
    assertThat(facts.reputationGains())
        .containsExactly(
            new CatalogueContractFacts.ReputationGain(
                FACTION_GUID, FACTION, SCOPE_GUID, 150L, P4kValueOrigin.UNENCRYPTED));
    assertThat(facts.standingRequirements())
        .containsExactly(
            new CatalogueContractFacts.StandingRequirement(
                "contract",
                false,
                true,
                FACTION_GUID,
                FACTION,
                SCOPE_GUID,
                null,
                null,
                P4kValueOrigin.ENCRYPTED));
    assertThat(facts.fixedRewards())
        .containsExactly(
            new CatalogueContractFacts.FixedReward(
                "UEC", 45_000L, 0L, true, P4kValueOrigin.UNENCRYPTED));
    assertThat(facts.offerLocalityGuids()).containsExactly(PLANET_GUID);
    assertThat(facts.locationQueries())
        .containsExactly(
            new CatalogueContractFacts.LocationQuery(
                "Destination", "Location", "contract", "query-1", P4kValueOrigin.UNENCRYPTED),
            new CatalogueContractFacts.LocationQuery(
                "Pickup", null, "generator", "query-2", P4kValueOrigin.ENCRYPTED));
    assertThat(facts.locationPrerequisites())
        .containsExactly(
            new CatalogueContractFacts.LocationPrerequisite(
                "Destination", "Location", "contract", "LocalSystem", P4kValueOrigin.ENCRYPTED));
  }

  @Test
  void aScenarioCarriesItsTiersWithTheirOriginAndLinkedPools() {
    GameContractScenario row = new GameContractScenario();
    row.setId(UUID.randomUUID());
    row.setP4kUuid(UUID.randomUUID());
    row.setClassName("ContractScenario_Hauling");
    row.setRecordPath("scenarios/hauling.xml");
    row.setP4kValueOrigins(
        P4kValueOrigins.NONE.confirm(
            "class_name",
            "ContractScenario_Hauling",
            "ContractScenario_Hauling",
            P4kValueOrigin.UNENCRYPTED));
    row.setTiers(
        List.of(
            new GameContractScenarioTier(
                0,
                null,
                FACTION_GUID,
                false,
                0,
                "Points",
                1.0,
                0,
                0L,
                1L,
                "None",
                List.of(POOL_GUID, UNKNOWN_POOL_GUID),
                P4kValueOrigin.UNENCRYPTED),
            new GameContractScenarioTier(
                0,
                null,
                FACTION_GUID,
                false,
                0,
                "Points",
                1.0,
                1,
                500L,
                1L,
                "None",
                List.of(),
                null)));
    stubLinks();
    when(contracts.findAllScenariosWithTiers()).thenReturn(List.of(row));

    CatalogueContractScenarioFacts facts = service.allScenarios().getFirst();

    assertThat(facts.className())
        .isEqualTo(new CatalogueAttested<>("ContractScenario_Hauling", P4kValueOrigin.UNENCRYPTED));
    assertThat(facts.recordPath())
        .isEqualTo(new CatalogueAttested<>("scenarios/hauling.xml", P4kValueOrigin.ENCRYPTED));
    assertThat(facts.tiers())
        .extracting(CatalogueContractScenarioFacts.Tier::tierIndex)
        .containsExactly(0, 1);
    CatalogueContractScenarioFacts.Tier first = facts.tiers().getFirst();
    assertThat(first.factionId()).isEqualTo(FACTION);
    assertThat(first.origin()).isEqualTo(P4kValueOrigin.UNENCRYPTED);
    assertThat(first.blueprintPools())
        .containsExactly(
            new CatalogueContractScenarioFacts.PoolLink(POOL_GUID, POOL),
            new CatalogueContractScenarioFacts.PoolLink(UNKNOWN_POOL_GUID, null));
    assertThat(facts.tiers().get(1).origin()).isEqualTo(P4kValueOrigin.ENCRYPTED);
  }

  private void stubLinks() {
    when(contracts.findAllFactionGuids())
        .thenReturn(List.of(new CatalogueGuidId(FACTION_GUID, FACTION)));
    when(contracts.findAllPoolGuids()).thenReturn(List.of(new CatalogueGuidId(POOL_GUID, POOL)));
  }

  private static GameContract contract() {
    GameContract row = new GameContract();
    row.setId(UUID.randomUUID());
    row.setP4kUuid(UUID.randomUUID());
    row.setContractGuid(UUID.randomUUID());
    row.setDebugName("Hauling_T1");
    row.setHandler("MissionBroker_Hauling");
    row.setTitle("Fracht nach Lorville");
    row.setCanBeShared(true);
    row.setCanBeSharedLayer("generator");
    row.setFactionReputationGuid(FACTION_GUID);
    row.setGiverFactionReputationGuid(UNKNOWN_FACTION_GUID);
    row.setOfferLocalityGuids(List.of(PLANET_GUID));
    row.setOfferPlaces(
        List.of(
            new GameContractPlace(PLANET_GUID, "Planet", "Hurston", P4kValueOrigin.UNENCRYPTED)));
    row.setPickupPlaces(List.of(new GameContractPlace(PLANET_GUID, "Planet", "Hurston", null)));
    row.setBlueprintRewards(
        List.of(
            new GameContractBlueprintReward(POOL_GUID, "result", 0.25, P4kValueOrigin.UNENCRYPTED),
            new GameContractBlueprintReward(
                UNKNOWN_POOL_GUID, "result", 0.5, P4kValueOrigin.ENCRYPTED)));
    row.setReputationGains(
        List.of(
            new GameContractReputationGain(
                FACTION_GUID, SCOPE_GUID, 150L, P4kValueOrigin.UNENCRYPTED)));
    row.setStandingRequirements(
        List.of(
            new GameContractStandingRequirement(
                "contract", false, true, FACTION_GUID, SCOPE_GUID, null, null, null)));
    row.setFixedRewards(
        List.of(new GameContractFixedReward("UEC", 45_000L, 0L, true, P4kValueOrigin.UNENCRYPTED)));
    row.setLocationQueries(
        List.of(
            new P4kContractDto.LocationQuery(
                "Destination", "Location", "contract", "query-1", P4kValueOrigin.UNENCRYPTED),
            new P4kContractDto.LocationQuery("Pickup", null, "generator", "query-2", null)));
    row.setLocationPrerequisites(
        List.of(
            new P4kContractDto.LocationPrerequisite(
                "Destination", "Location", "contract", "LocalSystem", null)));
    row.setP4kHiddenAt(HIDDEN);
    return row;
  }
}

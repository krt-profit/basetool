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

import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueDisplayNameReader;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * The English display names, ship roles and careers the member variant of the catalogue exchange
 * carries (ADR-0468).
 */
@ExtendWith(MockitoExtension.class)
class CatalogueDisplayNameReaderServiceTest {

  @Mock private CatalogueContractFactsRepository contracts;
  @Mock private CatalogueFactionFactsRepository factions;
  @Mock private CatalogueShipFactsRepository ships;
  @Mock private StarmapObjectRepository starmapObjects;

  @InjectMocks private CatalogueDisplayNameReaderService service;

  @Test
  void aContractCarriesItsEnglishTitleContractorMissionTypeAndPlaceNamesInRowOrder() {
    GameContract contract = new GameContract();
    contract.setId(UUID.randomUUID());
    contract.setP4kUuid(UUID.randomUUID());
    contract.setTitle("Deliver Cargo");
    contract.setDescription("Bring the cargo.");
    contract.setContractor("Covalex Shipping");
    contract.setMissionType("Delivery");
    contract.setOfferPlaces(
        List.of(
            new GameContractPlace(UUID.randomUUID(), "Planet", "Hurston", null),
            new GameContractPlace(UUID.randomUUID(), "Moon", null, null)));
    contract.setPickupPlaces(
        List.of(new GameContractPlace(UUID.randomUUID(), "Outpost", "HDMS-Edmond", null)));
    when(contracts.findAllContracts()).thenReturn(List.of(contract));

    Map<UUID, CatalogueDisplayNameReader.ContractTexts> texts = service.contractTexts();

    assertThat(texts).containsOnlyKeys(contract.getP4kUuid());
    CatalogueDisplayNameReader.ContractTexts text = texts.get(contract.getP4kUuid());
    assertThat(text.title()).isEqualTo("Deliver Cargo");
    assertThat(text.contractor()).isEqualTo("Covalex Shipping");
    assertThat(text.missionType()).isEqualTo("Delivery");
    assertThat(text.offerPlaceNames()).containsExactly("Hurston", null);
    assertThat(text.pickupPlaceNames()).containsExactly("HDMS-Edmond");
  }

  @Test
  void theReputationRecordsCarryTheirEnglishNamesByGuidAndAnUnnamedRecordIsLeftOut() {
    FactionReputation faction = new FactionReputation();
    faction.setId(UUID.randomUUID());
    faction.setP4kUuid(UUID.randomUUID());
    faction.setName("Covalex Shipping");
    faction.setNameDe("Covalex-Spedition");
    FactionReputation unnamed = new FactionReputation();
    unnamed.setId(UUID.randomUUID());
    unnamed.setP4kUuid(UUID.randomUUID());
    ReputationScope scope = new ReputationScope();
    scope.setP4kUuid(UUID.randomUUID());
    scope.setName("Hauling");
    ReputationStanding standing = new ReputationStanding();
    standing.setP4kUuid(UUID.randomUUID());
    standing.setName("Rookie");
    GameFaction gameFaction = new GameFaction();
    gameFaction.setP4kUuid(UUID.randomUUID());
    gameFaction.setName("Covalex");
    ReputationPerkList perks = new ReputationPerkList();
    perks.setP4kUuid(UUID.randomUUID());
    perks.setPerks(List.of(perk("Covalex Jacket"), perk(null)));
    when(factions.findAllFactions()).thenReturn(List.of(faction, unnamed));
    when(factions.findAllScopes()).thenReturn(List.of(scope));
    when(factions.findAllStandings()).thenReturn(List.of(standing));
    when(factions.findAllPerkLists()).thenReturn(List.of(perks));
    when(factions.findAllGameFactions()).thenReturn(List.of(gameFaction));

    CatalogueDisplayNameReader.ReputationNames names = service.reputationNames();

    assertThat(names.factions())
        .containsExactlyEntriesOf(Map.of(faction.getP4kUuid(), "Covalex Shipping"));
    assertThat(names.scopes()).containsExactlyEntriesOf(Map.of(scope.getP4kUuid(), "Hauling"));
    assertThat(names.standings()).containsExactlyEntriesOf(Map.of(standing.getP4kUuid(), "Rookie"));
    assertThat(names.gameFactions())
        .containsExactlyEntriesOf(Map.of(gameFaction.getP4kUuid(), "Covalex"));
    assertThat(names.perks().get(perks.getP4kUuid())).containsExactly("Covalex Jacket", null);
  }

  @Test
  void aShipTypeCarriesItsEnglishRoleAndCareerByIdAndATypeWithNeitherIsLeftOut() {
    ShipType titan = new ShipType();
    titan.setId(UUID.randomUUID());
    titan.setRole("Light Freight");
    titan.setCareer("Transporter");
    titan.setDescriptionEn("A light freighter.");
    ShipType roleOnly = new ShipType();
    roleOnly.setId(UUID.randomUUID());
    roleOnly.setRole("Snub Fighter");
    ShipType bare = new ShipType();
    bare.setId(UUID.randomUUID());
    when(ships.findAllShipTypes()).thenReturn(List.of(titan, roleOnly, bare));

    Map<UUID, CatalogueDisplayNameReader.ShipTexts> texts = service.shipTexts();

    assertThat(texts)
        .containsExactlyInAnyOrderEntriesOf(
            Map.of(
                titan.getId(),
                new CatalogueDisplayNameReader.ShipTexts("Light Freight", "Transporter"),
                roleOnly.getId(),
                new CatalogueDisplayNameReader.ShipTexts("Snub Fighter", null)));
  }

  @Test
  void aStarmapObjectCarriesItsEnglishNameByGuidAndAnUnnamedObjectIsLeftOut() {
    StarmapObject station = new StarmapObject();
    station.setId(UUID.randomUUID());
    station.setP4kUuid(UUID.randomUUID());
    station.setName("Port Olisar");
    station.setNameDe("Port Olisar DE");
    StarmapObject unnamed = new StarmapObject();
    unnamed.setId(UUID.randomUUID());
    unnamed.setP4kUuid(UUID.randomUUID());
    when(starmapObjects.findAll()).thenReturn(List.of(station, unnamed));

    assertThat(service.starmapNames())
        .containsExactlyEntriesOf(Map.of(station.getP4kUuid(), "Port Olisar"));
  }

  @Test
  void onlyTheAskedStarmapObjectsAreRead() {
    StarmapObject station = new StarmapObject();
    station.setId(UUID.randomUUID());
    station.setP4kUuid(UUID.randomUUID());
    station.setName("Port Olisar");
    when(starmapObjects.findByP4kUuidIn(Set.of(station.getP4kUuid()))).thenReturn(List.of(station));

    assertThat(service.starmapNames(Set.of(station.getP4kUuid())))
        .containsExactlyEntriesOf(Map.of(station.getP4kUuid(), "Port Olisar"));
    assertThat(service.starmapNames(Set.of())).isEmpty();
  }

  private static ReputationPerk perk(@Nullable String name) {
    return new ReputationPerk(
        null,
        null,
        "SPerkParamsItem",
        "Perk",
        name,
        "Jacke",
        "A jacket.",
        "Eine Jacke.",
        null,
        null);
  }
}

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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.loaner;

import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.catalogue.api.Manufacturer;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.ShipTypeRsiIdentity;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.ShipTypeRsiIdentityFixtures;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * The proposal of an open loaner text: an RSI store name first, then the name matching
 * (REQ-HANGAR-028, REQ-P4K-085).
 */
class LoanerTextProposalsTest {

  private static final String STORE_NAME = "Idris-P";

  private final AtomicInteger rsiIds = new AtomicInteger(9_100);

  private Manufacturer aegis;

  @BeforeEach
  void setUp() {
    aegis = new Manufacturer();
    aegis.setName("Aegis Dynamics");
  }

  @ParameterizedTest
  @CsvSource({
    "Idris-P, Idris-P",
    "Idris-P, idris-p",
    "Idris-P, IDRIS-P",
    "Idris-P, Idris P",
    "Idris-P, Aegis Idris-P",
    "Idris-P, aegis idris-p",
    "Aegis Idris-P, Idris-P",
    "Aegis Idris-P, Aegis Idris-P"
  })
  void theStoreNameFindsItsTypeBeforeTheNameMatching(String storeName, String text) {
    ShipType holder = type("Aegis Idris Peacekeeper", UUID.randomUUID());
    ShipType named = type("Aegis Idris-P", UUID.randomUUID());

    LoanerTextProposals.Proposal proposal =
        proposals(List.of(holder, named), identity(holder, storeName))
            .proposal(LoanerTextKind.SHIP, text);

    assertThat(proposal)
        .isEqualTo(new LoanerTextProposals.Proposal(holder, LoanerProposalSource.RSI_IDENTITY));
  }

  @Test
  void aTypeHoldingTwoIdentitiesUnderOneStoreNameIsStillTheOneProposal() {
    ShipType holder = type("Aegis Idris Peacekeeper", UUID.randomUUID());

    LoanerTextProposals.Proposal proposal =
        proposals(List.of(holder), identity(holder, STORE_NAME), identity(holder, "Idris P"))
            .proposal(LoanerTextKind.SHIP, STORE_NAME);

    assertThat(proposal)
        .isEqualTo(new LoanerTextProposals.Proposal(holder, LoanerProposalSource.RSI_IDENTITY));
  }

  @ParameterizedTest
  @EnumSource(LoanerTextKind.class)
  void aStoreNameTwoTypesHoldProposesNone_evenWhereTheNameFindsOne(LoanerTextKind kind) {
    ShipType first = type("Aegis Idris Peacekeeper", UUID.randomUUID());
    ShipType second = type("Aegis Idris Patrol", UUID.randomUUID());
    ShipType named = type("Aegis Idris-P", UUID.randomUUID());

    LoanerTextProposals.Proposal proposal =
        proposals(
                List.of(first, second, named),
                identity(first, STORE_NAME),
                identity(second, STORE_NAME))
            .proposal(kind, "Aegis Idris-P");

    assertThat(proposal).isNull();
  }

  @ParameterizedTest
  @EnumSource(LoanerTextKind.class)
  void withoutAStoreNameTheNameMatchingProposes(LoanerTextKind kind) {
    ShipType named = type("Aegis Idris-P", UUID.randomUUID());
    ShipType other = type("Aegis Idris Peacekeeper", UUID.randomUUID());

    LoanerTextProposals.Proposal proposal =
        proposals(List.of(named, other), identity(other, "Idris-M"))
            .proposal(kind, "Aegis Idris-P");

    assertThat(proposal)
        .isEqualTo(new LoanerTextProposals.Proposal(named, LoanerProposalSource.NAME_MATCH));
  }

  @Test
  void aLoanerTextUsesTheStoreNameOfAFlightReadyGameType() {
    ShipType holder = type("Aegis Idris Peacekeeper", UUID.randomUUID());
    ShipType named = type("Aegis Idris-P", UUID.randomUUID());

    LoanerTextProposals.Proposal proposal =
        proposals(List.of(holder, named), identity(holder, STORE_NAME))
            .proposal(LoanerTextKind.LOANER, "Aegis Idris-P");

    assertThat(proposal)
        .isEqualTo(new LoanerTextProposals.Proposal(holder, LoanerProposalSource.RSI_IDENTITY));
  }

  @Test
  void aLoanerTextSkipsTheStoreNameOfATypeWithoutAGuid_andFallsBackToTheNameMatching() {
    ShipType holder = type("Aegis Idris Peacekeeper", null);
    ShipType named = type("Aegis Idris-P", UUID.randomUUID());
    LoanerTextProposals proposals = proposals(List.of(holder, named), identity(holder, STORE_NAME));

    assertThat(proposals.proposal(LoanerTextKind.SHIP, "Aegis Idris-P"))
        .isEqualTo(new LoanerTextProposals.Proposal(holder, LoanerProposalSource.RSI_IDENTITY));
    assertThat(proposals.proposal(LoanerTextKind.LOANER, "Aegis Idris-P"))
        .isEqualTo(new LoanerTextProposals.Proposal(named, LoanerProposalSource.NAME_MATCH));
  }

  @Test
  void aLoanerTextSkipsTheStoreNameOfARetiredType() {
    ShipType holder = type("Aegis Idris Peacekeeper", UUID.randomUUID());
    holder.setP4kHiddenAt(Instant.now());
    ShipType named = type("Aegis Idris-P", UUID.randomUUID());

    LoanerTextProposals.Proposal proposal =
        proposals(List.of(holder, named), identity(holder, STORE_NAME))
            .proposal(LoanerTextKind.LOANER, "Aegis Idris-P");

    assertThat(proposal)
        .isEqualTo(new LoanerTextProposals.Proposal(named, LoanerProposalSource.NAME_MATCH));
  }

  @Test
  void aShipTextTakesTheLiveTypeOfAStoreNameARetiredTypeAlsoHolds() {
    ShipType retired = type("Aegis Idris Patrol", UUID.randomUUID());
    retired.setP4kDeletedAt(Instant.now());
    ShipType live = type("Aegis Idris Peacekeeper", UUID.randomUUID());

    LoanerTextProposals.Proposal proposal =
        proposals(List.of(retired, live), identity(retired, STORE_NAME), identity(live, STORE_NAME))
            .proposal(LoanerTextKind.SHIP, STORE_NAME);

    assertThat(proposal)
        .isEqualTo(new LoanerTextProposals.Proposal(live, LoanerProposalSource.RSI_IDENTITY));
  }

  @Test
  void aShipTextTakesARetiredTypeWhenNoLiveTypeHoldsTheStoreName() {
    ShipType retired = type("Aegis Idris Patrol", UUID.randomUUID());
    retired.setP4kHiddenAt(Instant.now());

    LoanerTextProposals.Proposal proposal =
        proposals(List.of(retired), identity(retired, STORE_NAME))
            .proposal(LoanerTextKind.SHIP, STORE_NAME);

    assertThat(proposal)
        .isEqualTo(new LoanerTextProposals.Proposal(retired, LoanerProposalSource.RSI_IDENTITY));
  }

  @Test
  void aLoanerTextMatchesNamesOnlyAmongFlightReadyGameTypes() {
    ShipType named = type("Aegis Idris-P", null);
    LoanerTextProposals proposals = proposals(List.of(named));

    assertThat(proposals.proposal(LoanerTextKind.SHIP, "Aegis Idris-P"))
        .isEqualTo(new LoanerTextProposals.Proposal(named, LoanerProposalSource.NAME_MATCH));
    assertThat(proposals.proposal(LoanerTextKind.LOANER, "Aegis Idris-P")).isNull();
  }

  @Test
  void anIdentityOfATypeOutsideTheSnapshotProposesNothing() {
    ShipType named = type("Aegis Idris-P", UUID.randomUUID());
    ShipTypeRsiIdentity foreign =
        ShipTypeRsiIdentityFixtures.identity(
            UUID.randomUUID(), rsiIds.incrementAndGet(), "idris-p", STORE_NAME);

    LoanerTextProposals.Proposal proposal =
        proposals(List.of(named), foreign).proposal(LoanerTextKind.SHIP, STORE_NAME);

    assertThat(proposal)
        .isEqualTo(new LoanerTextProposals.Proposal(named, LoanerProposalSource.NAME_MATCH));
  }

  /**
   * Indexes ship types and RSI identities.
   *
   * @param shipTypes the ship types
   * @param identities their RSI identities
   * @return the proposals
   */
  private static @NotNull LoanerTextProposals proposals(
      @NotNull List<ShipType> shipTypes, @NotNull ShipTypeRsiIdentity... identities) {
    return LoanerTextProposals.of(shipTypes, List.of(identities));
  }

  /**
   * Builds an RSI identity of a ship type with the given store name.
   *
   * @param holder the ship type holding it
   * @param storeName RSI's short store name
   * @return the identity
   */
  private @NotNull ShipTypeRsiIdentity identity(
      @NotNull ShipType holder, @NotNull String storeName) {
    return ShipTypeRsiIdentityFixtures.identity(
        holder.getId(), rsiIds.incrementAndGet(), null, storeName);
  }

  /**
   * Builds an Aegis ship type.
   *
   * @param name its name
   * @param guid its P4K GUID, or {@code null} for a type the game files do not list
   * @return the ship type, with an id of its own
   */
  private @NotNull ShipType type(@NotNull String name, @Nullable UUID guid) {
    ShipType shipType = new ShipType();
    shipType.setId(UUID.randomUUID());
    shipType.setName(name);
    shipType.setP4kUuid(guid);
    shipType.setManufacturer(aegis);
    return shipType;
  }
}

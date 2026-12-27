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

import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemSourceSystem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipManufacturerWords;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kShipStorePledge;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * A ship type without a P4K GUID is the twin of the single unretired row holding an RSI identity
 * whose slug is the slug of its UEX store URL (REQ-P4K-053, REQ-P4K-087).
 */
@ExtendWith(MockitoExtension.class)
class P4kShipTwinsRsiSlugTest {

  private static final String STORE_URL =
      "https://robertsspaceindustries.com/pledge/ships/aegis-idris/idris-p";

  private static final String IDENTITY_SLUG = "Idris-P";

  private static final int RSI_ID = 4_711;

  /** The UEX listing of a second vehicle UEX files under the same store page. */
  private static final int BLD_UEX_ID = 243;

  /** The UEX listing of the ship the store page sells. */
  private static final int TAC_UEX_ID = 241;

  private static final Instant STAMPED = Instant.parse("2026-01-01T00:00:00Z");

  @Mock private ShipTypeMergeService merges;
  @Mock private LoanerGrantsLock grantsLock;
  @Mock private ShipTypeRsiIdentityRepository rsiIdentities;

  private P4kShipTwins twins;
  private ShipType uexListing;
  private ShipType pledged;

  @BeforeEach
  void setUp() {
    twins = new P4kShipTwins(merges, grantsLock, rsiIdentities);
    uexListing = row("Idris-P", null);
    uexListing.setSourceSystems(GameItemSourceSystem.UEX_ONLY);
    uexListing.setUrlStore(STORE_URL);
    pledged = row("Aegis Idris-P", null);
  }

  @Test
  void theUexListingIsTheTwinOfTheRowHoldingTheIdentityOfItsStoreSlug() {
    pledged.setUrlStore(STORE_URL + "/");
    when(rsiIdentities.findAll()).thenReturn(List.of(identity(pledged, RSI_ID, IDENTITY_SLUG)));

    List<P4kShipTwins.Twin> found = find(uexListing, pledged);

    assertThat(found)
        .singleElement()
        .satisfies(twin -> {
          assertThat(twin.row()).isSameAs(uexListing);
          assertThat(twin.survivor()).isSameAs(pledged);
          assertThat(twin.reason()).isEqualTo(ShipTypeMergeReason.RSI_SLUG_OF_IDENTITY);
          assertThat(twin.record())
              .isInstanceOfSatisfying(
                  P4kShipStorePledge.class,
                  record -> {
                    assertThat(record.rsiId()).isEqualTo(RSI_ID);
                    assertThat(record.slug()).isEqualTo(IDENTITY_SLUG);
                  });
        });
  }

  @Test
  void aSurvivorHoldingAGuidTakesTheTwinToo() {
    ShipType flightReady = row("Aegis Idris-P", UUID.randomUUID());
    when(rsiIdentities.findAll()).thenReturn(List.of(identity(flightReady, RSI_ID, IDENTITY_SLUG)));

    assertThat(find(uexListing, flightReady))
        .singleElement()
        .satisfies(twin -> assertThat(twin.survivor()).isSameAs(flightReady));
  }

  @Test
  void aSlugTwoRowsHoldGivesNoTwin() {
    ShipType other = row("Aegis Idris-P Edition", null);
    when(rsiIdentities.findAll())
        .thenReturn(
            List.of(
                identity(pledged, RSI_ID, IDENTITY_SLUG),
                identity(other, RSI_ID + 1, IDENTITY_SLUG.toLowerCase(Locale.ROOT))));

    assertThat(find(uexListing, pledged, other)).isEmpty();
  }

  @Test
  void aSlugOnlyARetiredRowHoldsGivesNoTwin() {
    pledged.setP4kDeletedAt(STAMPED);
    when(rsiIdentities.findAll()).thenReturn(List.of(identity(pledged, RSI_ID, IDENTITY_SLUG)));

    assertThat(find(uexListing, pledged)).isEmpty();
  }

  @Test
  void aSlugOnlyARowHiddenThroughAReviewCaseHoldsGivesNoTwin() {
    pledged.setP4kHiddenAt(STAMPED);
    when(rsiIdentities.findAll()).thenReturn(List.of(identity(pledged, RSI_ID, IDENTITY_SLUG)));

    assertThat(find(uexListing, pledged)).isEmpty();
  }

  @Test
  void aSlugOnlyARetiringRowHoldsGivesNoTwin() {
    when(rsiIdentities.findAll()).thenReturn(List.of(identity(pledged, RSI_ID, IDENTITY_SLUG)));

    assertThat(
            twins.find(
                List.of(uexListing, pledged),
                ShipManufacturerWords.NONE,
                List.of(),
                false,
                Set.of(pledged.getId())))
        .isEmpty();
  }

  @Test
  void aRetiredSecondHolderLeavesTheSlugToTheLiveOne() {
    ShipType retired = row("Aegis Idris-P Retired", null);
    retired.setP4kDeletedAt(STAMPED);
    when(rsiIdentities.findAll())
        .thenReturn(
            List.of(
                identity(retired, RSI_ID + 1, IDENTITY_SLUG),
                identity(pledged, RSI_ID, IDENTITY_SLUG)));

    assertThat(find(uexListing, pledged, retired))
        .singleElement()
        .satisfies(twin -> assertThat(twin.survivor()).isSameAs(pledged));
  }

  @Test
  void aRowHoldingAGuidIsNoTwinOfItsStoreSlug() {
    ShipType listed = row("Idris-P", UUID.randomUUID());
    listed.setUrlStore(STORE_URL);
    when(rsiIdentities.findAll()).thenReturn(List.of(identity(pledged, RSI_ID, IDENTITY_SLUG)));

    assertThat(find(listed, pledged)).isEmpty();
  }

  @Test
  void aSlugTheHoldersOwnUexListingCarriesGivesNoTwin() {
    uexListing.setUexVehicleId(BLD_UEX_ID);
    pledged.setUexVehicleId(TAC_UEX_ID);
    pledged.setUrlStore(STORE_URL);
    when(rsiIdentities.findAll()).thenReturn(List.of(identity(pledged, RSI_ID, IDENTITY_SLUG)));

    assertThat(find(uexListing, pledged)).isEmpty();
  }

  @Test
  void aSlugAThirdUexListingCarriesGivesNoTwin() {
    uexListing.setUexVehicleId(BLD_UEX_ID);
    ShipType otherListing = row("Idris-P Edition", null);
    otherListing.setUexVehicleId(TAC_UEX_ID);
    otherListing.setUrlStore(STORE_URL);
    when(rsiIdentities.findAll()).thenReturn(List.of(identity(pledged, RSI_ID, IDENTITY_SLUG)));

    assertThat(find(uexListing, pledged, otherListing)).isEmpty();
  }

  @Test
  void theListingsOwnUexVehicleIdKeepsTheSlugAsEvidence() {
    uexListing.setUexVehicleId(BLD_UEX_ID);
    when(rsiIdentities.findAll()).thenReturn(List.of(identity(pledged, RSI_ID, IDENTITY_SLUG)));

    assertThat(find(uexListing, pledged))
        .singleElement()
        .satisfies(twin -> assertThat(twin.survivor()).isSameAs(pledged));
  }

  @Test
  void aStoreSlugNoIdentityCarriesGivesNoTwin() {
    uexListing.setUrlStore("https://robertsspaceindustries.com/pledge/ships/aegis-idris/idris-m");
    when(rsiIdentities.findAll()).thenReturn(List.of(identity(pledged, RSI_ID, IDENTITY_SLUG)));

    assertThat(find(uexListing, pledged)).isEmpty();
  }

  /**
   * Finds the twins of stored rows against an empty, partial ships kind, so only the rules without
   * a catalogue record decide.
   *
   * @param stored the stored ship types
   * @return the twins
   */
  private @NotNull List<P4kShipTwins.Twin> find(@NotNull ShipType... stored) {
    return twins.find(List.of(stored), ShipManufacturerWords.NONE, List.of(), false, Set.of());
  }

  /**
   * Builds a stored ship type.
   *
   * @param name its name
   * @param guid its P4K GUID, or {@code null}
   * @return the ship type, with an id of its own
   */
  private static @NotNull ShipType row(@NotNull String name, @Nullable UUID guid) {
    ShipType row = new ShipType();
    row.setId(UUID.randomUUID());
    row.setName(name);
    row.setP4kUuid(guid);
    return row;
  }

  /**
   * Builds an RSI identity a ship type holds.
   *
   * @param holder the ship type
   * @param rsiId RSI's Ship Matrix id
   * @param slug RSI's store slug
   * @return the identity
   */
  private static @NotNull ShipTypeRsiIdentity identity(
      @NotNull ShipType holder, int rsiId, @NotNull String slug) {
    return ShipTypeRsiIdentityFixtures.identity(holder.getId(), rsiId, slug, "Idris-P");
  }
}

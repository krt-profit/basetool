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

import de.greluc.krt.profit.basetool.backend.catalogue.internal.StarmapMatchFacts.Fact;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/** What makes a starmap object a UEX location row's beyond doubt (REQ-P4K-116). */
class StarmapSoleMatchTest {

  private StarmapTreeBuilder builder;
  private UUID stanton;
  private UUID crusader;
  private UUID yela;
  private UUID arcCorp;

  @BeforeEach
  void setUp() {
    builder = new StarmapTreeBuilder();
    stanton = builder.add("Stanton", "Star", null);
    crusader = builder.add("Crusader", "Planet", stanton);
    yela = builder.add("Yela", "Moon", crusader);
    arcCorp = builder.add("ArcCorp", "Planet", stanton);
  }

  @Test
  void anObjectOfAnUnconfirmedType_isDoubtful_onlyByItsName() {
    UUID lorville = builder.add("Lorville", "LandingZone", arcCorp);
    unread(builder.unplaced("Lorville Port", null, arcCorp), Fact.TYPE);
    assertThat(certain(lorville())).isEqualTo(lorville);

    unread(builder.unplaced("Lorville", null, arcCorp), Fact.TYPE);

    assertThat(certain(lorville())).isNull();
  }

  @Test
  void onlyATypedMatchByOneOfTheRowsNames_isCertain() {
    builder.add("Lorville Landing", "LandingZone", arcCorp);
    assertThat(certain(lorville())).isNull();

    builder.add("Lorville", "Moon", arcCorp);
    assertThat(certain(lorville())).isNull();

    UUID lorville = builder.add("Lorville", "LandingZone", arcCorp);
    assertThat(certain(lorville())).isEqualTo(lorville);

    builder.add("Lorville", "LandingZone", arcCorp);
    assertThat(certain(lorville())).isNull();
  }

  @ParameterizedTest
  @EnumSource(Fact.class)
  void aMatchWithAnUnconfirmedFact_isNotCertain(Fact fact) {
    UUID lorville = builder.add("Lorville", "LandingZone", arcCorp);
    builder.unread(lorville, fact);

    assertThat(certain(lorville())).isNull();
  }

  @Test
  void aMatchBelowAnObjectTheRunDoesNotList_isNotCertain() {
    UUID district = builder.add("District", "Manmade", arcCorp);
    builder.unlisted(district);
    builder.add("Lorville", "LandingZone", district);

    assertThat(certain(lorville())).isNull();
  }

  @Test
  void aNamesakeBelowAnotherParent_leavesNoCertainMatch() {
    builder.add("Lorville", "LandingZone", arcCorp);
    builder.add("Lorville", "LandingZone", crusader);

    assertThat(certain(lorville())).isNull();
  }

  @Test
  void anUnplacedDuplicateBelowTheNearestParent_leavesNoCertainMatch() {
    builder.unplaced("Lorville", "LandingZone", arcCorp);
    builder.add("Lorville", "LandingZone", stanton);

    assertThat(certain(lorville())).isNull();
  }

  @Test
  void anUnplacedDuplicateBesideThePlacedObject_leavesNoCertainMatch() {
    builder.add("Lorville", "LandingZone", arcCorp);
    builder.unplaced("Lorville", "LandingZone", arcCorp);

    assertThat(certain(lorville())).isNull();
  }

  @Test
  void theOnlyObject_isCertain_alsoWithoutAPosition() {
    StarmapObject lorville = builder.unplaced("Lorville", "LandingZone", arcCorp);

    assertThat(certain(lorville())).isEqualTo(lorville.getP4kUuid());
  }

  @Test
  void anObjectOfTheNicknameBesideOneOfTheName_leavesNoCertainMatch() {
    StarmapPlaceRow station =
        StarmapPlaceRowBuilder.row(
                StarmapPlaceKind.SPACE_STATION, "Green Imperial Housing Exchange")
            .nickname("Grim HEX")
            .moon("Yela")
            .build();
    UUID byNickname = builder.add("Grim HEX", "Manmade", yela);
    assertThat(certain(station)).isEqualTo(byNickname);

    builder.add("Green Imperial Housing Exchange", "Manmade", yela);

    assertThat(certain(station)).isNull();
  }

  @Test
  void anObjectSpelledWithoutSpacesBesideTheExactOne_leavesNoCertainMatch() {
    StarmapPlaceRow city = StarmapPlaceRowBuilder.row(StarmapPlaceKind.CITY, "Area 18").build();
    UUID area18 = builder.add("Area18", "LandingZone", arcCorp);
    assertThat(certain(city)).isEqualTo(area18);

    builder.add("Area 18", "LandingZone", arcCorp);

    assertThat(certain(city)).isNull();
  }

  @Test
  void aNamelessObject_isDoubtful_onlyWithAFittingTypeAndPlace() {
    UUID lorville = builder.add("Lorville", "LandingZone", arcCorp);
    UUID pyro = builder.add("Pyro", "Star", null);
    unread(builder.unplaced(null, "Moon", arcCorp), Fact.NAME);
    unread(builder.unplaced(null, "LandingZone", pyro), Fact.NAME);
    assertThat(certain(lorville())).isEqualTo(lorville);

    unread(builder.unplaced(null, "LandingZone", arcCorp), Fact.NAME);

    assertThat(certain(lorville())).isNull();
  }

  @Test
  void aNamesakeBelowAChainWithAnOpenEnd_isDoubtful() {
    UUID lorville = builder.add("Lorville", "LandingZone", arcCorp);
    StarmapObject open = builder.unplaced("District", "Manmade", null);
    unread(open, Fact.PARENT);
    UUID level = builder.add("Level", "Manmade", open.getP4kUuid());
    assertThat(certain(lorville())).isEqualTo(lorville);

    builder.add("Lorville", "LandingZone", level);

    assertThat(certain(lorville())).isNull();
  }

  @NotNull
  private static StarmapPlaceRow lorville() {
    return StarmapPlaceRowBuilder.row(StarmapPlaceKind.CITY, "Lorville").build();
  }

  private void unread(@NotNull StarmapObject object, @NotNull Fact fact) {
    builder.unread(object.getP4kUuid(), fact);
  }

  @Nullable
  private UUID certain(@NotNull StarmapPlaceRow row) {
    return new StarmapSoleMatch(builder.build(), Set.of()).find(row, stanton);
  }
}

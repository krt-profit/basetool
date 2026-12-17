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

import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutFitReason;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutFitVerdict;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** The fit rule judges an item against a port by type, size and tags (REQ-P4K-103, ADR-0458). */
class LoadoutFitRuleTest {

  /** The port's factory occupant. */
  private static final UUID OCCUPANT = UUID.randomUUID();

  /** An item without tags of its own. */
  private static final GameItemTags NO_TAGS =
      new GameItemTags(UUID.randomUUID(), List.of(), List.of(), null);

  /**
   * Builds a gun port that takes guns of size 1 to 3, offers the hull tag and requires none.
   *
   * @return the port
   */
  @NotNull
  private static ShipTypeLoadoutPort port() {
    ShipTypeLoadoutPort port = new ShipTypeLoadoutPort();
    port.setId(UUID.randomUUID());
    port.setName("hardpoint_nose");
    port.setTypes(List.of("WeaponGun.Gun", "Turret.GunTurret"));
    port.setFlags(List.of());
    port.setMinSize(1);
    port.setMaxSize(3);
    port.setPortTags(List.of("$Krt_Hull"));
    port.setRequiredTags(List.of());
    port.setGameItemId(OCCUPANT);
    return port;
  }

  /**
   * Builds an item's facts.
   *
   * @param type the type, or {@code null}
   * @param subType the subtype, or {@code null}
   * @param size the size, or {@code null}
   * @return the facts of a fresh item
   */
  @NotNull
  private static LoadoutCandidate item(
      @Nullable String type, @Nullable String subType, @Nullable Integer size) {
    return new LoadoutCandidate(UUID.randomUUID(), "Gun", null, type, subType, size);
  }

  /**
   * Builds an item's stored tags.
   *
   * @param tags the tags it carries
   * @param requiredTags the tags it requires
   * @return the row
   */
  @NotNull
  private static GameItemTags tags(@NotNull List<String> tags, @NotNull List<String> requiredTags) {
    return new GameItemTags(UUID.randomUUID(), tags, requiredTags, null);
  }

  @Test
  void anItemThatMeetsEveryRule_fits() {
    LoadoutFitRule.Fit fit = LoadoutFitRule.of(port()).judge(item("WeaponGun", "Gun", 2), NO_TAGS);

    assertThat(fit.verdict()).isEqualTo(LoadoutFitVerdict.FITS);
    assertThat(fit.reasons()).isEmpty();
  }

  @Test
  void theFactoryOccupant_fitsWhateverTheRulesSay() {
    ShipTypeLoadoutPort port = port();
    port.setFlags(List.of("uneditable"));
    LoadoutCandidate occupant = new LoadoutCandidate(OCCUPANT, "Gun", null, "Shield", null, 9);

    LoadoutFitRule.Fit fit = LoadoutFitRule.of(port).judge(occupant, null);

    assertThat(fit.verdict()).isEqualTo(LoadoutFitVerdict.FITS);
    assertThat(fit.reasons()).isEmpty();
  }

  @Test
  void aFixedPort_takesNoOtherItem() {
    ShipTypeLoadoutPort port = port();
    port.setFlags(List.of("uneditable"));

    assertThat(LoadoutFitRule.of(port).judge(item("WeaponGun", "Gun", 2), NO_TAGS).reasons())
        .containsExactly(LoadoutFitReason.FIXED_PORT);
  }

  @ParameterizedTest
  @CsvSource({
    "WeaponGun, Gun, FITS",
    "weapongun, GUN, FITS",
    "WeaponGun, , FITS",
    "WeaponGun, UNDEFINED, FITS",
    "WeaponGun, Rocket, DOES_NOT_FIT",
    "Turret, GunTurret, FITS",
    "Turret, BallTurret, DOES_NOT_FIT",
    "Shield, , DOES_NOT_FIT",
    ", , UNVERIFIED"
  })
  void theTypeAndSubtype_mustBeAnEntryOfThePort(
      String type, String subType, LoadoutFitVerdict verdict) {
    assertThat(LoadoutFitRule.of(port()).judge(item(type, subType, 2), NO_TAGS).verdict())
        .isEqualTo(verdict);
  }

  @Test
  void aPortEntryWithoutSubtype_takesEverySubtypeOfItsType() {
    ShipTypeLoadoutPort port = port();
    port.setTypes(List.of("WeaponGun"));

    assertThat(LoadoutFitRule.of(port).judge(item("WeaponGun", "Rocket", 2), NO_TAGS).verdict())
        .isEqualTo(LoadoutFitVerdict.FITS);
  }

  @Test
  void aPortWithoutTypes_takesNoItemButItsOccupant() {
    ShipTypeLoadoutPort port = port();
    port.setTypes(List.of());

    assertThat(LoadoutFitRule.of(port).judge(item("WeaponGun", "Gun", 2), NO_TAGS).reasons())
        .containsExactly(LoadoutFitReason.TYPE_MISMATCH);
    assertThat(LoadoutFitRule.of(port).takenTypes()).isEmpty();
  }

  @ParameterizedTest
  @CsvSource({"0, SIZE_OUT_OF_RANGE", "1, ", "3, ", "4, SIZE_OUT_OF_RANGE", ", SIZE_UNKNOWN"})
  void theSize_mustLieInThePortsRange(Integer size, LoadoutFitReason reason) {
    List<LoadoutFitReason> reasons =
        LoadoutFitRule.of(port()).judge(item("WeaponGun", "Gun", size), NO_TAGS).reasons();

    assertThat(reasons).isEqualTo(reason == null ? List.of() : List.of(reason));
  }

  @Test
  void aPortWithoutBounds_takesEverySize_evenAnUnknownOne() {
    ShipTypeLoadoutPort port = port();
    port.setMinSize(null);
    port.setMaxSize(null);

    assertThat(LoadoutFitRule.of(port).judge(item("WeaponGun", "Gun", null), NO_TAGS).verdict())
        .isEqualTo(LoadoutFitVerdict.FITS);
  }

  @Test
  void theItem_mustCarryEveryTagThePortRequires_ignoringTheMarkAndCase() {
    ShipTypeLoadoutPort port = port();
    port.setRequiredTags(List.of("Paint_Krt", "$Primary"));
    LoadoutFitRule rule = LoadoutFitRule.of(port);
    LoadoutCandidate gun = item("WeaponGun", "Gun", 2);

    assertThat(rule.judge(gun, tags(List.of("paint_krt", "PRIMARY", "Other"), List.of())).verdict())
        .isEqualTo(LoadoutFitVerdict.FITS);
    assertThat(rule.judge(gun, tags(List.of("Paint_Krt"), List.of())).reasons())
        .containsExactly(LoadoutFitReason.MISSING_REQUIRED_TAG);
  }

  @Test
  void aTagTheItemRequires_andThePortDoesNotShow_leavesTheFitUnverified() {
    LoadoutFitRule rule = LoadoutFitRule.of(port());
    LoadoutCandidate gun = item("WeaponGun", "Gun", 2);

    assertThat(rule.judge(gun, tags(List.of(), List.of("krt_hull"))).verdict())
        .isEqualTo(LoadoutFitVerdict.FITS);
    LoadoutFitRule.Fit foreign = rule.judge(gun, tags(List.of(), List.of("VNCL_Scythe_Base")));
    assertThat(foreign.verdict()).isEqualTo(LoadoutFitVerdict.UNVERIFIED);
    assertThat(foreign.reasons()).containsExactly(LoadoutFitReason.PORT_TAGS_INCOMPLETE);
  }

  @Test
  void anItemWithoutStoredTags_cannotBeVerified() {
    assertThat(LoadoutFitRule.of(port()).judge(item("WeaponGun", "Gun", 2), null).reasons())
        .containsExactly(LoadoutFitReason.ITEM_TAGS_UNKNOWN);
  }

  @Test
  void theWorstReason_decides_andEveryReasonIsListedInDeclarationOrder() {
    ShipTypeLoadoutPort port = port();
    port.setFlags(List.of("uneditable"));

    LoadoutFitRule.Fit fit = LoadoutFitRule.of(port).judge(item("Shield", null, null), null);

    assertThat(fit.verdict()).isEqualTo(LoadoutFitVerdict.DOES_NOT_FIT);
    assertThat(fit.reasons())
        .containsExactly(
            LoadoutFitReason.FIXED_PORT,
            LoadoutFitReason.TYPE_MISMATCH,
            LoadoutFitReason.SIZE_UNKNOWN,
            LoadoutFitReason.ITEM_TAGS_UNKNOWN);
  }

  @Test
  void theTakenTypes_areThePortsTypesWithoutSubtypes_inLowerCase() {
    assertThat(LoadoutFitRule.of(port()).takenTypes())
        .containsExactlyInAnyOrder("weapongun", "turret");
  }
}

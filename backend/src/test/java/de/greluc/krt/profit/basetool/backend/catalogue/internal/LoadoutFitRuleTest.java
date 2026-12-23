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

import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutFit;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutFitReason;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutFitVerdict;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutItem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutItemTags;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutPort;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kPortEditability;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kPortVisibility;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The fit rule judges an item against a port by type, size and tags, the vehicle's tags included
 * (REQ-P4K-103, ADR-0458).
 */
class LoadoutFitRuleTest {

  /** The port's factory occupant. */
  private static final UUID OCCUPANT = UUID.randomUUID();

  /** An item without tags of its own. */
  private static final LoadoutItemTags NO_TAGS = new LoadoutItemTags(List.of(), List.of());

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
   * Builds the rule of a port whose vehicle declares no tags.
   *
   * @param port the port
   * @return the rule
   */
  @NotNull
  private static LoadoutFitRule rule(@NotNull ShipTypeLoadoutPort port) {
    return LoadoutFitRule.of(own(port), new LoadoutFitRule.VehicleTags(List.of(), List.of()));
  }

  /**
   * Reads a stored port as one of the vehicle's own.
   *
   * @param port the stored port
   * @return the port
   */
  @NotNull
  private static LoadoutPort own(@NotNull ShipTypeLoadoutPort port) {
    return LoadoutPortForest.ofShip(List.of(port)).getFirst();
  }

  /**
   * Builds the same port as the top-level port of a mounted item.
   *
   * @return the port
   */
  @NotNull
  private static LoadoutPort portOfAMountedItem() {
    ShipTypeLoadoutPort own = port();
    GameItemLoadoutPort port = new GameItemLoadoutPort();
    port.setId(UUID.randomUUID());
    port.setOwnerItemId(UUID.randomUUID());
    port.setName(own.getName());
    port.setTypes(own.getTypes());
    port.setFlags(own.getFlags());
    port.setPortTags(own.getPortTags());
    port.setRequiredTags(own.getRequiredTags());
    return LoadoutPortForest.ofItem(List.of(port)).getFirst();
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
  private static LoadoutItem item(
      @Nullable String type, @Nullable String subType, @Nullable Integer size) {
    return new LoadoutItem(UUID.randomUUID(), "Gun", null, type, subType, size, true, null);
  }

  /**
   * Gives an item tags.
   *
   * @param item the item
   * @param tags its tags, or {@code null} when the catalogue states none
   * @return the same item with the tags
   */
  @NotNull
  private static LoadoutItem tagged(@NotNull LoadoutItem item, @Nullable LoadoutItemTags tags) {
    return new LoadoutItem(
        item.id(),
        item.name(),
        item.nameDe(),
        item.type(),
        item.subType(),
        item.size(),
        true,
        tags);
  }

  /**
   * Builds an item's tags.
   *
   * @param tags the tags it carries
   * @param requiredTags the tags it requires
   * @return the row
   */
  @NotNull
  private static LoadoutItemTags tags(
      @NotNull List<String> tags, @NotNull List<String> requiredTags) {
    return new LoadoutItemTags(tags, requiredTags);
  }

  @Test
  void anItemThatMeetsEveryRule_fits() {
    LoadoutFit fit = rule(port()).judge(tagged(item("WeaponGun", "Gun", 2), NO_TAGS));

    assertThat(fit.verdict()).isEqualTo(LoadoutFitVerdict.FITS);
    assertThat(fit.reasons()).isEmpty();
  }

  @Test
  void theFactoryOccupant_fitsWhateverTheRulesSay() {
    ShipTypeLoadoutPort port = port();
    port.setFlags(List.of("uneditable"));
    LoadoutItem occupant = new LoadoutItem(OCCUPANT, "Gun", null, "Shield", null, 9, true, null);

    LoadoutFit fit = rule(port).judge(tagged(occupant, null));

    assertThat(fit.verdict()).isEqualTo(LoadoutFitVerdict.FITS);
    assertThat(fit.reasons()).isEmpty();
  }

  @Test
  void aFixedPort_takesNoOtherItem() {
    ShipTypeLoadoutPort port = port();
    port.setFlags(List.of("uneditable"));

    assertThat(rule(port).judge(tagged(item("WeaponGun", "Gun", 2), NO_TAGS)).reasons())
        .containsExactly(LoadoutFitReason.FIXED_PORT);
  }

  @ParameterizedTest
  @CsvSource({
    "UNEDITABLE, editable, true",
    "CONFLICTING, editable, true",
    "EDITABLE, uneditable, false",
    "PRESENT_UNMARKED, uneditable, false",
    ", UnEditable, true",
    ", editable, false"
  })
  void whetherAPortIsFixed_followsTheStatedEditability_elseTheFlagInAnyCase(
      P4kPortEditability editability, String flag, boolean fixed) {
    ShipTypeLoadoutPort port = port();
    port.setMountEditability(editability);
    port.setFlags(List.of(flag));

    assertThat(rule(port).judge(tagged(item("WeaponGun", "Gun", 2), NO_TAGS)).reasons())
        .isEqualTo(fixed ? List.of(LoadoutFitReason.FIXED_PORT) : List.of());
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "Shield",
        "Cooler",
        "PowerPlant.Power",
        "Radar",
        "QuantumDrive",
        "FlightController"
      })
  void aHiddenPortOfTheSixTypes_takesAFittingItem_unlessItIsFixed(String type) {
    ShipTypeLoadoutPort port = port();
    port.setTypes(List.of(type));
    port.setVisibility(P4kPortVisibility.INVISIBLE);
    LoadoutItem part = tagged(item(type.split("\\.", -1)[0], null, 2), NO_TAGS);

    assertThat(rule(port).judge(part)).isEqualTo(LoadoutFit.FITS);
    port.setMountEditability(P4kPortEditability.UNEDITABLE);
    assertThat(rule(port).judge(part).reasons())
        .containsExactly(LoadoutFitReason.FIXED_PORT, LoadoutFitReason.HIDDEN_PORT);
  }

  @Test
  void anotherHiddenPort_takesOnlyItsOccupant() {
    ShipTypeLoadoutPort port = port();
    port.setFlags(List.of("Invisible"));
    LoadoutItem occupant = new LoadoutItem(OCCUPANT, "Gun", null, "WeaponGun", null, 2, true, null);

    assertThat(rule(port).judge(tagged(item("WeaponGun", "Gun", 2), NO_TAGS)).reasons())
        .containsExactly(LoadoutFitReason.HIDDEN_PORT);
    assertThat(rule(port).judge(occupant)).isEqualTo(LoadoutFit.FITS);
  }

  @Test
  void aPortWhosePathAnotherOneShares_takesOnlyItsOccupant() {
    ShipTypeLoadoutPort twin = port();
    twin.setName("HARDPOINT_Nose");
    twin.setPosition(1);
    LoadoutFitRule rule =
        LoadoutFitRule.of(
            LoadoutPortForest.ofShip(List.of(port(), twin)).getFirst(),
            new LoadoutFitRule.VehicleTags(List.of(), List.of()));

    assertThat(rule.judge(tagged(item("WeaponGun", "Gun", 2), NO_TAGS)).reasons())
        .containsExactly(LoadoutFitReason.PATH_SHARED);
    assertThat(rule.judge(new LoadoutItem(OCCUPANT, "Gun", null, "WeaponGun", null, 2, true, null)))
        .isEqualTo(LoadoutFit.FITS);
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
    assertThat(rule(port()).judge(tagged(item(type, subType, 2), NO_TAGS)).verdict())
        .isEqualTo(verdict);
  }

  @Test
  void aPortEntryWithoutSubtype_takesEverySubtypeOfItsType() {
    ShipTypeLoadoutPort port = port();
    port.setTypes(List.of("WeaponGun"));

    assertThat(rule(port).judge(tagged(item("WeaponGun", "Rocket", 2), NO_TAGS)).verdict())
        .isEqualTo(LoadoutFitVerdict.FITS);
  }

  @Test
  void aPortWithoutTypes_takesNoItemButItsOccupant() {
    ShipTypeLoadoutPort port = port();
    port.setTypes(List.of());

    assertThat(rule(port).judge(tagged(item("WeaponGun", "Gun", 2), NO_TAGS)).reasons())
        .containsExactly(LoadoutFitReason.TYPE_MISMATCH);
    assertThat(rule(port).takenTypes()).isEmpty();
  }

  @ParameterizedTest
  @CsvSource({"0, SIZE_OUT_OF_RANGE", "1, ", "3, ", "4, SIZE_OUT_OF_RANGE", ", SIZE_UNKNOWN"})
  void theSize_mustLieInThePortsRange(Integer size, LoadoutFitReason reason) {
    List<LoadoutFitReason> reasons =
        rule(port()).judge(tagged(item("WeaponGun", "Gun", size), NO_TAGS)).reasons();

    assertThat(reasons).isEqualTo(reason == null ? List.of() : List.of(reason));
  }

  @Test
  void aPortWithoutBounds_takesEverySize_evenAnUnknownOne() {
    ShipTypeLoadoutPort port = port();
    port.setMinSize(null);
    port.setMaxSize(null);

    assertThat(rule(port).judge(tagged(item("WeaponGun", "Gun", null), NO_TAGS)).verdict())
        .isEqualTo(LoadoutFitVerdict.FITS);
  }

  @Test
  void theItem_mustCarryEveryTagThePortRequires_ignoringTheMarkAndCase() {
    ShipTypeLoadoutPort port = port();
    port.setRequiredTags(List.of("Paint_Krt", "$Primary"));
    LoadoutFitRule rule = rule(port);
    LoadoutItem gun = item("WeaponGun", "Gun", 2);

    assertThat(
            rule.judge(tagged(gun, tags(List.of("paint_krt", "PRIMARY", "Other"), List.of())))
                .verdict())
        .isEqualTo(LoadoutFitVerdict.FITS);
    assertThat(rule.judge(tagged(gun, tags(List.of("Paint_Krt"), List.of()))).reasons())
        .containsExactly(LoadoutFitReason.MISSING_REQUIRED_TAG);
  }

  @Test
  void atAVehiclesOwnPort_aTagTheItemRequires_mustBeOfferedByThePortOrTheVehicle() {
    LoadoutFitRule rule =
        LoadoutFitRule.of(
            own(port()), new LoadoutFitRule.VehicleTags(List.of("$KRT_Scythe"), List.of()));
    LoadoutItem gun = item("WeaponGun", "Gun", 2);

    assertThat(rule.judge(tagged(gun, tags(List.of(), List.of("krt_hull")))).verdict())
        .isEqualTo(LoadoutFitVerdict.FITS);
    assertThat(rule.judge(tagged(gun, tags(List.of(), List.of("krt_scythe")))).verdict())
        .isEqualTo(LoadoutFitVerdict.FITS);
    LoadoutFit foreign = rule.judge(tagged(gun, tags(List.of(), List.of("VNCL_Blade"))));
    assertThat(foreign.verdict()).isEqualTo(LoadoutFitVerdict.DOES_NOT_FIT);
    assertThat(foreign.reasons()).containsExactly(LoadoutFitReason.PORT_LACKS_TAG);
  }

  @Test
  void atAVehiclesOwnPort_theItem_mustCarryEveryTagTheVehicleRequires() {
    LoadoutFitRule rule =
        LoadoutFitRule.of(
            own(port()), new LoadoutFitRule.VehicleTags(List.of(), List.of("Krt_Only")));
    LoadoutItem gun = item("WeaponGun", "Gun", 2);

    assertThat(rule.judge(tagged(gun, tags(List.of("$krt_only"), List.of()))).verdict())
        .isEqualTo(LoadoutFitVerdict.FITS);
    assertThat(rule.judge(tagged(gun, NO_TAGS)).reasons())
        .containsExactly(LoadoutFitReason.MISSING_REQUIRED_TAG);
  }

  @Test
  void atAPortOfAMountedItem_theVehiclesTags_canOnlyLeaveTheFitUnverified() {
    LoadoutFitRule rule =
        LoadoutFitRule.of(
            portOfAMountedItem(),
            new LoadoutFitRule.VehicleTags(List.of("KRT_Scythe"), List.of("Krt_Only")));
    LoadoutItem gun = item("WeaponGun", "Gun", 2);

    assertThat(rule.judge(tagged(gun, tags(List.of("Krt_Only"), List.of("krt_hull")))).verdict())
        .isEqualTo(LoadoutFitVerdict.FITS);
    assertThat(rule.judge(tagged(gun, NO_TAGS)).reasons())
        .containsExactly(LoadoutFitReason.LACKS_VEHICLE_TAG);
    LoadoutFit inherited =
        rule.judge(tagged(gun, tags(List.of("Krt_Only"), List.of("KRT_Scythe"))));
    assertThat(inherited.verdict()).isEqualTo(LoadoutFitVerdict.UNVERIFIED);
    assertThat(inherited.reasons()).containsExactly(LoadoutFitReason.PORT_TAGS_INCOMPLETE);
  }

  @Test
  void unknownVehicleTags_leaveEveryFitUnverified_andATagThePortDoesNotShowIncomplete() {
    LoadoutFitRule rule = LoadoutFitRule.of(own(port()), null);
    LoadoutItem gun = item("WeaponGun", "Gun", 2);

    LoadoutFit plain = rule.judge(tagged(gun, NO_TAGS));
    assertThat(plain.verdict()).isEqualTo(LoadoutFitVerdict.UNVERIFIED);
    assertThat(plain.reasons()).containsExactly(LoadoutFitReason.VEHICLE_TAGS_UNKNOWN);
    assertThat(rule.judge(tagged(gun, tags(List.of(), List.of("VNCL_Scythe_Base")))).reasons())
        .containsExactly(
            LoadoutFitReason.VEHICLE_TAGS_UNKNOWN, LoadoutFitReason.PORT_TAGS_INCOMPLETE);
  }

  @Test
  void theVehicleTags_areKnownOnlyWhenTheShipTypeStatesBothLists() {
    ShipType ship = new ShipType();
    ship.setItemPortTags(List.of("KRT_Scythe"));

    assertThat(LoadoutFitRule.VehicleTags.of(ship)).isNull();
    ship.setRequiredItemTags(List.of());
    assertThat(LoadoutFitRule.VehicleTags.of(ship))
        .isEqualTo(new LoadoutFitRule.VehicleTags(List.of("KRT_Scythe"), List.of()));
  }

  @Test
  void anItemWithoutStoredTags_cannotBeVerified() {
    assertThat(rule(port()).judge(tagged(item("WeaponGun", "Gun", 2), null)).reasons())
        .containsExactly(LoadoutFitReason.ITEM_TAGS_UNKNOWN);
  }

  @Test
  void theWorstReason_decides_andEveryReasonIsListedInDeclarationOrder() {
    ShipTypeLoadoutPort port = port();
    port.setFlags(List.of("uneditable"));

    LoadoutFit fit = rule(port).judge(tagged(item("Shield", null, null), null));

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
    assertThat(rule(port()).takenTypes()).containsExactlyInAnyOrder("weapongun", "turret");
  }
}

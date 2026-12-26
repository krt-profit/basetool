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

package de.greluc.krt.profit.basetool.backend.loadout.internal;

import static de.greluc.krt.profit.basetool.backend.loadout.internal.EquipmentFixtures.NOSE;
import static de.greluc.krt.profit.basetool.backend.loadout.internal.EquipmentFixtures.NOSE_GUN;
import static de.greluc.krt.profit.basetool.backend.loadout.internal.EquipmentFixtures.SHIELD;
import static de.greluc.krt.profit.basetool.backend.loadout.internal.EquipmentFixtures.entry;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintStatProperty;
import de.greluc.krt.profit.basetool.backend.hangar.api.Ship;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.kernel.NotFoundException;
import de.greluc.krt.profit.basetool.backend.loadout.api.Acquisition;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutCreateRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutEquipmentRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.SlotAssignmentDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.SlotEntryRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.WeaponAssignment;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import jakarta.persistence.EntityManager;
import jakarta.validation.Validator;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.transaction.annotation.Transactional;

/** Covers what the values of a loadout are compared with (REQ-LCALC-008). */
@SpringBootTest
@Transactional
class LoadoutComparisonServiceTest {

  private static final int FULL_QUALITY = 1000;

  @Autowired private LoadoutComparisonService service;
  @Autowired private LoadoutCalculationService calculations;
  @Autowired private LoadoutService loadouts;
  @Autowired private LoadoutEquipmentService equipment;
  @Autowired private ApplicationContext context;
  @Autowired private EntityManager entityManager;
  @Autowired private Validator validator;

  private HangarFixtures hangar;
  private EquipmentFixtures parts;
  private User member;
  private Ship ship;

  @BeforeEach
  void seed() {
    hangar = HangarFixtures.of(context).withTag("Compare" + UUID.randomUUID());
    parts = new EquipmentFixtures(context, hangar);
    member = hangar.user("member");
    ship = hangar.ship(member, parts.type);
    PartValueFixtures values = new PartValueFixtures(entityManager);
    values.gun(parts.gun, 10.0, 2.0, 600.0);
    values.gun(parts.otherGun, 30.0, 0.0, 300.0);
    values.stat(parts.shield, BlueprintStatProperty.SHIELD_MAX_HEALTH, 1000.0);
    values.stat(parts.otherShield, BlueprintStatProperty.SHIELD_MAX_HEALTH, 5000.0);
  }

  @Test
  void theDefaultLoadout_ignoresTheSlotsOnView_butKeepsTheirAssignment() {
    List<SlotAssignmentDto> assigned =
        List.of(new SlotAssignmentDto(NOSE, WeaponAssignment.OWN_GROUP));

    LoadoutValuesDto basis =
        compare(LoadoutBasis.DEFAULT, null, assigned, entry(SHIELD, parts.otherShield));

    assertThat(basis).isEqualTo(calculated(assigned));
    assertThat(basis.defence().shieldCapacity().value()).isEqualTo(1000.0);
    assertThat(basis.damage().groups())
        .extracting(group -> group.mount() == null ? null : group.mount().slot())
        .contains(NOSE);
  }

  @Test
  void aStoredLoadout_comparedWithItself_hasTheSameValues_whateverItsAssignment() {
    SlotEntryRequest shield = entry(SHIELD, parts.otherShield);
    UUID stored =
        stored(ship, "Escort", new SlotAssignmentDto(NOSE, WeaponAssignment.OWN_GROUP), shield);
    List<SlotAssignmentDto> onView = List.of(new SlotAssignmentDto(NOSE, WeaponAssignment.PILOT));

    assertThat(compare(LoadoutBasis.LOADOUT, stored, onView, shield))
        .isEqualTo(calculated(onView, shield));
  }

  @Test
  void aLoadoutOfAnotherOwnShipOfTheType_isABasis_oneOfAnotherTypeIsNot() {
    UUID sameType =
        stored(hangar.ship(member, parts.type), "Twin", null, entry(NOSE_GUN, parts.otherGun));
    UUID otherType =
        stored(
            hangar.ship(
                member, LoadoutFixtures.of(context).withPorts(hangar.shipType("Other type", true))),
            "Foreign",
            null);

    assertThat(compare(LoadoutBasis.LOADOUT, sameType, List.of()))
        .isEqualTo(calculated(List.of(), entry(NOSE_GUN, parts.otherGun)));
    assertThatThrownBy(() -> compare(LoadoutBasis.LOADOUT, otherType, List.of()))
        .isInstanceOf(NotFoundException.class);
  }

  @Test
  void withoutQuality_everyCraftedPartHasItsFactoryValues() {
    new RecipeFixtures(context)
        .recipe(
            parts.otherShield, 1, null, BlueprintStatProperty.SHIELD_MAX_HEALTH.getPropertyKey());
    entityManager.flush();
    entityManager.clear();
    SlotEntryRequest crafted =
        new SlotEntryRequest(
            SHIELD,
            parts.otherShield,
            Acquisition.CRAFTED,
            null,
            List.of(RecipeFixtures.quality(0, FULL_QUALITY)));

    assertThat(calculated(List.of(), crafted).defence().shieldCapacity().value())
        .isNotEqualTo(5000.0);
    assertThat(
            compare(LoadoutBasis.WITHOUT_QUALITY, null, List.of(), crafted)
                .defence()
                .shieldCapacity()
                .value())
        .isEqualTo(5000.0);
  }

  @Test
  void theOffer_listsTheOwnLoadoutsOfTheType_theShipsFirst() {
    stored(ship, "Zulu", null);
    stored(hangar.ship(member, parts.type), "Alpha", null);
    stored(
        hangar.ship(
            member, LoadoutFixtures.of(context).withPorts(hangar.shipType("Other type", true))),
        "Foreign",
        null);
    User stranger = hangar.user("stranger");
    Ship strangers = hangar.ship(stranger, parts.type);
    loadouts.create(stranger.getId(), strangers.getId(), new LoadoutCreateRequest("Hidden", null));

    assertThat(service.comparable(member.getId(), ship.getId()))
        .extracting(ComparableLoadoutDto::name)
        .containsExactly("Zulu", "Alpha");
  }

  @Test
  void theOfferForAShare_listsTheOwnLoadoutsOfTheType_byName() {
    stored(ship, "Zulu", null);
    stored(hangar.ship(member, parts.type), "alpha", null);
    User stranger = hangar.user("stranger");
    loadouts.create(
        stranger.getId(),
        hangar.ship(stranger, parts.type).getId(),
        new LoadoutCreateRequest("Hidden", null));

    assertThat(service.comparableOfType(member.getId(), parts.type.getId()))
        .extracting(ComparableLoadoutDto::name)
        .containsExactly("alpha", "Zulu");
  }

  @Test
  void aLoadout_isNamedExactlyForItsBasis() {
    assertThat(validator.validate(request(LoadoutBasis.LOADOUT, null, List.of()))).hasSize(1);
    assertThat(validator.validate(request(LoadoutBasis.DEFAULT, UUID.randomUUID(), List.of())))
        .hasSize(1);
    assertThat(validator.validate(request(LoadoutBasis.DEFAULT, null, List.of()))).isEmpty();
  }

  private @NotNull UUID stored(
      @NotNull Ship on,
      @NotNull String name,
      @Nullable SlotAssignmentDto assignment,
      SlotEntryRequest... entries) {
    UUID id =
        loadouts.create(member.getId(), on.getId(), new LoadoutCreateRequest(name, null)).id();
    if (entries.length > 0 || assignment != null) {
      equipment.save(
          member.getId(),
          id,
          new LoadoutEquipmentRequest(
              0L,
              Arrays.asList(entries),
              null,
              assignment == null ? List.of() : List.of(assignment)));
    }
    return id;
  }

  private @NotNull LoadoutValuesDto calculated(
      @NotNull List<SlotAssignmentDto> assignments, SlotEntryRequest... entries) {
    return calculations
        .calculate(
            member.getId(),
            ship.getId(),
            new LoadoutCalculationRequest(Arrays.asList(entries), assignments))
        .values();
  }

  private @NotNull LoadoutValuesDto compare(
      @NotNull LoadoutBasis basis,
      @Nullable UUID loadoutId,
      @NotNull List<SlotAssignmentDto> assignments,
      SlotEntryRequest... entries) {
    return service.values(
        member.getId(), ship.getId(), request(basis, loadoutId, assignments, entries));
  }

  private static @NotNull LoadoutComparisonRequest request(
      @NotNull LoadoutBasis basis,
      @Nullable UUID loadoutId,
      @NotNull List<SlotAssignmentDto> assignments,
      SlotEntryRequest... entries) {
    return new LoadoutComparisonRequest(basis, loadoutId, Arrays.asList(entries), assignments);
  }
}

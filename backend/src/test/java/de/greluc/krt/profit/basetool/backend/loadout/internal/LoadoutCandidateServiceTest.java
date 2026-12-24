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
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutFitVerdict;
import de.greluc.krt.profit.basetool.backend.hangar.api.Ship;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.kernel.NotFoundException;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutPartDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutProblemCode;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutRefusedException;
import de.greluc.krt.profit.basetool.backend.loadout.api.SlotEntryRequest;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import de.greluc.krt.profit.basetool.backend.support.StatementCounter;
import jakarta.persistence.EntityManager;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/**
 * Covers the parts offered for a slot, each with its own values (REQ-LOADOUT-028, REQ-LCALC-008).
 */
@SpringBootTest
@Transactional
class LoadoutCandidateServiceTest {

  @Autowired private LoadoutCandidateService service;
  @Autowired private ApplicationContext context;
  @Autowired private EntityManager entityManager;
  @Autowired private JdbcTemplate jdbc;

  private HangarFixtures hangar;
  private EquipmentFixtures parts;
  private PartValueFixtures values;
  private User member;
  private Ship ship;

  @BeforeEach
  void seed() {
    hangar = HangarFixtures.of(context).withTag("Candidates" + UUID.randomUUID());
    parts = new EquipmentFixtures(context, hangar);
    values = new PartValueFixtures(entityManager);
    member = hangar.user("member");
    ship = hangar.ship(member, parts.type);
    values.stat(parts.shield, BlueprintStatProperty.SHIELD_MAX_HEALTH, 1000.0);
    values.stat(parts.otherShield, BlueprintStatProperty.SHIELD_MAX_HEALTH, 5000.0);
    values.gun(parts.gun, 10.0, 2.0, 600.0);
    values.gun(parts.otherGun, 30.0, 0.0, 300.0);
  }

  @Test
  void theFactoryPartComesFirst_andEachPartShowsItsOwnValues() {
    LoadoutCandidatesDto answer = candidates(SHIELD);

    assertThat(answer.slot()).isEqualTo(SHIELD);
    LoadoutCandidateDto factory = answer.candidates().getFirst();
    assertThat(factory.part().itemId()).isEqualTo(parts.shield);
    assertThat(factory.factoryPart()).isTrue();
    assertThat(factory.verdict()).isEqualTo(LoadoutFitVerdict.FITS);
    assertThat(capacity(factory)).isEqualTo(1000.0);
    LoadoutCandidateDto other = candidate(answer, parts.otherShield);
    assertThat(other.factoryPart()).isFalse();
    assertThat(capacity(other)).isEqualTo(5000.0);
  }

  @Test
  void aPartTheFitRuleRefuses_isNotOffered() {
    assertThat(candidates(NOSE_GUN).candidates())
        .extracting(LoadoutCandidateDto::part)
        .extracting(LoadoutPartDto::itemId)
        .contains(parts.gun, parts.otherGun)
        .doesNotContain(parts.bigGun, parts.shield);
  }

  @Test
  void aRetiredPart_isNotOffered() {
    parts.retire(parts.otherShield);
    entityManager.clear();

    assertThat(candidates(SHIELD).candidates())
        .extracting(LoadoutCandidateDto::part)
        .extracting(LoadoutPartDto::itemId)
        .doesNotContain(parts.otherShield);
  }

  @Test
  void aPartWhoseTagsNobodyStated_isOfferedAsUnverified() {
    jdbc.update("DELETE FROM game_item_tags WHERE game_item_id = ?", parts.otherShield);

    assertThat(candidate(candidates(SHIELD), parts.otherShield).verdict())
        .isEqualTo(LoadoutFitVerdict.UNVERIFIED);
  }

  @Test
  void aSlotBelowAnUnsavedPart_isJudgedByThatPart() {
    LoadoutCandidatesDto answer = candidates(NOSE + "/left", entry(NOSE, parts.otherTurret));

    assertThat(candidate(answer, parts.otherGun).verdict()).isNotNull();
    assertThat(answer.candidates()).noneMatch(LoadoutCandidateDto::factoryPart);
  }

  @Test
  void anOwnedBlueprint_isMarked_andAPartWithoutOneSaysNothing() {
    RecipeFixtures recipes = new RecipeFixtures(context);
    recipes.recipe(
        parts.otherShield, 1, null, BlueprintStatProperty.SHIELD_MAX_HEALTH.getPropertyKey());

    LoadoutCandidatesDto answer = candidates(SHIELD);

    assertThat(candidate(answer, parts.otherShield).blueprintOwned()).isFalse();
    assertThat(candidate(answer, parts.shield).blueprintOwned()).isNull();
  }

  @Test
  void aSlotNobodyCanSet_isRefused_andNamed() {
    for (String slot : List.of("seat", NOSE + "/left", "gone")) {
      assertThatThrownBy(() -> candidates(slot))
          .isInstanceOfSatisfying(
              LoadoutRefusedException.class,
              refusal ->
                  assertThat(refusal.getProblemCode())
                      .isEqualTo(LoadoutProblemCode.LOADOUT_SLOT_NOT_SETTABLE));
    }
  }

  @Test
  void aFixedSlot_takesOnlyItsFactoryPart() {
    assertThat(candidates("cooler").candidates())
        .singleElement()
        .matches(LoadoutCandidateDto::factoryPart);
  }

  @Test
  void aRetiredFactoryPart_isOffered_sinceASaveAcceptsIt() {
    parts.retire(parts.shield);
    entityManager.clear();

    assertThat(candidates(SHIELD).candidates())
        .filteredOn(LoadoutCandidateDto::factoryPart)
        .singleElement()
        .satisfies(it -> assertThat(it.part().itemId()).isEqualTo(parts.shield));
  }

  @Test
  void aShipOfAnotherMember_isRefusedLikeAnUnknownOne() {
    User stranger = hangar.user("stranger");
    LoadoutCandidatesRequest request = new LoadoutCandidatesRequest(SHIELD, List.of());

    assertThatThrownBy(() -> service.candidates(stranger.getId(), ship.getId(), request))
        .isInstanceOf(NotFoundException.class);
  }

  @Test
  void theNumberOfQueries_doesNotGrowWithTheParts() throws Exception {
    long few = queries();
    for (int index = 0; index < 12; index++) {
      parts.item("Shield " + index, "Shield", 1);
    }

    assertThat(queries()).isEqualTo(few);
  }

  @Test
  void onlyThePaintsOfTheShipType_thatStillExist_areOffered() {
    assertThat(service.paints(member.getId(), ship.getId()))
        .extracting(LoadoutPartDto::itemId)
        .containsExactly(parts.paint);

    parts.retire(parts.paint);
    entityManager.clear();

    assertThat(service.paints(member.getId(), ship.getId())).isEmpty();
  }

  private long queries() throws Exception {
    entityManager.flush();
    entityManager.clear();
    return StatementCounter.preparedBy(() -> candidates(SHIELD));
  }

  private @NotNull LoadoutCandidatesDto candidates(
      @NotNull String slot, SlotEntryRequest... entries) {
    return service.candidates(
        member.getId(), ship.getId(), new LoadoutCandidatesRequest(slot, Arrays.asList(entries)));
  }

  private static @NotNull LoadoutCandidateDto candidate(
      @NotNull LoadoutCandidatesDto answer, @NotNull UUID item) {
    return answer.candidates().stream()
        .filter(candidate -> item.equals(candidate.part().itemId()))
        .findFirst()
        .orElseThrow();
  }

  private static double capacity(@NotNull LoadoutCandidateDto candidate) {
    return candidate.values().defence().shieldCapacity().value();
  }
}

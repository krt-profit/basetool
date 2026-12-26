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

import static de.greluc.krt.profit.basetool.backend.loadout.internal.EquipmentFixtures.NOSE_GUN;
import static de.greluc.krt.profit.basetool.backend.loadout.internal.EquipmentFixtures.SHIELD;
import static de.greluc.krt.profit.basetool.backend.loadout.internal.EquipmentFixtures.entry;
import static de.greluc.krt.profit.basetool.backend.loadout.internal.RecipeFixtures.quality;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.greluc.krt.profit.basetool.backend.blueprint.api.PersonalBlueprint;
import de.greluc.krt.profit.basetool.backend.blueprint.api.PersonalBlueprintRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Blueprint;
import de.greluc.krt.profit.basetool.backend.hangar.api.Ship;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.loadout.api.Acquisition;
import de.greluc.krt.profit.basetool.backend.loadout.api.ActiveLoadoutRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutCopyRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutCreateRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutEquipmentDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutEquipmentRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutProblemCode;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutRefusedException;
import de.greluc.krt.profit.basetool.backend.loadout.api.NotesAccess;
import de.greluc.krt.profit.basetool.backend.loadout.api.PartQualityDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.SlotEntryDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.SlotEntryRequest;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import jakarta.persistence.EntityManager;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/**
 * Covers how a member got a part and the qualities of a crafted one (REQ-LOADOUT-007,
 * REQ-LOADOUT-008, REQ-LOADOUT-017).
 */
@SpringBootTest
@Transactional
class LoadoutAcquisitionTest {

  /** The tables a booking or an owned blueprint would change. */
  private static final List<String> BOOKING_TABLES =
      List.of("inventory_item", "personal_inventory_item", "personal_blueprint");

  @Autowired private LoadoutEquipmentService service;
  @Autowired private LoadoutViewService views;
  @Autowired private LoadoutService loadouts;
  @Autowired private ActiveLoadoutService activeLoadouts;
  @Autowired private PersonalBlueprintRepository personalBlueprints;
  @Autowired private ApplicationContext context;
  @Autowired private EntityManager entityManager;
  @Autowired private JdbcTemplate jdbc;

  private EquipmentFixtures parts;
  private RecipeFixtures recipes;
  private User member;
  private Ship ship;
  private LoadoutDto loadout;

  @BeforeEach
  void seed() {
    HangarFixtures hangar = HangarFixtures.of(context).withTag("Acquired" + UUID.randomUUID());
    parts = new EquipmentFixtures(context, hangar);
    recipes = new RecipeFixtures(context);
    member = hangar.user("member");
    ship = hangar.ship(member, parts.type);
    loadout =
        loadouts.create(member.getId(), ship.getId(), new LoadoutCreateRequest("Escort", null));
  }

  @Test
  void withoutAStatement_theAcquisitionIsUnknown_andAnEmptySlotHasNone() {
    List<SlotEntryDto> saved =
        save(0, entry(NOSE_GUN, null), entry(SHIELD, parts.otherShield)).entries();

    assertThat(saved)
        .extracting(SlotEntryDto::acquisition)
        .containsExactly(null, Acquisition.UNKNOWN);
  }

  @ParameterizedTest
  @EnumSource(Acquisition.class)
  void theFactoryPart_canCarryEveryAcquisition(Acquisition acquisition) {
    assertThat(save(0, got(parts.shield, acquisition, null)).entries())
        .extracting(SlotEntryDto::acquisition)
        .containsExactly(acquisition);
  }

  @Test
  void aCraftedPart_getsItsBlueprint_andAQualityOf500IsNotStored() {
    Blueprint recipe = recipes.recipe(parts.otherShield, 3, null);

    SlotEntryDto saved =
        save(0, crafted(null, quality(0, 1000), quality(1, 500), quality(2, 0)))
            .entries()
            .getFirst();

    assertThat(saved.blueprintGuid()).isEqualTo(recipe.getP4kUuid());
    assertThat(saved.qualities()).containsExactlyInAnyOrder(quality(0, 1000), quality(2, 0));
    assertThat(service.view(member.getId(), loadout.id()).entries()).containsExactly(saved);
  }

  @Test
  void savingWithoutTheBlueprintTheServerFilledIn_changesNothing() {
    recipes.recipe(parts.otherShield, 1, null);
    LoadoutEquipmentDto saved = save(0, crafted(null, quality(0, 900)));

    assertThat(save(1, crafted(null, quality(0, 900)))).isEqualTo(saved);
  }

  @Test
  void anItemWithoutABlueprint_canBeCrafted_butTakesNoQuality() {
    refused(LoadoutProblemCode.LOADOUT_QUALITY_NOT_ALLOWED, crafted(null, quality(0, 900)));

    assertThat(save(0, crafted(null)).entries().getFirst().blueprintGuid()).isNull();
  }

  @Test
  void anEmptySlot_takesNoAcquisition() {
    for (Acquisition acquisition : Acquisition.values()) {
      refused(LoadoutProblemCode.LOADOUT_ACQUISITION_NOT_ALLOWED, got(null, acquisition, null));
    }
  }

  @ParameterizedTest
  @EnumSource(value = Acquisition.class, mode = EnumSource.Mode.EXCLUDE, names = "CRAFTED")
  void onlyACraftedPart_takesABlueprintAndQualities(Acquisition acquisition) {
    Blueprint recipe = recipes.recipe(parts.otherShield, 1, null);

    refused(
        LoadoutProblemCode.LOADOUT_ACQUISITION_NOT_ALLOWED,
        got(parts.otherShield, acquisition, recipe.getP4kUuid()));
    refused(
        LoadoutProblemCode.LOADOUT_ACQUISITION_NOT_ALLOWED,
        got(parts.otherShield, acquisition, null, quality(0, 900)));
  }

  @Test
  void aBlueprintOfAnotherItem_andAPositionTheRecipeLacks_areRefused() {
    recipes.recipe(parts.otherShield, 1, null);
    Blueprint foreign = recipes.recipe(parts.otherGun, 1, null);

    refused(LoadoutProblemCode.LOADOUT_BLUEPRINT_NOT_OF_PART, crafted(foreign.getP4kUuid()));
    refused(LoadoutProblemCode.LOADOUT_BLUEPRINT_NOT_OF_PART, crafted(UUID.randomUUID()));
    refused(LoadoutProblemCode.LOADOUT_QUALITY_NOT_ALLOWED, crafted(null, quality(1, 900)));
  }

  @Test
  void anotherPart_cannotKeepTheBlueprintOfTheOneItReplaces() {
    Blueprint former = recipes.recipe(parts.otherShield, 1, null);
    save(0, crafted(null));

    refused(
        LoadoutProblemCode.LOADOUT_BLUEPRINT_NOT_OF_PART,
        1,
        got(parts.shield, Acquisition.CRAFTED, former.getP4kUuid()));
  }

  @Test
  void twoQualitiesForOnePosition_areRefused() {
    recipes.recipe(parts.otherShield, 1, null);

    refused(
        LoadoutProblemCode.LOADOUT_QUALITY_NOT_ALLOWED,
        crafted(null, quality(0, 900), quality(0, 500)));
  }

  @Test
  void ofSeveralBlueprints_oneMustBeNamed() {
    recipes.recipe(parts.otherShield, 1, null);
    Blueprint second = recipes.recipe(parts.otherShield, 1, null);

    refused(LoadoutProblemCode.LOADOUT_BLUEPRINT_NOT_NAMED, crafted(null));
    assertThat(save(0, crafted(second.getP4kUuid())).entries().getFirst().blueprintGuid())
        .isEqualTo(second.getP4kUuid());
  }

  @Test
  void aPreview_namesTheBlueprintsOfCraftedParts_withThePositionsThatTakeAQuality() {
    Blueprint named = recipes.recipe(parts.otherShield, 2, null);
    named.getRequirementGroups().getFirst().setName("Emitter");
    Blueprint choice = recipes.recipe(parts.otherShield, 3, 2);
    recipes.recipe(parts.otherGun, 1, null);
    entityManager.flush();
    entityManager.clear();

    LoadoutPreviewDto preview =
        views.preview(
            member.getId(),
            ship.getId(),
            new LoadoutPreviewRequest(
                List.of(crafted(null), entry(NOSE_GUN, parts.otherGun)), null, List.of()));

    assertThat(preview.recipes())
        .containsExactlyInAnyOrder(
            new PartRecipeDto(
                parts.otherShield,
                named.getP4kUuid(),
                named.getOutputName(),
                List.of(
                    new RecipeQualityDto(quality(0, 0).position(), "Emitter"),
                    new RecipeQualityDto(quality(1, 0).position(), null))),
            new PartRecipeDto(
                parts.otherShield, choice.getP4kUuid(), choice.getOutputName(), List.of()));
  }

  @Test
  void aPreview_countsAQualityWithoutANamedBlueprint_whenThePartHasOnlyOne() {
    recipes.recipe(parts.otherShield, 1, null);
    entityManager.flush();
    entityManager.clear();

    assertThat(previewed(crafted(null, quality(0, 900))).qualities())
        .containsExactly(new ResolvedQualityDto(quality(0, 900).position(), 900, false));

    recipes.recipe(parts.otherShield, 1, null);
    entityManager.flush();
    entityManager.clear();
    assertThat(previewed(crafted(null, quality(0, 900))).qualities())
        .containsExactly(new ResolvedQualityDto(quality(0, 900).position(), 900, true));
  }

  @Test
  void aRecipeWithAChoice_takesCrafted_butNoQuality() {
    Blueprint recipe = recipes.recipe(parts.otherShield, 3, 2);

    refused(LoadoutProblemCode.LOADOUT_QUALITY_NOT_ALLOWED, crafted(null, quality(0, 900)));
    assertThat(save(0, crafted(null)).entries().getFirst().blueprintGuid())
        .isEqualTo(recipe.getP4kUuid());
  }

  @Test
  void replacingTheItem_andLeavingCrafted_dropWhatBelongedToThePart() {
    recipes.recipe(parts.otherShield, 1, null);
    save(0, crafted(null, quality(0, 900)));

    SlotEntryDto bought =
        save(1, got(parts.otherShield, Acquisition.PURCHASED, null)).entries().getFirst();
    assertThat(bought.blueprintGuid()).isNull();
    assertThat(bought.qualities()).isEmpty();
    save(2, crafted(null, quality(0, 900)));
    assertThat(save(3, entry(SHIELD, parts.shield)).entries())
        .containsExactly(
            new SlotEntryDto(SHIELD, parts.shield, Acquisition.UNKNOWN, null, List.of()));
  }

  @Test
  void aQualityWhosePositionIsGone_isFlagged_untilItsOwnEntryIsSaved() {
    Blueprint recipe = recipes.recipe(parts.otherShield, 2, null);
    save(0, crafted(null, quality(0, 900), quality(1, 800)));

    dropPosition(recipe, 1);
    assertThat(shield().qualities())
        .containsExactlyInAnyOrder(
            new ResolvedQualityDto(quality(0, 900).position(), 900, false),
            new ResolvedQualityDto(quality(1, 800).position(), 800, true));
    assertThat(shield().acquisition()).isEqualTo(Acquisition.CRAFTED);

    save(1, crafted(recipe.getP4kUuid(), quality(0, 900), quality(1, 800)), entry(NOSE_GUN, null));
    assertThat(shield().qualities()).hasSize(2);

    save(2, crafted(recipe.getP4kUuid(), quality(0, 700), quality(1, 800)), entry(NOSE_GUN, null));
    assertThat(shield().qualities())
        .containsExactly(new ResolvedQualityDto(quality(0, 700).position(), 700, false));
  }

  @Test
  void aBlueprintThatIsGone_keepsThePartCrafted_andItsQualitiesCountAgainWhenItReturns() {
    Blueprint recipe = recipes.recipe(parts.otherShield, 1, null);
    save(0, crafted(null, quality(0, 900)));

    hideRecipe(recipe, true);
    assertThat(shield().acquisition()).isEqualTo(Acquisition.CRAFTED);
    assertThat(shield().blueprintGone()).isTrue();
    assertThat(shield().qualities()).extracting(ResolvedQualityDto::stale).containsExactly(true);
    assertThat(shield().stale()).isFalse();

    hideRecipe(recipe, false);
    assertThat(shield().blueprintGone()).isFalse();
    assertThat(shield().qualities()).extracting(ResolvedQualityDto::stale).containsExactly(false);
  }

  @Test
  void savingAnEntryWhoseBlueprintIsGone_dropsTheBlueprintAndItsQualities() {
    Blueprint recipe = recipes.recipe(parts.otherShield, 2, null);
    save(0, crafted(null, quality(0, 900), quality(1, 900)));
    hideRecipe(recipe, true);

    SlotEntryDto saved =
        save(1, crafted(recipe.getP4kUuid(), quality(0, 900))).entries().getFirst();

    assertThat(saved.acquisition()).isEqualTo(Acquisition.CRAFTED);
    assertThat(saved.blueprintGuid()).isNull();
    assertThat(saved.qualities()).isEmpty();
  }

  @Test
  void theOwnersBlueprint_isLookedUpOnEveryRead() {
    save(0, entry(SHIELD, parts.otherShield));
    assertThat(shield().blueprintOwned()).isNull();

    Blueprint recipe = recipes.recipe(parts.otherShield, 1, null);
    assertThat(shield().blueprintOwned()).isFalse();

    PersonalBlueprint owned = recipes.owned(recipe, member.getId());
    assertThat(shield().blueprintOwned()).isTrue();

    personalBlueprints.delete(owned);
    entityManager.flush();
    assertThat(shield().blueprintOwned()).isFalse();
  }

  @Test
  void savingActivatingAndDeletingALoadout_bookNothing() {
    recipes.owned(recipes.recipe(parts.otherShield, 1, null), member.getId());
    List<Long> before = bookings();

    save(0, crafted(null, quality(0, 900)));
    activeLoadouts.change(member.getId(), ship.getId(), new ActiveLoadoutRequest(loadout.id(), 0L));
    loadouts.delete(member.getId(), loadout.id(), null);
    entityManager.flush();

    assertThat(bookings()).isEqualTo(before);
  }

  @Test
  void aCopy_takesAcquisitionBlueprintAndQualitiesAlong() {
    recipes.recipe(parts.otherShield, 1, null);
    LoadoutEquipmentDto saved = save(0, crafted(null, quality(0, 900)));

    LoadoutDto copy =
        loadouts
            .copy(
                member.getId(),
                loadout.id(),
                new LoadoutCopyRequest("Escort 2"),
                NotesAccess.GRANTED)
            .loadout();

    assertThat(service.view(member.getId(), copy.id()).entries()).isEqualTo(saved.entries());
  }

  private List<Long> bookings() {
    return BOOKING_TABLES.stream()
        .map(table -> jdbc.queryForObject("SELECT COUNT(*) FROM " + table, Long.class))
        .toList();
  }

  private void dropPosition(Blueprint recipe, int option) {
    entityManager.flush();
    jdbc.update(
        "DELETE FROM blueprint_requirement_modifier WHERE requirement_group_id IN"
            + " (SELECT id FROM blueprint_requirement_group WHERE blueprint_id = ?"
            + " AND order_index = ?)",
        recipe.getId(),
        option);
    entityManager.clear();
  }

  private void hideRecipe(Blueprint recipe, boolean hidden) {
    entityManager.flush();
    jdbc.update(
        "UPDATE blueprint SET p4k_hidden_at = CASE WHEN ? THEN now() END WHERE id = ?",
        hidden,
        recipe.getId());
    entityManager.clear();
  }

  private ResolvedEntryDto shield() {
    return shieldOf(views.view(member.getId(), loadout.id()).slots());
  }

  private ResolvedEntryDto previewed(SlotEntryRequest entry) {
    return shieldOf(
        views
            .preview(
                member.getId(),
                ship.getId(),
                new LoadoutPreviewRequest(List.of(entry), null, List.of()))
            .slots());
  }

  private static ResolvedEntryDto shieldOf(List<ResolvedSlotDto> slots) {
    return slots.stream()
        .filter(slot -> slot.path().equals(SHIELD))
        .findFirst()
        .orElseThrow()
        .entry();
  }

  private SlotEntryRequest crafted(@Nullable UUID blueprint, PartQualityDto... qualities) {
    return got(parts.otherShield, Acquisition.CRAFTED, blueprint, qualities);
  }

  private static SlotEntryRequest got(
      @Nullable UUID item,
      Acquisition acquisition,
      @Nullable UUID blueprint,
      PartQualityDto... qualities) {
    return new SlotEntryRequest(SHIELD, item, acquisition, blueprint, List.of(qualities));
  }

  private LoadoutEquipmentDto save(long version, SlotEntryRequest... entries) {
    return service.save(
        member.getId(),
        loadout.id(),
        new LoadoutEquipmentRequest(version, Arrays.asList(entries), null, List.of()));
  }

  private void refused(LoadoutProblemCode code, SlotEntryRequest entry) {
    refused(code, 0, entry);
  }

  private void refused(LoadoutProblemCode code, long version, SlotEntryRequest entry) {
    ThrowingCallable save = () -> save(version, entry);
    assertThatThrownBy(save)
        .isInstanceOfSatisfying(
            LoadoutRefusedException.class,
            refusal -> {
              assertThat(refusal.getProblemCode()).isEqualTo(code);
              assertThat(refusal.getSlots()).containsExactly(SHIELD);
            });
  }
}

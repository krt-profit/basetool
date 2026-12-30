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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.correction;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kBlueprintDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kItemDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kLocalisedText;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kManufacturerDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kReputationPerk;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kReputationPerkListDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kShipDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kShopDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kSourced;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.NullSource;

/**
 * Walks, reads and rebuilds parsed P4K records along a correction path (REQ-P4K-091): a replaced
 * value lands in a copy, a sourced value keeps its origin, a selector finds one list entry, and a
 * path that names no correctable value is refused.
 */
class P4kRecordPathsTest {

  private static final P4kManufacturerDto GORGON =
      new P4kManufacturerDto(
          "57bfcf3d-13f6-4c2c-b7c7-6bf8eacb8a24",
          "GODI",
          "manufacturer/godi",
          P4kValueOrigin.UNENCRYPTED,
          new P4kLocalisedText("k", "Gorgon", "Gorgon DE", P4kValueOrigin.UNENCRYPTED),
          null,
          new P4kSourced<>("GODI", P4kValueOrigin.UNENCRYPTED));

  /**
   * A blueprint with two tiers, the second with two optional cost lines.
   *
   * @return the blueprint
   */
  private static P4kBlueprintDto blueprint() {
    P4kBlueprintDto.CostLine first = line("first", 1);
    P4kBlueprintDto.CostLine second = line("second", 2);
    return new P4kBlueprintDto(
        "bb3f0e47-3d55-4a2f-9a59-0c7f1b5c4a10",
        "BP_Test",
        "blueprint/test",
        P4kValueOrigin.UNENCRYPTED,
        "bp_test",
        null,
        P4kSourced.absent(),
        P4kSourced.absent(),
        new P4kSourced<>(60, P4kValueOrigin.UNENCRYPTED),
        new P4kSourced<>(
            List.of(new P4kBlueprintDto.Ingredient("r1"), new P4kBlueprintDto.Ingredient("r2")),
            P4kValueOrigin.UNENCRYPTED),
        List.of(
            new P4kBlueprintDto.Tier(
                new P4kSourced<>(10, P4kValueOrigin.UNENCRYPTED),
                first,
                null,
                P4kValueOrigin.UNENCRYPTED,
                Set.of()),
            new P4kBlueprintDto.Tier(
                new P4kSourced<>(20, P4kValueOrigin.UNENCRYPTED),
                null,
                List.of(first, second),
                P4kValueOrigin.UNENCRYPTED,
                Set.of())),
        new P4kSourced<>(true, P4kValueOrigin.UNENCRYPTED),
        P4kSourced.absent());
  }

  /**
   * A cost line with a slot and a count.
   *
   * @param slot the slot
   * @param count the count
   * @return the line
   */
  private static P4kBlueprintDto.CostLine line(String slot, int count) {
    return new P4kBlueprintDto.CostLine(
        "item",
        count,
        slot,
        null,
        null,
        null,
        null,
        null,
        null,
        null,
        null,
        null,
        Set.of("itemGuid", "minQuality"));
  }

  @Test
  void aSourcedListEntry_isReadAsItsValue_andKeepsItsOriginWhenReplaced() {
    P4kShopDto shop =
        new P4kShopDto(
            "shop_test",
            P4kValueOrigin.UNENCRYPTED,
            P4kSourced.absent(),
            P4kSourced.absent(),
            P4kSourced.absent(),
            P4kSourced.absent(),
            P4kSourced.absent(),
            P4kSourced.absent(),
            P4kSourced.absent(),
            P4kSourced.absent(),
            P4kSourced.absent(),
            P4kSourced.absent(),
            new P4kSourced<>(
                List.of(
                    new P4kSourced<>("i1", P4kValueOrigin.UNENCRYPTED),
                    new P4kSourced<>("i2", P4kValueOrigin.ENCRYPTED)),
                P4kValueOrigin.ENCRYPTED),
            null);
    P4kCorrectionPath path = P4kCorrectionPath.parse("itemGuids");

    P4kShopDto corrected = (P4kShopDto) P4kRecordPaths.replace(shop, path, 1, "i9");

    assertThat(P4kRecordPaths.target(P4kShopDto.class, path, 1).type()).isEqualTo(String.class);
    assertThat(P4kRecordPaths.read(shop, path, 1)).isEqualTo(new P4kRecordPaths.Located("i2"));
    assertThat(P4kRecordPaths.address(shop, path, 1))
        .isEqualTo(P4kRecordPaths.address(shop, P4kCorrectionPath.parse("itemGuids[1]"), null))
        .isNotEqualTo(P4kRecordPaths.address(shop, path, 0));
    assertThat(corrected.itemGuids().value())
        .containsExactly(
            new P4kSourced<>("i1", P4kValueOrigin.UNENCRYPTED),
            new P4kSourced<>("i9", P4kValueOrigin.ENCRYPTED));
  }

  @Test
  void aReplacedSourcedValue_landsInACopy_andKeepsItsOrigin() {
    P4kCorrectionPath path = P4kCorrectionPath.parse("code");

    P4kManufacturerDto corrected =
        (P4kManufacturerDto) P4kRecordPaths.replace(GORGON, path, null, "GDX");

    assertThat(corrected.code()).isEqualTo(new P4kSourced<>("GDX", P4kValueOrigin.UNENCRYPTED));
    assertThat(corrected.className()).isEqualTo("GODI");
    assertThat(GORGON.code().value()).isEqualTo("GODI");
    assertThat(P4kRecordPaths.read(corrected, path, null))
        .isEqualTo(new P4kRecordPaths.Located("GDX"));
  }

  @Test
  void aPositionAndASelector_reachOneEntry_deepInTheRecord() {
    P4kBlueprintDto blueprint = blueprint();
    P4kCorrectionPath byPosition = P4kCorrectionPath.parse("tiers[1].craftTimeSeconds");
    P4kCorrectionPath bySlot = P4kCorrectionPath.parse("tiers[1].optional[slot=second].count");

    P4kBlueprintDto corrected =
        (P4kBlueprintDto)
            P4kRecordPaths.replace(
                P4kRecordPaths.replace(blueprint, byPosition, null, 25), bySlot, null, 7);

    assertThat(P4kRecordPaths.read(corrected, byPosition, null))
        .isEqualTo(new P4kRecordPaths.Located(25));
    assertThat(P4kRecordPaths.address(blueprint, bySlot, null))
        .isEqualTo(P4kCorrectionPath.parse("tiers[1].optional[1].count").segments());
    assertThat(P4kRecordPaths.read(corrected, bySlot, null))
        .isEqualTo(new P4kRecordPaths.Located(7));
    assertThat(corrected.tiers()).first().isEqualTo(blueprint.tiers().getFirst());
    assertThat(corrected.tiers().get(1).optional()).first().extracting("count").isEqualTo(1);
  }

  @Test
  void aReplacedValue_isNoLongerUnread_andTheOthersOfItsPartStayUnread() {
    P4kCorrectionPath path = P4kCorrectionPath.parse("tiers[0].mandatory.itemGuid");

    P4kBlueprintDto corrected =
        (P4kBlueprintDto) P4kRecordPaths.replace(blueprint(), path, null, null);

    P4kBlueprintDto.Tier tier = Objects.requireNonNull(corrected.tiers()).getFirst();
    assertThat(Objects.requireNonNull(tier.mandatory()).unread()).containsExactly("minQuality");
    assertThat(tier.whole()).isFalse();
  }

  @Test
  void aListEntry_isReplaced_orRemoved_andAPositionPastTheEnd_readsNothing() {
    P4kBlueprintDto blueprint = blueprint();
    P4kCorrectionPath ingredients = P4kCorrectionPath.parse("ingredients");

    P4kBlueprintDto replaced =
        (P4kBlueprintDto)
            P4kRecordPaths.replace(blueprint, ingredients, 1, new P4kBlueprintDto.Ingredient("r9"));
    P4kBlueprintDto removed = (P4kBlueprintDto) P4kRecordPaths.remove(blueprint, ingredients, 0);

    assertThat(replaced.ingredients().value())
        .extracting(P4kBlueprintDto.Ingredient::resourceGuid)
        .containsExactly("r1", "r9");
    assertThat(removed.ingredients().value())
        .extracting(P4kBlueprintDto.Ingredient::resourceGuid)
        .containsExactly("r2");
    assertThat(P4kRecordPaths.read(blueprint, ingredients, 2)).isNull();
    assertThat(P4kRecordPaths.read(blueprint, P4kCorrectionPath.parse("dismantle.count"), null))
        .isNull();
    assertThat(
            P4kRecordPaths.read(
                blueprint, P4kCorrectionPath.parse("tiers[1].optional[slot=none].count"), null))
        .isNull();
  }

  @Test
  void aPathIntoOneEntry_leadsThroughItsListOnly() {
    P4kBlueprintDto blueprint = blueprint();

    P4kRecordPaths.InEntry reached =
        P4kRecordPaths.inEntry(
            blueprint, P4kCorrectionPath.parse("tiers[1].craftTimeSeconds"), "tiers");

    assertThat(reached).isNotNull();
    assertThat(reached.entry()).isEqualTo(blueprint.tiers().get(1));
    assertThat(reached.list()).isEqualTo(blueprint.tiers());
    assertThat(reached.rest()).isEqualTo(P4kCorrectionPath.parse("craftTimeSeconds"));
    for (String path :
        List.of(
            "tiers[1]",
            "tiers",
            "tiers[7].craftTimeSeconds",
            "tiers[1].optional[slot=second].count",
            "craftTimeSeconds")) {
      assertThat(P4kRecordPaths.inEntry(blueprint, P4kCorrectionPath.parse(path), "tiers"))
          .as(path)
          .isNull();
    }
  }

  @Test
  void theTarget_namesTheTypeTheHoldingFieldAndWhetherItIsAGameText() {
    assertThat(target(P4kManufacturerDto.class, "code", null))
        .isEqualTo(
            new P4kRecordPaths.Target(
                String.class, false, P4kManufacturerDto.class, "code", false));
    assertThat(target(P4kManufacturerDto.class, "description.en", null))
        .isEqualTo(
            new P4kRecordPaths.Target(String.class, true, P4kLocalisedText.class, "en", false));
    assertThat(target(P4kManufacturerDto.class, "name.en", null))
        .isEqualTo(
            new P4kRecordPaths.Target(String.class, false, P4kLocalisedText.class, "en", false));
    P4kRecordPaths.Target entry =
        new P4kRecordPaths.Target(
            P4kBlueprintDto.Ingredient.class, false, P4kBlueprintDto.class, "ingredients", true);
    assertThat(target(P4kBlueprintDto.class, "ingredients", 0)).isEqualTo(entry);
    assertThat(target(P4kBlueprintDto.class, "ingredients[0]", null)).isEqualTo(entry);
  }

  private static P4kRecordPaths.@NotNull Target target(
      @NotNull Class<? extends Record> root, @NotNull String path, @Nullable Integer index) {
    return P4kRecordPaths.target(root, P4kCorrectionPath.parse(path), index);
  }

  @Test
  void aPathToNoCorrectableValue_isRefused() {
    List<String> refused =
        List.of("guid", "identityOrigin", "name.origin", "retiredField", "code.value");
    for (String path : refused) {
      assertThatIllegalArgumentException()
          .as(path)
          .isThrownBy(() ->
              P4kRecordPaths.target(P4kManufacturerDto.class, P4kCorrectionPath.parse(path), null));
    }
    assertThatIllegalArgumentException()
        .isThrownBy(() ->
            P4kRecordPaths.target(
                P4kBlueprintDto.class, P4kCorrectionPath.parse("ingredients"), null));
    assertThatIllegalArgumentException()
        .isThrownBy(() ->
            P4kRecordPaths.target(
                P4kBlueprintDto.class, P4kCorrectionPath.parse("craftTimeSeconds"), 0));
    assertThatIllegalArgumentException()
        .isThrownBy(() ->
            P4kRecordPaths.target(
                P4kBlueprintDto.class, P4kCorrectionPath.parse("tiers[mandatory=x].count"), null));
  }

  @Test
  void theJoinedValuesOfAnItemAndAShip_areRefused() {
    for (String path :
        List.of("facts", "facts.values", "loadoutValues", "loadoutValues.cargoGrid")) {
      assertThatIllegalArgumentException()
          .as(path)
          .isThrownBy(
              () -> P4kRecordPaths.target(P4kItemDto.class, P4kCorrectionPath.parse(path), null));
    }
    assertThatIllegalArgumentException()
        .isThrownBy(() ->
            P4kRecordPaths.target(P4kShipDto.class, P4kCorrectionPath.parse("powerPools"), null));
  }

  @ParameterizedTest
  @CsvSource({
    "cargo,",
    "cargo.mounts,0",
    "cargo.mounts[0],",
    "cargo.mounts[0].purpose,",
    "cargo.mounts[purpose=freight].purpose,"
  })
  void theGridsAShipsContainerSizesFollow_areRefused(
      @NotNull String path, @Nullable Integer index) {
    P4kCorrectionPath address = P4kCorrectionPath.parse(path);

    assertThatIllegalArgumentException()
        .isThrownBy(() -> P4kRecordPaths.target(P4kShipDto.class, address, index));
  }

  @ParameterizedTest
  @CsvSource({
    "cargoScu,",
    "cargo.craftingScu,",
    "cargo.miningScu,",
    "cargo.installedScu,",
    "cargoContainerScu,0"
  })
  void theCapacitiesAndContainerSizesOfAShip_areCorrectable(
      @NotNull String path, @Nullable Integer index) {
    assertThat(P4kRecordPaths.target(P4kShipDto.class, P4kCorrectionPath.parse(path), index).type())
        .isEqualTo(Double.class);
  }

  @Test
  void aMalformedPath_isRefused() {
    for (String path : List.of("", ".code", "code.", "tiers[", "tiers[]", "tiers[-1]", "1code")) {
      assertThatIllegalArgumentException().as(path).isThrownBy(() -> P4kCorrectionPath.parse(path));
    }
    assertThatIllegalArgumentException()
        .isThrownBy(() -> P4kCorrectionPath.parse("a".repeat(P4kCorrectionPath.MAX_LENGTH + 1)));
  }

  private static final P4kReputationPerk PERK = perk("item", P4kValueOrigin.UNENCRYPTED);

  @NotNull
  private static P4kReputationPerk perk(
      @Nullable String perkType, @Nullable P4kValueOrigin origin) {
    return new P4kReputationPerk("scope", "standing", perkType, null, null, null, null, origin);
  }

  @NotNull
  private static P4kReputationPerkListDto perkList(@NotNull P4kReputationPerk perk) {
    return new P4kReputationPerkListDto(
        "bb3f0e47-3d55-4a2f-9a59-0c7f1b5c4a10",
        "Perks",
        "perks",
        P4kValueOrigin.UNENCRYPTED,
        new P4kSourced<>(List.of(perk), P4kValueOrigin.UNENCRYPTED));
  }

  @NotNull
  private static P4kSourced<List<P4kReputationPerk>> withPerk(
      @NotNull P4kReputationPerk raw, @NotNull P4kReputationPerk corrected) {
    return ((P4kReputationPerkListDto)
            P4kRecordPaths.replace(perkList(raw), P4kCorrectionPath.parse("perks"), 0, corrected))
        .perks();
  }

  @ParameterizedTest
  @NullSource
  @EnumSource(P4kValueOrigin.class)
  void aReplacedPart_keepsTheOriginOfTheOneItReplaces_andNotTheOneItStates(
      @Nullable P4kValueOrigin stated) {
    P4kSourced<List<P4kReputationPerk>> kept = withPerk(PERK, perk("badge", stated));
    P4kSourced<List<P4kReputationPerk>> hidden =
        withPerk(perk("item", P4kValueOrigin.ENCRYPTED), perk("badge", stated));

    assertThat(kept.value()).containsExactly(perk("badge", P4kValueOrigin.UNENCRYPTED));
    assertThat(kept.origin()).isEqualTo(P4kValueOrigin.UNENCRYPTED);
    assertThat(hidden.value()).containsExactly(perk("badge", P4kValueOrigin.ENCRYPTED));
  }

  @Test
  void aPartThatStatesAValueTheExportLacks_isEncrypted() {
    P4kReputationPerk raw = perk(null, P4kValueOrigin.UNENCRYPTED);

    P4kSourced<List<P4kReputationPerk>> replaced =
        withPerk(raw, perk("badge", P4kValueOrigin.UNENCRYPTED));
    P4kReputationPerkListDto filled =
        (P4kReputationPerkListDto)
            P4kRecordPaths.replace(
                perkList(raw), P4kCorrectionPath.parse("perks[0].perkType"), null, "badge");

    assertThat(replaced.value()).containsExactly(perk("badge", P4kValueOrigin.ENCRYPTED));
    assertThat(replaced.origin()).isEqualTo(P4kValueOrigin.ENCRYPTED);
    assertThat(filled.perks()).isEqualTo(replaced);
  }
}

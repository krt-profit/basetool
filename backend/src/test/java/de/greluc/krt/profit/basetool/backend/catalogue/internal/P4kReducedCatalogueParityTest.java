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

import com.networknt.schema.Error;
import com.networknt.schema.InputFormat;
import com.networknt.schema.SchemaRegistry;
import com.networknt.schema.SpecificationVersion;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintStatProperty;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kBlueprintCategoryDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kBlueprintDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCatalogue;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCatalogueFormat;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kItemDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kItemStats;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kLoadoutDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kLoadoutPortDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kLocalisedText;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kPortTypeDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kShipDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kStatGap;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;

/**
 * The reduced catalogue of p4kx 0.5.1 yields the import's model the version-2 catalogue of p4kx
 * 0.4.2 yields for the same records of one Build, apart from the differences ADR-0446 names
 * (REQ-P4K-001, REQ-P4K-003, REQ-P4K-030).
 */
class P4kReducedCatalogueParityTest {

  /** The reduced fixture. */
  private static final String REDUCED = P4kTestCatalogues.REDUCED_FIXTURE;

  /** The version-2 fixture of the same records. */
  private static final String VERSION_2 = "/p4k/catalogue-v2-live-pair-trimmed.json";

  /** The vendored schema of the reduced catalogue. */
  private static final String SCHEMA = "/p4k/basetool-catalog-reduced.schema.json";

  /** The Build both fixtures come from. */
  private static final String CHANGE_NUMBER = "13220821";

  /** An exosuit, which only the reduced catalogue lists as a vehicle. */
  private static final String EXOSUIT = "09c9fa95-5b5a-4200-9ff8-3b288df9925b";

  /** A multitool whose ammunition comes through another magazine the catalogue does not link. */
  private static final String TOOL_WITHOUT_AMMO = "396ccb0d-c251-484d-998e-cc3616a37ee5";

  /** An attachable modifier whose salvage values sit in an item-port traversal. */
  private static final String TRAVERSAL_MODIFIER = "01f9a25d-aea6-4cd9-a1b5-7e51eaf43247";

  /** A salvage modifier with authored effects of other sources after its weapon modifier. */
  private static final String SCRAPER = "81d7c828-42b2-46e8-b2e3-6798bdc32c23";

  /** A shotgun whose secondary fire's ammunition is listed before its primary fire's. */
  private static final String SHOTGUN = "7dd1988f-77cf-40f0-a29e-dac5e2186aad";

  /** A mining laser, whose damage is its mining beam's power. */
  private static final String MINING_LASER = "b4da575a-64cc-45c5-8936-a8ca4f62f181";

  /** The placeholder name the version-2 catalogue gives a blueprint without one. */
  private static final P4kLocalisedText PLACEHOLDER =
      new P4kLocalisedText("@LOC_PLACEHOLDER", null, null);

  /** The name the version-2 catalogue gives a record the game does not name. */
  private static final P4kLocalisedText NO_TEXT = new P4kLocalisedText(null, null, null);

  private final P4kCatalogueReaders readers = P4kTestCatalogues.readers();

  @Test
  void theReducedFixture_validatesAgainstTheVendoredSchema() {
    List<Error> errors =
        SchemaRegistry.withDefaultDialect(SpecificationVersion.DRAFT_2020_12)
            .getSchema(resource(SCHEMA), InputFormat.JSON)
            .validate(resource(REDUCED), InputFormat.JSON);

    assertThat(errors).isEmpty();
  }

  @Test
  void theReducedHead_isACompleteLiveCatalogueOfTheSameBuild() throws IOException {
    P4kCatalogue reduced = read(REDUCED);

    assertThat(reduced.head().format()).isEqualTo(P4kCatalogueFormat.REDUCED_V1);
    assertThat(reduced.head().exportComplete()).isTrue();
    assertThat(reduced.head().build().changeNumber()).isEqualTo(CHANGE_NUMBER);
    assertThat(read(VERSION_2).head().build().changeNumber()).isEqualTo(CHANGE_NUMBER);
    assertThat(P4kKind.values())
        .allSatisfy(kind -> assertThat(reduced.head().isComplete(kind)).as(kind.name()).isTrue());
    assertThat(P4kUploadGate.headRefusal(reduced.head())).isNull();
  }

  @Test
  void theKindsWithoutADifference_areEqual() throws IOException {
    P4kCatalogue reduced = read(REDUCED);
    P4kCatalogue version2 = read(VERSION_2);

    assertThat(reduced.manufacturers()).isNotEmpty().isEqualTo(version2.manufacturers());
    assertThat(reduced.commodities()).isNotEmpty().isEqualTo(version2.commodities());
    assertThat(reduced.starmapObjects()).isNotEmpty().isEqualTo(version2.starmapObjects());
    assertThat(reduced.shops()).isNotEmpty().isEqualTo(version2.shops());
    assertThat(reduced.paints()).isNotEmpty().isEqualTo(version2.paints());
    assertThat(reduced.resourceGroups()).isNotEmpty().isEqualTo(version2.resourceGroups());
    assertThat(reduced.crafting()).isEqualTo(version2.crafting());
  }

  @Test
  void theBlueprintCategories_areEqual_withNoNameWhereVersion2HasAnEmptyOne() throws IOException {
    List<P4kBlueprintCategoryDto> expected =
        read(VERSION_2).blueprintCategories().stream()
            .map(category ->
                NO_TEXT.equals(category.name())
                    ? new P4kBlueprintCategoryDto(
                        category.guid(), category.className(), category.recordPath(), null)
                    : category)
            .toList();

    assertThat(read(REDUCED).blueprintCategories()).isNotEmpty().isEqualTo(expected);
  }

  @Test
  void theBlueprints_areEqual_withNoNameWhereVersion2HasThePlaceholder() throws IOException {
    List<P4kBlueprintDto> expected =
        read(VERSION_2).blueprints().stream()
            .map(blueprint ->
                PLACEHOLDER.equals(blueprint.name()) ? withoutName(blueprint) : blueprint)
            .toList();

    assertThat(read(REDUCED).blueprints()).isNotEmpty().isEqualTo(expected);
  }

  @Test
  void theShips_areEqual_andTheReducedCatalogueAddsTheExosuit() throws IOException {
    Map<String, P4kShipDto> reduced = byGuid(read(REDUCED).ships(), P4kShipDto::guid);
    List<P4kShipDto> version2 = read(VERSION_2).ships();

    assertThat(version2)
        .isNotEmpty()
        .allSatisfy(ship -> assertThat(reduced.get(ship.guid())).isEqualTo(ship));
    assertThat(reduced.get(EXOSUIT).vehicleKind()).isEqualTo("exosuit");
    assertThat(reduced).hasSize(version2.size() + 1);
  }

  @Test
  void theStoreSlugs_ofVersion2_areAllInTheReducedCatalogue() throws IOException {
    assertThat(read(REDUCED).shipStoreSlugs())
        .containsAll(read(VERSION_2).shipStoreSlugs())
        .isNotEmpty();
  }

  @Test
  void theResourceTypes_areReadWithTheirGroup() throws IOException {
    assertThat(read(REDUCED).resourceTypes())
        .isNotEmpty()
        .allSatisfy(type -> {
          assertThat(type.className()).isNotBlank();
          assertThat(type.groupGuids()).hasSize(1);
        });
  }

  @Test
  void theItems_areEqualApartFromTheirStatsAndDefaultMounts() throws IOException {
    Map<String, P4kItemDto> reduced = byGuid(read(REDUCED).items(), P4kItemDto::guid);
    List<P4kItemDto> version2 = read(VERSION_2).items();

    assertThat(version2).isNotEmpty();
    assertThat(reduced).hasSize(version2.size());
    for (P4kItemDto item : version2) {
      assertThat(withoutStatsAndMounts(reduced.get(item.guid())))
          .isEqualTo(withoutStatsAndMounts(item));
    }
  }

  @Test
  void theStatValues_areEqual_exceptThoseTheReducedCatalogueLeavesUnstated() throws IOException {
    Map<String, P4kItemDto> reduced = byGuid(read(REDUCED).items(), P4kItemDto::guid);

    for (P4kItemDto item : read(VERSION_2).items()) {
      P4kItemStats stats = reduced.get(item.guid()).stats();
      Map<BlueprintStatProperty, Double> expected = new EnumMap<>(BlueprintStatProperty.class);
      expected.putAll(P4kItemStatExtractor.extract(item.stats()));
      P4kItemStatExtractor.unstated(stats).forEach(expected::remove);

      assertThat(P4kItemStatExtractor.extract(stats)).as(item.className()).isEqualTo(expected);
    }
  }

  @Test
  void theGaps_leaveExactlyTheMissingSourcesUnstated() throws IOException {
    Map<String, P4kItemDto> reduced = byGuid(read(REDUCED).items(), P4kItemDto::guid);

    P4kItemStats tool = reduced.get(TOOL_WITHOUT_AMMO).stats();
    assertThat(tool.lacks(P4kStatGap.WEAPON_AMMO)).isTrue();
    assertThat(P4kItemStatExtractor.unstated(tool))
        .containsExactly(BlueprintStatProperty.WEAPON_DAMAGE);
    P4kItemStats miningLaser = reduced.get(MINING_LASER).stats();
    assertThat(miningLaser.lacks(P4kStatGap.WEAPON_AMMO)).isFalse();
    assertThat(P4kItemStatExtractor.extract(miningLaser))
        .containsKey(BlueprintStatProperty.WEAPON_DAMAGE);
  }

  @Test
  void theSalvageValues_areReadThroughATraversalAndPastAuthoredEffectsOfOtherSources()
      throws IOException {
    Map<String, P4kItemDto> reduced = byGuid(read(REDUCED).items(), P4kItemDto::guid);

    for (String modifier : List.of(TRAVERSAL_MODIFIER, SCRAPER)) {
      P4kItemStats stats = reduced.get(modifier).stats();
      assertThat(stats.lacks(P4kStatGap.WEAPON_MODIFIER)).as(modifier).isFalse();
      assertThat(P4kItemStatExtractor.extract(stats))
          .as(modifier)
          .containsKeys(
              BlueprintStatProperty.HULL_SCRAPING_RADIUS,
              BlueprintStatProperty.HULL_SCRAPING_SPEED,
              BlueprintStatProperty.HULL_SCRAPING_EFFICIENCY);
    }
  }

  @Test
  void aWeaponTakesTheAmmunitionOfItsPrimaryFire_whereverItIsListed() throws IOException {
    P4kItemDto version2 =
        read(VERSION_2).items().stream()
            .filter(item -> SHOTGUN.equals(item.guid()))
            .findFirst()
            .orElseThrow();
    P4kItemStats stats = byGuid(read(REDUCED).items(), P4kItemDto::guid).get(SHOTGUN).stats();

    assertThat(stats.weapon().ammo()).isEqualTo(version2.stats().weapon().ammo());
  }

  @Test
  void theLoadouts_areEqual_withTheSubtypesOfTheVehiclePortsAdded() throws IOException {
    Map<String, P4kLoadoutDto> reduced = byGuid(loadouts(REDUCED), P4kLoadoutDto::entityGuid);
    List<P4kLoadoutDto> version2 = loadouts(VERSION_2);

    assertThat(version2).isNotEmpty();
    for (P4kLoadoutDto loadout : version2) {
      P4kLoadoutDto read = reduced.get(loadout.entityGuid());
      assertThat(withoutSubtypes(read)).isEqualTo(withoutSubtypes(loadout));
      assertSubtypesExtend(read.ports(), loadout.ports());
    }
    assertThat(reduced).containsKey(EXOSUIT);
  }

  /**
   * Asserts that every port keeps the subtypes the version-2 catalogue names, or names some where
   * that catalogue names none.
   *
   * @param read the reduced catalogue's ports
   * @param expected the version-2 catalogue's ports
   */
  private static void assertSubtypesExtend(
      @NotNull List<P4kLoadoutPortDto> read, @NotNull List<P4kLoadoutPortDto> expected) {
    for (int i = 0; i < expected.size(); i++) {
      List<P4kPortTypeDto> readTypes = read.get(i).types();
      List<P4kPortTypeDto> expectedTypes = expected.get(i).types();
      for (int j = 0; j < expectedTypes.size(); j++) {
        List<String> subTypes = expectedTypes.get(j).subTypes();
        if (!subTypes.isEmpty()) {
          assertThat(readTypes.get(j).subTypes()).isEqualTo(subTypes);
        }
      }
      assertSubtypesExtend(read.get(i).ports(), expected.get(i).ports());
    }
  }

  @NotNull
  private P4kCatalogue read(@NotNull String fixture) throws IOException {
    try (InputStream in = new ByteArrayInputStream(bytes(fixture))) {
      return readers.read(in, Long.MAX_VALUE);
    }
  }

  @NotNull
  private List<P4kLoadoutDto> loadouts(@NotNull String fixture) throws IOException {
    List<P4kLoadoutDto> out = new ArrayList<>();
    try (InputStream in = new ByteArrayInputStream(bytes(fixture))) {
      readers.readLoadouts(in, out::add);
    }
    return out;
  }

  private static byte @NotNull [] bytes(@NotNull String resource) {
    return P4kTestCatalogues.resourceBytes(resource);
  }

  @NotNull
  private static String resource(@NotNull String resource) {
    return new String(bytes(resource), StandardCharsets.UTF_8);
  }

  @NotNull
  private static <T> Map<String, T> byGuid(
      @NotNull List<T> records, @NotNull Function<T, String> guid) {
    return records.stream().collect(Collectors.toMap(guid, record -> record, (first, _) -> first));
  }

  @NotNull
  private static P4kBlueprintDto withoutName(@NotNull P4kBlueprintDto blueprint) {
    return new P4kBlueprintDto(
        blueprint.guid(),
        blueprint.className(),
        blueprint.recordPath(),
        blueprint.key(),
        null,
        blueprint.categoryGuid(),
        blueprint.producedItemGuid(),
        blueprint.craftTimeSeconds(),
        blueprint.ingredients(),
        blueprint.tiers(),
        blueprint.defaultAvailable(),
        blueprint.dismantle());
  }

  @NotNull
  private static P4kItemDto withoutStatsAndMounts(@NotNull P4kItemDto item) {
    return new P4kItemDto(
        item.guid(),
        item.className(),
        item.recordPath(),
        item.name(),
        item.description(),
        item.type(),
        item.subType(),
        item.size(),
        item.grade(),
        item.itemClass(),
        item.mass(),
        item.manufacturerGuid(),
        item.playability(),
        null,
        null);
  }

  @NotNull
  private static P4kLoadoutDto withoutSubtypes(@NotNull P4kLoadoutDto loadout) {
    return new P4kLoadoutDto(
        loadout.entityGuid(),
        loadout.entityKind(),
        loadout.issues(),
        portsWithoutSubtypes(loadout.ports()));
  }

  @NotNull
  private static List<P4kLoadoutPortDto> portsWithoutSubtypes(
      @NotNull List<P4kLoadoutPortDto> ports) {
    return ports.stream()
        .map(port ->
            new P4kLoadoutPortDto(
                port.name(),
                port.source(),
                port.minSize(),
                port.maxSize(),
                port.types().stream()
                    .map(type -> new P4kPortTypeDto(type.type(), List.of()))
                    .toList(),
                port.flags(),
                port.requiredTags(),
                port.displayNameKey(),
                port.itemGuid(),
                port.unresolved(),
                portsWithoutSubtypes(port.ports())))
        .toList();
  }
}

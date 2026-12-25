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

import static de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kFireModes.baseValues;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintStatProperty;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemFact;
import de.greluc.krt.profit.basetool.backend.catalogue.api.WeaponAmmunitionRole;
import de.greluc.krt.profit.basetool.backend.catalogue.api.WeaponFireModeKind;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCatalogue;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCatalogueFormat;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kItemDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kItemStats;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kItemStats.Beam;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kItemStats.FireMode;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kLoadoutDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kLoadoutPortDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kShipDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kStatGap;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.reduced.P4kReducedCatalogueReader;
import java.io.ByteArrayInputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * The trimmed reduced LIVE export in the profile of p4kx 0.5.6 reads into the import's model with
 * the facts its records carry: a complete LIVE head, the exosuit as a vehicle, resource types with
 * their group, the stat values recorded in {@code p4k/catalogue-reduced-live-stats.json}, its
 * weapons' values per fire mode and ammunition, the stat gaps where a source is missing and the
 * subtypes of vehicle ports (REQ-P4K-001, REQ-P4K-030, REQ-P4K-031, REQ-P4K-040).
 */
class P4kReducedLiveCatalogueTest {

  /** The stat values and unstated stats each item of the fixture yields, keyed by item GUID. */
  private static final String RECORDED_STATS = "/p4k/catalogue-reduced-live-stats.json";

  /** The Build of the fixture. */
  private static final String CHANGE_NUMBER = "13220821";

  /** The fixture's shield generator. */
  private static final String SHIELD = "ca41d9be-bbcc-450f-ad08-1bb88c957bf8";

  /** The fixture's quantum drive, whose jump range has no limit and which has no boost. */
  private static final String QUANTUM_DRIVE = "d8c217a9-531a-4b02-90bc-3cb48f169149";

  /** The fixture's suit armour. */
  private static final String SUIT_ARMOR = "8f053253-5bc0-4a89-a9ca-86887a09f5a7";

  /** An exosuit, which the reduced catalogue lists as a vehicle. */
  private static final String EXOSUIT = "09c9fa95-5b5a-4200-9ff8-3b288df9925b";

  /** A multitool that fires the ammunition of the magazine attached to it. */
  private static final String TOOL = "396ccb0d-c251-484d-998e-cc3616a37ee5";

  /** The energy damage of the ammunition the multitool's default attachment names. */
  private static final double TOOL_DAMAGE = 18.0;

  /** An attachable modifier whose salvage values sit in an item-port traversal. */
  private static final String TRAVERSAL_MODIFIER = "01f9a25d-aea6-4cd9-a1b5-7e51eaf43247";

  /** A salvage modifier with authored effects of other sources after its weapon modifier. */
  private static final String SCRAPER = "81d7c828-42b2-46e8-b2e3-6798bdc32c23";

  /** A shotgun whose secondary fire's ammunition is listed before its primary fire's. */
  private static final String SHOTGUN = "7dd1988f-77cf-40f0-a29e-dac5e2186aad";

  /** The energy damage of one projectile of the shotgun's primary fire. */
  private static final double SHOTGUN_PRIMARY_DAMAGE = 5.75;

  /** The metres both of the shotgun's projectiles fly, as the export's projection states them. */
  private static final double SHOTGUN_FLIGHT_DISTANCE = 600.0;

  /** The metres the laser cannon's projectile flies, as the export's projection states them. */
  private static final double LASER_CANNON_FLIGHT_DISTANCE = 2003.999948501587;

  /** A ship laser cannon with one fire mode, a sequence of one bullet. */
  private static final String LASER_CANNON = "00ab31a0-7de2-44f7-a567-7ff88fdbad49";

  /** A mining laser, whose damage is its mining beam's power. */
  private static final String MINING_LASER = "b4da575a-64cc-45c5-8936-a8ca4f62f181";

  /** The energy damage per second of the mining laser's mining beam, its first fire mode. */
  private static final double MINING_BEAM_POWER = 3150.0;

  /** The energy damage per second of the mining laser's extraction beam, its second fire mode. */
  private static final double EXTRACTION_BEAM_POWER = 1295.0;

  /** A multitool, whose modes repair, heal, pull and mine. */
  private static final String MULTITOOL = "396ccb0d-c251-484d-998e-cc3616a37ee5";

  /** A ship's salvage head, whose modes salvage and pull. */
  private static final String SALVAGE_HEAD = "f8aabcb1-83b9-4b08-8846-acc77082cd4d";

  private final P4kReducedCatalogueReader reader = P4kTestCatalogues.reader();

  /**
   * The stats one item yields.
   *
   * @param className the item's class name
   * @param values the stat values the import writes
   * @param unstated the stats the catalogue leaves unstated, whose stored values stay
   */
  record RecordedStats(
      @NotNull String className,
      @NotNull Map<BlueprintStatProperty, Double> values,
      @NotNull Set<BlueprintStatProperty> unstated) {}

  @Test
  void theHead_isACompleteLiveCatalogueOfTheReducedFormat() {
    P4kCatalogue catalogue = read();

    assertThat(catalogue.head().format()).isEqualTo(P4kCatalogueFormat.REDUCED_V1);
    assertThat(catalogue.head().exportComplete()).isTrue();
    assertThat(catalogue.head().build().changeNumber()).isEqualTo(CHANGE_NUMBER);
    assertThat(P4kKind.values())
        .allSatisfy(kind -> assertThat(catalogue.head().isComplete(kind)).as(kind.name()).isTrue());
    assertThat(P4kUploadGate.headRefusal(catalogue.head())).isNull();
  }

  @Test
  void theShips_includeTheExosuitAsAVehicleOfItsOwnKind() {
    Map<String, P4kShipDto> ships = byGuid(read().ships(), P4kShipDto::guid);

    assertThat(ships.get(EXOSUIT).vehicleKind().value()).isEqualTo("exosuit");
  }

  @Test
  void theResourceTypes_areReadWithTheirGroup() {
    assertThat(read().resourceTypes())
        .isNotEmpty()
        .allSatisfy(type -> {
          assertThat(type.className()).isNotBlank();
          assertThat(type.groupGuids().value()).hasSize(1);
        });
  }

  @Test
  void everyItem_yieldsTheRecordedStatValues() {
    Map<String, RecordedStats> read = new TreeMap<>();
    for (P4kItemDto item : read().items()) {
      read.put(
          item.guid(),
          new RecordedStats(
              item.className(),
              P4kItemStatExtractor.extract(item.stats()),
              P4kItemStatExtractor.unstated(item.stats())));
    }

    assertThat(read).isEqualTo(recorded());
  }

  @Test
  void theMultitool_firesTheAmmunitionOfItsAttachedMagazine_andTheMiningLaserItsBeam() {
    Map<String, P4kItemDto> items = byGuid(read().items(), P4kItemDto::guid);

    P4kItemStats tool = items.get(TOOL).stats();
    assertThat(tool.lacks(P4kStatGap.WEAPON_AMMO)).isFalse();
    assertThat(tool.weapon().ammo().damage().energy()).isEqualTo(TOOL_DAMAGE);
    assertThat(P4kItemStatExtractor.unstated(tool)).isEmpty();
    P4kItemStats miningLaser = items.get(MINING_LASER).stats();
    assertThat(miningLaser.lacks(P4kStatGap.WEAPON_AMMO)).isFalse();
    assertThat(P4kItemStatExtractor.extract(miningLaser))
        .containsKey(BlueprintStatProperty.WEAPON_DAMAGE);
  }

  @Test
  void theSalvageValues_areReadThroughATraversalAndPastAuthoredEffectsOfOtherSources() {
    Map<String, P4kItemDto> items = byGuid(read().items(), P4kItemDto::guid);

    for (String modifier : List.of(TRAVERSAL_MODIFIER, SCRAPER)) {
      P4kItemStats stats = items.get(modifier).stats();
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
  void theShieldQuantumDriveAndSuitArmourRows_giveTheirItemFacts() {
    Map<String, P4kItemDto> items = byGuid(read().items(), P4kItemDto::guid);

    assertThat(items.get(SHIELD).facts().values())
        .containsKeys(
            GameItemFact.SHIELD_MAX_REGEN,
            GameItemFact.SHIELD_RESISTANCE_PHYSICAL_MAX,
            GameItemFact.SHIELD_ABSORPTION_STUN_MIN);
    assertThat(items.get(SHIELD).facts().unstated()).isEmpty();
    assertThat(items.get(QUANTUM_DRIVE).facts().values())
        .as("an unlimited jump range and an absent boost give no value")
        .containsKeys(GameItemFact.QUANTUM_SPOOL_UP_TIME, GameItemFact.QUANTUM_SPLINE_DRIVE_SPEED)
        .doesNotContainKeys(GameItemFact.QUANTUM_JUMP_RANGE, GameItemFact.QUANTUM_BOOST_MAX_SPEED);
    assertThat(items.get(SUIT_ARMOR).facts().values())
        .containsKeys(
            GameItemFact.ARMOR_MITIGATION_ENERGY, GameItemFact.ARMOR_STUN_DAMAGE_CAP_LIMIT);
  }

  @Test
  void theResourceComponentRows_giveTheirFlowFacts() {
    Map<String, P4kItemDto> items = byGuid(read().items(), P4kItemDto::guid);

    assertThat(items.get(SHIELD).facts().values())
        .containsEntry(GameItemFact.POWER_CONSUMPTION_SEGMENTS, 6.0)
        .containsEntry(GameItemFact.POWER_MIN_CONSUMPTION_FRACTION, 0.5)
        .containsEntry(GameItemFact.COOLANT_CONSUMPTION, 0.0)
        .containsEntry(GameItemFact.POWER_RANGE_MEDIUM_START, 4.0)
        .containsEntry(GameItemFact.POWER_RANGE_MEDIUM_MODIFIER, 0.85);
    assertThat(items.get(QUANTUM_DRIVE).facts().values())
        .containsEntry(GameItemFact.POWER_CONSUMPTION_SRU, 6.0)
        .containsEntry(GameItemFact.POWER_CONSUMPTION_TRAVELLING_SRU, 6.0)
        .containsEntry(GameItemFact.QUANTUM_FUEL_CONSUMPTION_MICRO_SRU, 53.0);
  }

  @Test
  void theVehicleArmourDataset_hasItsOwnCompleteness() {
    assertThat(read().head().isComplete(P4kCatalogue.VEHICLE_ARMOR)).isTrue();
  }

  @Test
  void aWeaponTakesTheAmmunitionOfItsPrimaryFire_whereverItIsListed() {
    P4kItemStats stats = byGuid(read().items(), P4kItemDto::guid).get(SHOTGUN).stats();

    assertThat(stats.weapon().ammo().damage().energy()).isEqualTo(SHOTGUN_PRIMARY_DAMAGE);
  }

  @Test
  void aShotgun_listsEachAmmunitionOfItsModeWithPelletsAndDamagePerPellet_thePrimaryFirst() {
    P4kItemStats stats = byGuid(read().items(), P4kItemDto::guid).get(SHOTGUN).stats();

    assertThat(baseValues(P4kItemStatExtractor.fireModes(stats)))
        .containsExactly(
            new FireMode(
                0,
                WeaponFireModeKind.CONDITIONAL,
                WeaponAmmunitionRole.PRIMARY,
                8,
                SHOTGUN_PRIMARY_DAMAGE,
                385.0,
                null,
                null,
                SHOTGUN_FLIGHT_DISTANCE,
                null),
            new FireMode(
                0,
                WeaponFireModeKind.CONDITIONAL,
                WeaponAmmunitionRole.SECONDARY,
                1,
                50.0,
                200.0,
                null,
                null,
                SHOTGUN_FLIGHT_DISTANCE,
                null));
  }

  @Test
  void everyWeaponOfTheFixture_listsTheRecordedFireModes() {
    Map<String, List<FireMode>> modes = new TreeMap<>();
    for (P4kItemDto item : read().items()) {
      List<FireMode> listed = P4kItemStatExtractor.fireModes(item.stats());
      if (!listed.isEmpty()) {
        modes.put(item.guid(), baseValues(listed));
      }
    }

    assertThat(modes.get(MULTITOOL))
        .extracting(FireMode::kind, FireMode::tool)
        .containsExactly(
            tuple(
                WeaponFireModeKind.SALVAGE_REPAIR,
                new P4kItemStats.Tool(310.0, 10.0, 0.8, null, null)),
            tuple(WeaponFireModeKind.HEALING, new P4kItemStats.Tool(null, null, null, 8.0, null)),
            tuple(WeaponFireModeKind.TRACTOR, null),
            tuple(WeaponFireModeKind.PARALLEL, null));
    assertThat(modes.get(SALVAGE_HEAD))
        .extracting(FireMode::kind, FireMode::tool)
        .containsExactly(
            tuple(
                WeaponFireModeKind.SALVAGE_REPAIR,
                new P4kItemStats.Tool(10.0, 10.0, 1.0, null, null)),
            tuple(WeaponFireModeKind.TRACTOR, null));
    assertThat(modes)
        .containsOnlyKeys(SHOTGUN, LASER_CANNON, MINING_LASER, MULTITOOL, SALVAGE_HEAD)
        .containsEntry(
            LASER_CANNON,
            List.of(
                new FireMode(
                    0,
                    WeaponFireModeKind.SEQUENCE,
                    WeaponAmmunitionRole.PRIMARY,
                    1,
                    50.0,
                    350.0,
                    null,
                    null,
                    LASER_CANNON_FLIGHT_DISTANCE,
                    null)))
        .containsEntry(
            MINING_LASER,
            List.of(
                new FireMode(
                    0,
                    WeaponFireModeKind.BEAM,
                    null,
                    null,
                    null,
                    null,
                    new Beam(MINING_BEAM_POWER, null, null),
                    null,
                    null,
                    null),
                new FireMode(
                    1,
                    WeaponFireModeKind.BEAM,
                    null,
                    null,
                    null,
                    null,
                    new Beam(EXTRACTION_BEAM_POWER, null, null),
                    null,
                    null,
                    null)));
  }

  @Test
  void theLoadouts_listTheExosuit_andNameTheSubtypesOfVehiclePorts() {
    List<P4kLoadoutDto> loadouts = new ArrayList<>();
    reader.readLoadouts(new ByteArrayInputStream(fixture()), loadouts::add);

    assertThat(loadouts).extracting(P4kLoadoutDto::entityGuid).contains(EXOSUIT);
    assertThat(loadouts.stream().flatMap(loadout -> ports(loadout.ports())))
        .anySatisfy(port ->
            assertThat(port.types()).anySatisfy(type -> assertThat(type.subTypes()).isNotEmpty()));
  }

  @NotNull
  private P4kCatalogue read() {
    return reader.read(new ByteArrayInputStream(fixture()), Long.MAX_VALUE);
  }

  private static byte @NotNull [] fixture() {
    return P4kTestCatalogues.resourceBytes(P4kTestCatalogues.REDUCED_FIXTURE);
  }

  @NotNull
  private static Map<String, RecordedStats> recorded() {
    return JsonMapper.builder()
        .build()
        .readValue(
            P4kTestCatalogues.resourceBytes(RECORDED_STATS),
            new TypeReference<TreeMap<String, RecordedStats>>() {});
  }

  @NotNull
  private static Stream<P4kLoadoutPortDto> ports(@NotNull List<P4kLoadoutPortDto> ports) {
    return ports.stream().flatMap(port -> Stream.concat(Stream.of(port), ports(port.ports())));
  }

  @NotNull
  private static <T> Map<String, T> byGuid(
      @NotNull List<T> records, @NotNull Function<T, String> guid) {
    return records.stream().collect(Collectors.toMap(guid, record -> record, (first, _) -> first));
  }
}

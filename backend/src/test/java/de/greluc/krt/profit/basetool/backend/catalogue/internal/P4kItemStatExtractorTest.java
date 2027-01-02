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

import static de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin.ENCRYPTED;
import static de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin.UNENCRYPTED;
import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintStatProperty;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.P4kRecordCorrections;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kItemStats;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kStatGap;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kStatSource;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.json.JsonMapper;

/**
 * {@link P4kItemStatExtractor} reads the stat field the p4kx contract's table names, on stat blocks
 * of the LIVE 4.10.2 export, with the origin of the datasets it is read from (REQ-P4K-030,
 * REQ-P4K-085).
 */
class P4kItemStatExtractorTest {

  private static final JsonMapper MAPPER = JsonMapper.builder().build();

  /** A gun whose only fire action is an electric-arc beam. */
  private static final String ARC_GUN =
      """
      {"weapon":{"fireActions":[
        {"kind":"SWeaponActionFireBeamParams","hitType":"ElectricArc",
         "damagePerSecond":{"physical":0.0,"energy":18.0,"distortion":0.0,"thermal":0.0,
               "biochemical":0.0,"stun":0.0}}],
       "ammo":null}}
      """;

  private static Map<BlueprintStatProperty, Double> extract(String json) {
    return P4kItemStatExtractor.extract(stats(json));
  }

  @Test
  void aPersonalWeapon_takesTheProjectileDamageAndTheFirstFireRate() {
    Map<BlueprintStatProperty, Double> values =
        extract(
            """
            {"weapon":{"fireActions":[
              {"kind":"SWeaponActionFireRapidParams","fireRate":800.0,"damagePerSecond":null},
              {"kind":"SWeaponActionFireChargedParams","fireRate":900.0}],
             "ammo":{"damage":{"physical":0.0,"energy":13.0,"distortion":0.0,"thermal":0.0,
               "biochemical":0.0,"stun":0.0}}},
             "health":null}
            """);

    assertThat(values)
        .containsExactlyInAnyOrderEntriesOf(
            Map.of(
                BlueprintStatProperty.WEAPON_DAMAGE, 13.0,
                BlueprintStatProperty.WEAPON_FIRE_RATE, 800.0));
  }

  @Test
  void aMiningLaser_takesThePowerOfItsMiningBeam() {
    Map<BlueprintStatProperty, Double> values =
        extract(
            """
            {"weapon":{"fireActions":[
              {"kind":"SWeaponActionFireBeamParams","hitType":"ElectricArc",
               "damagePerSecond":{"physical":0.0,"energy":2600.0,"distortion":0.0,"thermal":0.0,
               "biochemical":0.0,"stun":0.0}},
              {"kind":"SWeaponActionFireBeamParams","hitType":"Extraction",
               "damagePerSecond":{"physical":0.0,"energy":1295.0,"distortion":0.0,"thermal":0.0,
               "biochemical":0.0,"stun":0.0}}],
             "ammo":null},
             "health":3500.0}
            """);

    assertThat(values.get(BlueprintStatProperty.WEAPON_DAMAGE)).isEqualTo(2600.0);
    assertThat(values.get(BlueprintStatProperty.HEALTH_MAX_HEALTH)).isEqualTo(3500.0);
    assertThat(values).doesNotContainKey(BlueprintStatProperty.WEAPON_FIRE_RATE);
  }

  @Test
  void aCoolerAndAQuantumDrive_takeTheirBlockFields() {
    assertThat(extract("{\"cooler\":{\"coolingRate\":46.0},\"health\":550.0}"))
        .containsExactlyInAnyOrderEntriesOf(
            Map.of(
                BlueprintStatProperty.COOLANT_GENERATION, 46.0,
                BlueprintStatProperty.HEALTH_MAX_HEALTH, 550.0));
    assertThat(
            extract("{\"quantumDrive\":{\"driveSpeed\":223513700.0,\"fuelRequirement\":0.02289}}"))
        .containsExactlyInAnyOrderEntriesOf(
            Map.of(
                BlueprintStatProperty.QUANTUM_SPEED, 223513700.0,
                BlueprintStatProperty.QUANTUM_FUEL_REQUIREMENT, 0.02289));
  }

  @Test
  void aSalvageModifier_takesItsSalvageFields() {
    assertThat(
            extract(
                "{\"weaponModifier\":{\"salvage\":{\"radiusMultiplier\":3.5,"
                    + "\"salvageSpeedMultiplier\":0.15,\"extractionEfficiency\":0.9}}}"))
        .containsExactlyInAnyOrderEntriesOf(
            Map.of(
                BlueprintStatProperty.HULL_SCRAPING_RADIUS, 3.5,
                BlueprintStatProperty.HULL_SCRAPING_SPEED, 0.15,
                BlueprintStatProperty.HULL_SCRAPING_EFFICIENCY, 0.9));
  }

  @Test
  void zeroAndAbsentValues_andNoStats_yieldNoEntry() {
    assertThat(extract("{\"shield\":{\"maxHealth\":0.0},\"health\":null}")).isEmpty();
    assertThat(P4kItemStatExtractor.extract(null)).isEmpty();
  }

  @Test
  void aWeaponWhoseAmmunitionTheCatalogueLacks_leavesItsDamageUnstated_andTakesNoBeam() {
    P4kItemStats stats = withGaps(stats(ARC_GUN), P4kStatGap.WEAPON_AMMO);

    assertThat(P4kItemStatExtractor.extract(stats))
        .doesNotContainKey(BlueprintStatProperty.WEAPON_DAMAGE);
    assertThat(P4kItemStatExtractor.unstated(stats))
        .containsExactly(BlueprintStatProperty.WEAPON_DAMAGE);
  }

  @Test
  void aWeaponWithoutGap_takesItsBeam_andLeavesNothingUnstated() {
    P4kItemStats stats = stats(ARC_GUN);

    assertThat(P4kItemStatExtractor.extract(stats))
        .containsEntry(BlueprintStatProperty.WEAPON_DAMAGE, 18.0);
    assertThat(P4kItemStatExtractor.unstated(stats)).isEmpty();
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "{\"energy\":13.0,\"distortion\":0.0,\"thermal\":0.0,\"biochemical\":0.0,\"stun\":0.0}",
        "{\"physical\":-1.0,\"energy\":13.0,\"distortion\":0.0,\"thermal\":0.0,"
            + "\"biochemical\":0.0,\"stun\":0.0}"
      })
  void anAmmunitionWithAnUnstatedOrNegativeChannel_statesNoDamage_andTakesNoBeam(String damage) {
    P4kItemStats stats =
        stats(ARC_GUN.replace("\"ammo\":null", "\"ammo\":{\"damage\":" + damage + "}"));

    assertThat(P4kItemStatExtractor.extract(stats))
        .doesNotContainKey(BlueprintStatProperty.WEAPON_DAMAGE);
    assertThat(P4kItemStatExtractor.unstated(stats)).isEmpty();
  }

  @Test
  void aMiningBeamWithAnUnstatedChannel_statesNoDamage() {
    assertThat(extract(ARC_GUN.replace("\"physical\":0.0,", "")))
        .doesNotContainKey(BlueprintStatProperty.WEAPON_DAMAGE);
  }

  @Test
  void aGapWhosePropertyHasAValue_leavesNothingUnstated() {
    P4kItemStats stats =
        withGaps(
            stats(
                """
                {"weapon":{"fireActions":[],"ammo":{"damage":{"physical":0.0,"energy":13.0,
                   "distortion":0.0,"thermal":0.0,"biochemical":0.0,"stun":0.0}}}}
                """),
            P4kStatGap.WEAPON_AMMO);

    assertThat(P4kItemStatExtractor.extract(stats))
        .containsEntry(BlueprintStatProperty.WEAPON_DAMAGE, 13.0);
    assertThat(P4kItemStatExtractor.unstated(stats)).isEmpty();
  }

  @Test
  void aModifierWhoseValuesTheCatalogueLacks_leavesItsSalvageFieldsUnstated() {
    P4kItemStats stats = withGaps(stats("{\"health\":40.0}"), P4kStatGap.WEAPON_MODIFIER);

    assertThat(P4kItemStatExtractor.unstated(stats))
        .containsExactlyInAnyOrder(
            BlueprintStatProperty.HULL_SCRAPING_RADIUS,
            BlueprintStatProperty.HULL_SCRAPING_SPEED,
            BlueprintStatProperty.HULL_SCRAPING_EFFICIENCY);
    assertThat(P4kItemStatExtractor.unstated(null)).isEmpty();
  }

  @Test
  void eachValue_takesTheOriginOfTheDatasetsItIsReadFrom() {
    P4kItemStats stats =
        withOrigins(
            stats(
                """
                {"weapon":{"fireActions":[{"fireRate":800.0}],"ammo":{"damage":{"physical":0.0,"energy":13.0,
                   "distortion":0.0,"thermal":0.0,"biochemical":0.0,"stun":0.0}}},
                 "shield":{"maxHealth":3168.0},"health":210.0,
                 "armor":{"damageResistance":{"physical":{"multiplier":0.7}}}}
                """),
            Map.of(
                P4kStatSource.WEAPON_ACTIONS, UNENCRYPTED,
                P4kStatSource.AMMO_SELECTIONS, UNENCRYPTED,
                P4kStatSource.AMMUNITION, ENCRYPTED,
                P4kStatSource.SHIELD, UNENCRYPTED,
                P4kStatSource.DURABILITY, ENCRYPTED,
                P4kStatSource.SUIT_ARMOR, UNENCRYPTED,
                P4kStatSource.DAMAGE_RESISTANCE, ENCRYPTED));

    assertThat(P4kItemStatExtractor.read(stats, P4kRecordCorrections.NONE).origins())
        .containsExactlyInAnyOrderEntriesOf(
            Map.of(
                BlueprintStatProperty.WEAPON_DAMAGE, ENCRYPTED,
                BlueprintStatProperty.WEAPON_FIRE_RATE, UNENCRYPTED,
                BlueprintStatProperty.SHIELD_MAX_HEALTH, UNENCRYPTED,
                BlueprintStatProperty.HEALTH_MAX_HEALTH, ENCRYPTED,
                BlueprintStatProperty.ARMOR_DAMAGE_MITIGATION, ENCRYPTED));
  }

  @Test
  void aMiningBeamsDamage_takesTheOriginOfTheActions_andAValueWithoutOneIsEncrypted() {
    assertThat(
            P4kItemStatExtractor.read(
                    withOrigins(stats(ARC_GUN), Map.of(P4kStatSource.WEAPON_ACTIONS, UNENCRYPTED)),
                    P4kRecordCorrections.NONE)
                .origins())
        .containsExactlyEntriesOf(Map.of(BlueprintStatProperty.WEAPON_DAMAGE, UNENCRYPTED));
    assertThat(P4kItemStatExtractor.read(stats(ARC_GUN), P4kRecordCorrections.NONE).origins())
        .containsExactlyEntriesOf(Map.of(BlueprintStatProperty.WEAPON_DAMAGE, ENCRYPTED));
    assertThat(P4kItemStatExtractor.read(null, P4kRecordCorrections.NONE).origins()).isEmpty();
  }

  @Test
  void aSourceWithAnUnreadableCell_leavesEachValueItFeedsUnstated_andNoOther() {
    P4kItemStats stats =
        withUnreadable(
            stats("{\"shield\":{\"maxHealth\":1500.0},\"health\":550.0}"),
            Map.of(P4kStatSource.SHIELD, Set.of("shieldGenerators.maxRegen")));

    assertThat(P4kItemStatExtractor.extract(stats))
        .containsExactlyEntriesOf(Map.of(BlueprintStatProperty.HEALTH_MAX_HEALTH, 550.0));
    assertThat(P4kItemStatExtractor.unstated(stats))
        .containsExactly(BlueprintStatProperty.SHIELD_MAX_HEALTH);
    assertThat(P4kItemStatExtractor.fireModesUnstated(stats)).isFalse();
  }

  @ParameterizedTest
  @EnumSource(
      value = P4kStatSource.class,
      names = {"WEAPON_ACTIONS", "AMMO_SELECTIONS", "COMBAT_BASES", "AMMUNITION"})
  void anUnreadableCellOfASourceOfTheFireModes_leavesThemUnstated(P4kStatSource source) {
    P4kItemStats stats = withUnreadable(stats(ARC_GUN), Map.of(source, Set.of("row.cell")));

    assertThat(P4kItemStatExtractor.fireModesUnstated(stats)).isTrue();
  }

  private static P4kItemStats stats(String json) {
    P4kItemStats read = MAPPER.readValue(json, P4kItemStats.class);
    return withUnreadable(read, Map.of());
  }

  private static P4kItemStats withUnreadable(
      P4kItemStats stats, Map<P4kStatSource, Set<String>> unreadable) {
    return copy(stats, stats.gaps(), stats.origins(), unreadable);
  }

  private static P4kItemStats withGaps(P4kItemStats stats, P4kStatGap... gaps) {
    return copy(stats, Set.of(gaps), stats.origins(), stats.unreadable());
  }

  private static P4kItemStats withOrigins(
      P4kItemStats stats, Map<P4kStatSource, P4kValueOrigin> origins) {
    return copy(stats, stats.gaps(), origins, stats.unreadable());
  }

  private static P4kItemStats copy(
      P4kItemStats stats,
      Set<P4kStatGap> gaps,
      Map<P4kStatSource, P4kValueOrigin> origins,
      Map<P4kStatSource, Set<String>> unreadable) {
    return new P4kItemStats(
        stats.health(),
        stats.weapon(),
        stats.shield(),
        stats.quantumDrive(),
        stats.powerPlant(),
        stats.cooler(),
        stats.armor(),
        stats.clothing(),
        stats.radar(),
        stats.tractorBeam(),
        stats.weaponModifier(),
        gaps,
        origins,
        unreadable);
  }
}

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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.reduced;

import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemFact;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemFactGroup;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kItemFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kItemStats;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kSourced;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kStatSource;
import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.assertj.core.data.Offset;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The item facts of shields, quantum drives, suit armours, resource flows and vehicle armours read
 * from their rows, each with the origin of those rows (REQ-P4K-111, REQ-P4K-085).
 */
class P4kReducedItemFactsTest {

  private static final JsonMapper MAPPER = JsonMapper.builder().build();

  /** The item every row belongs to. */
  private static final String OWNER = "11111111-2222-3333-4444-555555555555";

  /** The GUID of the damage resistance macro an armour links. */
  private static final String MACRO = "99999999-8888-7777-6666-555555555555";

  /** A sourced cell p4kx marks as read from unencrypted files only, for a row's origin. */
  private static final String UNENCRYPTED_CELL =
      "'mark':{'state':'present','value':1,'containsEncryptedSource':false}";

  /** The jump range p4kx writes for a drive without a limit, the largest {@code f32}. */
  private static final String UNLIMITED_RANGE = "3.402823e+38";

  /** The damage types in the order of a shield's resistance and absorption lists. */
  private static final List<String> DAMAGE_TYPES =
      List.of("PHYSICAL", "ENERGY", "DISTORTION", "THERMAL", "BIOCHEMICAL", "STUN");

  private final P4kReducedItemStats stats = new P4kReducedItemStats();

  @NotNull
  private static JsonNode json(@NotNull String json) {
    return MAPPER.readTree(json.replace('\'', '"'));
  }

  /**
   * A list of six ranges, the one at position {@code i} reaching from {@code base + i} to {@code
   * base + 10 + i}.
   *
   * @param base the minimum of the first range
   * @param length the number of ranges
   * @return the list as JSON
   */
  @NotNull
  private static String ranges(int base, int length) {
    return IntStream.range(0, length)
        .mapToObj(i -> "{'min':" + (base + i) + ",'max':" + (base + 10 + i) + "}")
        .collect(Collectors.joining(",", "[", "]"));
  }

  private void shield(@NotNull String prefix, @NotNull String resistance) {
    stats.accept(
        P4kReducedItemStats.Paths.SHIELDS,
        json(
            "{"
                + prefix
                + "'ownerGuid':'"
                + OWNER
                + "','maxHealth':1000,'maxRegen':50,'downedRegenDelay':3,'damagedRegenDelay':1.5,"
                + "'electricalChargeDamageResistance':0.25,'shieldResistance':"
                + resistance
                + ",'shieldAbsorption':"
                + ranges(20, 6)
                + ",'stunParams':{'minAlphaDamageRatio':0.1,'maxAlphaDamageRatio':0.9,"
                + "'minStunTime':0.5,'maxStunTime':2},'decayRatio':0,"
                + "'reservePoolInitialHealthRatio':1,'reservePoolMaxHealthRatio':1.5,"
                + "'reservePoolRegenRateRatio':0.3,'reservePoolDrainRateRatio':0.4}"));
  }

  @NotNull
  private static String profile(int base, boolean withDriveSpeed) {
    return "{"
        + (withDriveSpeed ? "'driveSpeed':" + (base + 99) + "," : "")
        + "'cooldownTime':"
        + base
        + ",'spoolUpTime':"
        + (base + 1)
        + ",'stageOneAccelRate':"
        + (base + 2)
        + ",'stageTwoAccelRate':"
        + (base + 3)
        + ",'engageSpeed':"
        + (base + 4)
        + ",'calibrationRate':"
        + (base + 5)
        + ",'minCalibrationRequirement':"
        + (base + 6)
        + ",'maxCalibrationRequirement':"
        + (base + 7)
        + ",'calibrationProcessAngleLimit':"
        + (base + 8)
        + ",'calibrationWarningAngleLimit':"
        + (base + 9)
        + ",'calibrationDelayInSeconds':"
        + (base + 10)
        + "}";
  }

  private void quantumDrive(@NotNull String jumpRange, @NotNull String boost) {
    stats.accept(
        P4kReducedItemStats.Paths.QUANTUM_DRIVES,
        json(
            "{'ownerGuid':'"
                + OWNER
                + "','fuelRequirement':0.05,'jumpRange':"
                + jumpRange
                + ",'standard':"
                + profile(100, true)
                + ",'spline':"
                + profile(200, true)
                + ",'heat':{'preRampUpThermalEnergyDraw':1,'rampUpThermalEnergyDraw':2,"
                + "'inFlightThermalEnergyDraw':3,'rampDownThermalEnergyDraw':4,"
                + "'postRampDownThermalEnergyDraw':5}"
                + boost
                + "}"));
  }

  private void armour(@NotNull String armourPrefix) {
    stats.accept(
        P4kReducedItemStats.Paths.SUIT_ARMOR,
        json(
            "{"
                + armourPrefix
                + "'ownerGuid':'"
                + OWNER
                + "','damageResistance':'"
                + MACRO
                + "'}"));
    StringBuilder channels = new StringBuilder();
    for (int i = 0; i < DAMAGE_TYPES.size(); i++) {
      channels
          .append(i == 0 ? "" : ",")
          .append('\'')
          .append(DAMAGE_TYPES.get(i).toLowerCase(Locale.ROOT))
          .append("':{'multiplier':")
          .append(0.5 + i / 10.0)
          .append(",'threshold':")
          .append(i)
          .append(",'damageCap':")
          .append(10 + i)
          .append(",'damageCapLimit':")
          .append(20 + i)
          .append('}');
    }
    stats.accept(
        P4kReducedItemStats.Paths.RESISTANCE_MACROS,
        json("{'source':{'guid':'" + MACRO + "'},'damageResistance':{" + channels + "}}"));
  }

  @NotNull
  private P4kItemFacts facts() {
    P4kItemFacts facts = stats.facts(OWNER);
    assertThat(facts).isNotNull();
    return facts;
  }

  @NotNull
  private static GameItemFact fact(@NotNull String name) {
    return GameItemFact.valueOf(name);
  }

  @Test
  void aShieldRow_givesItsValues_resistanceAndAbsorptionByDamageTypePosition() {
    shield("", ranges(0, 6));

    P4kItemFacts facts = facts();

    assertThat(facts.values())
        .containsEntry(GameItemFact.SHIELD_MAX_REGEN, 50.0)
        .containsEntry(GameItemFact.SHIELD_DOWNED_REGEN_DELAY, 3.0)
        .containsEntry(GameItemFact.SHIELD_DAMAGED_REGEN_DELAY, 1.5)
        .containsEntry(GameItemFact.SHIELD_ELECTRICAL_CHARGE_DAMAGE_RESISTANCE, 0.25)
        .containsEntry(GameItemFact.SHIELD_STUN_MIN_ALPHA_DAMAGE_RATIO, 0.1)
        .containsEntry(GameItemFact.SHIELD_STUN_MAX_ALPHA_DAMAGE_RATIO, 0.9)
        .containsEntry(GameItemFact.SHIELD_STUN_MIN_TIME, 0.5)
        .containsEntry(GameItemFact.SHIELD_STUN_MAX_TIME, 2.0)
        .containsEntry(GameItemFact.SHIELD_RESERVE_POOL_INITIAL_HEALTH_RATIO, 1.0)
        .containsEntry(GameItemFact.SHIELD_RESERVE_POOL_MAX_HEALTH_RATIO, 1.5)
        .containsEntry(GameItemFact.SHIELD_RESERVE_POOL_REGEN_RATE_RATIO, 0.3)
        .containsEntry(GameItemFact.SHIELD_RESERVE_POOL_DRAIN_RATE_RATIO, 0.4);
    for (int i = 0; i < DAMAGE_TYPES.size(); i++) {
      String type = DAMAGE_TYPES.get(i);
      assertThat(facts.values())
          .containsEntry(fact("SHIELD_RESISTANCE_" + type + "_MIN"), (double) i)
          .containsEntry(fact("SHIELD_RESISTANCE_" + type + "_MAX"), 10.0 + i)
          .containsEntry(fact("SHIELD_ABSORPTION_" + type + "_MIN"), 20.0 + i)
          .containsEntry(fact("SHIELD_ABSORPTION_" + type + "_MAX"), 30.0 + i);
    }
    assertThat(facts.values().keySet())
        .as("every shield fact, the maximum health staying a blueprint stat")
        .isEqualTo(GameItemFactGroup.SHIELD.facts());
    assertThat(facts.unstated()).isEmpty();
  }

  @Test
  void aZeroValue_isAFact() {
    shield("", ranges(0, 6));

    assertThat(facts().values()).containsEntry(GameItemFact.SHIELD_DECAY_RATIO, 0.0);
  }

  @Test
  void aResistanceListOfAnotherLength_givesNoValuesFromIt_andLeavesThemUnstated() {
    shield("", ranges(0, 5));

    P4kItemFacts facts = facts();

    List<GameItemFact> resistance =
        Arrays.stream(GameItemFact.values())
            .filter(fact -> fact.name().startsWith("SHIELD_RESISTANCE_"))
            .toList();
    assertThat(resistance).hasSize(12);
    assertThat(facts.values()).doesNotContainKeys(resistance.toArray(GameItemFact[]::new));
    assertThat(facts.unstated()).containsExactlyInAnyOrderElementsOf(resistance);
    assertThat(facts.values()).containsKey(GameItemFact.SHIELD_ABSORPTION_STUN_MAX);
  }

  @Test
  void aQuantumDrive_givesItsStandardSplineHeatAndBoostValues() {
    quantumDrive(
        "1.5e9",
        ",'boost':{'maxBoostSpeed':1000,'timeToMaxBoostSpeed':2,'boostUseTime':3,"
            + "'boostRechargeTime':4,'stopTime':5,'minJumpDistance':6,"
            + "'ifcsHandoverDownTime':7,'ifcsHandoverRespoolTime':8}");

    P4kItemFacts facts = facts();

    assertThat(facts.values())
        .containsEntry(GameItemFact.QUANTUM_JUMP_RANGE, 1.5e9)
        .containsEntry(GameItemFact.QUANTUM_COOLDOWN_TIME, 100.0)
        .containsEntry(GameItemFact.QUANTUM_SPOOL_UP_TIME, 101.0)
        .containsEntry(GameItemFact.QUANTUM_STAGE_ONE_ACCEL_RATE, 102.0)
        .containsEntry(GameItemFact.QUANTUM_STAGE_TWO_ACCEL_RATE, 103.0)
        .containsEntry(GameItemFact.QUANTUM_ENGAGE_SPEED, 104.0)
        .containsEntry(GameItemFact.QUANTUM_CALIBRATION_RATE, 105.0)
        .containsEntry(GameItemFact.QUANTUM_MIN_CALIBRATION_REQUIREMENT, 106.0)
        .containsEntry(GameItemFact.QUANTUM_MAX_CALIBRATION_REQUIREMENT, 107.0)
        .containsEntry(GameItemFact.QUANTUM_CALIBRATION_PROCESS_ANGLE_LIMIT, 108.0)
        .containsEntry(GameItemFact.QUANTUM_CALIBRATION_WARNING_ANGLE_LIMIT, 109.0)
        .containsEntry(GameItemFact.QUANTUM_CALIBRATION_DELAY, 110.0)
        .containsEntry(GameItemFact.QUANTUM_SPLINE_DRIVE_SPEED, 299.0)
        .containsEntry(GameItemFact.QUANTUM_SPLINE_COOLDOWN_TIME, 200.0)
        .containsEntry(GameItemFact.QUANTUM_SPLINE_CALIBRATION_DELAY, 210.0)
        .containsEntry(GameItemFact.QUANTUM_PRE_RAMP_UP_THERMAL_ENERGY_DRAW, 1.0)
        .containsEntry(GameItemFact.QUANTUM_POST_RAMP_DOWN_THERMAL_ENERGY_DRAW, 5.0)
        .containsEntry(GameItemFact.QUANTUM_BOOST_MAX_SPEED, 1000.0)
        .containsEntry(GameItemFact.QUANTUM_BOOST_MIN_JUMP_DISTANCE, 6.0)
        .containsEntry(GameItemFact.QUANTUM_BOOST_IFCS_HANDOVER_RESPOOL_TIME, 8.0);
    assertThat(facts.values().keySet())
        .as("every quantum drive fact, the standard drive speed staying a blueprint stat")
        .isEqualTo(GameItemFactGroup.QUANTUM_DRIVE.facts());
  }

  @Test
  void anUnlimitedJumpRange_andNoBoost_storeNoValue() {
    quantumDrive(UNLIMITED_RANGE, ",'boost':null");

    P4kItemFacts facts = facts();

    assertThat(facts.values())
        .doesNotContainKeys(
            GameItemFact.QUANTUM_JUMP_RANGE,
            GameItemFact.QUANTUM_BOOST_MAX_SPEED,
            GameItemFact.QUANTUM_BOOST_STOP_TIME)
        .containsKey(GameItemFact.QUANTUM_SPLINE_DRIVE_SPEED);
    assertThat(facts.unstated()).isEmpty();
  }

  @Test
  void aSuitArmour_givesTheNonPhysicalMitigations_andEveryThresholdAndCap() {
    armour("");

    P4kItemFacts facts = facts();

    assertThat(facts.values().get(GameItemFact.ARMOR_MITIGATION_ENERGY)).isCloseTo(0.4, within());
    assertThat(facts.values().get(GameItemFact.ARMOR_MITIGATION_STUN)).isCloseTo(0.0, within());
    assertThat(facts.values())
        .containsEntry(GameItemFact.ARMOR_PHYSICAL_THRESHOLD, 0.0)
        .containsEntry(GameItemFact.ARMOR_PHYSICAL_DAMAGE_CAP, 10.0)
        .containsEntry(GameItemFact.ARMOR_STUN_DAMAGE_CAP_LIMIT, 25.0)
        .containsEntry(GameItemFact.ARMOR_THERMAL_THRESHOLD, 3.0);
    assertThat(facts.values().keySet())
        .as("every armour fact, the physical mitigation staying a blueprint stat")
        .isEqualTo(GameItemFactGroup.SUIT_ARMOR.facts());
  }

  @Test
  void eachGroup_keepsTheOriginOfItsRows() {
    shield(UNENCRYPTED_CELL + ",", ranges(0, 6));
    armour(UNENCRYPTED_CELL + ",");

    P4kItemFacts facts = facts();

    assertThat(facts.originOf(GameItemFact.SHIELD_MAX_REGEN)).isEqualTo(P4kValueOrigin.UNENCRYPTED);
    assertThat(facts.originOf(GameItemFact.ARMOR_MITIGATION_ENERGY))
        .as("the macro row carries no marker")
        .isEqualTo(P4kValueOrigin.ENCRYPTED);
    assertThat(facts.originOf(GameItemFact.QUANTUM_JUMP_RANGE)).isEqualTo(P4kValueOrigin.ENCRYPTED);
  }

  @Test
  void anItemWithoutFactRows_hasNoFacts() {
    stats.accept(
        P4kReducedItemStats.Paths.DURABILITY, json("{'ownerGuid':'" + OWNER + "','health':40}"));

    assertThat(stats.facts(OWNER)).isNull();
  }

  @Test
  void theFacts_addNoStatBlock() {
    shield("", ranges(0, 6));

    P4kItemStats built = stats.build(OWNER, P4kSourced.of("Shield", P4kValueOrigin.UNENCRYPTED));

    assertThat(built).isNotNull();
    assertThat(built.shield().maxHealth()).isEqualTo(1000.0);
  }

  /**
   * A resource consumption delta.
   *
   * @param kind {@code consumption} or {@code conversion}
   * @param minimumFraction the delta's minimum consumption fraction
   * @param resource the consumed resource, e.g. {@code Power}
   * @param unit the amount union, e.g. from {@link #segments}
   * @return the delta as JSON
   */
  @NotNull
  private static String consumes(
      @NotNull String kind,
      double minimumFraction,
      @NotNull String resource,
      @NotNull String unit) {
    return "{'kind':'"
        + kind
        + "','minimumConsumptionFraction':"
        + minimumFraction
        + ",'consumption':{'resource':'"
        + resource
        + "','resourceAmountPerSecond':"
        + unit
        + "}"
        + ("conversion".equals(kind)
            ? ",'generation':{'resource':'Shield','resourceAmountPerSecond':" + sru(232320) + "}"
            : "")
        + "}";
  }

  @NotNull
  private static String segments(int units) {
    return "{'kind':'powerSegmentResourceUnit','units':{'type':'int32','value':" + units + "}}";
  }

  @NotNull
  private static String sru(double units) {
    return "{'kind':'standardResourceUnit','standardResourceUnits':{'type':'f32','finite':"
        + units
        + "}}";
  }

  @NotNull
  private static String centi(int units) {
    return "{'kind':'centiResourceUnit','centiResourceUnits':{'type':'int32','value':"
        + units
        + "}}";
  }

  @NotNull
  private static String micro(int units) {
    return "{'kind':'microResourceUnit','microResourceUnits':{'type':'int32','value':"
        + units
        + "}}";
  }

  /**
   * A resource state with power ranges whose starts and modifiers grow from {@code base}.
   *
   * @param name the state's name
   * @param base the start of the low range
   * @param deltas the state's deltas
   * @return the state as JSON
   */
  @NotNull
  private static String state(@NotNull String name, int base, @NotNull String... deltas) {
    return "{'name':'"
        + name
        + "','deltas':["
        + String.join(",", deltas)
        + "],'powerRanges':{'low':{'start':"
        + base
        + ",'modifier':0.7,'registerRange':true},'medium':{'start':"
        + (base + 3)
        + ",'modifier':0.85,'registerRange':true},'high':{'start':"
        + (base + 5)
        + ",'modifier':1.0,'registerRange':true}}}";
  }

  private void flows(@NotNull String prefix, @NotNull String... states) {
    stats.accept(
        P4kReducedItemStats.Paths.RESOURCE_COMPONENTS,
        json(
            "{"
                + prefix
                + "'ownerGuid':'"
                + OWNER
                + "','states':["
                + String.join(",", states)
                + "]}"));
  }

  @Test
  void aRowWithAnUnreadableCell_givesNoFactOfItsGroup_andNamesTheCell() {
    shield(
        "'spare':{'state':'unreadable','value':null,'containsEncryptedSource':false},",
        ranges(0, 6));
    quantumDrive("100000", ",'boost':null");

    P4kItemFacts facts = facts();

    assertThat(facts.unstated()).containsAll(GameItemFactGroup.SHIELD.facts());
    assertThat(facts.values().keySet())
        .doesNotContainAnyElementsOf(GameItemFactGroup.SHIELD.facts())
        .contains(GameItemFact.QUANTUM_JUMP_RANGE);
    assertThat(
            Objects.requireNonNull(
                    stats.build(OWNER, P4kSourced.of("Shield", P4kValueOrigin.UNENCRYPTED)))
                .unreadable())
        .containsExactly(Map.entry(P4kStatSource.SHIELD, Set.of("shieldGenerators.spare")));
  }

  @Test
  void aRowThatLacksAField_leavesItsGroupUnstated_andNamesNoCell() {
    quantumDrive("100000", "");

    assertThat(facts().unstated()).containsAll(GameItemFactGroup.QUANTUM_DRIVE.facts());
    assertThat(
            Objects.requireNonNull(
                    stats.build(OWNER, P4kSourced.of("QuantumDrive", P4kValueOrigin.UNENCRYPTED)))
                .unreadable())
        .containsExactly(Map.entry(P4kStatSource.QUANTUM_DRIVE, Set.of()));
  }

  @Test
  void aSuitArmourWhoseMacroLinkIsNoGuid_leavesItsFactsUnstated_andNamesTheCell() {
    stats.accept(
        P4kReducedItemStats.Paths.SUIT_ARMOR,
        json(
            "{'ownerGuid':'"
                + OWNER
                + "','damageResistance':{'state':'present','containsEncryptedSource':false,"
                + "'value':{'guid':'HeavyArmor','status':'present'}}}"));

    assertThat(facts().unstated()).containsAll(GameItemFactGroup.SUIT_ARMOR.facts());
    assertThat(
            Objects.requireNonNull(
                    stats.build(
                        OWNER, P4kSourced.of("Char_Armor_Torso", P4kValueOrigin.UNENCRYPTED)))
                .unreadable())
        .containsExactly(
            Map.entry(P4kStatSource.SUIT_ARMOR, Set.of("suitArmor.damageResistance.guid")));
  }

  @Test
  void theOnlineState_givesEachConsumptionInItsUnit_thePowerFraction_andThePowerRanges() {
    flows(
        "",
        state(
            "Online",
            1,
            consumes("conversion", 0.5, "Power", segments(6)),
            consumes("consumption", 0.0, "Coolant", sru(2.5)),
            consumes("consumption", 1.0, "Fuel", centi(3))));

    P4kItemFacts facts = facts();

    assertThat(facts.values())
        .containsEntry(GameItemFact.POWER_CONSUMPTION_SEGMENTS, 6.0)
        .containsEntry(GameItemFact.POWER_MIN_CONSUMPTION_FRACTION, 0.5)
        .containsEntry(GameItemFact.COOLANT_CONSUMPTION, 2.5)
        .containsEntry(GameItemFact.FUEL_CONSUMPTION_CENTI_SRU, 3.0)
        .containsEntry(GameItemFact.POWER_RANGE_LOW_START, 1.0)
        .containsEntry(GameItemFact.POWER_RANGE_LOW_MODIFIER, 0.7)
        .containsEntry(GameItemFact.POWER_RANGE_MEDIUM_START, 4.0)
        .containsEntry(GameItemFact.POWER_RANGE_MEDIUM_MODIFIER, 0.85)
        .containsEntry(GameItemFact.POWER_RANGE_HIGH_START, 6.0)
        .containsEntry(GameItemFact.POWER_RANGE_HIGH_MODIFIER, 1.0)
        .doesNotContainKeys(
            GameItemFact.POWER_CONSUMPTION_SRU,
            GameItemFact.FUEL_CONSUMPTION,
            GameItemFact.QUANTUM_FUEL_CONSUMPTION_MICRO_SRU);
    assertThat(facts.unstated()).isEmpty();
  }

  @Test
  void theTravellingState_givesItsPowerAndQuantumFuel_andItsRangesStayUnread() {
    flows(
        "",
        state("Online", 0, consumes("consumption", 1.0, "Power", sru(6))),
        state(
            "Travelling",
            10,
            consumes("consumption", 0.25, "Power", sru(7)),
            consumes("consumption", 1.0, "QuantumFuel", micro(53)),
            consumes("consumption", 1.0, "QuantumFuel", sru(0.5))));

    P4kItemFacts facts = facts();

    assertThat(facts.values())
        .containsEntry(GameItemFact.POWER_CONSUMPTION_SRU, 6.0)
        .containsEntry(GameItemFact.POWER_MIN_CONSUMPTION_FRACTION, 1.0)
        .containsEntry(GameItemFact.POWER_CONSUMPTION_TRAVELLING_SRU, 7.0)
        .containsEntry(GameItemFact.QUANTUM_FUEL_CONSUMPTION_MICRO_SRU, 53.0)
        .containsEntry(GameItemFact.QUANTUM_FUEL_CONSUMPTION, 0.5)
        .containsEntry(GameItemFact.POWER_RANGE_LOW_START, 0.0)
        .doesNotContainKeys(
            GameItemFact.POWER_CONSUMPTION_SEGMENTS,
            GameItemFact.POWER_CONSUMPTION_TRAVELLING_SEGMENTS);
  }

  @Test
  void ofSeveralDeltasOfOneResourceAndUnit_theFirstCounts() {
    flows(
        "",
        state(
            "Online",
            0,
            consumes("consumption", 0.2, "Power", segments(2)),
            consumes("consumption", 0.9, "Power", segments(5))));

    assertThat(facts().values())
        .containsEntry(GameItemFact.POWER_CONSUMPTION_SEGMENTS, 2.0)
        .containsEntry(GameItemFact.POWER_MIN_CONSUMPTION_FRACTION, 0.2);
  }

  @Test
  void aStateOfAnotherName_givesNoFacts() {
    flows("", state("Offline", 0, consumes("consumption", 1.0, "Power", segments(2))));

    assertThat(stats.facts(OWNER)).isNull();
  }

  @Test
  void aPowerPlantsGeneration_staysItsBlueprintStat_andGivesNoFact() {
    flows(
        "",
        "{'name':'Online','deltas':[{'kind':'generation','generation':{'resource':'Power',"
            + "'resourceAmountPerSecond':"
            + segments(29)
            + "}}]}");

    P4kItemStats built =
        stats.build(OWNER, P4kSourced.of("PowerPlant", P4kValueOrigin.UNENCRYPTED));

    assertThat(built).isNotNull();
    assertThat(built.powerPlant().powerOutput()).isEqualTo(29.0);
    assertThat(stats.facts(OWNER)).isNull();
  }

  @Test
  void theFlowFacts_keepTheOriginOfTheirRow() {
    flows(
        UNENCRYPTED_CELL + ",",
        state("Online", 0, consumes("consumption", 1.0, "Power", segments(1))));

    assertThat(facts().originOf(GameItemFact.POWER_CONSUMPTION_SEGMENTS))
        .isEqualTo(P4kValueOrigin.UNENCRYPTED);
  }

  @NotNull
  private static JsonNode vehicleArmorRow() throws IOException {
    try (InputStream in =
        P4kReducedItemFactsTest.class.getResourceAsStream("/p4k/vehicle-armor-row.json")) {
      return MAPPER.readTree(Objects.requireNonNull(in, "vehicle-armor-row.json"));
    }
  }

  @Test
  void aVehicleArmourRow_givesItsSignalsDamageMultipliersPenetrationAndDeflection()
      throws IOException {
    stats.accept(P4kReducedItemStats.Paths.VEHICLE_ARMOR, vehicleArmorRow());

    P4kItemFacts facts = facts();

    assertThat(facts.values())
        .containsEntry(GameItemFact.ARMOR_SIGNAL_ELECTROMAGNETIC, 0.0)
        .containsEntry(GameItemFact.ARMOR_SIGNAL_CROSS_SECTION, 3.5)
        .containsEntry(GameItemFact.VEHICLE_ARMOR_PENETRATION_BASE_REDUCTION, 0.75)
        .doesNotContainKeys(
            GameItemFact.ARMOR_SIGNAL_INFRARED, GameItemFact.VEHICLE_ARMOR_DAMAGE_TOTAL);
    for (int i = 0; i < DAMAGE_TYPES.size(); i++) {
      String type = DAMAGE_TYPES.get(i);
      assertThat(facts.values())
          .containsEntry(fact("VEHICLE_ARMOR_DAMAGE_MULTIPLIER_" + type), 4.0 + i)
          .containsEntry(fact("VEHICLE_ARMOR_PENETRATION_ABSORPTION_" + type), 14.0 + i)
          .containsEntry(fact("VEHICLE_ARMOR_DEFLECTION_" + type), 24.0 + i);
    }
    assertThat(facts.values().keySet())
        .as("every vehicle armour fact but the non-finite signal and the damage total")
        .hasSize(GameItemFactGroup.VEHICLE_ARMOR.facts().size() - 2);
    assertThat(facts.originOf(GameItemFact.VEHICLE_ARMOR_DEFLECTION_STUN))
        .isEqualTo(P4kValueOrigin.UNENCRYPTED);
  }

  @Test
  void vehicleArmourDamageParameters_giveTheDamageTotalOnly() {
    stats.accept(
        P4kReducedItemStats.Paths.VEHICLE_ARMOR,
        json(
            "{'ownerGuid':'"
                + OWNER
                + "','damageMultiplier':{'kind':'parameters','damageMacro':{'type':"
                + "'recordReference','value':{'guid':'"
                + MACRO
                + "','status':'present'}},'damageTotal':8},'signalInfrared':null,"
                + "'signalElectromagnetic':null,'signalCrossSection':null,"
                + "'armorPenetrationResistance':null,'armorDeflection':null}"));

    P4kItemFacts facts = facts();

    assertThat(facts.values())
        .containsEntry(GameItemFact.VEHICLE_ARMOR_DAMAGE_TOTAL, 8.0)
        .doesNotContainKey(GameItemFact.VEHICLE_ARMOR_DAMAGE_MULTIPLIER_PHYSICAL);
  }

  @Test
  void aVehicleArmour_addsNoStatBlock_soItsHealthStaysUncounted() throws IOException {
    stats.accept(
        P4kReducedItemStats.Paths.DURABILITY, json("{'ownerGuid':'" + OWNER + "','health':40}"));
    stats.accept(P4kReducedItemStats.Paths.VEHICLE_ARMOR, vehicleArmorRow());

    assertThat(stats.build(OWNER, P4kSourced.of("Armor", P4kValueOrigin.UNENCRYPTED))).isNull();
    assertThat(stats.facts(OWNER)).isNotNull();
  }

  @NotNull
  private static Offset<Double> within() {
    return Offset.offset(1e-9);
  }
}

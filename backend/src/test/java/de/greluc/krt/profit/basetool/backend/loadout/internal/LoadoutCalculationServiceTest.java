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
import static de.greluc.krt.profit.basetool.backend.loadout.internal.PartValueFixtures.damage;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.assertj.core.api.Assertions.within;

import de.greluc.krt.profit.basetool.backend.catalogue.api.Blueprint;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintStatProperty;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CargoPurpose;
import de.greluc.krt.profit.basetool.backend.catalogue.api.DamageByType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.FlightValues;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemFact;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemWeaponMode;
import de.greluc.krt.profit.basetool.backend.catalogue.api.NominalProjectile;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ResourceFlowUnit;
import de.greluc.krt.profit.basetool.backend.catalogue.api.SignatureValues;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ValueAssumption;
import de.greluc.krt.profit.basetool.backend.catalogue.api.WeaponBurst;
import de.greluc.krt.profit.basetool.backend.catalogue.api.WeaponDelayUnit;
import de.greluc.krt.profit.basetool.backend.catalogue.api.WeaponFireModeKind;
import de.greluc.krt.profit.basetool.backend.catalogue.api.WeaponSequence;
import de.greluc.krt.profit.basetool.backend.catalogue.api.WeaponSequenceMode;
import de.greluc.krt.profit.basetool.backend.catalogue.api.WeaponSequenceStep;
import de.greluc.krt.profit.basetool.backend.hangar.api.Ship;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.kernel.NotFoundException;
import de.greluc.krt.profit.basetool.backend.loadout.api.Acquisition;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutCreateRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutPartDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutProblemCode;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutRefusedException;
import de.greluc.krt.profit.basetool.backend.loadout.api.SlotAssignmentDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.SlotEntryRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.SlotPartDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.WeaponAssignment;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import de.greluc.krt.profit.basetool.backend.support.StatementCounter;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.persistence.EntityManager;
import java.lang.reflect.RecordComponent;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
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
 * Covers what the slots of a ship add up to (REQ-LCALC-001, REQ-LCALC-003, REQ-LCALC-004,
 * REQ-LCALC-005, REQ-LCALC-007).
 */
@SpringBootTest
@Transactional
class LoadoutCalculationServiceTest {

  private static final int MAX_REFERENCE_STATEMENTS = 14;
  private static final String WING = "Wing";
  private static final int FULL_QUALITY = 1000;

  /** The stored values of a factory part that states none. */
  private static final String NO_VALUES = "{\"stats\": {}, \"facts\": {}, \"fireModes\": []}";

  @Autowired private LoadoutCalculationService service;
  @Autowired private LoadoutService loadouts;
  @Autowired private LoadoutEquipmentService equipment;
  @Autowired private ApplicationContext context;
  @Autowired private EntityManager entityManager;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private MeterRegistry meters;

  private HangarFixtures hangar;
  private EquipmentFixtures parts;
  private PartValueFixtures values;
  private User member;
  private Ship ship;

  @BeforeEach
  void seed() {
    hangar = HangarFixtures.of(context).withTag("Calculation" + UUID.randomUUID());
    parts = new EquipmentFixtures(context, hangar);
    parts.dropPort("wing");
    values = new PartValueFixtures(entityManager);
    parts.importBuild("4.4.0-live.1");
    member = hangar.user("member");
    ship = hangar.ship(member, parts.type);
    values.gun(parts.gun, 10.0, 2.0, 600.0);
    values.gun(parts.otherGun, 30.0, 0.0, 300.0);
    values.stat(parts.shield, BlueprintStatProperty.SHIELD_MAX_HEALTH, 1000.0);
    values.stat(parts.otherShield, BlueprintStatProperty.SHIELD_MAX_HEALTH, 5000.0);
  }

  @Test
  void theDefaultLoadout_addsUpItsParts_andNamesBuildAndFormula() {
    LoadoutCalculationDto answer = calculate();

    assertThat(answer.shipId()).isEqualTo(ship.getId());
    assertThat(answer.shipTypeId()).isEqualTo(parts.type.getId());
    assertThat(answer.buildVersion()).isEqualTo("4.4.0-live.1");
    assertThat(answer.formulaVersion()).isEqualTo(3);
    assertThat(answer.standIns()).isEmpty();
    LoadoutDamageDto damage = answer.values().damage();
    assertThat(damage.alpha().state()).isEqualTo(SumState.COMPLETE);
    assertThat(damage.alpha().value().channels())
        .containsAllEntriesOf(Map.of("physical", 20.0, "energy", 4.0, "thermal", 0.0));
    assertThat(damage.alpha().value().total()).isEqualTo(24.0);
    assertThat(damage.nominalDps().value().channels())
        .containsAllEntriesOf(Map.of("physical", 200.0, "energy", 40.0));
    assertThat(damage.nominalDps().assumptions()).isEmpty();
    assertThat(damage.weapons())
        .extracting(weapon -> weapon.part().slot())
        .containsExactly(NOSE_GUN, WING);
    assertThat(answer.values().defence().shieldCapacity())
        .isEqualTo(new LoadoutSumDto<>(SumState.COMPLETE, 1000.0, List.of(), List.of()));
  }

  @Test
  void withoutAnAssignment_thePresetSplitsTheWeapons_byTheCrewOfTheShip() {
    UUID tail =
        parts.shipPort(null, "tail", "TurretBase", 3, parts.item("Manned turret", "TurretBase", 3));
    parts.shipPort(tail, "gun", "WeaponGun", 2, parts.gun);

    parts.type.setCrewMax(3);
    List<LoadoutWeaponGroupDto> crewed = calculate().values().damage().groups();
    parts.type.setCrewMax(1);
    List<LoadoutWeaponGroupDto> alone = calculate().values().damage().groups();

    assertThat(crewed)
        .extracting(group -> group.mount() == null ? null : group.mount().slot())
        .containsExactly(null, "tail");
    assertThat(crewed.getLast().weapons()).containsExactly("tail/gun");
    assertThat(alone).singleElement().extracting(LoadoutWeaponGroupDto::mount).isNull();
  }

  @Test
  void thePilotsGroupAndTheOthers_addUpToTheShipsSum() {
    LoadoutDamageDto damage =
        calculate(List.of(new SlotAssignmentDto(NOSE, WeaponAssignment.OWN_GROUP)))
            .values()
            .damage();

    assertThat(damage.groups())
        .extracting(LoadoutWeaponGroupDto::weapons)
        .containsExactly(List.of(WING), List.of(NOSE_GUN));
    assertThat(damage.groups().getLast().mount().slot()).isEqualTo(NOSE);
    assertThat(damage.groups().stream().mapToDouble(group -> total(group.alpha())).sum())
        .isEqualTo(total(damage.alpha()));
    assertThat(damage.groups().stream().mapToDouble(group -> total(group.nominalDps())).sum())
        .isEqualTo(total(damage.nominalDps()));
    assertThat(calculate().values().damage().groups())
        .extracting(LoadoutWeaponGroupDto::weapons)
        .containsExactly(List.of(NOSE_GUN, WING));
  }

  @Test
  void aWeaponWithoutAValue_isMissingInItsOwnGroupOnly() {
    LoadoutDamageDto damage =
        calculate(
                List.of(new SlotAssignmentDto(NOSE, WeaponAssignment.OWN_GROUP)),
                entry(WING, gunWithoutModes()))
            .values()
            .damage();

    assertThat(damage.alpha().missing()).isNotEmpty();
    assertThat(damage.groups().getFirst().alpha().missing()).isEqualTo(damage.alpha().missing());
    assertThat(damage.groups().getLast().alpha().state()).isEqualTo(SumState.COMPLETE);
  }

  @Test
  void aValueNothingContributesTo_isAbsent_notZero() {
    LoadoutValuesDto answer = calculate(entry(SHIELD, null)).values();

    assertThat(answer.defence().shieldCapacity()).isNull();
    assertThat(answer.defence().shields()).isEmpty();
    assertThat(answer.damage().missiles()).isNull();
    assertThat(answer.damage().beamDps()).isNull();
    assertThat(answer.resources().cargo()).isNull();
    assertThat(answer.resources().power().generated()).isNull();
  }

  @Test
  void anUnsavedChange_counts_andNothingIsStored() {
    LoadoutDto saved =
        loadouts.create(member.getId(), ship.getId(), new LoadoutCreateRequest("Escort", null));
    entityManager.flush();
    int recorded = LoadoutFixtures.of(context).audits(member.getId()).size();

    LoadoutCalculationDto answer = calculate(entry(NOSE_GUN, parts.otherGun), entry(WING, null));

    assertThat(answer.values().damage().alpha().value().total()).isEqualTo(30.0);
    assertThat(answer.values().damage().nominalDps().value().total()).isEqualTo(150.0);
    entityManager.flush();
    assertThat(equipment.view(member.getId(), saved.id()).entries()).isEmpty();
    assertThat(LoadoutFixtures.of(context).audits(member.getId())).hasSize(recorded);
  }

  @Test
  void aShipOfAnotherMember_isRefusedLikeAnUnknownOne() {
    User stranger = hangar.user("stranger");
    LoadoutCalculationRequest request = new LoadoutCalculationRequest(List.of(), List.of());

    assertThatThrownBy(() -> service.calculate(stranger.getId(), ship.getId(), request))
        .isInstanceOf(NotFoundException.class);
    assertThatThrownBy(() -> service.calculate(member.getId(), UUID.randomUUID(), request))
        .isInstanceOf(NotFoundException.class);
  }

  @Test
  void aSlotNamedTwice_isRefused() {
    assertThatThrownBy(() -> calculate(entry(SHIELD, null), entry("SHIELD", parts.shield)))
        .isInstanceOfSatisfying(
            LoadoutRefusedException.class,
            refusal ->
                assertThat(refusal.getProblemCode())
                    .isEqualTo(LoadoutProblemCode.LOADOUT_SLOT_NAMED_TWICE));
  }

  @Test
  void aPartTheFitRuleRefuses_leavesTheFactoryPart_andIsNamed() {
    LoadoutCalculationDto answer = calculate(entry(NOSE_GUN, parts.bigGun));

    assertThat(answer.values().damage().alpha().value().total()).isEqualTo(24.0);
    assertThat(answer.standIns())
        .singleElement()
        .satisfies(named -> {
          assertThat(named.slot()).isEqualTo(NOSE_GUN);
          assertThat(named.part().itemId()).isEqualTo(parts.gun);
        });
  }

  @Test
  void aStaleCraftedShield_countsAsTheFactoryShield_atNoQuality() {
    recipe(parts.otherShield, BlueprintStatProperty.SHIELD_MAX_HEALTH);
    recipe(parts.shield, BlueprintStatProperty.SHIELD_MAX_HEALTH);
    parts.retire(parts.otherShield);
    entityManager.clear();

    LoadoutCalculationDto answer = calculate(crafted(SHIELD, parts.otherShield, 0));

    assertThat(answer.values().defence().shieldCapacity().value()).isEqualTo(1000.0);
    assertThat(answer.standIns()).extracting(SlotPartDto::slot).containsExactly(SHIELD);
  }

  @Test
  void anEntryWhoseSlotIsGone_countsNowhere_andIsNamedWithoutAPart() {
    LoadoutCalculationDto answer = calculate(entry("lost_mount", parts.otherGun));

    assertThat(answer.values().damage().alpha().value().total()).isEqualTo(24.0);
    assertThat(answer.standIns()).containsExactly(new SlotPartDto("lost_mount", null));
  }

  @Test
  void aCraftedPartSeveralBlueprintsMake_countsAtItsFactoryValues_andIsNamed() {
    recipe(parts.otherShield, BlueprintStatProperty.SHIELD_MAX_HEALTH);
    Blueprint second = recipe(parts.otherShield, BlueprintStatProperty.SHIELD_MAX_HEALTH);
    SlotEntryRequest unnamed = crafted(SHIELD, parts.otherShield, FULL_QUALITY);

    LoadoutCalculationDto answer = calculate(unnamed);

    assertThat(answer.values().defence().shieldCapacity().value()).isEqualTo(5000.0);
    assertThat(answer.withoutBlueprint()).extracting(SlotPartDto::slot).containsExactly(SHIELD);
    LoadoutCalculationDto named =
        calculate(
            new SlotEntryRequest(
                SHIELD,
                parts.otherShield,
                Acquisition.CRAFTED,
                second.getP4kUuid(),
                unnamed.qualities()));
    assertThat(named.withoutBlueprint()).isEmpty();
    assertThat(named.values().defence().shieldCapacity().value()).isCloseTo(6000.0, within(1e-2));
  }

  @Test
  void aDormantLoadout_isNotCalculated() {
    LoadoutFixtures.of(context).dropPorts(parts.type);

    LoadoutCalculationDto answer = calculate();

    assertThat(answer.dormant()).isTrue();
    assertThat(answer.values()).isNull();
    assertThat(answer.standIns()).isEmpty();
  }

  @Test
  void aWeaponWithoutValues_leavesTheSumOfTheOthers_andIsNamed() {
    LoadoutDamageDto damage = calculate(entry(WING, gunWithoutModes())).values().damage();

    assertThat(damage.alpha().state()).isEqualTo(SumState.PARTIAL);
    assertThat(damage.alpha().value().total()).isEqualTo(12.0);
    assertThat(damage.alpha().missing()).extracting(SlotPartDto::slot).containsExactly(WING);
    assertThat(damage.nominalDps().missing()).isEqualTo(damage.alpha().missing());
  }

  @Test
  void aWeaponWhoseDamageIsNotStated_hasNoValue_whileAKnownZeroCounts() {
    UUID unstated = parts.item("Unstated gun", "WeaponGun", 2);
    values.store(
        values.mode(
            unstated,
            0,
            0,
            WeaponFireModeKind.RAPID,
            new DamageByType(null, null, null, null, null, null),
            60.0,
            null));
    UUID harmless = parts.item("Harmless gun", "WeaponGun", 2);
    values.gun(harmless, 0.0, 0.0, 60.0);

    LoadoutDamageDto damage =
        calculate(entry(WING, unstated), entry(NOSE_GUN, harmless)).values().damage();

    assertThat(damage.alpha().state()).isEqualTo(SumState.PARTIAL);
    assertThat(damage.alpha().value().total()).isZero();
    assertThat(damage.alpha().missing()).extracting(SlotPartDto::slot).containsExactly(WING);
  }

  @Test
  void weaponsWithoutAnyValue_makeNoSum_insteadOfZero() {
    UUID silent = gunWithoutModes();

    LoadoutDamageDto damage =
        calculate(entry(WING, silent), entry(NOSE_GUN, silent)).values().damage();

    assertThat(damage.alpha().state()).isEqualTo(SumState.UNAVAILABLE);
    assertThat(damage.alpha().value()).isNull();
    assertThat(damage.alpha().missing()).hasSize(2);
  }

  @ParameterizedTest
  @EnumSource(
      value = WeaponFireModeKind.class,
      names = {"CHARGED", "CONDITIONAL", "TRACTOR", "OTHER"})
  void aFireModeWithoutAFormula_hasNoValue(WeaponFireModeKind kind) {
    UUID weapon = parts.item("Odd gun", "WeaponGun", 2);
    values.store(values.mode(weapon, 0, 0, kind, damage(5.0, 5.0), 60.0, null));

    LoadoutDamageDto damage = calculate(entry(WING, weapon)).values().damage();

    assertThat(weapon(damage, WING).alpha()).isNull();
    assertThat(weapon(damage, WING).fireMode()).isEqualTo(kind);
    assertThat(damage.alpha().state()).isEqualTo(SumState.PARTIAL);
  }

  @Test
  void aSequence_dealsItsDamageOverItsDelays_whichIsAnAssumption_andItsAlphaIsEvidenced() {
    LoadoutDamageDto damage =
        damageOfSequence(
            new WeaponSequence(
                WeaponSequenceMode.LOOPING,
                1,
                List.of(new WeaponSequenceStep(0, 0.25, WeaponDelayUnit.SECONDS, 1, true))));

    LoadoutWeaponDto counted = weapon(damage, WING);
    assertThat(counted.alpha().total()).isEqualTo(5.0);
    assertThat(counted.nominalDps().total()).isEqualTo(20.0);
    assertThat(counted.nominalDpsAssumptions()).containsExactly(ValueAssumption.SEQUENCE_TIMING);
    assertThat(counted.fireRate()).isEqualTo(120.0);
    assertThat(counted.fireRateAssumptions()).isEmpty();
    assertThat(damage.nominalDps().assumptions()).containsExactly(ValueAssumption.SEQUENCE_TIMING);
    assertThat(damage.alpha().assumptions()).isEmpty();
  }

  @Test
  void aSequenceWhoseTimingIsNotStored_keepsItsAlpha_andIsNamedInTheDps() {
    LoadoutDamageDto damage = damageOfSequence(null);

    LoadoutWeaponDto counted = weapon(damage, WING);
    assertThat(counted.alpha().total()).isEqualTo(5.0);
    assertThat(counted.fireRate()).isEqualTo(120.0);
    assertThat(counted.nominalDps()).isNull();
    assertThat(damage.nominalDps().missing()).extracting(SlotPartDto::slot).containsExactly(WING);
    assertThat(damage.nominalDps().assumptions()).isEmpty();
  }

  private LoadoutDamageDto damageOfSequence(@Nullable WeaponSequence sequence) {
    UUID gun = parts.item("Sequence gun", "WeaponGun", 2);
    GameItemWeaponMode mode = PartValueFixtures.sequence(0, damage(5.0, 0.0), 120.0, sequence);
    mode.setGameItem(entityManager.find(GameItem.class, gun));
    values.store(mode);
    return calculate(entry(WING, gun)).values().damage();
  }

  @Test
  void barrelsFiringTogether_dealTheirDamageAtTheStoredRate() {
    LoadoutDamageDto damage = damageOfWingGun(WeaponFireModeKind.PARALLEL);

    LoadoutWeaponDto counted = weapon(damage, WING);
    assertThat(counted.alpha().total()).isEqualTo(5.0);
    assertThat(counted.nominalDps().total()).isEqualTo(10.0);
    assertThat(counted.nominalDpsAssumptions()).isEmpty();
    assertThat(damage.nominalDps().assumptions()).isEmpty();
  }

  @Test
  void aDamageTypeThatIsNotStated_leavesTheWeaponAndTheMissileWithoutAValue() {
    DamageByType partly = new DamageByType(100.0, null, 0.0, 0.0, 0.0, 0.0);
    UUID gun = parts.item("Partly stated", "WeaponGun", 2);
    values.store(values.mode(gun, 0, 0, WeaponFireModeKind.RAPID, partly, 60.0, null));
    UUID missile = parts.item("Missile", "Missile", 2);
    values.missile(missile, partly);
    parts.shipPort(null, "pylon", "Missile", 2, missile);

    LoadoutDamageDto damage = calculate(entry(WING, gun)).values().damage();

    assertThat(weapon(damage, WING).alpha()).isNull();
    assertThat(damage.alpha().state()).isEqualTo(SumState.PARTIAL);
    assertThat(damage.alpha().missing()).extracting(SlotPartDto::slot).containsExactly(WING);
    assertThat(damage.nominalDps().state()).isEqualTo(SumState.PARTIAL);
    assertThat(damage.missiles().state()).isEqualTo(SumState.UNAVAILABLE);
  }

  @Test
  void stepsThatDifferOnlyInTheirRate_keepTheirAlpha_andHaveNoDps() {
    LoadoutDamageDto damage = damageOfTwoSteps(WeaponFireModeKind.SEQUENCE, damage(5.0, 0.0));

    LoadoutWeaponDto counted = weapon(damage, WING);
    assertThat(counted.alpha().total()).isEqualTo(5.0);
    assertThat(counted.fireRate()).isNull();
    assertThat(counted.nominalDps()).isNull();
    assertThat(damage.alpha().state()).isEqualTo(SumState.COMPLETE);
    assertThat(damage.nominalDps().missing()).extracting(SlotPartDto::slot).containsExactly(WING);
  }

  @Test
  void stepsThatDealDifferentDamage_andBarrelsThatFireApart_haveNoAlpha() {
    LoadoutDamageDto steps = damageOfTwoSteps(WeaponFireModeKind.SEQUENCE, damage(6.0, 0.0));
    LoadoutDamageDto barrels = damageOfTwoSteps(WeaponFireModeKind.PARALLEL, damage(5.0, 0.0));

    assertThat(weapon(steps, WING).alpha()).isNull();
    assertThat(weapon(barrels, WING).alpha()).isNull();
  }

  private LoadoutDamageDto damageOfTwoSteps(WeaponFireModeKind kind, DamageByType second) {
    UUID gun = parts.item("Two steps", "WeaponGun", 2);
    values.store(values.mode(gun, 0, 0, kind, damage(5.0, 0.0), 120.0, null));
    values.store(values.mode(gun, 1, 0, kind, second, 60.0, null));
    return calculate(entry(WING, gun)).values().damage();
  }

  private LoadoutDamageDto damageOfWingGun(WeaponFireModeKind kind) {
    UUID gun = parts.item("Gun", "WeaponGun", 2);
    values.store(values.mode(gun, 0, 0, kind, damage(5.0, 0.0), 120.0, null));
    return calculate(entry(WING, gun)).values().damage();
  }

  @Test
  void alternativesOfOneFireMode_areNotAddedUp() {
    UUID weapon = parts.item("Two ammunitions", "WeaponGun", 2);
    values.store(values.mode(weapon, 0, 0, WeaponFireModeKind.RAPID, damage(5.0, 0.0), 60.0, null));
    values.store(values.mode(weapon, 1, 0, WeaponFireModeKind.RAPID, damage(9.0, 0.0), 60.0, null));

    LoadoutDamageDto damage = calculate(entry(WING, weapon)).values().damage();

    assertThat(weapon(damage, WING).alpha()).isNull();
    assertThat(damage.alpha().missing()).extracting(SlotPartDto::slot).containsExactly(WING);
  }

  @Test
  void theFirstOfSeveralFireModes_counts_andTellsSo() {
    UUID weapon = parts.item("Two modes", "WeaponGun", 2);
    values.store(
        values.mode(weapon, 1, 1, WeaponFireModeKind.SINGLE, damage(9.0, 0.0), 60.0, null));
    values.store(
        values.mode(
            weapon,
            0,
            0,
            WeaponFireModeKind.BURST,
            damage(5.0, 0.0),
            120.0,
            new WeaponBurst(3, 1.0)));

    LoadoutWeaponDto counted = weapon(calculate(entry(WING, weapon)).values().damage(), WING);

    assertThat(counted.fireModes()).isEqualTo(2);
    assertThat(counted.fireMode()).isEqualTo(WeaponFireModeKind.BURST);
    assertThat(counted.alpha().total()).isEqualTo(5.0);
    assertThat(counted.nominalDps().total()).isEqualTo(10.0);
    assertThat(counted.damagePerBurst().total()).isEqualTo(15.0);
  }

  @Test
  void aBurstWithoutAStatedNumberOfShots_hasNoDamagePerBurst() {
    UUID weapon = parts.item("Burst gun", "WeaponGun", 2);
    values.store(
        values.mode(
            weapon,
            0,
            0,
            WeaponFireModeKind.BURST,
            damage(5.0, 0.0),
            120.0,
            new WeaponBurst(null, 1.0)));

    LoadoutWeaponDto counted = weapon(calculate(entry(WING, weapon)).values().damage(), WING);

    assertThat(counted.damagePerBurst()).isNull();
    assertThat(counted.alpha().total()).isEqualTo(5.0);
  }

  @Test
  void aBeamWeapon_hasItsOwnSum_andIsPartOfNoOther() {
    UUID beam = parts.item("Beam", "WeaponGun", 2);
    GameItemWeaponMode mode = values.mode(beam, 0, 0, WeaponFireModeKind.BEAM, null, null, null);
    mode.setDamagePerSecond(80.0);
    mode.setFullDamageRange(500.0);
    values.store(mode);

    LoadoutDamageDto damage = calculate(entry(WING, beam)).values().damage();

    assertThat(damage.beamDps())
        .isEqualTo(new LoadoutSumDto<>(SumState.COMPLETE, 80.0, List.of(), List.of()));
    assertThat(damage.nominalDps().state()).isEqualTo(SumState.COMPLETE);
    assertThat(damage.nominalDps().value().total()).isEqualTo(120.0);
    assertThat(weapon(damage, WING).beam()).isEqualTo(new LoadoutBeamDto(80.0, 500.0, null));
  }

  @Test
  void missiles_countOnceEach_apartFromTheAlpha_andABombWithoutDamageIsNamed() {
    UUID missile = parts.item("Missile", "Missile", 2);
    values.missile(missile, damage(100.0, 20.0));
    parts.shipPort(null, "pylon_1", "Missile", 2, missile);
    parts.shipPort(null, "pylon_2", "Missile", 2, missile);
    parts.shipPort(null, "bay", "Bomb", 5, parts.item("Bomb", "Bomb", 5));

    LoadoutDamageDto damage = calculate().values().damage();

    assertThat(damage.missiles().state()).isEqualTo(SumState.PARTIAL);
    assertThat(damage.missiles().value().total()).isEqualTo(240.0);
    assertThat(damage.missiles().missing()).extracting(SlotPartDto::slot).containsExactly("bay");
    assertThat(damage.alpha().value().total()).isEqualTo(24.0);
  }

  @Test
  void twoPowerPlantsWithDifferentUnits_giveTwoSums() {
    powerPlant("plant_1", 3.0, ResourceFlowUnit.POWER_SEGMENT);
    powerPlant("plant_2", 4.0, ResourceFlowUnit.POWER_SEGMENT);
    powerPlant("plant_3", 90.0, ResourceFlowUnit.SRU_PER_SECOND);

    LoadoutFlowsDto power = calculate().values().resources().power();

    assertThat(power.generated().state()).isEqualTo(SumState.COMPLETE);
    assertThat(power.generated().value())
        .isEqualTo(
            Map.of(ResourceFlowUnit.POWER_SEGMENT, 7.0, ResourceFlowUnit.SRU_PER_SECOND, 90.0));
  }

  @Test
  void aFixedPart_countsLikeAnyOther_andAPowerPlantWithoutOutputIsNamed() {
    values.fact(parts.cooler, GameItemFact.POWER_CONSUMPTION_SEGMENTS, 2.0);
    values.fact(parts.shield, GameItemFact.POWER_CONSUMPTION_SEGMENTS, 3.0);
    values.fact(parts.shield, GameItemFact.COOLANT_CONSUMPTION, 1.5);
    values.coolant(parts.cooler, 12.0);
    parts.shipPort(null, "plant", "PowerPlant", 1, parts.item("Silent plant", "PowerPlant", 1));

    LoadoutResourcesDto resources = calculate().values().resources();

    assertThat(resources.power().drawn().value())
        .isEqualTo(Map.of(ResourceFlowUnit.POWER_SEGMENT, 5.0));
    assertThat(resources.cooling().generated().value())
        .isEqualTo(Map.of(ResourceFlowUnit.SRU_PER_SECOND, 12.0));
    assertThat(resources.cooling().drawn().value())
        .isEqualTo(Map.of(ResourceFlowUnit.SRU_PER_SECOND, 1.5));
    assertThat(resources.power().generated().state()).isEqualTo(SumState.UNAVAILABLE);
    assertThat(resources.power().generated().missing())
        .extracting(SlotPartDto::slot)
        .containsExactly("plant");
  }

  @Test
  void aFactoryPartTheCatalogueDoesNotKnow_leavesTheSumsOpen() {
    UUID port = parts.shipPort(null, "aux_shield", "Shield", 1, null);
    jdbc.update(
        "UPDATE ship_type_loadout_port SET item_guid = ? WHERE id = ?", UUID.randomUUID(), port);

    LoadoutValuesDto answer = calculate().values();

    assertThat(answer.defence().shieldCapacity().state()).isEqualTo(SumState.PARTIAL);
    assertThat(answer.defence().shieldCapacity().value()).isEqualTo(1000.0);
    assertThat(answer.defence().shieldCapacity().missing())
        .containsExactly(new SlotPartDto("aux_shield", null));
    assertThat(answer.resources().power().drawn().missing())
        .containsExactly(new SlotPartDto("aux_shield", null));
  }

  @Test
  void aFactoryPartThatIsNoItem_countsWithWhatTheCatalogueStates() {
    parts.factoryPart(
        "aux_shield",
        List.of("Shield"),
        "Shield",
        """
        {"stats": {"SHIELD_MAX_HEALTH": 500.0},
         "facts": {"POWER_CONSUMPTION_SEGMENTS": 2.0}, "fireModes": []}
        """);
    parts.factoryPart(
        "controller",
        List.of("FlightController"),
        "FlightController",
        "{\"stats\": {}, \"facts\": {}, \"fireModes\": [], \"flight\": {\"scmSpeed\": 212.0}}");
    parts.cargoPurpose(
        parts.factoryPart(
            "hold",
            List.of("Cargo"),
            "CargoGrid",
            """
            {"stats": {}, "facts": {}, "fireModes": [],
             "cargoGrid": {"capacityScu": 24.0, "miningOnly": false}}
            """),
        CargoPurpose.FREIGHT);
    parts.factoryPart("door", List.of("Door"), "Door", NO_VALUES);
    parts.factoryPart("crate", List.of("Cargo"), "Cargo", NO_VALUES);

    LoadoutValuesDto answer = calculate().values();

    assertThat(answer.defence().shieldCapacity())
        .isEqualTo(new LoadoutSumDto<>(SumState.COMPLETE, 1500.0, List.of(), List.of()));
    assertThat(answer.resources().power().drawn())
        .isEqualTo(
            new LoadoutSumDto<>(
                SumState.COMPLETE,
                Map.of(ResourceFlowUnit.POWER_SEGMENT, 2.0),
                List.of(),
                List.of()));
    assertThat(answer.resources().cargo())
        .isEqualTo(new LoadoutSumDto<>(SumState.COMPLETE, 24.0, List.of(), List.of()));
    assertThat(answer.toString()).contains("212.0");
  }

  @Test
  void aPartTheExportMountsWithoutDefiningIt_drawsNothing_whichIsAnAssumption() {
    values.fact(parts.shield, GameItemFact.POWER_CONSUMPTION_SEGMENTS, 3.0);
    parts.factoryPart("screen", List.of("Display"), null, NO_VALUES);

    LoadoutResourcesDto resources = calculate().values().resources();

    assertThat(resources.power().drawn())
        .isEqualTo(
            new LoadoutSumDto<>(
                SumState.COMPLETE,
                Map.of(ResourceFlowUnit.POWER_SEGMENT, 3.0),
                List.of(ValueAssumption.UNDEFINED_PART_DRAWS_NOTHING),
                List.of()));
    assertThat(resources.cooling().drawn())
        .isEqualTo(
            new LoadoutSumDto<>(
                SumState.COMPLETE,
                null,
                List.of(ValueAssumption.UNDEFINED_PART_DRAWS_NOTHING),
                List.of()));
  }

  @Test
  void aPartKnownToDrawAnUnstatedAmount_andOneTheExportCouldNotResolve_leaveTheSumOpen() {
    values.fact(parts.shield, GameItemFact.POWER_CONSUMPTION_SEGMENTS, 3.0);
    values.unstatedDraw(parts.cooler, true, false);
    parts.factoryPart(
        "emp",
        List.of("EMP"),
        "EMP",
        """
        {"stats": {}, "facts": {}, "fireModes": [],
         "unstatedDraw": {"power": false, "coolant": true}}
        """);

    LoadoutResourcesDto resources = calculate().values().resources();

    assertThat(resources.power().drawn().state()).isEqualTo(SumState.PARTIAL);
    assertThat(resources.power().drawn().missing())
        .extracting(SlotPartDto::part)
        .extracting(LoadoutPartDto::itemId)
        .containsExactly(parts.cooler);
    assertThat(resources.cooling().drawn().state()).isEqualTo(SumState.UNAVAILABLE);
    assertThat(resources.cooling().drawn().missing()).containsExactly(new SlotPartDto("emp", null));

    parts.unresolvedPart(parts.shipPort(null, "ghost", "Misc", 1, null));

    assertThat(calculate().values().resources().power().drawn().missing())
        .extracting(SlotPartDto::slot)
        .contains("ghost")
        .doesNotHaveDuplicates();
  }

  @Test
  void aGridTheExportDoesNotDefine_isNamed_andAPartThatIsNoGridIsNot() {
    grid("bay", 24.0, false, CargoPurpose.FREIGHT);
    parts.factoryPart("crate", List.of("Cargo"), "Cargo", NO_VALUES);
    parts.factoryPart("hold", List.of("Cargo"), null, NO_VALUES);

    assertThat(calculate().values().resources().cargo())
        .isEqualTo(
            new LoadoutSumDto<>(
                SumState.PARTIAL, 24.0, List.of(), List.of(new SlotPartDto("hold", null))));
  }

  @Test
  void onlyTheFreightHoldCounts_andAGridOfUnstatedUseIsNamed() {
    grid("bay", 24.0, false, CargoPurpose.FREIGHT);
    grid("workbench", 2.0, false, CargoPurpose.CRAFTING);
    grid("ore_pod", 32.0, false, CargoPurpose.MINING);
    grid("old_ore_pod", 32.0, true, null);

    assertThat(calculate().values().resources().cargo())
        .isEqualTo(new LoadoutSumDto<>(SumState.COMPLETE, 24.0, List.of(), List.of()));

    grid("side_bay", 8.0, false, null);

    LoadoutSumDto<Double> cargo = calculate().values().resources().cargo();
    assertThat(cargo.state()).isEqualTo(SumState.PARTIAL);
    assertThat(cargo.value()).isEqualTo(24.0);
    assertThat(cargo.missing()).extracting(SlotPartDto::slot).containsExactly("side_bay");
  }

  @Test
  void aCraftedShipWeaponsFireRate_marksItsDpsAndTheSumAsEstimated_notTheAlpha() {
    recipe(parts.otherGun, BlueprintStatProperty.WEAPON_FIRE_RATE);

    LoadoutDamageDto damage =
        calculate(crafted(NOSE_GUN, parts.otherGun, FULL_QUALITY)).values().damage();

    LoadoutWeaponDto counted = weapon(damage, NOSE_GUN);
    assertThat(counted.fireRate()).isCloseTo(360.0, within(1e-3));
    assertThat(counted.nominalDps().total()).isCloseTo(180.0, within(1e-3));
    assertThat(counted.fireRateAssumptions())
        .containsExactly(ValueAssumption.SHIP_WEAPON_FIRE_RATE);
    assertThat(counted.nominalDpsAssumptions())
        .containsExactly(ValueAssumption.SHIP_WEAPON_FIRE_RATE);
    assertThat(damage.nominalDps().assumptions())
        .containsExactly(ValueAssumption.SHIP_WEAPON_FIRE_RATE);
    assertThat(damage.alpha().assumptions()).isEmpty();
    assertThat(weapon(damage, WING).fireRateAssumptions()).isEmpty();
  }

  @Test
  void aCraftedShield_countsAtItsQualities() {
    recipe(parts.otherShield, BlueprintStatProperty.SHIELD_MAX_HEALTH);

    LoadoutDefenceDto defence =
        calculate(crafted(SHIELD, parts.otherShield, FULL_QUALITY)).values().defence();

    assertThat(defence.shieldCapacity().value()).isCloseTo(6000.0, within(1e-2));
    assertThat(defence.shieldCapacity().assumptions()).isEmpty();
    assertThat(defence.shields().getFirst().capacity()).isEqualTo(defence.shieldCapacity().value());
  }

  @Test
  void aQualityWhosePositionIsGone_doesNotCount() {
    recipe(parts.otherShield, BlueprintStatProperty.SHIELD_MAX_HEALTH);
    SlotEntryRequest gone =
        new SlotEntryRequest(
            SHIELD,
            parts.otherShield,
            Acquisition.CRAFTED,
            null,
            List.of(RecipeFixtures.quality(4, FULL_QUALITY)));

    assertThat(calculate(gone).values().defence().shieldCapacity().value())
        .isCloseTo(5500.0, within(1e-2));
  }

  @Test
  void aShieldGenerator_showsItsRanges_asEstimated() {
    values.fact(parts.shield, GameItemFact.SHIELD_MAX_REGEN, 40.0);
    values.fact(parts.shield, GameItemFact.SHIELD_ABSORPTION_PHYSICAL_MAX, 0.45);
    values.fact(parts.shield, GameItemFact.SHIELD_DECAY_RATIO, 0.9);

    List<LoadoutFactDto> facts = calculate().values().defence().shields().getFirst().facts();

    assertThat(facts)
        .extracting(LoadoutFactDto::fact)
        .containsExactly(
            GameItemFact.SHIELD_MAX_REGEN, GameItemFact.SHIELD_ABSORPTION_PHYSICAL_MAX);
    assertThat(facts)
        .extracting(LoadoutFactDto::assumption)
        .containsExactly(null, ValueAssumption.SHIELD_DAMAGE_TYPES);
  }

  @Test
  void storedValues_areShownPerPart() {
    UUID armour = parts.item("Armour", "Armor", 1);
    values.stat(armour, BlueprintStatProperty.HEALTH_MAX_HEALTH, 700.0);
    parts.shipPort(null, "armour", "Armor", 1, armour);
    UUID blade = parts.item("Blade", "FlightController", 1);
    values.flight(blade, new FlightValues(210.0, 1100.0, 500.0, 300.0, 60.0, 180.0, 50.0));
    parts.shipPort(null, "blade", "FlightController", 1, blade);
    UUID drive = parts.item("Drive", "QuantumDrive", 1);
    values.stat(drive, BlueprintStatProperty.QUANTUM_SPEED, 2.0e8);
    values.fact(drive, GameItemFact.QUANTUM_SPOOL_UP_TIME, 5.0);
    parts.shipPort(null, "drive", "QuantumDrive", 1, drive);
    values.signature(parts.shield, 300.0, 20.0);
    parts.type.setHealth(12_000.0);

    LoadoutValuesDto answer = calculate().values();

    assertThat(answer.defence().hullHealth()).isEqualTo(12_000.0);
    assertThat(answer.defence().armour())
        .singleElement()
        .satisfies(mounted -> assertThat(mounted.health()).isEqualTo(700.0));
    assertThat(answer.travel().flight())
        .singleElement()
        .satisfies(flight -> {
          assertThat(flight.scmSpeed()).isEqualTo(210.0);
          assertThat(flight.navSpeed()).isEqualTo(1100.0);
          assertThat(flight.pitch()).isEqualTo(60.0);
          assertThat(flight.roll()).isEqualTo(180.0);
          assertThat(flight.yaw()).isEqualTo(50.0);
        });
    assertThat(answer.travel().quantumDrives())
        .singleElement()
        .satisfies(quantum -> {
          assertThat(quantum.speed()).isEqualTo(2.0e8);
          assertThat(quantum.spoolUpTime()).isEqualTo(5.0);
          assertThat(quantum.cooldownTime()).isNull();
        });
    assertThat(answer.travel().signatures())
        .extracting(signature -> signature.part().slot(), LoadoutSignatureDto::signature)
        .containsExactly(tuple(SHIELD, new SignatureValues(300.0, 20.0, null, null)));
  }

  @Test
  void aValueNoRuleIsEvidencedFor_hasNoField() {
    assertThat(fields(LoadoutValuesDto.class))
        .containsExactly("damage", "defence", "resources", "travel");
    assertThat(fields(LoadoutDamageDto.class))
        .containsExactly("alpha", "nominalDps", "beamDps", "missiles", "weapons", "groups");
    assertThat(fields(LoadoutDefenceDto.class))
        .containsExactly("shieldCapacity", "shields", "armour", "hullHealth");
    assertThat(fields(LoadoutResourcesDto.class))
        .containsExactly("power", "cooling", "powerPools", "cargo");
    assertThat(fields(LoadoutFlowsDto.class)).containsExactly("generated", "drawn");
    assertThat(fields(LoadoutTravelDto.class))
        .containsExactly("flight", "quantumDrives", "signatures");
    assertThat(fields(LoadoutQuantumDriveDto.class))
        .containsExactly("part", "speed", "spoolUpTime", "cooldownTime");
  }

  @Test
  void theQueries_doNotGrowWithTheParts() throws Exception {
    calculate();
    long few = queries();
    assertThat(few)
        .as("queries for the reference ship")
        .isPositive()
        .isLessThanOrEqualTo(MAX_REFERENCE_STATEMENTS);
    for (int port = 0; port < 12; port++) {
      UUID gun = parts.item("Gun " + port, "WeaponGun", 2);
      values.gun(gun, 1.0, 1.0, 60.0);
      parts.shipPort(null, "extra_" + port, "WeaponGun", 2, gun);
    }

    assertThat(queries()).isEqualTo(few);
  }

  @Test
  void everyCalculation_isTimedByItsOutcome() {
    long succeeded = timed(LoadoutCalculationOutcome.SUCCEEDED);
    long refused = timed(LoadoutCalculationOutcome.REFUSED);
    long failed = timed(LoadoutCalculationOutcome.FAILED);

    calculate();
    assertThatThrownBy(() ->
            service.calculate(
                member.getId(),
                UUID.randomUUID(),
                new LoadoutCalculationRequest(List.of(), List.of())))
        .isInstanceOf(NotFoundException.class);

    assertThat(timed(LoadoutCalculationOutcome.SUCCEEDED)).isEqualTo(succeeded + 1);
    assertThat(timed(LoadoutCalculationOutcome.REFUSED)).isEqualTo(refused + 1);
    assertThat(timed(LoadoutCalculationOutcome.FAILED)).isEqualTo(failed);
  }

  private long timed(@NotNull LoadoutCalculationOutcome outcome) {
    return meters
        .get(LoadoutMetricNames.CALCULATION)
        .tag("outcome", outcome.label())
        .timer()
        .count();
  }

  private long queries() throws Exception {
    entityManager.flush();
    entityManager.clear();
    return StatementCounter.preparedBy(this::calculate);
  }

  private @NotNull LoadoutCalculationDto calculate(SlotEntryRequest... entries) {
    return calculate(List.of(), entries);
  }

  private @NotNull LoadoutCalculationDto calculate(
      @NotNull List<SlotAssignmentDto> assignments, SlotEntryRequest... entries) {
    return service.calculate(
        member.getId(),
        ship.getId(),
        new LoadoutCalculationRequest(Arrays.asList(entries), assignments));
  }

  private static double total(@NotNull LoadoutSumDto<NominalProjectile.Channels> sum) {
    return Objects.requireNonNull(sum.value()).total();
  }

  private static @NotNull LoadoutWeaponDto weapon(
      @NotNull LoadoutDamageDto damage, @NotNull String slot) {
    return damage.weapons().stream()
        .filter(weapon -> slot.equals(weapon.part().slot()))
        .findFirst()
        .orElseThrow();
  }

  private static @NotNull List<String> fields(@NotNull Class<? extends Record> type) {
    return Arrays.stream(type.getRecordComponents()).map(RecordComponent::getName).toList();
  }

  private @NotNull UUID gunWithoutModes() {
    return parts.item("Silent gun", "WeaponGun", 2);
  }

  private void powerPlant(@NotNull String port, double power, @NotNull ResourceFlowUnit unit) {
    UUID plant = parts.item(port, "PowerPlant", 1);
    values.power(plant, power, unit);
    parts.shipPort(null, port, "PowerPlant", 1, plant);
  }

  private void grid(
      @NotNull String port,
      double scu,
      @Nullable Boolean miningOnly,
      @Nullable CargoPurpose purpose) {
    UUID grid = parts.item(port, "CargoGrid", 1);
    values.grid(grid, scu, miningOnly);
    UUID stored = parts.shipPort(null, port, "CargoGrid", 1, grid);
    if (purpose != null) {
      parts.cargoPurpose(stored, purpose);
    }
  }

  private @NotNull Blueprint recipe(@NotNull UUID item, @NotNull BlueprintStatProperty property) {
    return new RecipeFixtures(context).recipe(item, 1, null, property.getPropertyKey());
  }

  private static @NotNull SlotEntryRequest crafted(
      @NotNull String slot, @NotNull UUID item, int quality) {
    return new SlotEntryRequest(
        slot, item, Acquisition.CRAFTED, null, List.of(RecipeFixtures.quality(0, quality)));
  }
}

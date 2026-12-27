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

package de.greluc.krt.profit.basetool.frontend.loadout.web;

import static de.greluc.krt.profit.basetool.frontend.loadout.web.LoadoutPageFixtures.GUN;
import static de.greluc.krt.profit.basetool.frontend.loadout.web.LoadoutPageFixtures.PDC;
import static de.greluc.krt.profit.basetool.frontend.loadout.web.LoadoutPageFixtures.RACK;
import static de.greluc.krt.profit.basetool.frontend.loadout.web.LoadoutPageFixtures.SHIP;
import static de.greluc.krt.profit.basetool.frontend.loadout.web.LoadoutPageFixtures.messages;
import static de.greluc.krt.profit.basetool.frontend.loadout.web.LoadoutPageFixtures.values;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import de.greluc.krt.profit.basetool.frontend.loadout.model.Channels;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutCalculationDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutDamageDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutFlightDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutSumDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutTravelDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutValueKind;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutValuesDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutWeaponGroupDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.RowValue;
import de.greluc.krt.profit.basetool.frontend.loadout.model.SlotPartDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.SumState;
import de.greluc.krt.profit.basetool.frontend.loadout.model.ValueAssumption;
import de.greluc.krt.profit.basetool.frontend.loadout.model.ValueDifference;
import de.greluc.krt.profit.basetool.frontend.loadout.model.ValueGroup;
import de.greluc.krt.profit.basetool.frontend.loadout.model.ValueLine;
import de.greluc.krt.profit.basetool.frontend.loadout.model.ValuesView;
import de.greluc.krt.profit.basetool.frontend.loadout.model.WeaponGroupValues;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * What the values panel and the rows say of the calculator's answer (REQ-LCALC-001, -004, -006,
 * -008).
 */
class ValuePanelTest {

  private static final Map<String, String> NAMES = Map.of("nose", "Nase", "turret", "Turm oben");

  private final Quantities quantities = new Quantities(messages());

  @Test
  void aSum_isWrittenInThePagesLanguage_andStatesWhatItRestsOn() {
    List<ValueGroup> groups = view(values("nose"), null, Locale.GERMAN).groups();

    assertThat(groups).extracting(ValueGroup::key).containsExactly("damage", "defence", "power");
    ValueLine dps = groups.getFirst().lines().get(1);
    assertThat(dps.text()).isEqualTo("1.234");
    assertThat(dps.estimated()).isTrue();
    assertThat(dps.types()).containsExactly("Physisch");
    assertThat(groups.getFirst().assumptions()).containsExactly(ValueAssumption.SEQUENCE_TIMING);
  }

  @Test
  void theFlightLimits_eachStandAtTheirOwnName() {
    LoadoutValuesDto still = values("nose");
    LoadoutFlightDto flight =
        new LoadoutFlightDto(new SlotPartDto("controller", GUN), 1.0, 2.0, 3.0, 4.0, 5.0, 6.0, 7.0);
    LoadoutValuesDto flying =
        new LoadoutValuesDto(
            still.damage(),
            still.defence(),
            still.resources(),
            new LoadoutTravelDto(List.of(flight), List.of(), List.of()));

    assertThat(lines(view(flying, null, Locale.GERMAN)))
        .extracting(ValueLine::labelKey, ValueLine::text)
        .contains(
            tuple("loadout.value.scmSpeed", "1 m/s"),
            tuple("loadout.value.navSpeed", "2 m/s"),
            tuple("loadout.value.boostForward", "3 m/s"),
            tuple("loadout.value.boostBackward", "4 m/s"),
            tuple("loadout.value.pitch", "5 \u00b0/s"),
            tuple("loadout.value.yaw", "6 \u00b0/s"),
            tuple("loadout.value.roll", "7 \u00b0/s"));
  }

  @Test
  void anIncompleteSum_namesThePartsWithoutAValue() {
    ValueLine drawn =
        view(values("nose"), null, Locale.ENGLISH).groups().getLast().lines().getFirst();

    assertThat(drawn.text()).isEqualTo("12 segments");
    assertThat(drawn.missing()).containsExactly("MSD-322 Rack");
  }

  @Test
  void anUnknownValue_isListedWithoutANumber_andCannotBeReported() {
    ValuesView view = view(values("nose"), null, Locale.GERMAN);
    ValueLine hull = view.groups().get(1).lines().getFirst();

    assertThat(hull.labelKey()).isEqualTo("loadout.value.hullHealth");
    assertThat(hull.text()).isNull();
    assertThat(view.reportable())
        .extracting(ValueLine::kind)
        .containsExactly(
            LoadoutValueKind.ALPHA, LoadoutValueKind.NOMINAL_DPS, LoadoutValueKind.POWER_DRAWN);
  }

  @Test
  void aLoadoutComparedWithItself_showsNoDifference() {
    assertThat(lines(view(values("nose"), values("nose"), Locale.GERMAN)))
        .extracting(ValueLine::difference)
        .containsOnlyNulls();
  }

  @Test
  void aDifference_carriesItsSign_andIsEstimatedWithEitherSide() {
    LoadoutValuesDto weaker = withDamage(damage(440.4), estimated(1334.5));

    List<ValueLine> lines = view(values("nose"), weaker, Locale.GERMAN).groups().getFirst().lines();

    assertThat(lines)
        .extracting(ValueLine::difference)
        .containsExactly(
            new ValueDifference("+100", false), new ValueDifference("\u2212100", true));
    assertThat(view(weaker, values("nose"), Locale.GERMAN).groups().getFirst().lines())
        .extracting(ValueLine::difference)
        .containsExactly(
            new ValueDifference("\u2212100", false), new ValueDifference("+100", true));
    LoadoutValuesDto stated = withDamage(damage(440.4), damage(1334.5));
    assertThat(view(stated, values("nose"), Locale.GERMAN).groups().getFirst().lines())
        .extracting(ValueLine::difference)
        .containsExactly(
            new ValueDifference("\u2212100", false), new ValueDifference("+100", true));
  }

  @Test
  void anIncompleteSum_showsNoDifference_onEitherSide() {
    LoadoutSumDto<Channels> partial =
        new LoadoutSumDto<>(
            SumState.PARTIAL, channels(1.0), List.of(), List.of(new SlotPartDto("rack", RACK)));
    LoadoutValuesDto incomplete = withDamage(partial, partial);

    assertThat(lines(view(values("nose"), incomplete, Locale.GERMAN)))
        .extracting(ValueLine::difference)
        .containsOnlyNulls();
    assertThat(lines(view(incomplete, values("nose"), Locale.GERMAN)))
        .extracting(ValueLine::difference)
        .containsOnlyNulls();
  }

  @Test
  void weaponsOfSeveralGunners_standPerGunner_namedByTheirMount() {
    LoadoutValuesDto manned =
        withDamage(
            damage(300.0),
            damage(600.0),
            group(null, false, 100.0),
            group("turret", false, 200.0),
            group("pdc", true, 50.0));

    List<WeaponGroupValues> groups = view(manned, null, Locale.GERMAN).weaponGroups();

    assertThat(groups)
        .extracting(WeaponGroupValues::name)
        .containsExactly("Pilot", "Turm oben", "Punktverteidigung: PDC");
    assertThat(groups.get(1).lines())
        .extracting(ValueLine::labelKey, ValueLine::text)
        .containsExactly(tuple("loadout.value.alpha", "200"));
  }

  @Test
  void whereThePilotFiresEverything_noGroupRepeatsTheSum() {
    assertThat(view(values("nose"), null, Locale.GERMAN).weaponGroups()).isEmpty();
  }

  @Test
  void aDisputedValue_isMarked_andTheOthersAreNot() {
    LoadoutCalculationDto calculated =
        calculation(values("nose"), Set.of(LoadoutValueKind.NOMINAL_DPS));

    ValuesView view = panel().of(calculated, null, NAMES, Locale.GERMAN);

    assertThat(view).isNotNull();
    assertThat(lines(view).stream().filter(ValueLine::disputed))
        .extracting(ValueLine::kind)
        .containsExactly(LoadoutValueKind.NOMINAL_DPS);
  }

  @Test
  void theSlotsAFactoryPartStandsInFor_areNamed() {
    LoadoutCalculationDto calculated =
        new LoadoutCalculationDto(
            SHIP,
            SHIP,
            "4.8.0",
            2,
            false,
            List.of(new SlotPartDto("turret", GUN), new SlotPartDto("empty", null)),
            List.of(new SlotPartDto("nose", GUN)),
            Set.of(),
            values("nose"));

    ValuesView view = panel().of(calculated, null, NAMES, Locale.GERMAN);

    assertThat(view).isNotNull();
    assertThat(view.standIns()).containsExactly("Turm oben");
    assertThat(view.withoutBlueprint()).containsExactly("Attrition-3 Repeater");
    assertThat(view.inBrief())
        .extracting(ValueLine::kind)
        .containsExactly(LoadoutValueKind.NOMINAL_DPS);
  }

  @Test
  void aWeaponsRow_showsAlphaAndDps_andMarksAnAssumedRate() {
    assertThat(new RowValues(quantities).bySlot(values("nose"), Locale.GERMAN).get("nose"))
        .containsExactly(
            new RowValue("loadout.value.alpha", "540", 540.4, false),
            new RowValue("loadout.value.dps", "1.234", 1234.5, true));
  }

  @Test
  void withoutAnAnswer_noRowHasAValue() {
    assertThat(new RowValues(quantities).bySlot(null, Locale.GERMAN)).isEmpty();
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "loadout.values.power",
        "loadout.values.cooling",
        "loadout.value.shieldCapacity",
        "loadout.value.cargo"
      })
  void whatIsAddedUpOverTheParts_readsAsInstalled(String key) {
    assertThat(messages().getMessage(key, null, Locale.GERMAN)).containsIgnoringCase("installiert");
    assertThat(messages().getMessage(key, null, Locale.ENGLISH)).containsIgnoringCase("installed");
  }

  @ParameterizedTest
  @EnumSource(ValueAssumption.class)
  void everyAssumption_hasASentenceInBothLanguages(ValueAssumption assumption) {
    String key = "loadout.assumption." + assumption.name();

    assertThat(messages().getMessage(key, null, Locale.GERMAN)).endsWith(".");
    assertThat(messages().getMessage(key, null, Locale.ENGLISH))
        .endsWith(".")
        .isNotEqualTo(messages().getMessage(key, null, Locale.GERMAN));
  }

  @ParameterizedTest
  @EnumSource(LoadoutValueKind.class)
  void everyReportableValue_hasANameInBothLanguages(LoadoutValueKind kind) {
    String key = "loadout.reportable." + kind.name();

    assertThat(messages().getMessage(key, null, Locale.GERMAN)).isNotBlank();
    assertThat(messages().getMessage(key, null, Locale.ENGLISH)).isNotBlank();
  }

  private ValuePanel panel() {
    DamageTypes damageTypes = new DamageTypes(messages());
    return new ValuePanel(
        quantities, damageTypes, new PartDetails(quantities, damageTypes, messages()), messages());
  }

  private ValuesView view(
      LoadoutValuesDto values, @Nullable LoadoutValuesDto basis, Locale locale) {
    return Objects.requireNonNull(panel().of(calculation(values, Set.of()), basis, NAMES, locale));
  }

  private static List<ValueLine> lines(ValuesView view) {
    return view.groups().stream().flatMap(group -> group.lines().stream()).toList();
  }

  private static LoadoutCalculationDto calculation(
      LoadoutValuesDto values, Set<LoadoutValueKind> disputed) {
    return new LoadoutCalculationDto(
        SHIP, SHIP, "4.8.0", 2, false, List.of(), List.of(), disputed, values);
  }

  private static LoadoutValuesDto withDamage(
      LoadoutSumDto<Channels> alpha, LoadoutSumDto<Channels> dps, LoadoutWeaponGroupDto... groups) {
    LoadoutValuesDto rest = values("nose");
    return new LoadoutValuesDto(
        new LoadoutDamageDto(alpha, dps, null, null, List.of(), List.of(groups)),
        rest.defence(),
        rest.resources(),
        rest.travel());
  }

  private static LoadoutWeaponGroupDto group(
      @Nullable String mount, boolean pointDefence, double alpha) {
    return new LoadoutWeaponGroupDto(
        mount == null ? null : new SlotPartDto(mount, PDC),
        pointDefence,
        damage(alpha),
        null,
        null,
        List.of());
  }

  private static LoadoutSumDto<Channels> damage(double total) {
    return new LoadoutSumDto<>(SumState.COMPLETE, channels(total), List.of(), List.of());
  }

  private static LoadoutSumDto<Channels> estimated(double total) {
    return new LoadoutSumDto<>(
        SumState.COMPLETE, channels(total), List.of(ValueAssumption.SEQUENCE_TIMING), List.of());
  }

  private static Channels channels(double total) {
    return new Channels(Map.of("physical", total), total);
  }
}

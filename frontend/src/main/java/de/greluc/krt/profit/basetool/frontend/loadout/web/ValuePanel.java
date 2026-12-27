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

import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutCalculationDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutLine;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutPartDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutValueKind;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutValuesDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutWeaponGroupDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.SharedCalculationDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.ShipKeyValuesDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.SlotPartDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.ValueDifference;
import de.greluc.krt.profit.basetool.frontend.loadout.model.ValueGroup;
import de.greluc.krt.profit.basetool.frontend.loadout.model.ValueLine;
import de.greluc.krt.profit.basetool.frontend.loadout.model.ValuesView;
import de.greluc.krt.profit.basetool.frontend.loadout.model.WeaponGroupValues;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.context.MessageSource;
import org.springframework.stereotype.Component;

/**
 * Writes the calculator's answer as the values panel. A sum with a part that states no value names
 * that part (REQ-LCALC-004); a difference stands only between two complete values (REQ-LCALC-008).
 */
@Component
@RequiredArgsConstructor
class ValuePanel {

  private static final String LABEL = "loadout.value.";
  private static final String SEPARATOR = " + ";
  private static final char MINUS = '−';

  private final Quantities quantities;
  private final DamageTypes damageTypes;
  private final PartDetails partDetails;
  private final MessageSource messages;

  /**
   * Writes the values of an own loadout.
   *
   * @param calculated the calculator's answer
   * @param basis the values it is compared with, or {@code null} for no comparison
   * @param names the names of the slots by path
   * @param locale the page's language
   * @return the panel, or {@code null} without values
   */
  @Nullable
  ValuesView of(
      @NotNull LoadoutCalculationDto calculated,
      @Nullable LoadoutValuesDto basis,
      @NotNull Map<String, String> names,
      @NotNull Locale locale) {
    LoadoutValuesDto values = calculated.values();
    if (values == null) {
      return null;
    }
    Writing writing = new Writing(calculated.disputed(), names, locale);
    return new ValuesView(
        groups(values, basis, writing),
        weaponGroups(values, basis, writing),
        partDetails.of(values, locale),
        partDetails.powerPools(values.resources().powerPools(), locale),
        calculated.standIns().stream()
            .filter(slot -> slot.part() != null)
            .map(slot -> slotName(slot, writing))
            .toList(),
        partNames(calculated.withoutBlueprint(), locale),
        calculated.buildVersion(),
        calculated.formulaVersion());
  }

  /**
   * Writes the values of a loadout its reader cannot edit.
   *
   * @param calculated the calculator's answer
   * @param basis the values it is compared with, or {@code null} for no comparison
   * @param names the names of the slots by path
   * @param locale the page's language
   * @return the panel
   */
  @NotNull
  ValuesView of(
      @NotNull SharedCalculationDto calculated,
      @Nullable LoadoutValuesDto basis,
      @NotNull Map<String, String> names,
      @NotNull Locale locale) {
    Writing writing = new Writing(calculated.disputed(), names, locale);
    return new ValuesView(
        groups(calculated.values(), basis, writing),
        weaponGroups(calculated.values(), basis, writing),
        partDetails.of(calculated.values(), locale),
        partDetails.powerPools(calculated.values().resources().powerPools(), locale),
        List.of(),
        List.of(),
        calculated.buildVersion(),
        calculated.formulaVersion());
  }

  /**
   * Writes the lines about the loadouts of some ships.
   *
   * @param ships the values of the ships
   * @param locale the page's language
   * @return the lines in the same order
   */
  @NotNull
  List<LoadoutLine> shipLines(@NotNull List<ShipKeyValuesDto> ships, @NotNull Locale locale) {
    Writing writing = new Writing(Set.of(), Map.of(), locale);
    return ships.stream()
        .map(ship ->
            new LoadoutLine(
                ship.shipId(),
                ship.standard(),
                ship.stale(),
                lines(StatedValues.of(ship.values()), List.of(), writing)))
        .toList();
  }

  /**
   * What every line is written by.
   *
   * @param disputed the disputed values
   * @param names the names of the slots by path
   * @param locale the page's language
   */
  private record Writing(
      @NotNull Set<LoadoutValueKind> disputed,
      @NotNull Map<String, String> names,
      @NotNull Locale locale) {}

  private @NotNull List<ValueGroup> groups(
      @NotNull LoadoutValuesDto values,
      @Nullable LoadoutValuesDto basis,
      @NotNull Writing writing) {
    Map<String, List<StatedValue>> compared = basis == null ? Map.of() : StatedValues.of(basis);
    return StatedValues.of(values).entrySet().stream()
        .filter(group -> !group.getValue().isEmpty())
        .map(group ->
            new ValueGroup(
                group.getKey(),
                lines(group.getValue(), compared.getOrDefault(group.getKey(), List.of()), writing)))
        .toList();
  }

  /** One group alone repeats the ship's sums, so it is left out. */
  private @NotNull List<WeaponGroupValues> weaponGroups(
      @NotNull LoadoutValuesDto values,
      @Nullable LoadoutValuesDto basis,
      @NotNull Writing writing) {
    List<LoadoutWeaponGroupDto> groups = values.damage().groups();
    if (groups.size() < 2) {
      return List.of();
    }
    List<LoadoutWeaponGroupDto> compared = basis == null ? List.of() : basis.damage().groups();
    return groups.stream()
        .map(group ->
            new WeaponGroupValues(
                groupName(group, writing),
                lines(
                    StatedValues.ofGroup(group),
                    compared.stream()
                        .filter(other -> key(other).equals(key(group)))
                        .findFirst()
                        .map(StatedValues::ofGroup)
                        .orElse(List.of()),
                    writing)))
        .toList();
  }

  private @NotNull String groupName(
      @NotNull LoadoutWeaponGroupDto group, @NotNull Writing writing) {
    if (group.mount() == null) {
      return messages.getMessage("loadout.assignment.PILOT", null, writing.locale());
    }
    String mount = slotName(group.mount(), writing);
    return group.pointDefence()
        ? messages.getMessage("loadout.values.pointDefence", new Object[] {mount}, writing.locale())
        : mount;
  }

  private static @NotNull String key(@NotNull LoadoutWeaponGroupDto group) {
    return group.mount() == null ? "" : EquipmentChanges.key(group.mount().slot());
  }

  /** Values of one label pair up in their order, and only when both sides have as many. */
  private @NotNull List<ValueLine> lines(
      @NotNull List<StatedValue> values,
      @NotNull List<StatedValue> basis,
      @NotNull Writing writing) {
    Map<String, Long> now =
        values.stream().collect(Collectors.groupingBy(StatedValue::label, Collectors.counting()));
    Map<String, List<StatedValue>> then =
        basis.stream().collect(Collectors.groupingBy(StatedValue::label));
    then.values().removeIf(same -> now.getOrDefault(same.getFirst().label(), 0L) != same.size());
    Map<String, Iterator<StatedValue>> others = new HashMap<>();
    then.forEach((label, same) -> others.put(label, same.iterator()));
    return values.stream()
        .map(value -> {
          Iterator<StatedValue> other = others.get(value.label());
          return line(value, other == null ? null : other.next(), writing);
        })
        .toList();
  }

  private @NotNull ValueLine line(
      @NotNull StatedValue value, @Nullable StatedValue basis, @NotNull Writing writing) {
    Locale locale = writing.locale();
    return new ValueLine(
        LABEL + value.label(),
        value.amounts() == null ? null : amounts(value.amounts(), locale),
        types(value.channels(), locale),
        partNames(value.missing(), locale),
        value.assumptions(),
        basis == null ? null : difference(value, basis, locale),
        value.kind(),
        value.kind() != null && writing.disputed().contains(value.kind()));
  }

  private @Nullable ValueDifference difference(
      @NotNull StatedValue value, @NotNull StatedValue basis, @NotNull Locale locale) {
    Map<String, Double> now = value.amounts();
    Map<String, Double> then = basis.amounts();
    if (now == null || then == null || !value.complete() || !basis.complete()) {
      return null;
    }
    if (!now.keySet().equals(then.keySet())) {
      return null;
    }
    String text =
        new TreeMap<>(now)
            .entrySet().stream()
                .map(amount ->
                    signed(
                        amount.getValue() - then.getOrDefault(amount.getKey(), 0.0d),
                        amount.getKey(),
                        locale))
                .filter(difference -> !difference.isEmpty())
                .collect(Collectors.joining(", "));
    return text.isEmpty()
        ? null
        : new ValueDifference(
            text, !value.assumptions().isEmpty() || !basis.assumptions().isEmpty());
  }

  /** Writes a difference with its sign, and nothing for one that rounds to zero. */
  private @NotNull String signed(double difference, @NotNull String unit, @NotNull Locale locale) {
    double size = Math.abs(difference);
    if (quantities.plain(size, locale).equals(quantities.plain(0.0d, locale))) {
      return "";
    }
    return (difference < 0 ? MINUS : '+') + quantities.of(size, unit, locale);
  }

  private @NotNull String amounts(@NotNull Map<String, Double> amounts, @NotNull Locale locale) {
    return new TreeMap<>(amounts)
        .entrySet().stream()
            .map(amount -> quantities.of(amount.getValue(), amount.getKey(), locale))
            .collect(Collectors.joining(SEPARATOR));
  }

  /** Names the damage types; a single one needs no share, since it is the whole sum. */
  private @NotNull List<String> types(
      @NotNull Map<String, Double> channels, @NotNull Locale locale) {
    Map<String, Double> dealt = new TreeMap<>(channels);
    dealt.values().removeIf(amount -> amount == 0.0d);
    return dealt.entrySet().stream()
        .map(amount -> {
          String type = damageTypes.name(amount.getKey(), locale);
          return dealt.size() == 1
              ? type
              : type + " " + quantities.plain(amount.getValue(), locale);
        })
        .toList();
  }

  private @NotNull List<String> partNames(
      @NotNull List<SlotPartDto> parts, @NotNull Locale locale) {
    return parts.stream().map(part -> partName(part.part(), locale)).distinct().toList();
  }

  private @NotNull String slotName(@NotNull SlotPartDto slot, @NotNull Writing writing) {
    String name = writing.names().get(slot.slot());
    return name == null ? partName(slot.part(), writing.locale()) : name;
  }

  private @NotNull String partName(@Nullable LoadoutPartDto part, @NotNull Locale locale) {
    return part == null
        ? messages.getMessage("loadout.part.unknown", null, locale)
        : part.displayName(locale);
  }
}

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

import de.greluc.krt.profit.basetool.frontend.loadout.model.Channels;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutArmourDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutFlightDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutFlowsDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutPartDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutQuantumDriveDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutSumDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutValuesDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.SlotPartDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.ValueGroup;
import de.greluc.krt.profit.basetool.frontend.loadout.model.ValueLine;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.BiFunction;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.context.MessageSource;
import org.springframework.stereotype.Component;

/**
 * Writes the calculator's answer as the groups of the values panel. A sum nothing contributes to is
 * left out; one with a part that states no value names that part (REQ-LCALC-004).
 */
@Component
@RequiredArgsConstructor
class ValuePanel {

  private static final String LABEL = "loadout.value.";
  private static final String METER_PER_SECOND = "METER_PER_SECOND";
  private static final String DEGREE_PER_SECOND = "DEGREE_PER_SECOND";
  private static final String SECOND = "SECOND";
  private static final String CARGO = "SCU";

  private final Quantities quantities;
  private final MessageSource messages;

  /**
   * Groups the values.
   *
   * @param values the calculator's answer
   * @param locale the page's language
   * @return the groups that have a value
   */
  @NotNull
  @Unmodifiable
  List<ValueGroup> groups(@NotNull LoadoutValuesDto values, @NotNull Locale locale) {
    return List.of(
            new ValueGroup("damage", damage(values, locale)),
            new ValueGroup("defence", defence(values, locale)),
            new ValueGroup("power", flows(values.resources().power(), "power", locale)),
            new ValueGroup("cooling", flows(values.resources().cooling(), "cooling", locale)),
            new ValueGroup("travel", travel(values, locale)),
            new ValueGroup("cargo", cargo(values, locale)))
        .stream()
        .filter(group -> !group.lines().isEmpty())
        .toList();
  }

  private @NotNull List<ValueLine> damage(
      @NotNull LoadoutValuesDto values, @NotNull Locale locale) {
    List<ValueLine> lines = new ArrayList<>();
    addSum(lines, "alpha", values.damage().alpha(), this::total, locale);
    addSum(lines, "dps", values.damage().nominalDps(), this::total, locale);
    addSum(lines, "beamDps", values.damage().beamDps(), quantities::plain, locale);
    addSum(lines, "missiles", values.damage().missiles(), this::total, locale);
    return lines;
  }

  private @NotNull List<ValueLine> defence(
      @NotNull LoadoutValuesDto values, @NotNull Locale locale) {
    List<ValueLine> lines = new ArrayList<>();
    addSum(lines, "shieldCapacity", values.defence().shieldCapacity(), quantities::plain, locale);
    for (LoadoutArmourDto armour : values.defence().armour()) {
      add(lines, "armourHealth", armour.health(), quantities::plain, locale);
    }
    add(lines, "hullHealth", values.defence().hullHealth(), quantities::plain, locale);
    return lines;
  }

  private @NotNull List<ValueLine> flows(
      @NotNull LoadoutFlowsDto flows, @NotNull String resource, @NotNull Locale locale) {
    List<ValueLine> lines = new ArrayList<>();
    addSum(lines, resource + "Generated", flows.generated(), this::amounts, locale);
    addSum(lines, resource + "Drawn", flows.drawn(), this::amounts, locale);
    return lines;
  }

  private @NotNull List<ValueLine> travel(
      @NotNull LoadoutValuesDto values, @NotNull Locale locale) {
    List<ValueLine> lines = new ArrayList<>();
    for (LoadoutFlightDto flight : values.travel().flight()) {
      add(lines, "scmSpeed", flight.scmSpeed(), in(METER_PER_SECOND), locale);
      add(lines, "navSpeed", flight.navSpeed(), in(METER_PER_SECOND), locale);
      add(lines, "boostForward", flight.boostSpeedForward(), in(METER_PER_SECOND), locale);
      add(lines, "boostBackward", flight.boostSpeedBackward(), in(METER_PER_SECOND), locale);
      add(lines, "pitch", flight.pitch(), in(DEGREE_PER_SECOND), locale);
      add(lines, "yaw", flight.yaw(), in(DEGREE_PER_SECOND), locale);
      add(lines, "roll", flight.roll(), in(DEGREE_PER_SECOND), locale);
    }
    for (LoadoutQuantumDriveDto drive : values.travel().quantumDrives()) {
      add(lines, "quantumSpeed", drive.speed(), quantities::quantumSpeed, locale);
      add(lines, "spoolUpTime", drive.spoolUpTime(), in(SECOND), locale);
      add(lines, "cooldownTime", drive.cooldownTime(), in(SECOND), locale);
    }
    return lines;
  }

  private @NotNull List<ValueLine> cargo(@NotNull LoadoutValuesDto values, @NotNull Locale locale) {
    List<ValueLine> lines = new ArrayList<>();
    addSum(lines, "cargo", values.resources().cargo(), in(CARGO), locale);
    return lines;
  }

  private <V> void addSum(
      @NotNull List<ValueLine> lines,
      @NotNull String label,
      @Nullable LoadoutSumDto<V> sum,
      @NotNull BiFunction<V, Locale, String> writer,
      @NotNull Locale locale) {
    if (sum == null) {
      return;
    }
    lines.add(
        new ValueLine(
            LABEL + label,
            sum.value() == null ? null : writer.apply(sum.value(), locale),
            missing(sum.missing(), locale),
            sum.assumptions()));
  }

  private static void add(
      @NotNull List<ValueLine> lines,
      @NotNull String label,
      @Nullable Double value,
      @NotNull BiFunction<Double, Locale, String> writer,
      @NotNull Locale locale) {
    lines.add(
        new ValueLine(
            LABEL + label,
            value == null ? null : writer.apply(value, locale),
            List.of(),
            List.of()));
  }

  private @NotNull BiFunction<Double, Locale, String> in(@NotNull String unit) {
    return (value, locale) -> quantities.of(value, unit, locale);
  }

  private @NotNull String total(@NotNull Channels channels, @NotNull Locale locale) {
    return quantities.plain(channels.total(), locale);
  }

  private @NotNull String amounts(@NotNull Map<String, Double> amounts, @NotNull Locale locale) {
    return new TreeMap<>(amounts)
        .entrySet().stream()
            .map(amount -> quantities.of(amount.getValue(), amount.getKey(), locale))
            .collect(Collectors.joining(" + "));
  }

  private @NotNull List<String> missing(@NotNull List<SlotPartDto> parts, @NotNull Locale locale) {
    return parts.stream().map(part -> name(part.part(), locale)).distinct().toList();
  }

  private @NotNull String name(@Nullable LoadoutPartDto part, @NotNull Locale locale) {
    return part == null
        ? messages.getMessage("loadout.part.unknown", null, locale)
        : part.displayName(locale);
  }
}

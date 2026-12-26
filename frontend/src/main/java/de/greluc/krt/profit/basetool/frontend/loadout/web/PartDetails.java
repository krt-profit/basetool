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
import de.greluc.krt.profit.basetool.frontend.loadout.model.DamageByType;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutBeamDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutFactDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutPartDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutValuesDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutWeaponDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.PartValueLine;
import de.greluc.krt.profit.basetool.frontend.loadout.model.PartValues;
import de.greluc.krt.profit.basetool.frontend.loadout.model.PowerPool;
import de.greluc.krt.profit.basetool.frontend.loadout.model.ShipPowerPools;
import de.greluc.krt.profit.basetool.frontend.loadout.model.SignatureValues;
import de.greluc.krt.profit.basetool.frontend.loadout.model.SlotPartDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.ValueAssumption;
import de.greluc.krt.profit.basetool.frontend.loadout.model.WeaponBurst;
import de.greluc.krt.profit.basetool.frontend.loadout.model.WeaponCharge;
import de.greluc.krt.profit.basetool.frontend.loadout.model.WeaponFalloff;
import de.greluc.krt.profit.basetool.frontend.loadout.model.WeaponHeat;
import de.greluc.krt.profit.basetool.frontend.loadout.model.WeaponPenetration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.context.MessageSource;
import org.springframework.stereotype.Component;

/** Writes the stored values that stay with a part, and the power pools (REQ-LCALC-003). */
@Component
@RequiredArgsConstructor
class PartDetails {

  private static final String LABEL = "loadout.part.value.";
  private static final String POOL = "loadout.powerPool.";
  private static final String SECOND = "SECOND";
  private static final String METER = "METER";
  private static final String PERCENT = "PERCENT";
  private static final String FRACTION = "FRACTION";
  private static final String POWER_SEGMENT = "POWER_SEGMENT";

  /** Stands for the catalogue id of a part that is no item. */
  private static final String NO_ITEM = "none";

  private static final double PERCENT_PER_FRACTION = 100.0d;

  private final Quantities quantities;
  private final DamageTypes damageTypes;
  private final MessageSource messages;

  /**
   * Lists the parts with a value of their own, equal ones once with their number.
   *
   * @param values the calculator's answer
   * @param locale the page's language
   * @return the weapons, shields and armour, then the other parts with a signature
   */
  @NotNull
  @Unmodifiable
  List<PartValues> of(@NotNull LoadoutValuesDto values, @NotNull Locale locale) {
    Map<EqualParts, Integer> counts =
        written(values, locale).values().stream()
            .collect(
                Collectors.groupingBy(
                    lines -> new EqualParts(lines.item, lines.name, List.copyOf(lines.lines)),
                    LinkedHashMap::new,
                    Collectors.summingInt(lines -> 1)));
    Map<String, Integer> numbers = new HashMap<>();
    List<PartValues> parts = new ArrayList<>();
    counts.forEach((equal, count) ->
        parts.add(
            new PartValues(
                equal.item() + "-" + numbers.merge(equal.item(), 1, Integer::sum),
                equal.name(),
                count,
                equal.lines())));
    return List.copyOf(parts);
  }

  /**
   * What equal parts share.
   *
   * @param item the part's catalogue id, or {@link #NO_ITEM}
   * @param name its name
   * @param lines its values
   */
  private record EqualParts(
      @NotNull String item, @NotNull String name, @NotNull List<PartValueLine> lines) {}

  /**
   * Lists the values of the parts by the slot they are mounted on.
   *
   * @param values the calculator's answer
   * @param locale the page's language
   * @return the values by slot path; a part without one is left out
   */
  @NotNull
  @Unmodifiable
  Map<String, List<PartValueLine>> bySlot(
      @NotNull LoadoutValuesDto values, @NotNull Locale locale) {
    return written(values, locale).entrySet().stream()
        .collect(
            Collectors.toUnmodifiableMap(
                Map.Entry::getKey, written -> List.copyOf(written.getValue().lines)));
  }

  private @NotNull Map<String, Lines> written(
      @NotNull LoadoutValuesDto values, @NotNull Locale locale) {
    Map<String, Lines> bySlot = new LinkedHashMap<>();
    values
        .damage()
        .weapons()
        .forEach(weapon -> addWeapon(at(bySlot, weapon.part(), locale), weapon));
    values
        .defence()
        .shields()
        .forEach(shield -> addFacts(at(bySlot, shield.part(), locale), shield.facts()));
    values
        .defence()
        .armour()
        .forEach(armour -> addFacts(at(bySlot, armour.part(), locale), armour.facts()));
    values
        .travel()
        .signatures()
        .forEach(part -> addSignature(at(bySlot, part.part(), locale), part.signature()));
    bySlot.values().removeIf(lines -> lines.lines.isEmpty());
    return bySlot;
  }

  /**
   * Lists the power pools of the ship.
   *
   * @param pools the pools, or {@code null} when unknown
   * @param locale the page's language
   * @return one line per pool
   */
  @NotNull
  @Unmodifiable
  List<PartValueLine> powerPools(@Nullable ShipPowerPools pools, @NotNull Locale locale) {
    return pools == null
        ? List.of()
        : pools.pools().stream()
            .map(pool -> new PartValueLine(poolName(pool, locale), poolSize(pool, locale), null))
            .toList();
  }

  /** The values of one slot's part while they are collected. */
  @RequiredArgsConstructor
  private final class Lines {

    private final String item;
    private final String name;
    private final Locale locale;
    private final List<PartValueLine> lines = new ArrayList<>();

    private void text(@NotNull String label, @Nullable String text) {
      assumed(label, text, null);
    }

    private void assumed(
        @NotNull String label, @Nullable String text, @Nullable ValueAssumption assumption) {
      if (text != null && !text.isEmpty()) {
        lines.add(new PartValueLine(message(LABEL + label, locale), text, assumption));
      }
    }

    private void amount(@NotNull String label, @Nullable Double amount, @NotNull String unit) {
      if (amount != null) {
        text(label, quantities.of(amount, unit, locale));
      }
    }

    private void flag(@NotNull String label, @Nullable Boolean stated) {
      if (stated != null) {
        text(label, message(stated ? "general.yes" : "general.no", locale));
      }
    }
  }

  private @NotNull Lines at(
      @NotNull Map<String, Lines> bySlot, @NotNull SlotPartDto slot, @NotNull Locale locale) {
    LoadoutPartDto part = slot.part();
    String item = part == null ? NO_ITEM : part.itemId().toString();
    return bySlot.computeIfAbsent(slot.slot(), _ -> new Lines(item, name(part, locale), locale));
  }

  private @NotNull String name(@Nullable LoadoutPartDto part, @NotNull Locale locale) {
    return part == null ? message("loadout.part.unknown", locale) : part.displayName(locale);
  }

  private void addWeapon(@NotNull Lines lines, @NotNull LoadoutWeaponDto weapon) {
    addFireMode(lines, weapon);
    if (weapon.fireRate() != null) {
      List<ValueAssumption> assumptions = weapon.fireRateAssumptions();
      lines.assumed(
          "fireRate",
          quantities.of(weapon.fireRate(), "PER_MINUTE", lines.locale),
          assumptions.isEmpty() ? null : assumptions.getFirst());
    }
    addBurst(lines, weapon.damagePerBurst(), weapon.burst());
    addCharge(lines, weapon.charge());
    addBeam(lines, weapon.beam());
    lines.amount("flightDistance", weapon.flightDistance(), METER);
    addHeat(lines, weapon.heat());
    addPenetration(lines, weapon.penetration());
    addFalloff(lines, weapon.falloff());
  }

  /** Several modes are named with their number, since only the first one counts. */
  private void addFireMode(@NotNull Lines lines, @NotNull LoadoutWeaponDto weapon) {
    if (weapon.fireMode() == null) {
      return;
    }
    String mode = message("loadout.fireMode." + weapon.fireMode(), lines.locale);
    lines.text(
        "fireMode",
        weapon.fireModes() > 1
            ? messages.getMessage(
                "loadout.fireMode.first", new Object[] {mode, weapon.fireModes()}, lines.locale)
            : mode);
  }

  private void addBurst(
      @NotNull Lines lines, @Nullable Channels damage, @Nullable WeaponBurst burst) {
    if (damage != null) {
      lines.text("burstDamage", quantities.plain(damage.total(), lines.locale));
    }
    if (burst != null) {
      lines.amount(
          "burstShots",
          burst.shotCount() == null ? null : burst.shotCount().doubleValue(),
          StatedValue.PLAIN);
      lines.amount("burstCooldown", burst.cooldown(), SECOND);
    }
  }

  private static void addCharge(@NotNull Lines lines, @Nullable WeaponCharge charge) {
    if (charge != null) {
      lines.amount("chargeTime", charge.chargeTime(), SECOND);
      lines.amount("chargeCooldown", charge.cooldown(), SECOND);
      lines.amount("chargeMultiplier", charge.damageMultiplier(), StatedValue.PLAIN);
      lines.flag("chargePartial", charge.interpolated());
      lines.flag("chargeFullOnly", charge.fullChargeOnly());
    }
  }

  private static void addBeam(@NotNull Lines lines, @Nullable LoadoutBeamDto beam) {
    if (beam != null) {
      lines.amount("beamFull", beam.fullDamageRange(), METER);
      lines.amount("beamZero", beam.zeroDamageRange(), METER);
    }
  }

  private static void addHeat(@NotNull Lines lines, @Nullable WeaponHeat heat) {
    if (heat != null) {
      lines.amount("heatPerShot", heat.heatPerShot(), StatedValue.PLAIN);
      lines.amount("spinUp", heat.spinUpTime(), StatedValue.PLAIN);
      lines.amount("spinDown", heat.spinDownTime(), StatedValue.PLAIN);
      lines.flag("spinUpFire", heat.fireDuringSpinUp());
    }
  }

  private static void addPenetration(
      @NotNull Lines lines, @Nullable WeaponPenetration penetration) {
    if (penetration != null) {
      lines.amount("penetrationDistance", penetration.baseDistance(), StatedValue.PLAIN);
      lines.amount("penetrationNear", penetration.nearRadius(), StatedValue.PLAIN);
      lines.amount("penetrationFar", penetration.farRadius(), StatedValue.PLAIN);
      lines.amount("penetrationThickness", penetration.maxThickness(), StatedValue.PLAIN);
    }
  }

  private void addFalloff(@NotNull Lines lines, @Nullable WeaponFalloff falloff) {
    if (falloff != null) {
      lines.text("falloffFrom", perType(falloff.minDistance(), METER, lines.locale));
      lines.text("falloffPerMeter", perType(falloff.perMeter(), StatedValue.PLAIN, lines.locale));
      lines.text("falloffLeast", perType(falloff.minDamage(), StatedValue.PLAIN, lines.locale));
    }
  }

  private void addSignature(@NotNull Lines lines, @NotNull SignatureValues signature) {
    lines.amount("signatureEm", signature.onlineEm(), StatedValue.PLAIN);
    lines.amount("signatureIr", signature.onlineIr(), StatedValue.PLAIN);
    lines.amount("signatureTravelEm", signature.travellingEm(), StatedValue.PLAIN);
    lines.amount("signatureTravelIr", signature.travellingIr(), StatedValue.PLAIN);
  }

  /** Facts per damage type share one line; the others have one each. */
  private void addFacts(@NotNull Lines lines, @NotNull List<LoadoutFactDto> facts) {
    Map<String, List<TypedFact>> byLabel =
        facts.stream()
            .map(TypedFact::of)
            .collect(
                Collectors.groupingBy(TypedFact::label, LinkedHashMap::new, Collectors.toList()));
    byLabel.forEach((label, stated) ->
        lines.assumed(label, factText(stated, lines.locale), assumptionOf(stated)));
  }

  private static @Nullable ValueAssumption assumptionOf(@NotNull List<TypedFact> facts) {
    for (TypedFact fact : facts) {
      if (fact.stated().assumption() != null) {
        return fact.stated().assumption();
      }
    }
    return null;
  }

  private @NotNull String factText(@NotNull List<TypedFact> facts, @NotNull Locale locale) {
    Map<String, List<TypedFact>> byType =
        facts.stream()
            .collect(
                Collectors.groupingBy(TypedFact::type, LinkedHashMap::new, Collectors.toList()));
    return byType.entrySet().stream()
        .map(typed -> {
          String amounts = range(typed.getValue(), locale);
          return typed.getKey().isEmpty()
              ? amounts
              : damageTypes.name(typed.getKey(), locale) + " " + amounts;
        })
        .collect(Collectors.joining(DamageTypes.SEPARATOR));
  }

  private @NotNull String range(@NotNull List<TypedFact> facts, @NotNull Locale locale) {
    List<String> amounts =
        facts.stream().map(fact -> amount(fact.stated(), locale)).distinct().toList();
    return amounts.size() == 2
        ? messages.getMessage(
            "loadout.part.range", new Object[] {amounts.getFirst(), amounts.getLast()}, locale)
        : String.join(", ", amounts);
  }

  private @NotNull String amount(@NotNull LoadoutFactDto fact, @NotNull Locale locale) {
    return FRACTION.equals(fact.unit())
        ? quantities.of(fact.value() * PERCENT_PER_FRACTION, PERCENT, locale)
        : quantities.of(fact.value(), fact.unit(), locale);
  }

  private @Nullable String perType(
      @Nullable DamageByType damage, @NotNull String unit, @NotNull Locale locale) {
    if (damage == null) {
      return null;
    }
    Map<String, Double> amounts = new LinkedHashMap<>();
    amounts.put("physical", damage.physical());
    amounts.put("energy", damage.energy());
    amounts.put("distortion", damage.distortion());
    amounts.put("thermal", damage.thermal());
    amounts.put("biochemical", damage.biochemical());
    amounts.put("stun", damage.stun());
    return amounts.entrySet().stream()
        .flatMap(typed ->
            Stream.ofNullable(typed.getValue())
                .filter(amount -> amount != 0.0d)
                .map(amount ->
                    damageTypes.name(typed.getKey(), locale)
                        + " "
                        + quantities.of(amount, unit, locale)))
        .collect(Collectors.joining(DamageTypes.SEPARATOR));
  }

  private @NotNull String poolName(@NotNull PowerPool pool, @NotNull Locale locale) {
    String name = messages.getMessage(POOL + pool.itemType(), null, pool.itemType(), locale);
    return name == null ? pool.itemType() : name;
  }

  private @NotNull String poolSize(@NotNull PowerPool pool, @NotNull Locale locale) {
    if (pool.poolSize() != null) {
      return quantities.of(pool.poolSize(), POWER_SEGMENT, locale);
    }
    Integer items = pool.maxItemCount();
    return items == null || items < 0
        ? message("loadout.powerPool.dynamic", locale)
        : messages.getMessage("loadout.powerPool.dynamicMax", new Object[] {items}, locale);
  }

  private @NotNull String message(@NotNull String key, @NotNull Locale locale) {
    return messages.getMessage(key, null, locale);
  }
}

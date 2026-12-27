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

import de.greluc.krt.profit.basetool.frontend.blueprint.model.BlueprintRecipePositionDto;
import de.greluc.krt.profit.basetool.frontend.blueprint.model.BlueprintSlotStepDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.ActiveLoadoutDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.Channels;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutDamageDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutDefenceDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutFitVerdict;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutFlowsDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutPartDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutResourcesDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutSharingDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutSlotGroup;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutSlotKind;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutSumDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutTravelDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutValuesDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutWeaponDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutWeaponGroupDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.PartOrigin;
import de.greluc.krt.profit.basetool.frontend.loadout.model.PartQualityDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.ResolvedEntryDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.ResolvedSlotDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.ShipLoadoutsDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.SlotName;
import de.greluc.krt.profit.basetool.frontend.loadout.model.SlotPartDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.SlotPosition;
import de.greluc.krt.profit.basetool.frontend.loadout.model.SumState;
import de.greluc.krt.profit.basetool.frontend.loadout.model.ValueAssumption;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;
import org.springframework.context.support.ResourceBundleMessageSource;

/** Loadout answers of the backend for the tests of the loadout page. */
final class LoadoutPageFixtures {

  static final UUID SHIP = UUID.fromString("10ad0000-0000-4000-8000-000000000001");
  static final UUID LOADOUT = UUID.fromString("10ad0000-0000-4000-8000-000000000002");
  static final LoadoutPartDto GUN = part("Attrition-3 Repeater", "WeaponGun", "Gun", 3);
  static final LoadoutPartDto RACK = part("MSD-322 Rack", "MissileLauncher", "MissileRack", 3);
  static final LoadoutPartDto MISSILE = part("Ignite II", "Missile", "Missile", 2);
  static final LoadoutPartDto PDC = part("PDC", "Turret", "PDCTurret", 2);

  private LoadoutPageFixtures() {}

  static ResourceBundleMessageSource messages() {
    ResourceBundleMessageSource messages = new ResourceBundleMessageSource();
    messages.setBasename("messages");
    messages.setDefaultEncoding("UTF-8");
    messages.setFallbackToSystemLocale(false);
    return messages;
  }

  static LoadoutPartDto part(String name, String type, String subType, int size) {
    return new LoadoutPartDto(
        UUID.nameUUIDFromBytes(name.getBytes(StandardCharsets.UTF_8)),
        name,
        null,
        type,
        subType,
        size);
  }

  static ResolvedSlotDto slot(
      String path, @Nullable String parent, LoadoutSlotKind kind, @Nullable LoadoutPartDto part) {
    return slot(path, parent, named(kind, null), part);
  }

  static ResolvedSlotDto slot(
      String path, @Nullable String parent, SlotName name, @Nullable LoadoutPartDto part) {
    return slot(path, parent, name, part, PartOrigin.DEFAULT, null);
  }

  /** The building blocks of a slot's name. */
  static SlotName named(LoadoutSlotKind kind, @Nullable Integer number, SlotPosition... positions) {
    return new SlotName(kind, List.of(positions), number);
  }

  static ResolvedSlotDto slot(
      String path,
      @Nullable String parent,
      SlotName name,
      @Nullable LoadoutPartDto part,
      PartOrigin origin,
      @Nullable ResolvedEntryDto entry) {
    LoadoutSlotKind kind = name.kind();
    LoadoutSlotGroup group =
        kind == LoadoutSlotKind.MISSILE || kind == LoadoutSlotKind.MISSILE_LAUNCHER
            ? LoadoutSlotGroup.MISSILES
            : LoadoutSlotGroup.WEAPONS;
    return new ResolvedSlotDto(
        path,
        parent,
        name,
        group,
        null,
        null,
        1,
        3,
        false,
        false,
        origin,
        part,
        false,
        entry,
        false,
        null,
        origin == PartOrigin.ENTRY);
  }

  static ResolvedEntryDto entry(LoadoutPartDto part, boolean stale) {
    return new ResolvedEntryDto(
        part, stale, false, LoadoutFitVerdict.FITS, List.of(), null, null, false, List.of(), null);
  }

  /** A quality on an option of the mandatory cost. */
  static PartQualityDto quality(int option, int quality) {
    return new PartQualityDto(
        new BlueprintRecipePositionDto(
            0,
            List.of(
                new BlueprintSlotStepDto("mandatory", null),
                new BlueprintSlotStepDto("option", option))),
        quality);
  }

  static ShipLoadoutsDto ship(@Nullable UUID active, boolean carriesLoadouts) {
    return new ShipLoadoutsDto(
        SHIP,
        "Ada",
        "Constellation Andromeda",
        carriesLoadouts,
        new ActiveLoadoutDto(active, null, 4L),
        List.of(
            new LoadoutDto(
                LOADOUT,
                "Eskorte",
                "https://www.erkul.games/loadout/abc",
                2L,
                Instant.parse("2026-12-14T17:30:00Z"))),
        List.of(),
        new LoadoutSharingDto(false, List.of()),
        List.of());
  }

  /** The values of a part that states none. */
  static LoadoutValuesDto noValues() {
    return new LoadoutValuesDto(
        new LoadoutDamageDto(null, null, null, null, List.of(), List.of()),
        new LoadoutDefenceDto(null, List.of(), List.of(), null),
        new LoadoutResourcesDto(
            new LoadoutFlowsDto(null, null), new LoadoutFlowsDto(null, null), null, null),
        new LoadoutTravelDto(List.of(), List.of(), List.of()));
  }

  /** Values with a cargo hold whose use the game data does not state. */
  static LoadoutValuesDto withUnstatedHold(LoadoutValuesDto values) {
    LoadoutResourcesDto resources = values.resources();
    return new LoadoutValuesDto(
        values.damage(),
        values.defence(),
        new LoadoutResourcesDto(
            resources.power(),
            resources.cooling(),
            resources.powerPools(),
            new LoadoutSumDto<>(
                SumState.UNAVAILABLE,
                null,
                List.of(),
                List.of(new SlotPartDto("hardpoint_cargo", null)))),
        values.travel());
  }

  /** The values of one gun whose rate is assumed and of a drain with a part that states none. */
  static LoadoutValuesDto values(String gunSlot) {
    Channels alpha = new Channels(Map.of("Physical", 540.4), 540.4);
    Channels dps = new Channels(Map.of("Physical", 1234.5), 1234.5);
    SlotPartDto gun = new SlotPartDto(gunSlot, GUN);
    LoadoutSumDto<Channels> alphaSum =
        new LoadoutSumDto<>(SumState.COMPLETE, alpha, List.of(), List.of());
    LoadoutSumDto<Channels> dpsSum =
        new LoadoutSumDto<>(
            SumState.COMPLETE, dps, List.of(ValueAssumption.SEQUENCE_TIMING), List.of());
    LoadoutSumDto<Map<String, Double>> drawn =
        new LoadoutSumDto<>(
            SumState.PARTIAL,
            Map.of("POWER_SEGMENT", 12.0),
            List.of(ValueAssumption.UNDEFINED_PART_DRAWS_NOTHING),
            List.of(new SlotPartDto("rack", RACK)));
    return new LoadoutValuesDto(
        new LoadoutDamageDto(
            alphaSum,
            dpsSum,
            null,
            null,
            List.of(
                new LoadoutWeaponDto(
                    gun,
                    null,
                    1,
                    alpha,
                    dps,
                    List.of(ValueAssumption.SEQUENCE_TIMING),
                    null,
                    null,
                    List.of(),
                    2_400.0,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null)),
            List.of(
                new LoadoutWeaponGroupDto(null, false, alphaSum, dpsSum, null, List.of(gunSlot)))),
        new LoadoutDefenceDto(null, List.of(), List.of(), null),
        new LoadoutResourcesDto(
            new LoadoutFlowsDto(null, drawn), new LoadoutFlowsDto(null, null), null, null),
        new LoadoutTravelDto(List.of(), List.of(), List.of()));
  }
}

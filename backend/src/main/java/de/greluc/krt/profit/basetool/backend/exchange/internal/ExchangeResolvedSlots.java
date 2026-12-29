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

package de.greluc.krt.profit.basetool.backend.exchange.internal;

import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeLoadoutPaintDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeResolvedSlotDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeWeaponGroupDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutPaintView;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutPartDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.ResolvedSlotView;
import de.greluc.krt.profit.basetool.backend.loadout.api.WeaponAssignment;
import de.greluc.krt.profit.basetool.backend.loadout.api.WeaponMountView;
import java.util.List;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/** Maps the slots of a resolved loadout, an own one and a shared one alike (REQ-LXCH-004). */
final class ExchangeResolvedSlots {

  private ExchangeResolvedSlots() {}

  /**
   * Maps the paint.
   *
   * @param paint the paint, or {@code null} for the factory one
   * @return the paint of the answer, or {@code null}
   */
  static @Nullable ExchangeLoadoutPaintDto paint(@Nullable LoadoutPaintView paint) {
    return paint == null
        ? null
        : new ExchangeLoadoutPaintDto(paint.part().itemId().toString(), paint.status());
  }

  /**
   * Maps the slots.
   *
   * @param slots the slots in game order
   * @return the slots of the answer, in the same order
   */
  static @NotNull @Unmodifiable List<ExchangeResolvedSlotDto> of(
      @NotNull List<ResolvedSlotView> slots) {
    return slots.stream().map(ExchangeResolvedSlots::slot).toList();
  }

  private static @NotNull ExchangeResolvedSlotDto slot(@NotNull ResolvedSlotView slot) {
    LoadoutPartDto part = slot.part();
    return new ExchangeResolvedSlotDto(
        slot.path(),
        slot.parentPath(),
        slot.name().kind(),
        slot.name().positions(),
        slot.name().number(),
        slot.minSize(),
        slot.maxSize(),
        slot.fixed(),
        !slot.pathShared(),
        part == null ? null : part.itemId().toString(),
        slot.unknownPart(),
        slot.memberSet(),
        slot.standIn());
  }

  /**
   * Groups the top mounts: the pilot's together, every other one alone.
   *
   * @param slots the slots in game order
   * @return the groups, the pilot's first and only when the pilot fires something
   */
  static @NotNull @Unmodifiable List<ExchangeWeaponGroupDto> weaponGroups(
      @NotNull List<ResolvedSlotView> slots) {
    List<String> pilot = firedBy(slots, WeaponAssignment.PILOT);
    return Stream.concat(
            pilot.isEmpty()
                ? Stream.empty()
                : Stream.of(new ExchangeWeaponGroupDto(WeaponAssignment.PILOT, pilot)),
            firedBy(slots, WeaponAssignment.OWN_GROUP).stream()
                .map(slot -> new ExchangeWeaponGroupDto(WeaponAssignment.OWN_GROUP, List.of(slot))))
        .toList();
  }

  private static @NotNull @Unmodifiable List<String> firedBy(
      @NotNull List<ResolvedSlotView> slots, @NotNull WeaponAssignment by) {
    return slots.stream()
        .filter(slot -> isFiredBy(slot.mount(), by))
        .map(ResolvedSlotView::path)
        .toList();
  }

  private static boolean isFiredBy(@Nullable WeaponMountView mount, @NotNull WeaponAssignment by) {
    return mount != null && mount.firedBy() == by;
  }
}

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

import de.greluc.krt.profit.basetool.backend.exchange.api.ExchangeProblemException;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeLoadoutPaintDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeResolvedLoadoutDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeResolvedSlotDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeWeaponGroupDto;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipRepository;
import de.greluc.krt.profit.basetool.backend.kernel.Entities;
import de.greluc.krt.profit.basetool.backend.kernel.NotFoundException;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutPaintView;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutPartDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.ResolvedLoadoutReader;
import de.greluc.krt.profit.basetool.backend.loadout.api.ResolvedLoadoutView;
import de.greluc.krt.profit.basetool.backend.loadout.api.ResolvedSlotView;
import de.greluc.krt.profit.basetool.backend.loadout.api.WeaponAssignment;
import de.greluc.krt.profit.basetool.backend.loadout.api.WeaponMountView;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** One of the member's loadouts, resolved as the editor resolves it (REQ-LXCH-004). */
@Service
@RequiredArgsConstructor
public class ExchangeResolvedLoadoutService {

  private final ResolvedLoadoutReader resolved;
  private final ShipRepository ships;
  private final ExchangeHangarMetrics metrics;

  /**
   * Resolves a loadout and counts it as a read of the client.
   *
   * @param caller the client and member
   * @param loadoutId the loadout
   * @return the loadout with the part that counts on every slot
   * @throws NotFoundException {@code 404 NOT_FOUND} for an unknown loadout and another member's
   * @throws ExchangeProblemException {@code 409 LOADOUT_DORMANT} while its ship's type carries none
   */
  @Transactional(readOnly = true)
  public @NotNull ExchangeResolvedLoadoutDto read(
      @NotNull ExchangeCaller caller, @NotNull UUID loadoutId) {
    ResolvedLoadoutView loadout =
        Entities.require(
            resolved.read(caller.member(), loadoutId), "The loadout is unknown to the member.");
    if (loadout.dormant()) {
      throw ExchangeProblemException.loadoutDormant();
    }
    metrics.countRead(caller.clientId(), HangarExchangeReadRoute.LOADOUT_RESOLVED);
    return answer(loadout, !ships.findLoanerIdsAmong(List.of(loadout.shipId())).isEmpty());
  }

  private static @NotNull ExchangeResolvedLoadoutDto answer(
      @NotNull ResolvedLoadoutView loadout, boolean onLoaner) {
    String ship = loadout.shipId().toString();
    LoadoutPaintView paint = loadout.paint();
    return new ExchangeResolvedLoadoutDto(
        loadout.id().toString(),
        onLoaner ? null : ship,
        onLoaner ? ship : null,
        loadout.counters().label(),
        loadout.counters().equipment(),
        loadout.counters().activeMark(),
        paint == null
            ? null
            : new ExchangeLoadoutPaintDto(paint.part().itemId().toString(), paint.status()),
        loadout.slots().stream().map(ExchangeResolvedLoadoutService::slot).toList(),
        groups(loadout.slots()));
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
  private static @NotNull @Unmodifiable List<ExchangeWeaponGroupDto> groups(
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

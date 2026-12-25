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

import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeLoadoutDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeLoadoutNotesDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeLoadoutPaintDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeLoadoutSlotDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangePartQualityDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeSlotAssignmentDto;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipRepository;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutEntryView;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutPaintView;
import de.greluc.krt.profit.basetool.backend.loadout.api.MemberLoadout;
import de.greluc.krt.profit.basetool.backend.loadout.api.NotesMark;
import de.greluc.krt.profit.basetool.backend.loadout.api.PartQualityDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.SlotEntryDto;
import de.greluc.krt.profit.basetool.backend.sharing.api.ShareCode;
import de.greluc.krt.profit.basetool.backend.sharing.api.ShareCodes;
import de.greluc.krt.profit.basetool.backend.sharing.api.ShareKind;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.stereotype.Component;

/**
 * Maps the member's loadouts to feed entries, with one query each for the loaners among their
 * ships, the calling installation's ids and the running shares (REQ-LXCH-003).
 */
@Component
@RequiredArgsConstructor
class ExchangeLoadoutEntries {

  private final ShipRepository ships;
  private final ExchangeLoadoutLinkRepository links;
  private final ShareCodes shareCodes;

  /**
   * Maps some loadouts.
   *
   * @param reader who reads them
   * @param loadouts the loadouts, in the order to keep
   * @return the entries
   */
  @NotNull
  @Unmodifiable
  List<ExchangeLoadoutDto> of(
      @NotNull ExchangeLoadoutReader reader, @NotNull List<MemberLoadout> loadouts) {
    if (loadouts.isEmpty()) {
      return List.of();
    }
    List<UUID> ids = loadouts.stream().map(MemberLoadout::id).toList();
    Set<UUID> loaners =
        ships.findLoanerIdsAmong(
            loadouts.stream().map(MemberLoadout::shipId).collect(Collectors.toSet()));
    Map<UUID, String> externalIds = externalIds(reader.caller(), ids);
    Map<UUID, ShareCode> codes = shareCodes.codesOf(ShareKind.LOADOUT, ids);
    return loadouts.stream()
        .map(loadout ->
            entry(
                loadout,
                loaners.contains(loadout.shipId()),
                externalIds.get(loadout.id()),
                codes.get(loadout.id()),
                reader.codes()))
        .toList();
  }

  private @NotNull Map<UUID, String> externalIds(
      @NotNull ExchangeCaller caller, @NotNull Collection<UUID> loadouts) {
    return links
        .findByUserIdAndClientIdAndInstallationKeyAndLoadoutIdIn(
            caller.member(), caller.clientId(), caller.installationKey(), loadouts)
        .stream()
        .collect(
            Collectors.toMap(
                ExchangeLoadoutLink::getLoadoutId, ExchangeLoadoutLink::getExternalId));
  }

  /**
   * Maps a loadout.
   *
   * @param loadout the loadout
   * @param onLoaner whether its ship is a loaner
   * @param externalId the calling installation's id for it, or {@code null}
   * @param code its share code, or {@code null} while it is not shared
   * @param showCode whether the client may see the code
   * @return the entry
   */
  private static @NotNull ExchangeLoadoutDto entry(
      @NotNull MemberLoadout loadout,
      boolean onLoaner,
      @Nullable String externalId,
      @Nullable ShareCode code,
      boolean showCode) {
    String ship = loadout.shipId().toString();
    return new ExchangeLoadoutDto(
        loadout.id().toString(),
        externalId,
        onLoaner ? null : ship,
        onLoaner ? ship : null,
        loadout.name(),
        loadout.erkulUrl(),
        loadout.buildVersion(),
        loadout.counters().label(),
        loadout.counters().equipment(),
        loadout.counters().activeMark(),
        loadout.activeSince() != null,
        code != null,
        code == null || !showCode ? null : code.value(),
        loadout.dormant(),
        paint(loadout.paint()),
        loadout.entries().stream().map(ExchangeLoadoutEntries::slot).toList(),
        loadout.assignments().stream()
            .map(set -> new ExchangeSlotAssignmentDto(set.slot(), set.assignment()))
            .toList(),
        notes(loadout.notes()));
  }

  private static @Nullable ExchangeLoadoutPaintDto paint(@Nullable LoadoutPaintView paint) {
    return paint == null
        ? null
        : new ExchangeLoadoutPaintDto(paint.part().itemId().toString(), paint.status());
  }

  private static @NotNull ExchangeLoadoutSlotDto slot(@NotNull LoadoutEntryView view) {
    SlotEntryDto entry = view.entry();
    UUID item = entry.itemId();
    return new ExchangeLoadoutSlotDto(
        entry.slot(),
        item == null ? null : item.toString(),
        entry.acquisition(),
        entry.blueprintGuid(),
        entry.qualities().isEmpty()
            ? null
            : entry.qualities().stream().map(ExchangeLoadoutEntries::quality).toList(),
        view.status());
  }

  private static @NotNull ExchangePartQualityDto quality(@NotNull PartQualityDto quality) {
    return new ExchangePartQualityDto(quality.position(), quality.quality());
  }

  private static @Nullable ExchangeLoadoutNotesDto notes(@Nullable NotesMark notes) {
    return notes == null ? null : new ExchangeLoadoutNotesDto(notes.count(), notes.revision());
  }
}

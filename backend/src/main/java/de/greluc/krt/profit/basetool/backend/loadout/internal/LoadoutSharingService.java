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

import de.greluc.krt.profit.basetool.backend.kernel.StringNormalization;
import de.greluc.krt.profit.basetool.backend.loadout.api.ChosenLoadoutObserver;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutShared;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutSharing;
import de.greluc.krt.profit.basetool.backend.loadout.api.SharedLoadoutView;
import de.greluc.krt.profit.basetool.backend.loadout.api.SharedOnShip;
import de.greluc.krt.profit.basetool.backend.sharing.api.OpenedShare;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Offers sharing to other modules through the services the web uses. */
@Service
@RequiredArgsConstructor
@Transactional
public class LoadoutSharingService implements LoadoutSharing {

  private final LoadoutShareService shares;
  private final SharedLoadoutOpening opening;
  private final LoadoutEquipmentStore store;
  private final ResolvedEquipmentReader reader;
  private final LoadoutTakeOverService takeOvers;
  private final ChosenLoadoutObserver chosenLoadouts;
  private final LoadoutLiveSync liveSync;

  @Override
  public @NotNull LoadoutShared share(@NotNull UUID memberId, @NotNull UUID loadoutId) {
    return shares.start(memberId, loadoutId);
  }

  @Override
  public void end(@NotNull UUID memberId, @NotNull UUID loadoutId) {
    shares.end(memberId, loadoutId);
  }

  @Override
  public @NotNull @Unmodifiable List<SharedOnShip> running(
      @NotNull UUID memberId, @NotNull Collection<UUID> shareIds) {
    return shareIds.isEmpty() ? List.of() : shares.running(memberId, Set.copyOf(shareIds));
  }

  @Override
  public @NotNull @Unmodifiable Set<UUID> chosenAmong(@NotNull Collection<UUID> loadoutIds) {
    return chosenLoadouts.chosenAmong(loadoutIds);
  }

  @Override
  public int endForUndo(@NotNull UUID memberId, @NotNull Collection<UUID> loadoutIds) {
    return shares.endAll(memberId, loadoutIds, LoadoutShareEnd.UNDO);
  }

  @Override
  @Transactional(readOnly = true)
  public @NotNull Optional<SharedLoadoutView> view(@NotNull OpenedShare share) {
    return opening.find(share).map(this::viewOf);
  }

  @Override
  public @NotNull LoadoutDto takeOver(
      @NotNull UUID memberId,
      @NotNull OpenedShare share,
      @NotNull UUID shipId,
      @Nullable String name) {
    SharedLoadout shared = opening.of(share);
    String wished =
        name == null
            ? shared.loadout().getName()
            : Objects.requireNonNullElse(StringNormalization.stripAndCompose(name), "");
    LoadoutLimitChecks.requireName(wished);
    LoadoutDto copy = takeOvers.takeOver(memberId, shared, shipId, wished);
    liveSync.hangarChanged(memberId);
    return copy;
  }

  private @NotNull SharedLoadoutView viewOf(@NotNull SharedLoadout shared) {
    Loadout loadout = shared.loadout();
    UUID shipTypeId = shared.ship().getShipType().getId();
    ResolvedEquipment shown = reader.read(shipTypeId, store.of(loadout).withoutProvenance());
    return new SharedLoadoutView(
        loadout.getName(),
        shipTypeId,
        loadout.getBuildVersion(),
        shown.dormant(),
        shown.paint(),
        shown.slots(),
        shown.entriesWithoutSlot());
  }
}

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

import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutFormer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.UnaryOperator;
import java.util.stream.Collectors;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * Which loadouts of a ship can go back into an earlier state together (REQ-LXCH-008). One that
 * cannot keeps its name and its place, which may stop others in turn.
 *
 * @param possible the loadouts that can, in the order given
 * @param inTheWay the stored ones among them whose name another of them takes
 */
record LoadoutComeback(
    @NotNull @Unmodifiable List<LoadoutFormer> possible,
    @NotNull @Unmodifiable Set<UUID> inTheWay) {

  /**
   * Decides which loadouts can go back.
   *
   * @param stored the ship's loadouts
   * @param formers the loadouts to put back; an earlier one wins a name two of them want
   * @param lowerCased spells names the way the ship's unique index compares them, in their order
   * @param places how many loadouts the ship holds at most
   * @return the plan
   */
  static @NotNull LoadoutComeback plan(
      @NotNull List<Loadout> stored,
      @NotNull List<LoadoutFormer> formers,
      @NotNull UnaryOperator<List<String>> lowerCased,
      int places) {
    List<String> spelled = new ArrayList<>(stored.stream().map(Loadout::getName).toList());
    formers.forEach(former -> spelled.add(former.state().name()));
    List<String> keys = lowerCased.apply(spelled);
    Map<UUID, String> names = new HashMap<>();
    for (int i = 0; i < stored.size(); i++) {
      names.put(stored.get(i).getId(), keys.get(i));
    }
    Map<LoadoutFormer, String> wanted = new HashMap<>();
    for (int i = 0; i < formers.size(); i++) {
      wanted.put(formers.get(i), keys.get(stored.size() + i));
    }
    List<LoadoutFormer> possible = new ArrayList<>(formers);
    boolean removed;
    do {
      removed = removeOne(possible, names, wanted, places);
    } while (removed);
    Set<String> taken = possible.stream().map(wanted::get).collect(Collectors.toSet());
    Set<UUID> inTheWay =
        possible.stream()
            .filter(former -> former.currentId() != null)
            .filter(former -> {
              String name = Objects.requireNonNull(names.get(former.currentId()));
              return !name.equals(wanted.get(former)) && taken.contains(name);
            })
            .map(LoadoutFormer::currentId)
            .collect(Collectors.toUnmodifiableSet());
    return new LoadoutComeback(List.copyOf(possible), inTheWay);
  }

  /**
   * Takes out the first loadout that finds its name or its place taken.
   *
   * @param possible the loadouts still thought to go back
   * @param names the names of the stored loadouts
   * @param wanted the name each loadout goes back to
   * @param places how many loadouts the ship holds at most
   * @return whether one was taken out
   */
  private static boolean removeOne(
      @NotNull List<LoadoutFormer> possible,
      @NotNull Map<UUID, String> names,
      @NotNull Map<LoadoutFormer, String> wanted,
      int places) {
    Set<UUID> moving =
        possible.stream()
            .map(LoadoutFormer::currentId)
            .filter(Objects::nonNull)
            .collect(Collectors.toSet());
    Set<String> taken = new HashSet<>();
    names.forEach((id, name) -> {
      if (!moving.contains(id)) {
        taken.add(name);
      }
    });
    int held = names.size();
    for (LoadoutFormer former : possible) {
      boolean added = former.currentId() == null;
      if ((added && held >= places)
          || (!added && !names.containsKey(former.currentId()))
          || !taken.add(wanted.get(former))) {
        return possible.remove(former);
      }
      if (added) {
        held++;
      }
    }
    return false;
  }
}

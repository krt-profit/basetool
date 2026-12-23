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

package de.greluc.krt.profit.basetool.backend.catalogue.internal;

import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemFact;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemFactGroup;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kItemFacts;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Stores the P4K catalogue's item facts of a game item in {@code game_item_fact} (REQ-P4K-111). */
@Component
@RequiredArgsConstructor
public class GameItemFactWriter {

  /** Stores and removes the fact rows. */
  private final GameItemFactValueRepository repository;

  /**
   * Writes the facts of an item, each with its own origin, inside the caller's transaction: a value
   * replaces the stored one, an unchanged value takes a changed origin without counting as a
   * change, and a stored fact the catalogue no longer carries is removed when its group is complete
   * and the catalogue does not leave it unstated; any other one stays and loses its origin
   * (REQ-P4K-085).
   *
   * @param item the persisted game item
   * @param facts the catalogue's facts of the item, or {@code null} when it states none
   * @param stored the item's stored fact rows, read by the caller
   * @param complete the groups the catalogue states completely, so a missing value is a fact
   * @return {@code true} when a row's value or presence changed
   */
  @Transactional(propagation = Propagation.MANDATORY)
  public boolean write(
      @NotNull GameItem item,
      @Nullable P4kItemFacts facts,
      @NotNull List<GameItemFactValue> stored,
      @NotNull Set<GameItemFactGroup> complete) {
    Map<GameItemFact, Double> values = facts == null ? Map.of() : facts.values();
    Set<GameItemFact> unstated = facts == null ? Set.of() : facts.unstated();
    boolean changed = false;
    Set<GameItemFact> handled = EnumSet.noneOf(GameItemFact.class);
    for (GameItemFactValue row : stored) {
      GameItemFact fact = row.getFact();
      Double value = values.get(fact);
      handled.add(fact);
      if (value == null) {
        if (complete.contains(fact.getGroup()) && !unstated.contains(fact)) {
          repository.delete(row);
          changed = true;
        } else {
          row.setP4kValueOrigin(null);
        }
        continue;
      }
      if (!Objects.equals(row.getFactValue(), value)) {
        row.setFactValue(value);
        changed = true;
      }
      row.setP4kValueOrigin(originOf(facts, fact));
    }
    for (Map.Entry<GameItemFact, Double> entry : values.entrySet()) {
      if (!handled.contains(entry.getKey())) {
        GameItemFactValue row = new GameItemFactValue();
        row.setGameItem(item);
        row.setFact(entry.getKey());
        row.setFactValue(entry.getValue());
        row.setP4kValueOrigin(originOf(facts, entry.getKey()));
        repository.save(row);
        changed = true;
      }
    }
    return changed;
  }

  /**
   * Returns the origin of one fact.
   *
   * @param facts the catalogue's facts, or {@code null}
   * @param fact the fact
   * @return its origin, {@link P4kValueOrigin#ENCRYPTED} when none is known
   */
  @NotNull
  private static P4kValueOrigin originOf(@Nullable P4kItemFacts facts, @NotNull GameItemFact fact) {
    return facts == null ? P4kValueOrigin.ENCRYPTED : facts.originOf(fact);
  }
}

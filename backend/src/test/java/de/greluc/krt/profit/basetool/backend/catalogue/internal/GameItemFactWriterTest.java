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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemFact;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemFactGroup;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kItemFacts;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * {@link GameItemFactWriter}: the catalogue's item facts replace the stored ones, each with its own
 * origin, and a fact the catalogue no longer carries is removed when its group is complete, unless
 * it is unstated (REQ-P4K-111, REQ-P4K-085).
 */
@ExtendWith(MockitoExtension.class)
class GameItemFactWriterTest {

  /** The origin the catalogue states for the facts the tests write. */
  private static final P4kValueOrigin ORIGIN = P4kValueOrigin.UNENCRYPTED;

  /** Every group complete, so each missing fact is removed. */
  private static final Set<GameItemFactGroup> ALL = EnumSet.allOf(GameItemFactGroup.class);

  /** No group complete, so every missing fact stays. */
  private static final Set<GameItemFactGroup> NONE = Set.of();

  @Mock private GameItemFactValueRepository repository;

  private GameItemFactWriter writer;
  private GameItem item;

  @BeforeEach
  void setUp() {
    writer = new GameItemFactWriter(repository);
    item = new GameItem();
    item.setId(UUID.randomUUID());
  }

  private GameItemFactValue stored(GameItemFact fact, double value, P4kValueOrigin origin) {
    GameItemFactValue row = new GameItemFactValue();
    row.setGameItem(item);
    row.setFact(fact);
    row.setFactValue(value);
    row.setP4kValueOrigin(origin);
    return row;
  }

  private static P4kItemFacts facts(Map<GameItemFact, Double> values, Set<GameItemFact> unstated) {
    return new P4kItemFacts(
        values,
        values.keySet().stream().collect(Collectors.toMap(fact -> fact, _ -> ORIGIN)),
        unstated);
  }

  @Test
  void aNewFact_isInsertedWithItsOrigin() {
    assertTrue(
        writer.write(
            item, facts(Map.of(GameItemFact.SHIELD_MAX_REGEN, 0.0), Set.of()), List.of(), ALL));

    ArgumentCaptor<GameItemFactValue> saved = ArgumentCaptor.forClass(GameItemFactValue.class);
    verify(repository).save(saved.capture());
    assertSame(item, saved.getValue().getGameItem());
    assertEquals(GameItemFact.SHIELD_MAX_REGEN, saved.getValue().getFact());
    assertEquals(0.0, saved.getValue().getFactValue());
    assertEquals(ORIGIN, saved.getValue().getP4kValueOrigin());
  }

  @Test
  void aChangedFact_isUpdatedInPlace() {
    GameItemFactValue regen = stored(GameItemFact.SHIELD_MAX_REGEN, 40.0, ORIGIN);

    assertTrue(
        writer.write(
            item,
            facts(Map.of(GameItemFact.SHIELD_MAX_REGEN, 50.0), Set.of()),
            List.of(regen),
            ALL));

    assertEquals(50.0, regen.getFactValue());
    verify(repository, never()).save(any());
  }

  @Test
  void anUnchangedFactOfAnotherOrigin_takesTheNewOriginWithoutCountingAsAChange() {
    GameItemFactValue regen = stored(GameItemFact.SHIELD_MAX_REGEN, 50.0, P4kValueOrigin.ENCRYPTED);

    assertFalse(
        writer.write(
            item,
            facts(Map.of(GameItemFact.SHIELD_MAX_REGEN, 50.0), Set.of()),
            List.of(regen),
            ALL));

    assertEquals(ORIGIN, regen.getP4kValueOrigin());
  }

  @Test
  void aFactACompleteCatalogueNoLongerCarries_isRemoved() {
    GameItemFactValue range = stored(GameItemFact.QUANTUM_JUMP_RANGE, 1e9, ORIGIN);

    assertTrue(writer.write(item, null, List.of(range), ALL));

    verify(repository).delete(range);
  }

  @Test
  void aFactAPartialCatalogueDoesNotCarry_stays_withoutAttestation() {
    GameItemFactValue range = stored(GameItemFact.QUANTUM_JUMP_RANGE, 1e9, ORIGIN);

    assertFalse(writer.write(item, null, List.of(range), NONE));

    verify(repository, never()).delete(any());
    assertNull(range.getP4kValueOrigin());
  }

  @Test
  void aMissingFactOfAGroupNotComplete_stays_whileOneOfACompleteGroupIsRemoved() {
    GameItemFactValue armour = stored(GameItemFact.VEHICLE_ARMOR_DAMAGE_TOTAL, 8.0, ORIGIN);
    GameItemFactValue power = stored(GameItemFact.POWER_CONSUMPTION_SEGMENTS, 2.0, ORIGIN);

    assertTrue(
        writer.write(
            item, null, List.of(armour, power), EnumSet.of(GameItemFactGroup.RESOURCE_FLOWS)));

    verify(repository).delete(power);
    verify(repository, never()).delete(armour);
  }

  @Test
  void anUnstatedFact_stays_withoutAttestation() {
    GameItemFactValue resistance = stored(GameItemFact.SHIELD_RESISTANCE_ENERGY_MIN, 0.1, ORIGIN);

    assertFalse(
        writer.write(
            item,
            facts(Map.of(), Set.of(GameItemFact.SHIELD_RESISTANCE_ENERGY_MIN)),
            List.of(resistance),
            ALL));

    verify(repository, never()).delete(any());
    assertEquals(0.1, resistance.getFactValue());
    assertNull(resistance.getP4kValueOrigin());
  }

  @Test
  void eachFact_takesItsOwnOrigin_andAValueWithoutOneIsEncrypted() {
    writer.write(
        item,
        new P4kItemFacts(
            Map.of(GameItemFact.ARMOR_STUN_THRESHOLD, 1.0, GameItemFact.SHIELD_MAX_REGEN, 2.0),
            Map.of(GameItemFact.SHIELD_MAX_REGEN, ORIGIN),
            Set.of()),
        List.of(),
        ALL);

    ArgumentCaptor<GameItemFactValue> saved = ArgumentCaptor.forClass(GameItemFactValue.class);
    verify(repository, times(2)).save(saved.capture());
    assertEquals(
        Map.of(
            GameItemFact.ARMOR_STUN_THRESHOLD,
            P4kValueOrigin.ENCRYPTED,
            GameItemFact.SHIELD_MAX_REGEN,
            ORIGIN),
        saved.getAllValues().stream()
            .collect(
                Collectors.toMap(
                    GameItemFactValue::getFact, GameItemFactValue::getP4kValueOrigin)));
  }
}

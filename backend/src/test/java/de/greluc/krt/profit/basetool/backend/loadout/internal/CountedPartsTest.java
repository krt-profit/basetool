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

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.blueprint.api.CraftedItemValues;
import de.greluc.krt.profit.basetool.backend.blueprint.api.CraftedPartQualities;
import de.greluc.krt.profit.basetool.backend.blueprint.api.QualityEffect;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutFactoryPart;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutFit;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutItemValuesReader;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ResourceFlowUnit;
import de.greluc.krt.profit.basetool.backend.loadout.api.Acquisition;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;

/** Checks bulk reads and the game order of mounted parts across loadouts (REQ-LCALC-005). */
class CountedPartsTest {

  private final LoadoutItemValuesReader values = mock(LoadoutItemValuesReader.class);
  private final CraftedItemValues crafted = mock(CraftedItemValues.class);
  private final CountedParts parts = new CountedParts(values, crafted);

  @Test
  void readsOnlyWantedKeysOnceAcrossNestedSlotsAndKeepsEmptyLoadouts() {
    CountedPart shield = CountedPartFixtures.shield("bay/shield", 50.0, QualityEffect.NONE);
    ResolvedSlot skipped = CountedPartFixtures.shield("bay/other", 20.0, QualityEffect.NONE).slot();
    ResolvedSlot bay = factoryPart(shield.slot(), skipped);
    CountedPart radar =
        CountedPartFixtures.consumer("bay", true, 1.0, ResourceFlowUnit.SRU_PER_SECOND);
    UUID itemId = shield.slot().itemId();
    UUID guid = bay.factoryPart().guid();
    when(values.read(Set.of(itemId))).thenReturn(Map.of(itemId, shield.values()));
    when(values.readFactoryParts(Set.of(guid))).thenReturn(Map.of(guid, radar.values()));

    List<List<CountedPart>> counted =
        parts.ofAll(
            List.of(loadout(bay), ResolvedLoadout.EMPTY, loadout(shield.slot())),
            slot -> slot != skipped);

    assertThat(counted)
        .containsExactly(
            List.of(new CountedPart(bay, radar.values(), QualityEffect.NONE, false), shield),
            List.of(),
            List.of(shield));
    verify(values).read(Set.of(itemId));
    verify(values).readFactoryParts(Set.of(guid));
    verify(crafted).effectsOf(Set.of());
    verifyNoMoreInteractions(values, crafted);
  }

  @Test
  void readsEachCraftedSlotsQualitiesOnceAndKeepsUnknownBlueprintsSeparate() {
    CountedPart shield = CountedPartFixtures.shield("shield", 50.0, QualityEffect.NONE);
    UUID item = shield.slot().itemId();
    UUID blueprint = UUID.randomUUID();
    var qualities = Map.of(RecipeFixtures.position(0), 900);
    Provenance known = spy(new Provenance(Acquisition.CRAFTED, blueprint, qualities));
    ResolvedSlot first = craftedShield(shield.slot(), known);
    ResolvedSlot second =
        craftedShield(shield.slot(), new Provenance(Acquisition.CRAFTED, null, qualities));
    CraftedPartQualities named = new CraftedPartQualities(item, blueprint, qualities);
    CraftedPartQualities unnamed = new CraftedPartQualities(item, null, qualities);
    QualityEffect effect = mock(QualityEffect.class);
    when(values.read(Set.of(item))).thenReturn(Map.of(item, shield.values()));
    when(crafted.effectsOf(Set.of(named, unnamed))).thenReturn(Map.of(named, effect));

    List<List<CountedPart>> counted =
        parts.ofAll(List.of(loadout(first), loadout(second)), _ -> true);

    assertThat(counted)
        .containsExactly(
            List.of(new CountedPart(first, shield.values(), effect, false)),
            List.of(new CountedPart(second, shield.values(), QualityEffect.NONE, true)));
    verify(known).qualities();
  }

  private static @NotNull ResolvedLoadout loadout(ResolvedSlot... slots) {
    return new ResolvedLoadout(List.of(slots), List.of(), null);
  }

  private static @NotNull ResolvedSlot factoryPart(ResolvedSlot... nested) {
    ResolvedSlot slot =
        CountedPartFixtures.consumer("bay", true, null, ResourceFlowUnit.SRU_PER_SECOND).slot();
    LoadoutFactoryPart part =
        new LoadoutFactoryPart(slot.port().itemGuid(), true, "Radar", null, 1);
    return new ResolvedSlot(
        slot.path(),
        slot.port(),
        slot.kind(),
        false,
        PartOrigin.DEFAULT,
        null,
        null,
        part,
        null,
        List.of(nested),
        true);
  }

  private static @NotNull ResolvedSlot craftedShield(
      @NotNull ResolvedSlot slot, @NotNull Provenance provenance) {
    SlotEntry entry = new SlotEntry(slot.path(), slot.itemId(), provenance);
    return new ResolvedSlot(
        slot.path(),
        slot.port(),
        slot.kind(),
        true,
        PartOrigin.ENTRY,
        slot.itemId(),
        slot.item(),
        null,
        new JudgedEntry(entry, false, LoadoutFit.FITS),
        List.of(),
        true);
  }
}

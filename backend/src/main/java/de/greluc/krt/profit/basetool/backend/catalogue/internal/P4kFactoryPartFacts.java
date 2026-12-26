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

import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemFact;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutItemValues;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.catalogue.api.UnstatedDrawValues;
import de.greluc.krt.profit.basetool.backend.catalogue.api.WeaponFireMode;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.P4kRecordCorrections;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kComponentValue;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kItemDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kItemFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kItemLoadoutValues;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kItemStats;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kSourced;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Turns the catalogue's item into the row of a factory part (REQ-P4K-123), with the values a
 * catalogue item keeps in tables of its own. A value the import cannot read stays as it is stored
 * (REQ-P4K-003), and the row is unattested then (REQ-P4K-085).
 */
final class P4kFactoryPartFacts {

  /** The beam values of an entry that fires no beam: none stated. */
  private static final P4kItemStats.Beam NO_BEAM = new P4kItemStats.Beam(null, null, null);

  /** The columns of a row, which limit its texts. */
  private static final P4kColumnLimits LIMITS = P4kColumnLimits.of(LoadoutFactoryPartRow.class);

  private final P4kItemDto item;
  private final LoadoutItemValues stored;

  /** Whether a stored value outlived an unreadable one so far. */
  private boolean keeps;

  private P4kFactoryPartFacts(@NotNull P4kItemDto item, @NotNull LoadoutItemValues stored) {
    this.item = item;
    this.stored = stored;
  }

  /**
   * Builds the row of a part the export mounts but does not define.
   *
   * @param guid the part's GUID
   * @return the row, without a type and values
   */
  static @NotNull LoadoutFactoryPartRow undefined(@NotNull UUID guid) {
    return new LoadoutFactoryPartRow(
        guid, false, null, null, null, LoadoutItemValues.NONE, P4kValueOrigin.UNENCRYPTED);
  }

  /**
   * Builds the row of a part the export defines.
   *
   * @param guid the part's GUID
   * @param item what the catalogue states about it
   * @param stored the part's stored row, or {@code null}
   * @param corrections the corrections the run laid over the item
   * @return the row
   */
  static @NotNull LoadoutFactoryPartRow of(
      @NotNull UUID guid,
      @NotNull P4kItemDto item,
      @Nullable LoadoutFactoryPartRow stored,
      @NotNull P4kRecordCorrections corrections) {
    return new P4kFactoryPartFacts(
            item, stored == null ? LoadoutItemValues.NONE : stored.getPartValues())
        .row(guid, stored, P4kItemStatExtractor.read(item.stats(), corrections));
  }

  private @NotNull LoadoutFactoryPartRow row(
      @NotNull UUID guid,
      @Nullable LoadoutFactoryPartRow row,
      @NotNull P4kItemStatExtractor.Reading stats) {
    String type = after(LIMITS.fit("p4k_type", item.type()), row == null ? null : row.getType());
    String subType =
        after(LIMITS.fit("p4k_sub_type", item.subType()), row == null ? null : row.getSubType());
    Integer size = after(item.size(), row == null ? null : row.getSize());
    P4kItemLoadoutValues stated = item.loadoutValues();
    LoadoutItemValues values =
        new LoadoutItemValues(
            withStored(stats.values(), stats.unstated(), stored.stats()),
            facts(item.facts()),
            fireModes(item.stats()),
            after(stated.cargoGrid(), stored.cargoGrid()),
            after(stated.missile(), stored.missile()),
            after(stated.resourceOutput(), stored.output()),
            after(stated.signature(), stored.signature()),
            after(stated.flight(), stored.flight()),
            unstatedDraw(stated.unstatedDraw()),
            after(stated.pilotControl(), stored.pilotControl()));
    return new LoadoutFactoryPartRow(
        guid, true, type, subType, P4kFields.nonNegative(size), values, keeps ? null : origin());
  }

  /**
   * Notes a stored value that outlives an unreadable one.
   *
   * @param value the stored value, or {@code null}
   * @param <V> the value type
   * @return the value
   */
  private <V> @Nullable V kept(@Nullable V value) {
    keeps |= value != null;
    return value;
  }

  private <V> @Nullable V after(@NotNull P4kSourced<V> stated, @Nullable V storedValue) {
    return stated.keepsStored() ? kept(storedValue) : stated.value();
  }

  private <V> @Nullable V after(@Nullable P4kComponentValue<V> stated, @Nullable V storedValue) {
    if (stated == null) {
      return null;
    }
    return stated.keepsStored() ? kept(storedValue) : stated.value();
  }

  /**
   * Reads which draws are unstated; what an unreadable component may draw stands until a stored
   * value does.
   *
   * @param stated what the catalogue states, or {@code null} without a resource component
   * @return the value of the row
   */
  private @Nullable UnstatedDrawValues unstatedDraw(
      @Nullable P4kComponentValue<UnstatedDrawValues> stated) {
    if (stated == null || !stated.keepsStored() || stored.unstatedDraw() != null) {
      return after(stated, stored.unstatedDraw());
    }
    return kept(stated.value());
  }

  private @NotNull Map<GameItemFact, Double> facts(@Nullable P4kItemFacts facts) {
    return facts == null ? Map.of() : withStored(facts.values(), facts.unstated(), stored.facts());
  }

  /**
   * Adds the stored values of the keys the catalogue does not tell.
   *
   * @param stated the values the catalogue gives
   * @param untold the keys it does not tell
   * @param storedValues the stored values
   * @param <K> the key type
   * @return the values of the row
   */
  private <K> @NotNull Map<K, Double> withStored(
      @NotNull Map<K, Double> stated,
      @NotNull Set<K> untold,
      @NotNull Map<K, Double> storedValues) {
    Map<K, Double> values = new HashMap<>(stated);
    for (K key : untold) {
      Double value = stated.containsKey(key) ? null : kept(storedValues.get(key));
      if (value != null) {
        values.put(key, value);
      }
    }
    return values;
  }

  private @NotNull List<WeaponFireMode> fireModes(@Nullable P4kItemStats stats) {
    if (P4kItemStatExtractor.fireModesUnstated(stats)) {
      keeps |= !stored.fireModes().isEmpty();
      return stored.fireModes();
    }
    return P4kItemStatExtractor.fireModes(stats).stream()
        .map(P4kFactoryPartFacts::fireMode)
        .toList();
  }

  private static @NotNull WeaponFireMode fireMode(@NotNull P4kItemStats.FireMode mode) {
    P4kItemStats.Beam beam = mode.beam() == null ? NO_BEAM : mode.beam();
    return new WeaponFireMode(
        mode.modeIndex(),
        mode.kind(),
        mode.ammunitionRole(),
        mode.pellets(),
        mode.fireRate(),
        mode.flightDistance(),
        beam.damagePerSecond(),
        beam.fullDamageRange(),
        beam.zeroDamageRange(),
        mode.details());
  }

  /**
   * Joins the origins of everything a row holds that keeps no stored value.
   *
   * @return the strictest of them
   */
  private @NotNull P4kValueOrigin origin() {
    P4kItemLoadoutValues stated = item.loadoutValues();
    P4kItemStats stats = item.stats();
    Stream<P4kValueOrigin> values =
        Stream.of(
                stated.cargoGrid(),
                stated.missile(),
                stated.resourceOutput(),
                stated.signature(),
                stated.flight(),
                stated.unstatedDraw(),
                stated.pilotControl())
            .filter(component ->
                component != null && component.value() != null && !component.keepsStored())
            .map(P4kComponentValue::origin);
    Stream<P4kValueOrigin> own =
        Stream.of(item.type().origin(), item.subType().origin(), item.size().origin());
    Stream<P4kValueOrigin> read =
        Stream.concat(
            stats == null ? Stream.empty() : Stream.of(stats.origin()),
            item.facts() == null
                ? Stream.empty()
                : item.facts().values().keySet().stream().map(item.facts()::originOf));
    return Stream.of(own, values, read)
        .flatMap(origins -> origins)
        .reduce(P4kValueOrigin.UNENCRYPTED, P4kValueOrigin::and);
  }
}

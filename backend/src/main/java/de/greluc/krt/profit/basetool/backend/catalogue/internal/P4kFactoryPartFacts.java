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

import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutItemValues;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.catalogue.api.PilotControlValues;
import de.greluc.krt.profit.basetool.backend.catalogue.api.WeaponFireMode;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kComponentValue;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kItemDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kItemFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kItemLoadoutValues;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kItemStats;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Turns the catalogue's item into the row of a factory part (REQ-P4K-123), with the values a
 * catalogue item keeps in tables of its own. A value the import cannot read is left out; only the
 * statement on who fires a turret then stays as it is stored.
 */
final class P4kFactoryPartFacts {

  /** The beam values of an entry that fires no beam: none stated. */
  private static final P4kItemStats.Beam NO_BEAM = new P4kItemStats.Beam(null, null, null);

  private P4kFactoryPartFacts() {}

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
   * Builds the row of a part the export defines. An unreadable statement on who fires the part
   * keeps the stored one, and the row is unattested then (REQ-P4K-085).
   *
   * @param guid the part's GUID
   * @param item what the catalogue states about it
   * @param stored the part's stored row, or {@code null}
   * @return the row
   */
  static @NotNull LoadoutFactoryPartRow of(
      @NotNull UUID guid, @NotNull P4kItemDto item, @Nullable LoadoutFactoryPartRow stored) {
    P4kItemLoadoutValues stated = item.loadoutValues();
    P4kItemFacts facts = item.facts();
    PilotControlValues kept = keptPilotControl(stated.pilotControl(), stored);
    return new LoadoutFactoryPartRow(
        guid,
        true,
        item.type().value(),
        item.subType().value(),
        P4kFields.nonNegative(item.size().value()),
        new LoadoutItemValues(
            P4kItemStatExtractor.extract(item.stats()),
            facts == null ? Map.of() : facts.values(),
            fireModes(item.stats()),
            read(stated.cargoGrid()),
            read(stated.missile()),
            read(stated.resourceOutput()),
            read(stated.signature()),
            read(stated.flight()),
            read(stated.unstatedDraw()),
            kept == null ? read(stated.pilotControl()) : kept),
        kept == null ? origin(item) : null);
  }

  /**
   * Returns the stored statement on who fires a part whose present one cannot be read.
   *
   * @param stated what the catalogue states
   * @param stored the part's stored row, or {@code null}
   * @return the stored statement, or {@code null} when the present one counts or nothing is stored
   */
  private static @Nullable PilotControlValues keptPilotControl(
      @Nullable P4kComponentValue<PilotControlValues> stated,
      @Nullable LoadoutFactoryPartRow stored) {
    return stated == null || stated.unreadable().isEmpty() || stored == null
        ? null
        : stored.getPartValues().pilotControl();
  }

  private static <V> @Nullable V read(@Nullable P4kComponentValue<V> component) {
    return component == null || !component.unreadable().isEmpty() ? null : component.value();
  }

  private static @NotNull List<WeaponFireMode> fireModes(@Nullable P4kItemStats stats) {
    return P4kItemStatExtractor.fireModesUnstated(stats)
        ? List.of()
        : P4kItemStatExtractor.fireModes(stats).stream()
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
   * Joins the origins of everything the row holds.
   *
   * @param item the catalogue's item
   * @return the strictest of them
   */
  private static @NotNull P4kValueOrigin origin(@NotNull P4kItemDto item) {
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
            .filter(component -> component != null && component.value() != null)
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

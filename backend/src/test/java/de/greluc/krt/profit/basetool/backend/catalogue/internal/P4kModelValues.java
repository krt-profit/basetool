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

import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kLoadoutDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kSourced;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.reduced.P4kReducedCatalogueReader;
import java.io.ByteArrayInputStream;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Pattern;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.test.util.ReflectionTestUtils;
import tools.jackson.databind.node.ObjectNode;

/** Tells which values of the model a catalogue leaves empty in each of its records. */
final class P4kModelValues {

  /** The ports of a port, at any depth. */
  private static final Pattern PORTS = Pattern.compile("(\\.ports\\[])+");

  /** The costs of a recipe and their options, at any depth. */
  private static final Pattern COSTS =
      Pattern.compile("\\.(mandatory|optional\\[])(\\.options\\[])*");

  /**
   * The values a valid catalogue has none of: what names a value nobody can read, the number of
   * records listed twice, the filter of a dataset that is not cut, the German name of a port, which
   * the game does not translate, and the fuel of a ship, which the import adds up.
   */
  private static final Pattern WITHOUT_VALUE =
      Pattern.compile(
          ".*\\.(unread\\w*|unusable|unstated|unknownStates|gaps|repeatedRecords|filter)"
              + "|.*\\.ports\\[]\\.displayName\\.de|.*\\.fuel\\.\\w+");

  /** Whether a record states the value, by its place in the model. */
  private final Map<String, Boolean> stated = new TreeMap<>();

  /** Non-instantiable from outside; see {@link #unstated}. */
  private P4kModelValues() {}

  /**
   * Lists the values of the model no record of a catalogue states.
   *
   * @param root the envelope
   * @return their places in the model
   */
  @NotNull
  static List<String> unstated(@NotNull ObjectNode root) {
    byte[] export = P4kTestCatalogues.bytes(root);
    P4kReducedCatalogueReader reader = P4kTestCatalogues.reader();
    List<P4kLoadoutDto> loadouts = new ArrayList<>();
    reader.readLoadouts(new ByteArrayInputStream(export), loadouts::add);
    P4kModelValues values = new P4kModelValues();
    values.collect("loadouts", loadouts);
    values.collect("catalogue", reader.read(new ByteArrayInputStream(export), Long.MAX_VALUE));
    return values.stated.entrySet().stream()
        .filter(value -> !value.getValue())
        .map(Map.Entry::getKey)
        .filter(place -> !WITHOUT_VALUE.matcher(place).matches())
        .toList();
  }

  private void collect(@NotNull String path, @Nullable Object value) {
    String place = COSTS.matcher(PORTS.matcher(path).replaceAll(".ports[]")).replaceAll(".cost");
    switch (value) {
      case null -> stated.putIfAbsent(place, false);
      case P4kSourced<?> sourced -> collect(path, sourced.value());
      case Map<?, ?> entries -> {
        stated.merge(place, !entries.isEmpty(), Boolean::logicalOr);
        entries.values().forEach(entry -> collect(path + "[]", entry));
      }
      case Collection<?> entries -> {
        stated.merge(place, !entries.isEmpty(), Boolean::logicalOr);
        entries.forEach(entry -> collect(path + "[]", entry));
      }
      case Record one -> {
        stated.put(place, true);
        for (var component : one.getClass().getRecordComponents()) {
          collect(
              path + "." + component.getName(),
              ReflectionTestUtils.invokeGetterMethod(one, component.getName()));
        }
      }
      default -> stated.put(place, true);
    }
  }
}

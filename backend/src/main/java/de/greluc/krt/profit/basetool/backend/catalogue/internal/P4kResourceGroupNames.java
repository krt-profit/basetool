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

import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kLocalisedText;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kResourceGroupDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kSourced;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.regex.Pattern;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;

/**
 * The English and German names the import writes for the resource groups of one catalogue
 * (REQ-P4K-025), each with its origin (REQ-P4K-085): the catalogue's name, except that of groups
 * sharing a name, ignoring case, only the one of the lowest GUID keeps it plain and every other
 * takes its class name in readable form in parentheses ("Hergestellte Produkte (Bulk Supplies)"),
 * so the categories stay distinguishable; such a name carries the class name's origin as well.
 */
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
final class P4kResourceGroupNames {

  /** A boundary inside a class name: a lower-case letter or digit before an upper-case letter. */
  private static final Pattern CAMEL_BOUNDARY = Pattern.compile("(?<=[a-z0-9])(?=[A-Z])");

  /** The written English name per group GUID. */
  @NotNull private final Map<UUID, P4kSourced<String>> english;

  /** The written German name per group GUID. */
  @NotNull private final Map<UUID, P4kSourced<String>> german;

  /**
   * Derives the written names of a catalogue's groups.
   *
   * @param groups the catalogue's resource groups
   * @return the names
   */
  @NotNull
  static P4kResourceGroupNames of(@NotNull List<P4kResourceGroupDto> groups) {
    return new P4kResourceGroupNames(
        distinct(groups, P4kResourceGroupNames::catalogueEnglish),
        distinct(groups, P4kResourceGroupNames::catalogueGerman));
  }

  /**
   * Returns the English name to write for a group.
   *
   * @param group a group of the catalogue
   * @return the name with its origin; absent when the group has neither a name nor a class name
   */
  @NotNull
  P4kSourced<String> english(@NotNull P4kResourceGroupDto group) {
    return written(english, group, catalogueEnglish(group));
  }

  /**
   * Returns the German name to write for a group.
   *
   * @param group a group of the catalogue
   * @return the name with its origin; absent when the group has none
   */
  @NotNull
  P4kSourced<String> german(@NotNull P4kResourceGroupDto group) {
    return written(german, group, catalogueGerman(group));
  }

  /**
   * Turns a class name into readable words: underscores become blanks and a lower-case letter or
   * digit followed by an upper-case one is split.
   *
   * @param className the class name, e.g. {@code Bulk_Supplies}
   * @return the readable form, e.g. {@code Bulk Supplies}
   */
  @NotNull
  static String readable(@NotNull String className) {
    return CAMEL_BOUNDARY
        .matcher(className.replace('_', ' '))
        .replaceAll(" ")
        .replaceAll(" +", " ")
        .strip();
  }

  /**
   * Returns a group's English name as the catalogue states it.
   *
   * @param group the group
   * @return the display name with its origin
   */
  @NotNull
  private static P4kSourced<String> catalogueEnglish(@NotNull P4kResourceGroupDto group) {
    return P4kSourced.of(group.displayName(), group.displayNameOrigin());
  }

  /**
   * Returns a group's German name as the catalogue states it.
   *
   * @param group the group
   * @return the German name with the origin of the localised name
   */
  @NotNull
  private static P4kSourced<String> catalogueGerman(@NotNull P4kResourceGroupDto group) {
    return P4kSourced.of(
        P4kLocalisedText.deOf(group.name()), P4kLocalisedText.originOf(group.name()));
  }

  /**
   * Looks a group's written name up, falling back to the catalogue's name for a group without a
   * GUID.
   *
   * @param names the written names per GUID
   * @param group the group
   * @param name the catalogue's name
   * @return the written name
   */
  @NotNull
  private static P4kSourced<String> written(
      @NotNull Map<UUID, P4kSourced<String>> names,
      @NotNull P4kResourceGroupDto group,
      @NotNull P4kSourced<String> name) {
    UUID guid = group.parsedGuid();
    return guid == null ? name : names.getOrDefault(guid, name);
  }

  /**
   * Gives every group of a repeated name but the one of the lowest GUID its readable class name in
   * parentheses.
   *
   * @param groups the groups
   * @param name reads a group's name in one language with its origin
   * @return the written name per group GUID; groups without a name or a GUID are left out
   */
  @NotNull
  private static Map<UUID, P4kSourced<String>> distinct(
      @NotNull List<P4kResourceGroupDto> groups,
      @NotNull Function<P4kResourceGroupDto, P4kSourced<String>> name) {
    Map<String, List<Named>> byName = new LinkedHashMap<>();
    for (P4kResourceGroupDto group : groups) {
      UUID guid = group.parsedGuid();
      P4kSourced<String> stated = name.apply(group);
      String text = stated.value();
      if (guid != null && text != null && !text.isBlank()) {
        byName
            .computeIfAbsent(P4kMatchKeys.fold(text), _ -> new ArrayList<>())
            .add(new Named(group, guid, text, stated.origin()));
      }
    }
    Map<UUID, P4kSourced<String>> written = new HashMap<>();
    byName
        .values()
        .forEach(namesakes -> {
          List<Named> ordered =
              namesakes.stream()
                  .sorted(Comparator.comparing(named -> named.guid().toString()))
                  .toList();
          for (int index = 0; index < ordered.size(); index++) {
            Named named = ordered.get(index);
            String className = named.group().className();
            written.put(
                named.guid(),
                index == 0 || className == null || className.isBlank()
                    ? new P4kSourced<>(named.text(), named.origin())
                    : new P4kSourced<>(
                        named.text().strip() + " (" + readable(className) + ")",
                        named.origin().and(named.group().identityOrigin())));
          }
        });
    return written;
  }

  /**
   * A group's name in one language.
   *
   * @param group the group
   * @param guid the group's GUID
   * @param text the catalogue's name
   * @param origin the name's origin
   */
  private record Named(
      @NotNull P4kResourceGroupDto group,
      @NotNull UUID guid,
      @NotNull String text,
      @NotNull P4kValueOrigin origin) {}
}

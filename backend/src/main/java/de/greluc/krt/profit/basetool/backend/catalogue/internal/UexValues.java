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

import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kGuids;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;
import org.jetbrains.annotations.UnmodifiableView;
import org.springframework.util.StringUtils;

/**
 * Shared normalisers for raw UEX catalogue API values. The two 0/1-flag conversions differ in how
 * an absent flag is treated and are intentionally separate methods.
 */
@Slf4j
public final class UexValues {

  /** The highest inventory grade UEX reports: a full stock (REQ-TRADE-003). */
  private static final int MAX_INVENTORY_GRADE = 7;

  /** Longest game version that is stored. */
  private static final int MAX_GAME_VERSION_LENGTH = 32;

  private UexValues() {}

  /**
   * The crew complement UEX serves for a vehicle, split into its two bounds.
   *
   * @param min the smallest crew the vehicle can be operated with, or {@code null} when UEX carried
   *     nothing parseable
   * @param max the largest crew it supports; equal to {@code min} when UEX states a single number
   */
  public record CrewRange(@Nullable Integer min, @Nullable Integer max) {

    /** The answer for a vehicle whose {@code crew} field is absent, blank or unparseable. */
    static final CrewRange UNKNOWN = new CrewRange(null, null);
  }

  /**
   * Splits UEX's compact {@code crew} string ({@code "1"} or {@code "1,2"}) into its min / max
   * bounds (ADR-0148).
   *
   * <p>Anything unparseable yields {@link CrewRange#UNKNOWN} rather than a half-filled range;
   * bounds past the second are ignored.
   *
   * @param crew the raw {@code crew} value, or {@code null}
   * @return the parsed bounds, or {@link CrewRange#UNKNOWN} when nothing parseable was carried
   */
  public static CrewRange parseCrew(@Nullable String crew) {
    if (!StringUtils.hasText(crew)) {
      return CrewRange.UNKNOWN;
    }
    String[] parts = crew.split(",", -1);
    try {
      int min = Integer.parseInt(parts[0].trim());
      int max = parts.length > 1 ? Integer.parseInt(parts[1].trim()) : min;
      return new CrewRange(min, Math.max(min, max));
    } catch (NumberFormatException _) {
      log.debug("Non-numeric UEX crew value '{}' — leaving crew_min / crew_max null", crew);
      return CrewRange.UNKNOWN;
    }
  }

  /**
   * Splits a UEX id list ({@code "18,25,73,75"}) into its ids, in order and without repeats.
   *
   * <p>Blank or non-numeric entries are skipped; an absent or blank list yields no ids.
   *
   * @param csv the raw comma-separated value, or {@code null}
   * @return the parsed ids
   */
  @NotNull
  @UnmodifiableView
  public static Set<Integer> parseIdList(@Nullable String csv) {
    if (!StringUtils.hasText(csv)) {
      return Set.of();
    }
    Set<Integer> ids = new LinkedHashSet<>();
    for (String part : csv.split(",", -1)) {
      String trimmed = part.trim();
      if (trimmed.isEmpty()) {
        continue;
      }
      try {
        ids.add(Integer.parseInt(trimmed));
      } catch (NumberFormatException _) {
        log.debug("Skipping non-numeric UEX id '{}' in list '{}'", trimmed, csv);
      }
    }
    return Collections.unmodifiableSet(ids);
  }

  /**
   * Parses UEX's comma-separated SCU container list ({@code "1,2,4,8,16,24,32"}) into its sizes.
   *
   * <p>A list with any non-numeric entry is dropped whole rather than half-parsed.
   *
   * @param sizes the raw {@code container_sizes} value, or {@code null}
   * @return the sizes in UEX order, or {@code null} when the value is absent, blank or unparseable
   */
  public static @Nullable @Unmodifiable List<Integer> parseContainerSizes(@Nullable String sizes) {
    if (!StringUtils.hasText(sizes)) {
      return null;
    }
    String[] parts = sizes.split(",", -1);
    List<Integer> parsed = new ArrayList<>(parts.length);
    try {
      for (String part : parts) {
        parsed.add(Integer.parseInt(part.trim()));
      }
      return List.copyOf(parsed);
    } catch (NumberFormatException _) {
      log.debug("Non-numeric UEX container_sizes value '{}' — leaving it null", sizes);
      return null;
    }
  }

  /**
   * Reads a game version as UEX names it, such as {@code "4.10.3"}.
   *
   * @param version the raw value, or {@code null}
   * @return the version without surrounding blanks, or {@code null} when it is absent, blank or
   *     longer than {@value #MAX_GAME_VERSION_LENGTH} characters
   */
  @Contract("null -> null")
  public static @Nullable String parseGameVersion(@Nullable String version) {
    if (!StringUtils.hasText(version)) {
      return null;
    }
    String trimmed = version.strip();
    return trimmed.length() > MAX_GAME_VERSION_LENGTH ? null : trimmed;
  }

  /**
   * Admits a size in SCU. UEX reports 0 where it knows none.
   *
   * @param scu the raw value, or {@code null}
   * @return the size, or {@code null} when it is absent or not positive
   */
  @Contract("null -> null")
  public static @Nullable Integer asSizeOrNull(@Nullable Integer scu) {
    return scu == null || scu <= 0 ? null : scu;
  }

  /**
   * Admits UEX's inventory grade of one side of a commodity price ({@code status_buy}, {@code
   * status_sell}), 0 for a side that is not traded up to 7 for a full stock (REQ-TRADE-003).
   *
   * @param status the raw value, or {@code null}
   * @return the grade, or {@code null} when the value is absent or outside 0-7
   */
  @Contract("null -> null")
  public static @Nullable Integer parseInventoryGrade(@Nullable Integer status) {
    if (status == null) {
      return null;
    }
    if (status < 0 || status > MAX_INVENTORY_GRADE) {
      log.debug(
          "UEX inventory grade {} outside 0-{} - leaving it null", status, MAX_INVENTORY_GRADE);
      return null;
    }
    return status;
  }

  /**
   * Normalises a UEX 0/1 integer flag into a {@link Boolean}, treating an absent flag as {@code
   * false} ("not set" ≡ off). Use this on surfaces that do not distinguish "UEX omitted the flag"
   * from "UEX carried 0".
   *
   * @param flag the UEX-style 0/1 integer, or {@code null}
   * @return {@code true} iff {@code flag} equals 1, {@code false} otherwise (including {@code
   *     null})
   */
  public static Boolean asBooleanOrFalse(@Nullable Integer flag) {
    return flag != null && flag == 1;
  }

  /**
   * Normalises a UEX 0/1 integer flag into a {@link Boolean}, preserving the distinction between
   * {@code null} (UEX did not carry the flag) and {@code false} (UEX carried 0). Use this where the
   * absent-vs-zero difference is meaningful.
   *
   * @param flag the UEX-style 0/1 integer, or {@code null}
   * @return {@code true} iff {@code flag} equals 1, {@code false} for 0, {@code null} for a {@code
   *     null} input
   */
  @Contract("null -> null")
  public static @Nullable Boolean asBooleanOrNull(@Nullable Integer flag) {
    if (flag == null) {
      return null;
    }
    return flag == 1;
  }

  /**
   * Parses a UEX-emitted UUID string, tolerating the empty/blank strings UEX returns for a large
   * fraction of rows (concepts, retired variants, flavour categories) by returning {@code null}
   * instead of throwing. A malformed non-blank value is logged at debug and likewise skipped; the
   * parsing rule is {@link P4kGuids#parse}.
   *
   * @param raw the raw UUID string from a UEX DTO, or {@code null}
   * @return the parsed UUID, or {@code null} for empty / blank / malformed input
   */
  public static @Nullable UUID parseUuid(@Nullable String raw) {
    UUID parsed = P4kGuids.parse(raw);
    if (parsed == null && StringUtils.hasText(raw)) {
      log.debug("Skipping malformed UEX uuid '{}'.", raw);
    }
    return parsed;
  }
}

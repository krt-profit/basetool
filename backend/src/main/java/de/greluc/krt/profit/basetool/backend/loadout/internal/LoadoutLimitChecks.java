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

import de.greluc.krt.profit.basetool.backend.loadout.api.ErkulLink;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutLimits;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutProblemCode;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutRefusedException;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutReportProblemCode;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutReportRefusedException;
import de.greluc.krt.profit.basetool.backend.loadout.api.SlotAssignmentDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.SlotEntryRequest;
import java.util.List;
import java.util.function.Function;
import java.util.function.IntPredicate;
import java.util.regex.Pattern;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Holds the limits of what a member types and sends, for every caller of the module; the web checks
 * the same ones before (REQ-LOADOUT-025).
 */
final class LoadoutLimitChecks {

  private static final Pattern LINK = Pattern.compile(ErkulLink.PATTERN, Pattern.CASE_INSENSITIVE);

  /** The control characters a note may hold. */
  private static final String LAYOUT = "\r\n\t";

  /** The controls that reorder the text around them: U+202A to U+202E and U+2066 to U+2069. */
  private static final Pattern REORDERING =
      Pattern.compile("[\\x{202A}-\\x{202E}\\x{2066}-\\x{2069}]");

  /**
   * Text without anything to see: white space, format characters such as the joiner of an emoji,
   * variation selectors and the letters that are blank by design.
   */
  private static final Pattern INVISIBLE =
      Pattern.compile(
          "[\\s\\p{Z}\\p{Cf}\\x{34F}\\x{115F}\\x{1160}\\x{17B4}\\x{17B5}\\x{180B}-\\x{180F}"
              + "\\x{2800}\\x{3164}\\x{FE00}-\\x{FE0F}\\x{FFA0}\\x{E0100}-\\x{E01EF}]*");

  private LoadoutLimitChecks() {}

  /**
   * Refuses a name no loadout can have.
   *
   * @param name the stripped name
   * @throws LoadoutRefusedException when it is missing, too long, shows nothing, or holds a control
   *     character or one that reorders the text around it
   */
  static void requireName(@Nullable String name) {
    require(
        name != null
            && isText(name, LoadoutLimits.MAX_NAME, _ -> false)
            && !REORDERING.matcher(name).find()
            && !INVISIBLE.matcher(name).matches(),
        LoadoutProblemCode.LOADOUT_NAME_NOT_ALLOWED);
  }

  /**
   * Refuses a link that leads elsewhere than to Erkul.
   *
   * @param link the stripped link, or {@code null} for none
   * @throws LoadoutRefusedException when it is no such link or too long
   */
  static void requireLink(@Nullable String link) {
    require(
        link == null || (link.length() <= ErkulLink.MAX_LENGTH && LINK.matcher(link).matches()),
        LoadoutProblemCode.LOADOUT_LINK_NOT_ALLOWED);
  }

  /**
   * Refuses the text of a note out of its bounds.
   *
   * @param text the stripped text
   * @throws LoadoutRefusedException when it is missing, blank, too long or holds a control
   *     character that is no line break or tab
   */
  static void requireNote(@Nullable String text) {
    require(
        isText(text, LoadoutLimits.MAX_NOTE, LoadoutLimitChecks::isLayout),
        LoadoutProblemCode.LOADOUT_NOTE_NOT_ALLOWED);
  }

  /**
   * Refuses a write that does not carry the counter its caller last saw.
   *
   * @param version the counter
   * @throws LoadoutRefusedException when it is missing or negative
   */
  static void requireVersion(@Nullable Long version) {
    require(version != null && version >= 0, LoadoutProblemCode.LOADOUT_VERSION_MISSING);
  }

  /**
   * Refuses settings that lack a slot or name more slots than any ship has.
   *
   * @param entries the slots to set
   * @param assignments who fires the assigned top mounts
   * @throws LoadoutRefusedException when a list, a slot, its path or its assignment is missing, or
   *     there are too many
   */
  static void requireSettings(
      @Nullable List<SlotEntryRequest> entries, @Nullable List<SlotAssignmentDto> assignments) {
    requireSlots(paths(entries, SlotEntryRequest::slot));
    requireSlots(paths(assignments, SlotAssignmentDto::slot));
    LoadoutRefusals undecided = new LoadoutRefusals();
    for (SlotAssignmentDto assignment :
        assignments == null ? List.<SlotAssignmentDto>of() : assignments) {
      if (assignment.assignment() == null) {
        undecided.add(LoadoutProblemCode.LOADOUT_REQUEST_INCOMPLETE, assignment.slot());
      }
    }
    undecided.throwIfAny();
  }

  /**
   * Refuses the text of a report out of its bounds.
   *
   * @param text the stripped text, or {@code null} for none
   * @throws LoadoutReportRefusedException when it is too long, or holds a control character but
   *     line breaks and tabs or one that reorders the text around it
   */
  static void requireReportText(@Nullable String text) {
    if (text != null
        && (!isText(text, LoadoutShareReportRequest.MAX_TEXT, LoadoutLimitChecks::isLayout)
            || REORDERING.matcher(text).find())) {
      throw new LoadoutReportRefusedException(
          LoadoutReportProblemCode.LOADOUT_REPORT_TEXT_NOT_ALLOWED);
    }
  }

  /**
   * Refuses paths that name no slot or more slots than any ship has.
   *
   * @param paths the paths
   * @throws LoadoutRefusedException when the list or a path is missing or blank, there are too
   *     many, or a path is longer than any slot has
   */
  static void requireSlots(@Nullable List<@Nullable String> paths) {
    if (paths == null) {
      throw new LoadoutRefusedException(LoadoutProblemCode.LOADOUT_REQUEST_INCOMPLETE);
    }
    requireCount(paths.size());
    require(
        paths.stream().noneMatch(path -> path == null || path.isBlank()),
        LoadoutProblemCode.LOADOUT_REQUEST_INCOMPLETE);
    require(
        paths.stream()
            .noneMatch(path -> path != null && path.length() > LoadoutLimits.MAX_SLOT_PATH),
        LoadoutProblemCode.LOADOUT_SLOT_NOT_SETTABLE);
  }

  /**
   * Refuses more slots than any ship has.
   *
   * @param slots the number of slots
   * @throws LoadoutRefusedException when there are too many
   */
  static void requireCount(int slots) {
    require(slots <= LoadoutLimits.MAX_ENTRIES, LoadoutProblemCode.LOADOUT_TOO_MANY_SLOTS);
  }

  private static <T> @Nullable List<@Nullable String> paths(
      @Nullable List<T> settings, @NotNull Function<T, String> path) {
    return settings == null
        ? null
        : settings.stream().map(setting -> setting == null ? null : path.apply(setting)).toList();
  }

  private static boolean isLayout(int sign) {
    return LAYOUT.indexOf(sign) >= 0;
  }

  private static boolean isText(
      @Nullable String text, int longest, @NotNull IntPredicate allowedControl) {
    return text != null
        && !text.isBlank()
        && text.length() <= longest
        && text.chars()
            .allMatch(sign -> !Character.isISOControl(sign) || allowedControl.test(sign));
  }

  private static void require(boolean held, @NotNull LoadoutProblemCode code) {
    if (!held) {
      throw new LoadoutRefusedException(code);
    }
  }
}

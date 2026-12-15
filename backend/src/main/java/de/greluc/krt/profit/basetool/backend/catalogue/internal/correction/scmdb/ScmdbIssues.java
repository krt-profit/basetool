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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.scmdb;

import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kGuids;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

/**
 * The scmdb corrections file as the Basetool reads it: the entries of the mapped sections and the
 * number of entries of every section (REQ-P4K-097).
 *
 * @param entries the entries of the mapped sections, by section and in file order within one
 * @param counts the entries per section
 */
public record ScmdbIssues(
    @NotNull @Unmodifiable List<ScmdbEntry> entries,
    @NotNull @Unmodifiable Map<ScmdbSection, Integer> counts) {

  /** The most entries one section may hold. */
  static final int MAX_ENTRIES_PER_SECTION = 5_000;

  /** A key the file uses for its own explanations rather than for an entry starts with this. */
  private static final String COMMENT_PREFIX = "_";

  /** Reads the file. */
  private static final ObjectMapper MAPPER = JsonMapper.builder().build();

  /**
   * Copies the entries and the counts.
   *
   * @param entries the entries
   * @param counts the counts
   */
  public ScmdbIssues {
    entries = List.copyOf(entries);
    counts = Map.copyOf(counts);
  }

  /**
   * Reads a corrections file.
   *
   * @param json the file's text
   * @return the entries and counts
   * @throws ScmdbReadException when the text is no JSON object, a section is no object, or a
   *     section holds more than {@value #MAX_ENTRIES_PER_SECTION} entries
   */
  @NotNull
  static ScmdbIssues read(@NotNull String json) {
    JsonNode root;
    try {
      root = MAPPER.readTree(json);
    } catch (JacksonException e) {
      throw new ScmdbReadException("The scmdb corrections file is no JSON.", e);
    }
    if (!root.isObject()) {
      throw new ScmdbReadException("The scmdb corrections file is no JSON object.", null);
    }
    List<ScmdbEntry> entries = new ArrayList<>();
    Map<ScmdbSection, Integer> counts = new EnumMap<>(ScmdbSection.class);
    for (ScmdbSection section : ScmdbSection.values()) {
      JsonNode node = root.path(section.getFileKey());
      if (node.isMissingNode() || node.isNull()) {
        counts.put(section, 0);
        continue;
      }
      if (!node.isObject()) {
        throw new ScmdbReadException("The scmdb section " + section + " is no object.", null);
      }
      int count = 0;
      for (Map.Entry<String, JsonNode> field : node.properties()) {
        if (field.getKey().startsWith(COMMENT_PREFIX)) {
          continue;
        }
        if (++count > MAX_ENTRIES_PER_SECTION) {
          throw new ScmdbReadException("The scmdb section " + section + " is too long.", null);
        }
        if (section.isMapped()) {
          entries.add(entry(section, field.getKey(), field.getValue()));
        }
      }
      counts.put(section, count);
    }
    return new ScmdbIssues(entries, counts);
  }

  /**
   * Counts the entries of a section.
   *
   * @param section the section
   * @return the count, 0 for a section the file lacks
   */
  public int count(@NotNull ScmdbSection section) {
    return counts.getOrDefault(section, 0);
  }

  /**
   * Reads one entry of a mapped section.
   *
   * @param section the section
   * @param key the entry's key
   * @param value the entry
   * @return the entry
   */
  @NotNull
  private static ScmdbEntry entry(
      @NotNull ScmdbSection section, @NotNull String key, @NotNull JsonNode value) {
    JsonNode expected = value.path("expected");
    return new ScmdbEntry(
        section,
        guid(key),
        text(value.path("kind")),
        text(value.path("slot")),
        text(value.path("propertyKey")),
        expected.isObject() ? expected : null,
        text(value.path("note")));
  }

  /**
   * Reads a key as a GUID in the canonical form.
   *
   * @param key the key
   * @return the GUID, or {@code null} when the key is none
   */
  @Nullable
  private static UUID guid(@NotNull String key) {
    return P4kGuids.parse(key);
  }

  /**
   * Reads a text value.
   *
   * @param node the node
   * @return its text, or {@code null} when it is no non-blank string
   */
  @Nullable
  private static String text(@NotNull JsonNode node) {
    return node.isString() && !node.stringValue().isBlank() ? node.stringValue() : null;
  }
}

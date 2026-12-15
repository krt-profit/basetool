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

import de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.P4kCorrectionPath;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.P4kCorrectionValues;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kBlueprintDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCatalogue;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kGameplayPropertyDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kGuids;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kManufacturerDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kRecord;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

/**
 * Maps the entries of scmdb's set onto addresses of the parsed export (REQ-P4K-098).
 *
 * <p>An entity entry names the item's attach type ({@code type}) and manufacturer, found by its
 * English name or code; its {@code cgItemType} follows the attach type and maps only with it. A
 * blueprint entry names the blueprint's English name ({@code kind = label}), its produced item
 * ({@code kind = entity}), or the start and end value of the one modifier of a gameplay property in
 * a slot, both matched without case. An entry maps whole or not at all; an entry whose record the
 * export does not list, or that names no value, rests. A value the export already carries yields no
 * target.
 */
@Component
@RequiredArgsConstructor
public class ScmdbMapper {

  /** The prefix of a gameplay property's class name before scmdb's property key. */
  static final String PROPERTY_PREFIX = "GPP_";

  /** The kind of a blueprint entry that renames the blueprint. */
  static final String LABEL = "label";

  /** The kind of a blueprint entry that points the blueprint at another item. */
  static final String ENTITY = "entity";

  /** Writes a value as JSON. */
  private static final ObjectMapper MAPPER = JsonMapper.builder().build();

  private final P4kCorrectionValues values;

  /**
   * Maps a set onto an export.
   *
   * @param issues the set
   * @param raw the export as the reader parsed it
   * @return the targets and the unmapped entries
   */
  @NotNull
  public ScmdbMapping map(@NotNull ScmdbIssues issues, @NotNull P4kCatalogue raw) {
    Map<UUID, P4kRecord> items = byGuid(raw.records(P4kKind.ITEM));
    Map<UUID, P4kRecord> blueprints = byGuid(raw.records(P4kKind.BLUEPRINT));
    Map<String, Set<String>> manufacturers = manufacturers(raw.manufacturers());
    List<ScmdbMapping.Target> targets = new ArrayList<>();
    List<ScmdbMapping.Unmapped> unmapped = new ArrayList<>();
    for (ScmdbEntry entry : issues.entries()) {
      UUID guid = entry.guid();
      JsonNode expected = entry.expected();
      if (guid == null || expected == null) {
        continue;
      }
      boolean entity = entry.section() == ScmdbSection.ENTITY;
      P4kKind kind = entity ? P4kKind.ITEM : P4kKind.BLUEPRINT;
      P4kRecord record = (entity ? items : blueprints).get(guid);
      if (record == null) {
        continue;
      }
      List<Field> fields =
          entity
              ? entityFields(expected, manufacturers)
              : blueprintFields(entry, expected, (P4kBlueprintDto) record, raw);
      List<ScmdbMapping.Target> mapped =
          fields == null ? null : resolve(entry, kind, record, guid, fields);
      if (mapped == null) {
        unmapped.add(new ScmdbMapping.Unmapped(entry, kind, record));
      } else {
        targets.addAll(mapped);
      }
    }
    return new ScmdbMapping(targets, unmapped);
  }

  /**
   * Resolves an entry's fields against its record.
   *
   * @param entry the entry
   * @param kind the record's kind
   * @param record the record
   * @param guid the record's GUID
   * @param fields the fields the entry names
   * @return the targets whose value differs from the export's, {@code null} when a field reaches no
   *     correctable value or its value does not fit the field
   */
  @Nullable
  private List<ScmdbMapping.Target> resolve(
      @NotNull ScmdbEntry entry,
      @NotNull P4kKind kind,
      @NotNull P4kRecord record,
      @NotNull UUID guid,
      @NotNull List<Field> fields) {
    List<ScmdbMapping.Target> mapped = new ArrayList<>(fields.size());
    for (Field field : fields) {
      try {
        P4kCorrectionPath path = P4kCorrectionPath.parse(field.path());
        String current = values.readRaw(kind, record, path, null);
        if (current == null) {
          return null;
        }
        String value = values.canonicalAt(kind, path, null, field.json());
        if (!value.equals(current)) {
          mapped.add(new ScmdbMapping.Target(entry, kind, record, guid, path, value));
        }
      } catch (IllegalArgumentException _) {
        return null;
      }
    }
    return mapped;
  }

  /**
   * Reads the fields of an entity entry.
   *
   * @param expected the values the entry names
   * @param manufacturers the manufacturer GUIDs by lower-case English name and code
   * @return the fields, {@code null} when the entry names a value the Basetool does not map
   */
  @Nullable
  private static List<Field> entityFields(
      @NotNull JsonNode expected, @NotNull Map<String, Set<String>> manufacturers) {
    List<Field> fields = new ArrayList<>();
    for (Map.Entry<String, JsonNode> value : expected.properties()) {
      JsonNode node = value.getValue();
      if (!node.isString() || node.stringValue().isBlank()) {
        return null;
      }
      switch (value.getKey()) {
        case "attachType" -> fields.add(new Field("type", json(node.stringValue())));
        case "cgItemType" -> {
          if (!expected.path("attachType").isString()) {
            return null;
          }
        }
        case "manufacturer" -> {
          Set<String> guids =
              manufacturers.getOrDefault(node.stringValue().toLowerCase(Locale.ROOT), Set.of());
          if (guids.size() != 1) {
            return null;
          }
          fields.add(new Field("manufacturerGuid", json(guids.iterator().next())));
        }
        default -> {
          return null;
        }
      }
    }
    return fields.isEmpty() ? null : fields;
  }

  /**
   * Reads the fields of a blueprint entry.
   *
   * @param entry the entry
   * @param expected the values the entry names
   * @param blueprint the blueprint as the export lists it
   * @param raw the export, for the gameplay properties
   * @return the fields, {@code null} when the entry names a value the Basetool does not map
   */
  @Nullable
  private static List<Field> blueprintFields(
      @NotNull ScmdbEntry entry,
      @NotNull JsonNode expected,
      @NotNull P4kBlueprintDto blueprint,
      @NotNull P4kCatalogue raw) {
    String entryKind = entry.entryKind();
    if (LABEL.equals(entryKind)) {
      JsonNode name = expected.path("name");
      return expected.size() == 1 && name.isString() && !name.stringValue().isBlank()
          ? List.of(new Field("name.en", json(name.stringValue())))
          : null;
    }
    if (ENTITY.equals(entryKind)) {
      return producedItem(expected);
    }
    String slot = entry.slot();
    String propertyKey = entry.propertyKey();
    if (entryKind != null || slot == null || propertyKey == null) {
      return null;
    }
    Set<String> properties = propertyGuids(raw, propertyKey);
    return properties.isEmpty() ? null : modifier(expected, blueprint, slot, properties);
  }

  /**
   * Reads the produced item a blueprint entry of kind {@code entity} names; its name goes with the
   * item.
   *
   * @param expected the values the entry names
   * @return the field, {@code null} when the entry names no item GUID or another value
   */
  @Nullable
  private static List<Field> producedItem(@NotNull JsonNode expected) {
    JsonNode entityClass = expected.path("entityClass");
    for (String key : expected.propertyNames()) {
      if (!key.equals("entityClass") && !key.equals("name")) {
        return null;
      }
    }
    UUID guid = entityClass.isString() ? P4kGuids.parse(entityClass.stringValue()) : null;
    return guid == null ? null : List.of(new Field("producedItemGuid", json(guid.toString())));
  }

  /**
   * Reads the modifier values a blueprint entry names.
   *
   * @param expected the values the entry names
   * @param blueprint the blueprint
   * @param slot the slot, matched without case
   * @param properties the GUIDs of the gameplay property
   * @return the fields, {@code null} when the slot and property name no single one-range modifier
   *     or the entry names another value
   */
  @Nullable
  private static List<Field> modifier(
      @NotNull JsonNode expected,
      @NotNull P4kBlueprintDto blueprint,
      @NotNull String slot,
      @NotNull Set<String> properties) {
    String path = ScmdbModifierSearch.find(blueprint, slot, properties);
    if (path == null) {
      return null;
    }
    List<Field> fields = new ArrayList<>();
    for (Map.Entry<String, JsonNode> value : expected.properties()) {
      String component =
          switch (value.getKey()) {
            case "modifierAtStart" -> "atStart";
            case "modifierAtEnd" -> "atEnd";
            default -> null;
          };
      if (component == null || !value.getValue().isNumber()) {
        return null;
      }
      fields.add(new Field(path + ".ranges[0]." + component, value.getValue().toString()));
    }
    return fields.isEmpty() ? null : fields;
  }

  /**
   * Finds the GUIDs of the gameplay property scmdb names by key.
   *
   * @param raw the export
   * @param key the property key, e.g. {@code armor_damagemitigation}
   * @return the GUIDs of the properties whose class name is the key, with or without {@value
   *     #PROPERTY_PREFIX}, matched without case
   */
  @NotNull
  private static Set<String> propertyGuids(@NotNull P4kCatalogue raw, @NotNull String key) {
    Set<String> guids = new HashSet<>();
    for (P4kGameplayPropertyDto property : raw.crafting().gameplayProperties().values()) {
      String className = property.className();
      if (property.guid() != null
          && className != null
          && (className.equalsIgnoreCase(PROPERTY_PREFIX + key)
              || className.equalsIgnoreCase(key))) {
        guids.add(property.guid());
      }
    }
    return guids;
  }

  /**
   * Indexes the manufacturers by English name and code in lower case.
   *
   * @param manufacturers the export's manufacturers
   * @return the GUIDs by name or code
   */
  @NotNull
  private static Map<String, Set<String>> manufacturers(
      @NotNull List<P4kManufacturerDto> manufacturers) {
    Map<String, Set<String>> byName = new HashMap<>();
    for (P4kManufacturerDto manufacturer : manufacturers) {
      String guid = manufacturer.guid();
      if (guid == null) {
        continue;
      }
      String name = manufacturer.name() == null ? null : manufacturer.name().en();
      for (String key : new String[] {name, manufacturer.code().value()}) {
        if (key != null && !key.isBlank()) {
          byName.computeIfAbsent(key.toLowerCase(Locale.ROOT), _ -> new HashSet<>()).add(guid);
        }
      }
    }
    return byName;
  }

  /**
   * Indexes records by GUID.
   *
   * @param records the records
   * @return the records with a GUID
   */
  @NotNull
  private static Map<UUID, P4kRecord> byGuid(@NotNull Collection<? extends P4kRecord> records) {
    Map<UUID, P4kRecord> byGuid = new HashMap<>();
    for (P4kRecord record : records) {
      UUID guid = record.parsedGuid();
      if (guid != null) {
        byGuid.put(guid, record);
      }
    }
    return byGuid;
  }

  /**
   * Writes a text as a JSON string.
   *
   * @param text the text
   * @return the JSON string
   */
  @NotNull
  private static String json(@NotNull String text) {
    return MAPPER.writeValueAsString(text);
  }

  /**
   * A field an entry names.
   *
   * @param path the field path within the record
   * @param json the value as JSON
   */
  private record Field(@NotNull String path, @NotNull String json) {}
}

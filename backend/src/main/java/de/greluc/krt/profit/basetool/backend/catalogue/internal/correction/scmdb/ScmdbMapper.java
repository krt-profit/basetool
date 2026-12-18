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
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kItemDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kRecord;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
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
 * <p>An entity entry names the item's attach type ({@code type}) and manufacturer, the brand {@link
 * ScmdbManufacturers} finds; its {@code cgItemType} follows the attach type and maps only with it.
 * A blueprint entry names the English name of the blueprint's produced item ({@code kind = label}),
 * since a blueprint is named through that item (REQ-P4K-027), the produced item itself ({@code kind
 * = entity}), or the start and end value of the one modifier of a gameplay property in a slot, both
 * matched without case. An entry maps whole or not at all; an entry whose corrected record the
 * export does not list, or that names no value, rests. A value the export already carries yields no
 * target.
 */
@Component
@RequiredArgsConstructor
public class ScmdbMapper {

  /** The prefix of a gameplay property's class name before scmdb's property key. */
  static final String PROPERTY_PREFIX = "GPP_";

  /** The kind of a blueprint entry that renames the blueprint's produced item. */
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
   * @param manufacturerNames the names of the Basetool's manufacturer rows by the P4K GUID each row
   *     holds
   * @return the targets and the unmapped entries
   */
  @NotNull
  public ScmdbMapping map(
      @NotNull ScmdbIssues issues,
      @NotNull P4kCatalogue raw,
      @NotNull Map<UUID, String> manufacturerNames) {
    Map<UUID, P4kRecord> items = byGuid(raw.records(P4kKind.ITEM));
    Map<UUID, P4kRecord> blueprints = byGuid(raw.records(P4kKind.BLUEPRINT));
    ScmdbManufacturers manufacturers =
        ScmdbManufacturers.of(raw.manufacturers(), manufacturerNames);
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
      Subject subject =
          entity
              ? new Subject(
                  kind, record, guid, entityFields(expected, (P4kItemDto) record, manufacturers))
              : blueprintSubject(entry, expected, (P4kBlueprintDto) record, guid, items, raw);
      if (subject == null) {
        continue;
      }
      List<Field> fields = subject.fields();
      List<ScmdbMapping.Target> mapped = fields == null ? null : resolve(entry, subject, fields);
      if (mapped == null) {
        unmapped.add(new ScmdbMapping.Unmapped(entry, kind, record));
      } else {
        targets.addAll(mapped);
      }
    }
    return new ScmdbMapping(targets, unmapped);
  }

  /**
   * Resolves an entry's fields against the record they correct.
   *
   * @param entry the entry
   * @param subject the corrected record
   * @param fields the fields the entry names there
   * @return the targets whose value differs from the export's, {@code null} when a field reaches no
   *     correctable value or its value does not fit the field
   */
  @Nullable
  private List<ScmdbMapping.Target> resolve(
      @NotNull ScmdbEntry entry, @NotNull Subject subject, @NotNull List<Field> fields) {
    List<ScmdbMapping.Target> mapped = new ArrayList<>(fields.size());
    for (Field field : fields) {
      try {
        P4kCorrectionPath path = P4kCorrectionPath.parse(field.path());
        String current = values.readRaw(subject.kind(), subject.record(), path, null);
        if (current == null) {
          return null;
        }
        String value = values.canonicalAt(subject.kind(), path, null, field.json());
        if (!value.equals(current)) {
          mapped.add(
              new ScmdbMapping.Target(
                  entry, subject.kind(), subject.record(), subject.guid(), path, value));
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
   * @param item the item the entry is about
   * @param manufacturers the export's brands
   * @return the fields, {@code null} when the entry names a value the Basetool does not map
   */
  @Nullable
  private static List<Field> entityFields(
      @NotNull JsonNode expected,
      @NotNull P4kItemDto item,
      @NotNull ScmdbManufacturers manufacturers) {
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
          UUID manufacturer =
              manufacturers.guidFor(
                  node.stringValue(), P4kGuids.parse(item.manufacturerGuid().value()));
          if (manufacturer == null) {
            return null;
          }
          fields.add(new Field("manufacturerGuid", json(manufacturer.toString())));
        }
        default -> {
          return null;
        }
      }
    }
    return fields.isEmpty() ? null : fields;
  }

  /**
   * Finds the record a blueprint entry corrects and the fields it names: a label entry corrects the
   * produced item, every other entry the blueprint.
   *
   * @param entry the entry
   * @param expected the values the entry names
   * @param blueprint the blueprint as the export lists it
   * @param guid the blueprint's GUID
   * @param items the export's items by GUID
   * @param raw the export, for the gameplay properties
   * @return the subject, {@code null} when the export does not list the produced item a label entry
   *     corrects
   */
  @Nullable
  private static Subject blueprintSubject(
      @NotNull ScmdbEntry entry,
      @NotNull JsonNode expected,
      @NotNull P4kBlueprintDto blueprint,
      @NotNull UUID guid,
      @NotNull Map<UUID, P4kRecord> items,
      @NotNull P4kCatalogue raw) {
    if (!LABEL.equals(entry.entryKind())) {
      return new Subject(
          P4kKind.BLUEPRINT, blueprint, guid, blueprintFields(entry, expected, blueprint, raw));
    }
    UUID produced = P4kGuids.parse(blueprint.producedItemGuid().value());
    if (produced == null) {
      return new Subject(P4kKind.BLUEPRINT, blueprint, guid, null);
    }
    P4kRecord item = items.get(produced);
    return item == null ? null : new Subject(P4kKind.ITEM, item, produced, label(expected));
  }

  /**
   * Reads the produced item's English name a label entry names.
   *
   * @param expected the values the entry names
   * @return the field, {@code null} when the entry names no name or another value
   */
  @Nullable
  private static List<Field> label(@NotNull JsonNode expected) {
    JsonNode name = expected.path("name");
    return expected.size() == 1 && name.isString() && !name.stringValue().isBlank()
        ? List.of(new Field("name.en", json(name.stringValue())))
        : null;
  }

  /**
   * Reads the fields of a blueprint entry that corrects the blueprint itself.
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

  /**
   * The record an entry corrects and the fields it names there.
   *
   * @param kind the record's kind
   * @param record the record
   * @param guid the record's GUID
   * @param fields the fields, {@code null} when the entry maps onto nothing
   */
  private record Subject(
      @NotNull P4kKind kind,
      @NotNull P4kRecord record,
      @NotNull UUID guid,
      @Nullable List<Field> fields) {}
}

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

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.UnaryOperator;
import java.util.regex.Pattern;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import tools.jackson.core.JsonPointer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * Derives from a valid catalogue what can be wrong with each of its values, by walking the tree
 * (REQ-P4K-003). Values at the same place of the rows of a dataset count as one {@link Place}.
 */
final class P4kCellFaults {

  /** The word no closed value set of the catalogue holds. */
  static final String UNKNOWN_WORD = "krtUnknownWord";

  /** The id no text of the catalogue has. */
  private static final String UNKNOWN_TEXT = "krtUnknownText";

  /** The field of a cell that tells whether its value comes from an encrypted source. */
  private static final String MARKER = "containsEncryptedSource";

  /** The name of the fault that marks a value as encrypted. */
  private static final String ENCRYPTED = "encrypted";

  /** The name of the fault that adds nothing to a list. */
  private static final String EMPTY_ENTRY = "bad entry: null";

  /** The name of the fault that states something where the catalogue states nothing. */
  private static final String FOR_NOTHING = "value for nothing";

  /** A number no value of the catalogue contains. */
  private static final String NUMBER = "424243";

  /** A text the source writes a number as. */
  private static final Pattern NUMERAL = Pattern.compile("-?\\d+(\\.\\d+)?");

  /** The name of a field that is a key, such as the size of a box. */
  private static final Pattern KEY = Pattern.compile("\\d+");

  /** The length of the text no bounded column holds. */
  private static final int LONG_TEXT = 5_000;

  /** The part of the catalogue that holds values of the run itself and no rows. */
  private static final String STAMP = "shipStorePledges.snapshot";

  /** The place of a row and of a field of it, as opposed to what is in such a field. */
  private static final Pattern IN_ROW =
      Pattern.compile("([^\\[]+\\[]|" + Pattern.quote(STAMP) + ")(\\.\\w+)?");

  /**
   * The rows other records link: an unreadable one leaves its links without a target, which counts
   * as no link.
   */
  private static final Pattern LINKED =
      Pattern.compile("definitions\\.(manufacturers|commodities)\\.rows\\[](\\.guid)?");

  /** The keys of the records that have no GUID, and the code a pledge finds its manufacturer by. */
  private static final Pattern NAMING =
      Pattern.compile(
          "shops\\[]\\.key|definitions\\.manufacturers\\.rows\\[]\\.code|shipStoreSlugs\\[]\\.(slug|rsiId)"
              + "|shipStorePledges\\.rows\\[]\\.(slug|rsiId|storeName)");

  /** The ids of the texts. */
  private static final Pattern TEXT_ID = Pattern.compile("texts\\.\\w+\\[]\\.id");

  /**
   * The words that tell which values of a row count: the name of another entry, and the type of an
   * item, which decides which of its values are stats.
   */
  private static final Pattern ENTRY_NAME =
      Pattern.compile(
          ".*\\.actionSourceValueOrdinal|.*\\.states=?\\[]=?\\.name"
              + "|definitions\\.items\\.rows\\[]\\.components=\\[]\\.value=\\.itemType");

  /** The numbers the import only calculates with. */
  private static final Pattern FACTOR =
      Pattern.compile(
          ".*\\.(launcherDamageMultiplier=|(full|zero)DamageRange=|perProjectile\\.\\w+="
              + "|damageResistance=\\.\\w+=\\.multiplier="
              + "|(m(in|ax)PermittedItemSize|interiorDimensions)=\\.\\w=)\\.finite");

  /**
   * The key of a port's name, which is not stored when it is encrypted; another text is no key
   * (REQ-P4K-040).
   */
  private static final Pattern PORT_NAME = Pattern.compile("loadouts\\[].*\\.displayNameKey");

  /** The states of a cell that tells what the source states. */
  private static final Set<String> READ = Set.of("present", "null", "absent");

  /** The parts of the catalogue that hold no value of a record. */
  private static final Set<String> HEAD = Set.of("source", "exportHealth", "completeness");

  private static final JsonMapper MAPPER = JsonMapper.builder().build();

  /** What a changed value may do to what is stored. */
  enum Effect {
    /** The value cannot be used, so everything stored stays and the report names the value. */
    KEEPS,

    /**
     * The export does not tell the value or tells where it comes from in another way, so everything
     * stored stays, and the report need not name it.
     */
    KEEPS_UNTOLD,

    /** The value is another usable one or says that there is none, so it may replace the stored. */
    MAY_REPLACE,

    /** The value is a word the import may not know, so a closed value may become unknown. */
    MAY_BE_UNKNOWN,

    /** The value is a usable key of another record, so any record may come, go or change. */
    MAY_RENAME
  }

  /**
   * One way to change a value.
   *
   * @param name the name for a failure
   * @param effect what the change may do
   * @param change makes the changed node of a copy of the node, {@code null} to remove it
   * @param states what may be stored instead, as Java, JSON and the database print it, empty for
   *     nothing; a value read as exactly this number may be replaced
   */
  record Fault(
      @NotNull String name,
      @NotNull Effect effect,
      @NotNull UnaryOperator<@Nullable JsonNode> change,
      @NotNull Set<String> states) {

    private Fault(
        @NotNull String name,
        @NotNull Effect effect,
        @NotNull UnaryOperator<@Nullable JsonNode> change) {
      this(name, effect, change, Set.of());
    }

    /** The same fault where another value may follow from it. */
    @NotNull
    private Fault replacing() {
      return new Fault(name, Effect.MAY_REPLACE, change, states);
    }

    /** The same fault in a key: a value that can be used names another record. */
    @NotNull
    private Fault renaming() {
      return switch (effect) {
        case KEEPS, KEEPS_UNTOLD -> this;
        case MAY_REPLACE, MAY_BE_UNKNOWN, MAY_RENAME ->
            new Fault(name, Effect.MAY_RENAME, change, states);
      };
    }

    /** The same fault in the id of a text, whose word must not be the id a record names. */
    @NotNull
    private Fault ofText() {
      return effect == Effect.MAY_BE_UNKNOWN ? word(name, UNKNOWN_TEXT) : this;
    }

    /**
     * The same fault in the key of a port's name: a word is no key, which an encrypted source may
     * state.
     */
    @NotNull
    private Fault ofPortName(boolean encrypted) {
      return switch (effect) {
        case MAY_BE_UNKNOWN ->
            new Fault(name, encrypted ? Effect.KEEPS_UNTOLD : Effect.KEEPS, change);
        case KEEPS_UNTOLD -> ENCRYPTED.equals(name) ? replacing() : this;
        case KEEPS, MAY_REPLACE, MAY_RENAME -> this;
      };
    }

    /**
     * Whether another value may follow from this fault.
     *
     * @return {@code false} when nobody can use what it states
     */
    boolean mayReplace() {
      return switch (effect) {
        case KEEPS, KEEPS_UNTOLD -> !states.isEmpty();
        case MAY_REPLACE, MAY_BE_UNKNOWN, MAY_RENAME -> true;
      };
    }

    /**
     * Whether this fault adds an entry that holds nothing to a list.
     *
     * @return {@code true} for a {@code null} entry
     */
    boolean isEmptyEntry() {
      return EMPTY_ENTRY.equals(name);
    }

    /**
     * Whether this fault states a value where the catalogue states none.
     *
     * @return {@code true} for a value of no use in the place of {@code null}
     */
    boolean isForNothing() {
      return FOR_NOTHING.equals(name);
    }

    /**
     * Whether a value was read as exactly the number this fault states.
     *
     * @param read the read value as text
     * @return {@code true} when the number stands in it
     */
    boolean isReadIn(@NotNull String read) {
      return effect == Effect.KEEPS && states.stream().anyMatch(read::contains);
    }
  }

  /**
   * A place in the rows of a dataset.
   *
   * @param path the place without list indexes and keys
   * @param pointers where the catalogue has a value there
   */
  record Place(@NotNull String path, @NotNull List<JsonPointer> pointers) {}

  /** Non-instantiable holder of static helpers. */
  private P4kCellFaults() {}

  /**
   * Lists the places of a catalogue that hold a value.
   *
   * @param root the envelope
   * @return the places in catalogue order, outer ones first
   */
  @NotNull
  static List<Place> places(@NotNull ObjectNode root) {
    Map<String, List<JsonPointer>> places = new LinkedHashMap<>();
    root.get("catalog")
        .properties()
        .forEach(part -> {
          if (!HEAD.contains(part.getKey())) {
            JsonPointer pointer =
                JsonPointer.empty().appendProperty("catalog").appendProperty(part.getKey());
            collect(part.getValue(), pointer, part.getKey(), places);
          }
        });
    return places.entrySet().stream()
        .map(place -> new Place(place.getKey(), place.getValue()))
        .toList();
  }

  private static void collect(
      @NotNull JsonNode node,
      @NotNull JsonPointer pointer,
      @NotNull String path,
      @NotNull Map<String, List<JsonPointer>> places) {
    if (path.indexOf('[') >= 0 || path.startsWith(STAMP)) {
      places.computeIfAbsent(path, _ -> new ArrayList<>()).add(pointer);
    }
    if (isCell(node)) {
      JsonNode value = node.get("value");
      if (value.isObject() || value.isArray()) {
        collect(value, pointer.appendProperty("value"), path + "=", places);
      }
    } else if (node.isArray()) {
      for (int index = 0; index < node.size(); index++) {
        collect(node.get(index), pointer.appendIndex(index), path + "[]", places);
      }
    } else {
      node.properties()
          .forEach(field ->
              collect(
                  field.getValue(),
                  pointer.appendProperty(field.getKey()),
                  path + (KEY.matcher(field.getKey()).matches() ? "[]" : "." + field.getKey()),
                  places));
    }
  }

  /**
   * Lists what can be wrong with a value. A field an object lacks counts for the fields of a row
   * only: the shape of a nested value is not checked. A cell the catalogue cannot read anyway can
   * only be read as one without a value.
   *
   * @param path the place of the value
   * @param node the value as stored, a sourced cell or a plain node
   * @return the faults
   */
  @NotNull
  static List<Fault> faults(@NotNull String path, @NotNull JsonNode node) {
    List<Fault> faults = new ArrayList<>();
    if (IN_ROW.matcher(path).matches()) {
      faults.add(new Fault("missing", Effect.KEEPS_UNTOLD, _ -> null));
    }
    faults.addAll(ofNode(node));
    boolean encrypted = node.path(MARKER).booleanValue(false);
    return faults.stream().map(fault -> at(path, fault, encrypted)).toList();
  }

  /** What a fault does at a place where it does more than its value tells. */
  @NotNull
  private static Fault at(@NotNull String path, @NotNull Fault fault, boolean encrypted) {
    if (NAMING.matcher(path).matches()) {
      return fault.renaming();
    }
    if (TEXT_ID.matcher(path).matches()) {
      return fault.ofText();
    }
    if (PORT_NAME.matcher(path).matches()) {
      return fault.ofPortName(encrypted);
    }
    boolean replaces =
        LINKED.matcher(path).matches()
            || ENTRY_NAME.matcher(path).matches() && fault.effect() == Effect.MAY_BE_UNKNOWN
            || FACTOR.matcher(path).matches() && !fault.states().isEmpty();
    return replaces ? fault.replacing() : fault;
  }

  @NotNull
  private static List<Fault> ofNode(@NotNull JsonNode node) {
    List<Fault> faults = new ArrayList<>();
    if (isCell(node) && !READ.contains(node.get("state").asString())) {
      faults.add(state("absent", Effect.MAY_REPLACE));
    } else if (isCell(node)) {
      faults.add(state("unreadable", Effect.KEEPS));
      faults.add(state("absent", Effect.MAY_REPLACE));
      faults.add(
          new Fault(ENCRYPTED, Effect.KEEPS_UNTOLD, cell -> ((ObjectNode) cell).put(MARKER, true)));
      for (Fault fault : ofValue(node.get("value"))) {
        faults.add(
            new Fault(
                fault.name(),
                fault.effect(),
                cell -> {
                  JsonNode changed = fault.change().apply(cell.get("value").deepCopy());
                  return ((ObjectNode) cell).put("state", "present").set("value", changed);
                },
                fault.states()));
      }
    } else {
      faults.addAll(ofValue(node));
    }
    return faults;
  }

  @NotNull
  private static Fault state(@NotNull String state, @NotNull Effect effect) {
    return new Fault(
        state, effect, cell -> ((ObjectNode) cell).put("state", state).putNull("value"));
  }

  @NotNull
  private static List<Fault> ofValue(@NotNull JsonNode value) {
    List<Fault> faults = new ArrayList<>();
    if (value.isNull()) {
      faults.add(json(FOR_NOTHING, Effect.KEEPS, "[true]"));
      return faults;
    }
    faults.add(json("JSON null", Effect.MAY_REPLACE, "null"));
    if (value.isNumber()) {
      faults.add(json("word for a number", Effect.KEEPS, "\"NaN\""));
      faults.add(number("fraction", "1.53125", "1.531"));
      faults.add(number("1e30", "1e30", "1.0E30", "1E+30"));
      faults.add(number("beyond long", "9223372036854775808", "9.223372036854776E18"));
      faults.add(stating("negative", Effect.MAY_REPLACE, "-3", "-3"));
    } else if (value.isString()) {
      faults.add(
          NUMERAL.matcher(value.asString()).matches()
              ? number("number for a numeral", NUMBER)
              : json("number for a text", Effect.KEEPS, NUMBER));
      faults.add(json("object for a text", Effect.KEEPS, "{\"unexpected\":true}"));
      faults.add(word("unknown word", UNKNOWN_WORD));
      faults.add(word("long text", "krt".repeat(LONG_TEXT / 3)));
    } else if (value.isBoolean()) {
      faults.add(json("number for a boolean", Effect.KEEPS, "5"));
    } else if (value.isArray()) {
      faults.add(json("number for a list", Effect.KEEPS, "5"));
      faults.add(
          value.path(0).isNumber()
              ? entry("bad entry: word", '"' + UNKNOWN_WORD + '"')
              : entry("bad entry: number", NUMBER));
      faults.add(entry(EMPTY_ENTRY, "null"));
      faults.add(
          entry(
              "bad entry: unreadable cell",
              "{\"state\":\"unreadable\",\"value\":null,\"containsEncryptedSource\":false}"));
    } else if (value.path("type").isString() && (value.has("finite") || value.has("value"))) {
      faults.add(json("word for a typed number", Effect.KEEPS, '"' + UNKNOWN_WORD + '"'));
    } else {
      faults.add(json("number for an object", Effect.KEEPS, NUMBER));
    }
    return faults;
  }

  /** A number that replaces the stored value only where it is read as it stands. */
  @NotNull
  private static Fault number(@NotNull String name, @NotNull String... printed) {
    return stating(name, Effect.KEEPS, printed[0], printed);
  }

  /** A text that may replace the stored one, or be a word of a closed set the import lacks. */
  @NotNull
  private static Fault word(@NotNull String name, @NotNull String word) {
    return stating(name, Effect.MAY_BE_UNKNOWN, '"' + word + '"', word);
  }

  @NotNull
  private static Fault stating(
      @NotNull String name,
      @NotNull Effect effect,
      @NotNull String value,
      @NotNull String... states) {
    return new Fault(name, effect, _ -> MAPPER.readTree(value), Set.of(states));
  }

  @NotNull
  private static Fault json(@NotNull String name, @NotNull Effect effect, @NotNull String value) {
    return new Fault(name, effect, _ -> MAPPER.readTree(value));
  }

  @NotNull
  private static Fault entry(@NotNull String name, @NotNull String value) {
    return new Fault(name, Effect.KEEPS, list -> ((ArrayNode) list).add(MAPPER.readTree(value)));
  }

  /**
   * Changes a value in a catalogue.
   *
   * @param root the envelope
   * @param pointer the value
   * @param change the fault, or the operator that puts a value back
   * @return the value before
   */
  @NotNull
  static JsonNode change(
      @NotNull ObjectNode root,
      @NotNull JsonPointer pointer,
      @NotNull UnaryOperator<@Nullable JsonNode> change) {
    JsonNode before = root.at(pointer);
    JsonNode after = change.apply(before.deepCopy());
    JsonNode parent = root.at(pointer.head());
    if (parent instanceof ArrayNode list) {
      list.set(pointer.last().getMatchingIndex(), after == null ? MAPPER.nullNode() : after);
    } else if (after == null) {
      ((ObjectNode) parent).remove(pointer.last().getMatchingProperty());
    } else {
      ((ObjectNode) parent).set(pointer.last().getMatchingProperty(), after);
    }
    return before;
  }

  private static boolean isCell(@NotNull JsonNode node) {
    return node.isObject() && node.path("state").isString() && node.has("containsEncryptedSource");
  }
}

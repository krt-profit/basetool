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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.reduced;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kBuild;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCatalogue;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCatalogueFormat;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCatalogueFormatReader;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCatalogueHead;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kHeldBudget;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kJsonStreams;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kLoadoutDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kSource;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kStreamedRowLimit;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Predicate;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.MissingNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * Streams the reduced Basetool catalogue of p4kx ({@link P4kCatalogueFormat#REDUCED_V1},
 * REQ-P4K-001, REQ-P4K-003, ADR-0446) into the import's model: it reads one dataset row at a time,
 * keeps only what the model needs, skips every dataset it does not read, and joins the held parts
 * once the file is read.
 *
 * <p>The envelope is {@code {format, formatVersion, catalog}}; inside {@code catalog} a dataset is
 * an array of rows, either directly ({@code items}) or as a child of a family object ({@code
 * definitions.items}), where a child is an array or an object holding its {@code rows}. A top-level
 * object holding {@code rows} itself is a dataset of its own ({@code shipStorePledges}), and an
 * object child a part reads as a whole is one row ({@code shipStorePledges.snapshot}).
 */
@Component
@RequiredArgsConstructor
public class P4kReducedCatalogueReader implements P4kCatalogueFormatReader {

  /** The {@code format} of the reduced catalogue's envelope. */
  public static final String FORMAT = "p4kx-basetool-catalog";

  /** The only {@code formatVersion} the import reads. */
  private static final int FORMAT_VERSION = 1;

  /** The only {@code catalog.schemaVersion} the import reads. */
  private static final int SCHEMA_VERSION = 3;

  /**
   * The dataset whose path in {@code exportHealth.scope} marks the reduced profile the import
   * reads; the contract marks additions to a version by path.
   */
  private static final String PROFILE_DATASET = "placements.locationInventories";

  /** The envelope field naming the format. */
  private static final String FORMAT_FIELD = "format";

  /** The envelope field holding the format version. */
  private static final String FORMAT_VERSION_FIELD = "formatVersion";

  /** The envelope field holding the catalogue. */
  private static final String CATALOG = "catalog";

  /** The field of a dataset object holding its rows. */
  private static final String ROWS = "rows";

  /** The field of a dataset object saying whether the export could read it. */
  private static final String AVAILABILITY = "availability";

  /** The availability of a dataset the export could read. */
  private static final String AVAILABLE = "available";

  /** The separator between a family and its child dataset. */
  private static final String PATH_SEPARATOR = ".";

  /** The export health status of a complete export. */
  private static final String COMPLETE = "complete";

  /** The archive key state of an export that had the key. */
  private static final String KEY_GIVEN = "given";

  private final ObjectMapper objectMapper;

  /**
   * Reads the envelope and the head fields of the catalogue, stopping once {@code schemaVersion},
   * {@code source} and {@code exportHealth} are read; the completeness per kind stays empty.
   *
   * @param in the decompressed catalogue
   * @return the head
   * @throws
   *     de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCatalogueFormatException
   *     when the content is not a JSON object
   */
  @NotNull
  @Override
  public P4kCatalogueHead readHead(@NotNull InputStream in) {
    try (JsonParser parser = P4kJsonStreams.openObject(objectMapper, in)) {
      Head head = new Head();
      walk(parser, head, new HeadOnly(head), null);
      return head.build();
    } catch (JacksonException e) {
      throw P4kJsonStreams.notCatalogue(e);
    }
  }

  /**
   * Reads the head and every dataset the import's model is built from, skipping the rest, the
   * loadouts included, and joins them. The held datasets are counted against {@code heldLimitBytes}
   * after every row; of a dataset read in part, only the kept fields are read and counted.
   *
   * @param in the decompressed catalogue
   * @param heldLimitBytes the most bytes of catalogue JSON the held datasets may span together
   * @return the catalogue
   * @throws
   *     de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCatalogueFormatException
   *     when the content is not catalogue JSON
   * @throws
   *     de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kContentTooLargeException
   *     when the content passes the decompressed limit or the held datasets pass {@code
   *     heldLimitBytes}
   */
  @NotNull
  @Override
  public P4kCatalogue read(@NotNull InputStream in, long heldLimitBytes) {
    try (JsonParser parser = P4kJsonStreams.openObject(objectMapper, in)) {
      Head head = new Head();
      P4kReducedParts parts = new P4kReducedParts();
      P4kHeldBudget budget = new P4kHeldBudget(heldLimitBytes);
      walk(
          parser,
          head,
          new Rows(P4kReducedParts::isRead, (path, p) -> parts.accept(path, row(path, p, budget))),
          budget);
      return parts.build(head.build());
    } catch (JacksonException e) {
      throw P4kJsonStreams.notCatalogue(e);
    }
  }

  /**
   * Reads the content to its end without keeping a row, counting the bytes the datasets {@link
   * #read} holds span and measuring every row of each {@code loadouts} dataset.
   *
   * @param in the decompressed catalogue
   * @param heldLimitBytes the most bytes of catalogue JSON the held datasets may span together
   * @param loadoutRows the limit one loadout row is measured against
   * @throws IOException when the stream cannot be read
   * @throws
   *     de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCatalogueFormatException
   *     when the content is not catalogue JSON
   * @throws
   *     de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kContentTooLargeException
   *     when the content passes the decompressed limit, the held datasets pass {@code
   *     heldLimitBytes}, or a loadout row passes {@code loadoutRows}
   */
  @Override
  public void drain(
      @NotNull InputStream in, long heldLimitBytes, @NotNull P4kStreamedRowLimit loadoutRows)
      throws IOException {
    try (JsonParser parser = P4kJsonStreams.openObject(objectMapper, in)) {
      P4kHeldBudget budget = new P4kHeldBudget(heldLimitBytes);
      walk(parser, new Head(), new Drain(loadoutRows, budget), budget);
      // Bytes after the root object still count against the decompressed limit.
      in.transferTo(OutputStream.nullOutputStream());
    } catch (JacksonException e) {
      throw P4kJsonStreams.notCatalogue(e);
    }
  }

  /**
   * Streams the {@code loadouts} dataset one loadout at a time and stops after it.
   *
   * @param in the decompressed catalogue
   * @param action receives each loadout in catalogue order
   * @throws
   *     de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCatalogueFormatException
   *     when the content is not catalogue JSON
   * @throws
   *     de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kContentTooLargeException
   *     when the content passes the decompressed limit
   */
  @Override
  public void readLoadouts(@NotNull InputStream in, @NotNull Consumer<P4kLoadoutDto> action) {
    try (JsonParser parser = P4kJsonStreams.openObject(objectMapper, in)) {
      Rows loadouts =
          new Rows(
              P4kCatalogue.LOADOUTS::equals,
              (_, p) -> action.accept(P4kReducedLoadouts.loadout(tree(p))));
      walk(parser, new Head(), new StopAfter(loadouts, P4kCatalogue.LOADOUTS), null);
    } catch (JacksonException e) {
      throw P4kJsonStreams.notCatalogue(e);
    }
  }

  /**
   * Reads the value the parser stands on as a tree.
   *
   * @param parser the parser on the value's first token
   * @return the tree
   */
  @NotNull
  private static JsonNode tree(@NotNull JsonParser parser) {
    JsonNode node = parser.readValueAsTree();
    return Objects.requireNonNull(node, "row");
  }

  /**
   * Reads a row of a dataset a read hands to a part: a held dataset's row whole, a row of a dataset
   * read in part as its kept fields.
   *
   * @param path the dataset path
   * @param parser the parser on the row's first token
   * @param budget the budget the kept fields are counted against
   * @return the row
   */
  @NotNull
  private static JsonNode row(
      @NotNull String path, @NotNull JsonParser parser, @NotNull P4kHeldBudget budget) {
    Set<String> kept = P4kReducedParts.keptFields(path);
    if (kept == null) {
      return tree(parser);
    }
    ObjectNode row = JsonNodeFactory.instance.objectNode();
    keptFields(parser, kept, budget, (field, value) -> row.set(field, tree(value)));
    return row;
  }

  /**
   * Hands each kept field of a row to the reader, counting its value against the budget, and skips
   * the other fields and a row that is no object; the parser ends on the row's last token.
   *
   * @param parser the parser on the row's first token
   * @param kept the fields to keep
   * @param budget the budget the kept fields are counted against
   * @param reader reads or skips a kept field's value, the parser on its first token and left on
   *     its last
   * @throws
   *     de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kContentTooLargeException
   *     when the held part passes the budget
   */
  private static void keptFields(
      @NotNull JsonParser parser,
      @NotNull Set<String> kept,
      @NotNull P4kHeldBudget budget,
      @NotNull BiConsumer<String, JsonParser> reader) {
    if (parser.currentToken() != JsonToken.START_OBJECT) {
      parser.skipChildren();
      return;
    }
    while (parser.nextToken() == JsonToken.PROPERTY_NAME) {
      String field = parser.currentName();
      parser.nextToken();
      if (kept.contains(field)) {
        budget.open(parser);
        reader.accept(field, parser);
        budget.close(parser);
      } else {
        parser.skipChildren();
      }
    }
  }

  /**
   * Walks the envelope and the catalogue, handing the head fields to the head and every dataset to
   * the visitor.
   *
   * @param parser the parser after the root {@code START_OBJECT}
   * @param head receives the envelope and head fields
   * @param visitor decides which datasets' rows it reads and when the walk stops
   * @param budget the budget the held datasets are counted against, or {@code null} for none
   */
  private void walk(
      @NotNull JsonParser parser,
      @NotNull Head head,
      @NotNull Visitor visitor,
      @Nullable P4kHeldBudget budget) {
    while (!visitor.done() && parser.nextToken() == JsonToken.PROPERTY_NAME) {
      String field = parser.currentName();
      JsonToken token = parser.nextToken();
      if (CATALOG.equals(field) && token == JsonToken.START_OBJECT) {
        walkCatalog(parser, head, visitor, budget);
      } else if (!head.offerEnvelope(field, parser)) {
        parser.skipChildren();
      }
    }
  }

  /**
   * Walks the fields of {@code catalog}.
   *
   * @param parser the parser on the catalogue's {@code START_OBJECT}
   * @param head receives the head fields
   * @param visitor reads the datasets it wants
   * @param budget the budget of the held datasets, or {@code null}
   */
  private void walkCatalog(
      @NotNull JsonParser parser,
      @NotNull Head head,
      @NotNull Visitor visitor,
      @Nullable P4kHeldBudget budget) {
    while (!visitor.done() && parser.nextToken() == JsonToken.PROPERTY_NAME) {
      String field = parser.currentName();
      JsonToken token = parser.nextToken();
      if (head.offer(field, parser)) {
        continue;
      }
      if (token == JsonToken.START_ARRAY) {
        head.lists(field, rows(parser, field, visitor, budget));
      } else if (token == JsonToken.START_OBJECT) {
        walkFamily(parser, field, head, visitor, budget);
      } else {
        parser.skipChildren();
      }
    }
  }

  /**
   * Walks the child datasets of a family object; a {@code rows} array is the family's own rows, and
   * an object child a part reads whole is one row under {@code family.child}.
   *
   * @param parser the parser on the family's {@code START_OBJECT}
   * @param family the family's field name, e.g. {@code definitions}
   * @param head receives which datasets hold rows
   * @param visitor reads the datasets it wants
   * @param budget the budget of the held datasets, or {@code null}
   */
  private void walkFamily(
      @NotNull JsonParser parser,
      @NotNull String family,
      @NotNull Head head,
      @NotNull Visitor visitor,
      @Nullable P4kHeldBudget budget) {
    while (parser.nextToken() == JsonToken.PROPERTY_NAME) {
      String child = parser.currentName();
      String path = ROWS.equals(child) ? family : family + PATH_SEPARATOR + child;
      JsonToken token = parser.nextToken();
      if (token == JsonToken.START_ARRAY) {
        head.lists(path, rows(parser, path, visitor, budget));
      } else if (token == JsonToken.START_OBJECT
          && P4kReducedParts.isValue(path)
          && visitor.reads(path)) {
        value(parser, path, visitor, budget);
      } else if (token == JsonToken.START_OBJECT) {
        head.lists(path, dataset(parser, path, visitor, budget));
      } else {
        parser.skipChildren();
      }
    }
  }

  /**
   * Walks a dataset object: its rows and whether the export could read it.
   *
   * @param parser the parser on the dataset's {@code START_OBJECT}
   * @param path the dataset path
   * @param visitor reads the datasets it wants
   * @param budget the budget of the held datasets, or {@code null}
   * @return whether the dataset is available and holds a row
   */
  private static boolean dataset(
      @NotNull JsonParser parser,
      @NotNull String path,
      @NotNull Visitor visitor,
      @Nullable P4kHeldBudget budget) {
    boolean available = true;
    boolean filled = false;
    while (parser.nextToken() == JsonToken.PROPERTY_NAME) {
      String field = parser.currentName();
      JsonToken token = parser.nextToken();
      if (ROWS.equals(field) && token == JsonToken.START_ARRAY) {
        filled = rows(parser, path, visitor, budget);
      } else if (AVAILABILITY.equals(field)) {
        available = AVAILABLE.equals(P4kReducedCells.text(scalar(parser)));
      } else {
        parser.skipChildren();
      }
    }
    return available && filled;
  }

  /**
   * Hands the rows of one dataset to the visitor when it reads them, counting a held dataset
   * against the budget after every row; lets the visitor skip the dataset otherwise.
   *
   * @param parser the parser on the dataset's {@code START_ARRAY}
   * @param path the dataset path
   * @param visitor reads the datasets it wants
   * @param budget the budget of the held datasets, or {@code null}
   * @return whether the dataset holds a row
   */
  private static boolean rows(
      @NotNull JsonParser parser,
      @NotNull String path,
      @NotNull Visitor visitor,
      @Nullable P4kHeldBudget budget) {
    if (!visitor.reads(path)) {
      return visitor.skip(path, parser);
    }
    P4kHeldBudget counted = budget != null && P4kReducedParts.isHeld(path) ? budget : null;
    if (counted != null) {
      counted.open(parser);
    }
    boolean filled = false;
    while (parser.nextToken() != JsonToken.END_ARRAY) {
      filled = true;
      visitor.row(path, parser);
      if (counted != null) {
        counted.charge(parser);
      }
    }
    if (counted != null) {
      counted.close(parser);
    }
    visitor.finished(path);
    return filled;
  }

  /**
   * Hands an object the visitor reads as a whole to it as one row, counting a held one against the
   * budget.
   *
   * @param parser the parser on the object's {@code START_OBJECT}
   * @param path the object's path
   * @param visitor reads the object
   * @param budget the budget of the held datasets, or {@code null}
   */
  private static void value(
      @NotNull JsonParser parser,
      @NotNull String path,
      @NotNull Visitor visitor,
      @Nullable P4kHeldBudget budget) {
    P4kHeldBudget counted = budget != null && P4kReducedParts.isHeld(path) ? budget : null;
    if (counted != null) {
      counted.open(parser);
    }
    visitor.row(path, parser);
    if (counted != null) {
      counted.charge(parser);
      counted.close(parser);
    }
    visitor.finished(path);
  }

  /** Decides which datasets a walk reads and handles their rows. */
  private interface Visitor {

    /**
     * Whether the walk hands this dataset's rows to {@link #row}.
     *
     * @param path the dataset path
     * @return {@code true} to read the rows
     */
    boolean reads(@NotNull String path);

    /**
     * Handles one row; the parser stands on the row's first token and must end on its last.
     *
     * @param path the dataset path
     * @param parser the parser
     */
    void row(@NotNull String path, @NotNull JsonParser parser);

    /**
     * Skips a dataset the walk does not read.
     *
     * @param path the dataset path
     * @param parser the parser on the dataset's {@code START_ARRAY}; it must end on the {@code
     *     END_ARRAY}
     * @return whether the dataset holds a row
     */
    default boolean skip(@NotNull String path, @NotNull JsonParser parser) {
      boolean filled = false;
      while (parser.nextToken() != JsonToken.END_ARRAY) {
        filled = true;
        parser.skipChildren();
      }
      return filled;
    }

    /**
     * Notes that a read dataset ended.
     *
     * @param path the dataset path
     */
    default void finished(@NotNull String path) {}

    /**
     * Whether the walk can stop.
     *
     * @return {@code true} once everything wanted is read
     */
    default boolean done() {
      return false;
    }
  }

  /**
   * Reads the rows of the datasets a filter accepts.
   *
   * @param filter the datasets to read
   * @param handler handles one row, the parser on its first token
   */
  private record Rows(
      @NotNull Predicate<String> filter, @NotNull BiConsumer<String, JsonParser> handler)
      implements Visitor {

    @Override
    public boolean reads(@NotNull String path) {
      return filter.test(path);
    }

    @Override
    public void row(@NotNull String path, @NotNull JsonParser parser) {
      handler.accept(path, parser);
    }
  }

  /**
   * Reads the held datasets' rows without keeping them, counts the kept fields of the datasets read
   * in part as {@link #read} does without building them, and measures every row of the loadouts
   * while skipping them.
   *
   * @param loadoutRows the limit one loadout row is measured against
   * @param budget the budget the kept fields are counted against
   */
  private record Drain(@NotNull P4kStreamedRowLimit loadoutRows, @NotNull P4kHeldBudget budget)
      implements Visitor {

    @Override
    public boolean reads(@NotNull String path) {
      return P4kReducedParts.isRead(path);
    }

    @Override
    public void row(@NotNull String path, @NotNull JsonParser parser) {
      Set<String> kept = P4kReducedParts.keptFields(path);
      if (kept == null) {
        parser.skipChildren();
      } else {
        keptFields(parser, kept, budget, (_, value) -> value.skipChildren());
      }
    }

    @Override
    public boolean skip(@NotNull String path, @NotNull JsonParser parser) {
      return P4kCatalogue.LOADOUTS.equals(path)
          ? loadoutRows.skipRows(parser)
          : Visitor.super.skip(path, parser);
    }
  }

  /** Stops a walk once one dataset is read. */
  @RequiredArgsConstructor(access = AccessLevel.PRIVATE)
  private static final class StopAfter implements Visitor {

    /** The visitor that reads the rows. */
    @NotNull private final Visitor rows;

    /** The dataset after which the walk stops. */
    @NotNull private final String last;

    /** Whether the dataset was read. */
    private boolean done;

    @Override
    public boolean reads(@NotNull String path) {
      return rows.reads(path);
    }

    @Override
    public void row(@NotNull String path, @NotNull JsonParser parser) {
      rows.row(path, parser);
    }

    @Override
    public void finished(@NotNull String path) {
      done = done || last.equals(path);
    }

    @Override
    public boolean done() {
      return done;
    }
  }

  /** Stops a walk once the head fields are read and reads no dataset. */
  @RequiredArgsConstructor
  private static final class HeadOnly implements Visitor {

    /** The head being read. */
    private final Head head;

    @Override
    public boolean reads(@NotNull String path) {
      return false;
    }

    @Override
    public void row(@NotNull String path, @NotNull JsonParser parser) {
      parser.skipChildren();
    }

    @Override
    public boolean done() {
      return head.hasGateFields();
    }
  }

  /**
   * Reads a scalar value, skipping an object or an array.
   *
   * @param parser the parser on the value's first token
   * @return the value, or a missing node for an object or an array
   */
  @NotNull
  private static JsonNode scalar(@NotNull JsonParser parser) {
    JsonToken token = parser.currentToken();
    if (token == JsonToken.START_OBJECT || token == JsonToken.START_ARRAY) {
      parser.skipChildren();
      return MissingNode.getInstance();
    }
    return tree(parser);
  }

  /**
   * Binds an object to a type that names the fields it keeps, skipping every other field and any
   * value that is no object.
   *
   * @param parser the parser on the value's first token
   * @param type the type
   * @param <T> the type
   * @return the object, or {@code null} for a value that is no object
   */
  @Nullable
  private <T> T object(@NotNull JsonParser parser, @NotNull Class<T> type) {
    if (parser.currentToken() != JsonToken.START_OBJECT) {
      parser.skipChildren();
      return null;
    }
    return P4kJsonStreams.bind(objectMapper, parser, type);
  }

  /**
   * The fields of {@code catalog.source} the head reads.
   *
   * @param channel the Channel, or {@code null}
   * @param build the Build, or {@code null}
   * @param toolVersion the p4kx version that wrote the catalogue, or {@code null}
   * @param exportedAt when the catalogue was written, or {@code null}
   * @param archiveKey whether the export had the archive key, {@code given} when it did
   * @param encryptedEntriesUnread how many encrypted entries the export could not read
   */
  @JsonIgnoreProperties(ignoreUnknown = true)
  private record Source(
      @Nullable String channel,
      @Nullable P4kBuild build,
      @Nullable String toolVersion,
      @Nullable String exportedAt,
      @Nullable String archiveKey,
      @Nullable Long encryptedEntriesUnread) {

    /**
     * Whether the export read every entry of the archive.
     *
     * @return {@code true} when it had the key and left no encrypted entry unread
     */
    private boolean readAll() {
      return KEY_GIVEN.equals(archiveKey) && Objects.equals(encryptedEntriesUnread, 0L);
    }

    /**
     * Whether a p4kx the import reads wrote the catalogue.
     *
     * @return {@code true} when {@link #toolVersion} is {@link P4kToolVersion#OLDEST_READ} or later
     */
    private boolean readableTool() {
      return P4kToolVersion.isRead(toolVersion);
    }
  }

  /**
   * The fields of {@code catalog.exportHealth} the head reads.
   *
   * @param status the export's health, {@code complete} for a complete one
   * @param scope the dataset paths the export's profile holds, or {@code null}
   */
  @JsonIgnoreProperties(ignoreUnknown = true)
  private record ExportHealth(@Nullable String status, @Nullable List<String> scope) {

    /**
     * Whether the export's profile is one the import reads.
     *
     * @return {@code true} when the scope lists {@link #PROFILE_DATASET}
     */
    private boolean readableProfile() {
      return scope != null && scope.contains(PROFILE_DATASET);
    }
  }

  /**
   * The fields of a {@code catalog.completeness} row the head reads.
   *
   * @param path the dataset path
   * @param selection the dataset's selection
   */
  @JsonIgnoreProperties(ignoreUnknown = true)
  private record CompletenessRow(@Nullable String path, @Nullable String selection) {}

  /**
   * Collects the envelope and head fields as the walk meets them, binding each to the fields the
   * head reads so that nothing else in them is held.
   */
  private final class Head {

    /** The envelope's {@code format}, once read. */
    @Nullable private String format;

    /** The envelope's {@code formatVersion}, once read. */
    @Nullable private Integer formatVersion;

    /** The catalogue's {@code schemaVersion}, once read. */
    @Nullable private Integer schemaVersion;

    /** The catalogue's {@code source}, once read as an object. */
    @Nullable private Source source;

    /** The catalogue's {@code exportHealth}, once read as an object. */
    @Nullable private ExportHealth exportHealth;

    /**
     * The first selection of each dataset a kind is built from, once {@code completeness} is read.
     */
    @Nullable private Map<String, String> selections;

    /** The datasets a kind is built from that the walk met with a row. */
    private final Set<String> filled = new HashSet<>();

    /**
     * Notes whether a dataset holds rows the export could read.
     *
     * @param path the dataset path
     * @param rows whether it does
     */
    private void lists(@NotNull String path, boolean rows) {
      if (rows && P4kReducedCompleteness.isSource(path)) {
        filled.add(path);
      }
    }

    /**
     * Reads an envelope field the parser stands on the value of.
     *
     * @param field the field name
     * @param parser the parser on the value's first token
     * @return {@code true} when the field was an envelope field and has been read
     */
    private boolean offerEnvelope(@NotNull String field, @NotNull JsonParser parser) {
      if (FORMAT_FIELD.equals(field)) {
        format = P4kReducedCells.text(scalar(parser));
        return true;
      }
      if (FORMAT_VERSION_FIELD.equals(field)) {
        formatVersion = P4kReducedCells.integer(scalar(parser));
        return true;
      }
      return false;
    }

    /**
     * Reads a head field of the catalogue the parser stands on the value of.
     *
     * @param field the field name
     * @param parser the parser on the value's first token
     * @return {@code true} when the field was a head field and has been read
     */
    private boolean offer(@NotNull String field, @NotNull JsonParser parser) {
      switch (field) {
        case "schemaVersion" -> schemaVersion = P4kReducedCells.integer(scalar(parser));
        case "source" -> source = object(parser, Source.class);
        case "exportHealth" -> exportHealth = object(parser, ExportHealth.class);
        case "completeness" -> selections = selections(parser);
        default -> {
          return false;
        }
      }
      return true;
    }

    /**
     * Reads the {@code completeness} rows one at a time, keeping the first selection of each
     * dataset a kind is built from.
     *
     * @param parser the parser on the value's first token
     * @return the selections by dataset path, empty when the value is no array
     */
    @NotNull
    private Map<String, String> selections(@NotNull JsonParser parser) {
      Map<String, String> out = new HashMap<>();
      if (parser.currentToken() != JsonToken.START_ARRAY) {
        parser.skipChildren();
        return out;
      }
      while (parser.nextToken() != JsonToken.END_ARRAY) {
        CompletenessRow row = object(parser, CompletenessRow.class);
        if (row != null
            && row.path() != null
            && row.selection() != null
            && P4kReducedCompleteness.isSource(row.path())) {
          out.putIfAbsent(row.path(), row.selection());
        }
      }
      return out;
    }

    /**
     * Whether the fields the upload gate checks are read.
     *
     * @return {@code true} once {@code schemaVersion}, {@code source} and {@code exportHealth} are
     *     read
     */
    private boolean hasGateFields() {
      return schemaVersion != null && source != null && exportHealth != null;
    }

    /**
     * Returns the head read so far.
     *
     * @return the head; the completeness per kind is empty when {@code completeness} was not read
     */
    @NotNull
    private P4kCatalogueHead build() {
      Source read = source;
      ExportHealth health = exportHealth;
      boolean reduced =
          FORMAT.equals(format)
              && Objects.equals(formatVersion, FORMAT_VERSION)
              && Objects.equals(schemaVersion, SCHEMA_VERSION)
              && health != null
              && health.readableProfile()
              && read != null
              && read.readableTool();
      boolean exportComplete =
          health != null && COMPLETE.equals(health.status()) && read != null && read.readAll();
      Map<String, String> listed = selections;
      return new P4kCatalogueHead(
          reduced ? P4kCatalogueFormat.REDUCED_V1 : null,
          read == null
              ? null
              : new P4kSource(read.channel(), read.build(), read.toolVersion(), read.exportedAt()),
          listed == null ? Map.of() : P4kReducedCompleteness.of(listed, filled, exportComplete),
          exportComplete);
    }
  }
}

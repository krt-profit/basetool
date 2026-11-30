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

package de.greluc.krt.profit.basetool.backend.hangar.internal;

import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeMatcher;
import de.greluc.krt.profit.basetool.backend.kernel.BadRequestException;
import de.greluc.krt.profit.basetool.logging.ParseFailures;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.web.multipart.MultipartFile;
import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Parses an uploaded ship-export file (CCU Game Fleetview, HangarXPLOR Shiplist, Fleetyards,
 * StarJump FleetViewer, Hangar Extension JSON and CSV) into the format-agnostic {@link
 * FleetImportEntry} stream that {@code HangarImportService} imports.
 *
 * <p>Stateless; takes the caller's {@link ObjectMapper}. Uploads above {@link #MAX_IMPORT_BYTES}
 * are rejected before parsing.
 */
@Slf4j
public final class FleetExportParser {

  /**
   * Neutral insurance default used for imported ships when no explicit insurance information is
   * carried by the upload (Fleetview always, Shiplist when {@code lti=false} or absent). Applied by
   * {@code HangarImportService} when an entry's {@link FleetImportEntry#insurance()} is {@code
   * null}.
   */
  public static final String DEFAULT_INSURANCE = "0";

  /**
   * Insurance string set on imported ships when the HangarXPLOR record carries {@code lti=true}.
   */
  public static final String LTI_INSURANCE = "LTI";

  /** Maximum upload size in bytes (8 MB), enforced before the body is read into a Jackson tree. */
  private static final long MAX_IMPORT_BYTES = 8L * 1024 * 1024;

  /**
   * Cap on the number of entries one ship-list import may carry, applied after parsing.
   *
   * <p>Sibling of {@code BlueprintExportParser#MAX_IMPORT_ENTRIES} and there for the same reason:
   * the byte cap bounds the JSON tree, not the per-entry database work the importer then performs.
   */
  private static final int MAX_IMPORT_ENTRIES = 20_000;

  /** Matches {@code "6mi"}, {@code "120 month insurance"} and the like, lower-cased. */
  private static final Pattern INSURANCE_MONTHS =
      Pattern.compile("^(\\d{1,3})\\s*(?:mi|months?(?:\\s+insurance)?)$");

  private FleetExportParser() {}

  /**
   * Reads the upload, detects its format from the payload shape and converts every ship record into
   * a {@link FleetImportEntry}.
   *
   * <p>An upload that does not open with {@code [} or <code>{</code> is the Hangar Extension CSV
   * when its header names {@code Pledge ID}. An object root with a {@code starjumpFleetviewer} type
   * or a {@code canvasItems} array is StarJump FleetViewer; an array root is probed by field name
   * ({@code matrix} Hangar Extension, {@code pledge_id}/{@code ship_code} HangarXPLOR, {@code
   * shipname}/{@code type} Fleetview, {@code shipCode}/{@code manufacturerCode} Fleetyards).
   * Records without a name or that are not ships are dropped.
   *
   * @param objectMapper the caller's configured JSON mapper
   * @param file multipart upload from the controller
   * @return the parsed entries (possibly none) and whether the format lists loaners as ships
   * @throws BadRequestException if the file is too large, malformed, or of no recognised format
   */
  static @NotNull FleetExport parse(
      @NotNull ObjectMapper objectMapper, @NotNull MultipartFile file) {
    FleetExport export = parseEntries(objectMapper, file);
    int count = export.entries().size();
    if (count > MAX_IMPORT_ENTRIES) {
      throw new BadRequestException(
          "The uploaded ship list carries "
              + count
              + " entries; at most "
              + MAX_IMPORT_ENTRIES
              + " are accepted per import.");
    }
    return export;
  }

  /**
   * The format-detecting parse itself, without the entry-count cap {@link #parse} applies on top.
   *
   * @param objectMapper the caller's configured JSON mapper
   * @param file the uploaded ship-list JSON
   * @return the parsed entries, unbounded in count, with the format's loaner rule
   */
  private static @NotNull FleetExport parseEntries(
      @NotNull ObjectMapper objectMapper, @NotNull MultipartFile file) {
    if (file.getSize() > MAX_IMPORT_BYTES) {
      throw new BadRequestException(
          "The uploaded ship-list file is too large (limit "
              + (MAX_IMPORT_BYTES / (1024 * 1024))
              + " MB).");
    }
    byte[] bytes;
    try {
      bytes = file.getBytes();
    } catch (IOException e) {
      log.debug("Hangar import: the upload could not be read ({})", ParseFailures.describe(e));
      throw new BadRequestException("The uploaded file could not be read.");
    }
    String text = stripBom(new String(bytes, StandardCharsets.UTF_8));
    if (!looksLikeJson(text)) {
      if (HangarExtensionCsvParser.looksLikeHangarCsv(text)) {
        return FleetExport.of(
            FleetExportFormat.HANGAR_EXTENSION_CSV, HangarExtensionCsvParser.parse(text));
      }
      throw new BadRequestException(
          "Unknown ship-list format. Expected a JSON export or the Hangar Extension CSV.");
    }
    JsonNode root;
    try {
      root = objectMapper.readTree(text);
    } catch (JacksonException e) {
      throw unparseable(e);
    }

    if (root != null && root.isObject() && isStarjumpFleetviewer(root)) {
      return FleetExport.of(
          FleetExportFormat.STARJUMP_FLEETVIEWER, parseStarjumpEntries(objectMapper, root));
    }

    if (root == null || !root.isArray()) {
      throw new BadRequestException("The uploaded file must contain a JSON array at the root.");
    }
    if (root.isEmpty()) {
      return FleetExport.NONE;
    }

    JsonNode probe = null;
    for (JsonNode el : root) {
      if (el != null && el.isObject()) {
        probe = el;
        break;
      }
    }
    if (probe == null) {
      throw new BadRequestException("The uploaded file does not contain any objects to import.");
    }

    if (probe.has("matrix")) {
      List<HangarExtensionShipDto> raw =
          bind(objectMapper, root, new TypeReference<List<HangarExtensionShipDto>>() {});
      return FleetExport.of(
          FleetExportFormat.HANGAR_EXTENSION_JSON,
          raw.stream()
              .map(FleetExportParser::mapHangarExtensionEntry)
              .filter(Objects::nonNull)
              .toList());
    }
    if (probe.has("pledge_id") || probe.has("ship_code")) {
      List<ShiplistEntryDto> raw =
          bind(objectMapper, root, new TypeReference<List<ShiplistEntryDto>>() {});
      return FleetExport.of(
          FleetExportFormat.HANGARXPLOR_SHIPLIST,
          raw.stream().map(FleetExportParser::mapShiplistEntry).filter(Objects::nonNull).toList());
    }
    if (probe.has("shipname") || probe.has("type")) {
      List<FleetviewEntryDto> raw =
          bind(objectMapper, root, new TypeReference<List<FleetviewEntryDto>>() {});
      return FleetExport.of(
          FleetExportFormat.CCU_GAME_FLEETVIEW,
          raw.stream().map(FleetExportParser::mapFleetviewEntry).filter(Objects::nonNull).toList());
    }
    if (probe.has("shipCode") || probe.has("manufacturerCode")) {
      List<FleetyardsEntryDto> raw =
          bind(objectMapper, root, new TypeReference<List<FleetyardsEntryDto>>() {});
      return FleetExport.of(
          FleetExportFormat.FLEETYARDS,
          raw.stream()
              .map(FleetExportParser::mapFleetyardsEntry)
              .filter(Objects::nonNull)
              .toList());
    }
    throw new BadRequestException(
        "Unknown ship-list format. Expected CCU Game Fleetview, HangarXPLOR Shiplist, Fleetyards or"
            + " Hangar Extension JSON.");
  }

  /**
   * Binds the parsed upload to a format's records, refusing a record of the wrong shape as an
   * unparseable upload.
   *
   * @param objectMapper the caller's configured JSON mapper
   * @param root the parsed upload
   * @param type the format's record type
   * @param <T> the bound type
   * @return the bound records
   * @throws BadRequestException if a record does not bind to {@code type}
   */
  private static <T> T bind(
      @NotNull ObjectMapper objectMapper, @NotNull JsonNode root, @NotNull TypeReference<T> type) {
    try {
      return objectMapper.convertValue(root, type);
    } catch (JacksonException e) {
      throw unparseable(e);
    }
  }

  /**
   * Logs an upload that does not parse or bind by class, position and property path, and returns
   * the refusal the caller throws (REQ-OBS-004).
   *
   * @param failure the parse or bind failure
   * @return the refusal naming the upload as no valid ship-list JSON
   */
  private static @NotNull BadRequestException unparseable(@NotNull JacksonException failure) {
    log.debug("Hangar import: unparseable upload ({})", ParseFailures.describe(failure));
    return new BadRequestException(
        "The uploaded file could not be parsed as a valid ship-list JSON.");
  }

  /**
   * Drops a leading UTF-8 byte-order mark.
   *
   * @param text the decoded upload
   * @return the text without a leading {@code U+FEFF}
   */
  private static @NotNull String stripBom(@NotNull String text) {
    return !text.isEmpty() && text.charAt(0) == '﻿' ? text.substring(1) : text;
  }

  /**
   * Tells a JSON upload from a CSV one by its first non-blank character.
   *
   * @param text the decoded upload without byte-order mark
   * @return {@code true} when the text opens with {@code [} or <code>{</code>, or is blank
   */
  private static boolean looksLikeJson(@NotNull String text) {
    for (int i = 0; i < text.length(); i++) {
      char c = text.charAt(i);
      if (!Character.isWhitespace(c)) {
        return c == '[' || c == '{';
      }
    }
    return true;
  }

  /**
   * Maps a Hangar Extension fleet record to an entry: {@code matrix} is the model name, {@code
   * name} the slug fallback and {@code insurance} the insurance (REQ-HANGAR-015).
   *
   * @param dto raw Hangar Extension entry
   * @return internal entry, or {@code null} if it has neither a matrix name nor a name
   */
  private static @Nullable FleetImportEntry mapHangarExtensionEntry(
      @Nullable HangarExtensionShipDto dto) {
    if (dto == null) {
      return null;
    }
    String slug = (dto.name() != null && !dto.name().isBlank()) ? dto.name().trim() : null;
    String name = (dto.matrix() != null && !dto.matrix().isBlank()) ? dto.matrix().trim() : slug;
    if (name == null) {
      return null;
    }
    return new FleetImportEntry(name, null, parseInsurance(dto.insurance()), slug);
  }

  /**
   * Reads an insurance text into the hangar's insurance value: {@code "LTI"} and {@code "Lifetime
   * Insurance"} become {@code "LTI"}, {@code "<n>MI"} and {@code "<n> Month Insurance"} become
   * {@code "<n>"} for {@code n} from 0 to 120.
   *
   * @param raw the export's insurance text
   * @return the insurance value, or {@code null} when blank or unreadable
   */
  static @Nullable String parseInsurance(@Nullable String raw) {
    if (raw == null || raw.isBlank()) {
      return null;
    }
    String lower = raw.trim().toLowerCase(Locale.ROOT);
    if ("lti".equals(lower) || lower.startsWith("lifetime")) {
      return LTI_INSURANCE;
    }
    Matcher m = INSURANCE_MONTHS.matcher(lower);
    if (!m.matches()) {
      return null;
    }
    int months = Integer.parseInt(m.group(1));
    return months <= 120 ? Integer.toString(months) : null;
  }

  /**
   * Recognises a StarJump FleetViewer export by its case-insensitive {@code "type":
   * "starjumpFleetviewer"} discriminator or a top-level {@code canvasItems} array.
   *
   * @param root the parsed JSON object root
   * @return {@code true} iff the payload should be parsed as StarJump FleetViewer
   */
  private static boolean isStarjumpFleetviewer(@NotNull JsonNode root) {
    JsonNode type = root.get("type");
    if (type != null
        && type.isString()
        && "starjumpfleetviewer".equals(type.asString().toLowerCase(Locale.ROOT))) {
      return true;
    }
    return root.has("canvasItems");
  }

  /**
   * Parses a StarJump FleetViewer object root into entries, keeping only ship canvas items. A
   * missing {@code canvasItems} array yields an empty list.
   *
   * @param objectMapper the caller's configured JSON mapper
   * @param root the parsed JSON object root (already confirmed as FleetViewer)
   * @return parsed entries (possibly empty); never {@code null}
   */
  private static @NotNull List<FleetImportEntry> parseStarjumpEntries(
      @NotNull ObjectMapper objectMapper, @NotNull JsonNode root) {
    StarjumpFleetviewerDto dto =
        bind(objectMapper, root, new TypeReference<StarjumpFleetviewerDto>() {});
    if (dto == null || dto.canvasItems() == null) {
      return List.of();
    }
    return dto.canvasItems().stream()
        .map(FleetExportParser::mapStarjumpEntry)
        .filter(Objects::nonNull)
        .toList();
  }

  /**
   * Maps a StarJump FleetViewer canvas item to an entry, dropping non-{@code "SHIP"} items. The
   * {@code defaultText} is the name, falling back to {@code shipSlug}; the slug is always carried
   * and insurance falls back to {@link #DEFAULT_INSURANCE}.
   *
   * @param item raw FleetViewer canvas item
   * @return internal entry, or {@code null} if the item is not a ship or has neither name nor slug
   */
  private static @Nullable FleetImportEntry mapStarjumpEntry(@Nullable StarjumpCanvasItemDto item) {
    if (item == null || item.itemType() == null || !"ship".equalsIgnoreCase(item.itemType())) {
      return null;
    }
    String slug =
        (item.shipSlug() != null && !item.shipSlug().isBlank()) ? item.shipSlug().trim() : null;
    String name =
        (item.defaultText() != null && !item.defaultText().isBlank())
            ? item.defaultText().trim()
            : slug;
    if (name == null) {
      return null;
    }
    return new FleetImportEntry(name, null, null, slug);
  }

  /**
   * Lifts a Fleetview record into the internal representation. The shipname becomes the individual
   * name when non-blank; insurance is always left {@code null} because Fleetview carries no
   * insurance information.
   *
   * @param dto raw Fleetview entry
   * @return internal entry, or {@code null} if the model name is blank
   */
  private static @Nullable FleetImportEntry mapFleetviewEntry(@Nullable FleetviewEntryDto dto) {
    if (dto == null || dto.name() == null || dto.name().isBlank()) {
      return null;
    }
    String individual =
        (dto.shipname() != null && !dto.shipname().isBlank()) ? dto.shipname().trim() : null;
    return new FleetImportEntry(dto.name(), individual, null, null);
  }

  /**
   * Maps a HangarXPLOR Shiplist record to an entry, dropping non-{@code "ship"} entity types. A
   * {@code ship_name} that merely echoes the model name is discarded; {@code lti=true} maps to
   * insurance {@code "LTI"}, otherwise insurance is {@code null}.
   *
   * @param dto raw HangarXPLOR entry
   * @return internal entry, or {@code null} if the entity type or model name make it ineligible
   */
  private static @Nullable FleetImportEntry mapShiplistEntry(@Nullable ShiplistEntryDto dto) {
    if (dto == null || dto.name() == null || dto.name().isBlank()) {
      return null;
    }
    if (dto.entityType() != null && !"ship".equalsIgnoreCase(dto.entityType())) {
      return null;
    }
    String individual = computeCustomShipName(dto.name(), dto.shipName());
    String insurance = Boolean.TRUE.equals(dto.lti()) ? LTI_INSURANCE : null;
    return new FleetImportEntry(dto.name(), individual, insurance, null);
  }

  /**
   * Maps a Fleetyards record to an entry: {@code name} is the model name, {@code shipName} the
   * custom name unless it echoes the model, and {@code slug} is carried for slug matching.
   * Insurance is left {@code null}.
   *
   * @param dto raw Fleetyards entry
   * @return internal entry, or {@code null} if the model name is blank
   */
  private static @Nullable FleetImportEntry mapFleetyardsEntry(@Nullable FleetyardsEntryDto dto) {
    if (dto == null || dto.name() == null || dto.name().isBlank()) {
      return null;
    }
    String individual = computeCustomShipName(dto.name(), dto.shipName());
    String slug = (dto.slug() != null && !dto.slug().isBlank()) ? dto.slug().trim() : null;
    return new FleetImportEntry(dto.name(), individual, null, slug);
  }

  /**
   * Returns the custom ship name unless it is blank or, after {@link
   * ShipTypeMatcher#normalizeForMatching} normalisation, a substring of the model name.
   *
   * @param modelName value of the source {@code name} field
   * @param customName value of the source custom-name field, nullable
   * @return the trimmed custom name, or {@code null} if it is an echo or blank
   */
  private static @Nullable String computeCustomShipName(
      @NotNull String modelName, @Nullable String customName) {
    if (customName == null || customName.isBlank()) {
      return null;
    }
    String normModel = ShipTypeMatcher.normalizeForMatching(modelName);
    String normShip = ShipTypeMatcher.normalizeForMatching(customName);
    if (normShip.isEmpty() || normModel.contains(normShip)) {
      return null;
    }
    return customName.trim();
  }

  /**
   * One parsed upload: its entries and whether its format lists loaners as ordinary ship entries.
   *
   * @param entries the entries, in upload order
   * @param listsLoanersAsShips whether the import sets aside the upload's possible loaners
   *     (REQ-HANGAR-015)
   */
  record FleetExport(
      @NotNull @Unmodifiable List<FleetImportEntry> entries, boolean listsLoanersAsShips) {

    /** An upload without entries, whose format cannot be told. */
    static final FleetExport NONE = new FleetExport(List.of(), false);

    /**
     * Copies the entries so the export stays immutable.
     *
     * @param entries the entries, in upload order
     * @param listsLoanersAsShips whether the import sets aside the upload's possible loaners
     */
    FleetExport {
      entries = List.copyOf(entries);
    }

    /**
     * Creates the export of a detected format.
     *
     * @param format the format detected from the payload
     * @param entries the entries, in upload order
     * @return the export
     */
    static @NotNull FleetExport of(
        @NotNull FleetExportFormat format, @NotNull List<FleetImportEntry> entries) {
      return new FleetExport(entries, format.listsLoanersAsShips());
    }
  }

  /**
   * Format-agnostic representation of a single upload entry after Fleetview / Shiplist / Fleetyards
   * / FleetViewer mapping. Used so the resolver does not have to branch on the source format.
   *
   * @param name the ship-model name to resolve against {@code ShipType.name}
   * @param individualName custom display name for the ship, or {@code null}
   * @param insurance explicit insurance string (e.g. {@code "LTI"}), or {@code null} to let the
   *     service fall back to {@link #DEFAULT_INSURANCE}
   * @param slug source-provided ship slug used for the slug-fallback match stage (StarJump
   *     FleetViewer, Fleetyards and Hangar Extension JSON), or {@code null} for formats that carry
   *     no slug
   * @param pledge the pledge data (Hangar Extension CSV), or {@code null}
   * @param unprefixedName the name without its leading manufacturer word, tried before {@code name}
   *     (Hangar Extension CSV), or {@code null}
   */
  public record FleetImportEntry(
      @NotNull String name,
      @Nullable String individualName,
      @Nullable String insurance,
      @Nullable String slug,
      @Nullable PledgeInfo pledge,
      @Nullable String unprefixedName) {

    /**
     * Creates an entry of a format that carries no pledge data.
     *
     * @param name the ship-model name
     * @param individualName custom display name, or {@code null}
     * @param insurance explicit insurance string, or {@code null}
     * @param slug source-provided slug, or {@code null}
     */
    public FleetImportEntry(
        @NotNull String name,
        @Nullable String individualName,
        @Nullable String insurance,
        @Nullable String slug) {
      this(name, individualName, insurance, slug, null, null);
    }
  }

  /**
   * Pledge data of one ship row of the Hangar Extension CSV (REQ-HANGAR-015).
   *
   * @param pledgeId the RSI pledge id
   * @param pledgeDate the purchase date, or {@code null}
   * @param pledgeCost the price of the whole pledge, or {@code null}
   * @param pledgeCostCurrency the ISO currency code of the price, or {@code null}
   * @param meltable whether the pledge can be melted, or {@code null}
   * @param giftable whether the pledge can be gifted, or {@code null}
   */
  public record PledgeInfo(
      @NotNull String pledgeId,
      @Nullable LocalDate pledgeDate,
      @Nullable BigDecimal pledgeCost,
      @Nullable String pledgeCostCurrency,
      @Nullable Boolean meltable,
      @Nullable Boolean giftable) {}
}

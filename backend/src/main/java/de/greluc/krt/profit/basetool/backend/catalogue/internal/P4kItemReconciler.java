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

import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueMetricNames;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemKind;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemSourceSystem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Manufacturer;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipComponentClass;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kBlueprintDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCatalogue;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kClosedSet;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kGuids;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kItemDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kItemPlayability;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kLocalisedText;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kSourced;
import de.greluc.krt.profit.basetool.backend.kernel.StringNormalization;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Component;

/**
 * Reconciles the catalogue's {@code items} with {@code game_item}: match (REQ-P4K-007, the
 * candidates and coverage of REQ-P4K-054, the identity of REQ-P4K-055), lead the attributes the P4K
 * owns and fill the rest where empty (REQ-P4K-017…019), stamp, create a playable unmatched item
 * behind the run's checkbox (REQ-P4K-009), hide the unreferenced seeded items no rule would create
 * (REQ-P4K-056), and settle the item cases an APPLY no longer finds (REQ-P4K-016).
 */
@Component
public class P4kItemReconciler {

  /** The catalogue field holding an item's playability. */
  private static final String PLAYABILITY = "playability";

  /**
   * The catalogue field holding an item's raw grade; the {@code field_name} of an unknown grade in
   * the change report (REQ-P4K-018).
   */
  static final String GRADE = "grade";

  /**
   * The catalogue field holding an item's class; the {@code field_name} of an unknown class in the
   * change report (REQ-P4K-019).
   */
  static final String ITEM_CLASS = "itemClass";

  /** The source name the class resolver logs. */
  private static final String SOURCE = "P4K";

  /** The reasons of the item cases a run settles itself (REQ-P4K-016). */
  private static final List<P4kReviewReason> SETTLED_REASONS =
      List.of(
          P4kReviewReason.GUID_CONFLICT,
          P4kReviewReason.UNCLEAR_PLAYABILITY,
          P4kReviewReason.SEEDED_NOT_CREATABLE);

  /** Finds and saves the items. */
  private final GameItemRepository gameItemRepository;

  /** Creates the manufacturer a seeded item references (REQ-P4K-021). */
  private final P4kManufacturerReconciler manufacturerReconciler;

  /** Resolves, counts and logs the catalogue's class values on an APPLY. */
  private final ItemClassResolver itemClassResolver;

  /** Closes the item cases a run no longer finds and reopens those it finds again. */
  private final P4kRunResolvedCases resolvedCases;

  /** Hides the seeded items no rule would create and no member references (REQ-P4K-056). */
  private final P4kSeededItemRetirement seededRetirement;

  /** {@code basetool_catalogue_item_grade_unknown_total}. */
  private final Counter unknownGrades;

  /**
   * Registers the unknown-grade counter, so it exists before the first increment.
   *
   * @param gameItemRepository the item repository
   * @param manufacturerReconciler creates the manufacturer a seeded item references
   * @param itemClassResolver resolves and counts the catalogue's class values
   * @param resolvedCases settles the item cases of a run
   * @param seededRetirement hides the unreferenced seeded items no rule would create
   * @param meterRegistry the registry the counter lives in
   */
  public P4kItemReconciler(
      @NotNull GameItemRepository gameItemRepository,
      @NotNull P4kManufacturerReconciler manufacturerReconciler,
      @NotNull ItemClassResolver itemClassResolver,
      @NotNull P4kRunResolvedCases resolvedCases,
      @NotNull P4kSeededItemRetirement seededRetirement,
      @NotNull MeterRegistry meterRegistry) {
    this.gameItemRepository = gameItemRepository;
    this.manufacturerReconciler = manufacturerReconciler;
    this.itemClassResolver = itemClassResolver;
    this.resolvedCases = resolvedCases;
    this.seededRetirement = seededRetirement;
    this.unknownGrades = meterRegistry.counter(CatalogueMetricNames.CATALOGUE_ITEM_GRADE_UNKNOWN);
  }

  /**
   * Reconciles every item and, on an APPLY, settles the item cases the run no longer finds; the
   * manufacturers must be reconciled first.
   *
   * @param catalogue the catalogue
   * @param context the run
   */
  public void reconcile(@NotNull P4kCatalogue catalogue, @NotNull P4kImportContext context) {
    List<P4kItemDto> items = catalogue.items();
    List<GameItem> stored = gameItemRepository.findAll();
    Function<GameItem, UUID> p4kUuid = context.p4kUuids(P4kKind.ITEM);
    Function<GameItem, String> className =
        context.keys(P4kKind.ITEM, P4kRowKey.CLASS_NAME, GameItem::getClassName);
    P4kRowIndex<GameItem> rows =
        new P4kRowIndex<>(
            stored,
            p4kUuid,
            GameItem::getExternalUuid,
            className,
            context.keys(P4kKind.ITEM, P4kRowKey.NAME, GameItem::getName));
    context.indexItemRows(rows);
    P4kItemCoverage coverage = P4kItemCoverage.of(items, stored, p4kUuid, className);
    P4kRowMatcher<GameItem> matcher =
        new P4kRowMatcher<>(
            P4kKind.ITEM,
            rows::byP4kUuid,
            rows::byWikiUuid,
            GameItem::getExternalUuid,
            "external_uuid",
            rows::byClassName,
            rows::byName,
            row -> row.getSourceSystems() == GameItemSourceSystem.P4K,
            coverage);
    Set<UUID> obtainable = obtainable(catalogue);
    seededRetirement.retire(stored, items, obtainable, context);
    matcher.forEachMovesFirst(
        items,
        stored,
        context,
        gameItemRepository::flush,
        item -> reconcileItem(item, obtainable, matcher, coverage, rows, context));
    if (context.isApply()) {
      resolvedCases.settleRun(
          P4kKind.ITEM, SETTLED_REASONS, items, catalogue.head().isComplete(P4kKind.ITEM), context);
    }
  }

  /**
   * Matches one item under the seeding rule its playability and obtainability give it; an unknown
   * playability is reported.
   *
   * @param item the record
   * @param obtainable the items a shop sells or a blueprint produces
   * @param matcher the run's item matcher
   * @param coverage the run's item rules, which name the row covering a record
   * @param rows the item rows
   * @param context the run
   */
  private void reconcileItem(
      @NotNull P4kItemDto item,
      @NotNull Set<UUID> obtainable,
      @NotNull P4kRowMatcher<GameItem> matcher,
      @NotNull P4kItemCoverage coverage,
      @NotNull P4kRowIndex<GameItem> rows,
      @NotNull P4kImportContext context) {
    String rawPlayability = item.playability().value();
    P4kItemPlayability playability = P4kClosedSet.parse(P4kItemPlayability.class, rawPlayability);
    if (rawPlayability != null && playability == null) {
      context.getReport().unknownValue(P4kKind.ITEM, item, PLAYABILITY, rawPlayability);
    }
    UUID itemGuid = item.parsedGuid();
    P4kSeeding seeding =
        P4kSeeding.forItem(playability, itemGuid != null && obtainable.contains(itemGuid));
    matcher.reconcile(
        item,
        item.className(),
        item.nameEn(),
        seeding == P4kSeeding.CREATE,
        context,
        rows,
        (row, _) -> enrich(row, item, values(item, context), context),
        guid -> unmatched(item, guid, seeding, context),
        (row, guid) -> context.coverItem(guid, coverage.covering(guid, row)));
  }

  /**
   * Collects the items a player can obtain by the catalogue's own facts: those a shop sells and
   * those a blueprint produces.
   *
   * @param catalogue the catalogue
   * @return their GUIDs
   */
  @NotNull
  private static Set<UUID> obtainable(@NotNull P4kCatalogue catalogue) {
    Stream<String> sold =
        catalogue.shops().stream()
            .map(shop -> shop.itemGuids().value())
            .filter(Objects::nonNull)
            .flatMap(List::stream)
            .map(P4kSourced::value);
    Stream<String> produced =
        catalogue.blueprints().stream()
            .map(P4kBlueprintDto::producedItemGuid)
            .map(P4kSourced::value);
    return Stream.concat(sold, produced)
        .map(P4kGuids::parse)
        .filter(Objects::nonNull)
        .collect(Collectors.toUnmodifiableSet());
  }

  /**
   * Reads the attributes the P4K leads from a record; one the catalogue cannot read is reported, as
   * is an unknown grade, which an APPLY counts as well.
   *
   * @param item the record
   * @param context the run
   * @return the P4K's values
   */
  @NotNull
  private P4kItemValues values(@NotNull P4kItemDto item, @NotNull P4kImportContext context) {
    reportUnreadable(item, context);
    Integer grade = item.grade().value();
    if (P4kGradeMapping.isUnknown(grade)) {
      context.getReport().unknownValue(P4kKind.ITEM, item, GRADE, String.valueOf(grade));
      if (context.isApply()) {
        unknownGrades.increment();
      }
    }
    return new P4kItemValues(
        P4kItemValues.usableName(item.nameEn()),
        context.manufacturer(item.manufacturerGuid().value()),
        StringNormalization.blankToNull(item.type().value()),
        StringNormalization.blankToNull(item.subType().value()),
        item.size().value(),
        grade,
        itemClass(item, context),
        item.mass().value());
  }

  /**
   * Reports each attribute of a record the catalogue states but cannot read; the grade is reported
   * where its raw value is stored.
   *
   * @param item the record
   * @param context the run
   */
  private static void reportUnreadable(
      @NotNull P4kItemDto item, @NotNull P4kImportContext context) {
    Stream.of(
            Map.entry("manufacturerGuid", item.manufacturerGuid()),
            Map.entry("type", item.type()),
            Map.entry("subType", item.subType()),
            Map.entry("size", item.size()),
            Map.entry(PLAYABILITY, item.playability()),
            Map.entry(ITEM_CLASS, item.itemClass()),
            Map.entry("mass", item.mass()))
        .forEach(cell ->
            context.getReport().ifUnreadable(P4kKind.ITEM, item, cell.getKey(), cell.getValue()));
    context.getReport().ifUnreadable(P4kKind.ITEM, item, P4kReportColumns.NAME, item.name());
    context.getReport().ifUnreadable(P4kKind.ITEM, item, "description_en", item.description());
  }

  /**
   * Resolves the record's class; an unknown value reads as {@code null} and is reported, and on an
   * APPLY counted and logged.
   *
   * @param item the record
   * @param context the run
   * @return the class, or {@code null}
   */
  @Nullable
  private ShipComponentClass itemClass(
      @NotNull P4kItemDto item, @NotNull P4kImportContext context) {
    String raw = StringNormalization.blankToNull(item.itemClass().value());
    if (raw == null) {
      return null;
    }
    ShipComponentClass resolved =
        context.isApply()
            ? itemClassResolver.resolve(raw, SOURCE)
            : ShipComponentClass.fromWikiClass(raw);
    if (resolved == null) {
      context.getReport().unknownValue(P4kKind.ITEM, item, ITEM_CLASS, raw);
    }
    return resolved;
  }

  /**
   * Leads the item's P4K attributes, keeps the P4K's own values, fills the other empty fields and
   * refreshes the name key.
   *
   * @param row the matched item
   * @param item the record
   * @param values the P4K's values of the led attributes
   * @param context the run
   * @return whether a field changes
   */
  private boolean enrich(
      @NotNull GameItem row,
      @NotNull P4kItemDto item,
      @NotNull P4kItemValues values,
      @NotNull P4kImportContext context) {
    P4kRowWriter writer = new P4kRowWriter(context, P4kKind.ITEM, item);
    writer.fillKey(
        P4kRowKey.CLASS_NAME,
        P4kReportColumns.CLASS_NAME,
        row,
        GameItem::getClassName,
        item.className(),
        row::setClassName);
    writer.leadKey(P4kRowKey.NAME, "name", row, GameItem::getName, values.name(), row::setName);
    writer.lead(
        "manufacturer_id",
        row.getManufacturer(),
        values.manufacturer(),
        row::setManufacturer,
        context.keys(P4kKind.MANUFACTURER, P4kRowKey.NAME, Manufacturer::getName));
    writer.lead(
        P4kReportColumns.NAME_DE,
        row.getNameDe(),
        P4kFields.germanName(item.name()),
        row::setNameDe);
    writer.lead("wiki_type", row.getWikiType(), values.type(), row::setWikiType);
    writer.lead("wiki_sub_type", row.getWikiSubType(), values.subType(), row::setWikiSubType);
    writer.lead("size_class", row.getSizeClass(), values.size(), row::setSizeClass);
    writer.lead("grade", row.getGrade(), values.gradeLetter(), row::setGrade);
    writer.mirrorSourced(
        "p4k_grade_raw", row.getP4kGradeRaw(), item.grade(), row::setP4kGradeRaw, String::valueOf);
    writer.lead("item_class", row.getItemClass(), values.itemClass(), row::setItemClass);
    writer.lead("mass", row.getMass(), values.mass(), row::setMass);
    writer.fillGameText(
        "description_en",
        row.getDescriptionEn(),
        P4kLocalisedText.enOf(item.description()),
        row::setDescriptionEn);
    writer.fillGameText(
        "description_de",
        row.getDescriptionDe(),
        P4kLocalisedText.deOf(item.description()),
        row::setDescriptionDe);
    writer.nameKey(row.getNameKey(), P4kLocalisedText.keyOf(item.name()), row::setNameKey);
    if (context.isApply()) {
      P4kItemValues kept = values.orStored(item, P4kItemValues.of(row));
      Manufacturer manufacturer = kept.manufacturer();
      if (manufacturer == null
          && context.isAuxiliaryManufacturer(item.manufacturerGuid().value())) {
        manufacturer = row.getP4kManufacturer();
      }
      kept.storeOn(row, manufacturer);
      attest(row, item, values);
    }
    return writer.isChanged();
  }

  /**
   * Attests the origin of each displayed column that holds the value the record states for it, and
   * removes the attestation of each that holds another (REQ-P4K-085).
   *
   * @param row the item row after the run's writes
   * @param item the record
   * @param values the P4K's values of the led attributes
   */
  private static void attest(
      @NotNull GameItem row, @NotNull P4kItemDto item, @NotNull P4kItemValues values) {
    P4kLocalisedText name = item.name();
    P4kValueOrigin nameOrigin = P4kLocalisedText.originOf(name);
    P4kLocalisedText description = item.description();
    P4kValueOrigin descriptionOrigin = P4kLocalisedText.originOf(description);
    row.setP4kValueOrigins(
        row.getP4kValueOrigins()
            .confirm(
                P4kReportColumns.CLASS_NAME,
                row.getClassName(),
                StringNormalization.blankToNull(item.className()),
                item.identityOrigin())
            .confirm("name", row.getName(), values.name(), nameOrigin)
            .confirm(
                P4kReportColumns.NAME_DE, row.getNameDe(), P4kFields.germanName(name), nameOrigin)
            .confirm(
                "manufacturer_id",
                row.getManufacturer(),
                values.manufacturer(),
                item.manufacturerGuid().origin())
            .confirm("wiki_type", row.getWikiType(), values.type(), item.type().origin())
            .confirm(
                "wiki_sub_type", row.getWikiSubType(), values.subType(), item.subType().origin())
            .confirm("size_class", row.getSizeClass(), values.size(), item.size().origin())
            .confirm(
                "grade",
                row.getGrade(),
                values.gradeLetter(),
                item.grade().origin().and(item.type().origin()))
            .confirm(
                "item_class", row.getItemClass(), values.itemClass(), item.itemClass().origin())
            .confirm("mass", row.getMass(), values.mass(), item.mass().origin())
            .confirm(
                "description_en",
                row.getDescriptionEn(),
                StringNormalization.blankToNull(P4kLocalisedText.enOf(description)),
                descriptionOrigin)
            .confirm(
                "description_de",
                row.getDescriptionDe(),
                StringNormalization.blankToNull(P4kLocalisedText.deOf(description)),
                descriptionOrigin)
            .confirm(
                "name_key",
                row.getNameKey(),
                P4kFields.storedNameKey(P4kLocalisedText.keyOf(name)),
                nameOrigin));
  }

  /**
   * Creates an unmatched item when the run's checkbox and the seeding rule allow it, else reports
   * it unmatched; an item without a usable name is only counted, one whose name the catalogue
   * cannot give reported as well. A preview keeps the unsaved row for the rest of its run, so it
   * covers the later copies of the item as the saved one does.
   *
   * @param item the record
   * @param guid the record's GUID, or {@code null}
   * @param seeding the seeding rule's decision
   * @param context the run
   */
  private void unmatched(
      @NotNull P4kItemDto item,
      @Nullable UUID guid,
      @NotNull P4kSeeding seeding,
      @NotNull P4kImportContext context) {
    boolean named = P4kItemValues.usableName(item.nameEn()) != null;
    if (guid == null || !context.isCreateItemsAndShips() || seeding != P4kSeeding.CREATE) {
      (named ? seeding : P4kSeeding.COUNT_ONLY).notCreated(P4kKind.ITEM, item, guid, context);
      return;
    }
    if (!named) {
      context.getReport().ifUnreadable(P4kKind.ITEM, item, P4kReportColumns.NAME, item.name());
      context.getReport().unmatched(P4kKind.ITEM, item);
      return;
    }
    P4kItemValues values = values(item, context);
    GameItem row = newRow(item, values);
    if (!P4kNewRows.admit(P4kKind.ITEM, item, row, context)) {
      context.getReport().unmatched(P4kKind.ITEM, item);
      return;
    }
    manufacturerReconciler.seed(item.manufacturerGuid().value(), context);
    P4kItemValues resolved =
        values.withManufacturer(context.manufacturer(item.manufacturerGuid().value()));
    row.setManufacturer(resolved.manufacturer());
    row.setP4kManufacturer(resolved.manufacturer());
    attest(row, item, resolved);
    context.stamp(P4kKind.ITEM, item, row, guid);
    context.itemRows().add(context.isApply() ? gameItemRepository.save(row) : row);
    context.getReport().added(P4kKind.ITEM, item);
  }

  /**
   * Builds the row of an item the run creates.
   *
   * @param item the record
   * @param values the P4K's values
   * @return the row without its manufacturer, neither stamped nor saved
   */
  @NotNull
  private static GameItem newRow(@NotNull P4kItemDto item, @NotNull P4kItemValues values) {
    GameItem row = new GameItem();
    row.setClassName(StringNormalization.blankToNull(item.className()));
    row.setNameDe(P4kFields.germanName(item.name()));
    values.storeOn(row);
    values.leadOnto(row);
    row.setDescriptionEn(
        StringNormalization.blankToNull(P4kLocalisedText.enOf(item.description())));
    row.setDescriptionDe(
        StringNormalization.blankToNull(P4kLocalisedText.deOf(item.description())));
    row.setKind(GameItemKind.GENERIC);
    row.setSourceSystems(GameItemSourceSystem.P4K);
    row.setNameKey(P4kFields.storedNameKey(P4kLocalisedText.keyOf(item.name())));
    return row;
  }
}

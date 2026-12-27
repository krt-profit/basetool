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

import de.greluc.krt.profit.basetool.backend.catalogue.api.Material;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialCategory;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialSourceSystem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCatalogue;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCommodityDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kGuids;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kLocalisedText;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kSourced;
import de.greluc.krt.profit.basetool.backend.kernel.StringNormalization;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.stereotype.Component;

/**
 * Reconciles the catalogue's {@code commodities} with {@code material} (REQ-P4K-024…026, ADR-0339,
 * ADR-0396): match by the commodity's own GUID, its SC Wiki key ({@link P4kCommodityRules}) and a
 * name exactly one commodity carries, the packagings of one commodity counting once; the P4K leads
 * the name, the group, the density, the {@code subtypeGuid} join and the refined-from link, fills
 * the empty description and refreshes the name key. A commodity is created only when a record of
 * the run references its {@code ResourceType} and that reference joins it alone; such a row is
 * visible at once. On a row UEX does not know, a commodity with a {@code refinedSubtypeGuid}
 * becomes RAW and its resolved target REFINED. A curator changes a group or refined-from link
 * through a P4K correction of the record (REQ-P4K-091). A material no record reconciles takes the
 * group of its {@code ResourceType} ({@link P4kMaterialTypeGroups}), and an APPLY attests the
 * origin of each value a record states (REQ-P4K-085) and settles the commodity cases it no longer
 * raises. Before the match the leftover materials nothing references are retired ({@link
 * P4kSeededCommodityRetirement}, {@link P4kMaterialTwins}).
 */
@Component
@RequiredArgsConstructor
public class P4kCommodityReconciler {

  /** The column of the material type. */
  static final String TYPE = "type";

  /** The column of the density. */
  static final String DENSITY = "density_g_per_cc";

  /** The column of the {@code subtypeGuid}. */
  static final String SUBTYPE = "p4k_subtype_uuid";

  /** The column of the description. */
  private static final String DESCRIPTION = "description";

  /** The reasons of the commodity cases a run settles itself (REQ-P4K-016). */
  private static final List<P4kReviewReason> SETTLED_REASONS =
      List.of(P4kReviewReason.GUID_CONFLICT);

  /** The reasons a run settles as well when it knows what references each commodity. */
  private static final List<P4kReviewReason> REFERENCE_REASONS =
      List.of(
          P4kReviewReason.SEEDED_NOT_CREATABLE,
          P4kReviewReason.RESOURCE_JOIN_NONE,
          P4kReviewReason.RESOURCE_JOIN_SEVERAL);

  private final MaterialRepository materialRepository;
  private final P4kReviewCaseRepository reviewCaseRepository;
  private final P4kRunResolvedCases resolvedCases;
  private final P4kSeededCommodityRetirement seededRetirement;
  private final P4kMaterialTwins twins;

  /**
   * Retires the leftover materials, reconciles every commodity, groups the other materials by their
   * {@code ResourceType} and, on an APPLY, settles the commodity cases the run no longer raises;
   * the resource groups must be reconciled first.
   *
   * @param catalogue the catalogue, whose blueprints and commodities reference the commodities
   * @param types the catalogue's resource types
   * @param context the run
   * @return which materials the run gives a resource group, which the game files know and which it
   *     creates without a group
   */
  @NotNull
  public Outcome reconcile(
      @NotNull P4kCatalogue catalogue,
      @NotNull P4kResourceTypes types,
      @NotNull P4kImportContext context) {
    List<Material> loaded = materialRepository.findAll();
    P4kCommodityJoin join =
        P4kCommodityJoin.of(catalogue, types, byP4kUuid(loaded)::get, context.getRows());
    join.reviewUnresolved(context);
    context.indexRepeated(P4kKind.COMMODITY, join.commodities());
    List<Material> stored = retireLeftovers(loaded, catalogue, join, context);
    P4kRunRows run = context.getRows();
    P4kRowIndex<Material> materials =
        new P4kRowIndex<>(stored, run::p4kUuid, run::wikiUuid, _ -> null, run::name);
    context.indexCommodityRows(materials);
    Map<P4kCommodityDto, Reconciled> rows =
        match(
            catalogue,
            join,
            P4kCommodityRules.of(catalogue.commodities(), join, stored, run),
            context);
    Refinements refinements = link(rows, join, context);
    if (context.isApply()) {
      rows.forEach((commodity, row) -> attest(row.row(), commodity, refinements, context));
    }
    rows.values().stream()
        .map(Reconciled::writer)
        .filter(Objects::nonNull)
        .forEach(writer -> context.getReport().matched(P4kKind.COMMODITY, writer.isChanged()));
    Outcome outcome = outcome(catalogue, types, stored, rows, context);
    if (context.isApply()) {
      settle(SETTLED_REASONS, catalogue, context);
      if (join.isWhole()) {
        settle(REFERENCE_REASONS, catalogue, context);
      }
    }
    return outcome;
  }

  @NotNull
  private static Map<UUID, Material> byP4kUuid(@NotNull List<Material> materials) {
    Map<UUID, Material> byGuid = new HashMap<>();
    for (Material material : materials) {
      if (material.getP4kUuid() != null) {
        byGuid.put(material.getP4kUuid(), material);
      }
    }
    return byGuid;
  }

  private void settle(
      @NotNull List<P4kReviewReason> reasons,
      @NotNull P4kCatalogue catalogue,
      @NotNull P4kImportContext context) {
    resolvedCases.settleRun(
        P4kKind.COMMODITY,
        reasons,
        catalogue.commodities(),
        catalogue.head().isComplete(P4kKind.COMMODITY),
        context);
  }

  /**
   * Retires the leftover materials before the match: the seeded commodities no rule would create
   * (REQ-P4K-076), then the admin and Wiki-only twins (REQ-P4K-077, REQ-P4K-078).
   *
   * @param loaded the stored materials
   * @param catalogue the catalogue
   * @param join the run's join
   * @param context the run
   * @return the materials the run matches: the stored ones without those whose identity a twin took
   *     or that a twin replaces
   */
  @NotNull
  private List<Material> retireLeftovers(
      @NotNull List<Material> loaded,
      @NotNull P4kCatalogue catalogue,
      @NotNull P4kCommodityJoin join,
      @NotNull P4kImportContext context) {
    P4kCommodityRules rules =
        P4kCommodityRules.of(catalogue.commodities(), join, loaded, context.getRows());
    Set<Material> leaving = Collections.newSetFromMap(new IdentityHashMap<>());
    leaving.addAll(seededRetirement.retire(loaded, join, rules, context));
    leaving.addAll(twins.settle(without(loaded, leaving), rules, context));
    return without(loaded, leaving);
  }

  /**
   * Leaves the given materials out of a list.
   *
   * @param rows the materials
   * @param left the materials to leave out
   * @return the other materials, in list order
   */
  @NotNull
  @Unmodifiable
  private static List<Material> without(@NotNull List<Material> rows, @NotNull Set<Material> left) {
    return rows.stream().filter(row -> !left.contains(row)).toList();
  }

  /**
   * Matches every leading commodity record, enriches and stamps its row and creates a referenced
   * one; a packaging another record leads is covered (REQ-P4K-071). What cannot be read of a record
   * without a row is reported too, since others are joined by it.
   *
   * @param catalogue the catalogue
   * @param join the run's join
   * @param rules the commodity rules of the match
   * @param context the run
   * @return the matched and created materials per record, in catalogue order
   */
  @NotNull
  private Map<P4kCommodityDto, Reconciled> match(
      @NotNull P4kCatalogue catalogue,
      @NotNull P4kCommodityJoin join,
      @NotNull P4kCommodityRules rules,
      @NotNull P4kImportContext context) {
    P4kRowIndex<Material> materials = context.commodityRows();
    P4kRowMatcher<Material> matcher =
        new P4kRowMatcher<>(
            P4kKind.COMMODITY,
            materials::byP4kUuid,
            materials::byWikiUuid,
            context.getRows()::wikiUuid,
            "scwiki_uuid",
            _ -> List.of(),
            materials::byName,
            row -> row.getSourceSystems() == MaterialSourceSystem.P4K,
            rules);
    Map<P4kCommodityDto, Reconciled> rows = new LinkedHashMap<>();
    for (P4kCommodityDto commodity : catalogue.commodities()) {
      if (!join.leads(commodity)) {
        context.getReport().covered(P4kKind.COMMODITY, commodity);
        reportUnreadable(commodity, context);
        continue;
      }
      boolean creatable = join.isCreatable(commodity);
      P4kRowMatcher.Match<Material> match =
          matcher.match(
              commodity, null, commodity.nameEn(), join.mayBeCreatable(commodity), context);
      if (match instanceof P4kRowMatcher.Matched<Material>(Material row, UUID guid)) {
        P4kRowWriter writer = new P4kRowWriter(context, P4kKind.COMMODITY, commodity);
        enrich(writer, row, commodity, guid, context);
        writer.lead(
            P4kReportColumns.NAME_DE,
            row.getNameDe(),
            P4kFields.germanName(commodity.name()),
            row::setNameDe);
        if (creatable && row.getSourceSystems() == MaterialSourceSystem.P4K) {
          writer.lead("is_visible", row.getIsVisible(), true, row::setIsVisible, String::valueOf);
        }
        context.stamp(P4kKind.COMMODITY, commodity, row, guid);
        materials.add(row);
        rows.put(commodity, new Reconciled(row, writer));
      } else if (match instanceof P4kRowMatcher.Unmatched<Material>(UUID guid)) {
        Material created = creatable ? create(commodity, guid, context) : null;
        if (created == null) {
          context.getReport().unmatched(P4kKind.COMMODITY, commodity);
          reportUnreadable(commodity, context);
        } else {
          rows.put(commodity, new Reconciled(created, null));
        }
      }
    }
    return rows;
  }

  /**
   * Links every reconciled material to the material its {@code refinedSubtypeGuid} joins, or to the
   * material an admin assigned to that resource.
   *
   * @param rows the reconciled materials per record
   * @param join the run's join
   * @param context the run
   * @return what the run states about refining
   */
  @NotNull
  private Refinements link(
      @NotNull Map<P4kCommodityDto, Reconciled> rows,
      @NotNull P4kCommodityJoin join,
      @NotNull P4kImportContext context) {
    P4kResourceAssignments assignments =
        new P4kResourceAssignments(materialRepository, reviewCaseRepository);
    Refinements refinements = new Refinements(new IdentityHashMap<>(), new IdentityHashMap<>());
    rows.forEach((commodity, source) -> {
      P4kCommodityDto targetRecord = join.single(commodity.refinedSubtypeGuid().value());
      Reconciled target = targetRecord == null ? null : rows.get(targetRecord);
      if (targetRecord != null && target != null) {
        P4kValueOrigin origin =
            commodity.refinedSubtypeGuid().origin().and(targetRecord.subtypeGuid().origin());
        linkRefined(source, target, origin, refinements, context);
      } else if (targetRecord == null) {
        linkAssigned(source, commodity, assignments, refinements, context);
      }
    });
    return refinements;
  }

  /**
   * What a run states about refining, each statement with its origin (REQ-P4K-085).
   *
   * @param refinedInto the material each reconciled material refines into, by refining material
   * @param refinedTargets the origin of the {@code REFINED} type the run writes, by material
   */
  private record Refinements(
      @NotNull Map<Material, P4kSourced<Material>> refinedInto,
      @NotNull Map<Material, P4kValueOrigin> refinedTargets) {

    /**
     * Returns the type the run states for a reconciled material: {@code REFINED} for a material
     * another one refines into, else {@code RAW} for one with a {@code refinedSubtypeGuid}; a
     * material UEX knows keeps its own type.
     *
     * @param row the material
     * @param commodity its record
     * @return the type with its origin, absent when the run states none
     */
    @NotNull
    P4kSourced<MaterialType> typeOf(@NotNull Material row, @NotNull P4kCommodityDto commodity) {
      if (row.getIdCommodity() != null) {
        return P4kSourced.absent();
      }
      P4kValueOrigin refined = refinedTargets.get(row);
      if (refined != null) {
        return new P4kSourced<>(MaterialType.REFINED, refined);
      }
      P4kSourced<String> refinedSubtype = commodity.refinedSubtypeGuid();
      return refinedSubtype.value() == null
          ? P4kSourced.absent()
          : new P4kSourced<>(MaterialType.RAW, refinedSubtype.origin());
    }
  }

  /**
   * Attests the origin of each column that holds the value the record states for it, and removes
   * the attestation of each that holds another (REQ-P4K-085).
   *
   * @param row the material after the run's writes
   * @param commodity the record
   * @param refinements what the run states about refining
   * @param context the run
   */
  private static void attest(
      @NotNull Material row,
      @NotNull P4kCommodityDto commodity,
      @NotNull Refinements refinements,
      @NotNull P4kImportContext context) {
    P4kLocalisedText name = commodity.name();
    P4kValueOrigin nameOrigin = P4kLocalisedText.originOf(name);
    P4kLocalisedText description = commodity.description();
    P4kSourced<String> group = commodity.typeGuid();
    P4kSourced<String> subtype = commodity.subtypeGuid();
    P4kSourced<Double> density = commodity.densityGramsPerCubicCentimetre();
    P4kSourced<MaterialType> type = refinements.typeOf(row, commodity);
    P4kSourced<Material> refinedInto =
        refinements.refinedInto().getOrDefault(row, P4kSourced.absent());
    row.setP4kValueOrigins(
        row.getP4kValueOrigins()
            .confirm(
                P4kReportColumns.NAME,
                row.getName(),
                commodity.displayName(),
                commodity.displayNameOrigin())
            .confirm(
                P4kReportColumns.NAME_DE, row.getNameDe(), P4kFields.germanName(name), nameOrigin)
            .confirm(
                P4kReportColumns.RESOURCE_GROUP,
                row.getCategory(),
                context.resourceGroup(group.value()),
                group.origin())
            .confirm(DENSITY, row.getDensityGramPerCc(), density.value(), density.origin())
            .confirm(
                SUBTYPE, row.getP4kSubtypeUuid(), P4kGuids.parse(subtype.value()), subtype.origin())
            .confirm(TYPE, row.getType(), type.value(), type.origin())
            .confirm(
                P4kReportColumns.REFINED_MATERIAL,
                row.getRefinedMaterial(),
                refinedInto.value(),
                refinedInto.origin())
            .confirm(
                DESCRIPTION,
                row.getDescription(),
                StringNormalization.blankToNull(P4kLocalisedText.enOf(description)),
                P4kLocalisedText.originOf(description))
            .confirm(
                "name_key",
                row.getNameKey(),
                P4kFields.storedNameKey(P4kLocalisedText.keyOf(name)),
                nameOrigin));
  }

  /**
   * Collects what the group review needs, after the materials no record reconciled took the group
   * of their {@code ResourceType} (REQ-P4K-073).
   *
   * @param catalogue the catalogue
   * @param types the catalogue's resource types
   * @param stored the stored materials
   * @param rows the reconciled materials per record
   * @param context the run
   * @return the outcome
   */
  @NotNull
  private static Outcome outcome(
      @NotNull P4kCatalogue catalogue,
      @NotNull P4kResourceTypes types,
      @NotNull List<Material> stored,
      @NotNull Map<P4kCommodityDto, Reconciled> rows,
      @NotNull P4kImportContext context) {
    Set<UUID> grouped = new HashSet<>();
    Set<UUID> known = new HashSet<>();
    List<Material> createdWithoutGroup = new ArrayList<>();
    Set<Material> reconciled = Collections.newSetFromMap(new IdentityHashMap<>());
    rows.forEach((commodity, row) -> {
      Material material = row.row();
      reconciled.add(material);
      if (material.getId() != null) {
        known.add(material.getId());
      }
      if (context.resourceGroup(commodity.typeGuid().value()) == null) {
        if (row.writer() == null) {
          createdWithoutGroup.add(material);
        }
      } else if (material.getId() != null) {
        grouped.add(material.getId());
      }
    });
    List<Material> others = stored.stream().filter(row -> !reconciled.contains(row)).toList();
    grouped.addAll(P4kMaterialTypeGroups.assign(others, types, context));
    Set<UUID> listed =
        catalogue.commodities().stream()
            .map(P4kCommodityDto::parsedGuid)
            .filter(Objects::nonNull)
            .collect(Collectors.toUnmodifiableSet());
    others.stream()
        .filter(row ->
            row.getId() != null
                && P4kMaterialTypeGroups.isKnown(row, listed, types, context.getRows()))
        .forEach(row -> known.add(row.getId()));
    return new Outcome(
        Set.copyOf(grouped), Set.copyOf(known), types.isWhole(), List.copyOf(createdWithoutGroup));
  }

  /**
   * What the commodities of a run leave for the group review (REQ-P4K-025, REQ-P4K-074) and the
   * hide of the materials no game source knows (REQ-P4K-075).
   *
   * @param grouped the saved materials the run gives a resource group from their record or their
   *     {@code ResourceType}; a material whose group an admin overrides is left out, its stored
   *     group decides
   * @param known the saved materials the game files know: those a record of the run reconciled,
   *     those holding a listed commodity's GUID and those standing for a {@code ResourceType}
   * @param whole whether the catalogue tells every name the game files know a material by
   * @param createdWithoutGroup the materials the run creates whose record names no group, unsaved
   *     in a preview
   */
  public record Outcome(
      @NotNull @Unmodifiable Set<UUID> grouped,
      @NotNull @Unmodifiable Set<UUID> known,
      boolean whole,
      @NotNull @Unmodifiable List<Material> createdWithoutGroup) {}

  /**
   * Writes the values the P4K leads or fills onto a matched material.
   *
   * @param writer the row's writer
   * @param row the material
   * @param commodity the record
   * @param guid the record's GUID
   * @param context the run
   */
  private void enrich(
      @NotNull P4kRowWriter writer,
      @NotNull Material row,
      @NotNull P4kCommodityDto commodity,
      @NotNull UUID guid,
      @NotNull P4kImportContext context) {
    String name = P4kLocalisedText.isUnreadable(commodity.name()) ? null : commodity.displayName();
    if (name != null
        && !name.equals(context.key(P4kKind.COMMODITY, row, P4kRowKey.NAME, Material::getName))) {
      if (nameHeldElsewhere(name, row, context)) {
        context
            .getReport()
            .review(P4kKind.COMMODITY, commodity, guid, P4kReviewReason.GUID_CONFLICT, row.getId());
      } else {
        context.getReleasedNames().take(P4kKind.COMMODITY, name, materialRepository::flush);
        writer.leadKey(
            P4kRowKey.NAME, P4kReportColumns.NAME, row, Material::getName, name, row::setName);
      }
    }
    writer.lead(
        P4kReportColumns.RESOURCE_GROUP,
        row.getCategory(),
        context.resourceGroup(commodity.typeGuid().value()),
        row::setCategory,
        context.keys(P4kKind.RESOURCE_GROUP, P4kRowKey.NAME, MaterialCategory::getName));
    writer.lead(
        DENSITY,
        row.getDensityGramPerCc(),
        commodity.densityGramsPerCubicCentimetre().value(),
        row::setDensityGramPerCc,
        String::valueOf);
    writer.lead(
        SUBTYPE,
        row.getP4kSubtypeUuid(),
        P4kGuids.parse(commodity.subtypeGuid().value()),
        row::setP4kSubtypeUuid,
        UUID::toString);
    if (row.getIdCommodity() == null && commodity.refinedSubtypeGuid().value() != null) {
      writer.lead(TYPE, row.getType(), MaterialType.RAW, row::setType, MaterialType::name);
    }
    writer.fillGameText(
        DESCRIPTION,
        row.getDescription(),
        P4kLocalisedText.enOf(commodity.description()),
        row::setDescription);
    writer.nameKey(row.getNameKey(), P4kLocalisedText.keyOf(commodity.name()), row::setNameKey);
    reportUnreadable(commodity, context);
  }

  private static void reportUnreadable(
      @NotNull P4kCommodityDto commodity, @NotNull P4kImportContext context) {
    P4kImportReport report = context.getReport();
    report.ifUnreadable(P4kKind.COMMODITY, commodity, P4kReportColumns.NAME, commodity.name());
    report.ifUnreadable(P4kKind.COMMODITY, commodity, DESCRIPTION, commodity.description());
    report.ifUnreadable(
        P4kKind.COMMODITY, commodity, P4kReportColumns.RESOURCE_GROUP, commodity.typeGuid());
    report.ifUnreadable(
        P4kKind.COMMODITY, commodity, DENSITY, commodity.densityGramsPerCubicCentimetre());
    report.ifUnreadable(P4kKind.COMMODITY, commodity, SUBTYPE, commodity.subtypeGuid());
    report.ifUnreadable(
        P4kKind.COMMODITY,
        commodity,
        P4kReportColumns.REFINED_MATERIAL,
        commodity.refinedSubtypeGuid());
  }

  /**
   * Whether another material already holds a name, ignoring case; the name is unique.
   *
   * @param name the name the P4K leads
   * @param row the material that would take it
   * @param context the run
   * @return {@code true} when writing it would collide
   */
  private static boolean nameHeldElsewhere(
      @NotNull String name, @NotNull Material row, @NotNull P4kImportContext context) {
    return context.commodityRows().byName(name).stream()
        .anyMatch(other -> !Objects.equals(other.getId(), row.getId()));
  }

  /**
   * Creates a referenced commodity, visible at once, or in a preview counts it (REQ-P4K-026).
   *
   * @param commodity the record
   * @param guid the record's GUID, {@code null} when it has none
   * @param context the run
   * @return the created material (unsaved in a preview), or {@code null} when it has no GUID or
   *     name, or its name is taken or does not fit its column
   */
  @Nullable
  private Material create(
      @NotNull P4kCommodityDto commodity, @Nullable UUID guid, @NotNull P4kImportContext context) {
    String name = commodity.displayName();
    if (guid == null || name == null || !context.commodityRows().byName(name).isEmpty()) {
      return null;
    }
    Material row = new Material();
    row.setName(name);
    row.setNameDe(P4kFields.germanName(commodity.name()));
    row.setType(
        commodity.refinedSubtypeGuid().value() == null ? MaterialType.NO_REFINE : MaterialType.RAW);
    row.setSourceSystems(MaterialSourceSystem.P4K);
    row.setIsVisible(true);
    row.setCategory(context.resourceGroup(commodity.typeGuid().value()));
    Double density = commodity.densityGramsPerCubicCentimetre().value();
    if (density != null) {
      row.setDensityGramPerCc(density);
    }
    row.setP4kSubtypeUuid(P4kGuids.parse(commodity.subtypeGuid().value()));
    row.setDescription(P4kLocalisedText.enOf(commodity.description()));
    row.setNameKey(P4kFields.storedNameKey(P4kLocalisedText.keyOf(commodity.name())));
    if (!P4kNewRows.admit(P4kKind.COMMODITY, commodity, row, context)) {
      return null;
    }
    context.stamp(P4kKind.COMMODITY, commodity, row, guid);
    context.getReleasedNames().take(P4kKind.COMMODITY, name, materialRepository::flush);
    context.commodityRows().add(context.isApply() ? materialRepository.save(row) : row);
    context.getReport().added(P4kKind.COMMODITY, commodity);
    reportUnreadable(commodity, context);
    return row;
  }

  /**
   * Links a material to the material an admin assigned to its {@code refinedSubtypeGuid}, which
   * joins no commodity of the catalogue (REQ-P4K-024); the assigned material's type stays the
   * admin's.
   *
   * @param source the refining material
   * @param commodity the source's record
   * @param assignments the admins' resource assignments
   * @param refinements collects what the run states about refining
   * @param context the run
   */
  private void linkAssigned(
      @NotNull Reconciled source,
      @NotNull P4kCommodityDto commodity,
      @NotNull P4kResourceAssignments assignments,
      @NotNull Refinements refinements,
      @NotNull P4kImportContext context) {
    P4kSourced<String> refinedSubtypeGuid = commodity.refinedSubtypeGuid();
    UUID refinedSubtype = P4kGuids.parse(refinedSubtypeGuid.value());
    Material assigned = refinedSubtype == null ? null : assignments.material(refinedSubtype);
    if (assigned != null) {
      linkRefinedMaterial(source, assigned, context);
      refinements
          .refinedInto()
          .put(source.row(), new P4kSourced<>(assigned, refinedSubtypeGuid.origin()));
    }
  }

  /**
   * Links a material to the commodity it refines into and, where UEX does not know the target,
   * marks the target REFINED.
   *
   * @param source the refining material
   * @param target the material its {@code refinedSubtypeGuid} joins
   * @param origin the origin of the join: the source's {@code refinedSubtypeGuid} and the target's
   *     {@code subtypeGuid}
   * @param refinements collects what the run states about refining
   * @param context the run
   */
  private void linkRefined(
      @NotNull Reconciled source,
      @NotNull Reconciled target,
      @NotNull P4kValueOrigin origin,
      @NotNull Refinements refinements,
      @NotNull P4kImportContext context) {
    Material refined = target.row();
    linkRefinedMaterial(source, refined, context);
    refinements.refinedInto().put(source.row(), new P4kSourced<>(refined, origin));
    if (refined.getIdCommodity() == null) {
      target.write(
          TYPE,
          refined.getType(),
          MaterialType.REFINED,
          refined::setType,
          MaterialType::name,
          context);
      refinements.refinedTargets().merge(refined, origin, P4kValueOrigin::and);
    }
  }

  /**
   * Writes the material a source refines into.
   *
   * @param source the refining material
   * @param refined the material the P4K names
   * @param context the run
   */
  private static void linkRefinedMaterial(
      @NotNull Reconciled source, @NotNull Material refined, @NotNull P4kImportContext context) {
    Material row = source.row();
    source.write(
        P4kReportColumns.REFINED_MATERIAL,
        row.getRefinedMaterial(),
        refined,
        row::setRefinedMaterial,
        context.keys(P4kKind.COMMODITY, P4kRowKey.NAME, Material::getName),
        context);
  }

  /**
   * A material the run matched or created.
   *
   * @param row the material
   * @param writer the writer of a matched row; {@code null} for a row the run created
   */
  private record Reconciled(@NotNull Material row, @Nullable P4kRowWriter writer) {

    /**
     * Writes a value the P4K leads: through the writer on a matched row, and directly on a row the
     * run created, whose creation the report already lists.
     *
     * @param column the column written
     * @param current the row's value
     * @param incoming the catalogue's value
     * @param setter writes the value
     * @param label renders a value for the report
     * @param context the run
     * @param <V> the value type
     */
    <V> void write(
        @NotNull String column,
        @Nullable V current,
        @NotNull V incoming,
        @NotNull Consumer<V> setter,
        @NotNull Function<V, String> label,
        @NotNull P4kImportContext context) {
      if (writer != null) {
        writer.lead(column, current, incoming, setter, label);
      } else if (context.isApply()) {
        setter.accept(incoming);
      }
    }
  }
}

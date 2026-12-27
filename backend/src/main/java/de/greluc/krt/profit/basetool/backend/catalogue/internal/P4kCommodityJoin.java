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
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kBlueprintDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCatalogue;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCommodityDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kGuids;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kRecord;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * The n:1 join of a {@code ResourceType} to the commodities that carry it as their {@code
 * subtypeGuid} (REQ-P4K-024, REQ-P4K-026), for one catalogue. Records sharing the {@code
 * subtypeGuid}, the English name and the {@code typeGuid} are packagings of one commodity
 * (REQ-P4K-071): the record whose class name is the type's, ignoring case, else the lowest class
 * name, leads it, and the join yields only the leading record. A blueprint ingredient's {@code
 * resourceGuid} and a commodity's {@code refinedSubtypeGuid} reference a {@code ResourceType}; the
 * join yields zero, one or several commodities, and only exactly one resolves. Where the catalogue
 * does not tell the {@code subtypeGuid}, the name or the {@code typeGuid} of a record, the stored
 * one of its material counts (REQ-P4K-003).
 */
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
final class P4kCommodityJoin {

  /** Orders the packagings of one commodity: the lowest class name, ignoring case, first. */
  private static final Comparator<P4kCommodityDto> BY_CLASS_NAME =
      Comparator.comparing(
          (P4kCommodityDto commodity) -> Objects.requireNonNullElse(commodity.className(), ""),
          String.CASE_INSENSITIVE_ORDER.thenComparing(Comparator.naturalOrder()));

  /** What the records are known by. */
  @NotNull private final Map<P4kCommodityDto, P4kCommodityIdentity> identities;

  /** The leading records per {@code subtypeGuid}. */
  @NotNull private final Map<UUID, List<P4kCommodityDto>> bySubtype;

  /** The leading record of every record, the record itself when it leads. */
  @NotNull private final Map<P4kCommodityDto, P4kCommodityDto> leaders;

  /** The leading records, in catalogue order. */
  @NotNull private final List<P4kCommodityDto> commodities;

  /** The first record that references each {@code ResourceType}, in catalogue order. */
  @NotNull private final Map<UUID, P4kRecord> referencedBy;

  /** Whether the run knows every reference and the {@code ResourceType} of every commodity. */
  private final boolean whole;

  /**
   * Builds the join of a catalogue: every commodity's packagings, every leading record by its
   * {@code subtypeGuid}, and every {@code ResourceType} a blueprint ingredient or a {@code
   * refinedSubtypeGuid} references.
   *
   * @param catalogue the catalogue
   * @param types the catalogue's resource types, whose class names pick a commodity's leading
   *     record
   * @param stored finds the stored material of a commodity's GUID
   * @param rows what the stored materials hold within the run
   * @return the join
   */
  @NotNull
  static P4kCommodityJoin of(
      @NotNull P4kCatalogue catalogue,
      @NotNull P4kResourceTypes types,
      @NotNull Function<UUID, @Nullable Material> stored,
      @NotNull P4kRunRows rows) {
    Map<P4kCommodityDto, P4kCommodityIdentity> identities = new HashMap<>();
    catalogue
        .commodities()
        .forEach(record -> identities.put(record, P4kCommodityIdentity.of(record, stored, rows)));
    Map<P4kCommodityDto, P4kCommodityDto> leaders =
        leaders(catalogue.commodities(), identities, types, stored);
    Map<UUID, List<P4kCommodityDto>> bySubtype = new HashMap<>();
    List<P4kCommodityDto> commodities = new ArrayList<>();
    for (P4kCommodityDto commodity : catalogue.commodities()) {
      if (!commodity.equals(leaders.get(commodity))) {
        continue;
      }
      commodities.add(commodity);
      UUID subtype = Objects.requireNonNull(identities.get(commodity)).subtype();
      if (subtype != null) {
        bySubtype.computeIfAbsent(subtype, _ -> new ArrayList<>()).add(commodity);
      }
    }
    Map<UUID, P4kRecord> referencedBy = new LinkedHashMap<>();
    for (P4kBlueprintDto blueprint : catalogue.blueprints()) {
      List<P4kBlueprintDto.Ingredient> ingredients = blueprint.ingredients().readable();
      if (ingredients != null) {
        for (P4kBlueprintDto.Ingredient ingredient : ingredients) {
          reference(referencedBy, ingredient == null ? null : ingredient.resourceGuid(), blueprint);
        }
      }
    }
    for (P4kCommodityDto commodity : catalogue.commodities()) {
      reference(referencedBy, commodity.refinedSubtypeGuid().value(), commodity);
    }
    return new P4kCommodityJoin(
        identities,
        bySubtype,
        leaders,
        List.copyOf(commodities),
        referencedBy,
        isEveryReferenceTold(catalogue, identities));
  }

  /**
   * Whether the run knows what every blueprint and every commodity references and which {@code
   * ResourceType} every commodity is of.
   *
   * @param catalogue the catalogue
   * @param identities what the commodities are known by
   * @return {@code false} when one of them is left out or nobody can read it
   */
  private static boolean isEveryReferenceTold(
      @NotNull P4kCatalogue catalogue,
      @NotNull Map<P4kCommodityDto, P4kCommodityIdentity> identities) {
    return catalogue.head().isComplete(P4kKind.BLUEPRINT)
        && catalogue.head().isComplete(P4kKind.COMMODITY)
        && catalogue.blueprints().stream()
            .noneMatch(blueprint -> blueprint.ingredients().keepsStored())
        && catalogue.commodities().stream()
            .noneMatch(commodity -> commodity.refinedSubtypeGuid().keepsStored())
        && identities.values().stream().allMatch(P4kCommodityIdentity::isSubtypeKnown);
  }

  /**
   * Finds the leading record of every commodity record: the records of one {@code subtypeGuid},
   * folded English name and {@code typeGuid} are one commodity, led by the record whose class name
   * is the type's, else by the one a stored material holds the GUID of, else by the lowest class
   * name; any other record leads itself. A record nobody can tell the name or the {@code typeGuid}
   * of belongs to the only commodity it may be a packaging of.
   *
   * @param records the commodity records
   * @param identities what the records are known by
   * @param types the resource types
   * @param stored finds the stored material of a commodity's GUID
   * @return the leading record per record
   */
  @NotNull
  private static Map<P4kCommodityDto, P4kCommodityDto> leaders(
      @NotNull List<P4kCommodityDto> records,
      @NotNull Map<P4kCommodityDto, P4kCommodityIdentity> identities,
      @NotNull P4kResourceTypes types,
      @NotNull Function<UUID, @Nullable Material> stored) {
    Map<P4kCommodityIdentity.Packaging, List<P4kCommodityDto>> packagings = new LinkedHashMap<>();
    for (P4kCommodityDto record : records) {
      P4kCommodityIdentity.Packaging key =
          Objects.requireNonNull(identities.get(record)).packaging();
      if (key != null) {
        packagings.computeIfAbsent(key, _ -> new ArrayList<>()).add(record);
      }
    }
    Set<P4kCommodityIdentity.Packaging> told = Set.copyOf(packagings.keySet());
    Map<P4kCommodityDto, P4kCommodityDto> leaders = new HashMap<>();
    for (P4kCommodityDto record : records) {
      P4kCommodityIdentity identity = Objects.requireNonNull(identities.get(record));
      if (identity.packaging() != null) {
        continue;
      }
      P4kCommodityIdentity.Packaging key = identity.onlyOneOf(told);
      if (key == null) {
        leaders.put(record, record);
      } else {
        Objects.requireNonNull(packagings.get(key)).add(record);
      }
    }
    packagings.forEach((key, members) -> {
      P4kCommodityDto leader = leading(members, types.type(key.subtype()), stored);
      members.forEach(member -> leaders.put(member, leader));
    });
    return leaders;
  }

  @NotNull
  private static P4kCommodityDto leading(
      @NotNull List<P4kCommodityDto> packagings,
      @Nullable P4kResourceTypes.Type type,
      @NotNull Function<UUID, @Nullable Material> stored) {
    String typeClass = type == null ? null : type.className();
    if (typeClass == null) {
      return packagings.stream()
          .filter(
              record -> record.parsedGuid() != null && stored.apply(record.parsedGuid()) != null)
          .min(BY_CLASS_NAME)
          .orElseGet(() -> packagings.stream().min(BY_CLASS_NAME).orElseThrow());
    }
    return packagings.stream()
        .filter(record -> typeClass.equalsIgnoreCase(record.className()))
        .findFirst()
        .orElseGet(() -> packagings.stream().min(BY_CLASS_NAME).orElseThrow());
  }

  /**
   * Remembers the first record that references a {@code ResourceType}.
   *
   * @param referencedBy the references so far
   * @param resourceGuid the referenced GUID text, or {@code null}
   * @param record the referencing record
   */
  private static void reference(
      @NotNull Map<UUID, P4kRecord> referencedBy,
      @Nullable String resourceGuid,
      @NotNull P4kRecord record) {
    UUID guid = P4kGuids.parse(resourceGuid);
    if (guid != null) {
      referencedBy.putIfAbsent(guid, record);
    }
  }

  /**
   * Returns the leading records, one per commodity, in catalogue order.
   *
   * @return the leading records
   */
  @NotNull
  @Unmodifiable
  List<P4kCommodityDto> commodities() {
    return commodities;
  }

  /**
   * Whether a record leads its commodity; a record of the catalogue that is no packaging of another
   * always does.
   *
   * @param commodity a record of the catalogue
   * @return {@code false} for a packaging another record leads
   */
  boolean leads(@NotNull P4kCommodityDto commodity) {
    return commodity.equals(leaders.getOrDefault(commodity, commodity));
  }

  /**
   * Returns the record leading a record's commodity.
   *
   * @param commodity a record of the catalogue
   * @return the leading record, the record itself when it leads
   */
  @NotNull
  P4kCommodityDto leader(@NotNull P4kCommodityDto commodity) {
    return leaders.getOrDefault(commodity, commodity);
  }

  /**
   * Returns the {@code ResourceType} a commodity is of.
   *
   * @param commodity a record of the catalogue
   * @return its {@code subtypeGuid}, the stored one where the catalogue does not tell it, or {@code
   *     null} when there is none
   */
  @Nullable
  UUID subtype(@NotNull P4kCommodityDto commodity) {
    P4kCommodityIdentity identity = identities.get(commodity);
    return identity == null ? null : identity.subtype();
  }

  /**
   * Whether the run knows every reference and the {@code ResourceType} of every commodity, so a
   * commodity without a reference is one nothing references (REQ-P4K-003).
   *
   * @return {@code false} when the catalogue leaves one open
   */
  boolean isWhole() {
    return whole;
  }

  /**
   * Returns the one commodity a {@code ResourceType} joins.
   *
   * @param resourceGuid the {@code ResourceType} GUID text, or {@code null}
   * @return its leading record, or {@code null} when the join yields none or several commodities
   */
  @Nullable
  P4kCommodityDto single(@Nullable String resourceGuid) {
    return single(P4kGuids.parse(resourceGuid));
  }

  /**
   * Returns the one commodity a {@code ResourceType} joins.
   *
   * @param guid the {@code ResourceType} GUID, or {@code null}
   * @return its leading record, or {@code null} when the join yields none or several commodities
   */
  @Nullable
  P4kCommodityDto single(@Nullable UUID guid) {
    List<P4kCommodityDto> joined = guid == null ? null : bySubtype.get(guid);
    return joined != null && joined.size() == 1 ? joined.getFirst() : null;
  }

  /**
   * Whether the seeding rule creates a commodity: a record of the run references its {@code
   * ResourceType}, and the join of that reference yields this commodity alone (REQ-P4K-026).
   *
   * @param commodity the commodity record
   * @return {@code true} when an unmatched record is created
   */
  boolean isCreatable(@NotNull P4kCommodityDto commodity) {
    UUID subtype = subtype(commodity);
    return subtype != null
        && referencedBy.containsKey(subtype)
        && commodity.equals(single(subtype));
  }

  /**
   * Whether the seeding rule may create a commodity: it does, or a value nobody knows may be what
   * keeps it from doing so (REQ-P4K-003).
   *
   * @param commodity the commodity record
   * @return {@code false} when the catalogue tells that the rule creates no such commodity
   */
  boolean mayBeCreatable(@NotNull P4kCommodityDto commodity) {
    return !whole || isCreatable(commodity);
  }

  /**
   * Opens the review case of every referenced {@code ResourceType} the join resolves to no
   * commodity or to several (REQ-P4K-024).
   *
   * @param context the run
   */
  void reviewUnresolved(@NotNull P4kImportContext context) {
    referencedBy.forEach((guid, record) -> {
      int joined = bySubtype.getOrDefault(guid, List.of()).size();
      if (joined != 1) {
        P4kReviewReason reason =
            joined == 0
                ? P4kReviewReason.RESOURCE_JOIN_NONE
                : P4kReviewReason.RESOURCE_JOIN_SEVERAL;
        context.getReport().review(P4kKind.COMMODITY, record, guid, reason, null);
      }
    });
  }
}

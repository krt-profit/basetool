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

package de.greluc.krt.profit.basetool.backend.blueprint.internal;

import de.greluc.krt.profit.basetool.backend.audit.api.AuditDetails;
import de.greluc.krt.profit.basetool.backend.audit.api.AuditRecorder;
import de.greluc.krt.profit.basetool.backend.audit.api.BlueprintAuditEventType;
import de.greluc.krt.profit.basetool.backend.blueprint.api.BlueprintImportEntryDto;
import de.greluc.krt.profit.basetool.backend.blueprint.api.BlueprintImportPreviewDto;
import de.greluc.krt.profit.basetool.backend.blueprint.api.BlueprintImportStatus;
import de.greluc.krt.profit.basetool.backend.blueprint.api.BlueprintImportSuggestionDto;
import de.greluc.krt.profit.basetool.backend.blueprint.api.BlueprintImports;
import de.greluc.krt.profit.basetool.backend.blueprint.api.BlueprintMetricNames;
import de.greluc.krt.profit.basetool.backend.blueprint.api.BlueprintSource;
import de.greluc.krt.profit.basetool.backend.blueprint.api.NameResolution;
import de.greluc.krt.profit.basetool.backend.blueprint.api.ParsedEntry;
import de.greluc.krt.profit.basetool.backend.blueprint.api.PersonalBlueprint;
import de.greluc.krt.profit.basetool.backend.blueprint.api.PersonalBlueprintRepository;
import de.greluc.krt.profit.basetool.backend.blueprint.api.ProductKeys;
import de.greluc.krt.profit.basetool.backend.blueprint.api.ResolvedProduct;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemRepository;
import de.greluc.krt.profit.basetool.backend.kernel.BadRequestException;
import de.greluc.krt.profit.basetool.backend.kernel.FuzzyNameMatcher;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.annotation.PostConstruct;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import tools.jackson.databind.ObjectMapper;

/**
 * Imports a user's blueprints from an uploaded export (REQ-INV-014) in two steps.
 *
 * <ol>
 *   <li>{@link #previewImport(UUID, MultipartFile)} resolves each entry by structural tag, exact
 *       name, alias, the untagged name (REQ-INV-050), then fuzzy suggestion, without persisting
 *       anything.
 *   <li>{@link #applyImport(UUID, List)} creates the chosen owned-blueprint rows and learns an
 *       alias for every manual pick.
 * </ol>
 *
 * <p>Works on an explicit owner id and never reads the security context.
 */
@Service
@RequiredArgsConstructor
@Slf4j
@Transactional(readOnly = true)
public class BlueprintImportService implements BlueprintImports {

  /**
   * Most entries of one preview that run the fuzzy search over the whole catalogue (REQ-INV-014).
   * An entry beyond it that needs the search is {@code UNMATCHED} without suggestions, for the
   * member to pick by hand.
   */
  static final int MAX_FUZZY_LOOKUPS_PER_IMPORT = 500;

  /** External catalogue every import row and learned alias belongs to. */
  private static final BlueprintExternalAliasSource SOURCE = BlueprintExternalAliasSource.SCMDB;

  /** The score of a suggestion whose name matches the external name exactly. */
  private static final double FULL_MATCH = 1.0;

  private final ObjectMapper objectMapper;
  private final BlueprintProductService blueprintProductService;
  private final ProductKeys productKeys;
  private final FuzzyNameMatcher fuzzyMatcher;
  private final BlueprintExternalAliasRepository aliasRepository;
  private final PersonalBlueprintRepository personalBlueprintRepository;
  private final GameItemRepository gameItemRepository;
  private final AuditRecorder auditRecorder;
  private final MeterRegistry meterRegistry;
  private final BlueprintAliasReviews aliasReviews;

  /** Registers the counter of previews that spent their fuzzy-lookup budget at zero. */
  @PostConstruct
  void registerCounters() {
    meterRegistry.counter(BlueprintMetricNames.IMPORT_FUZZY_BUDGET_EXHAUSTED);
  }

  /**
   * Parses an uploaded export and previews how each unique blueprint resolves for {@code
   * ownerUserId}. Nothing is persisted.
   *
   * @param ownerUserId the {@code app_user.id} the preview is for
   * @param file the uploaded blueprint export JSON
   * @return the preview with per-name rows and per-status counts
   * @throws BadRequestException if {@link BlueprintExportParser#parse} refuses the file: empty, too
   *     large, not valid JSON, no blueprint array, too many entries or a name that is too long
   */
  @NotNull
  public BlueprintImportPreviewDto previewImport(
      @NotNull UUID ownerUserId, @NotNull MultipartFile file) {
    return previewEntries(ownerUserId, BlueprintExportParser.parse(objectMapper, file));
  }

  /**
   * Previews how each already de-duplicated entry resolves for {@code ownerUserId}, as {@link
   * #previewImport} does for an uploaded file. Nothing is persisted.
   *
   * <p>At most {@link #MAX_FUZZY_LOOKUPS_PER_IMPORT} entries run the fuzzy search, in the order
   * given; a later entry that needs it is {@code UNMATCHED} without suggestions.
   *
   * @param ownerUserId the {@code app_user.id} the preview is for
   * @param parsed the entries, one per blueprint
   * @return the preview with per-name rows and per-status counts
   */
  @Override
  @NotNull
  public BlueprintImportPreviewDto previewEntries(
      @NotNull UUID ownerUserId, @NotNull List<ParsedEntry> parsed) {
    Products products = products();
    Map<String, String> tagIndex =
        parsed.stream().anyMatch(e -> e.tag() != null)
            ? blueprintProductService.scwikiKeyToProductKeyIndex()
            : Map.of();
    BlueprintFuzzySearch fuzzy =
        new BlueprintFuzzySearch(
            fuzzyMatcher, productKeys, products.all(), MAX_FUZZY_LOOKUPS_PER_IMPORT);

    List<Resolution> resolutions = new ArrayList<>(parsed.size());
    Set<String> resolvedKeys = new HashSet<>();
    for (ParsedEntry entry : parsed) {
      Resolution resolution = resolve(ownerUserId, entry, products, tagIndex, fuzzy);
      resolutions.add(resolution);
      if (resolution.product != null) {
        resolvedKeys.add(resolution.product.productKey());
      }
    }
    if (fuzzy.refusedLookups() > 0) {
      meterRegistry.counter(BlueprintMetricNames.IMPORT_FUZZY_BUDGET_EXHAUSTED).increment();
      log.info(
          "Blueprint import preview for ownerUserId={}: fuzzy budget of {} lookups spent, {}"
              + " entries left unmatched without a search",
          ownerUserId,
          MAX_FUZZY_LOOKUPS_PER_IMPORT,
          fuzzy.refusedLookups());
    }

    Set<String> ownedKeys = ownedKeys(ownerUserId, resolvedKeys);

    List<BlueprintImportEntryDto> entries = new ArrayList<>(resolutions.size());
    int matched = 0;
    int matchedByAlias = 0;
    int suggested = 0;
    int unmatched = 0;
    int alreadyOwned = 0;
    for (Resolution resolution : resolutions) {
      BlueprintImportStatus status = resolution.status;
      ResolvedProduct product = resolution.product;
      if (product != null && ownedKeys.contains(product.productKey())) {
        status = BlueprintImportStatus.ALREADY_OWNED;
      }
      switch (status) {
        case MATCHED -> matched++;
        case MATCHED_BY_ALIAS -> matchedByAlias++;
        case SUGGESTED -> suggested++;
        case UNMATCHED -> unmatched++;
        case ALREADY_OWNED -> alreadyOwned++;
        case null -> throw new NullPointerException("import status");
      }
      entries.add(
          new BlueprintImportEntryDto(
              resolution.externalName,
              status,
              product == null ? null : product.productKey(),
              product == null ? null : product.productName(),
              product == null ? null : product.outputItemId(),
              resolution.suggestedAcquiredAt,
              resolution.suggestions));
    }

    log.info(
        "Blueprint import preview for ownerUserId={}: total={} matched={} alias={} suggested={}"
            + " unmatched={} alreadyOwned={}",
        ownerUserId,
        entries.size(),
        matched,
        matchedByAlias,
        suggested,
        unmatched,
        alreadyOwned);
    return new BlueprintImportPreviewDto(
        entries.size(), matched, matchedByAlias, suggested, unmatched, alreadyOwned, entries);
  }

  /**
   * Resolves bare product names through the import's own matching chain — exact, alias, pack-tag
   * strip, fuzzy suggestions — without an owner (REQ-XCH-012). Every name may run the fuzzy search;
   * the caller bounds the number of names.
   *
   * @param names the raw product names
   * @return one resolution per name, in the order given
   */
  @Override
  @NotNull
  public List<NameResolution> resolveNames(@NotNull List<String> names) {
    if (names.isEmpty()) {
      return new ArrayList<>();
    }
    Products products = products();
    BlueprintFuzzySearch fuzzy =
        new BlueprintFuzzySearch(fuzzyMatcher, productKeys, products.all(), names.size());
    List<NameResolution> resolutions = new ArrayList<>(names.size());
    for (String name : names) {
      Resolution resolution =
          resolve(null, new ParsedEntry(name, null, null), products, Map.of(), fuzzy);
      resolutions.add(
          new NameResolution(resolution.status, resolution.product, resolution.suggestions));
    }
    return resolutions;
  }

  /**
   * Applies the per-name resolutions: creates missing owned-blueprint rows and learns an alias for
   * every manual pick. Idempotent for a resubmitted preview.
   *
   * <p>An owned blueprint is never duplicated; its acquisition time is only moved earlier.
   *
   * @param ownerUserId the {@code app_user.id} the rows are created for
   * @param resolutions the per-name decisions (see {@link BlueprintImportApplyRequest})
   * @return the added, learned, skipped and already-owned counts
   */
  @Transactional
  @NotNull
  public BlueprintImportResultDto applyImport(
      @NotNull UUID ownerUserId, @NotNull List<BlueprintImportResolutionDto> resolutions) {
    return applyImport(ownerUserId, ownerUserId, resolutions);
  }

  /**
   * Applies reviewed choices on behalf of their owner, attributing new proposals to the submitter.
   *
   * @param ownerUserId account whose imports will use the personal mapping
   * @param submitterId account making this choice
   * @param resolutions submitted product choices
   * @return counts of changes made by this import
   */
  @Transactional
  @NotNull
  public BlueprintImportResultDto applyImport(
      @NotNull UUID ownerUserId,
      @NotNull UUID submitterId,
      @NotNull List<BlueprintImportResolutionDto> resolutions) {
    Products products = products();
    Map<String, ResolvedProduct> productByKey = products.byKey();

    int added = 0;
    int aliasesLearned = 0;
    int skipped = 0;
    int alreadyOwned = 0;
    int acquiredAtUpdated = 0;
    Map<String, PersonalBlueprint> ownedByKey = ownedByKey(ownerUserId, productByKey.keySet());
    Set<String> aliasNamesSeen = new HashSet<>();

    for (BlueprintImportResolutionDto resolution : resolutions) {
      String externalName =
          resolution.externalName() == null ? "" : resolution.externalName().trim();
      String chosenKey = resolution.productKey() == null ? "" : resolution.productKey().trim();
      if (chosenKey.isEmpty()) {
        skipped++;
        continue;
      }
      ResolvedProduct product = productByKey.get(chosenKey);
      if (product == null) {
        log.debug(
            "Import apply: skipping an unresolvable product key for ownerUserId={}", ownerUserId);
        skipped++;
        continue;
      }

      if (learnAliasIfManual(
          ownerUserId, submitterId, externalName, product, products, aliasNamesSeen)) {
        aliasesLearned++;
      }

      PersonalBlueprint existing = ownedByKey.get(product.productKey());
      if (existing != null) {
        if (isEarlierAcquiredAt(resolution.acquiredAt(), existing.getAcquiredAt())) {
          existing.setAcquiredAt(resolution.acquiredAt());
          acquiredAtUpdated++;
        }
        alreadyOwned++;
        continue;
      }
      ownedByKey.put(
          product.productKey(),
          personalBlueprintRepository.save(
              PersonalBlueprintFactory.create(
                  gameItemRepository,
                  ownerUserId,
                  product,
                  resolution.acquiredAt(),
                  resolution.note(),
                  BlueprintSource.IMPORT)));
      added++;
    }

    if (aliasesLearned > 0) {
      aliasReviews.changed();
    }
    if (added + aliasesLearned + acquiredAtUpdated > 0) {
      auditRecorder.record(
          BlueprintAuditEventType.BLUEPRINT_IMPORTED,
          null,
          null,
          ownerUserId,
          AuditDetails.of("added", added)
              .with("aliasesLearned", aliasesLearned)
              .with("acquiredAtUpdated", acquiredAtUpdated)
              .with("alreadyOwned", alreadyOwned)
              .with("skipped", skipped));
    }
    log.info(
        "Blueprint import apply for ownerUserId={}: added={} aliasesLearned={} skipped={}"
            + " alreadyOwned={} acquiredAtUpdated={}",
        ownerUserId,
        added,
        aliasesLearned,
        skipped,
        alreadyOwned,
        acquiredAtUpdated);
    return new BlueprintImportResultDto(
        added, aliasesLearned, skipped, alreadyOwned, acquiredAtUpdated);
  }

  /**
   * Records an owner-scoped proposal when the chosen product differs from the effective mapping.
   *
   * @param ownerUserId account whose imports use the mapping
   * @param submitterId account making the choice
   * @param externalName the external name being resolved (trimmed)
   * @param product the chosen product
   * @param products the master products
   * @param aliasNamesSeen lower-cased names already aliased in this request (mutated)
   * @return whether the member's alias was created or changed
   */
  private boolean learnAliasIfManual(
      @NotNull UUID ownerUserId,
      @NotNull UUID submitterId,
      @NotNull String externalName,
      @NotNull ResolvedProduct product,
      @NotNull Products products,
      @NotNull Set<String> aliasNamesSeen) {
    if (externalName.isEmpty()
        || products.named(productKeys.nameKey(externalName)).size() == 1
        || !aliasNamesSeen.add(externalName.toLowerCase(Locale.ROOT))) {
      return false;
    }
    String owner = ownerUserId.toString();
    if (aliasRepository
        .findVisible(SOURCE, externalName, owner)
        .map(BlueprintExternalAlias::getProductKey)
        .filter(product.productKey()::equals)
        .isPresent()) {
      return false;
    }
    if (aliasRepository.propose(
            SOURCE.name(),
            externalName,
            owner,
            submitterId,
            product.productKey(),
            product.productName(),
            product.outputItemId())
        == 0) {
      return false;
    }
    log.info(
        "Learned blueprint alias for productKey='{}' ownerUserId={}",
        product.productKey(),
        ownerUserId);
    return true;
  }

  /**
   * Resolves one entry by structural tag (REQ-INV-019), exact name, alias, the same two without a
   * localisation pack's class tag (REQ-INV-050), then fuzzy match; the owned flag is applied later
   * by the caller. A name that names several products — recipes of one name producing items with
   * different GUIDs — is {@code SUGGESTED} with those products, unless an alias decides it
   * (REQ-INV-070).
   *
   * @param ownerUserId member whose personal aliases apply, or null for a global lookup
   * @param entry the parsed name, tag and acquisition suggestion
   * @param products the master products
   * @param tagIndex lower-cased {@code scwiki_key} to product key
   * @param fuzzy the request's fuzzy search; once its budget is spent the entry is {@code
   *     UNMATCHED}
   * @return the resolution (status, product, suggestions)
   */
  @NotNull
  private Resolution resolve(
      @Nullable UUID ownerUserId,
      @NotNull ParsedEntry entry,
      @NotNull Products products,
      @NotNull Map<String, String> tagIndex,
      @NotNull BlueprintFuzzySearch fuzzy) {
    ResolvedProduct viaTag = resolveViaTag(entry.tag(), products.byKey(), tagIndex);
    if (viaTag != null) {
      return matched(entry, BlueprintImportStatus.MATCHED, viaTag);
    }

    String nameKey = productKeys.nameKey(entry.externalName());
    List<ResolvedProduct> exact = products.named(nameKey);
    if (exact.size() == 1) {
      return matched(entry, BlueprintImportStatus.MATCHED, exact.getFirst());
    }
    ResolvedProduct viaAlias = resolveViaAlias(ownerUserId, entry.externalName(), products.byKey());
    if (viaAlias != null) {
      return matched(entry, BlueprintImportStatus.MATCHED_BY_ALIAS, viaAlias);
    }
    if (exact.size() > 1) {
      return ambiguous(entry, exact);
    }

    String untagged = BlueprintPackTags.strip(entry.externalName());
    String untaggedKey = untagged == null ? null : productKeys.nameKey(untagged);
    if (untagged != null) {
      List<ResolvedProduct> viaUntagged = products.named(untaggedKey);
      if (viaUntagged.size() == 1) {
        return matched(entry, BlueprintImportStatus.MATCHED, viaUntagged.getFirst());
      }
      ResolvedProduct viaUntaggedAlias = resolveViaAlias(ownerUserId, untagged, products.byKey());
      if (viaUntaggedAlias != null) {
        return matched(entry, BlueprintImportStatus.MATCHED_BY_ALIAS, viaUntaggedAlias);
      }
      if (viaUntagged.size() > 1) {
        return ambiguous(entry, viaUntagged);
      }
    }

    List<BlueprintImportSuggestionDto> suggestions =
        fuzzy.suggest(untaggedKey != null ? untaggedKey : nameKey);
    return new Resolution(
        entry.externalName(),
        suggestions.isEmpty() ? BlueprintImportStatus.UNMATCHED : BlueprintImportStatus.SUGGESTED,
        null,
        entry.suggestedAcquiredAt(),
        suggestions);
  }

  /**
   * Builds the resolution of an entry that resolved to one product.
   *
   * @param entry the entry
   * @param status {@code MATCHED} or {@code MATCHED_BY_ALIAS}
   * @param product the product
   * @return the resolution
   */
  @NotNull
  private static Resolution matched(
      @NotNull ParsedEntry entry,
      @NotNull BlueprintImportStatus status,
      @NotNull ResolvedProduct product) {
    return new Resolution(
        entry.externalName(), status, product, entry.suggestedAcquiredAt(), List.of());
  }

  /**
   * Builds the {@code SUGGESTED} resolution of a name that names several products, each a full
   * match; the member's pick is learned as an alias on apply.
   *
   * @param entry the entry
   * @param candidates the products the name names
   * @return the resolution
   */
  @NotNull
  private static Resolution ambiguous(
      @NotNull ParsedEntry entry, @NotNull List<ResolvedProduct> candidates) {
    List<BlueprintImportSuggestionDto> suggestions =
        candidates.stream()
            .sorted(
                Comparator.comparing(
                    ResolvedProduct::productName,
                    Comparator.nullsLast(String::compareToIgnoreCase)))
            .limit(FuzzyNameMatcher.DEFAULT_LIMIT)
            .map(p -> new BlueprintImportSuggestionDto(p.productKey(), p.productName(), FULL_MATCH))
            .toList();
    return new Resolution(
        entry.externalName(),
        BlueprintImportStatus.SUGGESTED,
        null,
        entry.suggestedAcquiredAt(),
        suggestions);
  }

  /**
   * Resolves a structural {@code tag} case-insensitively to a master product (REQ-INV-019).
   *
   * @param tag the raw structural blueprint key, or {@code null}
   * @param productByKey master products by normalized key
   * @param tagIndex lower-cased {@code scwiki_key} to product key
   * @return the product, or {@code null} when the tag is absent, unknown, ambiguous or unresolvable
   */
  @Nullable
  private ResolvedProduct resolveViaTag(
      @Nullable String tag,
      @NotNull Map<String, ResolvedProduct> productByKey,
      @NotNull Map<String, String> tagIndex) {
    if (tag == null || tag.isBlank()) {
      return null;
    }
    String productKey = tagIndex.get(tag.trim().toLowerCase(Locale.ROOT));
    if (productKey == null) {
      return null;
    }
    return productByKey.get(productKey);
  }

  /**
   * Resolves a curated alias for the external name to a master product, falling back to the alias's
   * own snapshot when the product key is no longer in the master list.
   *
   * @param ownerUserId owner of personal aliases, or null for global defaults only
   * @param externalName the raw external name
   * @param productByKey master products by normalized key
   * @return the resolved product, or {@code null} if no alias exists
   */
  @Nullable
  private ResolvedProduct resolveViaAlias(
      @Nullable UUID ownerUserId,
      @NotNull String externalName,
      @NotNull Map<String, ResolvedProduct> productByKey) {
    Optional<BlueprintExternalAlias> alias =
        aliasRepository.findVisible(
            SOURCE, externalName, ownerUserId == null ? null : ownerUserId.toString());
    if (alias.isEmpty()) {
      return null;
    }
    BlueprintExternalAlias a = alias.get();
    ResolvedProduct fromMaster = productByKey.get(a.getProductKey());
    if (fromMaster != null) {
      return fromMaster;
    }
    return new ResolvedProduct(
        a.getProductKey(),
        a.getProductName(),
        a.getOutputItem() == null ? null : a.getOutputItem().getId());
  }

  /**
   * Loads the master products, by product key and by name key, in master-scan order.
   *
   * @return the products
   */
  @NotNull
  private Products products() {
    Map<String, List<ResolvedProduct>> byName = blueprintProductService.productsByNameKey();
    Map<String, ResolvedProduct> byKey = new LinkedHashMap<>();
    byName.values().forEach(list -> list.forEach(p -> byKey.putIfAbsent(p.productKey(), p)));
    return new Products(byKey, byName);
  }

  /**
   * The master products of one request.
   *
   * @param byKey the products by product key
   * @param byName the products each name key names
   */
  private record Products(
      @NotNull Map<String, ResolvedProduct> byKey,
      @NotNull Map<String, List<ResolvedProduct>> byName) {

    /**
     * Returns the products a name key names.
     *
     * @param nameKey the name key, or {@code null}
     * @return the products; empty when the key names none
     */
    @NotNull
    List<ResolvedProduct> named(@Nullable String nameKey) {
      return nameKey == null ? List.of() : byName.getOrDefault(nameKey, List.of());
    }

    /**
     * Returns every product, the fuzzy candidate set.
     *
     * @return the products
     */
    @NotNull
    List<ResolvedProduct> all() {
      return List.copyOf(byKey.values());
    }
  }

  /**
   * Returns the subset of {@code keys} the owner already owns via a single bulk lookup.
   *
   * @param ownerUserId {@code app_user.id} of the owner
   * @param keys the product keys to test
   * @return the owned product keys (empty if {@code keys} is empty)
   */
  @NotNull
  private Set<String> ownedKeys(@NotNull UUID ownerUserId, @NotNull Set<String> keys) {
    return new HashSet<>(ownedByKey(ownerUserId, keys).keySet());
  }

  /**
   * Loads the owner's managed blueprint rows for the given product keys in one query.
   *
   * @param ownerUserId the owner's {@code app_user.id}
   * @param keys the product keys to load
   * @return owned rows by product key (empty if {@code keys} is empty)
   */
  @NotNull
  private Map<String, PersonalBlueprint> ownedByKey(
      @NotNull UUID ownerUserId, @NotNull Set<String> keys) {
    if (keys.isEmpty()) {
      return new HashMap<>();
    }
    Map<String, PersonalBlueprint> owned = new HashMap<>();
    for (PersonalBlueprint pb :
        personalBlueprintRepository.findAllByOwnerUserIdAndProductKeyIn(
            ownerUserId, new ArrayList<>(keys))) {
      owned.putIfAbsent(pb.getProductKey(), pb);
    }
    return owned;
  }

  /**
   * Decides whether a stored acquisition time is replaced: only by a non-null incoming value that
   * is earlier or fills a stored {@code null}.
   *
   * @param incoming the imported acquisition instant, or {@code null}
   * @param existing the stored instant, or {@code null}
   * @return {@code true} if {@code existing} should be replaced with {@code incoming}
   */
  private boolean isEarlierAcquiredAt(@Nullable Instant incoming, @Nullable Instant existing) {
    if (incoming == null) {
      return false;
    }
    return existing == null || incoming.isBefore(existing);
  }

  /**
   * Per-name resolution carried between the two preview passes.
   *
   * @param externalName the external name
   * @param status the chain outcome before the owned-flag override
   * @param product the resolved product, or {@code null}
   * @param suggestedAcquiredAt the acquisition suggestion
   * @param suggestions fuzzy candidates (empty unless {@code status} is SUGGESTED)
   */
  private record Resolution(
      @NotNull String externalName,
      @NotNull BlueprintImportStatus status,
      @Nullable ResolvedProduct product,
      @Nullable Instant suggestedAcquiredAt,
      @NotNull List<BlueprintImportSuggestionDto> suggestions) {}
}

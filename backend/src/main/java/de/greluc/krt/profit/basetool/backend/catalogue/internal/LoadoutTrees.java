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

import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutPortTypes;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCatalogueHead;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kClosedSet;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kGameTexts;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kGuids;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kLoadoutDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kLoadoutPortDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kLocalisedText;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kMountFlags;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kPortEditability;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kPortSource;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kPortTypeDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kPortVisibility;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kRecord;
import de.greluc.krt.profit.basetool.backend.kernel.StringNormalization;
import jakarta.persistence.EntityManager;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.UnmodifiableView;
import org.springframework.util.StringUtils;

/**
 * One run's pass over the loadouts of one kind of owner, ships or items (REQ-P4K-040, REQ-P4K-101):
 * builds each owner's port tree with each port's origin (REQ-P4K-085) and display names resolved
 * through the catalogue's texts, reports a loadout that was not read in full, and on an APPLY
 * rewrites a tree only when its digest differs from the stored one or none is stored. Trees are
 * written in batches whose rows leave the persistence context once flushed, so the kind never sits
 * in memory as a whole. The sweep removes the trees the catalogue no longer lists unless the mass
 * guard holds them, and withdraws the origins of those it keeps (REQ-P4K-012, REQ-P4K-085).
 *
 * @param <P> the stored port type
 */
abstract class LoadoutTrees<P extends LoadoutPortColumns> {

  /** The catalogue field reported for an unknown port {@code source}. */
  private static final String SOURCE = "source";

  /** The catalogue field reported for a port's unknown {@code editability}. */
  private static final String EDITABILITY = "mountFlags.editability";

  /** The catalogue field reported for a port's unknown {@code visibility}. */
  private static final String VISIBILITY = "visibility";

  /** The catalogue field reported for a port with a name its column does not hold. */
  private static final String PORT_NAME = "ports.name";

  /** The separator between an item type and its subtype in {@code types}. */
  private static final String SUB_TYPE_SEPARATOR = ".";

  /** The fields of a port that hold an origin. */
  static final List<String> PORT_ORIGINS = List.of("p4kValueOrigin", "visibilityValueOrigin");

  /** The most owners whose trees one delete and one flush replace. */
  private static final int WRITE_BATCH = 25;

  /** The kind of the trees' owners, for the report rows. */
  private final P4kKind kind;

  /** The owners by P4K GUID. */
  private final P4kRowIds owners;

  /** The items by P4K GUID, for the ports' default items. */
  private final P4kRowIds items;

  /** The catalogue's owners by GUID, for the identifiers of a report row. */
  private final Map<UUID, P4kRecord> records;

  /** The run. */
  private final P4kImportContext context;

  /** The stored digests by owner. */
  private final Map<UUID, byte[]> storedDigests;

  /** The owners with a stored port or digest when the pass started. */
  private final Set<UUID> knownOwners;

  /** The persistence context the trees are written through. */
  private final EntityManager entityManager;

  /** The catalogue's texts by key, for the ports' display names. */
  private final P4kGameTexts texts;

  /** The owners whose tree the run stores, whether it rewrote the tree or kept it. */
  private final Set<UUID> stored = new HashSet<>();

  /** The owners among {@link #stored} whose tree stays because the catalogue's is not whole. */
  private final Set<UUID> unread = new HashSet<>();

  /** The ports of the trees to rewrite that are not written yet, in write order. */
  private final List<P> pendingPorts = new ArrayList<>();

  /** The new digests of the trees to rewrite that are not written yet, by owner. */
  private final Map<UUID, byte[]> pendingDigests = new LinkedHashMap<>();

  /** The flags p4kx does not interpret, each with the ports that carry it. */
  private final Map<String, PortCount> unknownFlags = new TreeMap<>();

  /** The unknown closed-set values already reported, each once per owner. */
  private final Set<UnknownValue> unknownValues = new HashSet<>();

  /** The owners whose loadout was checked for what kept it from being read in full. */
  private final Set<String> checkedForIssues = new HashSet<>();

  /** The port types on neither list of REQ-LOADOUT-029, each with the ports that carry it. */
  private final Map<String, PortCount> unknownTypes = new TreeMap<>();

  /** The trees the run rewrote. */
  private int rewritten;

  /**
   * Starts a pass.
   *
   * @param kind the kind of the trees' owners
   * @param owners the owners by P4K GUID
   * @param items the items by P4K GUID
   * @param records the catalogue's owners, for the report rows
   * @param context the run
   * @param storedDigests the stored digests by owner
   * @param portOwners the owners with a stored port
   * @param entityManager the persistence context the trees are written through
   * @param texts the catalogue's texts by key, for the ports' display names
   */
  LoadoutTrees(
      @NotNull P4kKind kind,
      @NotNull P4kRowIds owners,
      @NotNull P4kRowIds items,
      @NotNull List<? extends P4kRecord> records,
      @NotNull P4kImportContext context,
      @NotNull Map<UUID, byte[]> storedDigests,
      @NotNull List<UUID> portOwners,
      @NotNull EntityManager entityManager,
      @NotNull P4kGameTexts texts) {
    this.kind = kind;
    this.owners = owners;
    this.items = items;
    this.records = byGuid(records);
    this.context = context;
    this.storedDigests = storedDigests;
    this.knownOwners = new HashSet<>(portOwners);
    this.knownOwners.addAll(storedDigests.keySet());
    this.entityManager = entityManager;
    this.texts = texts;
  }

  /**
   * Builds a new port of an owner's tree with nothing but its owner set.
   *
   * @param ownerId the owner
   * @return the unsaved port
   */
  @NotNull
  abstract P newPort(@NotNull UUID ownerId);

  /**
   * Builds the stored digest of an owner's tree.
   *
   * @param ownerId the owner
   * @param digest the tree's digest
   * @return the unsaved digest row
   */
  @NotNull
  abstract Object newDigest(@NotNull UUID ownerId, byte @NotNull [] digest);

  /**
   * Deletes the stored trees and digests of some owners.
   *
   * @param ownerIds the owners; never empty
   */
  abstract void deleteTrees(@NotNull List<UUID> ownerIds);

  /**
   * Deletes the stored digests of some owners, so the next APPLY that lists one writes its tree
   * anew.
   *
   * @param ownerIds the owners; never empty
   */
  abstract void deleteDigests(@NotNull List<UUID> ownerIds);

  /**
   * Binds the origins of the stored ports.
   *
   * @param entityManager the persistence context
   * @return the ports' attestations by owner
   */
  @NotNull
  abstract P4kRowAttestations attestations(@NotNull EntityManager entityManager);

  /**
   * Adds what the catalogue states about an owner's ports outside its loadout; an owner without
   * such facts adds nothing.
   *
   * @param ownerId the owner
   * @param owner the owner's catalogue record
   * @param ports the ports of the built tree, every parent before its children
   */
  void complete(@NotNull UUID ownerId, @NotNull P4kRecord owner, @NotNull List<P> ports) {}

  /**
   * Sets a port's display names from the catalogue's text of its key; a resolved name's origin
   * joins the port's.
   *
   * @param port the port with its key set
   * @param dto the catalogue port
   */
  private void describe(@NotNull P port, @NotNull P4kLoadoutPortDto dto) {
    P4kLocalisedText name = texts.byKey(port.getDisplayNameKey());
    if (name == null) {
      return;
    }
    port.setDisplayNameEn(P4kLocalisedText.enOf(name));
    port.setDisplayNameDe(P4kLocalisedText.deOf(name));
    port.setP4kValueOrigin(dto.origin().and(name.origin()));
  }

  /**
   * Counts a tree the run stores or would store in the run's report.
   *
   * @param ports the ports of the tree, nested ones included
   */
  abstract void counted(int ports);

  /**
   * Reports what the import does not know about the ports of one loadout, whoever owns it, then
   * builds and, on an APPLY, queues its tree when it belongs to an owner the run knows; a repeated
   * owner keeps its first tree, and one that is not whole keeps the stored one and is reported
   * once, with the first field that cannot be used.
   *
   * @param loadout the loadout
   */
  final void accept(@NotNull P4kLoadoutDto loadout) {
    reportUnknown(listOf(loadout.ports()), loadout.entityGuid());
    reportIssues(loadout);
    UUID ownerId = owners.id(loadout.entityGuid());
    if (ownerId == null || !stored.add(ownerId)) {
      return;
    }
    if (!loadout.isWhole()) {
      keep(ownerId, loadout, loadout.unusable().getFirst());
      return;
    }
    Tree tree = new Tree(ownerId);
    tree.add(listOf(loadout.ports()), null);
    if (!tree.ports.stream().allMatch(P4kColumnLimits::isStorable)) {
      keep(ownerId, loadout, PORT_NAME);
      return;
    }
    complete(ownerId, record(loadout.entityGuid()), tree.ports);
    counted(tree.ports.size());
    if (context.isApply()) {
      rewriteIfChanged(ownerId, tree.ports);
    }
  }

  /**
   * Leaves an owner's stored tree as it is.
   *
   * @param ownerId the owner
   * @param loadout the loadout that is not stored
   * @param field the field to report
   */
  private void keep(@NotNull UUID ownerId, @NotNull P4kLoadoutDto loadout, @NotNull String field) {
    context.getReport().unreadable(kind, record(loadout.entityGuid()), field);
    if (knownOwners.contains(ownerId)) {
      unread.add(ownerId);
    }
  }

  /**
   * Writes the trees still queued and reports each unknown flag and each port type the loadouts do
   * not know once.
   */
  final void finish() {
    writePending();
    report(P4kImportReport.PORT_FLAG_FIELD, unknownFlags);
    report(P4kImportReport.PORT_TYPE_FIELD, unknownTypes);
  }

  /**
   * Reports a loadout that was not read in full, the first one of each owner.
   *
   * @param loadout the loadout
   */
  private void reportIssues(@NotNull P4kLoadoutDto loadout) {
    if (!checkedForIssues.add(loadout.entityGuid())) {
      return;
    }
    List<String> issues = listOf(loadout.issues());
    int unresolved = unresolved(listOf(loadout.ports()));
    if (!issues.isEmpty() || unresolved > 0) {
      context.getReport().loadoutIssues(kind, record(loadout.entityGuid()), issues, unresolved);
    }
  }

  /**
   * Counts the ports whose attachment could not be resolved, nested ones included.
   *
   * @param ports the ports
   * @return the unresolved ports
   */
  private static int unresolved(@NotNull List<P4kLoadoutPortDto> ports) {
    int unresolved = 0;
    for (P4kLoadoutPortDto port : ports) {
      unresolved += (port.unresolved() == null ? 0 : 1) + unresolved(listOf(port.ports()));
    }
    return unresolved;
  }

  /**
   * Reports the closed-set values the import does not know, and counts the flags neither p4kx nor
   * {@link P4kPortFlagWords} knows and the types the loadouts neither offer nor leave out, nested
   * ports included.
   *
   * @param ports the ports
   * @param ownerGuid the GUID text of their owner
   */
  private void reportUnknown(@NotNull List<P4kLoadoutPortDto> ports, @Nullable String ownerGuid) {
    for (P4kLoadoutPortDto port : ports) {
      P4kMountFlags flags = port.mountFlags();
      if (flags != null) {
        reportUnknown(P4kPortEditability.class, EDITABILITY, flags.editability(), ownerGuid);
        flags.unknownWords().stream()
            .filter(word -> !P4kPortFlagWords.isKnown(word))
            .forEach(word -> count(unknownFlags, word, ownerGuid));
      }
      reportUnknown(P4kPortSource.class, SOURCE, port.source(), ownerGuid);
      reportUnknown(P4kPortVisibility.class, VISIBILITY, port.visibility().value(), ownerGuid);
      listOf(port.types()).stream()
          .map(P4kPortTypeDto::type)
          .filter(StringUtils::hasText)
          .filter(type -> !LoadoutPortTypes.isKnown(type))
          .distinct()
          .forEach(type -> count(unknownTypes, type, ownerGuid));
      reportUnknown(listOf(port.ports()), ownerGuid);
    }
  }

  /**
   * Reports a closed-set value the import does not know, once per owner.
   *
   * @param type the enum of the set
   * @param field the catalogue field to report
   * @param raw the wire value, or {@code null}
   * @param ownerGuid the GUID text of the port's owner
   * @param <V> the enum type
   */
  private <V extends Enum<V> & P4kClosedSet> void reportUnknown(
      @NotNull Class<V> type,
      @NotNull String field,
      @Nullable String raw,
      @Nullable String ownerGuid) {
    if (raw != null
        && P4kClosedSet.parse(type, raw) == null
        && unknownValues.add(new UnknownValue(ownerGuid, field, raw))) {
      context.getReport().unknownValue(kind, record(ownerGuid), field, raw);
    }
  }

  /**
   * Counts one more port with a value.
   *
   * @param counts the counts by value
   * @param value the value
   * @param ownerGuid the GUID text of the port's owner
   */
  private void count(
      @NotNull Map<String, PortCount> counts, @NotNull String value, @Nullable String ownerGuid) {
    counts.computeIfAbsent(value, _ -> new PortCount(record(ownerGuid))).ports++;
  }

  /**
   * Reports the unknown values of one port field.
   *
   * @param field the catalogue field
   * @param values the values with the ports that carry them
   */
  private void report(@NotNull String field, @NotNull Map<String, PortCount> values) {
    values.forEach((value, count) ->
        context.getReport().unknownPortValue(kind, count.firstOwner, field, value, count.ports));
  }

  /**
   * Removes the trees of the owners the catalogue lists no loadout of, once it lists every loadout
   * and the mass guard allows it, and reports the decision, a preview's like an APPLY's; a run that
   * stored no tree removes none. An APPLY withdraws the origins of the trees it keeps without the
   * catalogue's confirmation, together with their digests, so the next one that lists their loadout
   * attests them again.
   *
   * @param head the catalogue's head
   * @param dataset the completeness key of the loadouts, which names the trees in the report
   * @param ownersRead whether every loadout says whose it is
   */
  final void sweep(@NotNull P4kCatalogueHead head, @NotNull String dataset, boolean ownersRead) {
    Set<UUID> outdated = new HashSet<>(knownOwners);
    int known = outdated.size();
    outdated.removeAll(stored);
    P4kTableSweep sweep = new P4kTableSweep(kind, head, context);
    boolean removes;
    if (!ownersRead) {
      removes = sweep.keeps(dataset, P4kSweepOutcome.SKIPPED_PARTIAL, known);
    } else if (stored.isEmpty() && known > 0) {
      removes = sweep.keeps(dataset, P4kSweepOutcome.SKIPPED_EMPTY, known);
    } else {
      removes =
          sweep.removes(
              dataset, dataset, new P4kTableSweep.Rows(known, outdated.size(), unread.size()));
    }
    if (!context.isApply()) {
      return;
    }
    if (removes) {
      P4kLinkDiff.inChunks(List.copyOf(outdated), this::deleteTrees);
    }
    if (!removes || !unread.isEmpty()) {
      Set<UUID> confirmed = new HashSet<>(stored);
      confirmed.removeAll(unread);
      P4kLinkDiff.inChunks(
          attestations(entityManager).withdrawUnlisted(confirmed), this::deleteDigests);
    }
  }

  /**
   * Returns the owners whose tree the run stores.
   *
   * @return a view of the owners
   */
  @NotNull
  @UnmodifiableView
  final Set<UUID> stored() {
    return Collections.unmodifiableSet(stored);
  }

  /**
   * Returns how many trees the run rewrote.
   *
   * @return the rewritten trees
   */
  final int rewritten() {
    return rewritten;
  }

  /**
   * Returns the run.
   *
   * @return the run
   */
  @NotNull
  final P4kImportContext context() {
    return context;
  }

  /**
   * Queues a tree for rewriting when its digest differs from the stored one or none is stored.
   *
   * @param ownerId the owner
   * @param ports the tree's ports in write order
   */
  private void rewriteIfChanged(@NotNull UUID ownerId, @NotNull List<P> ports) {
    byte[] digest = LoadoutTreeDigest.of(ports);
    if (Arrays.equals(digest, storedDigests.get(ownerId))) {
      return;
    }
    pendingPorts.addAll(ports);
    pendingDigests.put(ownerId, digest);
    if (pendingDigests.size() >= WRITE_BATCH) {
      writePending();
    }
  }

  /**
   * Replaces the pending owners' trees and digests: one delete each for their old ports and
   * digests, then the new ones in one flush, detached afterwards so the persistence context stays
   * small.
   */
  private void writePending() {
    if (pendingDigests.isEmpty()) {
      return;
    }
    deleteTrees(List.copyOf(pendingDigests.keySet()));
    List<Object> digests = new ArrayList<>(pendingDigests.size());
    pendingDigests.forEach((ownerId, digest) -> digests.add(newDigest(ownerId, digest)));
    pendingPorts.forEach(entityManager::persist);
    digests.forEach(entityManager::persist);
    entityManager.flush();
    pendingPorts.forEach(entityManager::detach);
    digests.forEach(entityManager::detach);
    rewritten += pendingDigests.size();
    pendingPorts.clear();
    pendingDigests.clear();
  }

  /**
   * Returns the catalogue owner of a GUID for a report row.
   *
   * @param guid the owner's GUID text
   * @return the owner, or a record of the GUID alone when the catalogue lacks it
   */
  @NotNull
  private P4kRecord record(@Nullable String guid) {
    UUID parsed = P4kGuids.parse(guid);
    P4kRecord owner = parsed == null ? null : records.get(parsed);
    return owner != null ? owner : new GuidRecord(guid);
  }

  /**
   * Indexes catalogue records by GUID.
   *
   * @param records the records
   * @return the records by GUID, the first of a repeated GUID kept
   */
  @NotNull
  private static Map<UUID, P4kRecord> byGuid(@NotNull List<? extends P4kRecord> records) {
    Map<UUID, P4kRecord> byGuid = HashMap.newHashMap(records.size());
    for (P4kRecord record : records) {
      UUID guid = record.parsedGuid();
      if (guid != null) {
        byGuid.putIfAbsent(guid, record);
      }
    }
    return byGuid;
  }

  /**
   * Returns the list a catalogue array binds to.
   *
   * @param values the array, or {@code null}
   * @param <T> the element type
   * @return the array, empty for {@code null}
   */
  @NotNull
  private static <T> List<T> listOf(@Nullable List<T> values) {
    return values == null ? List.of() : values;
  }

  /**
   * Flattens a port's item types into {@code Type} for a type without subtypes and {@code
   * Type.SubType} per subtype.
   *
   * @param types the catalogue's types
   * @return the stored types, in stored order
   */
  @NotNull
  static List<String> types(@NotNull List<P4kPortTypeDto> types) {
    List<String> flat = new ArrayList<>();
    for (P4kPortTypeDto type : types) {
      if (type.type() == null) {
        continue;
      }
      List<String> subTypes = listOf(type.subTypes());
      if (subTypes.isEmpty()) {
        flat.add(type.type());
      } else {
        subTypes.forEach(sub -> flat.add(type.type() + SUB_TYPE_SEPARATOR + sub));
      }
    }
    return List.copyOf(flat);
  }

  /**
   * Copies the name, the sizes, the types, the flags, the tags and the default item of a catalogue
   * port, everything a port states without a closed set of values.
   *
   * @param dto the catalogue port
   * @param port the port to fill
   */
  static void copyConstraints(@NotNull P4kLoadoutPortDto dto, @NotNull LoadoutPortColumns port) {
    port.setName(dto.name() == null ? "" : dto.name());
    port.setMinSize(P4kFields.nonNegative(dto.minSize()));
    port.setMaxSize(P4kFields.nonNegative(dto.maxSize()));
    port.setTypes(types(listOf(dto.types())));
    port.setFlags(List.copyOf(listOf(dto.flags())));
    port.setPortTags(List.copyOf(listOf(dto.portTags())));
    port.setRequiredTags(List.copyOf(listOf(dto.requiredTags())));
    port.setItemGuid(P4kGuids.parse(dto.itemGuid().value()));
    port.setItemUnresolved(dto.unresolved() != null && dto.itemGuid().value() == null);
  }

  /**
   * Reads flattened item types back into the catalogue's, the reverse of {@link #types(List)}.
   *
   * @param flat the stored types, in stored order
   * @return the types, neighbouring subtypes of one type joined
   */
  @NotNull
  static List<P4kPortTypeDto> portTypes(@NotNull List<String> flat) {
    List<P4kPortTypeDto> types = new ArrayList<>();
    for (String stored : flat) {
      int separator = stored.indexOf(SUB_TYPE_SEPARATOR);
      if (separator < 0) {
        types.add(new P4kPortTypeDto(stored, List.of()));
        continue;
      }
      String type = stored.substring(0, separator);
      List<String> subTypes = new ArrayList<>();
      if (!types.isEmpty()
          && type.equals(types.getLast().type())
          && !listOf(types.getLast().subTypes()).isEmpty()) {
        subTypes.addAll(listOf(types.removeLast().subTypes()));
      }
      subTypes.add(stored.substring(separator + SUB_TYPE_SEPARATOR.length()));
      types.add(new P4kPortTypeDto(type, List.copyOf(subTypes)));
    }
    return List.copyOf(types);
  }

  /** The ports of one owner's tree while it is built. */
  private final class Tree {

    /** The owner. */
    private final UUID ownerId;

    /** The ports in insertion order: every parent before its children. */
    private final List<P> ports = new ArrayList<>();

    /**
     * Starts the tree of one owner.
     *
     * @param ownerId the owner
     */
    private Tree(@NotNull UUID ownerId) {
      this.ownerId = ownerId;
    }

    /**
     * Adds sibling ports and, depth first, their nested ports.
     *
     * @param siblings the ports
     * @param parentId the parent port, or {@code null} for the top level
     */
    private void add(@NotNull List<P4kLoadoutPortDto> siblings, @Nullable UUID parentId) {
      int position = 0;
      for (P4kLoadoutPortDto dto : siblings) {
        P port = port(dto, parentId, position++);
        ports.add(port);
        add(listOf(dto.ports()), port.getId());
      }
    }

    /**
     * Builds one port with its id, so its nested ports can reference it.
     *
     * @param dto the catalogue port
     * @param parentId the parent port, or {@code null}
     * @param position the place among its siblings
     * @return the unsaved port
     */
    @NotNull
    private P port(@NotNull P4kLoadoutPortDto dto, @Nullable UUID parentId, int position) {
      P port = newPort(ownerId);
      port.setId(UUID.randomUUID());
      port.setParentId(parentId);
      port.setPosition(position);
      copyConstraints(dto, port);
      port.setVisibility(P4kClosedSet.parse(P4kPortVisibility.class, dto.visibility().value()));
      port.setVisibilityValueOrigin(
          port.getVisibility() == null ? null : dto.visibility().origin());
      mountFlags(port, dto.mountFlags());
      port.setDisplayNameKey(StringNormalization.blankToNull(dto.displayNameKey()));
      port.setSource(source(dto.source()));
      port.setGameItemId(port.getItemGuid() == null ? null : items.id(dto.itemGuid().value()));
      port.setP4kValueOrigin(dto.origin());
      describe(port, dto);
      return port;
    }

    /**
     * Sets what a port's flags say about mounting an item.
     *
     * @param port the port
     * @param flags the mount flags, or {@code null} when the catalogue states none
     */
    private void mountFlags(@NotNull P port, @Nullable P4kMountFlags flags) {
      if (flags == null) {
        return;
      }
      port.setMountEditability(P4kClosedSet.parse(P4kPortEditability.class, flags.editability()));
      port.setMountSwapOnly(flags.swapOnly());
    }

    /**
     * Reads a port's {@code source}.
     *
     * @param raw the wire value, or {@code null}
     * @return the stored source, or {@code null} for {@code null} and an unknown value
     */
    @Nullable
    private LoadoutPortSource source(@Nullable String raw) {
      P4kPortSource source = P4kClosedSet.parse(P4kPortSource.class, raw);
      if (source == null) {
        return null;
      }
      return switch (source) {
        case LOADOUT -> LoadoutPortSource.LOADOUT;
        case OVERRIDE -> LoadoutPortSource.OVERRIDE;
        case PORT_DEFAULT -> LoadoutPortSource.PORT_DEFAULT;
        case UNSET -> LoadoutPortSource.UNSET;
        case VEHICLE -> LoadoutPortSource.VEHICLE;
      };
    }
  }

  /**
   * An unknown closed-set value of an owner's ports.
   *
   * @param ownerGuid the GUID text of the owner
   * @param field the catalogue field
   * @param value the wire value
   */
  private record UnknownValue(
      @Nullable String ownerGuid, @NotNull String field, @NotNull String value) {}

  /** The ports that carry one value the run reports once. */
  @RequiredArgsConstructor
  private static final class PortCount {

    /** The owner of the first port that carries it, for the report row. */
    @NotNull private final P4kRecord firstOwner;

    /** How many ports carry it. */
    private int ports;
  }

  /**
   * An owner the catalogue lacks, known to a report row by its GUID alone.
   *
   * @param guid the GUID text
   */
  private record GuidRecord(@Nullable String guid) implements P4kRecord {

    /**
     * Returns no class name.
     *
     * @return {@code null}
     */
    @Nullable
    @Override
    public String className() {
      return null;
    }

    /**
     * Returns no record path.
     *
     * @return {@code null}
     */
    @Nullable
    @Override
    public String recordPath() {
      return null;
    }

    /**
     * Returns no name.
     *
     * @return {@code null}
     */
    @Nullable
    @Override
    public P4kLocalisedText name() {
      return null;
    }
  }
}

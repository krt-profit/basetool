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

import de.greluc.krt.profit.basetool.backend.audit.api.AuditDetails;
import de.greluc.krt.profit.basetool.backend.audit.api.AuditRecorder;
import de.greluc.krt.profit.basetool.backend.audit.api.CatalogueAuditEventType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueApplied;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kImportFailure;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kRejectionReason;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.P4kCorrectionOverlay;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.P4kCorrectionRunSettlement;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.scmdb.ScmdbCorrections;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kBuild;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCatalogue;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCatalogueFormatException;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCatalogueFormatReader;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCatalogueHead;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kChangeNumber;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCompression;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kContentTooLargeException;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKindCompleteness;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.UnaryOperator;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The P4K import of the reduced Basetool catalogue (REQ-P4K-003…010, ADR-0335, ADR-0446): it reads
 * a stored upload, applies the live corrections ({@link P4kCorrectionOverlay}, REQ-P4K-092), hands
 * the result to the reconcilers ({@link P4kReconcilers}), sweeps the complete kinds and, on APPLY,
 * records the run, its counts per kind, its change report and its {@code CATALOGUE} audit event
 * (REQ-P4K-046).
 *
 * <ul>
 *   <li>{@link #previewImport(byte[])} computes everything and writes nothing.
 *   <li>{@link #applyImport(byte[], P4kApplyRequest)} writes it in one transaction, refusing an
 *       older Build than the last applied run and, without the admin's override, its own Build.
 * </ul>
 */
@Service
@RequiredArgsConstructor
@Slf4j
@Transactional(readOnly = true)
public class P4kImportService {

  private final P4kCatalogueFormatReader reader;
  private final P4kCorrectionOverlay correctionOverlay;
  private final P4kCorrectionRunSettlement correctionSettlement;
  private final ScmdbCorrections scmdbCorrections;
  private final P4kImportProperties properties;
  private final P4kReconcilers reconcilers;
  private final P4kSweeper sweeper;
  private final P4kPledgeReconciler pledgeReconciler;
  private final P4kProductKeyReview productKeyReview;
  private final P4kConceptOverrideCheck conceptOverrideCheck;
  private final P4kConceptMarks conceptMarks;
  private final P4kMassGuardHistory massGuardHistory;
  private final P4kImportRunRepository runRepository;
  private final P4kImportRecorder recorder;
  private final P4kReviewCaseRepository reviewCaseRepository;
  private final P4kBuildOrder buildOrder;
  private final SyncReportService syncReportService;
  private final AuditRecorder auditRecorder;
  private final P4kCatalogueRevision revision;
  private final CatalogueAdminLiveSync adminLiveSync;
  private final P4kApplyObservers applyObservers;

  /**
   * What an APPLY needs besides the catalogue.
   *
   * @param jobId the APPLY job
   * @param createdBy the administrator who uploaded the catalogue
   * @param choices the boxes the administrator ticked
   * @param preview the result of the applied preview, which names what the mass-guard box releases;
   *     {@code null} when none can be read
   */
  public record P4kApplyRequest(
      @NotNull UUID jobId,
      @NotNull UUID createdBy,
      @NotNull P4kApplyChoices choices,
      @Nullable P4kImportResultDto preview) {

    /**
     * Decides what the mass guard releases in this run (REQ-P4K-012).
     *
     * @param newestRunId the newest applied run, {@code null} before the first
     * @return the release, an empty one without the box
     */
    @NotNull
    private P4kMassGuardRelease release(@Nullable UUID newestRunId) {
      return choices.overrideMassGuard()
          ? P4kMassGuardRelease.ofBox(preview, newestRunId)
          : P4kMassGuardRelease.none(newestRunId);
    }
  }

  /**
   * What a preview computed: its result and the change report an APPLY would write.
   *
   * @param result the result with {@code dryRun = true}
   * @param changes the report rows in the order found, without a run
   */
  public record P4kPreview(
      @NotNull P4kImportResultDto result, @NotNull @Unmodifiable List<P4kImportChange> changes) {}

  /**
   * Previews an import: everything an APPLY with "create new items and ships" ticked and without
   * the mass-guard override would do, its change report included, without writing anything.
   *
   * @param payload the stored upload
   * @return the result with {@code dryRun = true} and no run, and the report rows
   * @throws P4kImportRefusedException when the payload is no readable reduced LIVE catalogue, or
   *     its Build is older than that of the last applied run, which an APPLY would refuse
   */
  @NotNull
  public P4kPreview previewImport(byte @NotNull [] payload) {
    P4kCatalogue raw = read(payload);
    P4kBuild build = requireBuild(raw.head());
    buildOrder.refuseOlder(build);
    final P4kMassGuardRelease release = P4kMassGuardRelease.none(newestRunId());
    P4kCorrectionOverlay.Result corrections = correctionOverlay.overlay(raw);
    P4kCatalogue catalogue = corrections.catalogue();
    P4kImportContext context =
        P4kImportContext.forPreview(
            catalogue, Instant.now(), reviewCaseRepository.findAdminClosedKeys());
    context.setMassGuard(massGuardHistory.guard(release.released()));
    context.indexCorrections(corrections.applied());
    corrections.reportInto(context.getReport());
    P4kReconcilers.Outcome reconciled = reconcile(payload, catalogue, context);
    sweepAndFollow(catalogue, context, reconciled);
    return new P4kPreview(
        result(catalogue, build, context, reconciled.ingredientsResolved(), release),
        context.getReport().changes());
  }

  @Nullable
  private UUID newestRunId() {
    return buildOrder.newestAppliedRun().map(P4kImportRun::getId).orElse(null);
  }

  /**
   * Applies an import in one transaction: refuses an older Build and, without the admin's override,
   * the newest applied run's Build (REQ-P4K-107), brings the scmdb corrections in line with the
   * list in force (REQ-P4K-098) and applies the live corrections (REQ-P4K-092), records the run,
   * reconciles every kind, stamps the matched rows with the run, sweeps the complete kinds, moves
   * the personal blueprints onto the produced-item GUIDs (REQ-P4K-029) and stores the change
   * report. A GUID that arrives on or leaves a ship type the loaner matrix marks moves its concept
   * mark: the APPLY notes every such type as pending and takes no loaner-grants lock for it, and
   * {@link P4kLoanerSettlement} settles them and the members' loaners after the commit
   * (REQ-HANGAR-036). An APPLY that wrote an item tells the open admin items pages after the commit
   * (REQ-P4K-048), and the modules that compare the catalogue before and after are called around
   * the writes ({@link P4kApplyObservers}).
   *
   * @param payload the stored upload
   * @param request the job, the uploader and the admin's choices
   * @return the result with the run id
   * @throws P4kImportRefusedException when the payload is unreadable, its Build is older than that
   *     of the last applied run, or it is that run's Build and the admin did not override
   */
  @Transactional
  @NotNull
  public P4kImportResultDto applyImport(
      byte @NotNull [] payload, @NotNull P4kApplyRequest request) {
    P4kCatalogue raw = read(payload);
    P4kBuild build = requireBuild(raw.head());
    P4kBuildOrder.Admission admission =
        buildOrder.admit(build, request.choices().overrideAppliedBuild());
    final CatalogueApplied observers = applyObservers.beforeApply();
    List<P4kCorrectionOverlay.ReportRow> scmdbFindings = scmdbCorrections.follow(raw);
    P4kCorrectionOverlay.Result corrections =
        correctionOverlay.overlay(raw).withFindings(scmdbFindings);
    P4kCatalogue catalogue = corrections.catalogue();
    final P4kConceptMarks.MarkHolders guids = conceptMarks.holders();
    final P4kMassGuardRelease release = request.release(newestRunId());
    final P4kMassGuard massGuard = massGuardHistory.guard(release.released());
    Instant now = Instant.now();
    P4kImportRun run =
        runRepository.save(
            newRun(catalogue.head(), build, admission.changeNumber(), request, now)
                .stampPledges(catalogue.shipStorePledges().snapshot()));
    run.setItemClassNullShare(P4kItemClassShare.of(catalogue.items()));
    P4kImportContext context =
        P4kImportContext.forApply(
            catalogue,
            now,
            run.getId(),
            request.choices(),
            reviewCaseRepository.findAdminClosedKeys());
    context.setMassGuard(massGuard);
    context.indexCorrections(corrections.applied());
    corrections.reportInto(context.getReport());
    P4kReconcilers.Outcome reconciled = reconcile(payload, catalogue, context);
    final List<P4kKind> overridden = sweepAndFollow(catalogue, context, reconciled);
    run.setKinds(kinds(catalogue.head(), context.getReport()));
    final int unmatchedRowsDropped =
        recorder.record(run.getId(), context.getReport(), run.completeKinds());
    correctionSettlement.settle(corrections, run.getId(), context.getNow());
    P4kImportResultDto result =
        result(catalogue, build, context, reconciled.ingredientsResolved(), release);
    if (admission.reapplied()) {
      auditReapplied(run);
    }
    auditOverrides(run, overridden, context);
    syncReportService.logP4kRunSummary(run.getId(), summary(result, context.getReport()));
    int pendingMarks = conceptMarks.notePending(guids, run.getId(), now);
    auditRecorder.record(
        CatalogueAuditEventType.CATALOGUE_P4K_APPLIED,
        run.getId(),
        run.getBuildVersion(),
        null,
        auditDetails(run, result)
            .with("adminCategoriesRetired", context.getAdminCategoriesRetired())
            .with("shipBaseRepairs", reconciled.shipBaseRepairs())
            .with("conceptMarksPending", pendingMarks)
            .with("unmatchedRowsDropped", unmatchedRowsDropped));
    syncReportService.pruneRuns(SyncSourceSystem.P4K);
    observers.applied();
    revision.changed();
    if (context.getReport().wroteRowsOf(P4kKind.ITEM)) {
      adminLiveSync.itemsChanged();
    }
    log.info("P4K import applied (run {}): {}", run.getId(), summary(result, context.getReport()));
    return result;
  }

  /**
   * Sweeps the complete kinds, reads the RSI identities and the pledge dataset (REQ-P4K-087),
   * reviews the remaining materials, hands the blueprints' produced-item GUIDs to the modules keyed
   * by them (REQ-P4K-029) and reports the concept-ship overrides that contradict the run's result
   * (REQ-P4K-081) and the mass guard's holds it leaves standing (REQ-P4K-012).
   *
   * @param catalogue the catalogue
   * @param context the run
   * @param reconciled the outcome of reconciliation
   * @return the kinds swept only because of the override
   */
  @NotNull
  private List<P4kKind> sweepAndFollow(
      @NotNull P4kCatalogue catalogue,
      @NotNull P4kImportContext context,
      @NotNull P4kReconcilers.Outcome reconciled) {
    final List<P4kKind> overridden = new ArrayList<>(sweeper.sweep(catalogue, context));
    if (pledgeReconciler.reconcile(catalogue, context)) {
      overridden.add(P4kKind.SHIP_PLEDGE);
    }
    reconcilers.reviewMaterials(reconciled, context);
    productKeyReview.follow(context, context.getNow());
    conceptOverrideCheck.report(context);
    context.getMassGuard().standing().forEach(context.getReport()::holdStands);
    return overridden;
  }

  /**
   * Reconciles every kind of a catalogue, streaming its loadouts from the stored upload again.
   *
   * @param payload the stored upload, streamed again for the loadouts
   * @param catalogue the catalogue
   * @param context the run
   * @return the reconciliation inputs for review and reporting
   */
  private P4kReconcilers.Outcome reconcile(
      byte @NotNull [] payload,
      @NotNull P4kCatalogue catalogue,
      @NotNull P4kImportContext context) {
    catalogue.head().unreadKeys().forEach(context.getReport()::unreadableKey);
    catalogue.head().repeatedRecords().forEach(context.getReport()::repeatedRecords);
    return reconcilers.reconcile(
        catalogue,
        action ->
            read(
                payload,
                in -> {
                  reader.readLoadouts(in, action);
                  return null;
                }),
        context);
  }

  /**
   * Reads the P4 change number of a stored upload's Build from its head alone.
   *
   * @param payload the stored upload, compressed
   * @return the change number, {@code null} when the head is unreadable or names no Build
   */
  @Nullable
  public Long buildChangeNumber(byte @NotNull [] payload) {
    try {
      P4kCatalogueHead head = read(payload, reader::readHead);
      P4kBuild build = head == null ? null : head.build();
      return build == null ? null : P4kChangeNumber.parse(build.changeNumber());
    } catch (P4kImportRefusedException _) {
      return null;
    }
  }

  /**
   * Reads a stored upload.
   *
   * @param payload the stored upload, compressed
   * @return the catalogue
   * @throws P4kImportRefusedException when it cannot be read or passes a size limit
   */
  @NotNull
  private P4kCatalogue read(byte @NotNull [] payload) {
    return Objects.requireNonNull(
        read(payload, in -> reader.read(in, properties.heldLimitBytes())));
  }

  /**
   * Hands the decompressed content of a stored upload to a reading step.
   *
   * @param payload the stored upload, compressed
   * @param step reads the decompressed content
   * @param <T> what the step returns
   * @return the step's result
   * @throws P4kImportRefusedException when it cannot be read or passes a size limit
   */
  @Nullable
  private <T> T read(byte @NotNull [] payload, @NotNull Function<InputStream, T> step) {
    try (InputStream in =
        P4kCompression.openDecompressed(payload, properties.decompressedLimitBytes())) {
      return step.apply(in);
    } catch (P4kCatalogueFormatException e) {
      throw new P4kImportRefusedException(
          P4kImportFailure.UNREADABLE, "The stored catalogue is not readable catalogue JSON.", e);
    } catch (P4kContentTooLargeException e) {
      throw new P4kImportRefusedException(
          P4kImportFailure.TOO_LARGE, "The stored catalogue exceeds a size limit.", e);
    } catch (IOException e) {
      throw new UncheckedIOException("Reading an in-memory catalogue failed.", e);
    }
  }

  /**
   * Returns the Build of a catalogue that passes the gate's head rules.
   *
   * @param head the head
   * @return the Build
   * @throws P4kImportRefusedException when the head breaks a gate rule
   */
  @NotNull
  private static P4kBuild requireBuild(@NotNull P4kCatalogueHead head) {
    P4kRejectionReason refusal = P4kUploadGate.headRefusal(head);
    P4kBuild build = head.build();
    if (refusal != null || build == null) {
      throw new P4kImportRefusedException(
          P4kImportFailure.UNSUPPORTED,
          "The stored catalogue is no complete LIVE catalogue in a format the import reads.");
    }
    return build;
  }

  /**
   * Builds the run of an APPLY, without its kinds.
   *
   * @param head the catalogue head
   * @param build the Build
   * @param changeNumber the parsed change number
   * @param request the APPLY request
   * @param now the apply time
   * @return the unsaved run
   */
  @NotNull
  private static P4kImportRun newRun(
      @NotNull P4kCatalogueHead head,
      @NotNull P4kBuild build,
      long changeNumber,
      @NotNull P4kApplyRequest request,
      @NotNull Instant now) {
    P4kImportRun run = new P4kImportRun();
    run.setJobId(request.jobId());
    run.setChannel(P4kUploadGate.LIVE);
    run.setBuildBranch(nonNull(build.branch()));
    run.setBuildVersion(nonNull(build.version()));
    run.setChangeNumber(changeNumber);
    run.setBuildId(nonNull(build.buildId()));
    P4kPatchVersion patch = P4kPatchVersion.of(build);
    if (patch != null) {
      run.setPatchVersion(patch.version());
      run.setPatchVersionOrigin(patch.origin());
    }
    if (head.source() != null) {
      run.setToolVersion(head.source().toolVersion());
      run.setExportedAt(instantOrNull(head.source().exportedAt()));
    }
    run.setCreatedBy(request.createdBy());
    run.setAppliedAt(now);
    return run;
  }

  /**
   * Builds the per-kind rows of a run.
   *
   * @param head the catalogue head
   * @param report the run's report
   * @return one row per kind
   */
  @NotNull
  private static List<P4kImportRunKind> kinds(
      @NotNull P4kCatalogueHead head, @NotNull P4kImportReport report) {
    List<P4kImportRunKind> kinds = new ArrayList<>();
    for (P4kKind kind : P4kKind.values()) {
      P4kCompleteness completeness = completeness(head, kind);
      P4kImportResultDto.Counts counts = report.counts(kind, completeness);
      P4kImportResultDto.Sweep sweep = report.sweepResult(kind);
      P4kKindCompleteness entry = head.completeness().get(kind.getCatalogueField());
      P4kImportRunKind row = new P4kImportRunKind();
      row.setKind(kind);
      row.setCompleteness(completeness);
      row.setCompletenessFilter(entry == null ? null : entry.filter());
      row.setMatched(counts.matched());
      row.setUnmatched(counts.unmatched());
      row.setAdded(counts.created());
      row.setChanged(counts.enriched());
      row.setVanished(sweep.vanished());
      row.setReappeared(sweep.reappeared());
      row.setSweep(sweep.outcome());
      kinds.add(row);
    }
    return kinds;
  }

  /**
   * Assembles the result of a run.
   *
   * @param catalogue the catalogue
   * @param build the Build
   * @param context the run
   * @param ingredientsResolved the ingredient lines the blueprints resolved
   * @param release what the mass guard released
   * @return the result
   */
  @NotNull
  private static P4kImportResultDto result(
      @NotNull P4kCatalogue catalogue,
      @NotNull P4kBuild build,
      @NotNull P4kImportContext context,
      int ingredientsResolved,
      @NotNull P4kMassGuardRelease release) {
    P4kCatalogueHead head = catalogue.head();
    P4kImportReport report = context.getReport();
    P4kPatchVersion patch = P4kPatchVersion.of(build);
    P4kImportResultDto.Build buildDto =
        new P4kImportResultDto.Build(
            P4kUploadGate.LIVE,
            nonNull(build.branch()),
            nonNull(build.version()),
            nonNull(build.changeNumber()),
            patch == null ? null : patch.version(),
            patch == null ? null : patch.origin());
    return new P4kImportResultDto(
        !context.isApply(),
        context.isCreateItemsAndShips(),
        buildDto,
        report.counts(P4kKind.MANUFACTURER, completeness(head, P4kKind.MANUFACTURER)),
        report.counts(P4kKind.ITEM, completeness(head, P4kKind.ITEM)),
        report.counts(P4kKind.SHIP, completeness(head, P4kKind.SHIP)),
        report.counts(P4kKind.COMMODITY, completeness(head, P4kKind.COMMODITY)),
        report.counts(P4kKind.BLUEPRINT, completeness(head, P4kKind.BLUEPRINT)),
        report.counts(P4kKind.STARMAP_OBJECT, completeness(head, P4kKind.STARMAP_OBJECT)),
        report.counts(P4kKind.SHOP, completeness(head, P4kKind.SHOP)),
        report.counts(P4kKind.RESOURCE_GROUP, completeness(head, P4kKind.RESOURCE_GROUP)),
        report.counts(P4kKind.BLUEPRINT_CATEGORY, completeness(head, P4kKind.BLUEPRINT_CATEGORY)),
        report.counts(P4kKind.SHIP_PLEDGE, completeness(head, P4kKind.SHIP_PLEDGE)),
        report.counts(P4kKind.REPUTATION_STANDING, completeness(head, P4kKind.REPUTATION_STANDING)),
        report.counts(P4kKind.REPUTATION_SCOPE, completeness(head, P4kKind.REPUTATION_SCOPE)),
        report.counts(P4kKind.REPUTATION_CONTEXT, completeness(head, P4kKind.REPUTATION_CONTEXT)),
        report.counts(P4kKind.FACTION_REPUTATION, completeness(head, P4kKind.FACTION_REPUTATION)),
        report.counts(
            P4kKind.REPUTATION_PERK_LIST, completeness(head, P4kKind.REPUTATION_PERK_LIST)),
        report.counts(P4kKind.GAME_FACTION, completeness(head, P4kKind.GAME_FACTION)),
        report.counts(P4kKind.BLUEPRINT_POOL, completeness(head, P4kKind.BLUEPRINT_POOL)),
        report.counts(P4kKind.CONTRACT, completeness(head, P4kKind.CONTRACT)),
        report.counts(P4kKind.CONTRACT_SCENARIO, completeness(head, P4kKind.CONTRACT_SCENARIO)),
        report.counts(P4kKind.RESOURCE_TYPE, completeness(head, P4kKind.RESOURCE_TYPE)),
        report.counts(P4kKind.CARGO_LOADING_RULE, completeness(head, P4kKind.CARGO_LOADING_RULE)),
        ingredientsResolved,
        context.getRunId(),
        Stream.concat(
                Arrays.stream(P4kKind.values()).map(report::sweepResult),
                report.tableSweeps().stream())
            .toList(),
        P4kMassGuard.PERCENT,
        report.standingHolds(),
        release.basedOnRunId(),
        release.ignoredAfter(context.getMassGuard()));
  }

  /**
   * Records the audit event of an APPLY that re-applied the newest applied run's Build on the
   * admin's override (REQ-P4K-107).
   *
   * @param run the run
   */
  private void auditReapplied(@NotNull P4kImportRun run) {
    auditRecorder.record(
        CatalogueAuditEventType.CATALOGUE_P4K_BUILD_REAPPLIED,
        run.getId(),
        run.getBuildVersion(),
        null,
        AuditDetails.of("branch", run.getBuildBranch()).with("change", run.getChangeNumber()));
  }

  /**
   * Records an audit event for every kind and table swept on the admin's mass-guard override, and
   * for every earlier hold it ended beside them.
   *
   * @param run the run
   * @param kinds the kinds swept only because of the override
   * @param context the run's context, whose report holds the sweeps of the tables
   */
  private void auditOverrides(
      @NotNull P4kImportRun run, @NotNull List<P4kKind> kinds, @NotNull P4kImportContext context) {
    P4kImportReport report = context.getReport();
    kinds.forEach(kind -> auditOverride(run, report.sweepResult(kind), context.movedRows(kind)));
    report.tableSweeps().stream()
        .filter(sweep ->
            sweep.outcome() == P4kSweepOutcome.SWEPT
                && P4kMassGuard.exceeds(sweep.known(), sweep.toStamp()))
        .forEach(sweep -> auditOverride(run, sweep, 0));
    context.getMassGuard().ended().forEach(hold -> auditEndedHold(run, hold));
  }

  /**
   * Records the audit event of a kind or table swept on the admin's mass-guard override
   * (REQ-P4K-012). It counts the rows the admin confirmed, those included that took another record
   * over instead of being marked.
   *
   * @param run the run
   * @param sweep the sweep result
   * @param moved the rows of the kind that took another record over instead of being marked
   */
  private void auditOverride(
      @NotNull P4kImportRun run, @NotNull P4kImportResultDto.Sweep sweep, int moved) {
    int confirmed = sweep.toStamp() + moved;
    double share = sweep.known() == 0 ? 0 : 100.0 * confirmed / sweep.known();
    UnaryOperator<AuditDetails> beside =
        moved == 0 ? UnaryOperator.identity() : details -> details.with("moved", moved);
    auditMassGuard(
        run,
        sweep.kind(),
        sweep.dataset(),
        details ->
            beside.apply(
                details
                    .with("count", confirmed)
                    .with("sharePercent", String.format(Locale.ROOT, "%.1f", share))));
  }

  /**
   * Records the audit event of an earlier run's hold the admin's mass-guard override ended although
   * the run did not judge every row of the kind or table (REQ-P4K-012).
   *
   * @param run the run
   * @param hold the hold
   */
  private void auditEndedHold(@NotNull P4kImportRun run, P4kImportResultDto.@NotNull Hold hold) {
    auditMassGuard(
        run, hold.kind(), hold.dataset(), details -> details.with("endedHoldOf", hold.known()));
  }

  private void auditMassGuard(
      @NotNull P4kImportRun run,
      @NotNull P4kKind kind,
      @Nullable String dataset,
      @NotNull UnaryOperator<AuditDetails> counts) {
    AuditDetails details = AuditDetails.of("kind", kind.name());
    if (dataset != null) {
      details = details.with("dataset", dataset);
    }
    auditRecorder.record(
        CatalogueAuditEventType.CATALOGUE_P4K_MASS_GUARD_OVERRIDDEN,
        run.getId(),
        kind.name(),
        null,
        counts.apply(details));
  }

  /**
   * Returns a kind's completeness.
   *
   * @param head the catalogue head
   * @param kind the kind
   * @return {@code COMPLETE} or {@code PARTIAL}
   */
  @NotNull
  private static P4kCompleteness completeness(
      @NotNull P4kCatalogueHead head, @NotNull P4kKind kind) {
    return head.isComplete(kind) ? P4kCompleteness.COMPLETE : P4kCompleteness.PARTIAL;
  }

  /**
   * Renders the run summary for {@code external_sync_report}.
   *
   * @param result the result
   * @param report the run's report, for the loadout and paint counts
   * @return one line with the counts per kind
   */
  @NotNull
  private static String summary(
      @NotNull P4kImportResultDto result, @NotNull P4kImportReport report) {
    return Stream.of(
                "manufacturers" + counts(result.manufacturers()),
                "items" + counts(result.items()),
                "ships" + counts(result.ships()),
                "commodities" + counts(result.commodities()),
                "blueprints" + counts(result.blueprints()),
                "starmapObjects" + counts(Objects.requireNonNull(result.starmapObjects())),
                "shops" + counts(Objects.requireNonNull(result.shops())),
                "resourceGroups" + counts(result.resourceGroups()),
                "blueprintCategories"
                    + counts(Objects.requireNonNull(result.blueprintCategories())),
                "reputationStandings"
                    + counts(Objects.requireNonNull(result.reputationStandings())),
                "reputationScopes" + counts(Objects.requireNonNull(result.reputationScopes())),
                "reputationContexts" + counts(Objects.requireNonNull(result.reputationContexts())),
                "factionReputations" + counts(Objects.requireNonNull(result.factionReputations())),
                "reputationPerkLists"
                    + counts(Objects.requireNonNull(result.reputationPerkLists())),
                "gameFactions" + counts(Objects.requireNonNull(result.gameFactions())),
                "blueprintPools" + counts(Objects.requireNonNull(result.blueprintPools())),
                "contracts" + counts(Objects.requireNonNull(result.contracts())),
                "contractScenarios" + counts(Objects.requireNonNull(result.contractScenarios())),
                "resourceTypes" + counts(Objects.requireNonNull(result.resourceTypes())),
                "cargoLoadingRules" + counts(Objects.requireNonNull(result.cargoLoadingRules())))
            .collect(Collectors.joining(" ", "P4K catalogue import — ", ""))
        + "; ingredientsResolved="
        + result.ingredientsResolved()
        + "; loadoutShips="
        + report.loadoutShips()
        + "; loadoutPorts="
        + report.loadoutPorts()
        + "; loadoutItems="
        + report.loadoutItems()
        + "; loadoutItemPorts="
        + report.loadoutItemPorts()
        + "; paintLinks="
        + report.paintLinks()
        + "; createItemsAndShips="
        + result.createItemsAndShips();
  }

  /**
   * Renders the audit payload of an APPLY: the Build, the run's choice and the counts per kind.
   *
   * @param run the recorded run
   * @param result the result
   * @return the payload
   */
  @NotNull
  private static AuditDetails auditDetails(
      @NotNull P4kImportRun run, @NotNull P4kImportResultDto result) {
    AuditDetails details = AuditDetails.of("branch", run.getBuildBranch());
    if (result.massGuardIgnored() != null) {
      details = details.with("massGuardIgnored", result.massGuardIgnored().name());
    }
    return details
        .with("change", run.getChangeNumber())
        .with("createItemsAndShips", result.createItemsAndShips())
        .with("manufacturers", counts(result.manufacturers()))
        .with("items", counts(result.items()))
        .with("ships", counts(result.ships()))
        .with("commodities", counts(result.commodities()))
        .with("blueprints", counts(result.blueprints()))
        .with("starmapObjects", counts(Objects.requireNonNull(result.starmapObjects())))
        .with("shops", counts(Objects.requireNonNull(result.shops())))
        .with("resourceGroups", counts(result.resourceGroups()))
        .with("blueprintCategories", counts(Objects.requireNonNull(result.blueprintCategories())))
        .with("reputationStandings", counts(Objects.requireNonNull(result.reputationStandings())))
        .with("reputationScopes", counts(Objects.requireNonNull(result.reputationScopes())))
        .with("reputationContexts", counts(Objects.requireNonNull(result.reputationContexts())))
        .with("factionReputations", counts(Objects.requireNonNull(result.factionReputations())))
        .with("reputationPerkLists", counts(Objects.requireNonNull(result.reputationPerkLists())))
        .with("gameFactions", counts(Objects.requireNonNull(result.gameFactions())))
        .with("blueprintPools", counts(Objects.requireNonNull(result.blueprintPools())))
        .with("contracts", counts(Objects.requireNonNull(result.contracts())))
        .with("contractScenarios", counts(Objects.requireNonNull(result.contractScenarios())))
        .with("resourceTypes", counts(Objects.requireNonNull(result.resourceTypes())))
        .with("cargoLoadingRules", counts(Objects.requireNonNull(result.cargoLoadingRules())))
        .with("ingredientsResolved", result.ingredientsResolved());
  }

  /**
   * Formats one kind's counts.
   *
   * @param c the counts
   * @return a compact {@code [m=…,en=…,im=…,cr=…,un=…,rv=…,uv=…]} fragment
   */
  @NotNull
  private static String counts(@NotNull P4kImportResultDto.Counts c) {
    return "[m=%d,en=%d,im=%d,cr=%d,un=%d,rv=%d,uv=%d]"
        .formatted(
            c.matched(),
            c.enriched(),
            c.identityMismatches(),
            c.created(),
            c.unmatched(),
            c.review(),
            c.unknownValues());
  }

  /**
   * Returns a Build text, empty when absent.
   *
   * @param value the text, or {@code null}
   * @return the text, or an empty string
   */
  @NotNull
  private static String nonNull(@Nullable String value) {
    return value == null ? "" : value;
  }

  /**
   * Parses an RFC 3339 time.
   *
   * @param text the time text, or {@code null}
   * @return the instant, or {@code null} when absent or not parseable
   */
  @Nullable
  private static Instant instantOrNull(@Nullable String text) {
    if (text == null) {
      return null;
    }
    try {
      return Instant.parse(text);
    } catch (DateTimeParseException _) {
      return null;
    }
  }
}

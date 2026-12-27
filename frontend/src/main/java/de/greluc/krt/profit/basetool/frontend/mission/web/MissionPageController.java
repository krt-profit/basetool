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

package de.greluc.krt.profit.basetool.frontend.mission.web;

import static de.greluc.krt.profit.basetool.frontend.kernel.web.BackendErrorResponses.propagateBackendError;

import de.greluc.krt.profit.basetool.frontend.catalogue.model.FrequencyTypeDto;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.JobTypeDto;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.ShipTypeDto;
import de.greluc.krt.profit.basetool.frontend.identity.model.UserDto;
import de.greluc.krt.profit.basetool.frontend.inventory.model.InventoryItemDto;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendServiceException;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.ParallelPageLoader;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.ReauthenticationRequiredException;
import de.greluc.krt.profit.basetool.frontend.kernel.layout.UsesLayoutModel;
import de.greluc.krt.profit.basetool.frontend.kernel.livesync.LiveSyncTopicClass;
import de.greluc.krt.profit.basetool.frontend.kernel.model.OperationReferenceDto;
import de.greluc.krt.profit.basetool.frontend.kernel.model.PageResponse;
import de.greluc.krt.profit.basetool.frontend.kernel.security.CurrentUser;
import de.greluc.krt.profit.basetool.frontend.kernel.security.FrontendAuthHelperService;
import de.greluc.krt.profit.basetool.frontend.kernel.web.RelayParams;
import de.greluc.krt.profit.basetool.frontend.kernel.web.SectionFallback;
import de.greluc.krt.profit.basetool.frontend.loadout.client.MissionLoadoutBackendClient;
import de.greluc.krt.profit.basetool.frontend.mission.client.MissionBackendClient;
import de.greluc.krt.profit.basetool.frontend.mission.model.CrewForm;
import de.greluc.krt.profit.basetool.frontend.mission.model.MissionDto;
import de.greluc.krt.profit.basetool.frontend.mission.model.MissionFinanceEntryDto;
import de.greluc.krt.profit.basetool.frontend.mission.model.MissionFinanceEntryForm;
import de.greluc.krt.profit.basetool.frontend.mission.model.MissionFinanceTotalsDto;
import de.greluc.krt.profit.basetool.frontend.mission.model.MissionForm;
import de.greluc.krt.profit.basetool.frontend.mission.model.MissionListDto;
import de.greluc.krt.profit.basetool.frontend.mission.model.MissionParticipantDto;
import de.greluc.krt.profit.basetool.frontend.mission.model.MissionShipDto;
import de.greluc.krt.profit.basetool.frontend.mission.model.ParticipantForm;
import de.greluc.krt.profit.basetool.frontend.mission.model.UnitForm;
import de.greluc.krt.profit.basetool.frontend.orgunit.model.OrgUnitMembershipOptionDto;
import de.greluc.krt.profit.basetool.frontend.refinery.model.RefineryOrderListDto;
import de.greluc.krt.profit.basetool.frontend.refinery.model.RefinerySettingsDto;
import jakarta.servlet.http.HttpServletResponse;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.beans.propertyeditors.StringTrimmerEditor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.WebDataBinder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.InitBinder;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;

/**
 * Spring MVC controller for the mission read pages: the {@code /missions} list, the {@code
 * /missions/{id}} detail page with its section fragments, the create form, and the
 * unassigned-participants AJAX read.
 *
 * <p>Also provides the model-population helpers and {@code propagateBackendError} used by {@link
 * MissionWriteController} and {@code MissionFinancePageController}. The class-level {@code
 * isAuthenticated()} gate is the floor for every handler (REQ-SEC-052).
 */
@Controller
@UsesLayoutModel
@RequestMapping("/missions")
@RequiredArgsConstructor
@Slf4j
@PreAuthorize("isAuthenticated()")
public class MissionPageController {

  /**
   * The mission statuses {@code GET /api/v1/missions} filters on — the only {@code status} values
   * the list page relays (REQ-SEC-051). The backend stores the status as a string, so this set is
   * the vocabulary rather than an enum.
   */
  static final Set<String> MISSION_STATUSES = Set.of("PLANNED", "ACTIVE", "COMPLETED", "CANCELLED");

  /**
   * The list's period segments (REQ-UI-027): upcoming (planned and active), past (completed and
   * cancelled) and all.
   */
  static final Set<String> MISSION_PERIODS = Set.of("UPCOMING", "PAST", "ALL");

  /**
   * Page size of the mission-detail finance entries table; the totals come from the summary
   * aggregate (ADR-0078).
   */
  private static final int FINANCE_TABLE_PAGE_SIZE = 200;

  /**
   * Model attribute holding the i18n name keys of the detail page's option lists that could not be
   * loaded; empty when every list loaded.
   */
  static final String OPTION_LIST_FAILURES = "optionListFailures";

  /** Prefix of the i18n key naming an option list; the model attribute name completes it. */
  private static final String OPTION_LIST_KEY_PREFIX = "mission.options.list.";

  /** The mission domain's typed backend client. */
  private final MissionBackendClient missionClient;

  /**
   * Resolves the "registered member or above" predicate against the request's token authorities,
   * which carry the roles the backend reports (REQ-SEC-013, REQ-SEC-088).
   */
  private final FrontendAuthHelperService authHelperService;

  /**
   * Runs the independent member-only finance, sum and refinery-order reads of the detail render
   * concurrently, with the request-scoped context restored.
   */
  private final ParallelPageLoader parallelPageLoader;

  /** Tells who belongs to the circle that reads the loadouts (REQ-MISSION-039). */
  private final MissionLoadoutBackendClient missionLoadouts;

  /**
   * Adds the operation picker's options: the operations the caller may link a mission to, followed
   * by the mission's current operation when it is not one of them, so saving the core section keeps
   * that link (REQ-MISSION-034).
   *
   * @param model the view model receiving {@code operationsList}
   * @param current the operation the mission belongs to, or {@code null} on the create page and for
   *     a mission without one
   * @return the available operation options
   */
  private List<OperationReferenceDto> addOperationsToModel(
      @NotNull Model model, @Nullable OperationReferenceDto current) {
    List<OperationReferenceDto> linkable =
        SectionFallback.load(
            log, "operation-references", missionClient::operationReferences, List.of());
    List<OperationReferenceDto> options =
        new ArrayList<>(Objects.requireNonNullElse(linkable, List.of()));
    if (current != null && options.stream().noneMatch(option -> current.id().equals(option.id()))) {
      options.add(current);
    }
    model.addAttribute("operationsList", options);
    return options;
  }

  /**
   * Loads the independent option lists of the mission-detail selects in parallel (REQ-MISSION-030).
   *
   * <p>A list whose backend read fails is logged once at WARN with its name, rendered empty, and
   * its i18n name key is added to {@link #OPTION_LIST_FAILURES} for the page hint.
   *
   * @param model the view model receiving one attribute per list and the failure keys
   * @param id the mission id, for the unit ship options
   * @param withUnitShipOptions whether the unit ship options are loaded as well
   */
  private void addOptionListsToModel(
      @NotNull Model model, @NotNull UUID id, boolean withUnitShipOptions) {
    final CompletableFuture<List<JobTypeDto>> jobTypes =
        parallelPageLoader.loadAsync(() -> contentOf(missionClient.missionJobTypes()));
    final CompletableFuture<List<JobTypeDto>> crewJobTypes =
        parallelPageLoader.loadAsync(() -> contentOf(missionClient.crewJobTypes()));
    final CompletableFuture<List<OrgUnitMembershipOptionDto>> orgUnits =
        parallelPageLoader.loadAsync(missionClient::activeOrgUnits);
    final CompletableFuture<List<FrequencyTypeDto>> frequencyTypes =
        parallelPageLoader.loadAsync(() -> contentOf(missionClient.frequencyTypes()));
    final CompletableFuture<List<ShipTypeDto>> allShipTypes =
        parallelPageLoader.loadAsync(() -> contentOf(missionClient.shipTypes()));
    final CompletableFuture<List<MissionShipDto>> unitShipOptions =
        withUnitShipOptions
            ? parallelPageLoader.loadAsync(() -> missionClient.unitShipOptions(id))
            : null;

    List<String> failures = new ArrayList<>();
    putOptionList(model, "jobTypes", jobTypes, failures);
    putOptionList(model, "crewJobTypes", crewJobTypes, failures);
    putOptionList(model, "orgUnits", orgUnits, failures);
    putOptionList(model, "frequencyTypes", frequencyTypes, failures);
    putOptionList(model, "allShipTypes", allShipTypes, failures);
    if (unitShipOptions != null) {
      putOptionList(model, "unitShipOptions", unitShipOptions, failures);
    }
    model.addAttribute(OPTION_LIST_FAILURES, List.copyOf(failures));
  }

  /**
   * Joins one option-list load and stores its result under {@code attribute}, or an empty list when
   * the load failed.
   *
   * @param model the view model
   * @param attribute the model attribute, also the list name in the log line and the i18n key
   * @param load the running load
   * @param failures collects the i18n name key of every failed list
   * @param <T> the option type
   * @throws ReauthenticationRequiredException when the load lost the user's session
   */
  private static <T> void putOptionList(
      @NotNull Model model,
      @NotNull String attribute,
      @NotNull CompletableFuture<List<T>> load,
      @NotNull List<String> failures) {
    try {
      List<T> options = load.join();
      model.addAttribute(attribute, options != null ? options : List.of());
    } catch (CompletionException e) {
      SectionFallback.rethrowHandOff(e);
      log.warn("Could not load the mission option list {}", attribute, e.getCause());
      failures.add(OPTION_LIST_KEY_PREFIX + attribute);
      model.addAttribute(attribute, List.of());
    }
  }

  /**
   * Returns the content of a catalogue page, empty when the backend sent no body.
   *
   * @param page the catalogue page, or {@code null}
   * @param <T> the entry type
   * @return the page content; never {@code null}
   */
  @NotNull
  private static <T> List<T> contentOf(@Nullable PageResponse<T> page) {
    return page != null && page.content() != null ? page.content() : List.of();
  }

  /**
   * Seeds the form-backing objects the mission-detail template needs when they are not already in
   * the model.
   *
   * @param model Thymeleaf model populated with the seeded forms
   * @param principal authenticated OIDC user, or {@code null}
   * @param prefillParticipantUser {@code true} to fetch {@code /users/me} and prefill the "join as
   *     me" participant form (full-page renders); {@code false} to seed an empty form without the
   *     backend read (fragment refetches)
   */
  public void addFormsToModel(Model model, OidcUser principal, boolean prefillParticipantUser) {
    if (!model.containsAttribute("participantForm")) {
      ParticipantForm form =
          new ParticipantForm(null, "", null, null, "", List.of(), null, null, null, null);
      if (principal != null && prefillParticipantUser) {
        UserDto me =
            SectionFallback.load(log, "participant-prefill", missionClient::currentUser, null);
        if (me != null) {
          String name =
              (me.displayName() != null && !me.displayName().isBlank())
                  ? me.displayName()
                  : me.username();
          form =
              new ParticipantForm(me.id(), name, null, null, "", List.of(), null, null, null, null);
        }
      }
      model.addAttribute("participantForm", form);
    }
    if (!model.containsAttribute("unitForm")) {
      model.addAttribute("unitForm", new UnitForm("", null, null, false, null, null, null));
    }
    if (!model.containsAttribute("crewForm")) {
      model.addAttribute("crewForm", new CrewForm(null, null));
    }
    if (!model.containsAttribute("financeForm")) {
      model.addAttribute("financeForm", new MissionFinanceEntryForm());
    }
  }

  /**
   * Web binder configuration scoped to this controller. Registers any custom property editors
   * needed for the mission forms (currently only the inherited default editors).
   *
   * @param binder Spring data binder for the current request
   */
  @InitBinder
  public void initBinder(@NotNull WebDataBinder binder) {
    binder.registerCustomEditor(String.class, new StringTrimmerEditor(true));
  }

  /**
   * Renders the mission list ({@code /missions}) with URL-driven filtering, paging and sorting.
   *
   * <p>Caller-supplied filters reach the backend as typed, individually encoded parameters
   * (REQ-SEC-051).
   *
   * @param search optional free-text filter
   * @param start optional inclusive lower bound on the planned start, ISO-8601 instant
   * @param end optional inclusive upper bound on the planned start, ISO-8601 instant
   * @param status optional status filter; values outside {@link #MISSION_STATUSES} are dropped
   * @param showPast whether the default status filter includes finished missions; read only when no
   *     {@code period} is given, as {@code ALL} when set
   * @param period the period segment, {@code UPCOMING}, {@code PAST} or {@code ALL}; other values
   *     fall back to {@code showPast}
   * @param page optional zero-based page index
   * @param size optional page size
   * @param fragment {@code "results"} to render only the results fragment for a live-filter swap
   * @param model the view model
   * @return the {@code missions-index} view name, or the results fragment selector
   */
  @NotNull
  @GetMapping
  public String listMissions(
      @RequestParam(required = false) String search,
      @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
          Instant start,
      @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
          Instant end,
      @RequestParam(required = false) List<String> status,
      @RequestParam(required = false, defaultValue = "false") boolean showPast,
      @RequestParam(required = false) String period,
      @RequestParam(required = false) Integer page,
      @RequestParam(required = false) Integer size,
      @RequestParam(required = false) String fragment,
      Model model) {
    List<String> knownStatuses =
        status == null
            ? List.of()
            : status.stream()
                .map(s -> RelayParams.oneOfOrNull(s, MISSION_STATUSES))
                .filter(Objects::nonNull)
                .toList();
    String knownPeriod = RelayParams.oneOfOrNull(period, MISSION_PERIODS);
    String effectivePeriod = knownPeriod != null ? knownPeriod : showPast ? "ALL" : "UPCOMING";

    if (!SectionFallback.run(
        log,
        "missions-list",
        () -> {
          PageResponse<MissionListDto> missionsPage =
              missionClient.searchMissions(
                  new MissionBackendClient.MissionSearch(
                      search, start, end, page, size, knownStatuses, effectivePeriod));
          model.addAttribute("missions", missionsPage.content());
          model.addAttribute("missionsPage", missionsPage);
          model.addAttribute("search", search);
          model.addAttribute("start", start);
          model.addAttribute("end", end);
          model.addAttribute("showPast", !"UPCOMING".equals(effectivePeriod));
          model.addAttribute("period", effectivePeriod);
        })) {
      model.addAttribute("error", "error.missions.load");
    }
    if (fragment != null && "results".equalsIgnoreCase(fragment)) {
      return "mission/missions :: missionsResults";
    }
    return "mission/missions";
  }

  /**
   * Renders the mission-detail page ({@code /missions/{id}}) with its full model, including every
   * form backer for the inline modals.
   *
   * <p>A {@code fragment} value ({@code crew-board}, {@code finance}, {@code mgmt}) renders only
   * that section from the same fully populated model, for in-place AJAX swaps.
   *
   * @param id the mission id
   * @param model the Spring MVC model populated with the mission aggregate and form backers
   * @param principal the authenticated user, or {@code null}
   * @param fragment the optional section key selecting an in-place fragment render
   * @return the {@code mission-detail} view name, or a {@code mission-detail :: <fragment>}
   *     selector
   */
  @NotNull
  @GetMapping("/{id}")
  public String missionDetail(
      @PathVariable @NotNull UUID id,
      Model model,
      @AuthenticationPrincipal OidcUser principal,
      @RequestParam(required = false) String fragment) {
    if (!SectionFallback.run(
        log, "mission-detail", () -> loadDetailModel(id, model, principal, fragment))) {
      if (fragment != null) {
        return "mission/mission-detail :: fragmentError";
      }
      model.addAttribute("error", "error.mission.details.load");
      return "redirect:/missions?error=error.mission.details.load";
    }
    String memberId = CurrentUser.userIdText(principal);
    model.addAttribute("authUserId", memberId);
    model.addAttribute(
        "routesLiveSyncTopic",
        memberId == null ? null : LiveSyncTopicClass.TRADE_ROUTES_OWN.topic(memberId));
    if (fragment != null) {
      return switch (fragment.toLowerCase(Locale.ROOT)) {
        case "crew-board" -> "mission/mission-detail :: crewBoard";
        case "finance" -> "mission/mission-detail :: financeSection";
        case "mgmt" -> "mission/mission-detail :: mgmtPanels";
        case "overview" -> "mission/mission-detail :: overviewSection";
        case "steps-editor" -> "mission/mission-detail :: stepsEditor";
        case "objectives-editor" -> "mission/mission-detail :: objectivesEditor";
        case "frequencies-editor" -> "mission/mission-detail :: frequenciesEditor";
        case "organisation" -> "mission/mission-detail :: organisationPanel";
        default -> "mission/mission-detail";
      };
    }
    return "mission/mission-detail";
  }

  /**
   * Fills the mission-detail model for the full page or the requested section fragment.
   *
   * @param id the mission id
   * @param model the Spring MVC model to populate
   * @param principal the authenticated user, or {@code null}
   * @param fragment the optional section key, {@code null} for the full page
   */
  private void loadDetailModel(
      @NotNull UUID id, @NotNull Model model, OidcUser principal, String fragment) {
    MissionDto mission = missionClient.mission(id);

    final boolean fullRender = fragment == null;
    final String frag = fullRender ? null : fragment.toLowerCase(Locale.ROOT);
    final boolean needMgmt = fullRender || "mgmt".equals(frag);
    final boolean needCrewBoard = fullRender || "crew-board".equals(frag);
    final boolean needFinance = fullRender || "finance".equals(frag);
    final boolean needLoadouts = needCrewBoard || "overview".equals(frag);

    MissionDetailModelBuilder.MissionDetailViewModel detail =
        MissionDetailModelBuilder.build(mission);
    model.addAttribute("mission", mission);
    model.addAttribute("participants", detail.participants());
    model.addAttribute("participantsByLeadType", detail.participantsByLeadType());
    model.addAttribute("missionLeadTypes", detail.missionLeadTypes());
    model.addAttribute("factLeaderName", detail.factLeaderName());
    model.addAttribute("participantUserIds", detail.participantUserIds());
    model.addAttribute("assignedUnitByParticipantId", detail.assignedUnitByParticipantId());
    model.addAttribute("assignedUnitShipIds", detail.assignedUnitShipIds());
    model.addAttribute("unassignedParticipants", detail.unassignedParticipants());
    model.addAttribute("participantsById", detail.participantsById());
    model.addAttribute("participationPercentages", detail.participationPercentages());
    model.addAttribute("frequencyByTypeId", detail.frequencyByTypeId());
    model.addAttribute("customFrequencies", detail.customFrequencies());

    model.addAttribute(
        "loadoutsReadable",
        needLoadouts
            && Boolean.TRUE.equals(
                SectionFallback.load(
                    log, "mission-loadouts", () -> missionLoadouts.isReadable(id), false)));

    if (needMgmt) {
      model.addAttribute("ownerOptions", fetchCallerMembershipOptions(principal));
    } else {
      model.addAttribute("ownerOptions", List.of());
    }

    if (!model.containsAttribute("missionForm")) {
      model.addAttribute(
          "missionForm",
          new MissionForm(
              mission.name() != null ? mission.name() : "",
              mission.description() != null ? mission.description() : "",
              mission.calendarLink() != null ? mission.calendarLink() : "",
              mission.status() != null ? mission.status() : "",
              formatInstant(mission.meetingTime()),
              formatInstant(mission.plannedStartTime()),
              formatInstant(mission.plannedEndTime()),
              formatInstant(mission.actualStartTime()),
              formatInstant(mission.actualEndTime()),
              mission.isInternal() != null && mission.isInternal(),
              mission.operation() != null ? String.valueOf(mission.operation().id()) : null,
              mission.version(),
              mission.coreVersion(),
              mission.scheduleVersion(),
              mission.flagsVersion(),
              null,
              mission.meetingPoint(),
              null,
              null,
              null,
              null,
              null,
              null,
              true,
              true,
              true));
    }
    model.addAttribute("isNew", false);
    model.addAttribute("authUserId", CurrentUser.userIdText(principal));
    addFormsToModel(model, principal, fullRender);
    if (fullRender) {
      addOperationsToModel(model, mission.operation());
    }

    model.addAttribute("roundingMode", needFinance ? fetchRoundingMode() : "UP");

    addOptionListsToModel(model, id, Boolean.TRUE.equals(mission.canEdit()) && needCrewBoard);

    if (authHelperService.isMemberOrAbove() && needFinance) {
      SectionFallback.run(log, "mission-finance", () -> addFinanceToModel(id, mission, model));
    }
  }

  /**
   * Loads the member-only finance totals, entries, refinery orders and mission inventory
   * concurrently and adds them to the model.
   *
   * @param id the mission id
   * @param mission the loaded mission, read for its registered participant count
   * @param model the Spring MVC model to populate
   */
  private void addFinanceToModel(
      @NotNull UUID id, @NotNull MissionDto mission, @NotNull Model model) {
    CompletableFuture<MissionFinanceTotalsDto> totalsFuture =
        parallelPageLoader.loadAsync(() -> missionClient.financeTotals(id));
    CompletableFuture<PageResponse<MissionFinanceEntryDto>> entriesFuture =
        parallelPageLoader.loadAsync(
            () -> missionClient.financeEntries(id, FINANCE_TABLE_PAGE_SIZE));
    CompletableFuture<List<RefineryOrderListDto>> refineryFuture =
        parallelPageLoader.loadAsync(() -> missionClient.refineryOrders(id));
    CompletableFuture<List<InventoryItemDto>> inventoryFuture =
        parallelPageLoader.loadAsync(() -> missionClient.inventory(id));
    CompletableFuture.allOf(totalsFuture, entriesFuture, refineryFuture, inventoryFuture).join();

    MissionFinanceTotalsDto totals = totalsFuture.join();
    model.addAttribute("financeSum", totals.total());
    model.addAttribute("financeIncomeSum", totals.incomeSum());
    model.addAttribute("financeExpenseSum", totals.expenseSum());
    model.addAttribute("financeIncomeCount", totals.incomeCount());
    model.addAttribute("financeExpenseCount", totals.expenseCount());
    Integer registered = mission.registeredParticipants();
    model.addAttribute(
        "financePerShare",
        (totals.total() != null && registered != null && registered > 0)
            ? totals.total().divide(BigDecimal.valueOf(registered), 0, RoundingMode.HALF_UP)
            : null);

    model.addAttribute("financeEntries", entriesFuture.join().content());
    model.addAttribute("refineryOrders", refineryFuture.join());
    model.addAttribute("inventoryEntries", inventoryFuture.join());
  }

  /**
   * Renders the mission create form with the operation, job-type and location catalogs for its
   * dropdowns.
   *
   * @param model Thymeleaf model populated with the form and reference catalogs
   * @param principal authenticated OIDC user
   * @param operationId optional operation preset
   * @param response response whose status is 409 for an unavailable preset
   * @return the {@code mission-create} view name
   */
  @NotNull
  @GetMapping("/new")
  public String createMissionForm(
      Model model,
      @AuthenticationPrincipal OidcUser principal,
      @RequestParam(required = false) UUID operationId,
      HttpServletResponse response) {
    String view = createMissionForm(model, principal, operationId);
    if (Boolean.TRUE.equals(model.getAttribute("operationPresetUnavailable"))) {
      response.setStatus(HttpStatus.CONFLICT.value());
    }
    return view;
  }

  /**
   * Renders the create form and retains an unavailable operation until the member changes it.
   *
   * @param model the form and selection model
   * @param principal the caller whose org-unit options are loaded
   * @param operationId the optional initial operation link
   * @return the mission create view
   */
  @NotNull
  public String createMissionForm(Model model, OidcUser principal, UUID operationId) {
    if (!model.containsAttribute("missionForm")) {
      model.addAttribute(
          "missionForm",
          new MissionForm(
              "",
              "",
              "",
              "PLANNED",
              "",
              "",
              "",
              "",
              "",
              false,
              operationId != null ? operationId.toString() : null,
              null,
              null,
              null,
              null,
              null,
              null,
              null,
              null,
              null,
              null,
              null,
              null,
              true,
              true,
              true));
    }
    model.addAttribute("isNew", true);
    model.addAttribute(
        "mission",
        new MissionDto(
            null, "", null, null, "PLANNED", null, null, null, null, null, false, null, null, null,
            null, null, null, true, true, null, null, null, null, 0, 0, null, null, null, null, 0L,
            List.of(), 0L, List.of(), 0L, null, 0L));
    addFormsToModel(model, principal, true);
    List<OperationReferenceDto> operations = addOperationsToModel(model, null);
    if (model.getAttribute("missionForm") instanceof MissionForm form
        && form.operationId() != null
        && !form.operationId().isBlank()) {
      model.addAttribute(
          "operationPresetUnavailable",
          operations.stream()
              .noneMatch(option -> option.id().toString().equals(form.operationId())));
    }
    model.addAttribute("ownerOptions", fetchCallerMembershipOptions(principal));
    model.addAttribute(
        "createShipTypes",
        SectionFallback.load(
            log, "create-ship-types", () -> contentOf(missionClient.shipTypes()), List.of()));
    model.addAttribute(
        "createFrequencyTypes",
        SectionFallback.load(
            log,
            "create-frequency-types",
            () -> contentOf(missionClient.frequencyTypes()),
            List.of()));
    return "mission/mission-detail";
  }

  /**
   * Fetches the caller's own org-unit membership options for the owner picker of the mission-create
   * form.
   *
   * @param principal authenticated OIDC user; the options are resolved via {@code
   *     /api/v1/org-units/me/pickable}.
   * @return picker options, or an empty list when the lookup fails; never {@code null}.
   */
  private List<OrgUnitMembershipOptionDto> fetchCallerMembershipOptions(OidcUser principal) {
    if (principal == null) {
      return List.of();
    }
    List<OrgUnitMembershipOptionDto> options =
        SectionFallback.load(log, "owner-options", missionClient::pickableOrgUnits, List.of());
    return options != null ? options : List.of();
  }

  /**
   * Returns the mission's participants not yet assigned to any unit crew, for the "Crew zuweisen"
   * dropdown.
   */
  @GetMapping(
      value = "/{id}/participants/unassigned/ajax",
      produces = MediaType.APPLICATION_JSON_VALUE)
  @ResponseBody
  public ResponseEntity<Object> getUnassignedParticipantsAjax(@PathVariable @NotNull UUID id) {
    try {
      List<MissionParticipantDto> result = missionClient.unassignedParticipants(id);
      return ResponseEntity.ok(result);
    } catch (BackendServiceException e) {
      SectionFallback.rethrowHandOff(e);
      log.debug(
          "Get unassigned participants (AJAX) failed: status={}, msg={}",
          e.getStatusCode(),
          e.getMessage());
      return propagateBackendError(e);
    }
  }

  @NotNull
  private String fetchRoundingMode() {
    RefinerySettingsDto settings =
        SectionFallback.load(log, "refinery-rounding-mode", missionClient::refinerySettings, null);
    if (settings != null && settings.roundingMode() != null) {
      return settings.roundingMode();
    }
    return "UP";
  }

  /**
   * Display time zone for the mission schedule fields. The datetime-splitter renders/edits times in
   * the browser's local zone; the server-side {@link #formatInstant} / {@link #parseToInstant}
   * round trip uses this fixed zone for the zoneless local-datetime form the hidden input carries
   * when a field is rendered but never re-edited.
   */
  private static final ZoneId MISSION_TIME_ZONE = ZoneId.of("Europe/Berlin");

  private String formatInstant(Object instantObj) {
    if (instantObj == null) {
      return "";
    }
    try {
      Instant instant;
      if (instantObj instanceof Instant i) {
        instant = i;
      } else if (instantObj instanceof String s) {
        if (s.isBlank()) {
          return "";
        }
        instant = Instant.parse(s);
      } else {
        return String.valueOf(instantObj);
      }
      ZonedDateTime zdt = instant.atZone(MISSION_TIME_ZONE);
      return zdt.toLocalDateTime().truncatedTo(ChronoUnit.SECONDS).toString();
    } catch (DateTimeException _) {
      log.warn("Failed to format instant: {}", instantObj);
      return String.valueOf(instantObj);
    }
  }
}

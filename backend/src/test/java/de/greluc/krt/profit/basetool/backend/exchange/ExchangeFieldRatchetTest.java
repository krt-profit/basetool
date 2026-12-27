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

package de.greluc.krt.profit.basetool.backend.exchange;

import static org.assertj.core.api.Assertions.assertThat;

import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import de.greluc.krt.profit.basetool.backend.exchange.ExchangeFieldRatchet.FieldClass;
import de.greluc.krt.profit.basetool.backend.exchange.ExchangeFieldRatchet.Origin;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeAccountCheckDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeAccountCheckRequest;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeBankAccountPageDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeBankBalanceSeriesDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeBankBookingPageDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeBankQueueDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeBankRequestCancelDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeBankRequestCancelledDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeBankRequestCorrectionDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeBankRequestCreateDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeBankRequestPageDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeBankRequestWrittenDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeBlueprintChangeSet;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeBlueprintDraftDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeBlueprintPageDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogBlueprintDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogBlueprintGroupDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogBlueprintIngredientDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogBlueprintModifierDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogBlueprintPoolDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogBlueprintPoolPublicDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogBlueprintPoolSlotDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogBlueprintPublicDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogBlueprintRecipeDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogBlueprintReturnDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogBlueprintSegmentDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogCargoContainerDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogCommodityDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogCommodityPublicDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogContractBlueprintRewardDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogContractCooldownsDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogContractCountDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogContractDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogContractFixedRewardDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogContractFlagDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogContractLocationPrerequisiteDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogContractLocationQueryDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogContractOfferDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogContractOfferPublicDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogContractPlaceDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogContractPlacePublicDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogContractPublicDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogContractReleaseDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogContractReputationGainDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogContractRulesDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogContractScenarioDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogContractScenarioPublicDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogContractScenarioTierDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogContractStandingRequirementDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogCorrectionDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogCorrectionPublicDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogEntryDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogFactionDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogFactionLinkDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogFactionPerkDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogFactionPerkListDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogFactionPerkListPublicDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogFactionPerkPublicDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogFactionPublicDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogFactionScopeDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogFactionScopePublicDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogFactionStandingDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogFactionStandingPublicDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogFactionStandingRuleDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogGameFactionDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogGameFactionFriendlyFireDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogGameFactionPublicDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogItemDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogItemMountDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogItemPortDefinitionDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogItemPortDefinitionPublicDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogItemPublicDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogItemStatDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogLoadoutPortDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogLoadoutPortPublicDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogManufacturerDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogManufacturerPublicDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogPageDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogPoolLinkDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogResourceGroupDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogResourceTypeDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogShipDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogShipLoadoutDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogShipLoadoutPublicDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogShipPaintDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogShipPublicDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogShopDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogShopItemDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogStarmapObjectDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogStarmapObjectPublicDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeChangeResultDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeHomeLocationChoiceRequest;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeHomeLocationChosenDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeInstallationDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeInstallationLabelRequest;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeJobOrderCancelDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeJobOrderCommentDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeJobOrderCreateDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeJobOrderCreateOptionsDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeJobOrderPageDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeJobOrderTargetChangeDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeJobOrderWithTargetDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeJobOrderWrittenDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeLoadoutChangeSet;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeLoadoutNoteChangeSet;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeLoadoutNoteListDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeLoadoutNotesChange;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeLoadoutPageDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeLoadoutShareDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeLoadoutTakeOverRequest;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeLoanerChangeSet;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeLoanerMatrixDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeLoanerPageDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeLocationListDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeOpenedShareDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeOrgDemandDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeOrgStockChangeSet;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeOrgStockMembersDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeOrgStockPageDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeOrgStockTargetsDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeOrgUnitListDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangePatchChangeDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeRefineryDraftRequest;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeRefineryOrderChangeSet;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeRefineryOrderPageDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeResolveRequest;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeResolveResponse;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeResolvedLoadoutDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeRevocationRow;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeSavedTradeRouteDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeSavedTradeRouteListDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeSavedTradeRouteWriteDto.ExchangeSavedTradeRouteContentDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeSavedTradeRouteWriteDto.ExchangeSavedTradeRouteCreateDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeSavedTradeRouteWriteDto.ExchangeSavedTradeRouteDeleteDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeSavedTradeRouteWriteDto.ExchangeSavedTradeRouteDeletedDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeSavedTradeRouteWriteDto.ExchangeSavedTradeRouteLabelDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeSavedTradeRouteWriteDto.ExchangeSavedTradeRouteWrittenDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeShareCodeRequest;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeSharedLoadoutDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeShipChangeSet;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeShipPageDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeStockChangeSet;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeStockPageDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeStopRatingReportsDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeStopRatingWriteDto.ExchangeStopRatingDeletedDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeStopRatingWriteDto.ExchangeStopRatingNewDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeStopRatingsDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeStoreChoiceJobOrdersDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeStoreChoiceReceiversDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTakenOverLoadoutDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeFlightDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeFlightHistoryDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeFlightWriteDto.ExchangeTradeFlightCounterDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeFlightWriteDto.ExchangeTradeFlightEntryDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeFlightWriteDto.ExchangeTradeFlightMarksDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeFlightWriteDto.ExchangeTradeFlightPositionDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeFlightWriteDto.ExchangeTradeFlightStartDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeFlightWriteDto.ExchangeTradeFlightTickDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeRouteCatalogDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeRouteJobDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeRouteOpenDto.ExchangeTradeRouteOpenSavedDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeRouteOpenDto.ExchangeTradeRouteOpenSharedDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeRouteRequestDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeRouteSettingsDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeRouteStepDto.ExchangeTradeRouteAlternativesDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeRouteStepDto.ExchangeTradeRouteCandidatesDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeRouteStepDto.ExchangeTradeRouteOptimiseDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeRouteStepDto.ExchangeTradeRouteReplanDto;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Ratchet (REQ-XCH-050): every leaf property of the published v1 schemas and the OpenAPI document
 * carries a listed green class, and every field of a backend exchange DTO is declared in the schema
 * that publishes it, so a game text cannot reach a third party through a new field.
 */
class ExchangeFieldRatchetTest {

  private static final JsonMapper MAPPER = JsonMapper.builder().build();

  private static final Path SCHEMAS = Path.of("../ingest/src/main/resources/exchange/v1/schemas");

  private static final Path OPENAPI =
      Path.of("../ingest/src/main/resources/api/exchange-v1.openapi.json");

  /** The listed class of every published leaf property. */
  private static final String CLASSES = "/exchange/field-classes.txt";

  /** The parts of a correction marker only the member variant carries. */
  private static final Pattern MEMBER_ONLY_MARKER =
      Pattern.compile("corrections\\.\\[]\\.(reason|evidence|source|confirmedBuild)");

  /** The catalogue entry point's schema, whose variants narrow one envelope. */
  private static final String ENTRY = "catalog-entry.schema.json";

  /** The classes no public catalogue leaf carries. */
  private static final Set<FieldClass> MEMBER_ONLY =
      EnumSet.of(FieldClass.DISPLAY_NAME, FieldClass.CURATOR_TEXT);

  /**
   * Every DTO the backend reads from or writes to the exchange, with each published schema it
   * answers or reads.
   */
  private static final List<Map.Entry<Class<?>, String>> PUBLISHED =
      List.of(
          Map.entry(ExchangeInstallationDto.class, "installation.schema.json"),
          Map.entry(ExchangeInstallationLabelRequest.class, "installation.schema.json"),
          Map.entry(ExchangeAccountCheckRequest.class, "account-check-request.schema.json"),
          Map.entry(ExchangeAccountCheckDto.class, "account-check-response.schema.json"),
          Map.entry(ExchangeResolveRequest.class, "resolve-request.schema.json"),
          Map.entry(ExchangeResolveResponse.class, "resolve-response.schema.json"),
          Map.entry(ExchangeLocationListDto.class, "location-list.schema.json"),
          Map.entry(ExchangeLoanerMatrixDto.class, "loaner-matrix.schema.json"),
          Map.entry(ExchangeBlueprintPageDto.class, "page.schema.json#/$defs/blueprintPage"),
          Map.entry(ExchangeStockPageDto.class, "page.schema.json#/$defs/stockPage"),
          Map.entry(ExchangeShipPageDto.class, "page.schema.json#/$defs/shipPage"),
          Map.entry(ExchangeLoanerPageDto.class, "page.schema.json#/$defs/loanerPage"),
          Map.entry(ExchangeLoadoutPageDto.class, "page.schema.json#/$defs/loadoutPage"),
          Map.entry(ExchangeResolvedLoadoutDto.class, "resolved-loadout.schema.json"),
          Map.entry(ExchangeLoadoutShareDto.class, "loadout-share.schema.json#/$defs/share"),
          Map.entry(ExchangeShareCodeRequest.class, "loadout-share.schema.json#/$defs/code"),
          Map.entry(ExchangeOpenedShareDto.class, "loadout-share.schema.json#/$defs/opened"),
          Map.entry(
              ExchangeSharedLoadoutDto.class, "loadout-share.schema.json#/$defs/sharedLoadout"),
          Map.entry(
              ExchangeLoadoutTakeOverRequest.class, "loadout-share.schema.json#/$defs/takeOver"),
          Map.entry(
              ExchangeTakenOverLoadoutDto.class, "loadout-share.schema.json#/$defs/takenOver"),
          Map.entry(ExchangeLoadoutNoteListDto.class, "loadout-notes.schema.json"),
          Map.entry(
              ExchangeLoadoutNoteChangeSet.class,
              "change-set.schema.json#/$defs/loadoutNoteChangeSet"),
          Map.entry(ExchangeOrgStockPageDto.class, "page.schema.json#/$defs/orgStockPage"),
          Map.entry(
              ExchangeRefineryOrderPageDto.class, "page.schema.json#/$defs/refineryOrderPage"),
          Map.entry(ExchangeBankAccountPageDto.class, "page.schema.json#/$defs/bankAccountPage"),
          Map.entry(ExchangeBankBookingPageDto.class, "page.schema.json#/$defs/bankBookingPage"),
          Map.entry(ExchangeBankBalanceSeriesDto.class, "bank-balance-series.schema.json"),
          Map.entry(ExchangeBankQueueDto.class, "bank-queue.schema.json"),
          Map.entry(ExchangeBankRequestPageDto.class, "page.schema.json#/$defs/bankRequestPage"),
          Map.entry(ExchangeJobOrderPageDto.class, "page.schema.json#/$defs/jobOrderPage"),
          Map.entry(ExchangeJobOrderCreateOptionsDto.class, "job-order-create-options.schema.json"),
          Map.entry(ExchangeJobOrderCreateDto.class, "job-order-write.schema.json#/$defs/create"),
          Map.entry(
              ExchangeJobOrderWithTargetDto.class, "job-order-write.schema.json#/$defs/created"),
          Map.entry(ExchangeJobOrderCancelDto.class, "job-order-write.schema.json#/$defs/cancel"),
          Map.entry(ExchangeJobOrderCommentDto.class, "job-order-write.schema.json#/$defs/comment"),
          Map.entry(ExchangeJobOrderWrittenDto.class, "job-order-write.schema.json#/$defs/written"),
          Map.entry(
              ExchangeJobOrderTargetChangeDto.class,
              "job-order-write.schema.json#/$defs/targetChange"),
          Map.entry(
              ExchangeJobOrderWithTargetDto.class,
              "job-order-write.schema.json#/$defs/targetChanged"),
          Map.entry(
              ExchangeBankRequestCreateDto.class, "bank-request-write.schema.json#/$defs/raise"),
          Map.entry(
              ExchangeBankRequestCorrectionDto.class,
              "bank-request-write.schema.json#/$defs/correction"),
          Map.entry(
              ExchangeBankRequestCancelDto.class, "bank-request-write.schema.json#/$defs/cancel"),
          Map.entry(
              ExchangeBankRequestWrittenDto.class, "bank-request-write.schema.json#/$defs/written"),
          Map.entry(
              ExchangeBankRequestCancelledDto.class,
              "bank-request-write.schema.json#/$defs/cancelled"),
          Map.entry(ExchangeTradeRouteCatalogDto.class, "trade-route-catalog.schema.json"),
          Map.entry(ExchangeTradeRouteSettingsDto.class, "trade-route-settings.schema.json"),
          Map.entry(ExchangeTradeRouteRequestDto.class, "trade-route-request.schema.json"),
          Map.entry(ExchangeTradeRouteJobDto.class, "trade-route-job.schema.json"),
          Map.entry(ExchangeSavedTradeRouteDto.class, "saved-trade-route.schema.json"),
          Map.entry(ExchangeSavedTradeRouteListDto.class, "saved-trade-route-list.schema.json"),
          Map.entry(ExchangeTradeFlightDto.class, "trade-route-flight.schema.json"),
          Map.entry(ExchangeTradeFlightHistoryDto.class, "trade-route-flight-history.schema.json"),
          Map.entry(
              ExchangeTradeFlightStartDto.class,
              "trade-route-flight-write.schema.json#/$defs/start"),
          Map.entry(
              ExchangeTradeFlightPositionDto.class,
              "trade-route-flight-write.schema.json#/$defs/position"),
          Map.entry(
              ExchangeTradeFlightTickDto.class, "trade-route-flight-write.schema.json#/$defs/tick"),
          Map.entry(
              ExchangeTradeFlightMarksDto.class,
              "trade-route-flight-write.schema.json#/$defs/marks"),
          Map.entry(
              ExchangeTradeFlightCounterDto.class,
              "trade-route-flight-write.schema.json#/$defs/counter"),
          Map.entry(
              ExchangeTradeFlightEntryDto.class,
              "trade-route-flight-write.schema.json#/$defs/entry"),
          Map.entry(
              ExchangeSavedTradeRouteCreateDto.class,
              "saved-trade-route-write.schema.json#/$defs/create"),
          Map.entry(
              ExchangeSavedTradeRouteLabelDto.class,
              "saved-trade-route-write.schema.json#/$defs/label"),
          Map.entry(
              ExchangeSavedTradeRouteContentDto.class,
              "saved-trade-route-write.schema.json#/$defs/content"),
          Map.entry(
              ExchangeSavedTradeRouteDeleteDto.class,
              "saved-trade-route-write.schema.json#/$defs/delete"),
          Map.entry(
              ExchangeSavedTradeRouteWrittenDto.class,
              "saved-trade-route-write.schema.json#/$defs/written"),
          Map.entry(
              ExchangeSavedTradeRouteDeletedDto.class,
              "saved-trade-route-write.schema.json#/$defs/deleted"),
          Map.entry(
              ExchangeTradeRouteOpenSavedDto.class, "trade-route-open.schema.json#/$defs/saved"),
          Map.entry(
              ExchangeTradeRouteOpenSharedDto.class, "trade-route-open.schema.json#/$defs/shared"),
          Map.entry(
              ExchangeTradeRouteReplanDto.class, "trade-route-step.schema.json#/$defs/replan"),
          Map.entry(
              ExchangeTradeRouteOptimiseDto.class, "trade-route-step.schema.json#/$defs/optimise"),
          Map.entry(
              ExchangeTradeRouteCandidatesDto.class,
              "trade-route-step.schema.json#/$defs/candidates"),
          Map.entry(
              ExchangeTradeRouteAlternativesDto.class,
              "trade-route-step.schema.json#/$defs/alternatives"),
          Map.entry(ExchangeStopRatingsDto.class, "stop-ratings.schema.json"),
          Map.entry(ExchangeStopRatingReportsDto.class, "stop-rating-reports.schema.json"),
          Map.entry(ExchangeStopRatingNewDto.class, "stop-rating-write.schema.json#/$defs/report"),
          Map.entry(
              ExchangeStopRatingDeletedDto.class, "stop-rating-write.schema.json#/$defs/deleted"),
          Map.entry(ExchangeChangeResultDto.class, "change-result.schema.json"),
          Map.entry(
              ExchangeBlueprintChangeSet.class, "change-set.schema.json#/$defs/blueprintChangeSet"),
          Map.entry(ExchangeStockChangeSet.class, "change-set.schema.json#/$defs/stockChangeSet"),
          Map.entry(ExchangeShipChangeSet.class, "change-set.schema.json#/$defs/shipChangeSet"),
          Map.entry(ExchangeLoanerChangeSet.class, "change-set.schema.json#/$defs/loanerChangeSet"),
          Map.entry(
              ExchangeLoadoutChangeSet.class, "change-set.schema.json#/$defs/loadoutChangeSet"),
          Map.entry(
              ExchangeOrgStockChangeSet.class, "change-set.schema.json#/$defs/orgStockChangeSet"),
          Map.entry(
              ExchangeRefineryOrderChangeSet.class,
              "change-set.schema.json#/$defs/refineryOrderChangeSet"),
          Map.entry(ExchangeOrgDemandDto.class, "org-demand.schema.json"),
          Map.entry(ExchangeOrgStockMembersDto.class, "org-stock-members.schema.json"),
          Map.entry(ExchangeOrgStockTargetsDto.class, "org-stock-targets.schema.json"),
          Map.entry(ExchangeOrgUnitListDto.class, "org-unit-list.schema.json"),
          Map.entry(ExchangePatchChangeDto.class, "patch-change.schema.json"),
          Map.entry(
              ExchangeHomeLocationChoiceRequest.class,
              "patch-change.schema.json#/$defs/homeLocationChoice"),
          Map.entry(
              ExchangeHomeLocationChosenDto.class,
              "patch-change.schema.json#/$defs/homeLocationChosen"),
          Map.entry(ExchangeStoreChoiceReceiversDto.class, "store-choice-receivers.schema.json"),
          Map.entry(ExchangeStoreChoiceJobOrdersDto.class, "store-choice-job-orders.schema.json"),
          Map.entry(ExchangeBlueprintDraftDto.class, "blueprint-draft.schema.json"),
          Map.entry(ExchangeRefineryDraftRequest.class, "refinery-draft.schema.json"),
          Map.entry(ExchangeCatalogEntryDto.class, "catalog-entry.schema.json"),
          Map.entry(ExchangeCatalogPageDto.class, "catalog-page.schema.json"),
          Map.entry(
              ExchangeCatalogManufacturerDto.class,
              "catalog-manufacturers.schema.json#/$defs/member"),
          Map.entry(
              ExchangeCatalogManufacturerPublicDto.class,
              "catalog-manufacturers.schema.json#/$defs/public"),
          Map.entry(ExchangeCatalogItemDto.class, "catalog-items.schema.json#/$defs/member"),
          Map.entry(ExchangeCatalogItemPublicDto.class, "catalog-items.schema.json#/$defs/public"),
          Map.entry(ExchangeCatalogItemStatDto.class, "catalog-items.schema.json#/$defs/stat"),
          Map.entry(ExchangeCatalogLoadoutPortDto.class, "catalog-items.schema.json#/$defs/port"),
          Map.entry(
              ExchangeCatalogLoadoutPortPublicDto.class,
              "catalog-items.schema.json#/$defs/portPublic"),
          Map.entry(ExchangeCatalogItemMountDto.class, "catalog-items.schema.json#/$defs/mount"),
          Map.entry(
              ExchangeCatalogItemPortDefinitionDto.class,
              "catalog-items.schema.json#/$defs/portDefinition"),
          Map.entry(
              ExchangeCatalogItemPortDefinitionPublicDto.class,
              "catalog-items.schema.json#/$defs/portDefinitionPublic"),
          Map.entry(
              ExchangeCatalogBlueprintDto.class, "catalog-blueprints.schema.json#/$defs/member"),
          Map.entry(
              ExchangeCatalogBlueprintPublicDto.class,
              "catalog-blueprints.schema.json#/$defs/public"),
          Map.entry(
              ExchangeCatalogBlueprintRecipeDto.class,
              "catalog-blueprints.schema.json#/$defs/recipe"),
          Map.entry(
              ExchangeCatalogBlueprintGroupDto.class,
              "catalog-blueprints.schema.json#/$defs/group"),
          Map.entry(
              ExchangeCatalogBlueprintModifierDto.class,
              "catalog-blueprints.schema.json#/$defs/modifier"),
          Map.entry(
              ExchangeCatalogBlueprintSegmentDto.class,
              "catalog-blueprints.schema.json#/$defs/segment"),
          Map.entry(
              ExchangeCatalogBlueprintIngredientDto.class,
              "catalog-blueprints.schema.json#/$defs/ingredient"),
          Map.entry(
              ExchangeCatalogBlueprintReturnDto.class,
              "catalog-blueprints.schema.json#/$defs/dismantleReturn"),
          Map.entry(
              ExchangeCatalogBlueprintPoolDto.class,
              "catalog-blueprint-pools.schema.json#/$defs/member"),
          Map.entry(
              ExchangeCatalogBlueprintPoolPublicDto.class,
              "catalog-blueprint-pools.schema.json#/$defs/public"),
          Map.entry(
              ExchangeCatalogBlueprintPoolSlotDto.class,
              "catalog-blueprint-pools.schema.json#/$defs/slot"),
          Map.entry(
              ExchangeCatalogCommodityDto.class, "catalog-commodities.schema.json#/$defs/member"),
          Map.entry(
              ExchangeCatalogCommodityPublicDto.class,
              "catalog-commodities.schema.json#/$defs/public"),
          Map.entry(
              ExchangeCatalogResourceGroupDto.class,
              "catalog-commodities.schema.json#/$defs/resourceGroup"),
          Map.entry(
              ExchangeCatalogResourceTypeDto.class,
              "catalog-commodities.schema.json#/$defs/resourceType"),
          Map.entry(
              ExchangeCatalogCargoContainerDto.class,
              "catalog-commodities.schema.json#/$defs/cargoContainer"),
          Map.entry(
              ExchangeCatalogContractDto.class, "catalog-contracts.schema.json#/$defs/member"),
          Map.entry(
              ExchangeCatalogContractPublicDto.class,
              "catalog-contracts.schema.json#/$defs/public"),
          Map.entry(
              ExchangeCatalogContractReleaseDto.class,
              "catalog-contracts.schema.json#/$defs/release"),
          Map.entry(
              ExchangeCatalogContractCooldownsDto.class,
              "catalog-contracts.schema.json#/$defs/cooldowns"),
          Map.entry(
              ExchangeCatalogContractFlagDto.class, "catalog-contracts.schema.json#/$defs/flag"),
          Map.entry(
              ExchangeCatalogContractCountDto.class, "catalog-contracts.schema.json#/$defs/count"),
          Map.entry(
              ExchangeCatalogContractRulesDto.class, "catalog-contracts.schema.json#/$defs/rules"),
          Map.entry(
              ExchangeCatalogContractOfferDto.class, "catalog-contracts.schema.json#/$defs/offer"),
          Map.entry(
              ExchangeCatalogContractPlaceDto.class, "catalog-contracts.schema.json#/$defs/place"),
          Map.entry(
              ExchangeCatalogContractBlueprintRewardDto.class,
              "catalog-contracts.schema.json#/$defs/blueprintReward"),
          Map.entry(
              ExchangeCatalogContractReputationGainDto.class,
              "catalog-contracts.schema.json#/$defs/reputationGain"),
          Map.entry(
              ExchangeCatalogContractStandingRequirementDto.class,
              "catalog-contracts.schema.json#/$defs/standingRequirement"),
          Map.entry(
              ExchangeCatalogContractFixedRewardDto.class,
              "catalog-contracts.schema.json#/$defs/fixedReward"),
          Map.entry(
              ExchangeCatalogContractScenarioDto.class,
              "catalog-contract-scenarios.schema.json#/$defs/member"),
          Map.entry(
              ExchangeCatalogContractScenarioPublicDto.class,
              "catalog-contract-scenarios.schema.json#/$defs/public"),
          Map.entry(
              ExchangeCatalogContractScenarioTierDto.class,
              "catalog-contract-scenarios.schema.json#/$defs/tier"),
          Map.entry(
              ExchangeCatalogPoolLinkDto.class,
              "catalog-contract-scenarios.schema.json#/$defs/poolLink"),
          Map.entry(ExchangeCatalogFactionDto.class, "catalog-factions.schema.json#/$defs/member"),
          Map.entry(
              ExchangeCatalogFactionStandingRuleDto.class,
              "catalog-factions.schema.json#/$defs/standingRule"),
          Map.entry(
              ExchangeCatalogFactionLinkDto.class,
              "catalog-factions.schema.json#/$defs/factionLink"),
          Map.entry(
              ExchangeCatalogFactionScopeDto.class, "catalog-factions.schema.json#/$defs/scope"),
          Map.entry(
              ExchangeCatalogFactionStandingDto.class,
              "catalog-factions.schema.json#/$defs/standing"),
          Map.entry(
              ExchangeCatalogContractOfferPublicDto.class,
              "catalog-contracts.schema.json#/$defs/publicOffer"),
          Map.entry(
              ExchangeCatalogContractPlacePublicDto.class,
              "catalog-contracts.schema.json#/$defs/publicPlace"),
          Map.entry(
              ExchangeCatalogContractLocationQueryDto.class,
              "catalog-contracts.schema.json#/$defs/locationQuery"),
          Map.entry(
              ExchangeCatalogContractLocationPrerequisiteDto.class,
              "catalog-contracts.schema.json#/$defs/locationPrerequisite"),
          Map.entry(
              ExchangeCatalogFactionPublicDto.class, "catalog-factions.schema.json#/$defs/public"),
          Map.entry(
              ExchangeCatalogFactionScopePublicDto.class,
              "catalog-factions.schema.json#/$defs/publicScope"),
          Map.entry(
              ExchangeCatalogFactionStandingPublicDto.class,
              "catalog-factions.schema.json#/$defs/publicStanding"),
          Map.entry(
              ExchangeCatalogFactionPerkListDto.class,
              "catalog-factions.schema.json#/$defs/perkList"),
          Map.entry(
              ExchangeCatalogFactionPerkListPublicDto.class,
              "catalog-factions.schema.json#/$defs/publicPerkList"),
          Map.entry(
              ExchangeCatalogFactionPerkDto.class, "catalog-factions.schema.json#/$defs/perk"),
          Map.entry(
              ExchangeCatalogFactionPerkPublicDto.class,
              "catalog-factions.schema.json#/$defs/publicPerk"),
          Map.entry(
              ExchangeCatalogGameFactionDto.class,
              "catalog-factions.schema.json#/$defs/gameFaction"),
          Map.entry(
              ExchangeCatalogGameFactionPublicDto.class,
              "catalog-factions.schema.json#/$defs/publicGameFaction"),
          Map.entry(
              ExchangeCatalogGameFactionFriendlyFireDto.class,
              "catalog-factions.schema.json#/$defs/friendlyFire"),
          Map.entry(ExchangeCatalogShipDto.class, "catalog-ships.schema.json#/$defs/member"),
          Map.entry(ExchangeCatalogShipPublicDto.class, "catalog-ships.schema.json#/$defs/public"),
          Map.entry(ExchangeCatalogShipPaintDto.class, "catalog-ships.schema.json#/$defs/paint"),
          Map.entry(
              ExchangeCatalogShipLoadoutDto.class, "catalog-loadouts.schema.json#/$defs/member"),
          Map.entry(
              ExchangeCatalogShipLoadoutPublicDto.class,
              "catalog-loadouts.schema.json#/$defs/public"),
          Map.entry(
              ExchangeCatalogStarmapObjectDto.class, "catalog-starmap.schema.json#/$defs/member"),
          Map.entry(
              ExchangeCatalogStarmapObjectPublicDto.class,
              "catalog-starmap.schema.json#/$defs/public"),
          Map.entry(ExchangeCatalogShopDto.class, "catalog-shops.schema.json#/$defs/member"),
          Map.entry(ExchangeCatalogShopItemDto.class, "catalog-shops.schema.json#/$defs/item"),
          Map.entry(
              ExchangeCatalogCorrectionDto.class, "catalog-correction.schema.json#/$defs/member"),
          Map.entry(
              ExchangeCatalogCorrectionPublicDto.class,
              "catalog-correction.schema.json#/$defs/public"));

  /** Records of the exchange DTO packages that never reach a client, each with the reason. */
  private static final Map<Class<?>, String> UNPUBLISHED =
      Map.of(
          ExchangeRevocationRow.class,
          "a row of the revocation mirror the backend writes to Redis for the gateway",
          ExchangeLoadoutNotesChange.class,
          "the change set the gateway stages for the member's confirmation");

  @Test
  void everyPublishedLeafPropertyIsListed() throws IOException {
    assertThat(difference(publishedLeaves(), classes().keySet()))
        .as("published properties without a class in " + CLASSES)
        .isEmpty();
  }

  @Test
  void everyListedPropertyIsPublished() throws IOException {
    assertThat(difference(classes().keySet(), publishedLeaves()))
        .as("listed properties no published document declares")
        .isEmpty();
  }

  @Test
  void everyListedClassIsGreen() throws IOException {
    assertThat(ExchangeFieldRatchet.refused(classes()))
        .as("game texts and game media never reach a third party")
        .isEmpty();
  }

  @Test
  void exactlyTheCatalogueLeavesNameTheirOrigin() throws IOException {
    Map<String, Origin> origins = origins();
    Set<String> catalogue =
        publishedLeaves().stream()
            .filter(ExchangeFieldRatchetTest::catalogueLeaf)
            .collect(Collectors.toCollection(TreeSet::new));
    assertThat(difference(catalogue, origins.keySet()))
        .as("catalogue leaves without an origin in " + CLASSES)
        .isEmpty();
    assertThat(difference(origins.keySet(), catalogue))
        .as("origins listed for leaves outside the catalogue")
        .isEmpty();
  }

  @Test
  void everyPublicCatalogueVariantIsAStrictSubsetOfItsMemberVariant() throws IOException {
    Map<String, JsonNode> documents = published();
    List<String> variants =
        documents.entrySet().stream()
            .filter(entry -> entry.getKey().startsWith("catalog-"))
            .filter(entry -> !ENTRY.equals(entry.getKey()))
            .filter(entry -> entry.getValue().at("/$defs/public").isObject())
            .map(Map.Entry::getKey)
            .toList();
    assertThat(variants)
        .contains(
            "catalog-row.schema.json",
            "catalog-correction.schema.json",
            "catalog-manufacturers.schema.json",
            "catalog-items.schema.json",
            "catalog-blueprints.schema.json",
            "catalog-blueprint-pools.schema.json",
            "catalog-commodities.schema.json",
            "catalog-contracts.schema.json",
            "catalog-contract-scenarios.schema.json",
            "catalog-factions.schema.json",
            "catalog-ships.schema.json",
            "catalog-loadouts.schema.json",
            "catalog-starmap.schema.json");
    for (String file : variants) {
      Set<String> member = ExchangeFieldRatchet.propertyTree(documents, file + "#/$defs/member");
      Set<String> pub = ExchangeFieldRatchet.propertyTree(documents, file + "#/$defs/public");
      assertThat(member).as(file).containsAll(pub);
      assertThat(member)
          .as(file + " member variant adds properties")
          .hasSizeGreaterThan(pub.size());
    }
  }

  @Test
  void theShopsHaveNoPublicVariant() throws IOException {
    Map<String, JsonNode> documents = published();
    JsonNode shops = documents.get("catalog-shops.schema.json");
    JsonNode page = documents.get("catalog-page.schema.json");
    assertThat(shops.at("/$defs/member").isObject()).isTrue();
    assertThat(shops.at("/$defs/public").isMissingNode())
        .as("REQ-CATX-027: shops are member-only")
        .isTrue();
    assertThat(page.at("/$defs/shopsPage").isObject()).isTrue();
    assertThat(page.at("/$defs/shopsPublicPage").isMissingNode())
        .as("REQ-CATX-027: no public shops page")
        .isTrue();
  }

  @Test
  void thePublicEntryPointDeclaresNothingTheMemberEntryPointDoesNotAndNarrowsItsValues()
      throws IOException {
    Map<String, JsonNode> documents = published();
    Set<String> member = ExchangeFieldRatchet.propertyTree(documents, ENTRY + "#/$defs/member");
    Set<String> pub = ExchangeFieldRatchet.propertyTree(documents, ENTRY + "#/$defs/public");
    assertThat(member).containsAll(pub);
    JsonNode narrowing = documents.get(ENTRY).at("/$defs/public/allOf/1/properties");
    assertThat(narrowing.at("/pages/items/pattern").asString()).startsWith("^/catalog/v1/public/");
    assertThat(narrowing.at("/attribution/items/properties/source/const").asString())
        .isEqualTo("P4K");
    assertThat(narrowing.at("/attribution/maxItems").asInt()).isEqualTo(1);
    assertThat(
            documents
                .get(ENTRY)
                .at("/$defs/member/allOf/1/properties/pages/items/pattern")
                .asString())
        .startsWith("^/exchange/v1/catalog/");
  }

  @Test
  void everyVariantOfTheEntryPointAndThePagesPinsItsVariant() throws IOException {
    Map<String, JsonNode> documents = published();
    Map<String, String> pinned = new TreeMap<>();
    for (String file : List.of(ENTRY, "catalog-page.schema.json")) {
      for (Map.Entry<String, JsonNode> definition :
          documents.get(file).path("$defs").properties()) {
        pinned.put(
            file + "#/$defs/" + definition.getKey(),
            definition.getValue().at("/allOf/1/properties/variant/const").asString(""));
      }
    }
    assertThat(pinned)
        .containsOnly(
            Map.entry(ENTRY + "#/$defs/member", "MEMBER"),
            Map.entry(ENTRY + "#/$defs/public", "PUBLIC"),
            Map.entry("catalog-page.schema.json#/$defs/manufacturersPage", "MEMBER"),
            Map.entry("catalog-page.schema.json#/$defs/manufacturersPublicPage", "PUBLIC"),
            Map.entry("catalog-page.schema.json#/$defs/itemsPage", "MEMBER"),
            Map.entry("catalog-page.schema.json#/$defs/itemsPublicPage", "PUBLIC"),
            Map.entry("catalog-page.schema.json#/$defs/blueprintsPage", "MEMBER"),
            Map.entry("catalog-page.schema.json#/$defs/blueprintsPublicPage", "PUBLIC"),
            Map.entry("catalog-page.schema.json#/$defs/commoditiesPage", "MEMBER"),
            Map.entry("catalog-page.schema.json#/$defs/commoditiesPublicPage", "PUBLIC"),
            Map.entry("catalog-page.schema.json#/$defs/blueprintPoolsPage", "MEMBER"),
            Map.entry("catalog-page.schema.json#/$defs/blueprintPoolsPublicPage", "PUBLIC"),
            Map.entry("catalog-page.schema.json#/$defs/contractsPage", "MEMBER"),
            Map.entry("catalog-page.schema.json#/$defs/contractsPublicPage", "PUBLIC"),
            Map.entry("catalog-page.schema.json#/$defs/contractScenariosPage", "MEMBER"),
            Map.entry("catalog-page.schema.json#/$defs/contractScenariosPublicPage", "PUBLIC"),
            Map.entry("catalog-page.schema.json#/$defs/factionsPage", "MEMBER"),
            Map.entry("catalog-page.schema.json#/$defs/factionsPublicPage", "PUBLIC"),
            Map.entry("catalog-page.schema.json#/$defs/shipsPage", "MEMBER"),
            Map.entry("catalog-page.schema.json#/$defs/shipsPublicPage", "PUBLIC"),
            Map.entry("catalog-page.schema.json#/$defs/loadoutsPage", "MEMBER"),
            Map.entry("catalog-page.schema.json#/$defs/loadoutsPublicPage", "PUBLIC"),
            Map.entry("catalog-page.schema.json#/$defs/shopsPage", "MEMBER"),
            Map.entry("catalog-page.schema.json#/$defs/starmapPage", "MEMBER"),
            Map.entry("catalog-page.schema.json#/$defs/starmapPublicPage", "PUBLIC"));
  }

  @Test
  void aPublicRowMarksItsCorrectionsWithoutReasonEvidenceSourceOrBuild() throws IOException {
    Map<String, JsonNode> documents = published();
    for (String file :
        List.of(
            "catalog-row.schema.json",
            "catalog-manufacturers.schema.json",
            "catalog-items.schema.json",
            "catalog-blueprints.schema.json",
            "catalog-blueprint-pools.schema.json",
            "catalog-commodities.schema.json",
            "catalog-contracts.schema.json",
            "catalog-contract-scenarios.schema.json",
            "catalog-factions.schema.json",
            "catalog-ships.schema.json",
            "catalog-loadouts.schema.json",
            "catalog-starmap.schema.json")) {
      Set<String> member = ExchangeFieldRatchet.propertyTree(documents, file + "#/$defs/member");
      Set<String> pub = ExchangeFieldRatchet.propertyTree(documents, file + "#/$defs/public");
      assertThat(pub)
          .as(file)
          .contains("corrections.[].pointer", "corrections.[].raw", "corrections.[].state");
      assertThat(pub).as(file).noneMatch(path -> MEMBER_ONLY_MARKER.matcher(path).lookingAt());
      assertThat(member)
          .as(file)
          .contains(
              "corrections.[].reason.de",
              "corrections.[].reason.en",
              "corrections.[].evidence",
              "corrections.[].source",
              "corrections.[].confirmedBuild.changeNumber");
    }
  }

  @Test
  void noPublicCatalogueLeafIsMemberOnlyOrEncrypted() throws IOException {
    Map<String, FieldClass> classes = classes();
    Map<String, Origin> origins = origins();
    Set<String> publicLeaves =
        classes.keySet().stream()
            .filter(ExchangeFieldRatchetTest::catalogueLeaf)
            .filter(leaf -> leaf.contains("#/$defs/public/"))
            .collect(Collectors.toCollection(TreeSet::new));
    assertThat(publicLeaves).isNotEmpty();
    assertThat(publicLeaves)
        .allSatisfy(leaf -> {
          assertThat(MEMBER_ONLY).as(leaf).doesNotContain(classes.get(leaf));
          assertThat(origins.get(leaf)).as(leaf).isNotEqualTo(Origin.ENCRYPTED);
        });
  }

  @Test
  void everyDtoFieldIsDeclaredInItsSchema() throws IOException {
    Map<String, JsonNode> documents = published();
    Set<String> undeclared = new TreeSet<>();
    Set<Class<?>> reached = new HashSet<>();
    PUBLISHED.forEach(entry ->
        undeclared.addAll(
            ExchangeFieldRatchet.undeclaredFields(
                documents, entry.getKey(), entry.getValue(), reached)));
    assertThat(undeclared).as("DTO fields their v1 schema does not declare").isEmpty();
  }

  @Test
  void everyExchangeDtoIsPublishedOrNamedInternal() throws IOException {
    Map<String, JsonNode> documents = published();
    Set<Class<?>> reached = new HashSet<>();
    PUBLISHED.forEach(entry ->
        ExchangeFieldRatchet.undeclaredFields(
            documents, entry.getKey(), entry.getValue(), reached));
    Set<String> unreached =
        exchangeDtoRecords().stream()
            .filter(type -> !reached.contains(type))
            .filter(type -> !UNPUBLISHED.containsKey(type))
            .map(Class::getName)
            .collect(Collectors.toCollection(TreeSet::new));
    assertThat(unreached)
        .as("exchange DTO records no published schema covers and no reason names")
        .isEmpty();
  }

  @Test
  void theOpenApiDocumentRefersOnlyToPublishedSchemas() throws IOException {
    Set<String> files = published().keySet();
    Set<String> refs = new TreeSet<>();
    collectRefs(MAPPER.readTree(Files.readString(OPENAPI, StandardCharsets.UTF_8)), refs);
    assertThat(refs).isNotEmpty();
    assertThat(refs)
        .allSatisfy(ref ->
            assertThat(ref.startsWith("#/") || files.contains(schemaFile(ref))).as(ref).isTrue());
  }

  @Test
  void aDtoFieldMissingFromItsSchemaFailsAtAnyDepth() {
    Map<String, JsonNode> documents =
        Map.of(
            "planted.schema.json",
            MAPPER.readTree(
                """
                {"type": "object",
                 "properties": {
                   "id": {"type": "string"},
                   "children": {"type": "array", "items": {"$ref": "#/$defs/child"}},
                   "extensions": {"type": "object", "additionalProperties": {"type": "object"}}},
                 "$defs": {"child": {"type": "object", "properties": {"name": {"type": "string"}}}}}
                """));

    Set<String> undeclared =
        ExchangeFieldRatchet.undeclaredFields(
            documents, PlantedDto.class, "planted.schema.json", new HashSet<>());

    assertThat(undeclared).containsExactly("PlantedChild.description", "PlantedDto.lore");
  }

  @Test
  void aNewPropertyIsAnUnlistedLeafAndContainersAreNotListed() {
    Map<String, JsonNode> documents =
        Map.of(
            "planted.schema.json",
            MAPPER.readTree(
                """
                {"type": "object",
                 "properties": {
                   "id": {"type": "string"},
                   "children": {"type": "array", "items": {"$ref": "#/$defs/child"}}},
                 "$defs": {"child": {"type": "object", "properties": {"lore": {"type": "string"}}}}}
                """));

    assertThat(
            difference(
                ExchangeFieldRatchet.leaves(documents),
                Set.of("planted.schema.json#/properties/id")))
        .containsExactly("planted.schema.json#/$defs/child/properties/lore");
  }

  @Test
  void aYellowOrRedClassIsRefused() {
    assertThat(
            ExchangeFieldRatchet.refused(
                Map.of(
                    "a#/properties/id", FieldClass.IDENTIFIER,
                    "a#/properties/description", FieldClass.GAME_TEXT,
                    "a#/properties/image", FieldClass.GAME_MEDIA)))
        .containsExactly("a#/properties/description", "a#/properties/image");
  }

  /**
   * A planted DTO: {@code lore} is undeclared, {@code extensions} a declared free-form map.
   *
   * @param id declared
   * @param lore undeclared
   * @param children declared, each with an undeclared field
   * @param extensions declared free-form
   */
  record PlantedDto(
      String id, String lore, List<PlantedChild> children, Map<String, Object> extensions) {}

  /**
   * A planted nested DTO.
   *
   * @param name declared
   * @param description undeclared
   */
  record PlantedChild(String name, String description) {}

  /**
   * Lists the leaf properties of the v1 schemas and the inline ones of the OpenAPI document.
   *
   * @return the property names
   * @throws IOException if a document cannot be read
   */
  private static @NotNull Set<String> publishedLeaves() throws IOException {
    Map<String, JsonNode> schemas = published();
    Set<String> leaves = new TreeSet<>(ExchangeFieldRatchet.leaves(schemas));
    leaves.addAll(
        ExchangeFieldRatchet.openApiLeaves(
            schemas,
            OPENAPI.getFileName().toString(),
            MAPPER.readTree(Files.readString(OPENAPI, StandardCharsets.UTF_8))));
    return leaves;
  }

  /**
   * Reads the published v1 schemas.
   *
   * @return the schemas by file name
   * @throws IOException if a schema cannot be read
   */
  private static @NotNull Map<String, JsonNode> published() throws IOException {
    Map<String, JsonNode> documents = new TreeMap<>();
    try (Stream<Path> files = Files.list(SCHEMAS)) {
      for (Path file : files.filter(p -> p.toString().endsWith(".schema.json")).toList()) {
        documents.put(
            file.getFileName().toString(),
            MAPPER.readTree(Files.readString(file, StandardCharsets.UTF_8)));
      }
    }
    return documents;
  }

  /**
   * Reads the listed classes.
   *
   * @return the class of every listed property
   * @throws IOException if the list cannot be read
   */
  private static @NotNull Map<String, FieldClass> classes() throws IOException {
    Map<String, FieldClass> classes = new TreeMap<>();
    for (String[] parts : listed()) {
      assertThat(classes.put(parts[0], FieldClass.valueOf(parts[1])))
          .as("listed once: " + parts[0])
          .isNull();
    }
    return classes;
  }

  /**
   * Reads the listed origins, the optional third token of a line.
   *
   * @return the origin of every property listed with one
   * @throws IOException if the list cannot be read
   */
  private static @NotNull Map<String, Origin> origins() throws IOException {
    Map<String, Origin> origins = new TreeMap<>();
    for (String[] parts : listed()) {
      assertThat(parts.length).as(parts[0]).isBetween(2, 3);
      if (parts.length == 3) {
        origins.put(parts[0], Origin.valueOf(parts[2]));
      }
    }
    return origins;
  }

  /**
   * Reads the non-blank lines of the class list, split into their tokens.
   *
   * @return the tokens of every line
   * @throws IOException if the list cannot be read
   */
  private static @NotNull List<String[]> listed() throws IOException {
    try (InputStream in = ExchangeFieldRatchetTest.class.getResourceAsStream(CLASSES)) {
      assertThat(in).as(CLASSES).isNotNull();
      return new String(in.readAllBytes(), StandardCharsets.UTF_8)
          .lines()
          .filter(line -> !line.isBlank())
          .map(line -> line.trim().split(" "))
          .toList();
    }
  }

  /**
   * Tells whether a leaf belongs to a catalogue document, which lists an origin for it.
   *
   * @param leaf the leaf's name
   * @return {@code true} for a leaf of a {@code catalog-*} or the attribution schema
   */
  private static boolean catalogueLeaf(@NotNull String leaf) {
    return leaf.startsWith("catalog-") || leaf.startsWith("attribution.schema.json#");
  }

  /**
   * Lists every record of the backend's exchange DTO packages.
   *
   * @return the records
   */
  private static @NotNull Set<Class<?>> exchangeDtoRecords() {
    Set<Class<?>> out = new HashSet<>();
    for (JavaClass type :
        new ClassFileImporter()
            .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
            .importPackages("de.greluc.krt.profit.basetool.backend.exchange")) {
      if (type.isTopLevelClass() && type.getPackageName().contains(".dto")) {
        out.addAll(ExchangeFieldRatchet.records(type.reflect()));
      }
    }
    return out;
  }

  /**
   * Collects every {@code $ref} of a document.
   *
   * @param node the node
   * @param out the collected references
   */
  private static void collectRefs(@NotNull JsonNode node, @NotNull Set<String> out) {
    if (node.isObject()) {
      for (Map.Entry<String, JsonNode> field : node.properties()) {
        if ("$ref".equals(field.getKey()) && field.getValue().isString()) {
          out.add(field.getValue().stringValue());
        } else {
          collectRefs(field.getValue(), out);
        }
      }
    } else if (node.isArray()) {
      node.forEach(child -> collectRefs(child, out));
    }
  }

  /**
   * Returns the schema file a published {@code $ref} names.
   *
   * @param ref the reference
   * @return the file name below the schema base
   */
  private static @NotNull String schemaFile(@NotNull String ref) {
    String file = ref.replace(ExchangeFieldRatchet.BASE, "");
    int hash = file.indexOf('#');
    return hash < 0 ? file : file.substring(0, hash);
  }

  /**
   * Returns the elements of one set missing from another.
   *
   * @param left the set
   * @param right the elements to remove
   * @return the remaining elements, sorted
   */
  private static @NotNull Set<String> difference(
      @NotNull Set<String> left, @NotNull Set<String> right) {
    Set<String> out = new TreeSet<>(left);
    out.removeAll(right);
    return out;
  }
}

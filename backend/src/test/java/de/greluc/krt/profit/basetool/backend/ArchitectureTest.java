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

package de.greluc.krt.profit.basetool.backend;

import static com.tngtech.archunit.base.DescribedPredicate.not;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.fields;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.methods;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noFields;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noMethods;
import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;
import static org.assertj.core.api.Assertions.assertThat;

import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.Dependency;
import com.tngtech.archunit.core.domain.JavaAnnotation;
import com.tngtech.archunit.core.domain.JavaCall;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.domain.JavaField;
import com.tngtech.archunit.core.domain.JavaMethod;
import com.tngtech.archunit.core.domain.JavaMethodCall;
import com.tngtech.archunit.core.domain.JavaModifier;
import com.tngtech.archunit.core.domain.JavaParameterizedType;
import com.tngtech.archunit.core.domain.JavaType;
import com.tngtech.archunit.core.domain.properties.HasAnnotations;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.CompositeArchRule;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import com.tngtech.archunit.library.dependencies.SliceAssignment;
import com.tngtech.archunit.library.dependencies.SliceIdentifier;
import de.greluc.krt.profit.basetool.backend.architecture.ModuleSubjects;
import de.greluc.krt.profit.basetool.backend.audit.api.AuditRecorder;
import de.greluc.krt.profit.basetool.backend.audit.api.AuditService;
import de.greluc.krt.profit.basetool.backend.audit.internal.AuditRetentionProperties;
import de.greluc.krt.profit.basetool.backend.bank.internal.BankAuditService;
import de.greluc.krt.profit.basetool.backend.bank.internal.BankHolderPostingRepository;
import de.greluc.krt.profit.basetool.backend.bank.internal.BankPostingRepository;
import de.greluc.krt.profit.basetool.backend.bank.internal.BankTransactionRepository;
import de.greluc.krt.profit.basetool.backend.bank.internal.OrgUnitBankAccessService;
import de.greluc.krt.profit.basetool.backend.bank.internal.OrgUnitBankAccountDetailDto;
import de.greluc.krt.profit.basetool.backend.bank.internal.OrgUnitBankAccountSettingsDto;
import de.greluc.krt.profit.basetool.backend.bank.internal.OrgUnitBankApprovalLimitService;
import de.greluc.krt.profit.basetool.backend.bank.internal.OrgUnitBankBalanceDto;
import de.greluc.krt.profit.basetool.backend.bank.internal.OrgUnitBankRecipientDirectory;
import de.greluc.krt.profit.basetool.backend.bank.internal.OrgUnitBankRequestService;
import de.greluc.krt.profit.basetool.backend.bank.internal.OrgUnitBankResponsibilityService;
import de.greluc.krt.profit.basetool.backend.bank.internal.OrgUnitBankSettingsService;
import de.greluc.krt.profit.basetool.backend.bank.internal.OrgUnitBankViewUserDto;
import de.greluc.krt.profit.basetool.backend.bank.internal.OrgUnitBankVisibilityService;
import de.greluc.krt.profit.basetool.backend.bank.internal.OrgUnitBankVisibleAccountDto;
import de.greluc.krt.profit.basetool.backend.bank.internal.OrgUnitBankVisibleAccountsQuery;
import de.greluc.krt.profit.basetool.backend.bank.web.OrgUnitBankController;
import de.greluc.krt.profit.basetool.backend.blueprint.internal.PersonalBlueprintOverviewService;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintIngredientKind;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueItemReader;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CommodityMiningData;
import de.greluc.krt.profit.basetool.backend.catalogue.api.FrequencyTypeDto;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemKind;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ItemCatalogueMetadata;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ItemOrderRecipeFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.JobTypeArchetype;
import de.greluc.krt.profit.basetool.backend.catalogue.api.JobTypeDto;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LocationDto;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LocationReferenceDto;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ManufacturerDto;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ManufacturerRefDto;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialCategoryDto;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialDto;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialReferenceDto;
import de.greluc.krt.profit.basetool.backend.catalogue.api.QualityTierSelection;
import de.greluc.krt.profit.basetool.backend.catalogue.api.QuantityType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.QuantityTypeRounding;
import de.greluc.krt.profit.basetool.backend.catalogue.api.RecipeGroupSelection;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipCatalogueFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.GameItemManufacturerPrecedence;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.GameItemNamePrecedence;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.ItemIdentityCompatibility;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.ItemReconciliationIndex;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.P4kDisplayName;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.P4kManufacturerRecordPath;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.ScWikiClient;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.ScWikiItemPasses;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.ScWikiProperties;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.StalePriceSweep;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.UexClient;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.UexIdentityCensus;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.UexValues;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kGuids;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kText;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.scwiki.ScWikiDimensionDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.scwiki.ScWikiItemDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.scwiki.ScWikiItemManufacturerDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.scwiki.ScWikiRow;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.scwiki.ScWikiUexPriceEvidenceDto;
import de.greluc.krt.profit.basetool.backend.exchange.api.ActingMemberAuthorities;
import de.greluc.krt.profit.basetool.backend.exchange.api.IngestGatewayProperties;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ActingMemberFilter;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ChangeSource;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ChangeSourceProperties;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ConnectedAppsProperties;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeChangeRetentionProperties;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeClientDirectory;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeConnectionRetentionProperties;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeGate;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeMirrorProperties;
import de.greluc.krt.profit.basetool.backend.exchange.internal.KnownExchangeClients;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipDto;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipOrigin;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipOriginDto;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipPledgeDto;
import de.greluc.krt.profit.basetool.backend.hangar.internal.HangarAccessPolicy;
import de.greluc.krt.profit.basetool.backend.hangar.internal.HangarFittedResetService;
import de.greluc.krt.profit.basetool.backend.hangar.internal.HangarService;
import de.greluc.krt.profit.basetool.backend.hangar.internal.HangarShipOrgUnitService;
import de.greluc.krt.profit.basetool.backend.hangar.internal.HangarUnitOverviewService;
import de.greluc.krt.profit.basetool.backend.identity.api.PayoutPreference;
import de.greluc.krt.profit.basetool.backend.identity.api.RejectedRegistrationRetentionProperties;
import de.greluc.krt.profit.basetool.backend.identity.api.TermsConsentCheck;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.identity.api.UserDto;
import de.greluc.krt.profit.basetool.backend.identity.api.UserDtoRedaction;
import de.greluc.krt.profit.basetool.backend.identity.api.UserReferenceDto;
import de.greluc.krt.profit.basetool.backend.identity.web.DiscordAccountExistenceController;
import de.greluc.krt.profit.basetool.backend.identity.web.TermsDocumentController;
import de.greluc.krt.profit.basetool.backend.inventory.api.DonationAllocationDto;
import de.greluc.krt.profit.basetool.backend.inventory.api.InventoryGameItemReferenceDto;
import de.greluc.krt.profit.basetool.backend.inventory.api.InventoryItemDto;
import de.greluc.krt.profit.basetool.backend.inventory.api.InventoryProperties;
import de.greluc.krt.profit.basetool.backend.inventory.api.JobOrderAllocationDto;
import de.greluc.krt.profit.basetool.backend.inventory.api.LegacyJournalQuantityReference;
import de.greluc.krt.profit.basetool.backend.inventory.api.MaterialCollectionEntryDto;
import de.greluc.krt.profit.basetool.backend.inventory.api.MaterialHandoverFact;
import de.greluc.krt.profit.basetool.backend.inventory.api.MissionAllocationDto;
import de.greluc.krt.profit.basetool.backend.inventory.api.StockQuantityComposition;
import de.greluc.krt.profit.basetool.backend.inventory.api.StockQuantityEvidence;
import de.greluc.krt.profit.basetool.backend.inventory.api.StockQuantityFragment;
import de.greluc.krt.profit.basetool.backend.inventory.api.StockQuantityFragments;
import de.greluc.krt.profit.basetool.backend.inventory.api.StockViewerAccess;
import de.greluc.krt.profit.basetool.backend.inventory.internal.InventoryAggregationService;
import de.greluc.krt.profit.basetool.backend.inventory.internal.InventoryAllocations;
import de.greluc.krt.profit.basetool.backend.inventory.internal.InventoryAuditLabels;
import de.greluc.krt.profit.basetool.backend.inventory.internal.InventoryCheckoutService;
import de.greluc.krt.profit.basetool.backend.inventory.internal.InventoryItemService;
import de.greluc.krt.profit.basetool.backend.inventory.internal.InventoryQuantityComposition;
import de.greluc.krt.profit.basetool.backend.inventory.internal.InventoryStockMergeNotes;
import de.greluc.krt.profit.basetool.backend.joborder.api.CreateJobOrderItemLineDto;
import de.greluc.krt.profit.basetool.backend.joborder.api.CreateJobOrderItemMaterialDto;
import de.greluc.krt.profit.basetool.backend.joborder.api.JobOrderAuditLabel;
import de.greluc.krt.profit.basetool.backend.joborder.api.JobOrderBankEffects;
import de.greluc.krt.profit.basetool.backend.joborder.api.JobOrderBankPort;
import de.greluc.krt.profit.basetool.backend.joborder.api.JobOrderBankSelection;
import de.greluc.krt.profit.basetool.backend.joborder.api.JobOrderItemPlan;
import de.greluc.krt.profit.basetool.backend.joborder.api.JobOrderStatus;
import de.greluc.krt.profit.basetool.backend.joborder.api.JobOrderType;
import de.greluc.krt.profit.basetool.backend.joborder.internal.ItemHandoverRequirement;
import de.greluc.krt.profit.basetool.backend.joborder.internal.JobOrderCreation;
import de.greluc.krt.profit.basetool.backend.joborder.internal.JobOrderFulfillmentContext;
import de.greluc.krt.profit.basetool.backend.joborder.internal.JobOrderItemStockEntryDto;
import de.greluc.krt.profit.basetool.backend.joborder.internal.JobOrderItemStockGroupDto;
import de.greluc.krt.profit.basetool.backend.joborder.internal.JobOrderMoneyBankAccountQueries;
import de.greluc.krt.profit.basetool.backend.joborder.internal.JobOrderMoneyBankAccounts;
import de.greluc.krt.profit.basetool.backend.joborder.internal.JobOrderMoneyBankPreview;
import de.greluc.krt.profit.basetool.backend.joborder.internal.JobOrderQueryService;
import de.greluc.krt.profit.basetool.backend.joborder.internal.JobOrderRecipeSelection;
import de.greluc.krt.profit.basetool.backend.joborder.internal.JobOrderService;
import de.greluc.krt.profit.basetool.backend.joborder.internal.JobOrderStockErrors;
import de.greluc.krt.profit.basetool.backend.joborder.internal.MaterialClaimService;
import de.greluc.krt.profit.basetool.backend.joborder.internal.MaterialHandoverCalculation;
import de.greluc.krt.profit.basetool.backend.joborder.internal.MaterialHandoverRequirement;
import de.greluc.krt.profit.basetool.backend.joborder.internal.MaterialQuantityArithmetic;
import de.greluc.krt.profit.basetool.backend.joborder.internal.ReplaceJobOrderBankAttemptDto;
import de.greluc.krt.profit.basetool.backend.kernel.AppProblemProperties;
import de.greluc.krt.profit.basetool.backend.kernel.GameMedia;
import de.greluc.krt.profit.basetool.backend.kernel.GameText;
import de.greluc.krt.profit.basetool.backend.kernel.LikePatterns;
import de.greluc.krt.profit.basetool.backend.kernel.OrgUnitKind;
import de.greluc.krt.profit.basetool.backend.kernel.Permissions;
import de.greluc.krt.profit.basetool.backend.kernel.ProblemResponseFactory;
import de.greluc.krt.profit.basetool.backend.kernel.Quality;
import de.greluc.krt.profit.basetool.backend.kernel.RequestMemo;
import de.greluc.krt.profit.basetool.backend.kernel.RequestSets;
import de.greluc.krt.profit.basetool.backend.kernel.Roles;
import de.greluc.krt.profit.basetool.backend.kernel.ScuAmounts;
import de.greluc.krt.profit.basetool.backend.kernel.SquadronReferenceDto;
import de.greluc.krt.profit.basetool.backend.kernel.StringNormalization;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncTopic;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncTopicClass;
import de.greluc.krt.profit.basetool.backend.livesync.internal.LiveSyncFanoutProperties;
import de.greluc.krt.profit.basetool.backend.materialexchange.internal.MaterialExchangeQueryParams;
import de.greluc.krt.profit.basetool.backend.mission.api.Mission;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionCrewDto;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionDto;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionFinanceEntryDto;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionFrequencyDto;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionObjectiveDto;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionObjectiveKind;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionOperationReferenceDto;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionParticipantDto;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionRepository;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionShipDto;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionStepDto;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionUnitDto;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionViewerAccess;
import de.greluc.krt.profit.basetool.backend.mission.internal.CreateMissionRequest;
import de.greluc.krt.profit.basetool.backend.mission.internal.CreateSubMissionRequest;
import de.greluc.krt.profit.basetool.backend.mission.internal.MissionParticipantService;
import de.greluc.krt.profit.basetool.backend.mission.internal.MissionPeerRedactor;
import de.greluc.krt.profit.basetool.backend.mission.internal.MissionSectionVersions;
import de.greluc.krt.profit.basetool.backend.mission.internal.MissionService;
import de.greluc.krt.profit.basetool.backend.notification.api.NotificationParamsCodec;
import de.greluc.krt.profit.basetool.backend.notification.api.events.NotificationEvent;
import de.greluc.krt.profit.basetool.backend.notification.internal.NotificationFanoutProperties;
import de.greluc.krt.profit.basetool.backend.notification.internal.NotificationRetentionProperties;
import de.greluc.krt.profit.basetool.backend.operation.internal.OperationService;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgRoleManagementSecurityService;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnit;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnitCascadeService;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnitLabels;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnitMembershipMapper;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnitReferenceDto;
import de.greluc.krt.profit.basetool.backend.orgunit.api.StaffelMembershipResolver;
import de.greluc.krt.profit.basetool.backend.platform.api.ActingMemberHeader;
import de.greluc.krt.profit.basetool.backend.platform.api.ApiClientMetricsProperties;
import de.greluc.krt.profit.basetool.backend.platform.api.AuthHelperService;
import de.greluc.krt.profit.basetool.backend.platform.api.AuthenticatedSubject;
import de.greluc.krt.profit.basetool.backend.platform.api.AuthoritiesCacheProperties;
import de.greluc.krt.profit.basetool.backend.platform.api.BasetoolErrorController;
import de.greluc.krt.profit.basetool.backend.platform.api.ClientAttribution;
import de.greluc.krt.profit.basetool.backend.platform.api.ClientDirectory;
import de.greluc.krt.profit.basetool.backend.platform.api.OrgUnitContextualAuthority;
import de.greluc.krt.profit.basetool.backend.platform.api.RateLimitProperties;
import de.greluc.krt.profit.basetool.backend.platform.api.RefusedSubjectWindow;
import de.greluc.krt.profit.basetool.backend.platform.api.RequestBodyLimitProperties;
import de.greluc.krt.profit.basetool.backend.platform.api.SubjectAuthentication;
import de.greluc.krt.profit.basetool.backend.privacy.api.HandleSpellings;
import de.greluc.krt.profit.basetool.backend.privacy.internal.HandleErasureCoverage;
import de.greluc.krt.profit.basetool.backend.refinery.internal.RefineryOrderQueryService;
import de.greluc.krt.profit.basetool.backend.refinery.internal.RefineryOrderService;
import de.greluc.krt.profit.basetool.backend.refinery.internal.RefineryOrderStoreService;
import de.greluc.krt.profit.basetool.backend.reputation.internal.ReputationUnitOverviewService;
import de.greluc.krt.profit.basetool.backend.scope.api.AccessGateService;
import de.greluc.krt.profit.basetool.backend.scope.api.OrgUnitStampingService;
import de.greluc.krt.profit.basetool.backend.scope.api.OwnerScopeService;
import de.greluc.krt.profit.basetool.backend.scope.api.RequestScopeResolver;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteLegPoint;
import jakarta.persistence.Embeddable;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.MappedSuperclass;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OneToOne;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.hibernate.annotations.OptimisticLock;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.mapstruct.Mapper;
import org.mapstruct.MapperConfig;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.repository.Repository;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;
import org.springframework.stereotype.Controller;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * ArchUnit tests enforcing the backend's architectural invariants on production classes
 * (REQ-SEC-003, REQ-SEC-073).
 *
 * <p>Every rule selects by role ({@code @RestController}/{@code @Controller}, {@code @Service},
 * Spring Data {@code Repository}, MapStruct {@code @Mapper}, {@code @Entity}) or by class literal,
 * and asserts a selection floor before it runs, so a moved, renamed or deleted class fails the
 * build instead of silently leaving the rule. {@link ArchitectureRuleFailureTest} proves that every
 * rule family reports a planted violation.
 */
class ArchitectureTest {

  /** The backend's production classes; test sources, the fixtures included, are not imported. */
  private final JavaClasses classes = ModuleSubjects.importBackendMainClasses();

  /** The backend's root package, derived from the application class. */
  static final String ROOT_PACKAGE = BackendApplication.class.getPackageName();

  /** The selection floor of the rules that select every top-level production class. */
  static final long WHOLE_BACKEND_FLOOR = 1439;

  /**
   * Web controllers: {@code @RestController}, or anything meta-annotated with {@code @Controller}.
   */
  static final DescribedPredicate<JavaClass> WEB_CONTROLLERS =
      DescribedPredicate.describe(
          "web controllers (@RestController / @Controller)",
          c ->
              c.isAnnotatedWith(RestController.class)
                  || c.isAnnotatedWith(Controller.class)
                  || c.isMetaAnnotatedWith(Controller.class));

  /** Spring {@code @Service} beans. */
  static final DescribedPredicate<JavaClass> SERVICES =
      DescribedPredicate.describe("@Service beans", c -> c.isAnnotatedWith(Service.class));

  /**
   * MapStruct mappers: {@code @Mapper} and {@code @MapperConfig} types and the implementations
   * MapStruct generates for them.
   */
  static final DescribedPredicate<JavaClass> MAPPERS =
      DescribedPredicate.describe(
          "MapStruct mappers and their generated implementations",
          c ->
              c.isAnnotatedWith(Mapper.class)
                  || c.isAnnotatedWith(MapperConfig.class)
                  || c.getAllRawInterfaces().stream().anyMatch(i -> i.isAnnotatedWith(Mapper.class))
                  || c.getAllRawSuperclasses().stream()
                      .anyMatch(s -> s.isAnnotatedWith(Mapper.class)));

  /** Spring Data repositories: every subtype of {@link Repository}. */
  static final DescribedPredicate<JavaClass> SPRING_DATA_REPOSITORIES =
      DescribedPredicate.describe(
          "Spring Data repositories", c -> c.isAssignableTo(Repository.class));

  /** JPA-managed types: {@code @Entity}, {@code @Embeddable} and {@code @MappedSuperclass}. */
  static final DescribedPredicate<JavaClass> PERSISTENT_TYPES =
      DescribedPredicate.describe(
          "JPA entities, embeddables and mapped superclasses",
          c ->
              c.isAnnotatedWith(Entity.class)
                  || c.isAnnotatedWith(Embeddable.class)
                  || c.isAnnotatedWith(MappedSuperclass.class));

  /** Bean Validation constraints and their validators. */
  static final DescribedPredicate<JavaClass> VALIDATION_TYPES =
      DescribedPredicate.describe(
          "Bean Validation constraints and validators",
          c ->
              (c.isAnnotation() && c.isAnnotatedWith(Constraint.class))
                  || c.isAssignableTo(ConstraintValidator.class));

  /** The controller layer: web controllers, their nested classes and the legacy package. */
  static final DescribedPredicate<JavaClass> CONTROLLER_CODE =
      layer("controller code", WEB_CONTROLLERS, "controller");

  /** The service layer: services, their nested classes and the legacy package. */
  static final DescribedPredicate<JavaClass> SERVICE_CODE =
      layer("service code", SERVICES, "service");

  /** The mapper layer: MapStruct mappers, their nested classes and the legacy package. */
  static final DescribedPredicate<JavaClass> MAPPER_CODE = layer("mapper code", MAPPERS, "mapper");

  /** The repository layer: Spring Data repositories, their nested classes and the package. */
  static final DescribedPredicate<JavaClass> REPOSITORY_CODE =
      layer("repository code", SPRING_DATA_REPOSITORIES, "repository");

  /** The model: JPA-managed types, their nested classes and the legacy model package tree. */
  static final DescribedPredicate<JavaClass> MODEL_CODE =
      layer("model code", PERSISTENT_TYPES, "model");

  /** The validation leaf: constraints and validators, wherever they lie. */
  static final DescribedPredicate<JavaClass> VALIDATION_CODE =
      layer("validation code", VALIDATION_TYPES, null);

  /**
   * The dependency-leaf helpers: the kernel's and platform's primitives and the small per-module
   * helpers the service, mapper and controller layers share, named by class literal (plan §7.3,
   * P1-9).
   */
  static final Set<Class<?>> LEAF_HELPER_CLASSES =
      Set.of(
          ActingMemberAuthorities.class,
          de.greluc.krt.profit.basetool.backend.catalogue.internal.UexChunkIndex.class,
          de.greluc.krt.profit.basetool.backend.inventory.internal.InventoryStackIdentity.class,
          de.greluc.krt.profit.basetool.backend.blueprint.api.ResolvedProduct.class,
          de.greluc.krt.profit.basetool.backend.blueprint.api.BlueprintSource.class,
          de.greluc.krt.profit.basetool.backend.blueprint.internal.PersonalBlueprintFactory.class,
          GameItemNamePrecedence.class,
          GameItemManufacturerPrecedence.class,
          ItemIdentityCompatibility.class,
          ItemReconciliationIndex.class,
          P4kDisplayName.class,
          P4kManufacturerRecordPath.class,
          ScWikiItemPasses.class,
          ScWikiProperties.class,
          CommodityMiningData.class,
          ShipCatalogueFacts.class,
          ManufacturerRefDto.class,
          GameItemKind.class,
          ItemCatalogueMetadata.class,
          ScWikiItemDto.class,
          ScWikiDimensionDto.class,
          ScWikiItemManufacturerDto.class,
          ScWikiUexPriceEvidenceDto.class,
          ScWikiRow.class,
          UexIdentityCensus.class,
          ActingMemberHeader.class,
          ApiClientMetricsProperties.class,
          AppProblemProperties.class,
          AuditRetentionProperties.class,
          AuthenticatedSubject.class,
          AuthoritiesCacheProperties.class,
          ChangeSource.class,
          ChangeSourceProperties.class,
          de.greluc.krt.profit.basetool.backend.patchchange.api.PatchChangeWrites.class,
          ClientAttribution.class,
          ClientDirectory.class,
          ConnectedAppsProperties.class,
          DonationAllocationDto.class,
          ExchangeChangeRetentionProperties.class,
          ExchangeClientDirectory.class,
          ExchangeConnectionRetentionProperties.class,
          ExchangeMirrorProperties.class,
          HandleErasureCoverage.class,
          HandleSpellings.class,
          de.greluc.krt.profit.basetool.backend.identity.api.UserHandleProjection.class,
          IngestGatewayProperties.class,
          InventoryAllocations.class,
          InventoryQuantityComposition.class,
          InventoryStockMergeNotes.class,
          MaterialQuantityArithmetic.class,
          ItemOrderRecipeFacts.class,
          QualityTierSelection.class,
          RecipeGroupSelection.class,
          BlueprintIngredientKind.class,
          JobOrderItemPlan.class,
          JobOrderRecipeSelection.class,
          CreateJobOrderItemLineDto.class,
          CreateJobOrderItemMaterialDto.class,
          MaterialHandoverFact.class,
          MaterialHandoverCalculation.class,
          MaterialHandoverRequirement.class,
          JobOrderFulfillmentContext.class,
          JobOrderStatus.class,
          JobOrderType.class,
          ItemHandoverRequirement.class,
          JobOrderStockErrors.class,
          StockQuantityEvidence.class,
          StockQuantityComposition.class,
          LegacyJournalQuantityReference.class,
          StockQuantityFragment.class,
          StockQuantityFragments.class,
          InventoryAuditLabels.class,
          InventoryGameItemReferenceDto.class,
          InventoryItemDto.class,
          InventoryProperties.class,
          JobOrderAllocationDto.class,
          JobOrderAuditLabel.class,
          KnownExchangeClients.class,
          LikePatterns.class,
          LocationReferenceDto.class,
          MaterialCategoryDto.class,
          MaterialCollectionEntryDto.class,
          MaterialDto.class,
          MaterialReferenceDto.class,
          QuantityType.class,
          LiveSyncFanoutProperties.class,
          LiveSyncTopic.class,
          LiveSyncTopicClass.class,
          MaterialExchangeQueryParams.class,
          MissionAllocationDto.class,
          MissionPeerRedactor.class,
          MissionSectionVersions.class,
          MissionViewerAccess.class,
          NotificationFanoutProperties.class,
          NotificationParamsCodec.class,
          NotificationRetentionProperties.class,
          de.greluc.krt.profit.basetool.backend.kernel.OptimisticLock.class,
          de.greluc.krt.profit.basetool.backend.kernel.CanonicalDigest.class,
          de.greluc.krt.profit.basetool.backend.kernel.ListPages.class,
          OrgUnitContextualAuthority.class,
          OrgUnitLabels.class,
          Permissions.class,
          ProblemResponseFactory.class,
          Quality.class,
          QuantityTypeRounding.class,
          RateLimitProperties.class,
          RefusedSubjectWindow.class,
          RejectedRegistrationRetentionProperties.class,
          RequestBodyLimitProperties.class,
          RequestMemo.class,
          RequestSets.class,
          Roles.class,
          ScuAmounts.class,
          StaffelMembershipResolver.class,
          StalePriceSweep.class,
          SquadronReferenceDto.class,
          StockViewerAccess.class,
          StringNormalization.class,
          SubjectAuthentication.class,
          TermsConsentCheck.class,
          ShipDto.class,
          de.greluc.krt.profit.basetool.backend.hangar.api.ShipLoanerLinksDto.class,
          de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeNameDto.class,
          ShipOrigin.class,
          ShipOriginDto.class,
          ShipPledgeDto.class,
          LocationDto.class,
          ShipTypeDto.class,
          de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeStatus.class,
          de.greluc.krt.profit.basetool.backend.catalogue.api.ConceptOverrideDto.class,
          de.greluc.krt.profit.basetool.backend.catalogue.api.ConceptOverride.class,
          de.greluc.krt.profit.basetool.backend.catalogue.api.RsiProductionStatus.class,
          ManufacturerDto.class,
          MissionDto.class,
          MissionParticipantDto.class,
          MissionShipDto.class,
          MissionUnitDto.class,
          MissionCrewDto.class,
          MissionFrequencyDto.class,
          MissionOperationReferenceDto.class,
          MissionStepDto.class,
          MissionObjectiveDto.class,
          JobTypeDto.class,
          FrequencyTypeDto.class,
          OrgUnitReferenceDto.class,
          MissionObjectiveKind.class,
          PayoutPreference.class,
          JobTypeArchetype.class,
          OrgUnitKind.class,
          JobOrderItemStockEntryDto.class,
          JobOrderItemStockGroupDto.class,
          UexValues.class,
          P4kGuids.class,
          P4kText.class,
          UserDto.class,
          UserDtoRedaction.class,
          UserReferenceDto.class);

  /** The dependency-leaf helpers, their nested classes and arrays of either. */
  static final DescribedPredicate<JavaClass> LEAF_HELPERS =
      DescribedPredicate.describe(
          "the dependency-leaf helpers, their nested classes and arrays of them",
          c ->
              LEAF_HELPER_CLASSES.stream()
                  .map(Class::getName)
                  .anyMatch(
                      outermost(c.isArray() ? c.getBaseComponentType() : c).getName()::equals));

  /** The outbound integration clients: {@link UexClient} and {@link ScWikiClient}. */
  static final DescribedPredicate<JavaClass> INTEGRATION_CODE =
      DescribedPredicate.describe(
          "integration code (UexClient, ScWikiClient and their nested classes)",
          c ->
              outermost(c).isEquivalentTo(UexClient.class)
                  || outermost(c).isEquivalentTo(ScWikiClient.class)
                  || outermost(c)
                      .getName()
                      .equals(ScWikiClient.class.getPackageName() + ".ScWikiRequestExecutor"));

  /**
   * The event payloads: the {@code api.events} package tree of every module, which holds {@link
   * NotificationEvent} and every record a module publishes (plan §5.2).
   */
  static final DescribedPredicate<JavaClass> EVENT_CODE =
      moduleApiEventsCode("event code", ROOT_PACKAGE);

  /** Classes of the exchange domain: a package segment named {@code exchange}. */
  static final DescribedPredicate<JavaClass> EXCHANGE_DOMAIN = inDomain("exchange");

  /** The class-level path prefix of the org-unit-facing bank surface (REQ-BANK-021). */
  static final String ORG_UNIT_BANK_PREFIX = "/api/v1/bank/org-units";

  /** The class-level path prefix of the frozen exchange relay surface (REQ-XCH-036). */
  static final String EXCHANGE_RELAY_PREFIX = "/api/v1/exchange/";

  /**
   * The exchange relay controllers: web controllers whose class-level mapping lies under {@link
   * #EXCHANGE_RELAY_PREFIX}, whichever package holds them.
   */
  static final DescribedPredicate<JavaClass> EXCHANGE_RELAY_CONTROLLERS =
      DescribedPredicate.describe(
          "exchange relay controllers (class mapping under " + EXCHANGE_RELAY_PREFIX + ")",
          c ->
              WEB_CONTROLLERS.test(c)
                  && c.tryGetAnnotationOfType(RequestMapping.class)
                      .map(mapping ->
                          Stream.concat(
                                  Arrays.stream(mapping.value()), Arrays.stream(mapping.path()))
                              .anyMatch(path -> path.startsWith(EXCHANGE_RELAY_PREFIX)))
                      .orElse(false));

  /**
   * The exchange's non-web code: every class of the exchange domain except its controllers, so a
   * helper that leaves the service package tree stays selected.
   */
  static final DescribedPredicate<JavaClass> EXCHANGE_NON_WEB =
      EXCHANGE_DOMAIN
          .and(DescribedPredicate.not(CONTROLLER_CODE))
          .as("exchange-domain classes other than its controllers");

  /**
   * The bank-module classes that live outside the bank package (REQ-BANK-008, REQ-BANK-019); none
   * since the handle anonymisation's bank part became a participant inside the bank package.
   */
  static final Set<Class<?>> BANK_CLASSES = Set.of();

  /** Exact application and Order boundary types of the linked Bank integration (ADR-0357). */
  static final Set<Class<?>> BANK_ORDER_BOUNDARY =
      Set.of(
          AuecBankComposition.class,
          JobOrderBankEffects.class,
          JobOrderBankPort.class,
          JobOrderBankSelection.class,
          JobOrderMoneyBankAccountQueries.class,
          JobOrderMoneyBankAccounts.class,
          JobOrderMoneyBankPreview.class,
          ReplaceJobOrderBankAttemptDto.class);

  /**
   * The org-unit side of the bank: classes that carry "Bank" in their name but belong to org-unit
   * oversight, bridged into the bank only through {@link OrgUnitBankAccessService} (ADR-0020).
   */
  static final Set<Class<?>> ORG_UNIT_BANK_SIDE =
      Set.of(
          OrgUnitBankController.class,
          OrgUnitBankAccountDetailDto.class,
          OrgUnitBankAccountSettingsDto.class,
          OrgUnitBankBalanceDto.class,
          OrgUnitBankViewUserDto.class,
          OrgUnitBankAccessService.class,
          OrgUnitBankApprovalLimitService.class,
          OrgUnitBankRecipientDirectory.class,
          OrgUnitBankRequestService.class,
          OrgUnitBankResponsibilityService.class,
          OrgUnitBankSettingsService.class,
          OrgUnitBankVisibilityService.class,
          OrgUnitBankVisibleAccountDto.class,
          OrgUnitBankVisibleAccountsQuery.class);

  /**
   * The bank domain: the {@code bank} module package tree without the {@link #ORG_UNIT_BANK_SIDE},
   * plus the classes of {@link #BANK_CLASSES} and the classes nested in either.
   */
  static final DescribedPredicate<JavaClass> BANK_DOMAIN = bankDomain(ROOT_PACKAGE);

  /**
   * The bank's non-web code: every class of the bank module package tree except its controllers, so
   * a helper that leaves the service package tree stays selected.
   */
  static final DescribedPredicate<JavaClass> BANK_NON_WEB =
      DescribedPredicate.<JavaClass>describe(
              "are in the bank module package tree",
              c -> isInPackageTree(c.getPackageName(), ROOT_PACKAGE + ".bank"))
          .and(DescribedPredicate.not(CONTROLLER_CODE))
          .as("bank-module classes other than its controllers");

  /**
   * The names of today's top-level backend packages: in {@link #layerModuleOf} a top-level package
   * with one of these names is a layer of the root module, any other one is a domain module.
   */
  static final Set<String> LAYER_PACKAGE_NAMES =
      Set.of(
          "annotation",
          "config",
          "controller",
          "dto",
          "exception",
          "filter",
          "health",
          "integration",
          "interceptor",
          "logging",
          "mapper",
          "metrics",
          "model",
          "repository",
          "service",
          "task",
          "util",
          "validation",
          "web");

  /** Generic wrappers whose type arguments are scanned for JPA entities and PII-carrying DTOs. */
  static final Set<Class<?>> ENTITY_GENERIC_WRAPPERS =
      Set.of(
          ResponseEntity.class,
          Page.class,
          Slice.class,
          List.class,
          Set.class,
          Collection.class,
          Optional.class,
          Iterable.class);

  /** Mission DTOs whose participant data carries PII (REQ-SEC-007). */
  static final Set<Class<?>> MISSION_PII_CARRYING_DTOS =
      Set.of(MissionDto.class, MissionParticipantDto.class, MissionFinanceEntryDto.class);

  /** Staffel-scoped aggregate services that must inject a scope guard. */
  static final Set<Class<?>> STAFFEL_SCOPED_SERVICES =
      Set.of(
          MissionService.class,
          InventoryItemService.class,
          InventoryAggregationService.class,
          InventoryCheckoutService.class,
          RefineryOrderService.class,
          RefineryOrderQueryService.class,
          RefineryOrderStoreService.class,
          HangarService.class,
          HangarShipOrgUnitService.class,
          HangarFittedResetService.class,
          OperationService.class,
          JobOrderService.class,
          JobOrderCreation.class,
          JobOrderQueryService.class,
          MaterialClaimService.class,
          PersonalBlueprintOverviewService.class,
          OrgUnitBankAccessService.class);

  /** The org-unit scope services of the scope kernel; callers use them directly. */
  private static final List<Class<?>> ORG_UNIT_SCOPE_TYPES =
      List.of(
          OwnerScopeService.class,
          RequestScopeResolver.class,
          AccessGateService.class,
          OrgUnitStampingService.class);

  /** The scope guards a staffel-scoped service injects. */
  static final Set<Class<?>> SCOPE_GUARDS =
      Stream.concat(Stream.of(AuthHelperService.class), ORG_UNIT_SCOPE_TYPES.stream())
          .collect(Collectors.toUnmodifiableSet());

  /** The handler methods that may declare {@code @PreAuthorize("permitAll()")} (REQ-SEC-052). */
  static final Set<Method> PERMIT_ALL_ALLOWED_METHODS =
      Set.of(
          method(TermsDocumentController.class, "document", Locale.class),
          method(BasetoolErrorController.class, "handleError", HttpServletRequest.class));

  /** The controllers every handler of which may declare {@code permitAll()} (REQ-SEC-052). */
  static final Set<Class<?>> PERMIT_ALL_ALLOWED_CONTROLLERS =
      Set.of(DiscordAccountExistenceController.class);

  /** Entities still allowed to map the {@code squadron_id} column; only {@code User.squadron}. */
  static final Set<Class<?>> SQUADRON_ID_COLUMN_GRANDFATHERED = Set.of(User.class);

  /** Mission write requests that must not carry server-managed components. */
  static final Set<Class<?>> MISSION_WRITE_REQUESTS =
      Set.of(CreateMissionRequest.class, CreateSubMissionRequest.class);

  /** The bank ledger repositories, insert-only (REQ-BANK-004). */
  static final Set<Class<?>> LEDGER_REPOSITORIES =
      Set.of(
          BankTransactionRepository.class,
          BankPostingRepository.class,
          BankHolderPostingRepository.class);

  /**
   * The approved ledger mutations, both on the counterparty's name snapshot and never on a fact of
   * the booking: the Art. 17 anonymisation and the name retention for deleted accounts.
   */
  static final Set<String> APPROVED_LEDGER_MUTATIONS =
      Set.of(
          BankTransactionRepository.class.getName()
              + "."
              + methodName(BankTransactionRepository.class, "anonymiseCounterpartyHandle"),
          BankTransactionRepository.class.getName()
              + "."
              + methodName(BankTransactionRepository.class, "clearDeletedCounterpartyNamesBefore"));

  /** Sync services exempt from injecting {@code ScWikiClient}; empty. */
  static final Set<Class<?>> SCWIKI_CLIENT_INJECTION_EXEMPT = Set.of();

  /**
   * Method-name prefixes identifying state-mutating service methods for {@link
   * #mutatingServiceMethodsInReadOnlyClassesNeedExplicitTransactional()}; any other name counts as
   * a read.
   */
  static final Set<String> MUTATING_METHOD_PREFIXES =
      Set.of(
          "create",
          "update",
          "delete",
          "add",
          "remove",
          "save",
          "store",
          "book",
          "handover",
          "link",
          "unlink",
          "move",
          "reset",
          "patch",
          "toggle",
          "complete",
          "approve",
          "reject",
          "publish",
          "cancel",
          "join",
          "leave",
          "register",
          "unregister",
          "set",
          "insert",
          "merge",
          "assign",
          "unassign",
          "increment",
          "decrement",
          "clear",
          "purge",
          "import",
          "sync");

  /**
   * Record component names forbidden on Mission write DTOs (audit finding C-4); {@code version}
   * stays allowed on the update request as its optimistic-lock token.
   */
  static final Set<String> FORBIDDEN_MISSION_REQUEST_COMPONENTS =
      Set.of(
          "id",
          "version",
          "coreVersion",
          "scheduleVersion",
          "flagsVersion",
          "owner",
          "ownerId",
          "managers",
          "owningSquadron",
          "owningSquadronId",
          "squadronId",
          "squadron",
          "owningOrgUnit",
          "creatingOrgUnit",
          "requestingOrgUnit",
          "parent",
          "parentId",
          "participants",
          "assignedUnits",
          "frequencies",
          "subMissions",
          "inventoryEntries",
          "refineryOrders",
          "canEdit",
          "canManageManagers",
          "checkedInParticipants",
          "registeredParticipants");

  /** The name prefixes of the profit-flow aggregates the bank stays independent of. */
  static final Set<String> PROFIT_FLOW_NAME_PREFIXES =
      Set.of("Mission", "Operation", "JobOrder", "PriceLine", "Season");

  /** The domain package names of the profit-flow aggregates, once they have modules. */
  static final Set<String> PROFIT_FLOW_DOMAINS =
      Set.of("mission", "operation", "joborder", "priceline", "season");

  @Test
  void serviceLayerShouldNotReachIntoSecurityContext() {
    assertClassFloor("serviceLayerShouldNotReachIntoSecurityContext", serviceSelection(), 481);
    serviceLayerShouldNotReachIntoSecurityContextRule(serviceSelection()).check(classes);
  }

  static DescribedPredicate<JavaClass> serviceSelection() {
    return SERVICE_CODE
        .or(
            EXCHANGE_NON_WEB.and(
                DescribedPredicate.not(
                    JavaClass.Predicates.belongToAnyOf(
                        ActingMemberFilter.class, ChangeSource.class))))
        .or(BANK_NON_WEB)
        .and(DescribedPredicate.not(JavaClass.Predicates.equivalentTo(AuthHelperService.class)));
  }

  static ArchRule serviceLayerShouldNotReachIntoSecurityContextRule(
      DescribedPredicate<JavaClass> selection) {
    return noClasses()
        .that(selection)
        .should()
        .dependOnClassesThat()
        .belongToAnyOf(SecurityContextHolder.class)
        .because(
            "Business services must not pull the authenticated principal directly; use a"
                + " controller-side @PreAuthorize check or inject AuthHelperService instead.");
  }

  @Test
  void controllerLayerShouldNotReachIntoSecurityContext() {
    assertClassFloor("controllerLayerShouldNotReachIntoSecurityContext", CONTROLLER_CODE, 104);
    controllerLayerShouldNotReachIntoSecurityContextRule().check(classes);
  }

  static ArchRule controllerLayerShouldNotReachIntoSecurityContextRule() {
    return noClasses()
        .that(CONTROLLER_CODE)
        .should()
        .dependOnClassesThat()
        .belongToAnyOf(SecurityContextHolder.class)
        .because(
            "Controllers must read the principal via @AuthenticationPrincipal / "
                + "Authentication parameters, or delegate to AuthHelperService — direct "
                + "SecurityContextHolder access splits the auth contract across the codebase.");
  }

  @Test
  void identityMustBeReadThroughTheSeamNotTheAuthenticationType() {
    DescribedPredicate<JavaClass> selection = outsideTheAuthenticationSeam();
    assertClassFloor(
        "identityMustBeReadThroughTheSeamNotTheAuthenticationType",
        selection,
        WHOLE_BACKEND_FLOOR - 2);
    identityMustBeReadThroughTheSeamRule(selection).check(classes);
  }

  static DescribedPredicate<JavaClass> outsideTheAuthenticationSeam() {
    return DescribedPredicate.not(
        JavaClass.Predicates.belongToAnyOf(AuthenticatedSubject.class, ActingMemberFilter.class));
  }

  static ArchRule identityMustBeReadThroughTheSeamRule(DescribedPredicate<JavaClass> selection) {
    return noClasses()
        .that(selection)
        .should()
        .dependOnClassesThat()
        .belongToAnyOf(JwtAuthenticationToken.class)
        .because(
            "asking for the authentication TYPE instead of the subject splits every consumer into "
                + "fail-closed and fail-open the moment a second authentication type exists "
                + "(ADR-0129): the acting member carries no token, so an instanceof test skipped "
                + "the consent gate and 403'd the argument resolver. Read the subject via "
                + "AuthenticatedSubject; only the authentication seam (AuthenticatedSubject,"
                + " ActingMemberFilter) may name the token.");
  }

  @Test
  void mapperLayerShouldNotReachIntoSecurityContext() {
    assertClassFloor("mapperLayerShouldNotReachIntoSecurityContext", MAPPER_CODE, 91);
    mapperLayerShouldNotReachIntoSecurityContextRule().check(classes);
  }

  static ArchRule mapperLayerShouldNotReachIntoSecurityContextRule() {
    return noClasses()
        .that(MAPPER_CODE)
        .should()
        .dependOnClassesThat()
        .belongToAnyOf(SecurityContextHolder.class)
        .because(
            "Mappers must stay pure transformers; route any auth lookup through a dependency-leaf "
                + "SPI (e.g. MissionViewerAccess) so the mapper depends on neither the "
                + "request-scoped SecurityContextHolder nor the service layer.");
  }

  @Test
  void noFieldIsAutowired() {
    assertFieldFloor("noFieldIsAutowired", INSTANCE_FIELDS, 8724);
    noFieldIsAutowiredRule().check(classes);
  }

  /** Every non-static field, the population a field injection could hide in. */
  static final DescribedPredicate<JavaField> INSTANCE_FIELDS =
      DescribedPredicate.describe(
          "are instance fields", f -> !f.getModifiers().contains(JavaModifier.STATIC));

  static ArchRule noFieldIsAutowiredRule() {
    return noFields()
        .that(INSTANCE_FIELDS)
        .should()
        .beAnnotatedWith(Autowired.class)
        .because(
            "dependencies arrive through the constructor; a MapStruct abstract mapper, which"
                + " MapStruct instantiates itself, takes them through a package-private"
                + " @Autowired setter instead");
  }

  @Test
  void controllerMethodsShouldNotReturnJpaEntities() {
    DescribedPredicate<JavaMethod> selection = publicMethodsOf(CONTROLLER_CODE);
    assertMethodFloor("controllerMethodsShouldNotReturnJpaEntities", selection, 708);
    controllerMethodsShouldNotReturnJpaEntitiesRule(selection).check(classes);
  }

  static ArchRule controllerMethodsShouldNotReturnJpaEntitiesRule(
      DescribedPredicate<JavaMethod> selection) {
    return noMethods()
        .that(selection)
        .should()
        .haveRawReturnType(
            DescribedPredicate.describe(
                "a JPA @Entity", (JavaClass c) -> c.isAnnotatedWith(Entity.class)))
        .because(
            "Controllers must return DTOs (or Page<Dto>/ResponseEntity<Dto>), never raw JPA"
                + " entities.");
  }

  @Test
  void toOneAssociationsAreDeclaredLazy() {
    assertFieldFloor("toOneAssociationsAreDeclaredLazy", TO_ONE_ASSOCIATIONS, 146);
    toOneAssociationsAreDeclaredLazyRule().check(classes);
  }

  /** Fields mapping a {@code @ManyToOne} or {@code @OneToOne} association. */
  static final DescribedPredicate<JavaField> TO_ONE_ASSOCIATIONS =
      DescribedPredicate.describe(
          "are @ManyToOne or @OneToOne associations",
          f -> f.isAnnotatedWith(ManyToOne.class) || f.isAnnotatedWith(OneToOne.class));

  static ArchRule toOneAssociationsAreDeclaredLazyRule() {
    return fields()
        .that(TO_ONE_ASSOCIATIONS)
        .should(declareFetchTypeLazy())
        .because(
            "to-one associations are LAZY by project rule (BE-PERF-11); fetch what a read needs"
                + " with an @EntityGraph or JOIN FETCH instead of making every load eager");
  }

  @Test
  void toManyAssociationsAreNeverFetchedEagerly() {
    assertFieldFloor("toManyAssociationsAreNeverFetchedEagerly", TO_MANY_ASSOCIATIONS, 33);
    toManyAssociationsAreNeverFetchedEagerlyRule().check(classes);
  }

  /** Fields mapping a {@code @OneToMany} or {@code @ManyToMany} association. */
  static final DescribedPredicate<JavaField> TO_MANY_ASSOCIATIONS =
      DescribedPredicate.describe(
          "are @OneToMany or @ManyToMany associations",
          f -> f.isAnnotatedWith(OneToMany.class) || f.isAnnotatedWith(ManyToMany.class));

  static ArchRule toManyAssociationsAreNeverFetchedEagerlyRule() {
    return fields()
        .that(TO_MANY_ASSOCIATIONS)
        .should(notBeFetchedEagerly())
        .because(
            "collections are LAZY by project rule (D-20); fetch what a read needs with an"
                + " @EntityGraph or JOIN FETCH instead of loading every owner's collection");
  }

  @Test
  void associationsAreNeverTypedToAnOrgUnitSubclass() {
    assertFieldFloor(
        "associationsAreNeverTypedToAnOrgUnitSubclass",
        TO_ONE_ASSOCIATIONS.or(TO_MANY_ASSOCIATIONS),
        179);
    associationsAreNeverTypedToAnOrgUnitSubclassRule().check(classes);
  }

  static ArchRule associationsAreNeverTypedToAnOrgUnitSubclassRule() {
    return fields()
        .that(TO_ONE_ASSOCIATIONS.or(TO_MANY_ASSOCIATIONS))
        .should(notTargetAnOrgUnitSubclass())
        .because(
            "resolving an association typed to a subclass narrows a base OrgUnit proxy of the same"
                + " row and breaks == (HHH000179); type it to OrgUnit and test getKind()"
                + " (REQ-DATA-013, ADR-0432)");
  }

  @Test
  void controllersMustNotInjectTheLazyMembershipMapper() {
    assertClassFloor("controllersMustNotInjectTheLazyMembershipMapper", CONTROLLER_CODE, 99);
    controllersMustNotInjectRule(OrgUnitMembershipMapper.class).check(classes);
  }

  static ArchRule controllersMustNotInjectRule(Class<?> lazyMapper) {
    return noClasses()
        .that(CONTROLLER_CODE)
        .should()
        .dependOnClassesThat()
        .belongToAnyOf(lazyMapper)
        .because(
            "Membership DTO projection happens inside OrgUnitMembershipService (ADR-0067) — a"
                + " controller-side mapping outside a transaction throws"
                + " LazyInitializationException on the LAZY user association once the service"
                + " transaction has committed (the write succeeds but the response 500s). Use the"
                + " service's …Dto projection methods instead.");
  }

  @Test
  void everyRestControllerShouldDeclareAtLeastOneAuthorisationAnnotation() {
    assertClassFloor(
        "everyRestControllerShouldDeclareAtLeastOneAuthorisationAnnotation", WEB_CONTROLLERS, 99);
    everyRestControllerShouldDeclareAnAuthorisationAnnotationRule().check(classes);
  }

  static ArchRule everyRestControllerShouldDeclareAnAuthorisationAnnotationRule() {
    return classes()
        .that(WEB_CONTROLLERS)
        .should(haveAtLeastOnePreAuthorizeAnnotation())
        .because(
            "Every REST controller class must declare at least one @PreAuthorize annotation (either"
                + " on the class or on any method) so it cannot silently bypass authorisation."
                + " Public endpoints must use @PreAuthorize(\"permitAll()\") and are limited to"
                + " the three REQ-SEC-052 names.");
  }

  @Test
  void permitAllIsDeclaredOnlyOnThePublicEndpoints() {
    assertClassFloor("permitAllIsDeclaredOnlyOnThePublicEndpoints", CONTROLLER_CODE, 99);
    List<String> declarations =
        classes.stream()
            .filter(CONTROLLER_CODE)
            .flatMap(c -> permitAllDeclarations(c).stream())
            .toList();
    assertFloor(
        "permitAllIsDeclaredOnlyOnThePublicEndpoints (permitAll declarations)",
        declarations.size(),
        3);
    for (Method allowed : PERMIT_ALL_ALLOWED_METHODS) {
      assertThat(declarations)
          .as("the allow-listed handler %s must still declare permitAll()", allowed)
          .anyMatch(d ->
              d.startsWith(allowed.getDeclaringClass().getName() + "." + allowed.getName() + "("));
    }
    permitAllRule(PERMIT_ALL_ALLOWED_METHODS, PERMIT_ALL_ALLOWED_CONTROLLERS).check(classes);
  }

  static ArchRule permitAllRule(Set<Method> allowedMethods, Set<Class<?>> allowedControllers) {
    return classes()
        .that(CONTROLLER_CODE)
        .should(declarePermitAllOnlyOnTheAllowList(allowedMethods, allowedControllers))
        .because(
            "REQ-SEC-052: only the anonymous terms read, the Keycloak SPI precheck and Spring's"
                + " own /error dispatch may declare permitAll() -- the entries of"
                + " PERMIT_ALL_ALLOWED_METHODS and PERMIT_ALL_ALLOWED_CONTROLLERS. A new one is a"
                + " widening of the public surface and needs the requirement amended first.");
  }

  @Test
  void readEndpointsMustDeclareAnAuthorisationAnnotation() {
    DescribedPredicate<JavaMethod> selection =
        publicMethodsOf(CONTROLLER_CODE)
            .and(annotatedWithAnyOf(GetMapping.class, RequestMapping.class));
    assertMethodFloor("readEndpointsMustDeclareAnAuthorisationAnnotation", selection, 246);
    endpointsMustDeclareAnAuthorisationAnnotationRule(selection)
        .because(
            "Every read endpoint must carry an explicit @PreAuthorize (method- or class-level)."
                + " REQ-SEC-052 leaves the URL matrix naming only the public surface, so a read"
                + " without a gate of its own is protected by nothing that lives next to it.")
        .check(classes);
  }

  static ArchRule endpointsMustDeclareAnAuthorisationAnnotationRule(
      DescribedPredicate<JavaMethod> selection) {
    return methods().that(selection).should(haveMethodOrClassLevelPreAuthorize());
  }

  @Test
  void orgUnitBankSettingsMutationsMustCallAnAuthorizationHelper() {
    DescribedPredicate<JavaMethod> selection =
        bankSettingsMutations(
            OrgUnitBankSettingsService.class, OrgUnitBankAccountSettingsDto.class);
    assertMethodFloor("orgUnitBankSettingsMutationsMustCallAnAuthorizationHelper", selection, 15);
    orgUnitBankSettingsMutationsRule(selection).check(classes);
  }

  static DescribedPredicate<JavaMethod> bankSettingsMutations(
      Class<?> accessService, Class<?> settingsDto) {
    return publicMethodsOf(JavaClass.Predicates.equivalentTo(accessService))
        .and(
            DescribedPredicate.describe(
                "are set*/add*/remove*/clear* methods returning " + settingsDto.getSimpleName(),
                m ->
                    m.getName().matches("(set|add|remove|clear).*")
                        && m.getRawReturnType().isEquivalentTo(settingsDto)));
  }

  static ArchRule orgUnitBankSettingsMutationsRule(DescribedPredicate<JavaMethod> selection) {
    return methods()
        .that(selection)
        .should(callARequireCanAuthorizationHelper())
        .because(
            "Every org-unit bank settings mutation must authorize via a requireCan* helper; a"
                + " dropped check would be reachable by any authenticated member (the controller"
                + " and proxy only require isAuthenticated()).");
  }

  @Test
  void controllerLayerShouldNotDependOnRepositoryLayer() {
    assertClassFloor("controllerLayerShouldNotDependOnRepositoryLayer", CONTROLLER_CODE, 99);
    assertClassFloor(
        "controllerLayerShouldNotDependOnRepositoryLayer (targets)", REPOSITORY_CODE, 107);
    controllerLayerShouldNotDependOnRepositoryLayerRule().check(classes);
  }

  static ArchRule controllerLayerShouldNotDependOnRepositoryLayerRule() {
    return noClasses()
        .that(CONTROLLER_CODE)
        .should()
        .dependOnClassesThat(REPOSITORY_CODE)
        .because(
            "Controllers must go through the service layer — a controller depending on a "
                + "repository bypasses @Transactional boundaries, owner filtering and the "
                + "@PreAuthorize seam, all of which live in services.");
  }

  @Test
  void controllerLayerMustNotWriteAuditRowsDirectly() {
    assertClassFloor("controllerLayerMustNotWriteAuditRowsDirectly", CONTROLLER_CODE, 99);
    controllerLayerMustNotWriteAuditRowsDirectlyRule(
            AuditRecorder.class, AuditService.class, BankAuditService.class)
        .check(classes);
  }

  static ArchRule controllerLayerMustNotWriteAuditRowsDirectlyRule(Class<?>... auditServices) {
    return noClasses()
        .that(CONTROLLER_CODE)
        .should()
        .callMethodWhere(callsAuditRecord(auditServices))
        .because(
            "record(...) needs a surrounding transaction (MANDATORY) that a controller cannot "
                + "provide. Put the call in the service that owns the operation — inside the "
                + "business transaction for a mutation, or in a small @Transactional method of its "
                + "own for an audited read (see DataExportService#recordExport / "
                + "PersonSearchService#recordSearch).");
  }

  /**
   * Matches a call to {@code record(..)} on one of the given audit services, whatever its
   * signature.
   *
   * @param auditServices the audit services whose {@code record} method is meant
   * @return the predicate, matched on owner and method name so a future parameter change cannot
   *     silently disarm the rule
   */
  static DescribedPredicate<JavaCall<?>> callsAuditRecord(Class<?>... auditServices) {
    Arrays.stream(auditServices).forEach(s -> methodName(s, "record"));
    Set<String> owners =
        Arrays.stream(auditServices).map(Class::getName).collect(Collectors.toSet());
    return DescribedPredicate.describe(
        "a call to record(..) on " + owners,
        call ->
            owners.contains(call.getTargetOwner().getFullName())
                && "record".equals(call.getTarget().getName()));
  }

  /** The unit overviews that take the scope widened for an OL member (REQ-HANGAR-003). */
  static final Set<Class<?>> WIDENED_SCOPE_READERS =
      Set.of(
          HangarUnitOverviewService.class,
          HangarAccessPolicy.class,
          ReputationUnitOverviewService.class);

  @Test
  void onlyTheUnitOverviewsReadTheWidenedScope() {
    assertThat(readersOfTheWidenedScope(classes, RequestScopeResolver.class))
        .as("classes that read the widened scope")
        .containsExactlyInAnyOrderElementsOf(
            WIDENED_SCOPE_READERS.stream().map(Class::getName).toList());
  }

  /**
   * Names the classes that read the scope widened for an OL member, by a call or a method
   * reference.
   *
   * @param classes the classes to look through
   * @param scope the class that declares the scope
   * @return their full names
   */
  static Set<String> readersOfTheWidenedScope(JavaClasses classes, Class<?> scope) {
    String method = methodName(scope, "currentUnitOverviewScope");
    return classes.stream()
        .flatMap(type -> type.getAccessesFromSelf().stream())
        .filter(access ->
            access.getTargetOwner().isEquivalentTo(scope)
                && method.equals(access.getTarget().getName()))
        .map(access -> access.getOriginOwner().getFullName())
        .collect(Collectors.toSet());
  }

  @Test
  void everyExchangeControllerMethodCarriesTheExchangeGate() {
    DescribedPredicate<JavaMethod> selection = publicMethodsOf(EXCHANGE_RELAY_CONTROLLERS);
    assertMethodFloor("everyExchangeControllerMethodCarriesTheExchangeGate", selection, 14);
    everyExchangeControllerMethodCarriesTheExchangeGateRule(selection).check(classes);
  }

  static ArchRule everyExchangeControllerMethodCarriesTheExchangeGateRule(
      DescribedPredicate<JavaMethod> selection) {
    String gate = "@" + beanName(ExchangeGate.class) + ".";
    return methods()
        .that(selection)
        .should(
            new ArchCondition<JavaMethod>("gate on " + gate + " in @PreAuthorize") {
              @Override
              public void check(JavaMethod method, ConditionEvents events) {
                if (!preAuthorizeValue(method).contains(gate)) {
                  events.add(
                      SimpleConditionEvent.violated(
                          method, method.getFullName() + " is not gated by " + gate));
                }
              }
            })
        .because("REQ-XCH-004: the backend re-checks every relayed capability itself");
  }

  @Test
  void exchangeControllersCallExchangeServicesOnly() {
    DescribedPredicate<JavaClass> selection = EXCHANGE_RELAY_CONTROLLERS;
    assertClassFloor("exchangeControllersCallExchangeServicesOnly", selection, 8);
    exchangeControllersCallExchangeServicesOnlyRule(selection).check(classes);
  }

  static ArchRule exchangeControllersCallExchangeServicesOnlyRule(
      DescribedPredicate<JavaClass> selection) {
    return noClasses()
        .that(selection)
        .should()
        .dependOnClassesThat(REPOSITORY_CODE.or(MAPPER_CODE))
        .orShould()
        .dependOnClassesThat(
            SERVICE_CODE
                .and(DescribedPredicate.not(EXCHANGE_DOMAIN))
                .as("a service outside the exchange domain"))
        .because(
            "REQ-XCH-009: the exchange layer reaches the domain only through its own services");
  }

  @Test
  void exchangeDtosStayInTheExchangeLayer() {
    DescribedPredicate<JavaClass> selection = exchangeDtos();
    assertClassFloor("exchangeDtosStayInTheExchangeLayer", selection, 34);
    exchangeDtosStayInTheExchangeLayerRule(selection).check(classes);
  }

  static DescribedPredicate<JavaClass> exchangeDtos() {
    return EXCHANGE_DOMAIN.and(inDomain("dto")).as("exchange DTOs");
  }

  static ArchRule exchangeDtosStayInTheExchangeLayerRule(DescribedPredicate<JavaClass> selection) {
    return classes()
        .that(selection)
        .should()
        .onlyBeAccessed()
        .byClassesThat(EXCHANGE_DOMAIN.or(REPOSITORY_CODE))
        .because("the exchange contract must not leak into the web or app API");
  }

  @Test
  void exchangeServicesNeverUseAdminGatesOrTheAdminScope() {
    DescribedPredicate<JavaClass> selection = EXCHANGE_NON_WEB;
    assertClassFloor("exchangeServicesNeverUseAdminGatesOrTheAdminScope", selection, 160);
    exchangeServicesNeverUseAdminGatesRule(selection, RequestScopeResolver.class).check(classes);
  }

  static ArchRule exchangeServicesNeverUseAdminGatesRule(
      DescribedPredicate<JavaClass> selection, Class<?> ownerScope) {
    String scopeMethod = methodName(ownerScope, "currentScopePredicate");
    return noClasses()
        .that(selection)
        .should()
        .callMethodWhere(
            DescribedPredicate.describe(
                "an ADMIN-gated method",
                (JavaMethodCall call) ->
                    call.getTarget().resolveMember().stream()
                        .anyMatch(member -> preAuthorizeValue(member).contains("ADMIN"))))
        .orShould()
        .callMethodWhere(
            DescribedPredicate.describe(
                ownerScope.getSimpleName() + "." + scopeMethod + "(..)",
                (JavaMethodCall call) ->
                    call.getTargetOwner().isEquivalentTo(ownerScope)
                        && scopeMethod.equals(call.getTarget().getName())))
        .because("REQ-XCH-009: an ADMIN member acts on the exchange with own data only");
  }

  @Test
  void outboundIntegrationsNeverReadAGameTextOrGameMedia() {
    DescribedPredicate<JavaClass> selection = EXCHANGE_DOMAIN;
    assertClassFloor("outboundIntegrationsNeverReadAGameTextOrGameMedia", selection, 160);
    outboundIntegrationsNeverReadAGameTextOrGameMediaRule(selection).check(classes);
  }

  /** The class name of the one catalogue reader that may read English display names. */
  static final String CATALOGUE_DISPLAY_NAME_READER_CLASS =
      CatalogueItemReader.class.getPackageName().replace(".api", ".internal")
          + ".CatalogueDisplayNameReaderService";

  /**
   * The catalogue's implementations of the readers the catalogue exchange takes its rows from, the
   * display-name reader aside: a game text they read would reach a third party with the row
   * (REQ-XCH-050, REQ-CATX-013).
   */
  static final DescribedPredicate<JavaClass> CATALOGUE_EXCHANGE_READERS =
      DescribedPredicate.describe(
          "implementations of a catalogue reader the exchange takes its rows from",
          javaClass ->
              !javaClass.isInterface()
                  && !javaClass.getName().equals(CATALOGUE_DISPLAY_NAME_READER_CLASS)
                  && javaClass.getAllRawInterfaces().stream()
                      .anyMatch(type ->
                          type.getPackageName().equals(CatalogueItemReader.class.getPackageName())
                              && type.getSimpleName().startsWith("Catalogue")
                              && type.getSimpleName().endsWith("Reader")));

  /**
   * The one catalogue reader that may read game texts for the exchange: the English display names
   * the member variant carries (REQ-XCH-050, REQ-CATX-013, ADR-0468).
   */
  static final DescribedPredicate<JavaClass> CATALOGUE_DISPLAY_NAME_READER =
      DescribedPredicate.describe(
          "the catalogue's display-name reader",
          javaClass -> javaClass.getName().equals(CATALOGUE_DISPLAY_NAME_READER_CLASS));

  /**
   * The game-text fields that hold an English display name or a ship's English role or career;
   * every other game text stays out.
   */
  static final Set<String> ENGLISH_DISPLAY_NAME_FIELDS =
      Set.of("name", "title", "contractor", "missionType", "role", "career");

  @Test
  void catalogueExchangeReadersNeverReadAGameTextOrGameMedia() {
    assertClassFloor(
        "catalogueExchangeReadersNeverReadAGameTextOrGameMedia", CATALOGUE_EXCHANGE_READERS, 4);
    outboundIntegrationsNeverReadAGameTextOrGameMediaRule(CATALOGUE_EXCHANGE_READERS)
        .check(classes);
  }

  @Test
  void theDisplayNameReaderReadsOnlyEnglishDisplayNames() {
    assertClassFloor(
        "theDisplayNameReaderReadsOnlyEnglishDisplayNames", CATALOGUE_DISPLAY_NAME_READER, 1);
    onlyEnglishDisplayNamesRule(CATALOGUE_DISPLAY_NAME_READER).check(classes);
  }

  /** The exchange classes that serve trade routes. */
  static final DescribedPredicate<JavaClass> TRADE_ROUTE_EXCHANGE =
      DescribedPredicate.describe(
          "exchange classes that serve trade routes",
          javaClass ->
              isInPackageTree(javaClass.getPackageName(), ROOT_PACKAGE + ".exchange")
                  && (javaClass.getName().contains("TradeRoute")
                      || javaClass.getName().contains("TradePlace")));

  @Test
  void tradeRouteExchangeReadsNoGameTextOfARoute() {
    assertClassFloor("tradeRouteExchangeReadsNoGameTextOfARoute", TRADE_ROUTE_EXCHANGE, 6);
    assertThat(
            classes.get(TradeRouteLegPoint.class).getFields().stream()
                .filter(field -> field.isAnnotatedWith(GameText.class))
                .map(JavaField::getName))
        .as("the names of a place on the way are game texts (REQ-TXCH-006)")
        .containsExactlyInAnyOrder("name", "nameDe");
    outboundIntegrationsNeverReadAGameTextOrGameMediaRule(TRADE_ROUTE_EXCHANGE).check(classes);
  }

  static ArchRule outboundIntegrationsNeverReadAGameTextOrGameMediaRule(
      DescribedPredicate<JavaClass> selection) {
    return noClasses()
        .that(selection)
        .should()
        .callMethodWhere(
            DescribedPredicate.describe(
                "the getter of a @GameText or @GameMedia field",
                ArchitectureTest::readsGameContent))
        .because(
            "REQ-XCH-050: game texts and game media never leave the Basetool to a third party");
  }

  static ArchRule onlyEnglishDisplayNamesRule(DescribedPredicate<JavaClass> selection) {
    return noClasses()
        .that(selection)
        .should()
        .callMethodWhere(
            DescribedPredicate.describe(
                "the getter of a @GameText or @GameMedia field other than an English name",
                (JavaMethodCall call) ->
                    readsGameContentOtherThan(call, ENGLISH_DISPLAY_NAME_FIELDS)))
        .because(
            "REQ-XCH-050, ADR-0468: only English display names reach the member variant;"
                + " descriptions and other game texts never leave the Basetool");
  }

  /**
   * Tells whether a call reads a {@link GameText} or {@link GameMedia} field through its getter: a
   * parameterless {@code getX()}, {@code isX()} or record-style {@code x()} whose owner, or a
   * superclass of it, declares the annotated field {@code x}.
   *
   * @param call the call
   * @return {@code true} for such a getter
   */
  static boolean readsGameContent(JavaMethodCall call) {
    return readsGameContentOtherThan(call, Set.of());
  }

  /**
   * Tells whether a call reads a {@link GameText} or {@link GameMedia} field through its getter, as
   * {@link #readsGameContent(JavaMethodCall)} does, unless that field is one of the allowed ones.
   *
   * @param call the call
   * @param allowed the names of the annotated fields the caller may read
   * @return {@code true} for a getter of an annotated field not in {@code allowed}
   */
  static boolean readsGameContentOtherThan(JavaMethodCall call, Set<String> allowed) {
    if (!call.getTarget().getParameterTypes().isEmpty()) {
      return false;
    }
    String method = call.getTarget().getName();
    Set<String> candidates = new HashSet<>(Set.of(method));
    for (String prefix : List.of("get", "is")) {
      if (method.length() > prefix.length() && method.startsWith(prefix)) {
        String rest = method.substring(prefix.length());
        candidates.add(Character.toLowerCase(rest.charAt(0)) + rest.substring(1));
      }
    }
    return call.getTargetOwner().getAllFields().stream()
        .filter(field -> candidates.contains(field.getName()))
        .filter(field -> !allowed.contains(field.getName()))
        .anyMatch(field ->
            field.isAnnotatedWith(GameText.class) || field.isAnnotatedWith(GameMedia.class));
  }

  @Test
  void leafHelpersMustStayDependencyLeaves() {
    assertClassFloor("leafHelpersMustStayDependencyLeaves", LEAF_HELPERS, 136);
    leafHelpersMustStayDependencyLeavesRule(
            LEAF_HELPERS, LEAF_HELPERS.or(MODEL_CODE).or(REPOSITORY_CODE), ROOT_PACKAGE)
        .check(classes);
  }

  static ArchRule leafHelpersMustStayDependencyLeavesRule(
      DescribedPredicate<JavaClass> helpers,
      DescribedPredicate<JavaClass> allowedInside,
      String rootPackage) {
    return classes()
        .that(helpers)
        .should()
        .onlyDependOnClassesThat(
            allowedInside.or(
                DescribedPredicate.describe(
                    "lie outside " + rootPackage,
                    (JavaClass c) -> !isInPackageTree(c.getPackageName(), rootPackage))))
        .because(
            "a leaf helper may depend only on the other leaf helpers, the entity model and the"
                + " repositories, never on a service, mapper, controller or any other layer. Logic"
                + " that a mapper and a service share belongs to the module that owns it, inverted"
                + " through a small SPI there.");
  }

  @Test
  void backendPackagesShouldBeFreeOfDependencyCycles() {
    long topLevelPackages =
        classes.stream()
            .map(JavaClass::getPackageName)
            .filter(p -> p.startsWith(ROOT_PACKAGE + "."))
            .map(p -> p.substring(ROOT_PACKAGE.length() + 1).split("\\.")[0])
            .distinct()
            .count();
    assertFloor("backendPackagesShouldBeFreeOfDependencyCycles (slices)", topLevelPackages, 21);
    backendPackagesShouldBeFreeOfDependencyCyclesRule(ROOT_PACKAGE).check(classes);
  }

  static ArchRule backendPackagesShouldBeFreeOfDependencyCyclesRule(String rootPackage) {
    return slices()
        .matching(rootPackage + ".(*)..")
        .should()
        .beFreeOfCycles()
        .because(
            "backend packages must form an acyclic dependency graph (ADR-0047); invert the"
                + " dependency through a small SPI owned by the lower package instead of closing a"
                + " package cycle.");
  }

  /**
   * The layers inside each module are free of cycles (ADR-0047): a top-level package named in
   * {@link #LAYER_PACKAGE_NAMES} is a layer of the root module, any other top-level package is a
   * domain module whose sub-packages are its layers.
   */
  @Test
  void layersInsideEachModuleShouldBeFreeOfDependencyCycles() {
    Set<String> modules = layerModules(classes, ROOT_PACKAGE, LAYER_PACKAGE_NAMES);
    long layerSlices =
        classes.stream()
            .map(c -> layerModuleOf(c, ROOT_PACKAGE, LAYER_PACKAGE_NAMES))
            .filter(java.util.Objects::nonNull)
            .distinct()
            .count();
    assertFloor(
        "layersInsideEachModuleShouldBeFreeOfDependencyCycles (modules)", modules.size(), 1);
    assertFloor("layersInsideEachModuleShouldBeFreeOfDependencyCycles (layers)", layerSlices, 21);
    for (String module : modules) {
      layersInsideModuleRule(module, ROOT_PACKAGE, LAYER_PACKAGE_NAMES).check(classes);
    }
  }

  /**
   * The modules found below a root package.
   *
   * @param classes the imported classes
   * @param rootPackage the root package
   * @param layerNames the top-level package names that are layers of the root module
   * @return the module names, {@code ""} for the root module
   */
  static Set<String> layerModules(JavaClasses classes, String rootPackage, Set<String> layerNames) {
    return classes.stream()
        .map(c -> layerModuleOf(c, rootPackage, layerNames))
        .filter(java.util.Objects::nonNull)
        .map(id -> id.get(0))
        .collect(Collectors.toCollection(TreeSet::new));
  }

  /**
   * The module and layer of a class, or {@code null} for a class outside every layer.
   *
   * @param javaClass the class
   * @param rootPackage the root package
   * @param layerNames the top-level package names that are layers of the root module
   * @return a two-element list of module ({@code ""} for the root module) and layer, or {@code
   *     null}
   */
  static List<String> layerModuleOf(
      JavaClass javaClass, String rootPackage, Set<String> layerNames) {
    String pkg = javaClass.getPackageName();
    if (!pkg.startsWith(rootPackage + ".")) {
      return null;
    }
    String[] segments = pkg.substring(rootPackage.length() + 1).split("\\.");
    if (layerNames.contains(segments[0])) {
      return List.of("", segments[0]);
    }
    return List.of(segments[0], segments.length > 1 ? segments[1] : "");
  }

  static ArchRule layersInsideModuleRule(
      String module, String rootPackage, Set<String> layerNames) {
    String moduleName = module.isEmpty() ? "the root module" : "module " + module;
    return slices()
        .assignedFrom(
            new SliceAssignment() {
              @Override
              public SliceIdentifier getIdentifierOf(JavaClass javaClass) {
                List<String> id = layerModuleOf(javaClass, rootPackage, layerNames);
                if (id == null || !id.get(0).equals(module)) {
                  return SliceIdentifier.ignore();
                }
                return SliceIdentifier.of(id.get(1).isEmpty() ? "(module root)" : id.get(1));
              }

              @Override
              public String getDescription() {
                return "the layers of " + moduleName;
              }
            })
        .should()
        .beFreeOfCycles()
        .because(
            "the layers inside a module must form an acyclic dependency graph (ADR-0047); invert"
                + " the dependency through a small SPI owned by the lower layer.");
  }

  @Test
  void mapperLayerShouldNotDependOnServiceLayer() {
    assertClassFloor("mapperLayerShouldNotDependOnServiceLayer", MAPPER_CODE, 91);
    mustNotDependOnServicesRule(MAPPER_CODE)
        .because(
            "the service layer depends on mappers, so a mapper -> service edge re-creates the "
                + "mapper <-> service package cycle (ADR-0047). Invert it through a small SPI"
                + " owned by the mapper's domain.")
        .check(classes);
  }

  static ArchRule mustNotDependOnServicesRule(DescribedPredicate<JavaClass> selection) {
    return noClasses().that(selection).should().dependOnClassesThat(SERVICE_CODE);
  }

  @Test
  void integrationLayerShouldNotDependOnServiceLayer() {
    assertClassFloor("integrationLayerShouldNotDependOnServiceLayer", INTEGRATION_CODE, 2);
    mustNotDependOnServicesRule(INTEGRATION_CODE)
        .because(
            "the service layer orchestrates the integration clients, so an integration -> service "
                + "edge re-creates the integration <-> service package cycle (ADR-0047). "
                + "Orchestrators that call services belong in service.scwiki, not integration.")
        .check(classes);
  }

  @Test
  void eventLayerShouldNotDependOnServiceLayer() {
    assertClassFloor("eventLayerShouldNotDependOnServiceLayer", EVENT_CODE, 19);
    mustNotDependOnServicesRule(EVENT_CODE)
        .because(
            "event payloads are data-only, so an event -> service edge re-creates the "
                + "event <-> service package cycle (ADR-0047). Event listeners/producers belong in "
                + "the service layer.")
        .check(classes);
  }

  @Test
  void validationLayerMustStayADependencyLeaf() {
    assertClassFloor("validationLayerMustStayADependencyLeaf", VALIDATION_CODE, 5);
    validationLayerMustStayADependencyLeafRule(VALIDATION_CODE).check(classes);
  }

  static ArchRule validationLayerMustStayADependencyLeafRule(
      DescribedPredicate<JavaClass> selection) {
    return noClasses()
        .that(selection)
        .should()
        .dependOnClassesThat(MODEL_CODE.or(REPOSITORY_CODE).or(SERVICE_CODE))
        .because(
            "model.dto references the constraint annotations, so validation must stay a leaf; a"
                + " validation -> model/repository/service edge re-creates the model <-> validation"
                + " package cycle (ADR-0047). Invert through a leaf SPI like"
                + " MaterialPieceTypeLookup.");
  }

  @Test
  void controllerMethodsShouldNotExposeJpaEntitiesInGenericWrappers() {
    DescribedPredicate<JavaMethod> selection = publicMethodsOf(CONTROLLER_CODE);
    assertMethodFloor(
        "controllerMethodsShouldNotExposeJpaEntitiesInGenericWrappers", selection, 708);
    controllerMethodsShouldNotExposeJpaEntitiesInGenericWrappersRule(selection).check(classes);
  }

  static ArchRule controllerMethodsShouldNotExposeJpaEntitiesInGenericWrappersRule(
      DescribedPredicate<JavaMethod> selection) {
    return methods()
        .that(selection)
        .should(notReturnAnEntityInsideAGenericWrapper())
        .because(
            "Controllers must wrap DTOs, never JPA entities, even when the entity is "
                + "tucked inside ResponseEntity<…>/Page<…>/List<…>/Optional<…>/etc.");
  }

  @Test
  void mutatingServiceMethodsInReadOnlyClassesNeedExplicitTransactional() {
    assertClassFloor(
        "mutatingServiceMethodsInReadOnlyClassesNeedExplicitTransactional",
        SERVICE_CODE.or(EXCHANGE_NON_WEB).or(BANK_NON_WEB),
        484);
    mutatingServiceMethodsInReadOnlyClassesRule().check(classes);
  }

  static ArchRule mutatingServiceMethodsInReadOnlyClassesRule() {
    return classes()
        .that(SERVICE_CODE.or(EXCHANGE_NON_WEB).or(BANK_NON_WEB))
        .should(declareTransactionalForMutatingMethodsWhenClassIsReadOnly())
        .because(
            "A class-level @Transactional(readOnly = true) silently propagates to every "
                + "method — mutating operations must explicitly override it with their own "
                + "@Transactional, otherwise the write happens in a read-only transaction.");
  }

  @Test
  void repositoriesMustNotDeclareNoArgFindAll() {
    DescribedPredicate<JavaMethod> selection = methodsOf(REPOSITORY_CODE);
    assertMethodFloor("repositoriesMustNotDeclareNoArgFindAll", selection, 705);
    repositoriesMustNotDeclareNoArgFindAllRule(selection).check(classes);
  }

  static ArchRule repositoriesMustNotDeclareNoArgFindAllRule(
      DescribedPredicate<JavaMethod> selection) {
    return methods()
        .that(selection)
        .should(notBeANoArgFindAll())
        .because(
            "Repositories must not override no-arg findAll() (M-9 from the performance "
                + "audit). Use findAll(Pageable) or a scoped query method instead.");
  }

  @Test
  void writeEndpointsMustDeclareAnAuthorisationAnnotation() {
    DescribedPredicate<JavaMethod> selection =
        publicMethodsOf(CONTROLLER_CODE)
            .and(
                annotatedWithAnyOf(
                    PostMapping.class,
                    PutMapping.class,
                    DeleteMapping.class,
                    PatchMapping.class,
                    RequestMapping.class));
    assertMethodFloor("writeEndpointsMustDeclareAnAuthorisationAnnotation", selection, 330);
    endpointsMustDeclareAnAuthorisationAnnotationRule(selection)
        .because(
            "Every state-changing HTTP endpoint must carry an explicit @PreAuthorize "
                + "(either method-level or class-level). For deliberately public endpoints "
                + "use @PreAuthorize(\"permitAll()\") so the auth contract stays visible "
                + "next to the handler instead of buried in SecurityConfig.")
        .check(classes);
  }

  /**
   * Staffel-scoped aggregate services must inject {@code AuthHelperService} or an org-unit scope
   * service, so their data cannot leak across org units.
   */
  @Test
  void staffelScopedServicesMustWireOwnerScopeOrAuthHelper() {
    DescribedPredicate<JavaClass> selection = classesIn(STAFFEL_SCOPED_SERVICES);
    assertClassFloor("staffelScopedServicesMustWireOwnerScopeOrAuthHelper", selection, 12);
    staffelScopedServicesMustWireAScopeGuardRule(selection, SCOPE_GUARDS).check(classes);
  }

  static ArchRule staffelScopedServicesMustWireAScopeGuardRule(
      DescribedPredicate<JavaClass> selection, Set<Class<?>> guards) {
    Set<String> guardNames = guards.stream().map(Class::getName).collect(Collectors.toSet());
    return classes()
        .that(selection)
        .should(
            new ArchCondition<>("inject one of " + guardNames) {
              @Override
              public void check(JavaClass javaClass, ConditionEvents events) {
                boolean hasIt =
                    javaClass.getFields().stream()
                        .map(f -> f.getRawType().getFullName())
                        .anyMatch(guardNames::contains);
                if (!hasIt) {
                  events.add(
                      SimpleConditionEvent.violated(
                          javaClass,
                          javaClass.getName()
                              + " is in the staffel-scoped service list but injects none of "
                              + guardNames
                              + " - that means it cannot enforce the multi-tenant filter /"
                              + " org-unit stamp."));
                }
              }
            });
  }

  /**
   * Mission endpoints whose gate admits members below Logistician and return a PII-carrying mission
   * DTO must call a {@code cleanup…ForPeer} helper (REQ-SEC-007).
   */
  @Test
  void peerReadableMissionEndpointsMustRedactPii() {
    DescribedPredicate<JavaMethod> selection = peerReadableEndpoints(MISSION_PII_CARRYING_DTOS);
    assertMethodFloor("peerReadableMissionEndpointsMustRedactPii", selection, 19);
    peerReadableMissionEndpointsMustRedactPiiRule(selection, MISSION_PII_CARRYING_DTOS)
        .check(classes);
  }

  static DescribedPredicate<JavaMethod> peerReadableEndpoints(Set<Class<?>> piiDtos) {
    return publicMethodsOf(CONTROLLER_CODE)
        .and(hasPeerReachableGate())
        .and(
            DescribedPredicate.describe(
                "return a PII-carrying DTO, or a known generic wrapper of one",
                (JavaMethod m) -> !protectedDtosOf(m, piiDtos).isEmpty()));
  }

  static ArchRule peerReadableMissionEndpointsMustRedactPiiRule(
      DescribedPredicate<JavaMethod> selection, Set<Class<?>> piiDtos) {
    return methods()
        .that(selection)
        .should(callOneOfTheGuestRedactionHelpers(piiDtos))
        .because(
            "Mission endpoints reachable by a member below Logistician must apply "
                + "cleanupMissionForPeer or cleanupParticipantForPeer before returning "
                + "(REQ-SEC-007) — audit finding C-1: addParticipantPublic / addParticipantSlim "
                + "leaked full participant emails and real names because the redaction pass was"
                + " skipped on the write paths.");
  }

  static DescribedPredicate<JavaMethod> bodyAcceptingWrites() {
    return publicMethodsOf(CONTROLLER_CODE)
        .and(annotatedWithAnyOf(PostMapping.class, PutMapping.class, PatchMapping.class));
  }

  /** The Mission write requests must not declare server-managed components (audit finding C-4). */
  @Test
  void missionWriteRequestDtosMustNotCarryServerManagedFields() {
    DescribedPredicate<JavaClass> selection = classesIn(MISSION_WRITE_REQUESTS);
    assertClassFloor("missionWriteRequestDtosMustNotCarryServerManagedFields", selection, 2);
    missionWriteRequestDtosRule(selection).check(classes);
  }

  static ArchRule missionWriteRequestDtosRule(DescribedPredicate<JavaClass> selection) {
    return classes()
        .that(selection)
        .should(
            new ArchCondition<JavaClass>(
                "not declare any server-managed record component (owningSquadron, owner, parent,"
                    + " …)") {
              @Override
              public void check(JavaClass clazz, ConditionEvents events) {
                clazz.getFields().stream()
                    .filter(f -> !f.getModifiers().contains(JavaModifier.STATIC))
                    .map(JavaField::getName)
                    .filter(FORBIDDEN_MISSION_REQUEST_COMPONENTS::contains)
                    .forEach(name ->
                        events.add(
                            SimpleConditionEvent.violated(
                                clazz,
                                clazz.getFullName()
                                    + " declares record component `"
                                    + name
                                    + "` — that field is server-managed (audit finding C-4)."
                                    + " Stamp it inside MissionService, not from the request"
                                    + " body. If it is legitimately client-supplied, carve it"
                                    + " out of FORBIDDEN_MISSION_REQUEST_COMPONENTS and give"
                                    + " the reason in the commit message and the PR.")));
              }
            })
        .because(
            "MissionService.createMission / addSubMission stamp owner / owningSquadron / parent"
                + " from the authenticated principal and the path-resolved parent — never from the"
                + " request body. The request records must not grow components for those concerns"
                + " or the squadron-stamp-forgery vector returns. See audit finding C-4.");
  }

  /**
   * The {@code participants} collection of {@code Mission} must keep
   * {@code @OptimisticLock(excluded = true)}, so concurrent signups never bump the mission version
   * and 409.
   */
  @Test
  void missionParticipantsCollectionMustExcludeOptimisticLock() {
    assertClassFloor(
        "missionParticipantsCollectionMustExcludeOptimisticLock",
        classesIn(Set.of(Mission.class)),
        1);
    missionParticipantsCollectionRule(Mission.class).check(classes);
  }

  static ArchRule missionParticipantsCollectionRule(Class<?> mission) {
    return classes()
        .that(classesIn(Set.of(mission)))
        .should(missionParticipantsFieldHasOptimisticLockExcluded())
        .because(
            "Mission.participants must remain @OptimisticLock(excluded = true) so concurrent"
                + " participant signups do not bump Mission.version. Removing the annotation"
                + " re-opens 409s on parallel \"Anmelden\" clicks — see"
                + " MissionParticipantConcurrencyTest.");
  }

  /**
   * The {@code addParticipant} methods of the mission services must not call {@code
   * MissionRepository#save*}, which would dirty the mission row and cause 409s on concurrent
   * signups.
   */
  @Test
  void missionServiceAddParticipantMustNotSaveMission() {
    DescribedPredicate<JavaMethod> selection =
        addParticipantMethods(Set.of(MissionParticipantService.class));
    assertMethodFloor("missionServiceAddParticipantMustNotSaveMission", selection, 2);
    addParticipantMustNotSaveRule(selection, MissionRepository.class).check(classes);
  }

  static DescribedPredicate<JavaMethod> addParticipantMethods(Set<Class<?>> services) {
    services.forEach(s -> methodName(s, "addParticipant"));
    return methodsOf(classesIn(services))
        .and(
            DescribedPredicate.describe(
                "are named addParticipant", m -> m.getName().equals("addParticipant")));
  }

  static ArchRule addParticipantMustNotSaveRule(
      DescribedPredicate<JavaMethod> selection, Class<?> missionRepository) {
    return methods()
        .that(selection)
        .should(notCallSaveOn(missionRepository))
        .because(
            "MissionParticipantService.addParticipant, which MissionController calls directly,"
                + " must not bump Mission.version under concurrent signups — calling"
                + " missionRepository.save(mission) inside the flow would dirty the parent row and"
                + " re-open 409s on parallel \"Anmelden\" clicks. Persist the new participant via"
                + " missionParticipantRepository.save(participant) and let Hibernate's cascade"
                + " handle the rest. See MissionParticipantConcurrencyTest.");
  }

  /**
   * Every SC Wiki sync service next to {@code ScWikiClient} must inject {@code ScWikiClient},
   * unless listed in {@link #SCWIKI_CLIENT_INJECTION_EXEMPT}.
   */
  @Test
  void scWikiIntegrationClassesMustWireScWikiClient() {
    DescribedPredicate<JavaClass> selection =
        DescribedPredicate.describe(
            "the SC Wiki sync services",
            c ->
                c.isTopLevelClass()
                    && c.getPackageName().equals(ScWikiClient.class.getPackageName())
                    && c.getSimpleName().matches("ScWiki\\w+SyncService"));
    assertClassFloor("scWikiIntegrationClassesMustWireScWikiClient", selection, 5);
    scWikiIntegrationClassesMustWireTheClientRule(
            selection, ScWikiClient.class, SCWIKI_CLIENT_INJECTION_EXEMPT)
        .check(classes);
  }

  static ArchRule scWikiIntegrationClassesMustWireTheClientRule(
      DescribedPredicate<JavaClass> selection, Class<?> client, Set<Class<?>> exempt) {
    return classes()
        .that(selection)
        .should(
            new ArchCondition<JavaClass>("be " + client.getSimpleName() + " or inject it") {
              @Override
              public void check(JavaClass javaClass, ConditionEvents events) {
                if (!javaClass.isTopLevelClass()
                    || javaClass.isEquivalentTo(client)
                    || exempt.stream().anyMatch(javaClass::isEquivalentTo)) {
                  return;
                }
                boolean injectsClient =
                    javaClass.getFields().stream()
                        .anyMatch(f -> f.getRawType().isEquivalentTo(client));
                if (!injectsClient) {
                  events.add(
                      SimpleConditionEvent.violated(
                          javaClass,
                          javaClass.getName()
                              + " lives beside "
                              + client.getSimpleName()
                              + " but does not inject it. Either depend on the shared HTTP client"
                              + " or move the class to a different package (e.g."
                              + " service.scwiki)."));
                }
              }
            });
  }

  /**
   * No model class outside {@link #SQUADRON_ID_COLUMN_GRANDFATHERED} may map
   * {@code @JoinColumn(name = "squadron_id")}; new aggregates use {@code owning_squadron_id} or
   * {@code owning_org_unit_id}.
   */
  @Test
  void noNewJoinColumnReferencingSquadronIdOutsideGrandfatheredEntities() {
    DescribedPredicate<JavaClass> selection = nonInterfaces(MODEL_CODE);
    assertClassFloor(
        "noNewJoinColumnReferencingSquadronIdOutsideGrandfatheredEntities", selection, 120);
    noSquadronIdJoinColumnRule(selection, SQUADRON_ID_COLUMN_GRANDFATHERED).check(classes);
  }

  static DescribedPredicate<JavaClass> nonInterfaces(DescribedPredicate<JavaClass> selection) {
    return selection.and(
        DescribedPredicate.describe("are not interfaces", (JavaClass c) -> !c.isInterface()));
  }

  static ArchRule noSquadronIdJoinColumnRule(
      DescribedPredicate<JavaClass> selection, Set<Class<?>> grandfathered) {
    return classes()
        .that(selection)
        .should(
            new ArchCondition<JavaClass>(
                "not declare any @JoinColumn(name = \"squadron_id\") field outside the"
                    + " grandfathered legacy entities") {
              @Override
              public void check(JavaClass javaClass, ConditionEvents events) {
                if (grandfathered.stream().anyMatch(javaClass::isEquivalentTo)) {
                  return;
                }
                for (JavaField field : javaClass.getFields()) {
                  if (!field.isAnnotatedWith(JoinColumn.class)) {
                    continue;
                  }
                  String name =
                      field
                          .getAnnotationOfType(JoinColumn.class.getName())
                          .tryGetExplicitlyDeclaredProperty("name")
                          .map(Object::toString)
                          .orElse("");
                  if ("squadron_id".equals(name)) {
                    events.add(
                        SimpleConditionEvent.violated(
                            field,
                            javaClass.getFullName()
                                + "#"
                                + field.getName()
                                + " uses @JoinColumn(name = \"squadron_id\") — that column name"
                                + " is on the destructive-cleanup drop list"
                                + " (SPEZIALKOMMANDO_PLAN.md §4 R3). Use owning_squadron_id"
                                + " (legacy mirror) or owning_org_unit_id (new column) on new"
                                + " staffel-scoped aggregates. Only the grandfathered legacy"
                                + " entities in SQUADRON_ID_COLUMN_GRANDFATHERED may use this"
                                + " column name; a new entry needs its reason in the commit"
                                + " message and the PR."));
                  }
                }
              }
            });
  }

  /**
   * REQ-BANK-019 (season independence): no bank class may depend on the mission, operation,
   * job-order, price-line or season aggregates.
   */
  @Test
  void bankClassesMustStaySeasonAndProfitIndependent() {
    assertClassFloor("bankClassesMustStaySeasonAndProfitIndependent", BANK_DOMAIN, 121);
    assertClassFloor(
        "bankClassesMustStaySeasonAndProfitIndependent (targets)",
        profitFlowTypes(ROOT_PACKAGE),
        149);
    bankClassesMustStaySeasonAndProfitIndependentRule(ROOT_PACKAGE).check(classes);
  }

  static DescribedPredicate<JavaClass> profitFlowTypes(String rootPackage) {
    return DescribedPredicate.describe(
        "mission/operation/job-order/price-line/season aggregates (REQ-BANK-019)",
        (JavaClass input) ->
            isInPackageTree(input.getPackageName(), rootPackage)
                && (PROFIT_FLOW_NAME_PREFIXES.stream()
                        .anyMatch(p -> outermost(input).getSimpleName().startsWith(p))
                    || PROFIT_FLOW_DOMAINS.stream().anyMatch(d -> inDomain(d).test(input))));
  }

  static ArchRule bankClassesMustStaySeasonAndProfitIndependentRule(String rootPackage) {
    return noClasses()
        .that(bankDomain(rootPackage))
        .should()
        .dependOnClassesThat(profitFlowTypes(rootPackage))
        .because(
            "the bank has no coupling to seasons, price lines or profit flows (REQ-BANK-019);"
                + " integrations require a spec change first");
  }

  /**
   * No bank class may use an org-unit scope service; bank authorization depends only on the bank
   * roles and grants (REQ-BANK-008).
   */
  @Test
  void bankClassesMustNotConsultOrgUnitScope() {
    assertClassFloor("bankClassesMustNotConsultOrgUnitScope", BANK_DOMAIN, 121);
    for (Class<?> scopeType : ORG_UNIT_SCOPE_TYPES) {
      bankClassesMustNotConsultOrgUnitScopeRule(scopeType, ROOT_PACKAGE).check(classes);
    }
  }

  static ArchRule bankClassesMustNotConsultOrgUnitScopeRule(
      Class<?> ownerScope, String rootPackage) {
    return noClasses()
        .that(bankDomain(rootPackage))
        .should()
        .dependOnClassesThat()
        .belongToAnyOf(ownerScope)
        .because(
            "bank gates are independent of org-unit membership in both directions"
                + " (REQ-BANK-008); only bank roles and bank_account_grant rows decide");
  }

  /**
   * Every production class named after the bank is classified: a bank class, the org-unit side, the
   * exchange side, the explicit Order integration boundary, or the bank module package.
   */
  @Test
  void everyBankNamedClassIsClassified() {
    DescribedPredicate<JavaClass> selection =
        DescribedPredicate.describe(
            "top-level classes named after the bank",
            (JavaClass c) -> c.isTopLevelClass() && c.getSimpleName().contains("Bank"));
    assertClassFloor("everyBankNamedClassIsClassified", selection, 130);
    everyBankNamedClassIsClassifiedRule(selection).check(classes);
  }

  static ArchRule everyBankNamedClassIsClassifiedRule(DescribedPredicate<JavaClass> selection) {
    return classes()
        .that(selection)
        .should(
            new ArchCondition<JavaClass>(
                "be a registered bank class or a classified org-unit, exchange or Order boundary"
                    + " class") {
              @Override
              public void check(JavaClass javaClass, ConditionEvents events) {
                if (BANK_DOMAIN.test(javaClass)
                    || EXCHANGE_DOMAIN.test(javaClass)
                    || BANK_ORDER_BOUNDARY.stream().anyMatch(javaClass::isEquivalentTo)
                    || ORG_UNIT_BANK_SIDE.stream().anyMatch(javaClass::isEquivalentTo)) {
                  return;
                }
                events.add(
                    SimpleConditionEvent.violated(
                        javaClass,
                        javaClass.getName()
                            + " is named after the bank and needs explicit domain classification"
                            + " (REQ-BANK-008, REQ-BANK-019, ADR-0357)."));
              }
            });
  }

  /**
   * {@code OrgUnitCascadeService} must not consult the security context, so the cascading scope is
   * a pure function of memberships and hierarchy and can never yield an admin scope (REQ-ORG-015).
   */
  @Test
  void cascadeServiceMustNotConsultTheSecurityContext() {
    assertClassFloor(
        "cascadeServiceMustNotConsultTheSecurityContext",
        classesIn(Set.of(OrgUnitCascadeService.class)),
        1);
    mustNotDependOnRule(OrgUnitCascadeService.class, AuthHelperService.class)
        .because(
            "the cascading-scope expansion must be a pure function of memberships + hierarchy and"
                + " must never branch on admin status, so it can never route an OL/Bereich"
                + " principal through adminAllScope / isAdmin (epic #692, REQ-ORG-015 hard"
                + " invariant)")
        .check(classes);
  }

  static ArchRule mustNotDependOnRule(Class<?> subject, Class<?> forbidden) {
    return noClasses()
        .that(classesIn(Set.of(subject)))
        .should()
        .dependOnClassesThat()
        .belongToAnyOf(forbidden);
  }

  /**
   * {@code OrgRoleManagementSecurityService} must not depend on an org-unit scope service, so
   * delegated appointment verdicts use only the caller's own membership ranks and the hierarchy
   * (REQ-ROLE-004).
   */
  @Test
  void delegatedRoleAuthoriserMustNotConsultOwnerScope() {
    assertClassFloor(
        "delegatedRoleAuthoriserMustNotConsultOwnerScope",
        classesIn(Set.of(OrgRoleManagementSecurityService.class)),
        1);
    for (Class<?> scopeType : ORG_UNIT_SCOPE_TYPES) {
      mustNotDependOnRule(OrgRoleManagementSecurityService.class, scopeType)
          .because(
              "the delegated appointment verdict must read only the caller's own membership ranks"
                  + " + the persisted hierarchy, never the admin-pin / admin-all / cascading scope"
                  + " the org-unit scope services carry (epic #800, REQ-ROLE-004 no-self-promotion"
                  + " / no-admin invariant)")
          .check(classes);
    }
  }

  /** Keeps active-org-unit scoping at the org-unit Bank and linked Order composition boundaries. */
  @Test
  void orgUnitAwareBankSeamsAreContainedToAdapters() {
    DescribedPredicate<JavaClass> selection =
        ORG_UNIT_SCOPE_TYPES.stream()
            .map(scopeType -> bridgesOrgUnitScopeAndTheBank(scopeType, BANK_DOMAIN))
            .reduce((left, right) -> left.or(right))
            .orElseThrow();
    assertClassFloor("orgUnitAwareBankSeamsAreContainedToAdapters", selection, 2);
    orgUnitAwareBankSeamRule(
            selection, Set.of(OrgUnitBankAccessService.class, AuecBankComposition.class))
        .check(classes);
  }

  /**
   * The controllers that serve the org-unit-facing bank surface: web controllers whose class-level
   * mapping lies under {@link #ORG_UNIT_BANK_PREFIX}, whichever package holds them.
   */
  static final DescribedPredicate<JavaClass> ORG_UNIT_BANK_CONTROLLERS =
      DescribedPredicate.describe(
          "org-unit bank controllers (class mapping under " + ORG_UNIT_BANK_PREFIX + ")",
          c ->
              WEB_CONTROLLERS.test(c)
                  && c.tryGetAnnotationOfType(RequestMapping.class)
                      .map(mapping ->
                          Stream.concat(
                                  Arrays.stream(mapping.value()), Arrays.stream(mapping.path()))
                              .anyMatch(path -> path.startsWith(ORG_UNIT_BANK_PREFIX)))
                      .orElse(false));

  /**
   * The org-unit-facing bank surface is served by controllers registered on the org-unit side that
   * reach the bank only through the seam (REQ-BANK-008, REQ-BANK-021, ADR-0020).
   */
  @Test
  void theOrgUnitBankPrefixIsServedBySeamControllersOnly() {
    assertClassFloor(
        "theOrgUnitBankPrefixIsServedBySeamControllersOnly", ORG_UNIT_BANK_CONTROLLERS, 1);
    orgUnitBankControllersAreOnTheOrgUnitSideRule(ORG_UNIT_BANK_CONTROLLERS, ORG_UNIT_BANK_SIDE)
        .check(classes);
    orgUnitBankControllersRelayOnlyToTheSeamRule(ORG_UNIT_BANK_CONTROLLERS, BANK_DOMAIN)
        .check(classes);
  }

  static ArchRule orgUnitBankControllersAreOnTheOrgUnitSideRule(
      DescribedPredicate<JavaClass> controllers, Set<Class<?>> orgUnitSide) {
    return classes()
        .that(controllers)
        .should(
            new ArchCondition<JavaClass>("be registered on the org-unit side of the bank") {
              @Override
              public void check(JavaClass javaClass, ConditionEvents events) {
                if (orgUnitSide.stream().noneMatch(javaClass::isEquivalentTo)) {
                  events.add(
                      SimpleConditionEvent.violated(
                          javaClass,
                          javaClass.getName()
                              + " serves the org-unit bank prefix but is not in"
                              + " ORG_UNIT_BANK_SIDE."));
                }
              }
            })
        .because(
            "a controller under the org-unit bank prefix is registered on the org-unit side, so the"
                + " bank rules classify it (REQ-BANK-008)");
  }

  static ArchRule orgUnitBankControllersRelayOnlyToTheSeamRule(
      DescribedPredicate<JavaClass> controllers, DescribedPredicate<JavaClass> bank) {
    return noClasses()
        .that(controllers)
        .should()
        .dependOnClassesThat(SERVICES.and(bank).as("a bank-domain service"))
        .because(
            "the org-unit bank surface is decided in OrgUnitBankAccessService alone; a bank-domain"
                + " service behind it would skip the scoping (ADR-0020)");
  }

  /**
   * Classes outside the bank that depend both on the org-unit scope and on a bank class.
   *
   * @param ownerScope the org-unit scope service
   * @param bank the bank domain
   * @return the predicate
   */
  static DescribedPredicate<JavaClass> bridgesOrgUnitScopeAndTheBank(
      Class<?> ownerScope, DescribedPredicate<JavaClass> bank) {
    return DescribedPredicate.describe(
        "depend on both " + ownerScope.getSimpleName() + " and a bank class",
        (JavaClass input) -> {
          boolean dependsOnOwnerScope = false;
          boolean dependsOnTheBank = false;
          for (Dependency dependency : input.getDirectDependenciesFromSelf()) {
            JavaClass target = dependency.getTargetClass();
            dependsOnOwnerScope |= target.isEquivalentTo(ownerScope);
            dependsOnTheBank |= bank.test(target);
          }
          return dependsOnOwnerScope && dependsOnTheBank;
        });
  }

  static ArchRule orgUnitAwareBankSeamRule(
      DescribedPredicate<JavaClass> selection, Set<Class<?>> bridges) {
    return classes()
        .that(selection)
        .should(
            new ArchCondition<JavaClass>("be an approved Bank scope adapter") {
              @Override
              public void check(JavaClass type, ConditionEvents events) {
                if (!classesIn(bridges).test(type)) {
                  events.add(SimpleConditionEvent.violated(type, type.getName()));
                }
              }
            })
        .because("only Bank adapters may bridge org-unit scope into Bank (ADR-0020, ADR-0357)");
  }

  /**
   * The bank ledger repositories stay insert-only (REQ-BANK-004): they declare no
   * {@code @Modifying} methods, and no production class calls their {@code delete*} methods.
   */
  @Test
  void bankLedgerRepositoriesMustStayInsertOnly() {
    DescribedPredicate<JavaMethod> selection =
        ledgerMethods(LEDGER_REPOSITORIES, APPROVED_LEDGER_MUTATIONS);
    assertMethodFloor("bankLedgerRepositoriesMustStayInsertOnly", selection, 21);
    assertClassFloor(
        "bankLedgerRepositoriesMustStayInsertOnly (callers)",
        DescribedPredicate.alwaysTrue(),
        WHOLE_BACKEND_FLOOR);
    bankLedgerRepositoriesMustStayInsertOnlyRule(selection, LEDGER_REPOSITORIES).check(classes);
  }

  static DescribedPredicate<JavaMethod> ledgerMethods(
      Set<Class<?>> ledgerRepositories, Set<String> approvedMutations) {
    return methodsOf(classesIn(ledgerRepositories))
        .and(
            DescribedPredicate.describe(
                "are not an approved ledger mutation",
                (JavaMethod m) ->
                    !approvedMutations.contains(m.getOwner().getFullName() + "." + m.getName())));
  }

  static ArchRule bankLedgerRepositoriesMustStayInsertOnlyRule(
      DescribedPredicate<JavaMethod> selection, Set<Class<?>> ledgerRepositories) {
    Set<String> names = ledgerRepositories.stream().map(Class::getName).collect(Collectors.toSet());
    return CompositeArchRule.of(
            noMethods()
                .that(selection)
                .should()
                .beAnnotatedWith(Modifying.class)
                .because(
                    "ledger rows are insert-only (ADR-0010) — no UPDATE/DELETE query may exist"))
        .and(
            noClasses()
                .should()
                .callMethodWhere(
                    DescribedPredicate.describe(
                        "a delete method on a bank ledger repository (append-only, ADR-0010)",
                        (JavaMethodCall input) ->
                            names.contains(input.getTargetOwner().getFullName())
                                && input.getTarget().getName().startsWith("delete")))
                .because("corrections are REVERSAL transactions, never deletes (REQ-BANK-004)"));
  }

  /**
   * A layer: classes of a role, the classes nested in them, and the package tree of a legacy
   * package, so today's package is still covered and a role class stays covered wherever it moves.
   *
   * @param name the layer's name
   * @param role the role predicate
   * @param legacyPackage the layer's legacy package below the root package, or {@code null}
   * @return the layer predicate
   */
  static DescribedPredicate<JavaClass> layer(
      String name, DescribedPredicate<JavaClass> role, @Nullable String legacyPackage) {
    String anchorPackage = legacyPackage == null ? null : ROOT_PACKAGE + "." + legacyPackage;
    return DescribedPredicate.describe(
        "are "
            + name
            + " ("
            + role.getDescription()
            + ", the classes nested in them, or the"
            + " package tree of "
            + (legacyPackage == null ? "no legacy package" : "the legacy package " + legacyPackage)
            + ")",
        c ->
            role.test(c)
                || role.test(outermost(c))
                || (anchorPackage != null && isInPackageTree(c.getPackageName(), anchorPackage)));
  }

  /**
   * The classes in the package tree of an anchor class.
   *
   * @param name the description
   * @param anchor the anchor class
   * @return the predicate
   */
  static DescribedPredicate<JavaClass> packageTreeOf(String name, Class<?> anchor) {
    String anchorPackage = anchor.getPackageName();
    return DescribedPredicate.describe(
        "are " + name + " (the package tree of " + anchor.getSimpleName() + ")",
        c -> isInPackageTree(c.getPackageName(), anchorPackage));
  }

  /**
   * The bank domain below a root package: the {@code bank} package tree without the {@link
   * #ORG_UNIT_BANK_SIDE}, plus the classes of {@link #BANK_CLASSES} and the classes nested in
   * either; generated mapper implementations lie in the package tree.
   *
   * @param rootPackage the root package whose {@code bank} package is the bank module
   * @return the predicate
   */
  static DescribedPredicate<JavaClass> bankDomain(String rootPackage) {
    String bankPackage = rootPackage + ".bank";
    DescribedPredicate<JavaClass> bankModule =
        DescribedPredicate.describe(
            "are in the bank module package tree",
            c -> isInPackageTree(c.getPackageName(), bankPackage));
    return bankModule
        .and(not(nestedInAnyOf("the org-unit side of the bank", ORG_UNIT_BANK_SIDE)))
        .or(nestedInAnyOf("the registered bank classes", BANK_CLASSES));
  }

  /**
   * Classes whose package has a segment of the given domain name.
   *
   * @param domain the package segment
   * @return the predicate
   */
  static DescribedPredicate<JavaClass> inDomain(String domain) {
    return DescribedPredicate.describe(
        "are in the " + domain + " domain (a package segment named " + domain + ")",
        c -> Arrays.asList(c.getPackageName().split("\\.")).contains(domain));
  }

  /**
   * The given classes and the classes nested in them.
   *
   * @param name the description
   * @param types the classes
   * @return the predicate
   */
  static DescribedPredicate<JavaClass> nestedInAnyOf(String name, Set<Class<?>> types) {
    Set<String> names = types.stream().map(Class::getName).collect(Collectors.toSet());
    return DescribedPredicate.describe(
        "are " + name + " or nested in them", c -> names.contains(outermost(c).getName()));
  }

  /**
   * The MapStruct-generated implementations of the given mapper types.
   *
   * @param types the classes whose {@code @Mapper} members count
   * @return the predicate
   */
  static DescribedPredicate<JavaClass> generatedImplementationsOf(Set<Class<?>> types) {
    Set<String> names = types.stream().map(Class::getName).collect(Collectors.toSet());
    return DescribedPredicate.describe(
        "are generated implementations of the registered mappers",
        c ->
            Stream.concat(c.getAllRawInterfaces().stream(), c.getAllRawSuperclasses().stream())
                .anyMatch(s -> names.contains(s.getName()) && s.isAnnotatedWith(Mapper.class)));
  }

  /**
   * Exactly the given classes, named by class literal.
   *
   * @param types the classes
   * @return the predicate
   */
  static DescribedPredicate<JavaClass> classesIn(Set<Class<?>> types) {
    Set<String> names = types.stream().map(Class::getName).collect(Collectors.toSet());
    return DescribedPredicate.describe(
        "are one of " + types.stream().map(Class::getSimpleName).sorted().toList(),
        c -> names.contains(c.getName()));
  }

  static DescribedPredicate<JavaMethod> methodsOf(DescribedPredicate<? super JavaClass> owners) {
    return DescribedPredicate.describe(
        "are declared in classes that " + owners.getDescription(), m -> owners.test(m.getOwner()));
  }

  static DescribedPredicate<JavaMethod> publicMethodsOf(
      DescribedPredicate<? super JavaClass> owners) {
    return methodsOf(owners)
        .and(
            DescribedPredicate.describe(
                "are public", (JavaMethod m) -> m.getModifiers().contains(JavaModifier.PUBLIC)));
  }

  @SafeVarargs
  static DescribedPredicate<JavaMethod> annotatedWithAnyOf(
      Class<? extends java.lang.annotation.Annotation>... annotations) {
    return DescribedPredicate.describe(
        "are annotated with any of "
            + Arrays.stream(annotations).map(Class::getSimpleName).toList(),
        m -> Arrays.stream(annotations).anyMatch(m::isAnnotatedWith));
  }

  static JavaClass outermost(JavaClass javaClass) {
    JavaClass current = javaClass;
    while (current.getEnclosingClass().isPresent()) {
      current = current.getEnclosingClass().get();
    }
    return current;
  }

  /**
   * The classes in the {@code api.events} package tree of any module directly below a root package.
   *
   * @param name the description
   * @param rootPackage the root package whose top-level packages are the modules
   * @return the predicate
   */
  static DescribedPredicate<JavaClass> moduleApiEventsCode(String name, String rootPackage) {
    return DescribedPredicate.describe(
        "are " + name + " (the api.events package tree of every module below " + rootPackage + ")",
        c -> {
          String pkg = c.getPackageName();
          if (!pkg.startsWith(rootPackage + ".")) {
            return false;
          }
          String[] segments = pkg.substring(rootPackage.length() + 1).split("\\.");
          return segments.length >= 3 && segments[1].equals("api") && segments[2].equals("events");
        });
  }

  static boolean isInPackageTree(String packageName, String root) {
    return packageName.equals(root) || packageName.startsWith(root + ".");
  }

  /**
   * The Spring bean name of a class: its explicit {@code @Service}/{@code @Component} value, else
   * the decapitalised simple name.
   *
   * @param type the bean class
   * @return the bean name a SpEL expression refers to it by
   */
  static String beanName(Class<?> type) {
    Service service = type.getAnnotation(Service.class);
    if (service != null && !service.value().isEmpty()) {
      return service.value();
    }
    Component component = type.getAnnotation(Component.class);
    if (component != null && !component.value().isEmpty()) {
      return component.value();
    }
    String simple = type.getSimpleName();
    return Character.toLowerCase(simple.charAt(0)) + simple.substring(1);
  }

  /**
   * Resolves a public method by class literal and name, failing loudly when it is gone.
   *
   * @param owner the declaring class
   * @param name the method name
   * @param parameterTypes the parameter types
   * @return the method
   */
  static Method method(Class<?> owner, String name, Class<?>... parameterTypes) {
    try {
      return owner.getMethod(name, parameterTypes);
    } catch (NoSuchMethodException e) {
      throw new IllegalStateException(
          "architecture rule key " + owner.getName() + "." + name + " no longer resolves", e);
    }
  }

  /**
   * Returns a method name after checking the class declares a method of that name, so a renamed
   * method fails the build instead of silently disarming a rule.
   *
   * @param owner the class
   * @param name the method name
   * @return {@code name}
   */
  static String methodName(Class<?> owner, String name) {
    boolean present =
        Stream.concat(Arrays.stream(owner.getMethods()), Arrays.stream(owner.getDeclaredMethods()))
            .anyMatch(m -> m.getName().equals(name));
    if (!present) {
      throw new IllegalStateException(
          "architecture rule key " + owner.getName() + "." + name + " no longer resolves");
    }
    return name;
  }

  static long countClasses(JavaClasses classes, DescribedPredicate<? super JavaClass> selection) {
    return classes.stream().filter(JavaClass::isTopLevelClass).filter(selection).count();
  }

  static long countMethods(JavaClasses classes, DescribedPredicate<? super JavaMethod> selection) {
    return classes.stream().flatMap(c -> c.getMethods().stream()).filter(selection).count();
  }

  static long countFields(JavaClasses classes, DescribedPredicate<? super JavaField> selection) {
    return classes.stream().flatMap(c -> c.getFields().stream()).filter(selection).count();
  }

  private void assertClassFloor(
      String rule, DescribedPredicate<? super JavaClass> selection, long floor) {
    assertFloor(rule, countClasses(classes, selection), floor);
  }

  private void assertMethodFloor(
      String rule, DescribedPredicate<? super JavaMethod> selection, long floor) {
    assertFloor(rule, countMethods(classes, selection), floor);
  }

  private void assertFieldFloor(
      String rule, DescribedPredicate<? super JavaField> selection, long floor) {
    assertFloor(rule, countFields(classes, selection), floor);
  }

  /**
   * Asserts that a rule still selects at least as many elements as it did when its floor was set.
   *
   * @param rule the rule name
   * @param selected the number of elements the rule selects now
   * @param floor the minimum
   */
  static void assertFloor(String rule, long selected, long floor) {
    assertThat(selected)
        .as(
            "selection floor of %s: it selects %d elements, fewer than the %d it was set to. A"
                + " smaller selection means the rule silently checks less (a moved, renamed or"
                + " deleted class); if the shrink is deliberate, lower the floor in the same"
                + " change.",
            rule, selected, floor)
        .isGreaterThanOrEqualTo(floor);
  }

  static String preAuthorizeValue(HasAnnotations<?> element) {
    if (!element.isAnnotatedWith(PreAuthorize.class)) {
      return "";
    }
    return element
        .getAnnotationOfType(PreAuthorize.class.getName())
        .tryGetExplicitlyDeclaredProperty("value")
        .map(Object::toString)
        .orElse("");
  }

  static List<String> permitAllDeclarations(JavaClass clazz) {
    List<String> declarations = new ArrayList<>();
    if (preAuthorizeValue(clazz).contains("permitAll")) {
      declarations.add(clazz.getFullName());
    }
    for (JavaMethod method : clazz.getMethods()) {
      if (preAuthorizeValue(method).contains("permitAll")) {
        declarations.add(method.getFullName());
      }
    }
    return declarations;
  }

  static boolean matches(JavaMethod javaMethod, Method method) {
    return javaMethod.getOwner().isEquivalentTo(method.getDeclaringClass())
        && javaMethod.getName().equals(method.getName())
        && javaMethod.getRawParameterTypes().stream()
            .map(JavaClass::getName)
            .toList()
            .equals(Arrays.stream(method.getParameterTypes()).map(Class::getName).toList());
  }

  static ArchCondition<JavaClass> declarePermitAllOnlyOnTheAllowList(
      Set<Method> allowedMethods, Set<Class<?>> allowedControllers) {
    return new ArchCondition<>("declare permitAll() only on the allow-listed handlers") {
      @Override
      public void check(JavaClass clazz, ConditionEvents events) {
        boolean allowedController = allowedControllers.stream().anyMatch(clazz::isEquivalentTo);
        if (preAuthorizeValue(clazz).contains("permitAll") && !allowedController) {
          events.add(
              SimpleConditionEvent.violated(
                  clazz, clazz.getFullName() + " declares a class-level permitAll()"));
        }
        for (JavaMethod method : clazz.getMethods()) {
          if (!preAuthorizeValue(method).contains("permitAll") || allowedController) {
            continue;
          }
          if (allowedMethods.stream().noneMatch(m -> matches(method, m))) {
            events.add(
                SimpleConditionEvent.violated(
                    method, method.getFullName() + " declares permitAll() off the allow-list"));
          }
        }
      }
    };
  }

  /**
   * The condition behind {@link #toOneAssociationsAreDeclaredLazy()}: the field's {@code ManyToOne}
   * or {@code OneToOne} annotation states {@code fetch = FetchType.LAZY}.
   *
   * @return the condition
   */
  static ArchCondition<JavaField> declareFetchTypeLazy() {
    return new ArchCondition<>("declare fetch = FetchType.LAZY") {
      @Override
      public void check(JavaField field, ConditionEvents events) {
        FetchType fetch =
            field.isAnnotatedWith(ManyToOne.class)
                ? field.getAnnotationOfType(ManyToOne.class).fetch()
                : field.getAnnotationOfType(OneToOne.class).fetch();
        if (fetch != FetchType.LAZY) {
          events.add(
              SimpleConditionEvent.violated(
                  field, field.getFullName() + " is fetched " + fetch + ", not LAZY"));
        }
      }
    };
  }

  /**
   * The condition behind {@link #toManyAssociationsAreNeverFetchedEagerly()}: the field's {@code
   * OneToMany} or {@code ManyToMany} annotation does not state {@code fetch = FetchType.EAGER}.
   *
   * @return the condition
   */
  static ArchCondition<JavaField> notBeFetchedEagerly() {
    return new ArchCondition<>("not declare fetch = FetchType.EAGER") {
      @Override
      public void check(JavaField field, ConditionEvents events) {
        FetchType fetch =
            field.isAnnotatedWith(OneToMany.class)
                ? field.getAnnotationOfType(OneToMany.class).fetch()
                : field.getAnnotationOfType(ManyToMany.class).fetch();
        if (fetch == FetchType.EAGER) {
          events.add(
              SimpleConditionEvent.violated(field, field.getFullName() + " is fetched EAGER"));
        }
      }
    };
  }

  /**
   * The condition behind {@link #associationsAreNeverTypedToAnOrgUnitSubclass()}: neither the
   * field's type nor one of its type arguments is a proper subclass of {@link OrgUnit}.
   *
   * @return the condition
   */
  static ArchCondition<JavaField> notTargetAnOrgUnitSubclass() {
    return new ArchCondition<>("not target a subclass of OrgUnit") {
      @Override
      public void check(JavaField field, ConditionEvents events) {
        Stream<JavaClass> typeArguments =
            field.getType() instanceof JavaParameterizedType parameterized
                ? parameterized.getActualTypeArguments().stream().map(JavaType::toErasure)
                : Stream.empty();
        Stream.concat(Stream.of(field.getRawType()), typeArguments)
            .filter(type -> type.isAssignableTo(OrgUnit.class))
            .filter(type -> !type.isEquivalentTo(OrgUnit.class))
            .forEach(type ->
                events.add(
                    SimpleConditionEvent.violated(
                        field,
                        field.getFullName()
                            + " targets "
                            + type.getSimpleName()
                            + ", not OrgUnit")));
      }
    };
  }

  static ArchCondition<JavaClass> haveAtLeastOnePreAuthorizeAnnotation() {
    return new ArchCondition<>("declare @PreAuthorize on the class or on at least one method") {
      @Override
      public void check(JavaClass clazz, ConditionEvents events) {
        if (clazz.isAnnotatedWith(PreAuthorize.class)
            || clazz.getMethods().stream().anyMatch(m -> m.isAnnotatedWith(PreAuthorize.class))) {
          return;
        }
        events.add(
            SimpleConditionEvent.violated(
                clazz,
                clazz.getFullName()
                    + " is a web controller but declares no @PreAuthorize "
                    + "annotation on the class or on any of its methods"));
      }
    };
  }

  static ArchCondition<JavaMethod> notReturnAnEntityInsideAGenericWrapper() {
    Set<String> wrappers =
        ENTITY_GENERIC_WRAPPERS.stream().map(Class::getName).collect(Collectors.toSet());
    return new ArchCondition<>("not return a JPA entity inside a known generic wrapper") {
      @Override
      public void check(JavaMethod method, ConditionEvents events) {
        JavaType returnType = method.getReturnType();
        if (!(returnType instanceof JavaParameterizedType parameterized)) {
          return;
        }
        JavaClass rawType = parameterized.toErasure();
        if (!wrappers.contains(rawType.getFullName())) {
          return;
        }
        for (JavaType arg : parameterized.getActualTypeArguments()) {
          JavaClass argClass = arg.toErasure();
          if (argClass.isAnnotatedWith(Entity.class)) {
            events.add(
                SimpleConditionEvent.violated(
                    method,
                    method.getFullName()
                        + " returns "
                        + rawType.getSimpleName()
                        + "<"
                        + argClass.getSimpleName()
                        + "> — JPA entities must not "
                        + "be exposed through generic wrappers; map to a DTO first."));
          }
        }
      }
    };
  }

  static ArchCondition<JavaClass> declareTransactionalForMutatingMethodsWhenClassIsReadOnly() {
    return new ArchCondition<>(
        "declare method-level @Transactional on mutating methods when the class is"
            + " @Transactional(readOnly = true)") {
      @Override
      public void check(JavaClass clazz, ConditionEvents events) {
        if (!isClassReadOnlyTransactional(clazz)) {
          return;
        }
        for (JavaMethod method : clazz.getMethods()) {
          if (!method.getModifiers().contains(JavaModifier.PUBLIC)
              || !hasMutatingNamePrefix(method.getName())
              || method.isAnnotatedWith(Transactional.class)) {
            continue;
          }
          events.add(
              SimpleConditionEvent.violated(
                  method,
                  method.getFullName()
                      + " — declaring class is @Transactional(readOnly = true) "
                      + "but this mutating method has no @Transactional override; writes "
                      + "would happen in a read-only transaction. Annotate the method with "
                      + "@Transactional or rename it to a non-mutating prefix."));
        }
      }
    };
  }

  static ArchCondition<JavaMethod> notBeANoArgFindAll() {
    return new ArchCondition<>("not be a no-arg findAll() (M-9)") {
      @Override
      public void check(JavaMethod method, ConditionEvents events) {
        if ("findAll".equals(method.getName()) && method.getRawParameterTypes().isEmpty()) {
          events.add(
              SimpleConditionEvent.violated(
                  method,
                  method.getFullName()
                      + " — no-arg findAll() in a repository is the M-9 anti-pattern. "
                      + "Switch to findAll(Pageable) or a scoped query method."));
        }
      }
    };
  }

  static ArchCondition<JavaMethod> haveMethodOrClassLevelPreAuthorize() {
    return new ArchCondition<>("declare @PreAuthorize on the method or on the declaring class") {
      @Override
      public void check(JavaMethod method, ConditionEvents events) {
        if (method.isAnnotatedWith(PreAuthorize.class)
            || method.getOwner().isAnnotatedWith(PreAuthorize.class)) {
          return;
        }
        events.add(
            SimpleConditionEvent.violated(
                method,
                method.getFullName()
                    + " — endpoint without @PreAuthorize. "
                    + "Add @PreAuthorize on the method (or class-level) — use "
                    + "@PreAuthorize(\"permitAll()\") if the endpoint is deliberately public."));
      }
    };
  }

  static boolean isClassReadOnlyTransactional(JavaClass clazz) {
    if (!clazz.isAnnotatedWith(Transactional.class)) {
      return false;
    }
    JavaAnnotation<?> annotation = clazz.getAnnotationOfType(Transactional.class.getName());
    return annotation
        .tryGetExplicitlyDeclaredProperty("readOnly")
        .map(Boolean.TRUE::equals)
        .orElse(false);
  }

  static boolean hasMutatingNamePrefix(String methodName) {
    String lower = methodName.toLowerCase(Locale.ROOT);
    return MUTATING_METHOD_PREFIXES.stream().anyMatch(lower::startsWith);
  }

  /**
   * Whether a method name follows the {@code cleanup<EntityName>ForPeer} convention of the
   * participant-PII redaction helpers in {@code MissionPeerRedactor}.
   *
   * @param name candidate method name
   * @return {@code true} iff {@code name} matches the {@code cleanup…ForPeer} convention
   */
  static boolean isGuestRedactionHelperName(String name) {
    return name.startsWith("cleanup") && name.endsWith("ForPeer");
  }

  static DescribedPredicate<JavaMethod> hasPeerReachableGate() {
    return DescribedPredicate.describe(
        "are annotated with @PreAuthorize whose gate admits a member below Logistician",
        (JavaMethod method) -> {
          if (!method.isAnnotatedWith(PreAuthorize.class)) {
            return false;
          }
          String value = preAuthorizeValue(method);
          return !value.contains("hasRole(")
              && !value.contains("hasAnyRole(")
              && !value.contains("hasAuthority(")
              && !value.contains("hasAnyAuthority(");
        });
  }

  /**
   * Returns the PII-carrying DTOs a method's return type exposes, directly or as a type argument of
   * a known generic wrapper.
   *
   * @param method the method whose return type to inspect
   * @param piiDtos the PII-carrying DTO types
   * @return the matching type names; empty when the return type carries no participant PII
   */
  static Set<String> protectedDtosOf(JavaMethod method, Set<Class<?>> piiDtos) {
    Set<String> names = piiDtos.stream().map(Class::getName).collect(Collectors.toSet());
    Set<String> wrappers =
        ENTITY_GENERIC_WRAPPERS.stream().map(Class::getName).collect(Collectors.toSet());
    JavaClass rawReturnType = method.getRawReturnType();
    if (names.contains(rawReturnType.getFullName())) {
      return Set.of(rawReturnType.getFullName());
    }
    if (!(method.getReturnType() instanceof JavaParameterizedType parameterized)
        || !wrappers.contains(parameterized.toErasure().getFullName())) {
      return Set.of();
    }
    Set<String> exposed = new LinkedHashSet<>();
    for (JavaType arg : parameterized.getActualTypeArguments()) {
      String name = arg.toErasure().getFullName();
      if (names.contains(name)) {
        exposed.add(name);
      }
    }
    return exposed;
  }

  /**
   * Condition: the method body (or a method reference from it) invokes a {@code requireCan*}
   * authorization helper.
   *
   * @return the ArchUnit condition
   */
  static ArchCondition<JavaMethod> callARequireCanAuthorizationHelper() {
    return new ArchCondition<>("call a requireCan* authorization helper from its own body") {
      @Override
      public void check(JavaMethod method, ConditionEvents events) {
        boolean guarded =
            method.getMethodCallsFromSelf().stream()
                .map(call -> call.getTarget().getName())
                .anyMatch(name -> name.startsWith("requireCan"));
        if (!guarded) {
          events.add(
              SimpleConditionEvent.violated(
                  method,
                  method.getFullName()
                      + " mutates org-unit bank settings but does not call a requireCan*"
                      + " authorization helper — it would ship reachable by any authenticated"
                      + " member (the controller and proxy only require isAuthenticated())."));
        }
      }
    };
  }

  static ArchCondition<JavaMethod> callOneOfTheGuestRedactionHelpers(Set<Class<?>> piiDtos) {
    return new ArchCondition<>("call a cleanup…ForPeer redaction helper from its own body") {
      @Override
      public void check(JavaMethod method, ConditionEvents events) {
        boolean callsHelper =
            method.getMethodCallsFromSelf().stream()
                .map(call -> call.getTarget().getName())
                .anyMatch(ArchitectureTest::isGuestRedactionHelperName);
        boolean referencesHelper =
            method.getAccessesFromSelf().stream()
                .map(access -> access.getTarget().getName())
                .anyMatch(ArchitectureTest::isGuestRedactionHelperName);
        if (callsHelper || referencesHelper) {
          return;
        }
        Set<String> protectedByHandler = protectedDtosOf(method, piiDtos);
        boolean callsALocalHelperThatRedacts =
            method.getMethodCallsFromSelf().stream()
                .filter(call ->
                    call.getTargetOwner().getFullName().equals(method.getOwner().getFullName()))
                .flatMap(call -> call.getTarget().resolveMember().stream())
                .filter(target ->
                    !Collections.disjoint(protectedDtosOf(target, piiDtos), protectedByHandler))
                .anyMatch(target ->
                    target.getAccessesFromSelf().stream()
                        .map(access -> access.getTarget().getName())
                        .anyMatch(ArchitectureTest::isGuestRedactionHelperName));
        if (callsALocalHelperThatRedacts) {
          return;
        }
        events.add(
            SimpleConditionEvent.violated(
                method,
                method.getFullName()
                    + " — a member below Logistician reaches this endpoint (its @PreAuthorize"
                    + " gate admits one) and the return type carries participant PII, but the"
                    + " method body does not invoke any cleanup…ForPeer redaction helper."
                    + " Participant e-mail addresses and real names will leak to a peer"
                    + " (REQ-SEC-007) — see audit findings C-1 / C-2."));
      }
    };
  }

  static ArchCondition<JavaClass> missionParticipantsFieldHasOptimisticLockExcluded() {
    return new ArchCondition<>("declare participants with @OptimisticLock(excluded = true)") {
      @Override
      public void check(JavaClass clazz, ConditionEvents events) {
        JavaField participantsField =
            clazz.getFields().stream()
                .filter(f -> "participants".equals(f.getName()))
                .findFirst()
                .orElse(null);
        if (participantsField == null) {
          events.add(
              SimpleConditionEvent.violated(
                  clazz,
                  clazz.getFullName()
                      + " — `participants` field is missing entirely; the signup concurrency"
                      + " contract assumes Mission has a participants collection annotated with"
                      + " @OptimisticLock(excluded = true)."));
          return;
        }
        if (!participantsField.isAnnotatedWith(OptimisticLock.class)) {
          events.add(
              SimpleConditionEvent.violated(
                  participantsField,
                  participantsField.getFullName()
                      + " — missing @OptimisticLock annotation; adding a participant would dirty"
                      + " the parent collection and bump Mission.version, breaking concurrent"
                      + " signups."));
          return;
        }
        boolean excluded =
            participantsField
                .getAnnotationOfType(OptimisticLock.class.getName())
                .tryGetExplicitlyDeclaredProperty("excluded")
                .map(Boolean.TRUE::equals)
                .orElse(false);
        if (!excluded) {
          events.add(
              SimpleConditionEvent.violated(
                  participantsField,
                  participantsField.getFullName()
                      + " — @OptimisticLock is present but `excluded` is not explicitly set to"
                      + " true. Concurrent signups will bump Mission.version and trigger 409s."
                      + " Restore `@OptimisticLock(excluded = true)`."));
        }
      }
    };
  }

  static ArchCondition<JavaMethod> notCallSaveOn(Class<?> missionRepository) {
    return new ArchCondition<>(
        "not invoke " + missionRepository.getSimpleName() + "#save* from its body") {
      @Override
      public void check(JavaMethod method, ConditionEvents events) {
        method.getMethodCallsFromSelf().stream()
            .filter(call -> call.getTarget().getOwner().isEquivalentTo(missionRepository))
            .filter(call -> call.getTarget().getName().startsWith("save"))
            .forEach(call ->
                events.add(
                    SimpleConditionEvent.violated(
                        method,
                        method.getFullName()
                            + " calls "
                            + call.getTarget().getOwner().getSimpleName()
                            + "#"
                            + call.getTarget().getName()
                            + " — that dirties the parent Mission row and re-opens"
                            + " optimistic-locking failures on concurrent participant"
                            + " signups. Persist the new participant via"
                            + " missionParticipantRepository.save(participant) instead.")));
      }
    };
  }
}

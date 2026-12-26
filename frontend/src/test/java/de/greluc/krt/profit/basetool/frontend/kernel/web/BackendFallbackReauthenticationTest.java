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

package de.greluc.krt.profit.basetool.frontend.kernel.web;

import static de.greluc.krt.profit.basetool.frontend.support.ReauthPageMvc.expiredSession;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.frontend.bank.client.BankBackendClient;
import de.greluc.krt.profit.basetool.frontend.bank.web.AdminBankPageController;
import de.greluc.krt.profit.basetool.frontend.blueprint.client.BlueprintBackendClient;
import de.greluc.krt.profit.basetool.frontend.blueprint.web.AdminPersonalBlueprintsPageController;
import de.greluc.krt.profit.basetool.frontend.blueprint.web.BlueprintExportUploadGate;
import de.greluc.krt.profit.basetool.frontend.catalogue.client.CatalogueBackendClient;
import de.greluc.krt.profit.basetool.frontend.catalogue.client.CatalogueListBackendClient;
import de.greluc.krt.profit.basetool.frontend.catalogue.web.AdminLocationsPageController;
import de.greluc.krt.profit.basetool.frontend.hangar.client.HangarBackendClient;
import de.greluc.krt.profit.basetool.frontend.hangar.web.HangarPageController;
import de.greluc.krt.profit.basetool.frontend.hangar.web.LoanerGrantsLoader;
import de.greluc.krt.profit.basetool.frontend.hangar.web.ShipLoadoutMarksLoader;
import de.greluc.krt.profit.basetool.frontend.identity.client.IdentityBackendClient;
import de.greluc.krt.profit.basetool.frontend.identity.web.DeletedMemberSessions;
import de.greluc.krt.profit.basetool.frontend.identity.web.HomeLocationPreferenceReader;
import de.greluc.krt.profit.basetool.frontend.identity.web.MemberManagementController;
import de.greluc.krt.profit.basetool.frontend.inventory.client.InventoryBackendClient;
import de.greluc.krt.profit.basetool.frontend.inventory.model.InventoryForm;
import de.greluc.krt.profit.basetool.frontend.inventory.web.InventoryInputPageController;
import de.greluc.krt.profit.basetool.frontend.inventory.web.InventoryListPageController;
import de.greluc.krt.profit.basetool.frontend.inventory.web.InventoryWriteController;
import de.greluc.krt.profit.basetool.frontend.joborder.client.JobOrderBackendClient;
import de.greluc.krt.profit.basetool.frontend.joborder.web.JobOrderCreation;
import de.greluc.krt.profit.basetool.frontend.joborder.web.JobOrderWriteController;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendApiClient;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendServiceException;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.CachedCatalogListLoader;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.CatalogueCacheEviction;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.ParallelPageLoader;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.QualityTierCatalog;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.ReauthenticationRequiredException;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.SessionGateRefusalException;
import de.greluc.krt.profit.basetool.frontend.kernel.layout.LayoutContextLoader;
import de.greluc.krt.profit.basetool.frontend.kernel.layout.MissionManagerGate;
import de.greluc.krt.profit.basetool.frontend.kernel.layout.OrgUnitContextAdvice;
import de.greluc.krt.profit.basetool.frontend.kernel.livesync.LiveSyncLocalBus;
import de.greluc.krt.profit.basetool.frontend.kernel.security.FrontendAuthHelperService;
import de.greluc.krt.profit.basetool.frontend.mission.client.MissionBackendClient;
import de.greluc.krt.profit.basetool.frontend.mission.web.MissionFinancePageController;
import de.greluc.krt.profit.basetool.frontend.mission.web.MissionPageController;
import de.greluc.krt.profit.basetool.frontend.notification.client.NotificationBackendClient;
import de.greluc.krt.profit.basetool.frontend.notification.web.NotificationPreferenceProxyController;
import de.greluc.krt.profit.basetool.frontend.operation.client.OperationBackendClient;
import de.greluc.krt.profit.basetool.frontend.operation.web.OperationPageController;
import de.greluc.krt.profit.basetool.frontend.orgunit.client.OrgUnitBackendClient;
import de.greluc.krt.profit.basetool.frontend.orgunit.web.AdminSpecialCommandsPageController;
import de.greluc.krt.profit.basetool.frontend.personalinventory.client.PersonalInventoryBackendClient;
import de.greluc.krt.profit.basetool.frontend.personalinventory.web.AdminPersonalInventoryPageController;
import de.greluc.krt.profit.basetool.frontend.purchasing.client.PurchasingBackendClient;
import de.greluc.krt.profit.basetool.frontend.purchasing.web.PurchasingFeatureState;
import de.greluc.krt.profit.basetool.frontend.purchasing.web.PurchasingRequestState;
import de.greluc.krt.profit.basetool.frontend.refinery.client.RefineryBackendClient;
import de.greluc.krt.profit.basetool.frontend.refinery.web.RefineryOrderWriteController;
import de.greluc.krt.profit.basetool.frontend.settings.client.SettingsBackendClient;
import de.greluc.krt.profit.basetool.frontend.settings.web.AdminSettingsPageController;
import de.greluc.krt.profit.basetool.frontend.supply.client.SupplyBackendClient;
import de.greluc.krt.profit.basetool.frontend.supply.web.SupplyFeatureState;
import java.util.UUID;
import java.util.concurrent.CompletionException;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.context.MessageSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.ui.ConcurrentModel;
import org.springframework.validation.BeanPropertyBindingResult;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;

/**
 * Exercises actual domain fallbacks with session loss, a session gate's refusal and ordinary
 * backend failure.
 */
class BackendFallbackReauthenticationTest {

  private static final UUID ID = UUID.fromString("ace5ee48-52e7-4f29-afd8-5fe2c92695da");

  /**
   * A gate's refusal wrapped the way a joined parallel read carries it reaches every custom
   * fallback through its hand-off guard, which lets it through; the layout chrome answers it
   * instead.
   */
  @ParameterizedTest
  @EnumSource(Domain.class)
  void aWrappedSessionGatesRefusalEscapesEveryFallbackButTheLayoutChromes(Domain domain) {
    SessionGateRefusalException refusal =
        new SessionGateRefusalException("held", null, 403, "ANY_GATE_REQUIRED", null, null);
    RedirectAttributesModelMap attributes = new RedirectAttributesModelMap();
    Runnable action =
        domain.action(new CompletionException(new IllegalStateException(refusal)), attributes);

    if (domain.chrome()) {
      assertThatCode(action::run).doesNotThrowAnyException();
    } else {
      assertThatThrownBy(action::run).isSameAs(refusal);
      assertThat(attributes.getFlashAttributes()).isEmpty();
    }
  }

  @ParameterizedTest
  @EnumSource(Domain.class)
  void directAndNestedSessionLossEscapesWithoutPublishingFallback(Domain domain) {
    for (boolean wrapped : new boolean[] {false, true}) {
      ReauthenticationRequiredException reauth = expiredSession();
      RuntimeException failure =
          wrapped ? new CompletionException(new IllegalStateException(reauth)) : reauth;
      RedirectAttributesModelMap attributes = new RedirectAttributesModelMap();

      assertThatThrownBy(domain.action(failure, attributes)::run).isSameAs(reauth);
      assertThat(attributes.getFlashAttributes()).isEmpty();
    }
  }

  @ParameterizedTest
  @EnumSource(Domain.class)
  void ordinaryBackendFailureKeepsTheLocalFallback(Domain domain) {
    Runnable action =
        domain.action(
            new BackendServiceException("unavailable", null, 503),
            new RedirectAttributesModelMap());

    assertThatCode(action::run).doesNotThrowAnyException();
  }

  private static <T> T rejecting(Class<T> type, RuntimeException failure) {
    return mock(
        type,
        _ -> {
          throw failure;
        });
  }

  private static FrontendAuthHelperService authenticated() {
    FrontendAuthHelperService auth = mock(FrontendAuthHelperService.class);
    when(auth.isAuthenticated()).thenReturn(true);
    return auth;
  }

  private enum Domain {
    BANK,
    BLUEPRINT,
    CATALOGUE,
    HANGAR,
    IDENTITY,
    INVENTORY,
    JOB_ORDER,
    MISSION,
    NOTIFICATION,
    OPERATION,
    ORG_UNIT,
    PERSONAL_INVENTORY,
    REFINERY,
    SETTINGS,
    SUPPLY,
    PURCHASING,
    QUALITY_TIERS,
    LAYOUT,
    SIDEBAR;

    /**
     * Tells whether the fallback belongs to the layout chrome, which renders on every page, the
     * gate-exempt ones included, and therefore degrades instead of handing the browser to a gate.
     *
     * @return {@code true} for the layout context, the sidebar and the navigation's supply and
     *     purchasing switches
     */
    boolean chrome() {
      return switch (this) {
        case LAYOUT, SIDEBAR, SUPPLY, PURCHASING -> true;
        case BANK,
            BLUEPRINT,
            CATALOGUE,
            HANGAR,
            IDENTITY,
            INVENTORY,
            JOB_ORDER,
            MISSION,
            NOTIFICATION,
            OPERATION,
            ORG_UNIT,
            PERSONAL_INVENTORY,
            REFINERY,
            SETTINGS,
            QUALITY_TIERS ->
            false;
      };
    }

    Runnable action(RuntimeException failure, RedirectAttributesModelMap attributes) {
      return switch (this) {
        case BANK ->
            () ->
                new AdminBankPageController(rejecting(BankBackendClient.class, failure))
                    .wipeReset("WIPE", attributes);
        case BLUEPRINT ->
            () ->
                new AdminPersonalBlueprintsPageController(
                        rejecting(BlueprintBackendClient.class, failure),
                        mock(BlueprintExportUploadGate.class))
                    .delete(ID, ID, attributes);
        case CATALOGUE ->
            () ->
                new AdminLocationsPageController(
                        rejecting(CatalogueBackendClient.class, failure),
                        mock(CatalogueCacheEviction.class),
                        mock(CatalogueListBackendClient.class))
                    .toggleHomeLocation(ID, true, attributes);
        case HANGAR ->
            () ->
                new HangarPageController(
                        rejecting(HangarBackendClient.class, failure),
                        new ParallelPageLoader(),
                        mock(CachedCatalogListLoader.class),
                        mock(HomeLocationPreferenceReader.class),
                        mock(LoanerGrantsLoader.class),
                        mock(ShipLoadoutMarksLoader.class))
                    .deleteShip(ID, attributes);
        case IDENTITY ->
            () ->
                new MemberManagementController(
                        rejecting(IdentityBackendClient.class, failure),
                        mock(MessageSource.class),
                        mock(LiveSyncLocalBus.class),
                        mock(DeletedMemberSessions.class))
                    .deleteMember(ID, attributes);
        case INVENTORY ->
            () -> {
              InventoryForm form = new InventoryForm();
              InventoryForm.Entry entry = form.getEntries().getFirst();
              entry.setGameItemId(ID);
              entry.setLocationId(ID);
              entry.setAmount(1.0);
              new InventoryWriteController(
                      rejecting(InventoryBackendClient.class, failure),
                      mock(InventoryInputPageController.class),
                      mock(InventoryListPageController.class),
                      mock(LiveSyncLocalBus.class))
                  .addInventoryItem(
                      form,
                      new BeanPropertyBindingResult(form, "inventoryForm"),
                      new ConcurrentModel(),
                      attributes);
            };
        case JOB_ORDER ->
            () ->
                new JobOrderWriteController(
                        rejecting(JobOrderBackendClient.class, failure),
                        new MutationResponseHelper(),
                        mock(LiveSyncLocalBus.class),
                        mock(JobOrderCreation.class))
                    .unlinkInventoryItem(ID, ID, attributes);
        case MISSION ->
            () ->
                new MissionFinancePageController(
                        rejecting(MissionBackendClient.class, failure),
                        mock(MissionPageController.class))
                    .deleteFinanceEntry(ID, ID, attributes);
        case NOTIFICATION ->
            () ->
                new NotificationPreferenceProxyController(
                        rejecting(NotificationBackendClient.class, failure))
                    .card(new ConcurrentModel());
        case OPERATION ->
            () ->
                new OperationPageController(
                        rejecting(OperationBackendClient.class, failure),
                        mock(MissionManagerGate.class),
                        mock(MarkdownRenderer.class),
                        new ParallelPageLoader())
                    .deleteOperation(ID, attributes);
        case ORG_UNIT ->
            () ->
                new AdminSpecialCommandsPageController(
                        rejecting(OrgUnitBackendClient.class, failure),
                        mock(CatalogueCacheEviction.class))
                    .deleteSpecialCommand(ID, attributes);
        case PERSONAL_INVENTORY ->
            () ->
                new AdminPersonalInventoryPageController(
                        rejecting(PersonalInventoryBackendClient.class, failure))
                    .delete(ID, ID, attributes);
        case REFINERY ->
            () ->
                new RefineryOrderWriteController(
                        rejecting(RefineryBackendClient.class, failure),
                        mock(LiveSyncLocalBus.class))
                    .deleteOrder(ID, attributes);
        case SETTINGS ->
            () ->
                new AdminSettingsPageController(
                        rejecting(SettingsBackendClient.class, failure),
                        mock(CatalogueCacheEviction.class),
                        mock(MessageSource.class))
                    .updateSettings("30", 0L, "90", 0L, "UP", 0L, "0.5", 0L, attributes);
        case SUPPLY ->
            () -> new SupplyFeatureState(rejecting(SupplyBackendClient.class, failure)).enabled();
        case PURCHASING ->
            () ->
                new PurchasingFeatureState(
                        new PurchasingRequestState(
                            rejecting(PurchasingBackendClient.class, failure)))
                    .enabled();
        case QUALITY_TIERS ->
            () -> new QualityTierCatalog(rejecting(BackendApiClient.class, failure)).all();
        case LAYOUT ->
            () ->
                new LayoutContextLoader(rejecting(BackendApiClient.class, failure), authenticated())
                    .load(new MockHttpServletRequest());
        case SIDEBAR ->
            () ->
                new OrgUnitContextAdvice(
                        rejecting(BackendApiClient.class, failure),
                        mock(LayoutContextLoader.class),
                        authenticated())
                    .availableSquadrons(new MockHttpServletRequest());
      };
    }
  }
}

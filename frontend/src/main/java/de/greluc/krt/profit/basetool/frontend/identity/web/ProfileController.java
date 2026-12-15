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

package de.greluc.krt.profit.basetool.frontend.identity.web;

import de.greluc.krt.profit.basetool.frontend.exchange.client.ExchangeBackendClient;
import de.greluc.krt.profit.basetool.frontend.exchange.model.NameWithholdingRequest;
import de.greluc.krt.profit.basetool.frontend.exchange.model.NameWithholdingResponse;
import de.greluc.krt.profit.basetool.frontend.exchange.model.ProfileNameWithholdingForm;
import de.greluc.krt.profit.basetool.frontend.identity.client.IdentityBackendClient;
import de.greluc.krt.profit.basetool.frontend.identity.model.AdminDeletionRequestDto;
import de.greluc.krt.profit.basetool.frontend.identity.model.MyBlueprintSharingRequest;
import de.greluc.krt.profit.basetool.frontend.identity.model.MyBlueprintSharingResponse;
import de.greluc.krt.profit.basetool.frontend.identity.model.MyPayoutPreferenceRequest;
import de.greluc.krt.profit.basetool.frontend.identity.model.MyPayoutPreferenceResponse;
import de.greluc.krt.profit.basetool.frontend.identity.model.MyRsiHandleRequest;
import de.greluc.krt.profit.basetool.frontend.identity.model.MyRsiHandleResponse;
import de.greluc.krt.profit.basetool.frontend.identity.model.ProfileBlueprintSharingForm;
import de.greluc.krt.profit.basetool.frontend.identity.model.ProfileDescriptionForm;
import de.greluc.krt.profit.basetool.frontend.identity.model.ProfileHomeLocationForm;
import de.greluc.krt.profit.basetool.frontend.identity.model.ProfileHomeLocationSection;
import de.greluc.krt.profit.basetool.frontend.identity.model.ProfilePayoutPreferenceForm;
import de.greluc.krt.profit.basetool.frontend.identity.model.ProfileRsiHandleForm;
import de.greluc.krt.profit.basetool.frontend.identity.model.UserDescriptionRequest;
import de.greluc.krt.profit.basetool.frontend.identity.model.UserDto;
import de.greluc.krt.profit.basetool.frontend.inventory.web.SalePriceBasisPreferenceReader;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendServiceException;
import de.greluc.krt.profit.basetool.frontend.kernel.layout.UsesLayoutModel;
import de.greluc.krt.profit.basetool.frontend.kernel.model.PayoutPreference;
import de.greluc.krt.profit.basetool.frontend.kernel.web.SectionFallback;
import de.greluc.krt.profit.basetool.frontend.notification.client.NotificationBackendClient;
import de.greluc.krt.profit.basetool.frontend.notification.web.NotificationPreferenceProxyController;
import de.greluc.krt.profit.basetool.frontend.reputation.web.ReputationSharingPreferenceReader;
import jakarta.validation.Valid;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.MessageSource;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/**
 * Controller of the user profile page ({@code /profile}) and its editable fields: description,
 * display name, default payout preference, blueprint sharing, the name withholding from connected
 * applications and, saved by their own controllers, the home location and the "Mein Lager" price
 * basis.
 *
 * <p>Renders from token claims overlaid with {@code /api/v1/users/me}, and still renders from the
 * token alone when the backend is unreachable.
 */
@Controller
@UsesLayoutModel
@RequiredArgsConstructor
@Slf4j
@PreAuthorize("isAuthenticated()")
public class ProfileController {

  /** Reads and writes the member's profile on the backend. */
  private final IdentityBackendClient identityClient;

  /** Reads the member's notification preferences for the profile card. */
  private final NotificationBackendClient notificationClient;

  /** Reads and writes the member's name withholding from connected applications. */
  private final ExchangeBackendClient exchangeClient;

  /** Reads the member's home-location setting and the curated home locations. */
  private final HomeLocationPreferenceReader homeLocationReader;

  /** Reads the member's "Mein Lager" price basis, saved by its own controllers. */
  private final SalePriceBasisPreferenceReader salePriceBasisReader;

  /** Reads the member's Kartell-wide reputation sharing, saved by its own controllers. */
  private final ReputationSharingPreferenceReader reputationSharingReader;

  private final MessageSource messageSource;

  @Value("${spring.security.oauth2.client.provider.keycloak.issuer-uri}")
  private String issuerUri;

  /**
   * Renders the profile page from token claims overlaid with the backend {@code /me} record, adding
   * a fresh {@link ProfileDescriptionForm} unless one is already present.
   *
   * @param model model populated with the profile data and the description form
   * @param principal authenticated OIDC user
   * @return the {@code profile} view name
   */
  @NotNull
  @GetMapping("/profile")
  public String profile(
      @NotNull Model model, @NotNull @AuthenticationPrincipal OidcUser principal) {
    model.addAttribute("username", principal.getPreferredUsername());
    model.addAttribute("email", principal.getEmail());

    model.addAttribute("rank", getSingleClaim(principal, "rank"));
    model.addAttribute("description", getSingleClaim(principal, "description"));
    model.addAttribute("displayName", getSingleClaim(principal, "displayName"));

    try {
      UserDto user = identityClient.me();

      if (user != null) {
        if (user.rank() != null) {
          model.addAttribute("rank", user.rank());
        }
        model.addAttribute("description", user.description());
        model.addAttribute("displayName", user.displayName());
        model.addAttribute("version", user.version() == null ? 0L : user.version());
        LocalDate joinDate = user.joinDate();
        if (joinDate != null) {
          model.addAttribute("joinDate", joinDate);
          model.addAttribute(
              "monthsInSquadron", ChronoUnit.MONTHS.between(joinDate, LocalDate.now()));
        }
        if (user.squadrons() != null) {
          model.addAttribute("profileSquadrons", user.squadrons());
        }
      }
    } catch (Exception e) {
      SectionFallback.rethrowHandOff(e);
      log.warn(
          "Could not load the caller's user row for the profile page; showing token claims", e);
    }

    PayoutPreference defaultPayoutPreference = PayoutPreference.PAYOUT;
    long payoutVersion = 0L;
    try {
      MyPayoutPreferenceResponse pref = identityClient.myPayoutPreference();
      if (pref != null && pref.defaultPayoutPreference() != null) {
        defaultPayoutPreference = PayoutPreference.valueOf(pref.defaultPayoutPreference());
      }
      if (pref != null && pref.version() != null) {
        payoutVersion = pref.version();
      }
    } catch (Exception e) {
      SectionFallback.rethrowHandOff(e);
      log.debug(
          "Could not load the default payout preference; defaulting the selector to PAYOUT", e);
    }
    model.addAttribute("defaultPayoutPreference", defaultPayoutPreference);
    NotificationPreferenceProxyController.populate(model, notificationClient);

    boolean shareBlueprintsGlobally = false;
    long sharingVersion = 0L;
    try {
      MyBlueprintSharingResponse sharing = identityClient.myBlueprintSharing();
      if (sharing != null) {
        shareBlueprintsGlobally = sharing.shareBlueprintsGlobally();
        if (sharing.version() != null) {
          sharingVersion = sharing.version();
        }
      }
    } catch (Exception e) {
      SectionFallback.rethrowHandOff(e);
      log.debug(
          "Could not load the global blueprint-sharing flag; defaulting the toggle to off", e);
    }
    model.addAttribute("shareBlueprintsGlobally", shareBlueprintsGlobally);

    boolean withholdName = false;
    long withholdingVersion = 0L;
    try {
      NameWithholdingResponse withholding = exchangeClient.nameWithholding();
      if (withholding != null) {
        withholdName = withholding.withholdName();
        withholdingVersion = withholding.version();
      }
    } catch (Exception e) {
      SectionFallback.rethrowHandOff(e);
      log.debug("Could not load the name withholding; defaulting the toggle to off", e);
    }

    String rsiHandle = null;
    try {
      MyRsiHandleResponse handle = identityClient.myRsiHandle();
      if (handle != null && handle.rsiHandle() != null) {
        rsiHandle = handle.rsiHandle();
      }
    } catch (Exception e) {
      SectionFallback.rethrowHandOff(e);
      log.debug("Could not load the RSI handle; the field starts empty", e);
    }

    model.addAttribute("keycloakAccountUrl", issuerUri + "/account");
    addDeletionRequest(model);

    model.addAttribute(
        "initials",
        computeInitials(
            (String) model.getAttribute("displayName"), (String) model.getAttribute("username")));

    if (!model.containsAttribute("profileDescriptionForm")) {
      String currentDesc = (String) model.getAttribute("description");
      String currentDisplayName = (String) model.getAttribute("displayName");
      Long version = (Long) model.getAttribute("version");
      model.addAttribute(
          "profileDescriptionForm",
          new ProfileDescriptionForm(
              currentDesc, currentDisplayName, version != null ? version : 0L));
    }

    if (!model.containsAttribute("profilePayoutPreferenceForm")) {
      model.addAttribute(
          "profilePayoutPreferenceForm",
          new ProfilePayoutPreferenceForm(defaultPayoutPreference, payoutVersion));
    }

    if (!model.containsAttribute("profileBlueprintSharingForm")) {
      model.addAttribute(
          "profileBlueprintSharingForm",
          new ProfileBlueprintSharingForm(shareBlueprintsGlobally, sharingVersion));
    }

    if (!model.containsAttribute("profileNameWithholdingForm")) {
      model.addAttribute(
          "profileNameWithholdingForm",
          new ProfileNameWithholdingForm(withholdName, withholdingVersion));
    }

    if (!model.containsAttribute("profileRsiHandleForm")) {
      Long version = (Long) model.getAttribute("version");
      model.addAttribute(
          "profileRsiHandleForm",
          new ProfileRsiHandleForm(rsiHandle, version != null ? version : 0L));
    }

    addHomeLocationSection(model);
    if (!model.containsAttribute("profileSalePriceBasisForm")) {
      model.addAttribute("profileSalePriceBasisForm", salePriceBasisReader.profileForm());
    }
    if (!model.containsAttribute("profileReputationSharingForm")) {
      model.addAttribute("profileReputationSharingForm", reputationSharingReader.profileForm());
    }
    return "identity/profile";
  }

  /**
   * Adds the member's erasure request to the deletion card, or the flag that it cannot be read.
   *
   * @param model the profile model
   */
  private void addDeletionRequest(@NotNull Model model) {
    AdminDeletionRequestDto deletionRequest = null;
    boolean deletionRequestUnavailable = false;
    try {
      deletionRequest = identityClient.myDeletionRequest();
    } catch (Exception e) {
      SectionFallback.rethrowHandOff(e);
      log.debug("Could not load the member's deletion request; the card says so", e);
      deletionRequestUnavailable = true;
    }
    model.addAttribute("deletionRequest", deletionRequest);
    model.addAttribute("deletionRequestUnavailable", deletionRequestUnavailable);
  }

  /**
   * Adds the section "my home location": whether it could be read and, when it could, the curated
   * options and the form with the stored choice and its own version.
   *
   * @param model the profile model
   */
  private void addHomeLocationSection(@NotNull Model model) {
    ProfileHomeLocationSection homeLocation = homeLocationReader.profileSection();
    model.addAttribute("homeLocationAvailable", homeLocation.available());
    if (!homeLocation.available()) {
      return;
    }
    model.addAttribute("homeLocationOptions", homeLocation.options());
    model.addAttribute(
        "profileHomeLocationForm",
        new ProfileHomeLocationForm(homeLocation.homeLocationId(), homeLocation.version()));
  }

  /**
   * Handles the description and display-name form post.
   *
   * <p>Validation errors re-render inline; a {@code concurrency-conflict} 409 shows the
   * optimistic-lock toast. {@code null} fields are sent as empty strings, which clears them.
   *
   * @param form validated form payload
   * @param bindingResult validation errors carrier
   * @param model model used when re-rendering inline
   * @param principal authenticated OIDC user
   * @param redirectAttributes flash attributes carrier for the result toast
   * @return the inline {@code profile} view on validation failure, otherwise a redirect to {@code
   *     /profile}
   */
  @NotNull
  @PostMapping("/profile/description")
  public String updateDescription(
      @Valid @ModelAttribute("profileDescriptionForm") ProfileDescriptionForm form,
      BindingResult bindingResult,
      Model model,
      @AuthenticationPrincipal OidcUser principal,
      RedirectAttributes redirectAttributes) {
    if (bindingResult.hasErrors()) {
      return profile(model, principal);
    }
    try {
      identityClient.updateMyDescription(
          new UserDescriptionRequest(
              form.description() == null ? "" : form.description(),
              form.displayName() == null ? "" : form.displayName(),
              form.version()));
      redirectAttributes.addFlashAttribute("successToast", "notification.success.save");
    } catch (BackendServiceException e) {
      SectionFallback.rethrowHandOff(e);
      log.debug("Update failed", e);
      if (e.getStatusCode() == 409 && "concurrency-conflict".equals(e.getProblemType())) {
        redirectAttributes.addFlashAttribute("errorToast", "error.concurrency.conflict");
      } else {
        redirectAttributes.addFlashAttribute("errorToast", "error.profile.update.failed");
      }
      return "redirect:/profile";
    } catch (Exception e) {
      SectionFallback.rethrowHandOff(e);
      log.error("Update failed", e);
      redirectAttributes.addFlashAttribute("errorToast", "error.profile.update.failed");
      return "redirect:/profile";
    }
    return "redirect:/profile";
  }

  /**
   * AJAX variant of {@link #updateDescription} that answers with JSON (REQ-FE-001).
   *
   * <p>Returns the user row's new {@code version}, shared by all profile forms. A backend conflict
   * maps to an {@code OPTIMISTIC_LOCK} 409, validation errors to 400.
   *
   * @param form validated JSON payload
   * @param bindingResult validation errors of the JSON body
   * @return 200 with {@code {version, description, displayName}}, otherwise an error body with a
   *     localized {@code detail}
   */
  @PostMapping(
      value = "/profile/description",
      headers = "X-Requested-With=XMLHttpRequest",
      consumes = MediaType.APPLICATION_JSON_VALUE,
      produces = MediaType.APPLICATION_JSON_VALUE)
  public ResponseEntity<Map<String, Object>> updateDescriptionAjax(
      @Valid @RequestBody ProfileDescriptionForm form, BindingResult bindingResult) {
    if (bindingResult.hasErrors()) {
      return ResponseEntity.badRequest().body(Map.of("detail", firstFieldError(bindingResult)));
    }
    try {
      identityClient.updateMyDescription(
          new UserDescriptionRequest(
              form.description() == null ? "" : form.description(),
              form.displayName() == null ? "" : form.displayName(),
              form.version() == null ? 0L : form.version()));
    } catch (BackendServiceException e) {
      SectionFallback.rethrowHandOff(e);
      log.debug("AJAX profile description update failed", e);
      if (e.getStatusCode() == 409 && "concurrency-conflict".equals(e.getProblemType())) {
        return ResponseEntity.status(HttpStatus.CONFLICT)
            .body(Map.of("code", "OPTIMISTIC_LOCK", "detail", msg("error.concurrency.conflict")));
      }
      return ResponseEntity.status(HttpStatus.BAD_GATEWAY)
          .body(Map.of("detail", msg("error.profile.update.failed")));
    }
    Map<String, Object> body = new LinkedHashMap<>();
    body.put("version", refreshedUserVersion(form.version()));
    body.put("description", form.description() == null ? "" : form.description());
    body.put("displayName", form.displayName() == null ? "" : form.displayName());
    return ResponseEntity.ok(body);
  }

  /**
   * Handles the default-payout-preference form post; a {@code concurrency-conflict} 409 shows the
   * optimistic-lock toast.
   *
   * @param form validated selector payload
   * @param bindingResult validation errors carrier
   * @param model model used when re-rendering inline
   * @param principal authenticated OIDC user
   * @param redirectAttributes flash attributes carrier for the result toast
   * @return the inline {@code profile} view on validation failure, otherwise a redirect to {@code
   *     /profile}
   */
  @NotNull
  @PostMapping("/profile/payout-preference")
  public String updatePayoutPreference(
      @Valid @ModelAttribute("profilePayoutPreferenceForm") ProfilePayoutPreferenceForm form,
      BindingResult bindingResult,
      Model model,
      @AuthenticationPrincipal OidcUser principal,
      RedirectAttributes redirectAttributes) {
    if (bindingResult.hasErrors()) {
      return profile(model, principal);
    }
    try {
      identityClient.updateMyPayoutPreference(
          new MyPayoutPreferenceRequest(
              form.defaultPayoutPreference() == null
                  ? PayoutPreference.PAYOUT.name()
                  : form.defaultPayoutPreference().name(),
              form.version()));
      redirectAttributes.addFlashAttribute("successToast", "notification.success.save");
    } catch (BackendServiceException e) {
      SectionFallback.rethrowHandOff(e);
      log.debug("Update failed", e);
      if (e.getStatusCode() == 409 && "concurrency-conflict".equals(e.getProblemType())) {
        redirectAttributes.addFlashAttribute("errorToast", "error.concurrency.conflict");
      } else {
        redirectAttributes.addFlashAttribute("errorToast", "error.profile.update.failed");
      }
      return "redirect:/profile";
    } catch (Exception e) {
      SectionFallback.rethrowHandOff(e);
      log.error("Update failed", e);
      redirectAttributes.addFlashAttribute("errorToast", "error.profile.update.failed");
      return "redirect:/profile";
    }
    return "redirect:/profile";
  }

  /**
   * AJAX variant of {@link #updatePayoutPreference} that answers with JSON (REQ-FE-001).
   *
   * <p>Returns the payout setting's own new {@code version}. A backend conflict maps to an {@code
   * OPTIMISTIC_LOCK} 409, validation errors to 400.
   *
   * @param form validated JSON payload
   * @param bindingResult validation errors of the JSON body
   * @return 200 with {@code {version, defaultPayoutPreference}}, otherwise an error body with a
   *     localized {@code detail}
   */
  @PostMapping(
      value = "/profile/payout-preference",
      headers = "X-Requested-With=XMLHttpRequest",
      consumes = MediaType.APPLICATION_JSON_VALUE,
      produces = MediaType.APPLICATION_JSON_VALUE)
  public ResponseEntity<Map<String, Object>> updatePayoutPreferenceAjax(
      @Valid @RequestBody ProfilePayoutPreferenceForm form, BindingResult bindingResult) {
    if (bindingResult.hasErrors()) {
      return ResponseEntity.badRequest().body(Map.of("detail", firstFieldError(bindingResult)));
    }
    String preference =
        form.defaultPayoutPreference() == null
            ? PayoutPreference.PAYOUT.name()
            : form.defaultPayoutPreference().name();
    MyPayoutPreferenceResponse saved;
    try {
      saved =
          identityClient.updateMyPayoutPreference(
              new MyPayoutPreferenceRequest(
                  preference, form.version() == null ? 0L : form.version()));
    } catch (BackendServiceException e) {
      SectionFallback.rethrowHandOff(e);
      log.debug("AJAX payout-preference update failed", e);
      if (e.getStatusCode() == 409 && "concurrency-conflict".equals(e.getProblemType())) {
        return ResponseEntity.status(HttpStatus.CONFLICT)
            .body(Map.of("code", "OPTIMISTIC_LOCK", "detail", msg("error.concurrency.conflict")));
      }
      return ResponseEntity.status(HttpStatus.BAD_GATEWAY)
          .body(Map.of("detail", msg("error.profile.update.failed")));
    }
    Map<String, Object> body = new LinkedHashMap<>();
    body.put("version", ownVersion(saved == null ? null : saved.version(), form.version()));
    body.put("defaultPayoutPreference", preference);
    return ResponseEntity.ok(body);
  }

  /**
   * Handles the global blueprint-sharing toggle form post; a {@code concurrency-conflict} 409 shows
   * the optimistic-lock toast.
   *
   * @param form validated toggle payload
   * @param bindingResult validation errors carrier
   * @param model model used when re-rendering inline
   * @param principal authenticated OIDC user
   * @param redirectAttributes flash attributes carrier for the result toast
   * @return the inline {@code profile} view on validation failure, otherwise a redirect to {@code
   *     /profile}
   */
  @NotNull
  @PostMapping("/profile/blueprint-sharing")
  public String updateBlueprintSharing(
      @Valid @ModelAttribute("profileBlueprintSharingForm") ProfileBlueprintSharingForm form,
      BindingResult bindingResult,
      Model model,
      @AuthenticationPrincipal OidcUser principal,
      RedirectAttributes redirectAttributes) {
    if (bindingResult.hasErrors()) {
      return profile(model, principal);
    }
    try {
      identityClient.updateMyBlueprintSharing(
          new MyBlueprintSharingRequest(
              form.shareBlueprintsGlobally(), form.version() == null ? 0L : form.version()));
      redirectAttributes.addFlashAttribute("successToast", "notification.success.save");
    } catch (BackendServiceException e) {
      SectionFallback.rethrowHandOff(e);
      log.debug("Update failed", e);
      if (e.getStatusCode() == 409 && "concurrency-conflict".equals(e.getProblemType())) {
        redirectAttributes.addFlashAttribute("errorToast", "error.concurrency.conflict");
      } else {
        redirectAttributes.addFlashAttribute("errorToast", "error.profile.update.failed");
      }
      return "redirect:/profile";
    } catch (Exception e) {
      SectionFallback.rethrowHandOff(e);
      log.error("Update failed", e);
      redirectAttributes.addFlashAttribute("errorToast", "error.profile.update.failed");
      return "redirect:/profile";
    }
    return "redirect:/profile";
  }

  /**
   * AJAX variant of {@link #updateBlueprintSharing} that answers with JSON (REQ-FE-001).
   *
   * <p>Returns the sharing setting's own new {@code version}. A backend conflict maps to an {@code
   * OPTIMISTIC_LOCK} 409, validation errors to 400.
   *
   * @param form validated JSON payload
   * @param bindingResult validation errors of the JSON body
   * @return 200 with {@code {version, shareBlueprintsGlobally}}, otherwise an error body with a
   *     localized {@code detail}
   */
  @PostMapping(
      value = "/profile/blueprint-sharing",
      headers = "X-Requested-With=XMLHttpRequest",
      consumes = MediaType.APPLICATION_JSON_VALUE,
      produces = MediaType.APPLICATION_JSON_VALUE)
  public ResponseEntity<Map<String, Object>> updateBlueprintSharingAjax(
      @Valid @RequestBody ProfileBlueprintSharingForm form, BindingResult bindingResult) {
    if (bindingResult.hasErrors()) {
      return ResponseEntity.badRequest().body(Map.of("detail", firstFieldError(bindingResult)));
    }
    MyBlueprintSharingResponse saved;
    try {
      saved =
          identityClient.updateMyBlueprintSharing(
              new MyBlueprintSharingRequest(
                  form.shareBlueprintsGlobally(), form.version() == null ? 0L : form.version()));
    } catch (BackendServiceException e) {
      SectionFallback.rethrowHandOff(e);
      log.debug("AJAX blueprint-sharing update failed", e);
      if (e.getStatusCode() == 409 && "concurrency-conflict".equals(e.getProblemType())) {
        return ResponseEntity.status(HttpStatus.CONFLICT)
            .body(Map.of("code", "OPTIMISTIC_LOCK", "detail", msg("error.concurrency.conflict")));
      }
      return ResponseEntity.status(HttpStatus.BAD_GATEWAY)
          .body(Map.of("detail", msg("error.profile.update.failed")));
    }
    Map<String, Object> body = new LinkedHashMap<>();
    body.put("version", ownVersion(saved == null ? null : saved.version(), form.version()));
    body.put("shareBlueprintsGlobally", form.shareBlueprintsGlobally());
    return ResponseEntity.ok(body);
  }

  /**
   * Handles the name-withholding toggle form post (REQ-XCH-044); a {@code concurrency-conflict} 409
   * shows the optimistic-lock toast.
   *
   * @param form validated toggle payload
   * @param bindingResult validation errors carrier
   * @param model model used when re-rendering inline
   * @param principal authenticated OIDC user
   * @param redirectAttributes flash attributes carrier for the result toast
   * @return the inline {@code profile} view on validation failure, otherwise a redirect to {@code
   *     /profile}
   */
  @NotNull
  @PostMapping("/profile/name-withholding")
  public String updateNameWithholding(
      @Valid @ModelAttribute("profileNameWithholdingForm") ProfileNameWithholdingForm form,
      BindingResult bindingResult,
      Model model,
      @AuthenticationPrincipal OidcUser principal,
      RedirectAttributes redirectAttributes) {
    if (bindingResult.hasErrors()) {
      return profile(model, principal);
    }
    try {
      exchangeClient.updateNameWithholding(
          new NameWithholdingRequest(
              form.withholdName(), form.version() == null ? 0L : form.version()));
      redirectAttributes.addFlashAttribute("successToast", "notification.success.save");
    } catch (BackendServiceException e) {
      SectionFallback.rethrowHandOff(e);
      log.debug("Name-withholding update failed", e);
      if (e.getStatusCode() == 409 && "concurrency-conflict".equals(e.getProblemType())) {
        redirectAttributes.addFlashAttribute("errorToast", "error.concurrency.conflict");
      } else {
        redirectAttributes.addFlashAttribute("errorToast", "error.profile.update.failed");
      }
    } catch (Exception e) {
      SectionFallback.rethrowHandOff(e);
      log.error("Name-withholding update failed", e);
      redirectAttributes.addFlashAttribute("errorToast", "error.profile.update.failed");
    }
    return "redirect:/profile";
  }

  /**
   * Handles the RSI-handle form post without JavaScript (REQ-SEC-072); the page's script sends the
   * same form to {@link ProfileRsiHandleProxyController} instead.
   *
   * @param form validated handle payload
   * @param bindingResult validation errors carrier
   * @param model model used when re-rendering inline
   * @param principal authenticated OIDC user
   * @param redirectAttributes flash attributes carrier for the result toast
   * @return the inline {@code profile} view on validation failure, otherwise a redirect to {@code
   *     /profile}
   */
  @NotNull
  @PostMapping("/profile/rsi-handle")
  public String updateRsiHandle(
      @Valid @ModelAttribute("profileRsiHandleForm") ProfileRsiHandleForm form,
      BindingResult bindingResult,
      Model model,
      @AuthenticationPrincipal OidcUser principal,
      RedirectAttributes redirectAttributes) {
    if (bindingResult.hasErrors()) {
      return profile(model, principal);
    }
    try {
      identityClient.saveMyRsiHandle(
          new MyRsiHandleRequest(
              form.rsiHandle() == null ? "" : form.rsiHandle().trim(),
              form.version() == null ? 0L : form.version()));
      redirectAttributes.addFlashAttribute("successToast", "notification.success.save");
    } catch (BackendServiceException e) {
      SectionFallback.rethrowHandOff(e);
      log.debug("RSI handle update failed", e);
      if (e.getStatusCode() == 409 && "concurrency-conflict".equals(e.getProblemType())) {
        redirectAttributes.addFlashAttribute("errorToast", "error.concurrency.conflict");
      } else if (e.getStatusCode() == 409) {
        redirectAttributes.addFlashAttribute("errorToast", "profile.rsiHandle.taken");
      } else {
        redirectAttributes.addFlashAttribute("errorToast", "error.profile.update.failed");
      }
    } catch (Exception e) {
      SectionFallback.rethrowHandOff(e);
      log.error("RSI handle update failed", e);
      redirectAttributes.addFlashAttribute("errorToast", "error.profile.update.failed");
    }
    return "redirect:/profile";
  }

  /**
   * Picks the version of a setting with its own lock after a write.
   *
   * @param saved the version the backend answered, or {@code null} when it sent no body
   * @param priorVersion the submitted version; may be {@code null}
   * @return the answered version, or {@code priorVersion + 1} when the backend sent none
   */
  private static Long ownVersion(@Nullable Long saved, @Nullable Long priorVersion) {
    if (saved != null) {
      return saved;
    }
    return (priorVersion == null ? 0L : priorVersion) + 1;
  }

  /**
   * Reads the caller's user-row version after a write, for the sections that share it.
   *
   * @param priorVersion the submitted version; may be {@code null}
   * @return the current version, or {@code priorVersion + 1} when the lookup fails
   */
  private Long refreshedUserVersion(Long priorVersion) {
    try {
      UserDto me = identityClient.me();
      if (me != null && me.version() != null) {
        return me.version();
      }
    } catch (Exception e) {
      SectionFallback.rethrowHandOff(e);
      log.warn("Could not re-read the caller's user-row version; assuming the next one", e);
    }
    return (priorVersion == null ? 0L : priorVersion) + 1;
  }

  /**
   * Resolves a message-bundle key against the current request locale, returning the key itself when
   * unmapped so a missing translation degrades visibly rather than throwing.
   *
   * @param key the {@code messages.properties} key
   * @return the localized message, or {@code key} if no translation exists
   */
  private String msg(String key) {
    return messageSource.getMessage(key, null, key, LocaleContextHolder.getLocale());
  }

  /**
   * Returns the first field error's localized default message for a failed JSON bind, or the
   * generic update-failed message when none carries text.
   *
   * @param bindingResult the validation result carrying at least one error
   * @return a localized, user-presentable validation message
   */
  private String firstFieldError(@NotNull BindingResult bindingResult) {
    return bindingResult.getFieldErrors().stream()
        .map(FieldError::getDefaultMessage)
        .filter(message -> message != null && !message.isBlank())
        .findFirst()
        .orElseGet(() -> msg("error.profile.update.failed"));
  }

  /**
   * Derives the 1–2 letter monogram of the profile's identity tile from the display name, else the
   * username.
   *
   * <p>Two or more tokens yield their first letters ({@code "John Doe" -> "JD"}), one token its
   * first two characters; the result is upper-cased.
   *
   * @param displayName the display name; may be {@code null} or blank
   * @param username the fallback username; may be {@code null}
   * @return the initials, 0–2 characters; empty when no source is set
   */
  private static String computeInitials(String displayName, String username) {
    String base =
        displayName != null && !displayName.isBlank()
            ? displayName.trim()
            : (username != null ? username.trim() : "");
    if (base.isEmpty()) {
      return "";
    }
    String[] tokens = base.split("\\s+");
    String initials =
        tokens.length >= 2
            ? String.valueOf(tokens[0].charAt(0)) + tokens[1].charAt(0)
            : base.substring(0, Math.min(2, base.length()));
    return initials.toUpperCase(Locale.ROOT);
  }

  private Object getSingleClaim(@NotNull OidcUser principal, String claim) {
    Object value = principal.getAttribute(claim);
    if (value instanceof List<?> list && !list.isEmpty()) {
      return list.getFirst();
    }
    return value;
  }
}

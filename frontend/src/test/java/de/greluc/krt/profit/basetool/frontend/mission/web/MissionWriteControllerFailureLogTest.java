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

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendApiClient;
import de.greluc.krt.profit.basetool.frontend.kernel.livesync.LiveSyncLocalBus;
import de.greluc.krt.profit.basetool.frontend.mission.client.MissionBackendClient;
import de.greluc.krt.profit.basetool.frontend.mission.model.MissionForm;
import de.greluc.krt.profit.basetool.testsupport.logging.LogLines;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.context.MessageSource;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.validation.BeanPropertyBindingResult;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;

/**
 * Pins that a mission form whose planning rows or operation id do not read is logged by class and
 * position at WARN, never with the submitted text, and still returns to the form (REQ-OBS-004).
 */
class MissionWriteControllerFailureLogTest {

  private static final String MARKER = "SECRETMARKER06";

  private final LiveSyncLocalBus liveSyncLocalBus = mock(LiveSyncLocalBus.class);

  private final MissionBackendClient missionClient =
      new MissionBackendClient(mock(BackendApiClient.class));

  private final MissionWriteController controller =
      new MissionWriteController(
          missionClient,
          mock(MessageSource.class),
          mock(MissionPageController.class),
          liveSyncLocalBus,
          new MissionCreation(missionClient, liveSyncLocalBus));

  private final Logger logger = (Logger) LoggerFactory.getLogger(MissionWriteController.class);

  private final ListAppender<ILoggingEvent> appender = new ListAppender<>();

  @BeforeEach
  void attach() {
    appender.start();
    logger.addAppender(appender);
  }

  @AfterEach
  void detach() {
    logger.detachAppender(appender);
  }

  @Test
  void malformedPlanningRowsAreLoggedByPositionWithoutTheirText() {
    MissionForm form = form(null, "[{\"title\": " + MARKER + "}]", null);
    RedirectAttributesModelMap flash = new RedirectAttributesModelMap();

    String target = create(form, flash);

    assertThat(target).isEqualTo("redirect:/missions/new");
    assertThat(flash.getFlashAttributes().get("errorToast")).isEqualTo("error.mission.create");
    assertThat(appender.list)
        .singleElement()
        .satisfies(event -> {
          assertThat(event.getLevel()).isEqualTo(Level.WARN);
          assertThat(event.getFormattedMessage())
              .isEqualTo(
                  "Create mission failed on the submitted form (exception=StreamReadException"
                      + " line=1 column=12 path=[0])");
        });
    assertThat(LogLines.rendered(appender.list)).doesNotContain(MARKER);
  }

  @Test
  void aMalformedOperationIdOnCreateIsLoggedWithoutItsText() {
    RedirectAttributesModelMap flash = new RedirectAttributesModelMap();

    create(form(MARKER, null, null), flash);

    assertThat(appender.list)
        .singleElement()
        .satisfies(event ->
            assertThat(event.getFormattedMessage())
                .isEqualTo(
                    "Create mission failed on the submitted form"
                        + " (exception=IllegalArgumentException)"));
    assertThat(LogLines.rendered(appender.list)).doesNotContain(MARKER);
  }

  @Test
  void aMalformedOperationIdOnUpdateIsLoggedWithoutItsText() {
    UUID id = UUID.randomUUID();
    MissionForm form = form(MARKER, null, Boolean.FALSE);
    RedirectAttributesModelMap flash = new RedirectAttributesModelMap();

    String target =
        controller.updateMission(
            id,
            form,
            new BeanPropertyBindingResult(form, "missionForm"),
            new ExtendedModelMap(),
            null,
            flash);

    assertThat(target).isEqualTo("redirect:/missions/" + id);
    assertThat(flash.getFlashAttributes().get("errorToast")).isEqualTo("error.mission.update");
    assertThat(appender.list)
        .singleElement()
        .satisfies(event -> {
          assertThat(event.getLevel()).isEqualTo(Level.WARN);
          assertThat(event.getFormattedMessage())
              .isEqualTo(
                  "Update mission failed on the submitted form"
                      + " (exception=IllegalArgumentException)");
        });
    assertThat(LogLines.rendered(appender.list)).doesNotContain(MARKER);
  }

  private String create(MissionForm form, RedirectAttributesModelMap flash) {
    return controller.createMission(
        form,
        new BeanPropertyBindingResult(form, "missionForm"),
        new ExtendedModelMap(),
        null,
        flash);
  }

  /**
   * Builds a planned mission form with the given operation id and objective rows.
   *
   * @param operationId the submitted operation id, or {@code null}
   * @param objectivesJson the submitted objective rows, or {@code null}
   * @param dirty the schedule and flags dirty flags of an update, or {@code null} for "save"
   * @return the form
   */
  private static MissionForm form(String operationId, String objectivesJson, Boolean dirty) {
    return new MissionForm(
        "Convoy",
        null,
        null,
        "PLANNED",
        null,
        null,
        null,
        null,
        null,
        Boolean.FALSE,
        operationId,
        null,
        null,
        null,
        null,
        null,
        null,
        objectivesJson,
        null,
        null,
        null,
        null,
        null,
        null,
        dirty,
        dirty);
  }
}

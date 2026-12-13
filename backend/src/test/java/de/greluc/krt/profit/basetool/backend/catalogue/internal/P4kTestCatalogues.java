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

import com.github.luben.zstd.ZstdOutputStream;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCatalogueReader;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.reduced.P4kReducedCatalogueReader;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.util.UUID;
import java.util.zip.GZIPOutputStream;
import org.jetbrains.annotations.NotNull;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * The trimmed reduced LIVE catalogue the P4K import tests share, and ways to vary and compress it.
 *
 * <p>{@code p4k/catalogue-reduced-import-trimmed.json} is a subset of a real reduced LIVE export of
 * p4kx 0.5.1 (change 13220821): its head unchanged and the records of the version-2 fixture {@code
 * p4k/catalogue-v2-live-trimmed.json} with every row they are built from. Its loadouts are the
 * player ship's with four of its ports and the special ship's with one unresolved port; its one
 * paint is an Avenger paint whose item is not among its items; its four shops are described in
 * {@link P4kShopFixtures}. {@link P4kReducedRecords} finds and varies its records. The gzip and
 * zstd forms are made here, so they always match the JSON.
 */
public final class P4kTestCatalogues {

  /** The fixture's classpath location. */
  public static final String FIXTURE = "/p4k/catalogue-reduced-import-trimmed.json";

  /** The fixture's change number. */
  public static final String CHANGE_NUMBER = "13220821";

  /**
   * The version-2 fixture's classpath location: a subset of a LIVE export of p4kx 0.4.2 (change
   * {@value #V2_CHANGE_NUMBER}) that validates against {@code p4k/basetool-catalog.schema.json}.
   */
  public static final String V2_FIXTURE = "/p4k/catalogue-v2-live-trimmed.json";

  /** The version-2 fixture's change number. */
  public static final String V2_CHANGE_NUMBER = "12913470";

  /**
   * The reduced fixture's classpath location: a trimmed reduced LIVE export of p4kx 0.5.1 that
   * validates against {@code p4k/basetool-catalog-reduced.schema.json}.
   */
  public static final String REDUCED_FIXTURE = "/p4k/catalogue-reduced-live-trimmed.json";

  /** A {@code player} Shield of grade 3. */
  public static final UUID SHIELD = UUID.fromString("339bd641-8dfb-4bc1-b273-5ffc5f702fbb");

  /** Its class name. */
  public static final String SHIELD_CLASS = "SHLD_GODI_S01_AllStop_SCItem";

  /** A {@code player} cooler. */
  public static final UUID COOLER = UUID.fromString("04285ce3-561f-4377-b0db-c641e3fad1de");

  /** A {@code special} item. */
  public static final UUID SPECIAL_ITEM = UUID.fromString("00003571-11df-4b9d-a30d-1392d2a4bde7");

  /** A {@code player} ship. */
  public static final UUID PLAYER_SHIP = UUID.fromString("0079c5d5-1678-4f8c-85ba-18ca8f642af6");

  /** An {@code ai} ship. */
  public static final UUID AI_SHIP = UUID.fromString("0045b223-9bea-4ef5-a873-d1316830fe43");

  /** Its class name. */
  public static final String AI_SHIP_CLASS = "ANVL_Hornet_F7C_Mk2_AI_Super";

  /** A {@code mission} ship. */
  public static final UUID MISSION_SHIP = UUID.fromString("05189197-09f7-4869-8db2-5fe21886cda3");

  /** A {@code special} ship. */
  public static final UUID SPECIAL_SHIP = UUID.fromString("05a4f566-36a4-495c-99a4-dbedc5105cb6");

  /** A commodity. */
  public static final UUID ASLARITE = UUID.fromString("fde0cd65-8827-4b23-804d-cc8845dfa7ac");

  /** The window log p4kx writes the LIVE catalogue with ({@code --long=27}). */
  public static final int LIVE_WINDOW_LOG = 27;

  /** The default of {@code krt.p4k-import.loadout-row-limit-bytes}. */
  public static final long LOADOUT_ROW_LIMIT = 16_000_000L;

  /** The largest loadout row of the reduced LIVE export of change 13220821 by p4kx 0.5.1. */
  public static final int LARGEST_LIVE_LOADOUT_ROW_BYTES = 1_735_922;

  /** Shared mapper for building variants. */
  private static final JsonMapper MAPPER = JsonMapper.builder().build();

  /**
   * Builds the format dispatcher the gate and the import read through, over both readers.
   *
   * @return the dispatcher
   */
  @NotNull
  public static P4kCatalogueReaders readers() {
    return new P4kCatalogueReaders(
        new P4kCatalogueReader(MAPPER), new P4kReducedCatalogueReader(MAPPER), MAPPER);
  }

  /** Non-instantiable holder of static helpers. */
  private P4kTestCatalogues() {}

  /**
   * Reads the fixture as it is committed.
   *
   * @return the plain JSON bytes
   */
  public static byte @NotNull [] fixtureBytes() {
    return resourceBytes(FIXTURE);
  }

  /**
   * Reads a test resource as it is committed.
   *
   * @param resource the classpath location
   * @return the bytes
   * @throws IllegalStateException when the resource is missing
   */
  public static byte @NotNull [] resourceBytes(@NotNull String resource) {
    try (InputStream in = P4kTestCatalogues.class.getResourceAsStream(resource)) {
      if (in == null) {
        throw new IllegalStateException("Missing " + resource);
      }
      return in.readAllBytes();
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  /**
   * Reads the fixture as a mutable tree, varied through {@link P4kReducedRecords}.
   *
   * @return the root object, the envelope around {@code catalog}
   */
  @NotNull
  public static ObjectNode tree() {
    return (ObjectNode) MAPPER.readTree(fixtureBytes());
  }

  /**
   * Reads the version-2 fixture as it is committed.
   *
   * @return the plain JSON bytes
   */
  public static byte @NotNull [] v2FixtureBytes() {
    return resourceBytes(V2_FIXTURE);
  }

  /**
   * Reads the version-2 fixture as a mutable tree.
   *
   * @return the root object
   */
  @NotNull
  public static ObjectNode v2Tree() {
    return (ObjectNode) MAPPER.readTree(v2FixtureBytes());
  }

  /**
   * Reads the reduced fixture as a mutable tree.
   *
   * @return the root object, the envelope around {@code catalog}
   */
  @NotNull
  public static ObjectNode reducedTree() {
    return (ObjectNode) MAPPER.readTree(resourceBytes(REDUCED_FIXTURE));
  }

  /**
   * Sets the selection of one dataset in a reduced catalogue's completeness rows.
   *
   * @param root the reduced catalogue
   * @param path the dataset path
   * @param selection the selection
   * @return the root
   * @throws IllegalArgumentException when no completeness row names the dataset
   */
  @NotNull
  public static ObjectNode withSelection(
      @NotNull ObjectNode root, @NotNull String path, @NotNull String selection) {
    boolean found = false;
    for (JsonNode row : root.get("catalog").get("completeness")) {
      if (path.equals(row.get("path").stringValue())) {
        ((ObjectNode) row).put("selection", selection);
        found = true;
      }
    }
    if (!found) {
      throw new IllegalArgumentException("No completeness row names " + path);
    }
    return root;
  }

  /**
   * Serialises a tree.
   *
   * @param root the root
   * @return the plain JSON bytes
   */
  public static byte @NotNull [] bytes(@NotNull JsonNode root) {
    return MAPPER.writeValueAsBytes(root);
  }

  /**
   * Returns the build object of a tree's source.
   *
   * @param root the envelope
   * @return {@code catalog.source.build}
   */
  @NotNull
  public static ObjectNode build(@NotNull ObjectNode root) {
    return (ObjectNode) P4kReducedRecords.catalog(root).get("source").get("build");
  }

  /**
   * Returns the fixture with another change number.
   *
   * @param changeNumber the change number text
   * @return the plain JSON bytes
   */
  public static byte @NotNull [] withChangeNumber(@NotNull String changeNumber) {
    ObjectNode root = tree();
    build(root).put("changeNumber", changeNumber);
    return bytes(root);
  }

  /**
   * Returns the version-2 fixture with another change number.
   *
   * @param changeNumber the change number text
   * @return the plain JSON bytes
   */
  public static byte @NotNull [] v2WithChangeNumber(@NotNull String changeNumber) {
    ObjectNode root = v2Tree();
    ((ObjectNode) root.get("source").get("build")).put("changeNumber", changeNumber);
    return bytes(root);
  }

  /**
   * Finds the record of a GUID in a kind of a version-2 tree.
   *
   * @param root the version-2 root
   * @param kind the kind's field, e.g. {@code ships}
   * @param guid the GUID
   * @return the record
   */
  @NotNull
  public static ObjectNode v2Record(
      @NotNull ObjectNode root, @NotNull String kind, @NotNull UUID guid) {
    for (JsonNode node : (ArrayNode) root.get(kind)) {
      if (guid.toString().equals(node.get("guid").asString())) {
        return (ObjectNode) node;
      }
    }
    throw new IllegalArgumentException("No " + kind + " record " + guid);
  }

  /**
   * Builds the fixture with a player base ship and a same-name player edition of it, made from the
   * player and the AI ship; the base takes over the player ship's loadout.
   *
   * @param base the base's GUID
   * @param baseClass the base's class name
   * @param edition the edition's GUID
   * @param editionClass the edition's class name
   * @param name the in-game name both carry
   * @return the tree
   */
  @NotNull
  public static ObjectNode withEdition(
      @NotNull UUID base,
      @NotNull String baseClass,
      @NotNull UUID edition,
      @NotNull String editionClass,
      @NotNull String name) {
    ObjectNode root = tree();
    ObjectNode baseRecord = P4kReducedRecords.renameShip(root, PLAYER_SHIP, base);
    baseRecord.put("className", baseClass).putNull("variantOf");
    P4kReducedRecords.translate(root, baseRecord, "name", "en", name);
    ObjectNode editionRecord = P4kReducedRecords.renameShip(root, AI_SHIP, edition);
    editionRecord
        .put("className", editionClass)
        .put("playability", "player")
        .put("variantOf", base.toString());
    P4kReducedRecords.translate(root, editionRecord, "name", "en", name);
    P4kReducedRecords.moveLoadout(root, PLAYER_SHIP, base);
    return root;
  }

  /**
   * Compresses with gzip.
   *
   * @param plain the plain bytes
   * @return a gzip member
   */
  public static byte @NotNull [] gzip(byte @NotNull [] plain) {
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    try (OutputStream gzip = new GZIPOutputStream(out)) {
      gzip.write(plain);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
    return out.toByteArray();
  }

  /**
   * Compresses with zstd and long-distance matching over a 128 MiB window, as p4kx writes it.
   *
   * @param plain the plain bytes
   * @return a zstd frame
   */
  public static byte @NotNull [] zstd(byte @NotNull [] plain) {
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    try (OutputStream zstd = longWindowZstd(out, LIVE_WINDOW_LOG)) {
      zstd.write(plain);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
    return out.toByteArray();
  }

  /**
   * Opens a zstd encoder that writes one frame of unknown size with long-distance matching, so the
   * frame header declares the full window.
   *
   * @param sink the sink
   * @param windowLog the window log
   * @return the encoder
   * @throws IOException if the encoder rejects the parameters
   */
  public static @NotNull OutputStream longWindowZstd(@NotNull OutputStream sink, int windowLog)
      throws IOException {
    ZstdOutputStream zstd = new ZstdOutputStream(sink, 3);
    zstd.setLong(windowLog);
    return zstd;
  }
}

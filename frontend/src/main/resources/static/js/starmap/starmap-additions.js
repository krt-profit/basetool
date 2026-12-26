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

/** What extensions add to the details of a place (ADR-0483). The details do not know who adds what. */

/** @import { MapObject } from '/js/starmap/starmap-model.js' */

/** @typedef {ApiDto<'MapCommodityOffer'>} Offer */
/** @typedef {ApiDto<'MapTradeTerminal'>} Terminal */

/**
 * What one part of the app adds.
 *
 * @typedef {object} DetailsAddition
 * @property {(place: MapObject | null) => void} onPlace hears which place is on screen, null for none
 * @property {(terminals: Terminal[]) => void} onTrade hears what its terminals trade, each time it was
 *     read
 * @property {(button: HTMLElement) => void} onPress hears of a pressed button below the tabs
 * @property {(place: MapObject) => KrtHtml | null} head renders what stands below the head
 * @property {(terminal: Terminal) => KrtHtml | null} terminal renders what stands below a terminal's
 *     name
 * @property {(terminal: Terminal, offer: Offer) => KrtHtml | null} offer renders what stands below a
 *     commodity
 */

/** The additions to the details as one. */
export class DetailsAdditions {
    constructor() {
        /** @type {DetailsAddition[]} */
        this.parts = [];
    }

    /**
     * Adds one.
     *
     * @param {DetailsAddition} addition the addition
     */
    add(addition) {
        this.parts.push(addition);
    }

    /**
     * Tells them which place is on screen.
     *
     * @param {MapObject | null} place the place, or null for none
     */
    onPlace(place) {
        this.parts.forEach((part) => part.onPlace(place));
    }

    /**
     * Tells them what was read about the trade of the place.
     *
     * @param {Terminal[]} terminals its terminals
     */
    onTrade(terminals) {
        this.parts.forEach((part) => part.onTrade(terminals));
    }

    /**
     * Tells them of a pressed button.
     *
     * @param {HTMLElement} button the button
     */
    onPress(button) {
        this.parts.forEach((part) => part.onPress(button));
    }

    /**
     * Renders what stands below the head.
     *
     * @param {MapObject} place the place
     * @returns {(KrtHtml | null)[]} the additions
     */
    head(place) {
        return this.parts.map((part) => part.head(place));
    }

    /**
     * Renders what stands below the name of a terminal.
     *
     * @param {Terminal} terminal the terminal
     * @returns {(KrtHtml | null)[]} the additions
     */
    terminal(terminal) {
        return this.parts.map((part) => part.terminal(terminal));
    }

    /**
     * Renders what stands below a commodity.
     *
     * @param {Terminal} terminal its terminal
     * @param {Offer} offer the commodity
     * @returns {(KrtHtml | null)[]} the additions
     */
    offer(terminal, offer) {
        return this.parts.map((part) => part.offer(terminal, offer));
    }
}

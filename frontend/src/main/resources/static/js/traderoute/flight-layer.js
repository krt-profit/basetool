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

/** The full-screen layer a flight opens in (REQ-TRADE-155). */

import { krtModal } from '/js/kernel/krt-modal.js';
import { FlightView } from '/js/traderoute/flight-view.js';

/** @import { Flight } from '/js/traderoute/flight-state.js' */
/** @import { FlightViewPorts } from '/js/traderoute/flight-view.js' */

/** The id of the dialog, which `fragments/flight-layer.html` provides. */
const LAYER = 'flight-layer';

/**
 * What the layer needs beside the ports of the view.
 *
 * @typedef {object} FlightLayerPorts
 * @property {(flight: Flight) => string} heading names the flight in the head of the layer
 * @property {() => void} [onClosed] hears that the layer closed
 */

/**
 * Finds a part of the layer.
 *
 * @param {string} id its id
 * @returns {HTMLElement} the part
 */
const part = (id) => /** @type {HTMLElement} */ (document.getElementById(id));

/**
 * Opens a flight over the page. The layer closes with its button or once the flight is over.
 *
 * @param {FlightViewPorts & FlightLayerPorts} ports what the view and the layer work with
 */
export function openFlight(ports) {
    const { store, heading, onClosed } = ports;
    const layer = part(LAYER);
    const host = document.createElement('div');
    host.className = 'flight-view';
    part(`${LAYER}-content`).replaceChildren(host);
    const view = new FlightView(host, ports);
    const name = () => {
        if (store.flight) part(`${LAYER}-title`).textContent = heading(store.flight);
        else krtModal.close(layer);
    };
    const leave = store.listen(name);
    layer.addEventListener(
        'close',
        () => {
            leave();
            view.leave();
            host.remove();
            onClosed?.();
        },
        { once: true },
    );
    name();
    krtModal.open(layer, { focus: host.querySelector('#flight-step') });
}

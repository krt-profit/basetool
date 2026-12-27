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
import { showFrontendSuccessToast } from '/js/kernel/toast.js';
import { flightKey } from '/js/traderoute/flight-text.js';
import { FlightView } from '/js/traderoute/flight-view.js';
import { dropWish } from '/js/traderoute/last-wish.js';
import { openDialog } from '/js/traderoute/own-dialog.js';
import { routeText } from '/js/traderoute/route-text.js';

/** @import { Flight } from '/js/traderoute/flight-state.js' */
/** @import { FlightViewPorts } from '/js/traderoute/flight-view.js' */

/** The id of the dialog, which `fragments/flight-layer.html` provides. */
const LAYER = 'flight-layer';

/**
 * A flight that ended in the layer.
 *
 * @typedef {object} EndedHere
 * @property {Flight} flight the flight as it was last shown
 * @property {string | null} entryId its entry in the history, null when the answer that names it was lost
 */

/**
 * What the layer needs beside the ports of the view.
 *
 * @typedef {object} FlightLayerPorts
 * @property {(flight: Flight) => string} heading names the flight in the head of the layer
 * @property {(host: HTMLElement, ended: EndedHere, close: () => void) => Promise<boolean>} showEnd draws the
 *     end of the flight and tells whether it could
 * @property {() => void} [onClosed] hears that the layer closed
 */

/** Lets go of the view the layer holds, null while it holds none. */
let letGo = /** @type {(() => void) | null} */ (null);

/**
 * Finds a part of the layer.
 *
 * @param {string} id its id
 * @returns {HTMLElement} the part
 */
const part = (id) => /** @type {HTMLElement} */ (document.getElementById(id));

/** The ratings of the flight that is open, null while none is. */
let openRatings = /** @type {FlightView['ratings'] | null} */ (null);

/**
 * Reads the ratings of the open flight anew.
 *
 * @returns {boolean} whether one is open
 */
export function rateOpenFlight() {
    void openRatings?.refresh();
    return openRatings !== null;
}

/** Draws the open flight anew, whose ratings another view read. */
export function drawOpenFlight() {
    openRatings?.redraw();
}

/** @returns {HTMLElement} an element that fills the layer */
function viewHost() {
    const host = document.createElement('div');
    host.className = 'flight-view';
    return host;
}

/**
 * Opens a flight over the page. The layer closes with its button or once the flight is over; a flight
 * that ends here shows its end first. A view that is still open gives way, and hears so before the new
 * one opens, and an opening that is under way is cancelled.
 *
 * @param {FlightViewPorts & FlightLayerPorts} ports what the view and the layer work with
 */
export function openFlight(ports) {
    letGo?.();
    const { store, heading, showEnd, onClosed } = ports;
    const layer = /** @type {HTMLDialogElement} */ (part(LAYER));
    const content = part(`${LAYER}-content`);
    const title = part(`${LAYER}-title`);
    const host = viewHost();
    content.replaceChildren(host);
    let open = true;
    let flown = store.flight;
    const close = () => krtModal.close(layer);
    const ended = async (
        /** @type {Flight | null} */ flight,
        /** @type {string | null} */ entryId,
        isTold = false,
    ) => {
        leave();
        host.inert = true;
        const end = viewHost();
        const shown = flight !== null && (await showEnd(end, { flight, entryId }, close));
        if (!open) return;
        if (!shown) {
            if (!isTold)
                showFrontendSuccessToast(routeText(flightKey(flight ?? {}, 'flight.over')));
            close();
            return;
        }
        content.replaceChildren(end);
        title.textContent = routeText('entry.title');
        /** @type {HTMLElement | null} */ (end.querySelector('[tabindex="-1"]'))?.focus();
    };
    const view = new FlightView(host, {
        ...ports,
        onEnded: (flight, entryId) => void ended(flight, entryId),
    });
    openRatings = view.ratings;
    const name = () => {
        if (!store.flight) return;
        flown = store.flight;
        title.textContent = heading(flown);
    };
    const unlisten = store.listen((flight, { over, vague }) => {
        if (over) {
            void ended(flown, null, vague === 'over');
            return;
        }
        name();
        if (flight || (view.ending && !store.hidden)) return;
        leave();
        close();
    });
    const leave = () => {
        unlisten();
        view.leave();
        openRatings = null;
    };
    const gone = () => {
        layer.removeEventListener('close', closed);
        letGo = null;
        open = false;
        dropWish();
        leave();
        content.replaceChildren();
        onClosed?.();
    };
    // The browser reports a close late, when the next view may already stand in the open layer.
    const closed = () => {
        if (!layer.open) gone();
    };
    letGo = gone;
    layer.addEventListener('close', closed);
    name();
    openDialog(LAYER, { focus: host.querySelector('#flight-step') });
}

/** Closes the layer when it is open, and cancels an opening that is under way. */
export function closeFlight() {
    dropWish();
    krtModal.close(part(LAYER));
}

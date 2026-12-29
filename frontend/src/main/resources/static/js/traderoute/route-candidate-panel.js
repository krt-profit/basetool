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

/** The panel that ranks terminals for one more stop (REQ-TRADE-054 to REQ-TRADE-056). */

import { krtHtml } from '/js/kernel/krt-html.js';
import { heldDraw } from '/js/traderoute/held-draw.js';
import { candidateList } from '/js/traderoute/route-candidates.js';
import { cautiousFirst, isCautious } from '/js/traderoute/route-cautious.js';
import {
    duration,
    estimatedDuration,
    estimatedRate,
    money,
    SECONDS_PER_MINUTE,
} from '/js/traderoute/route-format.js';
import { isEnded, JOB_EXPIRED, RouteJobs } from '/js/traderoute/route-job.js';
import { refusalStatus, switchedOffStatus, workingStatus } from '/js/traderoute/route-status.js';
import { countText, refusedText, routeText } from '/js/traderoute/route-text.js';

/** @import { RankKey } from '/js/traderoute/route-candidates.js' */
/** @import { RouteChoices } from '/js/traderoute/route-choices.js' */
/** @import { EditBody } from '/js/traderoute/route-editor.js' */
/** @import { JobPorts, RouteJob } from '/js/traderoute/route-job.js' */
/** @import { RouteDraft } from '/js/traderoute/route-request.js' */

/** The key of what the member chose last in this browser tab. */
const CHOSEN_KEY = 'trade_route_append';

/**
 * What a stop is looked for.
 *
 * @typedef {object} CandidateAsk
 * @property {EditBody} edit the route
 * @property {EditBody} [renewed] the route without its base, for a base that expired
 * @property {number} position where the stop goes
 * @property {string} [soldCommodityId] the commodity the stop has to buy
 * @property {RouteDraft} request the working request
 * @property {Set<string>} taken the terminals on the route already
 * @property {boolean} appended whether the stop follows the last one
 * @property {boolean} holdable whether earlier cargo can stay
 * @property {number} stops how many stops the route has, a round trip's return counted
 * @property {number} ships how many ships fly
 * @property {string} verb the text of the button that takes a terminal
 */

/**
 * Reads what the member chose last.
 *
 * @param {() => Pick<Storage, 'getItem'>} storage opens the storage, which may refuse
 * @returns {{ key: RankKey, hold: boolean }} the choice, the onward flight and holding by default
 */
export function readChosen(storage) {
    try {
        const { key, hold } = JSON.parse(storage().getItem(CHOSEN_KEY) || '{}');
        return { key: key === 'upToHere' ? key : 'withOnwardFlight', hold: hold !== false };
    } catch (_ignored) {
        return { key: 'withOnwardFlight', hold: true };
    }
}

/** Ranks terminals and shows them with both keys. */
export class CandidatePanel {
    /**
     * @param {HTMLElement} root the element it is drawn in
     * @param {RouteChoices} choices the choices
     * @param {Pick<JobPorts, 'fetch' | 'later' | 'cancel'> & { storage: () => Storage }} ports what
     *     the panel works with, the storage of the browser tab among it
     */
    constructor(root, choices, ports) {
        this.root = root;
        this.choices = choices;
        this.ports = ports;
        this.chosen = readChosen(ports.storage);
        this.asked = /** @type {CandidateAsk | null} */ (null);
        this.found = /** @type {ApiDto<'TradeRouteCandidates'> | null} */ (null);
        this.status = /** @type {KrtHtml | null} */ (null);
        this.jobs = new RouteJobs({
            ...ports,
            onJob: (job) => this.take(job),
            onRefused: (refusal) => {
                const { asked } = this;
                if (refusal.code === JOB_EXPIRED && asked?.renewed) {
                    this.show({ ...asked, edit: asked.renewed, renewed: undefined });
                    return;
                }
                this.showStatus(refusalStatus(refusal, choices.limits.shortSearchStops));
            },
            onLost: () => this.showStatus(krtHtml`${routeText('status.ABORTED')}`),
            onSwitched: (isOff) =>
                this.showStatus(
                    (isOff ? switchedOffStatus() : workingStatus('candidate.running')).markup,
                ),
        });
        /** Draws the panel, after a press on it ended. */
        this.render = heldDraw(root, () => this.draw());
        root.addEventListener('click', (event) => this.press(event));
    }

    /** @returns {boolean} whether the earlier cargo stays with the next stop */
    holds() {
        return this.asked?.holdable === true && this.chosen.hold;
    }

    /**
     * Looks for terminals.
     *
     * @param {CandidateAsk} asked what is looked for
     */
    show(asked) {
        this.leave();
        this.asked = asked;
        this.found = null;
        this.showStatus(workingStatus('candidate.running').markup);
        const { edit, position, soldCommodityId } = asked;
        this.jobs.start('candidates', {
            edit,
            position,
            holdEarlierCargo: this.holds(),
            soldCommodityId,
        });
    }

    /** Gives up the running search for terminals. */
    leave() {
        if (this.jobs.followed !== null) this.jobs.stop();
        this.jobs.leave();
    }

    /**
     * Takes a state of the job.
     *
     * @param {RouteJob} job the job
     */
    take(job) {
        if (!isEnded(job)) return;
        const { candidates, refusal } = job.result ?? {};
        this.found = candidates ?? null;
        this.showStatus(
            candidates
                ? null
                : krtHtml`${refusal ? refusedText(refusal) : routeText('status.ABORTED')}`,
        );
    }

    /**
     * Shows a status line instead of a list.
     *
     * @param {KrtHtml | null} status the line, or null for none
     */
    showStatus(status) {
        this.status = status;
        this.render();
    }

    /**
     * Hears the switches of the panel.
     *
     * @param {Event} event the click
     */
    press(event) {
        const button = /** @type {Element} */ (event.target).closest('button');
        const { routeKey, routeHold } = button?.dataset ?? {};
        if (button?.hasAttribute('data-route-retry') && this.asked) {
            this.show(this.asked);
            this.root.focus();
        }
        if (routeKey === undefined && routeHold === undefined) return;
        if (routeKey !== undefined) this.chosen.key = /** @type {RankKey} */ (routeKey);
        if (routeHold !== undefined) this.chosen.hold = routeHold === 'true';
        this.remember();
        if (routeHold !== undefined && this.asked) this.show(this.asked);
        else this.render();
        this.focusSwitch({ routeKey, routeHold });
    }

    /**
     * Gives the focus to a switch of the panel.
     *
     * @param {DOMStringMap} data the data that names it
     */
    focusSwitch({ routeKey, routeHold }) {
        const attribute = routeKey === undefined ? 'data-route-hold' : 'data-route-key';
        const button = this.root.querySelector(`[${attribute}="${routeKey ?? routeHold}"]`);
        /** @type {HTMLElement | null} */ (button)?.focus();
    }

    /** Keeps the choice for the next stop in this tab. */
    remember() {
        try {
            this.ports.storage().setItem(CHOSEN_KEY, JSON.stringify(this.chosen));
        } catch (_ignored) {
            return;
        }
    }

    /** @returns {string | null} the end terminal the new stop comes right before, or null for none */
    target() {
        const { appended, request } = this.asked ?? {};
        return (appended && this.choices.terminal(request?.endTerminalId)?.name) || null;
    }

    /** @returns {string | null} why only one ranking is there, or null for two or an inserted stop */
    reasonForOneKey() {
        const { asked, found } = this;
        if (!asked?.appended || !found || found.withOnwardFlight) return null;
        if (asked.request.roundTrip) return routeText('candidate.one.roundTrip');
        return routeText(
            asked.request.endTerminalId ? 'candidate.one.end' : 'candidate.one.limit',
            this.choices.limits.routeStops,
        );
    }

    /**
     * Writes what the objective asks beyond the ranking.
     *
     * @returns {string | null} the line, or null when it asks nothing more
     */
    objectiveLine() {
        const { objective, timeLimitMinutes, minimumProfit } = this.asked?.request ?? {};
        const { now = {} } = this.found ?? {};
        const profit = now.cautious?.profit ?? now.profit ?? 0;
        if (objective === 'MAX_PROFIT' && typeof timeLimitMinutes === 'number') {
            return routeText(
                'candidate.limit',
                duration(timeLimitMinutes * SECONDS_PER_MINUTE),
                estimatedDuration(now.seconds),
            );
        }
        if (objective === 'FASTEST' && typeof minimumProfit === 'number') {
            return profit >= minimumProfit
                ? routeText('candidate.minimum.reached')
                : routeText(
                      'candidate.minimum',
                      isCautious(now.profit, profit)
                          ? routeText('cautious', money(profit))
                          : money(profit),
                      money(minimumProfit),
                  );
        }
        return null;
    }

    /** Draws the panel and leaves the focus on the switch that has it. */
    draw() {
        const { asked, found, chosen, status } = this;
        if (!asked) return;
        const now = found?.now;
        const twoKeys = Boolean(found?.withOnwardFlight);
        const key = twoKeys ? chosen.key : 'upToHere';
        const choice = (
            /** @type {string} */ attribute,
            /** @type {string} */ value,
            /** @type {boolean} */ on,
            /** @type {string} */ text,
        ) =>
            krtHtml`<button type="button" class="krt-segmented__item" ${attribute}="${value}" aria-pressed="${on}">${routeText(text)}</button>`;
        const hints = [
            this.objectiveLine(),
            this.reasonForOneKey(),
            twoKeys && asked.ships > 1 && routeText('candidate.convoy'),
        ].filter(Boolean);
        const used = /** @type {HTMLElement | null} */ (
            this.root.querySelector('.krt-segmented__item:focus')
        );
        krtHtml.set(
            this.root,
            krtHtml`${
                now
                    ? krtHtml`<p>${routeText('candidate.now')}: <strong>${cautiousFirst(
                          now.profit,
                          now.cautious?.profit,
                      )}</strong> · ${estimatedDuration(now.seconds)} · ${cautiousFirst(
                          now.profitPerHour,
                          now.cautious?.profitPerHour,
                          estimatedRate,
                      )} · ${countText('stops', asked.stops)}</p>`
                    : ''
            }${
                twoKeys
                    ? krtHtml`<div class="krt-segmented" role="group" aria-label="${routeText('candidate.key')}">${choice(
                          'data-route-key',
                          'withOnwardFlight',
                          key === 'withOnwardFlight',
                          'candidate.key.onward',
                      )}${choice('data-route-key', 'upToHere', key === 'upToHere', 'candidate.key.here')}</div>`
                    : ''
            }${
                asked.holdable
                    ? krtHtml`<div class="route-bar"><span>${routeText('candidate.hold')}</span><div class="krt-segmented" role="group" aria-label="${routeText(
                          'candidate.hold',
                      )}">${choice('data-route-hold', 'true', chosen.hold, 'candidate.hold.on')}${choice(
                          'data-route-hold',
                          'false',
                          !chosen.hold,
                          'candidate.hold.off',
                      )}</div></div><p class="form-hint">${routeText(
                          chosen.hold ? 'candidate.hold.on.hint' : 'candidate.hold.off.hint',
                      )}</p>`
                    : ''
            }${hints.map((hint) => krtHtml`<p class="form-hint">${hint}</p>`)}${
                status
                    ? krtHtml`<div class="alert alert-info route-status" role="status">${status}</div>`
                    : ''
            }${
                found
                    ? candidateList(found, {
                          key,
                          choices: this.choices,
                          request: asked.request,
                          taken: asked.taken,
                          verb: asked.verb,
                          holding: this.holds(),
                          target: this.target(),
                      })
                    : ''
            }`,
        );
        if (used) this.focusSwitch(used.dataset);
    }
}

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

/** The dialogs that mark a trade and find another way for it (REQ-TRADE-059, REQ-TRADE-060). */

import { krtHtml } from '/js/kernel/krt-html.js';
import { askLast, tellFailure } from '/js/kernel/last-wish.js';
import { openOwnDialog as openDialog } from '/js/kernel/own-dialog.js';
import { showFrontendSuccessToast } from '/js/kernel/toast.js';
import { openedFor, openOwnDialog } from '/js/traderoute/own-dialog.js';
import { availabilityOf } from '/js/traderoute/rating-objects.js';
import { sendReports } from '/js/traderoute/rating-report.js';
import { cautiousFirst, isCautious } from '/js/traderoute/route-cautious.js';
import { decimal, money, signed } from '/js/traderoute/route-format.js';
import { isEnded, JOB_EXPIRED, RouteJobs } from '/js/traderoute/route-job.js';
import { boughtAt, crowdedOut } from '/js/traderoute/route-marks.js';
import { refusalStatus, switchedOffStatus, workingStatus } from '/js/traderoute/route-status.js';
import { canInsert, editStops } from '/js/traderoute/route-stops.js';
import { countText, routeText } from '/js/traderoute/route-text.js';
import { aboard } from '/js/traderoute/route-timeline.js';

/**
 * Formats a pair of unit prices for an alternative trade.
 *
 * @param {number} purchase the purchase price
 * @param {number} sale the sale price
 * @returns {string} the two prices in aUEC per SCU
 */
function alternativePrices(purchase, sale) {
    return `${decimal(purchase, 2)} → ${decimal(sale, 2)} aUEC/SCU`;
}

/** @import { OpenedFor, OwnDialog } from '/js/traderoute/own-dialog.js' */
/** @import { DialogEditor } from '/js/traderoute/route-edit-dialogs.js' */
/** @import { JobPorts, RouteJob } from '/js/traderoute/route-job.js' */
/** @import { TradeAtStop } from '/js/traderoute/route-marks.js' */
/** @import { RouteFetch, RouteWriteOpts } from '/js/traderoute/route-write.js' */

/** @typedef {ApiDto<'TradeRouteAlternative'>} Alternative */

/**
 * What the dialog about another way is opened for.
 *
 * @typedef {object} TradeWithoutWay
 * @property {TradeAtStop} trade the marked trade
 * @property {string} terminalId the terminal the dialog names
 * @property {number[]} free the free SCU of all ships together after each stop
 */

const MARK = 'route-mark-modal';
const OTHER_WAY = 'route-other-way-modal';

/**
 * Finds a part of the dialogs.
 *
 * @template {HTMLElement} [T=HTMLElement]
 * @param {string} id its id
 * @returns {T} the part, which the page's template provides
 */
function markPart(id) {
    return /** @type {T} */ (document.getElementById(id));
}

/** Marks trades and offers what else a stop can load or where cargo can go. */
export class MarkDialog {
    /**
     * @param {DialogEditor} editor edits the shown route; every opening can be about another one
     * @param {Pick<JobPorts, 'fetch' | 'later' | 'cancel'>} ports what the search for alternatives
     *     works with
     * @param {(position: number, soldCommodityId: string) => void} insert lets the member insert a
     *     stop that buys a commodity
     */
    constructor(editor, ports, insert) {
        this.editor = editor;
        this.insert = insert;
        /** The dialog about another way with what it is opened for. */
        this.opening = /** @type {(OwnDialog & OpenedFor<TradeWithoutWay>) | null} */ (null);
        this.alternatives = /** @type {Alternative[]} */ ([]);
        this.chosen = /** @type {Set<number>} */ (new Set());
        this.jobs = new RouteJobs({
            ...ports,
            onJob: (job) => this.take(job),
            onRefused: (refusal) => {
                const { choices, renew } = this.editor;
                if (refusal.code === JOB_EXPIRED && renew) {
                    // Without the plan of the route the ways would count its holds as empty.
                    if (this.opening?.settle()) {
                        void renew.call(this.editor).catch(tellFailure);
                    }
                    return;
                }
                this.showStatus(refusalStatus(refusal, choices.limits.shortSearchStops));
            },
            onLost: () => this.showStatus(krtHtml`${routeText('status.ABORTED')}`),
            onSwitched: (isOff) =>
                this.showStatus(
                    (isOff ? switchedOffStatus() : workingStatus('way.running')).markup,
                ),
        });
        const list = markPart('route-other-way-list');
        list.addEventListener('change', (event) => {
            if (!this.opening?.current()) return;
            const box = /** @type {HTMLInputElement} */ (event.target);
            const index = Number(box.dataset.alternative);
            if (box.checked) this.chosen.add(index);
            else this.chosen.delete(index);
            this.renderChoice();
        });
        list.addEventListener('click', (event) => {
            const button = /** @type {Element} */ (event.target).closest('button');
            if (button?.hasAttribute('data-route-retry')) this.retry();
            const { alternative } = button?.dataset ?? {};
            if (alternative !== undefined) this.apply([this.alternatives[Number(alternative)]]);
        });
        markPart('route-other-way-take').addEventListener('click', () =>
            this.apply(this.alternatives.filter((_one, index) => this.chosen.has(index))),
        );
        markPart('route-other-way-replan').addEventListener('click', () => {
            if (this.opening?.settle()) this.editor.act('replan');
        });
        markPart('route-other-way-insert').addEventListener('click', () => {
            const about = this.opening?.settle();
            if (about) this.insert(about.trade.stop + 1, about.trade.commodityId);
        });
        markPart('route-other-way-report').addEventListener('click', (event) => {
            const button = /** @type {Element} */ (event.target).closest('button');
            if (button) this.report(button, ports.fetch.write);
        });
        markPart(OTHER_WAY).addEventListener('close', () => this.jobs.leave());
    }

    /**
     * Names the commodity of a trade.
     *
     * @param {TradeAtStop} trade the trade
     * @returns {string} the name
     */
    nameOf({ commodityId }) {
        return this.editor.choices.commodity(commodityId)?.name ?? routeText('chip.gone');
    }

    /**
     * Asks how much of a trade is left and marks it.
     *
     * @param {TradeAtStop} trade the trade
     */
    open(trade) {
        const left = /** @type {HTMLInputElement} */ (markPart('route-mark-left'));
        const form = /** @type {HTMLFormElement} */ (markPart('route-mark-form'));
        const { side, stop } = trade;
        const where = this.editor.nameOf(stop);
        markPart('route-mark-what').textContent = routeText(
            `mark.${side}`,
            this.nameOf(trade),
            where,
        );
        markPart('route-mark-left-label').textContent = routeText(`mark.left.${side}`);
        left.value = '0';
        const opening = openDialog(MARK);
        const about = openedFor(opening, trade, this.editor.held());
        form.onsubmit = async (event) => {
            event.preventDefault();
            const marked = about.settle();
            if (!marked) return;
            const remaining = Math.max(0, Math.trunc(Number(left.value) || 0));
            const isMarked = await askLast({ what: 'otherWay' }, () =>
                this.editor.mark(marked, remaining),
            );
            if (isMarked) this.offer(marked);
        };
    }

    /**
     * Offers another way for a marked trade: other commodities at its stop, or other buyers.
     *
     * @param {TradeAtStop} trade the marked trade
     */
    offer(trade) {
        const { editor } = this;
        const route = editor.route();
        const { terminalId = '', terminalName = '' } = route.stops?.[trade.stop] ?? {};
        const hold = editor.ships().reduce((sum, { plannedScu = 0 }) => sum + plannedScu, 0);
        const free = aboard(route).map((loaded) => hold - loaded);
        const sale = trade.side === 'SALE';
        this.alternatives = [];
        this.chosen.clear();
        markPart('route-other-way-report').hidden = false;
        markPart('route-other-way-what').textContent = routeText(
            `way.${trade.side}`,
            this.nameOf(trade),
            terminalName,
        );
        markPart('route-other-way-insert').hidden = !sale || !this.canInsertAfter(trade.stop);
        markPart('route-other-way-take').hidden = sale;
        const dialog = openOwnDialog(OTHER_WAY);
        const about = { trade, terminalId, free };
        this.opening = { ...dialog, ...openedFor(dialog, about, editor.held()) };
        const stop = sale ? boughtAt(route, editor.earlier(), trade) : trade.stop;
        if (stop === null) this.showStatus(krtHtml`${routeText('way.none')}`);
        else if (stop < this.editor.openStop()) {
            this.showStatus(krtHtml`${routeText('way.aboard')}`);
        } else {
            this.showStatus(workingStatus('way.running').markup);
            this.jobs.start('alternatives', { edit: editor.basis().edit, stop });
        }
        this.renderChoice();
    }

    /** Asks for the alternatives once more. */
    retry() {
        const about = this.opening?.current();
        if (about) this.offer(about.trade);
    }

    /**
     * Reports what the member found instead of the shown availability. The mark itself stays with
     * the route (REQ-TRADE-059).
     *
     * @param {HTMLButtonElement} button the button that names the value
     * @param {RouteFetch['write']} write sends the report
     */
    async report(button, write) {
        const { opening } = this;
        const about = opening?.current();
        if (!opening || !about) return;
        const { terminalId, trade } = about;
        const value = Number(button.dataset.ratingValue);
        const object = availabilityOf(terminalId, trade.commodityId, trade.side);
        const send = (/** @type {RouteWriteOpts} */ options) =>
            write({ ...options, dialog: opening });
        if ((await sendReports(send, [{ object, value }], button)) === 0) return;
        if (opening.isShown()) markPart('route-other-way-report').hidden = true;
        showFrontendSuccessToast(countText('report.done', 1));
    }

    /**
     * Whether a stop can follow another one.
     *
     * @param {number} stop its position
     * @returns {boolean} whether the route has room behind it
     */
    canInsertAfter(stop) {
        const { choices } = this.editor;
        const route = this.editor.route();
        return canInsert(route, choices.limits.routeStops) && stop + 1 <= editStops(route).length;
    }

    /**
     * Takes a state of the job.
     *
     * @param {RouteJob} job the job
     */
    take(job) {
        if (!isEnded(job)) return;
        const about = this.opening?.current();
        if (!about) return;
        const { side, commodityId } = about.trade;
        const found = job.result?.alternatives ?? [];
        this.alternatives =
            side === 'SALE'
                ? found.filter((alternative) => alternative.commodityId === commodityId)
                : found;
        if (this.alternatives.length === 0) this.showStatus(krtHtml`${routeText('way.none')}`);
        else this.renderList(side === 'SALE');
        this.renderChoice();
    }

    /**
     * Shows a line in the place of the list.
     *
     * @param {KrtHtml} markup what it says
     */
    showStatus(markup) {
        krtHtml.set(
            markPart('route-other-way-list'),
            krtHtml`<p class="route-status" role="status">${markup}</p>`,
        );
    }

    /**
     * Draws the alternatives, each with a checkbox, or with a button for another buyer.
     *
     * @param {boolean} sale whether they are other buyers
     */
    renderList(sale) {
        krtHtml.set(
            markPart('route-other-way-list'),
            krtHtml`<ul class="route-candidates">${this.alternatives.map(
                (
                    {
                        commodityName,
                        scu = 0,
                        purchasePrice = 0,
                        cautiousPurchasePrice,
                        sellTerminalName,
                        salePrice = 0,
                        cautiousSalePrice,
                        profit,
                        cautiousProfit,
                    },
                    index,
                ) => {
                    const includeMargin =
                        isCautious(purchasePrice, cautiousPurchasePrice) ||
                        isCautious(salePrice, cautiousSalePrice);
                    const facts = [
                        `${decimal(scu)} SCU`,
                        alternativePrices(purchasePrice, salePrice),
                        ...(includeMargin
                            ? [
                                  routeText(
                                      'cautious',
                                      alternativePrices(
                                          cautiousPurchasePrice ?? purchasePrice,
                                          cautiousSalePrice ?? salePrice,
                                      ),
                                  ),
                              ]
                            : []),
                        ...(sale ? [] : [routeText('way.sellsAt', sellTerminalName ?? '')]),
                        cautiousFirst(profit, cautiousProfit, (value) => signed(value ?? 0, money)),
                    ];
                    const text = krtHtml`<strong>${sale ? sellTerminalName : commodityName}</strong> <span class="text-muted">${facts.join(
                        ' · ',
                    )}</span>`;
                    return sale
                        ? krtHtml`<li class="route-candidate"><div class="route-candidate__what">${text}</div><button type="button" class="btn btn-outline" data-alternative="${index}" aria-label="${routeText('way.sellThere')}: ${sellTerminalName}">${routeText(
                              'way.sellThere',
                          )}</button></li>`
                        : krtHtml`<li><label class="check-row"><input type="checkbox" data-alternative="${index}"><span>${text}</span></label></li>`;
                },
            )}</ul>`,
        );
    }

    /** Shows how many alternatives are chosen, what is free and which ones no longer fit. */
    renderChoice() {
        const about = this.opening?.current();
        if (!about) return;
        const { alternatives, chosen } = this;
        const { trade, free } = about;
        const take = /** @type {HTMLButtonElement} */ (markPart('route-other-way-take'));
        take.textContent = routeText('way.take', chosen.size);
        take.disabled = chosen.size === 0;
        const crowded = crowdedOut(alternatives, chosen, free);
        for (const box of markPart('route-other-way-list').querySelectorAll('input')) {
            box.disabled = crowded.has(Number(box.dataset.alternative));
        }
        const hint = markPart('route-other-way-free');
        hint.hidden = trade.side !== 'PURCHASE';
        hint.textContent = countText('way.free', free[trade.stop] ?? 0);
    }

    /**
     * Adds alternatives to the plan.
     *
     * @param {Alternative[]} taken the alternatives
     */
    apply(taken) {
        if (!this.opening?.settle()) return;
        this.editor.addTrades(
            taken.map(({ commodityId = '', buyStop = 0, sellStop = 0, scu = 0 }) => ({
                commodityId,
                buyStop,
                sellStop,
                scu,
            })),
            taken.map(({ commodityName }) => commodityName).join(', '),
        );
    }
}

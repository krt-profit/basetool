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

import {
    showFrontendErrorToast,
    showFrontendSuccessToast,
    showKrtConfirm,
} from '/js/kernel/toast.js';
import { krtHtml } from '/js/kernel/krt-html.js';
import {
    bindPager,
    pagerLabels,
    reloadedBeyondEnd,
    renderPager,
} from '/js/catalogue/catalogue-pager.js';
import { byId as $, idOf } from '/js/catalogue/catalogue-link-admin.js';
import {
    PAGE_URL,
    objectName,
    questionLabel,
    readJson,
    readList,
    storageChips,
    t,
    typeAndSystem,
} from '/js/catalogue/starmap-common.js';

/** @typedef {ApiDto<'StarmapStorageProposalDto'>} StarmapProposal */

/**
 * What the proposal list needs from the page: its section seam for the dismissal, and the
 * storage-place dialog that confirms a proposal.
 *
 * @typedef {object} ProposalPageSeams
 * @property {{ write: (opts: KrtWriteOpts) => Promise<KrtWriteResult> }} sections the page's section seam
 * @property {(proposal: StarmapProposal) => void} createPlace opens the storage-place dialog on the
 *     proposal's object
 */

/**
 * The proposals the list shows, by id, so a row's action finds its proposal.
 *
 * @type {Map<string, StarmapProposal>}
 */
const shownProposals = new Map();

let proposalsPage = 0;

/** @type {ProposalPageSeams | null} */
let proposalSeams = null;

/**
 * Names the UEX places a proposal stands for.
 *
 * @param {StarmapProposal} p the proposal
 * @returns {string} their UEX names, empty for a proposal of the player storage alone
 */
function uexNames(p) {
    return (p.uexPlaces || [])
        .map((place) => place.name || '')
        .filter(Boolean)
        .join(', ');
}

/**
 * Renders one proposal row: the object with the UEX places linked to it, marked when it is hidden
 * in the starmap, its registration, or that the game registers none, with the objects whose
 * storage it holds, and the actions to create the place or dismiss the proposal (REQ-P4K-086).
 *
 * @param {StarmapProposal} p the proposal
 * @returns {KrtHtml} the row markup
 */
export function proposalRow(p) {
    const sharers = p.sharedBy || [];
    const sharedBy = sharers.length
        ? krtHtml`<span class="cell-sub">${t('proposalSharedBy')}: ${sharers
              .map(objectName)
              .join(', ')}</span>`
        : '';
    const hidden = p.hiddenInStarmap
        ? krtHtml`<span class="cell-sub"><span class="chip chip--muted" data-testid="starmap-proposal-hidden">${t(
              'proposalHiddenInStarmap',
          )}</span></span>`
        : '';
    const names = uexNames(p);
    const uex = names
        ? krtHtml`<span class="cell-sub" data-testid="starmap-proposal-uex">${t('proposalUex')}: ${names}</span>`
        : '';
    const storage = p.storage
        ? storageChips(p.storage)
        : krtHtml`<span class="chip chip--muted" data-testid="starmap-proposal-no-storage">${t(
              'proposalNoStorage',
          )}</span>`;
    return krtHtml`<tr data-testid="starmap-proposal-row" data-proposal-id="${idOf(p)}"><td><span class="cell-title">${objectName(
        p,
    )}</span><span class="cell-sub data-value--mono">${p.className || ''}</span>${uex}${hidden}</td><td data-testid="starmap-proposal-storage">${typeAndSystem(
        p,
    )}<span class="cell-sub">${storage}</span>${sharedBy}</td><td class="cell-actions"><button type="button" class="btn btn-ghost btn-xs" data-proposal-create>${t(
        'storageCreate',
    )}</button> <button type="button" class="btn btn-quiet-danger btn-xs" data-proposal-dismiss>${t(
        'proposalDismiss',
    )}</button></td></tr>`;
}

/**
 * Loads one page of the open proposals.
 *
 * @param {number} page the zero-based page
 */
export function loadProposals(page) {
    readList('starmap-proposals', () =>
        readJson(
            `${PAGE_URL}/storage-proposals?${new URLSearchParams({ page: String(page) })}`,
            'starmap-proposals',
        ).then((/** @type {ApiPage<'StarmapStorageProposalDto'> | null} */ result) => {
            if (!result) return;
            if (reloadedBeyondEnd(page, result, loadProposals)) return;
            proposalsPage = page;
            const rows = result.content || [];
            shownProposals.clear();
            rows.forEach((p) => shownProposals.set(idOf(p), p));
            const body = $('starmap-proposals');
            const empty = $('starmap-proposals-empty');
            if (empty) empty.hidden = rows.length > 0;
            if (body) krtHtml.set(body, rows.map(proposalRow));
            renderPager($('starmap-proposals-pager'), result, pagerLabels(t));
        }),
    );
}

/** Reloads the page of proposals the list shows, so a settled proposal leaves it. */
export function reloadProposals() {
    loadProposals(proposalsPage);
}

/**
 * Asks before dismissing a proposal for good, then sends the dismissal and reloads the list; a
 * proposal settled meanwhile reloads it with the conflict toast.
 *
 * @param {StarmapProposal} p the proposal
 * @param {HTMLButtonElement} button the dismiss button
 */
function dismissProposal(p, button) {
    const seams = proposalSeams;
    if (!seams) return;
    showKrtConfirm(
        t('proposalDismissTitle'),
        t('proposalDismissText').replace('{0}', questionLabel(p)),
        t('proposalDismissConfirm'),
    ).then((confirmed) => {
        if (!confirmed) return;
        seams.sections
            .write({
                method: 'POST',
                url: `${PAGE_URL}/storage-proposals/${encodeURIComponent(idOf(p))}/dismissal`,
                payload: { starmapObjectGuid: p.guid },
                submitter: button,
                toast: false,
                errorMessage: t('error'),
                onConflict() {
                    showFrontendErrorToast(t('conflict'));
                    reloadProposals();
                    return true;
                },
            })
            .then((result) => {
                if (!result.ok) return;
                showFrontendSuccessToast(t('toastDismissed'));
                reloadProposals();
            });
    });
}

/**
 * Handles the proposal list's clicks: the storage-place opener and the dismissal.
 *
 * @param {MouseEvent} e the click
 */
function onProposalsClick(e) {
    const target = e.target instanceof Element ? e.target : null;
    const button = target
        ? target.closest('button[data-proposal-create], button[data-proposal-dismiss]')
        : null;
    const row = button ? button.closest('tr[data-proposal-id]') : null;
    if (!(button instanceof HTMLButtonElement) || !(row instanceof HTMLElement)) return;
    const p = shownProposals.get(row.dataset.proposalId || '');
    if (!p || !proposalSeams) return;
    if (button.matches('[data-proposal-create]')) {
        proposalSeams.createPlace(p);
    } else {
        dismissProposal(p, button);
    }
}

/**
 * Wires the proposal list's pager and row actions to the page's seams.
 *
 * @param {ProposalPageSeams} seams the page's section seam and storage-place dialog
 */
export function bindProposals(seams) {
    proposalSeams = seams;
    bindPager($('starmap-proposals-pager'), loadProposals);
    const body = $('starmap-proposals');
    if (body) body.addEventListener('click', onProposalsClick);
}

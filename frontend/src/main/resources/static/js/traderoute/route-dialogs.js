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

/** The dialogs that save, rename and share a route and open a code (REQ-TRADE-111). */

import { krtFetch } from '/js/kernel/krt-fetch.js';
import { krtModal } from '/js/kernel/krt-modal.js';
import { groupedCode, lookUpShareCode, shareLink } from '/js/kernel/krt-share-code.js';
import { showFrontendSuccessToast, showKrtConfirm } from '/js/kernel/toast.js';
import { routeText } from '/js/traderoute/route-text.js';

/** @typedef {ApiDto<'SavedRouteSummary'>} SavedRoute */
/** @typedef {ApiDto<'SharedRouteSummary'>} SharedRoute */

/**
 * What a new saved or shared route is made from.
 *
 * @typedef {{ jobId: string, routeIndex: number }} ComputedRoute
 */

/** The address of the stored routes. */
const ROUTES = '/api/proxy/trade-routes';

/** The most characters of a route's name. */
const LONGEST_NAME = 80;

/** The status of a refused budget. */
const TOO_MANY_REQUESTS = 429;

/**
 * Finds an element the page's template provides.
 *
 * @template {HTMLElement} [T=HTMLElement]
 * @param {string} id its id
 * @returns {T} the element
 */
function element(id) {
    return /** @type {T} */ (document.getElementById(id));
}

/**
 * Hears a form once per opening of its dialog.
 *
 * @param {string} id the form's id
 * @param {(submitter: HTMLButtonElement) => Promise<void>} submit what it does
 */
function onSubmit(id, submit) {
    const form = /** @type {HTMLFormElement} */ (element(id));
    form.onsubmit = (event) => {
        event.preventDefault();
        submit(/** @type {HTMLButtonElement} */ (event.submitter));
    };
}

/**
 * Prefills the name of a route.
 *
 * @param {HTMLInputElement} field the field
 * @param {string} title the route's stop sequence
 */
function prefill(field, title) {
    field.value = title.slice(0, LONGEST_NAME);
}

/**
 * Asks for a name and a note and saves a computed route.
 *
 * @param {ComputedRoute} source the job result
 * @param {string} title the stop sequence, the suggested name
 * @param {{ saved: number, limit: number }} places how many routes the member has and may have
 * @param {(route: SavedRoute) => void} onSaved hears of the saved route
 */
export function openSaveDialog(source, title, { saved, limit }, onSaved) {
    const name = /** @type {HTMLInputElement} */ (element('route-save-name'));
    const note = /** @type {HTMLTextAreaElement} */ (element('route-save-note'));
    prefill(name, title);
    note.value = '';
    const count = element('route-save-count');
    count.textContent = routeText('saved.places', saved, limit);
    count.classList.toggle('text-warning', saved >= limit);
    onSubmit('route-save-form', async (submitter) => {
        await krtFetch.write({
            method: 'POST',
            url: `${ROUTES}/saved`,
            payload: { source, name: name.value.trim(), note: note.value.trim() || null },
            successMessage: routeText('saved.done'),
            errorMessage: routeText('saved.failed'),
            submitter,
            onSuccess: (route) => {
                krtModal.close('route-save-modal');
                onSaved(route);
            },
        });
    });
    krtModal.open('route-save-modal', { focus: name });
}

/**
 * Asks for another name and note of a saved route.
 *
 * @param {{ id: string, name: string, note: string, labelVersion: number }} route the route
 * @param {() => void} onDone hears that the label changed or is out of date
 */
export function openRenameDialog(route, onDone) {
    const name = /** @type {HTMLInputElement} */ (element('route-rename-name'));
    const note = /** @type {HTMLTextAreaElement} */ (element('route-rename-note'));
    name.value = route.name;
    note.value = route.note;
    onSubmit('route-rename-form', async (submitter) => {
        await krtFetch.write({
            method: 'PUT',
            url: `${ROUTES}/saved/${route.id}/label`,
            payload: {
                name: name.value.trim(),
                note: note.value.trim() || null,
                labelVersion: route.labelVersion,
            },
            successMessage: routeText('rename.done'),
            errorMessage: routeText('rename.failed'),
            submitter,
            onSuccess: () => {
                krtModal.close('route-rename-modal');
                onDone();
            },
        });
    });
    krtModal.open('route-rename-modal', { focus: name });
}

/**
 * Copies a text and says so.
 *
 * @param {string} text the text
 * @param {string} done the key of the text that confirms it
 */
export async function copy(text, done) {
    await navigator.clipboard.writeText(text);
    showFrontendSuccessToast(routeText(done));
}

/**
 * Asks whether to revoke a share and does so.
 *
 * @param {string} id the shared route
 * @param {() => void} onRevoked hears that the share is gone
 */
export async function revokeShare(id, onRevoked) {
    const sure = await showKrtConfirm(
        routeText('revoke.title'),
        routeText('revoke.text'),
        routeText('revoke'),
    );
    if (!sure) return;
    await krtFetch.write({
        method: 'DELETE',
        url: `${ROUTES}/shared/${id}`,
        successMessage: routeText('revoke.done'),
        errorMessage: routeText('revoke.failed'),
        submitter: false,
        onSuccess: onRevoked,
    });
}

/**
 * Asks whether to delete a saved route and does so.
 *
 * @param {{ id: string, name: string, contentVersion: number }} route the route
 * @param {() => void} onDone hears that the route is gone or was changed meanwhile
 */
export async function deleteSaved(route, onDone) {
    const sure = await showKrtConfirm(
        routeText('delete.title'),
        routeText('delete.text', route.name),
        routeText('delete'),
    );
    if (!sure) return;
    await krtFetch.write({
        method: 'DELETE',
        url: `${ROUTES}/saved/${route.id}?contentVersion=${route.contentVersion}`,
        successMessage: routeText('delete.done'),
        errorMessage: routeText('delete.failed'),
        submitter: false,
        onSuccess: onDone,
    });
}

/**
 * Asks for a name, shares a route and then shows its code and link.
 *
 * @param {{ source: ComputedRoute } | { savedRouteId: string }} origin what is shared
 * @param {string} title the suggested name
 */
export function openShareDialog(origin, title) {
    const name = /** @type {HTMLInputElement} */ (element('route-share-name'));
    const form = element('route-share-form');
    const done = element('route-share-done');
    form.hidden = false;
    done.hidden = true;
    prefill(name, title);
    onSubmit('route-share-form', async (submitter) => {
        await krtFetch.write({
            method: 'POST',
            url: `${ROUTES}/shared`,
            payload: { ...origin, name: name.value.trim() },
            toast: false,
            errorMessage: routeText('share.failed'),
            submitter,
            onSuccess: (/** @type {Required<SharedRoute>} */ route) => {
                form.hidden = true;
                done.hidden = false;
                showShare(route);
            },
        });
    });
    krtModal.open('route-share-modal', { focus: name });
}

/**
 * Shows the code and the link of a share.
 *
 * @param {Required<SharedRoute>} route the share
 */
function showShare({ id, code }) {
    const link = shareLink('ROUTE', code);
    element('route-share-code').textContent = groupedCode(code);
    /** @type {HTMLInputElement} */ (element('route-share-link')).value = link;
    const copyCode = element('route-share-copy-code');
    copyCode.onclick = () => copy(groupedCode(code), 'copied.code');
    element('route-share-copy-link').onclick = () => copy(link, 'copied.link');
    element('route-share-revoke').onclick = () =>
        revokeShare(id, () => krtModal.close('route-share-modal'));
    copyCode.focus();
}

/**
 * Lets a form with one code field open what the code stands for.
 *
 * @param {string} prefix what the ids of the form, its field and its message start with
 */
export function bindCodeForm(prefix) {
    const field = /** @type {HTMLInputElement} */ (element(`${prefix}-code`));
    const problem = element(`${prefix}-problem`);
    onSubmit(`${prefix}-form`, async (submitter) => {
        problem.hidden = true;
        const found = await lookUpShareCode(field.value, submitter);
        if (typeof found === 'string') {
            window.location.assign(found);
            return;
        }
        problem.textContent = routeText(
            found.status === TOO_MANY_REQUESTS ? 'code.tooMany' : 'code.unknown',
        );
        problem.hidden = false;
        field.focus();
    });
}

/** Opens the dialog that asks for a share code. */
export function openCodeDialog() {
    const field = /** @type {HTMLInputElement} */ (element('route-open-code'));
    field.value = '';
    element('route-open-problem').hidden = true;
    bindCodeForm('route-open');
    krtModal.open('route-open-modal', { focus: field });
}

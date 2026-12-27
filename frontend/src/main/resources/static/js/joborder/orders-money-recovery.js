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

import { isConflict, isLockHeld } from '/js/kernel/krt-conflict.js';
import { krtFetch } from '/js/kernel/krt-fetch.js';
import { showFrontendErrorToast, showFrontendSuccessToast } from '/js/kernel/toast.js';
import { joborderHooks } from '/js/joborder/joborder-hooks.js';

/** @typedef {ApiDto<'ProvideJobOrderMoneyDto'>} ProvisionTerms */
/** @typedef {ApiDto<'MoveJobOrderMoneyDto'>} MovementTerms */
/** @typedef {ApiDto<'JobOrderMoneyOutcome'>} MoneyOutcome */
/** @typedef {Omit<ApiDto<'SettleJobOrderMoneyDto'>, 'operationId'>} SettlementTerms */
/** @typedef {Omit<ApiDto<'ReassignJobOrderMoneyDto'>, 'operationId'>} ReassignmentTerms */
/** @typedef {Omit<ApiDto<'CorrectJobOrderMoneyDto'>, 'operationId'>} CorrectionTerms */
/**
 * @typedef {{ command: 'movements', terms: Omit<MovementTerms, 'operationId'> }
 *     | { command: 'movements/settlement', terms: SettlementTerms }
 *     | { command: 'movements/reassignment', terms: ReassignmentTerms, destinationNumber: string }}
 *     MovementDraft
 */
/**
 * @typedef {{ command: 'provisions', terms: Omit<ProvisionTerms, 'operationId'> }
 *     | MovementDraft | { command: 'corrections', terms: CorrectionTerms }} Draft
 */
/** @typedef {ApiDto<'ReplaceJobOrderBankAttemptDto'>} RepairTerms */
/** @typedef {{ command: 'bank-replacement', existingOperationId: string, terms: RepairTerms }} RepairDraft */
/** @typedef {(Draft | Omit<RepairDraft, 'existingOperationId'>) & { operationId: string, reference: string }} Submission */

/** @satisfies {Record<Exclude<NonNullable<MoneyOutcome['state']>, 'SUBMITTING'>, { show: (text: string) => void; message: string }>} */
const outcomeNotices = {
    WAITING: { show: showFrontendSuccessToast, message: 'bankWaiting' },
    AUTHORISED: { show: showFrontendSuccessToast, message: 'bankAuthorised' },
    POSTED: { show: showFrontendSuccessToast, message: 'recorded' },
    REJECTED: { show: showFrontendErrorToast, message: 'bankRejected' },
    CANCELLED: { show: showFrontendErrorToast, message: 'bankCancelled' },
    REVERSED: { show: showFrontendErrorToast, message: 'bankReversed' },
    CLARIFICATION: { show: showFrontendErrorToast, message: 'bankClarification' },
};

/**
 * @param {MoneyOutcome | null} outcome a command or lookup response
 * @returns the notice for a recognized outcome, or null until the state is known
 */
function outcomeNotice(outcome) {
    const state = outcome?.state;
    return state && state !== 'SUBMITTING' && Object.hasOwn(outcomeNotices, state)
        ? outcomeNotices[state]
        : null;
}

/**
 * Matches the exact accepted logical attempt, including a replacement's expected revision.
 *
 * @param {Submission} terms the staged immutable submission
 * @param {MoneyOutcome | null} outcome the returned outcome
 * @returns {boolean} whether the outcome matches the immutable submission
 */
function matchesOutcome(terms, outcome) {
    if (!outcome || outcome.operationId !== terms.operationId || !outcomeNotice(outcome))
        return false;
    if (terms.command !== 'bank-replacement') return true;
    return (
        outcome.amount === terms.terms.amount &&
        (terms.terms.outsideBank
            ? outcome.bankHandling === false && outcome.state === 'POSTED'
            : outcome.linkedRevision === Number(terms.terms.revision) + 1)
    );
}

/**
 * Builds the original command URL and wire terms for a staged submission.
 *
 * @param {string} url the Order money resource
 * @param {Submission} terms the staged immutable submission
 */
function commandRequest(url, terms) {
    if (terms.command === 'bank-replacement') {
        return {
            url: `${url}/operations/${terms.operationId}/bank-replacement`,
            payload: terms.terms,
        };
    }
    return {
        url: `${url}/${terms.command}`,
        payload: { ...terms.terms, operationId: terms.operationId },
    };
}

/** The codes whose refusal says that the original operation can never book. */
const NEVER_BOOKS = ['MONEY_PROVISION_REFUSED', 'MONEY_MOVEMENT_REFUSED'];

/**
 * The code of a replacement whose revision another attempt has taken. Any other 409, such as a held
 * lock or a version race, ended one request only and leaves the replacement's outcome open.
 */
const REPLACEMENT_OVERTAKEN = ['BUSINESS_CONFLICT'];

/**
 * Tells whether a request was refused with one of the given conflict codes.
 *
 * @param {unknown} status the HTTP status
 * @param {unknown} problem the relayed problem document
 * @param {string[]} codes the problem codes
 * @returns {boolean} true for a 409 with one of the codes
 */
function conflictsWith(status, problem, codes) {
    return (
        status === 409 &&
        problem !== null &&
        typeof problem === 'object' &&
        'code' in problem &&
        codes.some((code) => problem.code === code)
    );
}

/**
 * Claims an existing local submission for the currently open account and order.
 *
 * @param {HTMLElement} root the workspace carrying the account and order ids
 * @returns {Submission | null} immutable terms to transfer to the session store
 */
function takeLocalSubmission(root) {
    if (!root.dataset.accountId || !root.dataset.orderId) return null;
    const key = `krt:order-provision:${root.dataset.accountId}:${root.dataset.orderId}`;
    try {
        const raw = localStorage.getItem(key);
        if (!raw) return null;
        localStorage.removeItem(key);
        const saved = JSON.parse(raw);
        if (!saved?.operationId) return null;
        const { operationId, command, existingOperationId: _, ...rest } = saved;
        return command
            ? { command, operationId, ...rest, reference: crypto.randomUUID() }
            : { command: 'provisions', operationId, terms: rest, reference: crypto.randomUUID() };
    } catch {
        return null;
    }
}

/**
 * Binds outcome recovery to the authenticated account and the current order.
 *
 * @param {HTMLElement} root the recovery controls and account scope
 * @param {(draft: Submission) => void} restoreRefused the editor for the refused terms
 */
export function bindMoneyRecovery(root, restoreRefused) {
    const url = `/orders/${root.dataset.orderId}/money`;
    const draftUrl = `${url}/draft`;
    let legacy = takeLocalSubmission(root);
    const banner = root.querySelector('[data-money-recovery]');
    const check = root.querySelector('[data-money-check]');
    const retry = root.querySelector('[data-money-retry]');
    /** @type {Promise<boolean> | null} */
    let recovering = null;
    let sending = false;
    let opening = false;
    /** @type {string | null} */
    let retryReference = null;

    if (
        !(banner instanceof HTMLElement) ||
        !(check instanceof HTMLButtonElement) ||
        !(retry instanceof HTMLButtonElement)
    ) {
        throw new Error('The order money recovery controls are missing');
    }

    /** @param {boolean} waiting whether the result is being resolved */
    const showWaiting = (waiting) => {
        check.disabled = waiting;
        banner.setAttribute('aria-busy', String(waiting));
    };

    /** @param {string | null} reference the attempt whose last lookup permits an explicit retry */
    const offerRetry = (reference) => {
        retryReference = reference;
        retry.hidden = reference === null;
    };

    /** @returns {Promise<Submission | null>} the current session's unexpired submission */
    const pending = () => krtFetch.getJson(draftUrl);

    /**
     * Changes the recovery slot without mutating the money ledger.
     *
     * @param {'POST' | 'DELETE'} method the draft operation
     * @param {string} target the slot or its exact staging attempt
     * @param {Submission} [payload] the original terms to stage
     */
    const changeDraft = (method, target, payload) =>
        krtFetch.write({
            method,
            url: target,
            payload,
            toast: false,
            onError: () => true,
            onNetworkError: () => true,
        });

    /**
     * Clears only this resolved operation from the account's current order slot.
     *
     * @param {Submission} terms the resolved submission
     * @returns {Promise<boolean>} whether this operation still held the recovery slot
     */
    const forget = async (terms) => {
        const result = await changeDraft('DELETE', `${draftUrl}/${terms.reference}`);
        banner.hidden = result.ok && !result.redirected;
        return banner.hidden;
    };

    /** Reads the current holder and order state after a resolved submission. */
    const refresh = () =>
        joborderHooks.refreshOrderSection?.(['money', 'header', 'actions', 'participations'], {
            broadcast: false,
        });

    /**
     * Removes a resolved operation and refreshes its visible effects.
     *
     * @param {Submission} terms the submitted terms
     * @param {MoneyOutcome} outcome the accepted result
     * @returns {Promise<boolean>} whether the money section was refreshed
     */
    const finish = async (terms, outcome) => {
        const cleared = await forget(terms);
        const notice = outcomeNotice(outcome);
        if (cleared && notice) notice.show(root.dataset[notice.message] || '');
        const [moneyRefreshed] = (await refresh()) || [];
        return moneyRefreshed === true && (cleared || (await pending()) === null);
    };

    /**
     * Restores the terms of a permanent refusal against the latest holder basis.
     *
     * @param {Submission} terms the refused submission
     */
    const refuse = async (terms) => {
        if (!(await forget(terms))) return;
        await refresh();
        if (await pending()) {
            banner.hidden = false;
            return;
        }
        restoreRefused(terms);
        showFrontendErrorToast(root.dataset.refused || '');
    };

    /**
     * Checks an observed successor against the exact staged repair and its submitting actor.
     *
     * @param {Submission} terms the staged repair
     * @returns {Promise<boolean>} whether recovery was resolved
     */
    const verifyReplacement = async (terms) => {
        const result = await krtFetch.write({
            method: 'POST',
            ...commandRequest(url, terms),
            toast: false,
            onError: () => true,
            onNetworkError: () => true,
        });
        /** @type {MoneyOutcome | null} */
        const outcome = result.body;
        if (result.ok && !result.redirected && outcome && matchesOutcome(terms, outcome)) {
            return finish(terms, outcome);
        }
        if (
            result.status === 403 ||
            conflictsWith(result.status, result.body, REPLACEMENT_OVERTAKEN)
        ) {
            const text = result.status === 403 ? root.dataset.unchecked : root.dataset.refused;
            if (await forget(terms)) showFrontendErrorToast(text || '');
            const [moneyRefreshed] = (await refresh()) || [];
            return moneyRefreshed === true;
        }
        return false;
    };

    /**
     * Looks up the original identity after an uncertain transport result.
     *
     * @param {Submission} terms the submitted terms
     */
    const lookup = async (terms) => {
        offerRetry(null);
        try {
            /** @type {MoneyOutcome | null} */
            const outcome = await krtFetch.getJson(`${url}/operations/${terms.operationId}`);
            if (outcome?.operationId !== terms.operationId || !outcomeNotice(outcome)) return false;
            if (terms.command !== 'bank-replacement') {
                return matchesOutcome(terms, outcome) && (await finish(terms, outcome));
            }
            const revision = Number(outcome.linkedRevision);
            const submittedRevision = Number(terms.terms.revision);
            if (
                revision > submittedRevision ||
                (outcome.bankHandling === false && outcome.state === 'POSTED')
            ) {
                return await verifyReplacement(terms);
            }
            if (
                revision === submittedRevision &&
                (outcome.state === 'REJECTED' || outcome.state === 'CANCELLED')
            ) {
                offerRetry(terms.reference);
            }
        } catch (error) {
            if (error instanceof Error && 'status' in error) {
                if ('problem' in error && conflictsWith(error.status, error.problem, NEVER_BOOKS)) {
                    await refuse(terms);
                } else {
                    offerRetry(error.status === 404 ? terms.reference : null);
                }
            }
        }
        return false;
    };

    /** Reads the slot and checks the authoritative result before allowing a new editor. */
    const resolvePending = async () => {
        try {
            if (legacy) {
                const result = await changeDraft('POST', draftUrl, legacy);
                if ((!result.ok && result.status !== 409) || result.redirected) {
                    banner.hidden = false;
                    offerRetry(null);
                    return false;
                }
                legacy = null;
            }
            const terms = await pending();
            banner.hidden = !terms;
            return terms ? await lookup(terms) : true;
        } catch {
            banner.hidden = false;
            offerRetry(null);
            return false;
        }
    };

    /** Shares the pending outcome lookup until its resulting state has refreshed. */
    const recover = () => {
        if (recovering) return recovering;
        if (sending) return Promise.resolve(false);
        showWaiting(true);
        recovering = resolvePending().finally(() => {
            recovering = null;
            showWaiting(false);
        });
        return recovering;
    };

    /**
     * Preserves one editor-opening click while the submitted operation is being recovered.
     *
     * @param {() => void} open the requested editor action
     */
    const openWhenRecovered = async (open) => {
        if (opening) return;
        opening = true;
        try {
            if (await recover()) open();
        } finally {
            opening = false;
        }
    };

    /**
     * Sends the exact terms staged on the server for this identity.
     *
     * @param {Submission} terms the submitted terms
     * @param {HTMLElement | null} submitter the activated control
     * @param {boolean} retrying whether an earlier response was inconclusive
     * @returns {Promise<boolean>} true when the submission was accepted or its outcome is unknown
     */
    const send = async (terms, submitter, retrying) => {
        if (recovering || sending) return false;
        sending = true;
        showWaiting(true);
        try {
            const result = await krtFetch.write({
                method: 'POST',
                ...commandRequest(url, terms),
                submitter,
                toast: false,
                onError: () => true,
                onNetworkError: () => true,
            });
            /** @type {MoneyOutcome | null} */
            const outcome = result.body;
            if (result.ok && !result.redirected && outcome && matchesOutcome(terms, outcome)) {
                await finish(terms, outcome);
                return true;
            }
            if (conflictsWith(result.status, result.body, NEVER_BOOKS)) {
                await refuse(terms);
                return false;
            }
            if (!retrying && [400, 403, 409, 422].includes(result.status)) {
                await forget(terms);
                showFrontendErrorToast(
                    (isLockHeld(result.body) && result.body.detail) ||
                        root.dataset.provideError ||
                        '',
                );
                if (result.status === 403 || isConflict(result.status, result.body)) {
                    await refresh();
                }
                return false;
            }
            banner.hidden = false;
            offerRetry(null);
            if (retrying && result.status >= 400 && result.status < 500) {
                await lookup(terms);
            }
            return true;
        } finally {
            sending = false;
            showWaiting(false);
        }
    };

    /**
     * Stages the immutable terms before sending the financial command.
     *
     * @param {Draft | RepairDraft} draft the explicitly submitted terms
     * @param {HTMLElement | null} submitter the activated control
     * @returns {Promise<boolean>} whether the submitted form can close
     */
    const submit = async (draft, submitter) => {
        if (recovering || sending) return false;
        const reference = crypto.randomUUID();
        const submission =
            draft.command === 'bank-replacement'
                ? {
                      command: draft.command,
                      terms: draft.terms,
                      operationId: draft.existingOperationId,
                      reference,
                  }
                : { ...draft, operationId: crypto.randomUUID(), reference };
        sending = true;
        let result;
        try {
            result = await changeDraft('POST', draftUrl, submission);
        } finally {
            sending = false;
        }
        if (!result.ok || result.redirected) {
            showFrontendErrorToast(root.dataset.storageError || '');
            await recover();
            return false;
        }
        return send(submission, submitter, false);
    };

    check.addEventListener('click', () => void recover());
    retry.addEventListener('click', async () => {
        const reference = retryReference;
        if (!reference || recovering || sending) return;
        offerRetry(null);
        try {
            const terms = await pending();
            if (terms?.reference === reference) await send(terms, retry, true);
            else await recover();
        } catch {
            showFrontendErrorToast(root.dataset.storageError || '');
        }
    });
    return { openWhenRecovered, recover, submit };
}

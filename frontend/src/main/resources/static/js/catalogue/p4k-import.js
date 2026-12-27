import { showFrontendErrorToast, showFrontendSuccessToast } from '/js/kernel/toast.js';
import { isConflict, isLockHeld } from '/js/kernel/krt-conflict.js';
import { krtFetch } from '/js/kernel/krt-fetch.js';
import { krtHtml } from '/js/kernel/krt-html.js';
import { krtI18nText } from '/js/kernel/krt-i18n.js';
import { krtModal } from '/js/kernel/krt-modal.js';
import { openReport, refreshAfterApply } from '/js/catalogue/p4k-report.js';
import { formatTimestamp } from '/js/catalogue/catalogue-time.js';
import { countText } from '/js/catalogue/p4k-counts.js';
import { createJobPoll } from '/js/catalogue/p4k-job-poll.js';

/** @import { ApplyAttempt, JobAttempt, JobKind, JobPollEnd } from '/js/catalogue/p4k-job-poll.js' */

/** @typedef {ApiDto<'P4kImportJobDto'>} P4kJob */
/** @typedef {ApiDto<'P4kImportResultDto'>} P4kResult */
/** @typedef {ApiDto<'Build'>} P4kBuild */
/** @typedef {ApiDto<'BuildCheck'>} P4kBuildCheck */
/** @typedef {ApiDto<'Sweep'>} P4kSweep */
/** @typedef {ApiDto<'Hold'>} P4kHold */

const APPLY_MODAL = 'krt-p4k-apply-modal';

/** The statuses that leave open whether the job was created: the answer came too late. */
const UNCONFIRMED_STATUSES = [502, 504];

/** @type {HTMLInputElement | null} */
let fileInput = null;
/** @type {HTMLElement | null} */
let filenameEl = null;
/** @type {HTMLButtonElement | null} */
let uploadBtn = null;
/** @type {HTMLButtonElement | null} */
let pickBtn = null;
/** @type {HTMLElement | null} */
let jobsBody = null;
/** @type {HTMLElement | null} */
let jobsEmptyEl = null;
/** @type {HTMLElement | null} */
let resultsEl = null;
/** @type {HTMLElement | null} */
let applyFilenameEl = null;
/** @type {HTMLInputElement | null} */
let createNewEl = null;
/** @type {HTMLElement | null} */
let wouldCreateEl = null;
/** @type {HTMLButtonElement | null} */
let applyConfirmBtn = null;
/** @type {HTMLInputElement | null} */
let markAnywayEl = null;
/** @type {HTMLInputElement | null} */
let reapplyEl = null;
/** @type {P4kBuildCheck | null} */
let applyCheck = null;

/** @type {P4kJob[]} */
let lastJobs = [];
/** @type {string | null} */
let applyTargetId = null;

let gated = false;

/** Whether an upload is under way. */
let uploading = false;

/**
 * The files of the uploads without an answer while their jobs are awaited.
 *
 * @type {Map<JobAttempt, File>}
 */
const unconfirmedFiles = new Map();

const jobPoll = createJobPoll({
    read: () => readJobs(jobsUrl()).finally(() => markJobsBusy(false)),
    onJobs(jobs) {
        lastJobs = jobs;
        renderJobs(jobs);
        syncWaits();
        if (jobPoll.state() !== 'idle') showPollEnd(null);
    },
    onApplied: refreshAfterApply,
    onSettled: dropArrivedFile,
    onEnd(end) {
        unconfirmedFiles.clear();
        syncWaits();
        showPollEnd(end);
    },
});

/**
 * Looks up an element by id.
 *
 * @param {string} id the element id
 * @returns {HTMLElement | null} the element, or null
 */
function $(id) {
    return document.getElementById(id);
}

function i18n() {
    return window.krtP4kImportI18n || {};
}

function jobsUrl() {
    return (window.krtP4kImportEndpoints || {}).jobs || '/admin/p4k-import/jobs';
}

/**
 * Reads a jobs-proxy answer as JSON, or resolves to null when the answer is not job data.
 *
 * A null response means `krtFetch.get` handed the answer to a gate or refused it as redirected;
 * that and a non-OK or unparseable answer yield null, which the poll counts as a failed read.
 *
 * @param {Response | null} resp the jobs-proxy response
 * @returns {Promise<any> | null} the parsed body, or null when the answer is not job data
 */
function readJson(resp) {
    if (!resp || !resp.ok) return null;
    return resp.json().catch(() => {
        return null;
    });
}

/**
 * Reads the jobs proxy through the shared read path and its gate-aware reader.
 *
 * @param {string} url the job list's or one job's proxy URL
 * @returns {Promise<any>} the parsed body, or null when the answer is not job data
 */
function readJobs(url) {
    return krtFetch.get(url, { accept: 'application/json', onGate: gateTookOver }).then(readJson);
}

/**
 * Records that a gate is navigating the page away and ends the poll, so the departing page
 * cannot keep re-requesting the resource that just refused it.
 */
function gateTookOver() {
    gated = true;
    jobPoll.leave();
}

/**
 * Shows an error toast.
 *
 * @param {string} [detail] the server's message, else the generic text
 */
function toastError(detail = '') {
    showFrontendErrorToast(detail || krtI18nText(i18n().error, 'krtP4kImportI18n.error'));
}

/**
 * Shows the upload gate's refusal: the problem's localized `detail`, else the generic text.
 *
 * @param {unknown} body the parsed problem body of the 400 answer
 */
function toastRejected(body) {
    const detail =
        body && typeof body === 'object' && 'detail' in body && typeof body.detail === 'string'
            ? body.detail
            : '';
    showFrontendErrorToast(detail || krtI18nText(i18n().rejected, 'krtP4kImportI18n.rejected'));
}

/**
 * Shows a success toast.
 *
 * @param {string} msg the message
 */
function toastOk(msg) {
    showFrontendSuccessToast(msg);
}

function init() {
    fileInput = /** @type {HTMLInputElement | null} */ ($('krt-p4k-file'));
    filenameEl = $('krt-p4k-filename');
    uploadBtn = /** @type {HTMLButtonElement | null} */ ($('krt-p4k-upload-btn'));
    jobsBody = $('krt-p4k-jobs');
    jobsEmptyEl = $('krt-p4k-jobs-empty');
    resultsEl = $('krt-p4k-results');
    applyFilenameEl = $('krt-p4k-apply-filename');
    createNewEl = /** @type {HTMLInputElement | null} */ ($('krt-p4k-create-new'));
    wouldCreateEl = $('krt-p4k-would-create');
    applyConfirmBtn = /** @type {HTMLButtonElement | null} */ ($('krt-p4k-apply-confirm'));
    markAnywayEl = /** @type {HTMLInputElement | null} */ ($('krt-p4k-mark-anyway'));
    reapplyEl = /** @type {HTMLInputElement | null} */ ($('krt-p4k-reapply'));
    if (reapplyEl) reapplyEl.addEventListener('change', syncApplyConfirm);

    pickBtn = /** @type {HTMLButtonElement | null} */ ($('krt-p4k-pick'));
    const detailsCloseBtn = $('krt-p4k-details-close');
    const applyCancelBtn = $('krt-p4k-apply-cancel');
    if (pickBtn) pickBtn.addEventListener('click', pickFile);
    if (fileInput) fileInput.addEventListener('change', onFileChosen);
    if (uploadBtn) uploadBtn.addEventListener('click', upload);
    if (detailsCloseBtn) detailsCloseBtn.addEventListener('click', closeDetails);
    if (applyConfirmBtn) applyConfirmBtn.addEventListener('click', confirmApply);
    if (applyCancelBtn) applyCancelBtn.addEventListener('click', cancelApply);
    if (!jobsBody) return;
    jobsBody.addEventListener('click', onJobsClick);
    markJobsBusy(true);
    jobPoll.refresh();
}

/**
 * Sets the loading state of the job list. Only the first read turns it on, so the list does not
 * flicker with every read of the poll (REQ-UI-009).
 *
 * @param {boolean} busy whether the list waits for its first answer
 */
function markJobsBusy(busy) {
    jobsBody?.setAttribute('aria-busy', String(busy));
}

function pickFile() {
    if (fileInput) fileInput.click();
}

function selectedFile() {
    if (!fileInput || !fileInput.files || fileInput.files.length === 0) return null;
    return fileInput.files[0];
}

function onFileChosen() {
    const file = selectedFile();
    if (filenameEl) filenameEl.textContent = file ? file.name : '';
    syncUploadButton();
    if (file) jobPoll.refresh();
}

/**
 * Notes whether an upload is under way; meanwhile no other file can be chosen.
 *
 * @param {boolean} sending whether it is
 */
function setUploading(sending) {
    uploading = sending;
    if (pickBtn) pickBtn.disabled = sending;
    syncUploadButton();
}

/** Turns the upload button on for a chosen file while no upload is under way or awaited. */
function syncUploadButton() {
    if (!uploadBtn) return;
    uploadBtn.disabled = uploading || jobPoll.waitFor('PREVIEW') === 'open' || !selectedFile();
}

/**
 * Shows the notes on requests without an answer while their jobs are awaited, and holds the upload
 * button accordingly. They are part of the page because error toasts stay silent while the
 * maintenance mode is on (REQ-FE-040).
 */
function syncWaits() {
    showWait('krt-p4k-upload-note', 'PREVIEW');
    showWait('krt-p4k-apply-note', 'APPLY');
    syncUploadButton();
}

/**
 * Shows a note while the jobs of a kind are awaited.
 *
 * @param {string} id the note's element id
 * @param {JobKind} kind the kind
 */
function showWait(id, kind) {
    const note = $(id);
    if (note) note.hidden = jobPoll.waitFor(kind) === 'none';
}

/**
 * Drops the file of an upload without an answer whose job appeared, unless another is chosen.
 *
 * @param {JobAttempt} attempt the upload, or an APPLY, which has no file
 */
function dropArrivedFile(attempt) {
    if (unconfirmedFiles.get(attempt) === selectedFile()) resetFile();
    unconfirmedFiles.delete(attempt);
}

function resetFile() {
    if (fileInput) fileInput.value = '';
    if (filenameEl) filenameEl.textContent = '';
    syncUploadButton();
}

/**
 * Interprets a krtFetch write outcome against the jobs proxy: the job DTO on success, or null
 * when the answer was not job data (including a 2xx whose body is not an object).
 *
 * An unreported failure means a gate is navigating the page away, so the poll is disarmed.
 *
 * @param {KrtWriteResult} result the krtFetch outcome
 * @param {boolean} reported whether an onError / onNetworkError hook already surfaced the failure
 * @returns {P4kJob | null} the job DTO, or null when the answer is not job data
 */
function jobFromWrite(result, reported) {
    if (result.ok && result.body && typeof result.body === 'object') {
        return result.body;
    }
    if (!result.ok && !reported) {
        gateTookOver();
    }
    return null;
}

function upload() {
    const file = selectedFile();
    if (!file) {
        showFrontendErrorToast(krtI18nText(i18n().pickFirst, 'krtP4kImportI18n.pickFirst'));
        return;
    }

    const attempt = jobPoll.uploadAttempt(file.size);
    showPollEnd(null);
    setUploading(true);
    const fd = new FormData();
    fd.append('file', file);
    let reported = false;
    let unconfirmed = false;
    krtFetch
        .submitForm({
            url: jobsUrl(),
            method: 'POST',
            formData: fd,
            submitter: uploadBtn,
            toast: false,
            onError(status, body) {
                reported = true;
                unconfirmed = UNCONFIRMED_STATUSES.includes(status);
                if (!unconfirmed) uploadRefused(status, body);
                return true;
            },
            onNetworkError() {
                reported = true;
                unconfirmed = true;
                return true;
            },
        })
        .then((result) => {
            if (unconfirmed) {
                unconfirmedFiles.set(attempt, file);
                awaitJob(attempt);
            }
            setUploading(false);
            if (unconfirmed) return;
            const job = jobFromWrite(result, reported);
            if (!job) {
                if (result.ok && !gated) toastError();
                return;
            }
            toastOk(krtI18nText(i18n().toastUploaded, 'krtP4kImportI18n.toastUploaded'));
            resetFile();
            followNewJob();
        });
}

/**
 * Reports an upload the server refused; the file stays chosen.
 *
 * @param {number} status the HTTP status
 * @param {any} body the parsed problem body
 */
function uploadRefused(status, body) {
    if (status === 400) {
        toastRejected(body);
    } else if (status === 413) {
        showFrontendErrorToast(krtI18nText(i18n().tooLarge, 'krtP4kImportI18n.tooLarge'));
    } else {
        toastError(isLockHeld(body) ? body.detail : '');
    }
}

/**
 * Says that the job of a request without an answer may exist, and watches the list for it.
 *
 * @param {JobAttempt} attempt the request
 */
function awaitJob(attempt) {
    jobPoll.awaitUnconfirmed(attempt);
    syncWaits();
}

/**
 * Says above the job list why the page no longer follows it, or takes the note away.
 *
 * @param {JobPollEnd | null} end why, or null for no note
 */
function showPollEnd(end) {
    const note = $('krt-p4k-poll-note');
    if (!note) return;
    note.hidden = !end;
    note.textContent = end
        ? krtI18nText(i18n()[`poll.${end}`], `krtP4kImportI18n.poll.${end}`)
        : '';
}

/** Follows the job the server just created. */
function followNewJob() {
    showPollEnd(null);
    jobPoll.followNew();
}

/**
 * Maps a job status onto the chip modifier that colours it.
 *
 * @param {P4kJob} job the job as the proxy returns it
 * @returns {string} the chip modifier class
 */
function statusChip(job) {
    switch (job.status) {
        case 'RUNNING':
            return 'chip--info';
        case 'SUCCEEDED':
            return 'chip--success';
        case 'FAILED':
            return job.applied ? 'chip--warning' : 'chip--danger';
        default:
            return 'chip--muted';
    }
}

/**
 * Renders the job table rows.
 *
 * @param {P4kJob[]} jobs the jobs to show
 */
function renderJobs(jobs) {
    if (!jobsBody) return;
    if (jobsEmptyEl) jobsEmptyEl.hidden = jobs.length > 0;
    const tableWrap = jobsBody.closest('[data-p4k-jobs-table]');
    if (tableWrap instanceof HTMLElement) tableWrap.hidden = jobs.length === 0;
    const buildHeader = krtI18nText(i18n().colBuild, 'krtP4kImportI18n.colBuild');
    const kindHeader = krtI18nText(i18n().colKind, 'krtP4kImportI18n.colKind');
    const summaryHeader = krtI18nText(i18n().colSummary, 'krtP4kImportI18n.colSummary');
    /** @type {KrtHtml[]} */
    const html = [];
    jobs.forEach((job) => {
        const build = buildCell(job);
        html.push(
            krtHtml`<tr data-testid="p4k-job-row"><td><span class="cell-title">${
                job.sourceFilename || ''
            }</span><span class="cell-sub">${formatTimestamp(job.createdAt)}</span></td>${
                build ? krtHtml`<td data-label="${buildHeader}">${build}</td>` : krtHtml`<td></td>`
            }<td data-label="${
                kindHeader
            }">${kindLabel(job)}</td><td class="cell-status"><span class="chip ${statusChip(
                job,
            )}">${statusLabel(job)}</span></td><td data-label="${summaryHeader}">${summaryText(
                job,
            )}</td><td class="cell-actions">`,
        );
        if (job.status === 'SUCCEEDED') {
            html.push(
                krtHtml`<button type="button" class="btn btn-ghost btn-xs" data-action="view" data-job-id="${
                    job.id
                }">${krtI18nText(i18n().actionView, 'krtP4kImportI18n.actionView')}</button>`,
            );
            if (job.kind === 'PREVIEW') {
                html.push(
                    krtHtml` <button type="button" class="btn btn-ghost btn-xs" data-action="report" data-job-id="${
                        job.id
                    }">${krtI18nText(i18n().actionReport, 'krtP4kImportI18n.actionReport')}</button>`,
                );
                html.push(
                    krtHtml` <button type="button" class="btn btn-success btn-xs" data-action="apply" data-job-id="${
                        job.id
                    }">${krtI18nText(i18n().actionApply, 'krtP4kImportI18n.actionApply')}</button>`,
                );
            }
        }
        html.push(krtHtml`</td></tr>`);
    });
    krtHtml.set(jobsBody, html);
}

/**
 * The Build cell of a job row: the version and change number its result names and, on a finished
 * preview whose Build is not newer than the newest applied run's, the chip that says so
 * (REQ-P4K-107).
 *
 * @param {P4kJob} job the job
 * @returns {KrtHtml | null} the cell's markup, or null when the job's result names no Build
 */
function buildCell(job) {
    const build = job.result ? job.result.build : null;
    if (!build) return null;
    const flagged = flaggedStanding(job.buildCheck);
    const chip = flagged
        ? krtHtml`<span class="chip ${
              flagged === 'OLDER' ? 'chip--danger' : 'chip--warning'
          }" data-testid="p4k-build-check">${standingLabel(flagged)}</span>`
        : null;
    return krtHtml`<span class="cell-title data-value--mono">${
        build.version || ''
    }</span><span class="cell-sub">${changeText(build.changeNumber)}</span>${chip}`;
}

/**
 * The standing of a Build check that needs the admin's attention.
 *
 * @param {P4kBuildCheck | null | undefined} check the job's Build check
 * @returns {'ALREADY_APPLIED' | 'OLDER' | null} the standing, or null for a newer Build or none
 */
function flaggedStanding(check) {
    if (!check) return null;
    if (check.standing === 'ALREADY_APPLIED' || check.standing === 'OLDER') return check.standing;
    return null;
}

/**
 * Localised chip label of a flagged standing.
 *
 * @param {'ALREADY_APPLIED' | 'OLDER'} standing the standing
 * @returns {string} the label
 */
function standingLabel(standing) {
    const key = `buildCheck.${standing}`;
    return krtI18nText(i18n()[key], `krtP4kImportI18n.${key}`);
}

/**
 * The short "Change N" text of a change number.
 *
 * @param {string | number | null | undefined} changeNumber the change number
 * @returns {string} the text, empty when there is no change number
 */
function changeText(changeNumber) {
    if (changeNumber == null || changeNumber === '') return '';
    return krtI18nText(i18n().changeShort, 'krtP4kImportI18n.changeShort').replace(
        '{0}',
        String(changeNumber),
    );
}

/**
 * Localised label of the job kind.
 *
 * @param {P4kJob} job the job
 * @returns {string} the label
 */
function kindLabel(job) {
    return job.kind === 'APPLY'
        ? krtI18nText(i18n().kindApply, 'krtP4kImportI18n.kindApply')
        : krtI18nText(i18n().kindPreview, 'krtP4kImportI18n.kindPreview');
}

/**
 * Localised label of the job status.
 *
 * @param {P4kJob} job the job
 * @returns {string} the label
 */
function statusLabel(job) {
    switch (job.status) {
        case 'PENDING':
            return krtI18nText(i18n().statusPending, 'krtP4kImportI18n.statusPending');
        case 'RUNNING':
            return krtI18nText(i18n().statusRunning, 'krtP4kImportI18n.statusRunning');
        case 'SUCCEEDED':
            return krtI18nText(i18n().statusSucceeded, 'krtP4kImportI18n.statusSucceeded');
        case 'FAILED':
            return job.applied
                ? krtI18nText(i18n().statusApplied, 'krtP4kImportI18n.statusApplied')
                : krtI18nText(i18n().statusFailed, 'krtP4kImportI18n.statusFailed');
        default:
            return job.status || '';
    }
}

/**
 * Sums the created counts of all result blocks.
 *
 * @param {P4kResult | undefined} result the import result
 * @returns {number} the total number of created rows
 */
function createdTotal(result) {
    if (!result) return 0;
    const blocks = [
        result.manufacturers,
        result.items,
        result.ships,
        result.commodities,
        result.blueprints,
        result.starmapObjects,
        result.shops,
        result.resourceGroups,
        result.blueprintCategories,
        result.shipPledges,
        result.reputationStandings,
        result.reputationScopes,
        result.reputationContexts,
        result.factionReputations,
        result.reputationPerkLists,
        result.gameFactions,
        result.blueprintPools,
        result.contracts,
        result.contractScenarios,
        result.resourceTypes,
        result.cargoLoadingRules,
    ];
    let sum = 0;
    blocks.forEach((c) => {
        if (c && typeof c.created === 'number') sum += c.created;
    });
    return sum;
}

/**
 * The items and ships a preview would create with the "create new items and ships" box ticked,
 * the concept ships of the pledge dataset's unmatched entries included (REQ-P4K-087).
 *
 * @param {P4kResult | undefined} result the preview result
 * @returns {number} the would-be count of new items and ships
 */
function wouldCreate(result) {
    if (!result) return 0;
    const items = result.items ? result.items.created || 0 : 0;
    const ships = result.ships ? result.ships.created || 0 : 0;
    const pledges = result.shipPledges ? result.shipPledges.created || 0 : 0;
    return items + ships + pledges;
}

/**
 * Localised label of a kind's completeness.
 *
 * @param {string | null | undefined} completeness `COMPLETE`, `PARTIAL` or null
 * @returns {string} the label, empty when the catalogue did not state it
 */
function completenessLabel(completeness) {
    if (completeness === 'COMPLETE') {
        return krtI18nText(i18n().completeComplete, 'krtP4kImportI18n.completeComplete');
    }
    if (completeness === 'PARTIAL') {
        return krtI18nText(i18n().completePartial, 'krtP4kImportI18n.completePartial');
    }
    return '';
}

/**
 * The display text of a run's patch version: a public patch as is, a branch lower bound marked
 * as the branch, an unknown version as "unknown".
 *
 * @param {P4kBuild} build the Build of the run
 * @returns {string} the patch-version text
 */
function patchText(build) {
    if (build.patchVersion && build.patchVersionOrigin === 'PUBLIC_PATCH') {
        return build.patchVersion;
    }
    if (build.patchVersion && build.patchVersionOrigin === 'BRANCH_LOWER_BOUND') {
        return krtI18nText(i18n().patchLowerBound, 'krtP4kImportI18n.patchLowerBound')
            .replace('{0}', build.patchVersion)
            .replace('{1}', build.branch || '');
    }
    return krtI18nText(i18n().patchUnknown, 'krtP4kImportI18n.patchUnknown');
}

/**
 * Fills the Build line of the result panel, hiding it when the result names no Build.
 *
 * @param {P4kBuild | null | undefined} build the Build of the run
 */
function renderBuild(build) {
    const line = $('krt-p4k-build-line');
    if (!line) return;
    if (!build) {
        line.hidden = true;
        return;
    }
    /** @type {[string, string][]} */
    const fields = [
        ['krt-p4k-build-channel', build.channel || ''],
        ['krt-p4k-build-branch', build.branch || ''],
        ['krt-p4k-build-version', build.version || ''],
        ['krt-p4k-build-change', build.changeNumber || ''],
        ['krt-p4k-build-patch', patchText(build)],
    ];
    fields.forEach((pair) => {
        const el = $(pair[0]);
        if (el) el.textContent = pair[1];
    });
    line.hidden = false;
}

/**
 * Why a job failed: that its data are applied when only the work after the commit is missing, the
 * text of a known reason, else the stored message (REQ-P4K-122).
 *
 * @param {P4kJob} job the failed job
 * @returns {string} the text
 */
function failureText(job) {
    if (job.applied) {
        return krtI18nText(i18n()['failure.applied'], 'krtP4kImportI18n[failure.applied]');
    }
    if (job.failureReason) {
        const key = `failure.${job.failureReason}`;
        return krtI18nText(i18n()[key], `krtP4kImportI18n.${key}`);
    }
    return job.errorMessage || krtI18nText(i18n().statusFailed, 'krtP4kImportI18n.statusFailed');
}

/**
 * Summary column text of a job.
 *
 * @param {P4kJob} job the job
 * @returns {string} the summary
 */
function summaryText(job) {
    if (job.status === 'FAILED') return failureText(job);
    if (job.status === 'SUCCEEDED')
        return `${countText(createdTotal(job.result))} ${krtI18nText(
            i18n().colCreated,
            'krtP4kImportI18n.colCreated',
        )}`;
    return krtI18nText(i18n().summaryRunning, 'krtP4kImportI18n.summaryRunning');
}

/**
 * Finds a loaded job by id.
 *
 * @param {string} id the job id
 * @returns {P4kJob | null} the job, or null
 */
function findJob(id) {
    return (
        lastJobs.find((j) => {
            return j && j.id === id;
        }) || null
    );
}

/**
 * Handles a click on a job row action button.
 *
 * @param {MouseEvent} e the click
 */
function onJobsClick(e) {
    const target = /** @type {Element | null} */ (e.target);
    if (!target || !target.closest) return;
    const btn = target.closest('[data-action]');
    if (!btn) return;
    const id = btn.getAttribute('data-job-id');
    const action = btn.getAttribute('data-action');
    if (!id) return;
    if (action === 'view') viewDetails(id);
    else if (action === 'apply') openApply(id);
    else if (action === 'report') {
        const job = findJob(id);
        openReport('jobs', id, job && job.sourceFilename ? job.sourceFilename : id);
    }
}

/**
 * Shows the result panel of a job.
 *
 * @param {string} id the job id
 */
function viewDetails(id) {
    const job = findJob(id);
    if (!job || !job.result) return;
    renderResult(job.result);
    if (resultsEl) {
        resultsEl.hidden = false;
        resultsEl.scrollIntoView({ behavior: 'smooth', block: 'start' });
    }
}

function closeDetails() {
    if (resultsEl) resultsEl.hidden = true;
}

/**
 * Renders an import result into the result panel.
 *
 * @param {P4kResult} result the import result
 */
function renderResult(result) {
    const modeEl = $('krt-p4k-mode');
    if (modeEl)
        modeEl.textContent = result.dryRun
            ? krtI18nText(i18n().modeDryRun, 'krtP4kImportI18n.modeDryRun')
            : krtI18nText(i18n().modeApplied, 'krtP4kImportI18n.modeApplied');
    const createNewModeEl = $('krt-p4k-create-new-mode');
    if (createNewModeEl)
        createNewModeEl.textContent = result.createItemsAndShips
            ? krtI18nText(i18n().createNewOn, 'krtP4kImportI18n.createNewOn')
            : krtI18nText(i18n().createNewOff, 'krtP4kImportI18n.createNewOff');
    renderBuild(result.build);

    /** @type {[string, ApiDto<'Counts'> | undefined][]} */
    const rows = [
        [
            krtI18nText(i18n().rowManufacturers, 'krtP4kImportI18n.rowManufacturers'),
            result.manufacturers,
        ],
        [krtI18nText(i18n().rowItems, 'krtP4kImportI18n.rowItems'), result.items],
        [krtI18nText(i18n().rowShips, 'krtP4kImportI18n.rowShips'), result.ships],
        [krtI18nText(i18n().rowCommodities, 'krtP4kImportI18n.rowCommodities'), result.commodities],
        [krtI18nText(i18n().rowBlueprints, 'krtP4kImportI18n.rowBlueprints'), result.blueprints],
        [
            krtI18nText(i18n().rowStarmapObjects, 'krtP4kImportI18n.rowStarmapObjects'),
            result.starmapObjects || undefined,
        ],
        [krtI18nText(i18n().rowShops, 'krtP4kImportI18n.rowShops'), result.shops || undefined],
        [
            krtI18nText(i18n().rowResourceGroups, 'krtP4kImportI18n.rowResourceGroups'),
            result.resourceGroups || undefined,
        ],
        [
            krtI18nText(i18n().rowBlueprintCategories, 'krtP4kImportI18n.rowBlueprintCategories'),
            result.blueprintCategories || undefined,
        ],
        [
            krtI18nText(i18n().rowShipPledges, 'krtP4kImportI18n.rowShipPledges'),
            result.shipPledges || undefined,
        ],
        [
            krtI18nText(i18n().rowReputationStandings, 'krtP4kImportI18n.rowReputationStandings'),
            result.reputationStandings || undefined,
        ],
        [
            krtI18nText(i18n().rowReputationScopes, 'krtP4kImportI18n.rowReputationScopes'),
            result.reputationScopes || undefined,
        ],
        [
            krtI18nText(i18n().rowReputationContexts, 'krtP4kImportI18n.rowReputationContexts'),
            result.reputationContexts || undefined,
        ],
        [
            krtI18nText(i18n().rowFactionReputations, 'krtP4kImportI18n.rowFactionReputations'),
            result.factionReputations || undefined,
        ],
        [
            krtI18nText(i18n().rowReputationPerkLists, 'krtP4kImportI18n.rowReputationPerkLists'),
            result.reputationPerkLists || undefined,
        ],
        [
            krtI18nText(i18n().rowGameFactions, 'krtP4kImportI18n.rowGameFactions'),
            result.gameFactions || undefined,
        ],
        [
            krtI18nText(i18n().rowBlueprintPools, 'krtP4kImportI18n.rowBlueprintPools'),
            result.blueprintPools || undefined,
        ],
        [
            krtI18nText(i18n().rowContracts, 'krtP4kImportI18n.rowContracts'),
            result.contracts || undefined,
        ],
        [
            krtI18nText(i18n().rowContractScenarios, 'krtP4kImportI18n.rowContractScenarios'),
            result.contractScenarios || undefined,
        ],
        [
            krtI18nText(i18n().rowResourceTypes, 'krtP4kImportI18n.rowResourceTypes'),
            result.resourceTypes || undefined,
        ],
        [
            krtI18nText(i18n().rowCargoLoadingRules, 'krtP4kImportI18n.rowCargoLoadingRules'),
            result.cargoLoadingRules || undefined,
        ],
    ];
    const body = $('krt-p4k-rows');
    const html = rows.map((pair) => {
        const c = pair[1] || {};
        const cells = [
            c.matched,
            c.enriched,
            c.identityMismatches,
            c.created,
            c.unmatched,
            c.review,
            c.unknownValues,
        ].map((v) => krtHtml`<td>${countText(v)}</td>`);
        return krtHtml`<tr><th scope="row">${pair[0]}</th><td>${completenessLabel(
            c.completeness,
        )}</td>${cells}</tr>`;
    });
    if (body) {
        krtHtml.set(body, html);
    }

    renderSweeps(result.sweeps || []);
    renderResultHolds(result);

    const ingredientsEl = $('krt-p4k-ingredients');
    if (ingredientsEl) ingredientsEl.textContent = countText(result.ingredientsResolved);

    const runIdLine = $('krt-p4k-runid-line');
    const runIdEl = $('krt-p4k-runid');
    if (runIdLine && runIdEl) {
        if (result.runId) {
            runIdEl.textContent = result.runId;
            runIdLine.hidden = false;
        } else {
            runIdEl.textContent = '';
            runIdLine.hidden = true;
        }
    }
}

/**
 * Localised label of a kind.
 *
 * @param {string | undefined} kind the kind
 * @returns {string} the label
 */
function kindText(kind) {
    return krtI18nText(i18n()[`kind.${kind}`], `krtP4kImportI18n.kind.${kind}`);
}

/**
 * Localised name of what a sweep covers: a kind, or a kind's table of item values.
 *
 * @param {P4kSweep | P4kHold} sweep the sweep result or the hold
 * @returns {string} the name
 */
function sweepName(sweep) {
    const kind = kindText(sweep.kind);
    return sweep.dataset
        ? `${kind}: ${krtI18nText(i18n()[`table.${sweep.dataset}`], `krtP4kImportI18n.table.${sweep.dataset}`)}`
        : kind;
}

/**
 * Localised label of a sweep outcome.
 *
 * @param {string | null | undefined} outcome the outcome
 * @returns {string} the label, empty when no sweep was decided
 */
function sweepText(outcome) {
    return outcome
        ? krtI18nText(i18n()[`sweep.${outcome}`], `krtP4kImportI18n.sweep.${outcome}`)
        : '';
}

/**
 * Says that a sweep was measured against the rows before an import the mass guard held back, and
 * how many are stored (REQ-P4K-012).
 *
 * @param {P4kSweep} sweep the sweep result
 * @returns {string} the note, empty for a sweep measured against the stored rows
 */
function heldBaseText(sweep) {
    return sweep.stored == null
        ? ''
        : krtI18nText(i18n()['sweep.heldBase'], 'krtP4kImportI18n[sweep.heldBase]').replace(
              '{0}',
              countText(sweep.stored),
          );
}

/**
 * Renders what the sweep did, or would do, per kind and per table of item values (REQ-P4K-011,
 * REQ-P4K-012, REQ-P4K-119).
 *
 * @param {P4kSweep[]} sweeps the sweep results
 */
function renderSweeps(sweeps) {
    const body = $('krt-p4k-sweeps');
    if (!body) return;
    krtHtml.set(
        body,
        sweeps.map(
            (s) =>
                krtHtml`<tr><th scope="row">${sweepName(s)}</th><td>${sweepText(
                    s.outcome,
                )}</td><td>${countText(s.known)}<span class="cell-sub">${heldBaseText(
                    s,
                )}</span></td><td>${countText(s.toStamp)}</td><td>${countText(
                    s.vanished,
                )}</td><td>${countText(s.reappeared)}</td></tr>`,
        ),
    );
}

/**
 * Says in the result panel why the ticked mass-guard box did not count, or not everywhere, and
 * lists the holds of earlier imports that still stand (REQ-P4K-012).
 *
 * @param {P4kResult} result the import result
 */
function renderResultHolds(result) {
    const note = $('krt-p4k-mass-guard-ignored');
    if (note) {
        const key = `massGuardIgnored.${result.massGuardIgnored}`;
        note.hidden = !result.massGuardIgnored;
        note.textContent = result.massGuardIgnored
            ? krtI18nText(i18n()[key], `krtP4kImportI18n.${key}`)
            : '';
    }
    renderGuarded('krt-p4k-result-holds', holdEntries(result.standingHolds || []));
}

/**
 * Lists holds by their name and the rows they are measured against.
 *
 * @param {P4kHold[]} holds the holds
 * @returns {KrtHtml[]} one entry per hold
 */
function holdEntries(holds) {
    return holds.map((hold) => krtHtml`<li>${sweepName(hold)}: ${standingText(hold)}</li>`);
}

/**
 * Lists the kinds and tables whose sweep the mass guard would hold back, with the rows it would
 * stamp or remove, and below them the holds of earlier imports this one would leave standing. The
 * box ends both, so it shows for either; an outdated preview shows a note instead, because its box
 * would release nothing.
 *
 * @param {P4kResult | undefined} result the preview result
 * @param {boolean} [outdated] whether an import was applied since the preview
 */
function renderMassGuard(result, outdated = false) {
    const note = $('krt-p4k-mass-guard-outdated');
    if (note) note.hidden = !outdated;
    const held = ((result && result.sweeps) || []).filter(
        (s) => s.outcome === 'SKIPPED_MASS_GUARD',
    );
    const standing = (result && result.standingHolds) || [];
    const wrap = $('krt-p4k-mass-guard-wrap');
    if (wrap) wrap.hidden = outdated || (held.length === 0 && standing.length === 0);
    const hint = $('krt-p4k-mass-guard-hint');
    if (hint) {
        const percent = result && result.massGuardPercent != null ? result.massGuardPercent : '';
        hint.textContent = (hint.dataset.template || '').replace('{0}', String(percent));
    }
    renderGuarded(
        'krt-p4k-mass-guard',
        held.map(
            (s) =>
                krtHtml`<li>${sweepName(s)}: <span class="data-value">${countText(s.toStamp)}</span> / ${countText(s.known)} <span class="cell-sub">${heldBaseText(s)}</span></li>`,
        ),
    );
    renderGuarded('krt-p4k-mass-guard-standing', holdEntries(standing));
}

/**
 * Fills one list of the mass guard and hides it with its hint when it is empty.
 *
 * @param {string} id the list's id, also the start of the id of its hint
 * @param {KrtHtml[]} entries the entries
 */
function renderGuarded(id, entries) {
    const list = $(id);
    const hint = $(`${id}-hint`);
    if (hint) hint.hidden = entries.length === 0;
    if (!list) return;
    list.hidden = entries.length === 0;
    krtHtml.set(list, entries);
}

/**
 * Says how many rows there were before the import whose removal is held back.
 *
 * @param {P4kHold} hold the hold
 * @returns {string} the text
 */
function standingText(hold) {
    return krtI18nText(i18n()['massGuard.before'], 'krtP4kImportI18n[massGuard.before]').replace(
        '{0}',
        countText(hold.known),
    );
}

/**
 * Opens the apply dialog for a preview job, with the job read afresh so its Build check reflects
 * the runs applied since the list was last read; the listed job stands in when the read fails. The
 * list is read again as well, so it holds an APPLY of the preview another tab started.
 *
 * @param {string} id the job id
 */
function openApply(id) {
    const listed = findJob(id);
    if (!listed) return;
    jobPoll.refresh();
    readJobs(`${jobsUrl()}/${encodeURIComponent(id)}`)
        .then((fresh) => {
            if (gated) return;
            showApply(fresh && typeof fresh === 'object' ? fresh : listed);
        })
        .catch(() => showApply(listed));
}

/**
 * Fills the apply dialog from a preview job and opens it.
 *
 * @param {P4kJob} job the preview job
 */
function showApply(job) {
    applyTargetId = job.id || null;
    if (applyFilenameEl) applyFilenameEl.textContent = job.sourceFilename || '';
    if (createNewEl) createNewEl.checked = false;
    if (markAnywayEl) markAnywayEl.checked = false;
    if (reapplyEl) reapplyEl.checked = false;
    renderMassGuard(job.result, !!job.outdated);
    if (wouldCreateEl) wouldCreateEl.textContent = countText(wouldCreate(job.result));
    renderApplyBuild(job.result ? job.result.build : null);
    renderBuildNotice(job.buildCheck || null);
    krtModal.open(APPLY_MODAL);
}

/**
 * Fills the dialog's Build line, hiding it when the preview names no Build.
 *
 * @param {P4kBuild | null | undefined} build the preview's Build
 */
function renderApplyBuild(build) {
    const line = $('krt-p4k-apply-build');
    if (!line) return;
    line.hidden = !build;
    const version = $('krt-p4k-apply-build-version');
    const change = $('krt-p4k-apply-build-change');
    if (version) version.textContent = build ? build.version || '' : '';
    if (change) change.textContent = build ? build.changeNumber || '' : '';
}

/**
 * Shows the dialog's notice when the preview's Build is the newest applied run's or older, and
 * offers the re-apply override for the first (REQ-P4K-107).
 *
 * @param {P4kBuildCheck | null} check the preview's Build check
 */
function renderBuildNotice(check) {
    applyCheck = check;
    const notice = $('krt-p4k-build-notice');
    const flagged = flaggedStanding(check);
    if (notice) {
        notice.hidden = !flagged;
        notice.classList.toggle('alert-danger', flagged === 'OLDER');
        notice.classList.toggle('alert-warning', flagged !== 'OLDER');
    }
    const title = $('krt-p4k-build-notice-title');
    const text = $('krt-p4k-build-notice-text');
    if (notice && check && flagged) {
        const same = flagged === 'ALREADY_APPLIED';
        if (title) {
            title.textContent = (same ? notice.dataset.sameTitle : notice.dataset.olderTitle) || '';
        }
        if (text) {
            text.textContent = ((same ? notice.dataset.sameText : notice.dataset.olderText) || '')
                .replace('{0}', check.appliedVersion || '')
                .replace(
                    '{1}',
                    check.appliedChangeNumber == null ? '' : String(check.appliedChangeNumber),
                )
                .replace('{2}', formatTimestamp(check.appliedAt));
        }
    }
    const reapplyWrap = $('krt-p4k-reapply-wrap');
    if (reapplyWrap) reapplyWrap.hidden = flagged !== 'ALREADY_APPLIED';
    syncApplyConfirm();
}

/**
 * Enables the dialog's confirm button unless the backend would refuse the APPLY: an older Build
 * always, the newest applied run's Build without the ticked override.
 */
function syncApplyConfirm() {
    if (!applyConfirmBtn) return;
    const flagged = flaggedStanding(applyCheck);
    const overridden = !!(reapplyEl && reapplyEl.checked);
    applyConfirmBtn.disabled =
        flagged === 'OLDER' || (flagged === 'ALREADY_APPLIED' && !overridden);
}

function cancelApply() {
    applyTargetId = null;
    krtModal.close(APPLY_MODAL);
}

/**
 * Reports an APPLY request that brought no job, and reads the job list again. An APPLY of the
 * preview that already waits or runs, or an answer that did not arrive, closes the dialog; for the
 * latter the page watches the list for the job that may still appear.
 *
 * @param {number | null} status the HTTP status, null without an answer
 * @param {ApplyAttempt} attempt the refused attempt
 * @param {any} [problem] the parsed problem body
 */
function applyRefused(status, attempt, problem) {
    const running = status !== null && isConflict(status, problem);
    const unconfirmed = status === null || UNCONFIRMED_STATUSES.includes(status);
    if (running) {
        showFrontendErrorToast(krtI18nText(i18n().applyActive, 'krtP4kImportI18n.applyActive'));
    } else if (unconfirmed) {
        awaitJob(attempt);
    } else {
        toastError(isLockHeld(problem) ? problem.detail : '');
    }
    if ((running || unconfirmed) && isApplyOpenFor(attempt.previewId)) cancelApply();
    if (!unconfirmed) jobPoll.refresh();
}

/**
 * Tells whether the apply dialog still shows a preview.
 *
 * @param {string} previewId the preview
 * @returns {boolean} false once the dialog was cancelled or opened for another one
 */
function isApplyOpenFor(previewId) {
    return applyTargetId === previewId;
}

function confirmApply() {
    if (!applyTargetId) return;
    const attempt = jobPoll.attempt(applyTargetId);
    showPollEnd(null);
    const createNew = !!(createNewEl && createNewEl.checked);
    const markAnyway = !!(markAnywayEl && markAnywayEl.checked);
    const reapply = !!(reapplyEl && reapplyEl.checked);
    const params = new URLSearchParams({
        createItemsAndShips: String(createNew),
        overrideMassGuard: String(markAnyway),
        overrideAppliedBuild: String(reapply),
    });
    const url = `${jobsUrl()}/${encodeURIComponent(attempt.previewId)}/apply?${params.toString()}`;

    let reported = false;
    krtFetch
        .write({
            method: 'POST',
            url,
            submitter: applyConfirmBtn,
            toast: false,
            onError(status, problem) {
                reported = true;
                applyRefused(status, attempt, problem);
                return true;
            },
            onNetworkError() {
                reported = true;
                applyRefused(null, attempt);
                return true;
            },
        })
        .then((result) => {
            const job = jobFromWrite(result, reported);
            if (!job) {
                if (result.ok && !gated) toastError();
                return;
            }
            toastOk(krtI18nText(i18n().toastApplyStarted, 'krtP4kImportI18n.toastApplyStarted'));
            if (isApplyOpenFor(attempt.previewId)) cancelApply();
            followNewJob();
        });
}

if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', init);
} else {
    init();
}

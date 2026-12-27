import {
    showFrontendErrorToast,
    showFrontendSuccessToast,
    showKrtConfirm,
} from '/js/kernel/toast.js';
import { wasJustDisabled } from '/js/kernel/just-disabled.js';
import { isLockHeld } from '/js/kernel/krt-conflict.js';
import { krtI18nText } from '/js/kernel/krt-i18n.js';
import { answerMark, markPart } from '/js/kernel/krt-live-sync-marks.js';
import { krtMaintenance } from '/js/kernel/krt-maintenance.js';
import { pressSettled } from '/js/kernel/krt-press.js';
import { clearUnsaved } from '/js/kernel/krt-unsaved-marks.js';
import { safeSameOriginUrl } from '/js/kernel/safe-url.js';

const fragmentPolicy =
    window.trustedTypes && typeof window.trustedTypes.createPolicy === 'function'
        ? window.trustedTypes.createPolicy('krt-fragment', { createHTML: (markup) => markup })
        : null;

/**
 * Wraps the text of a same-origin server response for an HTML sink through the `krt-fragment`
 * Trusted Types policy (ADR-0239); the plain text where the browser has no Trusted Types.
 *
 * @param {string} markup the response text
 * @returns {string} the value the sink accepts, typed as the string the DOM lib expects
 */
function trustedFragment(markup) {
    return fragmentPolicy
        ? /** @type {string} */ (/** @type {unknown} */ (fragmentPolicy.createHTML(markup)))
        : markup;
}

/**
 * Returns the caller-supplied localized string, or the page-wide default from
 * `window.krtFetchI18n`; a missing default renders as its key name via `krtI18nText`.
 *
 * @param {unknown} value the caller's already-localized string, if any
 * @param {string} fallbackValue the page-wide default the caller did not override
 * @param {string} key the default's name, `krtFetchI18n.<property>`
 * @returns {string} the string to show
 */
function text(value, fallbackValue, key) {
    return typeof value === 'string' && value !== '' ? value : krtI18nText(fallbackValue, key);
}

/**
 * The page-wide krtFetch defaults, never null.
 *
 * @returns {KrtI18nDict} the dictionary fragments/head.html declares
 */
function defaults() {
    return window.krtFetchI18n || {};
}

/**
 * Reads a `<meta>` tag's content.
 *
 * @param {string} name the tag's `name`
 * @returns {string | null} the content; null when the tag is absent, empty or the string
 *     `undefined`
 */
function metaContent(name) {
    const el = document.querySelector(`meta[name="${name}"]`);
    const content = el ? el.getAttribute('content') : null;
    return content && content !== 'undefined' ? content : null;
}

/**
 * Writes a `<meta>` tag's content, creating the tag in the head when it is missing.
 *
 * @param {string} name the tag's `name`
 * @param {string} value the content to store
 */
function setMetaContent(name, value) {
    let el = document.querySelector(`meta[name="${name}"]`);
    if (!el) {
        el = document.createElement('meta');
        el.setAttribute('name', name);
        document.head.appendChild(el);
    }
    el.setAttribute('content', value);
}

function csrfToken() {
    return metaContent('_csrf');
}

function csrfHeaderName() {
    return metaContent('_csrf_header');
}

/**
 * Builds the JSON-write headers (Accept, Content-Type, X-Requested-With) plus the CSRF header
 * read fresh from the meta tags; `base` is merged first, so the CSRF header always wins.
 *
 * @param {Record<string, string>} [base] extra headers merged over the defaults
 * @returns {Record<string, string>} the merged header map
 */
function csrfHeaders(base) {
    /** @type {Record<string, string>} */
    const headers = Object.assign(
        {
            Accept: 'application/json',
            'Content-Type': 'application/json',
            'X-Requested-With': 'XMLHttpRequest',
        },
        base || {},
    );
    const token = csrfToken();
    const header = csrfHeaderName();
    if (token && header) {
        headers[header] = token;
    }
    return headers;
}

/** @type {Promise<any> | null} */
let refreshInFlight = null;

/**
 * Refetches the CSRF token from GET /csrf and writes it into the meta tags. Concurrent calls
 * share one request; resolves to { headerName, token }, or null when the refresh failed.
 */
function refreshCsrf() {
    if (refreshInFlight) {
        return refreshInFlight;
    }
    refreshInFlight = fetch('/csrf', {
        headers: { Accept: 'application/json', 'X-Requested-With': 'XMLHttpRequest' },
    })
        .then((res) => {
            return res.ok ? res.json() : null;
        })
        .then((data) => {
            if (data && data.token && data.headerName) {
                setMetaContent('_csrf', data.token);
                setMetaContent('_csrf_header', data.headerName);
                return data;
            }
            return null;
        })
        .catch(() => {
            return null;
        })
        .finally(() => {
            refreshInFlight = null;
        });
    return refreshInFlight;
}

/** @type {KrtCsrfApi} */
export const krtCsrf = {
    token: csrfToken,
    headerName: csrfHeaderName,
    headers: csrfHeaders,
    refresh: refreshCsrf,
};

window.krtCsrf = krtCsrf;

const REAUTH_GUARD_KEY = 'krtReauthAt';
const REAUTH_MIN_INTERVAL_MS = 10000;
const DEFAULT_REAUTH_PATH = '/oauth2/authorization/keycloak';

/**
 * Navigates to the re-authentication path, at most once per ten seconds.
 *
 * @param {string} [url] the same-origin path the server named; the Keycloak login path otherwise
 * @returns {boolean} false when the guard suppressed the navigation, true when it started
 */
function reauthRedirect(url) {
    const target = safeSameOriginUrl(url, DEFAULT_REAUTH_PATH);
    try {
        const last = Number(window.sessionStorage.getItem(REAUTH_GUARD_KEY) || 0);
        const now = Date.now();
        if (now - last < REAUTH_MIN_INTERVAL_MS) {
            return false;
        }
        window.sessionStorage.setItem(REAUTH_GUARD_KEY, String(now));
    } catch (_storageUnavailable) {}
    window.location.assign(target);
    return true;
}

/**
 * If response is a 401 carrying the X-Reauthenticate header, redirects the browser to the
 * Keycloak login flow and returns true; otherwise returns false. Safe to call with any Response.
 *
 * @param {Response} response the response to inspect
 * @returns {boolean} true when the browser was sent to the login flow
 */
function maybeReauthenticate(response) {
    if (!response || response.status !== 401 || !response.headers) {
        return false;
    }
    const header =
        typeof response.headers.get === 'function'
            ? response.headers.get('X-Reauthenticate')
            : null;
    return header ? reauthRedirect(header) : false;
}

/** The response headers by which a session gate names its page to an AJAX caller. */
const SESSION_GATE_HEADERS = ['X-Terms-Acceptance-Required', 'X-Home-Location-Required'];

/**
 * If response carries a session gate's header (REQ-SEC-028, REQ-PATCH-020), navigates to the page
 * it names and returns true; otherwise returns false. Safe to call with any Response.
 *
 * @param {Response} response the response to inspect
 * @returns {boolean} true when the browser was sent to a gate's page
 */
function maybeSessionGate(response) {
    if (!response || !response.headers || typeof response.headers.get !== 'function') {
        return false;
    }
    for (const header of SESSION_GATE_HEADERS) {
        const target = response.headers.get(header);
        if (target) {
            return sessionGateRedirect(target);
        }
    }
    return false;
}

/**
 * Navigates the window to a session gate's page, refusing anything that is not a same-origin
 * absolute path. Also used by the session gates' SSE events and the /ws/sync 4003 close, which
 * carry a bare URL. A page the server rendered as a gate's page, an admin's recovery page included,
 * keeps the browser: the hand-off is taken as handled without navigating (ADR-0385).
 *
 * @param {string | null | undefined} url the gate page's path the server named
 * @returns {boolean} true when the browser was sent to the gate's page or stays on a gate's page
 */
function sessionGateRedirect(url) {
    const target = safeSameOriginUrl(url);
    if (!target) {
        return false;
    }
    if (onSessionGatePage()) {
        return true;
    }
    window.location.assign(target);
    return true;
}

/**
 * Tells whether the server rendered the current page as a session gate's page.
 *
 * @returns {boolean} true when the layout marked the body as a gate's page
 */
function onSessionGatePage() {
    return Boolean(document.body) && document.body.dataset.sessionGatePage === 'true';
}

/** @type {KrtReauthApi} */
export const krtReauth = { redirect: reauthRedirect, check: maybeReauthenticate };

/** @type {KrtSessionGateApi} */
export const krtSessionGate = { check: maybeSessionGate, redirect: sessionGateRedirect };

/**
 * Assembles the headers shared by {@link write} and {@link submitForm}: Accept,
 * X-Requested-With and the CSRF header read fresh from the meta tags. Content-Type is set only
 * for JSON, so a FormData body gets its multipart boundary from the browser.
 *
 * @param {boolean} json whether the body is JSON (adds Content-Type) rather than FormData
 * @param {string} [accept] the Accept header value; defaults to application/json
 * @param {Record<string, string>} [extra] further headers, which replace none of the shared ones
 * @returns {Record<string, string>} a plain headers object for `fetch`
 */
function writeHeaders(json, accept, extra) {
    /** @type {Record<string, string>} */
    const headers = {
        ...extra,
        Accept: accept || 'application/json',
        'X-Requested-With': 'XMLHttpRequest',
    };
    if (json) {
        headers['Content-Type'] = 'application/json';
    }
    const token = csrfToken();
    const header = csrfHeaderName();
    if (token && header) {
        headers[header] = token;
    }
    return headers;
}

/**
 * Writes newVersion to the container and every descendant carrying [data-version]. No-op when
 * newVersion is null or the container cannot be resolved.
 *
 * @param {KrtElementRef} containerSelector the container or a selector for it
 * @param {number | string | null | undefined} newVersion the version to write
 */
function syncVersion(containerSelector, newVersion) {
    if (newVersion == null) {
        return;
    }
    const container =
        typeof containerSelector === 'string'
            ? document.querySelector(containerSelector)
            : containerSelector;
    if (!container) {
        return;
    }
    container.setAttribute('data-version', String(newVersion));
    container.querySelectorAll('[data-version]').forEach((el) => {
        el.setAttribute('data-version', String(newVersion));
    });
}

/**
 * Shows an error toast.
 *
 * @param {string} message the text to show
 */
function errorToast(message) {
    showFrontendErrorToast(message);
}

/**
 * Shows a success toast.
 *
 * @param {string} message the text to show
 */
function successToast(message) {
    showFrontendSuccessToast(message);
}

/**
 * Logs a developer-facing, unlocalized console warning; a no-op when no console exists.
 * `detail` is passed only when defined.
 *
 * @param {string} message the warning text
 * @param {unknown} [detail] extra data logged beside the message
 */
function devWarn(message, detail) {
    if (typeof console === 'undefined' || typeof console.warn !== 'function') {
        return;
    }
    if (detail === undefined) {
        console.warn(message);
    } else {
        console.warn(message, detail);
    }
}

/** @type {Map<string, AbortController>} */
const readAborters = new Map();

/**
 * Combines the caller's signal with a supersede controller for `key`, aborting the read still
 * in flight under the same key.
 *
 * @param {KrtReadOpts} options the read options
 * @returns {{ signal: AbortSignal | undefined, controller: AbortController | null }} the signal
 *     to pass to fetch and the supersede controller to release afterwards
 */
function readSignal(options) {
    /** @type {AbortSignal[]} */
    const signals = [];
    if (options.signal) {
        signals.push(options.signal);
    }
    /** @type {AbortController | null} */
    let controller = null;
    if (options.key) {
        const previous = readAborters.get(options.key);
        if (previous) {
            previous.abort();
        }
        controller = new AbortController();
        readAborters.set(options.key, controller);
        signals.push(controller.signal);
    }
    if (signals.length === 0) {
        return { signal: undefined, controller };
    }
    return { signal: signals.length === 1 ? signals[0] : AbortSignal.any(signals), controller };
}

/**
 * Sends a same-origin GET marked as background traffic and runs the answer past the
 * re-authentication and terms gates (REQ-FE-031).
 *
 * @param {string} url the same-origin URL to read
 * @param {KrtReadOpts} [opts] accept, extra headers, signal, supersede key and gate callback
 * @returns {Promise<Response | null>} the response, ok or not; null when a gate navigated away
 *     or the answer came through a redirect, which for a background read is a login or consent
 *     page rather than the resource
 */
async function get(url, opts) {
    const options = opts || {};
    /** @type {Record<string, string>} */
    const headers = Object.assign({}, options.headers);
    if (options.accept) {
        headers.Accept = options.accept;
    }
    headers['X-Requested-With'] = 'XMLHttpRequest';
    const { signal, controller } = readSignal(options);
    let response;
    try {
        response = await fetch(url, {
            method: 'GET',
            headers,
            credentials: 'same-origin',
            signal,
        });
    } catch (transportError) {
        if (!isAbort(transportError)) {
            krtMaintenance.enter();
        }
        throw transportError;
    } finally {
        if (controller && options.key && readAborters.get(options.key) === controller) {
            readAborters.delete(options.key);
        }
    }
    krtMaintenance.observe(response);
    if (maybeReauthenticate(response) || maybeSessionGate(response)) {
        if (options.onGate) options.onGate();
        return null;
    }
    if (response.redirected) {
        devWarn('krtFetch.get refused a redirected answer', { url, status: response.status });
        return null;
    }
    return response;
}

/**
 * Whether a rejection is an abort the caller asked for rather than a transport failure.
 *
 * @param {unknown} error the rejection
 * @returns {boolean} true for an `AbortError`
 */
function isAbort(error) {
    return (
        typeof error === 'object' &&
        error !== null &&
        'name' in error &&
        error.name === 'AbortError'
    );
}

/**
 * Whether the response declares a JSON body (`application/json` or `application/problem+json`).
 *
 * @param {Response} response the response to inspect
 * @returns {boolean} true for a JSON content type
 */
function isJsonResponse(response) {
    const contentType = (response.headers.get('Content-Type') || '').toLowerCase();
    return (
        contentType.includes('application/json') || contentType.includes('application/problem+json')
    );
}

/**
 * Builds the rejection of {@link getJson}.
 *
 * @param {string} url the URL that was read
 * @param {number} status the HTTP status, 0 when there was no usable answer
 * @param {'refused' | 'status' | 'not-json'} reason why the answer was refused
 * @param {any} problem the parsed error body, or null
 * @param {number | null} [retryAfter] the seconds to wait before another try, or null
 * @returns {KrtReadError} the error to reject with
 */
function readError(url, status, reason, problem, retryAfter = null) {
    const error = /** @type {KrtReadError} */ (
        new Error(`krtFetch.getJson ${reason} (${status}) for ${url}`)
    );
    error.name = 'KrtReadError';
    error.status = status;
    error.reason = reason;
    error.problem = problem;
    error.retryAfter = retryAfter;
    return error;
}

/**
 * Reads how long a refused caller has to wait.
 *
 * @param {Response} response the refusal
 * @returns {number | null} the seconds, or null when the answer names none
 */
function retryAfterOf(response) {
    const seconds = Number.parseInt(response.headers.get('Retry-After') ?? '', 10);
    return Number.isNaN(seconds) ? null : seconds;
}

/**
 * Reads JSON through {@link get}.
 *
 * @param {string} url the same-origin URL to read
 * @param {KrtReadOpts} [opts] extra headers, signal, supersede key and onGate; Accept is
 *     always JSON
 * @returns {Promise<any>} the parsed body of a 2xx JSON answer, or null for a 204; rejects with
 *     a KrtReadError for a gated, redirected, non-2xx or non-JSON answer, and with the browser's
 *     own error on a transport failure or an abort
 */
async function getJson(url, opts) {
    const options = opts || {};
    const { signal, controller } = readSignal(options);
    try {
        const response = await get(
            url,
            Object.assign({}, options, { accept: 'application/json', key: undefined, signal }),
        );
        signal?.throwIfAborted();
        if (!response) {
            throw readError(url, 0, 'refused', null);
        }
        if (!response.ok) {
            let problem = null;
            if (isJsonResponse(response)) {
                try {
                    problem = await response.json();
                } catch (unparsable) {
                    signal?.throwIfAborted();
                    if (isAbort(unparsable)) {
                        throw unparsable;
                    }
                }
            }
            signal?.throwIfAborted();
            throw readError(url, response.status, 'status', problem, retryAfterOf(response));
        }
        if (response.status === 204) {
            return null;
        }
        if (!isJsonResponse(response)) {
            throw readError(url, response.status, 'not-json', null);
        }
        const body = await response.json();
        signal?.throwIfAborted();
        return body;
    } finally {
        if (controller && options.key && readAborters.get(options.key) === controller) {
            readAborters.delete(options.key);
        }
    }
}

/**
 * A swapped container with the bookkeeping `swap` keeps on it.
 *
 * @typedef {Element & {
 *     _krtSwapSeq?: number,
 *     _krtSwapAbort?: AbortController | null,
 *     _krtSwapBound?: boolean,
 * }} SwapContainer
 */

/**
 * The control that submitted a form in the current task, for the write a submit listener starts
 * without naming its submitter (REQ-FE-024).
 *
 * @type {Element | null}
 */
let pendingSubmitter = null;
document.addEventListener(
    'submit',
    (e) => {
        const form = /** @type {HTMLFormElement | null} */ (e.target);
        const submitter =
            /** @type {SubmitEvent} */ (e).submitter ||
            (form && form.querySelector
                ? form.querySelector('button[type="submit"], input[type="submit"]')
                : null);
        pendingSubmitter = submitter;
        // A browser-dispatched submit runs a microtask checkpoint after each listener, so the
        // submitter is kept until the task ends, when every listener of this submit has run.
        setTimeout(() => {
            if (pendingSubmitter === submitter) {
                pendingSubmitter = null;
            }
        }, 0);
    },
    true,
);

function consumePendingSubmitter() {
    const s = pendingSubmitter;
    pendingSubmitter = null;
    return s;
}

/**
 * Defaults the options' submitter to the control that submitted the form in this task and
 * disables it; an explicit `false` takes none.
 *
 * @param {KrtSendOpts} opts the request options, updated in place
 * @returns {HTMLButtonElement | null} the control that is disabled while the request runs: the
 *     submitter, else the focused one when its page disabled it for this write
 */
function resolveSubmitter(opts) {
    if (opts.submitter == null) {
        opts.submitter = consumePendingSubmitter();
    }
    if (opts.submitter) {
        const submitter = /** @type {HTMLButtonElement} */ (opts.submitter);
        submitter.disabled = true;
        return submitter;
    }
    // A disabled control has the focus until the browser renders the page.
    const used = /** @type {HTMLButtonElement | null} */ (document.activeElement);
    return used && wasJustDisabled(used) ? used : null;
}

/** @type {Map<string, Promise<unknown>>} */
const serialChains = new Map();
function noop() {}

/**
 * Runs `task` after the previous task with the same key settled; without a key it runs at once.
 *
 * @template T
 * @param {string | null | undefined} key the lock-scope key
 * @param {() => Promise<T>} task the work to run
 * @returns {Promise<T>} the task's own outcome
 */
function runSerialized(key, task) {
    if (key == null || key === '') {
        return Promise.resolve().then(task);
    }
    const prev = serialChains.get(key) || Promise.resolve();
    const result = prev.then(task, task);
    const tail = result.then(noop, noop);
    serialChains.set(key, tail);
    tail.then(() => {
        if (serialChains.get(key) === tail) {
            serialChains.delete(key);
        }
    });
    return result;
}

/**
 * Shows the error feedback for a non-ok response. A 409 with code OPTIMISTIC_LOCK also offers a
 * reload, and so does PESSIMISTIC_LOCK for a request with `severalWrites`, whose earlier writes may
 * be saved. Any other 409 only shows its message (REQ-FE-003).
 *
 * opts carries the localized strings: conflictSectionLabel (prefix), errorMessage (fallback)
 * and conflict.{title,reloadLabel,dismissLabel,reloadQuestion,reloadDetailFallback}.
 *
 * @param {Response} response the non-ok response
 * @param {any} problem the parsed RFC 7807 body, or null
 * @param {KrtSendOpts} [opts] the localized strings
 * @param {HTMLButtonElement | null} [disabled] the control that is disabled while the request runs
 */
async function handleProblem(response, problem, opts, disabled) {
    const options = opts || {};
    const prefix = options.conflictSectionLabel ? `${options.conflictSectionLabel}: ` : '';
    const genericError = text(
        options.errorMessage,
        defaults().saveFailed,
        'krtFetchI18n.saveFailed',
    );
    if (response.status === 409) {
        const code =
            problem && typeof problem === 'object' && problem.code ? String(problem.code) : null;
        const held = isLockHeld(problem);
        if (code === 'OPTIMISTIC_LOCK' || (held && options.severalWrites)) {
            /** @type {KrtConflictStrings} */
            const conflict = options.conflict || {};
            const detail =
                problem && problem.detail
                    ? problem.detail
                    : text(
                          conflict.reloadDetailFallback,
                          defaults().conflictDetail,
                          'krtFetchI18n.conflictDetail',
                      );
            errorToast(prefix + detail);
            {
                if (disabled) release(disabled);
                const ok = await showKrtConfirm(
                    text(conflict.title, defaults().conflictTitle, 'krtFetchI18n.conflictTitle'),
                    text(
                        conflict.reloadQuestion,
                        defaults().conflictQuestion,
                        'krtFetchI18n.conflictQuestion',
                    ),
                    text(
                        conflict.reloadLabel,
                        defaults().conflictReload,
                        'krtFetchI18n.conflictReload',
                    ),
                    text(
                        conflict.dismissLabel,
                        defaults().conflictDismiss,
                        'krtFetchI18n.conflictDismiss',
                    ),
                );
                if (ok) {
                    window.location.reload();
                }
            }
            return;
        }
        if (held && disabled) release(disabled);
        const fallback = held
            ? text(undefined, defaults().lockHeld, 'krtFetchI18n.lockHeld')
            : genericError;
        errorToast(prefix + ((problem && problem.detail) || fallback));
        return;
    }
    const ownerRequired = ownerOrgUnitRequiredMessage(problem);
    if (ownerRequired) {
        errorToast(prefix + ownerRequired);
        return;
    }
    const retired = catalogueRetiredMessage(problem);
    if (retired) {
        errorToast(prefix + retired);
        return;
    }
    const generic = problem && problem.detail ? problem.detail : genericError;
    errorToast(prefix + generic);
}

/**
 * Returns the localized message for an OWNER_ORG_UNIT_REQUIRED problem from
 * `window.krtOwnerPickerI18n`, or null for any other problem (REQ-ORG-023).
 *
 * @param {any} problem the parsed RFC 7807 body, or null
 * @returns {string | null} the localized message, or null when this is not that failure
 */
function ownerOrgUnitRequiredMessage(problem) {
    if (!problem || typeof problem !== 'object' || problem.code !== 'OWNER_ORG_UNIT_REQUIRED') {
        return null;
    }
    const i18n = window.krtOwnerPickerI18n;
    return krtI18nText(i18n && i18n.required, 'krtOwnerPickerI18n.required');
}

/** The `krtFetchI18n` property holding the wording of each retired-catalogue-row refusal. */
const CATALOGUE_RETIRED_WORDING = new Map([
    ['CATALOGUE_ITEM_RETIRED', 'itemRetired'],
    ['CATALOGUE_MATERIAL_RETIRED', 'materialRetired'],
    ['CATALOGUE_BLUEPRINT_RETIRED', 'blueprintRetired'],
]);

/**
 * Returns the localized message for a CATALOGUE_ITEM_RETIRED, CATALOGUE_MATERIAL_RETIRED or
 * CATALOGUE_BLUEPRINT_RETIRED problem from `window.krtFetchI18n`, or null for any other problem
 * (REQ-P4K-013).
 *
 * @param {any} problem the parsed RFC 7807 body, or null
 * @returns {string | null} the localized message, or null when this is not such a refusal
 */
function catalogueRetiredMessage(problem) {
    const property =
        problem && typeof problem === 'object'
            ? CATALOGUE_RETIRED_WORDING.get(problem.code)
            : undefined;
    if (!property) {
        return null;
    }
    return krtI18nText(defaults()[property], `krtFetchI18n.${property}`);
}

/**
 * Parses a write response: JSON / problem+json as an object, anything else as text. With
 * `responseType === 'blob'` a 2xx body is returned as a Blob instead (a generated PDF, …); an
 * error body is still parsed as above so the problem handling keeps working.
 *
 * @param {Response} response the fetch response
 * @param {string} [responseType] 'blob' to read a successful body as a Blob
 * @returns {Promise<any>} the parsed body, or null when it could not be read
 */
async function parseBody(response, responseType) {
    const contentType = response.headers.get('Content-Type') || '';
    try {
        if (responseType === 'blob' && response.ok) {
            return await response.blob();
        }
        if (
            contentType.indexOf('application/json') >= 0 ||
            contentType.indexOf('application/problem+json') >= 0
        ) {
            return await response.json();
        }
        return await response.text();
    } catch (_ignored) {
        return null;
    }
}

/**
 * Sends a request built by `buildInit` to `url` and handles the response for {@link write} and
 * {@link submitForm}: submit guard, one CSRF refresh-and-retry on 403, reauth and terms gates,
 * error handling, version sync, success toast and onSuccess.
 *
 * opts (shared by write / submitForm):
 *  - containerSelector    container/selector for syncVersion on success
 *  - sectionLabel         localized success-toast prefix (optional)
 *  - successMessage       localized success text
 *  - toast                false suppresses the success toast
 *  - conflictSectionLabel localized error/conflict prefix (optional)
 *  - errorMessage         localized generic error text
 *  - conflict             localized conflict strings (see handleProblem)
 *  - onSuccess            callback(body) after a 2xx; a returned thenable is awaited
 *  - onError              callback(status, body, response) on a non-ok response before
 *                         handleProblem; truthy return skips the default handling
 *  - onNetworkError       callback(networkError) on a transport failure; truthy return
 *                         suppresses the default toast
 *  - submitter            button disabled while the request is in flight
 *  - accept               Accept header value (default application/json)
 *  - responseType         'blob' delivers a 2xx body to onSuccess as a Blob
 *
 * A 2xx clears the unsaved mark of the saved form: `form`, else the form a submit control belongs
 * to (REQ-FE-024).
 *
 * Returns { ok, status, body } (plus `redirected` on a 2xx).
 *
 * @param {KrtSendOpts} opts the shared write options
 * @param {() => RequestInit} buildInit builds the request init afresh for each attempt
 * @param {string} url the target URL
 * @param {HTMLButtonElement | null} disabled the control that is disabled while the request runs
 * @param {HTMLFormElement | null} [form] the form whose fields the request carries
 * @returns {Promise<KrtWriteResult>} the outcome
 */
async function send(opts, buildInit, url, disabled, form = null) {
    const submitter = /** @type {HTMLButtonElement | null} */ (opts.submitter || null);
    if (submitter) {
        submitter.disabled = true;
    }
    try {
        let response;
        try {
            response = await fetch(url, buildInit());
            if (response.status === 403) {
                const refreshed = await refreshCsrf();
                if (refreshed) {
                    response = await fetch(url, buildInit());
                }
            }
        } catch (networkError) {
            devWarn('krtFetch network error', networkError);
            krtMaintenance.enter();
            /** @type {unknown} */
            let handled = false;
            if (typeof opts.onNetworkError === 'function') {
                try {
                    handled = await opts.onNetworkError(networkError);
                } catch (callbackError) {
                    reportCallbackFailure(callbackError);
                }
            }
            if (!handled) {
                errorToast(
                    text(opts.errorMessage, defaults().saveFailed, 'krtFetchI18n.saveFailed'),
                );
            }
            return { ok: false, status: 0, body: null };
        }

        const body = await parseBody(response, opts.responseType);
        krtMaintenance.observe(response, body);

        if (maybeReauthenticate(response)) {
            return { ok: false, status: response.status, body };
        }

        if (maybeSessionGate(response)) {
            return { ok: false, status: response.status, body };
        }

        if (!response.ok) {
            if (typeof opts.onError === 'function') {
                /** @type {unknown} */
                let handled = false;
                try {
                    handled = await opts.onError(response.status, body, response);
                } catch (callbackError) {
                    reportCallbackFailure(callbackError);
                }
                if (handled) {
                    return { ok: false, status: response.status, body };
                }
            }
            await handleProblem(response, body, opts, disabled);
            return { ok: false, status: response.status, body };
        }

        if (opts.containerSelector && body && body.version != null) {
            syncVersion(opts.containerSelector, body.version);
        }
        let refreshFailed = false;
        if (typeof opts.onSuccess === 'function') {
            try {
                const outcome = opts.onSuccess(body);
                if (outcome && typeof outcome.then === 'function') {
                    await outcome;
                }
            } catch (callbackError) {
                refreshFailed = true;
                reportCallbackFailure(callbackError);
                errorToast(
                    text(
                        opts.refreshFailedMessage,
                        defaults().refreshFailed,
                        'krtFetchI18n.refreshFailed',
                    ),
                );
            }
        }
        clearUnsaved(form || submittedForm(submitter));
        if (!refreshFailed && opts.toast !== false) {
            const label = opts.sectionLabel ? `${opts.sectionLabel}: ` : '';
            successToast(label + text(opts.successMessage, defaults().saved, 'krtFetchI18n.saved'));
        }
        return {
            ok: true,
            status: response.status,
            body,
            redirected: !!response.redirected,
            refreshFailed,
        };
    } finally {
        if (submitter) {
            submitter.disabled = false;
        }
    }
}

/**
 * Enables the control of an answered write and gives it back the focus it lost, so that the member
 * can press it again and a question that opens then returns the focus to it.
 *
 * @param {HTMLButtonElement} control the control that was disabled while the request ran
 */
function release(control) {
    control.disabled = false;
    if (document.activeElement === document.body) control.focus({ preventScroll: true });
}

/**
 * Names the form a submit control submits.
 *
 * @param {HTMLButtonElement | null} submitter the control that started the request
 * @returns {HTMLFormElement | null} its form when it is a submit control, else null
 */
function submittedForm(submitter) {
    return submitter && submitter.type === 'submit' ? submitter.form : null;
}

/**
 * Reports a failed UI callback through the page's script-error listener.
 *
 * @param {unknown} error the callback failure
 * @returns {void}
 */
function reportCallbackFailure(error) {
    window.dispatchEvent(
        new ErrorEvent('error', {
            message: 'A request callback failed',
            error,
            filename: '/js/kernel/krt-fetch.js',
        }),
    );
}

/**
 * Sends a write (PATCH/POST/PUT/DELETE) as JSON and handles the response via {@link send}.
 *
 * opts (in addition to the shared {@link send} opts):
 *  - method               HTTP method (default PATCH)
 *  - url                  target URL, OR a `() => url` thunk resolved at send time
 *  - payload              JSON payload (omitted for GET/DELETE), OR a `() => payload` thunk
 *  - bodyOnDelete         true also sends the payload with a DELETE (default false)
 *  - headers              further request headers; none replaces a header the transport sets
 *  - serialize            optional lock-scope key; writes sharing it run one at a time in order.
 *                         Pair it with thunk url/payload so a queued write reads its version
 *                         after the preceding write has settled.
 *
 * Returns { ok, status, body }.
 *
 * @param {KrtWriteOpts} opts the write options
 * @returns {Promise<KrtWriteResult>} the outcome
 */
async function write(opts) {
    const method = opts.method || 'PATCH';

    const disabled = resolveSubmitter(opts);

    function exec() {
        const url = typeof opts.url === 'function' ? opts.url() : opts.url;
        const payload = typeof opts.payload === 'function' ? opts.payload() : opts.payload;
        function buildInit() {
            const headers = writeHeaders(true, opts.accept, opts.headers);
            /** @type {RequestInit} */
            const init = { method, headers };
            const sendsBody =
                method !== 'GET' && (method !== 'DELETE' || opts.bodyOnDelete === true);
            if (payload !== undefined && sendsBody) {
                init.body = JSON.stringify(payload);
            }
            return init;
        }
        return send(opts, buildInit, url, disabled);
    }

    return runSerialized(opts.serialize, exec);
}

/**
 * Submits a form body (FormData) and handles the response via {@link send}; the FormData twin of
 * {@link write}. No Content-Type is set, so the browser supplies the multipart boundary; the CSRF
 * token travels in a header.
 *
 * opts (in addition to the shared {@link send} opts):
 *  - form                 the <form> element or a selector; its action/method/FormData are used
 *  - url                  target URL (default: form's action attribute)
 *  - method               HTTP method (default: form's method attribute, else POST)
 *  - formData             explicit FormData (default: new FormData(form))
 *
 * Returns { ok, status, body }.
 *
 * @param {KrtSubmitFormOpts} opts the form options
 * @returns {Promise<KrtWriteResult>} the outcome
 */
async function submitForm(opts) {
    const form = /** @type {HTMLFormElement | null | undefined} */ (
        typeof opts.form === 'string' ? document.querySelector(opts.form) : opts.form
    );

    const disabled = resolveSubmitter(opts);

    function exec() {
        const url =
            (typeof opts.url === 'function' ? opts.url() : opts.url) ||
            (form ? form.getAttribute('action') : null);
        const method = (
            opts.method ||
            (form ? form.getAttribute('method') : null) ||
            'POST'
        ).toUpperCase();

        function buildInit() {
            const headers = writeHeaders(false, opts.accept);
            const body =
                opts.formData !== undefined ? opts.formData : form ? new FormData(form) : undefined;
            return { method, headers, body };
        }

        return send(opts, buildInit, /** @type {string} */ (url), disabled, form || null);
    }

    return runSerialized(opts.serialize, exec);
}

/**
 * Replaces the content of `el` with a server-rendered HTML fragment; the only sanctioned
 * innerHTML sink for unescaped markup. Pass only the text of a same-origin Thymeleaf fragment
 * response, never a string assembled from user or API data.
 *
 * @param {Element | null | undefined} el the container whose content is replaced; no-op when
 *     absent
 * @param {string | null | undefined} html the fragment markup; null / undefined clears `el`
 */
function setTrustedHtml(el, html) {
    if (!el) {
        return;
    }
    // eslint-disable-next-line no-unsanitized/property
    el.innerHTML = trustedFragment(html == null ? '' : String(html));
}

/**
 * Parses a same-origin page or fragment response into a detached document, under the trust
 * contract of {@link setTrustedHtml}.
 *
 * @param {string} html the response markup
 * @returns {Document} the parsed, inert document
 */
function parseTrustedDocument(html) {
    return new DOMParser().parseFromString(trustedFragment(String(html)), 'text/html');
}

/**
 * Replaces `el` itself with a server-rendered fragment, under the same trust contract as
 * {@link setTrustedHtml}. The markup is parsed into an inert `<template>`, so no script runs.
 *
 * @param {Element | null | undefined} el the element to replace; no-op when absent or detached
 * @param {string | null | undefined} html the fragment markup; null / undefined removes `el`
 */
function replaceWithTrustedHtml(el, html) {
    if (!el || !el.parentNode) {
        return;
    }
    const tpl = document.createElement('template');
    setTrustedHtml(tpl, html);
    el.replaceWith(tpl.content);
}

/**
 * Returns the same-origin path+query of url with the fragment query parameter set, so the
 * controller renders only the fragment.
 *
 * @param {string} url the source URL
 * @param {string} paramName the fragment query parameter's name
 * @param {string} paramValue the fragment query parameter's value
 * @returns {string} path and query with the parameter set
 */
function withFragmentParam(url, paramName, paramValue) {
    const resolved = new URL(url, window.location.origin);
    resolved.searchParams.set(paramName, paramValue);
    return `${resolved.pathname}?${resolved.searchParams.toString()}`;
}

/**
 * Returns the same-origin path+query of url without the fragment query parameter, as shown in
 * the address bar after a swap.
 *
 * @param {string} url the source URL
 * @param {string} paramName the fragment query parameter's name
 * @returns {string} path and query without the parameter
 */
function withoutFragmentParam(url, paramName) {
    const resolved = new URL(url, window.location.origin);
    resolved.searchParams.delete(paramName);
    const query = resolved.searchParams.toString();
    return resolved.pathname + (query ? `?${query}` : '');
}

/**
 * Loads a server-rendered HTML fragment and swaps it into a container.
 *
 * opts:
 *  - url             source URL (fragment param is added if missing)
 *  - container       target element or selector
 *  - indicator       optional loading element/selector, shown during the fetch through its
 *                    `hidden` attribute
 *  - fragmentParam   query param name (default "fragment")
 *  - fragmentValue   query param value (default "results")
 *  - history         when true, the address-bar URL (minus the fragment param) is updated via
 *                    history.replaceState
 *  - preserveScroll  unless false, the window scroll position found at the write is restored
 *                    after it
 *  - errorMessage    optional localized error toast when the response is redirected or not OK;
 *                    the container is then left untouched
 *
 * Only a non-redirected 2xx body is injected, and not before a press that began inside the
 * container has ended (REQ-FE-038). Afterwards, contained a.page-btn[href] and a[data-swap][href]
 * anchors re-swap in place. Resolves to true when the container was updated.
 *
 * @param {KrtSwapOpts} opts the swap options
 * @returns {Promise<boolean>} true when the container was updated
 */
function swap(opts) {
    const container = /** @type {SwapContainer | null} */ (
        typeof opts.container === 'string' ? document.querySelector(opts.container) : opts.container
    );
    if (!container) {
        return Promise.resolve(false);
    }
    const indicator = /** @type {HTMLElement | null | undefined} */ (
        typeof opts.indicator === 'string' ? document.querySelector(opts.indicator) : opts.indicator
    );
    const paramName = opts.fragmentParam || 'fragment';
    const paramValue = opts.fragmentValue || 'results';
    const url = withFragmentParam(/** @type {string} */ (opts.url), paramName, paramValue);

    const seq = (container._krtSwapSeq = (container._krtSwapSeq || 0) + 1);
    if (container._krtSwapAbort) {
        container._krtSwapAbort.abort();
    }
    const aborter = typeof AbortController === 'function' ? new AbortController() : null;
    container._krtSwapAbort = aborter;
    function isCurrent() {
        return /** @type {SwapContainer} */ (container)._krtSwapSeq === seq;
    }
    function hideIndicatorIfCurrent() {
        if (indicator && isCurrent()) {
            indicator.hidden = true;
        }
    }
    function releaseAborter() {
        const owner = /** @type {SwapContainer} */ (container);
        if (owner._krtSwapAbort === aborter) {
            owner._krtSwapAbort = null;
        }
    }

    if (indicator) {
        indicator.hidden = false;
    }
    /** @type {string | null} */
    let mark = null;
    return get(url, { signal: aborter ? aborter.signal : undefined })
        .then((res) => {
            if (!res) {
                return null;
            }
            if (!res.ok) {
                devWarn('krtFetch.swap bailed: response is not a fragment', {
                    url,
                    status: res.status,
                    redirected: res.redirected,
                });
                return null;
            }
            mark = answerMark(res);
            return res.text();
        })
        .then((html) => {
            if (!isCurrent()) {
                return false;
            }
            hideIndicatorIfCurrent();
            releaseAborter();
            if (html === null) {
                if (opts.errorMessage) {
                    errorToast(opts.errorMessage);
                }
                devWarn('krtFetch.swap did not update the container', {
                    url,
                    container: opts.container,
                    toasted: !!opts.errorMessage,
                });
                return false;
            }
            return pressSettled(container).then(() => {
                if (!isCurrent()) {
                    return false;
                }
                markPart(container, mark);
                writeFragment(container, html, opts, paramName);
                return true;
            });
        })
        .catch((error) => {
            hideIndicatorIfCurrent();
            releaseAborter();
            const superseded = (error && error.name === 'AbortError') || !isCurrent();
            if (!superseded) {
                devWarn('krtFetch.swap transport failure', { url, error });
            }
            return false;
        });
}

/**
 * Writes a fetched fragment into its container through {@link replaceContent}, binds the anchor
 * interception and updates the address bar and scroll position as the options ask. The scroll
 * position kept is the one the write finds, so a scroll made while the fragment was loading stays
 * (REQ-FE-039).
 *
 * @param {SwapContainer} container the swapped container
 * @param {string} html the fragment markup
 * @param {KrtSwapOpts} opts the swap options
 * @param {string} paramName the fragment query parameter's name
 */
function writeFragment(container, html, opts, paramName) {
    const scrollY = window.scrollY;
    bindSwapAnchorInterception(container, opts);
    replaceContent(container, html);
    if (opts.history) {
        window.history.replaceState(
            window.history.state,
            '',
            withoutFragmentParam(/** @type {string} */ (opts.url), paramName),
        );
    }
    if (opts.preserveScroll !== false) {
        window.scrollTo(0, scrollY);
    }
}

/**
 * Replaces a container's content between the events `krt:swapping` and `krt:swapped`, and reopens
 * the preserved `<details>` before the second one.
 *
 * @param {Element} container the container
 * @param {string} html the fragment markup
 */
function replaceContent(container, html) {
    const openDetails = Array.from(
        container.querySelectorAll('details[data-preserve-open][id][open]'),
        (details) => details.id,
    );
    document.dispatchEvent(new CustomEvent('krt:swapping', { detail: { container } }));
    setTrustedHtml(container, html);
    for (const id of openDetails) {
        const details = document.getElementById(id);
        if (
            details instanceof HTMLDetailsElement &&
            container.contains(details) &&
            details.hasAttribute('data-preserve-open')
        ) {
            details.open = true;
        }
    }
    document.dispatchEvent(new CustomEvent('krt:swapped', { detail: { container } }));
}

/**
 * Writes a fragment the page already holds, such as the answer to a write, as {@link swap} writes a
 * fetched one: not before a press that began inside the container has ended (REQ-FE-038).
 *
 * @param {Element} container the container
 * @param {string} html the fragment markup
 * @returns {Promise<void>} resolved once it is written
 */
async function place(container, html) {
    await pressSettled(container);
    replaceContent(container, html);
}

/**
 * Intercepts clicks on the container's pagination and swap anchors once, re-swapping in place.
 *
 * @param {SwapContainer} container the swapped container
 * @param {KrtSwapOpts} opts the options each re-swap starts from
 */
function bindSwapAnchorInterception(container, opts) {
    if (container._krtSwapBound) {
        return;
    }
    container._krtSwapBound = true;
    container.addEventListener('click', (event) => {
        const anchor = /** @type {Element} */ (event.target).closest(
            'a.page-btn[href], a[data-swap][href]',
        );
        if (!anchor || !container.contains(anchor)) {
            return;
        }
        if (anchor.classList.contains('disabled')) {
            event.preventDefault();
            return;
        }
        event.preventDefault();
        event.stopPropagation();
        swap(Object.assign({}, opts, { url: /** @type {string} */ (anchor.getAttribute('href')) }));
    });
}

/**
 * Binds the in-container pagination/sort anchor interception without an initial fetch; a click
 * on a contained a.page-btn[href] / a[data-swap][href] re-swaps with the given opts.
 *
 * @param {KrtSwapOpts} opts the swap options
 */
function bindSwap(opts) {
    const container = /** @type {SwapContainer | null} */ (
        typeof opts.container === 'string' ? document.querySelector(opts.container) : opts.container
    );
    if (!container) {
        return;
    }
    bindSwapAnchorInterception(container, opts);
}

/** @type {KrtFetchApi} */
export const krtFetch = {
    get,
    getJson,
    write,
    submitForm,
    swap,
    place,
    bindSwap,
    setTrustedHtml,
    replaceWithTrustedHtml,
    parseTrustedDocument,
    syncVersion,
    handleProblem,
    ownerOrgUnitRequiredMessage,
    catalogueRetiredMessage,
    maybeReauthenticate,
    reauthRedirect,
    serialize: runSerialized,
    csrf: krtCsrf,
};

window.krtFetch = krtFetch;

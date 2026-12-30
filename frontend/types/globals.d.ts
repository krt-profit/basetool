/**
 * Ambient declarations for the cross-file runtime contract of the static browser scripts.
 *
 * The scripts under `static/js` share one global scope (ADR-0069); this file types the surface
 * shared across pages. Per-page bootstrap constants live in `thymeleaf-bootstrap.d.ts`, backend
 * DTO shapes in `dto.d.ts` (REQ-FE-018).
 */

/** Outcome of a `krtFetch` write: the parsed body plus the raw HTTP status. */
interface KrtWriteResult {
    /** True when the response status was 2xx and the body parsed without error. */
    ok: boolean;
    /** The HTTP status code; 0 when the request failed before a response arrived. */
    status: number;
    /**
     * The parsed response body — a DTO on success, an RFC 7807 `problem+json`
     * object on a handled error, or null when the response carried no body.
     */
    body: any;
    /**
     * Set on a 2xx only: true when fetch followed a redirect, so an HTML-swapping caller can refuse
     * a whole-document answer instead of a fragment.
     */
    redirected?: boolean;
    /** The write completed but its success callback could not refresh the display. */
    refreshFailed?: boolean;
}

/**
 * A localized message dictionary handed from a Thymeleaf bootstrap block to a page module.
 * Keys are dotted message keys; values are the resolved translations.
 */
type KrtI18nDict = Record<string, string>;

/**
 * An element or selector accepted wherever the helpers take "container or selector". `null` is
 * allowed: every consumer bails out when the reference resolves to nothing.
 */
type KrtElementRef = Element | string | null;

/**
 * The open/close contract for every `.krt-modal-overlay` dialog, installed by `krt-modal.js`.
 * `open` shows the native `<dialog>` modally and moves focus in; `close` restores focus.
 */
interface KrtModalApi {
    /** Opens an overlay (element or id); `focus` overrides the default focus target. */
    open(
        ref: Element | string | null | undefined,
        options?: { focus?: Element | null },
    ): HTMLElement | null;
    /** Closes an overlay (element or id) and restores the focus it took. */
    close(ref: Element | string | null | undefined): HTMLElement | null;
    /** Whether an overlay is currently displayed, however it was opened. */
    isOpen(ref: Element | string | null | undefined): boolean;
    /** The topmost open overlay, or null. */
    topmost(): HTMLElement | null;
    /** Where toasts and download links are appended: the topmost open modal, else the body. */
    layerRoot(): HTMLElement;
}

/** A browser `TrustedHTML` value; the DOM lib of the type check does not declare Trusted Types. */
interface TrustedHTML {
    /** The markup the policy approved. */
    toString(): string;
}

/** A named Trusted Types policy, created through `window.trustedTypes.createPolicy`. */
interface TrustedTypePolicy {
    /** The policy's name, as listed in the CSP `trusted-types` directive. */
    readonly name: string;
    /** Runs the policy's `createHTML` rule and wraps its result. */
    createHTML(input: string): TrustedHTML;
}

/** The browser's Trusted Types factory, `window.trustedTypes`. */
interface TrustedTypePolicyFactory {
    /** Creates a named policy; a name the CSP does not list is a violation. */
    createPolicy(
        name: string,
        rules: { createHTML?: (input: string) => string },
    ): TrustedTypePolicy;
    /** Whether a value is a `TrustedHTML`. */
    isHTML(value: unknown): boolean;
}

/** Markup built by `krtHtml`: a `TrustedHTML` where the browser has Trusted Types. */
interface KrtHtml {
    /** Brands the type so a plain string is never accepted where markup is expected. */
    readonly __krtHtml: never;
}

/**
 * The tagged-template HTML builder of the `krt-html` Trusted Types policy, installed by
 * `krt-html.js` (ADR-0239). Every interpolated value is escaped unless it is itself `krtHtml`
 * markup; an array is rendered element by element.
 */
interface KrtHtmlApi {
    /** Builds markup from a template literal; only valid as a tag. */
    (strings: TemplateStringsArray, ...values: unknown[]): KrtHtml;
    /** Joins values into one piece of markup, each escaped unless it is `krtHtml` markup. */
    join(values: Iterable<unknown>, separator?: unknown): KrtHtml;
    /** Replaces an element's content with `krtHtml` markup or an array of pieces; else text. */
    set(el: Element | null | undefined, value: unknown): void;
    /** Whether a value was built by `krtHtml`. */
    isHtml(value: unknown): value is KrtHtml;
    /** The Trusted Types policy name, `krt-html`. */
    readonly policyName: string;
}

/** CSRF token access and refresh, installed by `krt-fetch.js`. */
interface KrtCsrfApi {
    /** The current CSRF token from the `_csrf` meta tag, or null when absent. */
    token(): string | null;
    /** The header name the token must be sent under, or null when absent. */
    headerName(): string | null;
    /** Merges the CSRF header into `base` and returns the merged header map. */
    headers(base?: Record<string, string>): Record<string, string>;
    /**
     * Re-reads the CSRF token from `GET /csrf` and updates the meta tags. Resolves the fresh
     * token pair, or null when the refresh failed; concurrent calls share one request.
     */
    refresh(): Promise<{ token: string; headerName: string } | null>;
}

/** Localized strings for the 409 optimistic-lock conflict dialog. */
interface KrtConflictStrings {
    /** Dialog title; defaults to `krtFetchI18n.conflictTitle`. */
    title?: string;
    /** The question asked before reloading the current values. */
    reloadQuestion?: string;
    /** Confirm-button label for reloading. */
    reloadLabel?: string;
    /** Dismiss-button label. */
    dismissLabel?: string;
    /** Detail text used when the problem response carried none. */
    reloadDetailFallback?: string;
}

/** Options shared by every `krtFetch` request helper. */
interface KrtSendOpts {
    /**
     * Container (or selector) whose `[data-version]` descendants receive the response's fresh
     * version on success.
     */
    containerSelector?: KrtElementRef;
    /** Already-localized prefix for the success toast. */
    sectionLabel?: string;
    /** Already-localized prefix for the error and conflict toasts. */
    conflictSectionLabel?: string;
    /** Already-localized success text; defaults to `krtFetchI18n.saved`. */
    successMessage?: string;
    /** Set false to suppress the success toast entirely. */
    toast?: boolean;
    /** Already-localized generic error text. */
    errorMessage?: string;
    /** Already-localized notice that the write completed but its display refresh failed. */
    refreshFailedMessage?: string;
    /** Localized strings for the optimistic-lock conflict dialog. */
    conflict?: KrtConflictStrings;
    /**
     * Set for a request the server saves in several steps: a `PESSIMISTIC_LOCK` then asks like an
     * `OPTIMISTIC_LOCK`, since earlier steps may be saved and their versions on the page stale.
     */
    severalWrites?: boolean;
    /**
     * The submit button disabled for the in-flight request (double-submit guard), whose form a 2xx
     * marks saved; omitted, the button of the submit in progress. `false` for a write that saves no
     * form, which then never takes that button.
     */
    submitter?: KrtElementRef | false;
    /**
     * Accept header value; defaults to `application/json`. A non-JSON 2xx body reaches `onSuccess`
     * as text.
     */
    accept?: string;
    /** `'blob'` reads a 2xx body as a Blob; an error body is still parsed as problem+json. */
    responseType?: 'blob';
    /**
     * Runs after a 2xx with the parsed body. A returned thenable is awaited before the next
     * serialized write starts.
     */
    onSuccess?: (body: any) => void | Promise<unknown>;
    /**
     * Runs on a non-ok, non-reauth response before the default problem handling. Returning truthy
     * skips the default toast and conflict dialog.
     */
    onError?: (status: number, body: any, response: Response) => unknown;
    /**
     * Runs when the request failed at the transport layer (no response, so no `onError`).
     * Returning truthy suppresses the default network-error toast.
     */
    onNetworkError?: (error: unknown) => unknown;
}

/** Options for {@linkcode KrtFetchApi.write}. */
interface KrtWriteOpts extends KrtSendOpts {
    /** HTTP method; defaults to PATCH. */
    method?: string;
    /** Target URL, or a thunk resolved at send time so a queued write re-reads it. */
    url: string | (() => string);
    /** JSON payload, or a thunk resolved at send time; omitted for GET and DELETE. */
    payload?: unknown | (() => unknown);
    /** Sends the payload with a DELETE as well; off by default, so a DELETE sends no body. */
    bodyOnDelete?: boolean;
    /** Further request headers; none replaces a header the transport sets. */
    headers?: Record<string, string>;
    /**
     * Lock-scope key: writes sharing it run one at a time, in order. Pair it with thunk
     * `url`/`payload` so a queued write re-reads its version.
     */
    serialize?: string;
    /** Section key resolved against the dictionary by a `krtPageSections` write. */
    sectionKey?: string;
    /** With `sectionKey`: writes the response version to every `[data-version]` of the section. */
    propagateVersion?: boolean;
    /** After a 2xx, re-renders these sections and broadcasts once, before `onSuccess`. */
    refresh?: string | string[];
    /**
     * With a `krtPageSections` write: runs instead of `onError` on a 409 other than
     * `PESSIMISTIC_LOCK`. Unless it returns `false`, it replaces the conflict confirm.
     */
    onConflict?: (body: any, response: Response) => unknown;
}

/** Options for {@linkcode KrtFetchApi.submitForm}. */
interface KrtSubmitFormOpts extends KrtSendOpts {
    /**
     * The form element or a selector for it; supplies action, method and FormData. Optional when
     * `url` and `formData` are passed explicitly.
     */
    form?: HTMLFormElement | string;
    /** Target URL; defaults to the form's `action` attribute. */
    url?: string | (() => string);
    /** HTTP method; defaults to the form's `method`, else POST. */
    method?: string;
    /** Explicit body; defaults to `new FormData(form)`. A `URLSearchParams` is sent urlencoded. */
    formData?: FormData | URLSearchParams;
    /** Lock-scope key, as on {@linkcode KrtWriteOpts.serialize}. */
    serialize?: string;
    /** Section key resolved against the dictionary by a `krtPageSections` write. */
    sectionKey?: string;
    /** With `sectionKey`: writes the response version to every `[data-version]` of the section. */
    propagateVersion?: boolean;
    /** After a 2xx, re-renders these sections and broadcasts once, before `onSuccess`. */
    refresh?: string | string[];
    /** With a `krtPageSections` submit: as on {@linkcode KrtWriteOpts.onConflict}. */
    onConflict?: (body: any, response: Response) => unknown;
}

/** Options for {@linkcode KrtFetchApi.get} and {@linkcode KrtFetchApi.getJson}. */
interface KrtReadOpts {
    /** Accept header value; `getJson` always sends `application/json`. */
    accept?: string;
    /** Extra request headers; `X-Requested-With` is always set and cannot be overridden. */
    headers?: Record<string, string>;
    /** Aborts the read when it fires; the promise then rejects with an `AbortError`. */
    signal?: AbortSignal;
    /** Supersede key: a later read with the same key aborts the earlier one still in flight. */
    key?: string;
    /** Called when the login or a session gate handled the answer. */
    onGate?: () => void;
}

/**
 * Rejection of {@linkcode KrtFetchApi.getJson} for an answer that is not the JSON it asked for. A
 * transport failure or an abort rejects with the browser's own error instead.
 */
interface KrtReadError extends Error {
    name: 'KrtReadError';
    /** The HTTP status; 0 when a gate took over or the answer came through a redirect. */
    status: number;
    /** Why the answer was refused. */
    reason: 'refused' | 'status' | 'not-json';
    /** The parsed `problem+json` / JSON body of a non-2xx answer, else null. */
    problem: any;
    /** The seconds of the answer's `Retry-After`, else null. */
    retryAfter: number | null;
}

/** Options for the fragment-swap helpers. */
interface KrtSwapOpts {
    /** The container to replace in place, or a selector for it. */
    container: KrtElementRef;
    /** Source URL; the fragment query param is appended when missing. */
    url?: string;
    /** Loading element (or selector) toggled for the duration of the fetch. */
    indicator?: KrtElementRef;
    /** Name of the fragment query param; defaults to "fragment". */
    fragmentParam?: string;
    /** Value of the fragment query param; defaults to "results". */
    fragmentValue?: string;
    /**
     * When true, the address-bar URL is kept in sync via `history.replaceState`, minus the
     * fragment param.
     */
    history?: boolean;
    /** Unless false, the scroll position found at the write is restored after it (REQ-FE-039). */
    preserveScroll?: boolean;
    /** Already-localized error toast when the response was redirected or not OK. */
    errorMessage?: string;
    /** Shows a local error for the current swap's HTTP or transport failure, except a session gate or abort. */
    onError?: (container: Element) => void;
}

/** Configuration for {@linkcode KrtPageSectionsApi.create}. */
interface KrtPageSectionsConfig {
    /** Late-bound accessor for the page's i18n dictionary. */
    dict?(): KrtI18nDict | null | undefined;
    /** The dictionary's global name, used to report a missing string as `NAME[key]`. */
    dictName?: string;
    /** Message-key prefixes used to derive the per-section localized strings. */
    keys?: Record<string, string>;
    /**
     * The `LiveSyncTopicClass` whose server-rendered section keys (the head's
     * `meta[name="krt-live-sync-sections"]`) bound this page's `sections`.
     */
    topicClass?: string;
    /**
     * Maps a section key to its swap container and Thymeleaf fragment value; a key the server did
     * not render for `topicClass` is reported and dropped. A `signal` section is one the page acts
     * on itself: it is never deferred and never part of a refresh of every section.
     */
    sections?: Record<string, KrtPageSection>;
    /**
     * Late-bound accessor for the URL the section fragments are fetched from. Null while the
     * entity has no id; `refresh()` then resolves false instead of fetching.
     */
    pageUrl?(): string | null;
    /** The live-sync topic room, or a thunk for it; null while the page has no entity id. */
    topic?: string | null | (() => string | null);
    /** Section keys added to every broadcast of this page, such as a dependent chart. */
    alsoBroadcast?: string[];
    /**
     * Replaces the default broadcast to `topic`; called by `refresh` and `notify` with the changed
     * section keys (REQ-FE-010).
     */
    broadcast?(sectionKeys: string[]): void;
    /** Builds the receiver for a peer's change; omit for a page that only publishes. */
    receiver?: {
        /** Base delay in milliseconds used to coalesce inbound changes. */
        coalesceMs?: number;
        /** Document events that drive the receiver instead of a subscription. */
        events?: { changed?: string; resync?: string };
        /** The stale-data pill shown while sections are deferred. */
        pill?: { id?: string; label?: () => string | null | undefined };
        /** An extra test that keeps a section from refreshing while it returns true. */
        busyTest?: (sectionKey: string, container: Element | '' | null) => boolean;
        /** Asks the relay to authorize the room with its class's fallback read first. */
        fallbackFirst?: boolean;
        /** Builds the receiver although the topic is not known yet, for a later `retarget`. */
        retargetable?: boolean;
        /**
         * Wraps the re-render of a peer change, for a page that restores state around the swap;
         * `run` re-renders the given sections without a broadcast.
         */
        refresh?: (
            sectionKeys: string[],
            run: (sectionKeys: string[]) => Promise<boolean[]>,
            canApply: KrtSectionGuard,
        ) => void;
        /** Maps the sections a peer changed to the sections to re-render. */
        expand?: (sectionKeys: string[]) => string[];
    };
}

/** Options for {@linkcode KrtPageSections.refresh}. */
interface KrtSectionRefreshOpts {
    /** Loads this local list URL and replaces the address on success without broadcasting. */
    navigateTo?: string;
    /**
     * `false` suppresses the peer broadcast; required when applying a peer's inbound signal, to
     * avoid an echo loop. Defaults to broadcasting.
     */
    broadcast?: boolean;
}

/** The seam `krtPageSections.create` returns for one page. */
interface KrtPageSections {
    /** {@linkcode KrtFetchApi.write} with the section's localized strings applied. */
    write(opts: KrtWriteOpts): Promise<KrtWriteResult>;
    /** {@linkcode KrtFetchApi.submitForm} with the same decoration as `write`. */
    submitForm(opts: KrtSubmitFormOpts): Promise<KrtWriteResult>;
    /**
     * Re-renders one or more sections in place and broadcasts the change to peers. Resolves with
     * one success flag per section, in the order given.
     */
    refresh(
        sectionKeys: string | string[],
        opts?: KrtSectionRefreshOpts,
        canApply?: KrtSectionGuard,
    ): Promise<boolean[]>;
    /** Broadcast-only sibling of `refresh` for handlers that already patched the DOM. */
    notify(sectionKeys: string | string[]): void;
    /** The receiver of a peer's change, or null when the page declared none or has no topic. */
    receiver: KrtReceiver | null;
    /** The declared sections, without any key the server did not allow. */
    sections: Record<string, KrtPageSection>;
    /** The section keys the server allows for `topicClass`, or null without a topic class. */
    allowedKeys: string[] | null;
}

/** The page-section module installed by `kernel/krt-page-sections.js` (ADR-0289). */
interface KrtPageSectionsApi {
    /** Declares a page's sections once and returns the seam that owns the choreography. */
    create(config: KrtPageSectionsConfig): KrtPageSections;
    /** Broadcasts changed section keys to a topic's peers; a no-op without a topic. */
    publish(topic: string | null | undefined, sectionKeys: string | string[]): void;
}

/**
 * The shared AJAX-mutation foundation installed by `krt-fetch.js`: CSRF, optimistic-lock version
 * sync, re-auth, RFC 7807 problem handling and toasts for every write (REQ-FE-001…010).
 */
interface KrtFetchApi {
    /**
     * The one read path (REQ-FE-031): a same-origin GET marked as background traffic, run past the
     * re-authentication and terms gates. Resolves the response, ok or not, or null when a gate
     * navigated away or the answer came through a redirect; rejects like `fetch` on a transport
     * failure or an abort.
     */
    get(url: string, opts?: KrtReadOpts): Promise<Response | null>;
    /**
     * Reads JSON through {@linkcode KrtFetchApi.get}: resolves the parsed body of a 2xx JSON answer
     * (null for a 204), rejects with a {@linkcode KrtReadError} for any other answer.
     */
    getJson(url: string, opts?: KrtReadOpts): Promise<any>;
    /** Sends a JSON write and handles the response, returning the parsed outcome. */
    write(opts: KrtWriteOpts): Promise<KrtWriteResult>;
    /** {@linkcode KrtFetchApi.submitForm} with the same decoration as `write`. */
    submitForm(opts: KrtSubmitFormOpts): Promise<KrtWriteResult>;
    /** Submits a form as multipart/form-encoded data through the same pipeline. */
    submitForm(opts: KrtSubmitFormOpts): Promise<KrtWriteResult>;
    /**
     * Replaces the container's content with a fetched fragment and resolves true if shown.
     * The optional guard runs after a press settles and applies only to this request.
     */
    swap(opts: KrtSwapOpts, canApply?: () => boolean): Promise<boolean>;
    /**
     * Writes a rendered fragment the page already holds into a container the way `swap` writes a
     * fetched one, once no press holds the container.
     */
    place(container: Element, html: string): Promise<void>;
    /** Binds in-container pagination/sort anchor interception without an initial fetch. */
    bindSwap(opts: KrtSwapOpts, navigate?: (url: string) => void): void;
    /**
     * Replaces `el`'s content with a same-origin Thymeleaf fragment response — the one sanctioned
     * innerHTML sink for unescaped markup; never for markup assembled in script. No-op when `el`
     * is absent; null/undefined `html` clears it.
     */
    setTrustedHtml(el: Element | null | undefined, html: string | null | undefined): void;
    /**
     * The outerHTML twin of `setTrustedHtml`: replaces `el` itself with the fragment, under the
     * same trust contract. No-op when `el` is absent or detached; null/undefined `html` removes it.
     */
    replaceWithTrustedHtml(el: Element | null | undefined, html: string | null | undefined): void;
    /**
     * Parses a same-origin page or fragment response into a detached document, under the same
     * trust contract as `setTrustedHtml`, through the `krt-fragment` Trusted Types policy.
     */
    parseTrustedDocument(html: string): Document;
    /** Writes `newVersion` to the container and to every `[data-version]` descendant. */
    syncVersion(container: KrtElementRef, newVersion: number | string | null): void;
    /** Handles an RFC 7807 `problem+json` response, showing the appropriate toast. */
    handleProblem(response: Response, problem: any, opts?: KrtSendOpts): Promise<void>;

    /**
     * The localized message for an `OWNER_ORG_UNIT_REQUIRED` problem, or `null` for any other
     * problem; for page-local `onError` handlers (REQ-ORG-023).
     */
    ownerOrgUnitRequiredMessage(problem: any): string | null;
    /**
     * The localized message for a `CATALOGUE_ITEM_RETIRED`, `CATALOGUE_MATERIAL_RETIRED` or
     * `CATALOGUE_BLUEPRINT_RETIRED` problem, or `null` for any other problem; for page-local
     * `onError` handlers (REQ-P4K-013).
     */
    catalogueRetiredMessage(problem: any): string | null;
    /** Redirects to the re-auth path when the response carries `X-Reauthenticate`. */
    maybeReauthenticate(response: Response): boolean;
    /** Redirects the window to a same-origin re-authentication path. */
    reauthRedirect(url?: string): void;
    /** Runs `task` after the previous task with the same key settled. */
    serialize<T>(key: string, task: () => Promise<T>): Promise<T>;
    /** The CSRF helpers, re-exported for call sites that already hold `krtFetch`. */
    csrf: KrtCsrfApi;
}

/** Delegated event registration installed by `event-delegation.js`. */
interface KrtEventsApi {
    /**
     * Registers a handler for `eventType` on elements carrying `data-trigger="<actionName>"`,
     * delegated from `document` so it survives fragment swaps. Disabled controls never reach it.
     */
    on(
        eventType: string,
        actionName: string,
        handler: (element: HTMLElement, event: Event) => void,
    ): void;
    /** Set on the head.html bootstrap stub only; the real registry never carries it. */
    _isBootstrapStub?: boolean;
    /** Registrations the stub buffered before this module loaded, drained on install. */
    _queuedRegistrations?: Array<[string, string, (element: HTMLElement, event: Event) => void]>;
}

/** The callbacks a topic subscription may register with `krtLiveSync.subscribe`. */
interface KrtLiveSyncHandlers {
    /** Runs when the relay acknowledged the subscription, on every (re)subscribe. */
    onSubscribed?: () => void;
    /**
     * Runs when the listener's state may be older than the room's last change, after a lost
     * connection or a change before the first join, so it must be read again.
     */
    onResync?: () => void;
    /** Runs with the section keys a peer changed. */
    onChanged?: (sections: string[]) => void;
    /** Runs with the section-keyed map of peers currently editing. */
    onPresence?: (sections: Record<string, KrtPresenceEditor[]>) => void;
    /** Runs when the relay refused the subscription. */
    onDenied?: () => void;
}

/** A page section: its swap container, its fragment value and whether it is a signal. */
interface KrtPageSection {
    container: string;
    fragmentValue?: string;
    /** Shows a local error when this section's fragment cannot be read. */
    onError?: KrtSwapOpts['onError'];
    signal?: boolean;
    /** Allows refreshing a section whose controls are outside any dialog. */
    refreshWhileModalOpen?: boolean;
}

/**
 * A section's container: a CSS selector, or an object naming it; a `signal` section is never
 * deferred and never part of a refresh of every section.
 */
type KrtSectionContainer =
    string | { container?: string | null; signal?: boolean; refreshWhileModalOpen?: boolean };

/** Keeps a live change pending while a local read owns the section or an edit holds it back. */
type KrtSectionGuard = (sectionKey: string) => boolean;

/** The configuration of a receiver built by `krtLiveSync.createReceiver`. */
interface KrtReceiverConfig {
    /** Section key to the container selector of that section. */
    sections?: Record<string, KrtSectionContainer>;
    /** Maps changed sections to the sections their refresh affects. */
    expand?: (sectionKeys: string[]) => string[];
    /** Re-renders the given sections, checking each at its write. */
    refresh?: (keys: string[], canApply: KrtSectionGuard) => void;
    /** Base delay in milliseconds used to coalesce inbound changes. */
    coalesceMs?: number;
    /** The stale-data pill shown while sections are deferred. */
    pill?: { id?: string; label?: () => string | null | undefined };
    /** An extra test that keeps a section from refreshing while it returns true. */
    busyTest?: (sectionKey: string, container: Element | '' | null) => boolean;
    /** Document events that drive the receiver. */
    events?: { changed?: string; resync?: string };
    /** The topic room to subscribe to. */
    topic?: string;
    /** Asks the relay to authorize the room with its class's fallback read first. */
    fallbackFirst?: boolean;
}

/** How the relay authorizes a room `krtLiveSync.subscribe` joins, and what its listener shows. */
interface KrtLiveSyncSubscribeOptions {
    /**
     * Authorize with the topic class's fallback read first, for a page that performs that read
     * itself (the bank staff account page); the verdict is the same either way.
     */
    fallbackFirst?: boolean;
    /**
     * The mark of the state the listener shows, null when unknown; the page's without the option.
     */
    since?: string | null;
}

/** The handle `krtLiveSync.createReceiver` returns. */
interface KrtReceiver {
    /** Applies the changed sections, or every section when the list is empty or absent. */
    apply(incomingSections: string[] | null | undefined): void;
    /**
     * Pass a callback for a live read to keep its changes if a local read interrupts it.
     * Finish each read with the keys it displayed, or an empty list on failure.
     */
    beginRefresh(container?: string, onInterrupted?: () => void): (refreshed: string[]) => void;
    /** Rechecks deferred changes against current focus, edits and local reads. */
    flushReadyDeferred(): void;
    /** Moves the receiver to another topic room, or to none when the topic is empty. */
    retarget(topic: string | null | undefined): void;
}

/** One peer shown as editing a section in a presence message. */
interface KrtPresenceEditor {
    /** The peer's user id. */
    userId?: string;
    /** The peer's display name. */
    displayName?: string;
}

/** The live multi-user sync channel installed by `krt-live-sync.js` (ADR-0092). */
interface KrtLiveSyncApi {
    /** Builds a receiver that applies inbound peer changes to the local DOM. */
    createReceiver(config: KrtReceiverConfig): KrtReceiver;
    /**
     * Joins a topic room and returns the way out. Several listeners of a page share a room; the last
     * one that leaves frees it.
     */
    subscribe(
        topic: string,
        handlers: KrtLiveSyncHandlers,
        options?: KrtLiveSyncSubscribeOptions,
    ): { unsubscribe(): void };
    /**
     * Broadcasts that one or more sections changed, so peers re-render them; the relay drops keys
     * outside the topic's whitelist. Needs no subscription to the room (ADR-0094).
     */
    sendChanged(topic: string, sections: string | string[]): void;
    /** Broadcasts a presence event (focus/blur/heartbeat) for a section. */
    sendPresence(topic: string, kind: string, section: string): void;
    /** The topics currently subscribed on this connection. */
    subscribedTopics(): string[];
}

/** Re-authentication helpers installed by `krt-fetch.js` (REQ-SEC-012). */
interface KrtReauthApi {
    /** Redirects the window to a same-origin re-authentication path. */
    redirect(url?: string): void;
    /** Returns true when the response demanded re-authentication. */
    check(response: Response): boolean;
}

/**
 * Session-gate helper installed by `krt-fetch.js` (REQ-SEC-028, REQ-PATCH-020); navigates the
 * browser to a gate's page when a gate appears mid-session.
 */
interface KrtSessionGateApi {
    /** Navigates to the gate's page and returns true when the response carried a gate's header. */
    check(response: Response): boolean;
    /**
     * Navigates the window to a same-origin gate path, for gate signals without a Response
     * (a session gate's SSE event, the `/ws/sync` close reason).
     */
    redirect(url?: string | null): boolean;
}

/**
 * A control the refinery-order forms address by id: the raw `<select>`, or the hidden `<input>`
 * carrying its id after combobox enhancement (REQ-FE-016). Only `id` and `value` are read.
 */
type KrtRefineryControl = HTMLInputElement | HTMLSelectElement;

/** The UEX yield bonus of one material at the chosen refinery, with its 7- and 30-day averages. */
type KrtRefineryYieldBonus = ApiDto<'RefineryYieldBonusDto'>;

/** The yield badge's tooltip texts; the two average lines carry a `{0}` for the signed percent. */
interface KrtRefineryYieldTexts {
    /** The tooltip's first line, explaining the badge. */
    help: string;
    /** The 7-day average line. */
    weekAverage: string;
    /** The 30-day average line. */
    monthAverage: string;
}

/**
 * The material-row yield-badge manager installed by `refinery-yield-badge.js` for both
 * refinery-order forms. Holds the current refinery's `{materialId -> yield bonus}` map in memory.
 */
interface KrtRefineryYieldApi {
    /**
     * Replaces the yield map and the badge tooltip texts; a nullish map means no UEX data and
     * collapses every badge.
     */
    init(
        initialMap: Record<string, KrtRefineryYieldBonus> | null | undefined,
        texts: Partial<KrtRefineryYieldTexts> | null | undefined,
    ): void;
    /**
     * Sets, updates or removes the badge on material row `rowIndex`. A nullish `bonus` removes it;
     * 0 renders a neutral "0%" badge; the tooltip lists the averages UEX knows.
     */
    setBadge(rowIndex: string | number, bonus: KrtRefineryYieldBonus | null | undefined): void;
    /**
     * Re-renders the badge of the row owning `control`, identified by its trailing `_<n>` id
     * suffix; a control without one is ignored.
     */
    refreshFor(control: KrtRefineryControl | null | undefined): void;
    /** Re-renders every material row's badge against the current map. */
    refreshAll(): void;
    /**
     * Refetches the selected refinery's yield map and re-renders every badge. Never rejects: a
     * nullish location, a 4xx or a network failure fall back to an empty map.
     */
    onLocationChange(control: KrtRefineryControl | null | undefined): Promise<void>;
}

/** One tag's share of a book-out / transfer deduction plan. */
interface KrtHerkunftReduction {
    /** The job-order or mission id the amount is deducted from. */
    targetId: string;
    /** The amount taken from that target, already rounded to the material's unit. */
    amount: number;
}

/**
 * The "Herkunft" (provenance) picker installed by `inventory-herkunft.js`, splitting a book-out or
 * transfer deduction across a stock entry's earmarks. Each call is scoped by the modal's `prefix`
 * (`'bookout'` / `'umbuchen'`).
 */
interface KrtHerkunftApi {
    /** Renders the picker for the given modal from the source entry's leaf row. */
    populate(prefix: string, itemId: string): void;
    /** Recomputes the picker's derived amounts; returns whether the plan is submittable. */
    recompute(prefix: string): boolean;
    /**
     * Reads the current plan for submission; both lists are null when the picker contributes no
     * split, so the backend applies its default deduction order.
     */
    collect(prefix: string): {
        jobOrderReductions: KrtHerkunftReduction[] | null;
        missionReductions: KrtHerkunftReduction[] | null;
    };
    /** Recomputes and reports whether the plan is currently submittable. */
    isValid(prefix: string): boolean;
    /** Clears and hides the picker, e.g. when its modal closes. */
    reset(prefix: string): void;
}

/**
 * The per-page settings of the two Lager lists sharing `inventory-common.js`: the Einheitslager
 * (`/inventory?storage=all`) and the personal one (`/inventory?storage=my`).
 */
interface KrtInventoryLagerConfig {
    /** The page's data-trigger prefix: `inv-admin` or `inv-my`. */
    triggerPrefix: string;
    /** The route root the stack-entries endpoints hang off: `/inventory/all` or `/inventory/my`. */
    basePath: string;
    /** The option of the Lager tab the page shows: `all` or `my`. */
    storage: 'all' | 'my';
    /** The Einheitslager's stacks are per owner: its stack-entries URL carries `userId`. */
    stackPerOwner: boolean;
    /** The personal Lager's stack key carries the personal flag. */
    stackPersonalFlag: boolean;
    /** Re-pulls the page's grouped table in place after a write. */
    refreshTable: () => void;
    /** Tells peers viewing the page's own Lager room that the stock changed. */
    notifyInventoryChanged: () => void;
    /** Runs after a stack's entries were injected (the personal page re-applies its bulk selection). */
    onStackEntriesLoaded?: (content: HTMLElement) => void;
}

/** The item-attribute filter selection of the Lager items view, keyed by query parameter. */
type KrtItemAttributeSnapshot = Record<string, string[] | null>;

/** The Lager selection a page appends to a request or address (REQ-INV-066). */
interface KrtLagerSelection {
    itemsView?: boolean;
    materials?: string[];
    gameItems?: string[];
    locations?: string[];
    minQuality?: string;
    jobOrders?: string[];
    missions?: string[];
    personal?: boolean;
    nonPersonal?: boolean;
    stolen?: string;
}

/** One page's instance of the shared Lager behaviour, from `krtInventory.createLager`. */
interface KrtInventoryLager {
    /** The address of the Lager tab with the page's storage option selected. */
    lagerPageUrl(): URL;
    /** Whether the Items (game-item) view is active rather than the Material view. */
    lagerIsItemsView(): boolean;
    /** Re-applies the persisted group and stack expansion after a grouped-table re-swap. */
    restoreExpandedTree(): void;
    /** The job-order ids earmarked on an entry's leaf row, read before a stock write. */
    collectLeafOrderIds(itemId: string | null): string[];
    /** Pokes the affected job orders' rooms and the cross-order demand overview. */
    broadcastOrdersChanged(orderIds: Array<string | null | undefined> | null | undefined): void;
    /** Pokes the Materialbörse board after a stock-reducing write. */
    broadcastBoardChanged(): void;
    /** Closes the Umbuchen modal and resets its Herkunft picker. */
    closeUmbuchenModal(): void;
    /** Records the Umbuchen row's owning org unit the target-OrgUnit picker is preset to. */
    /** Fills the Umbuchen target-OrgUnit picker from the selected target user's memberships. */
    refreshUmbuchenTransferOrgUnitPicker(): void;
    /** Opens one multi-select filter dropdown and closes the others; a second click closes it. */
    toggleMultiSelect(id: string | null): void;
    /** Applies a family's select-all box to all its checkboxes and rewrites the header summary. */
    toggleSelectAll(allId: string | null, checkClass: string | null, headerId: string | null): void;
    /**
     * Re-syncs a family's select-all box and header summary: "all" when none or every box is
     * ticked, the one ticked label, or "<n> <selected>".
     */
    updateSelectState(
        allId: string | null,
        checkClass: string | null,
        headerId: string | null,
    ): void;
    /** The values of a family's ticked checkboxes. */
    collectChecked(className: string): string[];
    /** The query parameter names of the item-attribute filters (REQ-INV-063). */
    itemAttributeParams(): string[];
    /** The names of every Lager filter query parameter, as the server renders them. */
    lagerFilterParams(): string[];
    /** Appends a Lager selection to a query under the server-rendered parameter names. */
    appendLagerFilterParams(params: URLSearchParams, selection: KrtLagerSelection): void;
    /** The item-attribute selection per parameter; null where none or every box is ticked. */
    snapshotItemAttributes(): KrtItemAttributeSnapshot;
    /** Ticks the item-attribute boxes from a stored snapshot; true when a box was ticked. */
    restoreItemAttributes(saved: unknown): boolean;
    /** Appends every ticked item-attribute value to a query under its parameter name. */
    appendItemAttributeParams(params: URLSearchParams): void;
    /** The number of item-attribute filters a snapshot narrows by. */
    countActiveItemAttributes(snapshot: KrtItemAttributeSnapshot | null | undefined): number;
    /** Unticks every item-attribute box and resets the headers. */
    resetItemAttributes(): void;
    /** Re-syncs the select-all box and header of every rendered item-attribute filter. */
    syncItemAttributeStates(): void;
    /** Installs the shared delegated handlers, the book-out submit and the initial tree restore. */
    bind(): void;
}

/** The shared Lager module installed by `inventory-common.js`. */
interface KrtInventoryApi {
    /** Builds one page's instance of the shared Lager behaviour. */
    createLager(config: KrtInventoryLagerConfig): KrtInventoryLager;
}

/** The SCU amount helpers installed by `scu-decimal-input.js`. */
interface KrtScuInputApi {
    /** Canonicalises a typed amount (commas become dots, first dot kept); "" when there is no digit. */
    normalize(raw: unknown): string;
    /** Parses a typed amount, accepting either decimal separator; NaN when it is not a number. */
    parse(raw: unknown): number;
    /** Rounds a canonical dot string half-up to three decimals, stripping trailing zeros. */
    round(value: string): string;
}

/** The live, language-dependent formatting of number fields installed by `krt-number-input.js`. */
interface KrtNumberInputApi {
    /** Formats one `input[data-number-input]`; its `value` stays canonical. */
    enhance(el: HTMLInputElement): void;
    /** Formats every `input[data-number-input]` in a subtree, the root included. */
    enhanceWithin(root: ParentNode | Element): void;
}

/**
 * A Materialbörse create/edit dialog: the offer side (`krtMaterialRelease`) or the request side
 * (`krtMaterialRequest`).
 */
interface KrtMaterialDialogApi {
    /**
     * Opens the dialog in `mode` (`'new'`, `'edit'`, or the offer dialog's `'lager'` / `'item'`),
     * seeded by `ctx` (absent or empty for a blank entry). `doneOrOpts` is a success callback
     * receiving the response body, or an `{onDone, onCancel}` pair.
     */
    open(
        mode: string,
        ctx?: Record<string, unknown> | null,
        doneOrOpts?:
            ((body: any) => void) | { onDone?: (body: any) => void; onCancel?: () => void } | null,
    ): void;
    /** Closes the dialog and discards its in-progress state. */
    close(): void;
}

/**
 * Combobox labels handed to `krt-searchable-select.js` by the layout bootstrap. The flat entries
 * are defaults; `kinds` overrides them per remote source (the element's `data-krt-combobox` value).
 */
interface KrtComboboxI18n extends Partial<Record<string, unknown>> {
    /** Placeholder shown in the search input. */
    placeholder?: string;
    /** Shown when the query matched nothing. */
    noResults?: string;
    /** Shown while more typing is needed to narrow a capped remote list. */
    hint?: string;
    /** Validation message when the field was left on a free-text value. */
    invalid?: string;
    /** Shown while a remote query is in flight. */
    loading?: string;
    /** Shown when a remote query failed. */
    failed?: string;
    /** Per-remote-source label overrides, keyed by combobox kind. */
    kinds?: Record<string, Partial<Omit<KrtComboboxI18n, 'kinds'>>>;
}

/** The application's custom events of a single element. */
interface HTMLElementEventMap {
    /** Fired on a dialog that is about to close through `krtModal`; what depends on it closes first. */
    'krt:modal-closing': CustomEvent<null>;
}

/**
 * The application's custom DOM events, so `addEventListener` infers the `CustomEvent` and its
 * `detail` shape.
 */
interface DocumentEventMap {
    /**
     * Fired when the control that should get the focus back is gone or cannot take it, so a page that
     * renders its controls anew can choose another one.
     */
    'krt:focus-lost': CustomEvent<{ control: HTMLElement }>;
    /** Fired for every notification the notification stream delivers. */
    'krt:notification': CustomEvent<null>;
    /** Fired right before a container's content is replaced, while the old markup still stands. */
    'krt:swapping': CustomEvent<{ container: Element | null }>;
    /**
     * Fired after `krtFetch.swap` replaced a container's content, so progressive enhancement can
     * re-run on the new markup.
     */
    'krt:swapped': CustomEvent<{ container: Element | null }>;
    /**
     * Fired when a dialog or a question closed and the control that opened it cannot take the focus
     * back, so a page that renders its controls anew can choose another one.
     */
    'krt:focus-lost': CustomEvent<{ control: HTMLElement }>;
    /** Fired when the tool answers again, so error messages show from now on. */
    'krt:reachable': CustomEvent<null>;
    /** Fired when a mission section changed locally and peers must re-render it. */
    'krt:mission-changed': CustomEvent<{ section?: string }>;
    /** Fired when the mission page must drop its local state and re-fetch. */
    'krt:mission-resync': CustomEvent<null>;
    /** Fired when stock changed locally outside the Lager scripts, so the personal Lager re-renders. */
    'krt:inventory-changed': CustomEvent<null>;
    /** Fired when a peer changed a loadout the page shows, so an open loadout window re-renders. */
    'krt:loadouts-changed': CustomEvent<null>;
    /** Fired when a page opened rows that take the lines about the loadouts of their ships. */
    'krt:loadout-lines': CustomEvent<{ group: HTMLElement }>;
    /** Fired when a fresh section of the mission page says who reads the loadouts of its ships. */
    'krt:mission-loadouts': CustomEvent<{ readable: boolean }>;
    /** Fired when the server no longer gives out the loadouts of the page's mission. */
    'krt:loadouts-withheld': CustomEvent<null>;
    /** Fired after a loadout script of the page wrote, so the page re-renders its own list. */
    'krt:loadouts-written': CustomEvent<null>;
}

/** Fetches combobox options on demand for a query, given the select it serves. */
type KrtComboboxRemoteSource = (query: string, select?: HTMLElement) => Promise<any[]>;

/** Overrides for one combobox instance; each text key has a `data-combobox-*` fallback. */
interface KrtComboboxConfig {
    /** The input placeholder. */
    placeholder?: string;
    /** The text for an empty result. */
    noResultsText?: string;
    /** The hint shown when the list is capped. */
    hintText?: string;
    /** The custom validity for unmatched text. */
    invalidText?: string;
    /** The text shown while loading. */
    loadingText?: string;
    /** The text shown when loading failed. */
    failedText?: string;
    /** The result cap, 50 when absent. */
    maxResults?: string | number;
    /** The on-demand option source, used instead of filtering the static list. */
    remoteSource?: KrtComboboxRemoteSource;
    /** Requires a deliberate option choice and clears the selection when its label is edited. */
    explicitChoice?: boolean;
}

/** The controller `krt-searchable-select.js` attaches to an enhanced combobox. */
interface KrtComboboxController {
    /**
     * Selects `value` (empty or unknown clears) without firing `change`. `label` names a value
     * outside the loaded items; `data` is option metadata mirrored onto the hidden input.
     */
    setValue(value: string, label?: string, data?: object): void;
    /** The committed selection with its label and option metadata; an empty value when none. */
    selection(): KrtComboboxSelection;
}

/** A combobox selection that restores through `setValue` without a lookup. */
interface KrtComboboxSelection {
    value: string;
    label: string;
    /** Option metadata mirrored onto the hidden input while selected (REQ-FE-016). */
    data: Record<string, string>;
}

/** A stored control value of a form draft: a text value, a checked state or selected values. */
type KrtDraftValue = string | boolean | string[];

/** The control values of a form, keyed by control name (else id) (REQ-FE-041). */
interface KrtDraftSnapshot {
    fields: Record<string, KrtDraftValue>;
    combos: Record<string, KrtComboboxSelection>;
}

/**
 * A stored form draft: its schema version, its control values, the form adapter's part, for an
 * edit form the lock versions the edits were made against, and for a dialog form the key of the
 * opener that reopens the dialog.
 */
interface KrtDraft {
    version: string;
    snapshot: KrtDraftSnapshot;
    extra: unknown;
    base?: Record<string, string>;
    opener?: string;
}

/**
 * The part of a form draft a page's own script keeps, such as the number of script-built rows: it
 * is serialized with the draft and restored before the control values.
 */
interface KrtDraftAdapter {
    serialize(form: HTMLFormElement): unknown;
    restore(form: HTMLFormElement, extra: unknown): void;
    /** Shows the form when the page offers its draft first, on a page that shows one of several. */
    reveal?(form: HTMLFormElement): void;
    /**
     * Completes a restore after the control values were written and announced, for state those
     * announcements reset, such as a link a changed select clears.
     */
    finish?(form: HTMLFormElement, extra: unknown): void;
}

interface HTMLElement {
    /** The combobox controller `krt-searchable-select.js` attaches to the hidden input and wrapper. */
    krtCombobox?: KrtComboboxController;
}

/**
 * Collapsible filter panels (`krt-filter-panel.js`, REQ-FE-021), which wire themselves from markup.
 * This API supplies a custom active-filter count and re-renders the count after an AJAX swap.
 */
interface KrtFilterPanelApi {
    /**
     * Replaces the generic active-filter count for one panel.
     *
     * @param panelId the panel's element id
     * @param counter returns how many filters are currently active
     */
    registerCounter(panelId: string, counter: () => number): void;

    /**
     * Re-renders the count chips.
     *
     * @param panelId a single panel, or every panel when omitted
     */
    refresh(panelId?: string): void;
}

/** The page-head overflow menus (`krt-overflow-menu.js`, REQ-UI-027). */
interface KrtOverflowMenuApi {
    /** Closes every open overflow menu without moving focus. */
    closeAll(): void;
}

/** The active-filter chip bars (`krt-filter-chips.js`, REQ-UI-027). */
interface KrtFilterChipsApi {
    /**
     * Re-renders the chip bars; a page that swaps its filter form calls this after the swap.
     *
     * @param root the subtree to scan; the whole document when omitted
     */
    refresh(root?: ParentNode): void;
}

/** The navigation drawer and mobile menu sheet (`sidebar.js`, REQ-UI-026). */
interface KrtNavApi {
    /**
     * Opens the drawer.
     *
     * @param focus the element to focus once it is open; the menu filter when omitted
     */
    open(focus?: HTMLElement | null): void;

    /** Closes the drawer without moving focus. */
    close(): void;

    /** Opens the drawer on the administration groups; only effective for an administrator. */
    openAdmin(): void;

    /** Whether the drawer shows the administration groups. */
    isAdminMode(): boolean;

    /**
     * Switches between the member groups and the administration groups without opening the
     * drawer; only effective for an administrator. Announces the change as `krt:nav-admin-mode`.
     */
    setAdminMode(on: boolean): void;
}

/** The quick-access command palette (`krt-palette.js`, REQ-UI-026). */
interface KrtPaletteApi {
    /**
     * Opens the palette.
     *
     * @param query text to pre-fill the search with
     */
    open(query?: string): void;
}

/** The „Tastenkürzel“ dialog (`nav-shortcuts.js`, REQ-UI-035). */
interface KrtShortcutsApi {
    /** Opens the dialog. */
    open(): void;
}

interface Window {
    /**
     * Returns `value` when it is a non-empty string; otherwise reports `key` once per page view as
     * an `i18n_missing` client error and returns the key name. `key` is `DICTIONARY.property` or
     * `data-attribute`.
     */
    krtI18nText(value: unknown, key: string): string;

    krtFetch: KrtFetchApi;
    krtCsrf: KrtCsrfApi;

    krtEvents: KrtEventsApi;
    krtLiveSync: KrtLiveSyncApi;
    krtHtml: KrtHtmlApi;
    /** The browser's Trusted Types factory; absent where the browser has none. */
    trustedTypes?: TrustedTypePolicyFactory;

    krtModal: KrtModalApi;
    openModal?: (...args: any[]) => void;

    krtSearchableSelect?: (select: HTMLSelectElement, config?: KrtComboboxConfig) => void;
    krtComboboxRemoteSources?: Record<string, KrtComboboxRemoteSource>;

    krtComboboxI18n?: KrtComboboxI18n;
    krtProfileI18n?: KrtI18nDict;
    /** Validation messages of the SCU / piece amount fields, from `fragments/head.html`. */
    krtScuI18n?: KrtI18nDict;
    /** Validation messages of the number fields, from `fragments/head.html`. */
    krtNumberI18n?: KrtI18nDict;
    /** Labels of the Materialbörse page, from `materialboerse.html`. */
    materialboerseI18n?: Record<string, any>;
    /** Labels of the release dialog, from `fragments/materialboerse-modal.html`. */
    materialboerseModalI18n?: Record<string, any>;
    /** Labels of the Mein-Lager release checkbox, from `inventory-my.html`. */
    materialboerseInventoryI18n?: Record<string, any>;
    /** Labels of the Herkunft picker, from `inventory-my.html` and `inventory-admin.html`. */
    herkunftI18n?: Record<string, any>;
    /** Toast, title and conflict labels of the personal inventory pages, from `personal-inventory.html`. */
    krtPersonalInventoryI18n?: KrtI18nDict;
    /** Endpoints of the personal inventory pages, from `personal-inventory.html`. */
    krtPersonalInventoryEndpoints?: Record<string, string>;
    /** Labels of the personal blueprint pages, from `personal-inventory-blueprints.html`. */
    krtBlueprintsI18n?: KrtI18nDict;
    /** Labels of the request side of the Materialbörse page, from `materialboerse.html`. */
    materialgesuchI18n?: Record<string, any>;
    /** Labels of the request dialog, from `fragments/materialgesuch-modal.html`. */
    materialgesuchModalI18n?: Record<string, any>;
    /** Toast and conflict labels of the member edit form, from `member-edit.html`. */
    krtMemberEditI18n?: KrtI18nDict;
    krtDeletionRequestsI18n?: KrtI18nDict;
    krtP4kImportI18n?: KrtI18nDict;
    /** Labels of the P4K corrections page, from `p4k-corrections.html`. */
    krtP4kCorrectionsI18n?: KrtI18nDict;
    /** Labels of the admin starmap page, from `starmap.html`. */
    krtStarmapI18n?: KrtI18nDict;
    /** Labels of the starmap page, from `starmap/starmap.html`. */
    krtMapI18n?: KrtI18nDict;
    /** Texts of the route pages, from `traderoute/fragments/route-i18n.html`. */
    krtRouteI18n?: KrtI18nDict;
    /** Texts about a wait after too many requests, from `traderoute/fragments/route-i18n.html`. */
    krtRouteWaitI18n?: KrtI18nDict;
    /** Texts of the flight view, from `traderoute/fragments/flight-layer.html`. */
    krtFlightI18n?: KrtI18nDict;
    /** Texts of the flight bar, from `traderoute/fragments/flight-bar.html`. */
    krtFlightBarI18n?: KrtI18nDict;
    /** Labels of the admin shops page, from `shops.html`. */
    krtShopsI18n?: KrtI18nDict;
    /** Labels of the admin factions page, from `factions.html`. */
    krtFactionsI18n?: KrtI18nDict;
    /** Labels of the admin items page, from `items.html`. */
    krtAdminItemsI18n?: KrtI18nDict;
    krtBlueprintsImportI18n?: KrtI18nDict;
    krtBlueprintsRecipeI18n?: KrtI18nDict;

    krtP4kImportEndpoints?: Record<string, string>;
    /** The proxy base URL of the P4K corrections page, from `p4k-corrections.html`. */
    krtP4kCorrectionsEndpoints?: Record<string, string>;
    krtBlueprintsEndpoints?: Record<string, string>;
    /**
     * Toast and confirm-dialog labels from `fragments/toast.html`; required because `toast.js`
     * dereferences it unguarded.
     */
    krtToastI18n: KrtI18nDict;
    krtLiveSyncI18n?: KrtI18nDict;

    /**
     * Wording for the `OWNER_ORG_UNIT_REQUIRED` rejection from `fragments/head.html`, read by
     * `krt-fetch.js` (REQ-ORG-023).
     */
    krtOwnerPickerI18n?: KrtI18nDict;
    /**
     * The page-wide krtFetch toast and conflict-dialog defaults from `fragments/head.html`, used
     * when a caller passes no string of its own.
     */
    krtFetchI18n?: KrtI18nDict;
    /**
     * The maintenance banner's wording from `fragments/head.html`, read by `krt-maintenance.js`
     * (REQ-FE-040).
     */
    krtMaintenanceI18n?: KrtI18nDict;

    /**
     * Whether a bank booking needs a justification, keyed by account id; filled as the remote
     * picker resolves accounts.
     */
    krtBankAccountMeta?: Record<string, boolean>;
    /** Server-rendered configuration for the admin default-blueprints page module. */
    krtDefaultBlueprints?: {
        /** Endpoint the product type-ahead queries. */
        searchUrl?: string;
        /** Page URL whose `fragment=rows` read re-renders the list after a write. */
        listUrl?: string;
        /** Localized labels for the type-ahead, the modal and the toasts. */
        i18n?: KrtI18nDict;
    };
    /** Server-rendered configuration for the blueprint overview page module. */
    krtBlueprintOverview?: {
        /** Localized labels for the owners panel. */
        i18n?: KrtI18nDict;
        /** Endpoint the owners panel queries, with its own query string already applied. */
        ownersUrl?: string;
    };
    /** The shared Lager behaviour of the two inventory pages (`inventory-common.js`). */
    krtMaterialRelease?: KrtMaterialDialogApi;
    krtMaterialRequest?: KrtMaterialDialogApi;
    /**
     * The refinery yield-badge manager; required because both refinery-order modules call it
     * unguarded at parse time.
     */
    /**
     * Re-swaps the /members roster for the viewer's own filter and page, so the live-sync receiver
     * can apply a peer's change in place.
     */

    /** The viewer's user id on a saved mission, which starts the presence channel; else absent. */
    missionPresenceUserId?: string | null;
    /** The id of the saved mission on mission-detail.html; absent on a new mission. */
    missionId?: string | null;
    /** Tooltip labels of the presence indicator, from `mission-detail.html`. */
    MISSION_PRESENCE_I18N?: KrtI18nDict;
    /** The running presence channel of the mission page; absent before `DOMContentLoaded`. */
    /** Whether the viewer may edit the mission; set by `mission-detail.html`. */
    missionCanEdit?: boolean;
    /** The id of the mission's parent operation, or null when it has none; from `mission-detail.html`. */
    missionOperationId?: string | null;
    /** Section toast, conflict and refresh labels of the mission page, from `mission-detail.html`. */
    MISSION_SUBRES_I18N?: KrtI18nDict;
    /** Delete-confirmation texts of the mission page, keyed by sub-section. */
    MISSION_DELETE_I18N?: KrtI18nDict;
    /** Unsaved-changes dialog labels of the mission page tabs. */
    MISSION_TAB_I18N?: KrtI18nDict;
    /** Live-sync pill label of the mission page. */
    MISSION_LIVESYNC_I18N?: KrtI18nDict;
    /** Default title of a new mission step and its delete confirmation. */
    MISSION_STEP_I18N?: KrtI18nDict;
    /** Default title of a new mission objective and its delete confirmation. */
    MISSION_OBJECTIVE_I18N?: KrtI18nDict;
    /** Dialog titles and delete confirmation of the custom-frequency form. */
    MISSION_CUSTOM_FREQ_I18N?: KrtI18nDict;
    /** Toast text of a failed actual-time save, from `mission-detail.html`. */
    MSG_MISSION_ACTUAL_TIME_ERROR?: string;

    /** The id of the operation on operation-detail.html, keying its live-sync room and section URLs. */
    operationId?: string | null;

    /**
     * The id of the refinery order on refinery-orders-details.html, keying its live-sync room and
     * section refreshes; absent on every other page.
     */
    refineryOrderId?: string | null;
    /**
     * The id of the job order on orders-detail.html, item-collection.html and
     * material-collection.html, keying their live-sync room; absent on every other page.
     */
    orderId?: string | null;
    __unsavedChangesInitialized?: boolean;
}

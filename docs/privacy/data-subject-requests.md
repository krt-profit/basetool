# Handling a data-subject request (Art. 12, 15–21 GDPR)

> **Doc type:** Living document — kept in sync with `main`. Last reviewed: 2026-11-09.

A request can arrive by any channel and in any wording. Somebody writing *"please delete my
account"* has exercised Art. 17 whether or not they cite it, and the clock starts when the message
arrives — not when it is recognised as a request.

---

## The deadline

**One month from receipt** (Art. 12(3)). Extendable by two further months for complex or numerous
requests, but only if the data subject is told **within the first month** that it is being extended
and why. A silent overrun is itself a breach of Art. 12.

Record for each request: when it arrived, who it came from, what it asked for, what was done, when
the reply went out. Keep that record **outside this repository** — it is personal data.

---

## Step 1 — Identify the requester (Art. 12(6))

Only where there is **reasonable doubt** about identity may further information be requested. A
request from the e-mail address on file, or made from inside a logged-in session, is normally proof
enough; demanding an ID document by default is itself a data-protection problem.

- **Member, logged in or writing from the address on file** → proceed.
- **Member, writing from an unknown address** → reply to the address on file and ask them to confirm
  from there.
- **A non-registered third party** whose name a member entered into a free-text field → they cannot
  authenticate at all, because they have no account. Match on what they can state about the entry and
  weigh the risk of disclosing another person's data if the match is wrong; when in doubt, ask for
  the detail that would confirm it rather than refusing.

**Never** hand out data on a weaker identity check than it took to create it.

---

## Step 2 — Serve the right

### Art. 15 — Access

The member exports their own data in the application: **Profile → Meine Daten exportieren**. The
JSON contains the application records included in the disclosure. The PDF contains the member's
account details and a section inventory with row counts. For the records compiled separately,
see [the export's limits](#what-the-export-does-not-contain).

The export also carries the information of Art. 15(1) and (2), cut to the member:
- per section, the purpose and lawful basis, the retention period and the source;
- for the whole export, the recipient categories, the rights, the supervisory authority, the statement on
  automated decisions and, for an account linked to Discord, the transfer to the USA (ADR-0413).

The recipient list describes categories. When the request concerns a particular connected application,
use the member's connection records and the [Exchange processing record](processing-activities.md)
to explain which approved capabilities apply, including permitted disclosures involving other
members. Identify any logs, sign-in data or e-mails compiled separately for the response.

The recorder-related material-claim section includes active and ended promises and their ending
timestamp. It retains the same subject filter and timestamp/null representation as the other
exported dates. Ending a promise does not omit its retained personal history from the JSON export.

If the requester cannot sign in — locked out, or an account already disabled — an admin produces
the identical document from **Administration → Mitglieder → the member → Datenauskunft**. Identical
is meant literally: the same projections and the same third-party anonymisation. An admin export is
not a fuller one, because a third party's data is no more disclosable to an admin serving somebody's
request than to the member. For a non-registered third party there is no account to export at all;
their request is served through the [name search](#finding-every-mention-of-a-person).

**Art. 15(4) — the rights of others.** Free-text fields can name third parties. **The export already
replaces the handles of other members** in the free text it contains, and it tells you whether it
removed any. It cannot recognise somebody with no account, a nickname or a misspelling, and nothing
can, from text alone. So the read-through remains part of the procedure: before releasing free text
verbatim, read it, and if an entry names another person redact that name rather than withholding the
whole entry. The right is to a copy of *their* data, not to everything that mentions them.

The aUEC export sections contain the member's holder links and related identity history,
requester designations, recorded target changes and money operations or corrections that they
recorded or participated in. They include exact amounts, timestamps and order references, and the
reason of each correction the member recorded themselves (scrubbed, so read it through like other
free text); the reason another member gave for a correction is not included.

Every column of the member's tables, and every table hanging off them, is either in the export or
listed with its reason in `PersonalDataExportColumnCoverageTest` (ADR-0412). When a requester asks
why something is not in their copy, that list is the answer: another person who acted on the row,
a name typed for somebody without an account, free text another person wrote or an internal link.

What the requester did on somebody else's record is in the copy: the registrations and erasure
requests they decided, the bookings, decisions, approvals and rights they gave in the bank, their
acts in purchasing, supply, orders and operations, and the catalogue and patch changes they
started (ADR-0415). These sections show the act and never the other person it concerns.

> [!warning] "Nothing was removed" does not mean "nothing to look for" — corrected 2026-09-16
> This section used to say that when the document reports no removals, there is nothing to read
> through. **That is wrong, and it is the read-through that would have suffered.** The flag reports
> what the scrubber *did*, and the scrubber only knows registered members — an external contact, a
> nickname, a misspelling and an already-deleted member are all invisible to it, so an export can
> report `false` and still contain a person's name. Read the free text on **every** release,
> whatever the flag says. A `true` tells you a name was found and removed; a `false` tells you the
> scrubber found none, not that none is there.

### Art. 16 — Rectification

- **E-mail address, password, two-factor** → the member changes these themselves in the account
  console, linked from the profile page.
- **Display name, rank, join date, org-unit membership** → an admin edits them in the member
  management screen.
- **A free-text entry someone else wrote** → an admin edits the entry. Use the
  [name search](#finding-every-mention-of-a-person) to find them all; a rectification that fixes one
  of four occurrences is not a rectification.

### Art. 17 — Erasure

A member requests deletion in the application: **Profile → Konto löschen**. That raises a request an
admin acts on; it does not delete the account on the spot, because the deletion also removes the
Keycloak account and reassigns shared records, and because a mis-click must not be irreversible.

What deletion does, in detail, is REQ-DATA-008, and the privacy policy states it in plain language.
In short:

- **Purged**: warehouse stock, hangar, personal inventory and blueprints with their free-text notes,
  notifications, notification rules, material-exchange offers and interests,
  account permissions, their own approval records; **connected applications** — installations with
  their labels, client revocations, ship links, the change sequence and the write journal — and,
  with the Keycloak account, the member's consents and the clients' offline sessions.
- **Reassigned to an admin**: missions and refinery orders — operational history that must stay
  readable.
- **Unlinked**: mission participation survives as *"Gelöschter Nutzer"* with no name; the
  material-claim stamp is nulled. The aUEC order clears account links and account references in
  operations and identity history. It retains the operation IDs, correction lineage and amounts.
  A job order created through a connected application loses its creating member; the client
  marker stays.
- **Kept**: the audit trail and bank booking history, including the **handle used at the time**,
  under Art. 6(1)(f). The two are not kept for the same length of time: the **bank booking history
  is permanent**, while the **audit trail is bounded at 24 months** after the recorded activity
  (REQ-AUDIT-006). So a deletion leaves the audit handle snapshot in place for at most two years;
  the booking handle and the custodian registry's handle go three years after the booking or the
  custodian's last activity, and a deleted admin's id on catalogue and patch-change acts three
  years after the act (REQ-DATA-047).
- **Registered**: the account's id, and nothing else, in the erasure register for 12 months
  (REQ-DATA-048). It refuses a still-valid token of the account, keeps the roster sync from
  re-creating it, makes the daily job delete a Keycloak user a failed delete left behind, and lets a
  restore re-apply the deletion (`docs/backup.md`, step 7). Carrying the request out also ends the
  member's sessions in the tool.

**If the requester asks for the kept records to go as well**, that is a legitimate Art. 17 request
and the privacy policy already says so. The request form carries a checkbox for it, and the queue
shows whether the member ticked it. Weigh it: the interest in an auditable ledger is real but not
automatically overriding, it weakens as the records age, and a request that names a specific booking
is easier to grant than one asking to rewrite the ledger. Decide it explicitly, record the reasoning,
and tell the requester the outcome either way — Art. 12(4) requires telling them **why** if the
answer is no, together with their right to complain and to a judicial remedy.

**What granting it does** (REQ-SEC-062): the member's name is redacted wherever a handle snapshot
survives a deletion - both audit trails (the actor handle and the subject label; a name inside a
details payload is found through the Personensuche and edited by hand), the bank booking history,
the four handle columns on the booking requests, the bank custodian registry, the job-order
contact, the two job-order handover recipients and the handing-over member, aUEC holder and
recipient labels, holder identity history, submitted accountless names and the person parameters
of the notifications other members received, where the whole value is the member's name. **No row is
removed** and no fact about what happened changes; only the name goes. That is why it can be granted
at all: deleting the rows would take a counterparty's own evidence with it. It leaves a marker event
in both trails, and it runs **before** the account is deleted — the id-matched updates only reach
rows while the foreign key the deletion nulls out still points at the account.

It matches on **every spelling the account carries** — username, display name, Discord guild
nickname and the optional RSI handle (REQ-SEC-072) — because a handover or a job-order contact was typed by hand and whoever typed it wrote
whichever name they use for the person.

> [!warning] The text-matched columns can over-match, so review the hits first
> Handover recipients, job-order contacts, unlinked accountless aUEC names and audit subject labels are
> matched on the text, case-insensitively, which means the
> anonymisation can **over-match** if two people ever used the same spelling. Run the
> [name search](#finding-every-mention-of-a-person) and look at the hits before granting. That is
> also why granting is never automatic.

**Free-text passages still need manual review.** The columns above are the ones a rule can
rewrite safely because they hold a name as a separate value.
The larger part of the schema holds the name **inside a sentence somebody wrote** — a booking
justification, a mission description, an announcement, a market remark. No
rule can rewrite those without either corrupting the sentence or missing the mention, so an admin
edits them by hand, which is what the name search is for and why this document has always required
it.

`HandleErasureCoverage` in the code classifies **every** column the name search knows about as one
of four things — rewritten by the erasure, removed with the account, structurally about somebody
else, or *your manual step*. It is gate-enforced, so the list cannot go quietly out of date, and it
is the answer to "have I finished?" when you are working through the search hits.

**Do not confuse an erasure request with leaving the organisation.** A departing member whose account
is deleted for organisational reasons gets the standard deletion; someone exercising Art. 17 is
entitled to the reasoning above.

### Art. 18 — Restriction

There is no "processing is suspended" state in the data model, so restriction is handled
organisationally: **disable the Keycloak account** (the member can no longer sign in, so no further
processing happens through the application) and record the restriction and its scope in the request
file. Do not delete anything — restriction exists precisely to preserve data while a dispute is
resolved. Lift it, and tell the data subject before lifting it, as Art. 18(3) requires.

### Art. 20 — Portability

Narrower than Art. 15: it covers only data the person **provided themselves**, processed by automated
means, on the basis of consent or contract (Art. 6(1)(a)/(b)). It does **not** cover data derived by
the organisation or retained under legitimate interest — so the audit trail, the bank ledger, the
handle snapshots and the approval records are outside it.

The export marks each section with the right it is exported under, so the portable subset is
identifiable without re-deriving it.

A section is marked portable only when two things hold: its activity rests on consent or a contract,
and the member provided its rows, themselves or through their connected application (ADR-0414).
That rules out the bank's sections, the audit trails and the erasure requests. It also rules out
the account's status (rank, join date, approval, Discord data) and the aUEC money sections, where
other members' records sit beside the member's own. The whole export is machine-readable JSON,
which satisfies "structured, commonly used and machine-readable".

### Art. 21 — Objection

Applies to the processing based on Art. 6(1)(f): the visibility of a member's data to others inside
the organisation, the audit trail, the retained booking handles, the security logging.

In the profile a member can withhold their name from the supported connected-application views,
including shared stock holders, refinery recipients, Bank counterparties and job-order assignees.
The setting applies to Exchange projections. It leaves the web roster and names typed into free text
unchanged ([REQ-XCH-044](../specs/external-exchange.md)). A wider objection is
decided case by case: assess whether compelling legitimate grounds override the interests of the data
subject, and if they do not, stop that processing. In practice the honest answer for a member who
objects to being visible to their own squadron is usually that the tool cannot serve them without it,
which makes deletion the remedy — but that conclusion has to be reached and explained, not assumed.

### Art. 77 — Complaint

Every reply that refuses or partly refuses a request must state the right to complain to a
supervisory authority. The competent authority is the one named in the privacy policy.

---

## Finding every mention of a person

A name can sit in a free-text field with no foreign key — an external mission participant, a job-order
handover recipient, a note or a booking reason. **Admin → Personensuche**
searches those surfaces for a name and lists every entry, so a rectification or erasure covers all of
them instead of the ones somebody happened to remember.

Use it for **every** Art. 16 or Art. 17 request, including from members — a member's handle can appear
in free text written by someone else, where no account link exists to follow.

Three things to know before relying on it:

- **It is case-insensitive and matches substrings**, because whoever typed the name was not copying
  it from a roster.
- **It is capped** at 25 hits per field and 300 in total, and it says so in **both** cases. A capped
  list that looked complete would make an erasure look complete when it is not. The two caps need
  different remedies: for the overall one, narrow the term and search again; for a per-field one,
  the page **names the field**, and that area has to be worked through on its own — narrowing the
  term will not reveal more of it.

  > [!warning] Corrected 2026-09-17 — it only said so for the overall cap
  > This bullet claimed the search reports every cap. It reported the 300 and not the 25, which is
  > the one that actually fires: there are 75 searched fields, so a name occurring 40 times in a
  > single field produced 25 hits, a union total far below 300, and a page that said the list was
  > complete. Fifteen occurrences dropped with nothing said, on the surface this document tells you
  > to trust for **every** Art. 16 and Art. 17 request. If you served a request before that date,
  > the hits you saw were correct; there may have been more.

- **Which fields it covers is gate-enforced**, not a list somebody maintains by hand:
  `PersonSearchCoverageTest` fails the build when a text column is neither searched nor recorded as
  deliberately out of scope. So this instruction cannot quietly go out of date the next time a notes
  field is added.

---

## What the export does not contain

Stated here so nobody has to guess whether a gap is deliberate:

- **Platform logs.** Kept at most 31 days. The application logs carry the pseudonymous account id,
  and the access logs carry the IP address. Art. 15 covers them; they are not in the self-service
  export because searching short-lived operational logs is an admin operation. On request, an admin
  compiles the entries that can be attributed to the member. Metrics (180 days) and traces
  (14 days) carry no account id and hold nothing to compile.
- **The sign-in service's data**: username, e-mail address, two-factor and passkey data, sessions
  with IP address and browser, the Discord link, the grants to applications and the event log
  (30 days). Part of it is visible in the account console; an admin compiles all of it on request.
- **E-mails at the delivery service.** Kept 28 days with content, recipient and delivery events; an
  admin compiles them on request.
- **Backups.** Not searched. They are copies of data already exported, and they expire within roughly
  six months.

The PDF and the JSON name these four in the words of the privacy policy (`pdf.export.outOfScope.*`).

---

## After the request

- Reply **within the month**, even if the answer is "nothing found".
- Say what was done, per right exercised.
- On any refusal or partial refusal: the reason, the right to complain, the right to a judicial
  remedy.
- If the request revealed that the tool cannot serve a right properly — that is a defect. File it and
  fix it, the same way this document came about.

# UEX submission from the Basetool server with stored member keys

Research note for [#4729](https://github.com/krt-profit/basetool/issues/4729), read on 2027-01-02.
It states facts and open questions; it decides nothing. UEX was not contacted, no write call was
made and no key or token was sent.

## Conclusion

- **Nothing read forbids it, and nothing read permits it explicitly.** The API is open to any
  project, and a typed report fits UEX's conditions. But UEX gave its recorded permission to
  Tallyline, a desktop client whose users keep their key on their own machine. A server that stores
  other people's keys was never put to UEX, and the public terms do not mention it.
- **The secret key is an account key, not a reporting key.** The documentation shows no scopes. With
  an app token it also reads e-mail address, Discord name, wallet and private marketplace messages,
  and it can post listings, messages and wallet entries. A leak of the key store would be a leak of
  members' UEX accounts.
- **The app token is a practical obstacle.** UEX allows one app per account, and the project owner's
  account already holds the Tallyline app. The Basetool needs another account's app, a shared token
  or a different answer from UEX.
- **Forwarding publishes the member's name.** Every UEX datarunner can read every report with its
  terminal and username at once, before approval. Withdrawal works only until consolidation.
- The web form can therefore be planned, with its release **conditional on UEX's answer** to
  questions 1 to 3 below.

## Sources

| Mark | Source |
| --- | --- |
| [D-…] | UEX API documentation, read live 2027-01-02: [index][D-index], [data_submit][D-submit], [data_info][D-info], [data_edit][D-edit], [data_remove][D-remove], [user][D-user] and the pages linked in "What the key can do" |
| [Terms] | [UEX terms][Terms], dated 2026-07-02, read live 2027-01-02 |
| [Params] | Public `GET` of [data_parameters][Params], without credentials, 2027-01-02 |
| T:*n* | Tallyline [`docs/plan/06-uex-api.md`][T] at commit `2045c4c`, line *n*, read 2027-01-02. Its `[UEX]` entries summarise UEX's e-mails of 2026-10-25 and 2026-10-31; the mails are not public, so this note relies on that summary |

**Documented** means UEX's public pages say so. **Answered** means UEX told Tallyline so by e-mail.
**Unknown** means neither does.

## App token and quota

- Documented: `data_submit`, `data_edit`, `data_remove` and `data_info` need an app token and the
  member's `secret-key` header ([D-submit], [D-edit], [D-remove], [D-info]). The token comes from an
  app created under "My Apps"; the daily quota is 172,800 requests ([D-index]).
- Answered: the quota counts per app token and is shared by all its users. There is no per-minute
  limit, and UEX raises the quota on request (T:28). An exhausted quota answers HTTP 429
  `exceeded_daily_quota` with the reset time (T:28).
- Answered: the key authorises a report, the token only identifies the client. One app per client is
  the usual pattern, but **an account can hold only one app** (T:24). Tallyline's app belongs to the
  project owner's account ([open points][O], line 132; created: T:207).
- Answered: a token is replaced by deleting and re-creating its app, which stops the old one at once;
  UEX can disable a misused token (T:24). A token shared with Tallyline would share quota and outage.
  On a server the token can stay secret, unlike in a released binary.
- Calculated: status checks at Tallyline's rhythm (every 5 minutes for an hour, then every 30;
  T:28) are 58 requests in a member's first 24 hours. The quota carries about 2,900 such members.
  Quota is no concern for one organisation.
- Answered: `api.uexcorp.uk` is the host for non-browser clients, CI runners included, because it has
  no Cloudflare challenge (T:22). Unknown: whether UEX limits many members behind one server address.

## Does the recorded permission fit a web form?

UEX's conditions of 2026-10-25 (T:232), against a form in the Basetool:

| Condition | Web form |
| --- | --- |
| Only values the player saw at that terminal | Fits if the member types them. Never forward a UEX value, a merged price or a Data Runner's correction |
| Confirmed by the player | Fits with an explicit mark and a summary before sending |
| One terminal per request | Fits; up to 500 rows per request ([D-submit]) |
| The player's own secret key | Fits literally; **that a server holds it was not part of the question** |
| User-Agent with name and version | Easy; UEX appreciates it and wants no browser imitation (T:26) |

Documented: the index invites any project, open or closed, free or paid ([D-index]). The terms ask for
accurate reports from the stated location (§6.1.1) and allow locks for repeated improper ones (§6.2.3)
([Terms]). The member bears those consequences, so a Basetool bug could get members locked.

## Screenshot duty

- Documented: a screenshot is required from new datarunners in a 90-day evaluation period, and mainly
  from users in evaluation or under restrictions; PNG or JPEG in base64, up to 10 MB ([D-submit]; 90
  days also in [Params]).
- Answered: `GET /user` has no evaluation flag (T:176). The limit applies to the decoded image, stored
  images are scaled to fit 1920×1080, and dry runs check the duty too (T:63).
- Consequence: the form needs an optional image upload, or members in evaluation cannot forward. The
  server learns of the duty only from `screenshot_required`, which comes before any row is stored
  (T:84).
- Documented: the uploader confirms the right to share the image and licenses UEX to distribute it
  (§3.7, [Terms]). A full-screen image can show balance, names or chat; Tallyline crops and redacts
  ([requirements][R], line 168).

## Duplicates, age and game version

- **Duplicates.** Documented: the same member reporting the same entry at the same terminal within 5
  minutes gets `duplicated_report` ([D-submit]). Answered: the window compares the stored
  `date_added`, so a later resend of an older observation is **not** caught (T:81). A retry after a
  timeout must check `data_info` first (T:138). The Basetool must also not forward a report that
  Tallyline already sent to UEX.
- **Rate.** Documented: 1,000 reports per member and type in 30 minutes ([D-submit]). One row is one
  report (T:80).
- **Partial success.** Answered: rows are stored one at a time up to the first error, and the error
  does not list the stored IDs (T:82–83).
- **Age.** Documented: `date_added` must lie in the past 30 days ([D-submit]). Answered: a time ahead
  of UEX's clock is refused without tolerance (T:61).
- **Order.** Answered: the last report *submitted* sets the live price, not the last one observed
  (T:61). A queue that sends old marked reports late can overwrite a fresher UEX price.
- **Version.** Documented: only the current LIVE or PTU version is accepted ([D-submit]). Answered:
  there is no grace period after a patch (T:58). Live on 2027-01-02: 5.0.0, PTU reports closed
  ([Params]). A report waiting across a patch can no longer be forwarded.

## Withdrawal and visibility

- Documented: a member can edit or remove only their own report and only until it consolidates; after
  that only UEX staff can ([D-edit], [D-remove]). Removal hides the report but UEX keeps the record
  ([D-remove]). UEX aims to process reports within 24 hours (§6.2.5, [Terms]), so the window is short
  and not guaranteed.
- Withdrawing needs the member's key. Deleting the stored key ends the Basetool's ability to withdraw
  or check status; the member then has to use UEX's website.
- Documented: every datarunner can read every report, including `username`, terminal, values, details
  and time ([D-info]). Outsiders can thus see which terminals a known Kartell member reports on.
  `details` must never carry internal text.

## What the key can do

All pages read live on 2027-01-02. Each call takes the same header; no page names a scope or a
reporting-only key.

| Area | With the member's key |
| --- | --- |
| Identity | Read e-mail address and Discord name ([user][D-user]); no app token needed |
| Private data | Read [wallet balance][D-wallet], [fleet][D-fleet], [trades][D-trades], [refinery jobs][D-jobs], [notifications][D-notif], [negotiations][D-neg] and their [messages][D-msg] |
| Write as the member | [Create listings][D-adv], [change stock][D-stock], [post negotiation messages][D-msgpost], [add wallet entries][D-walletadd] and [trades][D-tradeadd] |
| Delete | [Listings][D-listdel] (no app token documented), trades, refinery jobs, unconsolidated reports |
| Datacenter | Submit, edit and withdraw reports under the member's name |

- The wallet is a ledger of in-game money inside UEX, and the terms ban real money in the marketplace
  (§4.1.1, [Terms]). The damage is privacy, impersonation, vandalism and a possible ban, not payment
  fraud.
- Most calls also need an app token, but any UEX user can create one. The token does not protect a
  leaked key.
- A staff member's key reaches further: staff can edit and remove any report ([D-edit], [D-remove]).
- Unknown: whether a member can regenerate the key, whether that stops the old one at once, whether a
  key expires, and whether UEX shows its use. The profile page needs a sign-in and was not read.

## Storing keys for members

- Documented: the key comes from the user's profile ([D-submit]). The terms make users responsible for
  what is published under their account (§3.4) and set a minimum age of 18 (§3.8) ([Terms]). They say
  **nothing** about passing a key to a third party or about a service that holds keys.
- Answered: each player enters only their secret key into the client (T:24). That described a local
  client; Tallyline keeps the key in the operating system's keystore
  ([requirements][R], line 213).
- Consequences for the design tickets, as proposals:
  - Encrypt each key with a key kept outside the database, never return it to the browser and keep it
    out of logs, audit details, traces and exports.
  - Check a key with `GET /user` and drop e-mail address and Discord name at once; UEX called this the
    right approach (T:176).
  - Delete the key on request, on leaving the organisation and with the account. Tell the member
    before saving what the key can do.
  - Strictest option: ask for the key per send or keep it for the session only. It avoids the key
    store, but ends status polling and withdrawal without re-entry.

## Keeping UEX values and merging them

- Documented: the index permits use in any project ([D-index]). The "personal, non-commercial" clause
  (§1.4) speaks of the website; the API section (§5) has no clause on storing, merging, republishing
  or attribution ([Terms]). UEX may end API access for any reason (§5.7).
- Answered: full dumps of the price tables may not be committed to a public repository and are to be
  fetched at run time; small fixtures may (T:233). This concerned Tallyline's repository.
- Unknown: whether UEX objects to long-term storage, to a merged price shown to members, or to passing
  that price on to other approved clients. The Basetool already stores UEX prices.

## What would have to be asked of UEX

Before the web form's forwarding is built or released:

1. May a members-only web service store a member's secret key, with consent and encrypted, and send
   that member's own confirmed reports from its server?
2. Is there, or could there be, a key limited to the Datacenter, or a delegated sign-in, so that no
   full account key is stored?
3. One account holds one app, and the owner's holds Tallyline. May the Basetool get a second app, use
   one of another account, or share Tallyline's token?
4. Can a member regenerate the key, does the old one stop at once, and do keys expire?

Useful, but not blocking:

5. Are values typed into a web form without a screenshot fine outside the evaluation period, or do
   they go to manual review more often?
6. Is there any limit per source address when many members report through one server?
7. May UEX prices be stored long term, merged with own reports into one price for members, and passed
   to approved third-party clients? Is attribution wanted?
8. Could reports sent by a community tool hide the username from other datarunners?

[D-index]: https://uexcorp.space/api/documentation
[D-submit]: https://uexcorp.space/api/documentation/id/post_data_submit/
[D-info]: https://uexcorp.space/api/documentation/id/get_data_info/
[D-edit]: https://uexcorp.space/api/documentation/id/post_data_edit/
[D-remove]: https://uexcorp.space/api/documentation/id/delete_data_remove/
[D-user]: https://uexcorp.space/api/documentation/id/get_user/
[D-wallet]: https://uexcorp.space/api/documentation/id/get_wallet_balance/
[D-fleet]: https://uexcorp.space/api/documentation/id/get_fleet/
[D-trades]: https://uexcorp.space/api/documentation/id/get_user_trades/
[D-jobs]: https://uexcorp.space/api/documentation/id/get_user_refineries_jobs/
[D-notif]: https://uexcorp.space/api/documentation/id/get_user_notifications/
[D-neg]: https://uexcorp.space/api/documentation/id/get_marketplace_negotiations/
[D-msg]: https://uexcorp.space/api/documentation/id/get_marketplace_negotiations_messages/
[D-adv]: https://uexcorp.space/api/documentation/id/post_marketplace_advertise/
[D-stock]: https://uexcorp.space/api/documentation/id/post_marketplace_listings_stock/
[D-msgpost]: https://uexcorp.space/api/documentation/id/post_marketplace_negotiations_messages/
[D-walletadd]: https://uexcorp.space/api/documentation/id/post_wallet_add/
[D-tradeadd]: https://uexcorp.space/api/documentation/id/post_user_trades_add/
[D-listdel]: https://uexcorp.space/api/documentation/id/delete_marketplace_listings/
[Terms]: https://uexcorp.space/about/terms
[Params]: https://api.uexcorp.uk/2.0/data_parameters/
[T]: https://github.com/tallyline-sc/tallyline/blob/2045c4ca64012b6e35cf60fe7e0cc0c4ce498e3d/docs/plan/06-uex-api.md
[O]: https://github.com/tallyline-sc/tallyline/blob/2045c4ca64012b6e35cf60fe7e0cc0c4ce498e3d/docs/adr/0000-open-points.md
[R]: https://github.com/tallyline-sc/tallyline/blob/2045c4ca64012b6e35cf60fe7e0cc0c4ce498e3d/docs/plan/01-requirements.md

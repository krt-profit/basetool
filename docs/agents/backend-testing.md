# Backend test fixtures, Spring test contexts and statement bounds

Read this before writing a backend unit test that wires real collaborators, a `@SpringBootTest`
or a statement bound.

## One shared database — assert on the fixture's own rows

Every `@SpringBootTest` class of a fork runs against one PostgreSQL, many classes commit rows they
never remove, and Gradle runs previously failed classes first, so no class order is fixed.

- Narrow a squadron-wide read to the fixture's rows (its location, a name tag, its client) or
  narrow the assertion to them; never assert a whole-table count or a schema cap such as
  `maxItems` on a list other tests also fill.
- Run the job-order fingerprint worker through `JobOrderFingerprintRuns.drain`, never one
  `recomputeMarked()`, which takes only the oldest batch of marks.
- Before a job-order feed page is read after HTTP writes, call
  `ExchangeJobOrderWorld.awaitEarlierWriters`: the feed withholds an entry while an earlier
  transaction still runs (REQ-XCH-013), and a request's notification is written asynchronously in a
  transaction of its own.
- Compare two runs' reports without the values that are each run's own clock.
- Reproduce an order dependency locally with a throwaway `junit-platform.properties` naming a
  `ClassOrderer` that runs the suspect classes last, and `maxParallelForks = 1`.

## Test fixtures — wire a real collaborator through the constructor, never by reflection

When a unit test needs a **real** collaborator inside the service under test — the usual case here:
a service was split (`#921`, `#922`, `#14`) and the fixture wants the real sub-service rather than a
mock that would only assert delegation — build the service with `new X(...)` in `@BeforeEach`.

**Do not** create it with `@InjectMocks` and then patch the field with
`ReflectionTestUtils.setField` or `Field.set`. Mockito does not inject one `@InjectMocks` target into
another, which is why that pattern existed; but the target fields are `private final` (Lombok
`@RequiredArgsConstructor`), and reflective mutation of a final field is exactly what **JEP 500**
(JDK 26, "Prepare to Make Final Mean Final") warns about under
`--illegal-final-field-mutation=warn` and a later release will refuse outright. Thirty-one such call
sites across sixteen files were converted for that reason; do not reintroduce one.

Mechanics:

- `@Mock` and `@InjectMocks` fields are all initialised **before** `@BeforeEach`, so an
  `@InjectMocks` sub-service can be passed straight into the explicit constructor call. Build the
  graph bottom-up when a sub-service itself needs one.
- Argument order is the `@RequiredArgsConstructor` **field-declaration order** of the service.
- Where `@InjectMocks` was passing `null` for a dependency the fixture never reaches, pass `null`
  explicitly instead of inventing a mock: same wiring as before, now visible, and no risk of a mock
  changing a null-guarded path.
- A constructor change now breaks the fixture at **compile time** rather than leaving a silent
  `null` — that is the point, not a regression.

A Mockito `@Spy` field is not `final` either: Mockito replaces the field's value with the spy, which
is the same reflective write.

**Nothing enforces this yet.** JDK 27 has `--illegal-final-field-mutation=deny`, but Spring Security
Test writes a final field of `SecurityContextHolderFilter` through `ReflectionTestUtils`
(`WebTestUtils.setSecurityContextRepository`) on every MockMvc request with `jwt()` or `user()`, so
`deny` fails about 1 500 tests in code we do not own. Arm it on the `Test` tasks once Spring Security
Test no longer does that.

## Spring test contexts — reuse one, do not open one (REQ-OPS-041)

Every distinct `@MockitoBean` set, mock field name or inlined property boots another full
application context, and `TestContextBudgetTest` fails the build above the budget (36) with the full
grouping. Before declaring a mock or property on a `@SpringBootTest`:

- Use a plain `@SpringBootTest` when the test does not need a mock. `jwt()` and `@WithMockUser`
  never call the `JwtDecoder`, so do not mock it.
- Use `@LeafServiceMockTest` when the test mocks a leaf service in its set, and `@Autowired` the
  mock. A bean joins that set only when no security bean reaches it — `LeafServiceMockSecurityTest`
  enforces it; a test that must mock a security bean keeps its own context.
- Mock a bean under the field name the other classes already use; the field name is part of the key.

## Statement bounds — count on the calling thread (REQ-DATA-003)

A test that bounds the SQL statements of a read or a write measures them with
`support.StatementCounter`: `preparedBy(work)` returns the count, `measured(work)` returns the work's
result beside it. Do not read `SessionFactory.getStatistics().getPrepareStatementCount()` for this.
That statistic sums every thread of the shared test context, so an async listener or a scheduled job
can add statements to the measured window. The counter sees only the calling thread, and a MockMvc
request runs on it.

- Assert the count is positive wherever a `0 == 0` pass would hide a broken measurement.
- Hibernate's other statistics (entity loads and inserts, query executions, transactions) have no
  thread-scoped counterpart here and stay on the global statistic.

## Committed rows — remove what a test commits

A row a test commits outside a test transaction stays in the shared database (see "One shared
database" above) for every class after it. A fixture written through a `TransactionTemplate`, an
HTTP call or a race between two transactions removes its rows again; a test that must commit (a
race, a lock order, an after-commit effect) stays non-`@Transactional`.

- Register `support.CommittedRows` as an instance field with `@RegisterExtension` and record each
  root row the fixture commits: its org units, member accounts, materials, game items, the city of
  each location it places, and any bank account, holder or booked transaction, recipe or purchasing
  partner that hangs off none of these. After each test it deletes them, and every row that references one through a
  foreign key whose delete rule is not `SET NULL` or `SET DEFAULT`, children before parents and in
  one transaction: the orders of a recorded unit, the stock of a recorded account, the recipe of a
  recorded game item.
- Record only rows the test created, and never point a shared row (the Profit area, a seeded unit,
  material or account) at a recorded one: the removal would take the shared row with it.
- A removal that fails fails the test. A cycle of referring rows deeper than the removal follows, or
  a trigger that refuses a delete, needs the fixture's own clean-up instead.

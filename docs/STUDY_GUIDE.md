# BoxManager — Study guide

This guide explains the whole project in simple terms so that **every team member can answer questions
about any part of it** in the live demo. Read sections 1–4 first; they cover 80 % of the likely questions.

**Contents**

1. [The big picture](#1-the-big-picture)
2. [One request from click to database](#2-one-request-from-click-to-database)
3. [The business rules](#3-the-business-rules)
4. [Locking: the last spot](#4-locking-the-last-spot)
5. [Errors and exceptions](#5-errors-and-exceptions)
6. [Login and roles](#6-login-and-roles)
7. [The web pages](#7-the-web-pages)
8. [Every class, package by package](#8-every-class-package-by-package)
9. [Testing](#9-testing)
10. [Course topics → where they are in the code](#10-course-topics--where-they-are-in-the-code)
11. [Things outside the syllabus and how to justify them](#11-things-outside-the-syllabus-and-how-to-justify-them)
12. [Likely questions and short answers](#12-likely-questions-and-short-answers)

---

## 1. The big picture

BoxManager runs a gym that offers **HYROX** classes (a fitness race: 8 × 1 km runs, each followed by a
workout "station") and **strength** classes. Five kinds of staff use it: receptionist, HYROX coach,
strength coach, finance, and system administrator.

The code is split into **layers**. Each layer only talks to the one below it:

```
 Browser (HTML pages)          Postman / Swagger (JSON)
        │                              │
 controller.web                 controller            "Front desk": read the input, call ONE service
        └───────────────┬──────────────┘              method, show the result. No rules here.
                     service                          "The brain": every business rule and every
                        │                             role check. Testable without a server.
                    repository                        "The filing cabinet": save and find objects.
                        │
                    H2 database                       In memory: fresh sample data at every start.
```

Why layers? The guide asks for it, and it means the **rules are written once** (in the services) and
used by both the web pages and the REST API. It also means the rules can be **unit tested with Mockito**:
the tests replace the repositories with fakes, so no database or server is needed.

Main technologies: Java 21, Maven, Spring Boot 3 (Web, Data JPA, Validation), H2, Thymeleaf for the
pages, JUnit 5 + Mockito + AssertJ for the tests, JaCoCo for coverage, Swagger for the API.

---

## 2. One request from click to database

Example: the receptionist books Pablo into tomorrow's full HYROX class.

1. **Browser** → the session page has a form; clicking "Add to waitlist" sends
   `POST /sessions/7/book` with `memberId=4`.
2. **Security** checks the user is logged in and that a receptionist may open `/sessions/**`
   (`SecurityConfig` + `WebPage`).
3. **Controller** `SessionWebController.book(...)` receives the form as a `BookingRequest` record,
   `@Valid` checks `memberId` is not empty, and it calls
   `bookingService.bookClass(actorId, memberId, sessionId)`. `actorId` is the logged-in user's id.
4. **Service** `BookingService.bookClass`:
   - `AccessControl.require(actorId, RECEPTIONIST)` → otherwise `UnauthorizedActionException` (403);
   - loads the member and the session through the **repositories**;
   - checks the rules: plan not frozen, credits left, no overdue invoice;
   - the class is full → creates a `Booking` with status `WAITLISTED` and position 2.
5. **Repository** `BookingRepository.save(...)` → JPA writes a row in the `bookings` table.
6. **Back in the controller**: it puts a message in a *flash attribute* ("Session is full: Pablo was added
   to the waitlist (position 2)") and redirects to the session page, which shows an amber alert.

If a rule is broken (e.g. Sofia has an overdue invoice), the service **throws** `OverdueBalanceException`.
The controller does not catch it: `WebExceptionHandler` turns it into a red alert on the same page (for
the API, `GlobalExceptionHandler` turns it into JSON with status 422).

---

## 3. The business rules

All of them are in the **service** package. The test class next to each rule proves it.

| # | Rule | Where | Proved by |
|---|---|---|---|
| 1 | **Schedule conflicts.** A new session is rejected if its coach or its room already has a session that overlaps in time, or if the coach's specialty is not the class type | `ScheduleService.createSession`, `ClassSession.overlapsWith`, `Coach.canTeach` | `ScheduleServiceTest`, `ClassSessionTest` |
| 2 | **Booking.** The member needs a plan that is not frozen, credits left and no overdue invoice. If the class is full → `WAITLISTED` (max 5 waiting, then `SessionFullException`). The last spot is safe under concurrency (section 4) | `BookingService.bookClass` | `BookingServiceTest`, `ConcurrentBookingIntegrationTest` |
| 3 | **Cancellation.** Less than 12 h before the start (or a no-show): the credit stays used and a €5 late-cancel invoice is created. Otherwise the credit is given back. Then the **first waitlisted member who can book** is promoted and notified; members who cannot book (no credits, overdue invoice) are skipped | `BookingService.cancelBooking`, `promoteFirstEligible` | `BookingServiceTest` |
| 4 | **Reminders.** 24 h before each class every booked member gets one reminder, never twice. Runs every 15 minutes, and from the "Send reminders now" button | `ReminderService` | `SupportServicesTest`, `AuditNotificationUserPagesIntegrationTest` |
| 5 | **Prorated upgrade.** Charge = new monthly price × days left ÷ days in month, rounded HALF_UP to 2 decimals. €90, 15 of 30 days left → €45.00 | `MembershipPlan.proratedPrice`, `Membership.previewUpgradeCharge` | `MembershipPlanTest`, `MembershipServiceTest` |
| 6 | **Coach pay.** Only sessions that are COMPLETED **and** whose attendance was confirmed are paid; others are listed with the reason. Per class: a flat fee; per attendee: fee × attendees (€3 × 12 = €36.00). The rate must be positive | `CoachPayService`, `PerClassRule`, `PerAttendeeRule` | `CoachPayServiceTest` |
| 7 | **Access by role.** E.g. a strength coach cannot write HYROX records and vice versa; a receptionist cannot read performance records or change pay rules; only the admin changes roles (and not their own) | `AccessControl` + every service | tests named `…_byX_throwsUnauthorized` |

Other rules worth knowing:

- **Invoices**: code `INV-00001`, due 14 days after issue. *Outstanding* = amount − payments. *Overdue* =
  something is still outstanding after the due date. A payment cannot be more than what is outstanding.
- **Audit log**: every new invoice, payment, plan upgrade, applied pay rule and role change is written
  as an `AuditEntry` (who, what, before, after, when).
- **Confirm attendance**: members still marked BOOKED become NO_SHOW (and are charged), and the session
  becomes COMPLETED — only then does it count for coach pay.

---

## 4. Locking: the last spot

**The problem.** A class has 1 spot left. Two receptionists click "Book" for two different members at the
same moment. Without protection, both read "1 spot left", both book, and the class ends up over capacity.

**The solution: optimistic locking with `@Version`** (one of the two options the guide gives).

- `ClassSession` has a field `@Version private Long version;` and keeps `bookedCount` on the same row.
- Every time a session row is updated, JPA adds `WHERE version = <the version I read>` to the SQL and
  increases the version by 1.
- The first booking succeeds: version 3 → 4. The second one still has version 3, so its update changes
  **0 rows**, and JPA throws `OptimisticLockingFailureException`. Nothing of the second attempt is saved
  (its transaction is rolled back).

**What `BookingService.bookClass` does with that error:**

```
try   attempt 1 (in its own transaction)
catch conflict → try attempt 2 (new transaction, reads the fresh data: the class is now full)
                 catch conflict again → attempt 3 that only puts the member on the waitlist
```

Each attempt runs in its own transaction through `TransactionTemplate` (the programmatic form of
`@Transactional`), because a failed transaction cannot be reused for the retry.

**Why "optimistic"?** We assume conflicts are rare, so we do not block anybody while they read; we only
detect the conflict when writing. (A "pessimistic" lock would block the row for everyone while one person
books.)

**Proof:** `ConcurrentBookingIntegrationTest` starts two threads that book the last spot at exactly the
same time (a `CountDownLatch` releases them together), repeats it several rounds, and checks that exactly
one booking is `BOOKED`, the other is `WAITLISTED`, and `bookedCount` is 1.

---

## 5. Errors and exceptions

- **One base class**: `BoxManagerException extends RuntimeException`, and it carries the HTTP status.
- **Subclasses** for each broken rule: `MemberNotFoundException` (404), `SessionConflictException` (409),
  `SessionFullException` (409), `QuotaExceededException` (422), `OverdueBalanceException` (422),
  `SessionNotEligibleException` (422), `UnauthorizedActionException` (403), `InvalidPaymentRuleException`
  (400), `InvalidRequestException` (400), and the other "not found" ones (404).
- **The services throw them**; they never return `null` or magic values like -1.
- **Two central handlers**, so no controller has try-catch blocks:
  - `GlobalExceptionHandler` (REST API): always answers JSON `{timestamp, status, error, message, path}`;
    for `@Valid` errors it adds `fieldErrors` saying which field failed.
  - `WebExceptionHandler` (pages): 403 page, 404 page, or back to the same page with a red alert and the
    typed values kept.
- **Validation** with Bean Validation on the DTOs (`@NotNull`, `@NotBlank`, `@Email`, `@Positive`,
  `@Size`, `@PastOrPresent`…).
- **Never a stack trace for the user**: errors are logged with SLF4J `log.error`; no `printStackTrace()`,
  no empty `catch`.
- Where a model class throws Java's own `IllegalArgumentException` (e.g. a payment larger than the
  outstanding amount), the service catches it and throws `InvalidRequestException`, so the user gets a
  clean 400 message.

---

## 6. Login and roles

- **Roles** are an enum: `CLIENT, RECEPTIONIST, HYROX_COACH, STRENGTH_COACH, FINANCE, SYS_ADMIN`. A person's role
  is decided by their **class** (`Member`, `Coach`, `Receptionist`, `FinanceOfficer`, `Admin`), not by a field.
- **The real permission check is in the services**: each service method starts with
  `access.require(actorId, Role.X, …)`. `AccessControl` loads the user from the database and throws
  `UnauthorizedActionException` if the role is not in the list. This is what the guide asks for
  (rules in the service layer), and it protects the web pages and the API equally.
- **The login** uses **Spring Security** (outside the syllabus, see section 11):
  - web pages: a login form; after login, the user's id and role are kept in the session;
  - REST API: HTTP Basic (username + password on each call). The `X-User-Id` header (an id without a
    password) is switched off by default, because with public sign-up anybody could send the admin's id;
  - passwords are stored only as **BCrypt hashes** (a one-way scramble with a random salt).
- `ActingUserArgumentResolver` gives each controller the id of the acting user (from the login, or from
  the `X-User-Id` header only when `boxmanager.api.allow-user-id-header=true`), so controllers never read the
  session or the header themselves.
- `WebPage` (enum) is one table "page → roles allowed". It drives both the URL rules (a forbidden URL
  shows the 403 page) and the menu (a role only sees its links).
- CSRF protection: every form contains a hidden token, so another website cannot submit forms as you.

---

## 7. The web pages

- **Thymeleaf** templates in `src/main/resources/templates`: HTML with `th:` attributes that Spring fills
  in on the server. One shared layout (`fragments/layout.html`) gives every page the header, the menu
  for the role, the alerts and the footer.
- **Forms** are bound to the same DTO records the REST API uses (`@Valid @ModelAttribute("form")`).
  Field errors appear under each input.
- **After a successful action** the controller redirects and shows a green message (*flash attribute*:
  a message that survives exactly one redirect). Amber = done but note this (e.g. waitlisted); red = a
  rule blocked it.
- **Pages per role**: Dashboard (all); Members, memberships, schedule, session detail (receptionist);
  attendance and performance (coaches); billing and coach pay (finance); audit (finance, admin);
  notifications (receptionist, admin); users (admin).

---

## 8. Every class, package by package

### `model` — the domain objects (JPA entities)

| Class | In simple words |
|---|---|
| `Person` (abstract) | First name, last name, email, phone, `getFullName()`. `@MappedSuperclass`: not a table itself; its fields become columns of `members` and `coaches`. `toString()` → "Laura Gomez &lt;email&gt;" |
| `Member` | A gym member. Gets a code `MEM-0001` when registered, has a `Membership` and a balance. `equals()` compares member codes |
| `Coach` | Has a `Specialty`; `canTeach(type)` is true only for their own specialty |
| `Specialty` (enum) | `HYROX`, `STRENGTH` |
| `MembershipPlan` (abstract) | Name and monthly price. `proratedPrice(daysLeft, daysInMonth)` (rule 5). Abstract `hasQuotaLeft(classesUsed)`. All plans share one table (`SINGLE_TABLE`, column `plan_type`) |
| `MonthlyUnlimited` / `ClassPack` / `DropIn` | The three plans: always quota / up to N credits / 1 class. Each overrides `hasQuotaLeft` differently → **polymorphism** |
| `Membership` | A member's subscription: plan, start/end date, classes used, frozen. `consumeCredit()`, `refundCredit()`, `upgrade(newPlan)` returns the prorated charge, `freeze()`/`unfreeze()` |
| `ClassSession` | A class on the schedule: type, coach, room, start, duration, capacity, booked count, status, attendance confirmed, **`@Version`**. `isFull()`, `overlapsWith(other)`, `reserveSpot()`, `confirmAttendance(n)` |
| `SessionStatus` (enum) | `SCHEDULED`, `COMPLETED`, `CANCELLED` |
| `Booking` | A member's place in a session, with status and waitlist position. Created only through `Booking.confirmed(...)` or `Booking.waitlisted(...)` (static factory methods). Status changes check the current status first |
| `BookingStatus` (enum) | `BOOKED`, `WAITLISTED`, `ATTENDED`, `CANCELLED`, `NO_SHOW` |
| `PerformanceRecord` (abstract) | Member, coach, date. Abstract `getSpecialty()` and `summary()`. `JOINED` inheritance: one table per subclass, joined by id |
| `HyroxRecord` | 8 run splits + 8 station times in seconds; `totalTime()` |
| `StrengthRecord` | Lift, weight, reps; `estimateOneRepMax()` = weight × (1 + reps ÷ 30) (Epley formula) |
| `Invoice` | Code, member, amount, issue and due date, payments. `outstanding()`, `isOverdue(today)`, `recordPayment(amount, date)`. `equals()` compares codes |
| `Payment` | Amount and date. Its constructor is package-private: only `Invoice.recordPayment` can create one |
| `CoachPayRule` (interface) | **Strategy pattern**: `calculate(session)` returns the pay for one session |
| `PerClassRule` / `PerAttendeeRule` | The two strategies (records). Their constructor rejects a rate ≤ 0 with `InvalidPaymentRuleException` |
| `PayRuleType` (enum) | `PER_CLASS`, `PER_ATTENDEE`; `toRule(rate)` builds the matching strategy |
| `Budget` | Money the gym plans to spend in a period. Separate from invoices and payments (the brief says they are different concepts) |
| `Person` (abstract) | Everybody: name, email, phone, login (username + BCrypt hash). One table for all subclasses (`SINGLE_TABLE`). Abstract `getRole()`; the `can...` methods (`canBookFor`, `canManage`, `canManageBilling`, `canEditUsers`, `canDelete`, `canSeeAllClients`, `canViewMember`) say "no" or "yes" by default and each subclass overrides the ones its role changes: **overriding + dynamic binding** |
| `Member` / `Coach` / `Receptionist` / `FinanceOfficer` / `Admin` | The five kinds of person. `Member` is the client: member code, balance, membership, reminder choice; `canBookFor` and `canViewMember` are true only for themself |
| `PasswordResetToken` | A one-time, one-hour link to choose a new password (the token is a secret: `toString()` never shows it) |
| `Role` (enum) | The six roles |
| `AuditEntry` | Who changed what, old and new value, when |
| `NotificationLog` | A notification that was "sent": recipient, channel, message, time |

### `repository` — saving and finding

Interfaces that extend `JpaRepository<Entity, Long>`. Spring writes the code: `save`, `findById`,
`findAll`, plus queries **derived from the method name**, e.g.
`findByMemberOrderByIssueDateDesc(member)` → "invoices of this member, newest first".
One repository per entity: `Person` (all staff and clients), `PasswordResetToken`, `AuditEntry`, `Booking`, `Budget`, `ClassSession`, `Coach`,
`Invoice`, `Member`, `MembershipPlan`, `NotificationLog`, `Payment`, `PerformanceRecord`.
`ClassSessionRepository.findConflictCandidates` is the one written query (JPQL): sessions of the same
coach **or** room around a time, used by rule 1.

### `service` — the rules

| Class | In simple words |
|---|---|
| `AccessControl` | `require(actorId, roles…)`, `requireStaff`, `requireCanView(actor, member)`: load the user and throw 403 if not allowed. Used by every service |
| `MemberService` | Register at the desk, **client sign-up** (password rules, unique email, welcome e-mail), search, get, a client edits their own details and changes their password |
| `MembershipService` | Sell a plan (invoices the first month), preview and do an upgrade (rule 5, audited), freeze/unfreeze |
| `ScheduleService` | Create a session (rule 1), cancel a session (credits back + notifications), list sessions and coaches |
| `BookingService` | Book (rule 2 + locking), cancel (rule 3), mark attended / no-show, confirm attendance |
| `CancellationResult` | What a cancellation did: the booking, the late-fee invoice (optional), the promoted booking (optional) |
| `InvoiceService` | Create invoices (used by other services), record payments (audited), list with filters, overdue check, outstanding total |
| `InvoiceFilter` (enum) | `ALL`, `OPEN`, `OVERDUE`, `PAID` |
| `CoachPayService` | Rule 6: pay for one session or for a coach over a date range; audited |
| `CoachPayLine` / `CoachPayReport` | One row of the pay report / the whole report with the total |
| `PerformanceService` | Rule 7 for records: HYROX coach writes HYROX, strength coach writes strength, receptionist cannot read |
| `ReminderService` | Rule 4: `@Scheduled` job + manual trigger; class reminders (unless switched off), plan-ending and overdue-invoice e-mails; never sends the same one twice |
| `NotificationSender` (interface) | `send(member, channel, message)`, and a version with an attachment |
| `ConsoleNotificationSender` | The implementation: logs the message, saves a `NotificationLog` row (shown in "My e-mails") and gives the e-mail to `EmailOutbox`. A password-reset link is never logged |
| `EmailOutbox` | Writes each e-mail as a text file in `data/outbox/` (file writing, from the syllabus) |
| `CalendarFile` | Builds the iCalendar (`.ics`) text of a booking by hand, so a client can add the class to their calendar |
| `WaitlistService` | Moves waitlisted people into free spots (first in line first, skipping those who cannot book) |
| `ScheduleGeneratorService` | Fills the next weeks from a weekly template; never duplicates, respects coach and room rules |
| `PasswordResetService` | "Forgot password": one-time link by e-mail, same answer for any e-mail |
| `DataExportService` | Writes the readable JSON copy of all the data (never passwords) |
| `NotificationService` | Lists the sent notifications |
| `AuditService` | Writes and lists audit entries |
| `DashboardService` / `DashboardSummary` | Members, today's sessions, active waitlists, outstanding total |
| `UserService` | Admin: list users, edit details, give a staff member another role, delete a client or a staff member (never an administrator, never a coach with history, never someone who owes money), audited |

### `exception`

`BoxManagerException` (base) and its subclasses (section 5), plus `GlobalExceptionHandler` for the API.

### `dto` — data sent in and out

Java **records** (small immutable classes: fields, constructor, getters, `equals`, `toString` written by
Java). `…Request` records arrive from forms/JSON and carry the validation annotations; `…Response` records
are what the API returns, each with a `from(entity)` method that copies the fields. Using DTOs means the
API never exposes entities directly (e.g. the password hash is never sent: `UserResponse` has no such field).
`ErrorResponse` is the error format.

### `controller` — REST API (`/api/**`)

One controller per area: `MemberController`, `MembershipController`, `SessionController`,
`BookingController`, `PerformanceController`, `InvoiceController`, `CoachPayController`,
`AuditController`, `NotificationController`, `DashboardController`, `UserController`. Each method: take
the acting user (`@ActingUser Long actorId`), take the request DTO (`@Valid @RequestBody`), call one
service method, return a response DTO.

### `controller.web` — web pages

| Class | In simple words |
|---|---|
| `LoginController` | Login page, `/` → dashboard, the 403 page |
| `DashboardWebController` | Dashboard |
| `MemberWebController` | Member list with search, register form, member detail |
| `MembershipWebController` | Sell, upgrade (shows the charge first, then confirm), freeze/unfreeze |
| `ScheduleWebController` / `ScheduleDay` | Weekly schedule (7 columns), create and cancel sessions |
| `SessionWebController` | Session detail: capacity bar, roster, waitlist, book/cancel, attendance |
| `PerformanceWebController` | Records of a member; HYROX form (HYROX coach only) and strength form (strength coach only) |
| `BillingWebController` | Invoice list with filters, invoice detail, record a payment |
| `CoachPayWebController` | Choose rule, rate, coach, dates → table of sessions and total |
| `AuditWebController` | Audit log, newest first, filter by action |
| `NotificationWebController` | Sent notifications, filter by type, "Send reminders now" |
| `UserWebController` | Users and their roles; change a role |
| `WebExceptionHandler` | Errors on pages (section 5) |
| `WebPage` (enum) | Page → roles table for the security rules and the menu |
| `Navigation` | Used by the layout to build the menu for the current role |
| `WebModelAdvice` | Adds the current URL to every page (highlights the active menu item) |
| `WebForms`, `WebFormat`, `DurationFormat` | Small helpers: keep a form's values, format euros/dates for messages, show seconds as m:ss |

### `config`

| Class | In simple words |
|---|---|
| `SecurityConfig` | Two security setups: `/api/**` (HTTP Basic or `X-User-Id`, no session) and the web pages (login form, session, CSRF, URL rules from `WebPage`, 403 page) |
| `BoxManagerUserDetails` / `BoxManagerUserDetailsService` | How Spring Security loads a user from `PersonRepository` for login (the username may be an e-mail, any letter case) |
| `ActingUser` / `ActingUserArgumentResolver` / `WebConfig` | The `@ActingUser` parameter: the logged-in user's id, or the `X-User-Id` header |
| `AppConfig` | Shared beans: the `Clock` (services ask it for "now", so tests can freeze time) and the BCrypt `PasswordEncoder`; turns on `@Scheduled` |
| `DataLoader` | Creates the sample data at startup (users, coaches, plans, members, sessions, bookings, invoices, records, budget) |
| `OpenApiConfig` | Swagger UI setup |

---

## 9. Testing

- **436 tests**, all green with `mvn clean verify`.
- **131 unit tests** (the guide asks for at least 25): 71 on the services with **Mockito** (the repositories
  are mocks, so no database), 60 on the model classes. Names say what they prove, e.g.
  `bookClass_waitlistsMemberWhenSessionFull`, and each one follows **Arrange – Act – Assert**; errors are
  checked with `assertThrows`.
- Every key area has a normal case and an error/edge case: money (proration, invoices, outstanding),
  both pay rules and ineligible sessions, schedule conflicts, booking/waitlist/promotion, late cancel,
  role checks, validation.
- **Integration and web tests** (bonus in the guide; about 190): `@SpringBootTest` page tests with the real
  sample data, `@WebMvcTest` tests of the web layer with mocked services (login, one page per role, a
  receptionist gets 403 on coach pay), and the concurrent booking test.
- **JaCoCo**: line coverage of the `service` package is above 90 %; the build fails below 70 %.
  Report: `target/site/jacoco/index.html`.

---

## 10. Course topics → where they are in the code

| Course topic | Where to point in the demo |
|---|---|
| Classes, objects, constructors, `this` | Every model class; constructors validate their input, e.g. `Invoice` rejects a non-positive amount |
| Constructor overloading | Every entity has a `protected` no-argument constructor (required by JPA) and a `public` one with the fields |
| `static` vs instance | `Member.formatMemberCode(...)`, constants like `HyroxRecord.RUN_COUNT`, factory methods `Booking.confirmed(...)` |
| Packages and visibility | `private` fields everywhere; `Payment`'s constructor is package-private (only `Invoice` creates payments); `protected` JPA constructors |
| Encapsulation | No public fields; state changes only through methods that check rules (`reserveSpot`, `recordPayment`, `markAttended`); `getPayments()` returns an unmodifiable list |
| Composition / relationships and cardinality | `Member` 1–1 `Membership`; `Membership` *–1 `MembershipPlan`; `ClassSession` *–1 `Coach`; `Booking` links `Member` and `ClassSession` (many-to-many through a class); `Invoice` 1–* `Payment` |
| Immutable classes | The DTO records; `PerClassRule` / `PerAttendeeRule` |
| Wrapper classes, autoboxing | `Integer waitlistPosition` (can be null when not waitlisted), `List<Long>` HYROX times |
| `BigDecimal` | All money; `setScale(2, RoundingMode.HALF_UP)` in proration, pay rules and formatting |
| Inheritance, `super`, constructor chaining | `Member` and `Coach` call `super(...)` (`Person`); plans and records likewise; `toString()` uses `super.toString()` |
| Overriding | `hasQuotaLeft` in each plan, `summary()` in each record, `toString()`/`equals()` |
| `Object`, `toString()`, `equals()` | `toString()` in the main model classes; `equals()`/`hashCode()` in `Invoice` (code) and `Member` (member code) — tests in `ToStringAndEqualsTest` |
| Dynamic binding | `plan.hasQuotaLeft(...)`, `rule.calculate(session)`, `record.summary()`: the method of the real object runs |
| Casting, `instanceof` | The `equals()` methods; `PerformanceRecordResponse.from` checks whether a record is HYROX or strength |
| `ArrayList`, `List`, `Map`, `Optional` | Invoice payments, coach pay lines; `Optional` for "maybe" results (late-fee invoice, promoted booking); `Map` of field errors in `ErrorResponse` |
| Abstract classes and interfaces | `Person`, `MembershipPlan`, `PerformanceRecord`; `CoachPayRule`, `NotificationSender` |
| Enums | `Role`, `Specialty`, `SessionStatus`, `BookingStatus`, `PayRuleType`, `InvoiceFilter`, `WebPage` |
| Arrays | `Role... allowed` (varargs is an array) in `AccessControl.require`; `new Long[8]` for the empty HYROX form |
| Exceptions: throw, define your own, try-catch, `finally` | `exception` package; services catch `IllegalArgumentException` and rethrow `InvalidRequestException`; `finally` closes the thread pool in `ConcurrentBookingIntegrationTest` |
| Unit tests, TDD/BDD with Maven | `src/test/java`, `mvn test`, descriptive names, Arrange-Act-Assert |
| Standalone JAR | `mvn clean package` → `java -jar target/boxmanager-1.0.0.jar` |
| GUI with Spring Boot | The Thymeleaf web pages |
| Streams | Filtering and mapping lists in services and controllers, e.g. `invoices.stream().filter(...).toList()` |

**Not used:** reading and writing text files (the data lives in the database), 2D arrays and console
input — the project did not need them.

---

## 11. Things outside the syllabus and how to justify them

The course rule is to use only what was taught or what the project guide recommends, and to declare
anything else. These are the exceptions we kept, and why:

| What | Why we used it | What to say if asked |
|---|---|---|
| **Spring Security** (login, BCrypt, CSRF) | The guide asks for 3+ roles with different permissions; a real login is the honest way to know who the user is | "It only handles the login. The permission rules are our own code in the service layer (`AccessControl`), which is what the guide asks for." |
| **Bootstrap** (CSS) | Layout and styling of the pages | "Only styling; no logic." |
| **A little JavaScript** | Confirmation dialogs before destructive actions, live previews of the HYROX total and the 1RM | "Display only. The values that are saved are calculated in Java on the server (`HyroxRecord.totalTime`, `StrengthRecord.estimateOneRepMax`)." |
| **`@Scheduled`** | Rule 4 needs reminders to go out automatically | "Spring calls `ReminderService.scheduledReminders()` every 15 minutes; the button calls the same logic." |
| **Threads in one test** | To prove the locking works when two bookings really happen at the same time | "It is a bonus integration test; the locking itself is `@Version`, which the guide recommends." |
| **Records, `switch` with `->`, `instanceof` with a variable** | Shorter modern Java 21 syntax | "A record is an immutable class written in one line. `instanceof Hyrox h` is `instanceof` + cast in one step." |
| **`@ActingUser` annotation and resolver** | Avoid repeating "who is the user?" in about 70 controller methods | "It reads the logged-in user's id and passes it to the controller method." |
| **Jackson `ObjectMapper`** (JSON copy) | Writes `data/boxmanager-export.json` | "It comes with Spring Web, which the guide allows. The copy is only for reading; the real storage is the H2 file." |
| **H2 as a file** (`jdbc:h2:file:`) | Data must survive a restart for a real gym | "Same H2 the guide recommends; only the URL changes from memory to a file." |
| **iCalendar `.ics` text** | A client adds classes to their own calendar | "It is plain text written with a `StringBuilder`; no library." |
| **A demo payment and no mail server** | A real payment provider or SMTP library is outside the syllabus | "Payments are recorded like real ones but nobody is charged; e-mails are text files in `data/outbox/`." |

---

## 12. Likely questions and short answers

**Where are the business rules?** In the `service` package, never in controllers or pages. That is why
they can be unit tested with Mockito without starting the server.

**How do you stop two people from booking the last spot?** Optimistic locking: `ClassSession` has a
`@Version` field; the second update fails, we retry once with fresh data, then waitlist the member
(section 4). `ConcurrentBookingIntegrationTest` proves it.

**Why `BigDecimal` and not `double`?** `double` cannot store 0.1 exactly, so money sums drift
(0.1 + 0.2 = 0.30000000000000004). `BigDecimal` is exact, and we choose the rounding (HALF_UP).

**Where is the Strategy pattern?** `CoachPayRule` is the strategy interface; `PerClassRule` and
`PerAttendeeRule` are the strategies; `CoachPayService` uses whichever finance chooses without knowing
which one it is. Adding a new rule means adding a class, not changing the service.

**Why is `MembershipPlan` abstract?** A plan is always one of the three concrete kinds; each answers
`hasQuotaLeft` differently. Code works with `MembershipPlan` and dynamic binding picks the right method.

**What happens if Sofia (overdue invoice) is first on the waitlist and a spot opens?** She is skipped
(`canBook` is false), Pablo is promoted and gets a notification. The log line says Sofia was skipped.

**What does the user see when something goes wrong?** A clear message (red alert on the page, or JSON
`{timestamp, status, error, message, path}` from the API) with the right status code: 404, 409, 422, 403
or 400. Never a stack trace; those go to the log.

**How is a role checked?** Twice: the URL rules hide/forbid pages (`WebPage` + `SecurityConfig`), and the
service checks again with `AccessControl.require(...)`. Even a hand-made request to the API gets 403.

**How are passwords stored?** As BCrypt hashes (one-way, salted). Not even the database has the plain
password, and `toString()`/DTOs never show the hash.

**What does `@Transactional` do?** Everything inside the method is saved together or not at all. If an
exception happens halfway, the changes are undone (rollback).

**Why records for DTOs?** They are immutable data carriers: fields, constructor, getters, `equals`,
`hashCode`, `toString` are generated by Java, so there is no boilerplate to get wrong.

**How do you test a service without a database?** With Mockito: `@Mock` repositories return the objects
we prepare (`when(...).thenReturn(...)`), the service runs for real, and we check the result or
`verify(...)` the calls.

**Why an H2 database in a file?** The guide recommends H2: it needs no installation. A file (instead of
memory) keeps the clients' data when the application restarts; deleting the `data/` folder gives back the
identical sample data, so the demo is still repeatable.

**How is the €45.00 upgrade calculated?** `90 × 15 ÷ 30 = 45`, using `BigDecimal.multiply` then `divide`
with 2 decimals and HALF_UP (`MembershipPlan.proratedPrice`).

**What is the difference between a budget, an invoice and a payment?** A budget is money the gym plans to
spend; an invoice is money a member owes; a payment is money received against an invoice.

---

## 13. The client platform (second part of the project)

The first part was a management tool for staff. The second part turns it into a website a real gym can use.
What was added, in the order a client meets it:

1. **Sign-up** (`RegistrationWebController`, `RegisterClientRequest`, `MemberService.signUp`): first name, last
   name, e-mail, password (8+ characters, typed twice). The e-mail is the login and must be unique. After
   signing up the client is logged in at once (the controller puts the user in the session by hand).
2. **A client sees only their own data**: `Person.canSeeAllClients()` and `Person.canViewMember(member)` answer
   "yes" for staff and `Member` overrides them (**overriding**). `AccessControl.requireStaff` and
   `requireCanView` use them in the services, so it also protects the REST API. Tests with a client's login
   try every URL that must stay closed (`ClientPrivacyIntegrationTest`).
3. **The client portal** (`ClientPortalWebController`, pages under `/my/...`): home, schedule with booking,
   bookings, plan, invoices, results, e-mails, profile. The schedule is built with small records
   (`ClientSession`, `ClientDay`) that say what the client can do with each class.
4. **Plans and money**: `MembershipService.sellPlan` lets a client buy a plan for themself, but only when they
   have none, it ended or its classes are used up. `InvoiceService.payOwnInvoice` lets them pay their own
   invoice (a demo payment). A plan that ended, or that ends before the class date, blocks booking
   (`Membership.isExpiredOn`).
5. **E-mails** (`NotificationSender` → `ConsoleNotificationSender` → `EmailOutbox`): each e-mail is a text file in
   `data/outbox/`. Sent for: welcome, booking confirmed, waitlist joined, promoted from the waitlist, booking
   cancelled, class cancelled, reminder, invoice issued, payment received, plan ending, overdue invoice,
   password reset.
6. **Calendar** (`CalendarFile`, `/my/bookings/calendar.ics`): the `.ics` text format is simple lines
   (`BEGIN:VEVENT`, `DTSTART`, `SUMMARY`...). Google, Apple and Outlook calendars import it.
7. **The timetable** (`ScheduleGeneratorService`): a list of "slots" (type, days, time) is turned into classes for
   the next weeks. It reuses the rules of `ScheduleService`. Important detail: a busy coach or room is answered
   with an empty `Optional`, not with an exception, because an exception inside a transaction would mark the
   whole transaction as "rollback only" even if we catch it (the generator test found this).
8. **Forgot password** (`PasswordResetService`): a long random token (`SecureRandom`, 32 bytes) valid for one hour
   and one use. The page answers the same for any e-mail. The link is only in the e-mail file; the log that staff
   can read says just "a link was sent".
9. **Storage**: the H2 file `data/boxmanager.mv.db` (`ddl-auto=update`, so data is kept) and a readable JSON copy
   (`DataExportService`). `DB_CLOSE_ON_EXIT=FALSE` lets Spring close the database after the last JSON copy.

Likely questions: *Why is the client's e-mail the username?* (one less thing to remember, and it must be unique
anyway). *Why is `X-User-Id` off?* (it identifies a user without a password). *Why does a client never see the
class list with names?* (`BookingService.listForSession` needs `requireStaff`). *What if two people pay or book at
once?* (booking: `@Version`; payment: the second one finds the invoice already paid and gets an error).

---

## 14. Features added after comparing with real gym software

1. **Waiver and consent** (`Waiver`, `Member.signWaiver`, `BookingService.requireCanBook`): the client ticks two boxes at
   sign-up (or accepts in their account, or reception records a paper copy). The member stores which version, when and how.
   `Waiver.CURRENT_VERSION` changes when the text changes, so everybody signs again. Booking throws `WaiverRequiredException`.
2. **Check-in** (`BookingService.checkIn`, `CheckInWebController`): only the receptionist, only on the day of the class, only
   while it is scheduled and not over. `markAttended()` of `Booking` does the state change (BOOKED to ATTENDED).
3. **Renewal** (`RenewalService`): a job (also run from a button and at startup) finds memberships that ended and are set to
   renew, calls `Membership.renewFrom(today)` and invoices the price. A cancelled, frozen or single-class membership is skipped.
   Running it twice is harmless: after renewing, the end date is a month away.
4. **Cancellation** (`Membership.cancelAtPeriodEnd`, `MembershipService.cancel/resume`): it does not end the plan; it
   only stops the renewal and records when and why. `isAutoRenew()` returns the stored value, or "the plan decides" when null
   (`MembershipPlan.isRecurring()` is overridden by `DropIn` to say false: **overriding**).
5. **Personal bests** (`PersonalBests`): one pass over the records sorted by date; a record is a PR when it beats the best
   so far. **Leaderboard** (`LeaderboardService`): only clients with `showOnLeaderboard`, one line per client, "Laura G.".
6. **Staff roles** (`UserService.changeStaffRole`): the role is the class, so changing it means changing the discriminator
   column of the shared table. JPA cannot turn one entity class into another, so `PersonRepository.changeType` is a native
   update (`@Modifying`, which also clears the persistence context). A coach who has taught or written results cannot change
   role or be deleted (`existsByCoach`), so history is never orphaned. An admin can delete staff but never an administrator
   (`Admin.canDelete`), and nobody changes their own role.
7. **Coach history** (`CoachHistory.of`, `CoachHistoryService`): counts completed, cancelled, upcoming and unconfirmed
   classes; averages people who came (only over confirmed classes), how full (booked / capacity) and attendance %; groups by
   `YearMonth`. It is a pure static method, so `CoachHistoryTest` needs no database.

Likely questions: *Why can the admin not delete an administrator?* (if the security of the gym fails there must always be an
admin left; the team first asked that nobody could be deleted and later asked to delete staff, so only admins are protected).
*Why can a coach with classes not be deleted?* (the classes, attendance and results point to the coach; deleting would erase
history). *Why a native query?* (a role is a class; Hibernate cannot change the class of an existing row).

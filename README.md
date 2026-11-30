# BoxManager

Management system and client website for a HYROX and strength-training gym ("box"). Final project for
**Computer Programming 2 (Java)**, IE University, Fall 2026.

**Clients** sign up on the website, buy a plan, book and cancel classes, join waitlists, get an e-mail for
everything that happens, add their classes to their own calendar and see their invoices and results.
**Staff** run the gym: reception registers members, sells plans and runs the timetable; coaches take
attendance and record HYROX race results and strength lifts; finance records payments and calculates coach
pay; the administrator manages users. Each role only sees and does what it is allowed to.

> **Git repository:** https://github.com/apradosgrx/boxmanager (private: ask the team for access)

---

## Build and run (two commands)

Requirements: **Java 21** (JDK). Maven does not need to be installed: the project includes the Maven
wrapper (`mvnw` / `mvnw.cmd`).

```bash
./mvnw clean package                 # compiles, runs all tests, builds the JAR
java -jar target/boxmanager-1.0.0.jar
```

On Windows use `mvnw.cmd clean package`.

Then open **http://localhost:8080**. Clients create their own account at `/register`; staff log in with one
of the accounts below.

| What | URL |
|---|---|
| Web interface | http://localhost:8080 |
| Sign up (clients) | http://localhost:8080/register |
| REST API (Swagger UI) | http://localhost:8080/swagger-ui.html |
| OpenAPI description | http://localhost:8080/v3/api-docs |

### Where the data lives (folder `data/`, created next to where you start the JAR)

| File | What it is |
|---|---|
| `data/boxmanager.mv.db` | The **H2 database file**. All data is kept here, so it **survives a restart**. The sample data is loaded only the first time. Delete the `data/` folder to start again from the sample data. |
| `data/boxmanager-export.json` | A **readable JSON copy** of everything (people, plans, classes, bookings, invoices, notifications, audit). Written at startup, at shutdown and with the **Export data (JSON)** button on the Users page. Never contains passwords. It is only a copy: it is not read back. |
| `data/outbox/` | Every **e-mail** the system sends, as a text file (booking confirmations, reminders, invoices, password-reset links...). A booking e-mail has its calendar file `.ics` next to it. No mail server is used. |

---

## Accounts (sample data)

| Role | Username | Password |
|---|---|---|
| Receptionist | `reception` | `reception123` |
| HYROX coach | `hyroxcoach` (Ana), `hyroxcoach2` (Hugo) | `hyroxcoach123`, `hyroxcoach2123` |
| Strength coach | `strengthcoach` (Marco), `strengthcoach2` (Nina) | `strengthcoach123`, `strengthcoach2123` |
| Finance | `finance` | `finance123` |
| System administrator | `admin` | `admin123` |
| Clients | `laura`, `diego`, `sofia` (overdue invoice), `pablo` | username + `123` (e.g. `laura123`) |

New clients sign up themselves; **their e-mail address is their login**. Passwords are stored only as
BCrypt hashes (minimum 8 characters).

### What each role can do (short user guide)

| Role | Pages | Actions |
|---|---|---|
| **Client** | Home, Schedule, My bookings, My plan, My invoices, My results, My e-mails, My profile | Sign up; choose / renew a plan and pay its invoice (demo payment); freeze the plan; book a class, join a waitlist, cancel (the page warns about the late-cancellation fee); add classes to the calendar (`.ics`); read their e-mails; change name, phone, reminder choice and password; "Forgot your password?" on the login page |
| **Receptionist** | Dashboard, Members, Schedule, Session detail, Notifications | Search and register members; sell, upgrade (prorated charge shown first), freeze and unfreeze plans; create and cancel sessions; **generate the next 4 weeks of the timetable**; book members, cancel bookings, see the waitlist; send reminders now |
| **HYROX coach** | Dashboard, Schedule, Session detail, Performance | Mark attended / no-show and confirm attendance for HYROX classes; read a member's records; add HYROX race results (8 runs + 8 stations) |
| **Strength coach** | Dashboard, Schedule, Session detail, Performance | Same for STRENGTH classes; add strength lifts (shows the estimated one-rep max) |
| **Finance** | Dashboard, Billing, Coach pay, Audit log | Filter invoices (open / overdue / paid), record payments, calculate coach pay with a per-class or per-attendee rule |
| **System administrator** | Dashboard, Audit log, Notifications, Users | Read the audit log and notifications, edit users' details, delete clients (never staff, never someone who owes money), export the data |

A page a role may not use is not in its menu, and opening its URL shows the **403 page**. The services check
the role again for every action, so the same rules apply to the REST API. **A client only ever sees their own
data**: other clients, class lists with names, the gym's totals, the audit log and other people's invoices
are refused by the services (and tested).

---

## The timetable

At startup, every few hours, and from the receptionist's button, the next 4 weeks are filled from a weekly
template (`ScheduleGeneratorService`): on weekdays **5 HYROX classes** (07:00, 09:30, 12:15, 18:00, 19:30) and
**5 strength classes** (08:00, 10:30, 17:00, 18:30, 20:00); Saturday 2 + 2; Sunday 1 + 1. Two coaches per
specialty take the classes in turn. Only what is missing is added (it never duplicates, never creates a
class in the past, and respects the coach and room rules), so running it again is safe.

## Sample data

Loaded the first time the application starts by `DataLoader` (all dates relative to that day):

- 4 coaches (Ana and Hugo for HYROX, Marco and Nina for strength); 3 plans: Unlimited (€90), 10-Class Pack
  (€70), Drop-In (€15).
- 4 clients: Laura (MEM-0001), Diego (MEM-0002), **Sofia (MEM-0003) with an overdue invoice**, Pablo (MEM-0004).
- Today 18:00: strength class with **one spot left**. Tomorrow 07:00: **full HYROX class with a waitlist**
  (Sofia first — she will be skipped because of her overdue invoice — then Pablo).
- Past sessions: two completed with confirmed attendance, one completed but not confirmed, one cancelled
  (to show eligible and ineligible sessions in coach pay).
- A HYROX result and two strength lifts, invoices with partial payments, and audit entries.

---

## Business rules

All rules live in the **service layer** and are covered by unit tests.

1. **Schedule** (`ScheduleService`): a session is rejected if the coach or the room already has an
   overlapping session, or if the coach's specialty does not match the class type.
2. **Booking** (`BookingService`): the member needs a plan that has not ended (and that covers the class
   date), class credits left, a plan that is not frozen and no overdue invoice. A full class puts the member
   on the waitlist (max 5). The last spot is safe when two people book at the same time (optimistic
   locking with `@Version`, retry once, then waitlist). Every booking, waitlisting and cancellation sends an
   e-mail; the booking e-mail carries a calendar file.
3. **Cancellation**: less than 12 h before the start (or a no-show) keeps the credit used and creates a
   €5 late-cancel invoice. Every cancellation promotes the first waitlisted member who can book and
   notifies them; members who cannot book are skipped (`WaitlistService`).
4. **Reminders** (`ReminderService`): a reminder for every booked member 24 h before the class (unless the
   client switched reminders off), an e-mail one week before a plan ends, and an e-mail for every overdue
   invoice. Each is sent once; runs automatically and from the "Send reminders now" button.
5. **Plans**: a client buys a plan only when they have none, it has ended or its classes are used up (to change
   a running plan, reception does a prorated upgrade: new monthly price × days left ÷ days in the month, rounded
   HALF_UP; €90 plan, 15 of 30 days left → €45.00). Buying creates an invoice; the client pays it on the website
   (a **demo payment**: no card is charged).
6. **Coach pay** (`CoachPayService`, Strategy pattern `CoachPayRule`): only sessions that are COMPLETED
   with confirmed attendance are paid (per class, or per attendee: €3 × 12 = €36.00). The rate must be
   positive.
7. **Access by role** (`AccessControl`, and the `can...` methods that each `Person` subclass overrides): e.g. a
   strength coach cannot create HYROX records and vice versa; a receptionist cannot see performance records or
   use coach pay; a client sees only their own data.

Every new invoice, payment, plan upgrade, applied pay rule and user change is written to the **audit log**.

---

## Tests and coverage

```bash
./mvnw clean verify
```

- **328 tests**, all passing: unit tests with Mockito for the services and the model, and integration and web
  tests (`@SpringBootTest`, `@WebMvcTest`, a concurrent-booking test for the last spot, the full path of a new
  client, the client privacy rules, the e-mail files, the calendar file, the timetable generator, password
  reset).
- JaCoCo report: `target/site/jacoco/index.html`. Line coverage of the `service` package is **94 %**; the
  build fails below 70 %.

---

## Architecture

```
Browser (Thymeleaf pages)     Postman / Swagger (JSON)
        │                              │
controller.web  (HTML)        controller  (REST)       ← thin: read input, call a service, show the result
        └──────────────┬───────────────┘
                    service                             ← all business rules and role checks
                       │
                  repository  (Spring Data JPA)
                       │
          H2 database file  (+ JSON copy and e-mail files in data/)
```

| Package | Contents |
|---|---|
| `model` | JPA entities and enums: `Person` → `Member`/`Coach`/`Receptionist`/`FinanceOfficer`/`Admin` (the role is the class), `MembershipPlan` → `MonthlyUnlimited`/`ClassPack`/`DropIn`, `ClassSession`, `Booking`, `Invoice`, `Payment`, `PerformanceRecord` → `HyroxRecord`/`StrengthRecord`, `CoachPayRule` → `PerClassRule`/`PerAttendeeRule`, `PasswordResetToken`, … |
| `repository` | Spring Data JPA interfaces |
| `service` | Business rules, role checks, audit, notifications, e-mail outbox, calendar file, timetable generator |
| `controller` | REST API (`/api/**`) with DTOs and `@Valid` |
| `controller.web` | Web pages (Thymeleaf): staff pages and the client portal under `/my/...` |
| `dto` | Request/response objects (Java records) |
| `exception` | `BoxManagerException` and its subclasses, `GlobalExceptionHandler` |
| `config` | Security, sample data, startup jobs, shared beans |

Errors from the API always have the same JSON shape: `{timestamp, status, error, message, path}` (plus
`fieldErrors` for validation errors). The web pages show the same messages as red alerts. Stack traces
are never shown to the user; they are logged with SLF4J.

**Tools outside the course syllabus** (declared): **Spring Security** is used for the real login
(form login on the web pages, HTTP Basic on the API) and BCrypt password hashes. The permission rules
themselves are in the service layer. The pages also use **Bootstrap** (CSS, served from the JAR) and a
little JavaScript for confirmations and previews. The JSON copy is written with Jackson (already part of
Spring Web). Scheduled jobs use Spring's `@Scheduled`. A real mail server and a payment provider are **not**
used: e-mails are text files and payments are a demo. See `docs/STUDY_GUIDE.md`.

---

## Using the REST API

Every `/api/**` call needs the acting user, given with **HTTP Basic** (a username and password from the
tables above; in Swagger use the "Authorize" button).

```bash
curl -u finance:finance123 "http://localhost:8080/api/invoices?filter=OVERDUE"
curl -u reception:reception123 http://localhost:8080/api/dashboard
```

The header `X-User-Id` (a user id **without** a password) is **switched off**, because anybody could send the
id of the administrator. For quick experiments you can start the JAR with
`--boxmanager.api.allow-user-id-header=true`; the tests turn it on.

---

## Documentation

- `running-instructions.txt` — exact steps to run the JAR.
- `docs/STUDY_GUIDE.md` — every class, every business rule and the locking approach explained simply.
- `docs/AI_USAGE_LOG.md` — what was generated with AI, how it was checked and tested.
- `docs/PLAN_PLATAFORMA_CLIENTE.md` — the plan followed to turn the project into a client platform.

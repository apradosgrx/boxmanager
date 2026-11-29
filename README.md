# BoxManager

Management system for a HYROX and strength-training gym ("box"). Final project for
**Computer Programming 2 (Java)**, IE University, Fall 2026.

Reception registers members, sells plans and runs the class schedule; coaches take attendance and
record HYROX race results and strength lifts; finance records payments and calculates coach pay; the
administrator manages user roles. Each role only sees and does what it is allowed to.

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

Then open **http://localhost:8080** and log in with one of the accounts below.

The database is an in-memory **H2** database: nothing has to be installed or configured. Sample data
is loaded at every start (and lost when the application stops).

| What | URL |
|---|---|
| Web interface | http://localhost:8080 |
| REST API (Swagger UI) | http://localhost:8080/swagger-ui.html |
| OpenAPI description | http://localhost:8080/v3/api-docs |

---

## Accounts (sample data)

| Role | Username | Password | API user id (`X-User-Id`) |
|---|---|---|---|
| Receptionist | `reception` | `reception123` | 1 |
| HYROX coach | `hyroxcoach` | `hyroxcoach123` | 2 |
| Strength coach | `strengthcoach` | `strengthcoach123` | 3 |
| Finance | `finance` | `finance123` | 4 |
| System administrator | `admin` | `admin123` | 5 |

Passwords are stored only as BCrypt hashes.

### What each role can do (short user guide)

| Role | Pages | Actions |
|---|---|---|
| **Receptionist** | Dashboard, Members, Schedule, Session detail, Notifications | Search and register members; sell, upgrade (prorated charge shown first), freeze and unfreeze plans; create and cancel sessions; book members, cancel bookings, see the waitlist; send class reminders now |
| **HYROX coach** | Dashboard, Schedule, Session detail, Performance | Mark attended / no-show and confirm attendance for HYROX classes; read a member's records; add HYROX race results (8 runs + 8 stations) |
| **Strength coach** | Dashboard, Schedule, Session detail, Performance | Same for STRENGTH classes; add strength lifts (shows the estimated one-rep max) |
| **Finance** | Dashboard, Billing, Coach pay, Audit log | Filter invoices (open / overdue / paid), record payments, calculate coach pay with a per-class or per-attendee rule |
| **System administrator** | Dashboard, Audit log, Notifications, Users | Read the audit log and notifications, change user roles |

A page a role may not use is not in its menu, and opening its URL shows the **403 page**. The
services check the role again for every action, so the same rules apply to the REST API.

---

## Sample data

Loaded at startup by `DataLoader` (all dates relative to today):

- 2 coaches: Ana Ruiz (HYROX) and Marco Lee (STRENGTH); 3 plans: Unlimited (€90), 10-Class Pack (€70), Drop-In (€15).
- 4 members: Laura (MEM-0001), Diego (MEM-0002), **Sofia (MEM-0003) with an overdue invoice**, Pablo (MEM-0004).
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
2. **Booking** (`BookingService`): the member needs class credits left, an active (not frozen) plan and
   no overdue invoice. A full class puts the member on the waitlist (max 5). The last spot is safe when
   two people book at the same time (optimistic locking with `@Version`, retry once, then waitlist).
3. **Cancellation**: less than 12 h before the start (or a no-show) keeps the credit used and creates a
   €5 late-cancel invoice. Every cancellation promotes the first waitlisted member who can book and
   notifies them; members who cannot book are skipped.
4. **Reminders** (`ReminderService`): a reminder for every booked member 24 h before the class, sent
   once; runs automatically and from the "Send reminders now" button.
5. **Prorated upgrade** (`MembershipPlan.proratedPrice`): new monthly price × days left ÷ days in the
   month, rounded HALF_UP to cents (€90 plan, 15 of 30 days left → €45.00).
6. **Coach pay** (`CoachPayService`, Strategy pattern `CoachPayRule`): only sessions that are COMPLETED
   with confirmed attendance are paid (per class, or per attendee: €3 × 12 = €36.00). The rate must be
   positive.
7. **Access by role** (`AccessControl`): e.g. a strength coach cannot create HYROX records and vice
   versa; a receptionist cannot see performance records or use coach pay; only the admin changes roles.

Every new invoice, payment, plan upgrade, applied pay rule and role change is written to the **audit log**.

---

## Tests and coverage

```bash
./mvnw test
```

- **238 tests**, all passing: **131 unit tests** (71 on the services with Mockito, 60 on the model
  classes) plus 107 integration and web tests (`@SpringBootTest`, `@WebMvcTest`, a concurrent-booking
  test for the last spot).
- JaCoCo report: `target/site/jacoco/index.html` (created by `mvn test` / `mvn package`). Line coverage of
  the `service` package is **95.9 %**; the build fails below 70 %.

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
                  H2 database
```

| Package | Contents |
|---|---|
| `model` | JPA entities and enums: `Person` → `Member`/`Coach`, `MembershipPlan` → `MonthlyUnlimited`/`ClassPack`/`DropIn`, `ClassSession`, `Booking`, `Invoice`, `Payment`, `PerformanceRecord` → `HyroxRecord`/`StrengthRecord`, `CoachPayRule` → `PerClassRule`/`PerAttendeeRule`, … |
| `repository` | Spring Data JPA interfaces |
| `service` | Business rules, role checks, audit, notifications |
| `controller` | REST API (`/api/**`) with DTOs and `@Valid` |
| `controller.web` | Web pages (Thymeleaf) |
| `dto` | Request/response objects (Java records) |
| `exception` | `BoxManagerException` and its subclasses, `GlobalExceptionHandler` |
| `config` | Security, sample data, shared beans |

Errors from the API always have the same JSON shape: `{timestamp, status, error, message, path}` (plus
`fieldErrors` for validation errors). The web pages show the same messages as red alerts. Stack traces
are never shown to the user; they are logged with SLF4J.

**Tools outside the course syllabus** (declared): **Spring Security** is used for the real login
(form login on the web pages, HTTP Basic on the API) and BCrypt password hashes. The permission rules
themselves are in the service layer. The pages also use **Bootstrap** (CSS, served from the JAR) and a
little JavaScript for confirmations and previews. See `docs/STUDY_GUIDE.md`.

---

## Using the REST API

Every `/api/**` call needs the acting user, given in one of two ways:

- **HTTP Basic** with a username and password from the table (Swagger: "Authorize" button), or
- the header **`X-User-Id`** with the user id from the table.

Example:

```bash
curl -u finance:finance123 "http://localhost:8080/api/invoices?filter=OVERDUE"
curl -H "X-User-Id: 1" http://localhost:8080/api/dashboard
```

---

## Documentation

- `running-instructions.txt` — exact steps to run the JAR.
- `docs/STUDY_GUIDE.md` — every class, every business rule and the locking approach explained simply.
- `docs/AI_USAGE_LOG.md` — what was generated with AI, how it was checked and tested.

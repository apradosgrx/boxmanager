# AI usage log

The team used **Claude (Anthropic), through Claude Code**, as a coding assistant. The course allows AI
as long as its use is documented and the team can explain the result; this log is that record.

## How the AI was used

1. **The team wrote the specifications**: the domain (HYROX + strength gym), the roles, the seven business
   rules, the exception list, the test requirements and the deliverables (backend spec), and later the web
   interface spec (pages per role, login, error handling).
2. **The AI generated the code phase by phase** — backend: model → repositories and exceptions →
   services and unit tests → controllers and DTOs → sample data, integration test and JaCoCo; web:
   login and layout → members/memberships/schedule → session detail and booking → performance, billing
   and coach pay → audit, notifications and users → `@WebMvcTest` tests and documentation.
3. **After every phase**: the full build (`mvn clean package`, all tests) had to pass, the AI summarised
   what it built and which decisions needed checking, and the team approved before the next phase.
   From the web phases on, every phase was also checked on the real JAR (logging in with each role).
4. **Corrections requested by the team** during the work included: keeping the typed form values after a
   business error, adding "unfreeze", keeping only course topics where possible (after comparing the code
   with the course context document), adding `toString()`/`equals()`, and keeping Spring Security for a
   real login (declared as the one tool outside the syllabus).

## Problems the checks caught (examples)

| Problem | How it was found | Fix |
|---|---|---|
| A page attribute called `session` clashed with Thymeleaf's HTTP session object | Page failed to render in an integration test | Renamed to `classSession` |
| A non-numeric value in a HYROX time field left the form object empty and crashed the page | Integration test with `"abc"` | Null-safe template + readable message in `messages.properties` |
| A test sent a form field twice (MockMvc `param()` adds values) | Test passed for the wrong reason | Test helper that replaces values |
| The audit page text promised "price changes", which are not audited | Comparing the text with the code | Text corrected to the real audited actions |
| Strict Mockito stubbing error in `UserServiceTest` | Unit test run | `doReturn(...).when(...)` for the second stub |

## Numbers at the end of the project

- 238 tests, all green: 131 unit tests (71 service, 60 model) and 107 integration/web tests.
- JaCoCo line coverage of the `service` package: 95.9 % (minimum 70 %).

## Per class

"How it is tested" lists the test classes that use the class (found automatically in the test code).
**Reviewed by**: each team member fills in the classes they reviewed and can explain.

### `model`

| Class | What the AI generated | How it is tested | Reviewed by (team) |
|---|---|---|---|
| `AppUser` | A staff user. | `ApiSmokeIntegrationTest`, `AuditNotificationUserPagesIntegrationTest`, `ConcurrentBookingIntegrationTest` … | |
| `AuditEntry` | One change to a price, payment, invoice or pay rule, with old and new values. | Indirectly, through the services and pages that use it | |
| `Booking` | A member's place in a class: confirmed, waitlisted, or already finished (attended/no-show/cancelled). | `BookingControllerWebTest`, `BookingServiceTest`, `BookingTest` … | |
| `BookingStatus` | Enum: BOOKED, WAITLISTED, ATTENDED, CANCELLED, NO_SHOW. | `BookingServiceTest`, `BookingTest`, `ConcurrentBookingIntegrationTest` … | |
| `Budget` | An amount the gym plans to spend in a period (for example, coach pay for a quarter). | Indirectly, through the services and pages that use it | |
| `ClassPack` | A plan that gives a fixed number of class credits per month. | `MembershipPlanTest`, `MembershipTest`, `ToStringAndEqualsTest` | |
| `ClassSession` | A scheduled class. | `ClassSessionTest`, `BookingControllerWebTest`, `BookingServiceTest` … | |
| `Coach` | Coach (extends Person) with a specialty; canTeach(type); toString adds the specialty. | `CoachPayServiceTest`, `BookingControllerWebTest`, `BookingTest` … | |
| `CoachPayRule` | Strategy for calculating a coach's pay for one class. | `CoachPayServiceTest` | |
| `DropIn` | A single-class plan: one credit, then the membership is used up. | `MembershipPlanTest`, `MembershipTest`, `ToStringAndEqualsTest` | |
| `HyroxRecord` | A full HYROX race result: 8 run splits and 8 station times, in seconds. | `PerformanceRecordTest`, `WebPagesWebMvcTest` | |
| `Invoice` | A bill sent to a member. | `InvoiceServiceTest`, `InvoiceTest`, `BookingServiceTest` … | |
| `Member` | Gym member (extends Person): code MEM-0001, membership, balance; toString/equals by member code. | `MemberAndSchedulePagesIntegrationTest`, `MembershipServiceTest`, `BookingControllerWebTest` … | |
| `Membership` | A member's current subscription to a plan. | `MembershipServiceTest`, `MembershipTest`, `ConcurrentBookingIntegrationTest` … | |
| `MembershipPlan` | Base class for the plans a gym sells. | `MembershipPlanTest`, `ConcurrentBookingIntegrationTest`, `DataLoaderIntegrationTest` … | |
| `MonthlyUnlimited` | Plan with unlimited classes (subclass of MembershipPlan). | `ConcurrentBookingIntegrationTest`, `MembershipPlanTest`, `MembershipServiceTest` … | |
| `NotificationLog` | A record that a notification was sent to a member. | `SupportServicesTest` | |
| `PayRuleType` | The kinds of coach pay rule. | `CoachPayServiceTest`, `WebPagesWebMvcTest` | |
| `Payment` | A money movement against an invoice. | Indirectly, through the services and pages that use it | |
| `PerAttendeeRule` | Pays a fee for each member who attended. | `InvoiceTest`, `WebPagesWebMvcTest` | |
| `PerClassRule` | Pays a flat fee per class, no matter how many members attended. | `InvoiceTest` | |
| `PerformanceRecord` | Base class for a member's performance results. | `PerformanceBillingCoachPayPagesIntegrationTest`, `PerformanceServiceTest`, `ToStringAndEqualsTest` | |
| `Person` | Shared identity data for members and coaches. | `ToStringAndEqualsTest` | |
| `Role` | Roles that a staff user can have. | `ApiSmokeIntegrationTest`, `AuditNotificationUserPagesIntegrationTest`, `BookingServiceTest` … | |
| `SessionStatus` | Enum: SCHEDULED, COMPLETED, CANCELLED. | `BookingServiceTest`, `DataLoaderIntegrationTest`, `RepositoryIntegrationTest` … | |
| `Specialty` | Training discipline. | `BookingControllerWebTest`, `BookingServiceTest`, `BookingTest` … | |
| `StrengthRecord` | A lift performed with a given weight and reps. | `PerformanceRecordTest`, `PerformanceServiceTest`, `ToStringAndEqualsTest` … | |

### `repository`

| Class | What the AI generated | How it is tested | Reviewed by (team) |
|---|---|---|---|
| `AppUserRepository` | Spring Data JPA repository for AppUser (queries derived from method names). | `ApiSmokeIntegrationTest`, `AuditNotificationUserPagesIntegrationTest`, `BookingServiceTest` … | |
| `AuditEntryRepository` | Spring Data JPA repository for AuditEntry (queries derived from method names). | `AuditNotificationUserPagesIntegrationTest`, `PerformanceBillingCoachPayPagesIntegrationTest` | |
| `BookingRepository` | Spring Data JPA repository for Booking (queries derived from method names). | `BookingServiceTest`, `ConcurrentBookingIntegrationTest`, `DataLoaderIntegrationTest` … | |
| `BudgetRepository` | Spring Data JPA repository for Budget (queries derived from method names). | Indirectly, through the services and pages that use it | |
| `ClassSessionRepository` | Spring Data JPA repository for ClassSession (queries derived from method names). | `BookingServiceTest`, `CoachPayServiceTest`, `ConcurrentBookingIntegrationTest` … | |
| `CoachRepository` | Spring Data JPA repository for Coach (queries derived from method names). | `CoachPayServiceTest`, `ConcurrentBookingIntegrationTest`, `DataLoaderIntegrationTest` … | |
| `InvoiceRepository` | Spring Data JPA repository for Invoice (queries derived from method names). | `InvoiceServiceTest`, `PerformanceBillingCoachPayPagesIntegrationTest` | |
| `MemberRepository` | Spring Data JPA repository for Member (queries derived from method names). | `BookingServiceTest`, `ConcurrentBookingIntegrationTest`, `DataLoaderIntegrationTest` … | |
| `MembershipPlanRepository` | Spring Data JPA repository for MembershipPlan (queries derived from method names). | `ConcurrentBookingIntegrationTest`, `DataLoaderIntegrationTest`, `MemberAndSchedulePagesIntegrationTest` … | |
| `NotificationLogRepository` | Spring Data JPA repository for NotificationLog (queries derived from method names). | `SupportServicesTest` | |
| `PaymentRepository` | Spring Data JPA repository for Payment (queries derived from method names). | Indirectly, through the services and pages that use it | |
| `PerformanceRecordRepository` | Spring Data JPA repository for PerformanceRecord (queries derived from method names). | `PerformanceServiceTest` | |

### `service`

| Class | What the AI generated | How it is tested | Reviewed by (team) |
|---|---|---|---|
| `AccessControl` | Resolves the acting user and checks their role. | `BookingServiceTest`, `CoachPayServiceTest`, `InvoiceServiceTest` … | |
| `AuditService` | Writes and reads the audit trail for prices, payments, invoices and pay rules. | `CoachPayServiceTest`, `InvoiceServiceTest`, `MembershipServiceTest` … | |
| `BookingService` | Business rules 2 and 3: booking (quota, overdue check, capped waitlist, safe last spot) and cancellation (late fee, credit refund, waitlist promotion), plus attendance. | `BookingServiceTest`, `BookingControllerWebTest`, `ConcurrentBookingIntegrationTest` … | |
| `CancellationResult` | What happened when a booking was cancelled: the cancelled booking, the late-cancel invoice (only for late cancellations) and the waitlisted booking that was promoted (if any). | `BookingServiceTest`, `DataLoaderIntegrationTest` | |
| `CoachPayLine` | One row of a coach pay report. | `CoachPayServiceTest`, `WebPagesWebMvcTest` | |
| `CoachPayReport` | Coach pay for a date range: every session with its eligibility, and the total of the eligible ones. | `CoachPayServiceTest`, `WebPagesWebMvcTest` | |
| `CoachPayService` | Business rule 6: coach pay. | `CoachPayServiceTest`, `WebPagesWebMvcTest` | |
| `ConsoleNotificationSender` | "Sends" a notification by logging it and saving a NotificationLog row. | `SupportServicesTest` | |
| `DashboardService` | Numbers for the dashboard: members, today's sessions, active waitlists, outstanding total. | `SupportServicesTest`, `WebPagesWebMvcTest` | |
| `DashboardSummary` | Numbers for the dashboard. | `SupportServicesTest`, `WebPagesWebMvcTest` | |
| `InvoiceFilter` | Enum for the invoice list filter: ALL, OPEN, OVERDUE, PAID. | `InvoiceServiceTest` | |
| `InvoiceService` | Invoices, payments and outstanding balances. | `InvoiceServiceTest`, `BookingServiceTest`, `DataLoaderIntegrationTest` … | |
| `MemberService` | Register (assigns MEM-xxxx), search and get members; role-checked. | `MemberAndSchedulePagesIntegrationTest`, `MembershipServiceTest`, `PerformanceBillingCoachPayPagesIntegrationTest` … | |
| `MembershipService` | Selling, upgrading (prorated) and freezing memberships. | `MembershipServiceTest`, `MemberAndSchedulePagesIntegrationTest`, `SessionPageIntegrationTest` | |
| `NotificationSender` | Sends a message to a member. | `BookingServiceTest`, `ScheduleServiceTest`, `SupportServicesTest` | |
| `NotificationService` | Lists the sent notifications, newest first. | Indirectly, through the services and pages that use it | |
| `PerformanceService` | Business rule 7 for performance data: only a HYROX_COACH writes HYROX records, only a STRENGTH_COACH writes strength records, and a RECEPTIONIST cannot read records at all. | `PerformanceServiceTest`, `PerformanceBillingCoachPayPagesIntegrationTest`, `WebPagesWebMvcTest` | |
| `ReminderService` | Business rule 4: a reminder to every booked member when their class starts within 24 hours. | `SupportServicesTest` | |
| `ScheduleService` | Business rule 1: the schedule. | `ScheduleServiceTest`, `MemberAndSchedulePagesIntegrationTest`, `SessionPageIntegrationTest` … | |
| `UserService` | Staff users (SYS_ADMIN only): list them and change their role. | `UserServiceTest` | |

### `exception`

| Class | What the AI generated | How it is tested | Reviewed by (team) |
|---|---|---|---|
| `BookingNotFoundException` | Business exception (subclass of BoxManagerException), HTTP NOT_FOUND. | Indirectly, through the services and pages that use it | |
| `BoxManagerException` | Base type for all business errors. | Indirectly, through the services and pages that use it | |
| `CoachNotFoundException` | Business exception (subclass of BoxManagerException), HTTP NOT_FOUND. | Indirectly, through the services and pages that use it | |
| `GlobalExceptionHandler` | Turns every error from a REST controller into {timestamp, status, error, message, path}. | Indirectly, through the services and pages that use it | |
| `InvalidPaymentRuleException` | A coach pay rule was created with a rate that is not positive. | `CoachPayServiceTest`, `InvoiceTest` | |
| `InvalidRequestException` | Input that breaks a model rule (e.g. | `CoachPayServiceTest`, `InvoiceServiceTest`, `MembershipServiceTest` … | |
| `InvoiceNotFoundException` | Business exception (subclass of BoxManagerException), HTTP NOT_FOUND. | `InvoiceServiceTest` | |
| `MemberNotFoundException` | Business exception (subclass of BoxManagerException), HTTP NOT_FOUND. | `BookingServiceTest`, `SupportServicesTest` | |
| `OverdueBalanceException` | Business exception (subclass of BoxManagerException), HTTP UNPROCESSABLE_ENTITY. | `BookingControllerWebTest`, `BookingServiceTest`, `DataLoaderIntegrationTest` | |
| `PlanNotFoundException` | Business exception (subclass of BoxManagerException), HTTP NOT_FOUND. | Indirectly, through the services and pages that use it | |
| `QuotaExceededException` | Business exception (subclass of BoxManagerException), HTTP UNPROCESSABLE_ENTITY. | `BookingServiceTest` | |
| `SessionConflictException` | Business exception (subclass of BoxManagerException), HTTP CONFLICT. | `BookingServiceTest`, `ScheduleServiceTest` | |
| `SessionFullException` | Business exception (subclass of BoxManagerException), HTTP CONFLICT. | `BookingServiceTest` | |
| `SessionNotEligibleException` | Business exception (subclass of BoxManagerException), HTTP UNPROCESSABLE_ENTITY. | `CoachPayServiceTest` | |
| `SessionNotFoundException` | Business exception (subclass of BoxManagerException), HTTP NOT_FOUND. | Indirectly, through the services and pages that use it | |
| `UnauthorizedActionException` | Business exception (subclass of BoxManagerException), HTTP FORBIDDEN. | `BookingServiceTest`, `CoachPayServiceTest`, `InvoiceServiceTest` … | |
| `UserNotFoundException` | No staff user with the given id. | `UserServiceTest` | |

### `dto`

| Class | What the AI generated | How it is tested | Reviewed by (team) |
|---|---|---|---|
| `AuditEntryResponse` | Immutable request/response object (record). | `AuditNotificationUserPagesIntegrationTest` | |
| `BookingRequest` | Immutable request/response object (record) with Bean Validation annotations. | `SessionPageIntegrationTest` | |
| `BookingResponse` | A booking plus a human-readable message, e.g. | Indirectly, through the services and pages that use it | |
| `CancellationResponse` | The cancelled booking, plus the late-fee invoice and promoted booking when there are any. | Indirectly, through the services and pages that use it | |
| `ChangeRoleRequest` | Immutable request/response object (record) with Bean Validation annotations. | Indirectly, through the services and pages that use it | |
| `CoachPayLineResponse` | Immutable request/response object (record). | Indirectly, through the services and pages that use it | |
| `CoachPayRequest` | Coach pay for a date range. | Indirectly, through the services and pages that use it | |
| `CoachPayResponse` | Immutable request/response object (record). | Indirectly, through the services and pages that use it | |
| `CoachResponse` | Immutable request/response object (record). | Indirectly, through the services and pages that use it | |
| `CreateSessionRequest` | Immutable request/response object (record) with Bean Validation annotations. | `MemberAndSchedulePagesIntegrationTest` | |
| `DashboardResponse` | Immutable request/response object (record). | Indirectly, through the services and pages that use it | |
| `ErrorResponse` | The single error format of the API: {timestamp, status, error, message, path}. | Indirectly, through the services and pages that use it | |
| `HyroxRecordRequest` | Times in seconds, in race order: 8 runs and 8 stations. | Indirectly, through the services and pages that use it | |
| `InvoiceResponse` | Immutable request/response object (record). | Indirectly, through the services and pages that use it | |
| `MemberResponse` | membership is left out of the JSON when the member has none. | Indirectly, through the services and pages that use it | |
| `MembershipResponse` | Immutable request/response object (record). | Indirectly, through the services and pages that use it | |
| `NotificationResponse` | Immutable request/response object (record). | Indirectly, through the services and pages that use it | |
| `PaymentRequest` | Immutable request/response object (record) with Bean Validation annotations. | Indirectly, through the services and pages that use it | |
| `PaymentResponse` | Immutable request/response object (record). | Indirectly, through the services and pages that use it | |
| `PerformanceRecordResponse` | One record of either kind; fields of the other kind are left out of the JSON. | Indirectly, through the services and pages that use it | |
| `PlanResponse` | Immutable request/response object (record). | Indirectly, through the services and pages that use it | |
| `RegisterMemberRequest` | Immutable request/response object (record) with Bean Validation annotations. | Indirectly, through the services and pages that use it | |
| `ReminderRunResponse` | Immutable request/response object (record). | Indirectly, through the services and pages that use it | |
| `SellPlanRequest` | startDate is optional; today is used when it is missing. | Indirectly, through the services and pages that use it | |
| `SessionPayRequest` | Immutable request/response object (record) with Bean Validation annotations. | Indirectly, through the services and pages that use it | |
| `SessionPayResponse` | Immutable request/response object (record). | Indirectly, through the services and pages that use it | |
| `SessionResponse` | Immutable request/response object (record). | Indirectly, through the services and pages that use it | |
| `StrengthRecordRequest` | Immutable request/response object (record) with Bean Validation annotations. | Indirectly, through the services and pages that use it | |
| `UpgradeQuoteResponse` | applied is false for a preview and true once the upgrade has been done. | Indirectly, through the services and pages that use it | |
| `UpgradeRequest` | Immutable request/response object (record) with Bean Validation annotations. | Indirectly, through the services and pages that use it | |
| `UserResponse` | A staff user without the password hash. | Indirectly, through the services and pages that use it | |

### `controller`

| Class | What the AI generated | How it is tested | Reviewed by (team) |
|---|---|---|---|
| `AuditController` | REST controller for /api/audit: reads the request, calls the service, returns DTOs. | Indirectly, through the services and pages that use it | |
| `BookingController` | REST controller for /api/bookings: reads the request, calls the service, returns DTOs. | `BookingControllerWebTest` | |
| `CoachPayController` | REST controller for /api/coach-pay: reads the request, calls the service, returns DTOs. | Indirectly, through the services and pages that use it | |
| `DashboardController` | REST controller for /api/dashboard: reads the request, calls the service, returns DTOs. | Indirectly, through the services and pages that use it | |
| `InvoiceController` | REST controller for /api/invoices: reads the request, calls the service, returns DTOs. | Indirectly, through the services and pages that use it | |
| `MemberController` | REST controller for /api/members: reads the request, calls the service, returns DTOs. | Indirectly, through the services and pages that use it | |
| `MembershipController` | REST controller for /api: reads the request, calls the service, returns DTOs. | Indirectly, through the services and pages that use it | |
| `NotificationController` | REST controller for /api/notifications: reads the request, calls the service, returns DTOs. | Indirectly, through the services and pages that use it | |
| `PerformanceController` | REST controller for /api/performance-records: reads the request, calls the service, returns DTOs. | Indirectly, through the services and pages that use it | |
| `SessionController` | REST controller for /api: reads the request, calls the service, returns DTOs. | Indirectly, through the services and pages that use it | |
| `UserController` | REST controller for /api/users: reads the request, calls the service, returns DTOs. | Indirectly, through the services and pages that use it | |

### `controller.web`

| Class | What the AI generated | How it is tested | Reviewed by (team) |
|---|---|---|---|
| `AuditWebController` | Audit log page (FINANCE, SYS_ADMIN): every new invoice, payment, plan upgrade, applied pay rule and role change, newest first. | Indirectly, through the services and pages that use it | |
| `BillingWebController` | Billing pages (FINANCE): invoice list with filters, invoice detail with its payments, and the record-payment form. | Indirectly, through the services and pages that use it | |
| `CoachPayWebController` | Coach pay page (FINANCE). | `WebPagesWebMvcTest` | |
| `DashboardWebController` | Dashboard page. | `WebPagesWebMvcTest` | |
| `DurationFormat` | Used from the templates as @durations: shows a number of seconds as a race time, e.g. | `WebPagesWebMvcTest` | |
| `LoginController` | Login page, the start page and the 403 page. | `WebPagesWebMvcTest` | |
| `MemberWebController` | Members pages (RECEPTIONIST): list with search, register form, member detail. | `WebPagesWebMvcTest` | |
| `MembershipWebController` | Membership pages (RECEPTIONIST): sell a plan, upgrade (the prorated charge is shown before the receptionist confirms), freeze and unfreeze. | Indirectly, through the services and pages that use it | |
| `Navigation` | Used from the templates as @navigation: builds the menu for the logged-in user's role and tells a template whether to show a link. | `WebPagesWebMvcTest` | |
| `NotificationWebController` | Notifications page (RECEPTIONIST, SYS_ADMIN): the reminders, waitlist promotions and session cancellations that were "sent" (ConsoleNotificationSender logs them and stores a row). | Indirectly, through the services and pages that use it | |
| `PerformanceWebController` | Performance pages (coaches). | `WebPagesWebMvcTest` | |
| `ScheduleDay` | One column of the weekly schedule: a date and its sessions in start order. | Indirectly, through the services and pages that use it | |
| `ScheduleWebController` | Schedule pages: the weekly table (receptionist and coaches), and create/cancel a session (receptionist; the service rejects anyone else). | Indirectly, through the services and pages that use it | |
| `SessionWebController` | Session detail page: capacity bar, booked list, waitlist in order, and the actions each role may use. | Indirectly, through the services and pages that use it | |
| `UserWebController` | Users page (SYS_ADMIN): list the staff users and change their role. | Indirectly, through the services and pages that use it | |
| `WebExceptionHandler` | Error handling for the HTML pages only (the REST API has GlobalExceptionHandler). | Indirectly, through the services and pages that use it | |
| `WebFormat` | Formatting for the success messages that controllers put in flash attributes. | Indirectly, through the services and pages that use it | |
| `WebForms` | Helpers shared by the pages that show a form. | Indirectly, through the services and pages that use it | |
| `WebModelAdvice` | Adds values every web page needs. | Indirectly, through the services and pages that use it | |
| `WebPage` | Every page of the web interface and the roles that may open it. | Indirectly, through the services and pages that use it | |

### `config`

| Class | What the AI generated | How it is tested | Reviewed by (team) |
|---|---|---|---|
| `ActingUser` | Marks a controller parameter (type Long) that receives the id of the acting user. | Indirectly, through the services and pages that use it | |
| `ActingUserArgumentResolver` | Resolves ActingUser parameters: the id of the user the services should check. | Indirectly, through the services and pages that use it | |
| `AppConfig` | Shared beans. | Indirectly, through the services and pages that use it | |
| `BoxManagerUserDetails` | The logged-in user as Spring Security sees it. | `WebPagesWebMvcTest` | |
| `BoxManagerUserDetailsService` | Loads staff users for login (web form and API HTTP Basic). | Indirectly, through the services and pages that use it | |
| `DataLoader` | Loads demo data at startup (in-memory H2, so it is fresh on every run). | Indirectly, through the services and pages that use it | |
| `OpenApiConfig` | Swagger UI setup. | Indirectly, through the services and pages that use it | |
| `SecurityConfig` | Two security setups: /api/ (Postman, Swagger): stateless, no CSRF. | `BookingControllerWebTest`, `WebPagesWebMvcTest` | |
| `WebConfig` | Registers the @ActingUser argument resolver. | Indirectly, through the services and pages that use it | |

### `(root)`

| Class | What the AI generated | How it is tested | Reviewed by (team) |
|---|---|---|---|
| `BoxManagerApplication` | Spring Boot entry point (main method). | Indirectly, through the services and pages that use it | |

### Templates and static files (`src/main/resources`)

| File(s) | What the AI generated | How it is tested | Reviewed by (team) |
|---|---|---|---|
| `templates/fragments/layout.html`, `components.html` | Shared layout (header, menu by role, alerts, footer) and reusable fragments (capacity bar, badges, invoice status) | Every page test renders them | |
| `templates/login.html`, `dashboard.html`, `error*.html` | Login, dashboard, 403/404/error pages | `WebPagesWebMvcTest`, `WebSecurityIntegrationTest` | |
| `templates/members/*`, `memberships/*`, `schedule/*` | Member list/detail/form, sell/upgrade plan, weekly schedule and session form | `MemberAndSchedulePagesIntegrationTest` | |
| `templates/sessions/detail.html` | Session detail: capacity, roster, waitlist, booking and attendance actions | `SessionPageIntegrationTest` | |
| `templates/performance/*`, `billing/*`, `coach-pay/*` | Performance records and forms, invoices and payments, coach pay | `PerformanceBillingCoachPayPagesIntegrationTest`, `WebPagesWebMvcTest` | |
| `templates/audit/*`, `notifications/*`, `users/*` | Audit log, notifications, user roles | `AuditNotificationUserPagesIntegrationTest` | |
| `static/css/boxmanager.css`, `static/images/logo.svg` | Shared stylesheet and logo | Visual check on the running JAR | |
| `application.properties`, `messages.properties` | Configuration (H2, fees, waitlist cap) and form error messages | All integration tests | |

### Documentation

| File | What the AI generated | How it was checked | Reviewed by (team) |
|---|---|---|---|
| `README.md`, `running-instructions.txt` | Build/run steps, accounts, user guide per role, rules, tests | Commands run as written on a clean build | |
| `docs/STUDY_GUIDE.md` | Explanation of every class, rule and the locking approach | Cross-checked against the code | |
| `docs/AI_USAGE_LOG.md` | This file (per-class table generated from the code and the tests) | Test names found automatically | |

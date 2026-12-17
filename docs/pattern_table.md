# CFERS - Pattern Table

One row per pattern, numbered as in the pattern list. Each owner fills in their own rows.
Rows 3 and 4 (P2) are complete. The other rows are placeholders for their owners.

| # | Pattern | Category | Owner | Status |
|---|---------|----------|-------|--------|
| 1 | Abstract Factory | Creational | P1 | done |
| 2 | Proxy | Structural | P1 | done |
| 3 | Builder | Creational | P2 | done |
| 4 | Flyweight (bonus) | Structural | P2 | done |
| 5 | Prototype | Creational | P3 | TODO |
| 6 | Strategy | Behavioral | P4 + P5 | partial (P5 done, P4 TODO) |
| 7 | Decorator | Structural | P5 | done |
| 8 | Adapter | Structural | P6 | TODO |
| 9 | Facade (bonus) | Structural | P6 | TODO |

---

## Row 1 - Abstract Factory (P1)

**Design problem.** Campus accounts belong to five roles (Student, Teaching Assistant, Faculty, Staff, Administrator), and each role requires a matching combination of `Account`, `PermissionSet` (e.g., whether they can edit the catalog or approve bookings), and `EligibilityRules` (daily hour limit, advance booking window, priority weight). Constructing accounts directly with public constructors or mixing parameters by hand risks giving a student faculty booking limits or admin permissions.

**Solution.** A single `RoleFactory` Abstract Factory interface with five concrete implementations (`StudentRoleFactory`, `TeachingAssistantRoleFactory`, `FacultyRoleFactory`, `StaffRoleFactory`, `AdministratorRoleFactory`) produces each consistent family of `Account`, `PermissionSet`, and `EligibilityRules`. The `Account`, `PermissionSet`, and `EligibilityRules` constructors are package-private inside `cfers/accounts/Accounts.java`, so no external caller can instantiate `new Student()` or mix incompatible parts.

| Role in Pattern | Participating Class (`cfers.accounts.Accounts`) |
|---|---|
| Abstract Factory | `RoleFactory` (`createAccount`, `createPermissionSet`, `createEligibilityRules`) |
| Concrete Factories | `StudentRoleFactory`, `TeachingAssistantRoleFactory`, `FacultyRoleFactory`, `StaffRoleFactory`, `AdministratorRoleFactory` |
| Abstract / Family Products | `Account`, `PermissionSet`, `EligibilityRules` |
| Client | `AccountDirectory`, `AccountsAdminPanel`, `DemoDataSeeder`, `S1AbstractFactoryScenario` |

**Scenario.** S1 (`AccountsScenarios.S1AbstractFactoryScenario` in `cfers/demo/AccountsScenarios.java`). Creates one account through each of the five factories, prints its role, permissions, daily/advance limits, and trainings, and verifies that a student never receives faculty limits or admin permissions.

**Benefit.** Guarantees role-consistent permissions and eligibility rules; prevents accidental privilege escalation at compile time via package-private constructors.

**Trade-off.** Adding a new role requires adding a new concrete `RoleFactory` class; role rule values are fixed per factory class unless externalized.

**UML.** `docs/uml/UML-01_accounts_access.mmd`

---

## Row 2 - Proxy (P1)

**Design problem.** Both `InMemoryCatalogService` (P2) and `InMemoryFakeReservationService` (P5/P3) perform domain operations without checking who is logged in, whether their role allows the action, or whether they meet booking limits and training prerequisites. Putting authorization checks inside the real services or duplicating them across Swing panels would tangle business logic with security and risk skipped checks.

**Solution.** `CatalogServiceProxy` implements `Catalog.CatalogService` and `ReservationServiceProxy` implements `Events.ReservationService`. Every GUI screen and demo call goes through these proxies, which read the active `Account` from `SessionContext`, check `PermissionSet` and `EligibilityChecker` rules (daily hour limit, advance window, required trainings), throw a descriptive `SecurityException` naming the failed rule on refusal, and delegate cleanly to the real service on success.

| Role in Pattern | Participating Class |
|---|---|
| Subject | `Catalog.CatalogService`, `Events.ReservationService` |
| Real Subject | `Catalog.InMemoryCatalogService`, `Events.InMemoryFakeReservationService` (wrapped by decorators) |
| Proxy (Protection Proxy) | `Accounts.CatalogServiceProxy`, `Accounts.ReservationServiceProxy` |
| Supporting Policy | `Accounts.SessionContext`, `Accounts.EligibilityChecker` |
| Client | `AccountsScreens`, `CatalogScreens` (via `CatalogService`), `EventsScreens`, `S2ProxyScenario` |

**Why it is a Proxy and not a Decorator.** It guards access and adds no behavior (no logging, no notifications, and no extra side effects—those belong to Decorators).

**Scenario.** S2 (`AccountsScenarios.S2ProxyScenario` in `cfers/demo/AccountsScenarios.java`). Runs the same three operations (add a room, book 3 hours when limit is 2h, book Chemistry Lab without `LAB_SAFETY` training) first as Student and then as Admin. The Student is refused on all three with messages naming `ManageCatalog`, `DailyHourLimit`, and `RequiredTraining (LAB_SAFETY)`; the Admin succeeds on all three.

**Benefit.** Centralizes access control and eligibility enforcement behind the exact service interfaces so no GUI caller can bypass them, keeping the real services clean.

**Trade-off.** Adds an indirection layer and requires every caller to hold the proxy reference rather than the underlying service.

**UML.** `docs/uml/UML-01_accounts_access.mmd`

---

## Row 3 - Builder (P2)

**Design problem.** A room or an equipment item has many attributes (name, type, capacity, features, trainings,
owner, description, hours). Some are required and some optional, and some values are wrong (capacity 0, no name).
A constructor with that many parameters is hard to read, and a half-filled resource must never reach the catalog.
The common types (study room, lab, projector) are also needed again and again with the same settings.

**Solution (as in Lecture 3).** The object is built step by step. The `Room` and `Equipment` constructors are
package-private, so only a builder can create them. The Director knows the order of the steps for each ready-made type.

| Role in Lecture 3 | Lecture example | Our class |
|-------------------|-----------------|-----------|
| Product | `Computer` | `Resource` (`Room`, `Equipment`) |
| Builder | `Builder` (`buildCPU()`, `getResult()`) | `ResourceBuilder` (`buildName()`, `buildCapacity()` ..., `getResult()`) |
| Concrete Builder | `GamingComputerBuilder` | `RoomBuilder`, `EquipmentBuilder` |
| Director | `ComputerDirector.construct(builder)` | `ResourceDirector.constructStudyRoom(builder, ...)`, `constructMeetingRoom`, `constructLab`, `constructProjector` |
| Client | `Main` | `S3BuilderScenario`, `SampleCatalog`, `ResourceEditorDialog` |

All these classes are nested classes in `cfers/catalog/Catalog.java` (section 3), except the client classes.

```java
RoomBuilder builder = new RoomBuilder();
director.constructStudyRoom(builder, "Study Room 101", 4);
Room room = builder.getResult();
```

**Scenario.** S3 (`Scenarios.S3BuilderScenario` in `cfers/demo/Scenarios.java`). The director builds a study room, a lab and a projector. A builder
makes a custom room step by step. Capacity 0 is rejected with "Capacity must be at least 1 (got 0)". Then Science
Complex is closed for maintenance and all 7 rooms and equipment under it show as unavailable, while Engineering Hall is not affected.

**Benefit.** Readable construction, one place that rejects bad input (`getResult()`), no invalid object can exist,
and the ready-made types always get the same settings.

**Trade-off.** More classes than plain constructors. `RoomBuilder` and `EquipmentBuilder` repeat some steps. A builder
is not thread-safe (it starts a fresh product after each `getResult()`).

**UML.** UML-02 (`docs/uml/UML-02_resource_catalog.png`).

**Why not Abstract Factory or Prototype?** The builder makes one complex resource step by step from nothing. An abstract
factory would create a matching set of objects, and a prototype would copy an existing object.

---

## Row 4 - Flyweight (P2, bonus)

**Design problem.** A campus has hundreds of rooms and equipment items. Almost all of them have the same few features
(Projector, Whiteboard, Accessible, Lab Bench) and the same category rules (required trainings, approval route).
Storing a separate copy in every room wastes memory and makes a rule hard to change.

**Solution (as in Lecture 7).** The shared, unchangeable data is kept once in a pool, and each room only points to it.

| Role in Lecture 7 | Lecture example | Our class |
|-------------------|-----------------|-----------|
| Flyweight (shared, immutable) | `BookType` | `ResourceFeature`, `CategoryProfile` |
| Flyweight factory | `BookFactory.getBookType(...)` | `ResourceFeatureFactory.getFeature(name)`, `getProfile(category)` |
| Context (own data + reference to the flyweight) | `Book` | `Resource` (`Room`, `Equipment`) |

| Shared (inside the flyweight) | Stays inside each room |
|-------------------------------|------------------------|
| feature name (Projector ...) | capacity |
| required trainings and approval route of a category | opening hours, maintenance |
| | owner, description, name, location |

Like `BookFactory`, the factory looks the object up in a map and creates it only if it is missing. It is static, as in the lecture.
The flyweight classes have only final fields and a package-private constructor, so nobody else can create or change them.

**Scenario.** S4 (`Scenarios.S4FlyweightScenario` in `cfers/demo/Scenarios.java`). 100 rooms are built with 4 features: 400 requests, but only
4 feature objects exist. `Room 1` and `Room 100` point to the same object (`==`). Changing the capacity or owner of one
room does not change another.

**Benefit.** A few objects instead of hundreds, and a rule such as a training requirement lives in one place.

**Trade-off.** The shared objects must stay immutable, so everything that differs per room must be kept out of them.
The static factory is global state, so the counts printed by S4 include features created earlier in the same program
(for example by `SampleCatalog`). S4 therefore checks "a few" (less than 10) instead of an exact number.

**Fallback (from the plan).** If S4 failed, rooms would hold their own feature lists. S4 passes, so the bonus stays.

**UML.** UML-02.

---

## Row 5 - Prototype (P3)
TODO (P3): design problem, participating classes, scenario S5, benefit / trade-off, UML-03.
Explain why cloning is better than building each booking from scratch.

## Row 6 - Strategy (P4 + P5)

TODO (P4): add the approval-route part (`ApprovalRouteStrategy` etc.) and S6A / UML-04.

**Waitlist-order part (P5).**

**Design problem.** When a booked slot is cancelled or released, multiple users may be waiting on the `Waitlist`. Different campus policies require choosing the next eligible user differently: first-come first-served during normal demand, prioritizing academic roles (Faculty > TA > Staff > Student), or favoring users with fewer recent bookings so popular rooms are shared fairly. Hardcoding `if/else` ordering inside `Waitlist` makes policy changes rigid and impossible to switch cleanly at runtime.

**Solution.** `Waitlist` delegates queue ordering to a `WaitlistOrderStrategy` interface (`order(candidates, context)`), with three concrete strategies: `FifoStrategy`, `RolePriorityStrategy`, and `FairShareStrategy`. Calling `waitlist.setStrategy(...)` swaps the ordering policy live at runtime (both in code and from `WaitlistPanel`'s strategy selector).

| Role in Pattern | Participating Class (`cfers.events.Events`) |
|---|---|
| Strategy | `WaitlistOrderStrategy` |
| Concrete Strategies | `FifoStrategy`, `RolePriorityStrategy`, `FairShareStrategy` |
| Context | `Waitlist` (with `WaitlistContext` for booking counts) |
| Client | `EventsScreens.WaitlistPanel`, `WaitlistReservationService`, `S6BWaitlistStrategyScenario` |

**Scenario.** S6B (`EventsScenarios.S6BWaitlistStrategyScenario` in `cfers/demo/EventsScenarios.java`). Three users (TA with 2 bookings, Faculty with 4 bookings, Student with 0 bookings) join the waitlist in that order. Freeing the slot under each strategy selects a different user every time: TA under `FifoStrategy`, Faculty under `RolePriorityStrategy`, and Student under `FairShareStrategy`, and claiming the offer goes through the decorated `ReservationService`.

**Benefit.** Ordering policies are isolated, testable, and switchable at runtime without modifying `Waitlist`.

**Trade-off.** Adds extra strategy classes and requires passing a `WaitlistContext` so strategies like `FairShareStrategy` can read booking counts.

**UML.** `docs/uml/UML-05_events_waitlist_notifications.mmd` (P5 waitlist part); UML-04 (P4 approval part).

---

## Row 7 - Decorator (P5)

**Design problem.** Reservation lifecycle actions (`book`, `cancel`, `approve`, `reject`, `checkIn`, `releaseNoShow`) trigger multiple cross-cutting behaviors: audit event logging, user inbox notifications, automatic waitlist offers when slots reopen, utilization tracking, and calendar sync. Putting all of these into one monolithic reservation class or subclassing every combination (2^4 subclasses) is unmaintainable and prevents toggling features on or off at runtime.

**Solution.** `ReservationServiceDecorator` implements `Events.ReservationService` and wraps another `ReservationService`, forwarding every call. Concrete decorators add new behaviors before/after delegation: `AuditLogReservationService` (always on, records each state transition once in `EventLog`), `WaitlistReservationService` (offers freed slots to eligible waitlist users), `NotificationReservationService` (delivers `InboxMessage` alerts), plus P6's utilization and calendar-sync decorators built on the same base class.

| Role in Pattern | Participating Class (`cfers.events.Events`) |
|---|---|
| Component | `ReservationService` |
| Concrete Component | `InMemoryFakeReservationService` (or P3's `InMemoryReservationService`) |
| Base Decorator | `ReservationServiceDecorator` |
| Concrete Decorators (P5) | `AuditLogReservationService`, `WaitlistReservationService`, `NotificationReservationService` |
| Client | `DemoDataSeeder`, `AccountsScreens`, `EventsScreens`, `S7DecoratorScenario` |

**Why it is a Decorator and not a Proxy.** It adds new behavior and can be added or removed at runtime (whereas a Proxy only controls access to an existing behavior).

**Scenario.** S7 (`EventsScenarios.S7DecoratorScenario` in `cfers/demo/EventsScenarios.java`). Stacks `AuditLogReservationService` with four switchable layers (Waitlist, Inbox, Utilization, Calendar Sync), cancels a booking, and observes all four reactions; then removes `NotificationReservationService` at runtime, cancels a second booking, and observes only three reactions with zero new inbox messages.

**Benefit.** Keeps core booking/conflict logic minimal while composing orthogonal behaviors dynamically in a clear stack order (`Core -> AuditLog -> Waitlist -> Notification -> Utilization -> CalendarSync`, wrapped outside by `ReservationServiceProxy`).

**Trade-off.** Stack order matters (e.g., `AuditLogReservationService` sits innermost so every approved change is logged once), and removing an inner layer requires rebuilding the outer chain.

**UML.** `docs/uml/UML-05_events_waitlist_notifications.mmd`

## Row 8 - Adapter (P6)
TODO (P6): design problem, participating classes, scenario S8, benefit / trade-off, UML-06.

## Row 9 - Facade (P6, bonus)
TODO (P6): design problem, participating classes, scenario S9, benefit / trade-off, UML-06.

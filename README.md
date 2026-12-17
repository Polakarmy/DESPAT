# CFERS - Campus Facilities & Equipment Reservation System

Design Patterns course project (Java Swing, Java 8 compatible, no external libraries).

**Status of this folder:** P2 (Resource Catalog: Builder + Flyweight) is complete and runnable.
Every other part is three empty files (logic, screens, scenarios, like P2) with an `OWNER` header, ready for its owner to fill in.

## Team map

| Owner | Part | Patterns | Folders (stubs already created) |
|-------|------|----------|---------------------------------|
| P1 | Accounts and access | Abstract Factory, Proxy | `cfers/accounts/Accounts.java`, `cfers/gui/accounts/AccountsScreens.java`, `cfers/demo/AccountsScenarios.java` (`ScenarioRunner`, seeder, S0, S1, S2) |
| **P2** | **Resource catalog (done)** | **Builder, Flyweight (bonus)** | `cfers/catalog/Catalog.java`, `cfers/gui/catalog/CatalogScreens.java`, `cfers/demo/Scenarios.java` |
| P3 | Reservations | Prototype | `cfers/reservations/Reservations.java`, `cfers/gui/reservations/ReservationsScreens.java`, `cfers/demo/ReservationsScenarios.java` (S5) |
| P4 | Approval and check-in | Strategy (approval routes) | `cfers/approval/Approval.java`, `cfers/gui/approval/ApprovalScreens.java`, `cfers/demo/ApprovalScenarios.java` (S6A) |
| P5 | Events, waitlist, notifications | Decorator, Strategy (waitlist order) | `cfers/events/Events.java`, `cfers/gui/events/EventsScreens.java`, `cfers/demo/EventsScenarios.java` (S6B, S7) |
| P6 | Calendar, reports, integration | Adapter, Facade (bonus) | `cfers/bootstrap/Integration.java`, `cfers/gui/main/MainScreens.java`, `cfers/demo/IntegrationScenarios.java` (S8, S9) |

Docs: `docs/pattern_table.md` (rows 3 and 4 done) and `docs/uml/` (UML-02 done, placeholders for 00, 01, 03-06).

## Build and run

Needs a JDK 8 or newer. From this folder:

| | Windows (cmd) | PowerShell | Linux / macOS |
|---|---|---|---|
| Resource catalog window | `run.bat` | `.\run.ps1` | `./run.sh` |
| Scenario S3 (Builder) | `run.bat s3` | `.\run.ps1 s3` | `./run.sh s3` |
| Scenario S4 (Flyweight) | `run.bat s4` | `.\run.ps1 s4` | `./run.sh s4` |

The scripts compile every `cfers/**/*.java` into `out/` (stub files are comment-only and compile to nothing).
Both scenarios print `PASS` or `FAIL` and exit with code 0 or 1. They also have an instance method `public boolean run(PrintStream)`
(`new S3BuilderScenario().run(System.out)`) so P1's `ScenarioRunner` can call them and the "Pattern Demos" menu can show the output.

## What P2 contains (3 files, written like the lectures)

All the classes of P2 are `static` nested classes inside three files, so other code writes `Catalog.CatalogService`, `Catalog.RoomBuilder` and so on
(or `import cfers.catalog.Catalog.CatalogService;`). The class names are the ones in the team plan.

| File | Nested classes | What they are |
|------|----------------|---------------|
| `cfers/catalog/Catalog.java` | **1. The tree:** `CatalogNode`, `Campus`, `Building`, `Floor`, `OperatingHours`, `MaintenancePeriod`, `ResourceCategory` | Campus > Building > Floor > Room > Equipment, a plain parent/child tree. Capacity adds up the children. Hours and maintenance set on a node apply to everything under it. |
| | **2. The service:** `CatalogService`, `InMemoryCatalogService`, `BookedTimeLookup`, `SampleCatalog` | What the screens use (add, remove, rename, hours, maintenance, search). P1's proxy wraps `CatalogService`. `BookedTimeLookup` is implemented by P3's ledger. `SampleCatalog` is the demo campus. |
| | **3. Builder (Lecture 3):** `Resource`, `Room`, `Equipment`, `ResourceBuilder`, `RoomBuilder`, `EquipmentBuilder`, `ResourceDirector` | `buildX()` steps, `getResult()`, and `director.constructX(builder, ...)`. The product constructors are package-private, so only the builders can create resources. |
| | **4. Flyweight (Lecture 7):** `ResourceFeature`, `CategoryProfile`, `ResourceFeatureFactory` | Shared immutable objects and the static pool (`getFeature`, `getProfile`). |
| `cfers/gui/catalog/CatalogScreens.java` | `ResourceBrowserPanel`, `ResourceEditorDialog`, `SearchPanel` | The three screens. `main` opens them in one window. |
| `cfers/demo/Scenarios.java` | `S3BuilderScenario`, `S4FlyweightScenario` | The two scenarios. Each has `public boolean run(PrintStream)`. `main` runs `s3`, `s4` or both. |

## Seams for the rest of the team

- **P1 (Proxy):** wrap `Catalog.CatalogService`. The real class is `Catalog.InMemoryCatalogService`; it does no permission checks. The screens only use the interface,
  and a refused action (an exception) is shown in a message box. `Catalog.SampleCatalog.create()` gives your seeder the demo campus.
- **P3 (reservations):** implement `Catalog.BookedTimeLookup` on your ledger and pass it to `new Catalog.InMemoryCatalogService(campus, lookup)`.
  The search page then shows "Already booked". The catalog uses `LocalDateTime`, not `TimeRange`.
- **P4 (approval):** each resource has `getApprovalRoute()` (a name such as `LabRoute`) and `getRequiredTrainings()`.
- **P6 (bootstrap / main window):** `new CatalogScreens.ResourceBrowserPanel(service)` and `new CatalogScreens.SearchPanel(service)` are normal `JPanel`s you can put in your window.
- **Everyone:** `Catalog.ResourceCategory` (STUDY_ROOM, MEETING_SPACE, LAB, EQUIPMENT) is the category used for rules and routing.

No Singleton is used. `ResourceFeatureFactory` is a static factory exactly like `BookFactory` in Lecture 7 (a static map, no instance to pass around).

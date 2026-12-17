package cfers.demo;

import java.io.PrintStream;
import java.lang.reflect.Method;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import cfers.accounts.Accounts.Account;
import cfers.accounts.Accounts.AccountDirectory;
import cfers.accounts.Accounts.AdministratorRoleFactory;
import cfers.accounts.Accounts.CatalogServiceProxy;
import cfers.accounts.Accounts.EligibilityChecker;
import cfers.accounts.Accounts.FacultyRoleFactory;
import cfers.accounts.Accounts.ReservationServiceProxy;
import cfers.accounts.Accounts.RoleFactory;
import cfers.accounts.Accounts.RoleType;
import cfers.accounts.Accounts.SessionContext;
import cfers.accounts.Accounts.StaffRoleFactory;
import cfers.accounts.Accounts.StudentRoleFactory;
import cfers.accounts.Accounts.TeachingAssistantRoleFactory;
import cfers.catalog.Catalog.Campus;
import cfers.catalog.Catalog.CatalogNode;
import cfers.catalog.Catalog.CatalogService;
import cfers.catalog.Catalog.Floor;
import cfers.catalog.Catalog.InMemoryCatalogService;
import cfers.catalog.Catalog.Resource;
import cfers.catalog.Catalog.ResourceCategory;
import cfers.catalog.Catalog.Room;
import cfers.catalog.Catalog.RoomBuilder;
import cfers.catalog.Catalog.SampleCatalog;
import cfers.events.Events.AuditLogReservationService;
import cfers.events.Events.Booking;
import cfers.events.Events.BookingStatus;
import cfers.events.Events.EventLog;
import cfers.events.Events.Inbox;
import cfers.events.Events.InMemoryFakeReservationService;
import cfers.events.Events.NotificationReservationService;
import cfers.events.Events.ReservationService;
import cfers.events.Events.RolePriorityStrategy;
import cfers.events.Events.Waitlist;
import cfers.events.Events.WaitlistEntry;
import cfers.events.Events.WaitlistReservationService;
import cfers.events.Events.WaitlistStatus;

/**
 * AccountsScenarios - P1's demo support (DemoDataSeeder, ScenarioRunner) and scenarios (S0, S1, S2).
 * Run from CLI: java cfers.demo.AccountsScenarios [all|s0|s1|s2|s3|s4|s5|s6a|s6b|s7|s8|s9]
 */
public class AccountsScenarios {

    public static void main(String[] args) {
        ScenarioRunner.main(args);
    }

    // =====================================================================
    // 1. DEMO DATA SEEDER
    // =====================================================================

    /** Seeds sample accounts (via RoleFactories), campus catalog (P2), bookings, waitlist, and inbox. */
    public static class DemoDataSeeder {

        public static class SeededSystem {
            public final AccountDirectory directory;
            public final SessionContext session;
            public final EligibilityChecker eligibilityChecker;
            public final Campus campus;
            public final CatalogService realCatalog;
            public final CatalogServiceProxy catalogProxy;
            public final EventLog eventLog;
            public final Inbox inbox;
            public final Waitlist waitlist;
            public final InMemoryFakeReservationService coreReservations;
            public final ReservationService decoratedReservations;
            public final ReservationServiceProxy reservationProxy;

            SeededSystem(AccountDirectory directory, SessionContext session, EligibilityChecker eligibilityChecker,
                         Campus campus, CatalogService realCatalog, CatalogServiceProxy catalogProxy,
                         EventLog eventLog, Inbox inbox, Waitlist waitlist,
                         InMemoryFakeReservationService coreReservations, ReservationService decoratedReservations,
                         ReservationServiceProxy reservationProxy) {
                this.directory = directory;
                this.session = session;
                this.eligibilityChecker = eligibilityChecker;
                this.campus = campus;
                this.realCatalog = realCatalog;
                this.catalogProxy = catalogProxy;
                this.eventLog = eventLog;
                this.inbox = inbox;
                this.waitlist = waitlist;
                this.coreReservations = coreReservations;
                this.decoratedReservations = decoratedReservations;
                this.reservationProxy = reservationProxy;
            }
        }

        public static SeededSystem seed() {
            AccountDirectory directory = new AccountDirectory();
            SessionContext session = new SessionContext();
            EligibilityChecker checker = new EligibilityChecker();

            RoleFactory stuFactory = new StudentRoleFactory();
            RoleFactory taFactory = new TeachingAssistantRoleFactory();
            RoleFactory facFactory = new FacultyRoleFactory();
            RoleFactory stfFactory = new StaffRoleFactory();
            RoleFactory admFactory = new AdministratorRoleFactory();

            Account stu1 = directory.register(stuFactory, "stu1", "Ali Hassan", "ali@campus.edu");
            Account stu2 = directory.register(stuFactory, "stu2", "Nour Adel", "nour@campus.edu");
            Account ta1 = directory.register(taFactory, "ta1", "Mona Tarek", "mona@campus.edu");
            Account fac1 = directory.register(facFactory, "fac1", "Dr. Karim Nabil", "karim@campus.edu");
            Account stf1 = directory.register(stfFactory, "stf1", "Omar Saeed", "omar@campus.edu");
            Account adm1 = directory.register(admFactory, "adm1", "Sara Admin", "sara@campus.edu");

            fac1.grantTraining("LAB_SAFETY");
            ta1.grantTraining("AV_EQUIPMENT");
            adm1.grantTraining("LAB_SAFETY");
            adm1.grantTraining("AV_EQUIPMENT");

            EventLog eventLog = new EventLog();
            Inbox inbox = new Inbox();
            Waitlist waitlist = new Waitlist(eventLog);

            InMemoryFakeReservationService core = new InMemoryFakeReservationService();
            AuditLogReservationService audit = new AuditLogReservationService(core, eventLog);
            WaitlistReservationService waitlistLayer = new WaitlistReservationService(audit, waitlist, checker, eventLog);
            NotificationReservationService decorated = new NotificationReservationService(waitlistLayer, inbox);

            Campus campus = SampleCatalog.create();
            CatalogService realCatalog = new InMemoryCatalogService(campus, decorated);
            CatalogServiceProxy catalogProxy = new CatalogServiceProxy(realCatalog, session);
            ReservationServiceProxy reservationProxy = new ReservationServiceProxy(decorated, session, checker);

            // Seed initial bookings on the next weekday so Daily Schedule & Waitlist look populated right away
            LocalDate day = nextWeekday();
            Resource studyA = findResource(campus, "Study Room A");
            Resource meetingE101 = findResource(campus, "Meeting Room E101");
            Resource studyB = findResource(campus, "Study Room B");

            decorated.book(fac1, studyA, LocalDateTime.of(day, LocalTime.of(10, 0)), LocalDateTime.of(day, LocalTime.of(12, 0)));
            decorated.book(stf1, meetingE101, LocalDateTime.of(day, LocalTime.of(10, 0)), LocalDateTime.of(day, LocalTime.of(12, 0)));
            decorated.book(stu2, studyB, LocalDateTime.of(day, LocalTime.of(14, 0)), LocalDateTime.of(day, LocalTime.of(15, 0)));

            // Seed waitlist entries on Study Room A (10:00-12:00)
            waitlist.join(stu1, studyA, LocalDateTime.of(day, LocalTime.of(10, 0)), LocalDateTime.of(day, LocalTime.of(12, 0)));
            waitlist.join(ta1, studyA, LocalDateTime.of(day, LocalTime.of(10, 0)), LocalDateTime.of(day, LocalTime.of(12, 0)));

            inbox.send(stu1.getId(), "Welcome to CFERS", "You are logged in as Student (2h/day limit, 7d advance).");
            inbox.send(adm1.getId(), "Admin Ready", "Full catalog, user, training, and approval controls active.");

            session.login(stu1);

            return new SeededSystem(directory, session, checker, campus, realCatalog, catalogProxy,
                    eventLog, inbox, waitlist, core, decorated, reservationProxy);
        }
    }

    // =====================================================================
    // 2. SCENARIO RUNNER (S0 TO S9)
    // =====================================================================

    /** Runs scenarios S0 to S9 from CLI or from the GUI's "Pattern Demos" menu. */
    public static class ScenarioRunner {
        public static final List<String> ALL_IDS = Arrays.asList(
                "S0", "S1", "S2", "S3", "S4", "S5", "S6A", "S6B", "S7", "S8", "S9"
        );

        public static void main(String[] args) {
            ScenarioRunner runner = new ScenarioRunner();
            String target = args.length == 0 ? "ALL" : args[0].trim().toUpperCase(java.util.Locale.ROOT);
            boolean ok = "ALL".equals(target) ? runner.runAll(System.out) : runner.runOne(target, System.out);
            System.exit(ok ? 0 : 1);
        }

        public boolean runAll(PrintStream out) {
            boolean allOk = true;
            Map<String, String> summary = new LinkedHashMap<>();
            for (String id : ALL_IDS) {
                out.println("------------------------------------------------------------");
                String result = runOneWithStatus(id, out);
                summary.put(id, result);
                if ("FAIL".equals(result)) allOk = false;
                out.println();
            }
            out.println("==================== SCENARIO SUMMARY ====================");
            for (Map.Entry<String, String> e : summary.entrySet()) {
                out.printf("  %-4s : %s%n", e.getKey(), e.getValue());
            }
            return allOk;
        }

        public boolean runOne(String id, PrintStream out) {
            return !"FAIL".equals(runOneWithStatus(id, out));
        }

        public String runOneWithStatus(String rawId, PrintStream out) {
            String id = rawId == null ? "" : rawId.trim().toUpperCase();
            switch (id) {
                case "S0":  return new S0FullStoryScenario().run(out) ? "PASS" : "FAIL";
                case "S1":  return new S1AbstractFactoryScenario().run(out) ? "PASS" : "FAIL";
                case "S2":  return new S2ProxyScenario().run(out) ? "PASS" : "FAIL";
                case "S3":  return new Scenarios.S3BuilderScenario().run(out) ? "PASS" : "FAIL";
                case "S4":  return new Scenarios.S4FlyweightScenario().run(out) ? "PASS" : "FAIL";
                case "S5":  return runReflective(out, "S5", "cfers.demo.ReservationsScenarios$S5PrototypeScenario", "P3");
                case "S6A": return runReflective(out, "S6A", "cfers.demo.ApprovalScenarios$S6AApprovalStrategyScenario", "P4");
                case "S6B": return new EventsScenarios.S6BWaitlistStrategyScenario().run(out) ? "PASS" : "FAIL";
                case "S7":  return new EventsScenarios.S7DecoratorScenario().run(out) ? "PASS" : "FAIL";
                case "S8":  return runReflective(out, "S8", "cfers.demo.IntegrationScenarios$S8AdapterScenario", "P6");
                case "S9":  return runReflective(out, "S9", "cfers.demo.IntegrationScenarios$S9FacadeScenario", "P6");
                default:
                    out.println("Unknown scenario id: " + rawId + " (expected S0..S9)");
                    return "FAIL";
            }
        }

        private static String runReflective(PrintStream out, String id, String className, String owner) {
            try {
                Class<?> cls = Class.forName(className);
                Object instance = cls.getDeclaredConstructor().newInstance();
                Method runMethod = cls.getMethod("run", PrintStream.class);
                boolean ok = (Boolean) runMethod.invoke(instance, out);
                return ok ? "PASS" : "FAIL";
            } catch (ClassNotFoundException ex) {
                out.println("=== " + id + " (" + owner + ") ===");
                out.println("    [SKIP] " + className + " is not implemented yet by " + owner + ".");
                return "SKIP";
            } catch (Exception ex) {
                out.println("=== " + id + " (" + owner + ") ===");
                out.println("    [FAIL] Error running " + className + ": " + ex.getMessage());
                return "FAIL";
            }
        }
    }

    // =====================================================================
    // 3. SCENARIO S1 - ABSTRACT FACTORY
    // =====================================================================

    /**
     * Scenario S1 - Abstract Factory (P1).
     * Creates one account per role via the 5 RoleFactory implementations and prints
     * each account's role, permissions, limits, and trainings.
     */
    public static class S1AbstractFactoryScenario {
        private int failures;

        public boolean run(PrintStream out) {
            failures = 0;
            out.println("=== S1 - ABSTRACT FACTORY (ROLE FACTORIES) ===");

            RoleFactory[] factories = {
                    new StudentRoleFactory(),
                    new TeachingAssistantRoleFactory(),
                    new FacultyRoleFactory(),
                    new StaffRoleFactory(),
                    new AdministratorRoleFactory()
            };

            Account student = null;
            Account faculty = null;
            Account admin = null;

            for (RoleFactory factory : factories) {
                RoleType role = factory.getRoleType();
                Account acc = factory.createAccount(role.name().toLowerCase() + "-1",
                        role.getLabel() + " User", role.name().toLowerCase() + "@campus.edu");
                if (role == RoleType.FACULTY) acc.grantTraining("LAB_SAFETY");
                if (role == RoleType.ADMIN) {
                    acc.grantTraining("LAB_SAFETY");
                    acc.grantTraining("AV_EQUIPMENT");
                }

                out.println("\n  Factory:     " + factory.getClass().getSimpleName());
                out.println("  Role:        " + acc.getRole().getLabel());
                out.println("  Permissions: " + acc.getPermissions().describe());
                out.println("  Limits:      " + acc.getRules().describe());
                out.println("  Trainings:   " + (acc.getCompletedTrainings().isEmpty() ? "-" : acc.getCompletedTrainings()));

                check(out, factory.getClass().getSimpleName() + " creates matching role " + role, acc.getRole() == role);
                if (role == RoleType.STUDENT) student = acc;
                if (role == RoleType.FACULTY) faculty = acc;
                if (role == RoleType.ADMIN) admin = acc;
            }

            check(out, "student limits are strictly lower than faculty limits (never gets faculty limits)",
                    student != null && faculty != null
                            && student.getRules().getDailyHourLimit() < faculty.getRules().getDailyHourLimit()
                            && student.getRules().getAdvanceBookingDays() < faculty.getRules().getAdvanceBookingDays());
            check(out, "student lacks catalog/user admin permissions; admin has them",
                    student != null && admin != null
                            && !student.getPermissions().canManageCatalog()
                            && !student.getPermissions().canManageUsersAndTrainings()
                            && admin.getPermissions().canManageCatalog()
                            && admin.getPermissions().canManageUsersAndTrainings());

            out.println("\nS1 RESULT: " + (failures == 0 ? "PASS" : "FAIL (" + failures + ")"));
            return failures == 0;
        }

        private void check(PrintStream out, String what, boolean ok) {
            if (!ok) failures++;
            out.println("    [" + (ok ? "PASS" : "FAIL") + "] " + what);
        }
    }

    // =====================================================================
    // 4. SCENARIO S2 - PROXY
    // =====================================================================

    /**
     * Scenario S2 - Proxy (P1).
     * Runs the exact same 3 actions as a Student and as an Admin through CatalogServiceProxy
     * and ReservationServiceProxy:
     *   1) Add a resource to the catalog
     *   2) Book 3 hours when the limit is 2 hours
     *   3) Book a lab without LAB_SAFETY training
     * Student is refused on every action (naming the failed rule); Admin succeeds on every action.
     */
    public static class S2ProxyScenario {
        private int failures;

        public boolean run(PrintStream out) {
            failures = 0;
            out.println("=== S2 - PROXY (ACCESS CONTROL & ELIGIBILITY) ===");

            DemoDataSeeder.SeededSystem sys = DemoDataSeeder.seed();
            Account student = sys.directory.findById("stu1");
            Account admin = sys.directory.findById("adm1");

            Floor libFloor1 = findFloor(sys.campus, "Central Library", "Floor 1");
            Resource chemLab = findResource(sys.campus, "Chemistry Lab");
            Resource studyRoomA = findResource(sys.campus, "Study Room A");

            LocalDate day = nextWeekday();
            LocalDateTime threeHrFrom = LocalDateTime.of(day, LocalTime.of(13, 0));
            LocalDateTime threeHrTo = LocalDateTime.of(day, LocalTime.of(16, 0));
            LocalDateTime labFrom = LocalDateTime.of(day, LocalTime.of(9, 0));
            LocalDateTime labTo = LocalDateTime.of(day, LocalTime.of(10, 0));

            // ---- Attempt as Student ----
            out.println("\n[1] Performing the 3 actions as Student (" + student.getName() + ")");
            sys.session.login(student);

            String err1 = expectRefused(out, "Student adds a room via CatalogServiceProxy", () -> {
                RoomBuilder rb = new RoomBuilder();
                rb.buildName("Unauthorized Room");
                rb.buildCategory(ResourceCategory.STUDY_ROOM);
                rb.buildCapacity(4);
                sys.catalogProxy.add(libFloor1, rb.getResult());
            });
            check(out, "refusal names ManageCatalog permission", err1 != null && err1.contains("ManageCatalog"));

            String err2 = expectRefused(out, "Student books 3 hours via ReservationServiceProxy (limit is 2h)", () ->
                    sys.reservationProxy.book(student, studyRoomA, threeHrFrom, threeHrTo));
            check(out, "refusal names DailyHourLimit rule", err2 != null && err2.contains("DailyHourLimit"));

            String err3 = expectRefused(out, "Student books Chemistry Lab without LAB_SAFETY training", () ->
                    sys.reservationProxy.book(student, chemLab, labFrom, labTo));
            check(out, "refusal names RequiredTraining rule (LAB_SAFETY)",
                    err3 != null && err3.contains("RequiredTraining") && err3.contains("LAB_SAFETY"));

            // ---- Attempt as Admin ----
            out.println("\n[2] Performing the exact same 3 actions as Admin (" + admin.getName() + ")");
            sys.session.login(admin);

            RoomBuilder rb = new RoomBuilder();
            rb.buildName("Admin Created Room 109");
            rb.buildCategory(ResourceCategory.STUDY_ROOM);
            rb.buildCapacity(6);
            Room added = rb.getResult();
            sys.catalogProxy.add(libFloor1, added);
            out.println("    ALLOWED -> Added room: " + added.getName() + " under " + libFloor1.getPath());
            check(out, "Admin added resource through CatalogServiceProxy", added.getParent() == libFloor1);

            Booking threeHrBooking = sys.reservationProxy.book(admin, studyRoomA, threeHrFrom, threeHrTo);
            out.println("    ALLOWED -> Booked 3 hours: " + threeHrBooking);
            check(out, "Admin booked 3 hours through ReservationServiceProxy", threeHrBooking.getDurationHours() == 3.0);

            Booking labBooking = sys.reservationProxy.book(admin, chemLab, labFrom, labTo);
            out.println("    ALLOWED -> Booked Chemistry Lab: " + labBooking);
            check(out, "Admin booked Chemistry Lab (has LAB_SAFETY)", labBooking != null);

            out.println("\nS2 RESULT: " + (failures == 0 ? "PASS" : "FAIL (" + failures + ")"));
            return failures == 0;
        }

        private String expectRefused(PrintStream out, String label, Runnable action) {
            try {
                action.run();
                out.println("    UNEXPECTED ALLOW -> " + label);
                return null;
            } catch (SecurityException ex) {
                out.println("    REFUSED -> " + ex.getMessage());
                return ex.getMessage();
            }
        }

        private void check(PrintStream out, String what, boolean ok) {
            if (!ok) failures++;
            out.println("    [" + (ok ? "PASS" : "FAIL") + "] " + what);
        }
    }

    // =====================================================================
    // 5. SCENARIO S0 - FULL STORY (P1 + P2 + P5 END-TO-END)
    // =====================================================================

    /**
     * Scenario S0 - Full Demo Story.
     * Demonstrates account creation (Abstract Factory), access control (Proxy), catalog search (P2),
     * booking lifecycle through Decorators (AuditLog, Waitlist, Inbox), runtime Waitlist strategy switch,
     * and waitlist offer + claim.
     */
    public static class S0FullStoryScenario {
        private int failures;

        public boolean run(PrintStream out) {
            failures = 0;
            out.println("=== S0 - FULL DEMO STORY (P1 + P2 + P5) ===");

            DemoDataSeeder.SeededSystem sys = DemoDataSeeder.seed();
            Account student = sys.directory.findById("stu1");
            Account ta = sys.directory.findById("ta1");
            Account faculty = sys.directory.findById("fac1");
            Account admin = sys.directory.findById("adm1");

            Resource studyA = findResource(sys.campus, "Study Room A");
            Resource studyC = findResource(sys.campus, "Study Room C");
            LocalDate day = nextWeekday();

            out.println("\n[1] Student logs in and searches for free Study Rooms (via CatalogServiceProxy)");
            sys.session.login(student);
            List<Resource> rooms = sys.catalogProxy.search("", ResourceCategory.STUDY_ROOM, 4, false, null);
            List<Resource> freeAt10 = sys.catalogProxy.onlyFree(rooms,
                    LocalDateTime.of(day, LocalTime.of(10, 0)), LocalDateTime.of(day, LocalTime.of(11, 0)));
            out.println("    Found " + rooms.size() + " study rooms, " + freeAt10.size() + " free at 10:00 (Study Room A is booked by Faculty)");
            check(out, "Study Room A is reported as already booked", !freeAt10.contains(studyA));

            out.println("\n[2] Student books Study Room C (09:00-10:00) through ReservationServiceProxy + Decorators");
            Booking stuBooking = sys.reservationProxy.book(student, studyC,
                    LocalDateTime.of(day, LocalTime.of(9, 0)), LocalDateTime.of(day, LocalTime.of(10, 0)));
            out.println("    Created: " + stuBooking);
            check(out, "booking confirmed & inbox notified student",
                    stuBooking.getStatus() == BookingStatus.CONFIRMED
                            && sys.inbox.getMessagesForUser(student.getId()).size() >= 2);

            out.println("\n[3] Waitlist Strategy switched to RolePriority; Faculty cancels Study Room A");
            sys.waitlist.setStrategy(new RolePriorityStrategy());
            Booking facBooking = sys.reservationProxy.getBookingsForUser(faculty.getId()).get(0);
            sys.session.login(faculty);
            sys.reservationProxy.cancel(facBooking.getId(), "Meeting moved online");

            WaitlistEntry taEntry = null;
            for (WaitlistEntry e : sys.waitlist.getEntries()) {
                if (e.getAccount().getId().equals(ta.getId())) taEntry = e;
            }
            out.println("    Waitlist offered Study Room A to TA (" + ta.getName() + "): "
                    + (taEntry != null ? taEntry.getStatus() : "none"));
            check(out, "RolePriority offered freed slot to TA over Student",
                    taEntry != null && taEntry.getStatus() == WaitlistStatus.OFFERED);

            out.println("\n[4] TA claims the offer through ReservationServiceProxy");
            sys.session.login(ta);
            Booking claimed = sys.waitlist.claimOffer(taEntry.getEntryId(), sys.reservationProxy, LocalDateTime.now());
            out.println("    TA claimed offer -> " + claimed);
            check(out, "claimed booking is CONFIRMED", claimed.getStatus() == BookingStatus.CONFIRMED);

            out.println("\n[5] Admin inspects EventLog (" + sys.eventLog.size() + " events recorded)");
            sys.session.login(admin);
            check(out, "EventLog captured full lifecycle", sys.eventLog.size() >= 5);

            out.println("\nS0 RESULT: " + (failures == 0 ? "PASS" : "FAIL (" + failures + ")"));
            return failures == 0;
        }

        private void check(PrintStream out, String what, boolean ok) {
            if (!ok) failures++;
            out.println("    [" + (ok ? "PASS" : "FAIL") + "] " + what);
        }
    }

    // ---- helpers
    private static Floor findFloor(Campus campus, String buildingName, String floorName) {
        for (CatalogNode b : campus.getChildren()) {
            if (b.getName().equals(buildingName)) {
                for (CatalogNode f : b.getChildren()) {
                    if (f.getName().equals(floorName)) return (Floor) f;
                }
            }
        }
        throw new IllegalStateException("Floor not found: " + buildingName + "/" + floorName);
    }

    private static Resource findResource(Campus campus, String name) {
        for (Resource r : campus.getAllResources()) if (r.getName().equals(name)) return r;
        throw new IllegalStateException("Resource not found: " + name);
    }

    private static LocalDate nextWeekday() {
        LocalDate d = LocalDate.now().plusDays(1);
        while (d.getDayOfWeek() == DayOfWeek.FRIDAY || d.getDayOfWeek() == DayOfWeek.SATURDAY || d.getDayOfWeek() == DayOfWeek.SUNDAY) {
            d = d.plusDays(1);
        }
        return d;
    }
}

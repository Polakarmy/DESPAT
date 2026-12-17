package cfers.demo;

import java.io.PrintStream;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;

import cfers.accounts.Accounts.Account;
import cfers.accounts.Accounts.AdministratorRoleFactory;
import cfers.accounts.Accounts.EligibilityChecker;
import cfers.accounts.Accounts.FacultyRoleFactory;
import cfers.accounts.Accounts.RoleFactory;
import cfers.accounts.Accounts.StudentRoleFactory;
import cfers.accounts.Accounts.TeachingAssistantRoleFactory;
import cfers.catalog.Catalog.Campus;
import cfers.catalog.Catalog.Resource;
import cfers.catalog.Catalog.SampleCatalog;
import cfers.events.Events.AuditLogReservationService;
import cfers.events.Events.Booking;
import cfers.events.Events.BookingStatus;
import cfers.events.Events.EventLog;
import cfers.events.Events.FairShareStrategy;
import cfers.events.Events.FifoStrategy;
import cfers.events.Events.Inbox;
import cfers.events.Events.InMemoryFakeReservationService;
import cfers.events.Events.NotificationReservationService;
import cfers.events.Events.ReservationEvent;
import cfers.events.Events.ReservationEventType;
import cfers.events.Events.ReservationService;
import cfers.events.Events.ReservationServiceDecorator;
import cfers.events.Events.RolePriorityStrategy;
import cfers.events.Events.Waitlist;
import cfers.events.Events.WaitlistEntry;
import cfers.events.Events.WaitlistOrderStrategy;
import cfers.events.Events.WaitlistReservationService;
import cfers.events.Events.WaitlistStatus;

/**
 * EventsScenarios - P5's two scenarios: S6BWaitlistStrategyScenario and S7DecoratorScenario.
 * Run from CLI: java cfers.demo.EventsScenarios s6b | s7 | (nothing = both)
 */
public class EventsScenarios {

    public static void main(String[] args) {
        String which = args.length == 0 ? "both" : args[0].toLowerCase();
        boolean ok = true;
        if (which.equals("s6b") || which.equals("both")) ok &= new S6BWaitlistStrategyScenario().run(System.out);
        if (which.equals("s7") || which.equals("both")) ok &= new S7DecoratorScenario().run(System.out);
        System.exit(ok ? 0 : 1);
    }

    // =====================================================================
    // S6B - STRATEGY (WAITLIST ORDER)
    // =====================================================================

    /**
     * Scenario S6B - Waitlist Order Strategy (P5).
     * Three users wait for the same slot. The slot is freed under FIFO, RolePriority,
     * and FairShare strategies at runtime; a different person receives the offer each time.
     */
    public static class S6BWaitlistStrategyScenario {
        private int failures;

        public boolean run(PrintStream out) {
            failures = 0;
            out.println("=== S6B - STRATEGY (WAITLIST ORDER) ===");

            Campus campus = SampleCatalog.create();
            Resource studyRoomA = findResource(campus, "Study Room A");
            Resource studyRoomB = findResource(campus, "Study Room B");
            Resource studyRoomC = findResource(campus, "Study Room C");

            RoleFactory taFactory = new TeachingAssistantRoleFactory();
            RoleFactory facFactory = new FacultyRoleFactory();
            RoleFactory stuFactory = new StudentRoleFactory();
            RoleFactory admFactory = new AdministratorRoleFactory();

            Account holder = admFactory.createAccount("adm-hold", "Admin Holder", "hold@campus.edu");
            Account ta = taFactory.createAccount("ta-1", "Mona (TA)", "mona@campus.edu");
            Account faculty = facFactory.createAccount("fac-1", "Dr. Karim (Faculty)", "karim@campus.edu");
            Account student = stuFactory.createAccount("stu-1", "Ali (Student)", "ali@campus.edu");

            LocalDate day = nextWeekday();
            LocalDateTime slotFrom = LocalDateTime.of(day, LocalTime.of(10, 0));
            LocalDateTime slotTo = LocalDateTime.of(day, LocalTime.of(11, 0));

            // Setup existing bookings so FairShare has clear differences:
            // Student = 0 bookings, TA = 2 bookings, Faculty = 4 bookings.
            // Join order is always: 1st TA, 2nd Faculty, 3rd Student.
            // Expected winners:
            //   FIFO          -> TA (joined 1st)
            //   RolePriority  -> Faculty (highest role: Faculty > TA > Student)
            //   FairShare     -> Student (fewest bookings: 0 < 2 < 4)
            out.println("\n[1] Waiting users & booking history:");
            out.println("    1st to join: " + ta.getName() + " | recent bookings = 2");
            out.println("    2nd to join: " + faculty.getName() + " | recent bookings = 4");
            out.println("    3rd to join: " + student.getName() + " | recent bookings = 0");

            WaitlistOrderStrategy[] strategies = {
                    new FifoStrategy(),
                    new RolePriorityStrategy(),
                    new FairShareStrategy()
            };
            String[] expectedWinners = {ta.getId(), faculty.getId(), student.getId()};
            Resource[] rooms = {studyRoomA, studyRoomB, studyRoomC};
            List<String> actualWinners = new ArrayList<>();

            EventLog log = new EventLog();
            EligibilityChecker checker = new EligibilityChecker();
            InMemoryFakeReservationService core = new InMemoryFakeReservationService();
            Waitlist waitlist = new Waitlist(log);
            WaitlistReservationService decorated = new WaitlistReservationService(
                    new AuditLogReservationService(core, log), waitlist, checker, log);
            decorated.setReferenceDateOverride(LocalDate.now());
            decorated.setClockOverride(LocalDateTime.now());

            // Give TA 2 bookings and Faculty 4 bookings on other days so they remain eligible on `day`
            seedHistoryBookings(decorated, ta, studyRoomA, day.plusDays(1), 2);
            seedHistoryBookings(decorated, faculty, studyRoomB, day.plusDays(1), 4);

            for (int i = 0; i < strategies.length; i++) {
                WaitlistOrderStrategy strategy = strategies[i];
                Resource room = rooms[i];

                Booking occupied = decorated.book(holder, room, slotFrom, slotTo);
                WaitlistEntry eTa = waitlist.join(ta, room, slotFrom, slotTo);
                WaitlistEntry eFac = waitlist.join(faculty, room, slotFrom, slotTo);
                WaitlistEntry eStu = waitlist.join(student, room, slotFrom, slotTo);

                waitlist.setStrategy(strategy);
                out.println("\n[Strategy " + (i + 1) + "] Switched at runtime to: " + strategy.getName());
                out.println("    Queue positions before cancel: TA=#"
                        + waitlist.getPosition(eTa.getEntryId(), uid -> decorated.getBookingsForUser(uid).size())
                        + ", Faculty=#" + waitlist.getPosition(eFac.getEntryId(), uid -> decorated.getBookingsForUser(uid).size())
                        + ", Student=#" + waitlist.getPosition(eStu.getEntryId(), uid -> decorated.getBookingsForUser(uid).size()));

                decorated.cancel(occupied.getId(), "Freed under " + strategy.getName());

                WaitlistEntry offered = findOffered(eTa, eFac, eStu);
                out.println("    Offer sent to: " + (offered == null ? "NONE" : offered.getAccount().getName()
                        + " (" + offered.getEntryId() + ")"));
                check(out, strategy.getName() + " offered slot to expected user",
                        offered != null && offered.getAccount().getId().equals(expectedWinners[i]));
                if (offered != null) actualWinners.add(offered.getAccount().getId());

                // Verify claim passes through decorated ReservationService
                if (offered != null) {
                    Booking claimed = waitlist.claimOffer(offered.getEntryId(), decorated, LocalDateTime.now());
                    out.println("    Claimed via decorated service: " + claimed.getId() + " (" + claimed.getStatus() + ")");
                    check(out, "claim created confirmed booking", claimed.getStatus() == BookingStatus.CONFIRMED);
                }
            }

            boolean allDifferent = actualWinners.size() == 3
                    && !actualWinners.get(0).equals(actualWinners.get(1))
                    && !actualWinners.get(1).equals(actualWinners.get(2))
                    && !actualWinners.get(0).equals(actualWinners.get(2));
            check(out, "a different person received the offer under each of the 3 strategies", allDifferent);

            out.println("\nS6B RESULT: " + (failures == 0 ? "PASS" : "FAIL (" + failures + ")"));
            return failures == 0;
        }

        private static void seedHistoryBookings(ReservationService svc, Account user, Resource r, LocalDate startDay, int count) {
            for (int i = 0; i < count; i++) {
                LocalDate d = startDay.plusDays(i);
                while (d.getDayOfWeek() == DayOfWeek.SATURDAY || d.getDayOfWeek() == DayOfWeek.SUNDAY) d = d.plusDays(1);
                svc.book(user, r, LocalDateTime.of(d, LocalTime.of(14 + (i % 2), 0)),
                        LocalDateTime.of(d, LocalTime.of(15 + (i % 2), 0)));
            }
        }

        private static WaitlistEntry findOffered(WaitlistEntry... candidates) {
            for (WaitlistEntry e : candidates) if (e.getStatus() == WaitlistStatus.OFFERED) return e;
            return null;
        }

        private void check(PrintStream out, String what, boolean ok) {
            if (!ok) failures++;
            out.println("    [" + (ok ? "PASS" : "FAIL") + "] " + what);
        }
    }

    // =====================================================================
    // S7 - DECORATOR
    // =====================================================================

    /**
     * Scenario S7 - Decorator (P5).
     * 1. Stack AuditLog (always on) + 4 switchable layers (Waitlist, Inbox, Utilization, Calendar Sync).
     *    Cancel a booking -> 4 reactions occur.
     * 2. Remove the Inbox layer at runtime, cancel another booking -> 3 reactions occur (0 new inbox messages).
     */
    public static class S7DecoratorScenario {
        private int failures;

        /** Demo utilization decorator built on P5's ReservationServiceDecorator base class (until P6's is merged). */
        private static class UtilizationTrackerDecorator extends ReservationServiceDecorator {
            private final List<String> reactions = new ArrayList<>();

            UtilizationTrackerDecorator(ReservationService wrapped) { super(wrapped); }

            @Override
            public Booking cancel(String bookingId, String reason) {
                Booking b = super.cancel(bookingId, reason);
                String msg = "Utilization updated: released " + b.getDurationHours() + "h on " + b.getResource().getName();
                reactions.add(msg);
                return b;
            }

            List<String> getReactions() { return reactions; }
        }

        /** Demo calendar-sync decorator built on P5's ReservationServiceDecorator base class (until P6's is merged). */
        private static class CalendarSyncTrackerDecorator extends ReservationServiceDecorator {
            private final List<String> reactions = new ArrayList<>();

            CalendarSyncTrackerDecorator(ReservationService wrapped) { super(wrapped); }

            @Override
            public Booking cancel(String bookingId, String reason) {
                Booking b = super.cancel(bookingId, reason);
                String msg = "CalendarSync: removed calendar event for " + b.getId() + " (" + b.getResource().getName() + ")";
                reactions.add(msg);
                return b;
            }

            List<String> getReactions() { return reactions; }
        }

        public boolean run(PrintStream out) {
            failures = 0;
            out.println("=== S7 - DECORATOR (RUNTIME STACKING) ===");

            Campus campus = SampleCatalog.create();
            Resource roomA = findResource(campus, "Study Room A");
            Resource roomB = findResource(campus, "Study Room B");

            Account alice = new StudentRoleFactory().createAccount("stu-alice", "Alice", "alice@campus.edu");
            Account bob = new StudentRoleFactory().createAccount("stu-bob", "Bob", "bob@campus.edu");
            Account carol = new FacultyRoleFactory().createAccount("fac-carol", "Dr. Carol", "carol@campus.edu");

            LocalDate day = nextWeekday();
            LocalDateTime t1From = LocalDateTime.of(day, LocalTime.of(9, 0));
            LocalDateTime t1To = LocalDateTime.of(day, LocalTime.of(10, 0));
            LocalDateTime t2From = LocalDateTime.of(day, LocalTime.of(11, 0));
            LocalDateTime t2To = LocalDateTime.of(day, LocalTime.of(12, 0));

            EventLog eventLog = new EventLog();
            Inbox inbox = new Inbox();
            Waitlist waitlist = new Waitlist(eventLog);
            EligibilityChecker checker = new EligibilityChecker();

            InMemoryFakeReservationService core = new InMemoryFakeReservationService();
            AuditLogReservationService audit = new AuditLogReservationService(core, eventLog);

            // Stack 4 switchable layers on top of AuditLog: Waitlist -> Inbox -> Utilization -> CalendarSync
            WaitlistReservationService waitlistLayer = new WaitlistReservationService(audit, waitlist, checker, eventLog);
            waitlistLayer.setReferenceDateOverride(LocalDate.now());
            NotificationReservationService inboxLayer = new NotificationReservationService(waitlistLayer, inbox);
            UtilizationTrackerDecorator utilizationLayer = new UtilizationTrackerDecorator(inboxLayer);
            CalendarSyncTrackerDecorator fullStack = new CalendarSyncTrackerDecorator(utilizationLayer);

            out.println("\n[1] Stack with 4 switchable layers (Waitlist, Inbox, Utilization, CalendarSync) + AuditLog");
            Booking b1 = fullStack.book(alice, roomA, t1From, t1To);
            Booking b2 = fullStack.book(alice, roomB, t2From, t2To);
            WaitlistEntry w1 = waitlist.join(bob, roomA, t1From, t1To);
            WaitlistEntry w2 = waitlist.join(carol, roomB, t2From, t2To);

            int inboxBeforeCancel1 = inbox.getAllMessages().size();
            int offersBeforeCancel1 = eventLog.countOfType(ReservationEventType.WAITLIST_OFFERED);
            out.println("    Cancelling " + b1.getId() + " (" + roomA.getName() + ")...");
            fullStack.cancel(b1.getId(), "Schedule changed");

            boolean waitlistReacted1 = eventLog.countOfType(ReservationEventType.WAITLIST_OFFERED) == offersBeforeCancel1 + 1
                    && w1.getStatus() == WaitlistStatus.OFFERED;
            boolean inboxReacted1 = inbox.getMessagesForUser(alice.getId()).size() > inboxBeforeCancel1
                    && inbox.getAllMessages().size() == inboxBeforeCancel1 + 1;
            boolean utilReacted1 = utilizationLayer.getReactions().size() == 1;
            boolean calReacted1 = fullStack.getReactions().size() == 1;

            int reactions1 = (waitlistReacted1 ? 1 : 0) + (inboxReacted1 ? 1 : 0) + (utilReacted1 ? 1 : 0) + (calReacted1 ? 1 : 0);
            out.println("    Reaction 1 (Waitlist):     " + (waitlistReacted1 ? "offered " + w1.getEntryId() + " to " + bob.getName() : "none"));
            out.println("    Reaction 2 (Inbox):        " + (inboxReacted1 ? inbox.getAllMessages().get(inbox.getAllMessages().size() - 1).getTitle() : "none"));
            out.println("    Reaction 3 (Utilization):  " + utilizationLayer.getReactions().get(0));
            out.println("    Reaction 4 (CalendarSync): " + fullStack.getReactions().get(0));
            out.println("    Total switchable reactions: " + reactions1);
            check(out, "cancelling with 4 layers triggers all 4 reactions", reactions1 == 4);
            check(out, "AuditLog recorded CANCELLED exactly once for " + b1.getId(),
                    countTypeForBooking(eventLog, b1.getId(), ReservationEventType.CANCELLED) == 1);

            out.println("\n[2] Removing Inbox layer at runtime (3 switchable layers remain: Waitlist, Utilization, CalendarSync)");
            UtilizationTrackerDecorator util3 = new UtilizationTrackerDecorator(waitlistLayer);
            CalendarSyncTrackerDecorator stackWithoutInbox = new CalendarSyncTrackerDecorator(util3);

            int inboxBeforeCancel2 = inbox.getAllMessages().size();
            int offersBeforeCancel2 = eventLog.countOfType(ReservationEventType.WAITLIST_OFFERED);
            out.println("    Cancelling " + b2.getId() + " (" + roomB.getName() + ")...");
            stackWithoutInbox.cancel(b2.getId(), "No longer needed");

            boolean waitlistReacted2 = eventLog.countOfType(ReservationEventType.WAITLIST_OFFERED) == offersBeforeCancel2 + 1
                    && w2.getStatus() == WaitlistStatus.OFFERED;
            boolean inboxReacted2 = inbox.getAllMessages().size() > inboxBeforeCancel2;
            boolean utilReacted2 = util3.getReactions().size() == 1;
            boolean calReacted2 = stackWithoutInbox.getReactions().size() == 1;

            int reactions2 = (waitlistReacted2 ? 1 : 0) + (inboxReacted2 ? 1 : 0) + (utilReacted2 ? 1 : 0) + (calReacted2 ? 1 : 0);
            out.println("    Reaction 1 (Waitlist):     " + (waitlistReacted2 ? "offered " + w2.getEntryId() + " to " + carol.getName() : "none"));
            out.println("    Inbox reaction:            " + (inboxReacted2 ? "SENT (unexpected)" : "NONE (layer removed)"));
            out.println("    Reaction 2 (Utilization):  " + util3.getReactions().get(0));
            out.println("    Reaction 3 (CalendarSync): " + stackWithoutInbox.getReactions().get(0));
            out.println("    Total switchable reactions: " + reactions2);
            check(out, "cancelling after removing Inbox layer triggers 3 reactions (not 4)", reactions2 == 3 && !inboxReacted2);
            check(out, "AuditLog recorded CANCELLED exactly once for " + b2.getId(),
                    countTypeForBooking(eventLog, b2.getId(), ReservationEventType.CANCELLED) == 1);

            out.println("\nS7 RESULT: " + (failures == 0 ? "PASS" : "FAIL (" + failures + ")"));
            return failures == 0;
        }

        private static int countTypeForBooking(EventLog log, String bookingId, ReservationEventType type) {
            int count = 0;
            for (ReservationEvent e : log.getEventsForBooking(bookingId)) if (e.getType() == type) count++;
            return count;
        }

        private void check(PrintStream out, String what, boolean ok) {
            if (!ok) failures++;
            out.println("    [" + (ok ? "PASS" : "FAIL") + "] " + what);
        }
    }

    static Resource findResource(Campus campus, String name) {
        for (Resource r : campus.getAllResources()) {
            if (r.getName().equals(name)) return r;
        }
        throw new IllegalStateException("Resource not found: " + name);
    }

    static LocalDate nextWeekday() {
        LocalDate d = LocalDate.now().plusDays(1);
        while (d.getDayOfWeek() == DayOfWeek.FRIDAY || d.getDayOfWeek() == DayOfWeek.SATURDAY || d.getDayOfWeek() == DayOfWeek.SUNDAY) {
            d = d.plusDays(1);
        }
        return d;
    }
}

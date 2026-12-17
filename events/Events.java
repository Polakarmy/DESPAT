package cfers.events;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import cfers.accounts.Accounts.Account;
import cfers.accounts.Accounts.EligibilityChecker;
import cfers.catalog.Catalog.BookedTimeLookup;
import cfers.catalog.Catalog.CatalogService;
import cfers.catalog.Catalog.Resource;

/**
 * Events - P5 (Events, Waitlist and Notifications: Decorator + Strategy for waitlist order).
 * Every class is a public static nested class inside Events (Events.ReservationServiceDecorator, Events.Waitlist, ...).
 */
public class Events {

    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    // ===== 1. THE EVENTS =====

    /** Types of reservation lifecycle and waitlist events. */
    public enum ReservationEventType {
        BOOKED,
        CANCELLED,
        SLOT_RELEASED,
        NO_SHOW,
        APPROVED,
        REJECTED,
        CHECKED_IN,
        WAITLIST_JOINED,
        WAITLIST_OFFERED,
        WAITLIST_CLAIMED
    }

    /** Immutable record of one state change or waitlist reaction. */
    public static class ReservationEvent {
        private static int nextId = 1;

        private final int id = nextId++;
        private final ReservationEventType type;
        private final LocalDateTime timestamp;
        private final String bookingId;
        private final Resource resource;
        private final String userId;
        private final String userName;
        private final LocalDateTime from;
        private final LocalDateTime to;
        private final String details;

        public ReservationEvent(ReservationEventType type, LocalDateTime timestamp, String bookingId,
                                Resource resource, String userId, String userName,
                                LocalDateTime from, LocalDateTime to, String details) {
            this.type = type;
            this.timestamp = timestamp == null ? LocalDateTime.now() : timestamp;
            this.bookingId = bookingId;
            this.resource = resource;
            this.userId = userId;
            this.userName = userName;
            this.from = from;
            this.to = to;
            this.details = details == null ? "" : details;
        }

        public int getId() { return id; }
        public ReservationEventType getType() { return type; }
        public LocalDateTime getTimestamp() { return timestamp; }
        public String getBookingId() { return bookingId; }
        public Resource getResource() { return resource; }
        public String getUserId() { return userId; }
        public String getUserName() { return userName; }
        public LocalDateTime getFrom() { return from; }
        public LocalDateTime getTo() { return to; }
        public String getDetails() { return details; }

        @Override
        public String toString() {
            String res = resource == null ? "-" : resource.getName();
            return String.format("#%d [%s] %s | %s | user=%s | %s",
                    id, type, res, bookingId == null ? "-" : bookingId, userName == null ? "-" : userName, details);
        }
    }

    /** Append-only event log used by AuditLogReservationService and scenarios. */
    public static class EventLog {
        private final List<ReservationEvent> events = new ArrayList<>();
        private final List<Runnable> listeners = new ArrayList<>();

        public void record(ReservationEvent event) {
            if (event != null) {
                events.add(event);
                notifyListeners();
            }
        }

        public List<ReservationEvent> getEvents() {
            return Collections.unmodifiableList(new ArrayList<>(events));
        }

        public List<ReservationEvent> getEventsForBooking(String bookingId) {
            List<ReservationEvent> out = new ArrayList<>();
            for (ReservationEvent e : events) {
                if (Objects.equals(bookingId, e.getBookingId())) out.add(e);
            }
            return out;
        }

        public int countOfType(ReservationEventType type) {
            int n = 0;
            for (ReservationEvent e : events) if (e.getType() == type) n++;
            return n;
        }

        public int size() { return events.size(); }

        public void clear() {
            events.clear();
            notifyListeners();
        }

        public void addChangeListener(Runnable listener) {
            if (listener != null) listeners.add(listener);
        }

        private void notifyListeners() {
            for (Runnable r : listeners) r.run();
        }
    }

    // ===== 2. RESERVATION MODEL, IN-MEMORY FAKE & DECORATOR =====

    /** Lifecycle status of a reservation. */
    public enum BookingStatus {
        CONFIRMED,
        PENDING_APPROVAL,
        CANCELLED,
        CHECKED_IN,
        NO_SHOW,
        REJECTED
    }

    /** Lightweight reservation record shared across P1 (Proxy) and P5 (Decorators / Schedule). */
    public static class Booking {
        private final String id;
        private final Account account;
        private final Resource resource;
        private final LocalDateTime from;
        private final LocalDateTime to;
        private BookingStatus status;
        private final LocalDateTime createdAt;
        private String note = "";

        public Booking(String id, Account account, Resource resource, LocalDateTime from, LocalDateTime to,
                       BookingStatus status, LocalDateTime createdAt) {
            this.id = id;
            this.account = account;
            this.resource = resource;
            this.from = from;
            this.to = to;
            this.status = status;
            this.createdAt = createdAt;
        }

        public String getId() { return id; }
        public Account getAccount() { return account; }
        public String getUserId() { return account.getId(); }
        public String getUserName() { return account.getName(); }
        public Resource getResource() { return resource; }
        public LocalDateTime getFrom() { return from; }
        public LocalDateTime getTo() { return to; }
        public BookingStatus getStatus() { return status; }
        public LocalDateTime getCreatedAt() { return createdAt; }
        public String getNote() { return note; }

        public void setStatus(BookingStatus status) { this.status = status; }
        public void setNote(String note) { this.note = note == null ? "" : note; }

        public boolean holdsSlot() {
            return status == BookingStatus.CONFIRMED || status == BookingStatus.PENDING_APPROVAL || status == BookingStatus.CHECKED_IN;
        }

        public boolean overlaps(LocalDateTime qFrom, LocalDateTime qTo) {
            return from.isBefore(qTo) && qFrom.isBefore(to);
        }

        public double getDurationHours() {
            return Duration.between(from, to).toMinutes() / 60.0;
        }

        @Override
        public String toString() {
            return id + " [" + status + "] " + resource.getName() + " " + from.format(TIME_FMT)
                    + ".." + to.toLocalTime() + " (" + account.getName() + ")";
        }
    }

    /**
     * ReservationService - core service contract wrapped by P1's ReservationServiceProxy
     * and P5/P6's ReservationServiceDecorator layers. Extends BookedTimeLookup so it plugs
     * directly into P2's InMemoryCatalogService.
     */
    public interface ReservationService extends BookedTimeLookup {
        Booking book(Account account, Resource resource, LocalDateTime from, LocalDateTime to);
        Booking cancel(String bookingId, String reason);
        Booking approve(String bookingId);
        Booking reject(String bookingId, String reason);
        Booking checkIn(String bookingId);
        Booking releaseNoShow(String bookingId);

        Booking getBooking(String bookingId);
        List<Booking> getAllBookings();
        List<Booking> getBookingsForResource(Resource resource);
        List<Booking> getBookingsForUser(String userId);
        double getBookedHoursForDay(String userId, LocalDate day);
    }

    /**
     * InMemoryFakeReservationService - in-memory implementation of ReservationService
     * used as the core component beneath P5's decorators until P3's full ledger is merged.
     * Enforces time-overlap conflicts and catalog operating hours/maintenance closures.
     */
    public static class InMemoryFakeReservationService implements ReservationService {
        private int nextSeq = 1;
        private final Map<String, Booking> bookings = new LinkedHashMap<>();
        private final List<Runnable> listeners = new ArrayList<>();

        public void addChangeListener(Runnable listener) {
            if (listener != null) listeners.add(listener);
        }

        private void notifyListeners() {
            for (Runnable r : listeners) r.run();
        }

        @Override
        public Booking book(Account account, Resource resource, LocalDateTime from, LocalDateTime to) {
            if (account == null) throw new IllegalArgumentException("Account is required");
            if (resource == null) throw new IllegalArgumentException("Resource is required");
            if (from == null || to == null || !to.isAfter(from))
                throw new IllegalArgumentException("End time must be after start time");

            String unavailable = resource.getUnavailableReason(from, to);
            if (unavailable != null) {
                throw new IllegalStateException("Resource unavailable: " + unavailable);
            }
            if (isBooked(resource, from, to)) {
                throw new IllegalStateException("Conflict: " + resource.getName() + " is already booked during "
                        + from.format(TIME_FMT) + " - " + to.toLocalTime());
            }

            BookingStatus initialStatus = "NoApprovalRoute".equals(resource.getApprovalRoute())
                    ? BookingStatus.CONFIRMED
                    : BookingStatus.PENDING_APPROVAL;
            String id = "RES-" + (nextSeq++);
            Booking b = new Booking(id, account, resource, from, to, initialStatus, LocalDateTime.now());
            bookings.put(id, b);
            notifyListeners();
            return b;
        }

        @Override
        public Booking cancel(String bookingId, String reason) {
            Booking b = requireBooking(bookingId);
            if (!b.holdsSlot()) {
                throw new IllegalStateException("Booking " + bookingId + " is already " + b.getStatus());
            }
            b.setStatus(BookingStatus.CANCELLED);
            b.setNote(reason == null || reason.trim().isEmpty() ? "Cancelled by user" : reason.trim());
            notifyListeners();
            return b;
        }

        @Override
        public Booking approve(String bookingId) {
            Booking b = requireBooking(bookingId);
            if (b.getStatus() != BookingStatus.PENDING_APPROVAL) {
                throw new IllegalStateException("Booking " + bookingId + " is not pending approval");
            }
            b.setStatus(BookingStatus.CONFIRMED);
            notifyListeners();
            return b;
        }

        @Override
        public Booking reject(String bookingId, String reason) {
            Booking b = requireBooking(bookingId);
            if (b.getStatus() != BookingStatus.PENDING_APPROVAL) {
                throw new IllegalStateException("Booking " + bookingId + " is not pending approval");
            }
            b.setStatus(BookingStatus.REJECTED);
            b.setNote(reason == null ? "Rejected" : reason);
            notifyListeners();
            return b;
        }

        @Override
        public Booking checkIn(String bookingId) {
            Booking b = requireBooking(bookingId);
            if (b.getStatus() != BookingStatus.CONFIRMED) {
                throw new IllegalStateException("Only confirmed bookings can check in (current: " + b.getStatus() + ")");
            }
            b.setStatus(BookingStatus.CHECKED_IN);
            notifyListeners();
            return b;
        }

        @Override
        public Booking releaseNoShow(String bookingId) {
            Booking b = requireBooking(bookingId);
            if (b.getStatus() != BookingStatus.CONFIRMED) {
                throw new IllegalStateException("Only confirmed bookings can be released as no-show");
            }
            b.setStatus(BookingStatus.NO_SHOW);
            b.setNote("Released due to no-show");
            notifyListeners();
            return b;
        }

        private Booking requireBooking(String bookingId) {
            Booking b = bookings.get(bookingId);
            if (b == null) throw new IllegalArgumentException("Unknown booking: " + bookingId);
            return b;
        }

        @Override public Booking getBooking(String bookingId) { return bookings.get(bookingId); }

        @Override
        public List<Booking> getAllBookings() {
            return Collections.unmodifiableList(new ArrayList<>(bookings.values()));
        }

        @Override
        public List<Booking> getBookingsForResource(Resource resource) {
            List<Booking> out = new ArrayList<>();
            if (resource == null) return out;
            for (Booking b : bookings.values()) {
                if (b.getResource().getId() == resource.getId()) out.add(b);
            }
            return out;
        }

        @Override
        public List<Booking> getBookingsForUser(String userId) {
            List<Booking> out = new ArrayList<>();
            for (Booking b : bookings.values()) {
                if (Objects.equals(userId, b.getUserId())) out.add(b);
            }
            return out;
        }

        @Override
        public double getBookedHoursForDay(String userId, LocalDate day) {
            double total = 0.0;
            for (Booking b : bookings.values()) {
                if (Objects.equals(userId, b.getUserId()) && b.holdsSlot() && b.getFrom().toLocalDate().equals(day)) {
                    total += b.getDurationHours();
                }
            }
            return total;
        }

        @Override
        public boolean isBooked(Resource resource, LocalDateTime from, LocalDateTime to) {
            if (resource == null) return false;
            for (Booking b : bookings.values()) {
                if (b.getResource().getId() == resource.getId() && b.holdsSlot() && b.overlaps(from, to)) {
                    return true;
                }
            }
            return false;
        }
    }

    /**
     * ReservationServiceDecorator - Pattern: Decorator base class.
     * Wraps a ReservationService, delegates every call, and lets subclasses add runtime behavior.
     */
    public abstract static class ReservationServiceDecorator implements ReservationService {
        protected final ReservationService wrapped;

        protected ReservationServiceDecorator(ReservationService wrapped) {
            if (wrapped == null) throw new IllegalArgumentException("Wrapped ReservationService is required");
            this.wrapped = wrapped;
        }

        public ReservationService getWrapped() { return wrapped; }

        @Override public Booking book(Account account, Resource resource, LocalDateTime from, LocalDateTime to) { return wrapped.book(account, resource, from, to); }
        @Override public Booking cancel(String bookingId, String reason) { return wrapped.cancel(bookingId, reason); }
        @Override public Booking approve(String bookingId) { return wrapped.approve(bookingId); }
        @Override public Booking reject(String bookingId, String reason) { return wrapped.reject(bookingId, reason); }
        @Override public Booking checkIn(String bookingId) { return wrapped.checkIn(bookingId); }
        @Override public Booking releaseNoShow(String bookingId) { return wrapped.releaseNoShow(bookingId); }

        @Override public Booking getBooking(String bookingId) { return wrapped.getBooking(bookingId); }
        @Override public List<Booking> getAllBookings() { return wrapped.getAllBookings(); }
        @Override public List<Booking> getBookingsForResource(Resource resource) { return wrapped.getBookingsForResource(resource); }
        @Override public List<Booking> getBookingsForUser(String userId) { return wrapped.getBookingsForUser(userId); }
        @Override public double getBookedHoursForDay(String userId, LocalDate day) { return wrapped.getBookedHoursForDay(userId, day); }
        @Override public boolean isBooked(Resource resource, LocalDateTime from, LocalDateTime to) { return wrapped.isBooked(resource, from, to); }
    }

    /**
     * AuditLogReservationService - Concrete Decorator (always on).
     * Records every state change in EventLog exactly once (innermost layer above core).
     */
    public static class AuditLogReservationService extends ReservationServiceDecorator {
        private final EventLog eventLog;

        public AuditLogReservationService(ReservationService wrapped, EventLog eventLog) {
            super(wrapped);
            this.eventLog = eventLog;
        }

        public EventLog getEventLog() { return eventLog; }

        @Override
        public Booking book(Account account, Resource resource, LocalDateTime from, LocalDateTime to) {
            Booking b = super.book(account, resource, from, to);
            log(ReservationEventType.BOOKED, b, "Booking created (" + b.getStatus() + ")");
            return b;
        }

        @Override
        public Booking cancel(String bookingId, String reason) {
            Booking b = super.cancel(bookingId, reason);
            log(ReservationEventType.CANCELLED, b, "Cancelled: " + b.getNote());
            log(ReservationEventType.SLOT_RELEASED, b, "Slot freed after cancellation");
            return b;
        }

        @Override
        public Booking approve(String bookingId) {
            Booking b = super.approve(bookingId);
            log(ReservationEventType.APPROVED, b, "Booking approved");
            return b;
        }

        @Override
        public Booking reject(String bookingId, String reason) {
            Booking b = super.reject(bookingId, reason);
            log(ReservationEventType.REJECTED, b, "Rejected: " + b.getNote());
            log(ReservationEventType.SLOT_RELEASED, b, "Slot freed after rejection");
            return b;
        }

        @Override
        public Booking checkIn(String bookingId) {
            Booking b = super.checkIn(bookingId);
            log(ReservationEventType.CHECKED_IN, b, "User checked in");
            return b;
        }

        @Override
        public Booking releaseNoShow(String bookingId) {
            Booking b = super.releaseNoShow(bookingId);
            log(ReservationEventType.NO_SHOW, b, "Marked as no-show");
            log(ReservationEventType.SLOT_RELEASED, b, "Slot released after no-show");
            return b;
        }

        private void log(ReservationEventType type, Booking b, String details) {
            eventLog.record(new ReservationEvent(type, LocalDateTime.now(), b.getId(), b.getResource(),
                    b.getUserId(), b.getUserName(), b.getFrom(), b.getTo(), details));
        }
    }

    /**
     * NotificationReservationService - Concrete Decorator (switchable at runtime).
     * Puts messages into the user's Inbox when booking lifecycle changes occur.
     */
    public static class NotificationReservationService extends ReservationServiceDecorator {
        private final Inbox inbox;

        public NotificationReservationService(ReservationService wrapped, Inbox inbox) {
            super(wrapped);
            this.inbox = inbox;
        }

        @Override
        public Booking book(Account account, Resource resource, LocalDateTime from, LocalDateTime to) {
            Booking b = super.book(account, resource, from, to);
            inbox.send(b.getUserId(), "Reservation " + b.getStatus(),
                    b.getId() + " for " + b.getResource().getName() + " at " + b.getFrom().format(TIME_FMT));
            return b;
        }

        @Override
        public Booking cancel(String bookingId, String reason) {
            Booking b = super.cancel(bookingId, reason);
            inbox.send(b.getUserId(), "Reservation Cancelled",
                    b.getId() + " (" + b.getResource().getName() + ") cancelled: " + b.getNote());
            return b;
        }

        @Override
        public Booking approve(String bookingId) {
            Booking b = super.approve(bookingId);
            inbox.send(b.getUserId(), "Reservation Approved",
                    b.getId() + " (" + b.getResource().getName() + ") is now CONFIRMED.");
            return b;
        }

        @Override
        public Booking reject(String bookingId, String reason) {
            Booking b = super.reject(bookingId, reason);
            inbox.send(b.getUserId(), "Reservation Rejected",
                    b.getId() + " (" + b.getResource().getName() + ") rejected: " + b.getNote());
            return b;
        }

        @Override
        public Booking releaseNoShow(String bookingId) {
            Booking b = super.releaseNoShow(bookingId);
            inbox.send(b.getUserId(), "Reservation Released (No-Show)",
                    b.getId() + " (" + b.getResource().getName() + ") was released due to no-show.");
            return b;
        }
    }

    /**
     * WaitlistReservationService - Concrete Decorator (switchable at runtime).
     * When a slot is freed (cancel, reject, no-show), offers the slot to the next eligible user on the Waitlist.
     */
    public static class WaitlistReservationService extends ReservationServiceDecorator {
        private final Waitlist waitlist;
        private final EligibilityChecker eligibilityChecker;
        private final EventLog eventLog;
        private final int claimWindowMinutes;
        private LocalDate referenceDateOverride;
        private LocalDateTime clockOverride;

        public WaitlistReservationService(ReservationService wrapped, Waitlist waitlist,
                                          EligibilityChecker eligibilityChecker, EventLog eventLog) {
            this(wrapped, waitlist, eligibilityChecker, eventLog, 30);
        }

        public WaitlistReservationService(ReservationService wrapped, Waitlist waitlist,
                                          EligibilityChecker eligibilityChecker, EventLog eventLog, int claimWindowMinutes) {
            super(wrapped);
            this.waitlist = waitlist;
            this.eligibilityChecker = eligibilityChecker;
            this.eventLog = eventLog;
            this.claimWindowMinutes = claimWindowMinutes;
        }

        public void setReferenceDateOverride(LocalDate date) { this.referenceDateOverride = date; }
        public void setClockOverride(LocalDateTime now) { this.clockOverride = now; }

        @Override
        public Booking cancel(String bookingId, String reason) {
            Booking b = super.cancel(bookingId, reason);
            offerNextForFreedBooking(b);
            return b;
        }

        @Override
        public Booking reject(String bookingId, String reason) {
            Booking b = super.reject(bookingId, reason);
            offerNextForFreedBooking(b);
            return b;
        }

        @Override
        public Booking releaseNoShow(String bookingId) {
            Booking b = super.releaseNoShow(bookingId);
            offerNextForFreedBooking(b);
            return b;
        }

        private void offerNextForFreedBooking(Booking freed) {
            LocalDateTime now = clockOverride != null ? clockOverride : LocalDateTime.now();
            LocalDate refDate = referenceDateOverride != null ? referenceDateOverride : now.toLocalDate();
            WaitlistEntry offered = waitlist.offerNextEligible(
                    freed.getResource(), freed.getFrom(), freed.getTo(),
                    eligibilityChecker,
                    userId -> getBookingsForUser(userId).size(),
                    refDate, now, claimWindowMinutes);
            if (offered != null && eventLog != null) {
                eventLog.record(new ReservationEvent(
                        ReservationEventType.WAITLIST_OFFERED, now, freed.getId(), freed.getResource(),
                        offered.getAccount().getId(), offered.getAccount().getName(),
                        offered.getFrom(), offered.getTo(),
                        "Offered to " + offered.getAccount().getName() + " via " + waitlist.getStrategy().getName()
                                + " (claim by " + offered.getOfferExpiresAt().format(TIME_FMT) + ")"));
            }
        }
    }

    // ===== 3. PATTERN: STRATEGY (Waitlist order) + WAITLIST MODEL =====

    /** WaitlistEntry status. */
    public enum WaitlistStatus {
        WAITING,
        OFFERED,
        CLAIMED,
        EXPIRED,
        LEFT
    }

    /** Context exposed to WaitlistOrderStrategy implementations (e.g., booking history counts for FairShare). */
    public interface WaitlistContext {
        int getBookingCount(String userId);
    }

    /** One user waiting for a specific resource and time range. */
    public static class WaitlistEntry {
        private final String entryId;
        private final Account account;
        private final Resource resource;
        private final LocalDateTime from;
        private final LocalDateTime to;
        private final long sequence;
        private final LocalDateTime joinedAt;
        private WaitlistStatus status = WaitlistStatus.WAITING;
        private LocalDateTime offerExpiresAt;
        private String note = "";

        public WaitlistEntry(String entryId, Account account, Resource resource, LocalDateTime from, LocalDateTime to,
                             long sequence, LocalDateTime joinedAt) {
            this.entryId = entryId;
            this.account = account;
            this.resource = resource;
            this.from = from;
            this.to = to;
            this.sequence = sequence;
            this.joinedAt = joinedAt;
        }

        public String getEntryId() { return entryId; }
        public Account getAccount() { return account; }
        public Resource getResource() { return resource; }
        public LocalDateTime getFrom() { return from; }
        public LocalDateTime getTo() { return to; }
        public long getSequence() { return sequence; }
        public LocalDateTime getJoinedAt() { return joinedAt; }
        public WaitlistStatus getStatus() { return status; }
        public LocalDateTime getOfferExpiresAt() { return offerExpiresAt; }
        public String getNote() { return note; }

        void setStatus(WaitlistStatus status) { this.status = status; }
        void setOfferExpiresAt(LocalDateTime offerExpiresAt) { this.offerExpiresAt = offerExpiresAt; }
        void setNote(String note) { this.note = note == null ? "" : note; }
    }

    /** WaitlistOrderStrategy - Pattern: Strategy for ordering waitlist candidates. Switchable at runtime. */
    public interface WaitlistOrderStrategy {
        String getName();
        List<WaitlistEntry> order(List<WaitlistEntry> candidates, WaitlistContext context);
    }

    /** FifoStrategy - first come, first served by arrival sequence. */
    public static class FifoStrategy implements WaitlistOrderStrategy {
        @Override public String getName() { return "FIFO (First-Come, First-Served)"; }

        @Override
        public List<WaitlistEntry> order(List<WaitlistEntry> candidates, WaitlistContext context) {
            List<WaitlistEntry> sorted = new ArrayList<>(candidates);
            sorted.sort(Comparator.comparingLong(WaitlistEntry::getSequence));
            return sorted;
        }
    }

    /** RolePriorityStrategy - orders by role priority weight descending (Admin > Faculty > TA > Staff > Student), then FIFO. */
    public static class RolePriorityStrategy implements WaitlistOrderStrategy {
        @Override public String getName() { return "Role Priority"; }

        @Override
        public List<WaitlistEntry> order(List<WaitlistEntry> candidates, WaitlistContext context) {
            List<WaitlistEntry> sorted = new ArrayList<>(candidates);
            sorted.sort(Comparator
                    .comparingInt((WaitlistEntry e) -> e.getAccount().getRules().getPriorityWeight()).reversed()
                    .thenComparingLong(WaitlistEntry::getSequence));
            return sorted;
        }
    }

    /** FairShareStrategy - orders by fewest recent/active bookings ascending, then FIFO. */
    public static class FairShareStrategy implements WaitlistOrderStrategy {
        @Override public String getName() { return "Fair Share (Fewest Bookings First)"; }

        @Override
        public List<WaitlistEntry> order(List<WaitlistEntry> candidates, WaitlistContext context) {
            List<WaitlistEntry> sorted = new ArrayList<>(candidates);
            sorted.sort(Comparator
                    .comparingInt((WaitlistEntry e) -> context == null ? 0 : context.getBookingCount(e.getAccount().getId()))
                    .thenComparingLong(WaitlistEntry::getSequence));
            return sorted;
        }
    }

    /**
     * Waitlist - manages waitlist entries, position calculation, eligibility-checked offers,
     * claim window expiration, and claiming through the decorated ReservationService.
     */
    public static class Waitlist {
        private int nextId = 1;
        private long nextSeq = 1;
        private final List<WaitlistEntry> entries = new ArrayList<>();
        private WaitlistOrderStrategy strategy = new FifoStrategy();
        private final EventLog eventLog;
        private final List<Runnable> listeners = new ArrayList<>();

        public Waitlist() { this(null); }

        public Waitlist(EventLog eventLog) {
            this.eventLog = eventLog;
        }

        public void addChangeListener(Runnable listener) {
            if (listener != null) listeners.add(listener);
        }

        private void notifyListeners() {
            for (Runnable r : listeners) r.run();
        }

        public WaitlistOrderStrategy getStrategy() { return strategy; }

        public void setStrategy(WaitlistOrderStrategy strategy) {
            if (strategy == null) throw new IllegalArgumentException("Strategy cannot be null");
            this.strategy = strategy;
            notifyListeners();
        }

        public WaitlistEntry join(Account account, Resource resource, LocalDateTime from, LocalDateTime to) {
            if (account == null) throw new IllegalArgumentException("Account is required");
            if (resource == null) throw new IllegalArgumentException("Resource is required");
            if (from == null || to == null || !to.isAfter(from))
                throw new IllegalArgumentException("End time must be after start time");
            for (WaitlistEntry e : entries) {
                if (e.getStatus() == WaitlistStatus.WAITING
                        && e.getAccount().getId().equals(account.getId())
                        && e.getResource().getId() == resource.getId()
                        && e.getFrom().equals(from) && e.getTo().equals(to)) {
                    throw new IllegalStateException(account.getName() + " is already waiting for this slot");
                }
            }
            String id = "WL-" + (nextId++);
            WaitlistEntry entry = new WaitlistEntry(id, account, resource, from, to, nextSeq++, LocalDateTime.now());
            entries.add(entry);
            if (eventLog != null) {
                eventLog.record(new ReservationEvent(ReservationEventType.WAITLIST_JOINED, LocalDateTime.now(),
                        id, resource, account.getId(), account.getName(), from, to, "Joined waitlist"));
            }
            notifyListeners();
            return entry;
        }

        public void leave(String entryId) {
            WaitlistEntry entry = findById(entryId);
            if (entry == null) throw new IllegalArgumentException("Unknown waitlist entry: " + entryId);
            if (entry.getStatus() != WaitlistStatus.WAITING && entry.getStatus() != WaitlistStatus.OFFERED) {
                throw new IllegalStateException("Waitlist entry " + entryId + " is already " + entry.getStatus());
            }
            entry.setStatus(WaitlistStatus.LEFT);
            entry.setNote("Left waitlist");
            notifyListeners();
        }

        /** @return 1-based position in the queue for this slot under the active WaitlistOrderStrategy, or -1 if not waiting. */
        public int getPosition(String entryId, WaitlistContext context) {
            WaitlistEntry target = findById(entryId);
            if (target == null || target.getStatus() != WaitlistStatus.WAITING) return -1;
            List<WaitlistEntry> ordered = getOrderedWaitingForSlot(target.getResource(), target.getFrom(), target.getTo(), context);
            for (int i = 0; i < ordered.size(); i++) {
                if (ordered.get(i).getEntryId().equals(entryId)) return i + 1;
            }
            return -1;
        }

        public List<WaitlistEntry> getOrderedWaitingForSlot(Resource resource, LocalDateTime from, LocalDateTime to,
                                                            WaitlistContext context) {
            List<WaitlistEntry> waiting = new ArrayList<>();
            for (WaitlistEntry e : entries) {
                if (e.getStatus() == WaitlistStatus.WAITING
                        && e.getResource().getId() == resource.getId()
                        && e.getFrom().isBefore(to) && from.isBefore(e.getTo())) {
                    waiting.add(e);
                }
            }
            return strategy.order(waiting, context);
        }

        /**
         * Offers a freed slot to the first eligible waiting candidate under the active strategy.
         * Skips ineligible candidates and records why on their entry note.
         */
        public WaitlistEntry offerNextEligible(Resource resource, LocalDateTime from, LocalDateTime to,
                                                 EligibilityChecker checker, WaitlistContext context,
                                                 LocalDate referenceDate, LocalDateTime now, int claimWindowMinutes) {
            List<WaitlistEntry> ordered = getOrderedWaitingForSlot(resource, from, to, context);
            for (WaitlistEntry candidate : ordered) {
                String inelig = checker == null ? null : checker.getIneligibilityReason(
                        candidate.getAccount(), resource, from, to, 0.0, referenceDate);
                if (inelig != null) {
                    candidate.setNote("Skipped during offer: " + inelig);
                    continue;
                }
                candidate.setStatus(WaitlistStatus.OFFERED);
                candidate.setOfferExpiresAt(now.plusMinutes(Math.max(1, claimWindowMinutes)));
                candidate.setNote("Offered via " + strategy.getName());
                notifyListeners();
                return candidate;
            }
            notifyListeners();
            return null;
        }

        /**
         * Claims an active waitlist offer by routing the booking through the decorated ReservationService,
         * ensuring the exact same conflict check, audit logging, and decorator chain apply.
         */
        public Booking claimOffer(String entryId, ReservationService decoratedService, LocalDateTime now) {
            WaitlistEntry entry = findById(entryId);
            if (entry == null) throw new IllegalArgumentException("Unknown waitlist entry: " + entryId);
            if (entry.getStatus() != WaitlistStatus.OFFERED) {
                throw new IllegalStateException("Waitlist entry " + entryId + " is not currently offered (status: " + entry.getStatus() + ")");
            }
            LocalDateTime checkTime = now == null ? LocalDateTime.now() : now;
            if (entry.getOfferExpiresAt() != null && checkTime.isAfter(entry.getOfferExpiresAt())) {
                entry.setStatus(WaitlistStatus.EXPIRED);
                entry.setNote("Claim window expired at " + entry.getOfferExpiresAt().format(TIME_FMT));
                notifyListeners();
                throw new IllegalStateException("Claim window expired for " + entryId);
            }
            Booking booking = decoratedService.book(entry.getAccount(), entry.getResource(), entry.getFrom(), entry.getTo());
            entry.setStatus(WaitlistStatus.CLAIMED);
            entry.setNote("Claimed as " + booking.getId());
            if (eventLog != null) {
                eventLog.record(new ReservationEvent(ReservationEventType.WAITLIST_CLAIMED, checkTime, booking.getId(),
                        entry.getResource(), entry.getAccount().getId(), entry.getAccount().getName(),
                        entry.getFrom(), entry.getTo(), "Waitlist offer " + entryId + " claimed"));
            }
            notifyListeners();
            return booking;
        }

        public WaitlistEntry findById(String entryId) {
            for (WaitlistEntry e : entries) if (e.getEntryId().equals(entryId)) return e;
            return null;
        }

        public List<WaitlistEntry> getEntries() {
            return Collections.unmodifiableList(new ArrayList<>(entries));
        }
    }

    // ===== 4. NOTIFICATION INBOX & DAILY SCHEDULE =====

    /** One message in a user's notification inbox. */
    public static class InboxMessage {
        private static int nextId = 1;

        private final String id = "MSG-" + (nextId++);
        private final String userId;
        private final LocalDateTime timestamp;
        private final String title;
        private final String body;
        private boolean read;

        public InboxMessage(String userId, LocalDateTime timestamp, String title, String body) {
            this.userId = userId;
            this.timestamp = timestamp == null ? LocalDateTime.now() : timestamp;
            this.title = title;
            this.body = body;
        }

        public String getId() { return id; }
        public String getUserId() { return userId; }
        public LocalDateTime getTimestamp() { return timestamp; }
        public String getTitle() { return title; }
        public String getBody() { return body; }
        public boolean isRead() { return read; }
        public void markRead() { this.read = true; }
    }

    /** In-memory notification inbox per user. */
    public static class Inbox {
        private final List<InboxMessage> messages = new ArrayList<>();
        private final List<Runnable> listeners = new ArrayList<>();

        public void addChangeListener(Runnable listener) {
            if (listener != null) listeners.add(listener);
        }

        private void notifyListeners() {
            for (Runnable r : listeners) r.run();
        }

        public InboxMessage send(String userId, String title, String body) {
            InboxMessage m = new InboxMessage(userId, LocalDateTime.now(), title, body);
            messages.add(m);
            notifyListeners();
            return m;
        }

        public List<InboxMessage> getMessagesForUser(String userId) {
            List<InboxMessage> out = new ArrayList<>();
            for (InboxMessage m : messages) {
                if (Objects.equals(userId, m.getUserId())) out.add(m);
            }
            return out;
        }

        public List<InboxMessage> getAllMessages() {
            return Collections.unmodifiableList(new ArrayList<>(messages));
        }

        public int getUnreadCount(String userId) {
            int n = 0;
            for (InboxMessage m : messages) {
                if (Objects.equals(userId, m.getUserId()) && !m.isRead()) n++;
            }
            return n;
        }

        public void markRead(String messageId) {
            for (InboxMessage m : messages) {
                if (m.getId().equals(messageId)) {
                    m.markRead();
                    notifyListeners();
                    return;
                }
            }
        }

        public void markAllRead(String userId) {
            for (InboxMessage m : messages) {
                if (Objects.equals(userId, m.getUserId())) m.markRead();
            }
            notifyListeners();
        }

        public void clear() {
            messages.clear();
            notifyListeners();
        }
    }

    /** Computes hourly slot statuses for a resource on a given day. */
    public static class DailySchedule {
        public enum SlotStatus {
            FREE("Free"),
            BOOKED("Booked"),
            PENDING("Pending Approval"),
            MAINTENANCE("Maintenance"),
            CLOSED("Closed");

            private final String label;

            SlotStatus(String label) { this.label = label; }
            public String getLabel() { return label; }
        }

        public static class TimeSlot {
            private final int hour;
            private final LocalDateTime from;
            private final LocalDateTime to;
            private final SlotStatus status;
            private final String summary;
            private final String bookingId;

            public TimeSlot(int hour, LocalDateTime from, LocalDateTime to, SlotStatus status, String summary, String bookingId) {
                this.hour = hour;
                this.from = from;
                this.to = to;
                this.status = status;
                this.summary = summary;
                this.bookingId = bookingId;
            }

            public int getHour() { return hour; }
            public LocalDateTime getFrom() { return from; }
            public LocalDateTime getTo() { return to; }
            public SlotStatus getStatus() { return status; }
            public String getSummary() { return summary; }
            public String getBookingId() { return bookingId; }
        }

        public static List<TimeSlot> buildSchedule(CatalogService catalog, ReservationService reservations,
                                                   Resource resource, LocalDate date, int startHour, int endHour) {
            List<TimeSlot> slots = new ArrayList<>();
            if (resource == null || date == null) return slots;
            List<Booking> bookings = reservations.getBookingsForResource(resource);
            for (int h = startHour; h < endHour; h++) {
                LocalDateTime from = LocalDateTime.of(date, LocalTime.of(h, 0));
                LocalDateTime to = from.plusHours(1);
                String unavail = resource.getUnavailableReason(from, to);
                if (unavail != null) {
                    SlotStatus st = unavail.startsWith("Under maintenance") ? SlotStatus.MAINTENANCE : SlotStatus.CLOSED;
                    slots.add(new TimeSlot(h, from, to, st, unavail, null));
                    continue;
                }
                Booking hit = null;
                for (Booking b : bookings) {
                    if (b.holdsSlot() && b.overlaps(from, to)) {
                        hit = b;
                        break;
                    }
                }
                if (hit != null) {
                    SlotStatus st = hit.getStatus() == BookingStatus.PENDING_APPROVAL ? SlotStatus.PENDING : SlotStatus.BOOKED;
                    slots.add(new TimeSlot(h, from, to, st,
                            hit.getId() + " - " + hit.getUserName() + " (" + hit.getStatus() + ")", hit.getId()));
                } else {
                    slots.add(new TimeSlot(h, from, to, SlotStatus.FREE, "Available for booking", null));
                }
            }
            return slots;
        }
    }
}

package cfers.accounts;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import cfers.catalog.Catalog.CatalogNode;
import cfers.catalog.Catalog.CatalogService;
import cfers.catalog.Catalog.Campus;
import cfers.catalog.Catalog.MaintenancePeriod;
import cfers.catalog.Catalog.OperatingHours;
import cfers.catalog.Catalog.Resource;
import cfers.catalog.Catalog.ResourceCategory;
import cfers.events.Events.Booking;
import cfers.events.Events.ReservationService;

/**
 * Accounts - P1 (Accounts and Access: Abstract Factory + Proxy).
 * Every class is a public static nested class inside Accounts (Accounts.RoleFactory, Accounts.CatalogServiceProxy, ...).
 * Accounts can ONLY be created through a RoleFactory (Account constructor is package-private).
 */
public class Accounts {

    // ===== 1. THE ACCOUNTS, PERMISSIONS, ELIGIBILITY RULES & CHECKER =====

    /** Campus roles supported by CFERS. */
    public enum RoleType {
        STUDENT("Student"),
        TA("Teaching Assistant"),
        FACULTY("Faculty"),
        STAFF("Staff"),
        ADMIN("Administrator");

        private final String label;

        RoleType(String label) { this.label = label; }

        public String getLabel() { return label; }

        @Override
        public String toString() { return label; }
    }

    /**
     * Account - represents a campus user with a role-matched PermissionSet and EligibilityRules.
     * Constructor is package-private so external code cannot instantiate accounts directly (must use a RoleFactory).
     */
    public static class Account {
        private final String id;
        private final String name;
        private final String email;
        private final RoleType role;
        private final PermissionSet permissions;
        private final EligibilityRules rules;
        private final Set<String> completedTrainings = new TreeSet<>();

        Account(String id, String name, String email, RoleType role, PermissionSet permissions, EligibilityRules rules) {
            if (id == null || id.trim().isEmpty()) throw new IllegalArgumentException("Account id is required");
            if (name == null || name.trim().isEmpty()) throw new IllegalArgumentException("Account name is required");
            this.id = id.trim();
            this.name = name.trim();
            this.email = email == null ? "" : email.trim();
            this.role = role;
            this.permissions = permissions;
            this.rules = rules;
        }

        public String getId() { return id; }
        public String getName() { return name; }
        public String getEmail() { return email; }
        public RoleType getRole() { return role; }
        public PermissionSet getPermissions() { return permissions; }
        public EligibilityRules getRules() { return rules; }

        public Set<String> getCompletedTrainings() {
            return Collections.unmodifiableSet(new TreeSet<>(completedTrainings));
        }

        public boolean hasTraining(String training) {
            return training != null && completedTrainings.contains(normalizeTraining(training));
        }

        public void grantTraining(String training) {
            if (training == null || training.trim().isEmpty())
                throw new IllegalArgumentException("Training name is required");
            completedTrainings.add(normalizeTraining(training));
        }

        public void revokeTraining(String training) {
            if (training != null) completedTrainings.remove(normalizeTraining(training));
        }

        public static String normalizeTraining(String training) {
            return training.trim().toUpperCase().replace(' ', '_');
        }

        public String describe() {
            return String.format("%s (%s, id=%s) | Limits: %s | Permissions: [%s] | Trainings: %s",
                    name, role.getLabel(), id, rules.describe(), permissions.describe(),
                    completedTrainings.isEmpty() ? "-" : completedTrainings.toString());
        }

        @Override
        public String toString() { return name + " (" + role.getLabel() + ")"; }
    }

    /** PermissionSet - capabilities granted to an account role. Created only by a RoleFactory. */
    public static class PermissionSet {
        private final boolean viewCatalog;
        private final boolean createReservation;
        private final boolean cancelOwnReservation;
        private final boolean cancelAnyReservation;
        private final boolean manageCatalog;
        private final boolean manageMaintenance;
        private final boolean manageUsersAndTrainings;
        private final boolean approveReservations;
        private final boolean checkIn;
        private final boolean viewReports;
        private final boolean manageWaitlist;

        PermissionSet(boolean viewCatalog, boolean createReservation, boolean cancelOwnReservation,
                      boolean cancelAnyReservation, boolean manageCatalog, boolean manageMaintenance,
                      boolean manageUsersAndTrainings, boolean approveReservations, boolean checkIn,
                      boolean viewReports, boolean manageWaitlist) {
            this.viewCatalog = viewCatalog;
            this.createReservation = createReservation;
            this.cancelOwnReservation = cancelOwnReservation;
            this.cancelAnyReservation = cancelAnyReservation;
            this.manageCatalog = manageCatalog;
            this.manageMaintenance = manageMaintenance;
            this.manageUsersAndTrainings = manageUsersAndTrainings;
            this.approveReservations = approveReservations;
            this.checkIn = checkIn;
            this.viewReports = viewReports;
            this.manageWaitlist = manageWaitlist;
        }

        public boolean canViewCatalog() { return viewCatalog; }
        public boolean canCreateReservation() { return createReservation; }
        public boolean canCancelOwnReservation() { return cancelOwnReservation; }
        public boolean canCancelAnyReservation() { return cancelAnyReservation; }
        public boolean canManageCatalog() { return manageCatalog; }
        public boolean canManageMaintenance() { return manageMaintenance; }
        public boolean canManageUsersAndTrainings() { return manageUsersAndTrainings; }
        public boolean canApproveReservations() { return approveReservations; }
        public boolean canCheckIn() { return checkIn; }
        public boolean canViewReports() { return viewReports; }
        public boolean canManageWaitlist() { return manageWaitlist; }

        public String describe() {
            List<String> list = new ArrayList<>();
            if (viewCatalog) list.add("ViewCatalog");
            if (createReservation) list.add("Book");
            if (cancelOwnReservation) list.add("CancelOwn");
            if (cancelAnyReservation) list.add("CancelAny");
            if (manageCatalog) list.add("ManageCatalog");
            if (manageMaintenance) list.add("ManageMaintenance");
            if (manageUsersAndTrainings) list.add("ManageUsers/Trainings");
            if (approveReservations) list.add("Approve");
            if (checkIn) list.add("CheckIn");
            if (viewReports) list.add("Reports");
            if (manageWaitlist) list.add("Waitlist");
            return String.join(", ", list);
        }
    }

    /** EligibilityRules - role-specific booking limits. Created only by a RoleFactory. */
    public static class EligibilityRules {
        private final int dailyHourLimit;
        private final int advanceBookingDays;
        private final int priorityWeight;
        private final boolean canBookLabs;
        private final boolean canBookEquipment;

        EligibilityRules(int dailyHourLimit, int advanceBookingDays, int priorityWeight,
                         boolean canBookLabs, boolean canBookEquipment) {
            this.dailyHourLimit = dailyHourLimit;
            this.advanceBookingDays = advanceBookingDays;
            this.priorityWeight = priorityWeight;
            this.canBookLabs = canBookLabs;
            this.canBookEquipment = canBookEquipment;
        }

        public int getDailyHourLimit() { return dailyHourLimit; }
        public int getAdvanceBookingDays() { return advanceBookingDays; }
        public int getPriorityWeight() { return priorityWeight; }
        public boolean canBookLabs() { return canBookLabs; }
        public boolean canBookEquipment() { return canBookEquipment; }

        public String describe() {
            return dailyHourLimit + "h/day, " + advanceBookingDays + "d advance, priority=" + priorityWeight;
        }
    }

    /**
     * EligibilityChecker - enforces the account's EligibilityRules and the resource's training requirements.
     * When a check fails, the message names the exact rule that failed.
     */
    public static class EligibilityChecker {

        public void check(Account account, Resource resource, LocalDateTime from, LocalDateTime to,
                          double existingHoursOnDay, LocalDate referenceDate) {
            String failure = getIneligibilityReason(account, resource, from, to, existingHoursOnDay, referenceDate);
            if (failure != null) throw new SecurityException(failure);
        }

        public boolean isEligible(Account account, Resource resource, LocalDateTime from, LocalDateTime to,
                                  double existingHoursOnDay, LocalDate referenceDate) {
            return getIneligibilityReason(account, resource, from, to, existingHoursOnDay, referenceDate) == null;
        }

        /** @return descriptive rule-failure message, or null when eligible. */
        public String getIneligibilityReason(Account account, Resource resource, LocalDateTime from, LocalDateTime to,
                                             double existingHoursOnDay, LocalDate referenceDate) {
            if (account == null) return "Eligibility rule failed [Authentication]: No logged-in account";
            if (resource == null) return "Eligibility rule failed [Resource]: Resource is required";
            if (from == null || to == null || !to.isAfter(from))
                return "Eligibility rule failed [TimeRange]: End time must be after start time";
            if (!account.getPermissions().canCreateReservation())
                return "Eligibility rule failed [Permission]: Role " + account.getRole() + " cannot create reservations";

            EligibilityRules rules = account.getRules();

            if (resource.getCategory() == ResourceCategory.LAB && !rules.canBookLabs()) {
                return "Eligibility rule failed [LabAccess]: Role " + account.getRole().getLabel() + " is not permitted to book labs";
            }
            if (resource.getCategory() == ResourceCategory.EQUIPMENT && !rules.canBookEquipment()) {
                return "Eligibility rule failed [EquipmentAccess]: Role " + account.getRole().getLabel() + " is not permitted to book equipment";
            }

            double requestedHours = Duration.between(from, to).toMinutes() / 60.0;
            if (existingHoursOnDay + requestedHours > rules.getDailyHourLimit() + 1e-9) {
                return String.format(
                        "Eligibility rule failed [DailyHourLimit]: requested %.1fh (+ %.1fh already booked) exceeds %s limit of %dh/day",
                        requestedHours, existingHoursOnDay, account.getRole().getLabel(), rules.getDailyHourLimit());
            }

            LocalDate ref = referenceDate == null ? LocalDate.now() : referenceDate;
            long daysAhead = ChronoUnit.DAYS.between(ref, from.toLocalDate());
            if (daysAhead < 0) {
                return "Eligibility rule failed [PastDate]: Cannot book a time slot in the past (" + from.toLocalDate() + ")";
            }
            if (daysAhead > rules.getAdvanceBookingDays()) {
                return String.format(
                        "Eligibility rule failed [AdvanceBookingWindow]: %d days ahead exceeds %s limit of %d days",
                        daysAhead, account.getRole().getLabel(), rules.getAdvanceBookingDays());
            }

            for (String required : resource.getRequiredTrainings()) {
                if (!account.hasTraining(required)) {
                    return "Eligibility rule failed [RequiredTraining]: missing training '" + required
                            + "' required for " + resource.getName();
                }
            }
            return null;
        }
    }

    // ===== 2. PATTERN: ABSTRACT FACTORY (RoleFactory + 5 concrete factories) =====

    /**
     * RoleFactory - Abstract Factory interface.
     * Each concrete factory produces a matching family: Account, PermissionSet, and EligibilityRules.
     */
    public interface RoleFactory {
        RoleType getRoleType();
        PermissionSet createPermissionSet();
        EligibilityRules createEligibilityRules();

        default Account createAccount(String id, String name, String email) {
            return new Account(id, name, email, getRoleType(), createPermissionSet(), createEligibilityRules());
        }
    }

    /** StudentRoleFactory - 2h daily limit, 7-day advance window, standard booking permissions. */
    public static class StudentRoleFactory implements RoleFactory {
        @Override public RoleType getRoleType() { return RoleType.STUDENT; }

        @Override
        public PermissionSet createPermissionSet() {
            return new PermissionSet(true, true, true, false, false, false, false, false, true, false, true);
        }

        @Override
        public EligibilityRules createEligibilityRules() {
            return new EligibilityRules(2, 7, 1, true, true);
        }
    }

    /** TeachingAssistantRoleFactory - 4h daily limit, 14-day advance window, higher priority weight. */
    public static class TeachingAssistantRoleFactory implements RoleFactory {
        @Override public RoleType getRoleType() { return RoleType.TA; }

        @Override
        public PermissionSet createPermissionSet() {
            return new PermissionSet(true, true, true, false, false, false, false, false, true, false, true);
        }

        @Override
        public EligibilityRules createEligibilityRules() {
            return new EligibilityRules(4, 14, 3, true, true);
        }
    }

    /** FacultyRoleFactory - 6h daily limit, 30-day advance window, highest academic priority weight, reports access. */
    public static class FacultyRoleFactory implements RoleFactory {
        @Override public RoleType getRoleType() { return RoleType.FACULTY; }

        @Override
        public PermissionSet createPermissionSet() {
            return new PermissionSet(true, true, true, false, false, false, false, false, true, true, true);
        }

        @Override
        public EligibilityRules createEligibilityRules() {
            return new EligibilityRules(6, 30, 4, true, true);
        }
    }

    /** StaffRoleFactory - 4h daily limit, 21-day advance window, standard permissions + reports. */
    public static class StaffRoleFactory implements RoleFactory {
        @Override public RoleType getRoleType() { return RoleType.STAFF; }

        @Override
        public PermissionSet createPermissionSet() {
            return new PermissionSet(true, true, true, false, false, false, false, false, true, true, true);
        }

        @Override
        public EligibilityRules createEligibilityRules() {
            return new EligibilityRules(4, 21, 2, true, true);
        }
    }

    /** AdministratorRoleFactory - 24h daily limit, 365-day advance window, full administrative permissions. */
    public static class AdministratorRoleFactory implements RoleFactory {
        @Override public RoleType getRoleType() { return RoleType.ADMIN; }

        @Override
        public PermissionSet createPermissionSet() {
            return new PermissionSet(true, true, true, true, true, true, true, true, true, true, true);
        }

        @Override
        public EligibilityRules createEligibilityRules() {
            return new EligibilityRules(24, 365, 5, true, true);
        }
    }

    /** Helper returning the matching RoleFactory for a RoleType. */
    public static RoleFactory factoryFor(RoleType role) {
        if (role == null) throw new IllegalArgumentException("Role is required");
        switch (role) {
            case STUDENT: return new StudentRoleFactory();
            case TA:      return new TeachingAssistantRoleFactory();
            case FACULTY: return new FacultyRoleFactory();
            case STAFF:   return new StaffRoleFactory();
            case ADMIN:   return new AdministratorRoleFactory();
            default:      throw new IllegalArgumentException("Unsupported role: " + role);
        }
    }

    // ===== 3. SESSION & ACCOUNT DIRECTORY =====

    /** Holds the active logged-in account used by Proxies and GUI panels. */
    public static class SessionContext {
        private Account currentAccount;
        private final List<Runnable> listeners = new ArrayList<>();

        public Account getCurrentAccount() { return currentAccount; }

        public Account requireLoggedIn() {
            if (currentAccount == null) {
                throw new SecurityException("Access denied: please log in first");
            }
            return currentAccount;
        }

        public void login(Account account) {
            this.currentAccount = account;
            notifyListeners();
        }

        public void logout() {
            this.currentAccount = null;
            notifyListeners();
        }

        public void addChangeListener(Runnable listener) {
            if (listener != null) listeners.add(listener);
        }

        private void notifyListeners() {
            for (Runnable r : listeners) r.run();
        }
    }

    /** In-memory account registry; creates accounts only through RoleFactory and guards admin mutations. */
    public static class AccountDirectory {
        private final Map<String, Account> accounts = new LinkedHashMap<>();

        public Account register(RoleFactory factory, String id, String name, String email) {
            if (accounts.containsKey(id)) throw new IllegalArgumentException("Account id already exists: " + id);
            Account account = factory.createAccount(id, name, email);
            accounts.put(account.getId(), account);
            return account;
        }

        public Account registerAs(Account actor, RoleFactory factory, String id, String name, String email) {
            requireAdminPermission(actor, "create accounts");
            return register(factory, id, name, email);
        }

        public void grantTrainingAs(Account actor, Account target, String training) {
            requireAdminPermission(actor, "grant trainings");
            target.grantTraining(training);
        }

        public void revokeTrainingAs(Account actor, Account target, String training) {
            requireAdminPermission(actor, "revoke trainings");
            target.revokeTraining(training);
        }

        public void removeAccountAs(Account actor, String targetId) {
            requireAdminPermission(actor, "remove accounts");
            if (actor.getId().equals(targetId)) {
                throw new IllegalArgumentException("Cannot remove the currently logged-in administrator account");
            }
            accounts.remove(targetId);
        }

        private static void requireAdminPermission(Account actor, String action) {
            if (actor == null) throw new SecurityException("Access denied: please log in first");
            if (!actor.getPermissions().canManageUsersAndTrainings()) {
                throw new SecurityException("Access denied: " + actor.getRole().getLabel()
                        + " lacks permission 'ManageUsers/Trainings' to " + action);
            }
        }

        public Account findById(String id) { return accounts.get(id); }
        public Collection<Account> getAll() { return Collections.unmodifiableCollection(accounts.values()); }
    }

    // ===== 4. PATTERN: PROXY (Access control ONLY, delegates without adding behavior) =====

    /**
     * CatalogServiceProxy - Pattern: Proxy for Catalog.CatalogService.
     * Enforces role permissions before delegating to the real CatalogService.
     * Adds NO new behavior (no logging, no notifications).
     */
    public static class CatalogServiceProxy implements CatalogService {
        private final CatalogService realService;
        private final SessionContext session;

        public CatalogServiceProxy(CatalogService realService, SessionContext session) {
            this.realService = realService;
            this.session = session;
        }

        private Account requireView() {
            Account acc = session.requireLoggedIn();
            if (!acc.getPermissions().canViewCatalog()) {
                throw new SecurityException("Access denied by CatalogServiceProxy [ViewCatalog]: "
                        + acc.getRole().getLabel() + " cannot view catalog");
            }
            return acc;
        }

        private void requireCatalogAdmin(String action) {
            Account acc = session.requireLoggedIn();
            if (!acc.getPermissions().canManageCatalog()) {
                throw new SecurityException("Access denied by CatalogServiceProxy [ManageCatalog]: "
                        + acc.getRole().getLabel() + " (" + acc.getName() + ") is not allowed to " + action);
            }
        }

        private void requireMaintenanceAdmin(String action) {
            Account acc = session.requireLoggedIn();
            if (!acc.getPermissions().canManageMaintenance()) {
                throw new SecurityException("Access denied by CatalogServiceProxy [ManageMaintenance]: "
                        + acc.getRole().getLabel() + " (" + acc.getName() + ") is not allowed to " + action);
            }
        }

        @Override public Campus getCampus() { requireView(); return realService.getCampus(); }
        @Override public void add(CatalogNode parent, CatalogNode child) { requireCatalogAdmin("add catalog resources"); realService.add(parent, child); }
        @Override public void remove(CatalogNode node) { requireCatalogAdmin("remove catalog resources"); realService.remove(node); }
        @Override public void rename(CatalogNode node, String name) { requireCatalogAdmin("rename catalog nodes"); realService.rename(node, name); }
        @Override public void update(Resource resource) { requireCatalogAdmin("update catalog resources"); realService.update(resource); }
        @Override public void setHours(CatalogNode node, OperatingHours hours) { requireCatalogAdmin("set operating hours"); realService.setHours(node, hours); }
        @Override public void addMaintenance(CatalogNode node, MaintenancePeriod period) { requireMaintenanceAdmin("add maintenance closures"); realService.addMaintenance(node, period); }
        @Override public void clearMaintenance(CatalogNode node) { requireMaintenanceAdmin("clear maintenance closures"); realService.clearMaintenance(node); }

        @Override
        public List<Resource> search(String text, ResourceCategory category, int minCapacity, boolean accessibleOnly, List<String> features) {
            requireView();
            return realService.search(text, category, minCapacity, accessibleOnly, features);
        }

        @Override
        public List<Resource> onlyFree(List<Resource> resources, LocalDateTime from, LocalDateTime to) {
            requireView();
            return realService.onlyFree(resources, from, to);
        }

        @Override
        public String getUnavailableReason(Resource resource, LocalDateTime from, LocalDateTime to) {
            requireView();
            return realService.getUnavailableReason(resource, from, to);
        }
    }

    /**
     * ReservationServiceProxy - Pattern: Proxy for Events.ReservationService.
     * Enforces login, role permissions, ownership, and EligibilityChecker rules before delegating.
     * Adds NO new behavior (no logging, no notifications).
     */
    public static class ReservationServiceProxy implements ReservationService {
        private final ReservationService realService;
        private final SessionContext session;
        private final EligibilityChecker eligibilityChecker;
        private LocalDate referenceDateOverride;

        public ReservationServiceProxy(ReservationService realService, SessionContext session, EligibilityChecker eligibilityChecker) {
            this.realService = realService;
            this.session = session;
            this.eligibilityChecker = eligibilityChecker;
        }

        public void setReferenceDateOverride(LocalDate date) {
            this.referenceDateOverride = date;
        }

        private LocalDate referenceDate() {
            return referenceDateOverride != null ? referenceDateOverride : LocalDate.now();
        }

        @Override
        public Booking book(Account forAccount, Resource resource, LocalDateTime from, LocalDateTime to) {
            Account actor = session.requireLoggedIn();
            Account targetAccount = forAccount != null ? forAccount : actor;
            if (!actor.getId().equals(targetAccount.getId()) && !actor.getPermissions().canManageUsersAndTrainings()) {
                throw new SecurityException("Access denied by ReservationServiceProxy [Impersonation]: "
                        + actor.getRole().getLabel() + " cannot book on behalf of another user");
            }
            if (!targetAccount.getPermissions().canCreateReservation()) {
                throw new SecurityException("Access denied by ReservationServiceProxy [CreateReservation]: "
                        + targetAccount.getRole().getLabel() + " cannot create reservations");
            }
            double existingHours = realService.getBookedHoursForDay(targetAccount.getId(), from.toLocalDate());
            eligibilityChecker.check(targetAccount, resource, from, to, existingHours, referenceDate());
            return realService.book(targetAccount, resource, from, to);
        }

        @Override
        public Booking cancel(String bookingId, String reason) {
            Account actor = session.requireLoggedIn();
            Booking existing = realService.getBooking(bookingId);
            if (existing != null) {
                boolean isOwner = actor.getId().equals(existing.getUserId());
                if (isOwner && !actor.getPermissions().canCancelOwnReservation()) {
                    throw new SecurityException("Access denied by ReservationServiceProxy [CancelOwn]: role cannot cancel own reservation");
                }
                if (!isOwner && !actor.getPermissions().canCancelAnyReservation()) {
                    throw new SecurityException("Access denied by ReservationServiceProxy [CancelAny]: "
                            + actor.getRole().getLabel() + " cannot cancel another user's reservation");
                }
            }
            return realService.cancel(bookingId, reason);
        }

        @Override
        public Booking approve(String bookingId) {
            Account actor = session.requireLoggedIn();
            if (!actor.getPermissions().canApproveReservations()) {
                throw new SecurityException("Access denied by ReservationServiceProxy [Approve]: "
                        + actor.getRole().getLabel() + " cannot approve reservations");
            }
            return realService.approve(bookingId);
        }

        @Override
        public Booking reject(String bookingId, String reason) {
            Account actor = session.requireLoggedIn();
            if (!actor.getPermissions().canApproveReservations()) {
                throw new SecurityException("Access denied by ReservationServiceProxy [Reject]: "
                        + actor.getRole().getLabel() + " cannot reject reservations");
            }
            return realService.reject(bookingId, reason);
        }

        @Override
        public Booking checkIn(String bookingId) {
            Account actor = session.requireLoggedIn();
            Booking existing = realService.getBooking(bookingId);
            if (existing != null && !actor.getId().equals(existing.getUserId()) && !actor.getPermissions().canApproveReservations()) {
                throw new SecurityException("Access denied by ReservationServiceProxy [CheckIn]: cannot check in another user's booking");
            }
            if (!actor.getPermissions().canCheckIn()) {
                throw new SecurityException("Access denied by ReservationServiceProxy [CheckIn]: role cannot check in");
            }
            return realService.checkIn(bookingId);
        }

        @Override
        public Booking releaseNoShow(String bookingId) {
            Account actor = session.requireLoggedIn();
            if (!actor.getPermissions().canApproveReservations()) {
                throw new SecurityException("Access denied by ReservationServiceProxy [ReleaseNoShow]: "
                        + actor.getRole().getLabel() + " cannot release no-show bookings");
            }
            return realService.releaseNoShow(bookingId);
        }

        @Override public Booking getBooking(String bookingId) { session.requireLoggedIn(); return realService.getBooking(bookingId); }
        @Override public List<Booking> getAllBookings() { session.requireLoggedIn(); return realService.getAllBookings(); }
        @Override public List<Booking> getBookingsForResource(Resource resource) { session.requireLoggedIn(); return realService.getBookingsForResource(resource); }
        @Override public List<Booking> getBookingsForUser(String userId) { session.requireLoggedIn(); return realService.getBookingsForUser(userId); }
        @Override public double getBookedHoursForDay(String userId, LocalDate day) { session.requireLoggedIn(); return realService.getBookedHoursForDay(userId, day); }
        @Override public boolean isBooked(Resource resource, LocalDateTime from, LocalDateTime to) { return realService.isBooked(resource, from, to); }
    }
}

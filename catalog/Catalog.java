package cfers.catalog;

import java.time.DayOfWeek;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * Catalog - all of P2 except the screens and scenarios, in one file. Every class is a static nested class
 * (Catalog.CatalogService, Catalog.RoomBuilder ...). Sections: 1 tree, 2 service, 3 Builder, 4 Flyweight.
 */
public class Catalog {

    // ===== 1. THE TREE: Campus > Building > Floor > Room > Equipment (a plain parent/child tree, no pattern) =====

    /** One box of the tree. Capacity adds up the children; hours and maintenance set on a node apply to everything under it. */
    public abstract static class CatalogNode {
        private static int nextId = 1;

        private final int id = nextId++;
        private String name;
        private CatalogNode parent;
        private final List<CatalogNode> children = new ArrayList<>();
        private OperatingHours ownHours;                      // null = use the hours of the parent
        private final List<MaintenancePeriod> maintenance = new ArrayList<>();

        protected CatalogNode(String name) { setName(name); }

        public abstract boolean canContain(CatalogNode child);
        public abstract String getTypeName();

        public int getId() { return id; }
        public String getName() { return name; }
        public CatalogNode getParent() { return parent; }
        public List<CatalogNode> getChildren() { return new ArrayList<>(children); }

        public void setName(String name) {
            if (name == null || name.trim().isEmpty()) throw new IllegalArgumentException("Name is required");
            this.name = name.trim();
        }

        public <T extends CatalogNode> T add(T child) {
            if (!canContain(child))
                throw new IllegalArgumentException("A " + getTypeName() + " cannot contain a " + child.getTypeName());
            CatalogNode c = child;                            // (private fields cannot be reached through T)
            if (c.parent != null) c.parent.children.remove(c);
            c.parent = this;
            children.add(c);
            return child;
        }

        public void remove(CatalogNode child) {
            if (children.remove(child)) child.parent = null;
        }

        /** Total seats of everything under this node. */
        public int getTotalCapacity() {
            int sum = 0;
            for (CatalogNode c : children) sum += c.getTotalCapacity();
            return sum;
        }

        /** Every room and equipment item under this node. */
        public List<Resource> getAllResources() {
            List<Resource> list = new ArrayList<>();
            for (CatalogNode c : children) {
                if (c instanceof Resource) list.add((Resource) c);
                list.addAll(c.getAllResources());
            }
            return list;
        }

        // ---- hours
        public OperatingHours getOwnHours() { return ownHours; }
        public void setOwnHours(OperatingHours hours) { this.ownHours = hours; }

        public OperatingHours getHours() {
            if (ownHours != null) return ownHours;
            return parent != null ? parent.getHours() : OperatingHours.alwaysOpen();
        }

        /** The hours as text with where they come from, e.g. "08:00-18:00 Mon,Tue (set on Science Complex)". */
        public String describeHours() {
            for (CatalogNode n = this; n != null; n = n.parent)
                if (n.ownHours != null) return n.ownHours + " (set on " + n.name + ")";
            return getHours() + " (no hours set, always open)";
        }

        // ---- maintenance
        public void addMaintenance(MaintenancePeriod period) { maintenance.add(period); }
        public void clearMaintenance() { maintenance.clear(); }
        public List<MaintenancePeriod> getOwnMaintenance() { return new ArrayList<>(maintenance); }

        /** @return why this node cannot be used from..to (maintenance here or above, or closed hours), or null when it is free. */
        public String getUnavailableReason(LocalDateTime from, LocalDateTime to) {
            for (CatalogNode n = this; n != null; n = n.parent)
                for (MaintenancePeriod p : n.maintenance)
                    if (p.overlaps(from, to)) return "Under maintenance: " + p.getReason() + " (set on " + n.name + ")";
            if (!getHours().covers(from, to)) return "Outside opening hours (" + getHours() + ")";
            return null;
        }

        public boolean isAvailable(LocalDateTime from, LocalDateTime to) { return getUnavailableReason(from, to) == null; }

        /** For example "Main Campus / Science Complex / Floor 1 / Chemistry Lab". */
        public String getPath() { return parent == null ? name : parent.getPath() + " / " + name; }

        @Override
        public String toString() { return name; }
    }

    /** Campus - the root of the tree. Contains buildings. */
    public static class Campus extends CatalogNode {
        public Campus(String name) { super(name); }
        @Override public boolean canContain(CatalogNode child) { return child instanceof Building; }
        @Override public String getTypeName() { return "Campus"; }
    }

    /** Building - contains floors. */
    public static class Building extends CatalogNode {
        public Building(String name) { super(name); }
        @Override public boolean canContain(CatalogNode child) { return child instanceof Floor; }
        @Override public String getTypeName() { return "Building"; }
    }

    /** Floor - contains rooms. */
    public static class Floor extends CatalogNode {
        public Floor(String name) { super(name); }
        @Override public boolean canContain(CatalogNode child) { return child instanceof Room; }
        @Override public String getTypeName() { return "Floor"; }
    }

    /** OperatingHours - open hour, close hour and the open days (e.g. 8 to 22, Monday to Friday). */
    public static class OperatingHours {
        private final int openHour, closeHour;
        private final Set<DayOfWeek> days;

        public OperatingHours(int openHour, int closeHour, Set<DayOfWeek> days) {
            if (openHour < 0 || closeHour > 24 || closeHour <= openHour)
                throw new IllegalArgumentException("Closing time must be after opening time");
            if (days == null || days.isEmpty())
                throw new IllegalArgumentException("Pick at least one open day");
            this.openHour = openHour;
            this.closeHour = closeHour;
            this.days = EnumSet.copyOf(days);
        }

        public static OperatingHours alwaysOpen() { return daily(0, 24); }
        public static OperatingHours daily(int open, int close) { return new OperatingHours(open, close, EnumSet.allOf(DayOfWeek.class)); }
        public static OperatingHours weekdays(int open, int close) {
            return new OperatingHours(open, close, EnumSet.range(DayOfWeek.MONDAY, DayOfWeek.FRIDAY));
        }

        public int getOpenHour() { return openHour; }
        public int getCloseHour() { return closeHour; }
        public Set<DayOfWeek> getDays() { return EnumSet.copyOf(days); }

        /** True when the whole period from..to is inside the opening hours of that day. */
        public boolean covers(LocalDateTime from, LocalDateTime to) {
            LocalDateTime openAt = from.toLocalDate().atStartOfDay().plusHours(openHour);
            LocalDateTime closeAt = from.toLocalDate().atStartOfDay().plusHours(closeHour);
            return to.isAfter(from) && days.contains(from.getDayOfWeek()) && !from.isBefore(openAt) && !to.isAfter(closeAt);
        }

        @Override
        public String toString() {
            StringBuilder when = new StringBuilder();
            for (DayOfWeek d : days) {
                if (when.length() > 0) when.append(",");
                when.append(d.name().charAt(0)).append(d.name().substring(1, 3).toLowerCase());
            }
            return String.format("%02d:00-%02d:00 %s", openHour, closeHour, days.size() == 7 ? "daily" : when);
        }
    }

    /** MaintenancePeriod - a time when a node (and everything under it) is closed for maintenance. */
    public static class MaintenancePeriod {
        private final LocalDateTime start, end;
        private final String reason;

        public MaintenancePeriod(LocalDateTime start, LocalDateTime end, String reason) {
            if (start == null || end == null || !end.isAfter(start))
                throw new IllegalArgumentException("The end of the maintenance must be after its start");
            this.start = start;
            this.end = end;
            this.reason = (reason == null || reason.trim().isEmpty()) ? "Maintenance" : reason.trim();
        }

        public LocalDateTime getStart() { return start; }
        public LocalDateTime getEnd() { return end; }
        public String getReason() { return reason; }

        public boolean overlaps(LocalDateTime from, LocalDateTime to) { return start.isBefore(to) && from.isBefore(end); }
    }

    /** ResourceCategory - the four kinds of resources. */
    public enum ResourceCategory {
        STUDY_ROOM("Study room"),
        MEETING_SPACE("Meeting space"),
        LAB("Laboratory"),
        EQUIPMENT("Shared equipment");

        private final String label;

        ResourceCategory(String label) { this.label = label; }

        public String getLabel() { return label; }
        public boolean isRoom() { return this != EQUIPMENT; }

        @Override
        public String toString() { return label; }
    }

    // ===== 2. THE SERVICE: what the screens use (P1 wraps CatalogService with a Proxy) =====

    /** CatalogService - everything the screens do with the catalog. P1's CatalogServiceProxy wraps this interface. */
    public interface CatalogService {
        Campus getCampus();

        void add(CatalogNode parent, CatalogNode child);
        void remove(CatalogNode node);
        void rename(CatalogNode node, String name);
        void update(Resource resource);

        /** hours = null means "use the hours of the parent". */
        void setHours(CatalogNode node, OperatingHours hours);
        void addMaintenance(CatalogNode node, MaintenancePeriod period);
        void clearMaintenance(CatalogNode node);

        /** Search by text, type, capacity, accessibility and features. Pass null / 0 / false / empty list to skip a filter. */
        List<Resource> search(String text, ResourceCategory category, int minCapacity, boolean accessibleOnly, List<String> features);

        /** Keeps only the resources that are free from..to. */
        List<Resource> onlyFree(List<Resource> resources, LocalDateTime from, LocalDateTime to);

        /** @return why the resource cannot be used from..to (maintenance, closed hours or already booked), or null when it is free. */
        String getUnavailableReason(Resource resource, LocalDateTime from, LocalDateTime to);
    }

    /** InMemoryCatalogService - the real service, everything in memory. No permission checks (that is P1's proxy). */
    public static class InMemoryCatalogService implements CatalogService {
        private final Campus campus;
        private final BookedTimeLookup bookings;

        public InMemoryCatalogService(Campus campus) { this(campus, BookedTimeLookup.NONE); }

        public InMemoryCatalogService(Campus campus, BookedTimeLookup bookings) {
            this.campus = campus;
            this.bookings = bookings;
        }

        @Override public Campus getCampus() { return campus; }
        @Override public void add(CatalogNode parent, CatalogNode child) { parent.add(child); }
        @Override public void rename(CatalogNode node, String name) { node.setName(name); }
        @Override public void update(Resource resource) { /* the resource was changed through its setters */ }
        @Override public void setHours(CatalogNode node, OperatingHours hours) { node.setOwnHours(hours); }
        @Override public void addMaintenance(CatalogNode node, MaintenancePeriod period) { node.addMaintenance(period); }
        @Override public void clearMaintenance(CatalogNode node) { node.clearMaintenance(); }

        @Override
        public void remove(CatalogNode node) {
            if (node.getParent() == null) throw new IllegalArgumentException("The campus itself cannot be removed");
            node.getParent().remove(node);
        }

        @Override
        public List<Resource> search(String text, ResourceCategory category, int minCapacity, boolean accessibleOnly, List<String> features) {
            String words = text == null ? "" : text.trim().toLowerCase();
            List<Resource> found = new ArrayList<>();
            for (Resource r : campus.getAllResources()) {
                if (category != null && r.getCategory() != category) continue;
                if (r.getCapacity() < minCapacity || (accessibleOnly && !r.isAccessible())) continue;
                if (!(r.getPath() + " " + r.getOwner()).toLowerCase().contains(words)) continue;
                if (features != null && !hasAll(r, features)) continue;
                found.add(r);
            }
            return found;
        }

        private static boolean hasAll(Resource r, List<String> features) {
            for (String f : features) if (!r.hasFeature(f)) return false;
            return true;
        }

        @Override
        public List<Resource> onlyFree(List<Resource> resources, LocalDateTime from, LocalDateTime to) {
            List<Resource> free = new ArrayList<>();
            for (Resource r : resources) if (getUnavailableReason(r, from, to) == null) free.add(r);
            return free;
        }

        @Override
        public String getUnavailableReason(Resource resource, LocalDateTime from, LocalDateTime to) {
            String reason = resource.getUnavailableReason(from, to);
            return (reason == null && bookings.isBooked(resource, from, to)) ? "Already booked" : reason;
        }
    }

    /** BookedTimeLookup - asks "is this resource already booked from..to?". The catalog knows no reservations; P3's ledger implements this. */
    public interface BookedTimeLookup {
        BookedTimeLookup NONE = (resource, from, to) -> false;

        boolean isBooked(Resource resource, LocalDateTime from, LocalDateTime to);
    }

    /** SampleCatalog - a ready-made campus for the demo and the scenarios. Every resource is made with the Builder pattern. */
    public static class SampleCatalog {
        private static final ResourceDirector director = new ResourceDirector();

        public static Campus create() {
            Campus campus = new Campus("Main Campus");

            // Central Library: every day 8-22
            Building library = campus.add(new Building("Central Library"));
            library.setOwnHours(OperatingHours.daily(8, 22));
            Floor lib1 = library.add(new Floor("Floor 1"));
            lib1.add(studyRoom("Study Room A", 4));
            lib1.add(studyRoom("Study Room B", 6));
            lib1.add(room("Quiet Pod", ResourceCategory.STUDY_ROOM, 2, "Library"));
            Floor lib2 = library.add(new Floor("Floor 2"));
            Room group = lib2.add(room("Group Study Room", ResourceCategory.STUDY_ROOM, 8, "Library", "Whiteboard", "Accessible", "Display screen"));
            lib2.add(studyRoom("Study Room C", 4));
            group.add(projector("Portable Projector (Library)"));

            // Science Complex: Monday to Friday 8-18
            Building science = campus.add(new Building("Science Complex"));
            science.setOwnHours(OperatingHours.weekdays(8, 18));
            Floor sci1 = science.add(new Floor("Floor 1"));
            Room chem = sci1.add(lab("Chemistry Lab", 24));
            Room physics = sci1.add(lab("Physics Lab", 20));
            Floor sci2 = science.add(new Floor("Floor 2"));
            Room maker = sci2.add(room("Makerspace", ResourceCategory.LAB, 12, "Engineering Faculty", "Lab Bench", "Accessible"));
            chem.add(equipment("Centrifuge", "Chemistry Dept", null, "Lab Bench"));
            physics.add(equipment("Oscilloscope Kit", "Physics Dept", null));
            maker.add(equipment("3D Printer", "Makerspace", "3D printer"));
            maker.add(equipment("Laser Cutter", "Makerspace", "Laser cutter"));

            // Engineering Hall: Monday to Saturday 8-20
            Building eng = campus.add(new Building("Engineering Hall"));
            eng.setOwnHours(new OperatingHours(8, 20, EnumSet.range(DayOfWeek.MONDAY, DayOfWeek.SATURDAY)));
            Floor eng1 = eng.add(new Floor("Floor 1"));
            eng1.add(meetingRoom("Meeting Room E101", 12));
            Room seminar = eng1.add(meetingRoom("Seminar Hall", 80));
            Floor eng2 = eng.add(new Floor("Floor 2"));
            eng2.add(meetingRoom("Meeting Room E201", 8));
            eng2.add(studyRoom("Project Room E202", 6));
            seminar.add(projector("Portable Projector (Seminar Hall)"));
            return campus;
        }

        // ---- ready-made types: the director runs the steps, then we ask the builder for the result
        private static Room studyRoom(String name, int seats) {
            RoomBuilder b = new RoomBuilder(); director.constructStudyRoom(b, name, seats); return b.getResult();
        }

        private static Room meetingRoom(String name, int seats) {
            RoomBuilder b = new RoomBuilder(); director.constructMeetingRoom(b, name, seats); return b.getResult();
        }

        private static Room lab(String name, int benches) {
            RoomBuilder b = new RoomBuilder(); director.constructLab(b, name, benches); return b.getResult();
        }

        private static Equipment projector(String name) {
            EquipmentBuilder b = new EquipmentBuilder(); director.constructProjector(b, name); return b.getResult();
        }

        // ---- custom ones: the steps are run by hand, without the director
        private static Room room(String name, ResourceCategory category, int capacity, String owner, String... features) {
            RoomBuilder b = new RoomBuilder();
            b.buildName(name);
            b.buildCategory(category);
            b.buildCapacity(capacity);
            b.buildOwner(owner);
            for (String f : features) b.buildFeature(f);
            return b.getResult();
        }

        private static Equipment equipment(String name, String owner, String training, String... features) {
            EquipmentBuilder b = new EquipmentBuilder();
            b.buildName(name);
            b.buildOwner(owner);
            if (training != null) b.buildTraining(training);
            for (String f : features) b.buildFeature(f);
            return b.getResult();
        }
    }

    // ===== 3. PATTERN: BUILDER (Lecture 3) =====

    /**
     * Resource (abstract) - the Product of the Builder: a Room or an Equipment item.
     * The constructor is package-private, so only the builders can create resources.
     * Features and the category profile are shared Flyweight objects; capacity, owner and hours are this resource's own.
     */
    public abstract static class Resource extends CatalogNode {
        public static final int MAX_CAPACITY = 1000;

        private final ResourceCategory category;
        private final CategoryProfile profile;                                 // shared (Flyweight)
        private List<ResourceFeature> features = new ArrayList<>();            // shared (Flyweight)
        private int capacity;
        private String owner = "", description = "";
        private final Set<String> extraTrainings = new LinkedHashSet<>();

        Resource(String name, ResourceCategory category, int capacity, CategoryProfile profile) {
            super(name);
            checkCapacity(capacity);
            this.category = category;
            this.capacity = capacity;
            this.profile = profile;
        }

        public static void checkCapacity(int capacity) {
            if (capacity < 1) throw new IllegalArgumentException("Capacity must be at least 1 (got " + capacity + ")");
            if (capacity > MAX_CAPACITY)
                throw new IllegalArgumentException("Capacity cannot be more than " + MAX_CAPACITY + " (got " + capacity + ")");
        }

        public ResourceCategory getCategory() { return category; }
        public int getCapacity() { return capacity; }
        public String getOwner() { return owner; }
        public String getDescription() { return description; }
        public List<ResourceFeature> getFeatures() { return new ArrayList<>(features); }

        public void setCapacity(int capacity) { checkCapacity(capacity); this.capacity = capacity; }
        public void setOwner(String owner) { this.owner = owner == null ? "" : owner.trim(); }
        public void setDescription(String description) { this.description = description == null ? "" : description.trim(); }
        public void setFeatures(List<ResourceFeature> features) { this.features = new ArrayList<>(features); }

        public boolean hasFeature(String name) {
            for (ResourceFeature f : features) if (f.getName().equalsIgnoreCase(name)) return true;
            return false;
        }

        public boolean isAccessible() { return hasFeature(ResourceFeature.ACCESSIBLE); }

        // ---- trainings: the category's (shared) plus the ones only this resource needs
        public void addTraining(String training) {
            if (training != null && !training.trim().isEmpty())
                extraTrainings.add(training.trim().toUpperCase().replace(' ', '_'));
        }

        public void clearExtraTrainings() { extraTrainings.clear(); }
        public Set<String> getExtraTrainings() { return new TreeSet<>(extraTrainings); }

        public Set<String> getRequiredTrainings() {
            Set<String> all = new TreeSet<>(profile.getRequiredTrainings());
            all.addAll(extraTrainings);
            return all;
        }

        public String getApprovalRoute() { return profile.getApprovalRoute(); }

        /** All attributes as text (used by the scenarios and the details pane). */
        public String describe() {
            Set<String> trainings = getRequiredTrainings();
            return "  Name:       " + getName() + "  (id " + getId() + ")\n"
                 + "  Type:       " + getTypeName() + " / " + category.getLabel() + "\n"
                 + "  Location:   " + (getParent() == null ? "(not placed in the tree)" : getParent().getPath()) + "\n"
                 + "  Capacity:   " + capacity + "\n"
                 + "  Features:   " + features + "\n"
                 + "  Trainings:  " + (trainings.isEmpty() ? "-" : trainings.toString()) + "\n"
                 + "  Approval:   " + getApprovalRoute() + "\n"
                 + "  Owner:      " + (owner.isEmpty() ? "-" : owner) + "\n"
                 + "  Hours:      " + describeHours();
        }
    }

    /** Room - a study room, meeting space or lab. May contain equipment. Created only by RoomBuilder. */
    public static class Room extends Resource {
        Room(String name, ResourceCategory category, int capacity, CategoryProfile profile) {
            super(name, category, capacity, profile);
        }

        @Override public boolean canContain(CatalogNode child) { return child instanceof Equipment; }
        @Override public String getTypeName() { return "Room"; }

        /** Seats of the room only. Equipment inside it adds no seats. */
        @Override public int getTotalCapacity() { return getCapacity(); }
    }

    /** Equipment - a shared item kept in a room (capacity = people who can use it at the same time). Created only by EquipmentBuilder. */
    public static class Equipment extends Resource {
        Equipment(String name, int capacity, CategoryProfile profile) {
            super(name, ResourceCategory.EQUIPMENT, capacity, profile);
        }

        @Override public boolean canContain(CatalogNode child) { return false; }
        @Override public String getTypeName() { return "Equipment"; }
        @Override public int getTotalCapacity() { return 0; }
    }

    /** ResourceBuilder - Pattern: Builder, the Builder interface (like Builder with buildCPU(), getResult() in the lecture). */
    public interface ResourceBuilder {
        void buildName(String name);
        void buildDescription(String description);
        void buildOwner(String owner);
        void buildCategory(ResourceCategory category);
        void buildCapacity(int capacity);
        void buildFeature(String featureName);
        void buildTraining(String training);
        void buildHours(OperatingHours hours);

        /** Returns the finished product. Throws IllegalArgumentException with a message when something is wrong (e.g. capacity 0). */
        Resource getResult();
    }

    /** RoomBuilder - Pattern: Builder, Concrete Builder that builds a Room (study room, meeting space or lab). */
    public static class RoomBuilder implements ResourceBuilder {
        private String name, description = "", owner = "";
        private ResourceCategory category;
        private int capacity;
        private List<String> features = new ArrayList<>(), trainings = new ArrayList<>();
        private OperatingHours hours;

        @Override public void buildName(String name) { this.name = name; }
        @Override public void buildDescription(String description) { this.description = description; }
        @Override public void buildOwner(String owner) { this.owner = owner; }
        @Override public void buildCategory(ResourceCategory category) { this.category = category; }
        @Override public void buildCapacity(int capacity) { this.capacity = capacity; }
        @Override public void buildFeature(String featureName) { features.add(featureName); }
        @Override public void buildTraining(String training) { trainings.add(training); }
        @Override public void buildHours(OperatingHours hours) { this.hours = hours; }

        @Override
        public Room getResult() {
            if (category == null) throw new IllegalArgumentException("Pick a room type (study room, meeting space or lab)");
            if (!category.isRoom()) throw new IllegalArgumentException("A room cannot use the equipment category");

            Room room = new Room(name, category, capacity, ResourceFeatureFactory.getProfile(category));
            room.setOwner(owner);
            room.setDescription(description);
            List<ResourceFeature> shared = new ArrayList<>();
            for (String f : features) shared.add(ResourceFeatureFactory.getFeature(f));
            room.setFeatures(shared);
            for (String t : trainings) room.addTraining(t);
            room.setOwnHours(hours);

            reset();
            return room;
        }

        private void reset() {
            name = null; description = ""; owner = ""; category = null; capacity = 0; hours = null;
            features = new ArrayList<>();
            trainings = new ArrayList<>();
        }
    }

    /** EquipmentBuilder - Pattern: Builder, Concrete Builder that builds an Equipment item (capacity is 1 unless set). */
    public static class EquipmentBuilder implements ResourceBuilder {
        private String name, description = "", owner = "";
        private int capacity = 1;
        private List<String> features = new ArrayList<>(), trainings = new ArrayList<>();
        private OperatingHours hours;

        @Override public void buildName(String name) { this.name = name; }
        @Override public void buildDescription(String description) { this.description = description; }
        @Override public void buildOwner(String owner) { this.owner = owner; }
        @Override public void buildCategory(ResourceCategory category) { /* equipment always uses the equipment category */ }
        @Override public void buildCapacity(int capacity) { this.capacity = capacity; }
        @Override public void buildFeature(String featureName) { features.add(featureName); }
        @Override public void buildTraining(String training) { trainings.add(training); }
        @Override public void buildHours(OperatingHours hours) { this.hours = hours; }

        @Override
        public Equipment getResult() {
            Equipment equipment = new Equipment(name, capacity, ResourceFeatureFactory.getProfile(ResourceCategory.EQUIPMENT));
            equipment.setOwner(owner);
            equipment.setDescription(description);
            List<ResourceFeature> shared = new ArrayList<>();
            for (String f : features) shared.add(ResourceFeatureFactory.getFeature(f));
            equipment.setFeatures(shared);
            for (String t : trainings) equipment.addTraining(t);
            equipment.setOwnHours(hours);

            reset();
            return equipment;
        }

        private void reset() {
            name = null; description = ""; owner = ""; capacity = 1; hours = null;
            features = new ArrayList<>();
            trainings = new ArrayList<>();
        }
    }

    /**
     * ResourceDirector - Pattern: Builder, the Director (like ComputerDirector.construct(builder) in the lecture).
     * It calls the build steps in order for each ready-made type; then the client calls builder.getResult().
     */
    public static class ResourceDirector {

        public void constructStudyRoom(ResourceBuilder builder, String name, int seats) {
            builder.buildName(name);
            builder.buildCategory(ResourceCategory.STUDY_ROOM);
            builder.buildCapacity(seats);
            builder.buildOwner("Library");
            builder.buildDescription("Quiet study room");
            builder.buildFeature(ResourceFeature.WHITEBOARD);
        }

        public void constructMeetingRoom(ResourceBuilder builder, String name, int seats) {
            builder.buildName(name);
            builder.buildCategory(ResourceCategory.MEETING_SPACE);
            builder.buildCapacity(seats);
            builder.buildOwner("Facilities Office");
            builder.buildDescription("Meeting room with presentation equipment");
            builder.buildFeature(ResourceFeature.PROJECTOR);
            builder.buildFeature(ResourceFeature.WHITEBOARD);
            builder.buildFeature(ResourceFeature.ACCESSIBLE);
        }

        public void constructLab(ResourceBuilder builder, String name, int benches) {
            builder.buildName(name);
            builder.buildCategory(ResourceCategory.LAB);
            builder.buildCapacity(benches);
            builder.buildOwner("Science Faculty");
            builder.buildDescription("Teaching laboratory");
            builder.buildFeature(ResourceFeature.LAB_BENCH);
            builder.buildFeature(ResourceFeature.WHITEBOARD);
        }

        public void constructProjector(ResourceBuilder builder, String name) {
            builder.buildName(name);
            builder.buildCapacity(1);
            builder.buildOwner("AV Services");
            builder.buildDescription("Portable projector");
            builder.buildFeature(ResourceFeature.PROJECTOR);
        }
    }

    // ===== 4. PATTERN: FLYWEIGHT (Lecture 7) =====

    /** ResourceFeature - Pattern: Flyweight, the shared unchangeable object ("Projector", "Whiteboard" ...). One per feature for the whole campus. */
    public final static class ResourceFeature {
        public static final String PROJECTOR = "Projector";
        public static final String WHITEBOARD = "Whiteboard";
        public static final String ACCESSIBLE = "Accessible";
        public static final String LAB_BENCH = "Lab Bench";

        private final String name;

        ResourceFeature(String name) { this.name = name; }

        public String getName() { return name; }

        @Override
        public String toString() { return name; }
    }

    /** CategoryProfile - Pattern: Flyweight, the shared unchangeable info of a category (required trainings, approval route name). One per category. */
    public final static class CategoryProfile {
        private final ResourceCategory category;
        private final Set<String> requiredTrainings;
        private final String approvalRoute;

        CategoryProfile(ResourceCategory category, Set<String> requiredTrainings, String approvalRoute) {
            this.category = category;
            this.requiredTrainings = Collections.unmodifiableSet(requiredTrainings);
            this.approvalRoute = approvalRoute;
        }

        public ResourceCategory getCategory() { return category; }
        public Set<String> getRequiredTrainings() { return requiredTrainings; }
        public String getApprovalRoute() { return approvalRoute; }
    }

    /**
     * ResourceFeatureFactory - Pattern: Flyweight, the factory (the pool). Like BookFactory in the lecture:
     * look the object up, create it only if it is missing, and always return the shared one.
     */
    public static class ResourceFeatureFactory {
        private static final Map<String, ResourceFeature> features = new LinkedHashMap<>();
        private static final Map<ResourceCategory, CategoryProfile> profiles = new EnumMap<>(ResourceCategory.class);
        private static int requests = 0;

        public static ResourceFeature getFeature(String name) {
            if (name == null || name.trim().isEmpty()) throw new IllegalArgumentException("Feature name is required");
            requests++;
            String key = name.trim().toLowerCase();
            if (features.get(key) == null) features.put(key, new ResourceFeature(name.trim()));
            return features.get(key);
        }

        public static CategoryProfile getProfile(ResourceCategory category) {
            if (profiles.get(category) == null) {
                Set<String> trainings = new LinkedHashSet<>();
                String route = "EquipmentRoute";
                if (category == ResourceCategory.STUDY_ROOM) route = "NoApprovalRoute";
                if (category == ResourceCategory.MEETING_SPACE) route = "AdminOnlyRoute";
                if (category == ResourceCategory.LAB) { route = "LabRoute"; trainings.add("LAB_SAFETY"); }
                profiles.put(category, new CategoryProfile(category, trainings, route));
            }
            return profiles.get(category);
        }

        // numbers used by scenario S4
        public static int getFeatureCount() { return features.size(); }
        public static int getProfileCount() { return profiles.size(); }
        public static int getRequestCount() { return requests; }
        public static List<String> getFeatureNames() {
            List<String> names = new ArrayList<>();
            for (ResourceFeature f : features.values()) names.add(f.getName());
            return names;
        }
    }
}

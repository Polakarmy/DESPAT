package cfers.demo;

import java.io.PrintStream;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;

import cfers.catalog.Catalog.Campus;
import cfers.catalog.Catalog.CatalogNode;
import cfers.catalog.Catalog.Equipment;
import cfers.catalog.Catalog.EquipmentBuilder;
import cfers.catalog.Catalog.MaintenancePeriod;
import cfers.catalog.Catalog.Resource;
import cfers.catalog.Catalog.ResourceCategory;
import cfers.catalog.Catalog.ResourceDirector;
import cfers.catalog.Catalog.ResourceFeature;
import cfers.catalog.Catalog.ResourceFeatureFactory;
import cfers.catalog.Catalog.Room;
import cfers.catalog.Catalog.RoomBuilder;
import cfers.catalog.Catalog.SampleCatalog;

/**
 * Scenarios - P2's two demos in one file: S3BuilderScenario and S4FlyweightScenario.
 * Each has public boolean run(PrintStream), so P1's ScenarioRunner can call them:
 *     new Scenarios.S3BuilderScenario().run(System.out)
 * Run from the command line:  java cfers.demo.Scenarios s3 | s4 | (nothing = both)
 */
public class Scenarios {
    public static void main(String[] args) {
        String which = args.length == 0 ? "both" : args[0].toLowerCase();
        boolean ok = true;
        if (which.equals("s3") || which.equals("both")) ok &= new S3BuilderScenario().run(System.out);
        if (which.equals("s4") || which.equals("both")) ok &= new S4FlyweightScenario().run(System.out);
        System.exit(ok ? 0 : 1);
    }

    // =====================================================================
    // S3 - BUILDER
    // =====================================================================

    /**
     * Scenario S3 - Builder (P2)
     * 1. The director builds a study room, a lab and a projector.
     * 2. A builder makes a custom room step by step.
     * 3. An invalid build (capacity 0) is rejected with a message.
     * 4. A building is closed for maintenance: everything under it becomes unavailable.
     */
    public static class S3BuilderScenario {
        private int failures;


        /** @return true when every check passed */
        public boolean run(PrintStream out) {
            failures = 0;
            ResourceDirector director = new ResourceDirector();
            RoomBuilder roomBuilder = new RoomBuilder();
            EquipmentBuilder equipmentBuilder = new EquipmentBuilder();

            out.println("=== S3 - BUILDER ===");

            out.println("\n[1] The director builds three ready-made types");
            director.constructStudyRoom(roomBuilder, "Study Room 101", 4);
            Room study = roomBuilder.getResult();
            director.constructLab(roomBuilder, "Organic Chemistry Lab", 24);
            Room lab = roomBuilder.getResult();
            director.constructProjector(equipmentBuilder, "Portable Projector 1");
            Equipment projector = equipmentBuilder.getResult();
            for (Resource r : new Resource[]{study, lab, projector}) out.println(r.describe() + "\n");
            check(out, "study room: STUDY_ROOM, whiteboard, NoApprovalRoute",
                    study.getCategory() == ResourceCategory.STUDY_ROOM && study.hasFeature("Whiteboard")
                            && study.getApprovalRoute().equals("NoApprovalRoute"));
            check(out, "lab: needs LAB_SAFETY training, LabRoute",
                    lab.getRequiredTrainings().contains("LAB_SAFETY") && lab.getApprovalRoute().equals("LabRoute"));
            check(out, "projector: equipment, capacity 1, has the Projector feature",
                    projector.getCategory() == ResourceCategory.EQUIPMENT && projector.getCapacity() == 1
                            && projector.hasFeature("Projector"));

            out.println("\n[2] A builder makes a custom room, one step at a time");
            RoomBuilder builder = new RoomBuilder();
            out.println("    buildName(\"Innovation Studio\")");
            builder.buildName("Innovation Studio");
            out.println("    buildCategory(MEETING_SPACE)");
            builder.buildCategory(ResourceCategory.MEETING_SPACE);
            out.println("    buildCapacity(16)");
            builder.buildCapacity(16);
            out.println("    buildFeature(Projector), buildFeature(Whiteboard), buildFeature(Accessible)");
            builder.buildFeature("Projector");
            builder.buildFeature("Whiteboard");
            builder.buildFeature("Accessible");
            out.println("    buildOwner(\"Innovation Hub\"), buildTraining(\"AV equipment\")");
            builder.buildOwner("Innovation Hub");
            builder.buildTraining("AV equipment");
            out.println("    getResult():");
            Room custom = builder.getResult();
            out.println(custom.describe() + "\n");
            check(out, "custom room has everything that was set",
                    custom.getCapacity() == 16 && custom.isAccessible() && custom.getOwner().equals("Innovation Hub")
                            && custom.getRequiredTrainings().contains("AV_EQUIPMENT"));

            out.println("\n[3] An invalid build is attempted (capacity 0)");
            RoomBuilder bad = new RoomBuilder();
            bad.buildName("Broken Room");
            bad.buildCategory(ResourceCategory.STUDY_ROOM);
            bad.buildCapacity(0);
            String message = null;
            try {
                bad.getResult();
            } catch (IllegalArgumentException ex) {
                message = ex.getMessage();
                out.println("    REJECTED -> " + message);
            }
            check(out, "capacity 0 is rejected with a message", message != null && message.contains("Capacity must be at least 1"));

            RoomBuilder noName = new RoomBuilder();
            noName.buildCategory(ResourceCategory.LAB);
            noName.buildCapacity(10);
            try {
                noName.getResult();
                check(out, "a room without a name is rejected", false);
            } catch (IllegalArgumentException ex) {
                out.println("    REJECTED -> " + ex.getMessage());
                check(out, "a room without a name is rejected", ex.getMessage().contains("Name is required"));
            }

            out.println("    fixing the first builder (its steps were kept): buildCapacity(6)");
            bad.buildCapacity(6);
            check(out, "after the fix the same builder gives a valid room", bad.getResult().getCapacity() == 6);

            out.println("\n[4] A building is closed for maintenance");
            Campus campus = SampleCatalog.create();
            CatalogNode science = null;
            for (CatalogNode b : campus.getChildren()) if (b.getName().equals("Science Complex")) science = b;
            CatalogNode engineering = null;
            for (CatalogNode b : campus.getChildren()) if (b.getName().equals("Engineering Hall")) engineering = b;

            LocalDate day = LocalDate.now().plusDays(1);
            while (day.getDayOfWeek() == DayOfWeek.FRIDAY || day.getDayOfWeek() == DayOfWeek.SATURDAY || day.getDayOfWeek() == DayOfWeek.SUNDAY)
                day = day.plusDays(1);
            LocalDateTime from = LocalDateTime.of(day, LocalTime.of(10, 0));
            LocalDateTime to = LocalDateTime.of(day, LocalTime.of(11, 0));

            out.println("    seats: Science Complex = " + science.getTotalCapacity() + ", whole campus = " + campus.getTotalCapacity());
            check(out, "building capacity = sum of its floors",
                    science.getTotalCapacity() == science.getChildren().get(0).getTotalCapacity() + science.getChildren().get(1).getTotalCapacity());

            out.println("    before closing (" + day + " 10:00-11:00):");
            boolean allFree = true;
            for (Resource r : science.getAllResources()) {
                out.println("      " + pad(r.getName()) + " " + (r.isAvailable(from, to) ? "available" : "UNAVAILABLE"));
                if (!r.isAvailable(from, to)) allFree = false;
            }
            check(out, "everything in Science Complex is available before the closure", allFree);

            out.println("    closing Science Complex for maintenance on " + day + " (08:00-18:00)");
            science.addMaintenance(new MaintenancePeriod(LocalDateTime.of(day, LocalTime.of(8, 0)),
                    LocalDateTime.of(day, LocalTime.of(18, 0)), "Fire-alarm inspection"));
            boolean allClosed = true;
            for (Resource r : science.getAllResources()) {
                out.println("      " + pad(r.getName()) + " " + (r.isAvailable(from, to) ? "available" : "UNAVAILABLE - " + r.getUnavailableReason(from, to)));
                if (r.isAvailable(from, to)) allClosed = false;
            }
            check(out, "every room and equipment under the building (" + science.getAllResources().size() + ") is now unavailable", allClosed);
            boolean otherFree = true;
            for (Resource r : engineering.getAllResources()) if (!r.isAvailable(from, to)) otherFree = false;
            check(out, "Engineering Hall is not affected", otherFree);

            out.println("\nS3 RESULT: " + (failures == 0 ? "PASS" : "FAIL (" + failures + ")"));
            return failures == 0;
        }

        private void check(PrintStream out, String what, boolean ok) {
            if (!ok) failures++;
            out.println("    [" + (ok ? "PASS" : "FAIL") + "] " + what);
        }

        private static String pad(String s) {
            StringBuilder sb = new StringBuilder(s);
            while (sb.length() < 22) sb.append(' ');
            return sb.toString();
        }
    }

    // =====================================================================
    // S4 - FLYWEIGHT
    // =====================================================================

    /**
     * Scenario S4 - Flyweight (P2, bonus)
     * 100 rooms use the same 4 features. Only a few feature objects exist, and two different
     * rooms point to the same feature object. Capacity, owner and so on stay inside each room.
     */
    public static class S4FlyweightScenario {
        private int failures;


        /** @return true when every check passed */
        public boolean run(PrintStream out) {
            failures = 0;
            out.println("=== S4 - FLYWEIGHT ===");

            int requestsBefore = ResourceFeatureFactory.getRequestCount();
            RoomBuilder builder = new RoomBuilder();
            List<Room> rooms = new ArrayList<>();
            for (int i = 1; i <= 100; i++) {
                builder.buildName("Room " + i);
                builder.buildCategory(ResourceCategory.STUDY_ROOM);
                builder.buildCapacity(2 + (i % 8));
                builder.buildOwner("Department " + (i % 7));
                builder.buildFeature(ResourceFeature.PROJECTOR);
                builder.buildFeature(ResourceFeature.WHITEBOARD);
                builder.buildFeature(ResourceFeature.ACCESSIBLE);
                builder.buildFeature(ResourceFeature.LAB_BENCH);
                rooms.add(builder.getResult());
            }

            int requests = ResourceFeatureFactory.getRequestCount() - requestsBefore;
            out.println("\n[1] Objects in the pool after building 100 rooms");
            out.println("    feature requests from the builder : " + requests);
            out.println("    feature objects that exist        : " + ResourceFeatureFactory.getFeatureCount() + " " + ResourceFeatureFactory.getFeatureNames());
            out.println("    category profiles that exist      : " + ResourceFeatureFactory.getProfileCount());
            out.println("    without the pool there would be   : " + requests + " feature objects");
            check(out, "100 rooms x 4 features = 400 requests", requests == 400);
            check(out, "only a few feature objects exist (less than 10, not 100 or more)", ResourceFeatureFactory.getFeatureCount() < 10);

            out.println("\n[2] Two different rooms point to the same feature object");
            Room first = rooms.get(0);
            Room last = rooms.get(99);
            boolean same = true;
            for (int i = 0; i < 4; i++) {
                ResourceFeature a = first.getFeatures().get(i);
                ResourceFeature b = last.getFeatures().get(i);
                out.println("    " + first.getName() + " -> " + a.getName() + "@" + Integer.toHexString(System.identityHashCode(a))
                        + "    " + last.getName() + " -> " + b.getName() + "@" + Integer.toHexString(System.identityHashCode(b))
                        + (a == b ? "   same object" : "   DIFFERENT"));
                if (a != b) same = false;
            }
            check(out, first.getName() + " and " + last.getName() + " share every feature object (==)", same);

            out.println("\n[3] Per-room data stays in the room");
            first.setCapacity(99);
            first.setOwner("Changed Owner");
            out.println("    " + first.getName() + ": capacity " + first.getCapacity() + ", owner " + first.getOwner()
                    + "   |   " + rooms.get(1).getName() + ": capacity " + rooms.get(1).getCapacity() + ", owner " + rooms.get(1).getOwner());
            check(out, "changing one room does not change another", rooms.get(1).getCapacity() != 99 && !rooms.get(1).getOwner().equals("Changed Owner"));

            out.println("\nS4 RESULT: " + (failures == 0 ? "PASS" : "FAIL (" + failures + ")"));
            return failures == 0;
        }

        private void check(PrintStream out, String what, boolean ok) {
            if (!ok) failures++;
            out.println("    [" + (ok ? "PASS" : "FAIL") + "] " + what);
        }
    }
}

package cfers.gui.catalog;

import java.awt.*;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.Enumeration;
import java.util.List;
import java.util.Set;
import javax.swing.*;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.DefaultTreeModel;
import javax.swing.tree.TreePath;

import cfers.catalog.Catalog.Building;
import cfers.catalog.Catalog.Campus;
import cfers.catalog.Catalog.CatalogNode;
import cfers.catalog.Catalog.CatalogService;
import cfers.catalog.Catalog.EquipmentBuilder;
import cfers.catalog.Catalog.Floor;
import cfers.catalog.Catalog.InMemoryCatalogService;
import cfers.catalog.Catalog.MaintenancePeriod;
import cfers.catalog.Catalog.OperatingHours;
import cfers.catalog.Catalog.Resource;
import cfers.catalog.Catalog.ResourceBuilder;
import cfers.catalog.Catalog.ResourceCategory;
import cfers.catalog.Catalog.ResourceFeature;
import cfers.catalog.Catalog.ResourceFeatureFactory;
import cfers.catalog.Catalog.Room;
import cfers.catalog.Catalog.RoomBuilder;
import cfers.catalog.Catalog.SampleCatalog;

/**
 * CatalogScreens - the three screens of P2 in one file: ResourceBrowserPanel, ResourceEditorDialog, SearchPanel.
 * main() opens them in one window (the resource browser and the search page as two tabs).
 * Study Room A and Meeting Room E101 are pretended to be booked 10:00-12:00 until P3's ledger exists.
 * Run: java cfers.gui.catalog.CatalogScreens
 */
public class CatalogScreens {
    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> {
            CatalogService service = new InMemoryCatalogService(SampleCatalog.create(),
                    (r, from, to) -> (r.getName().equals("Study Room A") || r.getName().equals("Meeting Room E101"))
                            && from.getHour() < 12 && to.getHour() > 10);

            JTabbedPane tabs = new JTabbedPane();
            tabs.addTab("Resource Browser", new ResourceBrowserPanel(service));
            tabs.addTab("Search", new SearchPanel(service));

            JFrame frame = new JFrame("CFERS - Resource Catalog");
            frame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
            frame.add(tabs, BorderLayout.CENTER);
            frame.setSize(1150, 700);
            frame.setLocationRelativeTo(null);
            frame.setVisible(true);
        });
    }

    // =====================================================================
    // SCREEN 1: RESOURCE BROWSER
    // =====================================================================

    /**
     * Resource browser screen: the tree Campus > Building > Floor > Room > Equipment on the left,
     * the details on the right, and buttons to add, edit, remove, set hours and close for maintenance.
     */
    public static class ResourceBrowserPanel extends JPanel {
        private final CatalogService service;
        private final JTree tree = new JTree();
        private final JTextArea details = new JTextArea();
        private final JButton addBtn = new JButton("Add");
        private final JButton editBtn = new JButton("Edit");
        private final JButton removeBtn = new JButton("Remove");
        private final JButton hoursBtn = new JButton("Set hours");
        private final JButton maintBtn = new JButton("Close for maintenance");
        private final JButton clearBtn = new JButton("Clear maintenance");
        private final JLabel status = new JLabel(" ");

        public ResourceBrowserPanel(CatalogService service) {
            this.service = service;
            setLayout(new BorderLayout(10, 10));
            setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));

            JPanel toolbar = new JPanel(new FlowLayout(FlowLayout.LEFT));
            toolbar.add(addBtn);
            toolbar.add(editBtn);
            toolbar.add(removeBtn);
            toolbar.add(hoursBtn);
            toolbar.add(maintBtn);
            toolbar.add(clearBtn);
            add(toolbar, BorderLayout.NORTH);

            details.setEditable(false);
            details.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 13));
            details.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
            JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, new JScrollPane(tree), new JScrollPane(details));
            split.setDividerLocation(330);
            add(split, BorderLayout.CENTER);
            add(status, BorderLayout.SOUTH);

            addBtn.addActionListener(e -> run(this::onAdd));
            editBtn.addActionListener(e -> run(this::onEdit));
            removeBtn.addActionListener(e -> run(this::onRemove));
            hoursBtn.addActionListener(e -> run(this::onHours));
            maintBtn.addActionListener(e -> run(this::onMaintenance));
            clearBtn.addActionListener(e -> run(this::onClearMaintenance));
            tree.addTreeSelectionListener(e -> onSelectionChanged());
            reload(null);
        }

        // ---- tree
        private void reload(CatalogNode select) {
            DefaultMutableTreeNode root = build(service.getCampus());
            tree.setModel(new DefaultTreeModel(root));
            for (int i = 0; i < tree.getRowCount(); i++) tree.expandRow(i);
            DefaultMutableTreeNode target = root;
            Enumeration<?> all = root.depthFirstEnumeration();
            while (all.hasMoreElements()) {
                DefaultMutableTreeNode t = (DefaultMutableTreeNode) all.nextElement();
                if (t.getUserObject() == select) target = t;
            }
            tree.setSelectionPath(new TreePath(target.getPath()));
        }

        private DefaultMutableTreeNode build(CatalogNode node) {
            DefaultMutableTreeNode t = new DefaultMutableTreeNode(node);
            for (CatalogNode child : node.getChildren()) t.add(build(child));
            return t;
        }

        private CatalogNode selected() {
            TreePath p = tree.getSelectionPath();
            return p == null ? null : (CatalogNode) ((DefaultMutableTreeNode) p.getLastPathComponent()).getUserObject();
        }

        private void onSelectionChanged() {
            CatalogNode n = selected();
            if (n == null) return;
            String child = n instanceof Campus ? "building" : n instanceof Building ? "floor" : n instanceof Floor ? "room"
                    : n instanceof Room ? "equipment" : null;
            addBtn.setText(child == null ? "Add" : "Add " + child);
            addBtn.setEnabled(child != null);
            removeBtn.setEnabled(n.getParent() != null);
            clearBtn.setEnabled(!n.getOwnMaintenance().isEmpty());
            details.setText(describe(n));
            details.setCaretPosition(0);
        }

        // ---- buttons
        private void run(Runnable action) {
            try {
                action.run();
            } catch (RuntimeException ex) {
                JOptionPane.showMessageDialog(this, ex.getMessage(), "Error", JOptionPane.ERROR_MESSAGE);
            }
        }

        private void onAdd() {
            CatalogNode n = selected();
            CatalogNode added = null;
            if (n instanceof Campus) {
                String name = ask("Building name:", "");
                if (name != null) service.add(n, added = new Building(name));
            } else if (n instanceof Building) {
                String name = ask("Floor name (for example Floor 3):", "");
                if (name != null) service.add(n, added = new Floor(name));
            } else if (n instanceof Floor) {
                added = ResourceEditorDialog.showCreate(this, false);
                if (added != null) service.add(n, added);
            } else if (n instanceof Room) {
                added = ResourceEditorDialog.showCreate(this, true);
                if (added != null) service.add(n, added);
            }
            if (added != null) {
                reload(added);
                status.setText(added.getTypeName() + " \"" + added.getName() + "\" added.");
            }
        }

        private void onEdit() {
            CatalogNode n = selected();
            if (n instanceof Resource) {
                if (ResourceEditorDialog.showEdit(this, service, (Resource) n)) reload(n);
            } else {
                String name = ask("New name:", n.getName());
                if (name != null) {
                    service.rename(n, name);
                    reload(n);
                }
            }
        }

        private void onRemove() {
            CatalogNode n = selected();
            int count = n.getAllResources().size();
            int ok = JOptionPane.showConfirmDialog(this, "Remove \"" + n.getName() + "\" and the " + count + " resource(s) inside it?",
                    "Confirm", JOptionPane.OK_CANCEL_OPTION, JOptionPane.WARNING_MESSAGE);
            if (ok != JOptionPane.OK_OPTION) return;
            CatalogNode parent = n.getParent();
            service.remove(n);
            reload(parent);
            status.setText("Removed " + n.getName() + ".");
        }

        private void onHours() {
            CatalogNode n = selected();
            OperatingHours own = n.getOwnHours();
            OperatingHours now = n.getHours();
            JCheckBox inherit = new JCheckBox("Use the hours of the parent", own == null);
            JSpinner open = new JSpinner(new SpinnerNumberModel(now.getOpenHour(), 0, 23, 1));
            JSpinner close = new JSpinner(new SpinnerNumberModel(now.getCloseHour(), 1, 24, 1));
            JCheckBox[] days = new JCheckBox[7];
            JPanel dayPanel = new JPanel(new GridLayout(1, 7));
            for (int i = 0; i < 7; i++) {
                DayOfWeek d = DayOfWeek.of(i + 1);
                days[i] = new JCheckBox(d.name().charAt(0) + d.name().substring(1, 3).toLowerCase(), now.getDays().contains(d));
                dayPanel.add(days[i]);
            }
            JPanel p = new JPanel(new GridLayout(0, 1, 5, 5));
            p.add(new JLabel("Hours now: " + n.describeHours()));
            p.add(inherit);
            p.add(new JLabel("Open hour (0-23):"));
            p.add(open);
            p.add(new JLabel("Close hour (1-24):"));
            p.add(close);
            p.add(dayPanel);
            int ok = JOptionPane.showConfirmDialog(this, p, "Opening hours - " + n.getName() + " (applies to everything below)",
                    JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
            if (ok != JOptionPane.OK_OPTION) return;
            if (inherit.isSelected()) {
                service.setHours(n, null);
            } else {
                Set<DayOfWeek> selectedDays = EnumSet.noneOf(DayOfWeek.class);
                for (int i = 0; i < 7; i++) if (days[i].isSelected()) selectedDays.add(DayOfWeek.of(i + 1));
                service.setHours(n, new OperatingHours((Integer) open.getValue(), (Integer) close.getValue(), selectedDays));
            }
            reload(n);
        }

        private void onMaintenance() {
            CatalogNode n = selected();
            JTextField reason = new JTextField("Scheduled maintenance");
            JTextField fromDate = new JTextField(LocalDate.now().plusDays(1).toString());
            JSpinner fromHour = new JSpinner(new SpinnerNumberModel(8, 0, 23, 1));
            JTextField toDate = new JTextField(LocalDate.now().plusDays(1).toString());
            JSpinner toHour = new JSpinner(new SpinnerNumberModel(18, 0, 23, 1));
            JPanel p = new JPanel(new GridLayout(0, 2, 5, 5));
            p.add(new JLabel("Reason:"));
            p.add(reason);
            p.add(new JLabel("From date (YYYY-MM-DD):"));
            p.add(fromDate);
            p.add(new JLabel("From hour:"));
            p.add(fromHour);
            p.add(new JLabel("Until date (YYYY-MM-DD):"));
            p.add(toDate);
            p.add(new JLabel("Until hour:"));
            p.add(toHour);
            int ok = JOptionPane.showConfirmDialog(this, p, "Close \"" + n.getName() + "\" for maintenance ("
                    + n.getAllResources().size() + " resources inside)", JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
            if (ok != JOptionPane.OK_OPTION) return;
            LocalDateTime from;
            LocalDateTime to;
            try {
                from = LocalDate.parse(fromDate.getText().trim()).atTime((Integer) fromHour.getValue(), 0);
                to = LocalDate.parse(toDate.getText().trim()).atTime((Integer) toHour.getValue(), 0);
            } catch (java.time.format.DateTimeParseException ex) {
                throw new IllegalArgumentException("A date must look like 2026-12-31");
            }
            service.addMaintenance(n, new MaintenancePeriod(from, to, reason.getText()));
            reload(n);
            status.setText("Maintenance added.");
        }

        private void onClearMaintenance() {
            CatalogNode n = selected();
            service.clearMaintenance(n);
            reload(n);
            status.setText("Maintenance cleared.");
        }

        private String ask(String prompt, String initial) {
            String s = (String) JOptionPane.showInputDialog(this, prompt, "CFERS", JOptionPane.PLAIN_MESSAGE, null, null, initial);
            return s == null || s.trim().isEmpty() ? null : s.trim();
        }

        // ---- details
        private String describe(CatalogNode n) {
            StringBuilder sb = new StringBuilder();
            if (n instanceof Resource) {
                sb.append(((Resource) n).describe()).append("\n");
                if (!((Resource) n).getDescription().isEmpty()) sb.append("  Note:       ").append(((Resource) n).getDescription()).append("\n");
            } else {
                sb.append("  Name:       ").append(n.getName()).append("\n");
                sb.append("  Type:       ").append(n.getTypeName()).append("\n");
                sb.append("  Seats:      ").append(n.getTotalCapacity()).append(" (adds up everything below)\n");
                sb.append("  Resources:  ").append(n.getAllResources().size()).append("\n");
                sb.append("  Hours:      ").append(n.describeHours()).append("\n");
            }
            sb.append("\n  Maintenance:\n");
            boolean any = false;
            for (CatalogNode x = n; x != null; x = x.getParent()) {
                for (MaintenancePeriod p : x.getOwnMaintenance()) {
                    sb.append("    ").append(p.getReason()).append("  ").append(p.getStart()).append(" -> ").append(p.getEnd())
                      .append(x == n ? "" : "   (inherited from " + x.getName() + ")").append("\n");
                    any = true;
                }
            }
            if (!any) sb.append("    none planned\n");
            LocalDateTime now = LocalDateTime.now().withMinute(0).withSecond(0).withNano(0);
            String reason = n.getUnavailableReason(now, now.plusHours(1));
            sb.append("\n  Right now:  ").append(reason == null ? "Open" : "Not available - " + reason).append("\n");
            return sb.toString();
        }
    }

    // =====================================================================
    // SCREEN 2: RESOURCE EDITOR (opens from the browser)
    // =====================================================================

    /**
     * Resource editor screen: create a room or equipment (through the Builder) or edit an existing one.
     */
    public static class ResourceEditorDialog extends JDialog {
        private static final String[] STANDARD = {ResourceFeature.PROJECTOR, ResourceFeature.WHITEBOARD,
                ResourceFeature.ACCESSIBLE, ResourceFeature.LAB_BENCH};

        private final boolean equipment;
        private final Resource editing;                 // null when creating
        private final CatalogService service;

        private final JTextField nameField = new JTextField(20);
        private final JComboBox<ResourceCategory> typeBox = new JComboBox<>(
                new ResourceCategory[]{ResourceCategory.STUDY_ROOM, ResourceCategory.MEETING_SPACE, ResourceCategory.LAB});
        private final JSpinner capacityField = new JSpinner(new SpinnerNumberModel(4, 0, 5000, 1));
        private final JTextField ownerField = new JTextField(20);
        private final JTextField descriptionField = new JTextField(20);
        private final JCheckBox[] featureBoxes = new JCheckBox[STANDARD.length];
        private final JTextField otherFeaturesField = new JTextField(20);
        private final JTextField trainingsField = new JTextField(20);

        private Resource result;
        private boolean saved;

        private ResourceEditorDialog(Component parent, boolean equipment, CatalogService service, Resource editing) {
            super(parent == null ? null : SwingUtilities.getWindowAncestor(parent),
                    editing == null ? (equipment ? "New equipment" : "New room") : "Edit " + editing.getName(),
                    Dialog.ModalityType.APPLICATION_MODAL);
            this.equipment = equipment;
            this.service = service;
            this.editing = editing;

            setLayout(new BorderLayout(10, 10));
            JPanel form = new JPanel(new GridLayout(0, 2, 10, 8));
            form.setBorder(BorderFactory.createEmptyBorder(15, 15, 5, 15));
            form.add(new JLabel("Name:"));
            form.add(nameField);
            if (!equipment) {
                form.add(new JLabel("Type:"));
                form.add(typeBox);
            }
            form.add(new JLabel("Capacity:"));
            form.add(capacityField);
            form.add(new JLabel("Owner:"));
            form.add(ownerField);
            form.add(new JLabel("Description:"));
            form.add(descriptionField);
            JPanel featurePanel = new JPanel(new GridLayout(2, 2));
            for (int i = 0; i < STANDARD.length; i++) {
                featureBoxes[i] = new JCheckBox(STANDARD[i]);
                featurePanel.add(featureBoxes[i]);
            }
            form.add(new JLabel("Features:"));
            form.add(featurePanel);
            form.add(new JLabel("Other features (comma separated):"));
            form.add(otherFeaturesField);
            form.add(new JLabel("Extra trainings (comma separated):"));
            form.add(trainingsField);
            add(form, BorderLayout.CENTER);

            JButton okBtn = new JButton(editing == null ? "Create" : "Save");
            okBtn.addActionListener(e -> onOk());
            JButton cancelBtn = new JButton("Cancel");
            cancelBtn.addActionListener(e -> dispose());
            JPanel buttons = new JPanel();
            buttons.add(okBtn);
            buttons.add(cancelBtn);
            add(buttons, BorderLayout.SOUTH);

            if (equipment && editing == null) capacityField.setValue(1);
            if (editing != null) load(editing);
            pack();
            setLocationRelativeTo(parent);
        }

        /** Opens the dialog for a new room (or new equipment). Returns the built resource, or null if cancelled. */
        public static Resource showCreate(Component parent, boolean equipment) {
            ResourceEditorDialog d = new ResourceEditorDialog(parent, equipment, null, null);
            d.setVisible(true);
            return d.result;
        }

        /** Opens the dialog for an existing resource. Returns true when the changes were saved. */
        public static boolean showEdit(Component parent, CatalogService service, Resource resource) {
            ResourceEditorDialog d = new ResourceEditorDialog(parent, resource.getCategory() == ResourceCategory.EQUIPMENT, service, resource);
            d.setVisible(true);
            return d.saved;
        }

        private void load(Resource r) {
            nameField.setText(r.getName());
            typeBox.setSelectedItem(r.getCategory());
            typeBox.setEnabled(false);                       // the type of a resource does not change
            capacityField.setValue(r.getCapacity());
            ownerField.setText(r.getOwner());
            descriptionField.setText(r.getDescription());
            List<String> others = new ArrayList<>();
            for (ResourceFeature f : r.getFeatures()) {
                boolean standard = false;
                for (int i = 0; i < STANDARD.length; i++) {
                    if (STANDARD[i].equalsIgnoreCase(f.getName())) {
                        featureBoxes[i].setSelected(true);
                        standard = true;
                    }
                }
                if (!standard) others.add(f.getName());
            }
            otherFeaturesField.setText(String.join(", ", others));
            trainingsField.setText(String.join(", ", r.getExtraTrainings()));
        }

        private List<String> chosenFeatures() {
            List<String> names = new ArrayList<>();
            for (int i = 0; i < STANDARD.length; i++) if (featureBoxes[i].isSelected()) names.add(STANDARD[i]);
            names.addAll(split(otherFeaturesField.getText()));
            return names;
        }

        private static List<String> split(String text) {
            List<String> parts = new ArrayList<>();
            for (String s : text.split(",")) if (!s.trim().isEmpty()) parts.add(s.trim());
            return parts;
        }

        private void onOk() {
            try {
                if (editing == null) create(); else save();
            } catch (IllegalArgumentException ex) {
                JOptionPane.showMessageDialog(this, ex.getMessage(), "Cannot save", JOptionPane.ERROR_MESSAGE);
            }
        }

        /** Creating: every field goes into the builder, and getResult() rejects bad input (for example capacity 0). */
        private void create() {
            ResourceBuilder builder = equipment ? new EquipmentBuilder() : new RoomBuilder();
            builder.buildName(nameField.getText());
            if (!equipment) builder.buildCategory((ResourceCategory) typeBox.getSelectedItem());
            builder.buildCapacity((Integer) capacityField.getValue());
            builder.buildOwner(ownerField.getText());
            builder.buildDescription(descriptionField.getText());
            for (String f : chosenFeatures()) builder.buildFeature(f);
            for (String t : split(trainingsField.getText())) builder.buildTraining(t);
            result = builder.getResult();
            dispose();
        }

        private void save() {
            if (nameField.getText().trim().isEmpty()) throw new IllegalArgumentException("Name is required");
            Resource.checkCapacity((Integer) capacityField.getValue());
            List<ResourceFeature> shared = new ArrayList<>();
            for (String f : chosenFeatures()) shared.add(ResourceFeatureFactory.getFeature(f));
            editing.setName(nameField.getText());
            editing.setCapacity((Integer) capacityField.getValue());
            editing.setOwner(ownerField.getText());
            editing.setDescription(descriptionField.getText());
            editing.setFeatures(shared);
            editing.clearExtraTrainings();
            for (String t : split(trainingsField.getText())) editing.addTraining(t);
            service.update(editing);
            saved = true;
            dispose();
        }
    }

    // =====================================================================
    // SCREEN 3: SEARCH PAGE
    // =====================================================================

    /**
     * Search page: filter by text, type, capacity, accessibility, features and free time.
     * The table shows for each result whether it is free in the chosen time (and why not).
     */
    public static class SearchPanel extends JPanel {
        private static final String[] FEATURES = {ResourceFeature.PROJECTOR, ResourceFeature.WHITEBOARD, ResourceFeature.LAB_BENCH};

        private final CatalogService service;
        private final JTextField textField = new JTextField(12);
        private final JComboBox<Object> typeBox = new JComboBox<>();
        private final JSpinner capacityField = new JSpinner(new SpinnerNumberModel(1, 1, 1000, 1));
        private final JCheckBox accessibleBox = new JCheckBox("Accessible");
        private final JCheckBox[] featureBoxes = new JCheckBox[FEATURES.length];
        private final JCheckBox timeBox = new JCheckBox("Free on", true);
        private final JTextField dateField = new JTextField(LocalDate.now().plusDays(1).toString(), 8);
        private final JSpinner fromHour = new JSpinner(new SpinnerNumberModel(10, 0, 23, 1));
        private final JSpinner toHour = new JSpinner(new SpinnerNumberModel(11, 1, 24, 1));
        private final JCheckBox onlyFreeBox = new JCheckBox("Hide the ones that are not free");
        private final DefaultTableModel model = new DefaultTableModel(
                new String[]{"Resource", "Type", "Location", "Seats", "Features", "Status"}, 0) {
            @Override public boolean isCellEditable(int row, int col) { return false; }
        };
        private final JTable table = new JTable(model);
        private final JLabel summary = new JLabel(" ");

        public SearchPanel(CatalogService service) {
            this.service = service;
            setLayout(new BorderLayout(10, 10));
            setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));

            typeBox.addItem("Any type");
            for (ResourceCategory c : ResourceCategory.values()) typeBox.addItem(c);

            JPanel row1 = new JPanel(new FlowLayout(FlowLayout.LEFT));
            row1.add(new JLabel("Text:"));
            row1.add(textField);
            row1.add(new JLabel("Type:"));
            row1.add(typeBox);
            row1.add(new JLabel("Min capacity:"));
            row1.add(capacityField);
            row1.add(accessibleBox);
            for (int i = 0; i < FEATURES.length; i++) {
                featureBoxes[i] = new JCheckBox(FEATURES[i]);
                row1.add(featureBoxes[i]);
            }
            JPanel row2 = new JPanel(new FlowLayout(FlowLayout.LEFT));
            row2.add(timeBox);
            row2.add(dateField);
            row2.add(new JLabel("from"));
            row2.add(fromHour);
            row2.add(new JLabel("to"));
            row2.add(toHour);
            row2.add(onlyFreeBox);
            JButton searchBtn = new JButton("Search");
            searchBtn.addActionListener(e -> search());
            row2.add(searchBtn);

            JPanel top = new JPanel(new GridLayout(2, 1));
            top.add(row1);
            top.add(row2);
            add(top, BorderLayout.NORTH);

            table.setRowHeight(24);
            int[] widths = {160, 120, 260, 50, 200, 280};
            for (int i = 0; i < widths.length; i++) table.getColumnModel().getColumn(i).setPreferredWidth(widths[i]);
            table.getColumnModel().getColumn(5).setCellRenderer(new StatusRenderer());
            add(new JScrollPane(table), BorderLayout.CENTER);
            add(summary, BorderLayout.SOUTH);
            search();
        }

        private void search() {
            try {
                ResourceCategory category = typeBox.getSelectedItem() instanceof ResourceCategory
                        ? (ResourceCategory) typeBox.getSelectedItem() : null;
                List<String> features = new ArrayList<>();
                for (JCheckBox b : featureBoxes) if (b.isSelected()) features.add(b.getText());
                List<Resource> hits = service.search(textField.getText(), category, (Integer) capacityField.getValue(),
                        accessibleBox.isSelected(), features);

                LocalDateTime from = null;
                LocalDateTime to = null;
                if (timeBox.isSelected()) {
                    LocalDate date = LocalDate.parse(dateField.getText().trim());
                    from = date.atTime((Integer) fromHour.getValue(), 0);
                    to = date.atStartOfDay().plusHours((Integer) toHour.getValue());
                    if (onlyFreeBox.isSelected()) hits = service.onlyFree(hits, from, to);
                }

                model.setRowCount(0);
                int free = 0;
                for (Resource r : hits) {
                    String status = "-";
                    if (from != null) {
                        String reason = service.getUnavailableReason(r, from, to);
                        status = reason == null ? "Free" : reason;
                        if (reason == null) free++;
                    }
                    model.addRow(new Object[]{r.getName(), r.getCategory().getLabel(), r.getParent() == null ? "" : r.getParent().getPath(),
                            r.getCapacity(), r.getFeatures().toString().replaceAll("^\\[|\\]$", ""), status});
                }
                summary.setText(hits.size() + " resource(s) found" + (from == null ? "" : ", " + free + " free"));
            } catch (DateTimeParseException ex) {
                JOptionPane.showMessageDialog(this, "The date must look like 2026-12-31", "Error", JOptionPane.ERROR_MESSAGE);
            } catch (RuntimeException ex) {
                JOptionPane.showMessageDialog(this, ex.getMessage(), "Error", JOptionPane.ERROR_MESSAGE);
            }
        }

        /** Green text for free, red for not free (the words say the same, so colour is not the only signal). */
        private static class StatusRenderer extends DefaultTableCellRenderer {
            @Override
            public Component getTableCellRendererComponent(JTable t, Object value, boolean sel, boolean focus, int row, int col) {
                super.getTableCellRendererComponent(t, value, sel, focus, row, col);
                if (!sel && !"-".equals(value)) {
                    boolean free = "Free".equals(value);
                    setForeground(free ? new Color(0x17592A) : new Color(0x8A1C1C));
                    setBackground(free ? new Color(0xE3F4E8) : new Color(0xFBE6E6));
                } else if (!sel) {
                    setForeground(Color.BLACK);
                    setBackground(Color.WHITE);
                }
                return this;
            }
        }
    }
}

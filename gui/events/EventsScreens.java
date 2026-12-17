package cfers.gui.events;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridLayout;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.List;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSpinner;
import javax.swing.JSplitPane;
import javax.swing.JTabbedPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.SpinnerNumberModel;
import javax.swing.SwingUtilities;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;

import cfers.accounts.Accounts.Account;
import cfers.accounts.Accounts.AdministratorRoleFactory;
import cfers.accounts.Accounts.EligibilityChecker;
import cfers.accounts.Accounts.SessionContext;
import cfers.accounts.Accounts.StudentRoleFactory;
import cfers.catalog.Catalog.CatalogService;
import cfers.catalog.Catalog.InMemoryCatalogService;
import cfers.catalog.Catalog.Resource;
import cfers.catalog.Catalog.SampleCatalog;
import cfers.events.Events.AuditLogReservationService;
import cfers.events.Events.Booking;
import cfers.events.Events.DailySchedule;
import cfers.events.Events.DailySchedule.SlotStatus;
import cfers.events.Events.DailySchedule.TimeSlot;
import cfers.events.Events.EventLog;
import cfers.events.Events.FairShareStrategy;
import cfers.events.Events.FifoStrategy;
import cfers.events.Events.Inbox;
import cfers.events.Events.InboxMessage;
import cfers.events.Events.InMemoryFakeReservationService;
import cfers.events.Events.NotificationReservationService;
import cfers.events.Events.ReservationService;
import cfers.events.Events.RolePriorityStrategy;
import cfers.events.Events.Waitlist;
import cfers.events.Events.WaitlistEntry;
import cfers.events.Events.WaitlistOrderStrategy;
import cfers.events.Events.WaitlistReservationService;
import cfers.events.Events.WaitlistStatus;

/**
 * EventsScreens - P5's three screens: NotificationsPanel, WaitlistPanel, and DailySchedulePanel.
 * Matches P2's Swing look and feel, uses clear error dialogs, and confirms destructive actions.
 */
public class EventsScreens {

    private static final DateTimeFormatter TS_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> {
            EventLog log = new EventLog();
            Inbox inbox = new Inbox();
            Waitlist waitlist = new Waitlist(log);
            EligibilityChecker checker = new EligibilityChecker();
            InMemoryFakeReservationService core = new InMemoryFakeReservationService();
            ReservationService decorated = new NotificationReservationService(
                    new WaitlistReservationService(
                            new AuditLogReservationService(core, log),
                            waitlist, checker, log),
                    inbox);
            CatalogService catalog = new InMemoryCatalogService(SampleCatalog.create(), decorated);
            SessionContext session = new SessionContext();
            Account demoUser = new AdministratorRoleFactory().createAccount("adm1", "Admin Demo", "admin@campus.edu");
            Account student = new StudentRoleFactory().createAccount("stu1", "Ali Student", "ali@campus.edu");
            session.login(demoUser);
            inbox.send(demoUser.getId(), "Welcome", "Notifications inbox is ready.");
            inbox.send(student.getId(), "Welcome", "Student inbox is ready.");

            JTabbedPane tabs = new JTabbedPane();
            tabs.addTab("Daily Schedule", new DailySchedulePanel(catalog, decorated, waitlist, session));
            tabs.addTab("Waitlist", new WaitlistPanel(catalog, decorated, waitlist, session));
            tabs.addTab("Notifications", new NotificationsPanel(inbox, session));

            JFrame frame = new JFrame("CFERS - Events, Waitlist & Notifications");
            frame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
            frame.add(tabs, BorderLayout.CENTER);
            frame.setSize(1150, 700);
            frame.setLocationRelativeTo(null);
            frame.setVisible(true);
        });
    }

    // =====================================================================
    // SCREEN 1: NOTIFICATIONS INBOX
    // =====================================================================

    /** Notification inbox screen showing messages for the logged-in user (or all for Admin). */
    public static class NotificationsPanel extends JPanel {
        private final Inbox inbox;
        private final SessionContext session;
        private final JCheckBox showAllBox = new JCheckBox("Show all users (Admin)");
        private final JLabel unreadLabel = new JLabel(" ");
        private final DefaultTableModel model = new DefaultTableModel(
                new String[]{"ID", "Status", "Time", "Recipient", "Title", "Message"}, 0) {
            @Override public boolean isCellEditable(int row, int col) { return false; }
        };
        private final JTable table = new JTable(model);
        private final JTextArea preview = new JTextArea(4, 40);

        public NotificationsPanel(Inbox inbox, SessionContext session) {
            this.inbox = inbox;
            this.session = session;
            setLayout(new BorderLayout(10, 10));
            setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));

            JPanel toolbar = new JPanel(new FlowLayout(FlowLayout.LEFT));
            JButton markReadBtn = new JButton("Mark Read");
            JButton markAllBtn = new JButton("Mark All Read");
            JButton refreshBtn = new JButton("Refresh");
            toolbar.add(markReadBtn);
            toolbar.add(markAllBtn);
            toolbar.add(refreshBtn);
            toolbar.add(showAllBox);
            toolbar.add(unreadLabel);
            add(toolbar, BorderLayout.NORTH);

            table.setRowHeight(24);
            table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
            int[] widths = {70, 80, 140, 100, 180, 420};
            for (int i = 0; i < widths.length; i++) table.getColumnModel().getColumn(i).setPreferredWidth(widths[i]);
            table.getColumnModel().getColumn(1).setCellRenderer(new ReadRenderer());

            preview.setEditable(false);
            preview.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 13));
            preview.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));

            JSplitPane split = new JSplitPane(JSplitPane.VERTICAL_SPLIT, new JScrollPane(table), new JScrollPane(preview));
            split.setDividerLocation(380);
            add(split, BorderLayout.CENTER);

            table.getSelectionModel().addListSelectionListener(e -> onSelect());
            markReadBtn.addActionListener(e -> onMarkRead());
            markAllBtn.addActionListener(e -> onMarkAllRead());
            refreshBtn.addActionListener(e -> refresh());
            showAllBox.addActionListener(e -> refresh());

            inbox.addChangeListener(() -> SwingUtilities.invokeLater(this::refresh));
            session.addChangeListener(() -> SwingUtilities.invokeLater(this::refresh));
            refresh();
        }

        public void refresh() {
            Account user = session.getCurrentAccount();
            boolean isAdmin = user != null && user.getPermissions().canManageUsersAndTrainings();
            showAllBox.setEnabled(isAdmin);
            if (!isAdmin) showAllBox.setSelected(false);

            model.setRowCount(0);
            if (user == null) {
                unreadLabel.setText("Not logged in");
                preview.setText("Log in to view notifications.");
                return;
            }
            List<InboxMessage> list = showAllBox.isSelected()
                    ? inbox.getAllMessages()
                    : inbox.getMessagesForUser(user.getId());
            for (int i = list.size() - 1; i >= 0; i--) {
                InboxMessage m = list.get(i);
                model.addRow(new Object[]{
                        m.getId(),
                        m.isRead() ? "Read" : "UNREAD",
                        m.getTimestamp().format(TS_FMT),
                        m.getUserId(),
                        m.getTitle(),
                        m.getBody()
                });
            }
            int unread = inbox.getUnreadCount(user.getId());
            unreadLabel.setText("Unread for " + user.getName() + ": " + unread);
            if (model.getRowCount() == 0) preview.setText("No notifications.");
        }

        private void onSelect() {
            int row = table.getSelectedRow();
            if (row < 0) return;
            preview.setText(String.format("ID: %s\nStatus: %s\nTime: %s\nUser: %s\nTitle: %s\n\n%s",
                    model.getValueAt(row, 0), model.getValueAt(row, 1), model.getValueAt(row, 2),
                    model.getValueAt(row, 3), model.getValueAt(row, 4), model.getValueAt(row, 5)));
        }

        private void onMarkRead() {
            int row = table.getSelectedRow();
            if (row < 0) {
                JOptionPane.showMessageDialog(this, "Select a message first.", "Notifications", JOptionPane.INFORMATION_MESSAGE);
                return;
            }
            inbox.markRead((String) model.getValueAt(row, 0));
        }

        private void onMarkAllRead() {
            Account user = session.getCurrentAccount();
            if (user == null) return;
            inbox.markAllRead(user.getId());
        }

        private static class ReadRenderer extends DefaultTableCellRenderer {
            @Override
            public Component getTableCellRendererComponent(JTable t, Object val, boolean sel, boolean foc, int row, int col) {
                super.getTableCellRendererComponent(t, val, sel, foc, row, col);
                if (!sel) {
                    boolean unread = "UNREAD".equals(val);
                    setForeground(unread ? new Color(0x8A4B00) : new Color(0x444444));
                    setBackground(unread ? new Color(0xFFF3D6) : Color.WHITE);
                    setFont(getFont().deriveFont(unread ? Font.BOLD : Font.PLAIN));
                }
                return this;
            }
        }
    }

    // =====================================================================
    // SCREEN 2: WAITLIST (WITH RUNTIME STRATEGY SELECTOR)
    // =====================================================================

    /** Waitlist screen: join, leave, claim offers, and switch WaitlistOrderStrategy at runtime. */
    public static class WaitlistPanel extends JPanel {
        private static final WaitlistOrderStrategy[] STRATEGIES = {
                new FifoStrategy(),
                new RolePriorityStrategy(),
                new FairShareStrategy()
        };

        private final CatalogService catalog;
        private final ReservationService reservations;
        private final Waitlist waitlist;
        private final SessionContext session;

        private final JComboBox<String> strategyBox = new JComboBox<>();
        private final JComboBox<Resource> resourceBox = new JComboBox<>();
        private final JTextField dateField = new JTextField(LocalDate.now().plusDays(1).toString(), 9);
        private final JSpinner fromHour = new JSpinner(new SpinnerNumberModel(10, 0, 23, 1));
        private final JSpinner toHour = new JSpinner(new SpinnerNumberModel(11, 1, 24, 1));
        private final DefaultTableModel model = new DefaultTableModel(
                new String[]{"Entry ID", "Resource", "Slot", "User", "Role", "Bookings", "Queue Pos", "Status", "Expires / Note"}, 0) {
            @Override public boolean isCellEditable(int row, int col) { return false; }
        };
        private final JTable table = new JTable(model);
        private final JLabel statusLabel = new JLabel(" ");

        public WaitlistPanel(CatalogService catalog, ReservationService reservations, Waitlist waitlist, SessionContext session) {
            this.catalog = catalog;
            this.reservations = reservations;
            this.waitlist = waitlist;
            this.session = session;
            setLayout(new BorderLayout(10, 10));
            setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));

            for (WaitlistOrderStrategy s : STRATEGIES) strategyBox.addItem(s.getName());
            reloadResources();

            JPanel strategyBar = new JPanel(new FlowLayout(FlowLayout.LEFT));
            strategyBar.add(new JLabel("Waitlist order strategy:"));
            strategyBar.add(strategyBox);
            JButton joinBtn = new JButton("Join Waitlist");
            JButton leaveBtn = new JButton("Leave Selected");
            JButton claimBtn = new JButton("Claim Offer");
            JButton refreshBtn = new JButton("Refresh");
            strategyBar.add(joinBtn);
            strategyBar.add(leaveBtn);
            strategyBar.add(claimBtn);
            strategyBar.add(refreshBtn);

            JPanel joinBar = new JPanel(new FlowLayout(FlowLayout.LEFT));
            joinBar.add(new JLabel("Resource:"));
            joinBar.add(resourceBox);
            joinBar.add(new JLabel("Date:"));
            joinBar.add(dateField);
            joinBar.add(new JLabel("From:"));
            joinBar.add(fromHour);
            joinBar.add(new JLabel("To:"));
            joinBar.add(toHour);

            JPanel top = new JPanel(new GridLayout(2, 1));
            top.add(strategyBar);
            top.add(joinBar);
            add(top, BorderLayout.NORTH);

            table.setRowHeight(24);
            table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
            int[] widths = {70, 150, 150, 120, 110, 65, 75, 85, 250};
            for (int i = 0; i < widths.length; i++) table.getColumnModel().getColumn(i).setPreferredWidth(widths[i]);
            table.getColumnModel().getColumn(7).setCellRenderer(new WaitlistStatusRenderer());
            add(new JScrollPane(table), BorderLayout.CENTER);
            add(statusLabel, BorderLayout.SOUTH);

            strategyBox.addActionListener(e -> onStrategyChange());
            joinBtn.addActionListener(e -> run(this::onJoin));
            leaveBtn.addActionListener(e -> run(this::onLeave));
            claimBtn.addActionListener(e -> run(this::onClaim));
            refreshBtn.addActionListener(e -> refresh());

            waitlist.addChangeListener(() -> SwingUtilities.invokeLater(this::refresh));
            session.addChangeListener(() -> SwingUtilities.invokeLater(this::refresh));
            refresh();
        }

        public void reloadResources() {
            resourceBox.removeAllItems();
            for (Resource r : catalog.getCampus().getAllResources()) resourceBox.addItem(r);
        }

        private void onStrategyChange() {
            int idx = strategyBox.getSelectedIndex();
            if (idx >= 0 && idx < STRATEGIES.length) {
                waitlist.setStrategy(STRATEGIES[idx]);
                statusLabel.setText("Active waitlist strategy: " + waitlist.getStrategy().getName());
                refresh();
            }
        }

        private void onJoin() {
            Account user = session.requireLoggedIn();
            if (!user.getPermissions().canManageWaitlist()) {
                throw new SecurityException("Role " + user.getRole().getLabel() + " cannot join waitlists");
            }
            Resource res = (Resource) resourceBox.getSelectedItem();
            if (res == null) throw new IllegalArgumentException("Select a resource first");
            LocalDate date = parseDate(dateField.getText());
            int fromH = (Integer) fromHour.getValue();
            int toH = (Integer) toHour.getValue();
            if (toH <= fromH) throw new IllegalArgumentException("End hour must be after start hour");
            LocalDateTime from = date.atTime(fromH, 0);
            LocalDateTime to = date.atStartOfDay().plusHours(toH);
            WaitlistEntry entry = waitlist.join(user, res, from, to);
            statusLabel.setText("Joined waitlist as " + entry.getEntryId() + ".");
            refresh();
        }

        private void onLeave() {
            int row = table.getSelectedRow();
            if (row < 0) throw new IllegalArgumentException("Select a waitlist entry first");
            String id = (String) model.getValueAt(row, 0);
            WaitlistEntry entry = waitlist.findById(id);
            Account user = session.requireLoggedIn();
            if (entry != null && !entry.getAccount().getId().equals(user.getId())
                    && !user.getPermissions().canCancelAnyReservation()) {
                throw new SecurityException("You can only leave your own waitlist entries");
            }
            int ok = JOptionPane.showConfirmDialog(this,
                    "Leave waitlist entry " + id + " for " + model.getValueAt(row, 1) + "?",
                    "Confirm Leave Waitlist", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);
            if (ok != JOptionPane.YES_OPTION) return;
            waitlist.leave(id);
            statusLabel.setText("Left waitlist entry " + id + ".");
            refresh();
        }

        private void onClaim() {
            int row = table.getSelectedRow();
            if (row < 0) throw new IllegalArgumentException("Select an OFFERED waitlist entry first");
            String id = (String) model.getValueAt(row, 0);
            WaitlistEntry entry = waitlist.findById(id);
            Account user = session.requireLoggedIn();
            if (entry != null && !entry.getAccount().getId().equals(user.getId())
                    && !user.getPermissions().canManageUsersAndTrainings()) {
                throw new SecurityException("Only " + entry.getAccount().getName() + " can claim offer " + id);
            }
            Booking booking = waitlist.claimOffer(id, reservations, LocalDateTime.now());
            statusLabel.setText("Claimed " + id + " -> booking " + booking.getId() + " (" + booking.getStatus() + ").");
            refresh();
        }

        public void refresh() {
            for (int i = 0; i < STRATEGIES.length; i++) {
                if (STRATEGIES[i].getName().equals(waitlist.getStrategy().getName())) {
                    if (strategyBox.getSelectedIndex() != i) strategyBox.setSelectedIndex(i);
                    break;
                }
            }
            model.setRowCount(0);
            for (WaitlistEntry e : waitlist.getEntries()) {
                int pos = waitlist.getPosition(e.getEntryId(), uid -> reservations.getBookingsForUser(uid).size());
                int bookingCount = session.getCurrentAccount() == null ? 0 : reservations.getBookingsForUser(e.getAccount().getId()).size();
                String slot = e.getFrom().format(TS_FMT) + "-" + String.format("%02d:00", e.getTo().getHour());
                String note = e.getStatus() == WaitlistStatus.OFFERED && e.getOfferExpiresAt() != null
                        ? "Expires " + e.getOfferExpiresAt().format(TS_FMT) + " | " + e.getNote()
                        : e.getNote();
                model.addRow(new Object[]{
                        e.getEntryId(),
                        e.getResource().getName(),
                        slot,
                        e.getAccount().getName(),
                        e.getAccount().getRole().getLabel(),
                        bookingCount,
                        pos > 0 ? "#" + pos : "-",
                        e.getStatus().name(),
                        note
                });
            }
        }

        private void run(Runnable action) {
            try {
                action.run();
            } catch (RuntimeException ex) {
                JOptionPane.showMessageDialog(this, ex.getMessage(), "Waitlist Action Refused", JOptionPane.ERROR_MESSAGE);
            }
        }

        private static class WaitlistStatusRenderer extends DefaultTableCellRenderer {
            @Override
            public Component getTableCellRendererComponent(JTable t, Object val, boolean sel, boolean foc, int row, int col) {
                super.getTableCellRendererComponent(t, val, sel, foc, row, col);
                if (!sel) {
                    String s = String.valueOf(val);
                    if ("OFFERED".equals(s)) {
                        setForeground(new Color(0x8A4B00));
                        setBackground(new Color(0xFFF3D6));
                    } else if ("CLAIMED".equals(s)) {
                        setForeground(new Color(0x17592A));
                        setBackground(new Color(0xE3F4E8));
                    } else if ("WAITING".equals(s)) {
                        setForeground(new Color(0x134B7A));
                        setBackground(new Color(0xE5F0FB));
                    } else {
                        setForeground(new Color(0x555555));
                        setBackground(new Color(0xF0F0F0));
                    }
                }
                return this;
            }
        }
    }

    // =====================================================================
    // SCREEN 3: DAILY SCHEDULE (COLOUR-CODED SLOT STATUS)
    // =====================================================================

    /** Daily schedule screen showing hourly status colors + text, with quick Book / Waitlist / Cancel actions. */
    public static class DailySchedulePanel extends JPanel {
        private final CatalogService catalog;
        private final ReservationService reservations;
        private final Waitlist waitlist;
        private final SessionContext session;

        private final JComboBox<Resource> resourceBox = new JComboBox<>();
        private final JTextField dateField = new JTextField(LocalDate.now().plusDays(1).toString(), 9);
        private final DefaultTableModel model = new DefaultTableModel(
                new String[]{"Time Slot", "Status", "Details", "Booking ID"}, 0) {
            @Override public boolean isCellEditable(int row, int col) { return false; }
        };
        private final JTable table = new JTable(model);
        private final JLabel legendLabel = new JLabel(
                "Legend: Free (Green) | Booked (Red) | Pending (Amber) | Maintenance (Orange) | Closed (Gray)");
        private List<TimeSlot> currentSlots = java.util.Collections.emptyList();

        public DailySchedulePanel(CatalogService catalog, ReservationService reservations,
                                  Waitlist waitlist, SessionContext session) {
            this.catalog = catalog;
            this.reservations = reservations;
            this.waitlist = waitlist;
            this.session = session;
            setLayout(new BorderLayout(10, 10));
            setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));

            reloadResources();

            JPanel top = new JPanel(new FlowLayout(FlowLayout.LEFT));
            top.add(new JLabel("Resource:"));
            top.add(resourceBox);
            top.add(new JLabel("Date:"));
            top.add(dateField);
            JButton loadBtn = new JButton("Load Schedule");
            JButton bookBtn = new JButton("Book Selected Slot");
            JButton cancelBtn = new JButton("Cancel Booking");
            JButton waitBtn = new JButton("Join Waitlist");
            top.add(loadBtn);
            top.add(bookBtn);
            top.add(cancelBtn);
            top.add(waitBtn);
            add(top, BorderLayout.NORTH);

            table.setRowHeight(24);
            table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
            int[] widths = {140, 140, 480, 110};
            for (int i = 0; i < widths.length; i++) table.getColumnModel().getColumn(i).setPreferredWidth(widths[i]);
            table.getColumnModel().getColumn(1).setCellRenderer(new SlotRenderer());
            add(new JScrollPane(table), BorderLayout.CENTER);
            add(legendLabel, BorderLayout.SOUTH);

            loadBtn.addActionListener(e -> run(this::refresh));
            resourceBox.addActionListener(e -> run(this::refresh));
            bookBtn.addActionListener(e -> run(this::onBookSelected));
            cancelBtn.addActionListener(e -> run(this::onCancelSelected));
            waitBtn.addActionListener(e -> run(this::onJoinWaitlist));
            session.addChangeListener(() -> SwingUtilities.invokeLater(this::refresh));
            refresh();
        }

        public void reloadResources() {
            resourceBox.removeAllItems();
            for (Resource r : catalog.getCampus().getAllResources()) resourceBox.addItem(r);
        }

        public void refresh() {
            Resource res = (Resource) resourceBox.getSelectedItem();
            if (res == null) return;
            LocalDate date = parseDate(dateField.getText());
            currentSlots = DailySchedule.buildSchedule(catalog, reservations, res, date, 7, 22);
            model.setRowCount(0);
            for (TimeSlot slot : currentSlots) {
                String range = String.format("%02d:00 - %02d:00", slot.getHour(), slot.getHour() + 1);
                model.addRow(new Object[]{
                        range,
                        slot.getStatus().getLabel(),
                        slot.getSummary(),
                        slot.getBookingId() == null ? "-" : slot.getBookingId()
                });
            }
        }

        private TimeSlot selectedSlot() {
            int row = table.getSelectedRow();
            if (row < 0 || row >= currentSlots.size()) throw new IllegalArgumentException("Select a time slot row first");
            return currentSlots.get(row);
        }

        private void onBookSelected() {
            Account user = session.requireLoggedIn();
            Resource res = (Resource) resourceBox.getSelectedItem();
            TimeSlot slot = selectedSlot();
            Booking b = reservations.book(user, res, slot.getFrom(), slot.getTo());
            JOptionPane.showMessageDialog(this, "Created booking " + b.getId() + " (" + b.getStatus() + ").",
                    "Booked", JOptionPane.INFORMATION_MESSAGE);
            refresh();
        }

        private void onCancelSelected() {
            TimeSlot slot = selectedSlot();
            if (slot.getBookingId() == null) throw new IllegalArgumentException("Selected slot has no booking to cancel");
            int ok = JOptionPane.showConfirmDialog(this,
                    "Cancel booking " + slot.getBookingId() + " (" + slot.getSummary() + ")?",
                    "Confirm Cancellation", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);
            if (ok != JOptionPane.YES_OPTION) return;
            reservations.cancel(slot.getBookingId(), "Cancelled from Daily Schedule");
            refresh();
        }

        private void onJoinWaitlist() {
            Account user = session.requireLoggedIn();
            if (!user.getPermissions().canManageWaitlist()) {
                throw new SecurityException("Role " + user.getRole().getLabel() + " cannot join waitlists");
            }
            Resource res = (Resource) resourceBox.getSelectedItem();
            TimeSlot slot = selectedSlot();
            if (slot.getStatus() != SlotStatus.BOOKED && slot.getStatus() != SlotStatus.PENDING) {
                throw new IllegalArgumentException("Waitlist is for occupied slots (current status: " + slot.getStatus().getLabel() + ")");
            }
            WaitlistEntry entry = waitlist.join(user, res, slot.getFrom(), slot.getTo());
            JOptionPane.showMessageDialog(this, "Joined waitlist as " + entry.getEntryId() + ".",
                    "Waitlist", JOptionPane.INFORMATION_MESSAGE);
        }

        private void run(Runnable action) {
            try {
                action.run();
            } catch (RuntimeException ex) {
                JOptionPane.showMessageDialog(this, ex.getMessage(), "Schedule Error", JOptionPane.ERROR_MESSAGE);
            }
        }

        private static class SlotRenderer extends DefaultTableCellRenderer {
            @Override
            public Component getTableCellRendererComponent(JTable t, Object val, boolean sel, boolean foc, int row, int col) {
                super.getTableCellRendererComponent(t, val, sel, foc, row, col);
                if (!sel) {
                    String s = String.valueOf(val);
                    if ("Free".equals(s)) {
                        setForeground(new Color(0x17592A));
                        setBackground(new Color(0xE3F4E8));
                    } else if ("Booked".equals(s)) {
                        setForeground(new Color(0x8A1C1C));
                        setBackground(new Color(0xFBE6E6));
                    } else if ("Pending Approval".equals(s)) {
                        setForeground(new Color(0x8A4B00));
                        setBackground(new Color(0xFFF3D6));
                    } else if ("Maintenance".equals(s)) {
                        setForeground(new Color(0x7A3E00));
                        setBackground(new Color(0xFDEBD0));
                    } else {
                        setForeground(new Color(0x555555));
                        setBackground(new Color(0xEDEDED));
                    }
                }
                return this;
            }
        }
    }

    private static LocalDate parseDate(String text) {
        try {
            return LocalDate.parse(text.trim());
        } catch (DateTimeParseException ex) {
            throw new IllegalArgumentException("Date must look like 2026-12-31");
        }
    }
}

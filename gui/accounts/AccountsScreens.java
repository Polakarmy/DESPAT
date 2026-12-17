package cfers.gui.accounts;

import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridLayout;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JMenu;
import javax.swing.JMenuBar;
import javax.swing.JMenuItem;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTabbedPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.SwingUtilities;
import javax.swing.table.DefaultTableModel;

import cfers.accounts.Accounts;
import cfers.accounts.Accounts.Account;
import cfers.accounts.Accounts.AccountDirectory;
import cfers.accounts.Accounts.RoleFactory;
import cfers.accounts.Accounts.RoleType;
import cfers.accounts.Accounts.SessionContext;
import cfers.demo.AccountsScenarios.DemoDataSeeder;
import cfers.demo.AccountsScenarios.DemoDataSeeder.SeededSystem;
import cfers.demo.AccountsScenarios.ScenarioRunner;
import cfers.gui.catalog.CatalogScreens;
import cfers.gui.events.EventsScreens;

/**
 * AccountsScreens - P1's screens: LoginPanel and AccountsAdminPanel.
 * main() launches the integrated CFERS desktop window combining P1, P2, and P5
 * with all service calls routed through CatalogServiceProxy and ReservationServiceProxy,
 * plus a "Pattern Demos" menu powered by ScenarioRunner.
 */
public class AccountsScreens {

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> {
            SeededSystem sys = DemoDataSeeder.seed();

            JFrame frame = new JFrame("CFERS - Campus Facilities & Equipment Reservation System");
            frame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);

            // Top session status bar
            JLabel activeUserLabel = new JLabel();
            activeUserLabel.setFont(activeUserLabel.getFont().deriveFont(Font.BOLD));
            JPanel topBar = new JPanel(new FlowLayout(FlowLayout.LEFT));
            topBar.setBorder(BorderFactory.createEmptyBorder(4, 10, 4, 10));
            topBar.add(activeUserLabel);
            Runnable updateTopBar = () -> {
                Account u = sys.session.getCurrentAccount();
                activeUserLabel.setText(u == null
                        ? "Session: Not logged in (Proxies will deny access)"
                        : "Logged in as: " + u.getName() + " [" + u.getRole().getLabel() + "]  |  Limits: "
                          + u.getRules().describe() + "  |  Trainings: "
                          + (u.getCompletedTrainings().isEmpty() ? "none" : u.getCompletedTrainings()));
            };
            sys.session.addChangeListener(() -> SwingUtilities.invokeLater(updateTopBar));
            updateTopBar.run();

            // Screens (P1 + P2 + P5)
            LoginPanel loginPanel = new LoginPanel(sys.directory, sys.session);
            AccountsAdminPanel adminPanel = new AccountsAdminPanel(sys.directory, sys.session, loginPanel::refreshAccounts);
            CatalogScreens.ResourceBrowserPanel browserPanel = new CatalogScreens.ResourceBrowserPanel(sys.catalogProxy);
            CatalogScreens.SearchPanel searchPanel = new CatalogScreens.SearchPanel(sys.catalogProxy);
            EventsScreens.DailySchedulePanel schedulePanel = new EventsScreens.DailySchedulePanel(
                    sys.catalogProxy, sys.reservationProxy, sys.waitlist, sys.session);
            EventsScreens.WaitlistPanel waitlistPanel = new EventsScreens.WaitlistPanel(
                    sys.catalogProxy, sys.reservationProxy, sys.waitlist, sys.session);
            EventsScreens.NotificationsPanel notificationsPanel = new EventsScreens.NotificationsPanel(
                    sys.inbox, sys.session);

            JTabbedPane tabs = new JTabbedPane();
            tabs.addTab("Login", loginPanel);
            tabs.addTab("Accounts & Trainings", adminPanel);
            tabs.addTab("Resource Browser", browserPanel);
            tabs.addTab("Search", searchPanel);
            tabs.addTab("Daily Schedule", schedulePanel);
            tabs.addTab("Waitlist", waitlistPanel);
            tabs.addTab("Notifications", notificationsPanel);

            // Pattern Demos menu (S0..S9)
            JMenuBar menuBar = new JMenuBar();
            JMenu demosMenu = new JMenu("Pattern Demos");
            JMenuItem runAllItem = new JMenuItem("Run All Scenarios (S0 - S9)");
            runAllItem.addActionListener(e -> showScenarioOutput(frame, "All Pattern Demos (S0 - S9)", "ALL"));
            demosMenu.add(runAllItem);
            demosMenu.addSeparator();
            for (String id : ScenarioRunner.ALL_IDS) {
                JMenuItem item = new JMenuItem("Run " + id);
                item.addActionListener(e -> showScenarioOutput(frame, "Scenario " + id, id));
                demosMenu.add(item);
            }
            menuBar.add(demosMenu);

            frame.setJMenuBar(menuBar);
            frame.add(topBar, BorderLayout.NORTH);
            frame.add(tabs, BorderLayout.CENTER);
            frame.setSize(1220, 740);
            frame.setLocationRelativeTo(null);
            frame.setVisible(true);
        });
    }

    private static void showScenarioOutput(JFrame parent, String title, String scenarioId) {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        try (PrintStream ps = new PrintStream(baos, true, StandardCharsets.UTF_8.name())) {
            ScenarioRunner runner = new ScenarioRunner();
            if ("ALL".equals(scenarioId)) runner.runAll(ps);
            else runner.runOne(scenarioId, ps);
        } catch (Exception ex) {
            ex.printStackTrace();
        }
        JTextArea area = new JTextArea(baos.toString());
        area.setEditable(false);
        area.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        area.setCaretPosition(0);

        JDialog dialog = new JDialog(parent, title, true);
        dialog.setLayout(new BorderLayout(10, 10));
        dialog.add(new JScrollPane(area), BorderLayout.CENTER);
        JButton close = new JButton("Close");
        close.addActionListener(e -> dialog.dispose());
        JPanel bottom = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        bottom.add(close);
        dialog.add(bottom, BorderLayout.SOUTH);
        dialog.setSize(860, 560);
        dialog.setLocationRelativeTo(parent);
        dialog.setVisible(true);
    }

    // =====================================================================
    // SCREEN 1: LOGIN PANEL
    // =====================================================================

    /** Login screen allowing users to sign in as any campus role account and inspect their privileges. */
    public static class LoginPanel extends JPanel {
        private final AccountDirectory directory;
        private final SessionContext session;
        private final JComboBox<Account> accountBox = new JComboBox<>();
        private final JTextArea profileArea = new JTextArea();

        public LoginPanel(AccountDirectory directory, SessionContext session) {
            this.directory = directory;
            this.session = session;
            setLayout(new BorderLayout(10, 10));
            setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));

            JPanel controls = new JPanel(new FlowLayout(FlowLayout.LEFT));
            controls.add(new JLabel("Select account:"));
            controls.add(accountBox);
            JButton loginBtn = new JButton("Log In");
            JButton logoutBtn = new JButton("Log Out");
            controls.add(loginBtn);
            controls.add(logoutBtn);
            add(controls, BorderLayout.NORTH);

            profileArea.setEditable(false);
            profileArea.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 13));
            profileArea.setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));
            add(new JScrollPane(profileArea), BorderLayout.CENTER);

            loginBtn.addActionListener(e -> onLogin());
            logoutBtn.addActionListener(e -> onLogout());
            session.addChangeListener(() -> SwingUtilities.invokeLater(this::updateProfile));

            refreshAccounts();
            updateProfile();
        }

        public void refreshAccounts() {
            Account selected = (Account) accountBox.getSelectedItem();
            accountBox.removeAllItems();
            for (Account a : directory.getAll()) accountBox.addItem(a);
            if (selected != null) accountBox.setSelectedItem(selected);
        }

        private void onLogin() {
            Account chosen = (Account) accountBox.getSelectedItem();
            if (chosen == null) {
                JOptionPane.showMessageDialog(this, "No account selected.", "Login", JOptionPane.ERROR_MESSAGE);
                return;
            }
            session.login(chosen);
        }

        private void onLogout() {
            int ok = JOptionPane.showConfirmDialog(this, "Log out of the current session?",
                    "Confirm Logout", JOptionPane.YES_NO_OPTION, JOptionPane.QUESTION_MESSAGE);
            if (ok == JOptionPane.YES_OPTION) session.logout();
        }

        private void updateProfile() {
            Account u = session.getCurrentAccount();
            if (u == null) {
                profileArea.setText("Status: NOT LOGGED IN\n\nAll protected actions through CatalogServiceProxy and ReservationServiceProxy will be refused until you log in.");
                return;
            }
            profileArea.setText(
                    "CURRENT SESSION\n"
                    + "--------------------------------------------------\n"
                    + "Name:          " + u.getName() + " (" + u.getId() + ")\n"
                    + "Email:         " + u.getEmail() + "\n"
                    + "Role:          " + u.getRole().getLabel() + "\n"
                    + "Daily Limit:   " + u.getRules().getDailyHourLimit() + " hours/day\n"
                    + "Advance Limit: " + u.getRules().getAdvanceBookingDays() + " days ahead\n"
                    + "Priority:      " + u.getRules().getPriorityWeight() + "\n"
                    + "Permissions:   " + u.getPermissions().describe() + "\n"
                    + "Trainings:     " + (u.getCompletedTrainings().isEmpty() ? "none" : u.getCompletedTrainings()) + "\n"
                    + "\nNote: Account, PermissionSet, and EligibilityRules were created together by "
                    + Accounts.factoryFor(u.getRole()).getClass().getSimpleName() + "."
            );
        }
    }

    // =====================================================================
    // SCREEN 2: ACCOUNTS & TRAINING ADMIN PANEL
    // =====================================================================

    /** Admin screen to create accounts (exclusively via RoleFactory) and grant/revoke trainings. */
    public static class AccountsAdminPanel extends JPanel {
        private final AccountDirectory directory;
        private final SessionContext session;
        private final Runnable onDirectoryChanged;

        private final DefaultTableModel model = new DefaultTableModel(
                new String[]{"ID", "Name", "Role", "Limits", "Trainings", "Permissions"}, 0) {
            @Override public boolean isCellEditable(int row, int col) { return false; }
        };
        private final JTable table = new JTable(model);

        private final JTextField idField = new JTextField(8);
        private final JTextField nameField = new JTextField(12);
        private final JTextField emailField = new JTextField(14);
        private final JComboBox<RoleType> roleBox = new JComboBox<>(RoleType.values());
        private final JTextField trainingField = new JTextField("LAB_SAFETY", 12);

        public AccountsAdminPanel(AccountDirectory directory, SessionContext session, Runnable onDirectoryChanged) {
            this.directory = directory;
            this.session = session;
            this.onDirectoryChanged = onDirectoryChanged;
            setLayout(new BorderLayout(10, 10));
            setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));

            table.setRowHeight(24);
            table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
            int[] widths = {65, 130, 125, 175, 170, 360};
            for (int i = 0; i < widths.length; i++) table.getColumnModel().getColumn(i).setPreferredWidth(widths[i]);

            JPanel createRow = new JPanel(new FlowLayout(FlowLayout.LEFT));
            createRow.add(new JLabel("ID:"));
            createRow.add(idField);
            createRow.add(new JLabel("Name:"));
            createRow.add(nameField);
            createRow.add(new JLabel("Email:"));
            createRow.add(emailField);
            createRow.add(new JLabel("Role (Factory):"));
            createRow.add(roleBox);
            JButton createBtn = new JButton("Create Account");
            createRow.add(createBtn);

            JPanel trainingRow = new JPanel(new FlowLayout(FlowLayout.LEFT));
            trainingRow.add(new JLabel("Training:"));
            trainingRow.add(trainingField);
            JButton grantBtn = new JButton("Grant Training");
            JButton revokeBtn = new JButton("Revoke Training");
            JButton removeBtn = new JButton("Remove Account");
            JButton refreshBtn = new JButton("Refresh");
            trainingRow.add(grantBtn);
            trainingRow.add(revokeBtn);
            trainingRow.add(removeBtn);
            trainingRow.add(refreshBtn);

            JPanel bottom = new JPanel(new GridLayout(2, 1));
            bottom.setBorder(BorderFactory.createTitledBorder("Admin Actions (Requires Administrator Role)"));
            bottom.add(createRow);
            bottom.add(trainingRow);

            JSplitPane split = new JSplitPane(JSplitPane.VERTICAL_SPLIT, new JScrollPane(table), bottom);
            split.setDividerLocation(430);
            add(split, BorderLayout.CENTER);

            createBtn.addActionListener(e -> run(this::onCreate));
            grantBtn.addActionListener(e -> run(this::onGrantTraining));
            revokeBtn.addActionListener(e -> run(this::onRevokeTraining));
            removeBtn.addActionListener(e -> run(this::onRemoveAccount));
            refreshBtn.addActionListener(e -> refresh());

            refresh();
        }

        public void refresh() {
            model.setRowCount(0);
            for (Account a : directory.getAll()) {
                model.addRow(new Object[]{
                        a.getId(),
                        a.getName(),
                        a.getRole().getLabel(),
                        a.getRules().describe(),
                        a.getCompletedTrainings().isEmpty() ? "-" : a.getCompletedTrainings().toString(),
                        a.getPermissions().describe()
                });
            }
        }

        private Account selectedAccount() {
            int row = table.getSelectedRow();
            if (row < 0) throw new IllegalArgumentException("Select an account row in the table first");
            return directory.findById((String) model.getValueAt(row, 0));
        }

        private void onCreate() {
            Account actor = session.requireLoggedIn();
            RoleType role = (RoleType) roleBox.getSelectedItem();
            RoleFactory factory = Accounts.factoryFor(role);
            Account created = directory.registerAs(actor, factory, idField.getText(), nameField.getText(), emailField.getText());
            idField.setText("");
            nameField.setText("");
            emailField.setText("");
            refresh();
            if (onDirectoryChanged != null) onDirectoryChanged.run();
            JOptionPane.showMessageDialog(this, "Created " + created.getName() + " using " + factory.getClass().getSimpleName() + ".",
                    "Account Created", JOptionPane.INFORMATION_MESSAGE);
        }

        private void onGrantTraining() {
            Account actor = session.requireLoggedIn();
            Account target = selectedAccount();
            directory.grantTrainingAs(actor, target, trainingField.getText());
            refresh();
        }

        private void onRevokeTraining() {
            Account actor = session.requireLoggedIn();
            Account target = selectedAccount();
            String training = trainingField.getText().trim();
            int ok = JOptionPane.showConfirmDialog(this,
                    "Revoke training \"" + training + "\" from " + target.getName() + "?",
                    "Confirm Revoke Training", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);
            if (ok != JOptionPane.YES_OPTION) return;
            directory.revokeTrainingAs(actor, target, training);
            refresh();
        }

        private void onRemoveAccount() {
            Account actor = session.requireLoggedIn();
            Account target = selectedAccount();
            int ok = JOptionPane.showConfirmDialog(this,
                    "Permanently remove account \"" + target.getName() + "\" (" + target.getId() + ")?",
                    "Confirm Remove Account", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);
            if (ok != JOptionPane.YES_OPTION) return;
            directory.removeAccountAs(actor, target.getId());
            refresh();
            if (onDirectoryChanged != null) onDirectoryChanged.run();
        }

        private void run(Runnable action) {
            try {
                action.run();
            } catch (RuntimeException ex) {
                JOptionPane.showMessageDialog(this, ex.getMessage(), "Action Refused", JOptionPane.ERROR_MESSAGE);
            }
        }
    }
}

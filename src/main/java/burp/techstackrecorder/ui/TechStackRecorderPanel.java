package burp.techstackrecorder.ui;

import burp.api.montoya.logging.Logging;
import burp.api.montoya.ui.swing.SwingUtils;
import burp.techstackrecorder.model.TargetRecord;
import burp.techstackrecorder.model.Technology;
import burp.techstackrecorder.settings.Settings;
import burp.techstackrecorder.store.TechStackStore;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.table.TableRowSorter;
import java.awt.*;
import java.io.File;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;

/**
 * The extension's own Burp tab: API key / storage settings at the top,
 * a search box, and a table of recorded targets and their tech stacks.
 *
 * All GUI components are created with the suite frame as their effective
 * parent (via {@link SwingUtils#suiteFrame()} for any dialogs), so popups
 * appear on the correct monitor in multi-monitor setups.
 */
public final class TechStackRecorderPanel extends JPanel {

    private static final long serialVersionUID = 1L;


    public enum SearchMode {
        BY_TARGET("Search by target"),
        BY_TECHNOLOGY("Search by technology");

        private final String label;

        SearchMode(String label) {
            this.label = label;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    private final transient TechStackStore store;
    private final transient Settings settings;
    private final transient Logging logging;
    private final transient SwingUtils swingUtils;

    private final JPasswordField apiKeyField = new JPasswordField(32);
    private final JTextField storagePathField = new JTextField(40);
    private final JLabel statusLabel = new JLabel(" ");
    private final JTextField searchField = new JTextField(30);
    private final JComboBox<SearchMode> searchModeCombo = new JComboBox<>(SearchMode.values());
    private final JLabel countLabel = new JLabel(" ");

    private final TargetTableModel targetTableModel = new TargetTableModel();
    private final TechnologyTableModel technologyTableModel = new TechnologyTableModel();
    private final JTable table = new JTable();
    private JButton deleteButton;

    public TechStackRecorderPanel(TechStackStore store, Settings settings, Logging logging, SwingUtils swingUtils) {
        super(new BorderLayout(8, 8));
        this.store = store;
        this.settings = settings;
        this.logging = logging;
        this.swingUtils = swingUtils;

        setBorder(new EmptyBorder(10, 10, 10, 10));

        add(buildSettingsPanel(), BorderLayout.NORTH);
        add(buildTablePanel(), BorderLayout.CENTER);
        add(statusLabel, BorderLayout.SOUTH);

        loadSettingsIntoFields();
        refreshTable();
    }

    // ---------------------------------------------------------------
    // Settings panel
    // ---------------------------------------------------------------

    private JComponent buildSettingsPanel() {
        JPanel panel = new JPanel();
        panel.setLayout(new BoxLayout(panel, BoxLayout.Y_AXIS));
        panel.setBorder(BorderFactory.createTitledBorder("Settings"));

        // API key row
        JPanel apiKeyRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 4));
        apiKeyRow.add(new JLabel("Wappalyzer API key:"));
        apiKeyRow.add(apiKeyField);
        JButton saveApiKeyButton = new JButton("Save Key");
        saveApiKeyButton.addActionListener(e -> saveApiKey());
        apiKeyRow.add(saveApiKeyButton);
        panel.add(apiKeyRow);

        // Storage path row
        JPanel storageRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 4));
        storageRow.add(new JLabel("Storage file:"));
        storageRow.add(storagePathField);
        JButton browseButton = new JButton("Browse...");
        browseButton.addActionListener(e -> browseForStorageFile());
        storageRow.add(browseButton);
        JButton applyPathButton = new JButton("Apply");
        applyPathButton.addActionListener(e -> applyStoragePath());
        storageRow.add(applyPathButton);
        panel.add(storageRow);

        // Search row
        JPanel searchRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 4));
        searchRow.add(new JLabel("Search:"));
        searchRow.add(searchModeCombo);
        searchRow.add(searchField);
        JButton clearButton = new JButton("Clear");
        clearButton.addActionListener(e -> {
            searchField.setText("");
            applyFilter();
        });
        searchRow.add(clearButton);

        JButton refreshButton = new JButton("Refresh");
        refreshButton.addActionListener(e -> refreshTable());
        searchRow.add(refreshButton);

        JButton deleteButton = new JButton(deleteButtonLabel(SearchMode.BY_TARGET));
        deleteButton.addActionListener(e -> deleteSelected());
        searchRow.add(deleteButton);
        this.deleteButton = deleteButton;

        panel.add(searchRow);

        searchField.getDocument().addDocumentListener(new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent e) { applyFilter(); }
            @Override public void removeUpdate(DocumentEvent e) { applyFilter(); }
            @Override public void changedUpdate(DocumentEvent e) { applyFilter(); }
        });
        searchModeCombo.addActionListener(e -> { switchTableModel(); applyFilter(); });

        return panel;
    }

    private void loadSettingsIntoFields() {
        apiKeyField.setText(settings.getApiKey());
        storagePathField.setText(settings.getStorageFilePath().toString());
    }

    private void saveApiKey() {
        String key = new String(apiKeyField.getPassword()).trim();
        settings.setApiKey(key);
        setStatus(key.isEmpty()
                ? "API key cleared."
                : "API key saved (" + maskKey(key) + ").");
    }

    private static String maskKey(String key) {
        if (key.length() <= 4) {
            return "****";
        }
        return "*".repeat(key.length() - 4) + key.substring(key.length() - 4);
    }

    private void browseForStorageFile() {
        JFileChooser chooser = new JFileChooser();
        chooser.setSelectedFile(new File(storagePathField.getText()));
        chooser.setDialogTitle("Choose Tech Stack Recorder storage file");
        int result = chooser.showSaveDialog(swingUtils.suiteFrame());
        if (result == JFileChooser.APPROVE_OPTION) {
            storagePathField.setText(chooser.getSelectedFile().getAbsolutePath());
            applyStoragePath();
        }
    }

    private void applyStoragePath() {
        String pathText = storagePathField.getText().trim();
        if (pathText.isEmpty()) {
            setStatus("Storage path cannot be empty.");
            return;
        }
        try {
            Path path = Path.of(pathText);
            settings.setStorageFilePath(path);
            store.changeFilePath(path);
            refreshTable();
            setStatus("Switched to storage file " + path + " (" + store.getAll().size() + " target(s) loaded).");
        } catch (RuntimeException e) {
            setStatus("Invalid path: " + e.getMessage());
        }
    }

    // ---------------------------------------------------------------
    // Table panel
    // ---------------------------------------------------------------

    private JComponent buildTablePanel() {
        table.setModel(targetTableModel);
        table.setAutoCreateRowSorter(true);
        table.setFillsViewportHeight(true);
        table.getColumnModel().getColumn(0).setPreferredWidth(160);
        table.getColumnModel().getColumn(1).setPreferredWidth(420);

        JScrollPane scrollPane = new JScrollPane(table);

        JPanel wrapper = new JPanel(new BorderLayout(4, 4));
        wrapper.add(countLabel, BorderLayout.NORTH);
        wrapper.add(scrollPane, BorderLayout.CENTER);
        return wrapper;
    }

    private void switchTableModel() {
        SearchMode mode = (SearchMode) searchModeCombo.getSelectedItem();
        if (mode == SearchMode.BY_TECHNOLOGY) {
            table.setModel(technologyTableModel);
            table.getColumnModel().getColumn(0).setPreferredWidth(160);
            table.getColumnModel().getColumn(3).setPreferredWidth(180);
        } else {
            table.setModel(targetTableModel);
            table.getColumnModel().getColumn(0).setPreferredWidth(160);
            table.getColumnModel().getColumn(1).setPreferredWidth(420);
        }
        if (deleteButton != null) {
            deleteButton.setText(deleteButtonLabel(mode));
        }
    }

    private static String deleteButtonLabel(SearchMode mode) {
        return mode == SearchMode.BY_TECHNOLOGY
                ? "Delete Selected Technology"
                : "Delete Selected Target";
    }

    /** Re-reads everything from the store and reapplies the current filter. */
    public void refreshTable() {
        List<TargetRecord> all = store.getAll();
        targetTableModel.setRecords(all);
        technologyTableModel.setRecords(all);
        applyFilter();
    }

    /**
     * Called from background lookup threads after a save completes (or
     * fails). Must hop back onto the Swing EDT before touching any GUI
     * component, since Swing is not thread-safe.
     */
    public void onRecordsChanged(String statusMessageOrNull) {
        SwingUtilities.invokeLater(() -> {
            refreshTable();
            if (statusMessageOrNull != null) {
                setStatus(statusMessageOrNull);
            } else {
                setStatus("Tech stack saved. " + store.getAll().size() + " target(s) recorded.");
            }
        });
    }

    private void applyFilter() {
        String query = searchField.getText().trim().toLowerCase(Locale.ROOT);
        SearchMode mode = (SearchMode) searchModeCombo.getSelectedItem();

        List<TargetRecord> all = store.getAll();

        if (mode == SearchMode.BY_TECHNOLOGY) {
            technologyTableModel.setRecords(all, tech -> matchesTechnology(tech, query));
            countLabel.setText(technologyTableModel.getRowCount() + " technology record(s) across "
                    + technologyTableModel.distinctTargetCount() + " target(s)");
        } else {
            List<TargetRecord> filtered = all.stream()
                    .filter(record -> query.isEmpty() || record.getTarget().toLowerCase(Locale.ROOT).contains(query))
                    .toList();
            targetTableModel.setRecords(filtered);
            countLabel.setText(targetTableModel.getRowCount() + " target(s)");
        }
    }

    private static boolean matchesTechnology(Technology t, String query) {
        if (query.isEmpty()) {
            return true;
        }
        return t.getName().toLowerCase(Locale.ROOT).contains(query)
                || t.getSlug().toLowerCase(Locale.ROOT).contains(query)
                || t.getDisplayLabel().toLowerCase(Locale.ROOT).contains(query);
    }

    private void deleteSelected() {
        int viewRow = table.getSelectedRow();
        if (viewRow < 0) {
            setStatus("Select a row first.");
            return;
        }
        int modelRow = table.convertRowIndexToModel(viewRow);
        SearchMode mode = (SearchMode) searchModeCombo.getSelectedItem();

        if (mode == SearchMode.BY_TECHNOLOGY) {
            deleteSelectedTechnology(modelRow);
        } else {
            deleteSelectedTargetRow(modelRow);
        }
    }

    private void deleteSelectedTargetRow(int modelRow) {
        String target = targetTableModel.getRecordAt(modelRow).getTarget();

        int confirm = JOptionPane.showConfirmDialog(
                swingUtils.suiteFrame(),
                "Delete the entire saved tech stack for \"" + target + "\"?",
                "Confirm delete",
                JOptionPane.YES_NO_OPTION);
        if (confirm == JOptionPane.YES_OPTION) {
            store.remove(target);
            refreshTable();
            setStatus("Deleted all saved data for " + target + ".");
        }
    }

    private void deleteSelectedTechnology(int modelRow) {
        TargetRecord record = technologyTableModel.getTargetRecordAt(modelRow);
        Technology technology = technologyTableModel.getTechnologyAt(modelRow);
        String target = record.getTarget();
        String label = technology.getDisplayLabel();

        int confirm = JOptionPane.showConfirmDialog(
                swingUtils.suiteFrame(),
                "Remove \"" + label + "\" from " + target + "'s saved tech stack?",
                "Confirm delete",
                JOptionPane.YES_NO_OPTION);
        if (confirm == JOptionPane.YES_OPTION) {
            store.removeTechnology(target, label);
            refreshTable();
            setStatus("Removed " + label + " from " + target + ".");
        }
    }

    private void setStatus(String message) {
        statusLabel.setText(message);
        logging.logToOutput("Tech Stack Recorder (UI): " + message);
    }
}

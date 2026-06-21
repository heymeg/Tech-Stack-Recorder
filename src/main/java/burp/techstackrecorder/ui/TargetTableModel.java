package burp.techstackrecorder.ui;

import burp.techstackrecorder.model.TargetRecord;
import burp.techstackrecorder.model.Technology;

import javax.swing.table.AbstractTableModel;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/**
 * Table model with one row per target, showing a comma-joined summary of
 * its technologies. Used for the "by target" view, and also drives the
 * "by technology" search by being filterable from outside.
 */
public final class TargetTableModel extends AbstractTableModel {

    private static final long serialVersionUID = 1L;


    private static final String[] COLUMNS = {"Target", "Technologies", "Last Scanned", "Source URL"};
    private static final DateTimeFormatter TIMESTAMP_FORMAT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss").withZone(ZoneId.systemDefault());

    private transient List<TargetRecord> rows = new ArrayList<>();

    public void setRecords(List<TargetRecord> records) {
        this.rows = new ArrayList<>(records);
        fireTableDataChanged();
    }

    public TargetRecord getRecordAt(int rowIndex) {
        return rows.get(rowIndex);
    }

    @Override
    public int getRowCount() {
        return rows.size();
    }

    @Override
    public int getColumnCount() {
        return COLUMNS.length;
    }

    @Override
    public String getColumnName(int column) {
        return COLUMNS[column];
    }

    @Override
    public Object getValueAt(int rowIndex, int columnIndex) {
        TargetRecord record = rows.get(rowIndex);
        return switch (columnIndex) {
            case 0 -> record.getTarget();
            case 1 -> joinTechnologies(record);
            case 2 -> formatTimestamp(record.getLastScannedEpochMillis());
            case 3 -> record.getSourceUrl() == null ? "" : record.getSourceUrl();
            default -> "";
        };
    }

    private static String joinTechnologies(TargetRecord record) {
        List<Technology> techs = record.getTechnologies();
        if (techs.isEmpty()) {
            return "(none detected)";
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < techs.size(); i++) {
            if (i > 0) sb.append(", ");
            sb.append(techs.get(i).getDisplayLabel());
        }
        return sb.toString();
    }

    private static String formatTimestamp(long epochMillis) {
        return TIMESTAMP_FORMAT.format(Instant.ofEpochMilli(epochMillis));
    }
}

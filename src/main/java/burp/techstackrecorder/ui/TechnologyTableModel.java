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
 * Table model with one row per (target, technology) pair. Used when the
 * user searches by technology name, so they can see every target running
 * that technology, with its specific version and category.
 */
public final class TechnologyTableModel extends AbstractTableModel {

    private static final long serialVersionUID = 1L;


    private static final String[] COLUMNS = {"Technology", "Version", "Category", "Target", "Last Scanned"};
    private static final DateTimeFormatter TIMESTAMP_FORMAT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss").withZone(ZoneId.systemDefault());

    private transient List<Row> rows = new ArrayList<>();

    public void setRecords(List<TargetRecord> records) {
        setRecords(records, null);
    }

    
    public void setRecords(List<TargetRecord> records, java.util.function.Predicate<Technology> technologyFilter) {
        List<Row> newRows = new ArrayList<>();
        for (TargetRecord record : records) {
            for (Technology tech : record.getTechnologies()) {
                if (technologyFilter == null || technologyFilter.test(tech)) {
                    newRows.add(new Row(record, tech));
                }
            }
        }
        this.rows = newRows;
        fireTableDataChanged();
    }

    public TargetRecord getTargetRecordAt(int rowIndex) {
        return rows.get(rowIndex).record;
    }

    public Technology getTechnologyAt(int rowIndex) {
        return rows.get(rowIndex).technology;
    }

    /** Number of distinct targets represented across the current rows. */
    public int distinctTargetCount() {
        return (int) rows.stream().map(r -> r.record.getTarget()).distinct().count();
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
        Row row = rows.get(rowIndex);
        Technology tech = row.technology;
        return switch (columnIndex) {
            case 0 -> tech.getName();
            case 1 -> tech.getPrimaryVersion() == null ? "(unknown)" : tech.getPrimaryVersion();
            case 2 -> tech.getCategoriesDisplay();
            case 3 -> row.record.getTarget();
            case 4 -> TIMESTAMP_FORMAT.format(Instant.ofEpochMilli(row.record.getLastScannedEpochMillis()));
            default -> "";
        };
    }

    private record Row(TargetRecord record, Technology technology) {
    }
}

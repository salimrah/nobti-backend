package ma.nobti.admin.application.service;

/** Writes the lines of the CSV exports. */
final class Csv {

    private Csv() {
    }

    static String row(Object... values) {
        StringBuilder row = new StringBuilder();
        for (int i = 0; i < values.length; i++) {
            if (i > 0) row.append(',');
            Object value = values[i];
            if (value == null) continue;
            String text = String.valueOf(value);
            boolean quote = text.contains(",") || text.contains("\"") || text.contains("\n");
            if (quote) {
                row.append('"').append(text.replace("\"", "\"\"")).append('"');
            } else {
                row.append(text);
            }
        }
        return row.toString();
    }
}

package ma.nobti.activity.infra;

import blue.strategic.parquet.ParquetWriter;
import org.apache.parquet.schema.LogicalTypeAnnotation;
import org.apache.parquet.schema.LogicalTypeAnnotation.TimeUnit;
import org.apache.parquet.schema.MessageType;
import org.apache.parquet.schema.PrimitiveType.PrimitiveTypeName;
import org.apache.parquet.schema.Type;
import org.apache.parquet.schema.Types;

import java.io.IOException;
import java.nio.file.Path;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.temporal.ChronoUnit;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/** Writes the answer of a query as a Parquet file, with the columns of the query. */
final class ParquetTable {

    private ParquetTable() {}

    /** Returns how many rows it wrote. */
    static int write(ResultSet rows, Path file) throws SQLException, IOException {
        ResultSetMetaData columns = rows.getMetaData();
        List<Type> types = new ArrayList<>();
        for (int i = 1; i <= columns.getColumnCount(); i++) {
            types.add(typeOf(columns.getColumnType(i)).named(columns.getColumnLabel(i)));
        }
        int count = 0;
        try (ParquetWriter<Object[]> writer = ParquetWriter.writeFile(new MessageType("row", types), file.toFile(),
                (row, out) -> {
                    for (int i = 0; i < row.length; i++) {
                        if (row[i] != null) {
                            out.write(types.get(i).getName(), row[i]);
                        }
                    }
                })) {
            while (rows.next()) {
                Object[] row = new Object[types.size()];
                for (int i = 0; i < row.length; i++) {
                    row[i] = value(rows.getObject(i + 1));
                }
                writer.write(row);
                count++;
            }
        }
        return count;
    }

    private static Types.PrimitiveBuilder<org.apache.parquet.schema.PrimitiveType> typeOf(int sqlType) {
        return switch (sqlType) {
            case java.sql.Types.SMALLINT, java.sql.Types.INTEGER, java.sql.Types.BIGINT ->
                    Types.optional(PrimitiveTypeName.INT64);
            case java.sql.Types.REAL, java.sql.Types.FLOAT, java.sql.Types.DOUBLE ->
                    Types.optional(PrimitiveTypeName.DOUBLE);
            case java.sql.Types.BIT, java.sql.Types.BOOLEAN -> Types.optional(PrimitiveTypeName.BOOLEAN);
            case java.sql.Types.TIMESTAMP, java.sql.Types.TIMESTAMP_WITH_TIMEZONE ->
                    Types.optional(PrimitiveTypeName.INT64).as(LogicalTypeAnnotation.timestampType(true, TimeUnit.MICROS));
            default -> Types.optional(PrimitiveTypeName.BINARY).as(LogicalTypeAnnotation.stringType());
        };
    }

    private static Object value(Object value) {
        return switch (value) {
            case null -> null;
            case Boolean yes -> yes;
            case Timestamp time -> ChronoUnit.MICROS.between(Instant.EPOCH, time.toInstant());
            case Double number -> number;
            case Float number -> number.doubleValue();
            case Number number -> number.longValue();
            default -> value.toString();
        };
    }
}

package ma.nobti.activity.infra;

import blue.strategic.parquet.Hydrator;
import blue.strategic.parquet.ParquetReader;
import ma.nobti.activity.domain.Area;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ParquetTableTest {

    @TempDir Path folder;

    @Test
    void everyKindOfColumnComesBack() throws Exception {
        UUID id = UUID.randomUUID();
        Instant time = Instant.parse("2027-01-15T10:00:00.123456Z");
        Path file = folder.resolve("a.parquet");

        int count = ParquetTable.write(rows(
                List.of("id", "at", "ahead", "waited", "test", "props"),
                List.of(Types.OTHER, Types.TIMESTAMP, Types.INTEGER, Types.REAL, Types.BIT, Types.VARCHAR),
                new Object[]{id, Timestamp.from(time), 3, 2.5f, true, "{\"a\":\"é ع\"}"},
                new Object[]{id, null, null, null, null, null}), file);

        assertThat(count).isEqualTo(2);
        List<Map<String, Object>> read = read(file);
        assertThat(read).hasSize(2);
        assertThat(read.getFirst()).containsEntry("id", id.toString()).containsEntry("ahead", 3L)
                .containsEntry("waited", 2.5).containsEntry("test", true).containsEntry("props", "{\"a\":\"é ع\"}")
                .containsEntry("at", time.getEpochSecond() * 1_000_000 + 123_456);
        assertThat(read.getLast()).extracting("at", "ahead", "props").containsOnlyNulls();
    }

    @Test
    void aDayWithoutRowsIsAFileToo() throws Exception {
        Path file = folder.resolve("empty.parquet");
        assertThat(ParquetTable.write(rows(List.of("id"), List.of(Types.OTHER)), file)).isZero();
        assertThat(read(file)).isEmpty();
    }

    @Test
    void filesHaveTheDayOrTheMonthInTheirName() {
        LocalDate day = LocalDate.of(2027, 1, 5);
        assertThat(ArchiveJob.Kind.EVENTS.fileName(day)).isEqualTo("activity/event/2027-01/2027-01-05.parquet");
        assertThat(ArchiveJob.Kind.VISITS.fileName(day)).isEqualTo("activity/visit/2027-01.parquet");
    }

    @Test
    void areasAreTheSameAsInTheApp() {
        assertThat(Area.of(33.5899, -7.6039).code()).isEqualTo("33.60,-7.60");
        assertThat(Area.of(0.01, -0.01).code()).isEqualTo("0.00,0.00");
    }

    private static ResultSet rows(List<String> names, List<Integer> types, Object[]... rows) throws Exception {
        ResultSetMetaData columns = mock(ResultSetMetaData.class);
        when(columns.getColumnCount()).thenReturn(names.size());
        when(columns.getColumnLabel(anyInt())).thenAnswer(call -> names.get(call.<Integer>getArgument(0) - 1));
        when(columns.getColumnType(anyInt())).thenAnswer(call -> types.get(call.<Integer>getArgument(0) - 1));
        ResultSet result = mock(ResultSet.class);
        int[] at = {-1};
        when(result.getMetaData()).thenReturn(columns);
        when(result.next()).thenAnswer(call -> ++at[0] < rows.length);
        when(result.getObject(anyInt())).thenAnswer(call -> rows[at[0]][call.<Integer>getArgument(0) - 1]);
        return result;
    }

    private static List<Map<String, Object>> read(Path file) throws Exception {
        Hydrator<Map<String, Object>, Map<String, Object>, String[]> hydrator = new Hydrator<>() {
            @Override
            public Map<String, Object> start() {
                return new HashMap<>();
            }

            @Override
            public Map<String, Object> add(Map<String, Object> row, String[] column, Object value) {
                row.put(column[0], value);
                return row;
            }

            @Override
            public Map<String, Object> finish(Map<String, Object> row) {
                return row;
            }
        };
        try (var rows = ParquetReader.streamContent(file.toFile(), hydrator)) {
            return rows.toList();
        }
    }
}

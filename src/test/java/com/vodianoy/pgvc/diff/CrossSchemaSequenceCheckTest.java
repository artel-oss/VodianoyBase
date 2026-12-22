package com.vodianoy.pgvc.diff;

import com.vodianoy.pgvc.model.schema.ColumnModel;
import com.vodianoy.pgvc.model.schema.DatabaseSnapshot;
import com.vodianoy.pgvc.model.schema.SequenceModel;
import com.vodianoy.pgvc.model.schema.TableModel;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.i18n.LocaleContextHolder;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * v1.9.1: {@code CREATE TABLE test.items (LIKE main.items INCLUDING ALL)} leaves the copy with
 * {@code DEFAULT nextval('main.items_id_seq')}: the working tree warns and offers a quick fix.
 */
class CrossSchemaSequenceCheckTest {

    private final SchemaDiffEngine engine = new SchemaDiffEngine();

    @AfterEach
    void resetLocale() {
        LocaleContextHolder.resetLocaleContext();
    }

    private static TableModel table(long oid, String schema, String name, String idDefault) {
        Map<String, ColumnModel> cols = new LinkedHashMap<>();
        cols.put("id", ColumnModel.builder().attnum(1).name("id").dataType("integer").nullable(false).defaultValue(idDefault).build());
        cols.put("title", ColumnModel.builder().attnum(2).name("title").dataType("text").nullable(true).build());
        return TableModel.builder().oid(oid).schemaName(schema).name(name).columns(cols).build();
    }

    private static SequenceModel sequence(long oid, String schema, String name, String ownedBy) {
        return SequenceModel.builder().oid(oid).schemaName(schema).name(name).dataType("integer").startValue(1).incrementBy(1)
                .minValue(1).maxValue(2147483647).cacheSize(1).ownedByTable(ownedBy).ownedByColumn(ownedBy == null ? null : "id")
                .build();
    }

    private static DatabaseSnapshot snapshot(List<TableModel> tables, List<SequenceModel> sequences) {
        Map<String, TableModel> t = new LinkedHashMap<>();
        tables.forEach(x -> t.put(x.getQualifiedName(), x));
        Map<String, SequenceModel> s = new LinkedHashMap<>();
        sequences.forEach(x -> s.put(x.getQualifiedName(), x));
        return DatabaseSnapshot.builder().sourceDatabaseId("sys:1@dev").serverVersion(160000).schemas(List.of("main", "test"))
                .tables(t).sequences(s).build();
    }

    private static final TableModel MAIN = table(10, "main", "items", "nextval('main.items_id_seq'::regclass)");
    private static final SequenceModel MAIN_SEQ = sequence(11, "main", "items_id_seq", "main.items");

    @Test
    void aCopyByCreateTableLikeIsReportedWithAQuickFix() {
        TableModel copy = table(20, "test", "items", "nextval('main.items_id_seq'::regclass)");
        DatabaseSnapshot head = snapshot(List.of(MAIN), List.of(MAIN_SEQ));
        DatabaseSnapshot live = snapshot(List.of(MAIN, copy), List.of(MAIN_SEQ));

        SchemaDiffResult r = engine.diff(head, live);
        CrossSchemaSequenceCheck.apply(r, live);

        ChangeItem added = r.getChanges().stream().filter(c -> c.getObjectName().equals("test.items")).findFirst().orElseThrow();
        assertThat(added.getWarnings()).anySatisfy(w -> assertThat(w)
                .startsWith("⚠️ Column id of test.items uses the sequence of another schema (main.items_id_seq),"
                        + " possibly copied by CREATE TABLE LIKE!")
                .contains("main.items_id_seq belongs to main.items"));
        assertThat(added.getQuickFixes()).singleElement().satisfies(f -> {
            assertThat(f.kind()).isEqualTo(CrossSchemaSequenceCheck.KIND);
            assertThat(f.objectName()).isEqualTo("test.items.id");
            assertThat(f.sql()).isEqualTo("CREATE SEQUENCE IF NOT EXISTS test.items_id_seq AS integer;\n"
                    + "ALTER SEQUENCE test.items_id_seq OWNED BY test.items.id;\n"
                    + "SELECT pg_catalog.setval('test.items_id_seq'::regclass, COALESCE((SELECT max(id) FROM test.items), 0) + 1, false);\n"
                    + "ALTER TABLE test.items ALTER COLUMN id SET DEFAULT nextval('test.items_id_seq'::regclass);");
        });
        assertThat(r.getWarnings()).anySatisfy(w -> assertThat(w).contains("test.items"));
        // the table of main itself is fine
        assertThat(CrossSchemaSequenceCheck.quickFixes(live)).hasSize(1);
    }

    @Test
    void anOwnSequenceOfTheSameNameIsUsedByTheFix() {
        TableModel copy = table(20, "test", "items", "nextval('main.items_id_seq'::regclass)");
        SequenceModel own = sequence(21, "test", "items_id_seq", "test.items");
        DatabaseSnapshot live = snapshot(List.of(MAIN, copy), List.of(MAIN_SEQ, own));

        List<QuickFix> fixes = CrossSchemaSequenceCheck.quickFixes(live);

        assertThat(fixes).singleElement().satisfies(f -> {
            assertThat(f.message()).contains("Schema test has its own sequence test.items_id_seq");
            assertThat(f.sql()).doesNotContain("CREATE SEQUENCE").doesNotContain("OWNED BY")
                    .endsWith("ALTER TABLE test.items ALTER COLUMN id SET DEFAULT nextval('test.items_id_seq'::regclass);");
        });
    }

    @Test
    void aDroppedSourceSequenceIsReportedOnTheTableEvenWithoutAChangeOfIt() {
        TableModel copy = table(20, "test", "items", "nextval('main.items_id_seq'::regclass)");
        DatabaseSnapshot head = snapshot(List.of(copy), List.of(MAIN_SEQ));
        DatabaseSnapshot live = snapshot(List.of(copy), List.of());

        SchemaDiffResult r = engine.diff(head, live);
        CrossSchemaSequenceCheck.apply(r, live);

        // the only change is the dropped sequence: the fix goes there
        ChangeItem dropped = r.getChanges().stream().filter(c -> c.getObjectType() == ObjectType.SEQUENCE).findFirst().orElseThrow();
        assertThat(dropped.getQuickFixes()).singleElement()
                .satisfies(f -> assertThat(f.message()).contains("Sequence main.items_id_seq no longer exists"));

        // nothing changed at all: a diff-level fix
        SchemaDiffResult clean = engine.diff(live, live);
        CrossSchemaSequenceCheck.apply(clean, live);
        assertThat(clean.getQuickFixes()).hasSize(1);
    }

    @Test
    void aSharedGeneratorAndOwnSchemaDefaultsAreNotReported() {
        // a global id generator in a schema of its own, owned by nobody
        TableModel a = table(30, "test", "events", "nextval('ids.global_seq'::regclass)");
        SequenceModel global = sequence(31, "ids", "global_seq", null);
        // the default of the table's own schema, unqualified public sequence of a public table
        TableModel b = table(32, "main", "alarms", "nextval('main.alarms_id_seq'::regclass)");
        TableModel c = table(33, "public", "logs", "nextval('logs_id_seq'::regclass)");
        DatabaseSnapshot live = snapshot(List.of(a, b, c), List.of(global,
                sequence(34, "main", "alarms_id_seq", "main.alarms"), sequence(35, "public", "logs_id_seq", "public.logs")));

        assertThat(CrossSchemaSequenceCheck.quickFixes(live)).isEmpty();
    }

    @Test
    void quotedNamesAndRussianTexts() {
        LocaleContextHolder.setLocale(Locale.forLanguageTag("ru"));
        assertThat(CrossSchemaSequenceCheck.parseName("\"Main\".\"item \"\"x\"\" seq\"")).containsExactly("Main", "item \"x\" seq");
        assertThat(CrossSchemaSequenceCheck.parseName("Main.Seq")).containsExactly("main", "seq");

        TableModel copy = table(20, "test", "items", "nextval('main.items_id_seq'::regclass)");
        List<QuickFix> fixes = CrossSchemaSequenceCheck.quickFixes(snapshot(List.of(MAIN, copy), List.of(MAIN_SEQ)));
        assertThat(fixes).singleElement().satisfies(f -> assertThat(f.message()).startsWith(
                "⚠️ Колонка id таблицы test.items ссылается на последовательность из другой схемы"
                        + " (main.items_id_seq), возможно после CREATE TABLE LIKE!"));
    }
}

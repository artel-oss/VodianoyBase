package com.vodianoy.pgvc.diff;

import com.vodianoy.pgvc.model.schema.ColumnModel;
import com.vodianoy.pgvc.model.schema.ConstraintModel;
import com.vodianoy.pgvc.model.schema.ConstraintType;
import com.vodianoy.pgvc.model.schema.DatabaseSnapshot;
import com.vodianoy.pgvc.model.schema.SequenceModel;
import com.vodianoy.pgvc.model.schema.TableModel;
import com.vodianoy.pgvc.model.schema.ViewModel;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A table moved with {@code ALTER TABLE ... SET SCHEMA} keeps its OID inside one database, but the objects are paired
 * by name when two environments (or a snapshot recorded in another environment) are compared. The move must still be
 * {@code ALTER TABLE ... SET SCHEMA}, never DROP TABLE + CREATE TABLE, and an owned sequence must not be moved on its
 * own (PostgreSQL forbids that; it moves together with the table).
 */
class SchemaMoveTest {

    private final SchemaDiffEngine engine = new SchemaDiffEngine();

    private static ColumnModel col(int attnum, String name, String type, String defaultValue) {
        return ColumnModel.builder().attnum(attnum).name(name).dataType(type).nullable(false)
                .defaultValue(defaultValue).build();
    }

    private static TableModel table(long oid, String schema, String name, ColumnModel... columns) {
        Map<String, ColumnModel> cols = new LinkedHashMap<>();
        for (ColumnModel c : columns) {
            cols.put(c.getName(), c);
        }
        return TableModel.builder().oid(oid).schemaName(schema).name(name).columns(cols).build();
    }

    private static ConstraintModel foreignKey(long oid, String name, String column, String referencedTable,
                                              String suffix) {
        return ConstraintModel.builder().oid(oid).name(name).type(ConstraintType.FOREIGN_KEY)
                .definition("FOREIGN KEY (" + column + ") REFERENCES " + referencedTable + "(id)" + suffix)
                .columns(List.of(column)).referencedTable(referencedTable).referencedColumns(List.of("id")).build();
    }

    private static TableModel referencing(long oid, String parent, String suffix) {
        TableModel child = table(oid, "test", "child", col(1, "id", "integer", null),
                col(2, "parent_id", "integer", null));
        child.getConstraints().put("child_parent_fk",
                foreignKey(oid + 1000, "child_parent_fk", "parent_id", parent, suffix));
        return child;
    }

    private static SequenceModel serial(long oid, TableModel owner) {
        return SequenceModel.builder().oid(oid).schemaName(owner.getSchemaName()).name(owner.getName() + "_id_seq")
                .dataType("integer").startValue(1).incrementBy(1).minValue(1).maxValue(2147483647).cacheSize(1)
                .ownedByTable(owner.getQualifiedName()).ownedByColumn("id").build();
    }

    private static SequenceModel sequence(long oid, String schema, String name) {
        return SequenceModel.builder().oid(oid).schemaName(schema).name(name).dataType("integer").startValue(1)
                .incrementBy(1).minValue(1).maxValue(2147483647).cacheSize(1).build();
    }

    private static SequenceModel ownedSequence(long oid, String schema, String name, String ownerTable,
                                               String ownerColumn) {
        return sequence(oid, schema, name).toBuilder().ownedByTable(ownerTable).ownedByColumn(ownerColumn).build();
    }

    private static ViewModel view(long oid, String schema, String name) {
        return ViewModel.builder().oid(oid).schemaName(schema).name(name).definition("SELECT 1 AS x")
                .populated(true).build();
    }

    private static DatabaseSnapshot snapshot(String db, List<String> schemas, List<TableModel> tables,
                                             List<SequenceModel> sequences, List<ViewModel> views) {
        Map<String, TableModel> t = new LinkedHashMap<>();
        tables.forEach(x -> t.put(x.getQualifiedName(), x));
        Map<String, SequenceModel> s = new LinkedHashMap<>();
        sequences.forEach(x -> s.put(x.getQualifiedName(), x));
        Map<String, ViewModel> v = new LinkedHashMap<>();
        views.forEach(x -> v.put(x.getQualifiedName(), x));
        return DatabaseSnapshot.builder().sourceDatabaseId(db).serverVersion(160000).schemas(schemas)
                .tables(t).sequences(s).views(v).build();
    }

    private static DatabaseSnapshot tableSnapshot(String db, List<String> schemas, TableModel table, SequenceModel seq) {
        return snapshot(db, schemas, List.of(table), List.of(seq), List.of());
    }

    private static TableModel movedTable(long oid, String schema, String sequenceSchema) {
        return table(oid, schema, "thing", col(1, "id", "integer",
                "nextval('" + sequenceSchema + ".thing_id_seq'::regclass)"));
    }

    // ------------------------------------------------------------------ same database: OID matching already works

    @Test
    void movedTableAndItsOwnedSequenceUseSetSchemaOnly() {
        List<String> schemas = List.of("test", "main");
        TableModel headTable = movedTable(100, "main", "main");
        TableModel liveTable = movedTable(100, "test", "test");
        DatabaseSnapshot head = tableSnapshot("7:16384@dev", schemas, headTable, serial(500, headTable));
        DatabaseSnapshot live = tableSnapshot("7:16384@dev", schemas, liveTable, serial(500, liveTable));

        SchemaDiffResult r = engine.diff(head, live);

        assertThat(r.getUpSql()).contains("ALTER TABLE main.thing SET SCHEMA test;")
                .doesNotContain("DROP TABLE", "CREATE TABLE", "ALTER SEQUENCE", "SET DEFAULT");
        assertThat(r.getDownSql()).contains("ALTER TABLE test.thing SET SCHEMA main;")
                .doesNotContain("DROP TABLE", "CREATE TABLE", "ALTER SEQUENCE");
        assertThat(r.getChanges()).anyMatch(c -> c.getChangeType() == ChangeType.RENAMED
                && c.getObjectType() == ObjectType.TABLE && "test.thing".equals(c.getObjectName()));
        // the sequence travels with its owning table: it is not a separate drop/create or SET SCHEMA change
        assertThat(r.getChanges()).noneMatch(c -> c.getObjectType() == ObjectType.SEQUENCE);
        assertThat(r.getChanges()).noneMatch(c -> c.getObjectType() == ObjectType.COLUMN);
        assertThat(r.getChanges()).noneMatch(c -> c.getChangeType() == ChangeType.DELETED
                || (c.getChangeType() == ChangeType.ADDED && c.getObjectType() == ObjectType.TABLE));
    }

    @Test
    void recreatedOwnedSequenceInAnotherSchemaFollowsItsMovedTable() {
        // A migration script recreated the sequence (new OID) instead of moving it with the table. The table move
        // carries it in the generated UP SQL; the sequence must not become DROP + CREATE in the change list.
        List<String> schemas = List.of("test", "main");
        TableModel headTable = movedTable(100, "main", "main");
        TableModel liveTable = movedTable(100, "test", "test");
        DatabaseSnapshot head = tableSnapshot("7:16384@dev", schemas, headTable, serial(500, headTable));
        DatabaseSnapshot live = tableSnapshot("7:16384@dev", schemas, liveTable, serial(501, liveTable));

        SchemaDiffResult r = engine.diff(head, live);

        assertThat(r.getUpSql()).contains("ALTER TABLE main.thing SET SCHEMA test;")
                .doesNotContain("DROP TABLE", "CREATE TABLE", "DROP SEQUENCE", "CREATE SEQUENCE", "ALTER SEQUENCE");
        assertThat(r.getDownSql()).contains("ALTER TABLE test.thing SET SCHEMA main;")
                .doesNotContain("DROP SEQUENCE", "CREATE SEQUENCE", "ALTER SEQUENCE");
        assertThat(r.getChanges()).noneMatch(c -> c.getObjectType() == ObjectType.SEQUENCE);
    }

    @Test
    void recreatedUnownedSequenceInAnotherSchemaIsTreatedAsMove() {
        List<String> schemas = List.of("test", "main");
        DatabaseSnapshot head = snapshot("7:16384@dev", schemas, List.of(), List.of(sequence(500, "main", "s")),
                List.of());
        DatabaseSnapshot live = snapshot("7:16384@dev", schemas, List.of(), List.of(sequence(501, "test", "s")),
                List.of());

        SchemaDiffResult r = engine.diff(head, live);

        assertThat(r.getUpSql()).contains("ALTER SEQUENCE main.s SET SCHEMA test;")
                .doesNotContain("DROP SEQUENCE", "CREATE SEQUENCE");
        assertThat(r.getChanges()).anyMatch(c -> c.getChangeType() == ChangeType.RENAMED
                && c.getObjectType() == ObjectType.SEQUENCE && "test.s".equals(c.getObjectName()));
        assertThat(r.getChanges()).noneMatch(c -> c.getObjectType() == ObjectType.SEQUENCE
                && c.getChangeType() == ChangeType.DELETED);
    }

    // ------------------------------------------------------------------ comparison by name

    @Test
    void movedTableIsRecognisedAcrossEnvironments() {
        List<String> schemas = List.of("test", "main");
        TableModel prodTable = movedTable(200, "main", "main");
        TableModel devTable = movedTable(100, "test", "test");
        DatabaseSnapshot prod = tableSnapshot("9:2@prod", schemas, prodTable, serial(600, prodTable));
        DatabaseSnapshot dev = tableSnapshot("7:1@dev", schemas, devTable, serial(500, devTable));

        // what the target must execute to become the reference (dev)
        SchemaDiffResult r = engine.diffAcrossEnvironments(prod, dev);

        assertThat(r.getUpSql()).contains("ALTER TABLE main.thing SET SCHEMA test;")
                .doesNotContain("DROP TABLE", "CREATE TABLE", "ALTER SEQUENCE", "SET DEFAULT");
        assertThat(r.getDownSql()).contains("ALTER TABLE test.thing SET SCHEMA main;")
                .doesNotContain("DROP TABLE", "CREATE TABLE", "ALTER SEQUENCE");
        assertThat(r.getChanges()).anyMatch(c -> c.getChangeType() == ChangeType.RENAMED
                && c.getObjectType() == ObjectType.TABLE && "test.thing".equals(c.getObjectName()));
        assertThat(r.getChanges()).noneMatch(c -> c.getObjectType() == ObjectType.SEQUENCE);
        assertThat(r.getChanges()).noneMatch(c -> c.getChangeType() == ChangeType.DELETED);
    }

    @Test
    void movedTableIsRecognisedWhenTheHistoryComesFromAnotherEnvironment() {
        // target after a push / link: the HEAD snapshot carries the source environment id and its OIDs
        List<String> schemas = List.of("test", "main");
        TableModel headTable = movedTable(100, "main", "main");
        TableModel liveTable = movedTable(200, "test", "test");
        DatabaseSnapshot head = tableSnapshot("7:16384@dev", schemas, headTable, serial(500, headTable));
        DatabaseSnapshot live = tableSnapshot("9:16384@prod", schemas, liveTable, serial(600, liveTable));

        SchemaDiffResult r = engine.diff(head, live);

        assertThat(r.getUpSql()).contains("ALTER TABLE main.thing SET SCHEMA test;")
                .doesNotContain("DROP TABLE", "CREATE TABLE", "ALTER SEQUENCE");
        assertThat(r.getDownSql()).contains("ALTER TABLE test.thing SET SCHEMA main;");
        assertThat(r.getChanges()).anyMatch(c -> c.getChangeType() == ChangeType.RENAMED
                && c.getObjectType() == ObjectType.TABLE && "test.thing".equals(c.getObjectName()));
    }

    @Test
    void foreignKeysReferencingAMovedTableAreNotReportedAsChanges() {
        List<String> schemas = List.of("test", "main");
        TableModel prodParent = table(100, "main", "parent", col(1, "id", "integer", null));
        TableModel devParent = table(300, "test", "parent", col(1, "id", "integer", null));
        DatabaseSnapshot prod = snapshot("9:2@prod", schemas,
                List.of(prodParent, referencing(200, "main.parent", "")), List.of(), List.of());
        DatabaseSnapshot dev = snapshot("7:1@dev", schemas,
                List.of(devParent, referencing(400, "test.parent", "")), List.of(), List.of());

        SchemaDiffResult r = engine.diffAcrossEnvironments(prod, dev);

        assertThat(r.getUpSql()).contains("ALTER TABLE main.parent SET SCHEMA test;")
                .doesNotContain("DROP CONSTRAINT", "ADD CONSTRAINT", "DROP TABLE", "CREATE TABLE");
        assertThat(r.getChanges()).anyMatch(c -> c.getChangeType() == ChangeType.RENAMED
                && c.getObjectType() == ObjectType.TABLE && "test.parent".equals(c.getObjectName()));
        assertThat(r.getChanges()).noneMatch(c -> c.getObjectType() == ObjectType.CONSTRAINT);
    }

    @Test
    void aForeignKeyThatReallyChangedIsStillReported() {
        List<String> schemas = List.of("test", "main");
        TableModel prodParent = table(100, "main", "parent", col(1, "id", "integer", null));
        TableModel devParent = table(300, "test", "parent", col(1, "id", "integer", null));
        DatabaseSnapshot prod = snapshot("9:2@prod", schemas,
                List.of(prodParent, referencing(200, "main.parent", "")), List.of(), List.of());
        DatabaseSnapshot dev = snapshot("7:1@dev", schemas,
                List.of(devParent, referencing(400, "test.parent", " ON DELETE CASCADE")), List.of(), List.of());

        SchemaDiffResult r = engine.diffAcrossEnvironments(prod, dev);

        assertThat(r.getUpSql()).contains("ALTER TABLE main.parent SET SCHEMA test;")
                .contains("ALTER TABLE test.child DROP CONSTRAINT child_parent_fk;")
                .contains("ALTER TABLE test.child ADD CONSTRAINT child_parent_fk FOREIGN KEY (parent_id)"
                        + " REFERENCES test.parent(id) ON DELETE CASCADE;");
        assertThat(r.getChanges()).anyMatch(c -> c.getObjectType() == ObjectType.CONSTRAINT
                && c.getChangeType() == ChangeType.MODIFIED);
    }

    @Test
    void aTableWithDifferentColumnsIsNotMistakenForAMove() {
        List<String> schemas = List.of("test", "main");
        TableModel prodTable = table(200, "main", "thing", col(1, "id", "integer", null),
                col(2, "amount", "numeric(10,2)", null));
        TableModel devTable = table(100, "test", "thing", col(1, "id", "integer", null));
        DatabaseSnapshot prod = snapshot("9:2@prod", schemas, List.of(prodTable), List.of(), List.of());
        DatabaseSnapshot dev = snapshot("7:1@dev", schemas, List.of(devTable), List.of(), List.of());

        SchemaDiffResult r = engine.diffAcrossEnvironments(prod, dev);

        assertThat(r.getUpSql()).contains("DROP TABLE main.thing;").contains("CREATE TABLE test.thing")
                .doesNotContain("SET SCHEMA");
        assertThat(r.getChanges()).anyMatch(c -> c.getObjectType() == ObjectType.TABLE
                && c.getChangeType() == ChangeType.DELETED);
        assertThat(r.getChanges()).anyMatch(c -> c.getObjectType() == ObjectType.TABLE
                && c.getChangeType() == ChangeType.ADDED);
    }

    @Test
    void ambiguousSimpleNamesAreNotPaired() {
        List<String> schemas = List.of("a", "b", "c", "d");
        TableModel a1 = table(1, "a", "thing", col(1, "id", "integer", null));
        TableModel b1 = table(2, "b", "thing", col(1, "id", "integer", null));
        TableModel c1 = table(3, "c", "thing", col(1, "id", "integer", null));
        TableModel d1 = table(4, "d", "thing", col(1, "id", "integer", null));
        DatabaseSnapshot prod = snapshot("9:2@prod", schemas, List.of(a1, b1), List.of(), List.of());
        DatabaseSnapshot dev = snapshot("7:1@dev", schemas, List.of(c1, d1), List.of(), List.of());

        SchemaDiffResult r = engine.diffAcrossEnvironments(prod, dev);

        assertThat(r.getUpSql()).doesNotContain("SET SCHEMA")
                .contains("DROP TABLE a.thing;", "DROP TABLE b.thing;",
                        "CREATE TABLE c.thing", "CREATE TABLE d.thing");
    }

    @Test
    void movedViewUsesAlterViewSetSchema() {
        List<String> schemas = List.of("test", "main");
        DatabaseSnapshot prod = snapshot("9:2@prod", schemas, List.of(), List.of(), List.of(view(200, "main", "v")));
        DatabaseSnapshot dev = snapshot("7:1@dev", schemas, List.of(), List.of(), List.of(view(100, "test", "v")));

        SchemaDiffResult r = engine.diffAcrossEnvironments(prod, dev);

        assertThat(r.getUpSql()).contains("ALTER VIEW main.v SET SCHEMA test;")
                .doesNotContain("DROP VIEW", "CREATE OR REPLACE VIEW");
        assertThat(r.getDownSql()).contains("ALTER VIEW test.v SET SCHEMA main;");
    }

    @Test
    void standaloneSequenceMoveUsesAlterSequenceSetSchema() {
        List<String> schemas = List.of("test", "main");
        DatabaseSnapshot prod = snapshot("9:2@prod", schemas, List.of(), List.of(sequence(200, "main", "s")),
                List.of());
        DatabaseSnapshot dev = snapshot("7:1@dev", schemas, List.of(), List.of(sequence(100, "test", "s")),
                List.of());

        SchemaDiffResult r = engine.diffAcrossEnvironments(prod, dev);

        assertThat(r.getUpSql()).contains("ALTER SEQUENCE main.s SET SCHEMA test;")
                .doesNotContain("DROP SEQUENCE", "CREATE SEQUENCE");
        assertThat(r.getDownSql()).contains("ALTER SEQUENCE test.s SET SCHEMA main;");
    }

    @Test
    void sequenceMoveIsRecognisedWhenOwnershipMetadataDiffers() {
        List<String> schemas = List.of("test", "main");
        SequenceModel owned = ownedSequence(200, "main", "s", "main.thing", "id");
        SequenceModel unowned = sequence(100, "test", "s");
        DatabaseSnapshot prod = snapshot("9:2@prod", schemas, List.of(), List.of(owned), List.of());
        DatabaseSnapshot dev = snapshot("7:1@dev", schemas, List.of(), List.of(unowned), List.of());

        SchemaDiffResult r = engine.diffAcrossEnvironments(prod, dev);

        assertThat(r.getUpSql()).contains("ALTER SEQUENCE main.s SET SCHEMA test;")
                .doesNotContain("DROP SEQUENCE", "CREATE SEQUENCE");
        assertThat(r.getDownSql()).contains("ALTER SEQUENCE test.s SET SCHEMA main;");
        assertThat(r.getChanges()).anyMatch(c -> c.getChangeType() == ChangeType.RENAMED
                && c.getObjectType() == ObjectType.SEQUENCE && "test.s".equals(c.getObjectName()));
    }

    @Test
    void ambiguouslyNamedSequencesArePairedByTheirOwner() {
        List<String> schemas = List.of("a", "b", "c", "d");
        DatabaseSnapshot prod = snapshot("9:2@prod", schemas, List.of(),
                List.of(ownedSequence(200, "a", "s", "a.t1", "id"),
                        ownedSequence(201, "b", "s", "b.t2", "id")),
                List.of());
        DatabaseSnapshot dev = snapshot("7:1@dev", schemas, List.of(),
                List.of(ownedSequence(100, "c", "s", "c.t1", "id"),
                        ownedSequence(101, "d", "s", "d.t2", "id")),
                List.of());

        SchemaDiffResult r = engine.diffAcrossEnvironments(prod, dev);

        assertThat(r.getUpSql()).contains("ALTER SEQUENCE a.s SET SCHEMA c;", "ALTER SEQUENCE b.s SET SCHEMA d;")
                .doesNotContain("DROP SEQUENCE", "CREATE SEQUENCE");
        assertThat(r.getChanges()).filteredOn(c -> c.getObjectType() == ObjectType.SEQUENCE)
                .extracting(ChangeItem::getChangeType)
                .doesNotContain(ChangeType.DELETED, ChangeType.ADDED);
    }

    @Test
    void aSequenceUsedByAColumnDefaultIsLinkedToItsTable() {
        List<String> schemas = List.of("test", "main");
        TableModel prodTable = table(200, "main", "items",
                col(1, "id", "integer", "nextval('main.items_id_seq'::regclass)"));
        TableModel devTable = table(100, "test", "items",
                col(1, "id", "integer", "nextval('test.items_id_seq'::regclass)"));
        DatabaseSnapshot prod = tableSnapshot("9:2@prod", schemas, prodTable,
                sequence(600, "main", "items_id_seq"));
        DatabaseSnapshot dev = tableSnapshot("7:1@dev", schemas, devTable,
                sequence(500, "test", "items_id_seq"));

        SchemaDiffResult r = engine.diffAcrossEnvironments(prod, dev);

        ChangeItem seq = r.getChanges().stream()
                .filter(c -> c.getObjectType() == ObjectType.SEQUENCE
                        && c.getChangeType() == ChangeType.RENAMED)
                .findFirst().orElseThrow();
        assertThat(seq.getObjectName()).isEqualTo("test.items_id_seq");
        assertThat(seq.getRelatedTable()).isEqualTo("test.items");
    }

    @Test
    void deletedAndAddedSequencesAreLinkedToTheirTablesForGrouping() {
        List<String> schemas = List.of("test", "main");
        TableModel prodTable = table(200, "main", "items",
                col(1, "id", "integer", "nextval('main.old_counter_seq'::regclass)"));
        TableModel devTable = table(100, "test", "items",
                col(1, "id", "integer", "nextval('test.new_counter_seq'::regclass)"));
        DatabaseSnapshot prod = tableSnapshot("9:2@prod", schemas, prodTable,
                sequence(600, "main", "old_counter_seq"));
        DatabaseSnapshot dev = tableSnapshot("7:1@dev", schemas, devTable,
                sequence(500, "test", "new_counter_seq"));

        SchemaDiffResult r = engine.diffAcrossEnvironments(prod, dev);

        assertThat(r.getChanges()).anyMatch(c -> c.getObjectType() == ObjectType.SEQUENCE
                && c.getChangeType() == ChangeType.DELETED
                && "test.items".equals(c.getRelatedTable()));
        assertThat(r.getChanges()).anyMatch(c -> c.getObjectType() == ObjectType.SEQUENCE
                && c.getChangeType() == ChangeType.ADDED
                && "test.items".equals(c.getRelatedTable()));
    }

    @Test
    void partitionsAreLinkedToTheirParentTableForGrouping() {
        List<String> schemas = List.of("test", "public");
        TableModel prodParent = table(100, "public", "sample", col(1, "id", "integer", null));
        TableModel prodPartition = table(200, "public", "sample_2023_01",
                col(1, "id", "integer", null));
        prodPartition.setParentTable("public.sample");
        prodPartition.setPartitionBoundExpr("FOR VALUES FROM ('2023-01-01') TO ('2024-01-01')");
        TableModel devParent = table(300, "test", "sample", col(1, "id", "integer", null));
        TableModel devPartition = table(400, "test", "sample_2023_01",
                col(1, "id", "integer", null));
        devPartition.setParentTable("test.sample");
        devPartition.setPartitionBoundExpr("FOR VALUES FROM ('2023-01-01') TO ('2024-01-01')");
        DatabaseSnapshot prod = snapshot("9:2@prod", schemas, List.of(prodParent, prodPartition), List.of(), List.of());
        DatabaseSnapshot dev = snapshot("7:1@dev", schemas, List.of(devParent, devPartition), List.of(), List.of());

        SchemaDiffResult r = engine.diffAcrossEnvironments(prod, dev);

        assertThat(r.getChanges()).anyMatch(c -> c.getObjectType() == ObjectType.PARTITION
                && c.getChangeType() == ChangeType.RENAMED
                && "test.sample_2023_01".equals(c.getObjectName())
                && "test.sample".equals(c.getRelatedTable()));
        assertThat(r.getChanges()).anyMatch(c -> c.getObjectType() == ObjectType.TABLE
                && c.getChangeType() == ChangeType.RENAMED
                && "test.sample".equals(c.getObjectName()));
    }
}

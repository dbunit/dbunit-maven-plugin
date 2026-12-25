/*
 *
 * The DbUnit Database Testing Framework
 * Copyright (C)2002-2009, DbUnit.org
 *
 * This library is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Lesser General Public
 * License as published by the Free Software Foundation; either
 * version 2.1 of the License, or (at your option) any later version.
 *
 * This library is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the GNU
 * Lesser General Public License for more details.
 *
 * You should have received a copy of the GNU Lesser General Public
 * License along with this library; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place, Suite 330, Boston, MA  02111-1307  USA
 *
 */
package org.dbunit.mojo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.sql.DatabaseMetaData;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Properties;

import org.apache.maven.plugin.MojoFailureException;
import org.dbunit.ant.Query;
import org.dbunit.ant.Table;
import org.dbunit.database.CachedResultSetTableFactory;
import org.dbunit.database.DatabaseConfig;
import org.dbunit.database.DefaultMetadataHandler;
import org.dbunit.database.ForwardOnlyResultSetTableFactory;
import org.dbunit.database.IDatabaseConnection;
import org.junit.jupiter.api.Test;

/**
 * Tests for {@link ExportMojo}.
 */
public class ExportMojoTest extends AbstractDbUnitMojoTest
{
    private void insertPersonData() throws Exception
    {
        final OperationMojo insert = new OperationMojo();
        populateMojoCommonConfiguration(insert);
        insert.src = new File(p.getProperty("xmlDataSource"));
        insert.format = "xml";
        insert.type = "CLEAN_INSERT";
        insert.execute();
    }

    /**
     * Tests that skip=true prevents export file creation.
     */
    @Test
    public void testExecute_skipTrue_noFileCreated() throws Exception
    {
        final File exportFile = new File(getBasedir(), "target/test-export-skip.xml");
        exportFile.delete();

        final ExportMojo mojo = new ExportMojo();
        populateMojoCommonConfiguration(mojo);
        mojo.dest = exportFile;
        mojo.format = "xml";
        mojo.skip = true;
        mojo.execute();

        assertThat(exportFile).as("Export file should not be created when skip=true.").doesNotExist();
    }

    /**
     * Tests export using the flat XML format.
     */
    @Test
    public void testExecute_flatFormat_fileCreated() throws Exception
    {
        insertPersonData();

        final File exportFile = new File(getBasedir(), "target/test-export-flat.xml");
        final ExportMojo mojo = new ExportMojo();
        populateMojoCommonConfiguration(mojo);
        mojo.dest = exportFile;
        mojo.format = "flat";
        mojo.execute();

        assertThat(exportFile).as("Flat-format export file should be created.").exists();
        assertThat(exportFile.length()).as("Flat-format export file should be non-empty.").isGreaterThan(0);
    }

    /**
     * Tests that the tables filter restricts which tables are exported.
     */
    @Test
    public void testExecute_withTablesFilter_personTableExported() throws Exception
    {
        insertPersonData();

        final File exportFile = new File(getBasedir(), "target/test-export-tables.xml");
        final Table table = new Table();
        table.setName("person");

        final ExportMojo mojo = new ExportMojo();
        populateMojoCommonConfiguration(mojo);
        mojo.dest = exportFile;
        mojo.format = "xml";
        mojo.tables = new Table[]{table};
        mojo.execute();

        final String content = new String(Files.readAllBytes(exportFile.toPath()), StandardCharsets.UTF_8);
        assertThat(content).as("Export with tables filter should contain person table.").contains("person");
    }

    /**
     * Tests that a query filter restricts exported rows to those matching the SQL.
     */
    @Test
    public void testExecute_withQueriesFilter_singlePersonExported() throws Exception
    {
        insertPersonData();

        final File exportFile = new File(getBasedir(), "target/test-export-query.xml");
        final Query query = new Query();
        query.setName("person");
        query.setSql("SELECT * FROM person WHERE id = 1");

        final ExportMojo mojo = new ExportMojo();
        populateMojoCommonConfiguration(mojo);
        mojo.dest = exportFile;
        mojo.format = "xml";
        mojo.queries = new Query[]{query};
        mojo.execute();

        final String content = new String(Files.readAllBytes(exportFile.toPath()), StandardCharsets.UTF_8);
        assertThat(content).as("Query-filtered export should contain Brian (id=1).").contains("Brian");
        assertThat(content).as("Query-filtered export should not contain Rick (id=2).").doesNotContain("Rick");
    }

    /**
     * Tests that the excludes patterns prevent matching tables from appearing in the export.
     * Patterns are matched against the JDBC metadata table name (uppercase on HSQLDB).
     */
    @Test
    public void testExecute_withExcludes_excludedTableAbsentFromExport() throws Exception
    {
        insertPersonData();
        c.createStatement().executeUpdate("insert into address (id, street) values (1, 'Main St')");

        final File exportFile = new File(getBasedir(), "target/test-export-excludes.xml");
        final ExportMojo mojo = new ExportMojo();
        populateMojoCommonConfiguration(mojo);
        mojo.dest = exportFile;
        mojo.format = "xml";
        mojo.excludes = new String[]{"(?i)address"};
        mojo.execute();

        final String content = new String(Files.readAllBytes(exportFile.toPath()), StandardCharsets.UTF_8);
        assertThat(content).as("Export with excludes should contain person table.").containsIgnoringCase("person");
        assertThat(content).as("Export with excludes should not contain excluded address table.").doesNotContainIgnoringCase("address");
    }

    /**
     * Tests that excludes keeps the views that the tableType of dbconfig adds.
     */
    @Test
    public void testExecute_excludesWithTableTypeView_exportsView() throws Exception
    {
        c.createStatement().executeUpdate(
                "create view names as select first_name from person");
        try
        {
            final Properties dbconfig = new Properties();
            dbconfig.setProperty("tableType", "TABLE,VIEW");

            final File exportFile = new File(getBasedir(), "target/test-export-excludes-view.xml");
            final ExportMojo mojo = new ExportMojo();
            populateMojoCommonConfiguration(mojo);
            mojo.dbconfig = dbconfig;
            mojo.dest = exportFile;
            mojo.format = "xml";
            mojo.excludes = new String[]{"(?i)address"};
            mojo.execute();

            final String content = new String(Files.readAllBytes(exportFile.toPath()), StandardCharsets.UTF_8);
            assertThat(content).as("Export with excludes should contain the view.").containsIgnoringCase("names");
            assertThat(content).as("Export with excludes should not contain the excluded table.").doesNotContainIgnoringCase("address");
        } finally
        {
            c.createStatement().executeUpdate("drop view names");
        }
    }

    /**
     * Tests that excludes works when the schema parameter has another case
     * than the schema in the database.
     */
    @Test
    public void testExecute_excludesWithSchemaInAnotherCase_excludedTableAbsentFromExport() throws Exception
    {
        final File exportFile = new File(getBasedir(), "target/test-export-excludes-schema.xml");
        final ExportMojo mojo = new ExportMojo();
        populateMojoCommonConfiguration(mojo);
        mojo.schema = "public";
        mojo.dest = exportFile;
        mojo.format = "xml";
        mojo.excludes = new String[]{"(?i)address"};
        mojo.execute();

        final String content = new String(Files.readAllBytes(exportFile.toPath()), StandardCharsets.UTF_8);
        assertThat(content).as("Export with excludes should contain the person table of the schema.").containsIgnoringCase("person");
        assertThat(content).as("Export with excludes should not contain the excluded table of the schema.").doesNotContainIgnoringCase("address");
    }

    /**
     * Tests that excludeEmptyTables=true prevents tables with no rows from appearing in the export.
     */
    @Test
    public void testExecute_withExcludeEmptyTables_emptyTableAbsentFromExport() throws Exception
    {
        // person gets data; address stays empty
        insertPersonData();

        final File exportFile = new File(getBasedir(), "target/test-export-exclude-empty.xml");
        final ExportMojo mojo = new ExportMojo();
        populateMojoCommonConfiguration(mojo);
        mojo.dest = exportFile;
        mojo.format = "xml";
        mojo.excludeEmptyTables = true;
        mojo.execute();

        final String content = new String(Files.readAllBytes(exportFile.toPath()), StandardCharsets.UTF_8);
        assertThat(content).as("Export with excludeEmptyTables should contain non-empty person table.").containsIgnoringCase("person");
        assertThat(content).as("Export with excludeEmptyTables should not contain empty address table.").doesNotContainIgnoringCase("address");
    }

    /**
     * Tests that the mojo auto-creates missing parent directories for the dest file.
     */
    @Test
    public void testExecute_missingParentDirectory_parentDirectoryCreated() throws Exception
    {
        insertPersonData();

        final File exportFile = new File(getBasedir(), "target/test-export-newdir/sub/export.xml");
        final File parentDir = exportFile.getParentFile();
        if (parentDir.exists())
        {
            parentDir.delete();
        }

        final ExportMojo mojo = new ExportMojo();
        populateMojoCommonConfiguration(mojo);
        mojo.dest = exportFile;
        mojo.format = "xml";
        mojo.execute();

        assertThat(exportFile).as("Export file should be created even when parent directory is missing.").exists();
    }

    /**
     * Tests that excludes patterns that match every table fail the goal, and
     * do not export the whole database.
     */
    @Test
    public void testExecute_excludesMatchEveryTable_throwsMojoFailureException()
    {
        final ExportMojo mojo = new ExportMojo();
        populateMojoCommonConfiguration(mojo);
        mojo.dest = new File(getBasedir(), "target/test-export-excludes-all.xml");
        mojo.format = "xml";
        mojo.excludes = new String[]{".*"};

        assertThatThrownBy(mojo::execute)
            .as("The goal should refuse to export when the filters leave no table.")
            .isInstanceOf(MojoFailureException.class)
            .hasMessageContaining("excludeEmptyTables leave none");
    }

    /**
     * Tests that excludeEmptyTables fails the goal when every table is empty,
     * and does not export the empty tables.
     */
    @Test
    public void testExecute_excludeEmptyTablesAndEveryTableEmpty_throwsMojoFailureException()
    {
        final ExportMojo mojo = new ExportMojo();
        populateMojoCommonConfiguration(mojo);
        mojo.dest = new File(getBasedir(), "target/test-export-all-empty.xml");
        mojo.format = "xml";
        mojo.excludeEmptyTables = true;

        assertThatThrownBy(mojo::execute)
            .as("The goal should refuse to export when every table is empty.")
            .isInstanceOf(MojoFailureException.class)
            .hasMessageContaining("excludeEmptyTables leave none");
    }

    /**
     * Tests that the failure names the schema when the database does not have
     * it, as the filters are then not the cause.
     */
    @Test
    public void testExecute_excludesWithUnknownSchema_messageNamesSchema()
    {
        final ExportMojo mojo = new ExportMojo();
        populateMojoCommonConfiguration(mojo);
        mojo.schema = "NO_SUCH_SCHEMA";
        mojo.dest = new File(getBasedir(), "target/test-export-unknown-schema.xml");
        mojo.format = "xml";
        mojo.excludes = new String[]{"(?i)address"};

        assertThatThrownBy(mojo::execute)
            .as("The failure should name the schema without tables.")
            .isInstanceOf(MojoFailureException.class)
            .hasMessageContaining("the schema NO_SUCH_SCHEMA has no table");
    }

    /**
     * Tests that the format yml needs no other dependency.
     */
    @Test
    public void testExecute_ymlFormat_fileCreated() throws Exception
    {
        insertPersonData();

        final File exportFile = new File(getBasedir(), "target/test-export.yml");
        final ExportMojo mojo = new ExportMojo();
        populateMojoCommonConfiguration(mojo);
        mojo.dest = exportFile;
        mojo.format = "yml";
        mojo.execute();

        final String content = new String(Files.readAllBytes(exportFile.toPath()), StandardCharsets.UTF_8);
        assertThat(content).as("Export in the format yml should contain the person table.").contains("PERSON:");
    }

    /**
     * Tests that excludeEmptyTables counts the rows in the schema of the
     * export, and not in the default schema of the connection.
     */
    @Test
    public void testExecute_excludeEmptyTablesWithAnotherSchema_tableWithRowsExported() throws Exception
    {
        final Statement st = c.createStatement();
        st.executeUpdate("create schema other authorization dba");
        try
        {
            st.executeUpdate("create table other.person (id integer)");
            st.executeUpdate("create table other.orders (id integer)");
            st.executeUpdate("insert into other.person values (7)");
            st.executeUpdate("insert into other.orders values (8)");

            final ExportMojo mojo = new ExportMojo();
            populateMojoCommonConfiguration(mojo);
            mojo.schema = "OTHER";
            mojo.excludeEmptyTables = true;

            assertThat(exportFlat(mojo, "target/test-export-other-schema.xml"))
                .as("Export should contain the tables with rows in the other schema.")
                .contains("<PERSON ID=\"7\"/>", "<ORDERS ID=\"8\"/>");
        } finally
        {
            st.executeUpdate("drop schema other cascade");
        }
    }

    /**
     * Tests that excludeEmptyTables counts the rows with the escapePattern.
     */
    @Test
    public void testExecute_excludeEmptyTablesWithEscapePattern_tableWithRowsExported() throws Exception
    {
        final Statement st = c.createStatement();
        st.executeUpdate("create table \"Two Words\" (id integer)");
        try
        {
            st.executeUpdate("insert into \"Two Words\" values (7)");
            final Properties dbconfig = new Properties();
            dbconfig.setProperty("escapePattern", "\"?\"");

            final File exportFile = new File(getBasedir(), "target/test-export-escape.xml");
            final ExportMojo mojo = new ExportMojo();
            populateMojoCommonConfiguration(mojo);
            mojo.dbconfig = dbconfig;
            mojo.excludeEmptyTables = true;
            mojo.dest = exportFile;
            mojo.format = "xml";
            mojo.execute();

            final String content = new String(Files.readAllBytes(exportFile.toPath()), StandardCharsets.UTF_8);
            assertThat(content)
                .as("Export should contain the table whose name needs the escapePattern.")
                .contains("<table name=\"Two Words\">");
        } finally
        {
            st.executeUpdate("drop table \"Two Words\"");
        }
    }

    /**
     * Tests that a filter keeps the schema in the table names, and that ordered
     * then finds the tables.
     */
    @Test
    public void testExecute_excludesWithQualifiedTableNamesAndOrdered_tableExportedWithSchema() throws Exception
    {
        insertPersonData();
        c.createStatement().executeUpdate("insert into address values (1, 'Main Street')");

        final ExportMojo mojo = new ExportMojo();
        populateMojoCommonConfiguration(mojo);
        mojo.schema = "PUBLIC";
        mojo.useQualifiedTableNames = true;
        mojo.ordered = true;
        mojo.excludes = new String[]{"ADDRESS"};

        assertThat(exportFlat(mojo, "target/test-export-excludes-qualified.xml"))
            .as("Export with excludes should contain the table with its schema, and not the excluded table.")
            .contains("<PUBLIC.PERSON ")
            .doesNotContain("ADDRESS");
    }

    /**
     * Tests that a filter keeps the tables of the metadata handler, as the
     * handler of MySQL takes the schema as the catalog.
     */
    @Test
    public void testExecute_excludesWithMetadataHandler_exportsTablesOfHandler() throws Exception
    {
        insertPersonData();
        c.createStatement().executeUpdate("insert into address values (1, 'Main Street')");

        final ExportMojo mojo = new ExportMojo();
        populateMojoCommonConfiguration(mojo);
        mojo.metadataHandlerName = PersonMetadataHandler.class.getName();
        mojo.excludes = new String[]{"NO_SUCH_TABLE"};

        assertThat(exportFlat(mojo, "target/test-export-excludes-handler.xml"))
            .as("Export with excludes should contain only the table that the metadata handler lists.")
            .contains("<PERSON ")
            .doesNotContain("ADDRESS");
    }

    /**
     * Tests that a filter keeps two tables apart whose names differ only in
     * case.
     */
    @Test
    public void testExecute_excludesWithNamesThatDifferInCase_exportsBothTables() throws Exception
    {
        insertPersonData();
        final Statement st = c.createStatement();
        st.executeUpdate("create table \"Person\" (id integer)");
        try
        {
            st.executeUpdate("insert into \"Person\" values (7)");
            final Properties dbconfig = new Properties();
            dbconfig.setProperty("caseSensitiveTableNames", "true");
            dbconfig.setProperty("escapePattern", "\"?\"");

            final ExportMojo mojo = new ExportMojo();
            populateMojoCommonConfiguration(mojo);
            mojo.dbconfig = dbconfig;
            mojo.excludes = new String[]{"ADDRESS"};

            assertThat(exportFlat(mojo, "target/test-export-excludes-case.xml"))
                .as("Export with excludes should contain each table under its own name.")
                .contains("<PERSON ID=\"1\"", "<Person ID=\"7\"/>");
        } finally
        {
            st.executeUpdate("drop table \"Person\"");
        }
    }

    /**
     * Tests that a filter keeps the order of the foreign keys.
     */
    @Test
    public void testExecute_excludesAndOrdered_exportsReferencedTableFirst() throws Exception
    {
        insertPersonData();
        c.createStatement().executeUpdate("insert into address values (1, 'Main Street')");

        final ExportMojo mojo = new ExportMojo();
        populateMojoCommonConfiguration(mojo);
        mojo.ordered = true;
        mojo.excludes = new String[]{"NO_SUCH_TABLE"};

        assertThat(exportFlat(mojo, "target/test-export-excludes-ordered.xml"))
            .as("Export with excludes should write the referenced table first.")
            .containsSubsequence("<PERSON ", "<ADDRESS ");
    }

    /**
     * Tests that foreign keys in a cycle do not matter to an ordered export
     * when the filter leaves out their tables.
     */
    @Test
    public void testExecute_excludeEmptyTablesAndOrderedWithEmptyCycle_exportsOtherTables() throws Exception
    {
        insertPersonData();
        final Statement st = c.createStatement();
        st.executeUpdate("create table cycle_a (id integer primary key, b_id integer)");
        st.executeUpdate("create table cycle_b (id integer primary key, a_id integer)");
        try
        {
            st.executeUpdate("alter table cycle_a add constraint fk_b foreign key (b_id) references cycle_b (id)");
            st.executeUpdate("alter table cycle_b add constraint fk_a foreign key (a_id) references cycle_a (id)");

            final ExportMojo mojo = new ExportMojo();
            populateMojoCommonConfiguration(mojo);
            mojo.ordered = true;
            mojo.excludeEmptyTables = true;

            assertThat(exportFlat(mojo, "target/test-export-empty-cycle.xml"))
                .as("Export with excludeEmptyTables should ignore a cycle among the empty tables.")
                .contains("<PERSON ")
                .doesNotContain("<CYCLE_");
        } finally
        {
            st.executeUpdate("alter table cycle_a drop constraint fk_b");
            st.executeUpdate("drop table cycle_b");
            st.executeUpdate("drop table cycle_a");
        }
    }

    /**
     * Tests that a filter reads the tables one after the other, as each open
     * result set takes a cursor of the database, or memory of the driver.
     */
    @Test
    public void testExecute_excludes_readsOneTableAtATime() throws Exception
    {
        insertPersonData();
        c.createStatement().executeUpdate("insert into address values (1, 'Main Street')");
        OpenQueryDriver.reset();

        final ExportMojo mojo = new ExportMojo();
        populateMojoCommonConfiguration(mojo);
        mojo.driver = OpenQueryDriver.class.getName();
        mojo.excludes = new String[]{"NO_SUCH_TABLE"};
        exportFlat(mojo, "target/test-export-excludes-open.xml");

        assertThat(OpenQueryDriver.getMostOpen())
            .as("Export with excludes should close each table before it opens the next one.")
            .isEqualTo(1);
    }

    /**
     * Tests that an ordered export with a filter keeps the case of a table name
     * that needs quotes.
     */
    @Test
    public void testExecute_excludesAndOrderedWithQuotedName_exportsTableUnderItsName() throws Exception
    {
        insertPersonData();
        final Statement st = c.createStatement();
        st.executeUpdate("create table \"Person\" (id integer)");
        try
        {
            st.executeUpdate("insert into \"Person\" values (7)");
            final Properties dbconfig = new Properties();
            dbconfig.setProperty("escapePattern", "\"?\"");

            final ExportMojo mojo = new ExportMojo();
            populateMojoCommonConfiguration(mojo);
            mojo.dbconfig = dbconfig;
            mojo.ordered = true;
            mojo.excludes = new String[]{"PERSON", "ADDRESS"};

            assertThat(exportFlat(mojo, "target/test-export-excludes-ordered-case.xml"))
                .as("Export with excludes and ordered should contain the table, and not the excluded one of the same name in another case.")
                .contains("<Person ID=\"7\"/>")
                .doesNotContain("<PERSON ");
        } finally
        {
            st.executeUpdate("drop table \"Person\"");
        }
    }

    /**
     * Tests that a filter keeps the order of the rows. HSQLDB always reads the
     * rows in the order of the primary key, so the test checks the query.
     */
    @Test
    public void testExecute_excludes_readsRowsInPrimaryKeyOrder() throws Exception
    {
        final Statement st = c.createStatement();
        st.executeUpdate("create table two_keys (a integer, b integer, primary key (b, a))");
        try
        {
            OpenQueryDriver.reset();
            final Properties dbconfig = new Properties();
            dbconfig.setProperty("escapePattern", "\"?\"");

            final ExportMojo mojo = new ExportMojo();
            populateMojoCommonConfiguration(mojo);
            mojo.dbconfig = dbconfig;
            mojo.driver = OpenQueryDriver.class.getName();
            mojo.excludes = new String[]{"NO_SUCH_TABLE"};
            exportFlat(mojo, "target/test-export-excludes-key-order.xml");

            assertThat(OpenQueryDriver.getQueries())
                .as("Export with excludes should read the rows in the order of the primary key.")
                .contains("select * from \"TWO_KEYS\" order by \"B\", \"A\"", "select * from \"ADDRESS\"");
        } finally
        {
            st.executeUpdate("drop table two_keys");
        }
    }

    /**
     * Tests that the filters do not matter to an export of listed tables.
     */
    @Test
    public void testExecute_tablesAndExcludes_ignoresExcludes() throws Exception
    {
        insertPersonData();
        c.createStatement().executeUpdate("insert into address values (1, 'Main Street')");
        final Table table = new Table();
        table.setName("ADDRESS");

        final ExportMojo mojo = new ExportMojo();
        populateMojoCommonConfiguration(mojo);
        mojo.tables = new Table[]{table};
        mojo.excludes = new String[]{"ADDRESS"};

        assertThat(exportFlat(mojo, "target/test-export-tables-excludes.xml"))
            .as("Export with tables should contain only the listed table, and ignore excludes.")
            .contains("<ADDRESS ")
            .doesNotContain("<PERSON ");
    }

    /**
     * Tests that an export without filters keeps the order of the foreign keys.
     */
    @Test
    public void testExecute_ordered_exportsReferencedTableFirst() throws Exception
    {
        insertPersonData();
        c.createStatement().executeUpdate("insert into address values (1, 'Main Street')");

        final ExportMojo mojo = new ExportMojo();
        populateMojoCommonConfiguration(mojo);
        mojo.ordered = true;

        assertThat(exportFlat(mojo, "target/test-export-ordered.xml"))
            .as("Export with ordered should write the referenced table first.")
            .containsSubsequence("<PERSON ", "<ADDRESS ");
    }

    private String exportFlat(final ExportMojo mojo, final String dest) throws Exception
    {
        final File exportFile = new File(getBasedir(), dest);
        mojo.dest = exportFile;
        mojo.format = "flat";
        mojo.execute();
        return new String(Files.readAllBytes(exportFile.toPath()), StandardCharsets.UTF_8);
    }

    /**
     * Lists only the table PERSON.
     */
    public static class PersonMetadataHandler extends DefaultMetadataHandler
    {
        @Override
        public ResultSet getTables(final DatabaseMetaData metaData, final String schemaName,
                final String[] tableType) throws SQLException
        {
            return metaData.getTables(null, schemaName, "PERSON", tableType);
        }
    }

    /**
     * Tests that the export in the format xls can count the rows of a table.
     */
    @Test
    public void testCreateDefaultTableFactory_xlsFormat_returnsCachedFactory()
    {
        final ExportMojo mojo = new ExportMojo();
        mojo.format = "xls";

        assertThat(mojo.createDefaultTableFactory())
            .as("The export goal should read with cached tables for the format xls.")
            .isInstanceOf(CachedResultSetTableFactory.class);
    }

    /**
     * Tests that the connection of an export in the format xls, in any case,
     * reads with cached tables.
     */
    @Test
    public void testCreateConnection_xlsFormat_usesCachedFactory() throws Exception
    {
        final ExportMojo mojo = new ExportMojo();
        populateMojoCommonConfiguration(mojo);
        mojo.format = "XLS";

        final IDatabaseConnection connection = mojo.createConnection();
        try
        {
            assertThat(connection.getConfig().getProperty(DatabaseConfig.PROPERTY_RESULTSET_TABLE_FACTORY))
                .as("The connection of an export in the format xls should use the default of the goal.")
                .isInstanceOf(CachedResultSetTableFactory.class);
        } finally
        {
            connection.close();
        }
    }

    /**
     * Tests that the export in another format does not keep the rows in memory.
     */
    @Test
    public void testCreateDefaultTableFactory_xmlFormat_returnsForwardOnlyFactory()
    {
        final ExportMojo mojo = new ExportMojo();
        mojo.format = "xml";

        assertThat(mojo.createDefaultTableFactory())
            .as("The export goal should read with forward-only tables for the format xml.")
            .isInstanceOf(ForwardOnlyResultSetTableFactory.class);
    }
}

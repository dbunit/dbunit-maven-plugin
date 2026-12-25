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

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.File;
import java.util.Properties;

import org.apache.maven.plugin.MojoFailureException;
import org.dbunit.ant.Query;
import org.dbunit.ant.Table;
import org.junit.jupiter.api.Test;

/**
 * Tests for {@link CompareMojo}.
 */
public class CompareMojoTest extends AbstractDbUnitMojoTest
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
     * Tests that skip=true bypasses comparison even when the DB is empty.
     */
    @Test
    public void testExecute_skipTrue_noComparisonPerformed() throws Exception
    {
        // DB is empty — comparison would fail without skip
        final CompareMojo mojo = new CompareMojo();
        populateMojoCommonConfiguration(mojo);
        mojo.src = new File(p.getProperty("xmlDataSource"));
        mojo.format = "xml";
        mojo.skip = true;
        mojo.execute();
    }

    /**
     * Tests that a comparison against an empty DB (while expecting rows) throws.
     */
    @Test
    public void testExecute_emptyDbVsNonEmptyDataset_throwsMojoFailureException()
    {
        // DB is empty after setUp — comparing against 2-row dataset must fail
        final CompareMojo mojo = new CompareMojo();
        populateMojoCommonConfiguration(mojo);
        mojo.src = new File(p.getProperty("xmlDataSource"));
        mojo.format = "xml";

        assertThatThrownBy(mojo::execute)
            .as("Comparison against empty DB should throw MojoFailureException.")
            .isInstanceOf(MojoFailureException.class);
    }

    /**
     * Tests that a value that differs fails the goal, and does not escape as
     * the AssertionError of dbUnit, which ends Maven itself.
     */
    @Test
    public void testExecute_valueDiffers_throwsMojoFailureException()
            throws Exception
    {
        insertPersonData();
        c.createStatement().executeUpdate(
                "update person set first_name = 'Other' where id = 2");

        final CompareMojo mojo = new CompareMojo();
        populateMojoCommonConfiguration(mojo);
        mojo.src = new File(p.getProperty("xmlDataSource"));
        mojo.format = "xml";

        assertThatThrownBy(mojo::execute)
            .as("The goal should report a value that differs as a goal failure.")
            .isInstanceOf(MojoFailureException.class)
            .hasMessageContaining("sample-data.xml")
            .hasMessageContaining("table=person, row=1, col=first_name")
            .hasCauseInstanceOf(AssertionError.class);
    }

    /**
     * Tests that sort=true succeeds when DB data matches dataset, and dbconfig
     * sets {@code CachedResultSetTableFactory}.
     */
    @Test
    public void testExecute_sortTrue_comparisonSucceeds() throws Exception
    {
        insertPersonData();

        final Properties dbconfig = new Properties();
        dbconfig.setProperty("resultSetTableFactory",
                "org.dbunit.database.CachedResultSetTableFactory");

        final CompareMojo mojo = new CompareMojo();
        populateMojoCommonConfiguration(mojo);
        mojo.dbconfig = dbconfig;
        mojo.src = new File(p.getProperty("xmlDataSource"));
        mojo.format = "xml";
        mojo.sort = true;
        mojo.execute();
    }

    /**
     * Tests that the tables filter restricts comparison to specified tables.
     */
    @Test
    public void testExecute_withTablesFilter_comparisonSucceeds() throws Exception
    {
        insertPersonData();

        final Table table = new Table();
        table.setName("person");

        final CompareMojo mojo = new CompareMojo();
        populateMojoCommonConfiguration(mojo);
        mojo.src = new File(p.getProperty("xmlDataSource"));
        mojo.format = "xml";
        mojo.tables = new Table[]{table};
        mojo.execute();
    }

    /**
     * Tests that a query filter selects specific rows for comparison.
     */
    @Test
    public void testExecute_withQueriesFilter_comparisonSucceeds() throws Exception
    {
        insertPersonData();

        final Query query = new Query();
        query.setName("person");
        query.setSql("SELECT * FROM person WHERE id = 1");

        final CompareMojo mojo = new CompareMojo();
        populateMojoCommonConfiguration(mojo);
        mojo.src = new File(p.getProperty("xmlDataSourcePerson1"));
        mojo.format = "xml";
        mojo.queries = new Query[]{query};
        mojo.execute();
    }

    /**
     * Tests that replacementDataSetClass substitutes tokens in the expected
     * dataset so a [NULL] token matches an actual NULL in the database.
     */
    @Test
    public void testExecute_replacementDataSetClass_nullInDbMatchesToken()
            throws Exception
    {
        c.createStatement().executeUpdate(
                "insert into person (id, first_name, last_name) values (1, 'Brian', null)");

        final CompareMojo mojo = new CompareMojo();
        populateMojoCommonConfiguration(mojo);
        mojo.src = new File(p.getProperty("xmlDataSourceWithNullToken"));
        mojo.format = "xml";
        mojo.replacementDataSetClass = NullReplacementDataSet.class.getName();
        mojo.execute();
    }

    /**
     * Tests that replacementDataSetClass works correctly when tables filter is
     * applied.
     */
    @Test
    public void testExecute_replacementDataSetClassWithTablesFilter_nullInDbMatchesToken()
            throws Exception
    {
        c.createStatement().executeUpdate(
                "insert into person (id, first_name, last_name) values (1, 'Brian', null)");

        final Table table = new Table();
        table.setName("person");

        final CompareMojo mojo = new CompareMojo();
        populateMojoCommonConfiguration(mojo);
        mojo.src = new File(p.getProperty("xmlDataSourceWithNullToken"));
        mojo.format = "xml";
        mojo.tables = new Table[]{table};
        mojo.replacementDataSetClass = NullReplacementDataSet.class.getName();
        mojo.execute();
    }

    /**
     * Tests that replacementDataSetClass works correctly when queries filter
     * is applied.
     */
    @Test
    public void testExecute_replacementDataSetClassWithQueriesFilter_nullInDbMatchesToken()
            throws Exception
    {
        c.createStatement().executeUpdate(
                "insert into person (id, first_name, last_name) values (1, 'Brian', null)");

        final Query query = new Query();
        query.setName("person");
        query.setSql("SELECT * FROM person WHERE id = 1");

        final CompareMojo mojo = new CompareMojo();
        populateMojoCommonConfiguration(mojo);
        mojo.src = new File(p.getProperty("xmlDataSourceWithNullToken"));
        mojo.format = "xml";
        mojo.queries = new Query[]{query};
        mojo.replacementDataSetClass = NullReplacementDataSet.class.getName();
        mojo.execute();
    }

    /**
     * Tests comparison using the flat XML dataset format.
     */
    @Test
    public void testExecute_flatFormat_comparisonSucceeds() throws Exception
    {
        insertPersonData();

        final CompareMojo mojo = new CompareMojo();
        populateMojoCommonConfiguration(mojo);
        mojo.src = new File(p.getProperty("xmlDataSourceFlat"));
        mojo.format = "flat";
        mojo.execute();
    }

    /**
     * Tests that sort=true works with a tables filter when
     * replacementDataSetClass is set.
     */
    @Test
    public void testExecute_sortTrueWithTablesAndReplacementDataSetClass_comparisonSucceeds()
            throws Exception
    {
        insertPersonData();

        final Table table = new Table();
        table.setName("person");

        final CompareMojo mojo = newSortingReplacementMojo();
        mojo.tables = new Table[]{table};

        assertThatCode(mojo::execute)
            .as("The goal should sort a filtered table when a replacement class is set.")
            .doesNotThrowAnyException();
    }

    /**
     * Tests that sort=true works with a query whose rows have another order
     * than the dataset when replacementDataSetClass is set.
     */
    @Test
    public void testExecute_sortTrueWithQueriesAndReplacementDataSetClass_comparisonSucceeds()
            throws Exception
    {
        insertPersonData();

        final Query query = new Query();
        query.setName("person");
        query.setSql("SELECT * FROM person ORDER BY id DESC");

        final CompareMojo mojo = newSortingReplacementMojo();
        mojo.queries = new Query[]{query};

        assertThatCode(mojo::execute)
            .as("The goal should sort the rows of a query when a replacement class is set.")
            .doesNotThrowAnyException();
    }

    /**
     * Tests that a filtered table with more rows than the dataset fails the
     * goal when replacementDataSetClass is set.
     */
    @Test
    public void testExecute_moreRowsInFilteredTableAndReplacementDataSetClass_throwsMojoFailureException()
            throws Exception
    {
        insertPersonData();

        final Table table = new Table();
        table.setName("person");

        final CompareMojo mojo = newSortingReplacementMojo();
        mojo.sort = false;
        mojo.src = new File(p.getProperty("xmlDataSourcePerson1"));
        mojo.tables = new Table[]{table};

        assertThatThrownBy(mojo::execute)
            .as("The goal should notice a row that only the filtered table has.")
            .isInstanceOf(MojoFailureException.class)
            .hasMessageContaining("row count (table=person)");
    }

    private CompareMojo newSortingReplacementMojo()
    {
        final Properties dbconfig = new Properties();
        dbconfig.setProperty("resultSetTableFactory",
                "org.dbunit.database.CachedResultSetTableFactory");

        final CompareMojo mojo = new CompareMojo();
        populateMojoCommonConfiguration(mojo);
        mojo.dbconfig = dbconfig;
        mojo.src = new File(p.getProperty("xmlDataSource"));
        mojo.format = "xml";
        mojo.sort = true;
        mojo.replacementDataSetClass = NullReplacementDataSet.class.getName();
        return mojo;
    }

    /**
     * Tests that rows that only the database has fail the goal without a table
     * factory in dbconfig.
     */
    @Test
    public void testExecute_moreRowsInDatabaseThanInDataset_throwsMojoFailureException()
            throws Exception
    {
        insertPersonData();

        final CompareMojo mojo = new CompareMojo();
        populateMojoCommonConfiguration(mojo);
        mojo.src = new File(p.getProperty("xmlDataSourcePerson1"));
        mojo.format = "xml";

        assertThatThrownBy(mojo::execute)
            .as("The goal should notice a row that only the database has.")
            .isInstanceOf(MojoFailureException.class)
            .hasMessageContaining("row count (table=person)");
    }

    /**
     * Tests that sort=true works without a table factory in dbconfig.
     */
    @Test
    public void testExecute_sortTrueWithoutTableFactory_comparisonSucceeds()
            throws Exception
    {
        insertPersonData();

        final CompareMojo mojo = new CompareMojo();
        populateMojoCommonConfiguration(mojo);
        mojo.src = new File(p.getProperty("xmlDataSource"));
        mojo.format = "xml";
        mojo.sort = true;

        assertThatCode(mojo::execute)
            .as("The goal should sort without a table factory in dbconfig.")
            .doesNotThrowAnyException();
    }

    /**
     * Tests that the goal refuses a table factory that cannot count rows, as it
     * would not notice rows that only the database has.
     */
    @Test
    public void testExecute_forwardOnlyTableFactory_throwsMojoFailureException()
            throws Exception
    {
        insertPersonData();

        final Properties dbconfig = new Properties();
        dbconfig.setProperty("resultSetTableFactory",
                "org.dbunit.database.ForwardOnlyResultSetTableFactory");
        final CompareMojo mojo = new CompareMojo();
        populateMojoCommonConfiguration(mojo);
        mojo.dbconfig = dbconfig;
        mojo.src = new File(p.getProperty("xmlDataSourcePerson1"));
        mojo.format = "xml";

        assertThatThrownBy(mojo::execute)
            .as("The goal should refuse a table factory that cannot count rows.")
            .isInstanceOf(MojoFailureException.class)
            .hasMessageContaining("cannot count rows");
    }
}

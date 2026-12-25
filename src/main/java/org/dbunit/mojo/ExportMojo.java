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

import java.io.File;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.SortedMap;
import java.util.TreeMap;

import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.plugin.MojoFailureException;
import org.apache.maven.plugins.annotations.Mojo;
import org.apache.maven.plugins.annotations.Parameter;
import org.apache.maven.plugins.annotations.ResolutionScope;
import org.dbunit.ant.Export;
import org.dbunit.ant.Query;
import org.dbunit.ant.Table;
import org.dbunit.database.CachedResultSetTableFactory;
import org.dbunit.database.DatabaseConfig;
import org.dbunit.database.DatabaseDataSet;
import org.dbunit.database.DatabaseSequenceFilter;
import org.dbunit.database.IDatabaseConnection;
import org.dbunit.database.IMetadataHandler;
import org.dbunit.database.IResultSetTableFactory;
import org.dbunit.database.QueryDataSet;
import org.dbunit.dataset.DataSetException;
import org.dbunit.dataset.DefaultDataSet;
import org.dbunit.dataset.DefaultTable;
import org.dbunit.dataset.IDataSet;
import org.dbunit.dataset.filter.ITableFilterSimple;
import org.dbunit.util.QualifiedTableName;

/**
 * Execute DbUnit Export operation.
 *
 * @author <a href="mailto:dantran@gmail.com">Dan Tran</a>
 * @author <a href="mailto:topping@codehaus.org">Brian Topping</a>
 * @author <a href="mailto:david@codehaus.org">David J. M. Karlsen</a>
 * @version $Id$
 * @since 1.0
 */
@Mojo(name = "export", requiresDependencyResolution = ResolutionScope.COMPILE)
public class ExportMojo extends AbstractDbUnitMojo
{
    /**
     * Location of exported DataSet file.
     *
     * @since 1.0
     */
    @Parameter(property = "dbunit.dest", defaultValue = "${project.build.directory}/dbunit/export.xml")
    protected File dest;

    /**
     * DataSet file format.
     *
     * @since 1.0
     */
    @Parameter(property = "dbunit.format", defaultValue = "xml")
    protected String format;

    /**
     * doctype.
     *
     * @since 1.0
     */
    @Parameter(property = "dbunit.doctype")
    protected String doctype;

    /**
     * List of DbUnit's Table. See DbUnit's JavaDoc for details.
     *
     * @since 1.0
     */
    @Parameter
    protected Table[] tables;

    /**
     * List of DbUnit's Query. See DbUnit's JavaDoc for details.
     *
     * @since 1.0
     */
    @Parameter
    protected Query[] queries;

    /**
     * Set to true to order exported data according to integrity constraints
     * defined in DB.
     *
     * @since 1.0
     */
    @Parameter(property = "dbunit.ordered")
    protected boolean ordered;

    /**
     * Encoding of exported data.
     *
     * @since 1.0
     */
    @Parameter(property = "dbunit.encoding", defaultValue = "${project.build.sourceEncoding}")
    protected String encoding;

    /**
     * List of table name regex patterns to exclude from the export. Patterns
     * are matched against the table name as returned by JDBC metadata (case
     * depends on the database, e.g. uppercase on HSQLDB). Use {@code (?i)}
     * prefix for case-insensitive matching. Only applied when no explicit
     * {@code tables} or {@code queries} are configured. The goal fails when no
     * table is left to export.
     *
     * @since 1.2.2
     */
    @Parameter(property = "dbunit.excludes")
    protected String[] excludes;

    /**
     * When {@code true}, tables with no rows are excluded from the export.
     * Only applied when no explicit {@code tables} or {@code queries} are
     * configured. The goal fails when no table is left to export.
     *
     * @since 1.2.2
     */
    @Parameter(property = "dbunit.excludeEmptyTables", defaultValue = "false")
    protected boolean excludeEmptyTables;

    @Override
    public void execute() throws MojoExecutionException, MojoFailureException
    {
        if (skip)
        {
            this.getLog().info("Skip export execution");
            return;
        }

        super.execute();

        try
        {
            // dbunit require dest directory is ready
            dest.getParentFile().mkdirs();

            final IDatabaseConnection connection = createConnection();
            try
            {
                final boolean hasExplicitFilter =
                        (tables != null && tables.length > 0) || (queries != null && queries.length > 0);
                final boolean hasExcludes = excludes != null && excludes.length > 0;

                final Export export;
                if (!hasExplicitFilter && (hasExcludes || excludeEmptyTables))
                {
                    export = new DataSetExport(createFilteredDataSet(connection));
                }
                else
                {
                    export = new Export();
                    export.setOrdered(ordered);
                    for (int i = 0; queries != null && i < queries.length; ++i)
                    {
                        export.addQuery((Query) queries[i]);
                    }
                    for (int i = 0; tables != null && i < tables.length; ++i)
                    {
                        export.addTable((Table) tables[i]);
                    }
                }

                export.setDest(dest);
                export.setDoctype(doctype);
                export.setFormat(format);
                if(encoding != null) {
                    export.setEncoding(encoding);
                }

                export.execute(connection);
            } finally
            {
                connection.close();
            }
        } catch (final MojoFailureException e)
        {
            throw e;
        } catch (final Exception e)
        {
            throw new MojoExecutionException("Error executing export", e);
        }
    }

    /**
     * Creates the factory of cached tables for the format xls, as its writer
     * counts the rows of each table, which a forward-only table cannot do.
     *
     * @return The factory of cached tables for the format xls, and else that
     *         of the other goals.
     */
    @Override
    IResultSetTableFactory createDefaultTableFactory()
    {
        return "xls".equalsIgnoreCase(format)
                ? new CachedResultSetTableFactory()
                : super.createDefaultTableFactory();
    }

    /**
     * Creates a dataset of the tables that {@link #excludes} and
     * {@link #excludeEmptyTables} leave, which reads one table at a time.
     *
     * @param connection The connection to read from.
     * @return The dataset, in the order of the foreign keys with
     *         {@link #ordered}.
     */
    private IDataSet createFilteredDataSet(final IDatabaseConnection connection)
            throws SQLException, DataSetException, MojoFailureException
    {
        final boolean caseSensitive = connection.getConfig()
                .getFeature(DatabaseConfig.FEATURE_CASE_SENSITIVE_TABLE_NAMES);
        final ITableFilterSimple filter = tableName -> !isExcluded(tableName);
        // The same dataset lists the tables of an export without filters
        final IDataSet databaseDataSet = new DatabaseDataSet(connection, caseSensitive, filter);
        final List<String> filteredNames = new ArrayList<>();
        for (final String tableName : databaseDataSet.getTableNames())
        {
            if (excludeEmptyTables && connection.getRowCount(tableName) == 0)
            {
                continue;
            }
            filteredNames.add(tableName);
        }
        if (filteredNames.isEmpty())
        {
            final String place = schema == null
                    ? "the database"
                    : "the schema " + schema;
            throw new MojoFailureException("The plugin will not export: "
                    + place + " has no table, or the parameters excludes and"
                    + " excludeEmptyTables leave none.");
        }

        String[] tableNames = filteredNames.toArray(new String[0]);
        if (ordered)
        {
            // Sorts only these tables, as a cycle among the others does not matter
            // The database dataset would change the case of a quoted name
            final DefaultDataSet namedTables = new DefaultDataSet(caseSensitive);
            for (final String tableName : tableNames)
            {
                namedTables.addTable(new DefaultTable(tableName));
            }
            tableNames = new DatabaseSequenceFilter(connection, tableNames)
                    .getTableNames(namedTables);
        }
        final QueryDataSet dataSet = new QueryDataSet(connection);
        for (final String tableName : tableNames)
        {
            dataSet.addTable(tableName, createQuery(connection, tableName));
        }
        return dataSet;
    }

    /**
     * Creates the query of a table, which reads the rows in the order of the
     * primary key, as an export without filters does.
     */
    private static String createQuery(final IDatabaseConnection connection, final String tableName)
            throws SQLException
    {
        final String escapePattern = (String) connection.getConfig()
                .getProperty(DatabaseConfig.PROPERTY_ESCAPE_PATTERN);
        final QualifiedTableName table = new QualifiedTableName(tableName, connection.getSchema(), escapePattern);
        final StringBuilder query = new StringBuilder("select * from ");
        query.append(table.getQualifiedName());
        String separator = " order by ";
        for (final String column : getPrimaryKey(connection, table))
        {
            query.append(separator);
            query.append(new QualifiedTableName(column, null, escapePattern).getQualifiedName());
            separator = ", ";
        }
        return query.toString();
    }

    private static Collection<String> getPrimaryKey(final IDatabaseConnection connection,
            final QualifiedTableName table) throws SQLException
    {
        final IMetadataHandler metadataHandler = (IMetadataHandler) connection.getConfig()
                .getProperty(DatabaseConfig.PROPERTY_METADATA_HANDLER);
        // JDBC lists the columns by name, and gives their place in the key
        final SortedMap<Integer, String> columns = new TreeMap<>();
        try (ResultSet keys = metadataHandler.getPrimaryKeys(
                connection.getConnection().getMetaData(), table.getSchema(), table.getTable()))
        {
            while (keys.next())
            {
                columns.put(keys.getInt("KEY_SEQ"), keys.getString("COLUMN_NAME"));
            }
        }
        return columns.values();
    }

    private boolean isExcluded(final String tableName)
    {
        if (excludes == null)
        {
            return false;
        }
        for (final String pattern : excludes)
        {
            if (tableName.matches(pattern))
            {
                return true;
            }
        }
        return false;
    }

    /**
     * Exports a dataset of the goal. The task itself would open every table
     * before it writes the first one.
     */
    private static class DataSetExport extends Export
    {
        private final IDataSet dataSet;

        DataSetExport(final IDataSet dataSet)
        {
            this.dataSet = dataSet;
        }

        @Override
        protected IDataSet getExportDataSet(final IDatabaseConnection connection)
        {
            return dataSet;
        }
    }
}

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

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.Driver;
import java.sql.DriverManager;
import java.sql.DriverPropertyInfo;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.logging.Logger;

/**
 * Passes each call to the driver of the URL, counts the result sets of queries
 * that are open at the same time, and keeps the SQL of the queries.
 */
public class OpenQueryDriver implements Driver
{
    private static int open;
    private static int mostOpen;
    private static final List<String> QUERIES = new ArrayList<>();

    static void reset()
    {
        open = 0;
        mostOpen = 0;
        QUERIES.clear();
    }

    static int getMostOpen()
    {
        return mostOpen;
    }

    static List<String> getQueries()
    {
        return new ArrayList<>(QUERIES);
    }

    @Override
    public Connection connect(final String url, final Properties info) throws SQLException
    {
        return wrap(Connection.class, DriverManager.getConnection(url, info));
    }

    private static <T> T wrap(final Class<T> type, final Object target)
    {
        final Object proxy = Proxy.newProxyInstance(OpenQueryDriver.class.getClassLoader(), new Class<?>[]{type},
                (self, method, args) -> {
                    final Object result;
                    try
                    {
                        result = method.invoke(target, args);
                    } catch (final InvocationTargetException e)
                    {
                        throw e.getCause();
                    }
                    if (type == ResultSet.class && "close".equals(method.getName()))
                    {
                        open--;
                    }
                    if ("executeQuery".equals(method.getName()) && args != null)
                    {
                        QUERIES.add((String) args[0]);
                    }
                    if (result instanceof ResultSet)
                    {
                        open++;
                        mostOpen = Math.max(mostOpen, open);
                    }
                    final Class<?> returnType = method.getReturnType();
                    final boolean isJdbcResult = result != null
                            && (Statement.class.isAssignableFrom(returnType) || returnType == ResultSet.class);
                    return isJdbcResult ? wrap(returnType, result) : result;
                });
        return type.cast(proxy);
    }

    @Override
    public boolean acceptsURL(final String url)
    {
        return true;
    }

    @Override
    public DriverPropertyInfo[] getPropertyInfo(final String url, final Properties info)
    {
        return new DriverPropertyInfo[0];
    }

    @Override
    public int getMajorVersion()
    {
        return 1;
    }

    @Override
    public int getMinorVersion()
    {
        return 0;
    }

    @Override
    public boolean jdbcCompliant()
    {
        return false;
    }

    @Override
    public Logger getParentLogger()
    {
        return null;
    }
}

package com.elearning.tenant;

import java.sql.Connection;
import java.sql.SQLException;

import javax.sql.DataSource;

import org.springframework.jdbc.datasource.DelegatingDataSource;

/**
 * One connection pool for every school: each connection handed out is pointed at the current tenant's database
 * (MySQL "USE"), so all JPA, JDBC and native queries run against the right school without code changes.
 */
public class TenantDataSource extends DelegatingDataSource {

    public TenantDataSource(DataSource target) {
        super(target);
    }

    @Override
    public Connection getConnection() throws SQLException {
        return route(super.getConnection());
    }

    @Override
    public Connection getConnection(String username, String password) throws SQLException {
        return route(super.getConnection(username, password));
    }

    private static Connection route(Connection c) throws SQLException {
        Tenant t = TenantContext.current();
        if (t == null || t.dbName() == null) return c;
        try {
            if (!t.dbName().equals(c.getCatalog())) c.setCatalog(t.dbName());
        } catch (SQLException e) {
            c.close();
            throw e;
        }
        return c;
    }
}

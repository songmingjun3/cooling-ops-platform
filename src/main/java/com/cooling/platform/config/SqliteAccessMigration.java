package com.cooling.platform.config;

import org.springframework.beans.factory.InitializingBean;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Transactional SQLite upgrades run before the account bootstrap and before requests are served. */
@Component("sqliteAccessMigration")
public class SqliteAccessMigration implements InitializingBean {

    private final JdbcTemplate jdbc;
    private final TransactionTemplate transaction;

    public SqliteAccessMigration(JdbcTemplate jdbc, PlatformTransactionManager manager) {
        this.jdbc = jdbc;
        this.transaction = new TransactionTemplate(manager);
    }

    @Override
    public void afterPropertiesSet() {
        transaction.executeWithoutResult(status -> migrate());
    }

    private void migrate() {
        boolean fresh = !hasTable("device");
        jdbc.execute("CREATE TABLE IF NOT EXISTS app_schema_version (version INTEGER PRIMARY KEY)");
        if (!installed(1)) {
            apply("db/auth-schema.sql");
            apply("db/schema.sql");
            if (!hasColumn("device", "created_by_user_id")) {
                jdbc.execute("ALTER TABLE device ADD COLUMN created_by_user_id INTEGER REFERENCES app_user(id)");
            }
            if (!hasColumn("alarm", "device_creator_user_id")) {
                jdbc.execute("ALTER TABLE alarm ADD COLUMN device_creator_user_id INTEGER REFERENCES app_user(id)");
            }
            if (fresh) {
                apply("db/data.sql");
            }
            jdbc.execute("CREATE TABLE issued_device_id (device_id TEXT PRIMARY KEY NOT NULL)");
            jdbc.update("INSERT INTO issued_device_id (device_id) "
                    + "SELECT device_id FROM device UNION SELECT device_id FROM alarm "
                    + "UNION SELECT device_id FROM run_log UNION SELECT device_id FROM sensor_data");
            // Keep allocated identifiers even when their devices and eventual run history are deleted.
            jdbc.execute("CREATE TRIGGER remember_issued_device_id AFTER INSERT ON device "
                    + "BEGIN INSERT INTO issued_device_id (device_id) VALUES (NEW.device_id); END");
            // Original creation and ownership at the time of an alarm do not change.
            immutableOwner("device", "created_by_user_id");
            immutableOwner("alarm", "device_creator_user_id");
            jdbc.update("INSERT INTO app_schema_version (version) VALUES (1)");
        }
    }

    private void immutableOwner(String table, String column) {
        jdbc.execute("CREATE TRIGGER keep_" + table + "_owner BEFORE UPDATE OF " + column + " ON " + table
                + " WHEN OLD." + column + " IS NOT NEW." + column
                + " BEGIN SELECT RAISE(ABORT, 'Resource ownership cannot change'); END");
    }

    private boolean installed(int version) {
        return Integer.valueOf(1).equals(jdbc.queryForObject(
                "SELECT COUNT(*) FROM app_schema_version WHERE version = ?", Integer.class, version));
    }

    private boolean hasTable(String table) {
        return Integer.valueOf(1).equals(jdbc.queryForObject(
                "SELECT COUNT(*) FROM sqlite_master WHERE type = 'table' AND name = ?", Integer.class, table));
    }

    private boolean hasColumn(String table, String column) {
        return Integer.valueOf(1).equals(jdbc.queryForObject(
                "SELECT COUNT(*) FROM pragma_table_info(?) WHERE name = ?", Integer.class, table, column));
    }

    private void apply(String resource) {
        ResourceDatabasePopulator populator = new ResourceDatabasePopulator(new ClassPathResource(resource));
        populator.setSqlScriptEncoding("UTF-8");
        jdbc.execute((ConnectionCallback<Void>) connection -> {
            populator.populate(connection);
            return null;
        });
    }
}

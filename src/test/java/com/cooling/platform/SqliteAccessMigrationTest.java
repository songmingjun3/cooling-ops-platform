package com.cooling.platform;

import com.cooling.platform.config.SqliteAccessMigration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.sqlite.SQLiteConfig;
import org.sqlite.SQLiteDataSource;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class SqliteAccessMigrationTest {

    @TempDir
    Path temp;

    @Test
    void migrateLegacyDataWithoutClaimingOrReseedingIt() {
        SQLiteDataSource source = dataSource("legacy.db");
        JdbcTemplate jdbc = new JdbcTemplate(source);
        jdbc.execute("CREATE TABLE device (device_id TEXT PRIMARY KEY, device_type TEXT NOT NULL, device_name TEXT NOT NULL, "
                + "manufacturer TEXT, model TEXT, install_date TEXT, status TEXT NOT NULL DEFAULT 'STOPPED', zone TEXT, params TEXT, "
                + "create_time TEXT, update_time TEXT)");
        jdbc.execute("CREATE TABLE alarm (id INTEGER PRIMARY KEY, device_id TEXT NOT NULL, status TEXT NOT NULL, trigger_time TEXT NOT NULL)");
        jdbc.update("INSERT INTO device (device_id, device_type, device_name) VALUES ('CH-001', 'CHILLER', 'Legacy chiller')");
        jdbc.update("INSERT INTO alarm (id, device_id, status, trigger_time) VALUES (1, 'PM-025', 'UNHANDLED', '2026-01-01 00:00:00')");
        SqliteAccessMigration upgrade = new SqliteAccessMigration(jdbc, new DataSourceTransactionManager(source));
        upgrade.afterPropertiesSet();

        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM device", Integer.class));
        assertEquals("Legacy chiller", jdbc.queryForObject("SELECT device_name FROM device WHERE device_id='CH-001'", String.class));
        assertNull(jdbc.queryForObject("SELECT created_by_user_id FROM device WHERE device_id='CH-001'", Long.class));
        assertNull(jdbc.queryForObject("SELECT device_creator_user_id FROM alarm WHERE id=1", Long.class));
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM issued_device_id WHERE device_id='PM-025'", Integer.class));
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM app_user", Integer.class));
        jdbc.update("DELETE FROM device WHERE device_id='CH-001'");
        upgrade.afterPropertiesSet();
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM device", Integer.class));
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM alarm", Integer.class));
        assertThrows(DataAccessException.class, () -> jdbc.update(
                "INSERT INTO device (device_id, device_type, device_name) VALUES ('CH-001', 'CHILLER', 'Should not be reused')"));
    }

    @Test
    void freshDbSeedsOnlyOnceAndProtectsRecordedOwnership() {
        SQLiteDataSource source = dataSource("fresh.db");
        JdbcTemplate jdbc = new JdbcTemplate(source);
        SqliteAccessMigration migration = new SqliteAccessMigration(jdbc, new DataSourceTransactionManager(source));
        migration.afterPropertiesSet();
        assertEquals(12, jdbc.queryForObject("SELECT COUNT(*) FROM device", Integer.class));
        assertEquals(7, jdbc.queryForObject("SELECT COUNT(*) FROM alarm_threshold", Integer.class));
        jdbc.update("DELETE FROM device WHERE device_id='CH-001'");
        jdbc.update("DELETE FROM alarm_threshold WHERE id=(SELECT MIN(id) FROM alarm_threshold)");
        migration.afterPropertiesSet();
        assertEquals(11, jdbc.queryForObject("SELECT COUNT(*) FROM device", Integer.class));
        assertEquals(6, jdbc.queryForObject("SELECT COUNT(*) FROM alarm_threshold", Integer.class));
        jdbc.update("INSERT INTO app_user (id, username, display_name, password_hash, role) VALUES (1, 'test', 'test', 'not-a-login', 'OPERATOR')");
        assertThrows(DataAccessException.class, () -> jdbc.update(
                "UPDATE device SET created_by_user_id=1 WHERE device_id='CH-002'"));
    }

    private SQLiteDataSource dataSource(String name) {
        SQLiteConfig config = new SQLiteConfig();
        config.enforceForeignKeys(true);
        SQLiteDataSource source = new SQLiteDataSource(config);
        source.setUrl("jdbc:sqlite:" + temp.resolve(name).toAbsolutePath());
        return source;
    }
}

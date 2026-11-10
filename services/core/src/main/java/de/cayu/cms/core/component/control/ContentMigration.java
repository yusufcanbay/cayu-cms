package de.cayu.cms.core.component.control;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import org.flywaydb.core.api.callback.Callback;
import org.flywaydb.core.api.callback.Context;
import org.flywaydb.core.api.callback.Event;
import org.flywaydb.core.api.configuration.FluentConfiguration;
import io.quarkus.flyway.FlywayConfigurationCustomizer;
import io.quarkus.logging.Log;

import de.cayu.cms.core.address.control.AddressBook;

/**
 * Brings the stored blocks up to {@link ContentSteps#VERSION} right after Flyway, before CaYu serves anything: the
 * version in {@code content_format} says which steps are missing. All columns, what the steps move to the website (its
 * addresses) and the new version in one transaction — a step that fails leaves everything as it was and stops the start.
 * Then it warns about blocks of a type no component has (they are left out of the website). The SQL stays here, not in a
 * repository: Flyway runs before Hibernate, on its own JDBC connection.
 */
@ApplicationScoped
public class ContentMigration implements FlywayConfigurationCustomizer {

    /**
     * The pages in the order the footer took its contact from before there were addresses: the home page first — so what the footer showed becomes
     * the main address (the first one).
     */
    private static final String HOME_FIRST = " ORDER BY (id::text = (SELECT value ->> 'pageId' FROM site_setting WHERE key = 'homePage')) IS TRUE DESC,"
            + " date_created";
    /** Where blocks ({@code {"blocks": [...]}}) are stored — what is online first. */
    private static final List<Column> COLUMNS = List.of(new Column("page", "published_content", HOME_FIRST), new Column("page", "content", HOME_FIRST),
            new Column("page_revision", "content", ""), new Column("page_template", "content", ""));
    /** The setting "addresses" (AddressService.KEY — Flyway runs before the services). */
    private static final String READ_ADDRESSES = "SELECT value::text FROM site_setting WHERE key = 'addresses'";
    private static final String WRITE_ADDRESSES = """
            INSERT INTO site_setting (key, value, date_created, date_modified) VALUES ('addresses', ?::jsonb, now(), now())
            ON CONFLICT (key) DO UPDATE SET value = EXCLUDED.value, date_modified = now(), version = site_setting.version + 1""";
    private static final String READ_VERSION = "SELECT version FROM content_format WHERE id = 1";
    private static final String WRITE_VERSION = "UPDATE content_format SET version = ? WHERE id = 1";
    /** Each block type of the pages (draft and published) with the number of pages it is in. */
    private static final String TYPES = """
            SELECT coalesce(block ->> 'type', ''), count(DISTINCT page.id) FROM page,
                   jsonb_array_elements(coalesce(content -> 'blocks', '[]') || coalesce(published_content -> 'blocks', '[]')) AS block
            GROUP BY 1""";

    @Inject
    ObjectMapper objectMapper;

    @Inject
    ComponentRegistry componentRegistry;

    /** A column with blocks, its rows in {@code order}. */
    record Column(String table, String column, String order) {

        String select() {
            return "SELECT id, " + this.column + "::text FROM " + this.table + " WHERE " + this.column + " IS NOT NULL" + this.order + " FOR UPDATE";
        }

        String update() {
            return "UPDATE " + this.table + " SET " + this.column + " = ?::jsonb WHERE id = ?";
        }
    }

    @Override
    public void customize(final FluentConfiguration configuration) {
        configuration.callbacks(new AfterMigrate());
    }

    /** Applies the missing steps; the number of changed rows. A database of a newer CaYu stops the start. */
    int migrate(final Connection connection, final List<ContentStep> steps) throws SQLException {
        final int stored = this.storedVersion(connection);
        ContentSteps.check(stored, steps);
        final int now = steps.size() + 1;
        if (stored == now) {
            Log.debugf("content is of version %d, nothing to change", now);
            return 0;
        }
        final boolean autoCommit = connection.getAutoCommit();
        connection.setAutoCommit(false);
        try {
            final ArrayNode addresses = this.addresses(connection);
            final int before = addresses.size();
            final AddressBook book = new AddressBook(addresses, () -> UUID.randomUUID().toString());
            int changed = 0;
            for (final Column column : COLUMNS) {
                changed += this.migrate(connection, column, stored, steps, book);
            }
            if (addresses.size() != before) {
                try (PreparedStatement update = connection.prepareStatement(WRITE_ADDRESSES)) {
                    update.setString(1, AddressBook.stored(addresses).toString());
                    update.executeUpdate();
                }
                Log.infof("%d addresses of the website taken from its blocks", addresses.size() - before);
            }
            try (PreparedStatement update = connection.prepareStatement(WRITE_VERSION)) {
                update.setInt(1, now);
                update.executeUpdate();
            }
            connection.commit();
            Log.infof("content brought from version %d to %d: %d rows changed", stored, now, changed);
            return changed;
        } catch (final SQLException | RuntimeException exception) {
            connection.rollback();
            throw exception;
        } finally {
            connection.setAutoCommit(autoCommit);
        }
    }

    /** Block types of the pages that no component has, with the number of pages they are in. */
    Map<String, Long> unknownTypes(final Connection connection) throws SQLException {
        final Map<String, Long> unknown = new TreeMap<>();
        try (Statement statement = connection.createStatement(); ResultSet rows = statement.executeQuery(TYPES)) {
            while (rows.next()) {
                final String type = rows.getString(1);
                if (this.componentRegistry.find(type).isEmpty()) {
                    unknown.put(type, rows.getLong(2));
                }
            }
        }
        return unknown;
    }

    private int storedVersion(final Connection connection) throws SQLException {
        try (Statement statement = connection.createStatement(); ResultSet row = statement.executeQuery(READ_VERSION)) {
            if (!row.next()) {
                throw new IllegalStateException("content_format has no row");
            }
            return row.getInt(1);
        }
    }

    /** The addresses the website has so far (none before there were addresses). */
    private ArrayNode addresses(final Connection connection) throws SQLException {
        try (Statement statement = connection.createStatement(); ResultSet row = statement.executeQuery(READ_ADDRESSES)) {
            if (!row.next()) {
                return this.objectMapper.createArrayNode();
            }
            final JsonNode stored = this.read(row.getString(1), new Column("site_setting", "value", ""), "addresses");
            return AddressBook.listOf(stored);
        }
    }

    private int migrate(final Connection connection, final Column column, final int version, final List<ContentStep> steps, final ContentContext context)
            throws SQLException {
        int changed = 0;
        try (PreparedStatement select = connection.prepareStatement(column.select());
             ResultSet rows = select.executeQuery();
             PreparedStatement update = connection.prepareStatement(column.update())) {
            while (rows.next()) {
                final Object id = rows.getObject(1);
                final JsonNode content = this.read(rows.getString(2), column, id);
                final ObjectNode upgraded = ContentSteps.upgrade(content, version, steps, context);
                if (!upgraded.equals(content)) {
                    update.setString(1, upgraded.toString());
                    update.setObject(2, id);
                    update.addBatch();
                    changed++;
                }
            }
            update.executeBatch();
        }
        Log.debugf("%s.%s: %d rows changed", column.table(), column.column(), changed);
        return changed;
    }

    private JsonNode read(final String json, final Column column, final Object id) {
        try {
            return this.objectMapper.readTree(json);
        } catch (final JsonProcessingException exception) {
            throw new IllegalStateException(column.table() + "." + column.column() + " of " + id + " is no JSON", exception);
        }
    }

    private void warnAboutUnknownTypes(final Connection connection) throws SQLException {
        final Map<String, Long> unknown = this.unknownTypes(connection);
        unknown.forEach((type, pages) -> Log.warnf("%d pages have blocks of the unknown type '%s' — the website leaves them out; a step missing in ContentSteps?",
                pages, type));
    }

    /** Runs once after every migration of Flyway (also when there was nothing to migrate). */
    private final class AfterMigrate implements Callback {

        @Override
        public boolean supports(final Event event, final Context context) {
            return event == Event.AFTER_MIGRATE;
        }

        @Override
        public boolean canHandleInTransaction(final Event event, final Context context) {
            // migrate() opens and commits its own transaction
            return false;
        }

        @Override
        public void handle(final Event event, final Context context) {
            final Connection connection = context.getConnection();
            try {
                ContentMigration.this.migrate(connection, ContentSteps.STEPS);
                ContentMigration.this.warnAboutUnknownTypes(connection);
            } catch (final SQLException exception) {
                throw new IllegalStateException("content could not be brought up to version " + ContentSteps.VERSION, exception);
            }
        }

        @Override
        public String getCallbackName() {
            return "content-steps";
        }
    }
}

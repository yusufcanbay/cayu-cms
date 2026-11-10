package de.cayu.cms.core.component.control;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.UUID;

import jakarta.inject.Inject;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import io.agroal.api.AgroalDataSource;
import io.quarkus.test.junit.QuarkusTest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The steps on the stored content — with types no component has, so the pages of the other tests stay as they are.
 */
@QuarkusTest
class ContentMigrationTest {

    private static final String OLD = "probe-old";
    private static final String NEW = "probe-new";
    private static final String CONTENT = "{\"blocks\": [{\"type\": \"" + OLD + "\", \"id\": \"b1\", \"data\": {\"title\": \"Hallo\"}}]}";
    private static final String VERSION = "UPDATE content_format SET version = ?";

    @Inject
    AgroalDataSource dataSource;

    @Inject
    ContentMigration contentMigration;

    private final UUID page = UUID.randomUUID();
    private final UUID template = UUID.randomUUID();

    @AfterEach
    void removeTheProbes() throws SQLException {
        try (Connection connection = this.dataSource.getConnection()) {
            this.execute(connection, "DELETE FROM page WHERE id = ?", this.page);
            this.execute(connection, "DELETE FROM page_template WHERE id = ?", this.template);
            this.execute(connection, VERSION, ContentSteps.VERSION);
        }
    }

    @Test
    void startsAtTheVersionOfNow() throws SQLException {
        try (Connection connection = this.dataSource.getConnection()) {
            assertThat(this.contentMigration.migrate(connection, ContentSteps.STEPS)).isZero();
            assertThat(this.query(connection, "SELECT version::text FROM content_format")).isEqualTo(String.valueOf(ContentSteps.VERSION));
        }
    }

    @Test
    void missingStepsChangeEveryColumnAndRaiseTheVersion() throws SQLException {
        try (Connection connection = this.dataSource.getConnection()) {
            this.insertProbes(connection);
            this.execute(connection, VERSION, 1);
            final List<ContentStep> steps = List.of(ContentSteps.renameType(OLD, NEW), ContentSteps.renameField(NEW, "data.title", "heading"));
            assertThat(this.contentMigration.migrate(connection, steps)).isEqualTo(3);
            assertThat(this.query(connection, "SELECT content::text FROM page WHERE id = '" + this.page + "'")).contains(NEW).contains("heading");
            assertThat(this.query(connection, "SELECT published_content::text FROM page WHERE id = '" + this.page + "'")).contains(NEW);
            assertThat(this.query(connection, "SELECT content::text FROM page_template WHERE id = '" + this.template + "'")).contains(NEW);
            assertThat(this.query(connection, "SELECT version::text FROM content_format")).isEqualTo("3");
            assertThat(this.contentMigration.migrate(connection, steps)).as("nothing twice").isZero();
        }
    }

    @Test
    void aFailingStepChangesNothing() throws SQLException {
        try (Connection connection = this.dataSource.getConnection()) {
            this.insertProbes(connection);
            this.execute(connection, VERSION, 1);
            final List<ContentStep> steps = List.of(ContentSteps.convertField(OLD, "data.title", value -> {
                throw new IllegalStateException("broken step");
            }));
            assertThatThrownBy(() -> this.contentMigration.migrate(connection, steps)).hasMessage("broken step");
            assertThat(this.query(connection, "SELECT content::text FROM page WHERE id = '" + this.page + "'")).contains(OLD);
            assertThat(this.query(connection, "SELECT version::text FROM content_format")).isEqualTo("1");
        }
    }

    @Test
    void contactBoxesOfTheFirstVersionShowTheWebsitesAddressesAfterwards() throws SQLException {
        try (Connection connection = this.dataSource.getConnection()) {
            final String kept = this.query(connection, "SELECT coalesce((SELECT value::text FROM site_setting WHERE key = 'addresses'), '')");
            this.execute(connection, "DELETE FROM site_setting WHERE key = ?", "addresses");
            try {
                final String old = """
                        {"blocks": [
                          {"type": "contact-box", "id": "k1", "data": {"name": "Praxis Alt", "city": "Altstadt", "phone": "030 1"}},
                          {"type": "contact-box", "id": "k2", "data": {"name": "Zweigstelle Alt", "city": "Altstadt"}},
                          {"type": "contact-box", "id": "k3", "data": {"name": "Praxis Alt", "city": "Altstadt", "phone": "030 1"}}]}""";
                try (PreparedStatement insert = connection.prepareStatement(
                        "INSERT INTO page (id, type, status, content, published_content) VALUES (?, 'PAGE', 'DRAFT', ?::jsonb, ?::jsonb)")) {
                    insert.setObject(1, this.page);
                    insert.setString(2, old);
                    insert.setString(3, old);
                    insert.executeUpdate();
                }
                this.execute(connection, VERSION, 1);
                assertThat(this.contentMigration.migrate(connection, ContentSteps.STEPS)).isPositive();

                final String addresses = this.query(connection, "SELECT value::text FROM site_setting WHERE key = 'addresses'");
                assertThat(addresses).contains("Praxis Alt", "Zweigstelle Alt");
                assertThat(addresses.split("Praxis Alt", -1)).as("the same values once").hasSize(2);
                final String content = this.query(connection, "SELECT content::text FROM page WHERE id = '" + this.page + "'");
                assertThat(content).contains("\"address\"").doesNotContain("Praxis Alt", "Altstadt");
                final String first = this.query(connection, "SELECT content -> 'blocks' -> 0 -> 'data' ->> 'address' FROM page WHERE id = '" + this.page + "'");
                final String third = this.query(connection, "SELECT content -> 'blocks' -> 2 -> 'data' ->> 'address' FROM page WHERE id = '" + this.page + "'");
                assertThat(third).isEqualTo(first);
                // online first: what the footer showed (the published page) is the main address
                assertThat(this.query(connection, "SELECT value -> 'list' -> 0 ->> 'id' FROM site_setting WHERE key = 'addresses'")).isEqualTo(first);
            } finally {
                this.execute(connection, "DELETE FROM site_setting WHERE key = ?", "addresses");
                if (!kept.isEmpty()) {
                    try (PreparedStatement restore = connection.prepareStatement("INSERT INTO site_setting (key, value) VALUES ('addresses', ?::jsonb)")) {
                        restore.setString(1, kept);
                        restore.executeUpdate();
                    }
                }
            }
        }
    }

    @Test
    void contentOfANewerCayuStopsTheStart() throws SQLException {
        try (Connection connection = this.dataSource.getConnection()) {
            this.execute(connection, VERSION, ContentSteps.VERSION + 1);
            assertThatThrownBy(() -> this.contentMigration.migrate(connection, ContentSteps.STEPS)).hasMessageContaining("this CaYu reads");
        }
    }

    @Test
    void blocksOfUnknownTypesAreFound() throws SQLException {
        try (Connection connection = this.dataSource.getConnection()) {
            this.insertProbes(connection);
            assertThat(this.contentMigration.unknownTypes(connection)).containsEntry(OLD, 1L).doesNotContainKey("text");
        }
    }

    private void insertProbes(final Connection connection) throws SQLException {
        try (PreparedStatement insert = connection.prepareStatement(
                "INSERT INTO page (id, type, status, content, published_content) VALUES (?, 'PAGE', 'DRAFT', ?::jsonb, ?::jsonb)")) {
            insert.setObject(1, this.page);
            insert.setString(2, CONTENT);
            insert.setString(3, CONTENT);
            insert.executeUpdate();
        }
        try (PreparedStatement insert = connection.prepareStatement("INSERT INTO page_template (id, name, content) VALUES (?, 'Probe', ?::jsonb)")) {
            insert.setObject(1, this.template);
            insert.setString(2, CONTENT);
            insert.executeUpdate();
        }
    }

    private void execute(final Connection connection, final String sql, final Object value) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setObject(1, value);
            statement.executeUpdate();
        }
    }

    private String query(final Connection connection, final String sql) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(sql); ResultSet row = statement.executeQuery()) {
            assertThat(row.next()).isTrue();
            return row.getString(1);
        }
    }
}

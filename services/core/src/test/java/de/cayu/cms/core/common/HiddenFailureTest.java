package de.cayu.cms.core.common;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import jakarta.inject.Inject;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import io.quarkus.arc.ClientProxy;
import io.quarkus.test.junit.QuarkusMock;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestSecurity;
import io.restassured.http.ContentType;
import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.TestSettings;
import de.cayu.cms.core.content.boundary.PageDto;
import de.cayu.cms.core.content.control.PageService;
import de.cayu.cms.core.form.boundary.FormDto;
import de.cayu.cms.core.form.boundary.FormSaveDto;
import de.cayu.cms.core.form.control.FormService;
import de.cayu.cms.core.media.TestVideos;
import de.cayu.cms.core.media.control.MediaProcessor;
import de.cayu.cms.core.media.control.MediaService;
import de.cayu.cms.core.media.control.MediaStorage;
import de.cayu.cms.core.setting.control.SiteSettingsService;
import de.cayu.cms.core.sitetemplate.control.SiteLaunch;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** The database or the disk fails for a moment: that is told — and never taken for "is not there", which would make things a second time. */
@QuarkusTest
@TestSecurity(user = "test-admin", roles = "ADMIN")
class HiddenFailureTest {

    private static final String STATEMENT = "/api/admin/accessibility/statement";
    private static final String SIGN = "/api/admin/accessibility/sign-language";
    private static final String LAUNCH = "/api/admin/site-templates/launch";

    @Inject
    FormService formService;

    @Inject
    PageService pageService;

    @Inject
    MediaService mediaService;

    @TempDir
    Path dir;

    @BeforeEach
    void site() {
        TestSettings.siteWithLanguages();
    }

    @Test
    void theStatementMakesNoSecondFormWhenItsOwnCannotBeRead() {
        final Map<String, Object> statement = Map.of("organisation", "Schule", "status", "PARTIAL", "email", "barriere@schule.example", "barriers", List.of());
        final String page = given().contentType(ContentType.JSON).body(statement).when().put(STATEMENT).then().statusCode(200).extract().path("statement.pageId");
        final FormService working = ClientProxy.unwrap(this.formService);
        final UnreadableForms broken = new UnreadableForms();
        try {
            QuarkusMock.installMockForType(broken, FormService.class);
            final int status = given().contentType(ContentType.JSON).body(statement).when().put(STATEMENT).then().extract().statusCode();
            assertThat(broken.made).as("a second form").isFalse();
            assertThat(status).isEqualTo(500);
        } finally {
            QuarkusMock.installMockForType(working, FormService.class);
            given().when().delete("/api/admin/pages/" + page).then().statusCode(204);
            given().when().delete(STATEMENT).then().statusCode(204);
        }
    }

    @Test
    void thePageInSignLanguageIsNotGoneWhenItCannotBeRead() {
        TestSettings.whileSet(SiteSettingsService.SIGN_LANGUAGE, "{\"pageId\": \"" + UUID.randomUUID() + "\"}", () -> {
            QuarkusMock.installMockForType(new UnreachablePages(), PageService.class);
            given().when().get(SIGN).then().statusCode(500);
        });
    }

    @Test
    void theWebsiteIsNotCalledOnlineWhenItsPagesCouldNotBePublished() {
        final String page = given().contentType(ContentType.JSON)
                .body(Map.of("type", "PAGE", "translations", Map.of("de", Map.of("slug", "start-" + UUID.randomUUID(), "title", "Start"))))
                .when().post("/api/admin/pages").then().statusCode(201).extract().path("id");
        final PageService working = ClientProxy.unwrap(this.pageService);
        try {
            TestSettings.whileSet(SiteLaunch.KEY, "{\"legal\": []}", () -> {
                QuarkusMock.installMockForType(new UnreachablePages(), PageService.class);
                given().when().post(LAUNCH).then().statusCode(500);
                assertThat(TestSettings.get(SiteLaunch.KEY)).as("the reminder stays, so it can be tried again").isNotNull();
            });
        } finally {
            QuarkusMock.installMockForType(working, PageService.class);
            given().when().delete("/api/admin/pages/" + page).then().statusCode(204);
        }
    }

    @Test
    void aDiskThatFailsIsNoBrokenVideo() throws IOException {
        final Path video = this.dir.resolve("clip.mp4");
        Files.write(video, TestVideos.phoneMp4("isom"));
        QuarkusMock.installMockForType(new LostFiles(this.dir.resolve("gone")), MediaStorage.class);
        assertThatThrownBy(() -> this.mediaService.imported(UUID.randomUUID(), video, "clip.mp4", Map.of()).await().indefinitely())
                .isInstanceOf(UncheckedIOException.class);
    }

    private static <T> Uni<T> databaseGone() {
        return Uni.createFrom().failure(new IllegalStateException("connection closed"));
    }

    /** Forms that cannot be read just now; remembers whether another one was made. */
    static class UnreadableForms extends FormService {

        private boolean made;

        @Override
        public Uni<FormDto> findById(final UUID id) {
            return databaseGone();
        }

        @Override
        public Uni<FormDto> create(final FormSaveDto dto) {
            this.made = true;
            return databaseGone();
        }
    }

    /** Pages that can neither be read nor published just now. */
    static class UnreachablePages extends PageService {

        @Override
        public Uni<PageDto> findById(final UUID id) {
            return databaseGone();
        }

        @Override
        public Uni<PageDto> publish(final UUID id) {
            return databaseGone();
        }
    }

    /** Takes every file, but the disk does not give it back. */
    static class LostFiles extends MediaStorage {

        private final Path missing;

        LostFiles(final Path missing) {
            this.missing = missing;
        }

        @Override
        public void write(final UUID id, final MediaProcessor.Prepared prepared) {
            // the disk takes it — and has lost it when it is read
        }

        @Override
        public Optional<Path> file(final UUID id, final Integer width) {
            return Optional.of(this.missing);
        }

        @Override
        public void delete(final UUID id) {
            // nothing there
        }
    }
}

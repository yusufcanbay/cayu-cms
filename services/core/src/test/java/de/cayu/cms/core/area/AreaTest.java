package de.cayu.cms.core.area;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import jakarta.inject.Inject;

import org.junit.jupiter.api.Test;
import io.quarkus.hibernate.reactive.panache.Panache;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestSecurity;
import io.quarkus.vertx.VertxContextSupport;
import io.restassured.http.ContentType;

import de.cayu.cms.core.auth.control.UserService;
import de.cayu.cms.core.auth.entity.Role;
import de.cayu.cms.core.content.boundary.PageCreateDto;
import de.cayu.cms.core.content.boundary.PageDto;
import de.cayu.cms.core.content.boundary.TranslationDto;
import de.cayu.cms.core.content.control.PageService;
import de.cayu.cms.core.content.entity.PageType;
import de.cayu.cms.core.media.TestImages;
import de.cayu.cms.core.navigation.boundary.MenuItemDto;
import de.cayu.cms.core.navigation.control.MenuService;
import de.cayu.cms.core.navigation.entity.Menu;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;

/** Rights per area (ticket #34): a person of the editorial team with an area changes only its pages and only their own files. */
@QuarkusTest
class AreaTest {

    /** The editor of this test: a plain id as the name, as a signed-in person has (RoleAugmentor) — fixed, an annotation needs a constant. */
    private static final String EDITOR = "00000034-0000-4000-8000-000000000001";
    /** Someone else of the editorial team, who uploaded a file. */
    private static final String OTHER = "00000034-0000-4000-8000-000000000002";
    private static final String PAGES = "/api/admin/pages/";
    private static final String MEDIA = "/api/admin/media/";
    private static final String EDITOR_DATA = "/api/admin/editor/";
    private static final String CODE = "code";
    /** Size of the uploaded test image (pixels) — small, the content does not matter here. */
    private static final int IMAGE_SIZE = 20;

    @Inject
    PageService pageService;

    @Inject
    MenuService menuService;

    @Inject
    UserService userService;

    @Test
    @TestSecurity(user = EDITOR, roles = Role.EDITOR_NAME)
    void editorWithAnAreaChangesOnlyItsPages() throws Throwable {
        this.person(EDITOR, "Bereich Redaktion");
        this.person(OTHER, "Andere Redaktion");
        final UUID top = this.page("bereich-oben");
        final UUID outside = this.page("bereich-aussen");
        final List<MenuItemDto> before = VertxContextSupport.subscribeAndAwait(() -> this.menuService.find(Menu.MAIN));
        final List<MenuItemDto> withArea = new ArrayList<>(before);
        withArea.add(new MenuItemDto(Map.of("de", "Bereich"), top, null, 0, null, false));
        VertxContextSupport.subscribeAndAwait(() -> this.menuService.replace(Menu.MAIN, withArea));
        final UUID editor = UUID.fromString(EDITOR);
        VertxContextSupport.subscribeAndAwait(() -> this.userService.setAreas(editor, Set.of(top), null));
        try {
            given().when().get("/api/admin/area").then().statusCode(200).body("whole", is(false)).body("areaPages", hasItem(top.toString()));
            final List<String> listed = given().when().get(PAGES).then().statusCode(200).extract().path("id");
            assertThat(listed).containsExactly(top.toString());
            given().when().get(PAGES + top).then().statusCode(200);
            given().when().get(PAGES + outside).then().statusCode(403).body(CODE, is("area.outside"));
            // the editor opens a page with one request (ticket #47): the same area rules, the footer only for an admin
            given().when().get(EDITOR_DATA + top).then().statusCode(200)
                    .body("page.id", is(top.toString())).body("pages.id", contains(top.toString())).body("footer", nullValue()).body("footerComponents", empty());
            given().when().get(EDITOR_DATA + outside).then().statusCode(403).body(CODE, is("area.outside"));

            // a new page goes below the area in the menu; a post, or a page below another one, is refused
            final String created = given().contentType(ContentType.JSON).body(this.newPage("bereich-neu", "PAGE", top))
                    .when().post(PAGES).then().statusCode(201).extract().path("id");
            final List<MenuItemDto> menu = VertxContextSupport.subscribeAndAwait(() -> this.menuService.find(Menu.MAIN));
            assertThat(menu).anyMatch(entry -> created.equals(String.valueOf(entry.pageId())) && entry.level() == 1);
            given().contentType(ContentType.JSON).body(this.newPage("bereich-post", "POST", top)).when().post(PAGES).then().statusCode(403);
            given().contentType(ContentType.JSON).body(this.newPage("bereich-fremd", "PAGE", outside)).when().post(PAGES).then().statusCode(403);

            // the top of the area stays, what is below it may go
            given().when().delete(PAGES + top).then().statusCode(403);
            given().when().delete(PAGES + created).then().statusCode(204);
            given().when().delete("/api/admin/page-templates/" + UUID.randomUUID()).then().statusCode(403).body(CODE, is("area.wholeSiteOnly"));

            // files: all seen, only the own changed — one handed to someone else is refused
            final byte[] image = TestImages.png(TestImages.redBlue(IMAGE_SIZE, IMAGE_SIZE));
            final String own = given().multiPart("file", "eigen.png", image).when().post(MEDIA).then().statusCode(201).extract().path("id");
            final String foreign = given().multiPart("file", "fremd.png", image).when().post(MEDIA).then().statusCode(201).extract().path("id");
            this.uploadedBy(foreign, OTHER);
            given().when().delete(MEDIA + foreign).then().statusCode(403).body(CODE, is("area.ownMediaOnly"));
            // the admin shows the buttons only for the own one
            given().when().get(MEDIA + "changeable").then().statusCode(200).body("all", is(false))
                    .body("ids", hasItem(own)).body("ids", not(hasItem(foreign)));
            given().when().delete(MEDIA + own).then().statusCode(204);
            this.uploadedBy(foreign, EDITOR);
            given().when().delete(MEDIA + foreign).then().statusCode(204);
        } finally {
            VertxContextSupport.subscribeAndAwait(() -> this.userService.setAreas(editor, Set.of(), null));
            VertxContextSupport.subscribeAndAwait(() -> this.menuService.replace(Menu.MAIN, before));
        }
        // no area: the whole website again
        given().when().get(PAGES + outside).then().statusCode(200);
        given().when().get(MEDIA + "changeable").then().statusCode(200).body("all", is(true));
    }

    /** The page at the top of the only area deleted (by an admin): the person may change nothing — not suddenly the whole website. */
    @Test
    @TestSecurity(user = EDITOR, roles = Role.EDITOR_NAME)
    void editorWhoseOnlyAreaIsDeletedDoesNotGetTheWholeWebsite() throws Throwable {
        this.person(EDITOR, "Bereich Redaktion");
        final UUID top = this.page("bereich-weg");
        final UUID outside = this.page("bereich-bleibt");
        final UUID editor = UUID.fromString(EDITOR);
        VertxContextSupport.subscribeAndAwait(() -> this.userService.setAreas(editor, Set.of(top), null));
        try {
            VertxContextSupport.subscribeAndAwait(() -> this.pageService.delete(top));

            given().when().get("/api/admin/area").then().statusCode(200).body("whole", is(false));
            given().when().get(PAGES).then().statusCode(200).body("", empty());
            given().when().get(PAGES + outside).then().statusCode(403).body(CODE, is("area.outside"));
        } finally {
            VertxContextSupport.subscribeAndAwait(() -> this.userService.setAreas(editor, Set.of(), null));
        }
        // the admin took the area away: the whole website again
        given().when().get(PAGES + outside).then().statusCode(200);
    }

    /** What only reads keeps to the area as well: hints, waiting reviews and where a page is linked from. */
    @Test
    @TestSecurity(user = EDITOR, roles = Role.EDITOR_NAME)
    void editorWithAnAreaReadsOnlyAboutItsPages() throws Throwable {
        this.person(EDITOR, "Bereich Redaktion");
        final UUID top = this.page("bereich-lesen");
        final UUID outside = this.page("bereich-lesen-aussen");
        this.handedIn(top);
        this.handedIn(outside);
        final UUID editor = UUID.fromString(EDITOR);
        VertxContextSupport.subscribeAndAwait(() -> this.userService.setAreas(editor, Set.of(top), null));
        try {
            given().when().get("/api/admin/accessibility").then().statusCode(200).body("pageId", hasItem(top.toString())).body("pageId", not(hasItem(outside.toString())));
            given().when().get("/api/admin/review").then().statusCode(200).body("waiting", contains(top.toString()));
            for (final String part : List.of("/linked-from", "/in-footer")) {
                given().when().get(PAGES + top + part).then().statusCode(200);
                given().when().get(PAGES + outside + part).then().statusCode(403).body(CODE, is("area.outside"));
            }
        } finally {
            VertxContextSupport.subscribeAndAwait(() -> this.userService.setAreas(editor, Set.of(), null));
        }
        // the whole website: everything
        given().when().get("/api/admin/accessibility").then().statusCode(200).body("pageId", hasItem(outside.toString()));
        given().when().get("/api/admin/review").then().statusCode(200).body("waiting", hasItem(outside.toString()));
        for (final UUID page : List.of(top, outside)) {
            given().when().delete(PAGES + page).then().statusCode(204);
        }
    }

    /** The page waits for review, handed in by the person of this test. */
    private void handedIn(final UUID page) throws Throwable {
        VertxContextSupport.subscribeAndAwait(() -> Panache.withTransaction(() -> Panache.getSession()
                .flatMap(session -> session.createNativeQuery("INSERT INTO page_review (page_id, submitted_by, submitted_at) VALUES (?1, CAST(?2 AS uuid), now())")
                        .setParameter(1, page).setParameter(2, EDITOR).executeUpdate())));
    }

    private Map<String, Object> newPage(final String slug, final String type, final UUID areaPage) {
        return Map.of("type", type, "translations", Map.of("de", Map.of("slug", slug, "title", slug)), "areaPage", areaPage.toString());
    }

    private UUID page(final String slug) throws Throwable {
        final String unique = slug + "-" + UUID.randomUUID().toString().substring(0, 8);
        final PageCreateDto dto = new PageCreateDto(PageType.PAGE, Map.of("de", new TranslationDto(unique, unique, null)), null, null, null);
        final PageDto page = VertxContextSupport.subscribeAndAwait(() -> this.pageService.create(dto));
        return page.id();
    }

    /** A person of the editorial team with a fixed id (the admin makes ids itself) — once per database. */
    private void person(final String id, final String name) throws Throwable {
        VertxContextSupport.subscribeAndAwait(() -> Panache.withTransaction(() -> Panache.getSession()
                .flatMap(session -> session.createNativeQuery("INSERT INTO app_user (id, name) VALUES (CAST(?1 AS uuid), ?2) ON CONFLICT DO NOTHING")
                        .setParameter(1, id).setParameter(2, name).executeUpdate()
                        .flatMap(_ -> session.createNativeQuery("INSERT INTO user_role (user_id, role) VALUES (CAST(?1 AS uuid), 'EDITOR') ON CONFLICT DO NOTHING")
                                .setParameter(1, id).executeUpdate()))));
    }

    private void uploadedBy(final String media, final String user) throws Throwable {
        VertxContextSupport.subscribeAndAwait(() -> Panache.withTransaction(() -> Panache.getSession()
                .flatMap(session -> session.createNativeQuery("UPDATE media_uploader SET user_id = CAST(?1 AS uuid) WHERE media_id = CAST(?2 AS uuid)")
                        .setParameter(1, user).setParameter(2, media).executeUpdate())));
    }
}

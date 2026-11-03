package de.cayu.cms.core.content;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;

import de.cayu.cms.core.TestSettings;
import de.cayu.cms.core.media.TestImages;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Several people delete at the same time — Hibernate Reactive's entity delete failed then (HR000069, the reply of the
 * database came on another event loop). Deleting by statement does not.
 */
@QuarkusTest
class ParallelDeleteTest {

    private static final int COUNT = 12;
    private static final String TOKEN = "Bearer test-token-0123456789-abcdefghijklmnopqrstuvwxyz";

    @BeforeEach
    void enableLanguages() {
        TestSettings.siteWithLanguages();
    }

    @Test
    void pagesAndMediaDeletedAtTheSameTime() throws IOException {
        final List<String> deletes = new ArrayList<>();
        for (int number = 0; number < COUNT; number++) {
            final Map<String, Object> translation = new HashMap<>(Map.of("slug", "parallel-" + number, "title", "Parallel " + number));
            deletes.add("/api/admin/pages/" + given().header("Authorization", TOKEN).contentType(ContentType.JSON)
                    .body(Map.of("type", "PAGE", "translations", Map.of("de", translation)))
                    .when().post("/api/admin/pages").then().statusCode(201).extract().path("id"));
            deletes.add("/api/admin/media/" + given().header("Authorization", TOKEN)
                    .multiPart("file", "parallel-" + number + ".png", TestImages.png(TestImages.redBlue(20, 10)))
                    .when().post("/api/admin/media").then().statusCode(201).extract().path("id"));
        }

        final ExecutorService pool = Executors.newFixedThreadPool(COUNT);
        try {
            final List<CompletableFuture<Integer>> statuses = deletes.stream()
                    .map(path -> CompletableFuture.supplyAsync(() -> given().header("Authorization", TOKEN)
                            .when().delete(path).then().extract().statusCode(), pool))
                    .toList();
            assertThat(statuses.stream().map(CompletableFuture::join).toList()).containsOnly(204);
        } finally {
            pool.shutdown();
        }
    }
}

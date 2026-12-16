package de.cayu.cms.core;

import java.io.IOException;
import java.lang.annotation.Annotation;
import java.lang.reflect.AnnotatedElement;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Stream;

import jakarta.annotation.security.DenyAll;
import jakarta.annotation.security.PermitAll;
import jakarta.annotation.security.RolesAllowed;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.HttpMethod;
import jakarta.ws.rs.Path;

import org.junit.jupiter.api.Test;
import io.quarkus.security.Authenticated;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestSecurity;
import io.restassured.specification.RequestSpecification;

import de.cayu.cms.core.auth.entity.Role;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Guards against the classic data leak of generated apps: an endpoint nobody protected. Finds every REST endpoint of
 * core by itself (a new one is checked without touching this test) and checks: each one says who may call it, only the
 * known endpoints are public, everything else answers 401 without sign-in, and admin-only endpoints answer 403 to
 * editors.
 */
@QuarkusTest
class EndpointAccessTest {

    /** The only endpoints anybody may call. A new entry here is a deliberate security decision. */
    private static final Set<String> PUBLIC = Set.of(
            "GET /admin",
            "GET /admin/{path:.+}",
            "POST /api/form/{id}",
            // a program next to CaYu published a change: checked by its secret, only inside the Docker network (Caddy: 404 from outside)
            "POST /api/extensions/{name}/stale",
            // registration for dates (ticket #31): sign up, the pages behind the links of the mails, their buttons
            "POST /api/registration/{eventId}",
            "GET /api/registration/confirm/{token}",
            "POST /api/registration/confirm",
            "GET /api/registration/cancel/{token}",
            "POST /api/registration/cancel",
            "GET /api/auth/status",
            "POST /api/auth/login",
            "POST /api/auth/setup",
            "GET /api/auth/invite/{token}",
            "POST /api/auth/register",
            // the person of an invitation starts connecting with the login of the provider (#33) — the token is checked there
            "GET /api/auth/oidc/connect",
            // without a passkey (21.11.2026): the app secret for an invitation, setting up password + code with it, signing in with them
            "GET /api/auth/invite/{token}/totp",
            "POST /api/auth/register-password",
            "POST /api/auth/password-login",
            "POST /api/auth/logout");

    private static final String MAIN_CLASSES = "build/classes/java/main";

    private static final String PARAM_VALUE = "0190f5c4-0000-7000-8000-000000000000";

    private static final List<Class<? extends Annotation>> ACCESS = List.of(
            RolesAllowed.class, PermitAll.class, Authenticated.class, DenyAll.class);

    record Endpoint(String httpMethod, String path, Annotation access, String consumes) {

        String key() {
            return this.httpMethod + " " + this.path;
        }

        String callablePath() {
            // {name} or {name: regex}, the regex may contain {1,40}
            return this.path.replaceAll("\\{[^{}]*(\\{[^{}]*}[^{}]*)*}", PARAM_VALUE);
        }

        boolean isPublic() {
            return this.access instanceof PermitAll;
        }

        boolean allowsEditors() {
            if (this.access instanceof final RolesAllowed roles) {
                final List<String> allowed = Arrays.asList(roles.value());
                return allowed.contains(Role.EDITOR_NAME);
            }
            return this.access instanceof Authenticated;
        }
    }

    @Test
    void findsTheEndpoints() {
        final List<Endpoint> endpoints = endpoints();
        // sanity check: the scan must not silently find nothing
        assertThat(endpoints).hasSizeGreaterThan(50);
        assertThat(endpoints).extracting(Endpoint::key).contains("GET /api/admin/pages", "POST /api/form/{id}");
    }

    @Test
    void everyEndpointSaysWhoMayCallIt() {
        final List<String> unannotated = endpoints().stream()
                .filter(endpoint -> endpoint.access() == null)
                .map(Endpoint::key)
                .toList();
        assertThat(unannotated).as("endpoints without @RolesAllowed/@Authenticated/@PermitAll").isEmpty();
    }

    @Test
    void onlyTheKnownEndpointsArePublic() {
        final Set<String> open = new TreeSet<>();
        for (final Endpoint endpoint : endpoints()) {
            if (endpoint.isPublic()) {
                open.add(endpoint.key());
            }
        }
        assertThat(open).containsExactlyInAnyOrderElementsOf(PUBLIC);
    }

    @Test
    void withoutSignInEveryOtherEndpointAnswers401() {
        final List<String> wrong = new ArrayList<>();
        for (final Endpoint endpoint : endpoints()) {
            if (endpoint.isPublic()) {
                continue;
            }
            final int status = this.call(endpoint);
            if (status != 401) {
                wrong.add(endpoint.key() + " → " + status);
            }
        }
        assertThat(wrong).as("protected endpoints reachable without sign-in").isEmpty();
    }

    @Test
    @TestSecurity(user = "test-editor", roles = Role.EDITOR_NAME)
    void editorsGet403FromAdminOnlyEndpoints() {
        final List<String> wrong = new ArrayList<>();
        for (final Endpoint endpoint : endpoints()) {
            if (endpoint.isPublic() || endpoint.allowsEditors()) {
                continue;
            }
            final int status = this.call(endpoint);
            if (status != 403) {
                wrong.add(endpoint.key() + " → " + status);
            }
        }
        assertThat(wrong).as("admin-only endpoints reachable for editors").isEmpty();
    }

    private int call(final Endpoint endpoint) {
        final RequestSpecification request = given().redirects().follow(false);
        if (endpoint.consumes() != null) {
            request.contentType(endpoint.consumes()).body(new byte[0]);
        }
        final String path = endpoint.callablePath();
        return request.request(endpoint.httpMethod(), path).statusCode();
    }

    /** All resource methods of core's own classes. */
    private static List<Endpoint> endpoints() {
        final List<Endpoint> endpoints = new ArrayList<>();
        for (final Class<?> type : resourceClasses()) {
            final Path classPath = type.getAnnotation(Path.class);
            final Method[] methods = type.getDeclaredMethods();
            Arrays.sort(methods, Comparator.comparing(Method::getName));
            for (final Method method : methods) {
                final String httpMethod = httpMethod(method);
                if (httpMethod == null) {
                    continue;
                }
                final Path methodPath = method.getAnnotation(Path.class);
                final String path = joinPath(classPath.value(), methodPath == null ? "" : methodPath.value());
                final Annotation methodAccess = access(method);
                final Annotation access = methodAccess != null ? methodAccess : access(type);
                endpoints.add(new Endpoint(httpMethod, path, access, consumes(method, type)));
            }
        }
        return endpoints;
    }

    private static List<Class<?>> resourceClasses() {
        // Gradle runs the tests in services/core; Quarkus' class loader does not tell where a class came from
        final java.nio.file.Path root = java.nio.file.Path.of(MAIN_CLASSES);
        final ClassLoader loader = EndpointAccessTest.class.getClassLoader();
        try (Stream<java.nio.file.Path> files = Files.walk(root)) {
            return files.map(root::relativize)
                    .map(java.nio.file.Path::toString)
                    .filter(name -> name.endsWith(".class") && !name.contains("$"))
                    .map(name -> name.substring(0, name.length() - ".class".length()).replace('/', '.'))
                    .sorted()
                    .<Class<?>>map(name -> load(name, loader))
                    .filter(type -> type.isAnnotationPresent(Path.class))
                    .toList();
        } catch (final IOException exception) {
            throw new IllegalStateException(exception);
        }
    }

    private static Class<?> load(final String name, final ClassLoader loader) {
        try {
            return Class.forName(name, false, loader);
        } catch (final ClassNotFoundException exception) {
            throw new IllegalStateException(exception);
        }
    }

    private static String httpMethod(final Method method) {
        for (final Annotation annotation : method.getAnnotations()) {
            final HttpMethod httpMethod = annotation.annotationType().getAnnotation(HttpMethod.class);
            if (httpMethod != null) {
                return httpMethod.value();
            }
        }
        return null;
    }

    private static Annotation access(final AnnotatedElement element) {
        for (final Class<? extends Annotation> type : ACCESS) {
            final Annotation annotation = element.getAnnotation(type);
            if (annotation != null) {
                return annotation;
            }
        }
        return null;
    }

    private static String consumes(final Method method, final Class<?> type) {
        final Consumes onMethod = method.getAnnotation(Consumes.class);
        final Consumes consumes = onMethod != null ? onMethod : type.getAnnotation(Consumes.class);
        return consumes == null ? null : consumes.value()[0];
    }

    private static String joinPath(final String classPath, final String methodPath) {
        final String joined = (classPath + "/" + methodPath).replaceAll("/+", "/");
        return joined.length() > 1 && joined.endsWith("/") ? joined.substring(0, joined.length() - 1) : joined;
    }
}

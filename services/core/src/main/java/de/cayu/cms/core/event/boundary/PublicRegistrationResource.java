package de.cayu.cms.core.event.boundary;

import tools.jackson.databind.JsonNode;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

import jakarta.annotation.security.PermitAll;
import jakarta.inject.Inject;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.FormParam;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.HeaderParam;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.MultivaluedMap;
import jakarta.ws.rs.core.Response;

import io.quarkus.logging.Log;
import io.smallrye.mutiny.Uni;
import io.vertx.core.http.HttpServerRequest;

import de.cayu.cms.core.event.control.RegistrationService;
import de.cayu.cms.core.form.control.FormSubmissionService;
import de.cayu.cms.core.publish.control.RegistrationPage;
import de.cayu.cms.core.publish.control.RegistrationPages;
import de.cayu.cms.core.publish.control.SiteGenerator;
import de.cayu.cms.core.publish.control.SitePaths;
import de.cayu.cms.core.setting.control.SiteJson;
import de.cayu.cms.core.setting.control.SiteLanguages;
import de.cayu.cms.core.setting.control.SiteSettingsService;
import de.cayu.cms.core.setting.entity.SiteSetting;
import de.cayu.cms.core.update.control.UpdateLock;

/**
 * Registration for dates (ticket #31), public like the forms: plain HTML posts (no JavaScript needed), each answered with a redirect to a static page
 * of the website in the visitor's language. A link of a mail (GET) only shows a page with a button — only the button (POST) changes something, so
 * a mail program that opens links by itself neither confirms nor signs off.
 */
@Path("/api/registration")
@PermitAll
public class PublicRegistrationResource {

    /** As for forms (PublicFormResource): more is not sent by the form. */
    static final int MAX_BODY = 64 * 1024;
    /** The hidden field of the buttons that carries the secret of the link. */
    static final String TOKEN = "token";
    private static final String HTML = MediaType.TEXT_HTML + ";charset=UTF-8";

    @Inject
    RegistrationService registrationService;

    @Inject
    RegistrationPages registrationPages;

    @Inject
    SiteSettingsService siteSettingsService;

    @Inject
    SiteGenerator siteGenerator;

    @Inject
    UpdateLock updateLock;

    @POST
    @Path("/{eventId}")
    @Consumes(MediaType.APPLICATION_FORM_URLENCODED)
    public Uni<Response> submit(@PathParam("eventId") final UUID eventId, final MultivaluedMap<String, String> params,
                                @HeaderParam("Origin") final String origin, @HeaderParam("Referer") final String referer,
                                @HeaderParam("Content-Length") final Long length, final HttpServerRequest request) {
        final Uni<JsonNode> setting = this.site();
        return setting.flatMap(site -> {
            final SiteLanguages languages = this.siteSettingsService.toLanguages(site);
            final String view = FormSubmissionService.viewOf(params, languages);
            if (length != null && length > MAX_BODY || this.updateLock.active()) {
                return Uni.createFrom().item(redirect(languages, RegistrationPage.FAILED, view));
            }
            final Uni<RegistrationPage> page = this.registrationService.submit(eventId, params, request.remoteAddress().host(), origin, referer, view,
                    siteName(site));
            return page.map(result -> redirect(languages, result, view));
        });
    }

    /** The link of the first mail: the page with the button to confirm. */
    @GET
    @Path("/" + RegistrationPages.CONFIRM + "/{token}")
    public Uni<Response> confirmPage(@PathParam("token") final String token) {
        return this.buttonPage(RegistrationPage.CONFIRM, token);
    }

    /** The link of the second mail: the page with the button to sign off. */
    @GET
    @Path("/" + RegistrationPages.CANCEL + "/{token}")
    public Uni<Response> cancelPage(@PathParam("token") final String token) {
        return this.buttonPage(RegistrationPage.CANCEL, token);
    }

    @POST
    @Path("/" + RegistrationPages.CONFIRM)
    @Consumes(MediaType.APPLICATION_FORM_URLENCODED)
    public Uni<Response> confirm(@FormParam(TOKEN) final String token) {
        final Uni<JsonNode> setting = this.site();
        return setting.flatMap(site -> {
            final Uni<String> view = this.registrationService.viewOf(token);
            return view.flatMap(found -> {
                final Uni<RegistrationPage> page = this.unlessUpdating(() -> this.registrationService.confirm(token, siteName(site)));
                return page.call(this::rebuild).map(result -> this.redirect(site, result, found));
            });
        });
    }

    @POST
    @Path("/" + RegistrationPages.CANCEL)
    @Consumes(MediaType.APPLICATION_FORM_URLENCODED)
    public Uni<Response> cancel(@FormParam(TOKEN) final String token) {
        final Uni<JsonNode> setting = this.site();
        return setting.flatMap(site -> {
            final Uni<String> view = this.registrationService.viewOf(token);
            return view.flatMap(found -> {
                final Uni<RegistrationPage> page = this.unlessUpdating(() -> this.registrationService.cancel(token));
                return page.call(this::rebuild).map(result -> this.redirect(site, result, found));
            });
        });
    }

    /** Not during an update: its way back would lose the change, while the person believes it counts. The link of the mail works again afterwards. */
    private Uni<RegistrationPage> unlessUpdating(final Supplier<Uni<RegistrationPage>> change) {
        if (this.updateLock.active()) {
            Log.infof("registration not changed: an update runs");
            return Uni.createFrom().item(RegistrationPage.FAILED);
        }
        return change.get();
    }

    /** The page with the button in the view of the registration, the secret put in — a secret that is no registration: "link not valid". */
    private Uni<Response> buttonPage(final RegistrationPage page, final String token) {
        final Uni<JsonNode> setting = this.site();
        return setting.flatMap(site -> {
            final SiteLanguages languages = this.siteSettingsService.toLanguages(site);
            final Uni<String> view = this.registrationService.viewOf(token);
            return view.map(found -> {
                if (found == null || !languages.allows(found)) {
                    return redirect(languages, RegistrationPage.INVALID, languages.defaultLanguage());
                }
                final Optional<String> html = this.registrationPages.withToken(page, found, languages.defaultLanguage(), token);
                if (html.isEmpty()) {
                    return redirect(languages, RegistrationPage.INVALID, found);
                }
                // the secret is in the page: kept out of caches and of the address of the next page
                return Response.ok(html.get(), HTML).header("Cache-Control", "no-store").header("Referrer-Policy", "no-referrer").build();
            });
        });
    }

    /**
     * A place taken or freed: the website is made anew, so its pages show the free places. Not made: the person still gets the page of the result —
     * the registration counts all the same, and the next build shows it.
     */
    private Uni<Void> rebuild(final RegistrationPage page) {
        return switch (page) {
            case CONFIRMED, CANCELLED -> this.siteGenerator.generate()
                    .onFailure().invoke(failure -> Log.warnf("website not made anew after a registration changed: %s", failure.getClass().getSimpleName()))
                    .onFailure().recoverWithNull();
            // nothing changed on these: no new website (a registration on the waiting list takes no place)
            case WAITING, SENT, FAILED, FULL, CLOSED, INVALID, CONFIRM, CANCEL -> Uni.createFrom().voidItem();
        };
    }

    private Response redirect(final JsonNode site, final RegistrationPage page, final String view) {
        final SiteLanguages languages = this.siteSettingsService.toLanguages(site);
        String shown = languages.defaultLanguage();
        if (view != null && languages.allows(view)) {
            shown = view;
        }
        return redirect(languages, page, shown);
    }

    /** Relative on purpose, as for forms: an absolute address built behind the proxy could lose host or port. */
    private static Response redirect(final SiteLanguages languages, final RegistrationPage page, final String view) {
        final String location = SitePaths.of(languages.defaultLanguage()).registration(page, view);
        return Response.status(Response.Status.SEE_OTHER).header("Location", location).build();
    }

    private Uni<JsonNode> site() {
        final Uni<SiteSetting> site = this.siteSettingsService.find(SiteSettingsService.SITE);
        return site.map(setting -> setting == null ? null : setting.getValue());
    }

    private static String siteName(final JsonNode site) {
        if (site != null && site.hasNonNull(SiteJson.NAME)) {
            return site.get(SiteJson.NAME).asString();
        }
        return "";
    }
}

package de.cayu.cms.core.form.boundary;

import de.cayu.cms.core.form.control.FormSubmissionService;
import de.cayu.cms.core.form.control.FormSubmissionService.Outcome;
import de.cayu.cms.core.publish.control.SitePaths;
import de.cayu.cms.core.publish.control.SiteTexts;
import de.cayu.cms.core.setting.control.SiteLanguages;
import de.cayu.cms.core.setting.control.SiteSettingsService;
import de.cayu.cms.core.setting.entity.SiteSetting;
import io.smallrye.mutiny.Uni;
import io.vertx.core.http.HttpServerRequest;
import jakarta.annotation.security.PermitAll;
import jakarta.inject.Inject;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.HeaderParam;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.MultivaluedMap;
import jakarta.ws.rs.core.Response;

import java.util.UUID;

/**
 * The only public dynamic endpoint of the website. Plain HTML form post (works without JavaScript); answers with a
 * redirect to a static thank-you or "please check" page in the visitor's language. Spam sees "thank you" too, so bots
 * learn nothing.
 */
@Path("/api/form")
@PermitAll
public class PublicFormResource {

    /** The name of the website in its setting. */
    private static final String SITE_NAME = "name";

    static final int MAX_BODY = 64 * 1024;

    @Inject
    FormSubmissionService submissionService;

    @Inject
    SiteSettingsService siteSettingsService;

    @POST
    @Path("/{id}")
    @Consumes(MediaType.APPLICATION_FORM_URLENCODED)
    public Uni<Response> submit(@PathParam("id") final UUID id, final MultivaluedMap<String, String> params,
                                @HeaderParam("Origin") final String origin, @HeaderParam("Referer") final String referer,
                                @HeaderParam("Content-Length") final Long length, final HttpServerRequest request) {
        final Uni<SiteSetting> setting = this.siteSettingsService.find(SiteSettingsService.SITE);
        return setting
                .flatMap(site -> {
                    final SiteLanguages languages = this.siteSettingsService.toLanguages(site);
                    final String name = site != null && site.getValue().hasNonNull(SITE_NAME) ? site.getValue().get(SITE_NAME).asText() : "";
                    final String requested = params.getFirst(FormSubmissionService.VIEW);
                    final String view = requested != null && languages.allows(requested) ? requested : languages.defaultLanguage();
                    final Uni<Outcome> outcome = length != null && length > MAX_BODY
                            ? Uni.createFrom().item(Outcome.INVALID)
                            : this.submissionService.submit(id, params, request.remoteAddress().host(), origin, referer, languages, name);
                    return outcome.map(result -> this.redirect(id, view, languages, result));
                });
    }

    private Response redirect(final UUID id, final String view, final SiteLanguages languages, final Outcome outcome) {
        final SitePaths paths = new SitePaths(languages.defaultLanguage(), language -> SiteTexts.messages(language).easyLanguagePath());
        // mailed instead of sent to the webhook: arrived all the same
        final boolean thanks = outcome == Outcome.SENT || outcome == Outcome.SENT_BY_MAIL || outcome == Outcome.SPAM;
        // relative on purpose: an absolute URL built behind the proxy could lose host or port
        return Response.status(Response.Status.SEE_OTHER).header("Location", paths.formResult(id, view, thanks)).build();
    }
}

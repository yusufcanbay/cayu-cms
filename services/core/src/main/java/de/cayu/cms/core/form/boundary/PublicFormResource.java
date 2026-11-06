package de.cayu.cms.core.form.boundary;

import java.util.UUID;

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

import io.smallrye.mutiny.Uni;
import io.vertx.core.http.HttpServerRequest;

import de.cayu.cms.core.form.control.FormSubmissionService;
import de.cayu.cms.core.form.control.FormSubmissionService.Outcome;
import de.cayu.cms.core.publish.control.SitePaths;
import de.cayu.cms.core.setting.control.SiteJson;
import de.cayu.cms.core.setting.control.SiteLanguages;
import de.cayu.cms.core.setting.control.SiteSettingsService;
import de.cayu.cms.core.setting.entity.SiteSetting;

/**
 * The only public dynamic endpoint of the website. Plain HTML form post (works without JavaScript); answers with a
 * redirect to a static thank-you or "please check" page in the visitor's language. Spam sees "thank you" too, so bots
 * learn nothing.
 */
@Path("/api/form")
@PermitAll
public class PublicFormResource {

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
                    final String name;
                    if (site != null && site.getValue().hasNonNull(SiteJson.NAME)) {
                        name = site.getValue().get(SiteJson.NAME).asText();
                    } else {
                        name = "";
                    }
                    // the page the form was sent from; a language the website does not have: its main one
                    final String requested = params.getFirst(FormSubmissionService.VIEW);
                    final String view;
                    if (requested != null && languages.allows(requested)) {
                        view = requested;
                    } else {
                        view = languages.defaultLanguage();
                    }
                    final Uni<Outcome> outcome;
                    if (length != null && length > MAX_BODY) {
                        outcome = Uni.createFrom().item(Outcome.INVALID);
                    } else {
                        outcome = this.submissionService.submit(id, params, request.remoteAddress().host(), origin, referer, languages, name);
                    }
                    return outcome.map(result -> this.redirect(id, view, languages, result));
                });
    }

    private Response redirect(final UUID id, final String view, final SiteLanguages languages, final Outcome outcome) {
        final SitePaths paths = SitePaths.of(languages.defaultLanguage());
        // mailed instead of sent to the webhook: arrived all the same
        final boolean thanks = outcome == Outcome.SENT || outcome == Outcome.SENT_BY_MAIL || outcome == Outcome.SPAM;
        // relative on purpose: an absolute URL built behind the proxy could lose host or port
        return Response.status(Response.Status.SEE_OTHER).header("Location", paths.formResult(id, view, thanks)).build();
    }
}

package de.cayu.cms.core.form.boundary;

import tools.jackson.databind.JsonNode;
import java.util.Optional;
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
import de.cayu.cms.core.version.control.ParkedSite;

/**
 * The only public dynamic endpoint of the website. Plain HTML form post (works without JavaScript); answers with a
 * redirect to a static thank-you or "please check" page in the visitor's language. Spam sees "thank you" too, so bots
 * learn nothing.
 */
@Path("/api/form")
@PermitAll
public class PublicFormResource {

    /**
     * The largest request. Room for the longest answer (FormDefinition.MAX_TEXT, 10 000 letters) in every script — sent, a Chinese letter takes nine
     * bytes, so 90 KB — with more beside it. Caddy has the same limit and holds also without Content-Length (docker/Caddyfile, FormSizeTest).
     */
    static final int MAX_BODY = 256 * 1024;

    @Inject
    FormSubmissionService submissionService;

    @Inject
    SiteSettingsService siteSettingsService;

    @Inject
    ParkedSite parkedSite;

    @POST
    @Path("/{id}")
    @Consumes(MediaType.APPLICATION_FORM_URLENCODED)
    public Uni<Response> submit(@PathParam("id") final UUID id, final MultivaluedMap<String, String> params,
                                @HeaderParam("Origin") final String origin, @HeaderParam("Referer") final String referer,
                                @HeaderParam("Content-Length") final Long length, final HttpServerRequest request) {
        final Uni<JsonNode> setting = this.siteOf(id);
        return setting
                .flatMap(site -> {
                    final SiteLanguages languages = this.siteSettingsService.toLanguages(site);
                    final String name;
                    if (site != null && site.hasNonNull(SiteJson.NAME)) {
                        name = site.get(SiteJson.NAME).asString();
                    } else {
                        name = "";
                    }
                    // the page the form was sent from; a language the website does not have: its main one
                    final String view = FormSubmissionService.viewOf(params, languages);
                    final Uni<Outcome> outcome;
                    if (length != null && length > MAX_BODY) {
                        outcome = Uni.createFrom().item(Outcome.INVALID);
                    } else {
                        final String client = request.remoteAddress().host();
                        final FormSubmissionService.Request sent = new FormSubmissionService.Request(params, client, origin, referer);
                        outcome = this.submissionService.submit(id, sent, languages, name);
                    }
                    return outcome.map(result -> this.redirect(id, view, languages, result));
                });
    }

    /**
     * Name and languages of the website the form is on: while a new version is worked on, a form of the website online answers with the settings that
     * website had (ParkedSite) — outside, it is still the one people see.
     */
    private Uni<JsonNode> siteOf(final UUID formId) {
        final Uni<Optional<ParkedSite.Parked>> parked = this.parkedSite.find();
        return parked.flatMap(found -> {
            if (found.isPresent() && found.get().forms().contains(formId)) {
                return Uni.createFrom().item(found.get().site());
            }
            final Uni<SiteSetting> site = this.siteSettingsService.find(SiteSettingsService.SITE);
            return site.map(setting -> setting == null ? null : setting.getValue());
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

package de.cayu.cms.core.mail.boundary;

import java.util.Map;

import jakarta.annotation.security.RolesAllowed;
import jakarta.inject.Inject;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.MediaType;

import io.quarkus.logging.Log;
import io.quarkus.mailer.Mail;
import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.auth.boundary.Confirmed;
import de.cayu.cms.core.auth.entity.Role;
import de.cayu.cms.core.common.ApiErrors;
import de.cayu.cms.core.mail.control.MailSender;
import de.cayu.cms.core.mail.control.MailSettingsService;
import de.cayu.cms.core.publish.control.SiteMessages;
import de.cayu.cms.core.publish.control.SiteTexts;
import de.cayu.cms.core.setting.boundary.SiteSettingsDto;
import de.cayu.cms.core.setting.control.SiteSettingsService;

/** The mail server for the forms, set by admins — with a test mail before saving. */
@Path("/api/admin/settings/mail")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
@RolesAllowed(Role.ADMIN_NAME)
public class MailAdminResource {

    @Inject
    MailSettingsService mailSettingsService;

    @Inject
    MailSender mailSender;

    @Inject
    SiteSettingsService siteSettingsService;

    @GET
    public Uni<MailSettingsDto> get() {
        return this.mailSettingsService.get();
    }

    @PUT
    @Confirmed
    public Uni<MailSettingsDto> save(@NotNull @Valid final MailSettingsDto dto) {
        return this.mailSettingsService.save(dto);
    }

    /** Back to the mail server of the installation (CAYU_SMTP_*). */
    @DELETE
    @Confirmed
    public Uni<MailSettingsDto> reset() {
        return this.mailSettingsService.reset();
    }

    /** Sends a test mail over the server as typed; a failure comes back as a code the admin explains. */
    @POST
    @Path("/test")
    public Uni<Map<String, Boolean>> test(@NotNull @Valid final MailTestDto dto) {
        final Uni<SiteSettingsDto> site = this.siteSettingsService.getSite();
        return site.flatMap(settings -> this.mailSettingsService.typed(dto.settings())
                        .flatMap(server -> this.mailSender.test(server, this.testMail(dto.to(), settings))))
                .map(ignored -> Map.of("sent", true, "testMode", this.mailSettingsService.isTestMode()))
                .invoke(() -> Log.infof("test mail sent over %s:%s", dto.settings().host(), dto.settings().port()))
                .onFailure(error -> !(error instanceof WebApplicationException)).transform(error -> this.explained(dto, error));
    }

    /** What went wrong, as a code the admin explains in words (the details only in the log). */
    private RuntimeException explained(final MailTestDto dto, final Throwable error) {
        final MailSender.Failure failure = MailSender.failureOf(error);
        // the kind only at WARN: the server's own words often quote the recipient's address
        Log.warnf("test mail over %s:%s failed (%s)", dto.settings().host(), dto.settings().port(), failure);
        Log.debugf("test mail failure: %s", error.getMessage());
        return ApiErrors.badRequest(failure.code());
    }

    private Mail testMail(final String to, final SiteSettingsDto site) {
        final SiteMessages texts = SiteTexts.messages(site.defaultLanguage());
        return Mail.withText(to, texts.mailTestSubject(site.name()), texts.mailTestText(site.name()));
    }
}

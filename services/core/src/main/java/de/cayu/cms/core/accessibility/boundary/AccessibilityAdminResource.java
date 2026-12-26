package de.cayu.cms.core.accessibility.boundary;

import java.util.List;
import java.util.UUID;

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
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;

import io.quarkus.security.identity.SecurityIdentity;
import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.area.boundary.InArea;
import de.cayu.cms.core.area.control.Area;
import de.cayu.cms.core.area.control.AreaService;
import de.cayu.cms.core.accessibility.control.AccessibilityHint;
import de.cayu.cms.core.accessibility.control.AccessibilityService;
import de.cayu.cms.core.accessibility.control.AccessibilityWords;
import de.cayu.cms.core.accessibility.control.SignLanguageService;
import de.cayu.cms.core.accessibility.control.StatementService;
import de.cayu.cms.core.auth.entity.Role;

/** Hints on the accessibility of the content — of one page, or of the whole website. Only hints, nothing is refused. */
@Path("/api/admin/accessibility")
@Produces(MediaType.APPLICATION_JSON)
@RolesAllowed({Role.ADMIN_NAME, Role.EDITOR_NAME})
public class AccessibilityAdminResource {

    @Inject
    AccessibilityService accessibilityService;

    @Inject
    StatementService statementService;

    @Inject
    SignLanguageService signLanguageService;

    @Inject
    AccessibilityWords accessibilityWords;

    @Inject
    AreaService areaService;

    @Inject
    SecurityIdentity identity;

    /** The hints of every page the person asking may change. */
    @GET
    public Uni<List<PageHintsDto>> getForSite() {
        final Uni<Area> area = this.areaService.of(this.identity);
        return area.flatMap(found -> this.accessibilityService.forSite()
                .map(pages -> pages.stream().filter(page -> found.contains(page.pageId())).toList()));
    }

    @GET
    @InArea
    @Path("/pages/{id}")
    public Uni<List<AccessibilityHint>> getForPage(@PathParam("id") final UUID id, @QueryParam("view") final String view) {
        return this.accessibilityService.forPage(id, view);
    }

    /** The accessibility statement as saved and the barriers found now — it is the admins' (a legal text). */
    @GET
    @Path("/statement")
    @RolesAllowed(Role.ADMIN_NAME)
    public Uni<StatementStateDto> getStatement() {
        return this.statementService.get();
    }

    /** Saves the statement and makes its page as a draft — checked and published by the person responsible. */
    @PUT
    @Path("/statement")
    @Consumes(MediaType.APPLICATION_JSON)
    @RolesAllowed(Role.ADMIN_NAME)
    public Uni<StatementStateDto> writeStatement(@NotNull @Valid final StatementDto statement) {
        return this.statementService.write(statement);
    }

    /** Forgets what was said for the statement (to begin anew); its page stays as it is. */
    @DELETE
    @Path("/statement")
    @RolesAllowed(Role.ADMIN_NAME)
    public Uni<Void> deleteStatement() {
        return this.statementService.forget();
    }

    /** The page in German Sign Language, if one was made. */
    @GET
    @Path("/sign-language")
    @RolesAllowed(Role.ADMIN_NAME)
    public Uni<SignLanguageDto> getSignLanguage() {
        return this.signLanguageService.pageId().map(SignLanguageDto::new);
    }

    /** Makes the page in German Sign Language from its template (a draft — online once its video is there). */
    @POST
    @Path("/sign-language")
    @RolesAllowed(Role.ADMIN_NAME)
    public Uni<SignLanguageDto> makeSignLanguage() {
        return this.signLanguageService.make().map(SignLanguageDto::new);
    }

    /** Chooses the page in German Sign Language ({@code pageId} null: none) — the page itself stays as it is. */
    @PUT
    @Path("/sign-language")
    @RolesAllowed(Role.ADMIN_NAME)
    public Uni<SignLanguageDto> chooseSignLanguage(@NotNull final SignLanguageDto chosen) {
        return this.signLanguageService.choose(chosen.pageId()).map(SignLanguageDto::new);
    }

    /** The words of the checks per language of the website: CaYu's and the website's own. */
    @GET
    @Path("/words")
    public Uni<List<LanguageWordsDto>> getWords() {
        return this.accessibilityWords.forSite();
    }

    /** What the website adds to the lists of one language, and what it does not want to hear about. */
    @PUT
    @Path("/words")
    @Consumes(MediaType.APPLICATION_JSON)
    @RolesAllowed(Role.ADMIN_NAME)
    public Uni<LanguageWordsDto> saveWords(@NotNull @Valid final LanguageWordsDto words) {
        return this.accessibilityWords.save(words);
    }

    /** "Not on this website": straight from a hint, for everybody who writes. */
    @POST
    @Path("/words/{language}/ignore")
    @Consumes(MediaType.APPLICATION_JSON)
    public Uni<LanguageWordsDto> ignoreWord(@PathParam("language") final String language, @NotNull @Valid final IgnoredWordDto word) {
        return this.accessibilityWords.ignore(language, word.kind(), word.word());
    }
}

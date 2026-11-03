package de.cayu.cms.core.map.control;

import java.io.IOException;
import java.util.Map;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import io.quarkus.logging.Log;
import io.smallrye.mutiny.Uni;
import io.smallrye.mutiny.infrastructure.Infrastructure;
import io.vertx.core.Context;
import io.vertx.core.Vertx;

import de.cayu.cms.core.common.ApiErrors;
import de.cayu.cms.core.map.boundary.MapDto;
import de.cayu.cms.core.media.control.MediaProcessor;
import de.cayu.cms.core.media.control.MediaService;
import de.cayu.cms.core.publish.control.SiteTexts;

/**
 * Map for the component "Karte": finds the address, builds the picture from OpenStreetMap tiles once and keeps it as
 * a medium of the library. Visitors of the website only ever load that picture from the website itself.
 */
@ApplicationScoped
public class MapService {

    @Inject
    OsmClient osmClient;

    @Inject
    MediaService mediaService;

    public Uni<MapDto> create(final String address, final String language) {
        final Context context = Vertx.currentContext();
        return Uni.createFrom().item(() -> this.build(address.strip(), language))
                .runSubscriptionOn(Infrastructure.getDefaultWorkerPool())
                .emitOn(runnable -> context.runOnContext(ignored -> runnable.run()))
                .flatMap(map -> this.mediaService.create(map.png(), "karte " + MediaProcessor.baseName(address),
                                Map.of(language, SiteTexts.messages(language).mapAlt(address.strip())))
                        .map(media -> new MapDto(media.id(), map.place().lat(), map.place().lon())))
                .invoke(map -> Log.infof("map created: medium %s", map.mediaId()));
    }

    private record Built(Coordinates place, byte[] png) {
    }

    private Built build(final String address, final String language) {
        try {
            final Coordinates place = this.osmClient.geocode(address, language)
                    .orElseThrow(() -> ApiErrors.badRequest("map.notFound"));
            return new Built(place, MapImage.render(place, this.osmClient::tile));
        } catch (final IOException exception) {
            Log.warnf("map for an address could not be built: %s", exception.getMessage());
            throw ApiErrors.unavailable("map.unavailable");
        }
    }
}

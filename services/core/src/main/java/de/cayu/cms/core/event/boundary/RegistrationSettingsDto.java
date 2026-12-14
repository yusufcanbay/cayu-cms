package de.cayu.cms.core.event.boundary;

import java.util.UUID;

/**
 * The settings of the registration for dates (ticket #31), one set for the whole website: how many days after its last day the people of a date are
 * deleted, where a mail about a new registration goes (null: no mail), whether only admins see who signed up (else everybody who may change the date),
 * and the privacy page the form links to (null: none chosen — the date dialog warns).
 */
public record RegistrationSettingsDto(Integer keepDays, String notifyEmail, Boolean adminsOnly, UUID privacyPage) {

    /** Left out of a request or file: false / 0, as before — Jackson 3 refuses a missing primitive, so these are wrappers, never null after this. */
    public RegistrationSettingsDto {
        keepDays = keepDays != null ? keepDays : 0;
        adminsOnly = Boolean.TRUE.equals(adminsOnly);
    }

}

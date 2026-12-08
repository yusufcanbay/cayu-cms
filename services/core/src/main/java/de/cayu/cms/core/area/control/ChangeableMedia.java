package de.cayu.cms.core.area.control;

import java.util.Set;
import java.util.UUID;

/** Which files the person asking may change and delete: all, or only these (their own uploads, ticket #34). */
public record ChangeableMedia(boolean all, Set<UUID> ids) {

    public static final ChangeableMedia ALL = new ChangeableMedia(true, Set.of());
}

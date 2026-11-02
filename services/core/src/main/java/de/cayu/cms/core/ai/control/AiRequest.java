package de.cayu.cms.core.ai.control;

import java.util.List;

/**
 * What goes to the AI service: the instruction, the page as text, and — only if the admin allowed it — its photos
 * (small versions, as {@code data:} addresses).
 */
public record AiRequest(String system, String page, List<Photo> photos) {

    /** A photo: its type ("image/jpeg" …) and its bytes in Base64. */
    public record Photo(String mediaType, String base64) {
    }
}

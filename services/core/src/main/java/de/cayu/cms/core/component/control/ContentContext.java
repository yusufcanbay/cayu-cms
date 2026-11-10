package de.cayu.cms.core.component.control;

import com.fasterxml.jackson.databind.node.ObjectNode;

/**
 * What a step may move out of the blocks to the website itself: its addresses (one list, the main address first). The blocks of a website, of an
 * export or of a template share one, so an address that several blocks show is kept once.
 */
public interface ContentContext {

    /**
     * The value a block now names an address by, for one with these values ({@link ContactField} keys): the one there is with the same values, or a
     * new one; null for the main address (a block that names none shows it).
     */
    String address(ObjectNode values);
}

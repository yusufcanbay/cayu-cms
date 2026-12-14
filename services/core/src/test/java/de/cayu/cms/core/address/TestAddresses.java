package de.cayu.cms.core.address;

import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;
import tools.jackson.databind.json.JsonMapper;
import java.util.List;
import java.util.Map;

import io.restassured.http.ContentType;

import de.cayu.cms.core.TestSettings;
import de.cayu.cms.core.address.control.AddressBook;
import de.cayu.cms.core.address.control.AddressService;
import de.cayu.cms.core.component.control.ContactField;

import static io.restassured.RestAssured.given;

/**
 * The main address of the website for a test — the website's addresses are shared by all tests, so a test sets it and gives back the addresses as
 * they were (call {@link #restore()} in its {@code finally}).
 */
public final class TestAddresses {

    public static final String ADDRESSES = "/api/admin/addresses";
    private static final ObjectMapper MAPPER = JsonMapper.builder().build();

    private final String id;
    private final ObjectNode before;

    private TestAddresses(final String id, final ObjectNode before) {
        this.id = id;
        this.before = before;
    }

    /** The main address with these values (a new one if the website has none yet). */
    public static TestAddresses main(final Map<String, Object> values) {
        final List<Map<String, Object>> addresses = given().when().get(ADDRESSES).then().statusCode(200).extract().jsonPath().getList("");
        final ObjectNode before = stored(addresses);
        if (addresses.isEmpty()) {
            final String id = given().contentType(ContentType.JSON).body(values).when().post(ADDRESSES).then().statusCode(201).extract().path("id");
            return new TestAddresses(id, before);
        }
        final String id = String.valueOf(addresses.getFirst().get(AddressBook.ID));
        given().contentType(ContentType.JSON).body(values).when().put(ADDRESSES + "/" + id).then().statusCode(200);
        return new TestAddresses(id, before);
    }

    /** No address at all — for a test that starts without one (give them back with {@link #restore()}). */
    public static TestAddresses none() {
        final List<Map<String, Object>> addresses = given().when().get(ADDRESSES).then().statusCode(200).extract().jsonPath().getList("");
        final TestAddresses kept = new TestAddresses(null, stored(addresses));
        TestSettings.put(AddressService.KEY, AddressBook.stored(MAPPER.createArrayNode()).toString());
        return kept;
    }

    /** The id of the main address. */
    public String id() {
        return this.id;
    }

    /** The addresses as they were. */
    public void restore() {
        TestSettings.put(AddressService.KEY, this.before.toString());
    }

    /** The setting as it is stored, from what the admin gets. */
    private static ObjectNode stored(final List<Map<String, Object>> addresses) {
        final ArrayNode list = MAPPER.createArrayNode();
        for (final Map<String, Object> address : addresses) {
            final ObjectNode entry = list.addObject();
            entry.put(AddressBook.ID, String.valueOf(address.get(AddressBook.ID)));
            for (final String key : ContactField.keys()) {
                if (address.get(key) != null) {
                    entry.put(key, String.valueOf(address.get(key)));
                }
            }
        }
        return AddressBook.stored(list);
    }
}

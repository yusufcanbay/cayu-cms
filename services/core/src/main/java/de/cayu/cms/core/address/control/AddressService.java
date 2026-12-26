package de.cayu.cms.core.address.control;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.NotFoundException;

import io.quarkus.hibernate.reactive.panache.common.WithSession;
import io.quarkus.hibernate.reactive.panache.common.WithTransaction;
import io.quarkus.logging.Log;
import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.address.boundary.AddressDto;
import de.cayu.cms.core.audit.control.AuditService;
import de.cayu.cms.core.audit.entity.AuditAction;
import de.cayu.cms.core.audit.entity.AuditEntity;
import de.cayu.cms.core.common.ApiErrors;
import de.cayu.cms.core.common.TextRules;
import de.cayu.cms.core.component.control.ContactField;
import de.cayu.cms.core.content.control.BlockJson;
import de.cayu.cms.core.content.control.PageRepository;
import de.cayu.cms.core.content.entity.Page;
import de.cayu.cms.core.footer.control.FooterJson;
import de.cayu.cms.core.setting.control.SiteSettingRepository;
import de.cayu.cms.core.setting.entity.SiteSetting;

/**
 * The addresses of the website (setting {@code "addresses"}, see {@link AddressBook}): typed once, shown by every contact box that names one — changed
 * here, changed everywhere. The first is the main address (the footer and every contact box that names none show it). One a page still shows is
 * never deleted.
 */
@ApplicationScoped
public class AddressService {

    public static final String KEY = "addresses";
    /** How a new address gets its id. */
    private static final Supplier<String> NEW_ID = () -> UUID.randomUUID().toString();

    @Inject
    SiteSettingRepository siteSettingRepository;

    @Inject
    PageRepository pageRepository;

    @Inject
    AuditService auditService;

    /** The addresses, the main one first, each with the pages that show it. */
    @WithTransaction
    public Uni<List<AddressDto>> findAll() {
        final Uni<SiteSetting> stored = this.siteSettingRepository.findById(KEY);
        return stored.flatMap(setting -> {
            final AddressBook book = book(setting);
            final Uni<List<Page>> pages = this.pageRepository.listAll();
            return pages.map(found -> this.withPages(book, found));
        });
    }

    /** Whether a new address would be on the website at once: the first one is the main address, shown in the footer. */
    @WithSession
    public Uni<Boolean> newOneIsOnline() {
        return this.siteSettingRepository.findById(KEY).map(setting -> book(setting).main() == null);
    }

    /**
     * Whether the website shows this address, so a change is there at once: the main address (footer, structured data), one chosen in the footer online or
     * one in a contact box of a page online. One only drafts show is not.
     */
    @WithSession
    public Uni<Boolean> isOnline(final UUID id) {
        final Uni<SiteSetting> stored = this.siteSettingRepository.findById(KEY);
        return stored.flatMap(setting -> {
            final AddressBook book = book(setting);
            final ObjectNode address = book.find(id.toString());
            if (address == null) {
                return Uni.createFrom().item(false);
            }
            if (address == book.main()) {
                return Uni.createFrom().item(true);
            }
            return this.siteSettingRepository.findById(FooterJson.PUBLISHED).flatMap(footer -> {
                if (footer != null && chosenIn(footer.getValue(), FooterJson.TYPE_CONTACT, id)) {
                    return Uni.createFrom().item(true);
                }
                final Uni<List<Page>> pages = this.pageRepository.listAll();
                return pages.map(found -> found.stream().anyMatch(page -> chosenIn(page.getPublishedContent(), ContactField.BLOCK, id)));
            });
        });
    }

    /** Whether a block of this type in the content (null: not online) names the address. */
    private static boolean chosenIn(final JsonNode content, final String type, final UUID address) {
        if (content == null) {
            return false;
        }
        for (final JsonNode block : content.path(BlockJson.BLOCKS)) {
            final String chosen = block.path(BlockJson.DATA).path(ContactField.ADDRESS).asString("");
            if (type.equals(block.path(BlockJson.TYPE).asString()) && address.toString().equals(chosen)) {
                return true;
            }
        }
        return false;
    }

    /** A new address at the end of the list — the main one if it is the first. */
    @WithTransaction
    public Uni<AddressDto> create(final AddressDto dto) {
        final Uni<SiteSetting> stored = this.siteSettingRepository.findById(KEY);
        return stored.flatMap(setting -> {
            final AddressBook book = book(setting);
            final ObjectNode address = values(dto);
            final String id = NEW_ID.get();
            address.put(AddressBook.ID, id);
            book.list().add(address);
            return this.saved(book, AuditAction.CREATED, id).flatMap(_ -> this.withItsPages(book, address));
        });
    }

    @WithTransaction
    public Uni<AddressDto> update(final UUID id, final AddressDto dto) {
        final Uni<SiteSetting> stored = this.siteSettingRepository.findById(KEY);
        return stored.flatMap(setting -> {
            final AddressBook book = book(setting);
            final ObjectNode address = book.find(id.toString());
            if (address == null) {
                throw new NotFoundException();
            }
            address.removeAll();
            address.put(AddressBook.ID, id.toString());
            address.setAll(values(dto));
            return this.saved(book, AuditAction.UPDATED, id.toString()).flatMap(_ -> this.withItsPages(book, address));
        });
    }

    /**
     * Refused while a page still shows it (draft or online) — the main address also where a contact box names none. After it the next one is the
     * main address.
     */
    @WithTransaction
    public Uni<Void> delete(final UUID id) {
        final Uni<SiteSetting> stored = this.siteSettingRepository.findById(KEY);
        return stored.flatMap(setting -> {
            final AddressBook book = book(setting);
            final ObjectNode address = book.find(id.toString());
            if (address == null) {
                throw new NotFoundException();
            }
            final Uni<List<Page>> pages = this.pageRepository.listAll();
            return pages.flatMap(found -> {
                final boolean shown = this.withPages(book, found).stream().anyMatch(dto -> dto.id().equals(id) && !dto.pages().isEmpty());
                if (shown) {
                    throw ApiErrors.conflict("address.inUse");
                }
                book.remove(address);
                return this.saved(book, AuditAction.DELETED, id.toString());
            }).replaceWithVoid();
        });
    }

    /**
     * The website's addresses replaced by {@code list} — when a website is made from a template (it has no page yet, so none shows an address); in
     * the caller's transaction.
     */
    public Uni<Void> replaceAll(final ArrayNode list) {
        final AddressBook book = new AddressBook(AddressBook.listOf(AddressBook.stored(list)), NEW_ID);
        return this.siteSettingRepository.upsert(KEY, AddressBook.stored(book.list()))
                .call(_ -> this.auditService.record(AuditAction.UPDATED, AuditEntity.SITE_SETTING, KEY))
                .invoke(() -> Log.infof("addresses of the website replaced: %d", book.list().size()))
                .replaceWithVoid();
    }

    /** The addresses of a stored setting (none without it). */
    public static AddressBook book(final SiteSetting setting) {
        final JsonNode stored = setting != null ? setting.getValue() : null;
        return new AddressBook(AddressBook.listOf(stored), NEW_ID);
    }

    /** The typed values as stored: stripped, the empty ones left out. */
    private static ObjectNode values(final AddressDto dto) {
        final ObjectNode values = JsonNodeFactory.instance.objectNode();
        for (final ContactField field : ContactField.values()) {
            final String value = TextRules.strippedOrNull(dto.value(field));
            if (value != null && !value.isEmpty()) {
                values.put(field.key(), value);
            }
        }
        return values;
    }

    private Uni<SiteSetting> saved(final AddressBook book, final AuditAction action, final String id) {
        return this.siteSettingRepository.upsert(KEY, AddressBook.stored(book.list()))
                .call(_ -> this.auditService.record(action, AuditEntity.SITE_SETTING, KEY))
                .invoke(() -> Log.infof("address %s %s", id, action.name().toLowerCase(Locale.ROOT)));
    }

    /** The address with the pages that show it, as in the list — the first one made is the main address, which contact boxes without a choice show. */
    private Uni<AddressDto> withItsPages(final AddressBook book, final ObjectNode address) {
        final Uni<List<Page>> pages = this.pageRepository.listAll();
        return pages.map(found -> toDto(book, address, pagesOf(address, this.shownOn(book, found))));
    }

    /** Each address with the pages whose contact boxes show it — a box that names none, or one that is gone, shows the main address. */
    private List<AddressDto> withPages(final AddressBook book, final List<Page> pages) {
        final Map<String, Set<UUID>> shownOn = this.shownOn(book, pages);
        final List<AddressDto> addresses = new ArrayList<>();
        for (final JsonNode address : book.list()) {
            addresses.add(toDto(book, address, pagesOf(address, shownOn)));
        }
        return addresses;
    }

    /** The id of each address shown somewhere → the pages that show it, as a draft or online. */
    private Map<String, Set<UUID>> shownOn(final AddressBook book, final List<Page> pages) {
        final Map<String, Set<UUID>> shownOn = new LinkedHashMap<>();
        for (final Page page : pages) {
            this.collect(book, page.getId(), page.getContent(), shownOn);
            this.collect(book, page.getId(), page.getPublishedContent(), shownOn);
        }
        return shownOn;
    }

    private static List<UUID> pagesOf(final JsonNode address, final Map<String, Set<UUID>> shownOn) {
        return List.copyOf(shownOn.getOrDefault(address.path(AddressBook.ID).asString(), Set.of()));
    }

    private void collect(final AddressBook book, final UUID page, final JsonNode content, final Map<String, Set<UUID>> shownOn) {
        if (content == null) {
            return;
        }
        for (final JsonNode block : content.path(BlockJson.BLOCKS)) {
            if (!ContactField.BLOCK.equals(block.path(BlockJson.TYPE).asString())) {
                continue;
            }
            final ObjectNode shown = book.shown(block.path(BlockJson.DATA).path(ContactField.ADDRESS).asString(null));
            if (shown != null) {
                shownOn.computeIfAbsent(shown.path(AddressBook.ID).asString(), _ -> new LinkedHashSet<>()).add(page);
            }
        }
    }

    private static AddressDto toDto(final AddressBook book, final JsonNode address, final List<UUID> pages) {
        return new AddressDto(UUID.fromString(address.path(AddressBook.ID).asString()), text(address, ContactField.NAME), text(address, ContactField.STREET),
                text(address, ContactField.POSTAL_CODE), text(address, ContactField.CITY), text(address, ContactField.PHONE),
                text(address, ContactField.EMAIL), address == book.main(), pages);
    }

    private static String text(final JsonNode address, final ContactField field) {
        return address.path(field.key()).asString(null);
    }
}

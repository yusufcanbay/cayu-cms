package de.cayu.cms.core.editor.boundary;

import java.util.List;

import de.cayu.cms.core.address.boundary.AddressDto;
import de.cayu.cms.core.ai.boundary.AiStatusDto;
import de.cayu.cms.core.component.control.ComponentSchema;
import de.cayu.cms.core.component.control.SiteIcons;
import de.cayu.cms.core.content.boundary.PageDto;
import de.cayu.cms.core.content.boundary.PageSummaryDto;
import de.cayu.cms.core.event.boundary.EventCategoryDto;
import de.cayu.cms.core.event.boundary.EventDto;
import de.cayu.cms.core.event.control.EventScope;
import de.cayu.cms.core.extension.control.ExtensionBlocks;
import de.cayu.cms.core.footer.boundary.FooterDto;
import de.cayu.cms.core.form.boundary.FormDto;
import de.cayu.cms.core.media.boundary.MediaDto;
import de.cayu.cms.core.review.boundary.ReviewDto;
import de.cayu.cms.core.setting.boundary.HomePageDto;
import de.cayu.cms.core.setting.boundary.SiteSettingsDto;

/**
 * Everything the editor shows around one page, in one answer (ticket #47): each part is what its own endpoint answers to the same person. {@code footer} is
 * {@code null} and {@code footerComponents} empty for people who are no admin — only an admin edits the footer.
 */
public record EditorDataDto(PageDto page, SiteSettingsDto site, HomePageDto homePage, List<PageSummaryDto> pages, List<ComponentSchema> components,
                            List<ComponentSchema> footerComponents, SiteIcons.IconSet icons, List<FormDto> forms, List<MediaDto> media, List<AddressDto> addresses,
                            List<ExtensionBlocks.Block> extensionBlocks, FooterDto footer, List<EventDto> events, List<EventCategoryDto> eventCategories,
                            EventScope eventScope, AiStatusDto ai, ReviewDto review) {
}

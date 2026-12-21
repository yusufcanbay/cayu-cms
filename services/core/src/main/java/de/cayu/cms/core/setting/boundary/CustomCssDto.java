package de.cayu.cms.core.setting.boundary;

/** Own CSS for experts (ticket #20, CustomCss): the text and whether the website uses it. */
public record CustomCssDto(String css, Boolean active) {

    /** Left out of a request or file: empty / off — Jackson 3 refuses a missing primitive, so these are wrappers, never null after this. */
    public CustomCssDto {
        css = css == null ? "" : css;
        active = Boolean.TRUE.equals(active);
    }
}

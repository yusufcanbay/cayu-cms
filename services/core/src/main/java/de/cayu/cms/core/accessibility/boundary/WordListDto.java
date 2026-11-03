package de.cayu.cms.core.accessibility.boundary;

import java.util.List;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * One list of words of a website in one language: what CaYu brings ({@code defaults}, read only), what the website adds
 * and what it does not want to hear about ({@code ignore}).
 */
public record WordListDto(List<String> defaults,
                          @NotNull @Size(max = WordListDto.MAX_WORDS) List<@NotNull @Size(min = 1, max = WordListDto.MAX_LENGTH) String> add,
                          @NotNull @Size(max = WordListDto.MAX_WORDS) List<@NotNull @Size(min = 1, max = WordListDto.MAX_LENGTH) String> ignore) {

    public static final int MAX_WORDS = 200;
    public static final int MAX_LENGTH = 60;
}

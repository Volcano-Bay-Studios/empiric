package xyz.volcanobay.empiric.api.content;

import xyz.volcanobay.empiric.core.data.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * A creative tab file in {@code data/<namespace>/creative_tabs}. See {@link CreativeTabs}.
 */
public class CreativeTabFile {

    @Data(optional = true)
    public String title;

    @Data(optional = true)
    public String fallback;

    @Data(optional = true)
    public String icon;

    @Data(optional = true)
    public String tab;

    @Data
    public List<String> items = new ArrayList<>();
}

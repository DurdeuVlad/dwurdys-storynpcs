package com.storynpcs.domain.site;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

/** Sites as JSON. */
public final class SiteSerde {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private SiteSerde() {}

    /** One that no longer changes with the other. */
    public static Site copy(Site site) {
        try {
            return MAPPER.readValue(MAPPER.writeValueAsString(site), Site.class);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Failed to copy the site " + site.getId(), e);
        }
    }
}

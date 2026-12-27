package com.storynpcs.runtime.site;

import org.jetbrains.annotations.Nullable;

/** Somebody for whom places can look different: players on the server, and NPCs. */
public interface SeesSites {

    /** Null for the world as it is. */
    @Nullable SiteView storynpcs$siteView();
}

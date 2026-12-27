package com.storynpcs.runtime.site;

import org.jetbrains.annotations.Nullable;

/** A player, who keeps what they see. */
public interface SeesSitesHere extends SeesSites {

    void storynpcs$setSiteView(@Nullable SiteView view);
}

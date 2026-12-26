package com.storynpcs.zone;

import net.minecraft.network.chat.Component;

/** Something with a zone that takes longer than a moment. */
interface ZoneJob extends AutoCloseable {

    /** For what is wrong with a zone or a place, in words for the owner. */
    final class Refused extends Exception {
        private final transient Component reason;

        Refused(Component reason) {
            super(reason.getString());
            this.reason = reason;
        }

        Component reason() { return reason; }
    }

    /** The name of the zone in this world. */
    String name();

    /** @return whether it is done */
    boolean tick() throws Exception;

    void failed(Component reason);

    @Override
    void close();
}

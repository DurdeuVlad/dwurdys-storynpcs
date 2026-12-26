package net.neoforged.neoforge.network.event;

import net.neoforged.bus.api.Event;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

public class RegisterPayloadHandlersEvent extends Event {
    private final PayloadRegistrar registrar = new PayloadRegistrar();

    public PayloadRegistrar registrar(String id) { return registrar; }
}

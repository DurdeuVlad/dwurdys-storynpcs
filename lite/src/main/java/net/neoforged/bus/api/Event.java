package net.neoforged.bus.api;

/** Stands in for NeoForge's event of the same name, see lite/README.md. */
public abstract class Event {
    private boolean canceled;

    public boolean isCanceled() { return canceled; }

    public void setCanceled(boolean canceled) { this.canceled = canceled; }
}

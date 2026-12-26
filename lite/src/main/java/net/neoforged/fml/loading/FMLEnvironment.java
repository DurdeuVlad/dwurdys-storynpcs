package net.neoforged.fml.loading;

public final class FMLEnvironment {
    public enum Dist {
        DEDICATED_SERVER;

        public boolean isClient() { return false; }
    }

    private FMLEnvironment() {}

    public static Dist getDist() { return Dist.DEDICATED_SERVER; }
}

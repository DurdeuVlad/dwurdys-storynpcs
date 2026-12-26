package net.neoforged.fml;

public record ModContainer(String version) {
    public record Info(String getVersion) {
        public String getVersion() { return getVersion; }
    }

    public Info getModInfo() { return new Info(version); }
}

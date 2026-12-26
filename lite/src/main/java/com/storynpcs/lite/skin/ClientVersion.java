package com.storynpcs.lite.skin;

import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;

/** Which game a player runs, when ViaVersion lets other versions in. */
final class ClientVersion {
    /** Minecraft 1.21.9, the first game that can show a picture from a pack on somebody's body. */
    private static final int FIRST_WITH_PACK_SKINS = 773;

    private ClientVersion() {}

    static boolean showsPackSkins(UUID player) {
        Plugin via = Bukkit.getPluginManager().getPlugin("ViaVersion");
        if (via == null || !via.isEnabled()) return true;
        try {
            ClassLoader loader = via.getClass().getClassLoader();
            Object api = Class.forName("com.viaversion.viaversion.api.Via", true, loader).getMethod("getAPI").invoke(null);
            int version = (int) Class.forName("com.viaversion.viaversion.api.ViaAPI", true, loader)
                    .getMethod("getPlayerVersion", UUID.class).invoke(api, player);
            return version < 0 || version >= FIRST_WITH_PACK_SKINS;
        } catch (ReflectiveOperationException e) {
            return true;
        }
    }
}

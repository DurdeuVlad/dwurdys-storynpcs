package com.storynpcs.migration.cnpc;

/**
 * One item stack from a CustomNPCs file.
 *
 * @param data  name, enchantments and so on, as {@code NpcItemStack.components}
 *              holds them; blank for a plain item
 * @param known whether a mod or Minecraft on this server has the item
 */
public record CnpcItem(String id, int count, String data, boolean known) {

    public CnpcItem withCount(int newCount) {
        return new CnpcItem(id, newCount, data, known);
    }

    public CnpcItem plain() {
        return new CnpcItem(id, count, "", known);
    }

    boolean sameItem(CnpcItem other) {
        return id.equals(other.id) && data.equals(other.data);
    }
}

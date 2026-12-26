package net.neoforged.neoforge.attachment;

/** Nothing on Paper is one of these. {@code StoryNpcsAccess} finds the mod in another way. */
public interface IAttachmentHolder {
    <T> T setData(Object type, T value);
}

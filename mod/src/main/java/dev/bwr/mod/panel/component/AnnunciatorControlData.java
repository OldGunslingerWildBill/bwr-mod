package dev.bwr.mod.panel.component;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;

/**
 * Annunciator control module configuration: the annunciator group its ACK and RESET buttons act on, and the annunciator
 * panels it is linked to with the Networking Wrench ({@link BoardLinks}). No latched state: every button is 1 only while
 * held. The group is saved only when it is not 1 and the links only when there are some, so a module at the defaults saves
 * nothing.
 */
public final class AnnunciatorControlData extends ComponentData implements BoardLinks.Holder {
    public int group = AnnunciatorData.MIN_GROUP;
    private final BoardLinks boards = new BoardLinks();

    @Override
    public BoardLinks boardLinks() {
        return boards;
    }

    @Override
    public void save(CompoundTag tag) {
        if (group != AnnunciatorData.MIN_GROUP) {
            tag.putInt("AnnGroup", group);
        }
        boards.save(tag);
    }

    @Override
    public void load(CompoundTag tag) {
        group = tag.contains("AnnGroup", Tag.TAG_ANY_NUMERIC)
                ? Math.max(AnnunciatorData.MIN_GROUP, Math.min(AnnunciatorData.MAX_GROUP, tag.getInt("AnnGroup")))
                : AnnunciatorData.MIN_GROUP;
        boards.load(tag);
    }
}

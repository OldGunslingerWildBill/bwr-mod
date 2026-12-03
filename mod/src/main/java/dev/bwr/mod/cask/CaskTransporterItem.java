package dev.bwr.mod.cask;

import dev.bwr.mod.text.BwrText;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** The cask transporter as an item: used on the ground it stands there, facing the way the player faces (to the nearest compass point). */
public class CaskTransporterItem extends Item {
    public CaskTransporterItem(Properties properties) {
        super(properties.stacksTo(1));
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        var level = context.getLevel();
        if (level.isClientSide()) {
            return InteractionResult.SUCCESS;
        }
        BlockPos at = context.getClickedPos().relative(context.getClickedFace());
        Direction heading = context.getPlayer() == null ? Direction.NORTH : context.getPlayer().getDirection();
        boolean alongX = heading.getAxis() == Direction.Axis.X;
        double w = alongX ? CaskTransporterEntity.LENGTH : CaskTransporterEntity.WIDTH, d = alongX ? CaskTransporterEntity.WIDTH : CaskTransporterEntity.LENGTH;
        double y = context.getClickedFace() == Direction.UP ? context.getClickedPos().getY() + 1.0 : at.getY();
        Vec3 centre = new Vec3(at.getX() + 0.5, y, at.getZ() + 0.5);
        AABB box = new AABB(centre.x - w / 2, y + 0.01, centre.z - d / 2, centre.x + w / 2, y + CaskTransporterEntity.DECK, centre.z + d / 2);
        if (!level.noCollision(box)) {
            if (context.getPlayer() != null) {
                context.getPlayer().displayClientMessage(BwrText.tr("status.bwr.cask_transporter.no_room", "There is no room for the transporter here: it needs a clear 4 x 7 m."), true);
            }
            return InteractionResult.FAIL;
        }
        CaskTransporterEntity.spawn(level, centre, heading);
        if (context.getPlayer() == null || !context.getPlayer().getAbilities().instabuild) {
            context.getItemInHand().shrink(1);
        }
        return InteractionResult.CONSUME;
    }
}

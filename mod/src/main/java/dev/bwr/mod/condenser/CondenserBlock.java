package dev.bwr.mod.condenser;

import com.mojang.serialization.MapCodec;
import dev.bwr.mod.registry.BwrBlockEntities;
import dev.bwr.mod.steam.SteamLinePort;
import net.minecraft.core.*;
import net.minecraft.server.level.*;
import net.minecraft.util.*;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.*;
import java.util.Locale;

/** One placeable closed condenser. Only the foundation controller ticks or renders. */
public class CondenserBlock extends BaseEntityBlock implements SteamLinePort {
    public enum Port implements StringRepresentable {
        NONE,BYPASS,COLD,HOT,CONDENSATE,MAKEUP;
        @Override public String getSerializedName(){return name().toLowerCase(Locale.ROOT);}
        public boolean water(){return this==COLD||this==HOT||this==CONDENSATE||this==MAKEUP;}
        public boolean inlet(){return this==COLD||this==MAKEUP;}
    }
    public static final DirectionProperty FACING=BlockStateProperties.HORIZONTAL_FACING;
    public static final BooleanProperty CONTROLLER=BooleanProperty.create("controller");
    public static final EnumProperty<Port> PORT=EnumProperty.create("port",Port.class);
    /**
     * Heater cascade inlets (a66). A steam line that ends against any outer face of a shell cell that is not one of the modelled ports
     * makes that face a cascade inlet: the cell remembers it here, the line joins it, and a nozzle is drawn where it meets the shell.
     * The line has to end there, coming straight at the face: one that runs along the shell, turns beside it or tees off there is not
     * a cascade line and joins nothing. Only the feedwater heating machines send anything in through an inlet (what the last heater
     * passes on, which goes to the hotwell with the energy it has left); it is not a steam dump for a vessel's line.
     * False in every older save.
     */
    public static final java.util.Map<Direction,BooleanProperty> DRAIN_INLET=drainProperties();
    private static java.util.Map<Direction,BooleanProperty> drainProperties(){
        var m=new java.util.EnumMap<Direction,BooleanProperty>(Direction.class);
        for(Direction d:Direction.values())m.put(d,BooleanProperty.create("drain_"+d.getName()));
        return java.util.Collections.unmodifiableMap(m);
    }
    /** True when {@code side} of this cell is a heater cascade inlet. */
    public static boolean drainInlet(BlockState s,Direction side){return side!=null&&s.getBlock() instanceof CondenserBlock&&s.getValue(DRAIN_INLET.get(side));}
    /** The cell's state with a cascade inlet on every face a steam line ends on. Port cells keep their one modelled flange. */
    public static BlockState withDrainInlets(BlockGetter l,BlockPos p,BlockState s){
        for(Direction d:Direction.values())s=s.setValue(DRAIN_INLET.get(d),s.getValue(PORT)==Port.NONE&&pipeEndsOn(l.getBlockState(p.relative(d)),d));
        return s;
    }
    /** True when {@code pipe}, the block on side {@code d} of a shell cell, is a steam line that ends on the cell: its only other connection, if it has one, runs straight away from the face. */
    private static boolean pipeEndsOn(BlockState pipe,Direction d){
        if(!pipe.is(dev.bwr.mod.registry.BwrBlocks.PRESSURISED_TUBE.get()))return false;
        for(Direction other:Direction.values())if(other.getAxis()!=d.getAxis()&&pipe.getValue(PipeBlock.PROPERTY_BY_DIRECTION.get(other)))return false;
        return true;
    }
    @Override protected BlockState updateShape(BlockState s,Direction d,BlockState neighbour,LevelAccessor l,BlockPos p,BlockPos neighbourPos){
        return s.setValue(DRAIN_INLET.get(d),s.getValue(PORT)==Port.NONE&&pipeEndsOn(neighbour,d));
    }
    @Override protected void onPlace(BlockState s,Level l,BlockPos p,BlockState old,boolean moving){
        super.onPlace(s,l,p,old,moving);
        // A cascade inlet that appears or goes changes what the pipe graphs see at this cell.
        if(!l.isClientSide()&&old.is(this)&&old!=s)l.invalidateCapabilities(p);
    }
    public static final MapCodec<CondenserBlock> CODEC=simpleCodec(CondenserBlock::new);
    private static final ThreadLocal<Boolean> REMOVING=ThreadLocal.withInitial(()->false);
    public CondenserBlock(Properties properties){
        super(properties.noOcclusion().pushReaction(PushReaction.BLOCK));
        var state=stateDefinition.any().setValue(FACING,Direction.NORTH).setValue(CONTROLLER,true).setValue(PORT,Port.NONE);
        for(var property:DRAIN_INLET.values())state=state.setValue(property,false);
        registerDefaultState(state);
    }
    @Override protected MapCodec<? extends BaseEntityBlock> codec(){return CODEC;}
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){b.add(FACING,CONTROLLER,PORT);for(Direction d:Direction.values())b.add(DRAIN_INLET.get(d));}
    @Override protected RenderShape getRenderShape(BlockState s){return s.getValue(CONTROLLER)?RenderShape.ENTITYBLOCK_ANIMATED:RenderShape.INVISIBLE;}
    public static Direction portFace(BlockState s){return switch(s.getValue(PORT)){
        case BYPASS->s.getValue(FACING);case CONDENSATE->s.getValue(FACING).getOpposite();
        case MAKEUP->s.getValue(FACING).getCounterClockWise();default->Direction.DOWN;};}
    @Override public boolean acceptsSteamLineOn(BlockState s,Direction side){return s.getValue(PORT)==Port.BYPASS&&side==portFace(s)||drainInlet(s,side);}
    public static boolean acceptsWater(BlockState s,Direction side){return s.getBlock() instanceof CondenserBlock&&s.getValue(PORT).water()&&side==portFace(s);}
    @Override public BlockEntity newBlockEntity(BlockPos p,BlockState s){return new CondenserBlockEntity(p,s);}
    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level l,BlockState s,BlockEntityType<T> type){
        return l.isClientSide()||!s.getValue(CONTROLLER)?null:dev.bwr.mod.TickProbe.wrap(createTickerHelper(type,BwrBlockEntities.CONDENSER.get(),CondenserBlockEntity::serverTick));
    }
    @Override public BlockState getStateForPlacement(BlockPlaceContext ctx){
        ctx=CondenserPlacement.align(ctx);
        if(!CondenserPlacement.anchorReady(ctx))return null;
        var state=defaultBlockState().setValue(FACING,ctx.getHorizontalDirection().getOpposite());
        return canPlaceAt(ctx.getLevel(),ctx.getPlayer(),ctx.getClickedPos(),state.getValue(FACING))?state:null;
    }
    public static boolean canPlaceAt(Level level,Player player,BlockPos root,Direction facing){
        // BlockItem also checks the controller block before its BE exists,
        // when its fallback collision shape is a full cube. Match that check
        // so the preview cannot promise placement through an entity at root.
        if(!level.isUnobstructed(null,Shapes.block().move(root.getX(),root.getY(),root.getZ())))return false;
        var layout=CondenserLayout.INSTANCE;
        for(var cell:layout.cells){
            var p=layout.world(root,facing,cell);
            if(!level.isLoaded(p)||!dev.bwr.mod.world.AssemblyAccess.permitted(level,player,p)||level.isOutsideBuildHeight(p)||!level.getWorldBorder().isWithinBounds(p)
                    ||!level.getBlockState(p).canBeReplaced()||!level.isUnobstructed(null,cell.shape(facing).move(p.getX(),p.getY(),p.getZ())))return false;
        }
        return true;
    }
    public BlockState cellState(BlockState root,CondenserLayout.Cell cell){
        var s=root.setValue(CONTROLLER,cell.index()==CondenserLayout.INSTANCE.controllerIndex()).setValue(PORT,cell.role());
        for(var property:DRAIN_INLET.values())s=s.setValue(property,false);
        return s;
    }
    @Override public void setPlacedBy(Level l,BlockPos root,BlockState state,LivingEntity who,ItemStack stack){
        if(l.isClientSide()||!state.getValue(CONTROLLER)||!(l.getBlockEntity(root) instanceof CondenserBlockEntity owner))return;
        var layout=CondenserLayout.INSTANCE;
        // Recheck before any writes; a failed placement never removes another block.
        for(var cell:layout.cells){var p=layout.world(root,state.getValue(FACING),cell);
            if(!dev.bwr.mod.world.AssemblyAccess.permitted(l,who,p)||!p.equals(root)&&(!l.isLoaded(p)||!l.getBlockState(p).canBeReplaced())){dev.bwr.mod.world.AssemblyAccess.refusePlacement(l,root,who,stack);return;}}
        owner.forming=true;
        for(var cell:layout.cells){var p=layout.world(root,state.getValue(FACING),cell);if(p.equals(root))continue;
            if(!l.setBlock(p,cellState(state,cell),Block.UPDATE_CLIENTS)||!(l.getBlockEntity(p) instanceof CondenserBlockEntity part)){dev.bwr.mod.world.AssemblyAccess.refusePlacement(l,root,who,stack);return;}
            part.bind(owner,cell.index());l.sendBlockUpdated(p,l.getBlockState(p),l.getBlockState(p),Block.UPDATE_CLIENTS);
        }
        // Steam lines that already ended on the shell.
        for(var cell:layout.cells){var p=layout.world(root,state.getValue(FACING),cell);var now=l.getBlockState(p);
            if(now.is(this)){var with=withDrainInlets(l,p,now);if(with!=now)l.setBlock(p,with,Block.UPDATE_CLIENTS);}}
        owner.forming=false;owner.structureDirty=true;owner.setChanged();
        for(var port:layout.ports){var p=layout.world(root,state.getValue(FACING),port);l.invalidateCapabilities(p);l.updateNeighborsAt(p,this);}
    }
    @Override protected VoxelShape getShape(BlockState s,BlockGetter l,BlockPos p,CollisionContext c){
        if(l.getBlockEntity(p) instanceof CondenserBlockEntity be){var cell=be.layout().cell(be.cellIndex());if(cell!=null)return cell.shape(s.getValue(FACING));}
        return Shapes.block();
    }
    @Override protected InteractionResult useWithoutItem(BlockState s,Level l,BlockPos p,Player player,BlockHitResult hit){
        if(player instanceof ServerPlayer sp && l.getBlockEntity(p) instanceof CondenserBlockEntity cell && cell.owner()!=null)
            dev.bwr.mod.gui.CondenserMenu.open(sp,cell.owner().getBlockPos(),p);
        return InteractionResult.sidedSuccess(l.isClientSide());
    }
    @Override protected BlockState rotate(BlockState s,Rotation r){
        var out=s.setValue(FACING,r.rotate(s.getValue(FACING)));
        for(Direction d:Direction.values())out=out.setValue(DRAIN_INLET.get(r.rotate(d)),s.getValue(DRAIN_INLET.get(d)));
        return out;
    }
    @Override protected BlockState mirror(BlockState s,Mirror m){return s.rotate(m.getRotation(s.getValue(FACING)));}
    @Override protected void tick(BlockState s,ServerLevel l,BlockPos p,RandomSource random){
        if(l.getBlockEntity(p) instanceof CondenserBlockEntity cell && !s.getValue(CONTROLLER)){
            if(!l.isLoaded(cell.root())){l.scheduleTick(p,this,100);return;}
            if(cell.owner()==null)l.removeBlock(p,false);
        }
    }
    @Override public BlockState playerWillDestroy(Level l,BlockPos p,BlockState s,Player player){
        if(!l.isClientSide()&&!s.getValue(CONTROLLER)&&!player.isCreative()&&player.hasCorrectToolForDrops(s)
                &&l.getBlockEntity(p) instanceof CondenserBlockEntity part && part.owner()!=null){
            var owner=part.owner();Block.dropResources(owner.getBlockState(),l,owner.getBlockPos(),owner,player,player.getMainHandItem());
        }
        return super.playerWillDestroy(l,p,s,player);
    }
    @Override protected void onRemove(BlockState s,Level l,BlockPos p,BlockState replacement,boolean moving){
        CondenserBlockEntity owner=l.getBlockEntity(p) instanceof CondenserBlockEntity part?part.owner():null;
        super.onRemove(s,l,p,replacement,moving);l.invalidateCapabilities(p);
        if(l.isClientSide()||replacement.is(this)||REMOVING.get()||owner==null)return;
        REMOVING.set(true);
        try{for(var cell:owner.layout().cells){var other=owner.layout().world(owner.getBlockPos(),owner.getBlockState().getValue(FACING),cell);
            if(!other.equals(p)&&l.isLoaded(other)&&l.getBlockEntity(other) instanceof CondenserBlockEntity be&&be.matches(owner))l.removeBlock(other,false);
        }}finally{REMOVING.set(false);}
    }
}

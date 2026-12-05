package dev.bwr.mod.suppression;

import dev.bwr.mod.text.BwrText;

import dev.bwr.mod.eccs.AssemblyPlumbing;
import dev.bwr.mod.registry.BwrBlocks;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluids;
import java.util.*;
import net.minecraft.network.chat.Component;

/** Player-built concrete tank; existing open basins remain compatible. Surveys never alter blocks. */
public final class ConcreteBasin {
    /** Solid-box basin sizes, and the larger ring (hollow rectangle) pool: a ring around a reactor pit is wide. */
    public static final int BOX_MAX_SPAN = 25, RING_MAX_SPAN = 33, RING_MIN_SPAN = 7;
    /**
     * {@code innerMin}/{@code innerMax} are the corner blocks of the inner wall of a ring pool (the dry pit lies inside
     * them), or null for a solid box. {@code cells} and {@code water} never include the inner wall or the pit.
     */
    public record Layout(BlockPos min,BlockPos max,LongOpenHashSet cells,LongOpenHashSet water,
                         Set<BlockPos> ports,boolean enclosed,Component problemText,BlockPos innerMin,BlockPos innerMax) {
        public Layout(BlockPos min,BlockPos max,LongOpenHashSet cells,LongOpenHashSet water,
                      Set<BlockPos> ports,boolean enclosed,Component problemText) {
            this(min,max,cells,water,ports,enclosed,problemText,null,null);
        }
        public String problem() { return problemText == null ? null : BwrText.english(problemText); }
        public int volume() { return cells.size(); }
        public boolean isRing() { return innerMin != null; }
        /** Whether the column at x,z is inside the outer walls and not inside the inner wall or the pit. */
        public boolean overWater(int x,int z) {
            if(x<=min.getX()||x>=max.getX()||z<=min.getZ()||z>=max.getZ())return false;
            return innerMin==null||x<innerMin.getX()||x>innerMax.getX()||z<innerMin.getZ()||z>innerMax.getZ();
        }
        /** Free-surface area in m2 at one metre per block: the ring's footprint for a ring pool. */
        public double surfaceArea() {
            double w=max.getX()-min.getX()-1,d=max.getZ()-min.getZ()-1;
            return isRing()?w*d-(double)(innerMax.getX()-innerMin.getX()+1)*(innerMax.getZ()-innerMin.getZ()+1):w*d;
        }
        /** Length of wall face the water touches: the outer walls, plus the inner wall's outside for a ring. */
        public double wettedPerimeter() {
            double w=max.getX()-min.getX()-1,d=max.getZ()-min.getZ()-1;
            double perimeter=2*(w+d);
            if(isRing())perimeter+=2*((innerMax.getX()-innerMin.getX()+1)+(innerMax.getZ()-innerMin.getZ()+1));
            return perimeter;
        }
    }
    public static boolean shell(BlockState s) {
        return s.is(BwrBlocks.SUPPRESSION_POOL_WALL.get())||s.is(BwrBlocks.SUPPRESSION_POOL_CONTROLLER.get())
                ||s.getBlock() instanceof SuppressionPoolPortBlock||s.getBlock() instanceof SuppressionPoolSteamPortBlock;
    }
    public static void changed(Level level,BlockPos at,boolean broken) {
        if(level.isClientSide())return;
        for(var pool:AssemblyPlumbing.nearby(level,at,SuppressionPoolBlockEntity.class)) {
            if(pool.isConcreteBasin()&&!pool.touchesConcreteBounds(at))continue;
            if(broken&&pool.isConcreteBasin())pool.invalidateConcrete();else pool.markStructureDirty();
        }
    }
    public static Layout inspect(Level level,BlockPos controller,boolean required,boolean wasEnclosed) {
        var queue=new ArrayDeque<BlockPos>();var seen=new HashSet<BlockPos>();var ports=new HashSet<BlockPos>();
        queue.add(controller);seen.add(controller);
        BlockPos min=controller,max=controller;boolean missing=false;
        while(!queue.isEmpty()) {
            var p=queue.remove();var s=level.getBlockState(p);
            if(s.getBlock() instanceof SuppressionPoolPortBlock||s.getBlock() instanceof SuppressionPoolSteamPortBlock)ports.add(p);
            min=new BlockPos(Math.min(min.getX(),p.getX()),Math.min(min.getY(),p.getY()),Math.min(min.getZ(),p.getZ()));
            max=new BlockPos(Math.max(max.getX(),p.getX()),Math.max(max.getY(),p.getY()),Math.max(max.getZ(),p.getZ()));
            if(seen.size()>12288)return failure(min, max, ports, BwrText.tr("status.bwr.concrete_basin.concrete_basin_shell_is_too_large", "Concrete basin shell is too large."));
            for(Direction d:Direction.values()) {
                var n=p.relative(d);if(!level.isLoaded(n)){missing=true;continue;}
                if(shell(level.getBlockState(n))&&seen.add(n))queue.add(n);
            }
        }
        // Adding a dedicated water port opts an old dug basin into concrete-shell validation.
        if(ports.isEmpty()&&!required)return null;
        if(missing)return failure(min, max, ports, BwrText.tr(
                "status.bwr.concrete_basin.concrete_basin_is_waiting_for_its_chunks_to",
                "Concrete basin is waiting for its chunks to load."));
        int w=max.getX()-min.getX()+1,h=max.getY()-min.getY()+1,d=max.getZ()-min.getZ()+1;
        // A solid box has nothing of the shell inside it. Wall blocks standing in the interior, forming at least a
        // 3 x 3 rectangle, make a ring pool: the inner rectangle's walls enclose a dry pit that is not part of the pool.
        int rx0=Integer.MAX_VALUE,rx1=Integer.MIN_VALUE,rz0=Integer.MAX_VALUE,rz1=Integer.MIN_VALUE;
        boolean anyInner=false;
        if(w<=RING_MAX_SPAN&&d<=RING_MAX_SPAN&&w>=RING_MIN_SPAN&&d>=RING_MIN_SPAN&&h>=4&&h<=16) {
            for(int y=min.getY()+1;y<max.getY();y++)for(int x=min.getX()+1;x<max.getX();x++)for(int z=min.getZ()+1;z<max.getZ();z++) {
                var p=new BlockPos(x,y,z);
                if(!level.isLoaded(p))return failure(min, max, ports, BwrText.tr(
                        "status.bwr.concrete_basin.concrete_basin_is_waiting_for_its_chunks_to",
                        "Concrete basin is waiting for its chunks to load."));
                if(shell(level.getBlockState(p))) {
                    anyInner=true;rx0=Math.min(rx0,x);rx1=Math.max(rx1,x);rz0=Math.min(rz0,z);rz1=Math.max(rz1,z);
                }
            }
        }
        boolean ring=anyInner&&rx1-rx0>=2&&rz1-rz0>=2;
        if(ring) {
            if(rx0<min.getX()+2||rx1>max.getX()-2||rz0<min.getZ()+2||rz1>max.getZ()-2)return failure(min, max, ports, BwrText.tr(
                    "status.bwr.concrete_basin.the_inner_wall_must_stand_at_least_two_blocks",
                    "The inner wall must stand at least two blocks inside the outer wall, leaving a ring of water at least one block wide."));
        } else if(w<5||w>BOX_MAX_SPAN||d<5||d>BOX_MAX_SPAN||h<4||h>16)return failure(min, max, ports, BwrText.tr(
                "status.bwr.concrete_basin.build_a_concrete_tank_width_depth_5_25",
                "Build a concrete tank: width/depth 5-25 and height 4-16 blocks."));
        if(ring&&(w<RING_MIN_SPAN||w>RING_MAX_SPAN||d<RING_MIN_SPAN||d>RING_MAX_SPAN||h<4||h>16))return failure(min, max, ports, BwrText.tr(
                "status.bwr.concrete_basin.build_a_ring_pool_outer_width_depth_7_33",
                "Build a ring pool: outer width/depth 7-33 and height 4-16 blocks."));
        boolean enclosed=wasEnclosed||ports.stream().anyMatch(p->level.getBlockState(p).getBlock() instanceof SuppressionPoolSteamPortBlock);
        for(int x=min.getX()+1;x<max.getX();x++)for(int z=min.getZ()+1;z<max.getZ();z++) {
            // Over a ring pool only the roof of the ring counts: the inner wall may stand flush with the rim, and a pit may be open.
            if(ring&&x>=rx0&&x<=rx1&&z>=rz0&&z<=rz1)continue;
            if(shell(level.getBlockState(new BlockPos(x,max.getY(),z))))enclosed=true;
        }
        var cells=new LongOpenHashSet();var water=new LongOpenHashSet();int controllers=0;
        for(var p:BlockPos.betweenClosed(min,max)) {
            if(!level.isLoaded(p))return failure(min, max, ports, BwrText.tr(
                    "status.bwr.concrete_basin.concrete_basin_is_waiting_for_its_chunks_to",
                    "Concrete basin is waiting for its chunks to load."));
            var s=level.getBlockState(p);
            boolean wall=p.getX()==min.getX()||p.getX()==max.getX()||p.getZ()==min.getZ()||p.getZ()==max.getZ();
            boolean inRect=ring&&p.getX()>=rx0&&p.getX()<=rx1&&p.getZ()>=rz0&&p.getZ()<=rz1;
            boolean pit=inRect&&p.getX()>rx0&&p.getX()<rx1&&p.getZ()>rz0&&p.getZ()<rz1;
            boolean innerWall=inRect&&!pit;
            // The pit is the player's: reactor, piping and anything else. It is not surveyed and not part of the pool.
            if(pit)continue;
            if(innerWall&&p.getY()==max.getY()&&!enclosed)continue; // an open ring may end its inner wall flush with the rim
            boolean innerWallBlock=innerWall&&p.getY()>min.getY()&&p.getY()<max.getY();
            if(wall||p.getY()==min.getY()||enclosed&&p.getY()==max.getY()||innerWallBlock) {
                if(!shell(s))return failure(min, max, ports, innerWallBlock
                        ?BwrText.tr("status.bwr.concrete_basin.complete_the_inner_wall_loop_around_the_pit",
                                "Complete the inner wall loop around the pit; missing wall at %s",p.toShortString())
                        :BwrText.tr(
                        "status.bwr.concrete_basin.complete_the_concrete_floor_four_walls_and_roof",
                        "Complete the concrete floor, four walls and roof; missing shell at %s",
                        p.toShortString()));
                if(s.is(BwrBlocks.SUPPRESSION_POOL_CONTROLLER.get()))controllers++;
                if(s.getBlock() instanceof SuppressionPoolPortBlock||s.getBlock() instanceof SuppressionPoolSteamPortBlock) {
                    Direction face=s.getValue(SuppressionPoolPortBlock.FACING);var n=p.relative(face);
                    boolean badY=p.getY()==min.getY()||p.getY()==max.getY();
                    boolean bad;
                    if(wall||!ring)bad=!wall||badY
                            ||n.getX()>=min.getX()&&n.getX()<=max.getX()&&n.getZ()>=min.getZ()&&n.getZ()<=max.getZ();
                    else // an inner-wall port must open into the pit
                        bad=badY||!(n.getX()>rx0&&n.getX()<rx1&&n.getZ()>rz0&&n.getZ()<rz1);
                    if(bad)return failure(min, max, ports, ring?BwrText.tr(
                                "status.bwr.concrete_basin.ring_ports_must_face_outward_on_the_outer_wall_or_into_the_pit",
                                "Ports must face outward on the outer wall, or into the pit on the inner wall, below the roof and above the floor.")
                            :BwrText.tr(
                                "status.bwr.concrete_basin.ports_must_face_outward_on_a_side_wall",
                                "Ports must face outward on a side wall, below the roof and above the floor."));
                }
            } else {
                // the block's own fluid: the pool's metered water is water to the game (VesselSolid) but is no water block
                boolean source=s.getFluidState().is(Fluids.WATER)&&s.getFluidState().isSource();
                boolean hardware=s.is(BwrBlocks.SUPPRESSION_POOL_QUENCHER.get())||s.is(BwrBlocks.PRESSURISED_TUBE.get());
                if(!s.isAir()&&!source&&!hardware)return failure(min, max, ports, BwrText.tr("status.bwr.concrete_basin.clear_the_basin_interior_at", "Clear the basin interior at %s" , p.toShortString()));
                if(p.getY()<max.getY()) {cells.add(p.asLong());if(source)water.add(p.asLong());}
            }
        }
        if(controllers!=1)return failure(min, max, ports, BwrText.tr(
                "status.bwr.concrete_basin.use_exactly_one_controller_in_the_concrete_basin",
                "Use exactly one controller in the concrete basin shell."));
        if(cells.size()<64)return failure(min, max, ports, BwrText.tr(
                "status.bwr.concrete_basin.concrete_basin_needs_at_least_64_interior_water",
                "Concrete basin needs at least 64 interior water spaces below the rim."));
        return new Layout(min,max,cells,water,Set.copyOf(ports),enclosed,null,
                ring?new BlockPos(rx0,min.getY()+1,rz0):null,ring?new BlockPos(rx1,max.getY()-1,rz1):null);
    }
    private static Layout failure(BlockPos min,BlockPos max,Set<BlockPos> ports,Component error) {
        return new Layout(min,max,new LongOpenHashSet(),new LongOpenHashSet(),Set.copyOf(ports),false,error);
    }
}

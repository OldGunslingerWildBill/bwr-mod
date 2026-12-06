package dev.bwr.mod.eccs;

import dev.bwr.mod.reactor.ReactorControllerBlockEntity;
import dev.bwr.mod.reactor.RpvSteamOutletBlockEntity;
import dev.bwr.mod.registry.BwrBlocks;
import dev.bwr.mod.steam.MainSteamIsolationValveBlockEntity;
import dev.bwr.mod.steam.SteamLineNetwork;
import dev.bwr.mod.suppression.SuppressionPoolBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import java.util.*;

/** Bounded, loaded-chunk-only routing from an individual process flange. */
public final class AssemblyPlumbing {
    private AssemblyPlumbing() {}
    public record Line(List<BlockPos> ends, Set<BlockPos> nodes, boolean valid, double opening) {}

    /** Compatibility facade; persistent geometry now belongs to PipeTopology. */
    public static final class Cache {
        private final EnumMap<AssemblyPort,Object> graphs=new EnumMap<>(AssemblyPort.class);
        private final EnumMap<AssemblyPort,Line> waterLines=new EnumMap<>(AssemblyPort.class);
        private final EnumMap<AssemblyPort,Boolean> dynamicWater=new EnumMap<>(AssemblyPort.class);
        private long rebuilds;
        public Line trace(Level level,BlockPos root,BlockState state,AssemblyPort role) {
            var block=(ProcessAssembly)state.getBlock();
            if(!block.hasPort(role))return new Line(List.of(),Set.of(),false,0);
            var graph=dev.bwr.mod.piping.PipeTopology.get(level,block.portPosition(root,state,role),block.portFace(state,role),role.isSteam(),false);
            if(graphs.put(role,graph)!=graph){
                rebuilds++;
                waterLines.remove(role);
                dynamicWater.put(role,!role.isSteam()&&graph.edges().keySet().stream().anyMatch(node ->
                        node.state()!=null && (node.state().getBlock()
                                instanceof dev.bwr.mod.containment.ContainmentPenetrationBlock
                                || node.state().getBlock() instanceof dev.bwr.mod.water.MotorOperatedWaterValveBlock
                                || node.state().getBlock() instanceof dev.bwr.mod.heating.HeatingEquipmentBlock)));
            }
            if(!role.isSteam()&&!dynamicWater.getOrDefault(role,false)&&waterLines.containsKey(role))
                return waterLines.get(role);
            var line=AssemblyPlumbing.trace(level,root,state,role);
            if(!role.isSteam()&&!dynamicWater.getOrDefault(role,false))waterLines.put(role,line);
            return line;
        }
        public long rebuildCount(){return rebuilds;}
    }
    public static boolean isWaterEndpoint(BlockState state) {
        return state.getBlock() instanceof dev.bwr.mod.reactor.RpvWaterInjectionPortBlock
                || state.getBlock() instanceof dev.bwr.mod.suppression.SuppressionPoolPortBlock
                || state.getBlock() instanceof dev.bwr.mod.suppression.RhrHeatExchangerBlock
                || state.getBlock() instanceof dev.bwr.mod.containment.ContainmentSprayHeaderBlock
                || state.is(BwrBlocks.CONDENSATE_STORAGE_TANK.get())
                || state.is(BwrBlocks.SUPPRESSION_POOL_CONTROLLER.get());
    }
    private static boolean conduit(BlockState s, AssemblyPort role) {
        return role.isSteam() ? s.is(BwrBlocks.PRESSURISED_TUBE.get()) || s.is(BwrBlocks.MSIV.get()) || s.getBlock() instanceof dev.bwr.mod.steam.TurbineValveBlock
                : s.is(BwrBlocks.HIGH_PRESSURE_WATER_PIPE.get());
    }
    private static boolean accepts(BlockState s, Direction face, AssemblyPort role) {
        return role.isSteam() ? SteamLineNetwork.acceptsLineOn(s, face)
                : dev.bwr.mod.water.WaterLineNetwork.acceptsLineOn(s, face);
    }
    public static Line trace(Level level,BlockPos root,BlockState state,AssemblyPort role) {
        ProcessAssembly block=(ProcessAssembly)state.getBlock();
        boolean jet=state.getBlock() instanceof dev.bwr.mod.flow.JetPumpBlock;
        if(!block.hasPort(role))return new Line(List.of(),Set.of(),false,0);
        var start=block.portPosition(root,state,role);
        var graph=dev.bwr.mod.piping.PipeTopology.get(level,start,block.portFace(state,role),role.isSteam(),false);
        if(graph.truncated())return new Line(List.of(),graph.cells(),false,0);
        // A water line is full-bore unless a motor-operated valve is on it: then its flow is the most open route's opening.
        boolean throttled=!role.isSteam()&&graph.edges().keySet().stream().anyMatch(node ->
                node.state()!=null&&node.state().getBlock() instanceof dev.bwr.mod.water.MotorOperatedWaterValveBlock);
        var ends=new LinkedHashSet<BlockPos>();boolean valid=true;double opening=role.isSteam()||throttled?0:1;
        // A feedwater heater is in the line: the water goes in at one flange and out at the other, so the line goes on from there.
        var routes=new ArrayList<>(dev.bwr.mod.piping.PipeTopology.routes(level,graph));
        if(!role.isSteam()&&!jet) {
            var through=new ArrayList<dev.bwr.mod.heating.HeatingPlumbing.End>();
            for(var route:routes) {
                var node=route.node();
                if(node.kind()==dev.bwr.mod.piping.PipeTopology.Kind.END&&route.opening()>0&&node.state().getBlock() instanceof dev.bwr.mod.heating.HeatingEquipmentBlock machine) {
                    var other=machine.passThrough(node.pos(),node.state(),node.face());
                    if(other!=null) through.addAll(dev.bwr.mod.heating.HeatingPlumbing.ends(level,other.pos(),other.face(),false,machine.root(node.pos(),node.state())));
                }
            }
            if(!through.isEmpty())opening=0; // beyond a heater the line's opening is what the valves past it allow
            for(var e:through) if(!(e.state().getBlock() instanceof dev.bwr.mod.heating.HeatingEquipmentBlock))
                routes.add(new dev.bwr.mod.piping.PipeTopology.Route(new dev.bwr.mod.piping.PipeTopology.Node(e.pos(),e.face(),dev.bwr.mod.piping.PipeTopology.Kind.END,e.state()),e.opening(),List.of()));
        }
        for(var route:routes) {
            var node=route.node();if(node.kind()!=dev.bwr.mod.piping.PipeTopology.Kind.END||route.opening()<=0)continue;
            var next=node.pos();var s=node.state();
            if(s.getBlock() instanceof dev.bwr.mod.heating.HeatingEquipmentBlock)continue;
            if(s.getBlock() instanceof dev.bwr.mod.suppression.RhrHeatExchangerBlock) {
                // The exchanger's tube inlet; the end is its controller, the cell that holds the block entity.
                if(role==AssemblyPort.WATER_DISCHARGE&&dev.bwr.mod.suppression.RhrHeatExchangerBlock.portOf(s,node.face())==dev.bwr.mod.suppression.RhrHeatExchangerBlock.HxPort.TUBE_IN)
                    ends.add(dev.bwr.mod.suppression.RhrHeatExchangerBlock.rootOf(next,s));
                else valid=false;
                continue;
            }
            if(s.getBlock() instanceof ProcessAssembly assembly) {
                if(assembly.portAt(s,node.face())!=role&&!(role.isSteamInlet()&&assembly.portAt(s,node.face())!=null&&assembly.portAt(s,node.face()).isSteamInlet())||(s.getBlock() instanceof dev.bwr.mod.flow.JetPumpBlock)!=jet)valid=false;
                continue;
            }
            boolean accepted=switch(role) {
                case STEAM_INLET, STEAM_INLET_LP -> s.is(BwrBlocks.RPV_STEAM_OUTLET.get());
                case STEAM_EXHAUST -> dev.bwr.mod.steam.SteamLineNetwork.isQuencher(s)||s.is(BwrBlocks.TURBINE_STEAM_OUTLET.get());
                case WATER_SUCTION -> jet?s.is(BwrBlocks.RECIRCULATION_PUMP.get()):s.is(BwrBlocks.CONDENSATE_STORAGE_TANK.get())||s.is(BwrBlocks.SUPPRESSION_POOL_CONTROLLER.get())||s.is(BwrBlocks.SUPPRESSION_POOL_SUCTION.get())
                        || s.getBlock() instanceof dev.bwr.mod.reactor.RecirculationPortBlock port && port.isOutlet();
                case WATER_DISCHARGE -> s.is(BwrBlocks.RPV_WATER_INJECTION_PORT.get())||s.is(BwrBlocks.SUPPRESSION_POOL_CONTROLLER.get())||s.is(BwrBlocks.SUPPRESSION_POOL_RETURN.get())
                        || s.is(BwrBlocks.CONTAINMENT_SPRAY_HEADER.get()) || s.is(BwrBlocks.CAVITY_FILL_PORT.get());
            };
            if(accepted){ends.add(next);opening=Math.max(opening,route.opening());}
            else if(s.is(BwrBlocks.RECIRCULATION_PUMP.get())||isWaterEndpoint(s)||s.is(BwrBlocks.RPV_STEAM_OUTLET.get())||dev.bwr.mod.steam.SteamLineNetwork.isQuencher(s)
                    ||(s.getBlock() instanceof dev.bwr.mod.steam.SafetyReliefValveBlock)||(s.is(BwrBlocks.TURBINE_STEAM_OUTLET.get())&&!role.isSteamInlet()))valid=false;
        }
        return new Line(List.copyOf(ends),graph.cells(),valid,opening);
    }
    public static <T> T endpoint(Level level,Line line,Class<T> type) {
        if(!line.valid()) return null;
        T found=null;
        for(BlockPos p:line.ends()) {
            if(!dev.bwr.mod.world.LoadedWorld.available(level,p))return null;
            Object candidate=dev.bwr.mod.world.LoadedWorld.blockEntity(level,p);
            if(candidate instanceof dev.bwr.mod.suppression.SuppressionPoolPortBlockEntity port)candidate=port.owner();
            if(!type.isInstance(candidate))return null;
            T next=type.cast(candidate);
            if(next instanceof CondensateStorageTankBlockEntity tank){var owner=tank.owner();if(owner==null||!owner.ready())return null;next=type.cast(owner);}
            if(found!=null && found!=next) return null;
            found=next;
        }
        return found;
    }
    /** Several injection nozzles on one vessel are legal; two recipient vessels are ambiguous. */
    public static ReactorControllerBlockEntity waterReceiver(Level level, Line line) {
        if (!line.valid()) return null;
        ReactorControllerBlockEntity found = null;
        for (BlockPos p : line.ends()) {
            if (dev.bwr.mod.world.LoadedWorld.blockEntity(level, p) instanceof dev.bwr.mod.reactor.CavityFillPortBlockEntity fill) {
                // a fill line into the reactor's flooded well: the pump delivers into that reactor (see CavityFillPortBlockEntity)
                var next = fill.pumpReactor();
                if (next == null || found != null && found != next) return null;
                found = next;
                continue;
            }
            if (!(dev.bwr.mod.world.LoadedWorld.blockEntity(level, p) instanceof dev.bwr.mod.reactor.RpvWaterInjectionPortBlockEntity port)) return null;
            if (level.getBlockState(p).getBlock() instanceof dev.bwr.mod.reactor.RecirculationPortBlock) return null;
            var next = port.controller();
            if (next == null || found != null && found != next) return null;
            found = next;
        }
        return found;
    }
    /** Reactor water source for a shutdown-cooling loop's suction flange. */
    public static ReactorControllerBlockEntity reactorWaterSource(Level level, Line line) {
        if (!line.valid()) return null;
        ReactorControllerBlockEntity found = null;
        for (BlockPos p : line.ends()) {
            if (!(dev.bwr.mod.world.LoadedWorld.blockEntity(level, p) instanceof dev.bwr.mod.reactor.RpvWaterInjectionPortBlockEntity port)
                    || !(level.getBlockState(p).getBlock() instanceof dev.bwr.mod.reactor.RecirculationPortBlock recirc)
                    || !recirc.isOutlet()) return null;
            var next = port.controller();
            if (next == null || found != null && found != next) return null;
            found = next;
        }
        return found;
    }
    public static List<RpvSteamOutletBlockEntity> nozzles(Level level,Line line) {
        List<RpvSteamOutletBlockEntity> result=new ArrayList<>();
        if(line.valid()) for(BlockPos p:line.ends())
            if(dev.bwr.mod.world.LoadedWorld.blockEntity(level, p) instanceof RpvSteamOutletBlockEntity n
                    && n.isPartOfFormedReactor() && n.getPosition()>0) result.add(n);
        return result;
    }
    public static ReactorControllerBlockEntity source(Level level,List<RpvSteamOutletBlockEntity> nozzles) {
        ReactorControllerBlockEntity found=null;
        for(var n:nozzles) {
            BlockPos p=n.getControllerPos();
            if(p!=null && dev.bwr.mod.world.LoadedWorld.blockEntity(level, p) instanceof ReactorControllerBlockEntity c && c.isFormed()) {
                if(found!=null && found!=c) return null;
                found=c;
            }
        }
        return found;
    }
    /** Inspect only block entities in already loaded chunks, never a cube of block reads. */
    public static <T> List<T> nearby(Level level,BlockPos at,Class<T> type) {
        List<T> result=new ArrayList<>();
        if(!(level instanceof ServerLevel server)) return result;
        for(int x=(at.getX()-24)>>4; x<=(at.getX()+24)>>4; x++)
            for(int z=(at.getZ()-24)>>4; z<=(at.getZ()+24)>>4; z++) {
                var chunk=server.getChunkSource().getChunkNow(x,z);
                if(chunk==null) continue;
                for(BlockEntity be:chunk.getBlockEntities().values()) {
                    BlockPos p=be.getBlockPos();
                    if(type.isInstance(be) && Math.abs(p.getX()-at.getX())<=24
                            && Math.abs(p.getY()-at.getY())<=24 && Math.abs(p.getZ()-at.getZ())<=24) result.add(type.cast(be));
                }
            }
        return result;
    }
    public static SuppressionPoolBlockEntity exhaustPool(Level level,Line line) {
        if(!line.valid()) return null;
        SuppressionPoolBlockEntity found=null;
        for(BlockPos q:line.ends()) for(var pool:nearby(level,q,SuppressionPoolBlockEntity.class))
            if(pool.ownsQuencher(q)) {
                if(found!=null && found!=pool) return null;
                found=pool;
            }
        return found;
    }
}

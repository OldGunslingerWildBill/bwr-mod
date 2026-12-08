package dev.bwr.mod.power;

import dev.bwr.mod.eccs.*;
import dev.bwr.mod.reactor.RpvSteamOutletBlockEntity;
import dev.bwr.mod.registry.BwrBlocks;
import dev.bwr.mod.steam.*;
import net.minecraft.core.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import java.util.*;

/** Trace one steam header only. Machines terminate the search; no cross-port shortcuts. */
public final class PowerSteamNetwork {
    private PowerSteamNetwork() {}
    public record Source(BlockEntity entity,double opening,double share,List<TurbineValveBlockEntity> valves) {
        public double limit(double wanted,double rawKg){
            for(var v:valves)wanted=Math.min(wanted,v.allowance(entity.getBlockPos(),rawKg));
            return wanted;
        }
        public void record(double kg){for(var v:valves)v.record(entity.getBlockPos(),kg);}
    }
    private record Node(BlockPos pos,double opening,List<TurbineValveBlockEntity> valves) {}
    /** The moisture separator reheater in the line between the HP exhaust and this LP, or null (a plant without one: the steam is as it always was). */
    public static dev.bwr.mod.heating.MoistureSeparatorReheaterBlockEntity msr(PowerModuleBlockEntity module) {
        Level level=module.getLevel();var block=module.block();var state=module.getBlockState();
        if(block.generator()||block.highPressure())return null;
        var start=block.portPosition(module.getBlockPos(),state,AssemblyPort.STEAM_INLET);
        var graph=dev.bwr.mod.piping.PipeTopology.get(level,start,block.portFace(state,AssemblyPort.STEAM_INLET),true,false);
        if(graph.truncated())return null;
        dev.bwr.mod.heating.MoistureSeparatorReheaterBlockEntity found=null;
        for(var route:dev.bwr.mod.piping.PipeTopology.routes(level,graph)) {
            var node=route.node();
            if(node.kind()!=dev.bwr.mod.piping.PipeTopology.Kind.END||route.opening()<=0)continue;
            // Only the cold reheat inlets and hot reheat outlets treat steam: a header touching a drain or heating steam flange does not select the machine.
            if(node.state().getBlock() instanceof dev.bwr.mod.heating.MoistureSeparatorReheaterBlock b
                    &&b.isReheatFlange(node.state(),node.face())
                    &&b.controller(level,node.pos(),node.state()) instanceof dev.bwr.mod.heating.MoistureSeparatorReheaterBlockEntity be
                    &&(found==null||be.inService()&&!found.inService()))found=be;
        }
        return found;
    }
    /**
     * What the walk below found for one section, kept on it. Valid while no machine was placed or removed (AssemblyMemo.epoch), no wreck changed,
     * 20 ticks have not passed, the pipe graph it read is still the cached one and every valve answer it was built from is the memoised one
     * (PipeTopology.routes hands back the same list until a valve, or a pipe, changes). The share and the nozzle conditions are read afresh each call.
     */
    private static final class Remembered {
        int epoch,shear;long tick;Level level;
        dev.bwr.mod.piping.PipeTopology.Graph[] graphs;List<dev.bwr.mod.piping.PipeTopology.Route>[] routes;
        List<Source> found;List<PowerModuleBlockEntity> consumers;
    }
    private static final int RECHECK_TICKS=20;
    public static List<Source> sources(PowerModuleBlockEntity module) {
        Level level=module.getLevel();var block=module.block();
        if(block.generator())return List.of();
        var state=module.getBlockState();
        if(level==null||level.isClientSide())return build(module,null);
        long now=level.getGameTime();
        var r=module.sourcesCache instanceof Remembered known?known:null;
        if(r==null||r.level!=level||now<r.tick||now-r.tick>=RECHECK_TICKS||r.epoch!=dev.bwr.mod.eccs.AssemblyMemo.epoch()||r.shear!=PowerModuleBlockEntity.shearVersion||!stillTheSame(level,r)) {
            r=new Remembered();r.level=level;r.tick=now;r.epoch=dev.bwr.mod.eccs.AssemblyMemo.epoch();r.shear=PowerModuleBlockEntity.shearVersion;
            var built=build(module,r);
            if(r.graphs==null)return built; // truncated: nothing worth remembering
            module.sourcesCache=r;
            return built;
        }
        // The remembered structure, with this tick's nozzle conditions, entities and share.
        var live=new ArrayList<Source>(r.found.size());
        for(var s:r.found) {
            var e=s.entity();
            if(e.isRemoved())return build(module,null);
            if(e instanceof RpvSteamOutletBlockEntity nozzle&&!(nozzle.isPartOfFormedReactor()&&nozzle.getPosition()>0))continue;
            live.add(s);
        }
        for(var c:r.consumers)if(c.isRemoved())return build(module,null);
        return withShare(module,r.consumers,live);
    }
    private static boolean stillTheSame(Level level,Remembered r) {
        if(r.graphs==null)return false;
        for(int i=0;i<r.graphs.length;i++)
            if(!dev.bwr.mod.piping.PipeTopology.current(r.graphs[i])||dev.bwr.mod.piping.PipeTopology.routes(level,r.graphs[i])!=r.routes[i])return false;
        return true;
    }
    private static List<Source> withShare(PowerModuleBlockEntity module,Collection<PowerModuleBlockEntity> consumers,List<Source> found) {
        double demand=0;for(var c:consumers)demand+=c.headerDemandKg();
        double share=demand>0?Math.min(1,module.headerDemandKg()/demand):0;
        var out=new ArrayList<Source>(found.size());
        for(var s:found)out.add(new Source(s.entity,s.opening,share,s.valves));
        return List.copyOf(out);
    }
    @SuppressWarnings("unchecked")
    private static List<Source> build(PowerModuleBlockEntity module,Remembered remember) {
        Level level=module.getLevel();var block=module.block();var state=module.getBlockState();
        var start=block.portPosition(module.getBlockPos(),state,AssemblyPort.STEAM_INLET);
        Direction out=block.portFace(state,AssemblyPort.STEAM_INLET);
        var graph=dev.bwr.mod.piping.PipeTopology.get(level,start,out,true,false);
        if(graph.truncated())return List.of();
        var graphs=new ArrayList<dev.bwr.mod.piping.PipeTopology.Graph>();var lists=new ArrayList<List<dev.bwr.mod.piping.PipeTopology.Route>>();
        Map<BlockPos,Source> sources=new TreeMap<>();
        Map<BlockPos,PowerModuleBlockEntity> consumers=new HashMap<>();consumers.put(module.getBlockPos(),module);
        // A moisture separator reheater in the line takes the exhaust in at one flange and gives it out at the other: the LP finds the HP through it.
        var first=dev.bwr.mod.piping.PipeTopology.routes(level,graph);graphs.add(graph);lists.add(first);
        var routes=new ArrayList<>(first);
        Set<BlockPos> hopped=new HashSet<>();
        for(int i=0;i<routes.size()&&hopped.size()<dev.bwr.mod.heating.HeatingPlumbing.MAX_MACHINES_IN_SERIES;i++) {
            var r=routes.get(i);var n=r.node();
            if(n.kind()!=dev.bwr.mod.piping.PipeTopology.Kind.END||r.opening()<=0||!(n.state().getBlock() instanceof dev.bwr.mod.heating.MoistureSeparatorReheaterBlock msr))continue;
            // The stream leaves by every flange of the opposite side (either, or both, of the twin nozzles may be piped); the machine is hopped once.
            var others=msr.passThroughs(n.pos(),n.state(),n.face());
            if(others.isEmpty()||!hopped.add(msr.root(n.pos(),n.state())))continue;
            for(var other:others) {
                var behind=dev.bwr.mod.piping.PipeTopology.get(level,other.pos(),other.face(),true,false);
                if(behind.truncated())continue;
                var behindRoutes=dev.bwr.mod.piping.PipeTopology.routes(level,behind);graphs.add(behind);lists.add(behindRoutes);
                for(var r2:behindRoutes) {
                    var valves=new ArrayList<>(r.valves());valves.addAll(r2.valves());
                    routes.add(new dev.bwr.mod.piping.PipeTopology.Route(r2.node(),Math.min(r.opening(),r2.opening()),List.copyOf(valves)));
                }
            }
        }
        for(var route:routes) {
            var node=route.node();if(node.kind()!=dev.bwr.mod.piping.PipeTopology.Kind.END||route.opening()<=0)continue;
            var next=node.pos();if(!level.isLoaded(next))continue;
            var s=level.getBlockState(next);var be=level.getBlockEntity(next);
            if(s.getBlock() instanceof PowerModuleBlock other) {
                if(other.highPressure()==block.highPressure()&&!other.generator()&&other.portAt(s,node.face())==AssemblyPort.STEAM_INLET
                        &&other.controller(level,next,s) instanceof PowerModuleBlockEntity peer&&other.complete(level,peer.getBlockPos(),s))consumers.put(peer.getBlockPos(),peer);
                if(!block.highPressure()&&other.highPressure()&&other.portAt(s,node.face())==AssemblyPort.STEAM_EXHAUST
                        &&other.controller(level,next,s) instanceof PowerModuleBlockEntity hp&&other.complete(level,hp.getBlockPos(),s))
                    sources.merge(hp.getBlockPos(),new Source(hp,route.opening(),0,route.valves()),(a,b)->a.opening>=b.opening?a:b);
            } else if(block.highPressure()&&be instanceof RpvSteamOutletBlockEntity nozzle)
                sources.merge(next,new Source(nozzle,route.opening(),0,route.valves()),(a,b)->a.opening>=b.opening?a:b);
        }
        // Every nozzle on the header is remembered; whether it is part of a formed reactor is asked again on each use.
        var all=new ArrayList<>(sources.values());
        var found=new ArrayList<Source>(all.size());
        for(var s:all)if(!(s.entity instanceof RpvSteamOutletBlockEntity nozzle)||nozzle.isPartOfFormedReactor()&&nozzle.getPosition()>0)found.add(s);
        if(remember!=null){
            remember.graphs=graphs.toArray(new dev.bwr.mod.piping.PipeTopology.Graph[0]);
            remember.routes=lists.toArray(new List[0]);
            remember.found=List.copyOf(all);remember.consumers=List.copyOf(consumers.values());
        }
        return withShare(module,consumers.values(),found);
    }
}

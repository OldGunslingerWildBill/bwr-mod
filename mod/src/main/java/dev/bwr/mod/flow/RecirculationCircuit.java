package dev.bwr.mod.flow;

import dev.bwr.mod.eccs.AssemblyPort;
import dev.bwr.mod.reactor.*;
import dev.bwr.mod.registry.BwrBlocks;
import net.minecraft.core.*;
import net.minecraft.world.level.Level;
import java.util.*;

/** An external closed water loop. Suction and return must reach the same formed vessel. */
public final class RecirculationCircuit {
    private RecirculationCircuit(){}
    public static ReactorControllerBlockEntity controller(Level level,BlockPos pump){
        if(!level.isLoaded(pump) || !(level.getBlockState(pump).getBlock() instanceof RecirculationPumpBlock block))return null;
        var state=level.getBlockState(pump);
        BlockPos root=block.origin(pump,state);
        if(!block.complete(level,root,state) || !(level.getBlockEntity(root) instanceof RecirculationPumpBlockEntity))return null;
        var source=trace(level,block.portPosition(root,state,AssemblyPort.WATER_SUCTION),block.portFace(state,AssemblyPort.WATER_SUCTION),true);
        var destination=trace(level,block.portPosition(root,state,AssemblyPort.WATER_DISCHARGE),block.portFace(state,AssemblyPort.WATER_DISCHARGE),false);
        return source!=null && source==destination?source:null;
    }
    /**
     * How far open the loop is: the narrowest motor-operated water valve on any route of the suction or the discharge, 0 to 1. The
     * loop's flow is the pump's delivery times this, so a valve stopped at 10 % passes a tenth of it. 1 with no valve on the legs.
     */
    public static double opening(Level level,BlockPos pump){
        if(!level.isLoaded(pump) || !(level.getBlockState(pump).getBlock() instanceof RecirculationPumpBlock block))return 1.0;
        var state=level.getBlockState(pump);
        BlockPos root=block.origin(pump,state);
        double opening=1.0;
        for(boolean suction:new boolean[]{true,false}){
            var role=suction?AssemblyPort.WATER_SUCTION:AssemblyPort.WATER_DISCHARGE;
            var graph=dev.bwr.mod.piping.PipeTopology.get(level,block.portPosition(root,state,role),block.portFace(state,role),false,false);
            if(graph.truncated())return 0.0;
            for(var route:dev.bwr.mod.piping.PipeTopology.routes(level,graph))
                if(route.node().kind()==dev.bwr.mod.piping.PipeTopology.Kind.END)opening=Math.min(opening,Math.clamp(route.opening(),0.0,1.0));
        }
        return opening;
    }
    private static ReactorControllerBlockEntity trace(Level level,BlockPos root,Direction direction,boolean suction){
        var graph=dev.bwr.mod.piping.PipeTopology.get(level,root,direction,false,false);
        if(graph.truncated())return null;
        ReactorControllerBlockEntity found=null;
        for(var route:dev.bwr.mod.piping.PipeTopology.routes(level,graph)) {
            var end=route.node();
            if(end.kind()!=dev.bwr.mod.piping.PipeTopology.Kind.END || route.opening()<=0)continue;
            var next=end.pos();var s=dev.bwr.mod.world.LoadedWorld.state(level,next);if(s==null)return null;
            if(s.getBlock() instanceof RecirculationPortBlock port&&s.getValue(RpvWaterInjectionPortBlock.FACING)==end.face()) {
                if(port.isOutlet()!=suction||!(dev.bwr.mod.world.LoadedWorld.blockEntity(level,next) instanceof RpvWaterInjectionPortBlockEntity nozzle))return null;
                var owner=nozzle.controller();if(owner==null||found!=null&&found!=owner)return null;found=owner;
            } else if(s.getBlock() instanceof RecirculationPumpBlock pump) {
                var role=pump.waterPortAt(s,end.face());if(role!=null&&role!=(suction?AssemblyPort.WATER_SUCTION:AssemblyPort.WATER_DISCHARGE))return null;
            } else return null;
        }
        return found;
    }
}

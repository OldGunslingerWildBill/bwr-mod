package dev.bwr.mod.power;

import dev.bwr.core.turbine.ShaftDynamics;
import dev.bwr.core.turbine.TurbineAux;
import dev.bwr.core.turbine.TurbineBlades;
import net.minecraft.core.BlockPos;
import java.util.*;

/** Coaxial end-to-end modules share work once per server tick. No block/chunk is loaded by a search. A section whose rotor broke loose (its coupling sheared) is a train of its own. */
public final class PowerTrain {
    public static final int MAX_MODULES=32;
    private PowerTrain() {}
    /** How often a remembered train is read again from the world even when nothing said it changed (chunks loading or unloading around it). */
    private static final int RECHECK_TICKS=20;
    /**
     * The train this section is in. Remembered on the section until any machine is placed or removed (AssemblyMemo.epoch), any section's wreck changes
     * (a shear or a rebuild), a remembered member is removed, or {@link #RECHECK_TICKS} pass; otherwise the walk (a search with a TreeMap, per section per tick)
     * would give the same answer again. The list is immutable and the same instance until it is rebuilt.
     */
    public static List<PowerModuleBlockEntity> members(PowerModuleBlockEntity start) {
        var level=start.getLevel();
        if(level==null||level.isClientSide())return findMembers(start);
        long now=level.getGameTime();var cached=start.trainCache;
        if(cached!=null&&now>=start.trainCacheTick&&now-start.trainCacheTick<RECHECK_TICKS
                &&start.trainCacheEpoch==dev.bwr.mod.eccs.AssemblyMemo.epoch()&&start.trainCacheShear==PowerModuleBlockEntity.shearVersion&&!start.isRemoved()) {
            boolean intact=true;
            for(int i=0;i<cached.size();i++)if(cached.get(i).isRemoved()){intact=false;break;}
            if(intact)return cached;
        }
        var found=findMembers(start);
        start.trainCache=found;start.trainCacheTick=now;start.trainCacheEpoch=dev.bwr.mod.eccs.AssemblyMemo.epoch();start.trainCacheShear=PowerModuleBlockEntity.shearVersion;
        return found;
    }
    private static List<PowerModuleBlockEntity> findMembers(PowerModuleBlockEntity start) {
        var level=start.getLevel();Map<BlockPos,PowerModuleBlockEntity> found=new TreeMap<>();
        var queue=new ArrayDeque<PowerModuleBlockEntity>();queue.add(start);
        while(!queue.isEmpty()) {
            var m=queue.remove();if(found.containsKey(m.getBlockPos()))continue;
            if(m!=start&&m.sheared())continue; // its coupling sheared in a shaft excursion: it joins nothing (TURBINE-MAINTENANCE.md)
            if(!m.block().complete(level,m.getBlockPos(),m.getBlockState()))return List.of();
            found.put(m.getBlockPos(),m);if(found.size()>MAX_MODULES)return List.of();
            if(m.sheared())continue;
            for(boolean front:new boolean[]{true,false}) {
                var shaft=m.block().shaft(m.getBlockPos(),m.getBlockState(),front);
                var face=m.block().shaftFace(m.getBlockState(),front);var next=shaft.relative(face);
                if(!level.isLoaded(next))continue;
                var s=level.getBlockState(next);
                if(!(s.getBlock() instanceof PowerModuleBlock b))continue;
                var root=b.origin(next,s);
                for(boolean end:new boolean[]{true,false})
                    if(b.shaftFace(s,end)==face.getOpposite() && b.shaft(root,s,end).equals(next)
                            && b.controller(level,next,s) instanceof PowerModuleBlockEntity other)queue.add(other);
            }
        }
        return List.copyOf(found.values());
    }
    public static void tick(PowerModuleBlockEntity start) {
        long now=start.getLevel().getGameTime();if(start.lastTick==now)return;start.beginAccounting();
        var train=members(start);
        if(train.isEmpty()){start.lastTick=now;start.hasWorkLoad=false;start.resetReadouts();start.status="Incomplete or over 32 modules";return;}
        // If a train was joined after one half already ran this tick, only unprocessed modules can act.
        var active=new ArrayList<PowerModuleBlockEntity>(train.size());
        var generators=new ArrayList<PowerModuleBlockEntity>(2);
        for(int i=0;i<train.size();i++){var m=train.get(i);if(m.lastTick!=now)active.add(m);}
        for(int i=0;i<active.size();i++){var m=active.get(i);if(m.block().generator())generators.add(m);}
        // Each module owns only its share of rotor energy. Never clone the fastest
        // rotor's energy into a newly attached stationary train.
        double[] inertias=new double[active.size()],rpms=new double[active.size()];
        double inertia=0;
        for(int i=0;i<inertias.length;i++){var m=active.get(i);inertias[i]=m.shaftInertia();rpms[i]=m.rpm;inertia+=inertias[i];}
        var coupling=ShaftDynamics.couple(inertias,rpms);
        double rpm=coupling.rpm();
        int hp=0,lp=0,generatorCount=0;
        for(int i=0;i<train.size();i++){
            var m=train.get(i);
            if(m.block().highPressure())hp++;
            if(m.block().kind()==dev.bwr.mod.eccs.PumpAssemblyBlock.Kind.LP_TURBINE)lp++;
            if(m.block().generator())generatorCount++;
        }
        boolean connectedGenerator=generatorCount>0;
        for(var m:active){m.beginAccounting();m.lastTick=now;m.hasWorkLoad=connectedGenerator;m.resetReadouts();m.rpm=rpm;m.hpCount=hp;m.lpCount=lp;m.generatorCount=generatorCount;m.status=connectedGenerator?"Ready":"No generator attached";}
        double work=0;
        // HP output can feed LP immediately, independent of block-entity insertion order.
        for(boolean high:new boolean[]{true,false})for(var m:active)if(!m.block().generator()&&m.block().highPressure()==high)
            if(connectedGenerator)work+=m.expand(Double.MAX_VALUE);
        // A generator whose consumer reports its load in watts (the GridSource API, docs/GRID-SOURCE-API.md) is islanded: its load is
        // that report, not the room in its FE buffer, and the grid does not hold its shaft. Every other generator is as it always was.
        double[] asked=new double[generators.size()];
        for(int i=0;i<asked.length;i++){var g=generators.get(i);asked[i]=g.islanded()?g.externalRequestKJ(now):g.workRoomKJ();}
        double request=0;for(double a:asked)request+=a;
        // Reverse power (TURBINE-MAINTENANCE.md): a generator whose grid tie breaker is closed, turning within 1 Hz of synchronous
        // speed, is held in step by the grid. When the steam does less work than the train's windage and friction, the grid makes up
        // the rest: the generator runs as a motor, delivers nothing and draws that power. Nothing opens the breaker for the player.
        boolean gridOn=false;
        if(connectedGenerator)for(int i=0;i<generators.size();i++){var g=generators.get(i);if(g.gridHeld(now)&&!g.islanded()){gridOn=true;break;}}
        boolean held=gridOn&&Math.abs(rpm-ShaftDynamics.RATED_RPM)<=TurbineBlades.SYNC_HOLD_RPM;
        // Below the hold window a closed breaker is a short on a stalled machine: the grid drives it up like an induction motor, a constant
        // accelerating torque (TurbineBlades.asyncDriveKJ), until the shaft reaches the window or comes apart at its destruct speed.
        // Only a close below the window arms a destruct speed (GridTieBlockEntity.closeBreaker); a breaker closed in step that later sags under
        // the window (more load than steam) is not driven up for free: with nothing armed there is no stalled-motor pull.
        boolean stalled=false;
        if(gridOn&&rpm<ShaftDynamics.RATED_RPM-TurbineBlades.SYNC_HOLD_RPM){
            boolean armed=false,anySeized=false;
            for(int i=0;i<generators.size();i++)if(generators.get(i).destructRpm()>0){armed=true;break;}
            if(armed)for(int i=0;i<active.size();i++)if(active.get(i).seized()){anySeized=true;break;}
            stalled=armed&&!anySeized;
        }
        // Infinite bus: a generator on a closed breaker inside the hold window (and not islanded on an add-on's load) is locked to the
        // grid at synchronous speed. Steam above the train's losses becomes electrical output, up to the generator's limit; a deficit is
        // motored (below). The excess over the limit goes into the grid, not into the shaft: the turbine cannot overspeed on line.
        // Opening the breaker (or an islanded load) releases it. A close below the window (the stalled-motor case) is not locked.
        boolean locked=held&&!stalled;
        if(locked){
            double sum=0;for(int i=0;i<asked.length;i++){asked[i]=generators.get(i).islanded()?asked[i]:generators.get(i).ratingRoomKJ();sum+=asked[i];}
            request=sum;
        }
        double lossNominal=ShaftDynamics.energyKJ(inertia,rpm)/ShaftDynamics.H_SECONDS*.005*.05;
        double asyncKJ=stalled?TurbineBlades.asyncDriveKJ(inertia,rpm,.05):0;
        double motorKJ=(held&&work<lossNominal?lossNominal-work:0)+asyncKJ;
        var step=motorKJ>0?ShaftDynamics.step(inertia,rpm,work+motorKJ,0,.05):ShaftDynamics.step(inertia,rpm,work,request,.05);
        if(locked){
            double lockedWork=motorKJ>0?0:Math.min(request,Math.max(0,work-lossNominal));
            step=new ShaftDynamics.Step(ShaftDynamics.RATED_RPM,ShaftDynamics.energyKJ(inertia,ShaftDynamics.RATED_RPM),lockedWork,lossNominal);
        }
        double remaining=step.generatorWorkKJ();
        for(int i=0;i<asked.length;i++){
            var g=generators.get(i);double share=Math.min(remaining,asked[i]);
            if(g.islanded())g.generateExternal(share,g.externalLoadW(now));else g.generate(share);
            remaining-=share;
        }
        double motored=lossNominal>0?Math.min(1,motorKJ/lossNominal):0;
        double destruct=0;
        for(var g:generators){
            if(g.destructRpm()<=0)continue;
            // A destruct speed is armed while the grid holds the shaft; a loading world's tie takes a tick or two to say so, a lost one 2 s.
            if(g.gridHeld(now)||g.destructTieUnloaded())g.destructGrace=0;else if(++g.destructGrace>=40){g.clearDestruct();continue;}
            destruct=Math.max(destruct,g.destructRpm());
        }
        double shake=TurbineBlades.asyncVibrationMmPerS(step.rpm(),destruct),shakeDecay=Math.exp(-.05/TurbineBlades.ASYNC_SHAKE_TAU_S);
        double trainKJ=ShaftDynamics.energyKJ(inertia,step.rpm());
        for(var m:active){m.rpm=step.rpm();m.trainMW=work*20/1000;m.trainKineticKJ=trainKJ;
            m.motorShake=Math.max(shake,m.motorShake*shakeDecay);
            m.trainLossKJ=step.lossKJ()+coupling.lossKJ();
            m.reverseMW=motorKJ*20/1000;m.motoring=motorKJ>0;
            m.addShaftDamage(ShaftDynamics.damage(m.shaftDamage(),m.rpm,.05)-m.shaftDamage());
            if(m.lp())blades(m,motored);}
        if(motorKJ>0)for(var g:generators)g.status=String.format(java.util.Locale.ROOT,asyncKJ>0?"Motoring: the grid drives the stalled shaft up, %.1f MW reverse power":"Motoring: the grid drives the shaft, %.1f MW reverse power",motorKJ*20/1000);
        TurbineAuxTrain.step(train,active,now);
        if(destruct>0&&step.rpm()>=destruct&&start.getLevel() instanceof net.minecraft.server.level.ServerLevel server)shakeApart(server,train);
        thrownAndShaking(train,active,now);
        if(now%20==0&&start.getLevel() instanceof net.minecraft.server.level.ServerLevel server){TurbineFires.second(server,train,active);TurbineSounds.whine(server,active);TurbineSounds.wail(server,active);TurbineSounds.roar(server,active);}
        // A mid-tick connection can include a half already processed. Couple it
        // once after the new half's step; never repeat steam or electrical work.
        if(active.size()!=train.size()) {
            double[] allInertia=new double[train.size()],allRpm=new double[train.size()];
            for(int i=0;i<allInertia.length;i++){allInertia[i]=train.get(i).shaftInertia();allRpm[i]=train.get(i).rpm;}
            var joined=ShaftDynamics.couple(allInertia,allRpm);
            for(var m:train){m.rpm=joined.rpm();m.trainLossKJ+=joined.lossKJ();m.setChanged();}
        }
        for(var m:active){m.pushOutputs();m.setChanged();}
    }

    /**
     * The grid drove a stalled train up to its destruct speed: the shaking tears it apart. The worst case is reused as it stands: the worst
     * LP flow's disc bursts ({@link #burst}) and the burst rotor breaks loose ({@link #excursion}: rotor half, bang, fires, hydrogen). With
     * no LP section to do that (none, or its blade sections lifted out) every section is wrecked as the train comes apart, its oil lines cut and a
     * generator's hydrogen burning, and the rotors grind to a stop. Every rotor is seized afterwards: the grid cannot turn them again until each section is rebuilt.
     */
    static void shakeApart(net.minecraft.server.level.ServerLevel server,List<PowerModuleBlockEntity> train){
        for(var m:train){m.seize();if(m.block().generator())m.clearDestruct();}
        for(var m:train)if(m.lp()&&!m.sheared()&&m.worstFlow()>=0){
            burst(server,m,m.worstFlow(),Double.NaN);
            excursion(server,m,-1);
            return;
        }
        PowerModuleBlockEntity first=null;
        for(var m:train){
            m.addShaftDamage(1);
            if(!m.block().generator()){m.wreckAtLeast(PowerModuleBlockEntity.WRECK_BURST);if(first==null)first=m;}
            m.status="The train shook itself apart";m.rpm=0;m.motorShake=0;m.setChanged();
        }
        if(first!=null)TurbineFires.lineCut(server,first,train);
        for(var m:train)if(m.block().generator())TurbineFires.hydrogen(server,m);
    }

    // ---- LP blade sections (TURBINE-MAINTENANCE.md)

    /** One LP's exhaust hood and blades this tick: windage heat while motored, overspeed load, and the damage from each. */
    private static void blades(PowerModuleBlockEntity m,double motored){
        double base=m.flowKgPerS>0&&m.outletC>0?m.outletC:TurbineAux.AMBIENT_C;
        double target=TurbineBlades.hoodTargetC(base,m.rpm,m.coverOff()?0:motored);
        m.hoodC=TurbineBlades.hoodStepC(m.hoodC,target,.05);
        m.addBladeDamageAll(TurbineBlades.windageDamage(m.hoodC,.05)+TurbineBlades.overspeedDamage(m.rpm,.05));
    }

    /** Failed blade sections let go while the shaft is fast, a disc bursts at 150 % speed; a thrown blade unbalances the whole train. */
    private static void thrownAndShaking(List<PowerModuleBlockEntity> train,List<PowerModuleBlockEntity> active,long now){
        var level=active.isEmpty()?null:active.get(0).getLevel();
        if(!(level instanceof net.minecraft.server.level.ServerLevel server))return;
        for(var m:active){
            if(!m.lp())continue;
            // The worst case: a burst rotor driven on far past the burst speed breaks loose (TurbineBlades.excursion).
            if(!m.sheared()&&TurbineBlades.excursion(m.discBurst(),m.rpm)&&(m.bladeIn(0)||m.bladeIn(1))){
                excursion(server,m,-1);return;
            }
            if(m.rpm>=TurbineBlades.BURST_RPM&&unburstSectionIn(m)){
                burst(server,m,m.worstFlow(),Double.NaN);continue;
            }
            for(int f=0;f<TurbineBlades.FLOWS;f++)
                if(m.bladeIn(f)&&!m.bladeThrown(f)&&m.blade(f)>=1&&m.rpm>TurbineBlades.MISSILE_MIN_RPM)throwBlade(server,m,f,Double.NaN);
        }
        int thrown=0;for(var m:train)thrown+=m.bladesThrownCount();
        double rpm=active.get(0).rpm;
        double imbalance=TurbineBlades.imbalanceMmPerS(thrown,rpm);
        if(imbalance>0)for(var m:active){
            m.vibration=Math.max(m.vibration,imbalance);
            m.addShaftDamage(TurbineAux.vibrationDamage(imbalance,TurbineAuxTrain.DT));
        }
        if(now%20==0&&!train.isEmpty()){
            double worst=0;PowerModuleBlockEntity at=train.get(0);double x=0,y=0,z=0;
            for(var m:train){
                double v=Math.max(m.vibration,Math.max(imbalance,m.block().generator()?TurbineAux.vibrationMmPerS(0,m.rpm):TurbineAux.vibrationMmPerS(m.bow(),m.rpm)));
                if(v>worst){worst=v;at=m;}
                x+=m.getBlockPos().getX()+.5;y+=m.getBlockPos().getY()+2.5;z+=m.getBlockPos().getZ()+.5;
            }
            if(rpm>1||worst>.1)TurbineEvents.post(new TurbineEvents.Vibration(server,at.getBlockPos(),
                    new net.minecraft.world.phys.Vec3(x/train.size(),y/train.size(),z/train.size()),worst,rpm,train.size()));
        }
    }

    /** Whether a blade section sits in the casing that no disc has burst from yet: a burst marks every installed section, so a section left out must not make the same disc burst every tick. */
    private static boolean unburstSectionIn(PowerModuleBlockEntity m){
        for(int f=0;f<TurbineBlades.FLOWS;f++)if(m.bladeIn(f)&&!m.bladeThrown(f))return true;
        return false;
    }

    /**
     * A failed section throws one of its last-stage blades at the shaft's speed. {@code angle} NaN picks one. The blade tears a hole in
     * the casing where it leaves; one thrown downwards, through the lower casing where the oil lines run, cuts a line and lights the oil.
     */
    public static TurbineMissile.Result throwBlade(net.minecraft.server.level.ServerLevel server,PowerModuleBlockEntity m,int flow,double angle){
        m.markThrown(flow);
        m.status="A blade was thrown from LP flow "+(flow==0?"A":"B");
        var r=TurbineMissile.launch(server,m,flow,TurbineBlades.Missile.BLADE,m.rpm,angle);
        m.markHole(flow,r.angle());
        if(Math.sin(r.angle())<TurbineFires.OIL_LINES_BELOW_SIN)TurbineFires.lineCut(server,m,members(m));
        return r;
    }

    /**
     * A last-stage disc bursts (150 % speed, or a close far out of phase): a disc fragment flies, both sections and the shaft are wrecked,
     * the casing is burst open (it holds no steam until rebuilt), and the fragment cuts the oil lines on its way out.
     */
    public static TurbineMissile.Result burst(net.minecraft.server.level.ServerLevel server,PowerModuleBlockEntity m,int flow,double angle){
        for(int f=0;f<TurbineBlades.FLOWS;f++)if(m.bladeIn(f))m.markThrown(f);
        m.addShaftDamage(1);
        m.markDiscBurst();
        m.wreckAtLeast(PowerModuleBlockEntity.WRECK_BURST);
        m.status="An LP disc burst: the section is wrecked";
        var r=TurbineMissile.launch(server,m,flow,TurbineBlades.Missile.DISC,m.rpm,angle);
        TurbineFires.lineCut(server,m,members(m));
        return r;
    }

    /**
     * The shaft excursion (TURBINE-MAINTENANCE.md), the worst case: the burst rotor's coupling shears and one flow's rotor half breaks out
     * through the end of the casing and ploughs across the floor ({@link TurbineExcursion}). The LP is left with that flow empty and its
     * coupling sheared (a train of its own); every other section of the train is wrecked as the train comes apart, and it grinds to a
     * stop, its rotors seized in their split casings. The rotor half cuts the oil lines, and a generator's hydrogen escapes at its broken
     * seals and burns. {@code flow} -1 picks the flow from the position and the time.
     */
    public static TurbineExcursion.Result excursion(net.minecraft.server.level.ServerLevel server,PowerModuleBlockEntity lp,int flow){
        var train=members(lp);
        double rpm=lp.rpm;
        if(flow<0||!lp.bladeIn(flow)){
            int pick=(int)((net.minecraft.util.Mth.getSeed(lp.getBlockPos())^server.getGameTime())&1);
            flow=lp.bladeIn(pick)?pick:1-pick;
        }
        lp.takeBladeSection(flow); // it is the piece on the floor now
        lp.addShaftDamage(1);
        lp.shaftOut(flow);
        for(var m:train){
            if(m!=lp){
                m.addShaftDamage(1);
                m.wreckAtLeast(PowerModuleBlockEntity.WRECK_BURST);
                for(int f=0;f<TurbineBlades.FLOWS;f++)if(m.lp()&&m.bladeIn(f)&&!m.bladeThrown(f))m.markThrown(f);
            }
            m.rpm=0;m.setChanged();
        }
        lp.status="The shaft broke loose: the coupling sheared and a rotor half left the casing";
        var r=TurbineExcursion.launch(server,lp,flow,rpm);
        TurbineFires.lineCut(server,lp,train);
        for(var m:train)if(m.block().generator())TurbineFires.hydrogen(server,m);
        return r;
    }

    /**
     * Closing the generator breaker out of phase: the torque transient goes through the whole shaft train. The generator's own damage
     * is the grid tie's existing law (the tie applies it); this adds the turbine sections' share: shaft and couplings on every
     * turbine section, the blade sections on every LP, and past {@link TurbineBlades#SHOCK_BURST_PU} with the shaft fast an LP disc
     * lets go. Loaded sections only. Returns the transient, per unit.
     */
    public static double closingShock(PowerModuleBlockEntity generator,double angle,double slip){
        double pu=TurbineBlades.closingTorquePu(angle,slip);
        var level=generator.getLevel();
        for(var m:members(generator)){
            m.recordClose(angle,pu);
            if(m.block().generator())continue;
            m.addShaftDamage(TurbineBlades.closingShaftDamage(pu));
            if(!m.lp())continue;
            m.addBladeDamageAll(TurbineBlades.closingBladeDamage(pu));
            if(pu>=TurbineBlades.SHOCK_BURST_PU&&m.rpm>TurbineBlades.MISSILE_MIN_RPM&&m.worstFlow()>=0&&level instanceof net.minecraft.server.level.ServerLevel server)
                burst(server,m,m.worstFlow(),Double.NaN);
        }
        return pu;
    }
}

package dev.bwr.mod.devtest;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemDisplayContext;
import net.neoforged.neoforge.client.event.ModelEvent;
/** Prevent detailed meshes or missing textures from silently returning to creative inventory rendering. */
final class InventoryModelCheck {
    static void run(ModelEvent.BakingCompleted event){
        try(var in=InventoryModelCheck.class.getResourceAsStream("/assets/bwr/inventory_icons.json")){
            int count=0;
            for(var entry:JsonParser.parseReader(new java.io.InputStreamReader(in,java.nio.charset.StandardCharsets.UTF_8)).getAsJsonArray()){
                String id=entry.getAsString();var model=event.getModels().get(ModelResourceLocation.inventory(ResourceLocation.fromNamespaceAndPath("bwr",id)));
                var gui=model.applyTransform(ItemDisplayContext.GUI,new PoseStack(),false);
                var quads=gui.getQuads(null,null,RandomSource.create(0));
                if(quads.size()!=2)throw new IllegalStateException("Heavy/missing GUI icon: "+id+" quads="+quads.size());
                for(var q:quads)if(q.getSprite().contents().name().getPath().equals("missingno"))throw new IllegalStateException("Missing icon texture: "+id);
                if(model.applyTransform(ItemDisplayContext.THIRD_PERSON_RIGHT_HAND,new PoseStack(),false).getQuads(null,null,RandomSource.create(0)).isEmpty())throw new IllegalStateException("Held model lost: "+id);
                count++;
            }
            com.mojang.logging.LogUtils.getLogger().info("INVENTORY MODEL CHECK PASS: {} two-quad icons, held meshes preserved",count);
        }catch(java.io.IOException e){throw new IllegalStateException(e);}
        quadLimits(event);
    }
    /** A mesh in a GUI slot: at most this many quads, or the item needs a flat icon (art/models/inventory/render_icons.py). */
    static final int MESH_LIMIT=64;
    /** A mesh that takes the stack's paint (a block with a panel finish: its icon must show the finish, so it stays a mesh). */
    static final int PAINTED_MESH_LIMIT=128;
    /** A flat sprite (item/generated): two faces and an edge strip per pixel row and column, 258 for a 64 pixel texture. */
    static final int SPRITE_LIMIT=300;
    /**
     * Every registered item of the mod, not only the ones with an icon: what its model draws in a GUI slot stays under the
     * limit of its kind. The offline twin, for a run with no game, is tools-count-inventory-quads.py.
     */
    private static void quadLimits(ModelEvent.BakingCompleted event){
        var heavy=new java.util.TreeMap<String,Integer>();int items=0,most=0;
        for(var item:net.minecraft.core.registries.BuiltInRegistries.ITEM){
            var id=net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(item);
            if(!id.getNamespace().equals("bwr"))continue;
            var model=event.getModels().get(ModelResourceLocation.inventory(id));
            if(model==null)throw new IllegalStateException("No inventory model: "+id);
            var gui=model.applyTransform(ItemDisplayContext.GUI,new PoseStack(),false);
            var quads=new java.util.ArrayList<>(gui.getQuads(null,null,RandomSource.create(0)));
            for(var side:net.minecraft.core.Direction.values())quads.addAll(gui.getQuads(null,side,RandomSource.create(0)));
            // A sprite is one pixel thick about the middle of the slot; anything deeper is a mesh.
            boolean sprite=true;
            for(var q:quads){int[] data=q.getVertices();int stride=data.length/4;
                for(int v=0;v<4;v++){float z=Float.intBitsToFloat(data[v*stride+2]);if(z<7.4F/16||z>8.6F/16)sprite=false;}}
            boolean painted=item instanceof net.minecraft.world.item.BlockItem block
                    &&block.getBlock().getStateDefinition().getProperties().contains(dev.bwr.mod.panel.PanelFinish.FINISH);
            int limit=sprite?SPRITE_LIMIT:painted?PAINTED_MESH_LIMIT:MESH_LIMIT;
            if(quads.size()>limit)heavy.put(id.getPath(),quads.size());
            com.mojang.logging.LogUtils.getLogger().info("INVENTORY QUADS {} {} ({})",id.getPath(),quads.size(),sprite?"sprite":painted?"painted mesh":"mesh");
            items++;most=Math.max(most,sprite?0:quads.size());
        }
        if(!heavy.isEmpty())throw new IllegalStateException("Heavy GUI models (give them a flat icon): "+heavy);
        com.mojang.logging.LogUtils.getLogger().info("INVENTORY QUAD MODEL CHECK PASS: {} items, no GUI mesh over {} quads (painted {}), no sprite over {}; largest mesh {}",items,MESH_LIMIT,PAINTED_MESH_LIMIT,SPRITE_LIMIT,most);
    }
}

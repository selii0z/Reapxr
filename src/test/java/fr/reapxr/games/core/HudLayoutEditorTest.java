package fr.reapxr.games.core;
import java.nio.file.*;
import java.io.IOException;
import java.util.*;
import static fr.reapxr.games.core.GameCoordinator.Mode;
import static fr.reapxr.games.core.HudProfiles.*;
public final class HudLayoutEditorTest {
    static int checks;
    static void ok(boolean b){checks++;if(!b)throw new AssertionError("HUD editor "+checks);}
    public static void main(String[] args)throws Exception{
        var live=new HudProfiles();var edit=new HudLayoutEditor(live,Mode.DOMINATION);var dir=Files.createTempDirectory("hud-edit");var file=dir.resolve("hud.properties");
        try{
            ok(!edit.dirty());edit.select(Element.HEALTH);var old=edit.placement();edit.move(10000,-10,320,180);ok(edit.placement().x()==1&&edit.placement().y()==0);ok(live.view(Mode.DOMINATION).get(Element.HEALTH).equals(old));
            edit.scale(Integer.MAX_VALUE);ok(edit.placement().scale()==150);edit.scale(Integer.MIN_VALUE);ok(edit.placement().scale()==50);edit.opacity(Integer.MIN_VALUE);ok(edit.placement().opacity()==10);edit.opacity(Integer.MAX_VALUE);ok(edit.placement().opacity()==100);edit.toggle();ok(!edit.placement().visible());
            var saved=edit.placement();edit.mode(Mode.BATTLE_ROYALE);edit.select(Element.HEALTH);ok(edit.placement().equals(old));edit.mode(Mode.DOMINATION);edit.select(Element.HEALTH);ok(edit.placement().equals(saved));
            try{edit.save(dir);throw new AssertionError("Expected failure");}catch(IOException expected){ok(edit.dirty()&&live.view(Mode.DOMINATION).get(Element.HEALTH).equals(old));}
            edit.save(file);ok(!edit.dirty());ok(live.view(Mode.DOMINATION).get(Element.HEALTH).equals(saved));ok(HudProfiles.load(file).view(Mode.DOMINATION).equals(live.view(Mode.DOMINATION)));
            edit.resetMode();ok(edit.dirty());edit.discard();ok(!edit.dirty()&&edit.placement().equals(saved));
            for(var mode:Mode.values()){edit.mode(mode);for(var e:HudProfiles.supported(mode)){edit.select(e);for(int[] dim:new int[][]{{320,180},{1920,1080},{15,9}}){edit.move(9999,9999,dim[0],dim[1]);var px=edit.pixel(e,dim[0],dim[1]);ok(px.x()>=0&&px.y()>=0&&px.x()+px.width()<=dim[0]&&px.y()+px.height()<=dim[1]);}}}
            edit.discard();ok(!edit.dirty());edit.mode(Mode.ZOMBIES);try{edit.select(Element.GAS);throw new AssertionError();}catch(IllegalArgumentException expected){checks++;}try{edit.move(Double.NaN,0,320,180);throw new AssertionError();}catch(IllegalArgumentException expected){checks++;}
            edit.mode(Mode.DOMINATION);edit.resetMode();edit.save(file);ok(live.view(Mode.DOMINATION).equals(new HudProfiles().view(Mode.DOMINATION)));for(var m:Mode.values())ok(HudProfiles.load(file).view(m).equals(live.view(m)));
        }finally{try(var files=Files.walk(dir)){for(var p:files.sorted(Comparator.reverseOrder()).toList())Files.deleteIfExists(p);}}
        System.out.println("PASS: "+checks+" checks (transactional HUD editing, bounds, mode isolation, persistence and failed saves)");
    }
}

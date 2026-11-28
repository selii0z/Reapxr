package fr.reapxr.games.core;

import java.util.*;
import static fr.reapxr.games.core.ArenaDefinition.*;
import static fr.reapxr.games.core.MapRotation.Variant.*;

/** Deterministic disposable PvP development layouts. Geometry only: does not publish,
 * mount, load chunks or mark a map available. Native loader must validate the terrain. */
public final class PvpTrialMaps {
    private PvpTrialMaps() {}
    public static final int FLOOR = 63;
    public static List<ArenaDefinition> definitions() {
        return List.of(royale(), domination(), deathmatch());
    }
    private static Block at(int x,int z) { return new Block(x,FLOOR+1,z); }
    private static Bounds bounds(int x,int width) {
        return new Bounds(new Block(x,FLOOR,0),new Block(x+width-1,FLOOR+8,width-1));
    }
    private static List<Block> grid(int x,int columns,int rows,int step,int offset) {
        var result=new ArrayList<Block>();
        for(int z=0;z<rows;z++)for(int col=0;col<columns;col++)result.add(at(x+offset+col*step,offset+z*step));
        return List.copyOf(result);
    }
    private static ArenaDefinition royale() {
        // 128 x 128 is large enough for GasZone.standard; positions serve up to 100 fighters.
        int x=0;
        return new ArenaDefinition("trial-br",Set.of(BR),16,100,bounds(x,128),grid(x,10,10,11,14),Map.of(),
                Set.of(at(x+32,32),at(x+64,32),at(x+96,32),at(x+32,96),at(x+96,96)),
                Set.of(at(x+64,64),at(x+64,96)),Set.of());
    }
    private static ArenaDefinition domination() {
        int x=160;
        var objectives=Map.of("A",new Zone(at(x+12,32),4),"B",new Zone(at(x+32,32),4),"C",new Zone(at(x+51,32),4),
                "D",new Zone(at(x+32,13),4),"E",new Zone(at(x+32,51),4));
        return new ArenaDefinition("trial-domination",Set.of(DOMINATION,GRANDE_DOMINATION),2,64,bounds(x,64),grid(x,8,8,7,5),objectives,Set.of(),Set.of(),Set.of());
    }
    private static ArenaDefinition deathmatch() {
        int x=256;
        return new ArenaDefinition("trial-deathmatch",Set.of(TEAM,INDIVIDUAL),2,64,bounds(x,64),grid(x,8,8,7,5),Map.of(),Set.of(),Set.of(),Set.of());
    }
}

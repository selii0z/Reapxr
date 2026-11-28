package fr.reapxr.games.neoforge;

import fr.reapxr.games.core.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import java.io.IOException;
import java.util.*;

/** Native candidate. The central session port must supply authenticated entity authorization
 * and apply human life transitions (respawn/downed/spectator) before health projection. */
public final class MinecraftMatchFrame {
    public interface Authority {
        boolean authorized(UUID session,PhysicalMatchFrame.Member member,LivingEntity entity)throws IOException;
        void humanLife(ServerPlayer player,PhysicalMatchFrame.Member member)throws IOException;
    }
    private final ServerLevel level;private final ArenaDefinition map;private final UUID session;private final Authority authority;
    public MinecraftMatchFrame(ServerLevel level,ArenaDefinition map,UUID session,Authority authority){this.level=Objects.requireNonNull(level);this.map=Objects.requireNonNull(map);this.session=Objects.requireNonNull(session);this.authority=Objects.requireNonNull(authority);}
    private Optional<LivingEntity> entity(PhysicalMatchFrame.Member m)throws IOException{
        if(!(level.getEntity(m.entity()) instanceof LivingEntity e)||e.level()!=level||e.isRemoved()||!e.isAlive()||!level.hasChunkAt(e.blockPosition()))return Optional.empty();
        if(m.kind()==PhysicalMatchFrame.Kind.PLAYER&&!(e instanceof ServerPlayer))return Optional.empty();
        if(m.kind()!=PhysicalMatchFrame.Kind.PLAYER&&!(e instanceof MilitaryBotEntity))return Optional.empty();
        if((m.kind()==PhysicalMatchFrame.Kind.BODY)!=MinecraftRoyaleBodies.isBody(e))return Optional.empty();
        if(!PhysicalMatchFrame.inside(map.bounds(),new BotBrain.Pos(e.getX(),e.getY(),e.getZ()))||!authority.authorized(session,m,e))return Optional.empty();
        return Optional.of(e);
    }
    public MilitaryMatchController.Frame frame(List<PhysicalMatchFrame.Member> roster,int objectives)throws IOException{
        var observations=new ArrayList<PhysicalMatchFrame.Observation>();String dim=level.dimension().location().toString();
        for(var m:roster){if(!m.active())continue;var entity=entity(m);if(entity.isEmpty())continue;var e=entity.get();if(e instanceof ServerPlayer p&&p.isSpectator())continue;
            observations.add(new PhysicalMatchFrame.Observation(session,e.getUUID(),dim,new BotBrain.Pos(e.getX(),e.getY(),e.getZ())));}
        return PhysicalMatchFrame.project(session,dim,map,objectives,roster,observations);
    }
    /** Model -> human only. Bots and disconnected bodies already have their own bridges. */
    public void projectHumans(List<PhysicalMatchFrame.Member> roster)throws IOException{
        for(var m:roster){if(m.kind()!=PhysicalMatchFrame.Kind.PLAYER)continue;var entity=entity(m);if(entity.isEmpty())continue;var p=(ServerPlayer)entity.get();authority.humanLife(p,m);
            if(m.active()&&!p.isSpectator()&&p.isAlive())p.setHealth(m.nativeHealth(p.getMaxHealth()));}
    }
}

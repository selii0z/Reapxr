package fr.reapxr.games.neoforge;
import fr.reapxr.games.core.*;
import java.io.IOException;
import java.util.*;
/** Candidate delegation for the central controller port, one bridge per mounted match. */
public final class MinecraftRoyaleBodyPort {
    private final RoyaleBodyBridge<MilitaryBotEntity> bridge;
    public MinecraftRoyaleBodyPort(UUID session,MinecraftRoyaleBodies world){bridge=new RoyaleBodyBridge<>(session,world);}
    public boolean parkRoyaleBody(UUID s,UUID p,UUID e,RoyaleMatch.View view)throws IOException{return bridge.park(s,p,e,view);}
    public void projectRoyaleBody(UUID s,UUID p,UUID e,RoyaleMatch.View view)throws IOException{bridge.project(s,p,e,view);}
    public boolean resumeRoyaleBody(UUID s,UUID p,UUID e,RoyaleMatch.View view)throws IOException{return bridge.resume(s,p,e,view);}
    public void discardRoyaleBody(UUID s,UUID p,UUID e)throws IOException{bridge.discard(s,p,e);}
    public Optional<UUID> physicalRoyaleBodyOwner(UUID s,UUID e){return bridge.owner(s,e);}
}

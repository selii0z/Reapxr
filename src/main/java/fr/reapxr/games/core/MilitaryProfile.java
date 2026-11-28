package fr.reapxr.games.core;
import java.time.*;
import java.util.*;
import static fr.reapxr.games.core.MilitaryChallenges.*;
/** Immutable transaction boundary for one human player's military state. */
public record MilitaryProfile(UUID player, Snapshot challenges, MilitaryArmory.Snapshot armory,
    MilitaryStatistics.Snapshot statistics, MilitaryCosmetics.Selection cosmetics, Active active) {
    public record Active(UUID id, Mode mode, String map, boolean eligible, long militaryXp, long weaponXp) {
        public Active { Objects.requireNonNull(id); Objects.requireNonNull(mode); Objects.requireNonNull(map); if(map.isBlank()||map.length()>160||militaryXp<0||weaponXp<0)throw new IllegalArgumentException("Active match"); }
    }
    public MilitaryProfile {
        Objects.requireNonNull(player); Objects.requireNonNull(challenges); Objects.requireNonNull(armory); Objects.requireNonNull(statistics); Objects.requireNonNull(cosmetics);
        if(!player.equals(statistics.player())||challenges.open()!=(active!=null)||statistics.lastSequence()>challenges.match()|| (active!=null&&statistics.lastSequence()>=challenges.match()))throw new IllegalArgumentException("Profile identity/session");
        MilitaryCosmetics.select(challenges,cosmetics.operator(),cosmetics.title(),cosmetics.callingCard());
    }
    public static MilitaryProfile initial(UUID player,LocalDate date,long seed,ArmoryCatalog catalog,java.util.function.IntToLongFunction curve){
        var c=new MilitaryChallenges(date,seed,curve).snapshot();return new MilitaryProfile(player,c,new MilitaryArmory(catalog).snapshot(),new MilitaryStatistics(player).snapshot(),MilitaryCosmetics.defaults(c),null);
    }
}

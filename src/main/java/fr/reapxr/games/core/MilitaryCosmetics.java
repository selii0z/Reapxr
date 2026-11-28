package fr.reapxr.games.core;

import java.util.*;
import static fr.reapxr.games.core.MilitaryChallenges.*;

/** Cosmetic metadata and ownership derived from permanent achievement counters.
 * No skin, texture or gameplay modifiers are supplied by this model. */
public final class MilitaryCosmetics {
    private MilitaryCosmetics() {}
    public enum Kind { OPERATOR, TITLE, CALLING_CARD }
    public enum Requirement { RANK, PERMANENT_CHALLENGES, MEDAL }
    public record Cosmetic(String id,Kind kind,String name,Requirement requirement,Medal medal,long target) {
        public Cosmetic{Objects.requireNonNull(id);Objects.requireNonNull(kind);Objects.requireNonNull(name);Objects.requireNonNull(requirement);if(target<0||(requirement==Requirement.MEDAL)!=(medal!=null))throw new IllegalArgumentException();}
        public boolean unlocked(Snapshot s){return switch(requirement){case RANK->s.highestRank()>=target;case PERMANENT_CHALLENGES->s.completed().getOrDefault(Period.PERMANENT,0L)>=target;case MEDAL->s.medals().getOrDefault(medal,0L)>=target;};}
    }
    public record Selection(String operator,String title,String callingCard) {}
    private static final String[] OPERATORS={"Forestier","Désertique","Urbain","Arctique","Sentinelle","Éclaireur","Spectre","Vigie","Tempête","Bastion","Nomade","Ombre","Saphir","Cendre","Aurore","Obsidienne","Titan","Phénix","Élite","Légende"};
    private static final String[] THEMES={"Duel","Conquête","Défense","Précision","Entraide","Ravitaillement","Victoire","Série","Persévérance","Apocalypse"};
    private static final Medal[] MEDALS={Medal.DOUBLE_KILL,Medal.CAPTURE,Medal.DEFENSE,Medal.HEADSHOT,Medal.REVIVE,Medal.CONTRACT,Medal.WIN,Medal.FIVE_STREAK,Medal.TEN_STREAK,Medal.NUCLEAR};
    private static final String[] TITLE_TIERS={"Recrue","Apprenti","Initié","Confirmé","Spécialiste","Vétéran","Expert","Maître","Émérite","Légende"};
    private static final String[] CARD_TIERS={"Bronze","Argent","Or","Platine","Étoile"};
    public static final List<Cosmetic> CATALOG=create();
    private static final Map<String,Cosmetic> BY_ID=index();
    private static String id(Kind kind,int n){return kind.name().toLowerCase(Locale.ROOT)+String.format(Locale.ROOT,"_%03d",n+1);}
    private static List<Cosmetic> create(){var out=new ArrayList<Cosmetic>();
        int[] ranks={1,10,20,30,40,55,56,111,166,221,276,331,386,441,496,551,606,705,1005,1605};
        for(int i=0;i<OPERATORS.length;i++)out.add(new Cosmetic(id(Kind.OPERATOR,i),Kind.OPERATOR,OPERATORS[i],Requirement.RANK,null,ranks[i]));
        for(int i=0;i<100;i++){int theme=i%10,tier=i/10;out.add(new Cosmetic(id(Kind.TITLE,i),Kind.TITLE,TITLE_TIERS[tier]+" — "+THEMES[theme],Requirement.MEDAL,MEDALS[theme],theme==9?tier+1:5L*(tier+1)*(tier+1)));}
        for(int i=0;i<50;i++){int theme=i%10,tier=i/10;out.add(new Cosmetic(id(Kind.CALLING_CARD,i),Kind.CALLING_CARD,THEMES[theme]+" — "+CARD_TIERS[tier],Requirement.PERMANENT_CHALLENGES,null,4L*(i+1)));}
        return List.copyOf(out);
    }
    private static Map<String,Cosmetic> index(){var m=new HashMap<String,Cosmetic>();for(var c:CATALOG)if(m.put(c.id,c)!=null)throw new IllegalStateException("Duplicate cosmetic");return Map.copyOf(m);}
    public static Set<String> owned(Snapshot s){var result=new HashSet<String>();for(var c:CATALOG)if(c.unlocked(s))result.add(c.id);return Set.copyOf(result);}
    private static void validate(String id,Kind kind,Snapshot snapshot){if(id==null)return;var c=BY_ID.get(id);if(c==null||c.kind!=kind||!c.unlocked(snapshot))throw new IllegalArgumentException("Cosmetic locked or wrong category: "+id);}
    public static Selection select(Snapshot snapshot,String operator,String title,String callingCard){validate(operator,Kind.OPERATOR,snapshot);validate(title,Kind.TITLE,snapshot);validate(callingCard,Kind.CALLING_CARD,snapshot);return new Selection(operator,title,callingCard);}
    public static Selection defaults(Snapshot snapshot){return select(snapshot,"operator_001",null,null);}
}

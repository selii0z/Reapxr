package fr.reapxr.games.core;

import java.io.IOException;
import java.util.*;
import java.util.function.*;
import static fr.reapxr.games.core.MapRotation.Variant;

/** Server-thread menu and lobby model. Network handlers must supply authenticated sender IDs.
 * No client-supplied roster, rank, map or session ID is accepted as launch authority. */
public final class GamesLobby {
    public enum Page { HOME, LOBBY, ARMORY, PROGRESSION, CHALLENGES, STATISTICS, GROUP, HUD }
    public enum Preset { QUICK, CUSTOM }
    public record Settings(Variant variant, Preset preset, int fighters, int squadSize,
                           BotDifficulty difficulty, boolean fillBots, ArenaMatch.Rules rules,
                           Set<String> allowedWeapons, boolean perks, boolean equipment, boolean streaks) {
        public Settings { Objects.requireNonNull(variant); Objects.requireNonNull(preset); Objects.requireNonNull(difficulty);
            allowedWeapons=Set.copyOf(allowedWeapons); if(allowedWeapons.size()>256)throw new IllegalArgumentException("Arsenal limit"); }
        public static Settings quick(Variant v){
            if(v==Variant.ZOMBIES)throw new IllegalArgumentException("Use existing Zombies screen");
            int n=switch(v){case BR->60;case GRANDE_DOMINATION->32;default->12;};
            return new Settings(v,Preset.QUICK,n,v==Variant.BR?4:0,BotDifficulty.NORMAL,true,
                v==Variant.BR?null:ArenaMatch.Rules.standard(arenaVariant(v)),Set.of(),true,true,true);
        }
        /** Canonical 60-fighter BR, with the squad size explicitly selected in the lobby. */
        public static Settings royale60(int squad){
            if(squad<1||squad>4)throw new IllegalArgumentException("Squad size");
            if(squad==4)return quick(Variant.BR);
            return new Settings(Variant.BR,Preset.CUSTOM,60,squad,BotDifficulty.NORMAL,true,null,Set.of(),true,true,true);
        }
        public boolean teamMatch(){return variant==Variant.TEAM||variant==Variant.DOMINATION||variant==Variant.GRANDE_DOMINATION;}
        public GameCoordinator.Mode mode(){return switch(variant){case BR->GameCoordinator.Mode.BATTLE_ROYALE;case DOMINATION,GRANDE_DOMINATION->GameCoordinator.Mode.DOMINATION;case TEAM,INDIVIDUAL->GameCoordinator.Mode.MATCH_A_MORT;case ZOMBIES->GameCoordinator.Mode.ZOMBIES;};}
    }
    public record Policy(Set<GameCoordinator.Mode> enabled,int maxFighters,int maxBots){
        public Policy{enabled=Set.copyOf(enabled);if(maxFighters<2||maxFighters>100||maxBots<0||maxBots>100)throw new IllegalArgumentException("Limits");}
    }
    public record Draft(UUID party, UUID token, long revision, UUID leader, List<UUID> members,
                        Settings settings, Map<UUID,ArenaMatch.Side> sides){
        public Draft{members=List.copyOf(members);sides=Map.copyOf(sides);}
    }
    public record View(Draft draft,boolean leader,boolean busy,List<String> compatibleMaps,List<String> issues){
        public View{compatibleMaps=List.copyOf(compatibleMaps);issues=List.copyOf(issues);}
        public boolean canLaunch(){return leader&&!busy&&issues.isEmpty();}
    }
    public record Plan(Settings settings, Set<UUID> humans,List<ArenaMatch.Fighter> arena,List<RoyaleMatch.Fighter> royale,boolean progressionEligible,String mapId){
        public Plan(Settings settings,Set<UUID> humans,List<ArenaMatch.Fighter> arena,List<RoyaleMatch.Fighter> royale,boolean progressionEligible){this(settings,humans,arena,royale,progressionEligible,null);}
        public Plan{humans=Set.copyOf(humans);arena=List.copyOf(arena);royale=List.copyOf(royale);validateMapId(mapId);}
    }
    /** Must reserve and prepare through ServerMatchLifecycle on this same thread, checking actual map availability.
     * It must not bypass legacy Zombies guard or restore/cleanup requirements. */
    @FunctionalInterface public interface Launcher { UUID launch(Plan plan)throws IOException; }
    private final Thread owner=Thread.currentThread();
    private final PartyRegistry parties; private final ArmoryCatalog catalog;
    private final Supplier<Policy> policy; private final Supplier<List<MapRotation.Arena>> maps;
    private final Predicate<UUID> online; private final BooleanSupplier available; private final Launcher launcher;
    private final Map<UUID,Draft> drafts=new HashMap<>();
    // PartyRegistry replaces its immutable snapshot on every membership mutation.
    private final Map<UUID,PartyRegistry.Party> observedParties=new HashMap<>();
    static void validateMapId(String id){if(id!=null&&!id.matches("[a-z0-9][a-z0-9_-]{0,63}"))throw new IllegalArgumentException("Invalid map ID");}
    public GamesLobby(PartyRegistry parties, ArmoryCatalog catalog,Supplier<Policy> policy,Supplier<List<MapRotation.Arena>> maps,
                      Predicate<UUID> online,BooleanSupplier available,Launcher launcher){
        this.parties=Objects.requireNonNull(parties);this.catalog=Objects.requireNonNull(catalog);this.policy=Objects.requireNonNull(policy);
        this.maps=Objects.requireNonNull(maps);this.online=Objects.requireNonNull(online);this.available=Objects.requireNonNull(available);this.launcher=Objects.requireNonNull(launcher);
    }
    public record GroupView(UUID party,UUID leader,List<UUID> members,UUID invitedParty,UUID inviter,List<UUID> candidates,boolean busy){
        public GroupView{Objects.requireNonNull(party);Objects.requireNonNull(leader);members=List.copyOf(members);candidates=List.copyOf(candidates);
            if(members.isEmpty()||members.size()>100||!members.contains(leader)||new HashSet<>(members).size()!=members.size()
                ||candidates.size()>100||new HashSet<>(candidates).size()!=candidates.size()||(invitedParty==null)!=(inviter==null))throw new IllegalArgumentException("Invalid group view");}
    }
    public GroupView group(UUID sender,GamesWire.GroupAction action,UUID target,long now,Set<UUID> connected){
        thread();if(!online.test(sender)||!connected.contains(sender))throw new SecurityException("Offline player");
        var p=parties.of(sender).orElseGet(()->parties.create(sender));
        if(action!=GamesWire.GroupAction.OPEN&&!available.getAsBoolean())throw new IllegalStateException("Game in progress");
        switch(action){
            case OPEN->{}
            case INVITE->{
                if(!p.leader().equals(sender)||p.members().size()>=4||target==null||target.equals(sender)
                    ||!connected.contains(target)||!online.test(target)||!parties.canJoin(target))throw new IllegalStateException("Cannot invite");
                parties.invite(sender,target,now,1200);
            }
            case ACCEPT->{
                var invite=parties.invitation(sender,now).orElseThrow(()->new IllegalStateException("No invitation"));
                if(!invite.party().equals(target)||!connected.contains(invite.inviter())||!online.test(invite.inviter()))throw new IllegalStateException("Invitation unavailable");
                p=parties.accept(sender,target,now,4);
            }
            case DECLINE->parties.decline(sender,target,now);
            case LEAVE->{parties.leave(sender);p=parties.create(sender);}
            case KICK->{
                if(!p.leader().equals(sender)||target==null||sender.equals(target)||!p.members().contains(target))throw new SecurityException("Cannot kick");
                parties.leave(target);p=parties.of(sender).orElseThrow();
            }
        }
        prune();
        var invite=parties.invitation(sender,now).filter(i->connected.contains(i.inviter())&&online.test(i.inviter())).orElse(null);
        var candidates=connected.stream().filter(id->!id.equals(sender)&&online.test(id)&&parties.canJoin(id)).sorted().limit(100).toList();
        return new GroupView(p.id(),p.leader(),p.members(),invite==null?null:invite.party(),invite==null?null:invite.inviter(),candidates,!available.getAsBoolean());
    }
    private void thread(){if(Thread.currentThread()!=owner)throw new IllegalStateException("Not server thread");}
    private static ArenaMatch.Variant arenaVariant(Variant v){return switch(v){case TEAM->ArenaMatch.Variant.TEAM;case INDIVIDUAL->ArenaMatch.Variant.INDIVIDUAL;case DOMINATION->ArenaMatch.Variant.DOMINATION;case GRANDE_DOMINATION->ArenaMatch.Variant.GRANDE_DOMINATION;default->throw new IllegalArgumentException("Not an arena variant");};}
    public View open(UUID sender){thread();if(!online.test(sender))throw new SecurityException("Offline player");
        var p=parties.of(sender).orElseGet(()->parties.create(sender)); return view(sender,sync(p));}
    /** Call on group change/disband to prune abandoned drafts. */
    public void prune(){thread();drafts.entrySet().removeIf(e->parties.of(e.getValue().leader()).filter(p->p.id().equals(e.getKey())).isEmpty()&&e.getValue().members().stream().noneMatch(m->parties.of(m).filter(p->p.id().equals(e.getKey())).isPresent()));observedParties.keySet().retainAll(drafts.keySet());}
    private Draft sync(PartyRegistry.Party p){var old=drafts.get(p.id());var observed=observedParties.put(p.id(),p);
        if(old==null){var d=new Draft(p.id(),UUID.randomUUID(),0,p.leader(),p.members(),Settings.quick(Variant.TEAM),Map.of());drafts.put(p.id(),d);return d;}
        if(observed==p)return old;
        // Even a leave/rejoin that produces the same roster must invalidate the old token revision.
        return save(old,p.leader(),p.members(),old.settings(),Map.of());
    }
    private Draft save(Draft old,UUID leader,List<UUID> members,Settings settings,Map<UUID,ArenaMatch.Side> sides){
        var d=new Draft(old.party(),old.token(),Math.incrementExact(old.revision()),leader,members,settings,sides);drafts.put(d.party(),d);return d;
    }
    private Draft require(UUID sender,UUID token,long revision,boolean leader){thread();if(!online.test(sender))throw new SecurityException("Offline player");
        var p=parties.of(sender).orElseThrow(()->new SecurityException("Not in group"));var d=sync(p);
        if(!d.token().equals(token)||d.revision()!=revision)throw new IllegalStateException("Stale lobby");
        if(leader&&!d.leader().equals(sender))throw new SecurityException("Leader required");return d;
    }
    public View configure(UUID sender,UUID token,long revision,Settings settings){var d=require(sender,token,revision,true);if(!available.getAsBoolean())throw new IllegalStateException("Server busy");
        validate(settings);return view(sender,save(d,d.leader(),d.members(),settings,d.settings().variant()==settings.variant()?d.sides():Map.of()));}
    public View chooseSide(UUID sender,UUID token,long revision,ArenaMatch.Side side){var d=require(sender,token,revision,false);
        if(!available.getAsBoolean()||!d.settings().teamMatch())throw new IllegalStateException("Team choice unavailable");
        var sides=new HashMap<>(d.sides());sides.put(sender,Objects.requireNonNull(side));if(sides.values().stream().filter(s->s==side).count()>d.settings().fighters()/2)throw new IllegalArgumentException("Team full");
        return view(sender,save(d,d.leader(),d.members(),d.settings(),sides));}
    private void validate(Settings s){Objects.requireNonNull(s);var v=s.variant();
        if(v==Variant.ZOMBIES)throw new IllegalArgumentException("Legacy Zombies screen");
        if(s.preset()==Preset.QUICK&&!s.equals(Settings.quick(v)))throw new IllegalArgumentException("Quick rules are fixed");
        int n=s.fighters();if(n<2||n>switch(v){case BR->100;case DOMINATION->32;default->64;})throw new IllegalArgumentException("Fighter count");
        if(v==Variant.BR){if(!RoyaleFormats.supports(n)||s.squadSize()<1||s.squadSize()>4||s.rules()!=null||!s.allowedWeapons().isEmpty()||!s.perks()||!s.equipment()||!s.streaks())throw new IllegalArgumentException("BR settings");}
        else {if(s.squadSize()!=0||s.teamMatch()&&n%2!=0||s.rules()==null||s.rules().variant()!=arenaVariant(v))throw new IllegalArgumentException("Arena settings");
            var r=s.rules();var standard=ArenaMatch.Rules.standard(arenaVariant(v));
            if(v==Variant.DOMINATION||v==Variant.GRANDE_DOMINATION){if(!r.equals(standard)||!s.allowedWeapons().isEmpty()||!s.perks()||!s.equipment()||!s.streaks())throw new IllegalArgumentException("Domination fixed combat rules");}
            else if(r.scoreLimit()>500||r.durationTicks()<6000||r.durationTicks()>72000||r.maxHealth()<30||r.maxHealth()>250||r.scoreIntervalTicks()!=standard.scoreIntervalTicks())throw new IllegalArgumentException("Custom bounds");
        }
        s.allowedWeapons().forEach(catalog::weapon);
    }
    private View view(UUID sender,Draft d){var s=d.settings();var p=policy.get();var issues=new ArrayList<String>();
        if(!p.enabled().contains(s.mode()))issues.add("Mode désactivé");
        if(s.fighters()>p.maxFighters())issues.add("Limite serveur de combattants");
        int bots=s.fighters()-d.members().size();if(bots<0)issues.add("Trop de joueurs");else if(bots>p.maxBots())issues.add("Limite serveur de bots");else if(bots>0&&!s.fillBots())issues.add("Places libres sans bots");
        if(d.members().stream().anyMatch(m->!online.test(m)))issues.add("Un membre est déconnecté");
        if(s.variant()==Variant.BR&&d.members().size()>s.squadSize())issues.add("Groupe trop grand pour cette escouade");
        if(s.teamMatch()){for(var side:ArenaMatch.Side.values())if(d.sides().values().stream().filter(a->a==side).count()>s.fighters()/2)issues.add("Équipe pleine");
            if(!d.sides().keySet().containsAll(d.members()))issues.add("Chaque joueur doit choisir une équipe");}
        var compatible=maps.get().stream().filter(m->m.available()&&m.variants().contains(s.variant())&&s.fighters()>=m.min()&&s.fighters()<=m.max()).map(MapRotation.Arena::id).distinct().sorted().toList();
        if(compatible.isEmpty())issues.add("Aucune carte compatible installée");
        return new View(d,d.leader().equals(sender),!available.getAsBoolean(),compatible,issues);
    }
    public UUID launch(UUID sender,UUID token,long revision)throws IOException{return launch(sender,token,revision,null);}
    public UUID launch(UUID sender,UUID token,long revision,String mapId)throws IOException{var d=require(sender,token,revision,true);validate(d.settings());validateMapId(mapId);
        var current=view(sender,d);if(!current.canLaunch())throw new IllegalStateException("Lobby not launchable");
        if(mapId!=null&&!current.compatibleMaps().contains(mapId))throw new IllegalStateException("Selected map unavailable");var s=d.settings();var humans=new LinkedHashSet<>(d.members());var used=new HashSet<>(humans);
        var arena=new ArrayList<ArenaMatch.Fighter>();var royale=new ArrayList<RoyaleMatch.Fighter>();
        if(s.variant()==Variant.BR){for(UUID h:humans)royale.add(new RoyaleMatch.Fighter(h,0,false));for(int i=humans.size();i<s.fighters();i++)royale.add(new RoyaleMatch.Fighter(botId(used),i/s.squadSize(),true));}
        else {for(UUID h:humans)arena.add(new ArenaMatch.Fighter(h,s.teamMatch()?d.sides().get(h):null,false));
            if(s.teamMatch()){for(var side:ArenaMatch.Side.values()){long count=arena.stream().filter(a->a.side()==side).count();for(long i=count;i<s.fighters()/2;i++)arena.add(new ArenaMatch.Fighter(botId(used),side,true));}}
            else for(int i=humans.size();i<s.fighters();i++)arena.add(new ArenaMatch.Fighter(botId(used),null,true));}
        // Conservative anti-farm provisional policy: only standard combat settings qualify; valid fighter formats and difficulty remain eligible.
        var q=Settings.quick(s.variant());boolean eligible=Objects.equals(s.rules(),q.rules())&&s.allowedWeapons().isEmpty()&&s.perks()&&s.equipment()&&s.streaks();
        var plan=new Plan(s,humans,arena,royale,eligible,mapId);
        // Invalidate repeated launch requests even if the native launch fails. Reopening provides fresh revision.
        save(d,d.leader(),d.members(),s,d.sides());return Objects.requireNonNull(launcher.launch(plan));
    }
    private static UUID botId(Set<UUID> used){UUID id;do{id=UUID.randomUUID();}while(!used.add(id));return id;}
}

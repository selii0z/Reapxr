package fr.reapxr.games.core;

import java.io.IOException;
import java.time.*;
import java.util.*;
import java.util.function.Predicate;
import java.util.function.Function;
import static fr.reapxr.games.core.MilitaryEquipment.*;

/** Server-owned paginated menus. A client can only click a row from its latest page;
 * no client-supplied profile, loadout, unlock, XP or player ID is accepted. */
public final class MilitaryMenus {
    public enum Section { RANK, ARMORY, CLASSES, CHALLENGES, STATISTICS, COSMETICS, LEADERBOARDS, RESULTS }
    public record Row(String label,String detail,boolean enabled,String visual) {
        public Row(String label,String detail,boolean enabled){this(label,detail,enabled,null);}
        public Row {Objects.requireNonNull(label);Objects.requireNonNull(detail);MilitaryVisualAssets.validate(visual);if(visual!=null&&!visual.startsWith("card/")&&!visual.startsWith("operator/"))throw new IllegalArgumentException("Row visual");}
    }
    public record Page(long revision,Section section,String title,String subtitle,List<Row> rows,String emblem) {
        public Page(long revision,Section section,String title,String subtitle,List<Row> rows){this(revision,section,title,subtitle,rows,null);}
        public Page {if(revision<=0||rows.size()>10)throw new IllegalArgumentException("Menu bounds");Objects.requireNonNull(section);Objects.requireNonNull(title);Objects.requireNonNull(subtitle);rows=List.copyOf(rows);MilitaryVisualAssets.validate(emblem);if(emblem!=null&&!emblem.startsWith("rank/"))throw new IllegalArgumentException("Page emblem");}
    }
    private enum Kind { ROOT, WEAPON, CAMOUFLAGES, CLASS, PRESET, PRIMARY, SECONDARY, ACCESSORY_PRIMARY, ACCESSORY_SECONDARY, PERK, OFFENSIVE, TACTICAL, BONUS, PERIOD, CONFIRM, STATS, COSMETIC_KIND, RANKING, RANKING_MODE, REPORT }
    private record Query(Section section,Kind kind,int slot,String key,int offset) {
        Query at(int n){return new Query(section,kind,slot,key,n);}
    }
    @FunctionalInterface private interface Action { Query apply() throws IOException; }
    private record Entry(Row row,Action action){}
    @FunctionalInterface interface SelectClass {void select(UUID session,UUID player,MatchLoadouts.Selection choice)throws IOException;}
    private final Function<UUID,Optional<UUID>> classWindow;private final SelectClass selectClass;
    private final MilitaryProgressService service;private final ArmoryCatalog catalog;private final MilitaryMenuViews views;private final Clock clock;private final Predicate<UUID> editable;
    public MilitaryMenus(MilitaryProgressService service,ArmoryCatalog catalog,Clock clock,Predicate<UUID> editable){this(service,catalog,clock,editable,p->Optional.empty(),(s,p,c)->{throw new SecurityException("Class selection unavailable");});}
    MilitaryMenus(MilitaryProgressService service,ArmoryCatalog catalog,Clock clock,Predicate<UUID> editable,Function<UUID,Optional<UUID>> classWindow,SelectClass selectClass){this.classWindow=Objects.requireNonNull(classWindow);this.selectClass=Objects.requireNonNull(selectClass);this.service=Objects.requireNonNull(service);this.catalog=Objects.requireNonNull(catalog);this.views=service.menuViews();this.clock=Objects.requireNonNull(clock);this.editable=Objects.requireNonNull(editable);}
    public Session connect(UUID player){return new Session(Objects.requireNonNull(player));}
    private MilitaryProfile load(UUID p)throws IOException{return service.loadOrCreate(p,LocalDate.now(clock),p.getMostSignificantBits()^p.getLeastSignificantBits());}
    private static Query root(Section s){return new Query(s,Kind.ROOT,0,"",0);}
    public final class Session {
        private final UUID player;private long revision;private Page page;private List<Entry> actions=List.of();
        private Session(UUID p){player=p;}
        public Page open(Section s)throws IOException{return build(root(Objects.requireNonNull(s)));}
        public Page report(long sequence)throws IOException{if(sequence<=0)throw new IllegalArgumentException("Report sequence");return build(new Query(Section.RESULTS,Kind.REPORT,0,Long.toString(sequence),0));}
        private Entry chooseClass(UUID match,MatchLoadouts.Selection choice,MilitaryArmory arm,MilitaryRank rank,String label,Query back){
            String detail;boolean enabled;
            try{var l=MatchLoadouts.resolve(arm,rank,choice);detail=l.primary().id()+" / "+l.secondary().id();enabled=true;}catch(IllegalArgumentException|IllegalStateException e){detail="Indisponible ou verrouillée";enabled=false;}
            return new Entry(new Row(label,detail,enabled),()->{selectClass.select(match,player,choice);return back;});
        }
        public Page click(long rev,int index)throws IOException{
            if(page==null||page.revision()!=rev)throw new IllegalStateException("Stale menu");
            if(index<0||index>=actions.size())throw new IllegalArgumentException("Menu row");
            Entry e=actions.get(index);if(!e.row.enabled()||e.action==null)throw new SecurityException("Disabled menu row");
            page=null;actions=List.of();return build(e.action.apply());
        }
        private void mutable(MilitaryProfile expected)throws IOException{
            if(!editable.test(player)||expected.active()!=null)throw new SecurityException("Edit during match");
            if(!load(player).equals(expected))throw new IllegalStateException("Profile changed; reopen menu");
        }
        private Entry save(String label,String detail,MilitaryProfile p,int slot,MilitaryArmory.Loadout l,Query back){
            boolean ok=editable.test(player)&&p.active()==null&&p.challenges().rank().customClasses();
            if(ok)try{MilitaryArmory.restore(catalog,p.armory()).validate(l,p.challenges().rank());}catch(IllegalArgumentException ex){ok=false;}
            return new Entry(new Row(label,detail,ok),()->{mutable(p);service.saveClass(player,slot,l);return back;});
        }
        private Entry cosmeticAction(String label,String detail,MilitaryProfile p,MilitaryCosmetics.Kind kind,String id,Query back,boolean enabled){
            return new Entry(new Row(label,detail,enabled&&editable.test(player)&&p.active()==null,(switch(kind){case CALLING_CARD->MilitaryVisualAssets.card(id);case OPERATOR->MilitaryVisualAssets.portrait(id);case TITLE->Optional.<MilitaryVisualAssets.Texture>empty();}).map(MilitaryVisualAssets.Texture::id).orElse(null)),()->{mutable(p);var old=p.cosmetics();service.selectCosmetics(player,kind==MilitaryCosmetics.Kind.OPERATOR?id:old.operator(),kind==MilitaryCosmetics.Kind.TITLE?id:old.title(),kind==MilitaryCosmetics.Kind.CALLING_CARD?id:old.callingCard());return back;});
        }
        private Page build(Query q)throws IOException{
            var p=load(player);var h=views.home(p,LocalDate.now(clock));var rank=h.rank().rank();var arm=MilitaryArmory.restore(catalog,p.armory());
            var entries=new ArrayList<Entry>();String title="",sub="";Query back=new Query(q.section,Kind.CLASS,q.slot,"",0);
            switch(q.kind){
                case ROOT -> {switch(q.section){
                    case RANK -> {title="Progression militaire";sub="Grade "+rank.level()+" · Prestige "+rank.prestige()+" · "+rank.xp()+" / "+h.rank().requiredXp()+" XP";
                        entries.add(nav("Passer au prestige suivant","Réinitialise le grade et les accès, conserve la maîtrise des armes",h.rank().canPrestige()&&editable.test(player),new Query(q.section,Kind.CONFIRM,0,"",0)));
                        for(var u:h.rank().unlocks())entries.add(info(u.id(),u.category()+" · Grade "+u.rank()+" · "+(u.unlocked()?"Débloqué":"Verrouillé")));}
                    case ARMORY -> {title="Armurerie";sub=h.weapons().size()+" armes TaCZ";for(var w:h.weapons())entries.add(nav(w.id(),w.type()+" · Grade "+w.requiredRank()+" · Niveau "+w.level()+" / 50 · "+(w.unlocked()?"Débloquée":"Verrouillée"),true,new Query(q.section,Kind.WEAPON,0,w.id(),0)));}
                    case CLASSES -> {var window=classWindow.apply(player);if(window.isPresent()){
                        title="Choisir une classe";sub="Équipement appliqué à la prochaine apparition";UUID match=window.orElseThrow();
                        for(int i=0;i<arm.presets().size();i++)entries.add(chooseClass(match,new MatchLoadouts.Selection(false,i),arm,rank,"Choisir — "+arm.presets().get(i).name(),root(q.section)));
                        for(int i=0;i<10;i++)entries.add(chooseClass(match,new MatchLoadouts.Selection(true,i),arm,rank,"Choisir — Classe "+(i+1)+arm.saved(i).map(l->" · "+l.name()).orElse(""),root(q.section)));
                        break;
                    }title="Classes";sub=rank.customClasses()?"10 classes personnalisables":"Personnalisation disponible au grade 4";for(int i=0;i<h.presets().size();i++){var l=h.presets().get(i);entries.add(info(l.name(),l.primary().id()+" / "+l.secondary().id()));}for(var c:h.classes())entries.add(nav("Classe "+(c.slot()+1)+(c.loadout()==null?" — Vide":" — "+c.loadout().name()),c.selectable()?"Disponible":Objects.toString(c.reason(),""),true,new Query(q.section,Kind.CLASS,c.slot(),"",0)));}
                    case STATISTICS -> {title="Statistiques militaires";sub="Consultez votre dossier par mode";entries.add(nav("Toutes les parties","Statistiques globales",true,new Query(q.section,Kind.STATS,0,"ALL",0)));for(var m:MilitaryChallenges.Mode.values())entries.add(nav(modeName(m),"Statistiques du mode",true,new Query(q.section,Kind.STATS,0,m.name(),0)));}
                    case COSMETICS -> {
                        title="Récompenses militaires";sub="Déblocages de grade et collection cosmétique";
                        var collection=MilitaryDossierViews.collection(p);
                        for(var k:MilitaryCosmetics.Kind.values())entries.add(nav(cosmeticName(k),collection.owned().getOrDefault(k,0L)+" / "+collection.total().getOrDefault(k,0L),true,new Query(q.section,Kind.COSMETIC_KIND,0,k.name(),0)));
                        var next=h.rank().unlocks().stream().filter(u->!u.unlocked()).mapToInt(MilitaryMenuViews.UnlockRow::rank).min();
                        String upcoming=next.isPresent()?"Grade "+next.getAsInt()+" · "+h.rank().unlocks().stream().filter(u->!u.unlocked()&&u.rank()==next.getAsInt()).count()+" déblocage(s)":"Tous les accès de grade sont débloqués";
                        entries.add(nav("Prochains déblocages",upcoming,true,root(Section.RANK)));
                        entries.add(nav("Armes et accessoires",h.weapons().stream().filter(MilitaryMenuViews.WeaponRow::unlocked).count()+" / "+h.weapons().size()+" armes accessibles",true,root(Section.ARMORY)));
                        entries.add(nav("Classes personnalisées",rank.customClasses()?"Disponibles":"Déblocage au grade 4",true,root(Section.CLASSES)));
                        entries.add(nav("Défis et récompenses XP","Progression quotidienne, hebdomadaire et permanente",true,root(Section.CHALLENGES)));
                    }
                    case LEADERBOARDS -> {title="Classements militaires";sub="Classements informatifs du serveur";for(var k:MilitaryLeaderboards.Category.values())entries.add(nav(rankingName(k),"Voir le classement",true,new Query(q.section,Kind.RANKING_MODE,0,k.name(),0)));}
                    case RESULTS -> {title="Historique des parties";sub="100 dernières parties maximum, y compris les parties non éligibles";for(var r:p.statistics().recent(Optional.empty()))entries.add(nav(modeName(r.mode())+" — "+reportOutcome(r),r.mapId()+" · "+r.endedAt()+" · "+(r.mode()==MilitaryChallenges.Mode.ZOMBIES?r.counts().get(MilitaryStatistics.Metric.ZOMBIE_KILLS):r.counts().kills())+" éliminations",true,new Query(q.section,Kind.REPORT,0,Long.toString(r.sequence()),0)));if(entries.isEmpty())entries.add(info("Aucune partie","Vos résultats apparaîtront ici"));}
                    case CHALLENGES -> {title="Défis";sub="Rotation du "+h.challenges().date();for(var period:MilitaryChallenges.Period.values()){var rows=challengeRows(h.challenges(),period);entries.add(nav(periodName(period),rows.stream().filter(MilitaryMenuViews.ChallengeRow::complete).count()+" / "+rows.size()+" terminés",true,new Query(q.section,Kind.PERIOD,0,period.name(),0)));}}
                }}
                case STATS -> {var filter=modeFilter(q.key);var d=MilitaryDossierViews.dossier(p,filter);var a=d.summary();title=filter.map(MilitaryMenus::modeName).orElse("Statistiques globales");sub=a.played()+" parties · "+a.wins()+" victoires";entries.add(nav("Retour","Statistiques",true,root(q.section)));
                    entries.add(info("Résultats",a.wins()+" V / "+a.losses()+" D / "+a.draws()+" N · "+a.left()+" abandons · "+a.interrupted()+" interruptions"));entries.add(info("Ratio éliminations / morts",String.format(Locale.FRANCE,"%.2f",a.counts().ratio())));entries.add(info("Taux de victoire",String.format(Locale.FRANCE,"%.1f %%",100*a.winRate())));entries.add(info("Temps de jeu",duration(a.ticks())));entries.add(info("Meilleure série",Long.toString(a.bestStreak())));entries.add(info("XP militaire / armes",a.militaryXp()+" / "+a.weaponXp()));
                    for(var m:MilitaryStatistics.Metric.values())entries.add(info(metricName(m),Long.toString(a.counts().get(m))));for(var map:d.maps())entries.add(info("Carte : "+map.map(),modeName(map.mode())+" · "+map.summary().played()+" parties · "+map.summary().wins()+" victoires"));for(var w:d.weapons())entries.add(info(w.id(),w.counts().kills()+" éliminations · Niveau "+w.level()));for(var m:MilitaryChallenges.Medal.values())if(d.medals().containsKey(m))entries.add(info("Médaille : "+m.name(),Long.toString(d.medals().get(m))));}
                case COSMETIC_KIND -> {var k=MilitaryCosmetics.Kind.valueOf(q.key);title=cosmeticName(k);sub="Les changements sont enregistrés immédiatement";entries.add(nav("Retour","Collection",true,root(q.section)));var current=p.cosmetics();entries.add(cosmeticAction("Retirer la sélection","Aucun cosmétique de cette catégorie",p,k,null,q,selected(current,k)!=null));for(var item:MilitaryDossierViews.collection(p).items())if(item.kind()==k)entries.add(cosmeticAction(item.name(),(item.selected()?"Équipé · ":item.unlocked()?"Débloqué · ":"Verrouillé · ")+item.current()+" / "+item.target()+" · "+item.requirement()+(item.medal()==null?"":" / "+item.medal()),p,k,item.id(),q,item.unlocked()&&!item.selected()));}
                case RANKING_MODE -> {var k=MilitaryLeaderboards.Category.valueOf(q.key);title=rankingName(k);sub="Choisissez la portée";entries.add(nav("Retour","Classements",true,root(q.section)));entries.add(nav("Global","Tous les modes",true,new Query(q.section,Kind.RANKING,0,k.name()+":ALL",0)));for(var m:MilitaryChallenges.Mode.values())if(MilitaryLeaderboards.supports(k,Optional.of(m)))entries.add(nav(modeName(m),"Classement par mode",true,new Query(q.section,Kind.RANKING,0,k.name()+":"+m.name(),0)));}
                case RANKING -> {var parts=q.key.split(":");var k=MilitaryLeaderboards.Category.valueOf(parts[0]);var filter=modeFilter(parts[1]);title=rankingName(k);sub=filter.map(MilitaryMenus::modeName).orElse("Global")+" · 100 premiers · Actualisation 60 s";entries.add(nav("Retour","Portée",true,new Query(q.section,Kind.RANKING_MODE,0,k.name(),0)));for(var e:MilitaryDossierViews.leaderboard(service.leaderboardProfiles(),k,filter,Optional.empty(),100))entries.add(info("#"+e.position()+" — "+(e.player().equals(player)?"Vous":e.player().toString()),Long.toString(e.value())));}
                case REPORT -> {var r=p.statistics().history().stream().filter(x->x.sequence()==Long.parseLong(q.key)).findFirst().orElseThrow(()->new IllegalStateException("Report no longer available"));title=modeName(r.mode())+" — "+reportOutcome(r);sub=r.mapId()+" · "+r.endedAt();entries.add(nav("Retour","Historique",true,root(q.section)));
                    if(r.mode()==MilitaryChallenges.Mode.DEATHMATCH||r.mode()==MilitaryChallenges.Mode.DOMINATION){
                        var counts=r.counts();
                        long shots=counts.get(MilitaryStatistics.Metric.SHOTS),hits=counts.get(MilitaryStatistics.Metric.HITS);
                        entries.add(info("Éliminations totales",Long.toString(counts.kills())));
                        entries.add(info("Morts",Long.toString(counts.get(MilitaryStatistics.Metric.DEATHS))));
                        entries.add(info("Ratio E/M",String.format(Locale.ROOT,"%.2f",counts.ratio())));
                        entries.add(info("Précision",shots==0?"—":String.format(Locale.ROOT,"%.1f %%",Math.min(100,100.0*hits/shots))));
                        entries.add(info(r.mode()==MilitaryChallenges.Mode.DOMINATION?"Captures":"Meilleure série",Long.toString(r.mode()==MilitaryChallenges.Mode.DOMINATION?counts.get(MilitaryStatistics.Metric.CAPTURES):r.bestStreak())));
                    }
                    entries.add(info("Durée",duration(r.ticks())));entries.add(info("Progression",r.eligible()?"Éligible":"Non éligible"));entries.add(info("XP militaire",Long.toString(r.militaryXp())));entries.add(info("XP d'armes",Long.toString(r.weaponXp())));if(r.mode()==MilitaryChallenges.Mode.ZOMBIES){entries.add(info("Vagues terminées",Long.toString(r.counts().get(MilitaryStatistics.Metric.ZOMBIE_WAVES))));entries.add(info("Zombies éliminés",Long.toString(r.counts().get(MilitaryStatistics.Metric.ZOMBIE_KILLS))));}if(r.placement().isPresent())entries.add(info("Placement",Integer.toString(r.placement().getAsInt())));if(r.mode()!=MilitaryChallenges.Mode.ZOMBIES&&r.mode()!=MilitaryChallenges.Mode.DEATHMATCH)entries.add(info("Meilleure série",Long.toString(r.bestStreak())));for(var m:MilitaryStatistics.Metric.values()){
                        boolean arena=r.mode()==MilitaryChallenges.Mode.DEATHMATCH||r.mode()==MilitaryChallenges.Mode.DOMINATION;
                        if(arena&&m==MilitaryStatistics.Metric.DEATHS||r.mode()==MilitaryChallenges.Mode.DOMINATION&&m==MilitaryStatistics.Metric.CAPTURES)continue;
                        if(r.mode()==MilitaryChallenges.Mode.ZOMBIES?r.counts().get(m)>0&&m!=MilitaryStatistics.Metric.ZOMBIE_WAVES&&m!=MilitaryStatistics.Metric.ZOMBIE_KILLS:m!=MilitaryStatistics.Metric.ZOMBIE_WAVES&&m!=MilitaryStatistics.Metric.ZOMBIE_KILLS)
                            entries.add(info(metricName(m),Long.toString(r.counts().get(m))));
                    }for(var w:new TreeMap<>(r.weapons()).entrySet())entries.add(info(w.getKey(),w.getValue().kills()+" éliminations"));var result=service.result(player,r.sequence());if(result.isPresent()){var delta=result.get();entries.add(info("Grade avant / après",delta.rankBefore().level()+" → "+delta.rankAfter().level()));for(var w:delta.weapons()){entries.add(info("Progression : "+w.id(),w.before().level()+" → "+w.after().level()));for(var a:w.newAccessories())entries.add(info("Accessoire débloqué",a));for(var cam:w.newCamouflages())entries.add(info("Camouflage débloqué",w.id()+" · "+cam));}for(var m:delta.medals().entrySet())entries.add(info("Médaille : "+m.getKey(),"+"+m.getValue()));for(var d:delta.completedChallenges().entrySet())entries.add(info("Défis : "+periodName(d.getKey()),"+"+d.getValue()));for(var id:delta.newCosmetics())entries.add(info("Cosmétique débloqué",id));for(var u:delta.newRankUnlocks())entries.add(info("Déblocage",u.id()+" · Grade "+u.rank()));}else entries.add(info("Détail des déblocages","Disponible uniquement pour les dernières parties de cette session serveur"));}
                case CONFIRM -> {title="Confirmer le prestige";sub="Cette action réinitialise votre grade. Les classes sauvegardées et la maîtrise des armes sont conservées.";entries.add(nav("Annuler","Retour à la progression",true,root(q.section)));entries.add(new Entry(new Row("Confirmer","Prestige "+(rank.prestige()+1),h.rank().canPrestige()&&editable.test(player)),()->{mutable(p);service.prestige(player);return root(q.section);}));}
                case WEAPON -> {var w=views.weapon(p,q.key);title=w.weapon().id();sub="Niveau "+w.weapon().level()+" / 50 · "+w.weapon().xp()+" / "+w.weapon().requiredXp()+" XP";entries.add(nav("Retour","Armurerie",true,root(q.section)));entries.add(nav("Camouflages",w.camouflages().stream().filter(MilitaryMenuViews.CamoRow::unlocked).count()+" / "+w.camouflages().size()+" débloqués",true,new Query(q.section,Kind.CAMOUFLAGES,0,q.key,0)));for(var a:w.accessories())entries.add(info(a.id(),a.slot()+" · Niveau "+a.level()+" · "+(a.unlocked()?"Débloqué":"Verrouillé")));}
                case CAMOUFLAGES -> {var w=views.weapon(p,q.key);title="Camouflages";sub=w.weapon().id()+" · "+w.camouflages().stream().filter(MilitaryMenuViews.CamoRow::unlocked).count()+" / "+w.camouflages().size()+" débloqués";
                    entries.add(nav("Retour","Fiche de l’arme",true,new Query(q.section,Kind.WEAPON,0,q.key,0)));
                    for(var c:w.camouflages())entries.add(info(camoName(c.challenge()),c.current()+" / "+c.target()+" · "+(c.unlocked()?"Débloqué":"À débloquer")));
                }
                case PERIOD -> {var period=MilitaryChallenges.Period.valueOf(q.key);title=periodName(period);sub=period==MilitaryChallenges.Period.DAILY?"Renouvellement : "+h.challenges().nextDaily():period==MilitaryChallenges.Period.WEEKLY?"Renouvellement : "+h.challenges().nextWeekly():"Défis permanents";entries.add(nav("Retour","Défis",true,root(q.section)));for(var c:challengeRows(h.challenges(),period))entries.add(info(c.challenge().metric()+" · "+c.challenge().scope(),c.current()+" / "+c.challenge().target()+" · "+c.challenge().xp()+" XP"+(c.complete()?" · Terminé":"")));}
                case CLASS -> {var l=arm.saved(q.slot).orElse(null);title="Classe "+(q.slot+1);sub=editable.test(player)&&p.active()==null?"Modification hors combat":"Consultation uniquement";entries.add(nav("Retour","Classes",true,root(q.section)));entries.add(nav("Copier une classe prédéfinie","Initialiser ou remplacer cette classe",true,new Query(q.section,Kind.PRESET,q.slot,"",0)));if(l!=null){entries.add(nav("Arme principale",l.primary().id(),true,new Query(q.section,Kind.PRIMARY,q.slot,"",0)));entries.add(nav("Arme secondaire",l.secondary().id(),true,new Query(q.section,Kind.SECONDARY,q.slot,"",0)));entries.add(nav("Accessoires principaux",String.join(", ",l.primary().attachments()),true,new Query(q.section,Kind.ACCESSORY_PRIMARY,q.slot,"",0)));entries.add(nav("Accessoires secondaires",String.join(", ",l.secondary().attachments()),true,new Query(q.section,Kind.ACCESSORY_SECONDARY,q.slot,"",0)));entries.add(nav("Atouts",l.perks().selected().toString(),true,new Query(q.section,Kind.PERK,q.slot,"",0)));entries.add(nav("Équipement offensif",l.offensive().name(),true,new Query(q.section,Kind.OFFENSIVE,q.slot,"",0)));entries.add(nav("Équipement tactique",l.tactical().name(),true,new Query(q.section,Kind.TACTICAL,q.slot,"",0)));entries.add(nav("Killstreaks",l.bonuses().toString(),true,new Query(q.section,Kind.BONUS,q.slot,"",0)));}}
                case PRESET -> {title="Copier une classe";sub="Classe "+(q.slot+1);entries.add(nav("Retour","Classe",true,back));for(var l:arm.presets())entries.add(save(l.name(),l.primary().id(),p,q.slot,l,back));}
                default -> {var l=arm.saved(q.slot).orElseThrow(()->new IllegalStateException("Empty class"));title="Modifier la classe "+(q.slot+1);sub="Les changements sont enregistrés immédiatement";entries.add(nav("Retour","Classe",true,back));
                    switch(q.kind){
                        case PRIMARY,SECONDARY -> {boolean primary=q.kind==Kind.PRIMARY;for(var w:h.weapons())if(primary?!w.secondary():w.secondary()||l.perks().doublePrimary()){var previous=primary?l.primary():l.secondary();boolean same=previous.id().equals(w.id());var gun=same?previous:new MilitaryArmory.GunChoice(w.id(),List.of());entries.add(save(w.id(),"Grade "+w.requiredRank()+" · "+w.type()+(same?" · Équipée":w.unlocked()?"":" · Verrouillée"),p,q.slot,new MilitaryArmory.Loadout(l.name(),primary?gun:l.primary(),primary?l.secondary():gun,l.perks(),l.offensive(),l.tactical(),l.bonuses()),back));}}
                        case ACCESSORY_PRIMARY,ACCESSORY_SECONDARY -> {boolean primary=q.kind==Kind.ACCESSORY_PRIMARY;var gun=primary?l.primary():l.secondary();for(var a:views.weapon(p,gun.id()).accessories()){var ids=new ArrayList<>(gun.attachments());boolean had=ids.remove(a.id());if(!had){ids.removeIf(id->catalog.accessory(id).slot().equals(a.slot()));ids.add(a.id());}var choice=new MilitaryArmory.GunChoice(gun.id(),ids);entries.add(save((had?"Retirer ":"Équiper ")+a.id(),a.slot()+" · Niveau "+a.level()+" · "+(had?"Équipé":!a.unlocked()?"Verrouillé":gun.attachments().stream().anyMatch(id->catalog.accessory(id).slot().equals(a.slot()))?"Remplace l’accessoire actuel":"Disponible"),p,q.slot,new MilitaryArmory.Loadout(l.name(),primary?choice:l.primary(),primary?l.secondary():choice,l.perks(),l.offensive(),l.tactical(),l.bonuses()),q));}}
                        case PERK -> {for(var perk:Perk.values()){var perks=EnumSet.copyOf(l.perks().selected());perks.removeIf(x->x.category==perk.category);perks.add(perk);entries.add(save(perk.name(),perk.category+" · Grade "+perk.rank,p,q.slot,new MilitaryArmory.Loadout(l.name(),l.primary(),l.secondary(),new Perks(perks),l.offensive(),l.tactical(),l.bonuses()),q));}}
                        case OFFENSIVE -> {for(var o:Offensive.values())entries.add(save(o.name(),"Grade "+o.rank,p,q.slot,new MilitaryArmory.Loadout(l.name(),l.primary(),l.secondary(),l.perks(),o,l.tactical(),l.bonuses()),back));}
                        case TACTICAL -> {for(var t:Tactical.values())entries.add(save(t.name(),"Grade "+t.rank,p,q.slot,new MilitaryArmory.Loadout(l.name(),l.primary(),l.secondary(),l.perks(),l.offensive(),t,l.bonuses()),back));}
                        case BONUS -> {for(var b:KillstreakTracker.Bonus.values())if(b!=KillstreakTracker.Bonus.NUKE){var set=EnumSet.noneOf(KillstreakTracker.Bonus.class);set.addAll(l.bonuses());boolean had=set.remove(b);if(!had&&set.size()==3){entries.add(info(b.name(),"Retirez un bonus avant d'en ajouter un"));continue;}if(!had)set.add(b);entries.add(save((had?"Retirer ":"Ajouter ")+b.name(),"Grade "+bonusRank(b),p,q.slot,new MilitaryArmory.Loadout(l.name(),l.primary(),l.secondary(),l.perks(),l.offensive(),l.tactical(),set),q));}}
                        default -> throw new IllegalStateException("Unknown class page");
                    }
                }
            }
            int start=Math.min(q.offset,Math.max(0,((entries.size()-1)/8)*8));var visible=new ArrayList<>(entries.subList(start,Math.min(start+8,entries.size())));
            if(start>0)visible.add(nav("Page précédente","",true,q.at(start-8)));if(start+8<entries.size())visible.add(nav("Page suivante","",true,q.at(start+8)));
            actions=List.copyOf(visible);page=new Page(++revision,q.section,title,sub,visible.stream().map(Entry::row).toList(),q.section==Section.RANK?MilitaryVisualAssets.rank(rank).id():null);return page;
        }
    }
    private static Optional<MilitaryChallenges.Mode> modeFilter(String key){return key.equals("ALL")?Optional.empty():Optional.of(MilitaryChallenges.Mode.valueOf(key));}
    private static String modeName(MilitaryChallenges.Mode m){return switch(m){case ROYALE->"Battle Royale";case DOMINATION->"Domination";case DEATHMATCH->"Match à mort";case ZOMBIES->"Zombies";};}
    private static String cosmeticName(MilitaryCosmetics.Kind k){return switch(k){case OPERATOR->"Opérateurs";case TITLE->"Titres";case CALLING_CARD->"Cartes de visite";};}
    private static String selected(MilitaryCosmetics.Selection s,MilitaryCosmetics.Kind k){return switch(k){case OPERATOR->s.operator();case TITLE->s.title();case CALLING_CARD->s.callingCard();};}
    private static String camoName(WeaponProgress.Challenge c){return switch(c){
        case ELIMINATIONS->"Éliminations";case HEADSHOTS->"Éliminations à la tête";
        case DOUBLE_KILLS->"Doubles éliminations";case FIVE_KILL_STREAKS->"Séries de cinq éliminations";
        case NO_ACCESSORIES->"Éliminations sans accessoire";case AIMED->"Éliminations en visant";
        case FULL_ACCESSORIES->"Éliminations avec tous les emplacements équipés";
    };}
    private static String reportOutcome(MilitaryStatistics.Report r){return r.mode()==MilitaryChallenges.Mode.ZOMBIES&&r.outcome()==MilitaryStatistics.Outcome.LOSS?"Survie terminée":outcomeName(r.outcome());}
    private static String outcomeName(MilitaryStatistics.Outcome o){return switch(o){case WIN->"Victoire";case LOSS->"Défaite";case DRAW->"Égalité";case LEFT->"Abandon";case INTERRUPTED->"Interruption";};}
    private static String metricName(MilitaryStatistics.Metric m){return switch(m){case PLAYER_KILLS->"Joueurs éliminés";case BOT_KILLS->"Bots éliminés";case DEATHS->"Morts";case ASSISTS->"Assistances";case HEADSHOTS->"Éliminations tête";case DAMAGE->"Dégâts";case CAPTURES->"Captures";case DEFENSES->"Défenses";case CONTRACTS->"Contrats";case REVIVES->"Réanimations";case NUKES->"Bombes nucléaires";case SHOTS->"Tirs";case HITS->"Touches";case ZOMBIE_KILLS->"Zombies éliminés";case ZOMBIE_WAVES->"Vagues terminées";};}
    private static String rankingName(MilitaryLeaderboards.Category k){return switch(k){case PRESTIGE->"Prestige";case WINS->"Victoires";case KILLS->"Éliminations";case PLAYER_KILLS->"Joueurs éliminés";case BOT_KILLS->"Bots éliminés";case BEST_STREAK->"Meilleure série";case CAPTURES->"Captures";case MASTERED_WEAPONS->"Armes maîtrisées";case CHALLENGES->"Défis terminés";case NUKES->"Bombes nucléaires";case ZOMBIE_KILLS->"Zombies éliminés";case ZOMBIE_WAVES->"Vagues Zombies cumulées";};}
    private static String duration(long ticks){long seconds=ticks/20;return (seconds/3600)+" h "+(seconds/60%60)+" min "+(seconds%60)+" s";}
    private static Entry info(String label,String detail){return new Entry(new Row(label,detail,false),null);}
    private static Entry nav(String label,String detail,boolean enabled,Query q){return new Entry(new Row(label,detail,enabled),()->q);}
    private static String periodName(MilitaryChallenges.Period p){return switch(p){case DAILY->"Quotidiens";case WEEKLY->"Hebdomadaires";case PERMANENT->"Permanents";};}
    private static List<MilitaryMenuViews.ChallengeRow> challengeRows(MilitaryMenuViews.ChallengeView c,MilitaryChallenges.Period p){return switch(p){case DAILY->c.daily();case WEEKLY->c.weekly();case PERMANENT->c.permanent();};}
}

package fr.reapxr.games.core;
import java.io.*;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import static fr.reapxr.games.core.MilitaryMenus.Section.*;
public final class MilitaryMenusTest {
    private static int n;
    static void check(boolean b){n++;if(!b)throw new AssertionError("Menu check "+n);}
    interface Attempt{void run()throws Exception;}
    static void reject(Class<? extends Throwable> type,Attempt a)throws Exception{n++;try{a.run();}catch(Throwable e){if(type.isInstance(e))return;throw new AssertionError(e);}throw new AssertionError("Expected rejection");}
    static int index(MilitaryMenus.Page p,String name){for(int i=0;i<p.rows().size();i++)if(p.rows().get(i).label().startsWith(name))return i;throw new AssertionError("Missing "+name+" in "+p);}
    static MilitaryMenus.Page click(MilitaryMenus.Session s,MilitaryMenus.Page p,String name)throws IOException{return s.click(p.revision(),index(p,name));}
    static void advance(MilitaryProfileStore store,MilitaryProgressService service,UUID id,LocalDate date,long xp)throws IOException{long seq=store.allocateMatch();var match=UUID.randomUUID();service.start(id,seq,match,MilitaryChallenges.Mode.DEATHMATCH,"terminal",true,date);service.apply(id,seq,match,new MilitaryProgressService.Event(1,date,Map.of(),Map.of(),xp,List.of(new MilitaryProgressService.WeaponAward("tacz:m4a1",1000000,Map.of()))));service.finish(new MilitaryStatistics.Report(seq,match,id,MilitaryChallenges.Mode.DEATHMATCH,"terminal",Instant.now(),1,MilitaryStatistics.Outcome.INTERRUPTED,true,OptionalInt.empty(),MilitaryStatistics.Counts.empty(),0,Map.of(),0,0));}
    static void rewardsAndActiveProfile()throws Exception{
        Path dir=Files.createTempDirectory("reapxr-rewards");
        var date=LocalDate.of(2026,11,28);var clock=Clock.fixed(date.atStartOfDay(ZoneOffset.UTC).toInstant(),ZoneOffset.UTC);
        var cat=ArmoryCatalog.base();var player=UUID.randomUUID();
        try(var store=new MilitaryProfileStore(dir)){
            var service=new MilitaryProgressService(store,cat,l->100,WeaponProgress::proposedCurve);
            var menu=new MilitaryMenus(service,cat,clock,p->true).connect(player);
            var page=menu.open(COSMETICS);check(page.title().equals("Récompenses militaires"));
            check(page.rows().get(index(page,"Classes personnalisées")).detail().contains("grade 4"));
            check(page.rows().get(index(page,"Prochains déblocages")).detail().startsWith("Grade "));
            check(click(menu,page,"Prochains").section()==RANK);
            check(click(menu,menu.open(COSMETICS),"Armes et accessoires").section()==ARMORY);
            check(click(menu,menu.open(COSMETICS),"Classes personnalisées").section()==CLASSES);
            check(click(menu,menu.open(COSMETICS),"Défis et récompenses").section()==CHALLENGES);
            var before=store.read(player).orElseThrow();page=menu.open(COSMETICS);
            check(GamesWire.decodeResponse(GamesWire.encodeResponse(new GamesWire.Envelope(1,new GamesWire.Menu(page)))).equals(new GamesWire.Envelope(1,new GamesWire.Menu(page))));
            check(store.read(player).orElseThrow().equals(before));
            advance(store,service,player,date,5500);page=menu.open(COSMETICS);
            check(page.rows().get(index(page,"Prochains déblocages")).detail().equals("Tous les accès de grade sont débloqués"));
            check(page.rows().get(index(page,"Classes personnalisées")).detail().equals("Disponibles"));
            var confirmation=click(menu,menu.open(RANK),"Passer");
            for(var mode:MilitaryChallenges.Mode.values()){
                long seq=store.allocateMatch();var id=UUID.randomUUID();var map=mode==MilitaryChallenges.Mode.ZOMBIES?"zombies:board_0":"trial";
                service.start(player,seq,id,mode,map,true,date);var active=store.read(player).orElseThrow();
                rejectsEdits(service,player,cat);check(store.read(player).orElseThrow().equals(active));
                check(!menu.open(RANK).rows().getFirst().enabled());
                service.finish(new MilitaryStatistics.Report(seq,id,player,mode,map,clock.instant(),1,MilitaryStatistics.Outcome.INTERRUPTED,true,OptionalInt.empty(),MilitaryStatistics.Counts.empty(),0,Map.of(),0,0));
            }
            reject(IllegalStateException.class,()->menu.click(confirmation.revision(),1));
            var pre=store.read(player).orElseThrow();click(menu,click(menu,menu.open(RANK),"Passer"),"Confirmer");
            var post=store.read(player).orElseThrow();check(post.challenges().rank().prestige()==1);check(post.armory().equals(pre.armory()));check(post.cosmetics().equals(pre.cosmetics()));
            check(menu.open(COSMETICS).rows().get(3).detail().startsWith("Grade "));
        }finally{try(var files=Files.walk(dir)){for(var f:files.sorted(Comparator.reverseOrder()).toList())Files.deleteIfExists(f);}}
    }
    private static void rejectsEdits(MilitaryProgressService service,UUID player,ArmoryCatalog cat)throws Exception{
        reject(IllegalStateException.class,()->service.prestige(player));
        reject(IllegalStateException.class,()->service.saveClass(player,0,new MilitaryArmory(cat).presets().getFirst()));
        reject(IllegalStateException.class,()->service.selectCosmetics(player,"operator_001",null,null));
    }
    static void armoryDetails()throws Exception{
        Path dir=Files.createTempDirectory("reapxr-armory-menu");
        var date=LocalDate.of(2026,11,28);var clock=Clock.fixed(date.atStartOfDay(ZoneOffset.UTC).toInstant(),ZoneOffset.UTC);
        var cat=ArmoryCatalog.base();var player=UUID.randomUUID();var gun="tacz:m4a1";
        try(var store=new MilitaryProfileStore(dir)){
            var service=new MilitaryProgressService(store,cat,l->100,WeaponProgress::proposedCurve);
            var menu=new MilitaryMenus(service,cat,clock,p->true).connect(player);
            var page=click(menu,menu.open(ARMORY),gun);check(page.rows().get(1).label().equals("Camouflages"));
            check(page.rows().get(1).detail().equals("0 / 7 débloqués"));
            page=click(menu,page,"Camouflages");check(page.rows().size()==8);check(page.subtitle().contains(gun));
            check(page.rows().stream().skip(1).allMatch(r->!r.enabled()&&r.detail().endsWith("À débloquer")));
            check(page.rows().get(index(page,"Éliminations à la tête")).detail().equals("0 / 100 · À débloquer"));
            check(click(menu,page,"Retour").title().equals(gun));
            long seq=store.allocateMatch();var id=UUID.randomUUID();service.start(player,seq,id,MilitaryChallenges.Mode.DEATHMATCH,"trial",true,date);
            var challenge=WeaponProgress.Challenge.HEADSHOTS;
            service.apply(player,seq,id,new MilitaryProgressService.Event(1,date,Map.of(),Map.of(),5500,List.of(new MilitaryProgressService.WeaponAward(gun,1000000,Map.of(challenge,100L)))));
            service.finish(new MilitaryStatistics.Report(seq,id,player,MilitaryChallenges.Mode.DEATHMATCH,"trial",clock.instant(),1,MilitaryStatistics.Outcome.INTERRUPTED,true,OptionalInt.empty(),MilitaryStatistics.Counts.empty(),0,Map.of(),0,0));
            page=click(menu,click(menu,menu.open(ARMORY),gun),"Camouflages");
            check(page.subtitle().contains("1 / 7 débloqués"));check(page.rows().get(index(page,"Éliminations à la tête")).detail().equals("100 / 100 · Débloqué"));
            var arm=new MilitaryArmory(cat);service.saveClass(player,0,arm.presets().getFirst());
            var cls=click(menu,menu.open(CLASSES),"Classe 1");page=click(menu,cls,"Accessoires principaux");
            var option=page.rows().stream().filter(r->r.label().startsWith("Équiper")&&r.enabled()).findFirst().orElseThrow();
            check(option.detail().endsWith("Disponible"));page=click(menu,page,option.label());
            var before=store.read(player).orElseThrow().armory().classes().get(0);check(before.primary().attachments().size()==1);
            check(page.rows().stream().anyMatch(r->r.label().startsWith("Retirer")&&r.detail().endsWith("Équipé")));
            cls=click(menu,page,"Retour");page=click(menu,cls,"Arme principale");check(page.rows().get(index(page,gun)).detail().endsWith("Équipée"));
            click(menu,page,gun);check(store.read(player).orElseThrow().armory().classes().get(0).equals(before));
            service.prestige(player);page=click(menu,click(menu,menu.open(ARMORY),gun),"Camouflages");check(page.subtitle().contains("1 / 7 débloqués"));
        }finally{try(var files=Files.walk(dir)){for(var f:files.sorted(Comparator.reverseOrder()).toList())Files.deleteIfExists(f);}}
    }
    public static void main(String[] args)throws Exception{
        armoryDetails();
        rewardsAndActiveProfile();
        Path dir=Files.createTempDirectory("fo-menus");try(var store=new MilitaryProfileStore(dir)){var cat=ArmoryCatalog.base();var service=new MilitaryProgressService(store,cat,l->100,WeaponProgress::proposedCurve);var date=LocalDate.of(2026,11,27);var clock=Clock.fixed(date.atStartOfDay(ZoneOffset.UTC).toInstant(),ZoneOffset.UTC);var editable=new AtomicBoolean(true);var menus=new MilitaryMenus(service,cat,clock,p->editable.get());UUID a=UUID.randomUUID(),b=UUID.randomUUID();var sa=menus.connect(a);var sb=menus.connect(b);
            var p=sa.open(RANK);check(p.subtitle().contains("Grade 1"));check("rank/grade_01".equals(p.emblem()));check(!p.rows().getFirst().enabled());var init=p;reject(SecurityException.class,()->sa.click(init.revision(),0));reject(IllegalArgumentException.class,()->sa.click(init.revision(),99));
            p=sa.open(CLASSES);var cls=click(sa,p,"Classe 1");var presets=click(sa,cls,"Copier");check(!presets.rows().get(1).enabled());var lockedPresets=presets;reject(SecurityException.class,()->sa.click(lockedPresets.revision(),1));reject(IllegalStateException.class,()->sa.click(init.revision(),0));
            advance(store,service,a,date,5500);p=sa.open(CLASSES);cls=click(sa,p,"Classe 1");presets=click(sa,cls,"Copier");check(presets.rows().get(1).enabled());var oldPresets=presets;cls=click(sa,presets,"Assaut");check(store.read(a).orElseThrow().armory().classes().get(0).primary().id().equals("tacz:m4a1"));reject(IllegalStateException.class,()->sa.click(oldPresets.revision(),1));
            p=click(sa,cls,"Accessoires principaux");var selected=p.rows().stream().filter(r->r.label().startsWith("Équiper")&&r.enabled()).findFirst().orElseThrow();p=click(sa,p,selected.label());check(store.read(a).orElseThrow().armory().classes().get(0).primary().attachments().size()==1);check(p.rows().stream().anyMatch(r->r.label().startsWith("Retirer")));p=click(sa,p,"Retirer");check(store.read(a).orElseThrow().armory().classes().get(0).primary().attachments().isEmpty());
            cls=click(sa,p,"Retour");p=click(sa,cls,"Atouts");p=click(sa,p,"FAST_RELOAD");check(store.read(a).orElseThrow().armory().classes().get(0).perks().has(MilitaryEquipment.Perk.FAST_RELOAD));cls=click(sa,p,"Retour");p=click(sa,cls,"Page suivante");p=click(sa,p,"Killstreaks");p=click(sa,p,"Ajouter JAMMER");check(store.read(a).orElseThrow().armory().classes().get(0).bonuses().contains(KillstreakTracker.Bonus.JAMMER));
            p=sa.open(ARMORY);int count=0;while(true){count+=(int)p.rows().stream().filter(r->r.label().startsWith("tacz:")).count();if(p.rows().stream().noneMatch(r->r.label().equals("Page suivante")))break;p=click(sa,p,"Page suivante");}check(count==70);check(p.rows().size()<=10);
            p=sa.open(CHALLENGES);p=click(sa,p,"Permanents");int challenges=0;while(true){challenges+=(int)p.rows().stream().filter(r->r.detail().contains(" XP")).count();if(p.rows().stream().noneMatch(r->r.label().equals("Page suivante")))break;p=click(sa,p,"Page suivante");}check(challenges==200);
            p=sa.open(RANK);check(p.rows().getFirst().enabled());var confirm=click(sa,p,"Passer");editable.set(false);var blockedConfirm=confirm;reject(SecurityException.class,()->sa.click(blockedConfirm.revision(),1));editable.set(true);p=sa.open(RANK);confirm=click(sa,p,"Passer");var stale=confirm;service.saveClass(a,1,new MilitaryArmory(cat).presets().getFirst());reject(IllegalStateException.class,()->sa.click(stale.revision(),1));p=sa.open(RANK);confirm=click(sa,p,"Passer");p=click(sa,confirm,"Confirmer");check(p.subtitle().contains("Prestige 1"));check("rank/prestige_01".equals(p.emblem()));check(store.read(a).orElseThrow().armory().classes().size()==2);check(store.read(a).orElseThrow().armory().progress().get("tacz:m4a1").level()==50);check(sb.open(RANK).subtitle().contains("Prestige 0"));check(store.read(b).orElseThrow().armory().classes().isEmpty());
            p=sa.open(CLASSES);cls=click(sa,p,"Classe 1");presets=click(sa,cls,"Copier");check(!presets.rows().get(1).enabled());
            var envelope=new GamesWire.Envelope(1,new GamesWire.Menu(p));byte[] wire=GamesWire.encodeResponse(envelope);check(GamesWire.decodeResponse(wire).equals(envelope));reject(IOException.class,()->GamesWire.decodeRequest(wire));reject(IOException.class,()->GamesWire.decodeResponse(Arrays.copyOf(wire,wire.length-1)));for(var r:List.of(new GamesWire.MenuOpen(ARMORY),new GamesWire.MenuClick(4,2)))check(GamesWire.decodeRequest(GamesWire.encodeRequest(r)).equals(r));var client=new GamesNetwork.ClientState();check(client.accept(wire));check(client.menu().orElseThrow().equals(p));check(!client.accept(wire));
        }finally{try(var files=Files.walk(dir)){for(var p:files.sorted(Comparator.reverseOrder()).toList())Files.deleteIfExists(p);}}
        System.out.println("PASS: "+n+" checks (authenticated paginated menus, class edits, stale actions and prestige)");
    }
}

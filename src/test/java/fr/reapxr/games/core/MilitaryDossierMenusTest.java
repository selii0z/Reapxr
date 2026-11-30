package fr.reapxr.games.core;
import java.io.*;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import static fr.reapxr.games.core.MilitaryMenus.Section.*;
import static fr.reapxr.games.core.MilitaryMenusTest.click;
import static fr.reapxr.games.core.MilitaryMenusTest.index;
public final class MilitaryDossierMenusTest {
    private static int n;
    static void check(boolean b){n++;if(!b)throw new AssertionError("Dossier menu "+n);}
    interface Attempt{void run()throws Exception;}
    static void reject(Class<? extends Throwable> type,Attempt a)throws Exception{n++;try{a.run();}catch(Throwable e){if(type.isInstance(e))return;throw new AssertionError(e);}throw new AssertionError("Expected rejection");}
    static List<MilitaryMenus.Row> all(MilitaryMenus.Session s,MilitaryMenus.Page p)throws IOException{var rows=new ArrayList<MilitaryMenus.Row>();while(true){check(p.rows().size()<=10);rows.addAll(p.rows().stream().filter(r->!r.label().startsWith("Page ")).toList());var packet=new GamesWire.Envelope(1,new GamesWire.Menu(p));check(GamesWire.decodeResponse(GamesWire.encodeResponse(packet)).equals(packet));if(p.rows().stream().noneMatch(r->r.label().equals("Page suivante")))return rows;p=click(s,p,"Page suivante");}}
    static boolean has(List<MilitaryMenus.Row> rows,String label,String detail){return rows.stream().anyMatch(r->r.label().equals(label)&&r.detail().contains(detail));}
    static void zombieResults()throws Exception{
        Path dir=Files.createTempDirectory("reapxr-zombie-results");var cat=ArmoryCatalog.base();var day=LocalDate.of(2026,11,28);var clock=Clock.fixed(day.atStartOfDay(ZoneOffset.UTC).toInstant(),ZoneOffset.UTC);UUID player=UUID.randomUUID();
        try(var store=new MilitaryProfileStore(dir)){
            var service=new MilitaryProgressService(store,cat,l->1000,WeaponProgress::proposedCurve);var menu=new MilitaryMenus(service,cat,clock,p->true).connect(player);menu.open(RESULTS);
            for(int i=0;i<2;i++){
                long seq=store.allocateMatch();var id=UUID.randomUUID();boolean eligible=i==0;int waves=eligible?12:30,kills=eligible?150:500;
                service.startZombie(player,seq,id,0,eligible,day);
                var result=new fr.reapxr.games.zombies.ZombieRun.Result(player,0,waves,kills,1200,fr.reapxr.games.zombies.ZombieResultRules.xp(waves));
                var report=service.finishZombie(seq,id,result,clock.instant(),day).orElseThrow();check(report.militaryXp()==(eligible?1200:0));var saved=store.read(player).orElseThrow();
                check(service.finishZombie(seq,id,result,clock.instant(),day).orElseThrow().equals(report));check(store.read(player).orElseThrow().equals(saved));
                var page=menu.report(seq);check(page.title().equals("Zombies — Survie terminée"));check(has(page.rows(),"Vagues terminées",Integer.toString(waves)));check(has(page.rows(),"Zombies éliminés",Integer.toString(kills)));check(has(page.rows(),"XP militaire",eligible?"1200":"0"));
                var rows=all(menu,page);check(rows.stream().noneMatch(r->r.label().equals("Joueurs éliminés")));check(has(rows,"Progression",eligible?"Éligible":"Non éligible"));
            }
            var stats=store.read(player).orElseThrow().statistics();check(stats.history().size()==2);check(stats.global().militaryXp()==1200);check(stats.global().counts().get(MilitaryStatistics.Metric.ZOMBIE_KILLS)==150);
            var profile=store.read(player).orElseThrow();var modes=Optional.of(MilitaryChallenges.Mode.ZOMBIES);
            for(var k:List.of(MilitaryLeaderboards.Category.ZOMBIE_KILLS,MilitaryLeaderboards.Category.ZOMBIE_WAVES)){
                long expected=k==MilitaryLeaderboards.Category.ZOMBIE_KILLS?150:12;
                check(MilitaryDossierViews.leaderboard(List.of(profile),k,modes,Optional.empty(),100).getFirst().value()==expected);
                check(MilitaryDossierViews.leaderboard(List.of(profile),k,Optional.empty(),Optional.empty(),100).getFirst().value()==expected);
                reject(IllegalArgumentException.class,()->MilitaryDossierViews.leaderboard(List.of(),k,Optional.of(MilitaryChallenges.Mode.DOMINATION),Optional.empty(),100));
            }
            check(store.read(player).orElseThrow().equals(profile));
        }finally{try(var files=Files.walk(dir)){for(var f:files.sorted(Comparator.reverseOrder()).toList())Files.deleteIfExists(f);}}
    }
    public static void main(String[] args)throws Exception{
        zombieResults();
        Path dir=Files.createTempDirectory("fo-dossier-menu");var cat=ArmoryCatalog.base();var demo=MilitaryDossierViewsTest.demo(cat);var a=demo.get(1);var b=demo.get(2);var day=LocalDate.of(2026,11,26);var clock=Clock.fixed(day.atStartOfDay(ZoneOffset.UTC).toInstant(),ZoneOffset.UTC);var edit=new AtomicBoolean(true);
        try(var store=new MilitaryProfileStore(dir)){
            store.commit(Optional.empty(),a);store.commit(Optional.empty(),b);for(int i=0;i<3;i++)store.allocateMatch();var service=new MilitaryProgressService(store,cat,l->1000,WeaponProgress::proposedCurve);var menus=new MilitaryMenus(service,cat,clock,p->edit.get());var sa=menus.connect(a.player());var sb=menus.connect(b.player());
            var p=click(sa,sa.open(STATISTICS),"Toutes");check(p.subtitle().contains("3 parties"));var rows=all(sa,p);check(has(rows,"Joueurs éliminés","10"));check(has(rows,"Bots éliminés","35"));check(has(rows,"Carte : shipment","1 parties"));check(has(rows,"tacz:m4a1","45 éliminations"));check(has(rows,"Médaille : CAPTURE","3"));
            p=click(sa,sa.open(STATISTICS),"Domination");rows=all(sa,p);check(has(rows,"Bots éliminés","20"));check(rows.stream().noneMatch(r->r.label().startsWith("tacz:")));check(rows.stream().noneMatch(r->r.label().equals("Carte : shipment")));check(click(sb,sb.open(STATISTICS),"Toutes").subtitle().contains("1 parties"));
            p=sa.open(COSMETICS);check(has(p.rows(),"Opérateurs","2 / 20"));check(has(p.rows(),"Titres","/ 100"));check(has(p.rows(),"Cartes de visite","1 / 50"));p=click(sa,p,"Opérateurs");check(!p.rows().get(index(p,"Urbain")).enabled());check("operator/operator_003".equals(p.rows().get(index(p,"Urbain")).visual()));check("operator/operator_001".equals(p.rows().get(index(p,"Forestier")).visual()));var locked=p;reject(SecurityException.class,()->sa.click(locked.revision(),index(locked,"Urbain")));var old=p;p=click(sa,p,"Désertique");check(store.read(a.player()).orElseThrow().cosmetics().operator().equals("operator_002"));check(store.read(b.player()).orElseThrow().cosmetics().operator().equals("operator_001"));reject(IllegalStateException.class,()->sa.click(old.revision(),index(old,"Désertique")));
            edit.set(false);var blocked=p;reject(SecurityException.class,()->sa.click(blocked.revision(),index(blocked,"Retirer")));edit.set(true);p=click(sa,click(sa,sa.open(COSMETICS),"Titres"),"Recrue — Duel");check(store.read(a.player()).orElseThrow().cosmetics().title().equals("title_001"));p=click(sa,click(sa,sa.open(COSMETICS),"Cartes de visite"),"Duel — Bronze");check(store.read(a.player()).orElseThrow().cosmetics().callingCard().equals("calling_card_001"));check("card/calling_card_001".equals(p.rows().get(index(p,"Duel — Bronze")).visual()));check(p.rows().stream().filter(r->r.label().equals("Retour")).allMatch(r->r.visual()==null));check(store.read(a.player()).orElseThrow().cosmetics().title().equals("title_001"));p=click(sa,p,"Retirer");check(store.read(a.player()).orElseThrow().cosmetics().callingCard()==null);check(store.read(a.player()).orElseThrow().cosmetics().operator().equals("operator_002"));
            p=click(sa,click(sa,sa.open(LEADERBOARDS),"Éliminations"),"Global");check(has(p.rows(),"#1 — Vous","45"));check(has(p.rows(),"#2 — "+b.player(),"31"));p=click(sa,click(sa,sa.open(LEADERBOARDS),"Bots éliminés"),"Match à mort");check(has(p.rows(),"#1 — "+b.player(),"30"));p=click(sa,sa.open(LEADERBOARDS),"Prestige");check(p.rows().size()==2);
            p=click(sa,sa.open(RESULTS),"Domination");
            var domReport=a.statistics().history().stream().filter(r->r.mode()==MilitaryChallenges.Mode.DOMINATION).findFirst().orElseThrow();
            check(has(p.rows(),"Éliminations totales",Long.toString(domReport.counts().kills())));check(has(p.rows(),"Captures","3"));
            check(p.rows().stream().anyMatch(r->r.label().equals("Ratio E/M")&&!r.enabled()));
            check(p.rows().stream().anyMatch(r->r.label().equals("Précision")&&!r.enabled()));
            check(p.rows().stream().anyMatch(r->r.label().equals("Morts")));
            check(has(p.rows(),"Progression",domReport.eligible()?"Éligible":"Non éligible"));
            rows=all(sa,p);check(has(rows,"XP militaire","2000"));check(has(rows,"XP d'armes","500"));check(has(rows,"Captures","3"));check(has(rows,"Détail des déblocages","session serveur"));check(sb.open(RESULTS).rows().stream().noneMatch(r->r.label().startsWith("Domination")));
            // Live checkpoint: actual service start/award/finish, then history delta; no extra rewards.
            MilitaryMenusTest.advance(store,service,a.player(),day,2000);p=click(sa,sa.open(RESULTS),"Match à mort");rows=all(sa,p);check(has(rows,"Grade avant / après","10 → 12"));check(rows.stream().anyMatch(r->r.label().startsWith("Progression :")));check(service.result(b.player(),4).isEmpty());var before=store.read(a.player()).orElseThrow();sa.open(RESULTS);check(store.read(a.player()).orElseThrow().equals(before));
            for(var section:MilitaryMenus.Section.values()){var req=new GamesWire.MenuOpen(section);check(GamesWire.decodeRequest(GamesWire.encodeRequest(req)).equals(req));}
            // Store never publishes a partial ranking after detecting a malformed profile.
            Files.write(dir.resolve("broken.bin"),new byte[]{1});reject(IOException.class,store::leaderboardProfiles);Files.delete(dir.resolve("broken.bin"));
        }
        try(var store=new MilitaryProfileStore(dir)){var service=new MilitaryProgressService(store,cat,l->1000,WeaponProgress::proposedCurve);var sa=new MilitaryMenus(service,cat,clock,p->true).connect(a.player());check(store.read(a.player()).orElseThrow().cosmetics().operator().equals("operator_002"));check(store.read(a.player()).orElseThrow().cosmetics().title().equals("title_001"));check(service.result(a.player(),4).isEmpty());check(has(all(sa,click(sa,sa.open(RESULTS),"Match à mort")),"Détail des déblocages","session serveur"));}
        finally{try(var files=Files.walk(dir)){for(var f:files.sorted(Comparator.reverseOrder()).toList())Files.deleteIfExists(f);}}
        System.out.println("PASS: "+n+" checks (dossier menus, private history, persistent cosmetics, ranking and result deltas)");
    }
}

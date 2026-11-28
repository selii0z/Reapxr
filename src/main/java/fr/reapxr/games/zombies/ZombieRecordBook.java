package fr.reapxr.games.zombies;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/** Server-owned, per-player best scores. Atomic replacement; malformed data fails closed. */
public final class ZombieRecordBook {
    private record Key(int board,UUID player) {}
    private final Map<Key,ZombieResultRules.Score> scores=new HashMap<>();
    public Optional<ZombieResultRules.Score> personal(int board,UUID player) { return Optional.ofNullable(scores.get(new Key(board,player))); }
    public List<ZombieResultRules.Score> ranking(int board) {
        return scores.values().stream().filter(s->s.board()==board).sorted(ZombieResultRules.ORDER).toList();
    }
    public boolean submit(ZombieResultRules.Score s) {
        var key=new Key(s.board(),s.player());
        if(!ZombieResultRules.better(s,scores.get(key)))return false;
        scores.put(key,s);return true;
    }
    public void save(Path path)throws IOException {
        Path target=path.toAbsolutePath();Files.createDirectories(target.getParent());
        Path tmp=Files.createTempFile(target.getParent(),"reapxr-zombies-",".tmp");
        try {
            var lines=scores.values().stream().sorted(Comparator.comparingInt(ZombieResultRules.Score::board).thenComparing(ZombieResultRules.Score::player))
                .map(s->s.board()+"\t"+s.player()+"\t"+s.waves()+"\t"+s.kills()+"\t"+s.ticks()).toList();
            Files.write(tmp,lines,StandardCharsets.UTF_8);
            try(var channel=java.nio.channels.FileChannel.open(tmp,StandardOpenOption.WRITE)){channel.force(true);}
            Files.move(tmp,target,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
        } finally {Files.deleteIfExists(tmp);}
    }
    public static ZombieRecordBook load(Path path)throws IOException {
        var book=new ZombieRecordBook();
        if(Files.notExists(path))return book;
        try(var reader=Files.newBufferedReader(path,StandardCharsets.UTF_8)) {
            String line;while((line=reader.readLine())!=null) {
                try {
                    var a=line.split("\t",-1);if(a.length!=5)throw new IllegalArgumentException("fields");
                    var s=new ZombieResultRules.Score(Integer.parseInt(a[0]),UUID.fromString(a[1]),Integer.parseInt(a[2]),Integer.parseInt(a[3]),Long.parseLong(a[4]));
                    if(book.personal(s.board(),s.player()).isPresent())throw new IllegalArgumentException("duplicate record");
                    book.submit(s);
                }catch(IllegalArgumentException ex){throw new IOException("Invalid REAPXR zombie record",ex);}
            }
        }
        return book;
    }
}

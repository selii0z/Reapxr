package fr.reapxr.games.zombies;

import fr.reapxr.games.core.MilitaryProgressService;
import fr.reapxr.games.core.MilitaryStatistics;
import java.io.IOException;
import java.nio.file.Path;
import java.time.*;
import java.util.*;

/** Server-only settlement bridge. One writer per world; retry the same result after I/O errors.
 * Profile is the source of truth for XP; records are a separate, idempotent best-score projection. */
public final class ZombieProgress {
    private final MilitaryProgressService profiles;
    private final Path records;
    public ZombieProgress(MilitaryProgressService profiles,Path records){
        this.profiles=Objects.requireNonNull(profiles);this.records=Objects.requireNonNull(records);
    }
    public synchronized Optional<MilitaryStatistics.Report> settle(long sequence,UUID match,ZombieRun.Result result,Instant end,LocalDate date)throws IOException{
        var report=profiles.finishZombie(sequence,match,result,end,date);
        if(report.isPresent()&&report.get().eligible()){
            var book=ZombieRecordBook.load(records);
            if(book.submit(new ZombieResultRules.Score(result.board(),result.player(),result.waves(),result.kills(),result.ticks())))book.save(records);
        }
        return report;
    }
}

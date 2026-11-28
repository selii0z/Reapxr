package fr.reapxr.games.zombies;
import java.nio.file.*;
import java.io.IOException;
import java.util.UUID;
public final class ZombieRecordBookTest {
    static int n;
    static void check(boolean b){n++;if(!b)throw new AssertionError("check "+n);}
    public static void main(String[] args)throws Exception {
        var dir=Files.createTempDirectory("reapxr-book-test");var file=dir.resolve("records.tsv");
        try {
            var book=ZombieRecordBook.load(file);var a=new UUID(0,1);var b=new UUID(0,2);
            for(int i=0;i<12;i++){
                var s=new ZombieResultRules.Score(i,a,12,100,200);var t=new ZombieResultRules.Score(i,b,10,200,300);
                check(book.submit(s));check(book.submit(t));check(!book.submit(s));check(book.ranking(i).getFirst().equals(s));
                check(!book.submit(new ZombieResultRules.Score(i,a,11,999,999)));check(book.submit(new ZombieResultRules.Score(i,a,13,1,1)));
            }
            book.save(file);var reload=ZombieRecordBook.load(file);
            for(int i=0;i<12;i++){check(reload.ranking(i).equals(book.ranking(i)));check(reload.personal(i,b).orElseThrow().waves()==10);}
            var text=Files.readString(file);Files.writeString(file,text+"broken\n");try{ZombieRecordBook.load(file);throw new AssertionError("accepted corrupt data");}catch(IOException ok){check(true);}
            check(Files.readString(file).endsWith("broken\n"));
            book.save(file);check(Files.readString(file).equals(text));
        }finally{Files.deleteIfExists(file);Files.deleteIfExists(dir);}
        System.out.println("ZombieRecordBookTest: "+n+" checks passed");
    }
}

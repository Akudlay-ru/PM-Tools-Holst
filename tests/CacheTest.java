package ru.pmtools.holsttablet;

import java.io.File;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;

public class CacheTest {
    static int checks;
    static void expect(boolean ok) {
        if (!ok) throw new AssertionError("Cache check " + (checks+1));
        checks++;
    }

    public static void main(String[] args) throws Exception {
        ArrayList<Integer> disposed = new ArrayList<>();
        RecentBoards<Integer> live = new RecentBoards<>(2, disposed::add);
        live.put("a", 1);
        live.put("b", 2);
        expect(live.take("a") == 1 && live.size() == 1);
        live.put("a", 1);
        live.put("c", 3);
        expect(disposed.equals(Arrays.asList(2)) && live.contains("a"));
        live.resize(1);
        expect(live.size() == 1 && live.contains("c"));
        live.discardPage(3);
        live.discardPage(3);
        expect(disposed.equals(Arrays.asList(2, 1, 3)));
        live.resize(0);
        live.put("d", 4);
        expect(live.size() == 0 && disposed.contains(4));
        live.resize(50);
        live.put("x", 5);
        live.put("x", 6);
        expect(live.limit() == 4 && disposed.contains(5) && live.size() == 1);
        live.clear();
        expect(live.size() == 0 && live.limit() == 4 && disposed.contains(6));

        File dir = new File(args[0]);
        if (dir.exists()) throw new IllegalStateException("Tests require a new directory");
        PreviewCache disk = new PreviewCache(dir);
        expect(disk.inspect().bytes == 0);
        disk.resize(12);
        byte[] first = {1,2,3,4,5};
        disk.save("a",first);
        disk.save("a",first);
        expect(disk.inspect().bytes == 5 && disk.inspect().entries.size() == 1);
        expect(disk.inspect().entries.get(0).file.setLastModified(100000));
        disk.save("b",new byte[4]);
        expect(disk.inspect().forBoard("b").get(0).file.setLastModified(200000));
        disk.save("c",new byte[6]);
        expect(disk.inspect().bytes == 10 && disk.inspect().forBoard("a").isEmpty());
        disk.save("oversize",new byte[13]);
        expect(disk.inspect().entries.size() == 2);
        disk.resize(7);
        expect(disk.inspect().bytes == 6 && disk.inspect().forBoard("c").size() == 1);
        disk.save("c",new byte[1]);
        expect(disk.inspect().forBoard("c").size() == 2);
        File extra = new File(dir,"unrelated.jpg");
        Files.write(extra.toPath(),first);
        disk = new PreviewCache(dir);
        disk.resize(7);
        expect(disk.inspect().bytes == 7);
        disk.forget("c");
        expect(disk.inspect().bytes == 0 && extra.exists());
        disk.save("a", first);
        disk.clear();
        expect(disk.inspect().entries.isEmpty() && extra.exists());
        disk.save("b",first);
        expect(disk.inspect().bytes == 5);
        disk.resize(0);
        disk.save("b",first);
        expect(disk.inspect().bytes == 0 && extra.exists());
        expect(PreviewCache.SIZES[PreviewCache.limitIndex(999)] == 64);
        String board = "https://app.holst.so/board/one";
        expect(Boards.sameBoard(board,"https://app.holst.so/share/b/one?frame=1"));
        expect(!Boards.sameBoard(board,board+"more"));
        expect(!Boards.sameBoard(board,"https://app.holst.so/login"));
        expect(!Boards.sameBoard(board,"https://app.holst.so/invite/one"));
        expect(!Boards.sameBoard(board,"https://example.org/board/one"));
        expect(!Boards.sameBoard(board,null));
        System.out.println("Passed " + checks + " memory, disk and address checks");
    }
}

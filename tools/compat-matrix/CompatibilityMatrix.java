import com.winlator.galgame.EngineDetector;

import java.io.File;
import java.io.RandomAccessFile;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

/** Static import-readiness report; it never launches a game or an Android runtime. */
public final class CompatibilityMatrix {
    private enum Status { READY, CONDITIONAL, NOT_READY }

    private static final class Hit {
        final File root;
        final EngineDetector.Engine engine;
        boolean deep;

        Hit(File root, EngineDetector.Engine engine) {
            this.root = root;
            this.engine = engine;
        }
    }

    private static final class Row {
        final String sample;
        String engine = "UNKNOWN";
        String route = "-";
        String root = "-";
        int entries;
        String launcher = "-";
        String encryption = "none";
        Status status = Status.NOT_READY;
        String notes;

        Row(String sample) {
            this.sample = sample;
        }
    }

    public static void main(String[] args) throws Exception {
        System.setOut(new PrintStream(System.out, true, StandardCharsets.UTF_8.name()));
        if (args.length == 0) {
            System.err.println("usage: CompatibilityMatrix <game-dir> [game-dir ...]");
            System.exit(2);
        }

        List<Row> rows = new ArrayList<>();
        for (String arg : args) rows.add(inspect(new File(arg)));
        print(rows);

        int notReady = 0;
        for (Row row : rows) if (row.status == Status.NOT_READY) notReady++;
        if (notReady > 0) System.exit(1);
    }

    private static Row inspect(File selected) {
        File input = selected.getAbsoluteFile();
        Row row = new Row(input.getPath());
        if (!input.isDirectory()) return fail(row, "路径不存在或不是目录");

        File[] inputChildren = input.listFiles();
        if (inputChildren == null) return fail(row, "目录不可读");
        if (inputChildren.length == 0) return fail(row, "空目录");

        File normalized = EngineDetector.resolveGameRoot(input);
        Hit hit = findHit(normalized, 0, new int[]{4000});
        if (hit == null) return fail(row, "未识别引擎指纹");

        row.engine = hit.engine.name();
        row.route = hit.engine.route.name();
        row.root = displayRoot(input, hit.root);
        File[] rootChildren = hit.root.listFiles();
        row.entries = rootChildren == null ? -1 : rootChildren.length;

        List<String> notes = new ArrayList<>();
        if (!input.equals(normalized)) notes.add("已剥离套娃目录");
        if (hit.deep) notes.add("深扫命中；生产 detectDeep 不传命中目录");

        List<String> markers = EngineDetector.encryptionMarkers(hit.root);
        if (!markers.isEmpty()) row.encryption = join(markers, "; ");

        if (hit.engine.route == EngineDetector.Route.A) {
            List<String> launchers = findPeLaunchers(hit.root);
            row.launcher = launchers.isEmpty() ? "missing" : join(launchers, ", ");
            if (launchers.isEmpty()) {
                row.status = Status.NOT_READY;
                notes.add("A 路由缺少顶层 PE 启动器");
            } else {
                row.status = Status.CONDITIONAL;
                notes.add("Wine/Box64 与启动器启发式未在 JVM 执行");
            }
        } else {
            row.launcher = "not-required";
            if (hit.engine == EngineDetector.Engine.RENPY
                    || hit.engine == EngineDetector.Engine.KIRIKIRI) {
                if (hit.deep) {
                    row.status = Status.CONDITIONAL;
                    notes.add("内置原生结构在子目录，启动需使用命中根");
                } else {
                    row.status = Status.READY;
                    notes.add("内置原生候选，最小结构检查通过");
                }
            } else {
                row.status = Status.CONDITIONAL;
                notes.add("需外部播放器或设备运行时");
            }
        }

        if (hit.deep && row.status == Status.READY) row.status = Status.CONDITIONAL;
        if (!markers.isEmpty() && row.status == Status.READY) row.status = Status.CONDITIONAL;
        if (!markers.isEmpty()) notes.add("检测到加密标记；应用只提示不破解");
        if (row.entries < 0) {
            row.status = Status.NOT_READY;
            notes.add("命中根不可读");
        }

        row.notes = notes.isEmpty() ? "-" : join(notes, "; ");
        return row;
    }

    private static Row fail(Row row, String reason) {
        row.notes = reason;
        return row;
    }

    private static Hit findHit(File dir, int depth, int[] budget) {
        if (dir == null || !dir.isDirectory() || budget[0] <= 0) return null;
        EngineDetector.Engine engine = EngineDetector.detect(dir);
        if (engine != EngineDetector.Engine.UNKNOWN) return new Hit(dir, engine);
        if (depth >= 3) return null;

        File[] files = dir.listFiles();
        if (files == null) return null;
        Arrays.sort(files, new Comparator<File>() {
            @Override
            public int compare(File a, File b) {
                return a.getName().compareToIgnoreCase(b.getName());
            }
        });
        for (File file : files) {
            if (budget[0]-- <= 0) break;
            if (!file.isDirectory() || Files.isSymbolicLink(file.toPath())) continue;
            String name = file.getName();
            if (name.startsWith(".") || EngineDetector.isRuntimeDirName(name)
                    || name.equalsIgnoreCase("savedata") || name.equalsIgnoreCase("save")
                    || name.equalsIgnoreCase("plugin")) continue;
            Hit sub = findHit(file, depth + 1, budget);
            if (sub != null) {
                sub.deep = true;
                return sub;
            }
        }
        return null;
    }

    private static List<String> findPeLaunchers(File dir) {
        List<String> result = new ArrayList<>();
        File[] files = dir.listFiles();
        if (files == null) return result;
        Arrays.sort(files, new Comparator<File>() {
            @Override
            public int compare(File a, File b) {
                return a.getName().compareToIgnoreCase(b.getName());
            }
        });
        for (File file : files) {
            if (!file.isFile() || Files.isSymbolicLink(file.toPath())) continue;
            if (file.getName().toLowerCase().endsWith(".exe") && isPe(file)) result.add(file.getName());
        }
        return result;
    }

    private static boolean isPe(File file) {
        if (file.length() < 0x40) return false;
        try (RandomAccessFile raf = new RandomAccessFile(file, "r")) {
            if (raf.read() != 'M' || raf.read() != 'Z') return false;
            raf.seek(0x3C);
            int peOffset = Integer.reverseBytes(raf.readInt());
            if (peOffset <= 0 || peOffset + 4 > raf.length()) return false;
            raf.seek(peOffset);
            return raf.read() == 'P' && raf.read() == 'E' && raf.read() == 0 && raf.read() == 0;
        } catch (Exception e) {
            return false;
        }
    }

    private static String displayRoot(File input, File root) {
        try {
            String relative = input.toPath().relativize(root.toPath()).toString();
            return relative.isEmpty() ? "." : relative;
        } catch (IllegalArgumentException e) {
            return root.getAbsolutePath();
        }
    }

    private static void print(List<Row> rows) {
        int ready = 0;
        int conditional = 0;
        int notReady = 0;
        System.out.println("# GameShell 兼容矩阵（静态结构自检）");
        System.out.println();
        System.out.println("> READY 仅表示检测与最小导入结构通过；不执行游戏、Wine、原生库或外部播放器。");
        System.out.println();
        System.out.println("| 样例 | 引擎 | 检测路由 | 命中根 | 顶层项 | 启动器 | 加密 | 结论 | 说明 |");
        System.out.println("|---|---|---|---|---:|---|---|---|---|");
        for (Row row : rows) {
            if (row.status == Status.READY) ready++;
            else if (row.status == Status.CONDITIONAL) conditional++;
            else notReady++;
            System.out.println("| " + md(row.sample) + " | " + md(row.engine) + " | " + md(row.route)
                    + " | " + md(row.root) + " | " + row.entries + " | " + md(row.launcher)
                    + " | " + md(row.encryption) + " | " + row.status + " | " + md(row.notes) + " |");
        }
        System.out.println();
        System.out.println("## 汇总");
        System.out.println("- READY: " + ready);
        System.out.println("- CONDITIONAL: " + conditional);
        System.out.println("- NOT_READY: " + notReady);
    }

    private static String join(List<String> values, String separator) {
        StringBuilder out = new StringBuilder();
        for (String value : values) {
            if (out.length() > 0) out.append(separator);
            out.append(value);
        }
        return out.toString();
    }

    private static String md(String value) {
        if (value == null) return "";
        return value.replace("|", "\\|").replace("\r", " ").replace("\n", " ");
    }
}

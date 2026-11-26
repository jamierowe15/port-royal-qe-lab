package com.portroyal.support;

import com.portroyal.util.Json;
import com.portroyal.util.LabPaths;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Submits JCL through host/tools/jclrun.py and reads back the job's condition codes. */
public final class Batch {

    public record JobResult(String jobname, int maxcc, Map<String, Object> steps, String jesLog, long elapsedMs) {
        /** Step condition code as text: "0", "4", "FLUSH", "S806" ... */
        public String rc(String step) {
            Object v = steps.get(step);
            if (v == null) {
                throw new AssertionError("step " + step + " not in job " + jobname + " " + steps.keySet());
            }
            return v instanceof Number n ? String.valueOf(n.intValue()) : String.valueOf(v);
        }
    }

    private Batch() {
    }

    public static synchronized void ensureCompiled() throws IOException, InterruptedException {
        Path exe = LabPaths.host().resolve("loadlib/ACCTUPD");
        Path src = LabPaths.host().resolve("cobol/ACCTUPD.cbl");
        if (Files.exists(exe) && Files.getLastModifiedTime(exe).compareTo(Files.getLastModifiedTime(src)) >= 0) {
            return;
        }
        Files.createDirectories(exe.getParent());
        Process p = new ProcessBuilder("cobc", "-x", "-std=ibm", "-I", LabPaths.host().resolve("copybooks").toString(),
                "-o", exe.toString(), src.toString()).redirectErrorStream(true).start();
        String out = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        if (p.waitFor() != 0) {
            throw new IllegalStateException("COBOL compile failed:\n" + out);
        }
    }

    @SuppressWarnings("unchecked")
    public static JobResult submit(String jclMember, String jobname, Map<String, String> setOverrides)
            throws IOException, InterruptedException {
        ensureCompiled();
        List<String> cmd = new ArrayList<>(List.of("python3",
                LabPaths.host().resolve("tools/jclrun.py").toString(), LabPaths.jcl(jclMember).toString()));
        setOverrides.forEach((k, v) -> {
            cmd.add("--set");
            cmd.add(k + "=" + v);
        });
        long t0 = System.nanoTime();
        Process p = new ProcessBuilder(cmd).redirectErrorStream(true).start();
        p.getInputStream().readAllBytes();
        p.waitFor();
        long elapsed = (System.nanoTime() - t0) / 1_000_000;
        Path dir = LabPaths.sysout(jobname);
        Map<String, Object> job = Json.parseObject(Files.readString(dir.resolve("job.json")));
        String log = Files.readString(dir.resolve("JESMSGLG.txt"));
        return new JobResult(jobname, ((Number) job.get("maxcc")).intValue(),
                (Map<String, Object>) job.get("steps"), log, elapsed);
    }
}

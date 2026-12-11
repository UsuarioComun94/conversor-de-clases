package com.conversor.clases.qa;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.net.Uri;
import android.os.Bundle;
import android.os.SystemClock;
import com.conversor.clases.ParakeetOffline;
import com.conversor.clases.StreamingPcmDecoder;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Locale;
import kotlin.Unit;
import org.json.JSONArray;
import org.json.JSONObject;

public final class M1BoundaryRunner extends Instrumentation {
    private String variant;
    private Object policy;
    private Method render;

    @Override public void onCreate(Bundle args) {
        super.onCreate(args);
        variant = args.getString("variant", "");
        start();
    }

    private static void require(boolean ok, String message) {
        if (!ok) throw new IllegalStateException(message);
    }

    private static String sha(File file) throws Exception {
        MessageDigest d = MessageDigest.getInstance("SHA-256");
        try (InputStream in = new FileInputStream(file)) {
            byte[] b = new byte[65536];
            for (int n; (n = in.read(b)) != -1;) d.update(b, 0, n);
        }
        StringBuilder out = new StringBuilder();
        for (byte b : d.digest()) out.append(String.format(Locale.ROOT, "%02x", b & 255));
        return out.toString();
    }

    private static void append(StringBuilder out, String part) {
        if (!part.trim().isEmpty()) {
            if (out.length() > 0) out.append(' ');
            out.append(part);
        }
    }

    private void verifyPolicy() throws Exception {
        Class<?> c = Class.forName("com.conversor.clases.RecognitionText", true, getTargetContext().getClassLoader());
        policy = c.getField("INSTANCE").get(null);
        render = c.getMethod("render", String.class);
        Object a = render.invoke(policy, "No, no. Sí <unk> árbol 220 V.");
        require("No, no. Sí [incierto] árbol 220 V.".equals(a.getClass().getMethod("getText").invoke(a)), "QA05 text policy");
        require(((Integer)a.getClass().getMethod("getUncertaintyCount").invoke(a)) == 1, "QA05 uncertainty count");
        Object b = render.invoke(policy, "<unk>");
        require(Boolean.FALSE.equals(b.getClass().getMethod("getHasRecognizedContent").invoke(b)), "QA05 token-only content");
    }

    private JSONObject execute(Context target, File folder, JSONObject spec, ParakeetOffline engine) throws Exception {
        String name = spec.getString("name");
        String asset = spec.getString("asset");
        int seconds = spec.getInt("chunk_seconds");
        require(asset.matches("silence|noise|boundary|repetition") && (seconds == 26 || seconds == 28) && name.equals(asset + seconds), "Unknown fixture/configuration");
        File input = new File(folder, name + ".mp4");
        try (InputStream in = getContext().getAssets().open(asset + ".mp4");
             FileOutputStream out = new FileOutputStream(input)) {
            byte[] b = new byte[65536];
            for (int n; (n = in.read(b)) != -1;) out.write(b, 0, n);
        }
        String hash = sha(input);
        require(hash.equals(spec.getString("sha256")), "Input hash mismatch");
        File pcm = new File(folder, name + ".f32le");
        JSONArray ends = new JSONArray();
        JSONArray rawParts = new JSONArray();
        long[] prior = {0};
        int[] max = {0}, uncertainty = {0};
        StringBuilder raw = new StringBuilder(), rendered = new StringBuilder();
        long start = SystemClock.elapsedRealtime();
        try (FileOutputStream out = new FileOutputStream(pcm)) {
            StreamingPcmDecoder.INSTANCE.forEachChunk(target, Uri.fromFile(input), seconds, 0, () -> false,
                (samples, index, duration, frames) -> {
                    try {
                        long valid = frames - prior[0];
                        require(index == ends.length()+1 && valid > 0 && valid <= samples.length && samples.length <= seconds * 16000 && frames <= 600000, "Invalid chunk accounting");
                        ByteBuffer bytes = ByteBuffer.allocate((int)valid*4).order(ByteOrder.LITTLE_ENDIAN);
                        for (int i=0; i<valid; i++) {
                            require(Float.isFinite(samples[i]), "Nonfinite PCM");
                            bytes.putFloat(samples[i]);
                        }
                        out.write(bytes.array());
                        if (engine != null) {
                            String part = engine.transcribe(samples);
                            rawParts.put(part);
                            append(raw, part);
                            if (render != null) {
                                Object result = render.invoke(policy, part);
                                append(rendered, (String)result.getClass().getMethod("getText").invoke(result));
                                uncertainty[0] += (Integer)result.getClass().getMethod("getUncertaintyCount").invoke(result);
                            } else append(rendered, part);
                        }
                        ends.put(frames);
                        prior[0] = frames;
                        max[0] = Math.max(max[0], samples.length);
                        return Unit.INSTANCE;
                    } catch (Exception e) {
                        throw new IllegalStateException("M1 case " + name, e);
                    }
                });
        }
        require(prior[0] > 0 && pcm.length() == prior[0]*4, "Incomplete capture");
        return new JSONObject().put("name", name).put("input_sha256", hash).put("pcm_sha256", sha(pcm))
            .put("samples", prior[0]).put("end_frames", ends).put("max_delivered", max[0])
            .put("chunk_seconds", seconds).put("raw_parts", rawParts)
            .put("elapsed_ms", SystemClock.elapsedRealtime()-start).put("raw", raw.toString())
            .put("rendered", rendered.toString()).put("uncertainty_count", uncertainty[0]);
    }

    @Override public void onStart() {
        Bundle result = new Bundle();
        ParakeetOffline engine = null;
        try {
            require("baseline".equals(variant), "Baseline variant required");
            Context target = getTargetContext();
            File folder = new File(target.getFilesDir(), "qa-m1-ab-" + variant);
            require(folder.mkdir(), "Clean diagnostic directory required");
            if ("candidate".equals(variant)) {
                verifyPolicy();
                result.putString("qa05_policy_probe", "PASS_INJECTED_MARKERS_ONLY");
            }
            JSONArray cases;
            try (InputStream in = getContext().getAssets().open("cases.json"); ByteArrayOutputStream bytes = new ByteArrayOutputStream()) {
                byte[] b = new byte[4096];
                for (int n; (n = in.read(b)) != -1;) bytes.write(b, 0, n);
                cases = new JSONArray(bytes.toString("UTF-8"));
            }
            JSONArray rows = new JSONArray();
            for (int i=0; i<cases.length(); i++) {
                JSONObject spec = cases.getJSONObject(i);
                if ("baseline".equals(variant) && !spec.getBoolean("baseline")) continue;
                boolean asr = spec.getBoolean("asr");
                if (asr && engine == null) engine = new ParakeetOffline(target);
                rows.put(execute(target, folder, spec, asr ? engine : null));
                try (FileOutputStream out = new FileOutputStream(new File(folder, "results.json"))) {
                    out.write(rows.toString(2).getBytes(StandardCharsets.UTF_8));
                }
            }
            require(rows.length() == 5, "Case count mismatch");
            if (engine != null) { engine.close(); engine = null; }
            result.putString("m1_ab", "PASS_CAPTURE_ONLY");
            finish(Activity.RESULT_OK, result);
        } catch (Throwable e) {
            result.putString("m1_ab", "FAIL");
            result.putString("error", android.util.Log.getStackTraceString(e));
            finish(Activity.RESULT_CANCELED, result);
        } finally {
            if (engine != null) engine.close();
        }
    }
}

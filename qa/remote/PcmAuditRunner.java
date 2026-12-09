package com.conversor.clases.qa;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.net.Uri;
import android.os.Bundle;
import com.conversor.clases.StreamingPcmDecoder;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Locale;
import kotlin.Unit;
import org.json.JSONArray;
import org.json.JSONObject;

public final class PcmAuditRunner extends Instrumentation {
    private static final String INPUT_SHA = "5b058349f59087f3643ab79215858944003bd7866c7c733281f4aa4795f963a3";
    private static final int RATE = 16000;

    @Override public void onCreate(Bundle arguments) {
        super.onCreate(arguments);
        start();
    }

    private static String sha(File file) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        try (InputStream in = new FileInputStream(file)) {
            byte[] buffer = new byte[65536];
            for (int n; (n = in.read(buffer)) != -1;) digest.update(buffer, 0, n);
        }
        StringBuilder result = new StringBuilder(64);
        for (byte b : digest.digest()) result.append(String.format(Locale.ROOT, "%02x", b & 255));
        return result.toString();
    }

    @Override public void onStart() {
        Bundle result = new Bundle();
        try {
            Context target = getTargetContext();
            File folder = new File(target.getFilesDir(), "qa-pcm-audit");
            if (!folder.mkdir()) throw new IllegalStateException("Requires clean QA installation");
            File input = new File(folder, "input.mp4");
            try (InputStream in = getContext().getAssets().open("fleurs.mp4");
                 FileOutputStream out = new FileOutputStream(input)) {
                byte[] buffer = new byte[65536];
                for (int n; (n = in.read(buffer)) != -1;) out.write(buffer, 0, n);
            }
            if (!INPUT_SHA.equals(sha(input))) throw new IllegalStateException("Frozen MP4 mismatch");
            File pcm = new File(folder, "pcm.f32le");
            JSONArray blocks = new JSONArray();
            long[] previous = {0};
            try (FileOutputStream out = new FileOutputStream(pcm)) {
                StreamingPcmDecoder.INSTANCE.forEachChunk(target, Uri.fromFile(input), 28, 0, () -> false,
                    (samples, index, duration, frames) -> {
                        try {
                            if (index != blocks.length() + 1 || samples.length == 0 ||
                                frames != previous[0] + samples.length || frames > 4_000_000L)
                                throw new IllegalStateException("Unexpected overlap, padding or frame count");
                            ByteBuffer bytes = ByteBuffer.allocate(samples.length * 4).order(ByteOrder.LITTLE_ENDIAN);
                            for (float sample : samples) {
                                if (!Float.isFinite(sample)) throw new IllegalStateException("Nonfinite PCM");
                                bytes.putFloat(sample);
                            }
                            out.write(bytes.array());
                            blocks.put(new JSONObject().put("block", index).put("samples", samples.length).put("end_frame", frames));
                            previous[0] = frames;
                            return Unit.INSTANCE;
                        } catch (Exception e) {
                            throw new IllegalStateException("PCM capture failed", e);
                        }
                    });
            }
            if (previous[0] == 0 || pcm.length() != previous[0]*4) throw new IllegalStateException("Incomplete PCM");
            JSONObject metadata = new JSONObject().put("input_sha256", INPUT_SHA).put("pcm_sha256", sha(pcm))
                .put("rate", RATE).put("overlap_seconds", 0).put("chunk_seconds", 28)
                .put("delivered_samples", previous[0]).put("blocks", blocks);
            try (FileOutputStream out = new FileOutputStream(new File(folder, "metadata.json"))) {
                out.write(metadata.toString(2).getBytes(StandardCharsets.UTF_8));
            }
            result.putString("pcm_audit", "PASS_CAPTURE_ONLY");
            finish(Activity.RESULT_OK, result);
        } catch (Throwable error) {
            result.putString("pcm_audit", "FAIL");
            result.putString("error", android.util.Log.getStackTraceString(error));
            finish(Activity.RESULT_CANCELED, result);
        }
    }
}

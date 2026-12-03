package com.conversor.clases.qa;

import android.app.Activity;
import android.app.Instrumentation;
import android.os.Bundle;
import android.os.SystemClock;
import com.conversor.clases.ParakeetOffline;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.text.Normalizer;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

public final class ParakeetSmokeRunner extends Instrumentation {
    @Override public void onCreate(Bundle arguments) {
        super.onCreate(arguments);
        start();
    }

    @Override public void onStart() {
        Bundle result = new Bundle();
        long started = SystemClock.elapsedRealtime();
        try {
            byte[] pcm;
            try (InputStream in = getContext().getAssets().open("qa_voice.pcm");
                 ByteArrayOutputStream out = new ByteArrayOutputStream()) {
                byte[] buffer = new byte[8192];
                for (int n; (n = in.read(buffer)) != -1;) out.write(buffer, 0, n);
                pcm = out.toByteArray();
            }
            if (pcm.length < 32000 || pcm.length > 960000 || pcm.length % 2 != 0)
                throw new IllegalStateException("Invalid PCM fixture");
            float[] samples = new float[pcm.length / 2];
            for (int i = 0; i < samples.length; i++) {
                int p = 2 * i;
                samples[i] = (short)((pcm[p] & 255) | ((pcm[p + 1] & 255) << 8)) / 32768f;
            }
            result.putDouble("audio_seconds", samples.length / 16000.0);
            String text;
            try (ParakeetOffline engine = new ParakeetOffline(getTargetContext())) {
                result.putLong("load_ms", SystemClock.elapsedRealtime() - started);
                long inference = SystemClock.elapsedRealtime();
                text = engine.transcribe(samples);
                result.putLong("inference_ms", SystemClock.elapsedRealtime() - inference);
            }
            result.putString("transcription", text);
            String normalized = Normalizer.normalize(text.toLowerCase(Locale.ROOT), Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "").replaceAll("[^a-z0-9]+", " ");
            Set<String> words = new HashSet<>(Arrays.asList(normalized.trim().split(" +")));
            int hits = 0;
            for (String word : new String[]{"prueba", "transcripcion", "audio"}) {
                if (words.contains(word)) hits++;
            }
            result.putInt("expected_word_hits", hits);
            if (hits < 2) throw new IllegalStateException("Fewer than 2 of 3 expected words");
            result.putString("smoke", "PASS");
            finish(Activity.RESULT_OK, result);
        } catch (Throwable error) {
            result.putString("smoke", "FAIL");
            result.putString("error", android.util.Log.getStackTraceString(error));
            finish(Activity.RESULT_CANCELED, result);
        }
    }
}

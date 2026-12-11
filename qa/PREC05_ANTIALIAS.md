# PREC05 — Candidato antialias

Base 1d0561fb2129ffd51b25057556aef9c11c83f265. Exclusivamente M1. Candidato de producto, no release ni integración en main.

Se implementa un FIR centrado Blackman de corte 7.2 kHz, radio de 64 muestras de salida (aprox. 4 ms de lookahead), buffer acotado, fase por tabla (máx. 256), contabilidad racional de tiempos y extensión de extremos. Se activa solamente para 16001..192000 Hz. Los recorridos de 16 kHz, tasas inferiores y superiores al límite preservan el remuestreador anterior. No se modifica el motor, la política de corte ni los umbrales. Convención de fin: una salida por posición en [0, N-1] de entrada; no se corrige el upsampling en este candidato. Los tonos sintéticos verifican una parte de la respuesta, no todo el espectro.

Ejecución real host Kotlin/JVM: 50 comprobaciones del filtro y 11 de integración; resultados y hashes en [registro JSON](evidence/PREC05_ANTIALIAS_HOST_20261211.json). El tono 12 kHz a 48 kHz queda en -138.6 dB relativo al tono de 1 kHz en interior de la señal; 6.5 kHz cambia +0.00013 dB. 59 s a 48 kHz: 944000 muestras recuperadas sin huecos, con/sin overlap. El caso 16 kHz coincide byte a byte en muestras Float32 y contabilidad para señales probadas, no se vuelve a inferir FLEURS. La medición de 10 s en JVM no es RTF Android.

Reproducción desde esta rama con Python, kotlinc y Java:

```bash
base=$(mktemp)
git show 1d0561fb2129ffd51b25057556aef9c11c83f265:app/src/main/java/com/conversor/clases/StreamingPcmDecoder.kt > "$base"
python qa/local/antialias_host_check.py "$base" app/src/main/java/com/conversor/clases/StreamingPcmDecoder.kt app/src/main/java/com/conversor/clases/AntialiasDownsampler.kt
rm -f "$base"
```

El script compara SHA256 de las clases extraídas. En la ejecución local se utilizaron wrappers de las clases con hash verificado, no una compilación Android. No se ejecutó CI. Antes de integrar: validar diagnóstico PREC04, comparar A/B con entradas a distintas tasas y canales (incluida zona cercana al corte y clases de desarrollo autorizadas), medir rendimiento en hardware cuando corresponda, verificar que no empeore WER, omisiones o términos críticos. La rama candidata modifica únicamente el filtro y su integración condicional; se conserva main. QA01–05 siguen sin PASS formal. M2–M6 se difieren por instrucción del propietario.

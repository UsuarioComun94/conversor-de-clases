# QA local del Conversor

No publica, no usa Actions y no instala nada en celulares personales. Esta preparación **no certifica** los 22 casos del roadmap ni vuelve a ejecutar el smoke directo del motor.

## Verificación host (sin Android ni ASR)

Requiere Python 3.11+ y FFmpeg/ffprobe en PATH. La prueba del verificador usa un tono y evidencias simuladas explícitamente:

```sh
python -m unittest discover -s qa/local -p 'test_*.py' -v
```

## M1.1: recorrido real del MP4 a TXT + M4A

1. Usar una APK QA depurable `com.conversor.clases.parakeet.qa` con modelo verificado, un emulador **nuevo** API 35 con ARM64 nativo o traducción ARM64 y ADB. Dejar el emulador desbloqueado, en orientación vertical y sin datos personales. No aplicar a un teléfono físico ni a una instalación previa.
2. Generar las cuatro entradas con eSpeak NG, FFmpeg y ffprobe. El MP4 principal contiene la frase sintética «Esta es una prueba de transcripción de audio.» y AAC estéreo de 44,1 kHz, para ejercitar decodificación, downmix y remuestreo. Las demás entradas se preparan para QA08/10, no se certifican con este comando.

```sh
python qa/local/media_gate.py fixtures ./fixtures-m11
adb devices -l
python qa/local/media_gate.py android ./fixtures-m11/Conversor_QA_M11.mp4 ./evidencia-m11 --serial EMULADOR
```

Salida de referencia generada localmente con eSpeak NG 1.52.0 y FFmpeg: MP4 `d8115fab53d3e2c4c64a9b46b564cf477808f634431e6bdefe3eda8f195d20c7`, AAC 44.100 Hz estéreo, 3,526009 s. Los hashes pueden cambiar con versiones o metadatos; registrar siempre el hash del archivo usado. No se subieron binarios al repo.

3. El script abre el selector local real, comprueba un permiso de lectura persistente y usa el modo Ambos. Verifica TXT UTF-8 y la frase normalizada; M4A AAC decodificable por ffmpeg, sin video, con duración esperada; y bloques reales del servicio contiguos hasta el final. El resultado `m11-pass.json` identifica APK, entrada, salidas y dispositivo. No actúa sobre tu cuenta ni sobre Drive. Conservá la salida del proceso si no consigue iniciar DocumentsUI. El recorrido no reemplaza la certificación separada de exportación/compartir por SAF (QA09).

Si el emulador es compatible pero el árbol de DocumentsUI del perfil no responde a las etiquetas inglés/español, elegí el MP4 por el selector real y ejecutá el modo verificación con los tres resultados de esa corrida. En ese modo `verify` no acredita interfaz, lectura persistente, APK ni evidencia de log por sí solo, por lo que no emite `M11_PIPELINE_PASS`.

```sh
python qa/local/media_gate.py verify ./fixtures-m11/Conversor_QA_M11.mp4 ./evidencia-m11
```

## M1.3/M1.4: QA01–QA03 con corpus autorizado y congelado

El evaluador no descarga corpus ni transcribe. Usa referencia humana, audio congelado por SHA256, SHA256 de la APK que transcribió e hipótesis local; tokeniza Unicode y normaliza mayúsculas y puntuación sin sustituir palabras ni ignorar tildes. Los mínimos oficiales se mantienen: QA01 requiere exactamente 449 palabras de referencia, WER ≤5 % y omisiones ≤1 %; QA02 y QA03 requieren WER ≤10 % y omisiones ≤3 % **en cada clase**. No se mezclan ni se reemplaza el holdout por una fixture sintética.

```sh
python qa/local/benchmark.py QA01 origen.mp4 referencia.txt hipotesis.txt \
  --apk-sha256 SHA_APK --expected-source-sha256 SHA_AUDIO_FIJADO \
  --expected-reference-sha256 SHA_REFERENCIA_FIJADA
```

La salida registra S/D/I, tasas WER, omisiones, inserciones y sustituciones, CER sobre tokens normalizados unidos por un espacio y hashes (incluido el scorer). La revisión de origen/consentimiento y pérdida/duplicación de frases sigue siendo obligatoria aunque los umbrales numéricos pasen. No subir grabaciones de alumnos, referencias privadas, resultados ni logcat a GitHub.

## QA06–09: verificación host de archivos por modo (2026-12-11)
`output_gate.py` complementa `media_gate.py`; no reemplaza su recorrido Android integrado. Usar el directorio aislado de resultados de un solo trabajo y el SHA de entrada fijado antes de ejecutar. Para Texto/Ambos, proporcionar referencia sintética congelada y SHA. Comprueba archivos esperados por modo, UTF-8 y palabras con tildes conservadas; M4A AAC de solo audio, decodificación completa y diferencia de duración ≤150 ms. En remux AAC, exige identidad y orden de hashes de paquetes de audio, no solo duración. En fallback no AAC, comprueba AAC mono 16 kHz y duración; no acredita equivalencia acústica. Solo fixtures de una pista de audio. No certifica frescura del trabajo, UI, exportación SAF ni Android; una divergencia de paquetes requiere investigación, no rebajar el gate.

```sh
python qa/local/output_gate.py audio entrada.mp4 evidencia --source-sha SHA_ENTRADA
python qa/local/output_gate.py both entrada.mp4 evidencia --source-sha SHA_ENTRADA --reference referencia.txt --reference-sha SHA_REFERENCIA
python -m unittest discover -s qa/local -p 'test_output_gate.py' -v
```

[Registro de nueve pruebas host realmente ejecutadas](../evidence/QA06_09_OUTPUT_GATE_20261211.json). Pendiente conectar a gate Android agrupado y probar contra salidas reales; matriz formal sin cambios. No hay nueva ejecución ASR/Android.


## QA16 — captura y evaluación física
Ver [QA16_PHYSICAL_MEASUREMENTS.md](../QA16_PHYSICAL_MEASUREMENTS.md). Instrumental local, solo lectura y sin aprobación automática. No ejecutar contra emulador.

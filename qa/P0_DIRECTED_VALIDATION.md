# Validación dirigida P0 tras build 49442524910

Base 5dc7a2d8e0e3698dfe379c155e07edc0fc89347a, 57/57 JUnit, 12 suites, 0 errores Lint. Este cambio no toca app/src, pesos, motor ni guard de producto. No repetir FLEURS.

## QA07/08/10 — audio
qa/local/p0_audio_gate.py genera cuatro fixtures sintéticas: MP4 AAC 440 Hz + AAC 880 Hz, MKV Opus 440 Hz + AAC 880 Hz, video sin pista y archivo corrupto. Verifica SHA del origen, AAC solo audio, duración ±150 ms, decodificación, potencia dominante de 440 Hz (20:1 mínimo), identidad de paquetes AAC para remux y mono 16 kHz para fallback. El runner Android usa DocumentsUI y modo Audio, verifica la APK instalada y limita pm clear a emulador QA desechable explícito, API 35 con ARM64 traducido y paquete debug. No se ha ejecutado ese runner aquí.

Pruebas reales host con FFmpeg: 5/5 test_p0_audio_gate.py (dos salidas correctas aceptadas, dos salidas de pista equivocada rechazadas aun con duración/formato equivalentes, SHA incorrecto rechazado). Blobs verificados: script 95f8b157a855f2ef39e0719d44db1c4126907894, tests 4808d642accd3d034224384c6581bc25285f24f4. py_compile OK. Estas pruebas no certifican app Android, SAF ni ASR.

## Auditoría nativa
Inventario APK/AAR y avisos, 6/6 checks host sintéticos (ver docs/LICENCIAS_RELEASE.md). Comparación binaria ORT preparada; falta AAR/ZIP real, sin red DNS local. El workflow existente qa-precision-integrada.yml en esta rama ejecutará una sola construcción para disponer de la APK efímera, auditoría nativa y cuatro casos multimedia. Un fallo de inventario no impide intentar audio, pero el gate final lo informa como fallo. Una identidad ORT no demostrada queda como revisión pendiente, no aprobación.

## Pendientes sin falsear PASS
QA09 SAF: guardar TXT/M4A, releer destino y comparar SHA256; comprobar cancelación, proveedor sin lectura y rechazo de URI antigua. QA14/15: en emulador desechable, pausar tras bloque confirmado y M4A confirmado; guardar evidencia journal/UUID/hash, interrumpir proceso y reanudar, comparar texto y M4A con ejecución ininterrumpida; comprobar espacio reducido y recuperación del mismo UUID sin duplicados. Requiere pruebas UI específicas, no cubiertas por el runner de audio. QA02/03 requieren clases autorizadas y referencias humanas; QA11/16/20/22 hardware y firma. QA18/19 requieren enlaces públicos y clave API autorizada, no enviar secretos a GitHub. No subir APK ni pesos; artefactos contienen JSON/XML sintéticos e inventario solamente.

## Distribución
site/release.json actualizado al build verificado 49442524910, sin URL ni aprobación; portada actualizada. No despliegue ni firma. Workflow manual: elegir feat/p0-release-hardening, cuota confirmada explícita, no se ha iniciado CI. No requiere volver a ejecutar android-ci.yml por este cambio documental/QA.

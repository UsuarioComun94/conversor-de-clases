# QA08 + QA15 · audio integrado en una candidata de desarrollo

Base GitHub privada `6b47864e94676e3c60e94ad6c854bce8fe0a4c11` (QA15 salidas, sobre QA14 recuperación). Incorpora el recodificador de `0438832711cd4dda1fb7fa253f8ee41468711899` (QA08), no los cambios antiguos de MainActivity que borraban el M4A anterior. No cambia el journal ni el manejo de archivos TXT en QA14.

- Una pista AAC admisible conserva la ruta de remux, sin recomprimir.
- Si no hay AAC pero el dispositivo puede decodificar otra pista de audio, la recodifica como AAC-LC mono 16 kHz en bloques acotados. Sin audio, formato no decodificable o error de codificación, no publica.
- Ambas rutas pasan por la misma función de publicación temporal y control de margen, tamaño por paquete y finalización. Cancelar antes de iniciar, al escribir o inmediatamente antes de publicar preserva la salida anterior. El productor que falla no explicita un cierre exitoso del muxer. No implica que la implementación nativa no haga trabajo de limpieza ni que el sistema reserve espacio.
- El resultado previo no se ofrece como nuevo. Este corte no cambia la política SAF ni publica ni firma APK.

## Pruebas en host

Compilación aislada con Kotlin 2.3.0, JVM 17, Android SDK 36, clases del AAR sherpa-onnx 1.13.6 (SHA-256 `0012d9a28f15bd6fb966b62b70a75da3990512fdccce28b83098248ce4be1698`) y stub de recursos. JUnit 4.13.2: **19/19** (3 de conversión PCM, 9 de almacenamiento y publicación, 7 de journal). Dos casos nuevos ejercitan el punto compartido de ambos escritores: cancelación antes y durante, rechazo antes de cerrar, cancelación justo antes de publicar, conservación del archivo anterior y éxito posterior sin temporales. No ejecuta MediaCodec, MediaMuxer ni Android; matriz **0/22**.

## Puerta Android pendiente

En una instalación QA aislada y autorizada, comparar una entrada AAC y una no AAC decodificable. Comprobar pista, duración, reproducibilidad y hash de salida previa ante cancelación/espacio simulado mediante inyección de presupuesto en QA; no llenar el volumen del equipo. Probar modo Ambos con TXT válido y audio fallido, y repetir la prueba de muerte/recuperación QA14 en la misma candidata. Confirmar ABI del APK y dispositivo antes de probar; un AVD x86_64 no sustituye las pruebas ARM64 físicas. No se disparó CI, Work o Codex.

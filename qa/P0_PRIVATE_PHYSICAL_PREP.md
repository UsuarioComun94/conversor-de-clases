# QA física privada y revisión de dependencias — 2026-12-16

## Resultado consolidado
Run 49831809211, commit c94f866a9328a97f64ab8b95ad95c25b88174e88, 18/18 etapas, 57/57 JUnit. ZIP de evidencia 17016099664 descargado, SHA256 y CRC comprobados. Los 23 avisos de 11 raíces y los cuatro comandos de enlace coinciden con el inventario. La recuperación 1→9 bloques, eliminación del temporal de prueba y exportaciones coinciden con los informes del artefacto. La APK no se retuvo. No equivale a QA formal ni a aprobación de licencias.

## Revisión técnica de los avisos reales
Los comandos de enlace c-api, cxx-api y JNI nombran los mismos ocho archivos .a: kaldi-decoder-core, kaldi-native-fbank-core, kissfft-float, sherpa-onnx-core, sherpa-onnx-fst, sherpa-onnx-fstfar, sherpa-onnx-kaldifst-core y ssentencepiece_core. La invocación contiene referencias estáticas, no demuestra qué objetos individuales quedaron incorporados. CMakeCache registra TTS=OFF, diarización y websocket=ON. No aparecen archivos .a Piper/eSpeak en estos comandos. 

| Raíz | Evidencia recopilada | Pendiente |
|---|---|---|
| asio | COPYING y Boost Software License 1.0 | revisar headers usados |
| eigen | COPYING.README identifica MPL2 como licencia principal, textos MPL2/BSD/Apache/MINPACK | revisar headers efectivos, modificaciones y disponibilidad de fuentes aplicables; no presumir que todo sea permisivo |
| hclust_cpp | LICENSE raíz | trazabilidad de headers/objetos |
| json | LICENSE.MIT y LICENSES con Apache, BSD, MIT y GPL-3.0-only | identificar archivos efectivamente incorporados; presencia de texto GPL no prueba enlace GPL |
| kaldi_decoder / kaldi_native_fbank | LICENSE Apache-2.0, .a en enlace | avisos aplicables y procedencia de archivos |
| kaldifst | LICENSE raíz, .a en enlace | revisar avisos y transitivas |
| kissfft | COPYING identifica BSD-3-Clause, también Unlicense en LICENSES, .a en enlace | revisar alcance por archivos |
| openfst | COPYING identifica Apache-2.0 y copyright Google, .a fst/fstfar en enlace | preservar atribución y revisar avisos |
| simple-sentencepiece | LICENSE raíz, .a ssentencepiece_core en enlace | revisar avisos y transitivas |
| websocketpp | COPYING raíz | revisar headers y alcance |

También queda revisar componentes del NDK vinculados estáticamente, archivos de ONNX Runtime y derechos de código/logo/modelos. La auditoría no elige una licencia para el código propio ni concluye sobre obligaciones legales. Para completar, recolectar dependencias de compilación por archivo y revisar licencias de esos archivos, no solo títulos raíz. No habilitar distribución.

scripts/archive_native_notices.py verifica el SHA del ZIP antes de leerlo (mismos bytes en memoria), inventario, 23 avisos y cuatro comandos, rechaza rutas inseguras, miembros no inventariados, cambios y sobreescritura. Crea ZIP reproducible que conserva los avisos, no incluye audio, modelos, APK ni claves. Pruebas sobre artefacto real y mutaciones controladas: 8/8. Blob d4238acf5a8b0d0733f7d37acecd360704a5e518. ZIP resultante SHA256 82aa63386f6eb76566e01150dff25970de1ecc3755d9cb1ad12ee7bab076f4df. No se considera empaquetado en APK ni publicación autorizada.

## Preparación del binario de laboratorio local
scripts/build-qa-local.sh congela el código de producto al commit consolidado, requiere Linux x86_64, SDK 36, NDK 27.2.12479018, CMake 3.22.1, JDK compatible con Gradle y Python >=3.11, 25 GiB libres. Construye en directorio nuevo privado externo al checkout; no modifica el checkout, no instala ni firma para release; descarga fuentes y modelos de referencias fijadas y rechaza hashes distintos de los cuatro ELF aprobados antes de construir APK. Guarda dependencias, verificación de firma debug, hashes de APK/modelos, auditoría native y JUnit. Si la máquina local produce otros ELF, detenerse y revisar reproducibilidad; no rebajar la puerta. APK reconstruida no es idéntica al binario CI: debe acreditarse por su propio hash y probarse físicamente. No comparte binarios ni credenciales. bash -n y tres rechazos tempranos comprobados (sin argumentos, exceso de argumentos, CI), blob 4f1969b6b8db952daffe4f03a064cc9419c43564. Build local real aún no ejecutado: no hay Android SDK/NDK ni acceso a PC/dispositivo. El script de firma RC permanece bloqueado.

Desde checkout de feat/p0-physical-prep con SDK Linux disponible, ejecutar: `bash scripts/build-qa-local.sh "$HOME/conversor-qa-local"` (directorio no existente). Si el dispositivo tiene QA instalada con otra clave debug, no desinstalar ni reemplazar sin respaldo. QA16 se ejecutará sobre paquete .qa y evidencia local según QA16_PHYSICAL_MEASUREMENTS.md. No iniciar compilaciones CI nuevas por estos cambios.
